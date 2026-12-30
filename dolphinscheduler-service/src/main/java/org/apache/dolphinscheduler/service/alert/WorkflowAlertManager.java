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

package org.apache.dolphinscheduler.service.alert;

import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.plugin.task.api.model.TaskAlertInfo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** All routing is evaluated from alert rules. Inline SQL result routing is retained only when no TASK_RESULT rule is configured. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkflowAlertManager {

    private final AlertContextBuilder contextBuilder;
    private final AlertRuleEvaluator evaluator;

    /** Commit terminal state and its alert atomically, before the engine changes its live state or topology. */
    @Transactional
    public void persistTaskCompletion(TaskInstanceDao tasks, WorkflowInstance workflow, TaskInstance snapshot,
                                      AlertType type) {
        tasks.updateById(snapshot);
        emit(type, workflow, snapshot);
    }

    public void emit(AlertType type, WorkflowInstance workflow, TaskInstance task) {
        if (evaluator.hasPotentialMatch(type, workflow.getProjectCode(), workflow.getWorkflowDefinitionCode())) {
            evaluator.fire(new AlertTriggerEvent(contextBuilder.build(type, workflow, task)));
        }
    }

    public void sendAlertWorkflowInstance(WorkflowInstance workflow) {
        emit(workflow.getState().isSuccess() ? AlertType.WORKFLOW_INSTANCE_SUCCESS
                : AlertType.WORKFLOW_INSTANCE_FAILURE, workflow, null);
    }

    public void sendWorkflowTimeoutAlert(WorkflowInstance workflow) {
        emit(AlertType.WORKFLOW_INSTANCE_TIMEOUT, workflow, null);
    }

    public void sendTaskTimeoutAlert(WorkflowInstance workflow, TaskInstance task) {
        emit(AlertType.TASK_TIMEOUT, workflow, task);
    }

    public void sendTaskRetryAlert(WorkflowInstance workflow, TaskInstance task) {
        if (!evaluator.hasPotentialMatch(AlertType.TASK_RETRY, workflow.getProjectCode(),
                workflow.getWorkflowDefinitionCode())) {
            return;
        }
        AlertContext context = contextBuilder.build(AlertType.TASK_RETRY, workflow, task);
        context.setRetryTimes(task.getRetryTimes() + 1);
        evaluator.fire(new AlertTriggerEvent(context));
    }

    public void sendTaskResultAlert(WorkflowInstance workflow, TaskInstance task, TaskAlertInfo result) {
        if (result == null) {
            return;
        }
        boolean legacyFallback = result.getAlertGroupId() != null && result.getAlertGroupId() > 0
                && !evaluator.hasTaskResultRule(workflow.getProjectCode(), workflow.getWorkflowDefinitionCode(),
                        task.getTaskCode());
        AlertType type = result.getAlertType() == null ? AlertType.TASK_RESULT : result.getAlertType();
        if (!legacyFallback && !evaluator.hasPotentialMatch(type, workflow.getProjectCode(),
                workflow.getWorkflowDefinitionCode())) {
            return;
        }
        AlertContext context = contextBuilder.build(result.getAlertType() == null ? AlertType.TASK_RESULT
                : result.getAlertType(), workflow, task);
        context.setTaskResult(result.getContent());
        context.setTaskResultTitle(result.getTitle());
        if (evaluator.fire(new AlertTriggerEvent(context)).isEmpty() && legacyFallback) {
            log.warn(
                    "Deprecated inline SQL result alert routing used for task {} group {}; configure a TASK_RESULT rule",
                    task.getTaskCode(), result.getAlertGroupId());
            evaluator.fireLegacyTaskResult(new AlertTriggerEvent(context), result.getAlertGroupId(), result.getTitle());
        }
    }
}
