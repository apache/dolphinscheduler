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

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.enums.TenantStatus;
import org.apache.dolphinscheduler.api.service.impl.BaseServiceImpl;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;

import java.text.MessageFormat;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class BaseServiceTest {

    private BaseServiceImpl baseService;

    @BeforeEach
    public void setUp() {
        baseService = new BaseServiceImpl();
    }

    @Test
    public void testIsAdmin() {

        User user = new User();
        user.setUserType(UserType.ADMIN_USER);
        // ADMIN_USER
        Assertions.assertTrue(baseService.isAdmin(user));
        // GENERAL_USER
        user.setUserType(UserType.GENERAL_USER);
        Assertions.assertFalse(baseService.isAdmin(user));

    }

    @Test
    public void testPutMsg() {

        Result<Object> result = new Result<>();
        baseService.putMsg(result, Status.SUCCESS);
        Assertions.assertEquals(Status.SUCCESS.getMsg(), result.getMsg());
        BaseService service = baseService;
        service.putMsg(result, TenantStatus.TENANT_NOT_EXIST, 42);
        Assertions.assertEquals(10017, result.getCode().intValue());
        Assertions.assertEquals(MessageFormat.format(TenantStatus.TENANT_NOT_EXIST.getMsg(), 42), result.getMsg());

        service.putMsg(result, TenantStatus.TENANT_NOT_EXIST, (Object[]) null);
        Assertions.assertEquals(TenantStatus.TENANT_NOT_EXIST.getMsg(), result.getMsg());
    }

    @Test
    public void testHasPerm() {

        User user = new User();
        user.setId(1);
        // create user
        Assertions.assertTrue(baseService.canOperator(user, 1));

        // admin
        user.setId(2);
        user.setUserType(UserType.ADMIN_USER);
        Assertions.assertTrue(baseService.canOperator(user, 1));

    }

}
