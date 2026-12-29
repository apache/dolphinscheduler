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

import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.server.master.engine.ILifecycleEventType;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.TaskLifecycleEventType;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskKillLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event.TaskTimeoutLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.statemachine.ITaskStateAction;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TaskTimeoutLifecycleEventHandler extends AbstractTaskLifecycleEventHandler<TaskTimeoutLifecycleEvent> {

    private final WorkflowAlertManager workflowAlertManager;

    public TaskTimeoutLifecycleEventHandler(final WorkflowAlertManager workflowAlertManager) {
        this.workflowAlertManager = workflowAlertManager;
    }

    @Override
    public void handle(final ITaskStateAction taskStateAction,
                       final IWorkflowExecution workflowExecution,
                       final ITaskExecution taskExecution,
                       final TaskTimeoutLifecycleEvent taskTimeoutLifecycleEvent) {
        final IWorkflowExecutionGraph workflowExecutionGraph = workflowExecution.getWorkflowExecutionGraph();
        if (!workflowExecutionGraph.isTaskExecutionActive(taskExecution)) {
            // The task instance is not active, means it is already finished.
            return;
        }
        final String taskName = taskExecution.getName();
        final TaskTimeoutStrategy timeoutNotifyStrategy = taskTimeoutLifecycleEvent.getTimeoutStrategy();
        if (timeoutNotifyStrategy == null) {
            log.info("The task {} TimeoutStrategy is null.", taskName);
            return;
        }

        // Preserve timeout termination even if persisting the notification fails.
        if (timeoutNotifyStrategy == TaskTimeoutStrategy.FAILED
                || timeoutNotifyStrategy == TaskTimeoutStrategy.WARNFAILED) {
            taskExecution.getWorkflowEventBus().publish(TaskKillLifecycleEvent.of(taskExecution));
        }
        // Rules decide whether to notify, independently of the deprecated inline warning group/strategy.
        workflowAlertManager.sendTaskTimeoutAlert(workflowExecution.getWorkflowInstance(),
                taskExecution.getTaskInstance());
    }

    @Override
    public ILifecycleEventType matchEventType() {
        return TaskLifecycleEventType.TIMEOUT;
    }
}
