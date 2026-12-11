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

package org.apache.dolphinscheduler.api.service.impl;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.api.service.WorkflowLineageService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.dao.entity.DependentLineageTask;
import org.apache.dolphinscheduler.dao.entity.DependentWorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkFlowLineage;
import org.apache.dolphinscheduler.dao.entity.WorkFlowRelation;
import org.apache.dolphinscheduler.dao.entity.WorkFlowRelationDetail;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskLineage;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskLineageDao;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

/**
 * work flow lineage service impl
 */
@Slf4j
@Service
public class WorkflowLineageServiceImpl extends BaseServiceImpl implements WorkflowLineageService {

    @Autowired
    private ProjectDao projectDao;

    @Autowired
    private TaskDefinitionDao taskDefinitionDao;

    @Autowired
    private WorkflowTaskLineageDao workflowTaskLineageDao;

    @Autowired
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Autowired
    private ProjectService projectService;

    @Override
    public List<WorkFlowRelationDetail> queryWorkFlowLineageByName(User loginUser, long projectCode,
                                                                   String workflowDefinitionName) {
        Project project = projectDao.queryByCode(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_FOUND, projectCode);
        }
        projectService.checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        return workflowTaskLineageDao.queryWorkFlowLineageByName(projectCode, workflowDefinitionName);
    }

    @Override
    public WorkFlowLineage queryWorkFlowLineageByCode(User loginUser, long projectCode,
                                                      long workflowDefinitionCode) {
        Project project = projectDao.queryByCode(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_FOUND, projectCode);
        }
        projectService.checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        WorkflowDefinition workflowDefinition = workflowDefinitionDao.queryByCode(workflowDefinitionCode)
                .orElseThrow(() -> new ServiceException(Status.WORKFLOW_DEFINITION_NOT_EXIST, workflowDefinitionCode));
        projectService.checkProjectPermission(loginUser, workflowDefinition.getProjectCode(), ProjectPermission.VIEW);
        List<WorkflowTaskLineage> upstreamWorkflowTaskLineageList =
                workflowTaskLineageDao.queryByWorkflowDefinitionCode(workflowDefinitionCode);
        List<WorkflowTaskLineage> downstreamWorkflowTaskLineageList =
                workflowTaskLineageDao.queryWorkFlowLineageByDept(workflowDefinition.getProjectCode(),
                        workflowDefinitionCode,
                        Constants.DEPENDENT_ALL_TASK);
        List<WorkflowTaskLineage> totalWorkflowTaskLineageList =
                Stream.of(upstreamWorkflowTaskLineageList, downstreamWorkflowTaskLineageList)
                        .flatMap(List::stream)
                        .collect(Collectors.toList());

        List<WorkFlowRelation> workFlowRelationList = getWorkFlowRelations(totalWorkflowTaskLineageList);
        List<WorkFlowRelationDetail> workFlowRelationDetailList =
                getWorkflowRelationDetails(totalWorkflowTaskLineageList.stream()
                        .flatMap(pl -> {
                            List<Long> workflowDefinitionCodes = new ArrayList<>();
                            workflowDefinitionCodes.add(pl.getWorkflowDefinitionCode());
                            workflowDefinitionCodes.add(pl.getDeptWorkflowDefinitionCode());
                            return workflowDefinitionCodes.stream();
                        }).distinct().collect(Collectors.toList()));

        WorkFlowLineage workFlowLineage = new WorkFlowLineage();
        workFlowLineage.setWorkFlowRelationDetailList(workFlowRelationDetailList);
        workFlowLineage.setWorkFlowRelationList(workFlowRelationList);
        return workFlowLineage;
    }

    @Override
    public WorkFlowLineage queryWorkFlowLineage(User loginUser, long projectCode) {
        Project project = projectDao.queryByCode(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_FOUND, projectCode);
        }
        projectService.checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        List<WorkflowTaskLineage> workflowTaskLineageList = workflowTaskLineageDao.queryByProjectCode(projectCode);
        List<WorkFlowRelation> workFlowRelationList = getWorkFlowRelations(workflowTaskLineageList);
        List<WorkFlowRelationDetail> workFlowRelationDetailList =
                getWorkflowRelationDetails(workflowTaskLineageList.stream()
                        .flatMap(pl -> {
                            List<Long> workflowDefinitionCodes = new ArrayList<>();
                            workflowDefinitionCodes.add(pl.getWorkflowDefinitionCode());
                            workflowDefinitionCodes.add(pl.getDeptWorkflowDefinitionCode());
                            return workflowDefinitionCodes.stream();
                        }).distinct().collect(Collectors.toList()));

        WorkFlowLineage workFlowLineage = new WorkFlowLineage();
        workFlowLineage.setWorkFlowRelationList(workFlowRelationList);
        workFlowLineage.setWorkFlowRelationDetailList(workFlowRelationDetailList);
        return workFlowLineage;
    }

    private List<WorkFlowRelation> getWorkFlowRelations(List<WorkflowTaskLineage> workflowTaskLineageList) {
        List<WorkFlowRelation> workFlowRelations = new ArrayList<>();
        List<Long> workflowDefinitionCodes = workflowTaskLineageList.stream()
                .map(WorkflowTaskLineage::getWorkflowDefinitionCode).distinct().collect(Collectors.toList());
        for (WorkflowTaskLineage workflowTaskLineage : workflowTaskLineageList) {
            workFlowRelations.add(new WorkFlowRelation(workflowTaskLineage.getDeptWorkflowDefinitionCode(),
                    workflowTaskLineage.getWorkflowDefinitionCode()));

            if (!workflowDefinitionCodes.contains(workflowTaskLineage.getDeptWorkflowDefinitionCode())) {
                workFlowRelations.add(new WorkFlowRelation(0, workflowTaskLineage.getWorkflowDefinitionCode()));
            }
        }
        return workFlowRelations;
    }

    private List<WorkFlowRelationDetail> getWorkflowRelationDetails(List<Long> workflowDefinitionCodes) {
        List<WorkFlowRelationDetail> workFlowRelationDetails = new ArrayList<>();
        for (Long workflowDefinitionCode : workflowDefinitionCodes) {
            List<WorkFlowRelationDetail> workFlowRelationDetailList =
                    workflowTaskLineageDao.queryWorkFlowLineageByCode(workflowDefinitionCode);
            workFlowRelationDetails.addAll(workFlowRelationDetailList);
        }
        return workFlowRelationDetails;
    }

    /**
     * Query tasks depend on workflow definition, include upstream or downstream
     * and return tasks dependence with string format.
     *
     * @param projectCode           Project code want to query tasks dependence
     * @param workflowDefinitionCode workflow definition code want to query tasks dependence
     * @param taskCode              Task code want to query tasks dependence
     * @return Optional of formatter message
     */
    @Override
    public Optional<String> taskDependentMsg(User loginUser, long projectCode, long workflowDefinitionCode,
                                             long taskCode) {
        Project project = projectDao.queryByCode(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_FOUND, projectCode);
        }
        projectService.checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        if (taskCode == 0) {
            WorkflowDefinition workflowDefinition = workflowDefinitionDao.queryByCode(workflowDefinitionCode)
                    .orElseThrow(() -> new ServiceException(Status.WORKFLOW_DEFINITION_NOT_EXIST,
                            String.valueOf(workflowDefinitionCode)));
            if (workflowDefinition.getProjectCode() != projectCode) {
                throw new ServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH);
            }
        }
        return queryTaskDependentMsg(projectCode, workflowDefinitionCode, taskCode, true);
    }

    @Override
    public Optional<String> taskDependentMsg(WorkflowDefinition workflowDefinition, long taskCode) {
        return taskDependentMsg(workflowDefinition, taskCode, true);
    }

    @Override
    public Optional<String> taskDependentMsg(WorkflowDefinition workflowDefinition, long taskCode,
                                             boolean includeSameWorkflow) {
        return queryTaskDependentMsg(workflowDefinition.getProjectCode(), workflowDefinition.getCode(), taskCode,
                includeSameWorkflow);
    }

    private Optional<String> queryTaskDependentMsg(long projectCode, long workflowDefinitionCode, long taskCode,
                                                   boolean includeSameWorkflow) {
        // Workflow-level checks must include dependents from every project.
        long queryProjectCode = taskCode == 0 ? Constants.DEFAULT_PROJECT_CODE : projectCode;
        List<WorkflowTaskLineage> dependentWorkflowList =
                workflowTaskLineageDao.queryWorkFlowLineageByDept(queryProjectCode, workflowDefinitionCode, taskCode);
        if (CollectionUtils.isEmpty(dependentWorkflowList)) {
            return Optional.empty();
        }

        List<String> taskDepStrList = new ArrayList<>();

        for (WorkflowTaskLineage workflowTaskLineage : dependentWorkflowList) {
            if ((taskCode == 0 || !includeSameWorkflow)
                    && workflowTaskLineage.getWorkflowDefinitionCode() == workflowDefinitionCode) {
                continue;
            }
            WorkflowDefinition workflowDefinition =
                    workflowDefinitionDao.queryByCode(workflowTaskLineage.getDeptWorkflowDefinitionCode())
                            .orElse(null);
            String taskName = "";
            if (workflowTaskLineage.getTaskDefinitionCode() != 0) {
                TaskDefinition taskDefinition =
                        taskDefinitionDao.queryByCode(workflowTaskLineage.getTaskDefinitionCode());
                // Handle dirty data scenario caused by historical bugs:
                // There may be orphaned lineage records referencing deleted task definitions.
                // Skip these records to prevent NPE and ensure the method continues processing.
                // Note: These orphaned records should be cleaned up by a background cleanup task,
                // not here to avoid side effects in a read-only query method.
                if (taskDefinition == null) {
                    log.warn(
                            "Orphaned lineage record detected: taskDefinitionCode {} not found, workflowTaskLineageId: {}. "
                                    + "This dirty data should be cleaned up by a background task.",
                            workflowTaskLineage.getTaskDefinitionCode(), workflowTaskLineage.getId());
                    continue;
                }
                taskName = taskDefinition.getName();
            }
            taskDepStrList.add(String.format(Constants.FORMAT_S_S_COLON, workflowDefinition.getName(), taskName));
        }
        // If no valid task dependencies found, return empty Optional to indicate no dependencies.
        if (taskDepStrList.isEmpty()) {
            return Optional.empty();
        }

        String taskDepStr = String.join(Constants.COMMA, taskDepStrList);
        if (taskCode != 0) {
            TaskDefinition taskDefinition = taskDefinitionDao.queryByCode(taskCode);
            return Optional
                    .of(MessageFormat.format(Status.DELETE_TASK_USE_BY_OTHER_FAIL.getMsg(), taskDefinition.getName(),
                            taskDepStr));
        } else {
            return Optional.of(MessageFormat.format(Status.DELETE_TASK_USE_BY_OTHER_FAIL.getMsg(), "",
                    taskDepStr));
        }
    }

    /**
     * Query downstream tasks depend on a workflow definition or a task
     *
     * @param workflowDefinitionCode workflow definition code want to query tasks dependence
     * @return downstream dependent workflow definition list
     */
    @Override
    public List<DependentWorkflowDefinition> queryDownstreamDependentWorkflowDefinitions(Long workflowDefinitionCode) {
        List<DependentWorkflowDefinition> dependentWorkflowDefinitionList = new ArrayList<>();
        List<WorkflowTaskLineage> workflowTaskLineageList =
                workflowTaskLineageDao.queryWorkFlowLineageByDept(Constants.DEFAULT_PROJECT_CODE,
                        workflowDefinitionCode,
                        Constants.DEPENDENT_ALL_TASK);
        if (workflowTaskLineageList.isEmpty()) {
            return dependentWorkflowDefinitionList;
        }

        List<WorkflowDefinition> workflowDefinitionList =
                workflowDefinitionDao.queryByCodes(workflowTaskLineageList.stream()
                        .map(WorkflowTaskLineage::getWorkflowDefinitionCode).distinct()
                        .collect(Collectors.toList()));
        List<TaskDefinition> taskDefinitionList = taskDefinitionDao.queryByCodes(workflowTaskLineageList.stream()
                .map(WorkflowTaskLineage::getTaskDefinitionCode).filter(code -> code != 0).distinct()
                .collect(Collectors.toList()));

        for (WorkflowTaskLineage workflowLineage : workflowTaskLineageList) {
            DependentWorkflowDefinition dependentWorkflowDefinition = new DependentWorkflowDefinition();
            dependentWorkflowDefinition.setWorkflowDefinitionCode(workflowLineage.getWorkflowDefinitionCode());
            dependentWorkflowDefinition.setTaskDefinitionCode(workflowLineage.getTaskDefinitionCode());

            // If taskDefinitionCode is 0, it means dependency on entire workflow, taskParams and workerGroup remain
            // null
            if (workflowLineage.getTaskDefinitionCode() != 0) {
                taskDefinitionList.stream()
                        .filter(taskDefinition -> taskDefinition.getCode() == workflowLineage.getTaskDefinitionCode())
                        .findFirst()
                        .ifPresent(taskDefinition -> {
                            dependentWorkflowDefinition.setTaskParams(taskDefinition.getTaskParams());
                            dependentWorkflowDefinition.setWorkerGroup(taskDefinition.getWorkerGroup());
                        });
            }

            workflowDefinitionList.stream()
                    .filter(workflowDefinition -> workflowDefinition.getCode() == workflowLineage
                            .getWorkflowDefinitionCode())
                    .findFirst()
                    .ifPresent(workflowDefinition -> {
                        dependentWorkflowDefinition.setWorkflowDefinitionVersion(workflowDefinition.getVersion());
                    });

            dependentWorkflowDefinitionList.add(dependentWorkflowDefinition);
        }

        return dependentWorkflowDefinitionList;
    }

    @Override
    public List<DependentLineageTask> queryDependentWorkflowDefinitions(User loginUser, long projectCode,
                                                                        long workflowDefinitionCode,
                                                                        Long taskCode) {
        Project project = projectDao.queryByCode(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_FOUND, projectCode);
        }
        projectService.checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        List<DependentLineageTask> dependentLineageTaskList = new ArrayList<>();
        List<WorkflowTaskLineage> workflowTaskLineageList =
                workflowTaskLineageDao.queryWorkFlowLineageByDept(projectCode,
                        workflowDefinitionCode, taskCode == null ? 0 : taskCode);
        if (workflowTaskLineageList.isEmpty()) {
            return dependentLineageTaskList;
        }
        List<WorkflowDefinition> workflowDefinitionList =
                workflowDefinitionDao.queryByCodes(workflowTaskLineageList.stream()
                        .map(WorkflowTaskLineage::getWorkflowDefinitionCode).distinct().collect(Collectors.toList()));
        List<TaskDefinition> taskDefinitionList = taskDefinitionDao.queryByCodes(workflowTaskLineageList.stream()
                .map(WorkflowTaskLineage::getTaskDefinitionCode).filter(code -> code != 0).distinct()
                .collect(Collectors.toList()));
        for (WorkflowTaskLineage workflowTaskLineage : workflowTaskLineageList) {
            DependentLineageTask dependentLineageTask = new DependentLineageTask();
            taskDefinitionList.stream()
                    .filter(taskDefinition -> taskDefinition.getCode() == workflowTaskLineage.getTaskDefinitionCode())
                    .findFirst()
                    .ifPresent(taskDefinition -> {
                        dependentLineageTask.setTaskDefinitionCode(taskDefinition.getCode());
                        dependentLineageTask.setTaskDefinitionName(taskDefinition.getName());
                    });
            workflowDefinitionList.stream()
                    .filter(workflowDefinition -> workflowDefinition.getCode() == workflowTaskLineage
                            .getWorkflowDefinitionCode())
                    .findFirst()
                    .ifPresent(workflowDefinition -> {
                        dependentLineageTask.setWorkflowDefinitionCode(workflowDefinition.getCode());
                        dependentLineageTask.setWorkflowDefinitionName(workflowDefinition.getName());
                        dependentLineageTask.setProjectCode(workflowDefinition.getProjectCode());
                    });
            dependentLineageTaskList.add(dependentLineageTask);
        }
        return dependentLineageTaskList;
    }

    @Override
    public List<WorkflowDefinition> resolveDownstreamWorkflowDefinitionCodes(long rootWorkflowDefinitionCode,
                                                                             boolean allLevelDependent,
                                                                             boolean filterOfflineWorkflow) {

        Set<Long> resultCodes = new LinkedHashSet<>();
        Set<Long> visitedWorkflowCodes = new HashSet<>();
        List<Long> frontier = Collections.singletonList(rootWorkflowDefinitionCode);
        Map<Long, WorkflowDefinition> workflowDefinitionCache = new HashMap<>();

        while (!CollectionUtils.isEmpty(frontier)) {
            List<Long> currentLevel = new ArrayList<>(frontier);
            frontier = new ArrayList<>();

            for (Long upstreamCode : currentLevel) {
                if (!visitedWorkflowCodes.add(upstreamCode)) {
                    continue;
                }
                List<Long> directDownstreamCodes = queryDirectDownstreamWorkflowCodes(upstreamCode);
                if (CollectionUtils.isEmpty(directDownstreamCodes)) {
                    continue;
                }

                cacheWorkflowDefinitions(directDownstreamCodes, workflowDefinitionCache);
                for (Long downstreamCode : directDownstreamCodes) {
                    if (downstreamCode == rootWorkflowDefinitionCode) {
                        // Skip cycle edge back to root; root should never appear in downstream result.
                        continue;
                    }
                    WorkflowDefinition downstreamWorkflow = workflowDefinitionCache.get(downstreamCode);
                    if (downstreamWorkflow == null) {
                        continue;
                    }
                    if (!resultCodes.add(downstreamCode)) {
                        continue;
                    }
                    if (allLevelDependent && (!filterOfflineWorkflow
                            || downstreamWorkflow.getReleaseState() != ReleaseState.OFFLINE)) {
                        frontier.add(downstreamCode);
                    }
                }
            }

            if (!allLevelDependent) {
                break;
            }
        }

        if (resultCodes.isEmpty()) {
            return Collections.emptyList();
        }

        if (filterOfflineWorkflow) {
            resultCodes = resultCodes.stream()
                    .filter(code -> {
                        WorkflowDefinition definition = workflowDefinitionCache.get(code);
                        return definition != null
                                && definition.getReleaseState() != ReleaseState.OFFLINE;
                    })
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            if (resultCodes.isEmpty()) {
                return Collections.emptyList();
            }
        }

        List<WorkflowDefinition> orderedDefinitions = new ArrayList<>();
        for (Long code : resultCodes) {
            WorkflowDefinition definition = workflowDefinitionCache.get(code);
            if (definition != null) {
                orderedDefinitions.add(definition);
            }
        }
        return orderedDefinitions;
    }

    private List<Long> queryDirectDownstreamWorkflowCodes(long upstreamWorkflowDefinitionCode) {
        List<WorkflowTaskLineage> workflowTaskLineageList =
                workflowTaskLineageDao.queryWorkFlowLineageByDept(Constants.DEFAULT_PROJECT_CODE,
                        upstreamWorkflowDefinitionCode,
                        Constants.DEPENDENT_ALL_TASK);
        if (CollectionUtils.isEmpty(workflowTaskLineageList)) {
            return Collections.emptyList();
        }
        return workflowTaskLineageList.stream()
                .map(WorkflowTaskLineage::getWorkflowDefinitionCode)
                .distinct()
                .collect(Collectors.toList());
    }

    private void cacheWorkflowDefinitions(Collection<Long> workflowDefinitionCodes,
                                          Map<Long, WorkflowDefinition> workflowDefinitionCache) {
        List<Long> missingCodes = workflowDefinitionCodes.stream()
                .filter(code -> !workflowDefinitionCache.containsKey(code))
                .collect(Collectors.toList());
        if (CollectionUtils.isEmpty(missingCodes)) {
            return;
        }
        List<WorkflowDefinition> workflowDefinitions = workflowDefinitionDao.queryByCodes(missingCodes);
        if (CollectionUtils.isEmpty(workflowDefinitions)) {
            return;
        }
        for (WorkflowDefinition workflowDefinition : workflowDefinitions) {
            workflowDefinitionCache.put(workflowDefinition.getCode(), workflowDefinition);
        }
    }

    @Override
    public int updateWorkflowLineage(long workflowDefinitionCode, List<WorkflowTaskLineage> workflowTaskLineages) {
        // Remove existing lineage first to keep data consistent
        workflowTaskLineageDao.batchDeleteByWorkflowDefinitionCode(
                Collections.singletonList(workflowDefinitionCode));

        if (CollectionUtils.isEmpty(workflowTaskLineages)) {
            log.info("Current lineage is empty, workflowDefinitionCode: {}",
                    workflowDefinitionCode);
            return 0;
        }

        int insertResult = workflowTaskLineageDao.batchInsert(workflowTaskLineages);
        if (insertResult <= 0) {
            log.error("Save workflow lineage error, workflowDefinitionCode: {}", workflowDefinitionCode);
            throw new ServiceException(Status.CREATE_WORKFLOW_LINEAGE_ERROR);
        }

        log.info("Save workflow lineage complete, workflowDefinitionCode: {}, inserted rows: {}",
                workflowDefinitionCode, insertResult);
        return insertResult;
    }

    @Override
    public int deleteWorkflowLineage(List<Long> workflowDefinitionCodes) {
        return workflowTaskLineageDao.batchDeleteByWorkflowDefinitionCode(workflowDefinitionCodes);
    }
}
