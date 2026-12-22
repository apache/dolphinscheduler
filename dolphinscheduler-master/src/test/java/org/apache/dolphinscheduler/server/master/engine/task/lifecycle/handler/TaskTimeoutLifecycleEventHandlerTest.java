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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBus;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskKillLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.ITaskStateAction;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskTimeoutLifecycleEventHandlerTest {

    @Mock
    private WorkflowAlertManager workflowAlertManager;
    @Mock
    private ITaskStateAction taskStateAction;
    @Mock
    private IWorkflowExecution workflowExecution;
    @Mock
    private IWorkflowExecutionGraph workflowExecutionGraph;
    @Mock
    private ITaskExecution taskExecution;
    @Mock
    private WorkflowEventBus workflowEventBus;
    @Mock
    private TaskTimeoutLifecycleEvent event;

    private TaskTimeoutLifecycleEventHandler handler;

    @BeforeEach
    void setUp() {
        handler = new TaskTimeoutLifecycleEventHandler(workflowAlertManager);
        when(workflowExecution.getWorkflowExecutionGraph()).thenReturn(workflowExecutionGraph);
        when(workflowExecutionGraph.isTaskExecutionActive(taskExecution)).thenReturn(true);
        when(taskExecution.getName()).thenReturn("task-timeout");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void warnSkipsAlertWhenWarningGroupIdIsUnset(Integer warningGroupId) {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setWarningGroupId(warningGroupId);
        when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        when(event.getTimeoutStrategy()).thenReturn(TaskTimeoutStrategy.WARN);

        handler.handle(taskStateAction, workflowExecution, taskExecution, event);

        verifyNoInteractions(workflowAlertManager);
        verifyNoInteractions(workflowEventBus);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void warnFailedKillsTaskWithoutAlertWhenWarningGroupIdIsUnset(Integer warningGroupId) {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setWarningGroupId(warningGroupId);
        when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        when(event.getTimeoutStrategy()).thenReturn(TaskTimeoutStrategy.WARNFAILED);
        when(taskExecution.getWorkflowEventBus()).thenReturn(workflowEventBus);

        handler.handle(taskStateAction, workflowExecution, taskExecution, event);

        verify(workflowEventBus).publish(any(TaskKillLifecycleEvent.class));
        verifyNoInteractions(workflowAlertManager);
    }

    @Test
    void warnFailedKillsTaskAndSendsAlertWhenWarningGroupIdIsPositive() {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setWarningGroupId(5);
        TaskInstance taskInstance = new TaskInstance();
        when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        when(event.getTimeoutStrategy()).thenReturn(TaskTimeoutStrategy.WARNFAILED);
        when(taskExecution.getWorkflowEventBus()).thenReturn(workflowEventBus);
        when(taskExecution.getWorkflowInstance()).thenReturn(workflowInstance);
        when(taskExecution.getTaskInstance()).thenReturn(taskInstance);

        handler.handle(taskStateAction, workflowExecution, taskExecution, event);

        verify(workflowEventBus).publish(any(TaskKillLifecycleEvent.class));
        verify(workflowAlertManager).sendTaskTimeoutAlert(workflowInstance, taskInstance);
    }
}
