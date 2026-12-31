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

package org.apache.dolphinscheduler.server.master.engine.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionTypeEnum;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.server.master.engine.ITaskGroupCoordinator;
import org.apache.dolphinscheduler.server.master.engine.WorkflowCacheRepository;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBus;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBusCoordinator;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.client.TaskExecutorClient;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskFailedLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskKillLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskRetryLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.handler.TaskFailedLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.handler.TaskRetryLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.handler.TaskTimeoutLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.ITaskStateAction;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.TaskFailureStateAction;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.TaskRunningStateAction;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.event.WorkflowFailedLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.event.WorkflowFinalizeLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.event.WorkflowSucceedLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.event.WorkflowTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.handler.WorkflowFailedLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.handler.WorkflowFinalizeLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.handler.WorkflowSucceedLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.handler.WorkflowTimeoutLifecycleEventHandler;
import org.apache.dolphinscheduler.server.master.engine.workflow.statemachine.IWorkflowStateAction;
import org.apache.dolphinscheduler.server.master.engine.workflow.statemachine.WorkflowFailedStateAction;
import org.apache.dolphinscheduler.server.master.engine.workflow.statemachine.WorkflowRunningStateAction;
import org.apache.dolphinscheduler.server.master.engine.workflow.statemachine.WorkflowSuccessStateAction;
import org.apache.dolphinscheduler.service.alert.AlertContextBuilder;
import org.apache.dolphinscheduler.service.alert.AlertContextProperties;
import org.apache.dolphinscheduler.service.alert.AlertRuleEvaluator;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

class AlertLifecycleIntegrationTest {

    private final WorkflowInstance workflow = new WorkflowInstance();
    private final TaskInstance task = new TaskInstance();
    private final IWorkflowExecution execution = mock(IWorkflowExecution.class, Mockito.RETURNS_DEEP_STUBS);
    private final ITaskExecution taskExecution = mock(ITaskExecution.class);
    private final IWorkflowExecutionGraph graph = mock(IWorkflowExecutionGraph.class);
    private final WorkflowEventBus bus = mock(WorkflowEventBus.class);
    private final List<Alert> persisted = new ArrayList<>();
    private final WorkflowAlertManager manager;

    AlertLifecycleIntegrationTest() {
        workflow.setId(30);
        workflow.setProjectCode(10L);
        workflow.setWorkflowDefinitionCode(20L);
        workflow.setWorkflowDefinitionVersion(1);
        workflow.setName("Workflow");
        workflow.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);
        workflow.setIsSubWorkflow(Flag.NO);
        workflow.setWarningGroupId(null);
        task.setId(40);
        task.setTaskCode(50L);
        task.setWorkflowInstanceId(30);
        task.setName("Task");
        task.setState(TaskExecutionStatus.RUNNING_EXECUTION);
        task.setRetryTimes(0);
        task.setMaxRetryTimes(2);
        task.setStartTime(new Date(1000));
        when(execution.getWorkflowInstance()).thenReturn(workflow);
        when(execution.getState()).thenAnswer(call -> workflow.getState());
        when(execution.getWorkflowExecutionGraph()).thenReturn(graph);
        when(execution.getWorkflowEventBus()).thenReturn(bus);
        when(execution.getWorkflowExecuteContext().getWorkflowInstance()).thenReturn(workflow);
        when(execution.getWorkflowExecuteContext().getWorkflowExecutionGraph()).thenReturn(graph);
        when(execution.getWorkflowExecuteContext().getWorkflowEventBus()).thenReturn(bus);
        when(taskExecution.getTaskInstance()).thenReturn(task);
        when(taskExecution.getWorkflowInstance()).thenReturn(workflow);
        when(taskExecution.getWorkflowEventBus()).thenReturn(bus);
        when(taskExecution.getWorkflowExecutionGraph()).thenReturn(graph);
        ProjectDao projects = mock(ProjectDao.class);
        Project project = new Project();
        project.setName("Project");
        when(projects.queryByCode(10L)).thenReturn(project);
        AlertContextBuilder builder = new AlertContextBuilder(new AlertContextProperties(), projects,
                mock(WorkflowDefinitionLogDao.class), mock(UserDao.class), mock(TaskDefinitionLogDao.class));
        AlertRuleDao rules = mock(AlertRuleDao.class);
        AlertRule rule = new AlertRule();
        rule.setId(1);
        rule.setRuleName("All lifecycle events");
        rule.setScopeType(AlertRuleScopeType.GLOBAL);
        rule.setEnabled(true);
        rule.setSeverity(AlertSeverity.WARNING);
        rule.setAlertGroupId(2);
        rule.setEventTypes(
                "[\"WORKFLOW_INSTANCE_FAILURE\",\"WORKFLOW_INSTANCE_SUCCESS\",\"WORKFLOW_INSTANCE_TIMEOUT\",\"TASK_FAILURE\",\"TASK_RETRY\",\"TASK_TIMEOUT\"]");
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        AlertDao alerts = mock(AlertDao.class);
        when(alerts.addAlert(any())).thenAnswer(call -> {
            Alert alert = call.getArgument(0);
            persisted.add(alert);
            return 1;
        });
        manager =
                new WorkflowAlertManager(builder, new AlertRuleEvaluator(rules, alerts, new AlertContextProperties()));
    }

    @Test
    void workflowSuccessAndFailureHandlersReachFinalizationAndPersistSnapshots() {
        for (boolean success : new boolean[]{false, true}) {
            workflow.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);
            WorkflowRunningStateAction running = new WorkflowRunningStateAction();
            TransactionTemplate transaction = mock(TransactionTemplate.class);
            when(transaction.execute(any()))
                    .thenAnswer(call -> ((TransactionCallback<?>) call.getArgument(0)).doInTransaction(null));
            ReflectionTestUtils.setField(running, "transactionTemplate", transaction);
            ReflectionTestUtils.setField(running, "workflowInstanceDao", mock(WorkflowInstanceDao.class));
            WorkflowDefinition definition = new WorkflowDefinition();
            definition.setExecutionType(WorkflowExecutionTypeEnum.PARALLEL);
            when(execution.getWorkflowExecuteContext().getWorkflowDefinition()).thenReturn(definition);
            when(graph.isAllTaskExecutionChainSuccess()).thenReturn(true);
            when(graph.isExistFailureTaskExecutionChain()).thenReturn(true);
            if (success) {
                new WorkflowSucceedLifecycleEventHandler().handle(running, execution,
                        mock(WorkflowSucceedLifecycleEvent.class));
            } else {
                new WorkflowFailedLifecycleEventHandler().handle(running, execution,
                        mock(WorkflowFailedLifecycleEvent.class));
            }
            IWorkflowStateAction finished =
                    success ? new WorkflowSuccessStateAction() : new WorkflowFailedStateAction();
            ReflectionTestUtils.setField(finished, "workflowAlertManager", manager);
            ReflectionTestUtils.setField(finished, "workflowCacheRepository", mock(WorkflowCacheRepository.class));
            ReflectionTestUtils.setField(finished, "workflowEventBusCoordinator",
                    mock(WorkflowEventBusCoordinator.class));
            new WorkflowFinalizeLifecycleEventHandler().handle(finished, execution,
                    WorkflowFinalizeLifecycleEvent.of(execution));
        }
        assertEquals(2, persisted.size());
        assertEquals(AlertType.WORKFLOW_INSTANCE_FAILURE, persisted.get(0).getAlertType());
        assertEquals(AlertType.WORKFLOW_INSTANCE_SUCCESS, persisted.get(1).getAlertType());
        assertEquals("FAILURE",
                JSONUtils.parseObject(persisted.get(0).getEventContext(), Map.class).get("workflowExecutionStatus"));
        assertNotNull(workflow.getEndTime());
    }

    @Test
    void taskFailureAndRetryHandlersSnapshotTheAcceptedStateAndUpcomingAttempt() {
        TaskRunningStateAction running = new TaskRunningStateAction();
        ReflectionTestUtils.setField(running, "taskGroupCoordinator", mock(ITaskGroupCoordinator.class));
        TaskInstanceDao tasks = mock(TaskInstanceDao.class);
        when(tasks.updateById(any())).thenReturn(true);
        ReflectionTestUtils.setField(running, "taskInstanceDao", tasks);
        ReflectionTestUtils.setField(running, "workflowAlertManager", manager);
        when(taskExecution.isTaskInstanceCanRetry()).thenReturn(true);
        TaskFailedLifecycleEvent failed =
                TaskFailedLifecycleEvent.builder().taskExecution(taskExecution).endTime(new Date(61000)).build();
        new TaskFailedLifecycleEventHandler(mock(TaskExecutorClient.class)).handle(running, execution, taskExecution,
                failed);
        TaskFailureStateAction failure = new TaskFailureStateAction();
        ReflectionTestUtils.setField(failure, "workflowAlertManager", manager);
        new TaskRetryLifecycleEventHandler().handle(failure, execution, taskExecution,
                mock(TaskRetryLifecycleEvent.class));
        assertEquals(2, persisted.size());
        assertEquals(AlertType.TASK_FAILURE, persisted.get(0).getAlertType());
        assertEquals(AlertType.TASK_RETRY, persisted.get(1).getAlertType());
        Map snapshot = JSONUtils.parseObject(persisted.get(0).getEventContext(), Map.class);
        assertEquals("FAILURE", snapshot.get("taskState"));
        assertEquals("FAILURE", snapshot.get("taskExecutionStatus"));
        assertEquals(snapshot.get("taskCode"), snapshot.get("taskDefinitionCode"));
        assertEquals(snapshot.get("taskName"), snapshot.get("taskInstanceName"));
        assertEquals(snapshot.get("duration"), snapshot.get("taskDuration"));
        assertEquals(60, snapshot.get("duration"));
        assertEquals(1, JSONUtils.parseObject(persisted.get(1).getEventContext(), Map.class).get("retryTimes"));
        verify(taskExecution).retry();
    }

    @Test
    void workflowAndTaskTimeoutsUseRulesWithNoInlineWarningGroupAndKeepKillStrategy() {
        new WorkflowTimeoutLifecycleEventHandler(manager).handle(mock(IWorkflowStateAction.class), execution,
                mock(WorkflowTimeoutLifecycleEvent.class));
        when(graph.isTaskExecutionActive(taskExecution)).thenReturn(true);
        TaskTimeoutLifecycleEvent timeout = mock(TaskTimeoutLifecycleEvent.class);
        when(timeout.getTimeoutStrategy()).thenReturn(TaskTimeoutStrategy.FAILED);
        new TaskTimeoutLifecycleEventHandler(manager).handle(mock(ITaskStateAction.class), execution, taskExecution,
                timeout);
        assertEquals(2, persisted.size());
        assertEquals(AlertType.WORKFLOW_INSTANCE_TIMEOUT, persisted.get(0).getAlertType());
        assertEquals(AlertType.TASK_TIMEOUT, persisted.get(1).getAlertType());
        verify(bus).publish(any(TaskKillLifecycleEvent.class));
    }

    @Test
    void timeoutTerminationIsPublishedBeforeAnAlertPersistenceFailureEscapes() {
        WorkflowAlertManager failing = org.mockito.Mockito.spy(manager);
        org.mockito.Mockito.doThrow(new IllegalStateException("alert database failure"))
                .when(failing).sendTaskTimeoutAlert(workflow, task);
        when(graph.isTaskExecutionActive(taskExecution)).thenReturn(true);
        TaskTimeoutLifecycleEvent timeout = mock(TaskTimeoutLifecycleEvent.class);
        when(timeout.getTimeoutStrategy()).thenReturn(TaskTimeoutStrategy.WARNFAILED);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> new TaskTimeoutLifecycleEventHandler(failing).handle(mock(ITaskStateAction.class), execution,
                        taskExecution, timeout));
        verify(bus).publish(any(TaskKillLifecycleEvent.class));
    }
}
