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

package org.apache.dolphinscheduler.api.test.cases;

import org.apache.dolphinscheduler.api.test.core.DolphinScheduler;
import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.entity.LoginResponseData;
import org.apache.dolphinscheduler.api.test.entity.TenantListPagingResponseData;
import org.apache.dolphinscheduler.api.test.entity.TenantListPagingResponseTotalList;
import org.apache.dolphinscheduler.api.test.pages.LoginPage;
import org.apache.dolphinscheduler.api.test.pages.security.TenantPage;
import org.apache.dolphinscheduler.api.test.utils.JSONUtils;

import lombok.extern.slf4j.Slf4j;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.DisableIfTestFails;

@DolphinScheduler(composeFiles = "docker/basic/docker-compose.yaml")
@Slf4j
@DisableIfTestFails
public class TenantAPITest {

    private static final String tenant = System.getProperty("user.name");

    private static final String user = "admin";

    private static final String password = "dolphinscheduler123";

    private static String sessionId = null;

    private static Integer existTenantId = null;

    @BeforeAll
    public static void setup() {
        LoginPage loginPage = new LoginPage();
        HttpResponse loginHttpResponse = loginPage.login(user, password);

        sessionId =
                JSONUtils.convertValue(loginHttpResponse.getBody().getData(), LoginResponseData.class).getSessionId();
    }

    @AfterAll
    public static void cleanup() {
        log.info("success cleanup");
    }

    @Test
    @Order(1)
    public void testCreateTenant() {
        TenantPage tenantPage = new TenantPage();

        HttpResponse createTenantHttpResponse = tenantPage.createTenant(sessionId, tenant, "");

        Assertions.assertEquals(201, createTenantHttpResponse.getStatusCode());
        Assertions.assertEquals("0", createTenantHttpResponse.getBody().getCode());
        Assertions.assertTrue(createTenantHttpResponse.getBody().getSuccess());
    }

    @Test
    @Order(2)
    public void testDuplicateCreateTenant() {
        TenantPage tenantPage = new TenantPage();

        HttpResponse createTenantHttpResponse = tenantPage.createTenant(sessionId, tenant, "");

        Assertions.assertEquals(201, createTenantHttpResponse.getStatusCode());
        Assertions.assertEquals("Tenant-001", createTenantHttpResponse.getBody().getCode());
        Assertions.assertFalse(createTenantHttpResponse.getBody().getSuccess());
    }

    @Test
    @Order(5)
    public void testGetTenantListPaging() {
        TenantPage tenantPage = new TenantPage();

        HttpResponse createTenantHttpResponse = tenantPage.getTenantListPaging(sessionId, 1, 10, "");
        boolean result = false;

        for (TenantListPagingResponseTotalList tenantListPagingResponseTotalList : JSONUtils
                .convertValue(createTenantHttpResponse.getBody().getData(), TenantListPagingResponseData.class)
                .getTotalList()) {
            if (tenantListPagingResponseTotalList.getTenantCode().equals(tenant)) {
                result = true;
                existTenantId = tenantListPagingResponseTotalList.getId();
                break;
            }
        }

        Assertions.assertTrue(createTenantHttpResponse.getBody().getSuccess());
        Assertions.assertTrue(result);
    }

    @Test
    @Order(10)
    public void testDeleteTenant() {
        TenantPage tenantPage = new TenantPage();

        HttpResponse deleteTenantHttpResponse = tenantPage.deleteTenant(sessionId, existTenantId);

        Assertions.assertTrue(deleteTenantHttpResponse.getBody().getSuccess());
    }
}
