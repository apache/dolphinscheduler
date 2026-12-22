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

package org.apache.dolphinscheduler.plugin.task.sql;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.PasswordUtils;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.enums.ResourceType;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.parameters.SqlParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.resource.DataSourceParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.resource.ResourceParametersHelper;
import org.apache.dolphinscheduler.spi.enums.DbType;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SqlTaskIT {

    private final String url =
            "jdbc:postgresql://" + System.getProperty("sql.test.host", "localhost") + ":5432/postgres";
    private final String table = "sql_task_" + UUID.randomUUID().toString().replace("-", "");
    private final TaskExecutionContext context = new TaskExecutionContext();
    private final SqlParameters params = new SqlParameters();
    private Connection connection;

    @BeforeEach
    void setup() throws Exception {
        String password = System.getenv("SQL_TEST_PASSWORD");
        connection = DriverManager.getConnection(url, "postgres", password);
        try (Statement statement = connection.createStatement()) {
            statement.execute("create table " + table + " (n int)");
        }
        Map<String, String> config = new HashMap<>();
        config.put("jdbcUrl", url);
        config.put("user", "postgres");
        config.put("password", PasswordUtils.encodePassword(password));
        DataSourceParameters source = new DataSourceParameters();
        source.setType(DbType.POSTGRESQL);
        source.setResourceType(ResourceType.DATASOURCE.name());
        source.setConnectionParams(JSONUtils.toJsonString(config));
        ResourceParametersHelper helper = new ResourceParametersHelper();
        helper.put(ResourceType.DATASOURCE, 1, source);
        context.setResourceParametersHelper(helper);
        context.setScheduleTime(System.currentTimeMillis());
        context.setPrepareParamsMap(
                Collections.singletonMap("input", new Property("input", Direct.IN, DataType.INTEGER, "42")));
        params.setType("POSTGRESQL");
        params.setDatasource(1);
        params.setLocalParams(Collections.singletonList(new Property("answer", Direct.OUT, DataType.INTEGER, null)));
    }

    @AfterEach
    void cleanup() throws Exception {
        if (connection != null) {
            try (Connection db = connection; Statement statement = db.createStatement()) {
                statement.execute("drop table if exists " + table);
            }
        }
    }

    private SqlTask task(String sql) {
        params.setSql(sql);
        context.setTaskParams(JSONUtils.toJsonString(params));
        return new SqlTask(context);
    }

    private int scalar(String expression) throws Exception {
        try (
                Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("select " + expression + " from " + table)) {
            Assertions.assertTrue(rows.next());
            return rows.getInt(1);
        }
    }

    @Test
    void sharedSessionAndBoundQuery() throws Exception {
        params.setPreStatements(
                Arrays.asList("create temporary table scratch(n int)", "insert into scratch values (1)"));
        params.setPostStatements(Collections.singletonList("insert into " + table + " select n from scratch"));
        SqlTask task = task("select n + ${input} as answer from scratch; select 0 as answer");
        task.handle(null);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.getExitStatusCode());
        Assertions.assertEquals("43", context.getVarPool().get(0).getValue());
        Assertions.assertEquals(1, scalar("n"));
    }

    @Test
    void lastUpdateCount() throws Exception {
        params.setSqlType(1);
        task("insert into " + table + " values (1); insert into " + table + " values (2), (3)").handle(null);
        Assertions.assertEquals("2", context.getVarPool().get(0).getValue());
        Assertions.assertEquals(6, scalar("sum(n)"));
    }

    @Test
    void cancelledBeforeExecutionCannotWrite() throws Exception {
        params.setSqlType(1);
        SqlTask task = task("insert into " + table + " values (1)");
        task.cancel();
        task.handle(null);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_KILL, task.getExitStatusCode());
        Assertions.assertEquals(0, scalar("count(*)"));
    }

    @Test
    void cancellationInterruptsBlockedStatementAndSkipsPost() throws Exception {
        params.setPostStatements(Collections.singletonList("insert into " + table + " values (1)"));
        SqlTask task = task("select pg_sleep(30) as " + table);
        CompletableFuture<Void> run = CompletableFuture.runAsync(() -> task.handle(null));
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            try (Statement statement = connection.createStatement()) {
                while (true) {
                    try (
                            ResultSet rows = statement
                                    .executeQuery("select 1 from pg_stat_activity where pid <> pg_backend_pid() "
                                            + "and state = 'active' and query like '%" + table + "%'")) {
                        if (rows.next()) {
                            break;
                        }
                    }
                    Assertions.assertTrue(System.nanoTime() < deadline, "query did not start");
                    Thread.sleep(50);
                }
            }
        } finally {
            task.cancel();
        }
        run.get(5, TimeUnit.SECONDS);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_KILL, task.getExitStatusCode());
        Assertions.assertEquals(0, scalar("count(*)"));
    }

    @Test
    void timeoutSkipsPost() throws Exception {
        context.setTaskTimeoutStrategy(TaskTimeoutStrategy.FAILED);
        context.setTaskTimeout(1);
        params.setPostStatements(Collections.singletonList("insert into " + table + " values (1)"));
        SqlTask task = task("select pg_sleep(10)");
        Assertions.assertThrows(TaskException.class, () -> task.handle(null));
        Assertions.assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
        Assertions.assertEquals(0, scalar("count(*)"));
    }

    @Test
    void mismatchedTypeFailsBeforeExecution() throws Exception {
        params.setType("MYSQL");
        SqlTask task = task("select 1");
        TaskException failure = Assertions.assertThrows(TaskException.class, () -> task.handle(null));
        Assertions.assertTrue(failure.getCause().getMessage().contains("mismatch"));
    }

    @Test
    void failedMainSkipsPost() throws Exception {
        params.setPostStatements(Collections.singletonList("insert into " + table + " values (1)"));
        SqlTask task = task("select 1 / 0");
        Assertions.assertThrows(TaskException.class, () -> task.handle(null));
        Assertions.assertEquals(TaskConstants.EXIT_CODE_FAILURE, task.getExitStatusCode());
        Assertions.assertEquals(0, scalar("count(*)"));
    }
}
