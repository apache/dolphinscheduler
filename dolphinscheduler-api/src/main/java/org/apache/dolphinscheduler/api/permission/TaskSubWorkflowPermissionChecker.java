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

package org.apache.dolphinscheduler.api.permission;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.plugin.task.api.model.DependentItem;
import org.apache.dolphinscheduler.plugin.task.api.model.DependentTaskModel;
import org.apache.dolphinscheduler.plugin.task.api.parameters.DependentParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.SubWorkflowParameters;
import org.apache.dolphinscheduler.plugin.task.api.utils.TaskTypeUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TaskSubWorkflowPermissionChecker {

    private final WorkflowDefinitionDao workflowDefinitionDao;
    private final ProjectService projectService;
    private final TaskDefinitionLogDao taskDefinitionLogDao;
    private final TaskResourcePermissionChecker taskResourcePermissionChecker;

    public TaskSubWorkflowPermissionChecker(WorkflowDefinitionDao workflowDefinitionDao,
                                            ProjectService projectService,
                                            TaskDefinitionLogDao taskDefinitionLogDao,
                                            TaskResourcePermissionChecker taskResourcePermissionChecker) {
        this.workflowDefinitionDao = workflowDefinitionDao;
        this.projectService = projectService;
        this.taskDefinitionLogDao = taskDefinitionLogDao;
        this.taskResourcePermissionChecker = taskResourcePermissionChecker;
    }

    public void checkPermission(User loginUser, Collection<? extends TaskDefinition> taskDefinitions) {
        checkPermission(loginUser, taskDefinitions, null);
    }

    public void checkPermission(User loginUser, Collection<? extends TaskDefinition> taskDefinitions,
                                WorkflowDefinition pendingDefinition) {
        checkPermission(loginUser, taskDefinitions, pendingDefinition, null);
    }

    public void checkPermission(User loginUser, Collection<? extends TaskDefinition> taskDefinitions,
                                WorkflowDefinition pendingDefinition,
                                Collection<? extends WorkflowTaskRelation> taskRelations) {
        if (taskDefinitions == null || taskDefinitions.isEmpty()) {
            return;
        }
        Set<Long> visitedWorkflows = new HashSet<>();
        Set<Long> visitingWorkflows = new LinkedHashSet<>();
        Set<Long> viewedProjects = new HashSet<>();
        Set<Long> executeCheckedProjects = new HashSet<>();
        if (pendingDefinition != null && pendingDefinition.getCode() > 0) {
            visitingWorkflows.add(pendingDefinition.getCode());
        }
        checkPermissionTasks(loginUser, taskDefinitions, pendingDefinition, taskRelations, visitedWorkflows,
                visitingWorkflows, viewedProjects, executeCheckedProjects, true);
    }

    private void checkPermissionTasks(User loginUser,
                                      Collection<? extends TaskDefinition> taskDefinitions,
                                      WorkflowDefinition pendingDefinition,
                                      Collection<? extends WorkflowTaskRelation> taskRelations,
                                      Set<Long> visitedWorkflows,
                                      Set<Long> visitingWorkflows,
                                      Set<Long> viewedProjects,
                                      Set<Long> executeCheckedProjects,
                                      boolean checkSubWorkflowExecute) {
        checkDependentReferences(loginUser, taskDefinitions, viewedProjects, pendingDefinition, taskRelations);
        for (Long subWorkflowCode : querySubWorkflowCodes(taskDefinitions)) {
            checkSubWorkflowPermission(loginUser, subWorkflowCode, visitedWorkflows, visitingWorkflows,
                    viewedProjects, executeCheckedProjects, checkSubWorkflowExecute);
        }
    }

    private void checkSubWorkflowPermission(User loginUser,
                                            Long subWorkflowCode,
                                            Set<Long> visitedWorkflows,
                                            Set<Long> visitingWorkflows,
                                            Set<Long> viewedProjects,
                                            Set<Long> executeCheckedProjects,
                                            boolean checkSubWorkflowExecute) {
        if (visitingWorkflows.contains(subWorkflowCode)) {
            throw subWorkflowCycleException(visitingWorkflows, subWorkflowCode);
        }
        WorkflowDefinition subWorkflow = querySubWorkflowDefinition(loginUser, subWorkflowCode);
        if (checkSubWorkflowExecute && executeCheckedProjects.add(subWorkflow.getProjectCode())) {
            try {
                projectService.checkProjectPermission(loginUser, subWorkflow.getProjectCode(),
                        ProjectPermission.EXECUTE);
            } catch (ServiceException ex) {
                log.warn("Referenced sub workflow is unavailable, userId:{}.", loginUser.getId());
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
        }
        if (!visitedWorkflows.add(subWorkflowCode)) {
            return;
        }
        visitingWorkflows.add(subWorkflowCode);
        try {
            List<TaskDefinitionLog> tasks = taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(
                    subWorkflow.getCode(), subWorkflow.getVersion());
            checkPermissionTasks(loginUser, tasks, null, null, visitedWorkflows, visitingWorkflows, viewedProjects,
                    executeCheckedProjects, false);
        } finally {
            visitingWorkflows.remove(subWorkflowCode);
        }
    }

    public void checkExecutionPermission(User loginUser, Collection<? extends TaskDefinition> taskDefinitions,
                                         WorkflowDefinition workflowDefinition, String workerGroup,
                                         Long environmentCode,
                                         String tenantCode, Integer warningGroupId) {
        checkResources(loginUser, taskDefinitions, workflowDefinition, workerGroup, environmentCode, tenantCode,
                warningGroupId, true);
    }

    public void checkResourcePermission(User loginUser, Collection<? extends TaskDefinition> taskDefinitions,
                                        WorkflowDefinition workflowDefinition, String workerGroup, Long environmentCode,
                                        String tenantCode, Integer warningGroupId) {
        checkResources(loginUser, taskDefinitions, workflowDefinition, workerGroup, environmentCode, tenantCode,
                warningGroupId, false);
    }

    private void checkResources(User loginUser, Collection<? extends TaskDefinition> taskDefinitions,
                                WorkflowDefinition workflowDefinition, String workerGroup, Long environmentCode,
                                String tenantCode, Integer warningGroupId, boolean requireOnline) {
        if (taskDefinitions == null || taskDefinitions.isEmpty()) {
            return;
        }
        Set<Long> visitedWorkflows = new HashSet<>();
        Set<Long> visitingWorkflows = new LinkedHashSet<>();
        Set<Long> viewedProjects = new HashSet<>();
        Set<Long> executeCheckedProjects = new HashSet<>();
        if (workflowDefinition != null && workflowDefinition.getCode() > 0) {
            visitingWorkflows.add(workflowDefinition.getCode());
        }
        checkResourceTasks(loginUser, taskDefinitions, workflowDefinition, workerGroup, environmentCode, tenantCode,
                warningGroupId, requireOnline, visitedWorkflows, visitingWorkflows, viewedProjects,
                executeCheckedProjects);
    }

    private void checkResourceTasks(User loginUser,
                                    Collection<? extends TaskDefinition> taskDefinitions,
                                    WorkflowDefinition pendingDefinition,
                                    String workerGroup,
                                    Long environmentCode,
                                    String tenantCode,
                                    Integer warningGroupId,
                                    boolean requireOnline,
                                    Set<Long> visitedWorkflows,
                                    Set<Long> visitingWorkflows,
                                    Set<Long> viewedProjects,
                                    Set<Long> executeCheckedProjects) {
        checkDependentReferences(loginUser, taskDefinitions, viewedProjects, pendingDefinition, null);
        for (Long subWorkflowCode : querySubWorkflowCodes(taskDefinitions)) {
            checkSubWorkflowResource(loginUser, subWorkflowCode, workerGroup, environmentCode, tenantCode,
                    warningGroupId, requireOnline, visitedWorkflows, visitingWorkflows, viewedProjects,
                    executeCheckedProjects);
        }
    }

    private void checkSubWorkflowResource(User loginUser,
                                          Long subWorkflowCode,
                                          String workerGroup,
                                          Long environmentCode,
                                          String tenantCode,
                                          Integer warningGroupId,
                                          boolean requireOnline,
                                          Set<Long> visitedWorkflows,
                                          Set<Long> visitingWorkflows,
                                          Set<Long> viewedProjects,
                                          Set<Long> executeCheckedProjects) {
        if (visitingWorkflows.contains(subWorkflowCode)) {
            throw subWorkflowCycleException(visitingWorkflows, subWorkflowCode);
        }
        WorkflowDefinition subWorkflow = querySubWorkflowDefinition(loginUser, subWorkflowCode);
        if (executeCheckedProjects.add(subWorkflow.getProjectCode())) {
            try {
                projectService.checkProjectPermission(loginUser, subWorkflow.getProjectCode(),
                        ProjectPermission.EXECUTE);
            } catch (ServiceException ex) {
                log.warn("Referenced sub workflow is unavailable, userId:{}.", loginUser.getId());
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
        }
        if (!visitedWorkflows.add(subWorkflowCode)) {
            return;
        }
        visitingWorkflows.add(subWorkflowCode);
        try {
            if (requireOnline && subWorkflow.getReleaseState() != ReleaseState.ONLINE) {
                throw new ServiceException(Status.SUB_WORKFLOW_DEFINITION_NOT_RELEASE);
            }
            taskResourcePermissionChecker.checkExecutionSettings(subWorkflow.getProjectCode(), workerGroup,
                    environmentCode, tenantCode, warningGroupId);
            List<? extends TaskDefinition> tasks = taskDefinitionLogDao
                    .queryByWorkflowDefinitionCodeAndVersion(subWorkflow.getCode(), subWorkflow.getVersion());
            taskResourcePermissionChecker.checkPermission(subWorkflow.getProjectCode(), tasks);
            checkResourceTasks(loginUser, tasks, null, workerGroup, environmentCode, tenantCode, warningGroupId,
                    requireOnline, visitedWorkflows, visitingWorkflows, viewedProjects, executeCheckedProjects);
        } finally {
            visitingWorkflows.remove(subWorkflowCode);
        }
    }

    private void checkDependentReferences(User loginUser, Collection<? extends TaskDefinition> taskDefinitions,
                                          Set<Long> viewedProjects, WorkflowDefinition pendingDefinition,
                                          Collection<? extends WorkflowTaskRelation> taskRelations) {
        List<DependentItem> items = new ArrayList<>();
        for (TaskDefinition task : taskDefinitions) {
            if (!TaskTypeUtils.isDependentTask(task.getTaskType())) {
                continue;
            }
            DependentParameters parameters;
            try {
                parameters = JSONUtils.parseObject(task.getTaskParams(), DependentParameters.class);
            } catch (IllegalArgumentException ex) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            if (parameters == null || !parameters.checkParameters()) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            for (DependentTaskModel model : parameters.getDependence().getDependTaskList()) {
                if (model == null || model.getDependItemList() == null || model.getDependItemList().isEmpty()) {
                    throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
                }
                for (DependentItem item : model.getDependItemList()) {
                    if (item == null || item.getDefinitionCode() <= 0
                            || (item.getDepTaskCode() <= 0
                                    && item.getDepTaskCode() != Constants.DEPENDENT_WORKFLOW_CODE
                                    && item.getDepTaskCode() != Constants.DEPENDENT_ALL_TASK_CODE)) {
                        throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
                    }
                    items.add(item);
                }
            }
        }
        if (items.isEmpty()) {
            return;
        }
        Set<Long> workflowCodes = items.stream().map(DependentItem::getDefinitionCode).collect(Collectors.toSet());
        if (pendingDefinition != null) {
            workflowCodes.remove(pendingDefinition.getCode());
        }
        List<WorkflowDefinition> workflows = workflowCodes.isEmpty()
                ? Collections.emptyList()
                : workflowDefinitionDao.queryByCodes(workflowCodes);
        if (workflows == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        Map<Long, WorkflowDefinition> definitions = workflows.stream()
                .collect(Collectors.toMap(WorkflowDefinition::getCode, workflow -> workflow));
        Map<Long, Set<Long>> workflowTaskCodes = new HashMap<>();
        if (pendingDefinition != null) {
            // Validate self-references against the tasks selected by the calling operation.
            Set<Long> dagTaskCodes = taskRelations == null ? null
                    : taskRelations.stream()
                            .map(WorkflowTaskRelation::getPostTaskCode).collect(Collectors.toSet());
            definitions.put(pendingDefinition.getCode(), pendingDefinition);
            workflowTaskCodes.put(pendingDefinition.getCode(), taskDefinitions.stream()
                    .filter(task -> task.getProjectCode() == pendingDefinition.getProjectCode())
                    .map(TaskDefinition::getCode)
                    .filter(taskCode -> dagTaskCodes == null || dagTaskCodes.contains(taskCode))
                    .collect(Collectors.toSet()));
        }
        for (DependentItem item : items) {
            WorkflowDefinition workflow = definitions.get(item.getDefinitionCode());
            if (workflow == null || workflow.getProjectCode() != item.getProjectCode()) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            if (viewedProjects.add(workflow.getProjectCode())) {
                try {
                    projectService.checkProjectPermission(loginUser, workflow.getProjectCode(), ProjectPermission.VIEW);
                } catch (ServiceException ex) {
                    throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
                }
            }
            if (item.getDepTaskCode() > 0) {
                Set<Long> taskCodes = workflowTaskCodes.computeIfAbsent(workflow.getCode(), code -> taskDefinitionLogDao
                        .queryByWorkflowDefinitionCodeAndVersion(code, workflow.getVersion()).stream()
                        .filter(task -> task.getProjectCode() == workflow.getProjectCode())
                        .map(TaskDefinition::getCode).collect(Collectors.toSet()));
                if (!taskCodes.contains(item.getDepTaskCode())) {
                    throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
                }
            }
        }
    }

    private Set<Long> querySubWorkflowCodes(Collection<? extends TaskDefinition> taskDefinitions) {
        Set<Long> subWorkflowDefinitionCodes = new LinkedHashSet<>();
        if (taskDefinitions == null) {
            return subWorkflowDefinitionCodes;
        }
        for (TaskDefinition taskDefinition : taskDefinitions) {
            if (!TaskTypeUtils.isSubWorkflowTask(taskDefinition.getTaskType())) {
                continue;
            }
            SubWorkflowParameters subWorkflowParameters =
                    JSONUtils.parseObject(taskDefinition.getTaskParams(), SubWorkflowParameters.class);
            if (subWorkflowParameters != null && subWorkflowParameters.getWorkflowDefinitionCode() > 0) {
                subWorkflowDefinitionCodes.add(subWorkflowParameters.getWorkflowDefinitionCode());
            }
        }
        return subWorkflowDefinitionCodes;
    }

    private WorkflowDefinition querySubWorkflowDefinition(User loginUser, Long subWorkflowCode) {
        List<WorkflowDefinition> subWorkflowDefinitions =
                workflowDefinitionDao.queryByCodes(Collections.singleton(subWorkflowCode));
        if (subWorkflowDefinitions == null) {
            log.warn("Referenced sub workflow is unavailable, userId:{}.", loginUser.getId());
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        for (WorkflowDefinition subWorkflowDefinition : subWorkflowDefinitions) {
            if (subWorkflowCode.equals(subWorkflowDefinition.getCode())) {
                return subWorkflowDefinition;
            }
        }
        log.warn("Referenced sub workflow is unavailable, userId:{}.", loginUser.getId());
        throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
    }

    private ServiceException subWorkflowCycleException(Collection<Long> visitingWorkflows, Long repeatedWorkflowCode) {
        List<Long> cyclePath = new ArrayList<>(visitingWorkflows);
        cyclePath.add(repeatedWorkflowCode);
        String path = cyclePath.stream().map(String::valueOf).collect(Collectors.joining(" -> "));
        log.warn("Cyclic sub workflow dependency detected: {}.", path);
        return new ServiceException(Status.SUB_WORKFLOW_CYCLE_DETECTED, path);
    }
}
