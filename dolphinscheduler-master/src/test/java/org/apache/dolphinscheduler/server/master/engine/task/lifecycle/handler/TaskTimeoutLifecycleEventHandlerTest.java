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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBus;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskKillLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskTimeoutLifecycleEventHandlerTest {

    private static final int FIRST_TASK_INSTANCE_ID = 1;

    private static final int RETRIED_TASK_INSTANCE_ID = 2;

    private static final int TASK_TIMEOUT_MINUTES = 5;

    private static final int WARNING_GROUP_ID = 1;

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

    private WorkflowInstance workflowInstance;

    private TaskTimeoutLifecycleEventHandler taskTimeoutLifecycleEventHandler;

    @BeforeEach
    void setUp() {
        taskTimeoutLifecycleEventHandler = new TaskTimeoutLifecycleEventHandler(workflowAlertManager);
        workflowInstance = new WorkflowInstance();
        workflowInstance.setWarningGroupId(WARNING_GROUP_ID);
    }

    @Test
    @DisplayName("Test timeout deadline from firstSubmitTime still kills an active retried task instance")
    void testTimeoutEventStillKillsActiveRetriedTaskInstance() {
        final Date firstSubmitTime = new Date();
        final TaskInstance firstTaskInstance = createRunningTaskInstance(FIRST_TASK_INSTANCE_ID, firstSubmitTime);
        when(taskExecution.getTaskInstance()).thenReturn(firstTaskInstance);
        final TaskTimeoutLifecycleEvent timeoutEvent =
                TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.FAILED, TASK_TIMEOUT_MINUTES);

        final TaskInstance retriedTaskInstance = createRunningTaskInstance(RETRIED_TASK_INSTANCE_ID, firstSubmitTime);
        lenient().when(taskExecution.getTaskInstance()).thenReturn(retriedTaskInstance);
        stubActiveTaskExecution();

        taskTimeoutLifecycleEventHandler.handle(null, workflowExecution, taskExecution, timeoutEvent);

        verify(workflowEventBus).publish(any(TaskKillLifecycleEvent.class));
        verifyNoInteractions(workflowAlertManager);
    }

    @Test
    @DisplayName("Test WARN timeout event sends an alert for the active task instance")
    void testWarnTimeoutEventSendsAlert() {
        final TaskInstance currentTaskInstance = createRunningTaskInstance(FIRST_TASK_INSTANCE_ID, new Date());
        when(taskExecution.getTaskInstance()).thenReturn(currentTaskInstance);
        final TaskTimeoutLifecycleEvent timeoutEvent =
                TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.WARN, TASK_TIMEOUT_MINUTES);
        stubActiveTaskExecution();

        taskTimeoutLifecycleEventHandler.handle(null, workflowExecution, taskExecution, timeoutEvent);

        verify(workflowAlertManager).sendTaskTimeoutAlert(workflowInstance, currentTaskInstance);
        verify(workflowEventBus, never()).publish(any(TaskKillLifecycleEvent.class));
    }

    @Test
    @DisplayName("Test WARNFAILED timeout event kills the task and sends an alert")
    void testWarnFailedTimeoutEventKillsTaskAndSendsAlert() {
        final TaskInstance currentTaskInstance = createRunningTaskInstance(FIRST_TASK_INSTANCE_ID, new Date());
        when(taskExecution.getTaskInstance()).thenReturn(currentTaskInstance);
        final TaskTimeoutLifecycleEvent timeoutEvent =
                TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.WARNFAILED, TASK_TIMEOUT_MINUTES);
        stubActiveTaskExecution();

        taskTimeoutLifecycleEventHandler.handle(null, workflowExecution, taskExecution, timeoutEvent);

        verify(workflowEventBus).publish(any(TaskKillLifecycleEvent.class));
        verify(workflowAlertManager).sendTaskTimeoutAlert(workflowInstance, currentTaskInstance);
    }

    @Test
    @DisplayName("Test timeout event is ignored when the task is not active")
    void testTimeoutEventIsIgnoredWhenTaskIsNotActive() {
        final TaskInstance currentTaskInstance = createRunningTaskInstance(FIRST_TASK_INSTANCE_ID, new Date());
        when(taskExecution.getTaskInstance()).thenReturn(currentTaskInstance);
        final TaskTimeoutLifecycleEvent timeoutEvent =
                TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.FAILED, TASK_TIMEOUT_MINUTES);

        when(workflowExecution.getWorkflowExecutionGraph()).thenReturn(workflowExecutionGraph);
        when(workflowExecutionGraph.isTaskExecutionActive(taskExecution)).thenReturn(false);

        taskTimeoutLifecycleEventHandler.handle(null, workflowExecution, taskExecution, timeoutEvent);

        verify(workflowEventBus, never()).publish(any(TaskKillLifecycleEvent.class));
        verifyNoInteractions(workflowAlertManager);
    }

    @Test
    @DisplayName("Test timeout event computes remaining delay from firstSubmitTime and formats class name in toString")
    void testTimeoutEventUsesRemainingDelayFromFirstSubmitTimeAndFormatsToString() {
        final Date firstSubmitTime = new Date(System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(2));
        final TaskInstance currentTaskInstance = createRunningTaskInstance(FIRST_TASK_INSTANCE_ID, firstSubmitTime);
        when(taskExecution.getTaskInstance()).thenReturn(currentTaskInstance);
        when(taskExecution.getName()).thenReturn("sample_task");

        final TaskTimeoutLifecycleEvent timeoutEvent =
                TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.FAILED, TASK_TIMEOUT_MINUTES);

        final long delayMillis = timeoutEvent.getDelay(TimeUnit.MILLISECONDS);
        assertTrue(delayMillis > TimeUnit.MINUTES.toMillis(2) + TimeUnit.SECONDS.toMillis(50)
                && delayMillis <= TimeUnit.MINUTES.toMillis(3) + 1000L,
                "Expected remaining delay around 3 minutes, but got " + delayMillis + "ms");
        assertTrue(timeoutEvent.toString().startsWith("TaskTimeoutLifecycleEvent{task=sample_task, timeout="));
    }

    @Test
    @DisplayName("Test timeout event clamps expired deadline to zero delay")
    void testTimeoutEventClampsExpiredDeadlineToZero() {
        final Date firstSubmitTime = new Date(System.currentTimeMillis() - TimeUnit.MINUTES.toMillis(10));
        final TaskInstance currentTaskInstance = createRunningTaskInstance(FIRST_TASK_INSTANCE_ID, firstSubmitTime);
        when(taskExecution.getTaskInstance()).thenReturn(currentTaskInstance);

        final TaskTimeoutLifecycleEvent timeoutEvent =
                TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.FAILED, TASK_TIMEOUT_MINUTES);

        assertTrue(timeoutEvent.getDelay(TimeUnit.MILLISECONDS) <= 0L);
        assertTrue(timeoutEvent.toString().contains("timeout=0}"));
    }

    @Test
    @DisplayName("Test creating a timeout event fails when the task instance or firstSubmitTime is null")
    void testCreateTimeoutEventFailsWhenTaskInstanceOrFirstSubmitTimeIsNull() {
        when(taskExecution.getTaskInstance()).thenReturn(null);
        assertThrows(IllegalStateException.class,
                () -> TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.FAILED, TASK_TIMEOUT_MINUTES));

        final TaskInstance withoutFirstSubmitTime = new TaskInstance();
        withoutFirstSubmitTime.setId(FIRST_TASK_INSTANCE_ID);
        when(taskExecution.getTaskInstance()).thenReturn(withoutFirstSubmitTime);
        assertThrows(IllegalStateException.class,
                () -> TaskTimeoutLifecycleEvent.of(taskExecution, TaskTimeoutStrategy.FAILED, TASK_TIMEOUT_MINUTES));
    }

    private void stubActiveTaskExecution() {
        when(workflowExecution.getWorkflowExecutionGraph()).thenReturn(workflowExecutionGraph);
        when(workflowExecutionGraph.isTaskExecutionActive(taskExecution)).thenReturn(true);
        lenient().when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        lenient().when(taskExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        lenient().when(taskExecution.getWorkflowEventBus()).thenReturn(workflowEventBus);
    }

    private TaskInstance createRunningTaskInstance(final int taskInstanceId, final Date firstSubmitTime) {
        final TaskInstance taskInstance = new TaskInstance();
        taskInstance.setId(taskInstanceId);
        taskInstance.setState(TaskExecutionStatus.RUNNING_EXECUTION);
        taskInstance.setFirstSubmitTime(firstSubmitTime);
        taskInstance.setSubmitTime(new Date());
        return taskInstance;
    }
}
