/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.dolphinscheduler.server.master.engine.executor.plugin.subworkflow;

import static java.util.Arrays.asList;
import static org.apache.dolphinscheduler.plugin.task.api.utils.VarPoolUtils.deserializeVarPool;

import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstanceRelation;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceMapDao;
import org.apache.dolphinscheduler.extract.master.command.ICommandParam;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstancePauseRequest;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstancePauseResponse;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceRecoverFailureTasksRequest;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceRecoverSuspendTasksRequest;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceStopRequest;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceStopResponse;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowManualTriggerRequest;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.parameters.SubWorkflowParameters;
import org.apache.dolphinscheduler.server.master.engine.executor.plugin.AbstractLogicTask;
import org.apache.dolphinscheduler.server.master.engine.executor.plugin.ITaskParameterDeserializer;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.server.master.exception.MasterTaskExecuteException;
import org.apache.dolphinscheduler.task.executor.ITaskExecutor;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorRuntimeContextChangedLifecycleEvent;

import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import lombok.extern.slf4j.Slf4j;

import org.springframework.context.ApplicationContext;

import com.fasterxml.jackson.core.type.TypeReference;

@Slf4j
public class SubWorkflowLogicTask extends AbstractLogicTask<SubWorkflowParameters> {

    private final Object lifecycleLock = new Object();

    private volatile SubWorkflowLogicTaskRuntimeContext subWorkflowLogicTaskRuntimeContext;

    private boolean pausePending;

    private boolean killPending;

    private boolean killRequested;

    private boolean controlInFlight;

    private final IWorkflowExecution workflowExecution;

    private final ApplicationContext applicationContext;

    private volatile SubWorkflowTracker subWorkflowTracker;

    private volatile boolean lifecycleInitialized;

    private ITaskExecutor taskExecutor;

    public SubWorkflowLogicTask(final TaskExecutionContext taskExecutionContext,
                                final IWorkflowExecution workflowExecution,
                                final ITaskExecutor taskExecutor,
                                final ApplicationContext applicationContext) {
        super(taskExecutionContext);
        this.taskExecutor = taskExecutor;
        this.workflowExecution = workflowExecution;
        this.applicationContext = applicationContext;
        this.subWorkflowLogicTaskRuntimeContext = JSONUtils.parseObject(
                taskExecutionContext.getAppIds(),
                SubWorkflowLogicTaskRuntimeContext.class);
        onTaskRunning();
    }

    @Override
    public void start() throws MasterTaskExecuteException {
        synchronized (lifecycleLock) {
            if (subWorkflowLogicTaskRuntimeContext == null) {
                if (killPending) {
                    lifecycleInitialized = true;
                    killPending = false;
                    pausePending = false;
                    onTaskKilled();
                    log.info("SubWorkflow task: {} received kill before start, skip triggering sub workflow",
                            taskExecutionContext.getTaskName());
                    return;
                }
                if (pausePending) {
                    lifecycleInitialized = true;
                    pausePending = false;
                    onTaskPaused();
                    log.info("SubWorkflow task: {} received pause before start, skip triggering sub workflow",
                            taskExecutionContext.getTaskName());
                    return;
                }
            }
        }

        final SubWorkflowLogicTaskRuntimeContext runtimeContext = initializeSubWorkflowInstance();
        upsertSubWorkflowRelation(runtimeContext);
        taskExecutionContext.setAppIds(JSONUtils.toJsonString(runtimeContext));

        taskExecutor.getTaskExecutorEventBus()
                .publish(TaskExecutorRuntimeContextChangedLifecycleEvent.of(taskExecutor));

        final SubWorkflowTracker tracker = new SubWorkflowTracker(
                runtimeContext,
                applicationContext.getBean(WorkflowInstanceDao.class));

        final boolean hasPendingIntent;
        synchronized (lifecycleLock) {
            subWorkflowLogicTaskRuntimeContext = runtimeContext;
            subWorkflowTracker = tracker;
            lifecycleInitialized = true;
            hasPendingIntent = killPending || pausePending;
        }
        if (hasPendingIntent) {
            tryApplyPendingControlIntent(runtimeContext);
        }
    }

    @Override
    public TaskExecutionStatus getTaskExecutionState() {
        final SubWorkflowTracker tracker = subWorkflowTracker;
        if (tracker == null) {
            synchronized (lifecycleLock) {
                // The sub workflow has not been started
                return taskExecutionStatus;
            }
        }
        taskExecutionStatus = tracker.getSubWorkflowState();
        if (taskExecutionStatus.isFinished()) {
            synchronized (lifecycleLock) {
                if (taskExecutionStatus == TaskExecutionStatus.PAUSE && (killPending || killRequested)) {
                    log.info("SubWorkflow task: {} requested kill takes precedence over paused sub workflow",
                            taskExecutionContext.getTaskName());
                    taskExecutionStatus = TaskExecutionStatus.KILL;
                }
                killPending = false;
                pausePending = false;
            }
            return taskExecutionStatus;
        }
        final SubWorkflowLogicTaskRuntimeContext runtimeContext = subWorkflowLogicTaskRuntimeContext;
        if (runtimeContext != null && hasPendingControlIntent()) {
            tryApplyPendingControlIntent(runtimeContext);
        }
        return taskExecutionStatus;
    }

    @Override
    public void pause() throws MasterTaskExecuteException {
        final SubWorkflowLogicTaskRuntimeContext runtimeContext;
        synchronized (lifecycleLock) {
            if (killPending || killRequested) {
                log.info("SubWorkflow task: {} already has pending kill, ignore pause",
                        taskExecutionContext.getTaskName());
                return;
            }
            pausePending = true;
            if (!lifecycleInitialized) {
                log.info("subWorkflowLogicTaskRuntimeContext is not initialized, defer pause");
                return;
            }
            runtimeContext = subWorkflowLogicTaskRuntimeContext;
        }
        if (runtimeContext == null) {
            log.info("subWorkflowLogicTaskRuntimeContext is null cannot pause");
            return;
        }
        applyPendingControlIntent(runtimeContext);
    }

    @Override
    public void kill() throws MasterTaskExecuteException {
        final SubWorkflowLogicTaskRuntimeContext runtimeContext;
        synchronized (lifecycleLock) {
            killPending = true;
            killRequested = true;
            pausePending = false;
            if (!lifecycleInitialized) {
                log.info("subWorkflowLogicTaskRuntimeContext is not initialized, defer kill");
                return;
            }
            runtimeContext = subWorkflowLogicTaskRuntimeContext;
        }
        if (runtimeContext == null) {
            log.info("subWorkflowLogicTaskRuntimeContext is null cannot kill");
            return;
        }
        applyPendingControlIntent(runtimeContext);
    }

    private boolean hasPendingControlIntent() {
        synchronized (lifecycleLock) {
            return killPending || pausePending;
        }
    }

    private void tryApplyPendingControlIntent(final SubWorkflowLogicTaskRuntimeContext runtimeContext) {
        try {
            applyPendingControlIntent(runtimeContext);
        } catch (MasterTaskExecuteException e) {
            log.warn("Failed to apply pending control intent for sub workflowInstance: id={}, will retry on next track",
                    runtimeContext.getSubWorkflowInstanceId(), e);
        }
    }

    private void applyPendingControlIntent(final SubWorkflowLogicTaskRuntimeContext runtimeContext) throws MasterTaskExecuteException {
        while (true) {
            final boolean shouldKill;
            final boolean shouldPause;
            synchronized (lifecycleLock) {
                if (controlInFlight) {
                    return;
                }
                shouldKill = killPending;
                shouldPause = !shouldKill && pausePending;
                if (!shouldKill && !shouldPause) {
                    return;
                }
                controlInFlight = true;
            }
            boolean applied = false;
            try {
                if (shouldKill) {
                    applied = stopSubWorkflow(runtimeContext);
                } else {
                    applied = pauseSubWorkflow(runtimeContext);
                }
            } finally {
                synchronized (lifecycleLock) {
                    if (applied) {
                        if (shouldKill) {
                            killPending = false;
                            pausePending = false;
                        } else {
                            pausePending = false;
                        }
                    }
                    controlInFlight = false;
                }
            }
            if (!applied) {
                synchronized (lifecycleLock) {
                    // A kill may have superseded a failed pause while the pause RPC was in flight.
                    if (killPending && !shouldKill) {
                        continue;
                    }
                    return;
                }
            }
            synchronized (lifecycleLock) {
                if (!killPending && !pausePending) {
                    return;
                }
            }
        }
    }

    private boolean pauseSubWorkflow(final SubWorkflowLogicTaskRuntimeContext runtimeContext) throws MasterTaskExecuteException {
        final Integer subWorkflowInstanceId = runtimeContext.getSubWorkflowInstanceId();
        final WorkflowInstancePauseResponse pauseResponse = applicationContext
                .getBean(SubWorkflowControlClient.class)
                .pauseWorkflowInstance(new WorkflowInstancePauseRequest(subWorkflowInstanceId));
        if (pauseResponse != null && pauseResponse.isSuccess()) {
            log.info("Pause sub workflowInstance: id={}", subWorkflowInstanceId + " success");
            return true;
        }
        log.info("Pause sub workflowInstance: id={} failed with response: {}", subWorkflowInstanceId, pauseResponse);
        return false;
    }

    private boolean stopSubWorkflow(final SubWorkflowLogicTaskRuntimeContext runtimeContext) throws MasterTaskExecuteException {
        final Integer subWorkflowInstanceId = runtimeContext.getSubWorkflowInstanceId();
        final WorkflowInstanceStopResponse stopResponse = applicationContext
                .getBean(SubWorkflowControlClient.class)
                .stopWorkflowInstance(new WorkflowInstanceStopRequest(subWorkflowInstanceId));
        if (stopResponse != null && stopResponse.isSuccess()) {
            log.info("Kill sub workflowInstance: id={}", subWorkflowInstanceId + " success");
            return true;
        }
        log.info("Kill sub workflowInstance: id={} failed with response: {}", subWorkflowInstanceId, stopResponse);
        return false;
    }

    @Override
    public ITaskParameterDeserializer<SubWorkflowParameters> getTaskParameterDeserializer() {
        return taskParamsJson -> JSONUtils.parseObject(taskParamsJson, new TypeReference<SubWorkflowParameters>() {
        });
    }

    private SubWorkflowLogicTaskRuntimeContext initializeSubWorkflowInstance() {
        // todo: doFailover if the runtime context is not null and task is generated by failover

        if (subWorkflowLogicTaskRuntimeContext == null) {
            return triggerNewSubWorkflow();
        }

        // In some cases, workflow instance's command type has not been changed,
        // there should better to use command.type instead
        switch (workflowExecution.getWorkflowExecuteContext().getCommand().getCommandType()) {
            case RECOVER_TOLERANCE_FAULT_PROCESS:
                return recoverFromFaultTolerantTasks();
            case RECOVER_SUSPENDED_PROCESS:
                return recoverFromSuspendTasks();
            case START_FAILURE_TASK_PROCESS:
                return recoverFromFailedTasks();
            default:
                return triggerNewSubWorkflow();
        }
    }

    private SubWorkflowLogicTaskRuntimeContext recoverFromFaultTolerantTasks() {
        final WorkflowInstanceDao workflowInstanceDao = applicationContext.getBean(WorkflowInstanceDao.class);
        final WorkflowInstance subWorkflowInstance = workflowInstanceDao.queryById(
                subWorkflowLogicTaskRuntimeContext.getSubWorkflowInstanceId());

        if (subWorkflowInstance != null) {
            // If the sub workflow instance is existed, means we already trigger the sub workflow instance.
            // So we don't need to trigger again.
            return subWorkflowLogicTaskRuntimeContext;
        }

        // The sub-workflow's state is bad, trigger a new sub-workflow instance
        return triggerNewSubWorkflow();
    }

    private SubWorkflowLogicTaskRuntimeContext recoverFromFailedTasks() {
        final SubWorkflowControlClient subWorkflowControlClient =
                applicationContext.getBean(SubWorkflowControlClient.class);
        if (subWorkflowLogicTaskRuntimeContext == null) {
            log.info("The task: {} triggerType is FAILED_RECOVER but runtimeContext is null will trigger again",
                    taskExecutionContext.getTaskName());
            return triggerNewSubWorkflow();
        }
        final WorkflowInstanceRecoverFailureTasksRequest recoverFailureTasksRequest =
                WorkflowInstanceRecoverFailureTasksRequest.builder()
                        .workflowInstanceId(subWorkflowLogicTaskRuntimeContext.getSubWorkflowInstanceId())
                        .userId(taskExecutionContext.getExecutorId())
                        .build();
        subWorkflowControlClient.triggerFromFailureTasks(recoverFailureTasksRequest);
        return subWorkflowLogicTaskRuntimeContext;
    }

    private SubWorkflowLogicTaskRuntimeContext recoverFromSuspendTasks() {
        final SubWorkflowControlClient subWorkflowControlClient =
                applicationContext.getBean(SubWorkflowControlClient.class);
        if (subWorkflowLogicTaskRuntimeContext == null) {
            log.info("The task: {} is recover from suspend but runtimeContext is null will trigger again",
                    taskExecutionContext.getTaskName());
            return triggerNewSubWorkflow();
        }
        final WorkflowInstanceRecoverSuspendTasksRequest recoverSuspendTasksRequest =
                WorkflowInstanceRecoverSuspendTasksRequest.builder()
                        .workflowInstanceId(subWorkflowLogicTaskRuntimeContext.getSubWorkflowInstanceId())
                        .userId(taskExecutionContext.getExecutorId())
                        .build();
        subWorkflowControlClient.triggerFromSuspendTasks(recoverSuspendTasksRequest);
        return subWorkflowLogicTaskRuntimeContext;
    }

    private SubWorkflowLogicTaskRuntimeContext triggerNewSubWorkflow() {
        final WorkflowInstance workflowInstance = workflowExecution.getWorkflowInstance();

        final WorkflowDefinition subWorkflowDefinition = applicationContext.getBean(WorkflowDefinitionDao.class)
                .queryByCode(taskParameters.getWorkflowDefinitionCode())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Cannot find the sub workflow definition: " + taskParameters.getWorkflowDefinitionCode()));

        final ICommandParam commandParam =
                JSONUtils.parseObject(workflowInstance.getCommandParam(), ICommandParam.class);

        final List<Property> paramList = mergeParams(asList(
                new ArrayList<>(deserializeVarPool(workflowInstance.getGlobalParams())),
                commandParam.getCommandParams(),
                new ArrayList<>(deserializeVarPool(workflowInstance.getVarPool()))));

        final WorkflowManualTriggerRequest workflowManualTriggerRequest = WorkflowManualTriggerRequest.builder()
                .userId(taskExecutionContext.getExecutorId())
                .workflowDefinitionCode(subWorkflowDefinition.getCode())
                .workflowDefinitionVersion(subWorkflowDefinition.getVersion())
                .failureStrategy(workflowInstance.getFailureStrategy())
                .warningType(workflowInstance.getWarningType())
                .warningGroupId(workflowInstance.getWarningGroupId())
                .workflowInstancePriority(workflowInstance.getWorkflowInstancePriority())
                .workerGroup(workflowInstance.getWorkerGroup())
                .tenantCode(workflowInstance.getTenantCode())
                .environmentCode(workflowInstance.getEnvironmentCode())
                .scheduleTime(workflowInstance.getScheduleTime())
                .timeZone(commandParam.getTimeZone())
                .startParamList(paramList)
                .dryRun(Flag.of(workflowInstance.getDryRun()))
                .build();
        final Integer subWorkflowInstanceId = applicationContext
                .getBean(SubWorkflowControlClient.class)
                .triggerSubWorkflow(workflowManualTriggerRequest);
        return SubWorkflowLogicTaskRuntimeContext.of(subWorkflowInstanceId);
    }

    private List<Property> mergeParams(List<List<Property>> params) {
        if (CollectionUtils.isEmpty(params)) {
            return Collections.emptyList();
        }
        if (params.size() == 1) {
            return params.get(0);
        }
        Map<String, Property> result = new HashMap<>();
        for (List<Property> param : params) {
            if (CollectionUtils.isEmpty(param)) {
                continue;
            }
            for (Property property : param) {
                result.put(property.getProp(), property);
            }
        }
        return new ArrayList<>(result.values());
    }

    private void upsertSubWorkflowRelation(final SubWorkflowLogicTaskRuntimeContext runtimeContext) {
        final WorkflowInstanceMapDao workflowInstanceMapDao = applicationContext.getBean(WorkflowInstanceMapDao.class);
        WorkflowInstanceRelation workflowInstanceRelation = workflowInstanceMapDao.queryWorkflowMapByParent(
                taskExecutionContext.getWorkflowInstanceId(),
                taskExecutionContext.getTaskInstanceId());
        if (workflowInstanceRelation == null) {
            workflowInstanceRelation = WorkflowInstanceRelation.builder()
                    .parentWorkflowInstanceId(taskExecutionContext.getWorkflowInstanceId())
                    .parentTaskInstanceId(taskExecutionContext.getTaskInstanceId())
                    .workflowInstanceId(runtimeContext.getSubWorkflowInstanceId())
                    .build();
            workflowInstanceMapDao.insert(workflowInstanceRelation);
        } else {
            workflowInstanceRelation
                    .setWorkflowInstanceId(runtimeContext.getSubWorkflowInstanceId());
            workflowInstanceMapDao.updateById(workflowInstanceRelation);
        }
    }
}
