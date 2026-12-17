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

package org.apache.dolphinscheduler.plugin.datasource.api.datasource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.spi.datasource.BaseConnectionParam;
import org.apache.dolphinscheduler.spi.datasource.ConnectionParam;
import org.apache.dolphinscheduler.spi.enums.DbType;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

public class AbstractDataSourceProcessorTest {

    @Test
    public void checkOtherTest() {
        AbstractDataSourceProcessor mockDataSourceProcessor = mock(AbstractDataSourceProcessor.class);
        Map<String, String> other = new HashMap<>();
        other.put("principal", "hadoop/_HOST@TEST.COM");
        doNothing().when(mockDataSourceProcessor).checkOther(other);
    }

    @Test
    public void checkOtherExceptionTest() {
        AbstractDataSourceProcessor mockDataSourceProcessor = mock(AbstractDataSourceProcessor.class);
        Map<String, String> other = new HashMap<>();
        other.put("arg0", "%");
        doThrow(new IllegalArgumentException()).when(mockDataSourceProcessor).checkOther(other);
    }

    @Test
    public void shouldNotIncludeMaliciousParams() {
        AbstractDataSourceProcessor mockDataSourceProcessor = mock(AbstractDataSourceProcessor.class);
        Map<String, String> other = new HashMap<>();
        other.put("allowLoadLocalInfile", "whatever");
        other.put("OutputLocation", "s3://test-data-xini/athena-query");
        doThrow(new IllegalArgumentException()).when(mockDataSourceProcessor).checkOther(other);
    }

    @Test
    public void transformOtherParamToMap() {
        AbstractDataSourceProcessor abstractDataSourceProcessor = new AbstractDataSourceProcessor() {

            @Override
            public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
                return null;
            }

            @Override
            public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
                return null;
            }

            @Override
            public ConnectionParam createConnectionParams(BaseDataSourceParamDTO datasourceParam) {
                return null;
            }

            @Override
            public ConnectionParam createConnectionParams(String connectionJson) {
                return null;
            }

            @Override
            public String getDatasourceDriver() {
                return null;
            }

            @Override
            public String getValidationQuery() {
                return null;
            }

            @Override
            public String getJdbcUrl(ConnectionParam connectionParam) {
                return null;
            }

            @Override
            public Connection getConnection(ConnectionParam connectionParam) {
                return null;
            }

            @Override
            public DbType getDbType() {
                return null;
            }

            @Override
            public DataSourceProcessor create() {
                return null;
            }
        };
        String other = "{\"useSSL\": \"true\"}";
        Map<String, String> stringStringMap = abstractDataSourceProcessor.transformOtherParamToMap(other);
        assertEquals("true", stringStringMap.get("useSSL"));
    }

    @Test
    public void checkDataSourceConnectivityExecutesValidationQuery() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        BaseConnectionParam connectionParam = mock(BaseConnectionParam.class);
        when(connectionParam.getValidationQuery()).thenReturn("select 1");

        AbstractDataSourceProcessor processor = new TestDataSourceProcessor(connection);

        assertTrue(processor.checkDataSourceConnectivity(connectionParam));
        verify(statement).execute("select 1");
        verify(connection).close();
    }

    @Test
    public void checkDataSourceConnectivitySkipsBlankValidationQuery() throws Exception {
        Connection connection = mock(Connection.class);
        BaseConnectionParam connectionParam = mock(BaseConnectionParam.class);
        when(connectionParam.getValidationQuery()).thenReturn(" ");

        AbstractDataSourceProcessor processor = new TestDataSourceProcessor(connection);

        assertTrue(processor.checkDataSourceConnectivity(connectionParam));
        verify(connection, never()).createStatement();
    }

    @Test
    public void checkDataSourceConnectivityReturnsFalseWhenValidationQueryFails() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.execute("select 1")).thenThrow(new SQLException("connection refused"));
        BaseConnectionParam connectionParam = mock(BaseConnectionParam.class);
        when(connectionParam.getValidationQuery()).thenReturn("select 1");

        AbstractDataSourceProcessor processor = new TestDataSourceProcessor(connection);

        assertFalse(processor.checkDataSourceConnectivity(connectionParam));
    }

    private static class TestDataSourceProcessor extends AbstractDataSourceProcessor {

        private final Connection connection;

        private TestDataSourceProcessor(Connection connection) {
            this.connection = connection;
        }

        @Override
        public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
            return null;
        }

        @Override
        public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
            return null;
        }

        @Override
        public ConnectionParam createConnectionParams(BaseDataSourceParamDTO datasourceParam) {
            return null;
        }

        @Override
        public ConnectionParam createConnectionParams(String connectionJson) {
            return null;
        }

        @Override
        public String getDatasourceDriver() {
            return null;
        }

        @Override
        public String getValidationQuery() {
            return "select 1";
        }

        @Override
        public String getJdbcUrl(ConnectionParam connectionParam) {
            return null;
        }

        @Override
        public Connection getConnection(ConnectionParam connectionParam) {
            return connection;
        }

        @Override
        public DbType getDbType() {
            return DbType.MYSQL;
        }

        @Override
        public DataSourceProcessor create() {
            return null;
        }
    }
}
