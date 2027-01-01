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

package org.apache.dolphinscheduler.server.master.engine.workflow.statemachine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.event.WorkflowStopLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.listener.IWorkflowLifecycleListener;
import org.apache.dolphinscheduler.server.master.engine.workflow.policy.IWorkflowFailureStrategy;
import org.apache.dolphinscheduler.server.master.runner.IWorkflowExecuteContext;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class WorkflowReadyPauseStateActionTest {

    @Test
    void stopEventMovesReadyPauseWorkflowToReadyStopAndKillsActiveTasks() {
        final WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setName("ready-pause-workflow");
        workflowInstance.setState(WorkflowExecutionStatus.READY_PAUSE);

        final ITaskExecution taskExecution = mock(ITaskExecution.class);
        final IWorkflowExecutionGraph workflowExecutionGraph = mock(IWorkflowExecutionGraph.class);
        when(workflowExecutionGraph.getActiveTaskExecution()).thenReturn(Collections.singletonList(taskExecution));

        final IWorkflowExecution workflowExecution = new IWorkflowExecution() {

            @Override
            public void pause() {
            }

            @Override
            public void stop() {
            }

            @Override
            public IWorkflowExecuteContext getWorkflowExecuteContext() {
                return null;
            }

            @Override
            public List<IWorkflowLifecycleListener> getWorkflowLifecycleListeners() {
                return Collections.emptyList();
            }

            @Override
            public void registerWorkflowInstanceLifecycleListener(final IWorkflowLifecycleListener listener) {
            }

            @Override
            public IWorkflowFailureStrategy getWorkflowFailureStrategy() {
                return null;
            }

            @Override
            public WorkflowInstance getWorkflowInstance() {
                return workflowInstance;
            }

            @Override
            public IWorkflowExecutionGraph getWorkflowExecutionGraph() {
                return workflowExecutionGraph;
            }
        };

        final WorkflowInstanceDao workflowInstanceDao = mock(WorkflowInstanceDao.class);
        final WorkflowReadyPauseStateAction stateAction = new WorkflowReadyPauseStateAction();
        ReflectionTestUtils.setField(stateAction, "workflowInstanceDao", workflowInstanceDao);

        stateAction.onStopEvent(workflowExecution, WorkflowStopLifecycleEvent.of(workflowExecution));

        assertEquals(WorkflowExecutionStatus.READY_STOP, workflowInstance.getState());
        verify(workflowInstanceDao).updateById(workflowInstance);
        verify(taskExecution).kill();
    }
}
