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

package org.apache.dolphinscheduler.plugin.datasource.kyuubi.param;

import org.apache.dolphinscheduler.plugin.datasource.api.datasource.SqlExecutor;
import org.apache.dolphinscheduler.spi.datasource.BaseConnectionParam;

import org.apache.kyuubi.jdbc.hive.KyuubiPreparedStatement;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.mockito.Mockito;

class KyuubiSqlSessionIT {

    private final KyuubiDataSourceProcessor processor = new KyuubiDataSourceProcessor();

    @Test
    void sessionOverrideIsLocal() throws Exception {
        String url = System.getProperty("kyuubi.test.url");
        Assertions.assertNotNull(url, "Supply -Dkyuubi.test.url for a dedicated test server");
        for (String field : new String[]{"jdbcUrl", "rawJdbcUrl"}) {
            String json = "{\"user\":\"test\",\"" + field + "\":\"" + url + "\"}";
            String before = setting(json, null);
            Assertions.assertNotEquals("spark.sql.shuffle.partitions=8", before);
            Assertions.assertEquals("spark.sql.shuffle.partitions=8", setting(json, "spark.sql.shuffle.partitions=8"));
            Assertions.assertEquals(before, setting(json, null));
        }
    }

    private String setting(String json, String override) throws Exception {
        BaseConnectionParam params = processor.createSqlConnectionParams(json, override);
        try (
                Connection connection = processor.getConnection(params);
                SqlExecutor executor = processor.createSqlExecutor();
                PreparedStatement statement = connection.prepareStatement("set spark.sql.shuffle.partitions");
                ResultSet rows = executor.executeQuery(statement)) {
            Assertions.assertTrue(rows.next());
            return rows.getMetaData().getColumnCount() == 1 ? rows.getString(1)
                    : rows.getString(1) + "=" + rows.getString(2);
        }
    }

    @Test
    void readsOperationLogsBeforeJdbcReturns() throws Exception {
        String url = System.getProperty("kyuubi.test.url");
        String json = "{\"user\":\"test\",\"jdbcUrl\":\"" + url + "\"}";
        try (
                Connection connection = processor.getConnection(processor.createSqlConnectionParams(json, null));
                SqlExecutor executor = processor.createSqlExecutor();
                PreparedStatement statement = connection.prepareStatement(
                        "select reflect('java.lang.Thread','sleep',cast(8000 as bigint))")) {
            KyuubiPreparedStatement driver = (KyuubiPreparedStatement) statement;
            KyuubiPreparedStatement observed =
                    Mockito.mock(KyuubiPreparedStatement.class, AdditionalAnswers.delegatesTo(driver));
            AtomicBoolean returned = new AtomicBoolean();
            AtomicBoolean early = new AtomicBoolean();
            AtomicReference<Thread> reader = new AtomicReference<>();
            Mockito.doAnswer(call -> {
                reader.set(Thread.currentThread());
                List<String> lines = driver.getQueryLog(true, call.getArgument(1));
                if (!returned.get() && !lines.isEmpty()) {
                    early.set(true);
                }
                return lines;
            }).when(observed).getQueryLog(Mockito.eq(true), Mockito.anyInt());
            Mockito.doAnswer(call -> {
                ResultSet result = driver.executeQuery();
                returned.set(true);
                return result;
            }).when(observed).executeQuery();
            try (ResultSet rows = executor.executeQuery(observed)) {
                Assertions.assertTrue(rows.next());
                Assertions.assertTrue(early.get(),
                        "Enable operation logging and check the server long polling interval");
                Assertions.assertFalse(reader.get().isAlive());
            }
        }
    }
}
