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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.TaskInstanceServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.TaskExecuteType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.utils.DateUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.service.process.ProcessService;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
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
public class TaskInstanceServiceTest {

    @InjectMocks
    private TaskInstanceServiceImpl taskInstanceService;

    @Mock
    ProjectDao projectDao;

    @Mock
    ProjectServiceImpl projectService;

    @Mock
    ProcessService processService;

    @Mock
    UsersService usersService;

    @Mock
    TaskInstanceDao taskInstanceDao;

    @Mock
    WorkflowInstanceDao workflowInstanceDao;

    @Test
    public void testQueryTaskListPagingBatch() {
        User user = getAdminUser();
        String start = "2020-01-01 00:00:00";
        String end = "2020-01-02 00:00:00";
        TaskInstance first = getTaskInstance();
        first.setStartTime(new Date(1000));
        first.setEndTime(new Date(6000));
        TaskInstance second = getTaskInstance();
        second.setId(2);
        Page<TaskInstance> page = new Page<>(2, 10);
        page.setTotal(12);
        page.setRecords(Arrays.asList(first, second));
        when(taskInstanceDao.queryTaskInstanceListPaging(
                Mockito.argThat(p -> p.getCurrent() == 2 && p.getSize() == 10),
                eq(1L), eq(7), eq("instance"), eq("search"), eq("task"), eq(8L), eq("admin"),
                eq(new int[]{TaskExecutionStatus.SUCCESS.getCode()}), eq("host"), eq(TaskExecuteType.BATCH),
                eq(DateUtils.stringToDate(start)), eq(DateUtils.stringToDate(end))))
                        .thenReturn(page);
        when(usersService.queryUser(Collections.singletonList(user.getId())))
                .thenReturn(Collections.singletonList(user));

        PageInfo<TaskInstance> result = taskInstanceService.queryTaskListPaging(
                user, 1L, 7, "instance", "definition", "task", 8L, "admin", start, end,
                "search", TaskExecutionStatus.SUCCESS, "host", TaskExecuteType.BATCH, 2, 10);

        Mockito.verify(projectService).checkProjectPermission(user, 1L, ProjectPermission.VIEW);
        Mockito.verify(usersService).queryUser(Collections.singletonList(user.getId()));
        Assertions.assertEquals(2, result.getCurrentPage());
        Assertions.assertEquals(10, result.getPageSize());
        Assertions.assertEquals(12, result.getTotal());
        Assertions.assertEquals(2, result.getTotalPage());
        Assertions.assertEquals(2, result.getTotalList().size());
        Assertions.assertEquals("5s", result.getTotalList().get(0).getDuration());
        Assertions.assertEquals("admin", result.getTotalList().get(0).getExecutorName());
        Assertions.assertEquals("admin", result.getTotalList().get(1).getExecutorName());
    }

    @Test
    public void testQueryTaskListPagingStreamWithMissingExecutor() {
        TaskInstance task = getTaskInstance();
        task.setTaskExecuteType(TaskExecuteType.STREAM);
        Page<TaskInstance> page = new Page<>(1, 20);
        page.setTotal(1);
        page.setRecords(Collections.singletonList(task));
        when(taskInstanceDao.queryStreamTaskInstanceListPaging(
                any(), eq(1L), eq("definition"), eq("search"), eq("task"), eq(8L), eq(""),
                eq(null), eq("host"), eq(TaskExecuteType.STREAM), eq(null), eq(null)))
                        .thenReturn(page);
        when(usersService.queryUser(Collections.singletonList(task.getExecutorId())))
                .thenReturn(Collections.emptyList());

        PageInfo<TaskInstance> result = taskInstanceService.queryTaskListPaging(
                getAdminUser(), 1L, 7, "instance", "definition", "task", 8L, "", null, null,
                "search", null, "host", TaskExecuteType.STREAM, 1, 20);

        Assertions.assertEquals(1, result.getTotal());
        Assertions.assertEquals(TaskExecuteType.STREAM, result.getTotalList().get(0).getTaskExecuteType());
        Assertions.assertNull(result.getTotalList().get(0).getExecutorName());
        Mockito.verify(taskInstanceDao).queryStreamTaskInstanceListPaging(
                any(), eq(1L), eq("definition"), eq("search"), eq("task"), eq(8L), eq(""),
                eq(null), eq("host"), eq(TaskExecuteType.STREAM), eq(null), eq(null));
        Mockito.verifyNoMoreInteractions(taskInstanceDao);
    }

    @Test
    public void testQueryTaskListPagingEmptyWithoutDates() {
        when(taskInstanceDao.queryTaskInstanceListPaging(any(), eq(1L), eq(0), eq(null), eq(null), eq(null),
                eq(null), eq(""), eq(null), eq(null), eq(TaskExecuteType.BATCH), eq(null), eq(null)))
                        .thenReturn(new Page<>(1, 20));

        PageInfo<TaskInstance> result = taskInstanceService.queryTaskListPaging(
                getAdminUser(), 1L, 0, null, null, null, null, "", null, null,
                null, null, null, TaskExecuteType.BATCH, 1, 20);

        Assertions.assertEquals(0, result.getTotal());
        Assertions.assertTrue(result.getTotalList().isEmpty());
    }

    @Test
    public void testQueryTaskListPagingPermissionDenied() {
        User user = getAdminUser();
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), 1L))
                .when(projectService).checkProjectPermission(user, 1L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> taskInstanceService.queryTaskListPaging(user, 1L, 0, null, null, null, null,
                        null, null, null, null, null, null, TaskExecuteType.BATCH, 1, 20));
        Mockito.verifyNoInteractions(taskInstanceDao, usersService);
    }

    @Test
    public void testQueryTaskListPagingInvalidDates() {
        User user = getAdminUser();
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> taskInstanceService.queryTaskListPaging(user, 1L, 0, null, null, null, null,
                        null, "invalid", null, null, null, null, TaskExecuteType.BATCH, 1, 20));
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> taskInstanceService.queryTaskListPaging(user, 1L, 0, null, null, null, null,
                        null, null, "invalid", null, null, null, TaskExecuteType.BATCH, 1, 20));
        Mockito.verifyNoInteractions(taskInstanceDao, usersService);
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
    private WorkflowInstance getProcessInstance() {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setId(1);
        workflowInstance.setName("test_process_instance");
        workflowInstance.setStartTime(new Date());
        workflowInstance.setEndTime(new Date());
        workflowInstance.setExecutorId(-1);
        return workflowInstance;
    }

    /**
     * get Mock task instance
     *
     * @return task instance
     */
    private TaskInstance getTaskInstance() {
        TaskInstance taskInstance = new TaskInstance();
        taskInstance.setId(1);
        taskInstance.setProjectCode(1L);
        taskInstance.setName("test_task_instance");
        taskInstance.setStartTime(new Date());
        taskInstance.setEndTime(new Date());
        taskInstance.setExecutorId(-1);
        taskInstance.setTaskExecuteType(TaskExecuteType.BATCH);
        taskInstance.setState(TaskExecutionStatus.SUBMITTED_SUCCESS);
        return taskInstance;
    }

    @Test
    public void testForceTaskSuccess_withNoPermission() {
        User user = getAdminUser();
        TaskInstance task = getTaskInstance();
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM)).when(projectService)
                .checkProjectPermission(user, task.getProjectCode(), ProjectPermission.EXECUTE);
        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> taskInstanceService.forceTaskSuccess(user, task.getProjectCode(), task.getId()));
        Mockito.verifyNoInteractions(taskInstanceDao);
    }

    @Test
    public void testForceTaskSuccess_withTaskInstanceNotFound() {
        User user = getAdminUser();
        TaskInstance task = getTaskInstance();
        doNothing().when(projectService)
                .checkProjectPermission(user, task.getProjectCode(), ProjectPermission.EXECUTE);
        when(taskInstanceDao.queryOptionalById(task.getId())).thenReturn(Optional.empty());
        assertThrowsServiceException(Status.TASK_INSTANCE_NOT_FOUND,
                () -> taskInstanceService.forceTaskSuccess(user, task.getProjectCode(), task.getId()));
    }

    @Test
    public void testForceTaskSuccess_withWorkflowInstanceNotFound() {
        User user = getAdminUser();
        TaskInstance task = getTaskInstance();
        doNothing().when(projectService)
                .checkProjectPermission(user, task.getProjectCode(), ProjectPermission.EXECUTE);
        when(taskInstanceDao.queryOptionalById(task.getId())).thenReturn(Optional.of(task));
        when(workflowInstanceDao.queryOptionalById(task.getWorkflowInstanceId())).thenReturn(Optional.empty());

        assertThrowsServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST,
                () -> taskInstanceService.forceTaskSuccess(user, task.getProjectCode(), task.getId()));
    }

    @Test
    public void testForceTaskSuccess_withWorkflowInstanceNotFinished() {
        User user = getAdminUser();
        long projectCode = 1L;
        TaskInstance task = getTaskInstance();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);
        doNothing().when(projectService).checkProjectPermission(user, projectCode, ProjectPermission.EXECUTE);
        when(taskInstanceDao.queryOptionalById(task.getId())).thenReturn(Optional.of(task));
        when(workflowInstanceDao.queryOptionalById(task.getWorkflowInstanceId()))
                .thenReturn(Optional.of(workflowInstance));

        assertThrowsServiceException(
                "The workflow instance is not finished: " + workflowInstance.getState()
                        + " cannot force start task instance",
                () -> taskInstanceService.forceTaskSuccess(user, projectCode, task.getId()));
    }

    @Test
    public void testForceTaskSuccess_withTaskInstanceNotFinished() {
        User user = getAdminUser();
        TaskInstance task = getTaskInstance();
        WorkflowInstance workflowInstance = getProcessInstance();
        workflowInstance.setState(WorkflowExecutionStatus.FAILURE);
        doNothing().when(projectService)
                .checkProjectPermission(user, task.getProjectCode(), ProjectPermission.EXECUTE);
        when(taskInstanceDao.queryOptionalById(task.getId())).thenReturn(Optional.of(task));
        when(workflowInstanceDao.queryOptionalById(task.getWorkflowInstanceId()))
                .thenReturn(Optional.of(workflowInstance));

        assertThrowsServiceException(
                Status.TASK_INSTANCE_STATE_OPERATION_ERROR,
                () -> taskInstanceService.forceTaskSuccess(user, task.getProjectCode(), task.getId()));
    }

    @Test
    public void testReadOnlyUserCannotSavepointOrStopTask() {
        long projectCode = 1L;
        User user = getAdminUser();
        Project project = getProject(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService).checkProjectPermission(user, project, ProjectPermission.EXECUTE);

        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> taskInstanceService.taskSavePoint(user, projectCode, 1));
        assertThrowsServiceException(Status.USER_NO_WRITE_PROJECT_PERM,
                () -> taskInstanceService.stopTask(user, projectCode, 1));
        Mockito.verifyNoInteractions(taskInstanceDao);
    }

    @Test
    public void testProjectCodeCannotAuthorizeTaskFromAnotherProject() {
        long projectCode = 1L;
        User user = getAdminUser();
        Project project = getProject(projectCode);
        TaskInstance taskInstance = getTaskInstance();
        taskInstance.setProjectCode(2L);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        when(taskInstanceDao.queryById(taskInstance.getId())).thenReturn(taskInstance);

        Result savepointResult = taskInstanceService.taskSavePoint(user, projectCode, taskInstance.getId());
        Result stopResult = taskInstanceService.stopTask(user, projectCode, taskInstance.getId());

        Assertions.assertEquals(Status.TASK_INSTANCE_NOT_FOUND.getCode(), savepointResult.getCode());
        Assertions.assertEquals(Status.TASK_INSTANCE_NOT_FOUND.getCode(), stopResult.getCode());
    }

}
