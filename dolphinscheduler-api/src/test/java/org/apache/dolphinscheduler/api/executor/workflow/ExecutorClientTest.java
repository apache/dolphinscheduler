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

package org.apache.dolphinscheduler.api.executor.workflow;

import static org.mockito.Mockito.verify;

import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExecutorClientTest {

    @InjectMocks
    private ExecutorClient client;

    @Mock
    private RepeatRunningWorkflowInstanceExecutorDelegate rerun;

    @Mock
    private RecoverFailureTaskInstanceExecutorDelegate recoverFailed;

    @Mock
    private RecoverSuspendedWorkflowInstanceExecutorDelegate recoverSuspended;

    @Mock
    private PauseWorkflowInstanceExecutorDelegate pause;

    @Mock
    private StopWorkflowInstanceExecutorDelegate stop;

    @Test
    void routesInstanceOperationsToTheirDelegates() {
        WorkflowInstance instance = new WorkflowInstance();
        User user = new User();
        WorkflowInstanceControlRequest request = new WorkflowInstanceControlRequest(instance, user);

        client.repeatRunningWorkflowInstance().onWorkflowInstance(instance).byUser(user).execute();
        verify(rerun).execute(request);

        client.recoverFailureTaskInstance().onWorkflowInstance(instance).byUser(user).execute();
        verify(recoverFailed).execute(request);

        client.recoverSuspendedWorkflowInstanceOperation().onWorkflowInstance(instance).byUser(user).execute();
        verify(recoverSuspended).execute(request);

        client.pauseWorkflowInstance().onWorkflowInstance(instance).byUser(user).execute();
        verify(pause).execute(request);

        client.stopWorkflowInstance().onWorkflowInstance(instance).byUser(user).execute();
        verify(stop).execute(request);
    }

    @Test
    void keepsPendingOperationsIndependent() {
        WorkflowInstance instance = new WorkflowInstance();
        instance.setId(1);
        User user = new User();
        user.setId(2);
        WorkflowInstanceOperation first = client.stopWorkflowInstance().onWorkflowInstance(instance).byUser(user);

        client.stopWorkflowInstance().onWorkflowInstance(new WorkflowInstance()).byUser(new User()).execute();
        first.execute();

        verify(stop).execute(new WorkflowInstanceControlRequest(instance, user));
    }
}
