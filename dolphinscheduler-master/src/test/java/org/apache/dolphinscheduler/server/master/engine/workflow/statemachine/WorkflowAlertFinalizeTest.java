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

import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.server.master.engine.WorkflowCacheRepository;
import org.apache.dolphinscheduler.server.master.engine.WorkflowEventBusCoordinator;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.server.master.utils.WorkflowInstanceUtils;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessResourceFailureException;

class WorkflowAlertFinalizeTest {

    @Test
    void retryableAlertFailureRetainsResourcesButOtherErrorsStillCleanUp() {
        for (boolean database : new boolean[]{true, false}) {
            try (
                    org.mockito.MockedStatic<WorkflowInstanceUtils> details =
                            Mockito.mockStatic(WorkflowInstanceUtils.class)) {
                WorkflowSuccessStateAction action = new WorkflowSuccessStateAction();
                action.workflowAlertManager = Mockito.mock(WorkflowAlertManager.class);
                action.workflowCacheRepository = Mockito.mock(WorkflowCacheRepository.class);
                action.workflowEventBusCoordinator = Mockito.mock(WorkflowEventBusCoordinator.class);
                IWorkflowExecution execution = Mockito.mock(IWorkflowExecution.class);
                WorkflowInstance workflow = new WorkflowInstance();
                workflow.setState(WorkflowExecutionStatus.SUCCESS);
                Mockito.when(execution.getWorkflowInstance()).thenReturn(workflow);
                RuntimeException failure = database ? new DataAccessResourceFailureException("database unavailable")
                        : new IllegalArgumentException("invalid template");
                Mockito.doThrow(failure).when(action.workflowAlertManager).sendAlertWorkflowInstance(workflow);
                if (database) {
                    Assertions.assertThrows(DataAccessResourceFailureException.class,
                            () -> action.finalizeEventAction(execution));
                    Mockito.verifyNoInteractions(action.workflowCacheRepository, action.workflowEventBusCoordinator);
                } else {
                    action.finalizeEventAction(execution);
                    Mockito.verify(action.workflowCacheRepository).remove(execution.getId());
                    Mockito.verify(action.workflowEventBusCoordinator).unRegisterWorkflowEventBus(execution);
                }
            }
        }
    }
}
