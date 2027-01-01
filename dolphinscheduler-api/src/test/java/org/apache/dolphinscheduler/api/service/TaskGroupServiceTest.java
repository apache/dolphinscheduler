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

import org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.permission.ResourcePermissionCheckService;
import org.apache.dolphinscheduler.api.service.impl.BaseServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.TaskGroupServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskGroup;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.mapper.TaskGroupMapper;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class TaskGroupServiceTest {

    @InjectMocks
    private TaskGroupServiceImpl taskGroupService;

    @Mock
    private ResourceAdminService resourceAdminService;
    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Mock
    private ProjectAuthorizationService projectAuthorizationService;
    @Mock
    private ExecutorService executorService;
    @Mock
    private TaskGroupQueueService taskGroupQueueService;

    @Mock
    private TaskGroupMapper taskGroupMapper;

    @Mock
    private ProjectDao projectDao;

    private String taskGroupName = "TaskGroupServiceTest";

    private String taskGroupDesc = "this is a task group";

    private String userName = "taskGroupServiceTest";

    private String projectName = "taskGroupServiceTest";

    @Mock
    private ResourcePermissionCheckService resourcePermissionCheckService;

    private static final Logger serviceLogger = LoggerFactory.getLogger(BaseServiceImpl.class);

    private User getLoginUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.ADMIN_USER);
        loginUser.setUserName(userName);
        loginUser.setId(1);
        return loginUser;
    }

    private Project getProject() {
        Project project = new Project();
        project.setCode(1L);
        project.setId(1);
        project.setName(projectName);
        project.setUserId(1);
        return project;
    }

    private TaskGroup getTaskGroup() {
        return TaskGroup.builder()
                .name(taskGroupName)
                .projectCode(0)
                .description(taskGroupDesc)
                .groupSize(100)
                .userId(1)
                .status(Flag.YES)
                .build();
    }

    private List<TaskGroup> getList() {
        List<TaskGroup> list = new ArrayList<>();
        list.add(getTaskGroup());
        return list;
    }

    @Test
    public void forceStartTask() {
        User loginUser = getLoginUser();
        loginUser.setUserType(UserType.GENERAL_USER);
        taskGroupService.forceStartTask(loginUser, 1);
        Mockito.verify(executorService).forceStartTaskInstance(loginUser, 1);
        Mockito.verifyNoInteractions(resourcePermissionCheckService);

    }

    @Test
    public void modifyPriority() {
        User loginUser = getLoginUser();
        loginUser.setUserType(UserType.GENERAL_USER);
        taskGroupService.modifyPriority(loginUser, 1, 2);
        Mockito.verify(taskGroupQueueService).modifyPriority(loginUser, 1, 2);
        Mockito.verifyNoInteractions(resourcePermissionCheckService);

    }

    @Test
    public void testCreate() {
        User loginUser = getLoginUser();
        TaskGroup taskGroup = getTaskGroup();
        Mockito.when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.TASK_GROUP,
                loginUser.getId(), ApiFuncIdentificationConstant.TASK_GROUP_CREATE, serviceLogger)).thenReturn(true);
        Mockito.when(taskGroupMapper.insert(Mockito.any(TaskGroup.class))).thenAnswer(call -> {
            call.getArgument(0, TaskGroup.class).setId(42);
            return 1;
        });
        Mockito.when(taskGroupMapper.queryByName(loginUser.getId(), taskGroupName)).thenReturn(null);
        Mockito.when(projectDao.queryByCode(taskGroup.getProjectCode())).thenReturn(getProject());
        TaskGroup created = taskGroupService.createTaskGroup(loginUser, 0L, taskGroupName, taskGroupDesc, 100);
        Mockito.verify(resourceAdminService).assignCreator(loginUser, ProjectResourceType.TASK_GROUP, 42);
        Assertions.assertNotNull(created);
        Assertions.assertEquals(taskGroupName, created.getName());
    }

    @Test
    public void testQueryById() {
        User loginUser = getLoginUser();
        TaskGroup taskGroup = getTaskGroup();
        Mockito.when(taskGroupMapper.selectById(1)).thenReturn(taskGroup);
        TaskGroup result = taskGroupService.queryTaskGroupById(loginUser, 1);
        Assertions.assertNotNull(result);
    }

    @Test
    public void testQueryProjectListPaging() {

        IPage<TaskGroup> page = new Page<>(1, 10);
        page.setRecords(getList());
        User loginUser = getLoginUser();
        Mockito.when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.TASK_GROUP,
                loginUser.getId(), ApiFuncIdentificationConstant.TASK_GROUP_VIEW, serviceLogger)).thenReturn(true);
        Mockito.when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.TASK_GROUP, null,
                0, serviceLogger)).thenReturn(true);
        Mockito.when(taskGroupMapper.queryTaskGroupPaging(Mockito.any(Page.class), Mockito.eq(null), Mockito.eq(null)))
                .thenReturn(page);

        // query all
        PageInfo<TaskGroup> pageInfo = taskGroupService.queryAllTaskGroup(loginUser, null, null, 1, 10);
        Assertions.assertNotNull(pageInfo.getTotalList());
        Assertions.assertEquals(1, pageInfo.getTotalList().size());
    }

    @Test
    public void deletingProjectTaskGroupsRevokesGrantsFromEveryProject() {
        TaskGroup group = getTaskGroup();
        group.setId(42);
        Mockito.when(taskGroupMapper.selectByProjectCode(100L)).thenReturn(java.util.Collections.singletonList(group));

        taskGroupService.deleteTaskGroupByProjectCode(100L);

        Mockito.verify(resourceAuthorizationDao).revokeByResource(ProjectResourceType.TASK_GROUP, "42");
        Mockito.verify(resourceAdminService).removeAll(ProjectResourceType.TASK_GROUP, 42);
    }

    @Test
    public void testUpdate() {

        User loginUser = getLoginUser();
        TaskGroup taskGroup = getTaskGroup();
        taskGroup.setStatus(Flag.YES);

        Mockito.when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.TASK_GROUP,
                loginUser.getId(), ApiFuncIdentificationConstant.TASK_GROUP_EDIT, serviceLogger)).thenReturn(true);
        Mockito.when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.TASK_GROUP, null,
                0, serviceLogger)).thenReturn(true);
        Mockito.when(taskGroupMapper.selectById(1)).thenReturn(taskGroup);
        Mockito.when(taskGroupMapper.updateById(taskGroup)).thenReturn(1);
        Mockito.when(projectDao.queryByCode(taskGroup.getProjectCode())).thenReturn(getProject());
        TaskGroup updated = taskGroupService.updateTaskGroup(loginUser, 1, "newName", "desc", 100);
        Assertions.assertNotNull(updated);
        Assertions.assertEquals("newName", updated.getName());
    }

    @Test
    public void testCloseAndStart() {

        User loginUser = getLoginUser();
        TaskGroup taskGroup = getTaskGroup();
        Mockito.when(taskGroupMapper.selectById(1)).thenReturn(taskGroup);

        Mockito.when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.TASK_GROUP,
                loginUser.getId(), ApiFuncIdentificationConstant.TASK_GROUP_CLOSE, serviceLogger)).thenReturn(true);
        Mockito.when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.TASK_GROUP, null,
                0, serviceLogger)).thenReturn(true);

        // close success path
        Assertions.assertDoesNotThrow(() -> taskGroupService.closeTaskGroup(loginUser, 1));

        // close already closed
        taskGroup.setStatus(Flag.NO);
        Mockito.when(taskGroupMapper.selectById(1)).thenReturn(taskGroup);
        assertThrowsServiceException(Status.TASK_GROUP_STATUS_CLOSED,
                () -> taskGroupService.closeTaskGroup(loginUser, 1));

        // start already started
        taskGroup.setStatus(Flag.YES);
        Mockito.when(taskGroupMapper.selectById(1)).thenReturn(taskGroup);
        assertThrowsServiceException(Status.TASK_GROUP_STATUS_OPENED,
                () -> taskGroupService.startTaskGroup(loginUser, 1));
    }
    @Test
    public void ordinaryProjectMembersCannotManageSharedTaskGroups() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        for (org.junit.jupiter.api.function.Executable operation : java.util.Arrays.<org.junit.jupiter.api.function.Executable>asList(
                () -> taskGroupService.createTaskGroup(user, 100L, "name", "", 1),
                () -> taskGroupService.updateTaskGroup(user, 1, "name", "", 1),
                () -> taskGroupService.startTaskGroup(user, 1),
                () -> taskGroupService.closeTaskGroup(user, 1),
                () -> taskGroupService.queryTaskGroupById(user, 1),
                () -> taskGroupService.queryAllTaskGroup(user, null, null, 1, 10),
                () -> taskGroupService.queryTaskGroupByStatus(user, 1, 10, 1))) {
            assertThrowsServiceException(Status.USER_NO_OPERATION_PERM, operation::execute);
        }
        Mockito.verifyNoInteractions(taskGroupMapper, projectDao);
    }

    @Test
    public void projectTaskGroupSelectionRequiresViewPermission() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Page<TaskGroup> page = new Page<>(1, 10);
        page.setTotal(1);
        page.setRecords(getList());
        Mockito.when(taskGroupMapper.queryTaskGroupPagingByProjectCode(Mockito.any(), Mockito.eq(100L)))
                .thenReturn(page);
        Assertions.assertEquals(1, taskGroupService.queryTaskGroupByProjectCode(user, 1, 10, 100L).getTotal());
        Mockito.verify(projectAuthorizationService).requirePermission(user, 100L, ProjectPermission.VIEW);
        Mockito.verifyNoInteractions(projectDao, resourcePermissionCheckService);
    }

    @Test
    public void projectTaskGroupSelectionIsDeniedWithoutViewPermission() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Mockito.doThrow(new org.apache.dolphinscheduler.api.exceptions.ServiceException(
                Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectAuthorizationService)
                .requirePermission(user, 100L, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> taskGroupService.queryTaskGroupByProjectCode(user, 1, 10, 100L));
        Mockito.verifyNoInteractions(taskGroupMapper);
    }

}
