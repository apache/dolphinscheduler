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

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowsServiceException;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.workflowInstance.WorkflowInstanceTaskListDTO;
import org.apache.dolphinscheduler.api.dto.workflowInstance.WorkflowInstanceVariablesDTO;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.TaskResourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskSubWorkflowPermissionChecker;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.WorkflowDefinitionServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.WorkflowInstanceServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.validator.GlobalParamsValidator;
import org.apache.dolphinscheduler.api.validator.TaskProjectValidator;
import org.apache.dolphinscheduler.api.validator.WorkflowRelationValidator;
import org.apache.dolphinscheduler.api.vo.SubWorkflowInstanceVO;
import org.apache.dolphinscheduler.api.vo.WorkflowInstanceSummaryVO;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.enums.ContextType;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.graph.DAG;
import org.apache.dolphinscheduler.common.model.TaskNodeRelation;
import org.apache.dolphinscheduler.common.utils.DateUtils;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.DependentResultTaskInstanceContext;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.TaskInstanceContext;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkerGroup;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationLogMapper;
import org.apache.dolphinscheduler.dao.model.WorkflowInstanceSummaryDto;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceContextDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceMapDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationDao;
import org.apache.dolphinscheduler.extract.master.command.RunWorkflowCommandParam;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskPluginManager;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.DependResult;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.service.expand.CuringParamsService;
import org.apache.dolphinscheduler.service.model.TaskNode;
import org.apache.dolphinscheduler.service.process.ProcessService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.google.common.collect.Lists;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class WorkflowInstanceServiceTest {

    @InjectMocks
    WorkflowInstanceServiceImpl workflowInstanceService;

    @Mock
    private TaskProjectValidator taskProjectValidator;

    @Mock
    private GlobalParamsValidator globalParamsValidator;

    @Mock
    private WorkflowRelationValidator workflowRelationValidator;

    @Mock
    ProjectDao projectDao;

    @Mock
    ProjectServiceImpl projectService;

    @Mock
    ProcessService processService;

    @Mock
    TaskInstanceDao taskInstanceDao;

    @Mock
    WorkflowInstanceDao workflowInstanceDao;

    @Mock
    WorkflowDefinitionLogMapper workflowDefinitionLogMapper;

    @Mock
    WorkflowInstanceMapper workflowInstanceMapper;

    @Mock
    WorkflowDefinitionDao workflowDefinitionDao;

    @Mock
    WorkflowTaskRelationDao workflowTaskRelationDao;

    @Mock
    WorkflowTaskRelationLogMapper workflowTaskRelationLogMapper;

    @Mock
    WorkflowDefinitionService workflowDefinitionService;

    @Mock
    UsersService usersService;

    @Mock
    TenantDao tenantDao;

    @Mock
    TaskDefinitionDao taskDefinitionDao;

    @Mock
    TaskDefinitionLogMapper taskDefinitionLogMapper;

    @Mock
    TaskResourcePermissionChecker taskResourcePermissionChecker;

    @Mock
    TaskSubWorkflowPermissionChecker taskSubWorkflowPermissionChecker;

    @Mock
    private TaskInstanceContextDao taskInstanceContextDao;

    @Mock
    CuringParamsService curingGlobalParamsService;

    @Mock
    TaskInstanceService taskInstanceService;

    @Mock
    WorkflowInstanceMapDao workflowInstanceMapDao;

    @Mock
    AlertDao alertDao;

    private String shellJson = "[{\"name\":\"\",\"preTaskCode\":0,\"preTaskVersion\":0,\"postTaskCode\":123456789,"
            + "\"postTaskVersion\":1,\"conditionType\":0,\"conditionParams\":\"{}\"},{\"name\":\"\",\"preTaskCode\":123456789,"
            + "\"preTaskVersion\":1,\"postTaskCode\":123451234,\"postTaskVersion\":1,\"conditionType\":0,\"conditionParams\":\"{}\"}]";

    private String taskJson =
            "[{\"name\":\"shell1\",\"description\":\"\",\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],"
                    + "\"localParams\":[],\"rawScript\":\"echo 1\",\"conditionResult\":{\"successNode\":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}},"
                    + "\"flag\":\"NORMAL\",\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\",\"failRetryTimes\":\"0\",\"failRetryInterval\":\"1\","
                    + "\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":\"\",\"timeout\":null,\"delayTime\":\"0\"},{\"name\":\"shell2\",\"description\":\"\","
                    + "\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],\"localParams\":[],\"rawScript\":\"echo 2\",\"conditionResult\":{\"successNode\""
                    + ":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}},\"flag\":\"NORMAL\",\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\","
                    + "\"failRetryTimes\":\"0\",\"failRetryInterval\":\"1\",\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":\"\",\"timeout\":null,\"delayTime\":\"0\"}]";

    private String taskRelationJson =
            "[{\"name\":\"\",\"preTaskCode\":4254865123776,\"preTaskVersion\":1,\"postTaskCode\":4254862762304,\"postTaskVersion\":1,\"conditionType\":0,"
                    + "\"conditionParams\":{}},{\"name\":\"\",\"preTaskCode\":0,\"preTaskVersion\":0,\"postTaskCode\":4254865123776,\"postTaskVersion\":1,\"conditionType\":0,\"conditionParams\":{}}]";

    private String taskDefinitionJson =
            "[{\"code\":4254862762304,\"name\":\"test1\",\"version\":1,\"description\":\"\",\"delayTime\":0,\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],"
                    + "\"localParams\":[],\"rawScript\":\"echo 1\",\"dependence\":{},\"conditionResult\":{\"successNode\":[],\"failedNode\":[]},\"waitStartTimeout\":{},\"switchResult\":{}},\"flag\":\"YES\","
                    + "\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\",\"failRetryTimes\":0,\"failRetryInterval\":1,\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":null,\"timeout\":0,"
                    + "\"environmentCode\":-1},{\"code\":4254865123776,\"name\":\"test2\",\"version\":1,\"description\":\"\",\"delayTime\":0,\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],"
                    + "\"localParams\":[],\"rawScript\":\"echo 2\",\"dependence\":{},\"conditionResult\":{\"successNode\":[],\"failedNode\":[]},\"waitStartTimeout\":{},\"switchResult\":{}},\"flag\":\"YES\","
                    + "\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\",\"failRetryTimes\":0,\"failRetryInterval\":1,\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":\"WARN\",\"timeout\":0,"
                    + "\"environmentCode\":-1}]";

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void updateWorkflowInstanceChecksCurrentRelationsOnlyWhenSyncing(boolean syncDefine) {
        ReflectionTestUtils.setField(workflowInstanceService, "workflowRelationValidator",
                new WorkflowRelationValidator(new TaskProjectValidator(taskDefinitionDao, taskDefinitionLogMapper)));
        User user = getAdminUser();
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        instance.setWorkflowDefinitionCode(46L);
        instance.setWorkflowDefinitionVersion(1);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(1L);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(definition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(definition));
        WorkflowTaskRelation currentRelation = new WorkflowTaskRelation();
        currentRelation.setProjectCode(2L);
        currentRelation.setWorkflowDefinitionCode(46L);
        when(workflowTaskRelationDao.queryByWorkflowDefinitionCode(46L))
                .thenReturn(Collections.singletonList(currentRelation));
        when(processService.saveWorkflowDefine(user, definition, syncDefine, false)).thenReturn(2);
        when(workflowInstanceDao.updateById(instance)).thenReturn(true);

        try (MockedStatic<TaskPluginManager> taskPluginManager = Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManager.when(() -> TaskPluginManager.checkTaskParameters(any(), any())).thenReturn(true);
            if (syncDefine) {
                ServiceException error = assertThrows(ServiceException.class,
                        () -> workflowInstanceService.updateWorkflowInstance(user, 1L, 1, taskRelationJson,
                                taskDefinitionJson, "2020-02-21 00:00:00", true, "[]", "[]", 0));
                Assertions.assertEquals(Status.PROJECT_WORKFLOW_NOT_MATCH.getCode(), error.getCode());
                verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), any(), any());
                verify(processService, never()).saveWorkflowDefine(any(), any(), any(), any());
                verify(processService, never()).saveTaskRelation(any(), Mockito.anyLong(), Mockito.anyLong(),
                        Mockito.anyInt(), any(), any(), any());
                verify(workflowInstanceDao, never()).updateById(any());
            } else {
                Assertions.assertNotNull(workflowInstanceService.updateWorkflowInstance(user, 1L, 1,
                        taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", false, "[]", "[]", 0));
                verify(workflowTaskRelationDao, never()).queryByWorkflowDefinitionCode(Mockito.anyLong());
                verify(workflowInstanceDao).updateById(instance);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void referencedWorkflowVersionCannotBeDeletedAndInstanceRemainsEditable(boolean syncDefine) {
        User user = getAdminUser();
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        instance.setWorkflowDefinitionCode(46L);
        instance.setWorkflowDefinitionVersion(1);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(1L);
        definition.setVersion(2);
        AtomicReference<WorkflowDefinitionLog> recordedVersion =
                new AtomicReference<>(new WorkflowDefinitionLog(definition));
        recordedVersion.get().setVersion(1);
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(definition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenAnswer(invocation -> recordedVersion.get());
        when(workflowDefinitionLogMapper.deleteByWorkflowDefinitionCodeAndVersion(46L, 1))
                .thenAnswer(invocation -> {
                    recordedVersion.set(null);
                    return 1;
                });
        when(workflowTaskRelationLogMapper.deleteByCode(46L, 1)).thenReturn(1);
        when(workflowInstanceMapper.selectCount(any())).thenReturn(1L);
        WorkflowDefinitionServiceImpl definitionService = new WorkflowDefinitionServiceImpl();
        ReflectionTestUtils.setField(definitionService, "projectService", projectService);
        ReflectionTestUtils.setField(definitionService, "workflowDefinitionDao", workflowDefinitionDao);
        ReflectionTestUtils.setField(definitionService, "workflowDefinitionLogMapper", workflowDefinitionLogMapper);
        ReflectionTestUtils.setField(definitionService, "workflowInstanceMapper", workflowInstanceMapper);
        ReflectionTestUtils.setField(definitionService, "workflowTaskRelationLogMapper", workflowTaskRelationLogMapper);
        ReflectionTestUtils.setField(definitionService, "workflowInstanceService", workflowInstanceService);

        ServiceException error = assertThrows(ServiceException.class,
                () -> definitionService.deleteWorkflowDefinitionVersion(user, 1L, 46L, 1));

        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_VERSION_IS_USED.getCode(), error.getCode());
        verify(workflowDefinitionLogMapper, never()).deleteByWorkflowDefinitionCodeAndVersion(46L, 1);
        verify(workflowTaskRelationLogMapper, never()).deleteByCode(46L, 1);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        when(processService.saveWorkflowDefine(user, definition, syncDefine, false)).thenReturn(3);
        when(workflowInstanceDao.updateById(instance)).thenReturn(true);
        try (MockedStatic<TaskPluginManager> taskPluginManager = Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManager.when(() -> TaskPluginManager.checkTaskParameters(any(), any())).thenReturn(true);

            Assertions.assertNotNull(workflowInstanceService.updateWorkflowInstance(user, 1L, 1,
                    taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", syncDefine, "[]", "[]", 0));
        }
        Assertions.assertEquals(3, instance.getWorkflowDefinitionVersion());
        verify(workflowInstanceDao).updateById(instance);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void updateWorkflowInstanceRejectsMissingRecordedVersion(boolean syncDefine) {
        User user = getAdminUser();
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        instance.setWorkflowDefinitionCode(46L);
        instance.setWorkflowDefinitionVersion(1);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(1L);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(definition));

        ServiceException error = assertThrows(ServiceException.class,
                () -> workflowInstanceService.updateWorkflowInstance(user, 1L, 1, taskRelationJson,
                        taskDefinitionJson, "2020-02-21 00:00:00", syncDefine, "[]", "[]", 0));

        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(), error.getCode());
        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), any(), any());
        verify(processService, never()).saveWorkflowDefine(any(), any(), any(), any());
        verify(workflowInstanceDao, never()).updateById(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void updateWorkflowInstanceRejectsForeignRecordedVersion(boolean syncDefine) {
        User user = new User();
        WorkflowInstance instance = new WorkflowInstance();
        instance.setProjectCode(1L);
        instance.setWorkflowDefinitionCode(42L);
        instance.setWorkflowDefinitionVersion(1);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition definition = new WorkflowDefinition();
        definition.setProjectCode(1L);
        WorkflowDefinitionLog version = new WorkflowDefinitionLog(definition);
        version.setProjectCode(2L);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        when(workflowDefinitionDao.queryByCode(42L)).thenReturn(Optional.of(definition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(42L, 1)).thenReturn(version);

        ServiceException error = assertThrows(ServiceException.class,
                () -> workflowInstanceService.updateWorkflowInstance(user, 1L, 1,
                        "[]", "[]", "2020-02-21 00:00:00", syncDefine, "[]", "[]", 0));

        Assertions.assertEquals(Status.PROJECT_WORKFLOW_NOT_MATCH.getCode(), error.getCode());
        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), any(), any());
        verify(processService, never()).saveWorkflowDefine(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void updateWorkflowInstanceRejectsForeignCurrentDefinition(boolean syncDefine) {
        User user = new User();
        WorkflowInstance instance = new WorkflowInstance();
        instance.setProjectCode(1L);
        instance.setWorkflowDefinitionCode(42L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition definition = new WorkflowDefinition();
        definition.setProjectCode(2L);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        when(workflowDefinitionDao.queryByCode(42L)).thenReturn(Optional.of(definition));

        ServiceException error = assertThrows(ServiceException.class,
                () -> workflowInstanceService.updateWorkflowInstance(user, 1L, 1,
                        "[]", "[]", "2020-02-21 00:00:00", syncDefine, "[]", "[]", 0));

        Assertions.assertEquals(Status.PROJECT_WORKFLOW_NOT_MATCH.getCode(), error.getCode());
        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), any(), any());
        verify(processService, never()).saveWorkflowDefine(any(), any(), any(), any());
    }

    @Test
    public void testQueryWorkflowInstanceList() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        User executor = new User();
        executor.setId(42);
        executor.setUserName("workflow-executor");
        String startDate = "2020-01-01 00:00:00";
        String endDate = "2020-01-02 00:00:00";
        WorkflowInstanceSummaryDto summaryDto = getWorkflowInstanceSummaryDto();
        summaryDto.setExecutorId(executor.getId());
        summaryDto.setState(WorkflowExecutionStatus.SUCCESS);
        summaryDto.setStartTime(new Date(0L));
        summaryDto.setEndTime(new Date(65_000L));
        Page<WorkflowInstanceSummaryDto> pageReturn = new Page<>(2, 10, 11);
        pageReturn.setRecords(Collections.singletonList(summaryDto));
        when(workflowInstanceDao.queryWorkflowInstanceListPaging(
                Mockito.argThat(page -> page.getCurrent() == 2 && page.getSize() == 10),
                eq(projectCode), eq(46L), eq("test"), eq(executor.getUserName()),
                Mockito.eq(new int[]{WorkflowExecutionStatus.SUCCESS.getCode()}), eq("192.168.xx.xx"),
                eq(DateUtils.stringToDate(startDate)), eq(DateUtils.stringToDate(endDate))))
                        .thenReturn(pageReturn);
        when(usersService.queryUser(Collections.singletonList(executor.getId())))
                .thenReturn(Collections.singletonList(executor));

        PageInfo<WorkflowInstanceSummaryVO> pageInfo = workflowInstanceService.queryWorkflowInstanceList(
                loginUser, projectCode, 46L, startDate, endDate, "test", executor.getUserName(),
                WorkflowExecutionStatus.SUCCESS, "192.168.xx.xx", 2, 10);

        verify(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);
        Assertions.assertEquals(11, pageInfo.getTotal());
        Assertions.assertEquals(2, pageInfo.getCurrentPage());
        Assertions.assertEquals(10, pageInfo.getPageNo());
        Assertions.assertEquals(10, pageInfo.getPageSize());
        Assertions.assertEquals(1, pageInfo.getTotalList().size());
        WorkflowInstanceSummaryVO summary = pageInfo.getTotalList().get(0);
        Assertions.assertEquals(summaryDto.getId(), summary.getId());
        Assertions.assertEquals(summaryDto.getName(), summary.getName());
        Assertions.assertEquals(executor.getUserName(), summary.getExecutorName());
        Assertions.assertEquals("1m 5s", summary.getDuration());
    }

    @Test
    public void testQueryWorkflowInstanceListWithEmptyDatesAndMissingExecutor() {
        User loginUser = getAdminUser();
        WorkflowInstanceSummaryDto summaryDto = getWorkflowInstanceSummaryDto();
        summaryDto.setExecutorId(42);
        Page<WorkflowInstanceSummaryDto> pageReturn = new Page<>(1, 10, 1);
        pageReturn.setRecords(Collections.singletonList(summaryDto));
        when(workflowInstanceDao.queryWorkflowInstanceListPaging(
                Mockito.any(Page.class), eq(1L), eq(0L), eq(""), eq(""), eq(null), eq(null), eq(null), eq(null)))
                        .thenReturn(pageReturn);
        when(usersService.queryUser(Collections.singletonList(42))).thenReturn(Collections.emptyList());

        PageInfo<WorkflowInstanceSummaryVO> pageInfo = workflowInstanceService.queryWorkflowInstanceList(
                loginUser, 1L, 0L, "", "", "", "", null, null, 1, 10);

        Assertions.assertEquals(1, pageInfo.getTotal());
        Assertions.assertEquals(1, pageInfo.getTotalList().size());
        Assertions.assertNull(pageInfo.getTotalList().get(0).getExecutorName());
    }

    @Test
    public void testQueryWorkflowInstanceListRejectsInvalidDate() {
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> workflowInstanceService.queryWorkflowInstanceList(
                        getAdminUser(), 1L, 46L, "20200101 00:00:00", "2020-01-02 00:00:00",
                        "", "", null, null, 1, 10));
        Mockito.verifyNoInteractions(workflowInstanceDao);
    }

    @Test
    public void testQueryWorkflowInstanceListRejectsUserWithoutViewPermission() {
        User loginUser = getAdminUser();
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, loginUser.getUserName(), 1L))
                .when(projectService).checkProjectPermission(loginUser, 1L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> workflowInstanceService.queryWorkflowInstanceList(
                        loginUser, 1L, 46L, "", "", "", "", null, null, 1, 10));
        Mockito.verifyNoInteractions(workflowInstanceDao);
    }

    @Test
    public void queryByTriggerCode() {
        long projectCode = 666L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // project auth fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.PROJECT_NOT_FOUND))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND,
                () -> workflowInstanceService.queryByTriggerCode(loginUser, projectCode, 999L));

        // project auth success, trigger code null returns empty list
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        List<WorkflowInstanceSummaryVO> nullTriggerRes =
                workflowInstanceService.queryByTriggerCode(loginUser, projectCode, null);
        Assertions.assertTrue(nullTriggerRes.isEmpty());

        when(workflowInstanceDao.queryByTriggerCode(999L)).thenReturn(new ArrayList<>());
        List<WorkflowInstanceSummaryVO> emptyRes =
                workflowInstanceService.queryByTriggerCode(loginUser, projectCode, 999L);
        Assertions.assertTrue(emptyRes.isEmpty());
    }

    @Test
    public void testTriggerQueryChecksActualInstanceProject() {
        User user = getAdminUser();
        when(projectDao.queryByCode(1L)).thenReturn(getProject(1L));
        WorkflowInstanceSummaryDto instance = new WorkflowInstanceSummaryDto();
        instance.setId(10);
        instance.setProjectCode(2L);
        when(workflowInstanceDao.queryByTriggerCode(999L)).thenReturn(Collections.singletonList(instance));
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectService).checkProjectPermission(user, 2L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> workflowInstanceService.queryByTriggerCode(user, 1L, 999L));
    }

    @Test
    public void testParentQueryChecksActualChildAndParentProjects() {
        User user = getAdminUser();
        when(projectDao.queryByCode(1L)).thenReturn(getProject(1L));
        WorkflowInstance child = new WorkflowInstance();
        child.setProjectCode(2L);
        child.setIsSubWorkflow(Flag.YES);
        when(processService.findWorkflowInstanceDetailById(10)).thenReturn(Optional.of(child));
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectService).checkProjectPermission(user, 2L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> workflowInstanceService.queryParentInstanceBySubId(user, 1L, 10));
        verify(processService, never()).findParentWorkflowInstance(10);

        doNothing().when(projectService).checkProjectPermission(user, 2L, ProjectPermission.VIEW);
        WorkflowInstance parent = new WorkflowInstance();
        parent.setProjectCode(3L);
        when(processService.findParentWorkflowInstance(10)).thenReturn(parent);
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectService).checkProjectPermission(user, 3L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> workflowInstanceService.queryParentInstanceBySubId(user, 1L, 10));
    }

    @Test
    public void testQueryTopNLongestRunningWorkflowInstance() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);
        int size = 10;
        String startTime = "2020-01-01 00:00:00";
        String endTime = "2020-08-02 00:00:00";

        // project auth fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.PROJECT_NOT_FOUND))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND, () -> workflowInstanceService
                .queryTopNLongestRunningWorkflowInstance(loginUser, projectCode, size, startTime, endTime));

        // project auth success
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.NEGTIVE_SIZE_NUMBER_ERROR, () -> workflowInstanceService
                .queryTopNLongestRunningWorkflowInstance(loginUser, projectCode, -1, startTime, endTime));

        when(workflowInstanceDao.queryTopNWorkflowInstance(Mockito.eq(size), Mockito.any(), Mockito.any(),
                Mockito.eq(WorkflowExecutionStatus.SUCCESS), Mockito.eq(projectCode)))
                        .thenReturn(new ArrayList<>());
        List<WorkflowInstanceSummaryVO> successRes =
                workflowInstanceService.queryTopNLongestRunningWorkflowInstance(loginUser,
                        projectCode, size, startTime, endTime);

        Assertions.assertNotNull(successRes);
    }

    @Test
    public void testTopNLongestRunningProcessInstanceFailure() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);
        int size = 10;
        String startTime = "2020-01-01 00:00:00";
        String endTime = "2020-08-02 00:00:00";

        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.START_TIME_BIGGER_THAN_END_TIME_ERROR,
                () -> workflowInstanceService.queryTopNLongestRunningWorkflowInstance(loginUser, projectCode, size,
                        endTime, startTime));

        assertThrowsServiceException(Status.DATA_IS_NULL,
                () -> workflowInstanceService.queryTopNLongestRunningWorkflowInstance(loginUser, projectCode, size,
                        null, endTime));

        assertThrowsServiceException(Status.DATA_IS_NULL,
                () -> workflowInstanceService.queryTopNLongestRunningWorkflowInstance(loginUser, projectCode, size,
                        startTime, null));
    }

    @Test
    public void testQueryWorkflowInstanceById() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // project auth fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.PROJECT_NOT_FOUND))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND,
                () -> workflowInstanceService.queryWorkflowInstanceById(loginUser, projectCode, 1));

        // project auth success
        WorkflowInstance workflowInstance = getProcessInstance();
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setProjectCode(projectCode);
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        when(processService.findWorkflowInstanceDetailById(workflowInstance.getId()))
                .thenReturn(Optional.of(workflowInstance));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(workflowInstance.getWorkflowDefinitionCode(),
                workflowInstance.getWorkflowDefinitionVersion()))
                        .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        WorkflowInstance successRes = workflowInstanceService.queryWorkflowInstanceById(loginUser, projectCode, 1);
        Assertions.assertNotNull(successRes);

        // worker group null
        WorkflowInstance workerNullRes = workflowInstanceService.queryWorkflowInstanceById(loginUser, projectCode, 1);
        Assertions.assertNotNull(workerNullRes);

        // worker group exist
        WorkerGroup workerGroup = getWorkGroup();
        WorkflowInstance workerExistRes = workflowInstanceService.queryWorkflowInstanceById(loginUser, projectCode, 1);
        Assertions.assertNotNull(workerExistRes);

        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(workflowInstance.getWorkflowDefinitionCode(),
                workflowInstance.getWorkflowDefinitionVersion())).thenReturn(null);
        assertThrowsServiceException(Status.WORKFLOW_DEFINITION_NOT_EXIST,
                () -> workflowInstanceService.queryWorkflowInstanceById(loginUser, projectCode, 1));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void movedDefinitionDoesNotTransferHistoricalInstanceAccess(boolean variables) {
        User viewer = getAdminUser();
        viewer.setUserType(UserType.GENERAL_USER);
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition movedDefinition = new WorkflowDefinition();
        movedDefinition.setProjectCode(2L);
        Mockito.lenient().when(workflowDefinitionDao.queryByCode(instance.getWorkflowDefinitionCode()))
                .thenReturn(Optional.of(movedDefinition));
        Mockito.lenient().when(projectDao.queryByCode(2L)).thenReturn(getProject(2L));
        if (variables) {
            when(workflowInstanceDao.queryDetailById(1)).thenReturn(instance);
        } else {
            when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        }

        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST, () -> {
            if (variables) {
                workflowInstanceService.viewVariables(viewer, 2L, 1);
            } else {
                workflowInstanceService.queryTaskListByWorkflowInstanceId(viewer, 2L, 1);
            }
        });
        Mockito.verifyNoInteractions(taskInstanceDao, taskInstanceContextDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void originalProjectCanStillReadHistoricalInstanceAfterMove(boolean variables) {
        User viewer = getAdminUser();
        viewer.setUserType(UserType.GENERAL_USER);
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        instance.setCommandType(CommandType.SCHEDULER);
        instance.setScheduleTime(new Date());
        instance.setGlobalParams("");
        WorkflowDefinition movedDefinition = new WorkflowDefinition();
        movedDefinition.setProjectCode(2L);
        Mockito.lenient().when(workflowDefinitionDao.queryByCode(instance.getWorkflowDefinitionCode()))
                .thenReturn(Optional.of(movedDefinition));
        Mockito.lenient().when(projectDao.queryByCode(1L)).thenReturn(getProject(1L));
        if (variables) {
            when(workflowInstanceDao.queryDetailById(1)).thenReturn(instance);
        } else {
            when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        }
        Assertions.assertDoesNotThrow(() -> {
            if (variables) {
                workflowInstanceService.viewVariables(viewer, 1L, 1);
            } else {
                workflowInstanceService.queryTaskListByWorkflowInstanceId(viewer, 1L, 1);
            }
        });
    }

    @Test
    public void testQueryTaskListByWorkflowInstanceId() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // project auth fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.PROJECT_NOT_FOUND))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND,
                () -> workflowInstanceService.queryTaskListByWorkflowInstanceId(loginUser, projectCode, 1));

        // project auth success
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        TaskInstance taskInstance = new TaskInstance();
        taskInstance.setId(0);
        taskInstance.setTaskType("SHELL");
        List<TaskInstance> taskInstanceList = new ArrayList<>();
        taskInstanceList.add(taskInstance);
        TaskInstanceContext taskInstanceContext = new TaskInstanceContext();
        taskInstanceContext.setTaskInstanceId(0);
        taskInstanceContext.setContextType(ContextType.DEPENDENT_RESULT_CONTEXT);
        DependentResultTaskInstanceContext dependentResultTaskInstanceContext =
                new DependentResultTaskInstanceContext();
        dependentResultTaskInstanceContext.setContextType(ContextType.DEPENDENT_RESULT_CONTEXT);
        dependentResultTaskInstanceContext.setProjectCode(projectCode);
        dependentResultTaskInstanceContext.setDependentResult(DependResult.SUCCESS);
        taskInstanceContext.setTaskInstanceContext(
                Lists.asList(dependentResultTaskInstanceContext, new DependentResultTaskInstanceContext[0]));
        List<Integer> taskInstanceIdList = new ArrayList<>();
        taskInstanceIdList.add(0);
        when(processService.findWorkflowInstanceDetailById(workflowInstance.getId()))
                .thenReturn(Optional.of(workflowInstance));
        when(taskInstanceDao.queryValidTaskListByWorkflowInstanceId(workflowInstance.getId()))
                .thenReturn(taskInstanceList);
        when(taskInstanceContextDao.batchQueryByTaskInstanceIdsAndContextType(taskInstanceIdList,
                ContextType.DEPENDENT_RESULT_CONTEXT))
                        .thenReturn(Lists.asList(taskInstanceContext, new TaskInstanceContext[0]));
        WorkflowInstanceTaskListDTO successRes =
                workflowInstanceService.queryTaskListByWorkflowInstanceId(loginUser, projectCode, 1);
        Assertions.assertEquals(WorkflowExecutionStatus.SUCCESS.toString(), successRes.getWorkflowInstanceState());
        Assertions.assertEquals(1, successRes.getTaskList().size());
    }

    @Test
    public void testQuerySubWorkflowInstanceByTaskId() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // project auth fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.PROJECT_NOT_FOUND))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, projectCode, 1));

        // task null
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        when(taskInstanceDao.queryById(1)).thenReturn(null);
        assertThrowsServiceException(Status.TASK_INSTANCE_NOT_EXISTS,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, projectCode, 1));

        // task not sub process
        TaskInstance taskInstance = getTaskInstance();
        taskInstance.setTaskType("HTTP");
        taskInstance.setProjectCode(projectCode);
        taskInstance.setWorkflowInstanceId(1);
        when(taskInstanceDao.queryById(1)).thenReturn(taskInstance);
        assertThrowsServiceException(Status.TASK_INSTANCE_NOT_SUB_WORKFLOW_INSTANCE,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, projectCode, 1));

        taskInstance.setProjectCode(0L);
        assertThrowsServiceException(Status.TASK_INSTANCE_NOT_EXISTS,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, projectCode, 1));

        taskInstance.setProjectCode(projectCode);
        // sub process not exist
        TaskInstance subTask = getTaskInstance();
        subTask.setTaskType("SUB_WORKFLOW");
        subTask.setProjectCode(projectCode);
        subTask.setWorkflowInstanceId(1);
        when(taskInstanceDao.queryById(subTask.getId())).thenReturn(subTask);
        when(processService.findSubWorkflowInstance(subTask.getWorkflowInstanceId(), subTask.getId())).thenReturn(null);
        assertThrowsServiceException(Status.SUB_WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, projectCode, 1));

        // sub process exist
        WorkflowInstance workflowInstance = getProcessInstance();
        when(processService.findSubWorkflowInstance(taskInstance.getWorkflowInstanceId(), taskInstance.getId()))
                .thenReturn(workflowInstance);
        SubWorkflowInstanceVO subprocessExistRes =
                workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, projectCode, 1);
        Assertions.assertEquals(workflowInstance.getId(), subprocessExistRes.getSubWorkflowInstanceId());
        Assertions.assertEquals(workflowInstance.getProjectCode(), subprocessExistRes.getProjectCode());
    }

    @Test
    void subWorkflowNavigationUsesPersistedProjectsAfterDefinitionMoves() {
        User loginUser = getAdminUser();
        TaskInstance task = getTaskInstance();
        task.setProjectCode(1L);
        task.setTaskType("SUB_WORKFLOW");
        task.setWorkflowInstanceId(1);
        WorkflowInstance child = getProcessInstance();
        child.setProjectCode(4294967296L);
        when(taskInstanceDao.queryById(task.getId())).thenReturn(task);
        when(processService.findSubWorkflowInstance(task.getWorkflowInstanceId(), task.getId())).thenReturn(child);
        TaskDefinition movedDefinition = new TaskDefinition();
        movedDefinition.setProjectCode(2L);
        when(taskDefinitionDao.queryByCode(task.getTaskCode())).thenReturn(movedDefinition);

        SubWorkflowInstanceVO response =
                workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, 1L, task.getId());

        Assertions.assertEquals(child.getId(), response.getSubWorkflowInstanceId());
        Assertions.assertEquals(child.getProjectCode(), response.getProjectCode());
        verify(projectService).checkProjectPermission(loginUser, child.getProjectCode(), ProjectPermission.VIEW);
        verify(taskDefinitionDao, never()).queryByCode(Mockito.anyLong());
    }

    @Test
    void subWorkflowNavigationRejectsTaskOutsideRequestedProjectWithoutCurrentDefinition() {
        User loginUser = getAdminUser();
        TaskInstance task = getTaskInstance();
        task.setProjectCode(2L);
        task.setTaskType("SUB_WORKFLOW");
        task.setWorkflowInstanceId(1);
        when(taskInstanceDao.queryById(task.getId())).thenReturn(task);

        assertThrowsServiceException(Status.TASK_INSTANCE_NOT_EXISTS,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, 1L, task.getId()));

        verify(processService, never()).findSubWorkflowInstance(Mockito.anyInt(), Mockito.anyInt());
    }

    @Test
    void subWorkflowNavigationRequiresViewOnChildProject() {
        User loginUser = getAdminUser();
        TaskInstance task = getTaskInstance();
        task.setProjectCode(1L);
        task.setTaskType("SUB_WORKFLOW");
        task.setWorkflowInstanceId(1);
        WorkflowInstance child = getProcessInstance();
        child.setProjectCode(2L);
        when(taskInstanceDao.queryById(task.getId())).thenReturn(task);
        when(processService.findSubWorkflowInstance(task.getWorkflowInstanceId(), task.getId())).thenReturn(child);
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM)).when(projectService)
                .checkProjectPermission(loginUser, 2L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> workflowInstanceService.querySubWorkflowInstanceByTaskId(loginUser, 1L, task.getId()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void editingInstanceRejectsDifferentCurrentDefinitionProject(boolean syncDefine) {
        User loginUser = getAdminUser();
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(2L);
        when(processService.findWorkflowInstanceDetailById(instance.getId())).thenReturn(Optional.of(instance));
        when(workflowDefinitionDao.queryByCode(instance.getWorkflowDefinitionCode()))
                .thenReturn(Optional.of(definition));

        assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, 1L, instance.getId(),
                        taskRelationJson, taskDefinitionJson, null, syncDefine, "", "", 0));
        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), Mockito.anyList(), any());
        verify(processService, never()).saveWorkflowDefine(any(), any(), any(), any());
        verify(workflowInstanceDao, never()).updateById(any());
        Assertions.assertEquals(2L, definition.getProjectCode());
    }

    @Test
    void instanceEditingRejectsDifferentRecordedDefinitionProjectBeforeSaving() {
        stubInstanceDefinitions();
        WorkflowInstance instance = getProcessInstance();
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(workflowLogInProject(2L));
        assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                () -> workflowInstanceService.updateWorkflowInstance(getAdminUser(), 1L, 1,
                        taskRelationJson, taskDefinitionJson, null, true, "", "", 0));
        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), Mockito.anyList(), any());
        verify(workflowInstanceDao, never()).updateById(any());
    }

    @Test
    void instanceEditingRejectsForgedTaskProjectBeforeSaving() {
        stubInstanceDefinitions();
        User user = getAdminUser();
        WorkflowInstance instance = getProcessInstance();
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
        TaskDefinition foreignTask = new TaskDefinition();
        foreignTask.setCode(4254862762304L);
        foreignTask.setProjectCode(2L);
        when(taskDefinitionDao.queryByCodes(Mockito.anyCollection()))
                .thenReturn(Collections.singletonList(foreignTask));
        TaskProjectValidator validator = new TaskProjectValidator(taskDefinitionDao, taskDefinitionLogMapper);
        org.springframework.test.util.ReflectionTestUtils.setField(workflowInstanceService, "taskProjectValidator",
                validator);
        org.springframework.test.util.ReflectionTestUtils.setField(workflowInstanceService, "workflowRelationValidator",
                new WorkflowRelationValidator(validator));
        try (MockedStatic<TaskPluginManager> plugins = Mockito.mockStatic(TaskPluginManager.class)) {
            plugins.when(() -> TaskPluginManager.checkTaskParameters(any(), any())).thenReturn(true);
            assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                    () -> workflowInstanceService.updateWorkflowInstance(user, 1L, 1,
                            taskRelationJson, taskDefinitionJson, null, true, "", "", 0));
        }
        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), Mockito.anyList(), any());
        verify(processService, never()).saveWorkflowDefine(any(), any(), any(), any());
        verify(workflowInstanceDao, never()).updateById(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void detailAndGanttRejectInstanceFromAnotherProject(boolean gantt) {
        WorkflowInstance instance = getProcessInstance();
        instance.setProjectCode(1L);
        WorkflowDefinitionLog log = workflowLogInProject(2L);
        User user = getAdminUser();
        if (gantt) {
            when(workflowInstanceDao.queryDetailById(1)).thenReturn(instance);
            when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1)).thenReturn(log);
            assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                    () -> workflowInstanceService.viewGantt(user, 2L, 1));
        } else {
            when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(instance));
            assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                    () -> workflowInstanceService.queryWorkflowInstanceById(user, 2L, 1));
        }
    }

    @Test
    public void testUpdateWorkflowInstance() {
        stubInstanceDefinitions();
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // project write permission fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM, projectCode))
                .when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                        shellJson, taskJson, "2020-02-21 00:00:00", true, "", "", 0));

        // process instance null
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        doNothing()
                .when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.empty());
        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                        shellJson, taskJson, "2020-02-21 00:00:00", true, "", "", 0));

        // process instance not finish
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.ofNullable(workflowInstance));
        workflowInstance.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);
        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_STATE_OPERATION_ERROR,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                        shellJson, taskJson, "2020-02-21 00:00:00", true, "", "", 0));

        // process instance finish
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        workflowInstance.setTimeout(3000);
        workflowInstance.setCommandType(CommandType.STOP);
        workflowInstance.setWorkflowDefinitionCode(46L);
        workflowInstance.setWorkflowDefinitionVersion(1);
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setId(1);
        workflowDefinition.setUserId(1);
        workflowDefinition.setProjectCode(projectCode);
        Tenant tenant = getTenant();
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        when(tenantDao.queryByCode("root")).thenReturn(Optional.of(tenant));
        when(processService.getTenantForWorkflow(Mockito.anyString(), Mockito.anyInt()))
                .thenReturn(tenant.getTenantCode());
        when(workflowInstanceDao.updateById(workflowInstance)).thenReturn(true);
        when(processService.saveWorkflowDefine(loginUser, workflowDefinition, Boolean.TRUE, Boolean.FALSE))
                .thenReturn(1);

        List<TaskDefinitionLog> taskDefinitionLogs = JSONUtils.toList(taskDefinitionJson, TaskDefinitionLog.class);
        Mockito.doNothing().when(workflowDefinitionService).checkWorkflowNodeList(taskRelationJson, taskDefinitionLogs);

        try (
                MockedStatic<TaskPluginManager> taskPluginManagerMockedStatic =
                        Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManagerMockedStatic
                    .when(() -> TaskPluginManager.checkTaskParameters(Mockito.any(), Mockito.any()))
                    .thenReturn(true);
            WorkflowDefinition processInstanceFinishRes =
                    workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                            taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", true, "", "", 0);
            Assertions.assertNotNull(processInstanceFinishRes);

            final RunWorkflowCommandParam runWorkflowCommandParam = RunWorkflowCommandParam.builder()
                    .commandParams(Lists.newArrayList(Property.builder()
                            .prop("name")
                            .direct(Direct.IN)
                            .type(DataType.VARCHAR)
                            .value("commandParam")
                            .build()))
                    .timeZone("Asia/Shanghai")
                    .build();
            workflowInstance.setCommandParam(JSONUtils.toJsonString(runWorkflowCommandParam));
            WorkflowDefinition processInstanceFinishRes2 =
                    workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                            taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", true, "", "", 0);
            Assertions.assertNotNull(processInstanceFinishRes2);

            // success
            when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
            when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                    .thenReturn(new WorkflowDefinitionLog(workflowDefinition));

            when(processService.saveWorkflowDefine(loginUser, workflowDefinition, Boolean.FALSE, Boolean.FALSE))
                    .thenReturn(1);
            WorkflowDefinition successRes = workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                    taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", Boolean.FALSE, "", "", 0);
            Assertions.assertNotNull(successRes);
        }
        Mockito.verify(taskResourcePermissionChecker, Mockito.times(3))
                .checkPermission(eq(projectCode), Mockito.anyList());
        Mockito.verify(taskSubWorkflowPermissionChecker, Mockito.times(3))
                .checkPermission(eq(loginUser), Mockito.anyList(), Mockito.any(WorkflowDefinition.class),
                        Mockito.anyList());
    }

    @Test
    public void testUpdateWorkflowInstanceRejectsDuplicateGlobalParams() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setProjectCode(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        doNothing().when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        ReflectionTestUtils.setField(workflowInstanceService, "globalParamsValidator", new GlobalParamsValidator());
        String duplicateGlobalParams =
                "[{\"prop\":\"app_name\",\"value\":\"A\"},{\"prop\":\"app_name\",\"value\":\"B\"}]";

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                        taskRelationJson, taskDefinitionJson, null, true, duplicateGlobalParams, "", 0));
        Assertions.assertTrue(exception.getMessage().contains("Duplicate global param key: app_name"));

        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), Mockito.anyList(), any());
        verify(workflowInstanceDao, never()).updateById(any());
    }

    @Test
    public void testUpdateWorkflowInstanceRejectsBlankGlobalParamsKey() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setProjectCode(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        doNothing().when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        ReflectionTestUtils.setField(workflowInstanceService, "globalParamsValidator", new GlobalParamsValidator());
        String blankKeyGlobalParams = "[{\"prop\":\"   \",\"value\":\"A\"}]";

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                        taskRelationJson, taskDefinitionJson, null, true, blankKeyGlobalParams, "", 0));
        Assertions.assertTrue(exception.getMessage().contains("Global param key cannot be empty"));

        verify(processService, never()).saveTaskDefine(any(), Mockito.anyLong(), Mockito.anyList(), any());
        verify(workflowInstanceDao, never()).updateById(any());
    }

    @Test
    public void testUpdateWorkflowInstanceShouldRejectUnavailableSubWorkflow() {
        stubInstanceDefinitions();
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(projectCode);
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(definition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(definition));

        doNothing().when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(taskSubWorkflowPermissionChecker)
                .checkPermission(eq(loginUser), Mockito.anyList(), Mockito.any(WorkflowDefinition.class),
                        Mockito.anyList());

        try (
                MockedStatic<TaskPluginManager> taskPluginManagerMockedStatic =
                        Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManagerMockedStatic
                    .when(() -> TaskPluginManager.checkTaskParameters(Mockito.any(), Mockito.any()))
                    .thenReturn(true);

            assertThrowsServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                    () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                            taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", true, "", "", 0));
        }

        Mockito.verify(processService, Mockito.never())
                .saveTaskDefine(eq(loginUser), eq(projectCode), Mockito.anyList(), eq(Boolean.TRUE));
    }

    @Test
    public void testUpdateWorkflowInstanceShouldRejectUnknownPreTaskCode() {
        stubInstanceDefinitions();
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setProjectCode(projectCode);
        workflowDefinition.setCode(46L);

        doNothing().when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        when(processService.saveTaskDefine(eq(loginUser), eq(projectCode), Mockito.anyList(), eq(Boolean.TRUE)))
                .thenReturn(1);
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        // transformTask rejects the relation referencing a preTaskCode without task definition
        doThrow(new ServiceException(Status.WORKFLOW_DAG_IS_INVALID, "123451235"))
                .when(workflowDefinitionService).checkWorkflowNodeList(Mockito.anyString(), Mockito.anyList());

        try (
                MockedStatic<TaskPluginManager> taskPluginManagerMockedStatic =
                        Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManagerMockedStatic
                    .when(() -> TaskPluginManager.checkTaskParameters(Mockito.any(), Mockito.any()))
                    .thenReturn(true);

            assertThrowsServiceException(Status.WORKFLOW_DAG_IS_INVALID,
                    () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                            taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", true, "", "", 0));
        }

        // no invalid relation and no new definition version may be persisted when the check fails
        Mockito.verify(processService, Mockito.never())
                .saveTaskRelation(Mockito.any(), Mockito.anyLong(), Mockito.anyLong(), Mockito.anyInt(),
                        Mockito.anyList(), Mockito.anyList(), Mockito.anyBoolean());
        Mockito.verify(processService, Mockito.never())
                .saveWorkflowDefine(Mockito.any(), Mockito.any(), Mockito.anyBoolean(), Mockito.anyBoolean());
    }

    @Test
    public void testUpdateWorkflowInstanceWithMismatchedProjectCode() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(2L);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));

        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                        shellJson, taskJson, "2020-02-21 00:00:00", true, "", "", 0));
        Mockito.verifyNoInteractions(workflowDefinitionDao);
    }

    @Test
    public void testUpdateWorkflowInstanceMergesSensitiveLocalParamsFromMatchingTaskVersion() {
        stubInstanceDefinitions();
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        workflowInstance.setTimeout(3000);
        workflowInstance.setCommandType(CommandType.STOP);
        workflowInstance.setWorkflowDefinitionCode(46L);
        workflowInstance.setWorkflowDefinitionVersion(1);
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setProjectCode(projectCode);

        doNothing().when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        when(workflowInstanceDao.updateById(workflowInstance)).thenReturn(true);
        when(processService.saveWorkflowDefine(loginUser, workflowDefinition, Boolean.TRUE, Boolean.FALSE))
                .thenReturn(1);
        Mockito.doNothing().when(workflowDefinitionService).checkWorkflowNodeList(any(), any());
        Mockito.doNothing().when(taskResourcePermissionChecker).checkPermission(Mockito.anyLong(), any());

        TaskDefinitionLog version1Log = new TaskDefinitionLog();
        version1Log.setCode(4254862762304L);
        version1Log.setVersion(1);
        version1Log.setTaskParams(
                "{\"localParams\":[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\",\"value\":\"old-secret\",\"sensitive\":true}],\"rawScript\":\"echo 1\"}");
        when(taskDefinitionLogMapper.queryByTaskDefinitions(any())).thenReturn(Collections.singletonList(version1Log));

        TaskDefinition currentTask = new TaskDefinition();
        currentTask.setCode(4254862762304L);
        currentTask.setTaskParams(
                "{\"localParams\":[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\",\"value\":\"new-secret\",\"sensitive\":true}]}");
        when(taskDefinitionDao.queryByCodes(any())).thenReturn(Collections.singletonList(currentTask));

        String submittedTaskDefinitionJson =
                "[{\"code\":4254862762304,\"name\":\"test1\",\"version\":1,\"description\":\"\",\"delayTime\":0,\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],"
                        + "\"localParams\":[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\",\"value\":\"******\",\"sensitive\":true}],\"rawScript\":\"echo 1\",\"dependence\":{},\"conditionResult\":{\"successNode\":[],\"failedNode\":[]},\"waitStartTimeout\":{},\"switchResult\":{}},\"flag\":\"YES\","
                        + "\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\",\"failRetryTimes\":0,\"failRetryInterval\":1,\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":null,\"timeout\":0,"
                        + "\"environmentCode\":-1},{\"code\":4254865123776,\"name\":\"test2\",\"version\":1,\"description\":\"\",\"delayTime\":0,\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],"
                        + "\"localParams\":[],\"rawScript\":\"echo 2\",\"dependence\":{},\"conditionResult\":{\"successNode\":[],\"failedNode\":[]},\"waitStartTimeout\":{},\"switchResult\":{}},\"flag\":\"YES\","
                        + "\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\",\"failRetryTimes\":0,\"failRetryInterval\":1,\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":\"WARN\",\"timeout\":0,"
                        + "\"environmentCode\":-1}]";

        ArgumentCaptor<List> savedTaskLogs = ArgumentCaptor.forClass(List.class);
        when(processService.saveTaskDefine(any(), Mockito.anyLong(), savedTaskLogs.capture(), any())).thenReturn(1);

        try (
                MockedStatic<TaskPluginManager> taskPluginManagerMockedStatic =
                        Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManagerMockedStatic
                    .when(() -> TaskPluginManager.checkTaskParameters(any(), any()))
                    .thenReturn(true);
            workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                    taskRelationJson, submittedTaskDefinitionJson, "2020-02-21 00:00:00", true, "", "", 0);
        }

        TaskDefinitionLog merged = ((List<TaskDefinitionLog>) savedTaskLogs.getValue()).stream()
                .filter(log -> log.getCode() == 4254862762304L)
                .findFirst()
                .orElseThrow(AssertionError::new);
        Assertions.assertTrue(merged.getTaskParams().contains("old-secret"));
        Assertions.assertFalse(merged.getTaskParams().contains("new-secret"));
        Assertions.assertFalse(merged.getTaskParams().contains(TaskConstants.SENSITIVE_DATA_MASK));
        verify(taskDefinitionDao, never()).queryByCodes(any());
        verify(taskDefinitionLogMapper, never()).queryByDefinitionCodeAndVersion(Mockito.anyLong(), Mockito.anyInt());
        verify(taskDefinitionLogMapper).queryByTaskDefinitions(any());
    }

    @Test
    public void testUpdateWorkflowInstancePersistsPlaintextSensitiveGlobalParams() {
        stubInstanceDefinitions();
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        workflowInstance.setTimeout(3000);
        workflowInstance.setCommandType(CommandType.STOP);
        workflowInstance.setWorkflowDefinitionCode(46L);
        workflowInstance.setWorkflowDefinitionVersion(1);
        workflowInstance.setGlobalParams(
                "[{\"prop\":\"pwd\",\"direct\":\"IN\",\"type\":\"VARCHAR\",\"value\":\"old-secret\",\"sensitive\":true}]");
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setProjectCode(projectCode);

        doNothing().when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        when(workflowInstanceDao.updateById(workflowInstance)).thenReturn(true);
        when(processService.saveTaskDefine(any(), Mockito.anyLong(), any(), any())).thenReturn(1);
        Mockito.doNothing().when(workflowDefinitionService).checkWorkflowNodeList(any(), any());
        Mockito.doNothing().when(taskResourcePermissionChecker).checkPermission(Mockito.anyLong(), any());
        when(processService.saveTaskRelation(any(), Mockito.anyLong(), Mockito.anyLong(), Mockito.anyInt(), any(),
                any(), any())).thenReturn(Constants.EXIT_CODE_SUCCESS);

        ArgumentCaptor<WorkflowDefinition> persisted = ArgumentCaptor.forClass(WorkflowDefinition.class);
        when(processService.saveWorkflowDefine(any(), persisted.capture(), eq(Boolean.TRUE), eq(Boolean.FALSE)))
                .thenReturn(1);

        String submittedGlobalParams =
                "[{\"prop\":\"pwd\",\"direct\":\"IN\",\"type\":\"VARCHAR\",\"value\":\"new-secret\",\"sensitive\":true}]";
        WorkflowDefinition updated;
        try (
                MockedStatic<TaskPluginManager> taskPluginManagerMockedStatic =
                        Mockito.mockStatic(TaskPluginManager.class)) {
            taskPluginManagerMockedStatic
                    .when(() -> TaskPluginManager.checkTaskParameters(any(), any()))
                    .thenReturn(true);
            updated = workflowInstanceService.updateWorkflowInstance(loginUser, projectCode, 1,
                    taskRelationJson, taskDefinitionJson, "2020-02-21 00:00:00", true, submittedGlobalParams, "", 0);
        }

        Assertions.assertTrue(updated.getGlobalParams().contains("new-secret"));
        Assertions.assertFalse(updated.getGlobalParams().contains("old-secret"));
        Assertions.assertTrue(persisted.getValue().getGlobalParams().contains("new-secret"));
        Assertions.assertSame(updated, persisted.getValue());
    }

    @Test
    public void testQueryParentInstanceBySubId() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // project auth fail
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.PROJECT_NOT_FOUND))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND,
                () -> workflowInstanceService.queryParentInstanceBySubId(loginUser, projectCode, 1));

        // process instance null
        Mockito.doNothing().when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.empty());
        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.queryParentInstanceBySubId(loginUser, projectCode, 1));

        // not sub process
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setProjectCode(projectCode);
        workflowInstance.setIsSubWorkflow(Flag.NO);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.ofNullable(workflowInstance));
        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_SUB_WORKFLOW_INSTANCE,
                () -> workflowInstanceService.queryParentInstanceBySubId(loginUser, projectCode, 1));

        // sub process
        workflowInstance.setIsSubWorkflow(Flag.YES);
        when(processService.findParentWorkflowInstance(1)).thenReturn(null);
        assertThrowsServiceException(Status.SUB_WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.queryParentInstanceBySubId(loginUser, projectCode, 1));

        // success
        when(processService.findParentWorkflowInstance(1)).thenReturn(workflowInstance);
        Map<String, Integer> successRes = workflowInstanceService.queryParentInstanceBySubId(loginUser, projectCode, 1);
        Assertions.assertEquals(workflowInstance.getId(), successRes.get(Constants.PARENT_WORKFLOW_INSTANCE));
    }

    @ParameterizedTest
    @CsvSource({"true,true,SUCCESS,false", "true,false,SUCCESS,false", "false,true,SUCCESS,false",
            "false,false,SUCCESS,false", "true,true,RUNNING_EXECUTION,false", "true,false,RUNNING_EXECUTION,false",
            "true,true,SUCCESS,true", "true,false,SUCCESS,true", "false,true,SUCCESS,true",
            "true,false,RUNNING_EXECUTION,true"})
    void recursiveDeletionChecksChildrenBeforeDeletingAnything(boolean allowed, boolean byDefinition,
                                                               WorkflowExecutionStatus childState,
                                                               boolean missingChildVersion) {
        User user = getAdminUser();
        WorkflowInstance parent = getProcessInstance();
        parent.setId(1);
        parent.setProjectCode(1L);
        parent.setState(WorkflowExecutionStatus.SUCCESS);
        WorkflowInstance child = getProcessInstance();
        child.setId(2);
        child.setProjectCode(2L);
        child.setWorkflowDefinitionCode(200L);
        child.setState(childState);
        WorkflowDefinitionLog parentLog = new WorkflowDefinitionLog();
        parentLog.setProjectCode(1L);
        WorkflowDefinitionLog childLog = new WorkflowDefinitionLog();
        childLog.setProjectCode(2L);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(parent));
        when(processService.findWorkflowInstanceDetailById(2)).thenReturn(Optional.of(child));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(
                parent.getWorkflowDefinitionCode(), parent.getWorkflowDefinitionVersion())).thenReturn(parentLog);
        if (missingChildVersion) {
            WorkflowDefinition childDefinition = getProcessDefinition();
            childDefinition.setProjectCode(2L);
            when(workflowDefinitionDao.queryByCode(child.getWorkflowDefinitionCode()))
                    .thenReturn(Optional.of(childDefinition));
        } else {
            when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(
                    child.getWorkflowDefinitionCode(), child.getWorkflowDefinitionVersion())).thenReturn(childLog);
        }
        when(workflowInstanceMapDao.querySubWorkflowInstanceIds(1)).thenReturn(Arrays.asList(3, 2));
        when(processService.findWorkflowInstanceDetailById(3)).thenReturn(Optional.empty());
        if (byDefinition) {
            WorkflowDefinition definition = getProcessDefinition();
            definition.setProjectCode(1L);
            when(workflowDefinitionDao.queryByCode(parent.getWorkflowDefinitionCode()))
                    .thenReturn(Optional.of(definition));
            Page<WorkflowInstance> page = new Page<>();
            page.setRecords(Collections.singletonList(parent));
            when(workflowInstanceMapper.selectPage(any(), any())).thenReturn(page);
        }
        Runnable deletion = () -> {
            if (byDefinition) {
                workflowInstanceService.deleteWorkflowInstanceByWorkflowDefinitionCode(user,
                        parent.getWorkflowDefinitionCode());
            } else {
                workflowInstanceService.deleteWorkflowInstanceById(user, 1);
            }
        };
        if (!allowed || !childState.isFinalState()) {
            if (!allowed) {
                doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM)).when(projectService)
                        .checkProjectPermission(user, 2L, ProjectPermission.DEVELOP);
            }
            assertThrowsServiceException(allowed ? Status.WORKFLOW_INSTANCE_STATE_OPERATION_ERROR
                    : Status.USER_NO_OPERATION_PERM, deletion::run);
            Mockito.verifyNoInteractions(taskInstanceService, alertDao);
            verify(workflowInstanceDao, never()).deleteById(Mockito.anyInt());
            verify(workflowInstanceMapDao, never()).deleteByParentId(Mockito.anyInt());
            verify(workflowInstanceMapDao, never()).deleteByWorkflowInstanceId(Mockito.anyInt());
        } else {
            deletion.run();
            verify(projectService).checkProjectPermission(user, 2L, ProjectPermission.DEVELOP);
            verify(workflowInstanceDao).deleteById(1);
            verify(workflowInstanceDao).deleteById(2);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void deletionRejectsOwnershipMismatchWithOrWithoutHistoricalVersion(boolean hasVersionLog) {
        User user = getAdminUser();
        WorkflowInstance instance = getProcessInstance();
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        when(processService.findWorkflowInstanceDetailById(instance.getId())).thenReturn(Optional.of(instance));
        WorkflowDefinitionLog foreignDefinition = workflowLogInProject(2L);
        if (hasVersionLog) {
            when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(
                    instance.getWorkflowDefinitionCode(), instance.getWorkflowDefinitionVersion()))
                            .thenReturn(foreignDefinition);
        } else {
            when(workflowDefinitionDao.queryByCode(instance.getWorkflowDefinitionCode()))
                    .thenReturn(Optional.of(foreignDefinition));
        }

        assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                () -> workflowInstanceService.deleteWorkflowInstanceById(user, instance.getId()));
        verify(workflowInstanceDao, never()).deleteById(Mockito.anyInt());
    }

    @Test
    void definitionDeletionPreflightsLaterPagesBeforeAnyDeletion() {
        User user = getAdminUser();
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(1L);
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(definition));
        List<WorkflowInstance> firstPage = new ArrayList<>();
        for (int id = 1; id <= 100; id++) {
            WorkflowInstance instance = getProcessInstance();
            instance.setId(id);
            instance.setState(WorkflowExecutionStatus.SUCCESS);
            firstPage.add(instance);
            when(processService.findWorkflowInstanceDetailById(id)).thenReturn(Optional.of(instance));
        }
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(workflowLogInProject(1L));
        WorkflowInstance foreignInstance = getProcessInstance();
        foreignInstance.setId(101);
        foreignInstance.setProjectCode(2L);
        Page<WorkflowInstance> first = new Page<>();
        first.setRecords(firstPage);
        Page<WorkflowInstance> second = new Page<>();
        second.setRecords(Collections.singletonList(foreignInstance));
        when(workflowInstanceMapper.selectPage(any(), any())).thenReturn(first, second);

        assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                () -> workflowInstanceService.deleteWorkflowInstanceByWorkflowDefinitionCode(user, 46L));

        Mockito.verifyNoInteractions(taskInstanceService, alertDao);
        verify(workflowInstanceDao, never()).deleteById(Mockito.anyInt());
        verify(projectService, Mockito.times(1)).checkProjectPermission(user, 1L, ProjectPermission.DEVELOP);
    }

    @Test
    public void testDeleteWorkflowInstanceById() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        Project project = getProject(projectCode);

        // workflow instance not exist
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        assertThrows(ServiceException.class,
                () -> workflowInstanceService.deleteWorkflowInstanceById(loginUser, 1));

        // not sub process
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setIsSubWorkflow(Flag.NO);
        workflowInstance.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.ofNullable(workflowInstance));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(Mockito.anyLong(), Mockito.anyInt()))
                .thenReturn(workflowLogInProject(1L));
        assertThrows(ServiceException.class,
                () -> workflowInstanceService.deleteWorkflowInstanceById(loginUser, 1));

        workflowInstance.setState(WorkflowExecutionStatus.SUCCESS);
        workflowInstance.setTimeout(3000);
        workflowInstance.setCommandType(CommandType.STOP);
        workflowInstance.setWorkflowDefinitionCode(46L);
        workflowInstance.setWorkflowDefinitionVersion(1);
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setId(1);
        workflowDefinition.setUserId(1);
        workflowDefinition.setProjectCode(0L);
        when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(workflowDefinition));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        when(processService.findWorkflowInstanceDetailById(Mockito.anyInt())).thenReturn(Optional.empty());
        assertThrows(ServiceException.class,
                () -> workflowInstanceService.deleteWorkflowInstanceById(loginUser, 1));

        workflowDefinition.setProjectCode(projectCode);
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(new WorkflowDefinitionLog(workflowDefinition));
        when(processService.findWorkflowInstanceDetailById(Mockito.anyInt())).thenReturn(Optional.of(workflowInstance));
        when(processService.deleteWorkflowInstanceById(1)).thenReturn(1);
        workflowInstanceService.deleteWorkflowInstanceById(loginUser, 1);

        when(processService.deleteWorkflowInstanceById(1)).thenReturn(0);
        Assertions.assertDoesNotThrow(() -> workflowInstanceService.deleteWorkflowInstanceById(loginUser, 1));
    }

    @Test
    public void testReadOnlyUserCannotDeleteWorkflowInstance() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setWorkflowDefinitionCode(46L);
        workflowInstance.setWorkflowDefinitionVersion(1);
        WorkflowDefinitionLog workflowDefinitionLog = new WorkflowDefinitionLog();
        workflowDefinitionLog.setProjectCode(projectCode);
        Project project = getProject(projectCode);
        when(processService.findWorkflowInstanceDetailById(1)).thenReturn(Optional.of(workflowInstance));
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(workflowDefinitionLog);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService).checkProjectPermission(loginUser, projectCode, ProjectPermission.DEVELOP);

        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> workflowInstanceService.deleteWorkflowInstanceById(loginUser, 1));
        Mockito.verify(processService, Mockito.never()).deleteWorkflowInstanceById(Mockito.anyInt());
    }

    @Test
    public void testViewVariables() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        doNothing().when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);

        // process instance not null
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setCommandType(CommandType.SCHEDULER);
        workflowInstance.setScheduleTime(new Date());
        workflowInstance.setGlobalParams("");
        when(workflowInstanceDao.queryDetailById(1)).thenReturn(workflowInstance);
        WorkflowInstanceVariablesDTO successRes = workflowInstanceService.viewVariables(loginUser, projectCode, 1);
        Assertions.assertNotNull(successRes);

        when(workflowInstanceDao.queryDetailById(1)).thenReturn(null);
        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.viewVariables(loginUser, projectCode, 1));

        // project auth fail
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                loginUser.getUserName(), projectCode))
                        .when(projectService)
                        .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> workflowInstanceService.viewVariables(loginUser, projectCode, 1));
    }

    @Test
    public void testViewVariables_WithTimePlaceholders() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        doNothing().when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);

        String globalParamsJson = "[{\"prop\":\"biz_date\",\"value\":\"$[yyyyMMdd]\",\"type\":\"VARCHAR\"}," +
                "{\"prop\":\"env\",\"value\":\"${ENV_TYPE}\",\"type\":\"VARCHAR\"}]";

        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setId(1);
        workflowInstance.setCommandType(CommandType.SCHEDULER);

        Calendar calendar = Calendar.getInstance();
        calendar.set(2026, Calendar.MARCH, 13, 10, 0, 0);
        workflowInstance.setScheduleTime(calendar.getTime());
        workflowInstance.setGlobalParams(globalParamsJson);
        workflowInstance.setWorkflowDefinitionCode(100L);

        when(workflowInstanceDao.queryDetailById(1)).thenReturn(workflowInstance);

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(100L);
        workflowDefinition.setProjectCode(1L);
        when(workflowDefinitionDao.queryByCode(100L)).thenReturn(Optional.of(workflowDefinition));

        WorkflowInstanceVariablesDTO result = workflowInstanceService.viewVariables(loginUser, projectCode, 1);

        List<Property> globalParams = result.getGlobalParams();
        Assertions.assertNotNull(globalParams);
        Assertions.assertEquals(2, globalParams.size());

        Property dateParam = globalParams.stream()
                .filter(p -> "biz_date".equals(p.getProp()))
                .findFirst()
                .orElse(null);
        Assertions.assertNotNull(dateParam);
        Assertions.assertEquals("20260313", dateParam.getValue(),
                "Time placeholder $[yyyyMMdd] should be replaced with schedule time");

        Property envParam = globalParams.stream()
                .filter(p -> "env".equals(p.getProp()))
                .findFirst()
                .orElse(null);
        Assertions.assertNotNull(envParam);
    }

    @Test
    public void testViewVariables_InstanceNotFound() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        doNothing().when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);

        when(workflowInstanceDao.queryDetailById(999)).thenReturn(null);

        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.viewVariables(loginUser, projectCode, 999));
    }

    @Test
    public void testViewVariables_EmptyGlobalParams() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        doNothing().when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);

        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setId(2);
        workflowInstance.setCommandType(CommandType.START_PROCESS);
        workflowInstance.setScheduleTime(new Date());
        workflowInstance.setGlobalParams("");
        workflowInstance.setWorkflowDefinitionCode(101L);

        when(workflowInstanceDao.queryDetailById(2)).thenReturn(workflowInstance);

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(101L);
        workflowDefinition.setProjectCode(1L);
        when(workflowDefinitionDao.queryByCode(101L)).thenReturn(Optional.of(workflowDefinition));

        WorkflowInstanceVariablesDTO result = workflowInstanceService.viewVariables(loginUser, projectCode, 2);

        List<Property> globalParams = result.getGlobalParams();
        Assertions.assertTrue(globalParams.isEmpty(), "Global params list should be empty when input is empty string");
    }

    @Test
    public void testViewGantt() throws Exception {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        doNothing().when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);

        WorkflowInstance workflowInstance = getProcessInstance();
        TaskInstance taskInstance = getTaskInstance();
        taskInstance.setState(TaskExecutionStatus.RUNNING_EXECUTION);
        taskInstance.setStartTime(new Date());
        when(workflowInstanceDao.queryDetailById(1)).thenReturn(workflowInstance);
        when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(
                workflowInstance.getWorkflowDefinitionCode(),
                workflowInstance.getWorkflowDefinitionVersion())).thenReturn(workflowLogInProject(projectCode));
        when(workflowInstanceDao.queryDetailById(1)).thenReturn(workflowInstance);
        DAG<Long, TaskNode, TaskNodeRelation> graph = new DAG<>();
        for (long i = 1; i <= 7; ++i) {
            graph.addNode(i, new TaskNode());
        }

        when(processService.genDagGraph(Mockito.any(WorkflowDefinition.class)))
                .thenReturn(graph);

        Assertions.assertNotNull(workflowInstanceService.viewGantt(loginUser, projectCode, 1));

        when(workflowInstanceDao.queryDetailById(1)).thenReturn(null);
        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> workflowInstanceService.viewGantt(loginUser, projectCode, 1));

        // project auth fail
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                loginUser.getUserName(), projectCode))
                        .when(projectService)
                        .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> workflowInstanceService.viewGantt(loginUser, projectCode, 1));
    }

    @Test
    public void testViewVariablesWithStartingParam() {
        long projectCode = 1L;
        User loginUser = getAdminUser();
        doNothing().when(projectService)
                .checkProjectPermission(loginUser, projectCode, ProjectPermission.VIEW);

        final RunWorkflowCommandParam runWorkflowCommandParam = RunWorkflowCommandParam.builder()
                .commandParams(Lists.newArrayList(Property.builder()
                        .prop("name")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("commandParam")
                        .build()))
                .timeZone("Asia/Shanghai")
                .build();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setCommandType(CommandType.SCHEDULER);
        workflowInstance.setScheduleTime(new Date());
        workflowInstance.setCommandParam(JSONUtils.toJsonString(runWorkflowCommandParam));

        when(workflowInstanceDao.queryDetailById(1)).thenReturn(workflowInstance);
        Assertions.assertNotNull(workflowInstanceService.viewVariables(loginUser, projectCode, 1));

        final RunWorkflowCommandParam commandParamWithEmptyTimeZone = RunWorkflowCommandParam.builder()
                .commandParams(Lists.newArrayList(Property.builder()
                        .prop("name")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("commandParam")
                        .build()))
                .build();
        workflowInstance.setCommandType(CommandType.SCHEDULER);
        workflowInstance.setScheduleTime(new Date());
        workflowInstance.setCommandParam(JSONUtils.toJsonString(commandParamWithEmptyTimeZone));
        Assertions.assertNotNull(workflowInstanceService.viewVariables(loginUser, projectCode, 1));
    }

    /**
     * get Mock Admin User
     *
     * @return admin user
     */
    private User getAdminUser() {
        User loginUser = new User();
        loginUser.setId(-1);
        loginUser.setUserName("admin");
        loginUser.setUserType(UserType.GENERAL_USER);
        return loginUser;
    }

    /**
     * get mock Project
     *
     * @param projectCode projectCode
     * @return Project
     */
    private Project getProject(long projectCode) {
        Project project = new Project();
        project.setCode(projectCode);
        project.setId(1);
        project.setName("project_test1");
        project.setUserId(1);
        return project;
    }

    /**
     * get Mock process instance
     *
     * @return process instance
     */
    private WorkflowDefinitionLog workflowLogInProject(long projectCode) {
        WorkflowDefinitionLog log = new WorkflowDefinitionLog();
        log.setProjectCode(projectCode);
        return log;
    }

    private void stubInstanceDefinitions() {
        WorkflowDefinition current = getProcessDefinition();
        current.setProjectCode(1L);
        WorkflowDefinitionLog recorded = new WorkflowDefinitionLog();
        recorded.setProjectCode(1L);
        Mockito.lenient().when(workflowDefinitionDao.queryByCode(46L)).thenReturn(Optional.of(current));
        Mockito.lenient().when(workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(46L, 1))
                .thenReturn(recorded);
    }

    private WorkflowInstance getProcessInstance() {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setProjectCode(1L);
        workflowInstance.setId(1);
        workflowInstance.setName("test_process_instance");
        workflowInstance.setWorkflowDefinitionCode(46L);
        workflowInstance.setWorkflowDefinitionVersion(1);
        workflowInstance.setStartTime(new Date());
        workflowInstance.setEndTime(new Date());
        return workflowInstance;
    }

    private WorkflowInstanceSummaryDto getWorkflowInstanceSummaryDto() {
        WorkflowInstanceSummaryDto dto = new WorkflowInstanceSummaryDto();
        dto.setId(1);
        dto.setName("test_process_instance");
        dto.setWorkflowDefinitionCode(46L);
        dto.setWorkflowDefinitionVersion(1);
        dto.setStartTime(new Date());
        dto.setEndTime(new Date());
        return dto;
    }

    /**
     * get mock processDefinition
     *
     * @return ProcessDefinition
     */
    private WorkflowDefinition getProcessDefinition() {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(46L);
        workflowDefinition.setVersion(1);
        workflowDefinition.setId(46);
        workflowDefinition.setName("test_pdf");
        workflowDefinition.setProjectCode(2L);
        workflowDefinition.setDescription("");
        return workflowDefinition;
    }

    private Tenant getTenant() {
        Tenant tenant = new Tenant();
        tenant.setId(1);
        tenant.setTenantCode("root");
        return tenant;
    }

    /**
     * get Mock worker group
     *
     * @return worker group
     */
    private WorkerGroup getWorkGroup() {
        WorkerGroup workerGroup = new WorkerGroup();
        workerGroup.setName("test_workergroup");
        return workerGroup;
    }

    /**
     * get Mock task instance
     *
     * @return task instance
     */
    private TaskInstance getTaskInstance() {
        TaskInstance taskInstance = new TaskInstance();
        taskInstance.setId(1);
        taskInstance.setName("test_task_instance");
        taskInstance.setStartTime(new Date());
        taskInstance.setEndTime(new Date());
        taskInstance.setExecutorId(-1);
        return taskInstance;
    }
}
