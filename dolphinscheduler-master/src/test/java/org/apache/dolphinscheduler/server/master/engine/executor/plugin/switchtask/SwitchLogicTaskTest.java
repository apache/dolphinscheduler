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

package org.apache.dolphinscheduler.server.master.engine.executor.plugin.switchtask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.parameters.SwitchParameters;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;

import java.util.concurrent.RejectedExecutionException;
import java.util.stream.Stream;

import javax.script.ScriptException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import delight.nashornsandbox.exceptions.ScriptCPUAbuseException;
import delight.nashornsandbox.exceptions.ScriptMemoryAbuseException;

class SwitchLogicTaskTest {

    private final SwitchExpressionEvaluator evaluator = mock(SwitchExpressionEvaluator.class);
    private final TaskInstance taskInstance = new TaskInstance();

    private SwitchLogicTask createTask(String firstCondition) {
        IWorkflowExecution workflow = mock(IWorkflowExecution.class, RETURNS_DEEP_STUBS);
        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskParams(
                "{\"switchResult\":{\"dependTaskList\":[{\"condition\":\"" + firstCondition + "\",\"nextNode\":2},"
                        + "{\"condition\":\"true\",\"nextNode\":3}],\"nextNode\":4}}");
        when(workflow.getWorkflowExecuteContext().getWorkflowExecutionGraph()
                .getTaskExecutionById(context.getTaskInstanceId()).getTaskInstance()).thenReturn(taskInstance);
        return new SwitchLogicTask(workflow, context, evaluator);
    }

    static Stream<RuntimeException> resourceFailures() {
        return Stream.of(new ScriptCPUAbuseException("CPU limit", false, null),
                new ScriptMemoryAbuseException("Memory limit", false, null),
                new RejectedExecutionException("Sandbox busy"));
    }

    @ParameterizedTest
    @MethodSource("resourceFailures")
    void resourceFailureAbortsBranchSelection(RuntimeException failure) throws ScriptException {
        SwitchLogicTask task = createTask("1 == 1");
        when(evaluator.evaluate("1 == 1")).thenThrow(failure);
        assertSame(failure, assertThrows(RuntimeException.class, task::start));
    }

    @Test
    void scriptErrorStillAllowsNextBranch() throws ScriptException {
        SwitchLogicTask task = createTask("1 ==");
        when(evaluator.evaluate("1 ==")).thenThrow(new ScriptException("Invalid expression"));
        when(evaluator.evaluate("true")).thenReturn(true);
        task.start();
        assertEquals(TaskExecutionStatus.SUCCESS, task.getTaskExecutionState());
        assertEquals(3L, JSONUtils.parseObject(taskInstance.getTaskParams(), SwitchParameters.class).getNextBranch());
    }
}
