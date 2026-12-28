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

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertDoesNotThrow;
import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowsServiceException;
import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.USER_MANAGER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.ResourcePermissionCheckService;
import org.apache.dolphinscheduler.api.service.impl.BaseServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.UsersServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.vo.UserSimpleInfoVO;
import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.EncryptionUtils;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.mapper.K8sNamespaceUserMapper;
import org.apache.dolphinscheduler.dao.repository.AccessTokenDao;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;
import org.apache.dolphinscheduler.dao.repository.DataSourceUserDao;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserPermissionDao;
import org.apache.dolphinscheduler.dao.repository.ResourceAdminDao;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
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
import com.google.common.collect.Lists;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class UsersServiceTest {

    @InjectMocks
    private UsersServiceImpl usersService;

    @Mock
    private UserDao userDao;

    @Mock
    private AccessTokenDao accessTokenDao;

    @Mock
    private TenantDao tenantDao;

    @Mock
    private ProjectUserDao projectUserDao;

    @Mock
    private ResourceAdminDao resourceAdminDao;
    @Mock
    private ProjectUserPermissionDao projectUserPermissionDao;

    @Mock
    private ProjectAuthorizationService projectAuthorizationService;

    @Mock
    private AlertGroupDao alertGroupDao;

    @Mock
    private DataSourceUserDao datasourceUserDao;

    @Mock
    private K8sNamespaceUserMapper k8sNamespaceUserMapper;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private ResourcePermissionCheckService resourcePermissionCheckService;

    @Mock
    private SessionService sessionService;

    private static final Logger serviceLogger = LoggerFactory.getLogger(BaseServiceImpl.class);

    @Test
    public void testCreateUserForLdap() {
        String userName = "user1";
        String email = "user1@ldap.com";
        User user = usersService.createUser(UserType.ADMIN_USER, userName, email);
        Assertions.assertNotNull(user);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void testCreateUserRejectsBlankUserId(String userId) {
        assertThrowsServiceException(Status.USER_NAME_NULL,
                () -> usersService.createUser(UserType.GENERAL_USER, userId, null));
        verifyNoInteractions(userDao);
    }

    @Test
    public void testCreateUser() throws Exception {
        User loginUser = new User();
        loginUser.setUserType(UserType.ADMIN_USER);
        String userName = "userTest0001~";
        String userPassword = "userTest";
        String email = "123@qq.com";
        int tenantId = Integer.MAX_VALUE;
        String phone = "13456432345";
        int state = 1;

        // userName error
        final String userNameInvalid = userName;
        final String passwordInitial = userPassword;
        final String emailInitial = email;
        final String phoneInitial = phone;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.createUser(loginUser, userNameInvalid, passwordInitial, emailInitial, tenantId,
                        phoneInitial, state));

        // password error
        userName = "userTest0001";
        userPassword = "userTest000111111111111111";
        final String userNameOk = userName;
        final String passwordInvalid = userPassword;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.createUser(loginUser, userNameOk, passwordInvalid, emailInitial, tenantId,
                        phoneInitial, state));

        // email error
        userPassword = "userTest0001";
        email = "1q.com";
        final String passwordOk = userPassword;
        final String emailInvalid = email;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.createUser(loginUser, userNameOk, passwordOk, emailInvalid, tenantId, phoneInitial,
                        state));

        // phone error
        email = "122222@qq.com";
        phone = "2233";
        final String emailOk = email;
        final String phoneInvalid = phone;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.createUser(loginUser, userNameOk, passwordOk, emailOk, tenantId, phoneInvalid,
                        state));

        // tenantId not exists
        phone = "13456432345";
        final String phoneOk = phone;
        assertThrowsServiceException(Status.TENANT_NOT_EXIST,
                () -> usersService.createUser(loginUser, userNameOk, passwordOk, emailOk, tenantId, phoneOk,
                        state));

        // success
        Mockito.when(tenantDao.queryDetailById(1)).thenReturn(getTenant());
        User created =
                usersService.createUser(loginUser, userNameOk, passwordOk, emailOk, 1, phoneOk, state);
        Assertions.assertNotNull(created);
    }

    @Test
    public void testQueryUser() {
        String userName = "userTest0001";
        String userPassword = "userTest0001";
        when(userDao.queryUserByNamePassword(userName, EncryptionUtils.getMd5(userPassword)))
                .thenReturn(getGeneralUser());
        User queryUser = usersService.queryUser(userName, userPassword);
        Assertions.assertNotNull(queryUser);
    }

    @Test
    public void testSelectByIds() {
        List<Integer> ids = new ArrayList<>();
        List<User> users = usersService.queryUser(ids);
        Assertions.assertTrue(users.isEmpty());
        ids.add(1);
        List<User> userList = new ArrayList<>();
        userList.add(new User());
        when(userDao.queryByIds(ids)).thenReturn(userList);
        List<User> userList1 = usersService.queryUser(ids);
        Assertions.assertFalse(userList1.isEmpty());
    }

    @Test
    public void testGetUserIdByName() {
        User user = new User();
        user.setId(1);
        user.setUserType(UserType.ADMIN_USER);
        user.setUserName("test_user");

        // user name null
        int userId = usersService.getUserIdByName("");
        Assertions.assertEquals(0, userId);

        // user not exist
        when(usersService.queryUser(user.getUserName())).thenReturn(null);
        int userNotExistId = usersService.getUserIdByName(user.getUserName());
        Assertions.assertEquals(-1, userNotExistId);

        // user exist
        when(usersService.queryUser(user.getUserName())).thenReturn(user);
        Integer userExistId = usersService.getUserIdByName(user.getUserName());
        Assertions.assertEquals(user.getId(), userExistId);
    }

    @Test
    public void testQueryUserList() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setId(1);

        // Access token permission must not grant general users access to the user list.
        Mockito.when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.ACCESS_TOKEN, 1,
                USER_MANAGER, serviceLogger)).thenReturn(true);
        Mockito.when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.ACCESS_TOKEN, null, 1,
                serviceLogger)).thenReturn(true);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM, () -> usersService.queryUserList(user));

        // success
        user.setUserType(UserType.ADMIN_USER);
        Mockito.when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.ACCESS_TOKEN, null, 0,
                serviceLogger)).thenReturn(true);
        User enabledUser = getGeneralUser();
        enabledUser.setId(2);
        when(userDao.queryEnabledUsers()).thenReturn(Lists.newArrayList(enabledUser));
        List<UserSimpleInfoVO> users = usersService.queryUserList(user);
        Assertions.assertEquals(2, users.get(0).getId());
        Assertions.assertEquals("userTest0001", users.get(0).getUserName());
    }

    @Test
    public void testQueryUserListPage() {
        List<User> records = getUserList();
        IPage<User> page = new Page<>(2, 10, 11);
        page.setRecords(records);
        when(userDao.queryUserPaging(any(Page.class), eq("userTest"))).thenAnswer(invocation -> {
            Page<User> requestedPage = invocation.getArgument(0);
            Assertions.assertEquals(2L, requestedPage.getCurrent());
            Assertions.assertEquals(10L, requestedPage.getSize());
            return page;
        });

        PageInfo<User> pageInfo = usersService.queryUserList(getUser(), "userTest", 2, 10);
        Assertions.assertEquals(records, pageInfo.getTotalList());
        Assertions.assertEquals(11, pageInfo.getTotal());
        Assertions.assertEquals(2, pageInfo.getCurrentPage());
        Assertions.assertEquals(10, pageInfo.getPageSize());
        Assertions.assertEquals(2, pageInfo.getTotalPage());
    }

    @Test
    public void testQueryUserListPageWithoutPermission() {
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> usersService.queryUserList(getGeneralUser(), "userTest", 1, 10));
        verifyNoInteractions(userDao);
    }

    @Test
    public void testUpdateUser() {
        String userName = "userTest0001";
        String userPassword = "userTest0001";
        // user not exist
        assertThrowsServiceException(
                Status.USER_NOT_EXIST,
                () -> usersService.updateUser(getLoginUser(),
                        0,
                        userName,
                        userPassword,
                        "3443@qq.com",
                        1,
                        "13457864543",
                        1,
                        "Asia/Shanghai"));

        // success
        when(userDao.queryById(any())).thenReturn(getUser());
        when(userDao.updateById(any())).thenReturn(true);
        assertDoesNotThrow(() -> usersService.updateUser(getLoginUser(),
                1,
                userName,
                userPassword,
                "32222s@qq.com",
                1,
                "13457864543",
                1,
                "Asia/Shanghai"));

        // non-admin should not modify tenantId
        when(userDao.queryById(2)).thenReturn(getNonAdminUser());
        User user = userDao.queryById(2);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM, () -> usersService.updateUser(user,
                2,
                userName,
                userPassword,
                "abc@qq.com",
                1,
                "13457864543",
                1,
                "Asia/Shanghai"));
    }

    @Test
    public void testUpdateUserSimple() {
        // null user -> USER_NOT_EXIST
        assertThrowsServiceException(Status.USER_NOT_EXIST, () -> usersService.updateUser(null));

        // user with null id -> USER_NOT_EXIST
        User noIdUser = new User();
        assertThrowsServiceException(Status.USER_NOT_EXIST, () -> usersService.updateUser(noIdUser));

        // update failure (0 rows affected) -> UPDATE_USER_ERROR
        User failingUser = new User();
        failingUser.setId(1);
        Mockito.when(userDao.updateById(Mockito.any())).thenReturn(false);
        assertThrowsServiceException(Status.UPDATE_USER_ERROR, () -> usersService.updateUser(failingUser));

        // success path (1 row affected)
        User successUser = new User();
        successUser.setId(2);
        Mockito.when(userDao.updateById(Mockito.any())).thenReturn(true);
        User updated = usersService.updateUser(successUser);
        Assertions.assertNotNull(updated);
        Assertions.assertEquals(2, updated.getId());
        Assertions.assertNotNull(updated.getUpdateTime(), "updateTime should be set");
    }

    @Test
    public void testDeleteUserById() {
        User loginUser = new User();
        when(userDao.queryTenantCodeByUserId(1)).thenReturn(getUser());
        when(userDao.queryById(1)).thenReturn(getUser());
        when(userDao.deleteById(1)).thenReturn(true);
        // no operate
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> usersService.deleteUserById(loginUser, 3));

        // user not exist
        loginUser.setUserType(UserType.ADMIN_USER);
        assertThrowsServiceException(Status.USER_NOT_EXIST,
                () -> usersService.deleteUserById(loginUser, 3));

        // user is project owner
        Mockito.when(projectDao.queryProjectCreatedByUser(1)).thenReturn(Lists.newArrayList(new Project()));
        assertThrowsServiceException(Status.TRANSFORM_PROJECT_OWNERSHIP,
                () -> usersService.deleteUserById(loginUser, 1));
        Mockito.verifyNoInteractions(projectUserPermissionDao);

        // success
        Mockito.when(projectDao.queryProjectCreatedByUser(1)).thenReturn(null);
        assertDoesNotThrow(() -> usersService.deleteUserById(loginUser, 1));
        Mockito.verify(projectUserPermissionDao).revokeAllPermissionsByUserId(1);
        Mockito.verify(resourceAdminDao).revokeByUser(1);
    }

    @Test
    public void testGrantProject() {
        String projectIds = "100000,120000";
        User loginUser = new User();
        int userId = 3;

        // user not exist
        loginUser.setId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
        when(userDao.queryById(userId)).thenReturn(null);
        assertThrowsServiceException(Status.USER_NOT_EXIST,
                () -> usersService.grantProject(loginUser, userId, projectIds));

        // SUCCESS
        Project first = new Project();
        first.setCode(10L);
        Project second = new Project();
        second.setCode(20L);
        when(projectDao.queryDetailById(100000)).thenReturn(first);
        when(projectDao.queryDetailById(120000)).thenReturn(second);
        when(userDao.queryById(userId)).thenReturn(getUser());
        assertDoesNotThrow(() -> usersService.grantProject(loginUser, userId, projectIds));

        Mockito.verify(projectAuthorizationService).replaceLegacyMemberPermissions(loginUser, 10L, userId,
                EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP,
                        ProjectPermission.EXECUTE));
        Mockito.verify(projectAuthorizationService).replaceLegacyMemberPermissions(loginUser, 20L, userId,
                EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP,
                        ProjectPermission.EXECUTE));
        Mockito.verifyNoInteractions(projectUserDao);

        // ERROR: NO_CURRENT_OPERATING_PERMISSION
        loginUser.setId(3);
        loginUser.setUserType(UserType.GENERAL_USER);
        when(userDao.queryById(3)).thenReturn(loginUser);
        assertThrowsServiceException(Status.NO_CURRENT_OPERATING_PERMISSION,
                () -> usersService.grantProject(loginUser, userId, projectIds));
    }

    @Test
    public void testGrantProjectWithReadPerm() {
        String projectIds = "100000,120000";
        User loginUser = new User();
        int userId = 3;

        // user not exist
        loginUser.setId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
        when(userDao.queryById(userId)).thenReturn(null);
        assertThrowsServiceException(Status.USER_NOT_EXIST,
                () -> usersService.grantProjectWithReadPerm(loginUser, userId, projectIds));

        // SUCCESS
        Project first = new Project();
        first.setCode(10L);
        Project second = new Project();
        second.setCode(20L);
        when(projectDao.queryDetailById(100000)).thenReturn(first);
        when(projectDao.queryDetailById(120000)).thenReturn(second);
        when(userDao.queryById(userId)).thenReturn(getUser());
        assertDoesNotThrow(() -> usersService.grantProjectWithReadPerm(loginUser, userId, projectIds));

        Mockito.verify(projectAuthorizationService).replaceLegacyMemberPermissions(loginUser, 10L, userId,
                EnumSet.of(ProjectPermission.VIEW));
        Mockito.verify(projectAuthorizationService).replaceLegacyMemberPermissions(loginUser, 20L, userId,
                EnumSet.of(ProjectPermission.VIEW));
        Mockito.verifyNoInteractions(projectUserDao);

        // ERROR: NO_CURRENT_OPERATING_PERMISSION
        loginUser.setId(3);
        loginUser.setUserType(UserType.GENERAL_USER);
        when(userDao.queryById(3)).thenReturn(loginUser);
        assertThrowsServiceException(Status.NO_CURRENT_OPERATING_PERMISSION,
                () -> usersService.grantProjectWithReadPerm(loginUser, userId, projectIds));
    }

    @Test
    public void testGrantProjectByCode() {
        User user = getUser();
        when(userDao.queryById(100)).thenReturn(getUser());
        when(projectDao.queryByCode(10L)).thenReturn(getProject());
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectAuthorizationService).replaceLegacyMemberPermissions(Mockito.eq(user), Mockito.eq(10L),
                        Mockito.eq(100), Mockito.anySet());
        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> usersService.grantProjectByCode(user, 100, 10L));
        Mockito.verifyNoInteractions(projectUserDao);
    }

    @Test
    public void testRevokeProject() {
        User user = getUser();
        usersService.revokeProject(user, 100, 10L);
        Mockito.verify(projectAuthorizationService).replaceLegacyMemberPermissions(user, 10L, 100,
                Collections.emptySet());
        Mockito.verifyNoInteractions(projectUserDao);
    }

    @Test
    public void testRevokeProjectById() {
        User admin = getUser();
        admin.setUserType(UserType.ADMIN_USER);
        when(userDao.queryById(100)).thenReturn(getUser());
        Project project = new Project();
        project.setCode(10L);
        when(projectDao.queryDetailById(5)).thenReturn(project);
        usersService.revokeProjectById(admin, 100, "5,5");
        Mockito.verify(projectAuthorizationService).replaceLegacyMemberPermissions(admin, 10L, 100,
                Collections.emptySet());
        Mockito.verifyNoInteractions(projectUserDao);
    }

    @Test
    public void testBulkProjectGrantRejectsMissingProject() {
        User admin = getUser();
        admin.setUserType(UserType.ADMIN_USER);
        when(userDao.queryById(100)).thenReturn(getUser());
        assertThrowsServiceException(Status.PROJECT_NOT_FOUND,
                () -> usersService.grantProject(admin, 100, "5"));
        Mockito.verifyNoInteractions(projectAuthorizationService, projectUserDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "2147483648", "5,abc", "5,2147483648", "5,,6", "5,"})
    public void testBulkProjectPermissionsRejectInvalidIdsBeforeChangingPermissions(String projectIds) {
        User admin = getUser();
        admin.setUserType(UserType.ADMIN_USER);
        when(userDao.queryById(100)).thenReturn(getUser());
        Project project = new Project();
        project.setCode(10L);
        when(projectDao.queryDetailById(5)).thenReturn(project);

        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.grantProject(admin, 100, projectIds));
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.grantProjectWithReadPerm(admin, 100, projectIds));
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.revokeProjectById(admin, 100, projectIds));
        Mockito.verifyNoInteractions(projectAuthorizationService, projectUserDao);
    }

    private User getLoginUser() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
        return loginUser;
    }

    @Test
    public void getUserInfo() {
        User loginUser = new User();
        loginUser.setUserName("admin");
        loginUser.setUserType(UserType.ADMIN_USER);
        // get admin user
        User adminInfo = usersService.getUserInfo(loginUser);
        Assertions.assertEquals("admin", adminInfo.getUserName());

        // get general user
        loginUser.setUserType(null);
        loginUser.setId(1);
        when(userDao.queryDetailsById(1)).thenReturn(getGeneralUser());
        when(alertGroupDao.queryByUserId(1)).thenReturn(getAlertGroups());
        User generalInfo = usersService.getUserInfo(loginUser);
        Assertions.assertEquals("userTest0001", generalInfo.getUserName());
    }

    @Test
    public void getUserInfoReturnsOnlyAlertGroupNames() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setUserType(UserType.GENERAL_USER);
        when(userDao.queryDetailsById(1)).thenReturn(getGeneralUser());

        AlertGroup singleGroup = new AlertGroup();
        singleGroup.setId(1);
        singleGroup.setGroupName("ops-team");
        AlertGroup multiGroup1 = new AlertGroup();
        multiGroup1.setId(2);
        multiGroup1.setGroupName("ops-team");
        AlertGroup multiGroup2 = new AlertGroup();
        multiGroup2.setId(3);
        multiGroup2.setGroupName("dev-team");
        when(alertGroupDao.queryByUserId(1))
                .thenReturn(Collections.singletonList(singleGroup), Lists.newArrayList(multiGroup1, multiGroup2));

        Assertions.assertEquals("ops-team", usersService.getUserInfo(loginUser).getAlertGroup());
        Assertions.assertEquals("ops-team,dev-team", usersService.getUserInfo(loginUser).getAlertGroup());
    }

    @Test
    public void testQueryAllGeneralUsers() {
        User loginUser = new User();
        // no operate
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> usersService.queryAllGeneralUsers(loginUser));
        // success
        loginUser.setUserType(UserType.ADMIN_USER);
        when(userDao.queryAllGeneralUser()).thenReturn(getUserList());
        List<User> users = usersService.queryAllGeneralUsers(loginUser);
        Assertions.assertFalse(users.isEmpty());
    }

    @Test
    public void testVerifyUserName() {
        when(userDao.queryByUserNameAccurately("available")).thenReturn(null);
        assertDoesNotThrow(() -> usersService.verifyUserName("available"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    public void testVerifyEmptyUserName(String userName) {
        assertThrowsServiceException(Status.USER_NAME_NULL, () -> usersService.verifyUserName(userName));
        verifyNoInteractions(userDao);
    }

    @Test
    public void testVerifyExistingUserName() {
        when(userDao.queryByUserNameAccurately("userTest0001")).thenReturn(getUser());
        assertThrowsServiceException(Status.USER_NAME_EXIST,
                () -> usersService.verifyUserName("userTest0001"));
    }

    @Test
    public void testRegisterUser() {
        String userName = "userTest0002~";
        String userPassword = "userTest";
        String repeatPassword = "userTest";
        String email = "123@qq.com";

        // userName error
        final String userNameInvalid = userName;
        final String passwordInitial = userPassword;
        final String repeatInitial = repeatPassword;
        final String emailInitial = email;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.registerUser(userNameInvalid, passwordInitial, repeatInitial, emailInitial));

        userName = "userTest0002";
        userPassword = "userTest000111111111111111";
        // password error
        final String userNameOk = userName;
        final String passwordTooLong = userPassword;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.registerUser(userNameOk, passwordTooLong, repeatInitial, emailInitial));

        userPassword = "userTest0002";
        email = "1q.com";
        // email error
        final String passwordOk = userPassword;
        final String emailInvalid = email;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.registerUser(userNameOk, passwordOk, repeatInitial, emailInvalid));

        // repeatPassword error
        email = "7400@qq.com";
        repeatPassword = "userPassword";
        final String emailOk = email;
        final String repeatMismatch = repeatPassword;
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.registerUser(userNameOk, passwordOk, repeatMismatch, emailOk));

        // success
        repeatPassword = "userTest0002";
        User registered = usersService.registerUser(userNameOk, passwordOk, repeatPassword, emailOk);
        Assertions.assertNotNull(registered);
    }

    @Test
    public void testActivateUser() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        String userName = "userTest0002~";

        // not admin
        final String invalidName = userName;
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> usersService.activateUser(user, invalidName));

        // userName error
        user.setUserType(UserType.ADMIN_USER);
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.activateUser(user, invalidName));

        // user not exist
        userName = "userTest10013";
        final String missingName = userName;
        assertThrowsServiceException(Status.USER_NOT_EXIST,
                () -> usersService.activateUser(user, missingName));

        // user state error
        userName = "userTest0001";
        final String existingName = userName;
        when(userDao.queryByUserNameAccurately(existingName)).thenReturn(getUser());
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> usersService.activateUser(user, existingName));

        // success
        when(userDao.queryByUserNameAccurately(existingName)).thenReturn(getDisabledUser());
        User activated = usersService.activateUser(user, existingName);
        Assertions.assertNotNull(activated);
    }

    @Test
    public void testBatchActivateUser() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        List<String> userNames = new ArrayList<>();
        userNames.add("userTest0001");
        userNames.add("userTest0002");
        userNames.add("userTest0003~");
        userNames.add("userTest0004");

        // not admin
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> usersService.batchActivateUser(user, userNames));

        // batch activate user names
        user.setUserType(UserType.ADMIN_USER);
        when(userDao.queryByUserNameAccurately("userTest0001")).thenReturn(getUser());
        when(userDao.queryByUserNameAccurately("userTest0002")).thenReturn(getDisabledUser());
        Map<String, Object> result = usersService.batchActivateUser(user, userNames);
        Map<String, Object> successData = (Map<String, Object>) result.get("success");
        int totalSuccess = (Integer) successData.get("sum");

        Map<String, Object> failedData = (Map<String, Object>) result.get("failed");
        int totalFailed = (Integer) failedData.get("sum");

        Assertions.assertEquals(1, totalSuccess);
        Assertions.assertEquals(3, totalFailed);
    }

    @Test
    public void testCreateUserIfNotExists() {
        User user;
        String userName = "userTest0001";
        String userPassword = "userTest";
        String email = "abc@x.com";
        String phone = "17366666666";
        String tenantCode = "tenantCode";
        int stat = 1;

        // User exists
        when(userDao.queryById(getUser().getId())).thenReturn(getUser());
        when(userDao.queryDetailsById(getUser().getId())).thenReturn(getUser());
        when(userDao.queryByUserNameAccurately(userName)).thenReturn(getUser());
        when(userDao.updateById(any())).thenReturn(true);
        user = usersService.createUserIfNotExists(userName, userPassword, email, phone, tenantCode, stat);
        Assertions.assertEquals(getUser(), user);

        // User not exists
        when(userDao.queryByUserNameAccurately(userName)).thenReturn(null);
        Mockito.when(tenantDao.queryByCode(tenantCode)).thenReturn(Optional.of(getTenant()));
        user = usersService.createUserIfNotExists(userName, userPassword, email, phone, tenantCode, stat);
        Assertions.assertNotNull(user);
    }

    /**
     * get disabled user
     */
    private User getDisabledUser() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setUserName("userTest0001");
        user.setUserPassword("userTest0001");
        user.setState(0);
        return user;
    }

    /**
     * Get project
     */
    private Project getProject() {
        Project project = new Project();
        project.setId(1);
        project.setCode(1L);
        project.setUserId(1);
        project.setName("PJ-001");
        project.setPerm(7);
        project.setDefCount(0);
        return project;
    }

    /**
     * get user
     */
    private User getGeneralUser() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setUserName("userTest0001");
        user.setUserPassword("userTest0001");
        return user;
    }

    private List<User> getUserList() {
        List<User> userList = new ArrayList<>();
        userList.add(getGeneralUser());
        return userList;
    }

    /**
     * get user
     */
    private User getUser() {
        User user = new User();
        user.setId(0);
        user.setUserType(UserType.ADMIN_USER);
        user.setUserName("userTest0001");
        user.setUserPassword("userTest0001");
        user.setState(1);
        return user;
    }

    /**
     * get non-admin user
     */
    private User getNonAdminUser() {
        User user = new User();
        user.setId(2);
        user.setUserType(UserType.GENERAL_USER);
        user.setUserName("userTest0001");
        user.setUserPassword("userTest0001");
        user.setTenantId(2);
        return user;
    }

    /**
     * get tenant
     */
    private Tenant getTenant() {
        Tenant tenant = new Tenant();
        tenant.setId(1);
        return tenant;
    }

    private List<AlertGroup> getAlertGroups() {
        List<AlertGroup> alertGroups = new ArrayList<>();
        AlertGroup alertGroup = new AlertGroup();
        alertGroups.add(alertGroup);
        return alertGroups;
    }
}
