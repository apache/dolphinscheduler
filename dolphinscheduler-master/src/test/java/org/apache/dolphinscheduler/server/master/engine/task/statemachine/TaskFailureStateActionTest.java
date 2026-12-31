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

package org.apache.dolphinscheduler.server.master.engine.task.statemachine;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBus;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskFailedLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskRetryLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskStartLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import org.junit.jupiter.api.Test;

class TaskFailureStateActionTest {

    @Test
    void replayFailureContinuesRetryOrTopologyWithoutDuplicateCompletionAlert() {
        verifyFailureProgression(false);
    }

    @Test
    void retransmittedFailureContinuesWithoutDuplicateCompletionAlert() {
        verifyFailureProgression(true);
    }

    private void verifyFailureProgression(boolean retransmitted) {
        for (boolean retry : new boolean[]{true, false}) {
            for (boolean conditional : new boolean[]{true, false}) {
                TaskFailureStateAction action = spy(new TaskFailureStateAction());
                action.workflowAlertManager = mock(WorkflowAlertManager.class);
                action.taskInstanceDao = mock(TaskInstanceDao.class);
                ITaskExecution task = mock(ITaskExecution.class);
                IWorkflowExecution workflow = mock(IWorkflowExecution.class);
                WorkflowEventBus bus = mock(WorkflowEventBus.class);
                IWorkflowExecutionGraph graph = mock(IWorkflowExecutionGraph.class);
                TaskInstance instance = new TaskInstance();
                instance.setState(TaskExecutionStatus.FAILURE);
                instance.setMaxRetryTimes(2);
                instance.setEndTime(new java.util.Date());
                instance.setVarPool("[]");
                when(task.getTaskInstance()).thenReturn(instance);
                when(task.getWorkflowEventBus()).thenReturn(bus);
                when(task.getWorkflowExecutionGraph()).thenReturn(graph);
                when(task.isTaskInstanceCanRetry()).thenReturn(retry);
                when(graph.isAllSuccessorsAreConditionTask(task)).thenReturn(conditional);
                when(workflow.getWorkflowInstance()).thenReturn(new WorkflowInstance());
                if (retransmitted) {
                    action.onFailedEvent(workflow, task, TaskFailedLifecycleEvent.builder()
                            .taskExecution(task).endTime(instance.getEndTime()).build());
                } else {
                    action.onStartEvent(workflow, task, TaskStartLifecycleEvent.of(task));
                }
                verifyNoInteractions(action.workflowAlertManager, action.taskInstanceDao);
                if (retry) {
                    verify(bus).publish(any(TaskRetryLifecycleEvent.class));
                } else {
                    verify(action).publishWorkflowInstanceTopologyLogicalTransitionEvent(workflow, task);
                    if (conditional) {
                        verify(action).mergeTaskVarPoolToWorkflow(workflow, task);
                        verify(graph, never()).markTaskExecutionChainFailure(task);
                    } else {
                        verify(graph).markTaskExecutionChainFailure(task);
                    }
                }
            }
        }
    }
}
