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

package org.apache.dolphinscheduler.server.master.engine.task.lifecycle.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.server.master.config.MasterConfig;
import org.apache.dolphinscheduler.server.master.config.MasterServerLoadProtectionConfig;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBus;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskStartLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.ITaskStateAction;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.TaskStateActionFactory;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskStartLifecycleEventHandlerTest {

    private static final int TASK_TIMEOUT_MINUTES = 2;

    private static final int SYSTEM_TIMEOUT_MINUTES = 5;

    private static final int WARNING_GROUP_ID = 1;

    @Mock
    private MasterConfig masterConfig;

    @Mock
    private TaskStateActionFactory taskStateActionFactory;

    @Mock
    private ITaskStateAction taskStateAction;

    @Mock
    private WorkflowAlertManager workflowAlertManager;

    @Mock
    private IWorkflowExecution workflowExecution;

    @Mock
    private IWorkflowExecutionGraph workflowExecutionGraph;

    @Mock
    private ITaskExecution taskExecution;

    @Mock
    private WorkflowEventBus workflowEventBus;

    @InjectMocks
    private TaskStartLifecycleEventHandler taskStartLifecycleEventHandler;

    private TaskDefinition taskDefinition;

    private MasterServerLoadProtectionConfig loadProtectionConfig;

    @BeforeEach
    void setUp() {
        taskDefinition = new TaskDefinition();
        taskDefinition.setName("timeout_task");
        taskDefinition.setTimeout(TASK_TIMEOUT_MINUTES);
        taskDefinition.setTimeoutNotifyStrategy(TaskTimeoutStrategy.WARN);

        loadProtectionConfig = new MasterServerLoadProtectionConfig();
        loadProtectionConfig.setMaxTaskInstanceRuntime(Duration.ofDays(0));

        lenient().when(masterConfig.getServerLoadProtection()).thenReturn(loadProtectionConfig);
        lenient().when(taskExecution.getTaskDefinition()).thenReturn(taskDefinition);
        lenient().when(taskExecution.getWorkflowEventBus()).thenReturn(workflowEventBus);
        lenient().when(taskExecution.getName()).thenReturn("timeout_task");
        lenient().when(taskStateActionFactory.getTaskStateAction(any())).thenReturn(taskStateAction);
    }

    @Test
    @DisplayName("Test WORKFLOW_TRIGGER registers timeout once and RETRY does not trigger duplicate WARN alerts")
    void testRetryDoesNotRegisterDuplicateTimeoutOrDuplicateWarnAlerts() {
        final Date firstSubmitTime = new Date();
        final TaskInstance firstAttempt = createTaskInstance(1, TaskExecutionStatus.SUBMITTED_SUCCESS, firstSubmitTime,
                firstSubmitTime);
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(firstAttempt);

        final TaskStartLifecycleEvent triggerEvent =
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER);
        taskStartLifecycleEventHandler.handle(workflowExecution, triggerEvent);

        // Retry replaces TaskInstance with a new submitTime while preserving firstSubmitTime.
        final TaskInstance retriedAttempt = createTaskInstance(2, TaskExecutionStatus.SUBMITTED_SUCCESS,
                firstSubmitTime, new Date(firstSubmitTime.getTime() + TimeUnit.SECONDS.toMillis(30)));
        when(taskExecution.getTaskInstance()).thenReturn(retriedAttempt);

        final TaskStartLifecycleEvent retryEvent =
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.RETRY);
        taskStartLifecycleEventHandler.handle(workflowExecution, retryEvent);

        final ArgumentCaptor<TaskTimeoutLifecycleEvent> timeoutCaptor =
                ArgumentCaptor.forClass(TaskTimeoutLifecycleEvent.class);
        verify(workflowEventBus, times(1)).publish(timeoutCaptor.capture());

        // Deliver all scheduled timeout events to TaskTimeoutLifecycleEventHandler while the retried attempt is active.
        final WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setWarningGroupId(WARNING_GROUP_ID);
        when(workflowExecution.getWorkflowExecutionGraph()).thenReturn(workflowExecutionGraph);
        when(workflowExecutionGraph.isTaskExecutionActive(taskExecution)).thenReturn(true);
        when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        when(taskExecution.getWorkflowInstance()).thenReturn(workflowInstance);

        final TaskTimeoutLifecycleEventHandler timeoutHandler =
                new TaskTimeoutLifecycleEventHandler(workflowAlertManager);
        final List<TaskTimeoutLifecycleEvent> publishedEvents = timeoutCaptor.getAllValues();
        for (TaskTimeoutLifecycleEvent event : publishedEvents) {
            timeoutHandler.handle(null, workflowExecution, taskExecution, event);
        }

        verify(workflowAlertManager, times(1)).sendTaskTimeoutAlert(workflowInstance, retriedAttempt);
    }

    @Test
    @DisplayName("Test FAILOVER start event skips registering a duplicate timeout event")
    void testFailoverSkipsDuplicateTimeoutRegistration() {
        final Date firstSubmitTime = new Date();
        final TaskInstance failedOverAttempt = createTaskInstance(2, TaskExecutionStatus.SUBMITTED_SUCCESS,
                firstSubmitTime, new Date());
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(failedOverAttempt);

        final TaskStartLifecycleEvent failoverEvent =
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.FAILOVER);
        taskStartLifecycleEventHandler.handle(workflowExecution, failoverEvent);

        verify(workflowEventBus, never()).publish(any(TaskTimeoutLifecycleEvent.class));
        verify(taskStateAction).onStartEvent(workflowExecution, taskExecution, failoverEvent);
    }

    @Test
    @DisplayName("Test user and system timeouts are both registered once on WORKFLOW_TRIGGER and skipped on RETRY/FAILOVER")
    void testUserAndSystemTimeoutsRegisteredOnceAndRestoredOnMasterFailover() {
        loadProtectionConfig.setMaxTaskInstanceRuntime(Duration.ofMinutes(SYSTEM_TIMEOUT_MINUTES));

        final long before = System.currentTimeMillis();
        final Date firstSubmitTime = new Date(before - TimeUnit.SECONDS.toMillis(90));
        final TaskInstance recoveredTaskInstance = createTaskInstance(2, TaskExecutionStatus.RUNNING_EXECUTION,
                firstSubmitTime, new Date(before - TimeUnit.SECONDS.toMillis(10)));
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(recoveredTaskInstance);

        taskStartLifecycleEventHandler.handle(workflowExecution,
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER));
        final long after = System.currentTimeMillis();

        taskStartLifecycleEventHandler.handle(workflowExecution,
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.RETRY));
        taskStartLifecycleEventHandler.handle(workflowExecution,
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.FAILOVER));

        final ArgumentCaptor<TaskTimeoutLifecycleEvent> timeoutCaptor =
                ArgumentCaptor.forClass(TaskTimeoutLifecycleEvent.class);
        verify(workflowEventBus, times(2)).publish(timeoutCaptor.capture());

        final List<TaskTimeoutLifecycleEvent> events = timeoutCaptor.getAllValues();
        assertEquals(TaskTimeoutStrategy.WARN, events.get(0).getTimeoutStrategy());
        assertEquals(TaskTimeoutStrategy.FAILED, events.get(1).getTimeoutStrategy());

        final long userDeadline = firstSubmitTime.getTime() + TimeUnit.MINUTES.toMillis(TASK_TIMEOUT_MINUTES);
        final long userRemaining = events.get(0).getDelay(TimeUnit.MILLISECONDS);
        assertTrue(userRemaining >= Math.max(0L, userDeadline - after) - 500L
                && userRemaining <= Math.max(0L, userDeadline - before) + 500L,
                "Unexpected user timeout remaining delay: " + userRemaining + "ms");

        final long systemDeadline = firstSubmitTime.getTime() + TimeUnit.MINUTES.toMillis(SYSTEM_TIMEOUT_MINUTES);
        final long systemRemaining = events.get(1).getDelay(TimeUnit.MILLISECONDS);
        assertTrue(systemRemaining >= Math.max(0L, systemDeadline - after) - 500L
                && systemRemaining <= Math.max(0L, systemDeadline - before) + 500L,
                "Unexpected system timeout remaining delay: " + systemRemaining + "ms");
    }

    @Test
    @DisplayName("Test Master failover rebuild uses WORKFLOW_TRIGGER to restore remaining timeout from firstSubmitTime")
    void testMasterFailoverRestoresRemainingTimeoutFromFirstSubmitTime() {
        final long before = System.currentTimeMillis();
        // Task was first submitted 90s ago with a 2-minute timeout, so ~30s remain after Master failover.
        final Date firstSubmitTime = new Date(before - TimeUnit.SECONDS.toMillis(90));
        final Date latestSubmitTime = new Date(before - TimeUnit.SECONDS.toMillis(10));
        final TaskInstance recoveredTaskInstance = createTaskInstance(2, TaskExecutionStatus.RUNNING_EXECUTION,
                firstSubmitTime, latestSubmitTime);
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(recoveredTaskInstance);

        final TaskStartLifecycleEvent failoverRebuildTrigger =
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER);
        taskStartLifecycleEventHandler.handle(workflowExecution, failoverRebuildTrigger);
        final long after = System.currentTimeMillis();

        final ArgumentCaptor<TaskTimeoutLifecycleEvent> timeoutCaptor =
                ArgumentCaptor.forClass(TaskTimeoutLifecycleEvent.class);
        verify(workflowEventBus, times(1)).publish(timeoutCaptor.capture());

        final long deadline = firstSubmitTime.getTime() + TimeUnit.MINUTES.toMillis(TASK_TIMEOUT_MINUTES);
        final long remainingMillis = timeoutCaptor.getValue().getDelay(TimeUnit.MILLISECONDS);
        assertTrue(remainingMillis >= Math.max(0L, deadline - after) - 500L
                && remainingMillis <= Math.max(0L, deadline - before) + 500L,
                "Expected remaining timeout around 30s after Master failover, but got " + remainingMillis + "ms");
    }

    @Test
    @DisplayName("Test Master failover rebuild clamps already-expired timeout to zero delay")
    void testMasterFailoverClampsExpiredTimeoutToZero() {
        final long now = System.currentTimeMillis();
        // Task was first submitted 5 minutes ago with a 2-minute timeout, so deadline already passed.
        final Date firstSubmitTime = new Date(now - TimeUnit.MINUTES.toMillis(5));
        final TaskInstance recoveredTaskInstance = createTaskInstance(2, TaskExecutionStatus.RUNNING_EXECUTION,
                firstSubmitTime, new Date(now - TimeUnit.SECONDS.toMillis(10)));
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(recoveredTaskInstance);

        final TaskStartLifecycleEvent failoverRebuildTrigger =
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER);
        taskStartLifecycleEventHandler.handle(workflowExecution, failoverRebuildTrigger);

        final ArgumentCaptor<TaskTimeoutLifecycleEvent> timeoutCaptor =
                ArgumentCaptor.forClass(TaskTimeoutLifecycleEvent.class);
        verify(workflowEventBus, times(1)).publish(timeoutCaptor.capture());

        assertTrue(timeoutCaptor.getValue().getDelay(TimeUnit.MILLISECONDS) <= 0L);
        assertTrue(timeoutCaptor.getValue().toString().contains("timeout=0}"));
    }

    @ParameterizedTest
    @EnumSource(value = TaskExecutionStatus.class, names = {"SUCCESS", "FORCED_SUCCESS", "PAUSE", "KILL",
            "NEED_FAULT_TOLERANCE"})
    @DisplayName("Test Master failover WORKFLOW_TRIGGER skips timeout registration for historical terminal states")
    void testWorkflowTriggerSkipsTimeoutForTerminalStates(final TaskExecutionStatus terminalState) {
        final Date expiredFirstSubmitTime = new Date(System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(10));
        final TaskInstance completedTask = createTaskInstance(1, terminalState,
                expiredFirstSubmitTime, expiredFirstSubmitTime);
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(completedTask);

        final TaskStartLifecycleEvent triggerEvent =
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER);
        taskStartLifecycleEventHandler.handle(workflowExecution, triggerEvent);

        verify(workflowEventBus, never()).publish(any(TaskTimeoutLifecycleEvent.class));
        verify(taskStateAction).onStartEvent(workflowExecution, taskExecution, triggerEvent);
    }

    @Test
    @DisplayName("Test Master failover WORKFLOW_TRIGGER skips timeout for exhausted FAILURE but restores it for retryable FAILURE")
    void testWorkflowTriggerHandlesExhaustedAndRetryableFailure() {
        final Date firstSubmitTime = new Date(System.currentTimeMillis() - TimeUnit.SECONDS.toMillis(30));
        final TaskInstance failedTask = createTaskInstance(1, TaskExecutionStatus.FAILURE,
                firstSubmitTime, firstSubmitTime);
        when(taskExecution.isTaskInstanceInitialized()).thenReturn(true);
        when(taskExecution.getTaskInstance()).thenReturn(failedTask);

        when(taskExecution.isTaskInstanceCanRetry()).thenReturn(false);
        taskStartLifecycleEventHandler.handle(workflowExecution,
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER));
        verify(workflowEventBus, never()).publish(any(TaskTimeoutLifecycleEvent.class));

        when(taskExecution.isTaskInstanceCanRetry()).thenReturn(true);
        taskStartLifecycleEventHandler.handle(workflowExecution,
                TaskStartLifecycleEvent.of(taskExecution, TaskStartLifecycleEvent.EventReason.WORKFLOW_TRIGGER));
        verify(workflowEventBus, times(1)).publish(any(TaskTimeoutLifecycleEvent.class));
    }

    private TaskInstance createTaskInstance(final int id,
                                            final TaskExecutionStatus state,
                                            final Date firstSubmitTime,
                                            final Date submitTime) {
        final TaskInstance taskInstance = new TaskInstance();
        taskInstance.setId(id);
        taskInstance.setState(state);
        taskInstance.setFirstSubmitTime(firstSubmitTime);
        taskInstance.setSubmitTime(submitTime);
        return taskInstance;
    }
}
