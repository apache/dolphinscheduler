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

package org.apache.dolphinscheduler.tools.lineage;

import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskLineage;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskLineageDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationLogDao;
import org.apache.dolphinscheduler.plugin.task.api.enums.DependentType;
import org.apache.dolphinscheduler.plugin.task.api.model.DependentItem;
import org.apache.dolphinscheduler.plugin.task.api.model.DependentTaskModel;
import org.apache.dolphinscheduler.plugin.task.api.parameters.DependentParameters;
import org.apache.dolphinscheduler.plugin.task.api.task.DependentLogicTaskChannelFactory;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.ListUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.Value;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MigrateLineageService {

    private static final int BATCH_SIZE = 1000;

    @Autowired
    private WorkflowTaskLineageDao workflowTaskLineageDao;

    @Autowired
    private WorkflowTaskRelationDao workflowTaskRelationDao;

    @Autowired
    private WorkflowTaskRelationLogDao workflowTaskRelationLogDao;

    @Autowired
    private TaskDefinitionLogDao taskDefinitionLogDao;

    @Autowired
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public int migrateLineageOnce(boolean rebuildLineage) {
        Map<LineageKey, WorkflowTaskLineage> lineages = getAllProcessLineages();
        if (rebuildLineage) {
            workflowTaskLineageDao.deleteAll();
        } else {
            reconcileExistingLineages(lineages);
        }

        int inserted = 0;
        for (List<WorkflowTaskLineage> batch : ListUtils.partition(new ArrayList<>(lineages.values()), BATCH_SIZE)) {
            inserted += workflowTaskLineageDao.batchInsert(batch);
        }
        return inserted;
    }

    private void reconcileExistingLineages(Map<LineageKey, WorkflowTaskLineage> lineages) {
        List<WorkflowTaskLineage> existingLineages = workflowTaskLineageDao.queryAll();
        List<Long> workflowCodes = existingLineages.stream()
                .map(WorkflowTaskLineage::getWorkflowDefinitionCode)
                .distinct()
                .collect(Collectors.toList());
        Set<Long> currentWorkflowCodes = queryWorkflowsByCodes(workflowCodes)
                .map(WorkflowDefinition::getCode)
                .collect(Collectors.toSet());

        Set<LineageKey> retained = new HashSet<>();
        List<Integer> obsoleteIds = new ArrayList<>();
        for (WorkflowTaskLineage existing : existingLineages) {
            if (!currentWorkflowCodes.contains(existing.getWorkflowDefinitionCode())) {
                continue;
            }
            LineageKey key = new LineageKey(existing);
            WorkflowTaskLineage expected = lineages.get(key);
            if (expected == null || existing.getDeptProjectCode() != expected.getDeptProjectCode()
                    || !retained.add(key)) {
                obsoleteIds.add(existing.getId());
            }
        }
        for (List<Integer> batch : ListUtils.partition(obsoleteIds, BATCH_SIZE)) {
            workflowTaskLineageDao.deleteByIds(batch);
        }
        retained.forEach(lineages::remove);
    }

    private Map<LineageKey, WorkflowTaskLineage> getAllProcessLineages() {
        List<WorkflowTaskRelationLog> relationLogs = workflowTaskRelationLogDao.queryCurrentRelations();
        Map<WorkflowTask, WorkflowTaskRelation> loggedTasks = new LinkedHashMap<>();
        for (WorkflowTaskRelationLog relation : relationLogs) {
            if (relation.getPostTaskCode() > 0) {
                loggedTasks.putIfAbsent(new WorkflowTask(relation, relation.getPostTaskCode(),
                        relation.getPostTaskVersion()), relation);
            }
        }
        validateCurrentTaskReferences(relationLogs, loggedTasks.keySet());

        Map<LineageKey, WorkflowTaskLineage> lineages = new LinkedHashMap<>();
        for (List<WorkflowTaskRelation> batch : ListUtils.partition(new ArrayList<>(loggedTasks.values()),
                BATCH_SIZE)) {
            Map<TaskVersion, List<TaskDefinitionLog>> taskDefinitions =
                    taskDefinitionLogDao.queryTaskDefineLogList(batch)
                            .stream()
                            .collect(Collectors.groupingBy(task -> new TaskVersion(task.getCode(), task.getVersion())));

            for (WorkflowTaskRelation relation : batch) {
                List<TaskDefinitionLog> definitions =
                        taskDefinitions.get(new TaskVersion(relation.getPostTaskCode(), relation.getPostTaskVersion()));
                if (definitions == null) {
                    throw new IllegalStateException("Missing task definition log for " + taskReference(relation));
                }
                for (TaskDefinitionLog definition : definitions) {
                    if (DependentLogicTaskChannelFactory.NAME.equals(definition.getTaskType())) {
                        appendTaskLineages(relation, definition.getTaskParams(), lineages);
                    }
                }
            }
        }
        resolveUpstreamProjects(lineages.values());
        return lineages;
    }

    private void validateCurrentTaskReferences(List<WorkflowTaskRelationLog> relationLogs,
                                               Set<WorkflowTask> loggedTasks) {
        for (WorkflowTaskRelationLog relation : relationLogs) {
            requireLoggedTask(loggedTasks,
                    new WorkflowTask(relation, relation.getPreTaskCode(), relation.getPreTaskVersion()));
        }
        for (WorkflowTaskRelation relation : workflowTaskRelationDao.queryCurrentRelations()) {
            requireLoggedTask(loggedTasks,
                    new WorkflowTask(relation, relation.getPreTaskCode(), relation.getPreTaskVersion()));
            requireLoggedTask(loggedTasks,
                    new WorkflowTask(relation, relation.getPostTaskCode(), relation.getPostTaskVersion()));
        }

        // Without current relations, old lineage can identify a missing task, but its version may be stale.
        Map<Long, Set<Long>> loggedTaskCodesByWorkflow = loggedTasks.stream()
                .collect(Collectors.groupingBy(WorkflowTask::getWorkflowCode,
                        Collectors.mapping(WorkflowTask::getTaskCode, Collectors.toSet())));
        for (WorkflowTaskLineage lineage : workflowTaskLineageDao.queryCurrentTaskReferencesWithoutRelations()) {
            if (!loggedTaskCodesByWorkflow.getOrDefault(lineage.getWorkflowDefinitionCode(), Collections.emptySet())
                    .contains(lineage.getTaskDefinitionCode())) {
                throw missingRelationLog(new WorkflowTask(lineage.getWorkflowDefinitionCode(),
                        lineage.getWorkflowDefinitionVersion(), lineage.getTaskDefinitionCode(),
                        lineage.getTaskDefinitionVersion()));
            }
        }
    }

    private void requireLoggedTask(Set<WorkflowTask> loggedTasks, WorkflowTask task) {
        if (task.getTaskCode() > 0 && !loggedTasks.contains(task)) {
            throw missingRelationLog(task);
        }
    }

    private IllegalStateException missingRelationLog(WorkflowTask task) {
        return new IllegalStateException(
                String.format("Missing workflow task relation log for workflowCode=%d, workflowVersion=%d, "
                        + "taskCode=%d, taskVersion=%d",
                        task.getWorkflowCode(), task.getWorkflowVersion(), task.getTaskCode(), task.getTaskVersion()));
    }

    private void resolveUpstreamProjects(Collection<WorkflowTaskLineage> lineages) {
        List<Long> upstreamWorkflowCodes = lineages.stream()
                .map(WorkflowTaskLineage::getDeptWorkflowDefinitionCode)
                .distinct()
                .collect(Collectors.toList());
        Map<Long, Long> upstreamProjects = queryWorkflowsByCodes(upstreamWorkflowCodes)
                .collect(Collectors.toMap(WorkflowDefinition::getCode, WorkflowDefinition::getProjectCode));
        for (WorkflowTaskLineage lineage : lineages) {
            lineage.setDeptProjectCode(upstreamProjects.getOrDefault(
                    lineage.getDeptWorkflowDefinitionCode(), lineage.getDeptProjectCode()));
        }
    }

    private Stream<WorkflowDefinition> queryWorkflowsByCodes(List<Long> workflowCodes) {
        return ListUtils.partition(workflowCodes, BATCH_SIZE).stream()
                .flatMap(codes -> workflowDefinitionDao.queryByCodes(codes).stream());
    }

    private String taskReference(WorkflowTaskRelation relation) {
        return String.format("workflowCode=%d, taskCode=%d, taskVersion=%d",
                relation.getWorkflowDefinitionCode(), relation.getPostTaskCode(), relation.getPostTaskVersion());
    }

    private void appendTaskLineages(WorkflowTaskRelation relation, String taskParams,
                                    Map<LineageKey, WorkflowTaskLineage> lineages) {
        String invalidParameters = "Invalid dependency parameters for " + taskReference(relation);
        DependentParameters parameters;
        try {
            parameters = JSONUtils.parseObject(taskParams, DependentParameters.class);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(invalidParameters, e);
        }
        if (parameters == null || !parameters.checkParameters()) {
            throw new IllegalArgumentException(invalidParameters);
        }
        for (DependentTaskModel taskModel : parameters.getDependence().getDependTaskList()) {
            if (taskModel == null || CollectionUtils.isEmpty(taskModel.getDependItemList())) {
                throw new IllegalArgumentException(invalidParameters);
            }
            for (DependentItem item : taskModel.getDependItemList()) {
                if (item == null || item.getProjectCode() <= 0 || item.getDefinitionCode() <= 0
                        || item.getDepTaskCode() < Constants.DEPENDENT_ALL_TASK_CODE
                        || (item.getDependentType() == DependentType.DEPENDENT_ON_TASK
                                && item.getDepTaskCode() == Constants.DEPENDENT_WORKFLOW_CODE)) {
                    throw new IllegalArgumentException(invalidParameters);
                }
                WorkflowTaskLineage lineage = new WorkflowTaskLineage();
                lineage.setWorkflowDefinitionCode(relation.getWorkflowDefinitionCode());
                lineage.setWorkflowDefinitionVersion(relation.getWorkflowDefinitionVersion());
                lineage.setTaskDefinitionCode(relation.getPostTaskCode());
                lineage.setTaskDefinitionVersion(relation.getPostTaskVersion());
                lineage.setDeptProjectCode(item.getProjectCode());
                lineage.setDeptWorkflowDefinitionCode(item.getDefinitionCode());
                lineage.setDeptTaskDefinitionCode(item.getDepTaskCode());
                lineages.putIfAbsent(new LineageKey(lineage), lineage);
            }
        }
    }

    @Value
    private static class TaskVersion {

        long code;
        int version;
    }

    @Value
    private static class WorkflowTask {

        long workflowCode;
        int workflowVersion;
        long taskCode;
        int taskVersion;

        WorkflowTask(WorkflowTaskRelation relation, long taskCode, int taskVersion) {
            this(relation.getWorkflowDefinitionCode(), relation.getWorkflowDefinitionVersion(), taskCode, taskVersion);
        }

        WorkflowTask(long workflowCode, int workflowVersion, long taskCode, int taskVersion) {
            this.workflowCode = workflowCode;
            this.workflowVersion = workflowVersion;
            this.taskCode = taskCode;
            this.taskVersion = taskVersion;
        }
    }

    @Value
    private static class LineageKey {

        long workflowCode;
        int workflowVersion;
        long taskCode;
        int taskVersion;
        long upstreamWorkflowCode;
        long upstreamTaskCode;

        LineageKey(WorkflowTaskLineage lineage) {
            workflowCode = lineage.getWorkflowDefinitionCode();
            workflowVersion = lineage.getWorkflowDefinitionVersion();
            taskCode = lineage.getTaskDefinitionCode();
            taskVersion = lineage.getTaskDefinitionVersion();
            upstreamWorkflowCode = lineage.getDeptWorkflowDefinitionCode();
            upstreamTaskCode = lineage.getDeptTaskDefinitionCode();
        }
    }

}
