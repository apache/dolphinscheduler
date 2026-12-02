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

package org.apache.dolphinscheduler.api.permission;

import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@ExtendWith(MockitoExtension.class)
public class TenantResourcePermissionCheckTest {

    private static final Logger logger = LoggerFactory.getLogger(TenantResourcePermissionCheckTest.class);
    @InjectMocks
    private ResourcePermissionCheckServiceImpl.TenantResourcePermissionCheck tenantResourcePermissionCheck;

    @Mock
    private TenantDao tenantDao;

    @Mock
    private UserDao userDao;

    @Test
    public void testPermissionCheck() {
        User user = getLoginUser();
        Assertions.assertFalse(tenantResourcePermissionCheck.permissionCheck(user.getId(), null, logger));
    }

    @Test
    public void testAuthorizationTypes() {
        List<AuthorizationType> authorizationTypes = tenantResourcePermissionCheck.authorizationTypes();
        Assertions.assertEquals(Collections.singletonList(AuthorizationType.TENANT), authorizationTypes);
    }

    @Test
    public void testListAuthorizedResourceIdsForGeneralUserReturnsOnlyBoundTenant() {
        User user = getLoginUser();
        user.setTenantId(2);
        Tenant boundTenant = new Tenant();
        boundTenant.setId(2);
        Tenant otherTenant = new Tenant();
        otherTenant.setId(9);
        Mockito.when(userDao.queryById(user.getId())).thenReturn(user);

        Set<Integer> ids = tenantResourcePermissionCheck.listAuthorizedResourceIds(user.getId(), logger);

        Assertions.assertEquals(Collections.singleton(boundTenant.getId()), ids);
        Assertions.assertFalse(ids.contains(otherTenant.getId()));
        Mockito.verify(tenantDao, Mockito.never()).queryAll();
    }

    @Test
    public void testListAuthorizedResourceIdsForAdminReturnsEveryTenant() {
        Tenant first = new Tenant();
        first.setId(2);
        Tenant second = new Tenant();
        second.setId(9);
        Mockito.when(tenantDao.queryAll()).thenReturn(Arrays.asList(first, second));

        Set<Integer> ids = tenantResourcePermissionCheck.listAuthorizedResourceIds(0, logger);

        Assertions.assertEquals(new HashSet<>(Arrays.asList(first.getId(), second.getId())), ids);
        Mockito.verify(userDao, Mockito.never()).queryById(Mockito.anyInt());
    }

    @Test
    public void testListAuthorizedResourceIdsWhenGeneralUserHasNoTenant() {
        User user = getLoginUser();
        user.setTenantId(0);
        Mockito.when(userDao.queryById(user.getId())).thenReturn(user);

        Assertions.assertTrue(
                tenantResourcePermissionCheck.listAuthorizedResourceIds(user.getId(), logger).isEmpty());

        Mockito.when(userDao.queryById(user.getId())).thenReturn(null);
        Assertions.assertTrue(
                tenantResourcePermissionCheck.listAuthorizedResourceIds(user.getId(), logger).isEmpty());
    }

    private User getLoginUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("test");
        loginUser.setId(1);
        return loginUser;
    }
}
