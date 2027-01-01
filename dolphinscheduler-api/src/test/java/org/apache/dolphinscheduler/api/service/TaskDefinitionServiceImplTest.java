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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isA;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.TaskResourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskSubWorkflowPermissionChecker;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.TaskDefinitionServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.validator.TaskProjectValidator;
import org.apache.dolphinscheduler.api.validator.WorkflowRelationValidator;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationMapper;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationDao;
import org.apache.dolphinscheduler.service.process.ProcessService;
import org.apache.dolphinscheduler.service.process.ProcessServiceImpl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class TaskDefinitionServiceImplTest {

    @InjectMocks
    private TaskDefinitionServiceImpl taskDefinitionService;

    @Mock
    private TaskProjectValidator taskProjectValidator;

    @Mock
    private WorkflowRelationValidator workflowRelationValidator;

    @Mock
    private TaskDefinitionMapper taskDefinitionMapper;

    @Mock
    private TaskDefinitionDao taskDefinitionDao;

    @Mock
    private TaskDefinitionLogMapper taskDefinitionLogMapper;

    @Mock
    private TaskDefinitionLogDao taskDefinitionLogDao;

    @Mock
    private WorkflowDefinitionService workflowDefinitionService;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private ProjectServiceImpl projectService;

    @InjectMocks
    private ProcessServiceImpl processServiceImpl;

    @Mock
    private ProcessService processService;

    @Mock
    private WorkflowDefinitionLogMapper workflowDefinitionLogMapper;

    @Mock
    private TaskResourcePermissionChecker taskResourcePermissionChecker;

    @Mock
    private TaskSubWorkflowPermissionChecker taskSubWorkflowPermissionChecker;

    @Mock
    private WorkflowTaskRelationLogMapper workflowTaskRelationLogMapper;

    @Mock
    private WorkflowTaskRelationMapper workflowTaskRelationMapper;

    @Mock
    private WorkflowTaskRelationDao workflowTaskRelationDao;

    @Mock
    private WorkflowDefinitionMapper workflowDefinitionMapper;

    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;

    private static final String TASK_PARAMETER =
            "{\"resourceList\":[],\"localParams\":[],\"rawScript\":\"echo 1\",\"conditionResult\":{\"successNode\":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}}";;
    private static final long PROJECT_CODE = 1L;
    private static final long PROCESS_DEFINITION_CODE = 2L;
    private static final long TASK_CODE = 3L;
    private static final int VERSION = 1;
    private static final int RESOURCE_RATE = -1;
    protected User user;
    protected Exception exception;

    private TaskDefinitionLog taskLogInProject(long projectCode) {
        TaskDefinitionLog log = new TaskDefinitionLog();
        log.setProjectCode(projectCode);
        return log;
    }

    @BeforeEach
    public void before() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setTenantId(2);
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("admin");
        user = loginUser;
    }

    @Test
    public void testQueryTaskDefinitionVersions() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        TaskDefinitionLog version = new TaskDefinitionLog();
        version.setVersion(3);
        Page<TaskDefinitionLog> page = new Page<>(2, 10);
        page.setTotal(11);
        page.setRecords(Collections.singletonList(version));
        when(taskDefinitionLogMapper.queryTaskDefinitionVersionsPaging(
                Mockito.argThat(p -> p.getCurrent() == 2 && p.getSize() == 10), eq(TASK_CODE), eq(PROJECT_CODE)))
                        .thenReturn(page);

        PageInfo<TaskDefinitionLog> result = taskDefinitionService.queryTaskDefinitionVersions(
                user, PROJECT_CODE, TASK_CODE, 2, 10);

        verify(projectService).checkProjectPermission(user, project, ProjectPermission.VIEW);
        Assertions.assertEquals(2, result.getCurrentPage());
        Assertions.assertEquals(10, result.getPageSize());
        Assertions.assertEquals(10, result.getPageNo());
        Assertions.assertEquals(11, result.getTotal());
        Assertions.assertEquals(2, result.getTotalPage());
        Assertions.assertEquals(page.getRecords(), result.getTotalList());
    }

    @Test
    public void testQueryTaskDefinitionVersionsEmpty() {
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(getProject());
        when(taskDefinitionLogMapper.queryTaskDefinitionVersionsPaging(any(), eq(TASK_CODE), eq(PROJECT_CODE)))
                .thenReturn(new Page<>(1, 10));

        PageInfo<TaskDefinitionLog> result = taskDefinitionService.queryTaskDefinitionVersions(
                user, PROJECT_CODE, TASK_CODE, 1, 10);

        Assertions.assertEquals(0, result.getTotal());
        Assertions.assertEquals(1, result.getTotalPage());
        Assertions.assertTrue(result.getTotalList().isEmpty());
    }

    @Test
    public void testQueryTaskDefinitionVersionsDenied() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), PROJECT_CODE))
                .when(projectService).checkProjectPermission(user, project, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> taskDefinitionService.queryTaskDefinitionVersions(user, PROJECT_CODE, TASK_CODE, 2, 10));
        Mockito.verifyNoInteractions(taskDefinitionLogMapper);
    }

    @Test
    public void testQueryTaskDefinitionVersionsMissingProject() {
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(null);
        doThrow(new ServiceException(Status.PROJECT_NOT_EXIST))
                .when(projectService).checkProjectPermission(user, null, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.PROJECT_NOT_EXIST,
                () -> taskDefinitionService.queryTaskDefinitionVersions(user, PROJECT_CODE, TASK_CODE, 2, 10));
        Mockito.verifyNoInteractions(taskDefinitionLogMapper);
    }

    @Test
    public void queryTaskDefinitionByName() {
        String taskName = "task";
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        Mockito.doNothing().when(projectService)
                .checkProjectPermission(user, project, ProjectPermission.VIEW);

        when(taskDefinitionDao.queryByName(project.getCode(), PROCESS_DEFINITION_CODE, taskName))
                .thenReturn(new TaskDefinition());

        TaskDefinition taskDefinition = taskDefinitionService
                .queryTaskDefinitionByName(user, PROJECT_CODE, PROCESS_DEFINITION_CODE, taskName);

        Assertions.assertNotNull(taskDefinition);
    }

    @Test
    public void switchVersion() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        Mockito.doNothing().when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, VERSION))
                .thenReturn(taskLogInProject(PROJECT_CODE));
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        when(taskDefinitionDao.queryByCode(TASK_CODE))
                .thenReturn(taskDefinition);
        when(taskDefinitionDao.updateById(any(TaskDefinitionLog.class))).thenReturn(true);

        Assertions.assertDoesNotThrow(
                () -> taskDefinitionService.switchVersion(user, PROJECT_CODE, TASK_CODE, VERSION));
    }

    @Test
    void deletingTaskVersionRejectsDifferentProjectBeforeDeleting() {
        TaskDefinition current = new TaskDefinition();
        current.setProjectCode(PROJECT_CODE);
        current.setVersion(VERSION + 1);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(current);
        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, VERSION))
                .thenReturn(taskLogInProject(PROJECT_CODE + 1));
        assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                () -> taskDefinitionService.deleteByCodeAndVersion(user, PROJECT_CODE, TASK_CODE, VERSION));
        Mockito.verify(taskDefinitionLogMapper, Mockito.never()).deleteByCodeAndVersion(Mockito.anyLong(),
                Mockito.anyInt());
    }

    @Test
    void taskVersionSwitchRejectsHistoricalProjectBeforeSaving() {
        TaskDefinition current = new TaskDefinition();
        current.setProjectCode(PROJECT_CODE);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(current);
        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, VERSION))
                .thenReturn(taskLogInProject(PROJECT_CODE + 1));
        assertThrowsServiceException(Status.PROJECT_WORKFLOW_NOT_MATCH,
                () -> taskDefinitionService.switchVersion(user, PROJECT_CODE, TASK_CODE, VERSION));
        Mockito.verify(taskDefinitionDao, Mockito.never()).updateById(any(TaskDefinition.class));
        Mockito.verify(processService, Mockito.never()).saveWorkflowDefine(any(), any(), any(), any());
    }

    @Test
    public void switchVersionShouldRejectUnauthorizedDatasource() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        Mockito.doNothing().when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(taskDefinition);
        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, VERSION))
                .thenReturn(taskLogInProject(PROJECT_CODE));
        doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(taskResourcePermissionChecker).checkPermission(Mockito.anyLong(), anyList());

        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                () -> taskDefinitionService.switchVersion(user, PROJECT_CODE, TASK_CODE, VERSION));

        Mockito.verify(taskDefinitionDao, Mockito.never()).updateById(any(TaskDefinition.class));
    }

    @Test
    public void switchVersionShouldRejectUnavailableSubWorkflow() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        Mockito.doNothing().when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(taskDefinition);
        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, VERSION))
                .thenReturn(taskLogInProject(PROJECT_CODE));
        doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(taskSubWorkflowPermissionChecker).checkPermission(eq(user), anyList());

        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                () -> taskDefinitionService.switchVersion(user, PROJECT_CODE, TASK_CODE, VERSION));

        Mockito.verify(taskDefinitionDao, Mockito.never()).updateById(any(TaskDefinition.class));
    }

    @Test
    public void deleteByCodeAndVersion() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        Mockito.doNothing().when(projectService).checkProjectPermission(eq(user), eq(project),
                eq(ProjectPermission.DEVELOP));

        // cross-project privilege escalation: taskCode belongs to another project - must be rejected
        TaskDefinition otherProjectTask = new TaskDefinition();
        otherProjectTask.setProjectCode(PROJECT_CODE + 1);
        otherProjectTask.setCode(TASK_CODE);
        otherProjectTask.setVersion(VERSION + 1);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(otherProjectTask);
        assertThrowsServiceException(Status.TASK_DEFINE_NOT_EXIST,
                () -> taskDefinitionService.deleteByCodeAndVersion(user, PROJECT_CODE, TASK_CODE, VERSION));
        Mockito.verify(taskDefinitionLogMapper, Mockito.never()).deleteByCodeAndVersion(TASK_CODE, VERSION);

        // normal path: taskCode belongs to the project - should succeed
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        taskDefinition.setCode(TASK_CODE);
        taskDefinition.setVersion(VERSION + 1);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(taskDefinition);
        when(taskDefinitionLogMapper.deleteByCodeAndVersion(TASK_CODE, VERSION)).thenReturn(1);
        Assertions.assertDoesNotThrow(
                () -> taskDefinitionService.deleteByCodeAndVersion(user, PROJECT_CODE, TASK_CODE, VERSION));
    }

    @Test
    public void checkJson() {
        String taskDefinitionJson =
                "[{\"name\":\"detail_up\",\"description\":\"\",\"taskType\":\"SHELL\",\"taskParams\":"
                        + "\"{\\\"resourceList\\\":[],\\\"localParams\\\":[{\\\"prop\\\":\\\"datetime\\\",\\\"direct\\\":\\\"IN\\\","
                        + "\\\"type\\\":\\\"VARCHAR\\\",\\\"value\\\":\\\"${system.datetime}\\\"}],\\\"rawScript\\\":"
                        + "\\\"echo ${datetime}\\\",\\\"conditionResult\\\":\\\"{\\\\\\\"successNode\\\\\\\":[\\\\\\\"\\\\\\\"],"
                        + "\\\\\\\"failedNode\\\\\\\":[\\\\\\\"\\\\\\\"]}\\\",\\\"dependence\\\":{}}\",\"flag\":0,\"taskPriority\":0,"
                        + "\"workerGroup\":\"default\",\"failRetryTimes\":0,\"failRetryInterval\":0,\"timeoutFlag\":0,"
                        + "\"timeoutNotifyStrategy\":0,\"timeout\":0,\"delayTime\":0,\"resourceIds\":\"\"}]";
        List<TaskDefinitionLog> taskDefinitionLogs = JSONUtils.toList(taskDefinitionJson, TaskDefinitionLog.class);
        Assertions.assertFalse(taskDefinitionLogs.isEmpty());
        String taskJson =
                "[{\"name\":\"shell1\",\"description\":\"\",\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],"
                        + "\"localParams\":[],\"rawScript\":\"echo 1\",\"conditionResult\":{\"successNode\":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}},"
                        + "\"flag\":\"NORMAL\",\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\",\"failRetryTimes\":\"0\",\"failRetryInterval\":\"1\","
                        + "\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":\"\",\"timeout\":null,\"delayTime\":\"0\"},{\"name\":\"shell2\",\"description\":\"\","
                        + "\"taskType\":\"SHELL\",\"taskParams\":{\"resourceList\":[],\"localParams\":[],\"rawScript\":\"echo 2\",\"conditionResult\":{\"successNode\""
                        + ":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}},\"flag\":\"NORMAL\",\"taskPriority\":\"MEDIUM\",\"workerGroup\":\"default\","
                        + "\"failRetryTimes\":\"0\",\"failRetryInterval\":\"1\",\"timeoutFlag\":\"CLOSE\",\"timeoutNotifyStrategy\":\"\",\"timeout\":null,\"delayTime\":\"0\"}]";
        taskDefinitionLogs = JSONUtils.toList(taskJson, TaskDefinitionLog.class);
        Assertions.assertFalse(taskDefinitionLogs.isEmpty());
        String taskParams =
                "{\"resourceList\":[],\"localParams\":[{\"prop\":\"datetime\",\"direct\":\"IN\",\"type\":\"VARCHAR\","
                        + "\"value\":\"${system.datetime}\"}],\"rawScript\":\"echo ${datetime}\",\"conditionResult\":\"{\\\"successNode\\\":[\\\"\\\"],"
                        + "\\\"failedNode\\\":[\\\"\\\"]}\",\"dependence\":{}}";
        Map parameters = JSONUtils.parseObject(taskParams, Map.class);
        Assertions.assertNotNull(parameters);
        String params =
                "{\"resourceList\":[],\"localParams\":[],\"rawScript\":\"echo 1\",\"conditionResult\":{\"successNode\":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}}";
        Map parameters1 = JSONUtils.parseObject(params, Map.class);
        Assertions.assertNotNull(parameters1);
    }

    @Test
    public void genTaskCodeList() {
        List<Long> taskCodes = taskDefinitionService.genTaskCodeList(10);
        assertEquals(10, taskCodes.size());
    }

    @Test
    public void testReleaseTaskDefinition() {
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(getProject());
        Project project = getProject();
        Mockito.doNothing().when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        // check task dose not exist
        assertThrowsServiceException(Status.TASK_DEFINE_NOT_EXIST,
                () -> taskDefinitionService.releaseTaskDefinition(user, PROJECT_CODE, TASK_CODE, ReleaseState.OFFLINE));

        // process definition offline
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        taskDefinition.setVersion(1);
        taskDefinition.setCode(TASK_CODE);
        String params =
                "{\"resourceList\":[],\"localParams\":[],\"rawScript\":\"echo 1\",\"conditionResult\":{\"successNode\":[\"\"],\"failedNode\":[\"\"]},\"dependence\":{}}";
        taskDefinition.setTaskParams(params);
        taskDefinition.setTaskType("SHELL");
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(taskDefinition);
        TaskDefinitionLog taskDefinitionLog = new TaskDefinitionLog(taskDefinition);
        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, taskDefinition.getVersion()))
                .thenReturn(taskDefinitionLog);
        Assertions.assertDoesNotThrow(() -> taskDefinitionService.releaseTaskDefinition(user, PROJECT_CODE, TASK_CODE,
                ReleaseState.OFFLINE));

        // process definition online, resource exist
        Assertions.assertDoesNotThrow(() -> taskDefinitionService.releaseTaskDefinition(user, PROJECT_CODE, TASK_CODE,
                ReleaseState.ONLINE));

        // release error code
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> taskDefinitionService.releaseTaskDefinition(user, PROJECT_CODE, TASK_CODE,
                        ReleaseState.getEnum(2)));
    }

    @Test
    public void releaseTaskDefinitionShouldRejectUnavailableSubWorkflow() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        Mockito.doNothing().when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        taskDefinition.setVersion(VERSION);
        taskDefinition.setCode(TASK_CODE);
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(taskDefinition);
        TaskDefinitionLog taskDefinitionLog = new TaskDefinitionLog();
        when(taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(TASK_CODE, VERSION))
                .thenReturn(taskDefinitionLog);
        doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(taskSubWorkflowPermissionChecker).checkPermission(eq(user), anyList());

        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                () -> taskDefinitionService.releaseTaskDefinition(
                        user, PROJECT_CODE, TASK_CODE, ReleaseState.ONLINE));

        Mockito.verify(taskDefinitionDao, Mockito.never()).updateById(any(TaskDefinition.class));
        Mockito.verify(taskDefinitionLogMapper, Mockito.never()).updateById(any(TaskDefinitionLog.class));
    }

    @Test
    public void testReadOnlyUserCannotChangeTaskDefinition() {
        Project project = getProject();
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService).checkProjectPermission(user, project, ProjectPermission.DEVELOP);

        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> taskDefinitionService.switchVersion(user, PROJECT_CODE, TASK_CODE, VERSION));
        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> taskDefinitionService.releaseTaskDefinition(
                        user, PROJECT_CODE, TASK_CODE, ReleaseState.ONLINE));

        Mockito.verifyNoInteractions(taskDefinitionDao, taskDefinitionLogMapper);
    }

    @Test
    public void testUpdateDag() {
        User loginUser = getLoginUser();
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setId(null);
        List<WorkflowTaskRelation> workflowTaskRelationList = getProcessTaskRelationList();
        TaskDefinitionLog taskDefinitionLog = getTaskDefinitionLog();
        ArrayList<TaskDefinitionLog> taskDefinitionLogs = new ArrayList<>();
        taskDefinitionLogs.add(taskDefinitionLog);
        int version = 1;
        when(workflowDefinitionDao.queryByCode(isA(long.class))).thenReturn(Optional.of(workflowDefinition));

        // saveWorkflowDefine
        when(workflowDefinitionLogMapper.queryMaxVersionForDefinition(isA(long.class))).thenReturn(version);
        when(workflowDefinitionLogMapper.insert(isA(WorkflowDefinitionLog.class))).thenReturn(1);
        when(workflowDefinitionMapper.insert(isA(WorkflowDefinitionLog.class))).thenReturn(1);
        int insertVersion =
                processServiceImpl.saveWorkflowDefine(loginUser, workflowDefinition, Boolean.TRUE, Boolean.TRUE);
        when(processService.saveWorkflowDefine(loginUser, workflowDefinition, Boolean.TRUE, Boolean.TRUE))
                .thenReturn(insertVersion);
        assertEquals(insertVersion, version + 1);

        // saveTaskRelation
        List<WorkflowTaskRelationLog> processTaskRelationLogList = getProcessTaskRelationLogList();
        when(workflowTaskRelationMapper.queryByWorkflowDefinitionCode(eq(workflowDefinition.getCode())))
                .thenReturn(workflowTaskRelationList);
        when(workflowTaskRelationMapper.batchInsert(isA(List.class))).thenReturn(1);
        when(workflowTaskRelationLogMapper.batchInsert(isA(List.class))).thenReturn(1);
        int insertResult = processServiceImpl.saveTaskRelation(loginUser, workflowDefinition.getProjectCode(),
                workflowDefinition.getCode(), insertVersion, processTaskRelationLogList, taskDefinitionLogs,
                Boolean.TRUE);
        assertEquals(Constants.EXIT_CODE_SUCCESS, insertResult);
        WorkflowTaskRelation downstreamRelation = workflowTaskRelationList.get(0);
        downstreamRelation.setPostTaskVersion(VERSION);
        TaskDefinitionLog downstreamTask = getTaskDefinitionLog();
        downstreamTask.setCode(downstreamRelation.getPostTaskCode());
        List<TaskDefinitionLog> dagTasks = Collections.singletonList(downstreamTask);
        when(taskDefinitionLogDao.queryTaskDefineLogList(anyList())).thenReturn(dagTasks);

        Assertions.assertDoesNotThrow(
                () -> taskDefinitionService.updateDag(loginUser, workflowDefinition.getCode(), workflowTaskRelationList,
                        taskDefinitionLogs));
        verify(workflowDefinitionService).saveWorkflowLineage(eq(workflowDefinition.getCode()), eq(insertVersion),
                anyList(), eq(dagTasks));
    }

    @Test
    public void testGetTaskDefinition() {
        // error task definition not exists
        exception = Assertions.assertThrows(ServiceException.class,
                () -> taskDefinitionService.getTaskDefinition(user, TASK_CODE));
        assertEquals(Status.TASK_DEFINE_NOT_EXIST.getCode(), ((ServiceException) exception).getCode());

        // error task definition not exists
        when(taskDefinitionDao.queryByCode(TASK_CODE)).thenReturn(getTaskDefinition());
        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(getProject());
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM)).when(projectService)
                .checkProjectPermission(user, getProject(), ProjectPermission.VIEW);
        exception = Assertions.assertThrows(ServiceException.class,
                () -> taskDefinitionService.getTaskDefinition(user, TASK_CODE));
        assertEquals(Status.USER_NO_OPERATION_PROJECT_PERM.getCode(),
                ((ServiceException) exception).getCode());

        // success
        doNothing().when(projectService).checkProjectPermission(user, getProject(), ProjectPermission.VIEW);
        Assertions.assertDoesNotThrow(() -> taskDefinitionService.getTaskDefinition(user, TASK_CODE));
    }

    /**
     * create admin user
     */
    private User getLoginUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("admin");
        loginUser.setId(1);
        return loginUser;
    }

    /**
     * get mock Project
     *
     * @return Project
     */
    private Project getProject() {
        Project project = new Project();
        project.setId(1);
        project.setCode(PROJECT_CODE);
        project.setName("test");
        project.setUserId(1);
        return project;
    }

    private WorkflowDefinition getProcessDefinition() {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setProjectCode(PROJECT_CODE);
        workflowDefinition.setCode(PROCESS_DEFINITION_CODE);
        workflowDefinition.setVersion(VERSION);
        return workflowDefinition;
    }

    private TaskDefinition getTaskDefinition() {
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setProjectCode(PROJECT_CODE);
        taskDefinition.setCode(TASK_CODE);
        taskDefinition.setVersion(VERSION);
        taskDefinition.setTaskType("SHELL");
        taskDefinition.setTaskParams(TASK_PARAMETER);
        taskDefinition.setFlag(Flag.YES);
        taskDefinition.setCpuQuota(RESOURCE_RATE);
        taskDefinition.setMemoryMax(RESOURCE_RATE);
        return taskDefinition;
    }

    private TaskDefinitionLog getTaskDefinitionLog() {
        TaskDefinitionLog taskDefinitionLog = new TaskDefinitionLog();
        taskDefinitionLog.setProjectCode(PROJECT_CODE);
        taskDefinitionLog.setCode(TASK_CODE);
        taskDefinitionLog.setVersion(VERSION);
        taskDefinitionLog.setTaskType("SHELL");
        taskDefinitionLog.setTaskParams(TASK_PARAMETER);
        taskDefinitionLog.setFlag(Flag.YES);
        taskDefinitionLog.setCpuQuota(RESOURCE_RATE);
        taskDefinitionLog.setMemoryMax(RESOURCE_RATE);
        return taskDefinitionLog;
    }

    private List<WorkflowTaskRelation> getProcessTaskRelationList() {
        List<WorkflowTaskRelation> workflowTaskRelationList = new ArrayList<>();

        WorkflowTaskRelation workflowTaskRelation = new WorkflowTaskRelation();
        workflowTaskRelation.setProjectCode(PROJECT_CODE);
        workflowTaskRelation.setWorkflowDefinitionCode(PROCESS_DEFINITION_CODE);
        workflowTaskRelation.setPreTaskCode(TASK_CODE);
        workflowTaskRelation.setPostTaskCode(TASK_CODE + 1L);

        workflowTaskRelationList.add(workflowTaskRelation);
        return workflowTaskRelationList;
    }

    private List<WorkflowTaskRelationLog> getProcessTaskRelationLogList() {
        List<WorkflowTaskRelationLog> processTaskRelationLogList = new ArrayList<>();

        WorkflowTaskRelationLog processTaskRelationLog = new WorkflowTaskRelationLog();
        processTaskRelationLog.setProjectCode(PROJECT_CODE);
        processTaskRelationLog.setWorkflowDefinitionCode(PROCESS_DEFINITION_CODE);
        processTaskRelationLog.setPreTaskCode(TASK_CODE);
        processTaskRelationLog.setPostTaskCode(TASK_CODE + 1L);

        processTaskRelationLogList.add(processTaskRelationLog);
        return processTaskRelationLogList;
    }

    private List<WorkflowTaskRelation> getProcessTaskRelationList2() {
        List<WorkflowTaskRelation> workflowTaskRelationList = new ArrayList<>();

        WorkflowTaskRelation workflowTaskRelation = new WorkflowTaskRelation();
        workflowTaskRelation.setProjectCode(PROJECT_CODE);
        workflowTaskRelation.setWorkflowDefinitionCode(PROCESS_DEFINITION_CODE);
        workflowTaskRelation.setPreTaskCode(TASK_CODE);
        workflowTaskRelation.setPostTaskCode(TASK_CODE + 1L);

        workflowTaskRelationList.add(workflowTaskRelation);

        WorkflowTaskRelation workflowTaskRelation2 = new WorkflowTaskRelation();
        workflowTaskRelation2.setProjectCode(PROJECT_CODE);
        workflowTaskRelation2.setWorkflowDefinitionCode(PROCESS_DEFINITION_CODE);
        workflowTaskRelation2.setPreTaskCode(TASK_CODE - 1);
        workflowTaskRelation2.setPostTaskCode(TASK_CODE);
        workflowTaskRelationList.add(workflowTaskRelation2);

        return workflowTaskRelationList;
    }
}
