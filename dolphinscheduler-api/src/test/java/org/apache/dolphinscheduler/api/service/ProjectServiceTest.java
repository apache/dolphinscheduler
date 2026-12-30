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

import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.PROJECT_CREATE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.ResourcePermissionCheckService;
import org.apache.dolphinscheduler.api.service.impl.BaseServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.ProjectUserPermission;
import org.apache.dolphinscheduler.dao.entity.ProjectWorkflowDefinitionCount;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserPermissionDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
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

/**
 * project service test
 **/
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ProjectServiceTest {

    private static final Logger logger = LoggerFactory.getLogger(ProjectServiceTest.class);
    private static final Logger baseServiceLogger = LoggerFactory.getLogger(BaseServiceImpl.class);
    private static final Logger projectLogger = LoggerFactory.getLogger(ProjectServiceImpl.class);

    @InjectMocks
    private ProjectServiceImpl projectService;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private ProjectUserDao projectUserDao;

    @Mock
    private ProjectResourceAuthorizationDao projectResourceAuthorizationDao;

    @Mock
    private ProjectUserPermissionDao projectUserPermissionDao;

    @Mock
    private ProjectAuthorizationService projectAuthorizationService;

    @Mock
    private TaskGroupService taskGroupService;

    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Mock
    private UserDao userDao;

    @Mock
    private ResourcePermissionCheckService resourcePermissionCheckService;

    private String projectName = "ProjectServiceTest";

    private String userName = "ProjectServiceTest";

    @Test
    public void testDeniedProjectCreationWritesNothing() {
        Result result = projectService.createProject(getLoginUser(), projectName, "description");
        Assertions.assertEquals(Status.USER_NO_OPERATION_PERM.getCode(), result.getCode());
        Mockito.verifyNoInteractions(projectDao, projectUserPermissionDao);
    }

    @Test
    public void testCreateProject() {
        User loginUser = getLoginUser();
        loginUser.setUserType(UserType.ADMIN_USER);
        Mockito.when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.PROJECTS, 1,
                PROJECT_CREATE, baseServiceLogger)).thenReturn(true);
        Mockito.when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.PROJECTS, null, 0,
                baseServiceLogger)).thenReturn(true);

        // DESCRIPTION_TOO_LONG_ERROR
        Result result = projectService.createProject(loginUser, projectName, getDesc());
        logger.info(result.toString());
        Assertions.assertEquals(Status.DESCRIPTION_TOO_LONG_ERROR.getCode(), result.getCode());

        // PROJECT_ALREADY_EXISTS
        Mockito.when(projectDao.queryByName(projectName)).thenReturn(getProject());
        result = projectService.createProject(loginUser, projectName, projectName);
        logger.info(result.toString());
        Assertions.assertEquals(Status.PROJECT_ALREADY_EXISTS.getCode(), result.getCode());

        // success
        Mockito.when(projectDao.insert(Mockito.any(Project.class))).thenReturn(1);
        Mockito.when(projectUserPermissionDao.insert(any(ProjectUserPermission.class))).thenReturn(1);
        result = projectService.createProject(loginUser, "test", "test");
        logger.info(result.toString());
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
        Project created = (Project) result.getData();
        Mockito.verify(projectUserPermissionDao)
                .insert(Mockito.argThat(grant -> grant.getPermission() == ProjectPermission.ADMIN
                        && grant.getUserId().equals(loginUser.getId())
                        && grant.getProjectCode().equals(created.getCode())));
        Mockito.verifyNoMoreInteractions(projectUserPermissionDao);
        Mockito.verifyNoInteractions(projectUserDao);

        Mockito.when(projectDao.queryByName(projectName)).thenReturn(null);
        Mockito.when(projectUserPermissionDao.insert(any(ProjectUserPermission.class))).thenReturn(0);
        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> projectService.createProject(loginUser, projectName, "desc"));
        Assertions.assertEquals(Status.CREATE_PROJECT_ERROR.getCode(), error.getCode());
    }

    @Test
    public void testCheckProjectPermissionRejectsMissingProjectAndPropagatesDenial() {
        User loginUser = getLoginUser();
        Assertions.assertThrows(ServiceException.class,
                () -> projectService.checkProjectPermission(loginUser, (Project) null, ProjectPermission.VIEW));
        Project project = getProject();
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM)).when(projectAuthorizationService)
                .requirePermission(loginUser, project.getCode(), ProjectPermission.VIEW);
        Assertions.assertThrows(ServiceException.class,
                () -> projectService.checkProjectPermission(loginUser, project, ProjectPermission.VIEW));
        Mockito.verifyNoInteractions(projectUserDao, resourcePermissionCheckService);

    }

    @Test
    public void testCheckProjectPermissionDelegatesDevelop() {
        User loginUser = getLoginUser();
        Project project = getProject();
        projectService.checkProjectPermission(loginUser, project, ProjectPermission.DEVELOP);
        Mockito.verify(projectAuthorizationService).requirePermission(loginUser, project.getCode(),
                ProjectPermission.DEVELOP);
        Mockito.verifyNoInteractions(projectUserDao, resourcePermissionCheckService);

    }

    @Test
    public void testProjectPagingPreservesReadOnlyPermission() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Project project = getProject();
        project.setUserId(2);
        project.setPerm(Constants.READ_PERMISSION);
        Page<Project> page = new Page<>(1, 10);
        page.setTotal(1);
        page.setRecords(Collections.singletonList(project));
        Mockito.when(projectDao.queryVisibleProjectListPaging(any(Page.class), eq(user.getId()), eq(false), eq("test")))
                .thenReturn(page);

        ProjectUserPermission grant = new ProjectUserPermission();
        grant.setProjectCode(project.getCode());
        grant.setPermission(ProjectPermission.VIEW);
        Mockito.when(projectUserPermissionDao.queryByProjectsAndUser(Collections.singletonList(project.getCode()),
                user.getId()))
                .thenReturn(Collections.singletonList(grant));
        User owner = new User();
        owner.setId(project.getUserId());
        owner.setUserName("owner");
        Mockito.when(userDao.queryByIds(Collections.singletonList(owner.getId())))
                .thenReturn(Collections.singletonList(owner));
        Mockito.when(workflowDefinitionDao.queryProjectWorkflowDefinitionCountByProjectCodes(
                Collections.singletonList(project.getCode())))
                .thenReturn(Collections.singletonList(new ProjectWorkflowDefinitionCount(project.getCode(), 3)));

        PageInfo<Project> data = projectService.queryProjectListPaging(user, 10, 1, "test");

        Project actual = data.getTotalList().get(0);
        Assertions.assertEquals(owner.getUserName(), actual.getUserName());
        Assertions.assertEquals(3, actual.getDefCount());
        Assertions.assertEquals(1, data.getTotal());
        Assertions.assertEquals(Constants.READ_PERMISSION, actual.getPerm());
        Assertions.assertEquals(EnumSet.of(ProjectPermission.VIEW), actual.getPermissions());
        Mockito.verify(projectUserPermissionDao).queryByProjectsAndUser(Collections.singletonList(project.getCode()),
                user.getId());
        Mockito.verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testProjectPagingPreservesTotalForEmptyPage() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Page<Project> page = new Page<>(3, 10);
        page.setTotal(12);
        Mockito.when(projectDao.queryVisibleProjectListPaging(any(Page.class), eq(user.getId()), eq(false), eq("test")))
                .thenReturn(page);

        PageInfo<Project> data = projectService.queryProjectListPaging(user, 10, 3, "test");

        Assertions.assertEquals(12, data.getTotal());
        Assertions.assertEquals(3, data.getCurrentPage());
        Assertions.assertEquals(10, data.getPageSize());
        Assertions.assertEquals(20, data.getPageNo());
        Assertions.assertEquals(2, data.getTotalPage());
        Assertions.assertTrue(data.getTotalList().isEmpty());
        Mockito.verifyNoInteractions(resourcePermissionCheckService, userDao, workflowDefinitionDao,
                projectUserPermissionDao);
    }

    @Test
    public void testAdminProjectPagingUsesExplicitAdminScope() {
        User user = getLoginUser();
        user.setUserType(UserType.ADMIN_USER);
        Project project = getProject();
        project.setDefCount(5);
        Page<Project> page = new Page<>(1, 10);
        page.setTotal(1);
        page.setRecords(Collections.singletonList(project));
        Mockito.when(projectDao.queryVisibleProjectListPaging(any(Page.class), eq(user.getId()), eq(true), eq("test")))
                .thenReturn(page);

        PageInfo<Project> data = projectService.queryProjectListPaging(user, 10, 1, "test");

        Project actual = data.getTotalList().get(0);
        Assertions.assertEquals(EnumSet.allOf(ProjectPermission.class), actual.getPermissions());
        Assertions.assertEquals(0, actual.getDefCount());
        Mockito.verifyNoInteractions(projectUserPermissionDao, resourcePermissionCheckService);
    }

    @Test
    public void testProjectDetailsRequireReadPermission() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Project project = getProject();
        project.setUserId(2);
        Mockito.when(projectDao.queryByCode(project.getCode())).thenReturn(project);
        Mockito.when(projectDao.queryByName(project.getName())).thenReturn(project);
        Mockito.when(projectAuthorizationService.requirePermission(user, project.getCode(), ProjectPermission.VIEW))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(),
                        project.getCode()));
        ServiceException denied = Assertions.assertThrows(ServiceException.class,
                () -> projectService.queryByCode(user, project.getCode()));
        Assertions.assertEquals(Status.USER_NO_OPERATION_PROJECT_PERM.getCode(), denied.getCode());
        Assertions.assertThrows(ServiceException.class, () -> projectService.queryByName(user, project.getName()));
        Mockito.doReturn(project).when(projectAuthorizationService)
                .requirePermission(user, project.getCode(), ProjectPermission.VIEW);
        Assertions.assertSame(project, projectService.queryByCode(user, project.getCode()));
        Assertions.assertEquals(project, projectService.queryByName(user, project.getName()));
        Mockito.verifyNoInteractions(projectUserDao);
    }

    @Test
    public void testMissingProjectIsRejectedBeforeCheckingPermissions() {
        User user = getLoginUser();
        user.setUserType(UserType.ADMIN_USER);
        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> projectService.queryByCode(user, 999L));
        Assertions.assertEquals(Status.PROJECT_NOT_EXIST.getCode(), exception.getCode());
        Mockito.verifyNoInteractions(projectAuthorizationService);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, Constants.READ_PERMISSION, Constants.ALL_PERMISSIONS})
    public void testQueryProjectWithAuthorizedLevelListPaging(int permission) {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        IPage<Project> page = new Page<>(1, 10);
        page.setTotal(1);
        Project project = getProject();
        project.setPerm(permission);
        page.setRecords(Collections.singletonList(project));
        Mockito.when(projectDao.queryProjectAuthorizationLevelsPaging(any(Page.class), eq(user.getId()), eq(false),
                eq(2), eq("test"))).thenReturn(page);

        PageInfo<Project> data = projectService.queryProjectWithAuthorizedLevelListPaging(2, user, 10, 1, "test");

        Assertions.assertEquals(1, data.getTotal());
        Assertions.assertEquals(1, data.getTotalList().size());
        Assertions.assertSame(project, data.getTotalList().get(0));
        Assertions.assertEquals(permission, data.getTotalList().get(0).getPerm());
        Mockito.verifyNoInteractions(projectUserDao, resourcePermissionCheckService);
    }

    @Test
    public void testAdminAuthorizationPagingPreservesTotalForEmptyPage() {
        User admin = getLoginUser();
        admin.setUserType(UserType.ADMIN_USER);
        Page<Project> page = new Page<>(3, 10);
        page.setTotal(12);
        Mockito.when(projectDao.queryProjectAuthorizationLevelsPaging(any(Page.class), eq(admin.getId()), eq(true),
                eq(2), eq("test"))).thenReturn(page);

        PageInfo<Project> data = projectService.queryProjectWithAuthorizedLevelListPaging(2, admin, 10, 3, "test");

        Assertions.assertEquals(12, data.getTotal());
        Assertions.assertTrue(data.getTotalList().isEmpty());
        Assertions.assertEquals(3, data.getCurrentPage());
        Assertions.assertEquals(10, data.getPageSize());
        Assertions.assertEquals(2, data.getTotalPage());
    }

    @Test
    public void testDeleteProject() {
        User loginUser = getLoginUser();
        Project project = getProject();
        loginUser.setUserType(UserType.ADMIN_USER);
        Mockito.when(projectAuthorizationService.requirePermission(loginUser, 11L, ProjectPermission.ADMIN))
                .thenThrow(new ServiceException(Status.PROJECT_NOT_EXIST));
        Mockito.when(projectAuthorizationService.requirePermission(loginUser, 1L, ProjectPermission.ADMIN))
                .thenReturn(project);
        ServiceException missing = Assertions.assertThrows(ServiceException.class,
                () -> projectService.deleteProject(loginUser, 11L));
        Assertions.assertEquals(Status.PROJECT_NOT_EXIST.getCode(), missing.getCode());
        loginUser.setId(2);
        Mockito.when(workflowDefinitionDao.queryAllDefinitionList(1L)).thenReturn(getProcessDefinitions());
        Result result = projectService.deleteProject(loginUser, 1L);
        Assertions.assertEquals(Status.DELETE_PROJECT_ERROR_DEFINES_NOT_NULL.getCode(), result.getCode());
        Mockito.when(projectDao.deleteById(1)).thenReturn(true);
        Mockito.when(workflowDefinitionDao.queryAllDefinitionList(1L)).thenReturn(Collections.emptyList());
        result = projectService.deleteProject(loginUser, 1L);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
        Mockito.verify(projectUserPermissionDao)
                .deleteByCondition(Mockito.argThat(grant -> grant.getProjectCode() == 1L));
        Mockito.verify(projectResourceAuthorizationDao)
                .deleteByCondition(Mockito.argThat(grant -> grant.getProjectCode() == 1L));
        Mockito.verifyNoInteractions(taskGroupService, projectUserDao);

    }

    @Test
    public void testCreatorCannotRenameOrDeleteWithoutPermission() {
        User creator = getLoginUser();
        Mockito.when(projectAuthorizationService.requirePermission(creator, 1L, ProjectPermission.ADMIN))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM));

        Assertions.assertThrows(ServiceException.class, () -> projectService.update(creator, 1L, "renamed", "desc"));
        Assertions.assertThrows(ServiceException.class, () -> projectService.deleteProject(creator, 1L));
        Mockito.verify(projectDao, Mockito.never()).updateById(Mockito.any(Project.class));
        Mockito.verify(projectDao, Mockito.never()).deleteById(Mockito.anyInt());
    }

    @Test
    public void testAdministratorMetadataUpdatePreservesProjectOwner() {
        User administrator = getLoginUser();
        administrator.setId(2);
        administrator.setUserType(UserType.ADMIN_USER);
        Project project = getProject();
        Mockito.when(projectAuthorizationService.requirePermission(administrator, 1L, ProjectPermission.ADMIN))
                .thenReturn(project);
        Mockito.when(userDao.queryById(2)).thenReturn(administrator);
        Mockito.when(projectDao.updateById(Mockito.any(Project.class))).thenReturn(true);

        Result result = projectService.update(administrator, 1L, "renamed", "desc");

        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
        Assertions.assertEquals(1, project.getUserId());
        Assertions.assertEquals("renamed", project.getName());
    }

    @Test
    public void testUpdate() {

        User loginUser = getLoginUser();
        loginUser.setId(1);
        Project project = getProject();
        project.setCode(2L);
        Mockito.when(projectDao.queryByName(projectName)).thenReturn(project);
        Mockito.when(projectAuthorizationService.requirePermission(loginUser, 1L, ProjectPermission.ADMIN))
                .thenThrow(new ServiceException(Status.PROJECT_NOT_EXIST));
        Mockito.when(projectAuthorizationService.requirePermission(loginUser, 2L, ProjectPermission.ADMIN))
                .thenReturn(getProject());
        // PROJECT_NOT_EXIST
        ServiceException notFoundEx = Assertions.assertThrows(ServiceException.class,
                () -> projectService.update(loginUser, 1L, projectName, "desc"));
        Assertions.assertEquals(Status.PROJECT_NOT_EXIST.getCode(), notFoundEx.getCode());

        // PROJECT_ALREADY_EXISTS
        Result result = projectService.update(loginUser, 2L, projectName, "desc");
        logger.info(result.toString());
        Assertions.assertEquals(Status.PROJECT_ALREADY_EXISTS.getCode(), result.getCode());

        // USER_NOT_EXIST
        Mockito.when(userDao.queryById(Mockito.any())).thenReturn(null);
        result = projectService.update(loginUser, 2L, "test", "desc");
        Assertions.assertEquals(Status.USER_NOT_EXIST.getCode(), result.getCode());

        // success
        Mockito.when(userDao.queryById(Mockito.any())).thenReturn(new User());
        project.setUserId(1);
        Mockito.when(projectDao.updateById(Mockito.any(Project.class))).thenReturn(true);
        result = projectService.update(loginUser, 2L, "test", "desc");
        logger.info(result.toString());
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());

    }

    @ParameterizedTest
    @EnumSource(UserType.class)
    public void testQueryAuthorizedProject(UserType type) {
        User user = getLoginUser();
        user.setUserType(type);
        Project readable = getProject(1);
        readable.setPerm(Constants.READ_PERMISSION);
        Project writable = getProject(3);
        writable.setPerm(Constants.ALL_PERMISSIONS);
        Mockito.when(projectDao.queryProjectAuthorizationLevels(user.getId(), type == UserType.ADMIN_USER, 2))
                .thenReturn(Arrays.asList(writable, getProject(2), readable));

        Assertions.assertEquals(Arrays.asList(writable, readable), projectService.queryAuthorizedProject(user, 2));
        Mockito.verifyNoInteractions(projectUserDao, resourcePermissionCheckService);
    }

    @ParameterizedTest
    @EnumSource(UserType.class)
    public void testQueryAuthorizedProjectForSameUserWithDistinctIdObjects(UserType type) {
        User user = getLoginUser();
        user.setUserType(type);
        user.setId(1000);
        Integer requestedUserId = new Integer(1000);
        Assertions.assertNotSame(user.getId(), requestedUserId);
        List<Project> projects = getList();
        Mockito.when(projectDao.queryVisibleProjects(user.getId(), false)).thenReturn(projects);

        Assertions.assertSame(projects, projectService.queryAuthorizedProject(user, requestedUserId));
        Mockito.verify(projectDao).queryVisibleProjects(user.getId(), false);
        Mockito.verifyNoMoreInteractions(projectDao);
    }

    @Test
    public void testQueryAuthorizedUserRejectsMissingProject() {
        User user = getLoginUser();
        ServiceException missing = Assertions.assertThrows(ServiceException.class,
                () -> projectService.queryAuthorizedUser(user, 100L));

        Assertions.assertEquals(Status.PROJECT_NOT_EXIST.getCode(), missing.getCode());
        Mockito.verifyNoInteractions(projectAuthorizationService, userDao);
    }

    @Test
    public void testQueryAuthorizedUserRequiresView() {
        User user = getLoginUser();
        Project project = getProject(42);
        Mockito.when(projectDao.queryByCode(project.getCode())).thenReturn(project);
        Mockito.when(projectAuthorizationService.requirePermission(user, project.getCode(), ProjectPermission.VIEW))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM));

        ServiceException denied = Assertions.assertThrows(ServiceException.class,
                () -> projectService.queryAuthorizedUser(user, project.getCode()));

        Assertions.assertEquals(Status.USER_NO_OPERATION_PROJECT_PERM.getCode(), denied.getCode());
        Mockito.verifyNoInteractions(userDao);
    }

    @Test
    public void testQueryAuthorizedUser() {
        User user = getLoginUser();
        Project project = getProject(42);
        List<User> members = getUserList();
        Mockito.when(projectDao.queryByCode(project.getCode())).thenReturn(project);
        Mockito.when(projectAuthorizationService.requirePermission(user, project.getCode(), ProjectPermission.VIEW))
                .thenReturn(project);
        Mockito.when(userDao.queryAuthedUserListByProjectId(project.getId()))
                .thenReturn(members).thenReturn(Collections.emptyList());

        Assertions.assertSame(members, projectService.queryAuthorizedUser(user, project.getCode()));
        Assertions.assertTrue(projectService.queryAuthorizedUser(user, project.getCode()).isEmpty());
        Mockito.verify(projectAuthorizationService, Mockito.times(2))
                .requirePermission(user, project.getCode(), ProjectPermission.VIEW);
    }

    @Test
    public void testQueryCreatedProject() {

        User loginUser = getLoginUser();

        Mockito.when(projectDao.queryProjectCreatedByUser(1)).thenReturn(getList());

        // success
        loginUser.setUserType(UserType.ADMIN_USER);
        List<Project> projects = projectService.queryProjectCreatedByUser(loginUser);
        logger.info("projects size {}", projects.size());
        Assertions.assertTrue(CollectionUtils.isNotEmpty(projects));

    }

    @ParameterizedTest
    @EnumSource(UserType.class)
    public void testVisibleProjectListsUseLoginUserScope(UserType type) {
        User user = getLoginUser();
        user.setUserType(type);
        List<Project> projects = getList();
        Mockito.when(projectDao.queryVisibleProjects(user.getId(), type == UserType.ADMIN_USER)).thenReturn(projects);

        Assertions.assertSame(projects, projectService.queryAllProjectList(user));
        Assertions.assertSame(projects, projectService.queryProjectCreatedAndAuthorizedByUser(user));
        Mockito.verifyNoInteractions(resourcePermissionCheckService);
    }

    @ParameterizedTest
    @EnumSource(UserType.class)
    public void testQueryAllProjectListForDependent(UserType type) {
        User user = getLoginUser();
        user.setUserType(type);
        Project source = getProject();
        source.setDescription("description");
        source.setPerm(Constants.ALL_PERMISSIONS);
        source.setPermissions(EnumSet.allOf(ProjectPermission.class));
        Mockito.when(projectDao.queryVisibleProjects(user.getId(), type == UserType.ADMIN_USER))
                .thenReturn(Collections.singletonList(source));

        List<Project> projects = projectService.queryAllProjectListForDependent(user);

        Project expected = Project.builder().code(source.getCode()).name(source.getName()).build();
        Assertions.assertEquals(Collections.singletonList(expected), projects);
        Assertions.assertNotSame(source, projects.get(0));
    }

    @Test
    public void testEmptyProjectLists() {
        User user = getLoginUser();
        Mockito.when(projectDao.queryVisibleProjects(user.getId(), false)).thenReturn(Collections.emptyList());
        Mockito.when(projectDao.queryProjectAuthorizationLevels(user.getId(), false, 2))
                .thenReturn(Collections.emptyList());

        Assertions.assertTrue(projectService.queryAllProjectList(user).isEmpty());
        Assertions.assertTrue(projectService.queryProjectCreatedAndAuthorizedByUser(user).isEmpty());
        Assertions.assertTrue(projectService.queryAllProjectListForDependent(user).isEmpty());
        Assertions.assertTrue(projectService.queryProjectWithAuthorizedLevel(user, 2).isEmpty());
        Assertions.assertTrue(projectService.queryAuthorizedProject(user, 2).isEmpty());
        Assertions.assertTrue(projectService.queryUnauthorizedProject(user, 2).isEmpty());
    }

    @Test
    public void testAuthorizedProjectCodesAreQueriedDirectly() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Mockito.when(projectDao.queryVisibleProjectCodes(user.getId(), false))
                .thenReturn(Collections.singletonList(42L));

        Assertions.assertEquals(Collections.singletonList(42L), projectService.getAuthorizedProjectCodes(user));
        Mockito.verifyNoInteractions(resourcePermissionCheckService);
        Assertions.assertThrows(IllegalArgumentException.class, () -> projectService.getAuthorizedProjectCodes(null));
    }

    @ParameterizedTest
    @EnumSource(UserType.class)
    public void testQueryProjectWithAuthorizedLevel(UserType type) {
        User user = getLoginUser();
        user.setUserType(type);
        List<Project> projects = getList();
        projects.get(1).setPerm(Constants.READ_PERMISSION);
        projects.get(2).setPerm(Constants.ALL_PERMISSIONS);
        Mockito.when(projectDao.queryProjectAuthorizationLevels(user.getId(), type == UserType.ADMIN_USER, 2))
                .thenReturn(projects);

        Assertions.assertSame(projects, projectService.queryProjectWithAuthorizedLevel(user, 2));
        Mockito.verifyNoInteractions(projectUserDao, resourcePermissionCheckService);
    }

    @ParameterizedTest
    @EnumSource(UserType.class)
    public void testQueryUnauthorizedProject(UserType type) {
        User user = getLoginUser();
        user.setUserType(type);
        Project unauthorized = getProject(1);
        Project readable = getProject(2);
        readable.setPerm(Constants.READ_PERMISSION);
        Project writable = getProject(3);
        writable.setPerm(Constants.ALL_PERMISSIONS);
        Mockito.when(projectDao.queryProjectAuthorizationLevels(user.getId(), type == UserType.ADMIN_USER, 2))
                .thenReturn(Arrays.asList(writable, readable, unauthorized));

        Assertions.assertEquals(Collections.singletonList(unauthorized),
                projectService.queryUnauthorizedProject(user, 2));
        Mockito.verifyNoInteractions(projectUserDao, resourcePermissionCheckService);
    }

    private Project getProject() {
        Project project = new Project();
        project.setCode(1L);
        project.setId(1);
        project.setName(projectName);
        project.setUserId(1);
        return project;
    }

    private Project getProject(int projectId) {
        Project project = new Project();
        project.setId(projectId);
        project.setCode(1L);
        project.setName(projectName);
        project.setUserId(1);
        return project;
    }

    private List<Project> getList() {
        List<Project> list = new ArrayList<>();
        list.add(getProject(1));
        list.add(getProject(2));
        list.add(getProject(3));
        return list;
    }

    private User getLoginUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName(userName);
        loginUser.setId(1);
        return loginUser;
    }

    /**
     * Get general user
     *
     * @return
     */
    private User getGeneralUser() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setUserName("userTest0001");
        user.setUserPassword("userTest0001");
        return user;
    }

    /**
     * Get user list
     *
     * @return
     */
    private List<User> getUserList() {
        List<User> userList = new ArrayList<>();
        userList.add(this.getGeneralUser());
        return userList;
    }

    private List<WorkflowDefinition> getProcessDefinitions() {
        List<WorkflowDefinition> list = new ArrayList<>();
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setProjectCode(1L);
        list.add(workflowDefinition);
        return list;
    }

    private String getDesc() {
        return "projectUserMapper.deleteProjectRelation(projectId,userId)projectUserMappe"
                + ".deleteProjectRelation(projectId,userId)projectUserMappe"
                + "r.deleteProjectRelation(projectId,userId)projectUserMapper"
                + ".deleteProjectRelation(projectId,userId)projectUserMapper.deleteProjectRelation(projectId,userId)";
    }

}
