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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.ResourcePermissionCheckService;
import org.apache.dolphinscheduler.api.service.impl.AlertGroupServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;

import org.apache.commons.collections4.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
public class AlertGroupServiceTest {

    private String tooLongDescription =
            "this is a toooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooo"
                    +
                    "ooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooo"
                    +
                    "ooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooooo long description";

    @InjectMocks
    private AlertGroupServiceImpl alertGroupService;

    @Mock
    private ResourceAdminService resourceAdminService;
    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Mock
    private ProjectAuthorizationService projectAuthorizationService;

    @Mock
    private AlertGroupDao alertGroupDao;

    private String groupName = "AlertGroupServiceTest";

    @Spy
    private ResourcePermissionCheckService resourcePermissionCheckService;

    @Test
    public void testQueryAlertGroup() {
        User user = getLoginUser();
        when(alertGroupDao.queryAllGroupList()).thenReturn(getList());
        Assertions.assertEquals(1, alertGroupService.queryAllAlertGroup(user).size());
        Assertions.assertEquals(1, alertGroupService.queryAllAlertGroup(user, null).size());
        user.setUserType(UserType.GENERAL_USER);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.queryAllAlertGroup(user));
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.queryAllAlertGroup(user, null));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testQueryAlertGroupByProject() {
        User user = new User();
        user.setId(2);
        user.setUserType(UserType.GENERAL_USER);
        long projectCode = 100L;

        when(alertGroupDao.queryByProject(projectCode)).thenReturn(getList());
        Assertions.assertEquals(1, alertGroupService.queryAllAlertGroup(user, projectCode).size());
        verify(projectAuthorizationService).requirePermission(user, projectCode, ProjectPermission.VIEW);

        when(alertGroupDao.queryByProject(projectCode)).thenReturn(Collections.emptyList());
        Assertions.assertTrue(alertGroupService.queryAllAlertGroup(user, projectCode).isEmpty());

        doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM))
                .when(projectAuthorizationService).requirePermission(user, 200L, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.queryAllAlertGroup(user, 200L));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testQueryAlertGroupById() {
        User user = getLoginUser();
        user.setId(2);
        user.setUserType(UserType.GENERAL_USER);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.queryAlertGroupById(user, 1));

        user.setId(1);
        user.setUserType(UserType.ADMIN_USER);
        when(alertGroupDao.queryById(999)).thenReturn(null);

        assertThrowsServiceException(Status.ALERT_GROUP_NOT_EXIST,
                () -> alertGroupService.queryAlertGroupById(user, 999));

        when(alertGroupDao.queryById(999)).thenReturn(getEntity());
        assertDoesNotThrow(() -> alertGroupService.queryAlertGroupById(user, 999));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testListPaging() {
        IPage<AlertGroup> page = new Page<>(1, 10);
        page.setTotal(1L);
        page.setRecords(getList());
        when(alertGroupDao.queryAlertGroupPage(any(Page.class), eq(groupName))).thenReturn(page);
        User user = new User();
        // non-admin denied
        user.setUserType(UserType.GENERAL_USER);
        user.setId(88);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.listPaging(user, groupName, 1, 10));

        // admin allowed
        user.setUserType(UserType.ADMIN_USER);
        user.setId(0);
        PageInfo<AlertGroup> alertGroupPageInfo = alertGroupService.listPaging(user, groupName, 1, 10);
        assertNotNull(alertGroupPageInfo);
        Assertions.assertTrue(CollectionUtils.isNotEmpty(alertGroupPageInfo.getTotalList()));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testCreateAlertgroup() {

        when(alertGroupDao.insert(any(AlertGroup.class))).thenAnswer(call -> {
            call.getArgument(0, AlertGroup.class).setId(4);
            return 1;
        });
        User user = new User();
        user.setId(0);
        // no operate
        user.setUserType(UserType.GENERAL_USER);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.createAlertGroup(user, groupName, groupName, null));

        user.setUserType(UserType.ADMIN_USER);
        user.setId(0);
        // success
        assertThrowsServiceException(Status.DESCRIPTION_TOO_LONG_ERROR,
                () -> alertGroupService.createAlertGroup(user, groupName, tooLongDescription, null));
        AlertGroup alertGroup = alertGroupService.createAlertGroup(user, groupName, groupName, null);
        Mockito.verify(resourceAdminService).assignCreator(user, ProjectResourceType.ALERT_GROUP, 4);
        assertNotNull(alertGroup);

        when(alertGroupDao.insert(any(AlertGroup.class))).thenReturn(-1);
        assertThrowsServiceException(Status.CREATE_ALERT_GROUP_ERROR,
                () -> alertGroupService.createAlertGroup(user, groupName, groupName, null));

        when(alertGroupDao.insert(any(AlertGroup.class))).thenThrow(DuplicateKeyException.class);
        assertThrowsServiceException(Status.ALERT_GROUP_EXIST,
                () -> alertGroupService.createAlertGroup(user, groupName, groupName, null));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testCreateAlertgroupDuplicate() {

        when(alertGroupDao.insert(any(AlertGroup.class))).thenThrow(new DuplicateKeyException("group name exist"));
        User user = new User();
        user.setUserType(UserType.ADMIN_USER);
        user.setId(0);
        assertThrowsServiceException(Status.ALERT_GROUP_EXIST,
                () -> alertGroupService.createAlertGroup(user, groupName, groupName, null));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testUpdateAlertgroup() {

        User user = new User();
        user.setId(0);
        // no operate
        user.setUserType(UserType.GENERAL_USER);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.updateAlertGroupById(user, 1, groupName, groupName, null));

        // not exist
        user.setUserType(UserType.ADMIN_USER);
        assertThrowsServiceException(Status.ALERT_GROUP_NOT_EXIST,
                () -> alertGroupService.updateAlertGroupById(user, 1, groupName, groupName, null));

        assertThrowsServiceException(Status.DESCRIPTION_TOO_LONG_ERROR,
                () -> alertGroupService.updateAlertGroupById(user, 1, groupName, tooLongDescription, null));

        // success
        when(alertGroupDao.queryById(2)).thenReturn(getEntity());
        assertDoesNotThrow(() -> alertGroupService.updateAlertGroupById(user, 2, groupName, groupName, null));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testUpdateAlertgroupDuplicate() {
        User user = new User();
        user.setId(0);
        user.setUserType(UserType.ADMIN_USER);
        when(alertGroupDao.queryById(2)).thenReturn(getEntity());
        when(alertGroupDao.updateById(Mockito.any()))
                .thenThrow(new DuplicateKeyException("group name exist"));
        assertThrowsServiceException(Status.ALERT_GROUP_EXIST,
                () -> alertGroupService.updateAlertGroupById(user, 2, groupName, groupName, null));
        verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void testDelAlertgroupById() {
        User user = new User();
        user.setId(0);
        // no operate
        user.setUserType(UserType.GENERAL_USER);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.deleteAlertGroupById(user, 1));

        // not exist
        user.setUserType(UserType.ADMIN_USER);
        user.setId(0);
        assertThrowsServiceException(Status.ALERT_GROUP_NOT_EXIST,
                () -> alertGroupService.deleteAlertGroupById(user, 2));

        // not allowed
        assertThrowsServiceException(Status.NOT_ALLOW_TO_DELETE_DEFAULT_ALARM_GROUP,
                () -> alertGroupService.deleteAlertGroupById(user, 1));
        // success
        when(alertGroupDao.queryById(4)).thenReturn(getEntity());
        assertDoesNotThrow(() -> alertGroupService.deleteAlertGroupById(user, 4));
        Mockito.verify(resourceAuthorizationDao).revokeByResource(ProjectResourceType.ALERT_GROUP, "4");
        verifyNoInteractions(resourcePermissionCheckService);
        Mockito.verify(resourceAdminService).removeAll(ProjectResourceType.ALERT_GROUP, 4);
    }

    @Test
    public void testVerifyGroupName() {
        User generalUser = new User();
        generalUser.setId(2);
        generalUser.setUserType(UserType.GENERAL_USER);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> alertGroupService.existGroupName(generalUser, groupName));

        // group name not exist
        boolean result = alertGroupService.existGroupName(getLoginUser(), groupName);
        Assertions.assertFalse(result);
        when(alertGroupDao.existGroupName(groupName)).thenReturn(true);

        // group name exist
        result = alertGroupService.existGroupName(getLoginUser(), groupName);
        Assertions.assertTrue(result);
        verifyNoInteractions(resourcePermissionCheckService);
    }

    /**
     * create admin user
     */
    private User getLoginUser() {

        User loginUser = new User();
        loginUser.setUserType(UserType.ADMIN_USER);
        loginUser.setId(99999999);
        return loginUser;
    }

    /**
     * get list
     */
    private List<AlertGroup> getList() {
        List<AlertGroup> alertGroups = new ArrayList<>();
        alertGroups.add(getEntity());
        return alertGroups;
    }

    /**
     * get entity
     */
    private AlertGroup getEntity() {
        AlertGroup alertGroup = new AlertGroup();
        alertGroup.setId(0);
        alertGroup.setGroupName(groupName);
        return alertGroup;
    }

}
