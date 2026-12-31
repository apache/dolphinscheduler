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
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionLogDao;

import java.util.Date;
import java.util.Objects;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AlertContextBuilder {

    private final AlertContextProperties properties;
    private final ProjectDao projectDao;
    private final WorkflowDefinitionLogDao workflowDefinitionLogDao;
    private final UserDao userDao;
    private final TaskDefinitionLogDao taskDefinitionLogDao;

    public AlertContext build(AlertType type, WorkflowInstance workflow, TaskInstance task) {
        return build(type, workflow, task, null);
    }

    /** Error text is supplied by the caller when available; no blocking remote log reads on lifecycle threads. */
    public AlertContext build(AlertType type, WorkflowInstance workflow, TaskInstance task, String errorLog) {
        Project project = Objects.requireNonNull(projectDao.queryByCode(workflow.getProjectCode()), "project");
        WorkflowDefinitionLog definition = workflowDefinitionLogDao.queryByDefinitionCodeAndVersion(
                workflow.getWorkflowDefinitionCode(), workflow.getWorkflowDefinitionVersion());
        User operator = definition == null ? null : userDao.queryById(definition.getOperator());
        User owner = userDao.queryById(project.getUserId());
        AlertContext context = AlertContext.builder()
                .uiBaseUrl(properties.getUiBaseUrl()).alertType(type).event(type.name()).alertTime(new Date())
                .severity(AlertSeverity.WARNING)
                .projectCode(workflow.getProjectCode()).projectName(project.getName())
                .owner(owner == null ? null : owner.getUserName())
                .workflowDefinitionCode(workflow.getWorkflowDefinitionCode())
                .workflowDefinitionName(definition == null ? null : definition.getName())
                .workflowDefinitionVersion(workflow.getWorkflowDefinitionVersion())
                .workflowInstanceId(workflow.getId()).workflowInstanceName(workflow.getName())
                .workflowExecutionStatus(workflow.getState().name())
                .commandType(workflow.getCommandType() == null ? null : workflow.getCommandType().name())
                .modifyBy(operator == null ? null : operator.getUserName())
                .recovery(workflow.getRecovery() == null ? null : workflow.getRecovery().name())
                .runTimes(workflow.getRunTimes()).workflowStartTime(workflow.getStartTime())
                .workflowEndTime(workflow.getEndTime()).workflowHost(workflow.getHost())
                .errorLogSnippet(errorLog == null ? null : errorLog.substring(0, Math.min(4096, errorLog.length())))
                .build();
        if (task != null) {
            TaskDefinitionLog taskDefinition = taskDefinitionLogDao.queryByDefinitionCodeAndVersion(
                    task.getTaskCode(), task.getTaskDefinitionVersion());
            User taskOperator = taskDefinition == null ? null : userDao.queryById(taskDefinition.getOperator());
            context.setTaskDefinitionCode(task.getTaskCode());
            context.setTaskDefinitionName(taskDefinition == null || taskDefinition.getName() == null
                    ? task.getName()
                    : taskDefinition.getName());
            context.setTaskDefinitionVersion(task.getTaskDefinitionVersion());
            context.setTaskDefinitionDescription(taskDefinition == null ? null : taskDefinition.getDescription());
            context.setTaskModifyBy(taskOperator == null ? null : taskOperator.getUserName());

            context.setTaskInstanceName(task.getName());
            context.setTaskExecutionStatus(task.getState().name());
            context.setTaskFirstSubmitTime(task.getFirstSubmitTime());
            context.setTaskSubmitTime(task.getSubmitTime());
            context.setTaskMaxRetryTimes(task.getMaxRetryTimes());
            context.setTaskRetryInterval(task.getRetryInterval());
            context.setTaskWorkerGroup(task.getWorkerGroup());
            context.setTaskEnvironmentCode(task.getEnvironmentCode());
            context.setTaskExecutorName(task.getExecutorName());
            context.setTaskAppLink(task.getAppLink());
            context.setTaskExecutePath(task.getExecutePath());
            context.setTaskPid(task.getPid());
            context.setTaskDryRun(task.getDryRun());

            context.setTaskInstanceId(task.getId());
            context.setTaskCode(task.getTaskCode());
            context.setTaskName(task.getName());
            context.setTaskType(task.getTaskType());
            context.setTaskState(task.getState().name());
            context.setRetryTimes(task.getRetryTimes());
            context.setTaskStartTime(task.getStartTime());
            context.setTaskEndTime(task.getEndTime());
            context.setTaskHost(task.getHost());
            context.setTaskPriority(
                    task.getTaskInstancePriority() == null ? null : task.getTaskInstancePriority().name());
            context.setLogPath(task.getLogPath());
        }
        return context;
    }
}
