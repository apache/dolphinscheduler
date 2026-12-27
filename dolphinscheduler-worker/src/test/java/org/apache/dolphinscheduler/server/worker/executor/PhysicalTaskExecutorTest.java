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

package org.apache.dolphinscheduler.server.worker.executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.plugin.task.api.AbstractTask;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;
import org.apache.dolphinscheduler.task.executor.TaskExecutorState;

import org.junit.jupiter.api.Test;

class PhysicalTaskExecutorTest {

    @Test
    void pollsRemoteTaskOnlyOncePerStatusCheck() {
        PhysicalTaskPluginFactory factory = mock(PhysicalTaskPluginFactory.class);
        PhysicalTaskExecutor executor = new PhysicalTaskExecutor(PhysicalTaskExecutorBuilder.builder()
                .taskExecutionContext(new TaskExecutionContext())
                .physicalTaskPluginFactory(factory).build());
        AbstractTask task = mock(AbstractTask.class);
        when(factory.createPhysicalTask(executor)).thenReturn(task);
        when(task.getParameters()).thenReturn(mock(AbstractParameters.class));
        when(task.getExitStatus()).thenReturn(TaskExecutionStatus.RUNNING_EXECUTION, TaskExecutionStatus.SUCCESS);
        when(task.getNeedAlert()).thenReturn(true);
        executor.initializeTaskPlugin();

        assertEquals(TaskExecutorState.RUNNING, executor.trackTaskExecutorState());
        assertEquals(TaskExecutorState.SUCCEEDED, executor.trackTaskExecutorState());
        verify(task, times(2)).getExitStatus();
        verify(task).getNeedAlert();
    }
}
