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

package org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.handler;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.server.master.engine.workflow.lifecycle.event.WorkflowTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.workflow.statemachine.IWorkflowStateAction;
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
class WorkflowTimeoutLifecycleEventHandlerTest {

    @Mock
    private WorkflowAlertManager workflowAlertManager;
    @Mock
    private IWorkflowStateAction workflowStateAction;
    @Mock
    private IWorkflowExecution workflowExecution;
    @Mock
    private WorkflowTimeoutLifecycleEvent event;

    private WorkflowTimeoutLifecycleEventHandler handler;

    @BeforeEach
    void setUp() {
        handler = new WorkflowTimeoutLifecycleEventHandler(workflowAlertManager);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void skipsAlertWhenWarningGroupIdIsUnset(Integer warningGroupId) {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setName("wf-timeout");
        workflowInstance.setWarningGroupId(warningGroupId);
        when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);

        handler.handle(workflowStateAction, workflowExecution, event);

        verifyNoInteractions(workflowAlertManager);
    }

    @Test
    void sendsAlertWhenWarningGroupIdIsPositive() {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setName("wf-timeout");
        workflowInstance.setWarningGroupId(5);
        when(workflowExecution.getWorkflowInstance()).thenReturn(workflowInstance);

        handler.handle(workflowStateAction, workflowExecution, event);

        verify(workflowAlertManager).sendWorkflowTimeoutAlert(workflowInstance);
    }
}
