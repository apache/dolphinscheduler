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

package org.apache.dolphinscheduler.api.enums;

import java.util.Locale;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;

class TenantStatusTest {

    @ParameterizedTest
    @MethodSource("tenantStatuses")
    void preservesCodeAndLocalizedMessages(TenantStatus status, int code, String enMsg, String zhMsg) {
        Assertions.assertEquals(code, status.getCode());
        ApiStatus expected = code == 10142 ? Status.QUERY_ONE_TASK_STATES_COUNT_ERROR : status;
        Assertions.assertSame(expected, Status.findStatusBy(code).get());

        LocaleContext original = LocaleContextHolder.getLocaleContext();
        try {
            LocaleContextHolder.setLocale(Locale.US);
            Assertions.assertEquals(enMsg, status.getMsg());
            LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
            Assertions.assertEquals(zhMsg, status.getMsg());
            LocaleContextHolder.setLocale(Locale.TRADITIONAL_CHINESE);
            Assertions.assertEquals(zhMsg, status.getMsg());
            LocaleContextHolder.setLocale(Locale.FRANCE);
            Assertions.assertEquals(enMsg, status.getMsg());
        } finally {
            LocaleContextHolder.setLocaleContext(original);
        }
    }

    private static Stream<Arguments> tenantStatuses() {
        return Stream.of(
                Arguments.of(TenantStatus.OS_TENANT_CODE_EXIST, 10009,
                        "os tenant code {0} already exists",
                        "操作系统租户[{0}]已存在"),
                Arguments.of(TenantStatus.TENANT_NOT_EXIST, 10017,
                        "tenant [{0}] not exists",
                        "租户[{0}]不存在"),
                Arguments.of(TenantStatus.OS_TENANT_CODE_HAS_ALREADY_EXISTS, 10124,
                        "os tenant code has already exists",
                        "操作系统租户已存在"),
                Arguments.of(TenantStatus.DELETE_TENANT_BY_ID_FAIL, 10142,
                        "delete tenant by id fail, for there are {0} workflow instances in executing using it",
                        "删除租户失败，有[{0}]个运行中的工作流实例正在使用"),
                Arguments.of(TenantStatus.DELETE_TENANT_BY_ID_FAIL_DEFINES, 10143,
                        "delete tenant by id fail, for there are {0} workflow definitions using it",
                        "删除租户失败，有[{0}]个工作流定义正在使用"),
                Arguments.of(TenantStatus.DELETE_TENANT_BY_ID_FAIL_USERS, 10144,
                        "delete tenant by id fail, for there are {0} users using it",
                        "删除租户失败，有[{0}]个用户正在使用"),
                Arguments.of(TenantStatus.CHECK_OS_TENANT_CODE_ERROR, 10164,
                        "Tenant code invalid, should follow linux's users naming conventions",
                        "非法的租户名，需要遵守 Linux 用户命名规范"),
                Arguments.of(TenantStatus.CURRENT_LOGIN_USER_TENANT_NOT_EXIST, 10181,
                        "the tenant of the currently login user is not specified",
                        "未指定当前登录用户的租户"),
                Arguments.of(TenantStatus.TENANT_NOT_SUITABLE, 50027,
                        "there is not any tenant suitable, please choose a tenant available.",
                        "没有合适的租户，请选择可用的租户"),
                Arguments.of(TenantStatus.TENANT_FULL_NAME_TOO_LONG_ERROR, 1300016,
                        "tenant's fullname is too long error",
                        "租户名过长"));
    }
}
