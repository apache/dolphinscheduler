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

package org.apache.dolphinscheduler.api.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.controller.AbstractControllerTest;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.vo.WorkflowDefinitionCopyVO;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.Priority;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.TimeoutFlag;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionTypeEnum;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkFlowRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskLineage;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;
import org.apache.dolphinscheduler.dao.mapper.ProjectMapper;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskLineageMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationMapper;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow_copy_lineage;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;"
})
@Transactional
public class WorkflowCopyLineageTest extends AbstractControllerTest {

    private static final long SOURCE_PROJECT_CODE = 8877101L;
    private static final long TARGET_PROJECT_CODE = 8877102L;
    private static final long DEPENDENT_PROJECT_CODE = 8877103L;
    private static final long SOURCE_WORKFLOW_CODE = 8877111L;
    private static final long SOURCE_TASK_CODE = 8877121L;
    private static final long EXTERNAL_TASK_CODE = 8877122L;
    private static final long REFERENCED_TASK_CODE = 8877123L;
    private static final long REMAINING_TASK_CODE = 8877124L;
    private static final long SELF_DEPENDENT_TASK_CODE = 8877125L;
    private static final long OTHER_TARGET_TASK_CODE = 8877126L;
    private static final long UNCHANGED_DEPENDENT_TASK_CODE = 8877127L;

    @Autowired
    private WorkflowDefinitionService workflowDefinitionService;
    @Autowired
    private WorkflowInstanceService workflowInstanceService;
    @Autowired
    private TaskDefinitionService taskDefinitionService;
    @Autowired
    private ProjectResourceAuthorizationService projectResourceAuthorizationService;
    @Autowired
    private WorkflowLineageService workflowLineageService;
    @Autowired
    private ProjectMapper projectMapper;
    @Autowired
    private WorkflowDefinitionMapper workflowDefinitionMapper;
    @Autowired
    private WorkflowInstanceMapper workflowInstanceMapper;
    @Autowired
    private WorkflowDefinitionLogMapper workflowDefinitionLogMapper;
    @Autowired
    private TaskDefinitionMapper taskDefinitionMapper;
    @Autowired
    private TaskDefinitionLogMapper taskDefinitionLogMapper;
    @Autowired
    private WorkflowTaskRelationMapper workflowTaskRelationMapper;
    @Autowired
    private WorkflowTaskRelationLogMapper workflowTaskRelationLogMapper;
    @Autowired
    private WorkflowTaskLineageMapper workflowTaskLineageMapper;

    @BeforeEach
    public void createSourceWorkflow() {
        for (long projectCode : Arrays.asList(SOURCE_PROJECT_CODE, TARGET_PROJECT_CODE, DEPENDENT_PROJECT_CODE)) {
            Project project = new Project();
            project.setCode(projectCode);
            project.setName("copy-lineage-" + projectCode);
            project.setUserId(user.getId());
            project.setCreateTime(new Date());
            projectMapper.insert(project);
            projectResourceAuthorizationService.grantResource(user, projectCode, ProjectResourceType.WORKER_GROUP,
                    "default");
        }
        TaskDefinitionLog task = dependentTask(SOURCE_TASK_CODE, SOURCE_PROJECT_CODE, "self-dependent",
                SOURCE_PROJECT_CODE, SOURCE_WORKFLOW_CODE, 0);
        taskDefinitionLogMapper.insert(task);
        taskDefinitionMapper.insert(new TaskDefinitionLog(task));
        WorkflowDefinition workflow = new WorkflowDefinition();
        workflow.setCode(SOURCE_WORKFLOW_CODE);
        workflow.setProjectCode(SOURCE_PROJECT_CODE);
        workflow.setName("self-dependent-source");
        workflow.setVersion(1);
        workflow.setUserId(user.getId());
        workflow.setReleaseState(ReleaseState.OFFLINE);
        workflow.setFlag(Flag.YES);
        workflow.setGlobalParams("[]");
        workflow.setCreateTime(new Date());
        workflow.setUpdateTime(new Date());
        workflowDefinitionMapper.insert(workflow);
        workflowDefinitionLogMapper.insert(new WorkflowDefinitionLog(workflow));
        WorkflowTaskRelationLog relation = relation(SOURCE_PROJECT_CODE, SOURCE_WORKFLOW_CODE, SOURCE_TASK_CODE);
        workflowTaskRelationLogMapper.insert(relation);
        workflowTaskRelationMapper.insert(new WorkflowTaskRelation(relation));
    }

    @ParameterizedTest
    @ValueSource(longs = {TARGET_PROJECT_CODE, DEPENDENT_PROJECT_CODE})
    public void savedExternalDependencyBlocksDeletingCopy(long dependentProjectCode) {
        List<WorkflowDefinitionCopyVO> copies = workflowDefinitionService.batchCopyWorkflowDefinition(user,
                SOURCE_PROJECT_CODE, String.valueOf(SOURCE_WORKFLOW_CODE), TARGET_PROJECT_CODE);
        Assertions.assertEquals(1, copies.size());
        long copiedWorkflowCode = copies.get(0).getWorkflowDefinitionCode();
        long copiedTaskCode = workflowTaskRelationMapper.queryByWorkflowDefinitionCode(copiedWorkflowCode)
                .get(0).getPostTaskCode();
        WorkflowTaskLineage selfLineage =
                workflowTaskLineageMapper.queryByWorkflowDefinitionCode(copiedWorkflowCode).get(0);
        Assertions.assertEquals(copiedWorkflowCode, selfLineage.getDeptWorkflowDefinitionCode());
        Assertions.assertEquals(TARGET_PROJECT_CODE, selfLineage.getDeptProjectCode());

        TaskDefinitionLog externalTask = dependentTask(EXTERNAL_TASK_CODE, dependentProjectCode, "external-dependent",
                TARGET_PROJECT_CODE, copiedWorkflowCode, 0);
        WorkflowDefinition externalWorkflow = workflowDefinitionService.createWorkflowDefinition(user,
                dependentProjectCode, "external-workflow", "", "[]", "[]", 0,
                JSONUtils
                        .toJsonString(Collections.singletonList(relation(dependentProjectCode, 0, EXTERNAL_TASK_CODE))),
                JSONUtils.toJsonString(Collections.singletonList(externalTask)), null,
                WorkflowExecutionTypeEnum.PARALLEL);
        WorkflowTaskLineage externalLineage =
                workflowTaskLineageMapper.queryByWorkflowDefinitionCode(externalWorkflow.getCode()).get(0);
        Assertions.assertEquals(TARGET_PROJECT_CODE, externalLineage.getDeptProjectCode());
        Assertions.assertEquals(copiedWorkflowCode, externalLineage.getDeptWorkflowDefinitionCode());
        Assertions.assertEquals(2, workflowTaskLineageMapper.queryWorkFlowLineageByDept(
                Constants.DEFAULT_PROJECT_CODE, copiedWorkflowCode, 0).size());

        ServiceException mismatchedProject = Assertions.assertThrows(ServiceException.class,
                () -> workflowLineageService.taskDependentMsg(user, SOURCE_PROJECT_CODE, copiedWorkflowCode, 0));
        Assertions.assertEquals(Status.PROJECT_WORKFLOW_NOT_MATCH.getCode(), mismatchedProject.getCode());

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> workflowDefinitionService.deleteWorkflowDefinitionByCode(user, copiedWorkflowCode));
        Assertions.assertTrue(exception.getMessage().contains("external-dependent"));
        Assertions.assertNotNull(workflowDefinitionMapper.queryByCode(copiedWorkflowCode));
        Assertions.assertNotNull(taskDefinitionMapper.queryByCode(copiedTaskCode));
        Assertions.assertFalse(workflowTaskRelationMapper.queryByWorkflowDefinitionCode(copiedWorkflowCode).isEmpty());

        workflowDefinitionService.deleteWorkflowDefinitionByCode(user, externalWorkflow.getCode());
        Assertions.assertEquals(1, workflowTaskLineageMapper.queryWorkFlowLineageByDept(
                Constants.DEFAULT_PROJECT_CODE, copiedWorkflowCode, 0).size());
        workflowDefinitionService.deleteWorkflowDefinitionByCode(user, copiedWorkflowCode);
        Assertions.assertNull(workflowDefinitionMapper.queryByCode(copiedWorkflowCode));
        Assertions.assertNull(taskDefinitionMapper.queryByCode(copiedTaskCode));
        Assertions.assertTrue(workflowTaskLineageMapper.queryWorkFlowLineageByDept(
                Constants.DEFAULT_PROJECT_CODE, copiedWorkflowCode, 0).isEmpty());
    }

    @Test
    public void savedCrossProjectDependencyAppearsInLineageAndBlocksTaskRemoval() {
        TaskDefinitionLog remainingTask = shellTask(REMAINING_TASK_CODE, "remaining-task");
        WorkflowDefinition upstreamWorkflow = createUpstreamWorkflow(remainingTask,
                shellTask(REFERENCED_TASK_CODE, "referenced-task"));
        long upstreamWorkflowCode = upstreamWorkflow.getCode();
        long downstreamWorkflowCode = createCrossProjectDependent(upstreamWorkflowCode).getCode();
        WorkflowTaskLineage lineage =
                workflowTaskLineageMapper.queryByWorkflowDefinitionCode(downstreamWorkflowCode).get(0);

        Assertions.assertAll(
                () -> Assertions.assertEquals(TARGET_PROJECT_CODE, lineage.getDeptProjectCode()),
                () -> Assertions.assertTrue(workflowLineageService
                        .queryWorkFlowLineageByCode(user, TARGET_PROJECT_CODE, upstreamWorkflowCode)
                        .getWorkFlowRelationList()
                        .contains(new WorkFlowRelation(upstreamWorkflowCode, downstreamWorkflowCode))),
                () -> Assertions.assertTrue(workflowLineageService
                        .queryDependentWorkflowDefinitions(user, TARGET_PROJECT_CODE, upstreamWorkflowCode,
                                REFERENCED_TASK_CODE)
                        .stream()
                        .anyMatch(task -> task.getWorkflowDefinitionCode() == downstreamWorkflowCode
                                && task.getTaskDefinitionCode() == EXTERNAL_TASK_CODE)),
                () -> {
                    ServiceException exception = Assertions.assertThrows(ServiceException.class,
                            () -> workflowDefinitionService.updateWorkflowDefinition(user, TARGET_PROJECT_CODE,
                                    upstreamWorkflow.getName(), upstreamWorkflowCode, "", "[]", "[]", 0,
                                    JSONUtils.toJsonString(Collections.singletonList(
                                            relation(TARGET_PROJECT_CODE, upstreamWorkflowCode, REMAINING_TASK_CODE))),
                                    JSONUtils.toJsonString(Collections.singletonList(remainingTask)),
                                    WorkflowExecutionTypeEnum.PARALLEL));
                    Assertions.assertTrue(exception.getMessage().contains("external-dependent"));
                });
    }

    @Test
    public void projectLineageShowsCrossProjectDependentWhenItHasNoOtherEdges() throws Exception {
        WorkflowDefinition upstream = createUpstreamWorkflow(shellTask(REFERENCED_TASK_CODE, "referenced-task"));
        WorkflowDefinition downstream = createCrossProjectDependent(upstream.getCode());

        mockMvc.perform(get("/projects/{projectCode}/lineages/list", TARGET_PROJECT_CODE)
                .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.data.workFlowRelationDetailList[*].workFlowName",
                        containsInAnyOrder(upstream.getName(), downstream.getName())))
                .andExpect(jsonPath("$.data.data.workFlowRelationList[0].sourceWorkFlowCode").value(upstream.getCode()))
                .andExpect(
                        jsonPath("$.data.data.workFlowRelationList[0].targetWorkFlowCode").value(downstream.getCode()));
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "false, true", "true, true"})
    public void replacingActiveDagChecksReferencesThatSurvive(boolean syncInstance, boolean externalReference) {
        TaskDefinitionLog remaining = shellTask(REMAINING_TASK_CODE, "remaining-task");
        WorkflowDefinition original = createUpstreamWorkflow(remaining);
        long workflowCode = original.getCode();
        int originalVersion = original.getVersion();
        TaskDefinitionLog referenced = shellTask(REFERENCED_TASK_CODE, "referenced-task");
        TaskDefinitionLog selfDependent = dependentTask(SELF_DEPENDENT_TASK_CODE, TARGET_PROJECT_CODE,
                "same-workflow-dependent", TARGET_PROJECT_CODE, workflowCode, REFERENCED_TASK_CODE);
        WorkflowDefinition active = updateWorkflow(original, remaining, referenced, selfDependent);
        int activeVersion = active.getVersion();
        if (externalReference) {
            createCrossProjectDependent(workflowCode);
        }

        Executable replaceDag;
        if (syncInstance) {
            WorkflowInstance instance = new WorkflowInstance();
            instance.setName("finished-upstream-instance");
            instance.setProjectCode(TARGET_PROJECT_CODE);
            instance.setWorkflowDefinitionCode(workflowCode);
            instance.setWorkflowDefinitionVersion(originalVersion);
            instance.setState(WorkflowExecutionStatus.SUCCESS);
            instance.setCommandType(CommandType.START_PROCESS);
            instance.setGlobalParams("[]");
            instance.setExecutorId(user.getId());
            workflowInstanceMapper.insert(instance);

            replaceDag = () -> workflowInstanceService.updateWorkflowInstance(user, TARGET_PROJECT_CODE,
                    instance.getId(),
                    JSONUtils.toJsonString(Collections.singletonList(
                            relation(TARGET_PROJECT_CODE, workflowCode, REMAINING_TASK_CODE))),
                    JSONUtils.toJsonString(Collections.singletonList(remaining)), null, true, "[]", "[]", 0);
        } else {
            replaceDag = () -> workflowDefinitionService.switchWorkflowDefinitionVersion(user, TARGET_PROJECT_CODE,
                    workflowCode, originalVersion);
        }

        if (externalReference) {
            ServiceException exception = Assertions.assertThrows(ServiceException.class, replaceDag);
            Assertions.assertTrue(exception.getMessage().contains("external-dependent"));
            Assertions.assertEquals(activeVersion, workflowDefinitionMapper.queryByCode(workflowCode).getVersion());
            assertThat(workflowTaskRelationMapper.queryByWorkflowDefinitionCode(workflowCode))
                    .extracting(WorkflowTaskRelation::getPostTaskCode)
                    .containsExactlyInAnyOrder(REMAINING_TASK_CODE, REFERENCED_TASK_CODE, SELF_DEPENDENT_TASK_CODE);
        } else {
            Assertions.assertDoesNotThrow(replaceDag);
            assertThat(workflowTaskRelationMapper.queryByWorkflowDefinitionCode(workflowCode))
                    .extracting(WorkflowTaskRelation::getPostTaskCode)
                    .containsExactly(REMAINING_TASK_CODE);
            Assertions.assertTrue(workflowTaskLineageMapper.queryByWorkflowDefinitionCode(workflowCode).isEmpty());
        }
    }

    @Test
    public void replacingDagRejectsRetainingASelfReferenceToARemovedTask() {
        TaskDefinitionLog remaining = shellTask(REMAINING_TASK_CODE, "remaining-task");
        TaskDefinitionLog referenced = shellTask(REFERENCED_TASK_CODE, "referenced-task");
        WorkflowDefinition upstream = createUpstreamWorkflow(remaining, referenced);
        TaskDefinitionLog selfDependent = dependentTask(SELF_DEPENDENT_TASK_CODE, TARGET_PROJECT_CODE,
                "same-workflow-dependent", TARGET_PROJECT_CODE, upstream.getCode(), REFERENCED_TASK_CODE);
        WorkflowDefinition active = updateWorkflow(upstream, remaining, referenced, selfDependent);

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> updateWorkflow(active, remaining, selfDependent));
        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), exception.getCode());
        Assertions.assertEquals(active.getVersion(),
                workflowDefinitionMapper.queryByCode(active.getCode()).getVersion());
        assertThat(workflowTaskRelationMapper.queryByWorkflowDefinitionCode(active.getCode()))
                .extracting(WorkflowTaskRelation::getPostTaskCode)
                .containsExactlyInAnyOrder(REMAINING_TASK_CODE, REFERENCED_TASK_CODE, SELF_DEPENDENT_TASK_CODE);
    }

    @Test
    public void switchingDependentTaskVersionRebuildsLineageForTheWholeDag() {
        TaskDefinitionLog originalTarget = shellTask(REFERENCED_TASK_CODE, "original-target");
        TaskDefinitionLog newTarget = shellTask(OTHER_TARGET_TASK_CODE, "new-target");
        TaskDefinitionLog unchangedTarget = shellTask(REMAINING_TASK_CODE, "unchanged-target");
        WorkflowDefinition upstream = createUpstreamWorkflow(originalTarget, newTarget, unchangedTarget);
        TaskDefinitionLog dependent = dependentTask(EXTERNAL_TASK_CODE, DEPENDENT_PROJECT_CODE,
                "external-dependent", TARGET_PROJECT_CODE, upstream.getCode(), REFERENCED_TASK_CODE);
        TaskDefinitionLog unchangedDependent = dependentTask(UNCHANGED_DEPENDENT_TASK_CODE, DEPENDENT_PROJECT_CODE,
                "unchanged-dependent", TARGET_PROJECT_CODE, upstream.getCode(), REMAINING_TASK_CODE);
        WorkflowDefinition downstream = createWorkflow(DEPENDENT_PROJECT_CODE, "downstream-workflow",
                dependent, unchangedDependent);
        int originalTaskVersion = taskDefinitionMapper.queryByCode(EXTERNAL_TASK_CODE).getVersion();
        TaskDefinitionLog retargeted = dependentTask(EXTERNAL_TASK_CODE, DEPENDENT_PROJECT_CODE,
                "external-dependent", TARGET_PROJECT_CODE, upstream.getCode(), OTHER_TARGET_TASK_CODE);
        updateWorkflow(downstream, retargeted, unchangedDependent);

        taskDefinitionService.switchVersion(user, DEPENDENT_PROJECT_CODE, EXTERNAL_TASK_CODE, originalTaskVersion);

        assertThat(workflowLineageService.queryDependentWorkflowDefinitions(user, TARGET_PROJECT_CODE,
                upstream.getCode(), REFERENCED_TASK_CODE)).hasSize(1);
        assertThat(workflowLineageService.queryDependentWorkflowDefinitions(user, TARGET_PROJECT_CODE,
                upstream.getCode(), OTHER_TARGET_TASK_CODE)).isEmpty();
        assertThat(workflowLineageService.queryDependentWorkflowDefinitions(user, TARGET_PROJECT_CODE,
                upstream.getCode(), REMAINING_TASK_CODE)).hasSize(1);
        WorkflowDefinition updatedUpstream = updateWorkflow(upstream, originalTarget, unchangedTarget);
        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> updateWorkflow(updatedUpstream, unchangedTarget));
        Assertions.assertTrue(exception.getMessage().contains("external-dependent"));
    }

    private WorkflowDefinition updateWorkflow(WorkflowDefinition workflow, TaskDefinitionLog... tasks) {
        List<WorkflowTaskRelationLog> relations = Arrays.stream(tasks)
                .map(task -> relation(workflow.getProjectCode(), workflow.getCode(), task.getCode()))
                .collect(Collectors.toList());
        return workflowDefinitionService.updateWorkflowDefinition(user, workflow.getProjectCode(), workflow.getName(),
                workflow.getCode(), "", "[]", "[]", 0, JSONUtils.toJsonString(relations),
                JSONUtils.toJsonString(Arrays.asList(tasks)), WorkflowExecutionTypeEnum.PARALLEL);
    }

    private WorkflowDefinition createUpstreamWorkflow(TaskDefinitionLog... tasks) {
        return createWorkflow(TARGET_PROJECT_CODE, "upstream-workflow", tasks);
    }

    private WorkflowDefinition createWorkflow(long projectCode, String name, TaskDefinitionLog... tasks) {
        List<WorkflowTaskRelationLog> relations = Arrays.stream(tasks)
                .map(task -> relation(projectCode, 0, task.getCode()))
                .collect(Collectors.toList());
        return workflowDefinitionService.createWorkflowDefinition(user,
                projectCode, name, "", "[]", "[]", 0,
                JSONUtils.toJsonString(relations), JSONUtils.toJsonString(Arrays.asList(tasks)), null,
                WorkflowExecutionTypeEnum.PARALLEL);
    }

    private WorkflowDefinition createCrossProjectDependent(long upstreamWorkflowCode) {
        TaskDefinitionLog dependent = dependentTask(EXTERNAL_TASK_CODE, DEPENDENT_PROJECT_CODE,
                "external-dependent", TARGET_PROJECT_CODE, upstreamWorkflowCode, REFERENCED_TASK_CODE);
        return workflowDefinitionService.createWorkflowDefinition(user,
                DEPENDENT_PROJECT_CODE, "downstream-workflow", "", "[]", "[]", 0,
                JSONUtils.toJsonString(
                        Collections.singletonList(relation(DEPENDENT_PROJECT_CODE, 0, EXTERNAL_TASK_CODE))),
                JSONUtils.toJsonString(Collections.singletonList(dependent)), null,
                WorkflowExecutionTypeEnum.PARALLEL);
    }

    private TaskDefinitionLog shellTask(long code, String name) {
        return task(code, TARGET_PROJECT_CODE, name, "SHELL", "{\"rawScript\":\"echo test\"}");
    }

    private TaskDefinitionLog dependentTask(long code, long projectCode, String name,
                                            long dependentProjectCode, long dependentWorkflowCode,
                                            long dependentTaskCode) {
        return task(code, projectCode, name, "DEPENDENT",
                String.format("{\"localParams\":[],\"resourceList\":[],\"dependence\":{\"relation\":\"AND\","
                        + "\"dependTaskList\":[{\"relation\":\"AND\",\"dependItemList\":[{\"projectCode\":%d,"
                        + "\"definitionCode\":%d,\"depTaskCode\":%d,\"cycle\":\"day\",\"dateValue\":\"last1Days\"}]}]}}",
                        dependentProjectCode, dependentWorkflowCode, dependentTaskCode));
    }

    private TaskDefinitionLog task(long code, long projectCode, String name, String taskType, String taskParams) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(code);
        task.setVersion(1);
        task.setProjectCode(projectCode);
        task.setName(name);
        task.setUserId(user.getId());
        task.setTaskType(taskType);
        task.setTaskParams(taskParams);
        task.setFlag(Flag.YES);
        task.setTaskPriority(Priority.MEDIUM);
        task.setTimeoutFlag(TimeoutFlag.CLOSE);
        task.setWorkerGroup("default");
        task.setCreateTime(new Date());
        task.setUpdateTime(new Date());
        return task;
    }

    private WorkflowTaskRelationLog relation(long projectCode, long workflowCode, long taskCode) {
        WorkflowTaskRelationLog relation = new WorkflowTaskRelationLog();
        relation.setProjectCode(projectCode);
        relation.setWorkflowDefinitionCode(workflowCode);
        relation.setWorkflowDefinitionVersion(1);
        relation.setPreTaskCode(0L);
        relation.setPreTaskVersion(0);
        relation.setPostTaskCode(taskCode);
        relation.setPostTaskVersion(1);
        relation.setCreateTime(new Date());
        relation.setUpdateTime(new Date());
        return relation;
    }
}
