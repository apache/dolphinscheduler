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

package org.apache.dolphinscheduler.server.master.engine.task.lifecycle.event;

import static com.google.common.base.Preconditions.checkNotNull;

import org.apache.dolphinscheduler.server.master.engine.ILifecycleEventType;
import org.apache.dolphinscheduler.server.master.engine.task.execution.ITaskExecution;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.AbstractTaskLifecycleEvent;
import org.apache.dolphinscheduler.server.master.engine.task.lifecycle.TaskLifecycleEventType;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class TaskStartLifecycleEvent extends AbstractTaskLifecycleEvent {

    private final ITaskExecution taskExecution;

    private final EventReason eventReason;

    public static TaskStartLifecycleEvent of(final ITaskExecution taskExecution) {
        return of(taskExecution, EventReason.WORKFLOW_TRIGGER);
    }

    public static TaskStartLifecycleEvent of(final ITaskExecution taskExecution,
                                             final EventReason eventReason) {
        return new TaskStartLifecycleEvent(
                checkNotNull(taskExecution, "taskExecution must not be null"),
                checkNotNull(eventReason, "eventReason must not be null"));
    }

    @Override
    public ILifecycleEventType getEventType() {
        return TaskLifecycleEventType.START;
    }

    @Override
    public String toString() {
        return "TaskStartLifecycleEvent{" +
                "task=" + taskExecution.getName() +
                ", eventReason=" + eventReason +
                '}';
    }

    public enum EventReason {
        WORKFLOW_TRIGGER,
        RETRY,
        FAILOVER
    }
}
