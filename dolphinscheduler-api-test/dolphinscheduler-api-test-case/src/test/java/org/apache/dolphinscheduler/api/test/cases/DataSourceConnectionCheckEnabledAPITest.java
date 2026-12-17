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

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.test.core.DolphinScheduler;
import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.entity.LoginResponseData;
import org.apache.dolphinscheduler.api.test.pages.LoginPage;
import org.apache.dolphinscheduler.api.test.pages.datasource.DataSourcePage;
import org.apache.dolphinscheduler.api.test.utils.JSONUtils;

import java.util.LinkedHashMap;

import lombok.extern.slf4j.Slf4j;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.DisableIfTestFails;

@DolphinScheduler(composeFiles = "docker/datasource-connection-check-enabled/docker-compose.yaml")
@Slf4j
@DisableIfTestFails
public class DataSourceConnectionCheckEnabledAPITest {

    private static final String username = "admin";

    private static final String password = "dolphinscheduler123";

    private static String sessionId;

    private static DataSourcePage dataSourcePage;

    private static int createdDataSourceId;

    @BeforeAll
    public static void setup() {
        LoginPage loginPage = new LoginPage();
        HttpResponse loginResponse = loginPage.login(username, password);
        sessionId = JSONUtils.convertValue(loginResponse.getBody().getData(), LoginResponseData.class).getSessionId();
        dataSourcePage = new DataSourcePage(sessionId);
    }

    @AfterAll
    public static void cleanup() {
        if (createdDataSourceId > 0) {
            dataSourcePage.deleteDataSource(createdDataSourceId);
        }
    }

    @Test
    @Order(10)
    void testCreateDataSourceWithInvalidHostShouldFail() {
        HttpResponse response = dataSourcePage.createDataSource(
                "mysql_test_invalid", "MYSQL", "invalid-host-12345", 3306, "root", "password", "test_db");

        Assertions.assertEquals(Status.CONNECTION_TEST_FAILURE.getCode(), response.getBody().getCode(),
                "Creating datasource with invalid host should fail with a connection test failure");
    }

    @Test
    @Order(20)
    void testCreateReachableDataSourceShouldSucceed() {
        HttpResponse response = dataSourcePage.createDataSource(
                "pg_reachable", "POSTGRESQL", "postgres", 5432, "postgres", "postgres", "postgres");

        Assertions.assertTrue(response.getBody().getSuccess(),
                "Creating a reachable datasource should succeed when connection check is enabled");

        LinkedHashMap<String, Object> data = (LinkedHashMap<String, Object>) response.getBody().getData();
        createdDataSourceId = ((Number) data.get("id")).intValue();
    }

    @Test
    @Order(30)
    void testUpdateDataSourceToInvalidHostShouldFailWithoutPersisting() {
        HttpResponse response = dataSourcePage.updateDataSource(
                createdDataSourceId, "pg_reachable_updated", "POSTGRESQL", "another-invalid-host", 5432,
                "postgres", "postgres", "postgres");

        Assertions.assertEquals(Status.CONNECTION_TEST_FAILURE.getCode(), response.getBody().getCode(),
                "Updating datasource to an invalid host should fail with a connection test failure");

        HttpResponse queryResponse = dataSourcePage.queryDataSource(createdDataSourceId);
        Assertions.assertTrue(queryResponse.getBody().getSuccess(), "Querying datasource should succeed");

        LinkedHashMap<String, Object> data = (LinkedHashMap<String, Object>) queryResponse.getBody().getData();
        Assertions.assertEquals("pg_reachable", data.get("name"), "The failed update must not change the name");
        Assertions.assertEquals("postgres", data.get("host"), "The failed update must not change the host");
    }

    @Test
    @Order(40)
    void testUpdateDataSourceToReachableHostShouldSucceed() {
        HttpResponse response = dataSourcePage.updateDataSource(
                createdDataSourceId, "pg_reachable_updated", "POSTGRESQL", "postgres", 5432,
                "postgres", "postgres", "postgres");

        Assertions.assertTrue(response.getBody().getSuccess(),
                "Updating a datasource to a reachable host should succeed when connection check is enabled");

        HttpResponse queryResponse = dataSourcePage.queryDataSource(createdDataSourceId);
        LinkedHashMap<String, Object> data = (LinkedHashMap<String, Object>) queryResponse.getBody().getData();
        Assertions.assertEquals("pg_reachable_updated", data.get("name"),
                "The successful update should persist the new name");
        Assertions.assertEquals("postgres", data.get("host"), "The successful update should persist the new params");
    }
}
