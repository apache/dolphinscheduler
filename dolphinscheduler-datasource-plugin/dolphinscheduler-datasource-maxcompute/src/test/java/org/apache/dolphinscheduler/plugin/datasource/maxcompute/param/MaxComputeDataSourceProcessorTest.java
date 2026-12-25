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

package org.apache.dolphinscheduler.plugin.datasource.maxcompute.param;

import org.apache.dolphinscheduler.plugin.datasource.api.constants.DataSourceConstants;
import org.apache.dolphinscheduler.plugin.datasource.api.plugin.DataSourcePluginManager;
import org.apache.dolphinscheduler.spi.enums.DbType;

import java.sql.Driver;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MaxComputeDataSourceProcessorTest {

    private final MaxComputeDataSourceProcessor processor = new MaxComputeDataSourceProcessor();

    @Test
    void testCreateConnectionParams() {
        Map<String, String> other = new LinkedHashMap<>();
        other.put("interactiveMode", "MaxQA");
        other.put("quotaName", "test_quota");

        MaxComputeDataSourceParamDTO paramDTO = new MaxComputeDataSourceParamDTO();
        paramDTO.setHost("service.cn-hangzhou.maxcompute.aliyun.com");
        paramDTO.setPort(443);
        paramDTO.setDatabase("test_project");
        paramDTO.setUserName("test_access_id");
        paramDTO.setPassword("test_access_key");
        paramDTO.setOther(other);

        MaxComputeConnectionParam connectionParam =
                (MaxComputeConnectionParam) processor.createConnectionParams(paramDTO);
        Assertions.assertEquals("service.cn-hangzhou.maxcompute.aliyun.com", connectionParam.getAddress());
        Assertions.assertEquals("test_project", connectionParam.getDatabase());
        Assertions.assertEquals("test_access_id", connectionParam.getUser());
        Assertions.assertEquals(
                "jdbc:odps:https://service.cn-hangzhou.maxcompute.aliyun.com/api?project=test_project",
                connectionParam.getJdbcUrl());
        Assertions.assertEquals(DataSourceConstants.COM_ODPS_JDBC_DRIVER, connectionParam.getDriverClassName());
        Assertions.assertEquals(DataSourceConstants.ODPS_VALIDATION_QUERY, connectionParam.getValidationQuery());
        Assertions.assertEquals(other, connectionParam.getOther());
        Assertions.assertEquals(
                "jdbc:odps:https://service.cn-hangzhou.maxcompute.aliyun.com/api?project=test_project"
                        + "&interactiveMode=MaxQA&quotaName=test_quota",
                processor.getJdbcUrl(connectionParam));
    }

    @Test
    void testCreateConnectionParamsWithFullEndpointAndCustomPort() {
        MaxComputeDataSourceParamDTO fullEndpointDTO = new MaxComputeDataSourceParamDTO();
        fullEndpointDTO.setHost("https://service.cn-shanghai.maxcompute.aliyun.com/api");
        fullEndpointDTO.setPort(443);
        fullEndpointDTO.setDatabase("proj");
        Assertions.assertEquals(
                "jdbc:odps:https://service.cn-shanghai.maxcompute.aliyun.com/api?project=proj",
                ((MaxComputeConnectionParam) processor.createConnectionParams(fullEndpointDTO)).getJdbcUrl());

        MaxComputeDataSourceParamDTO customPortDTO = new MaxComputeDataSourceParamDTO();
        customPortDTO.setHost("service.example.com");
        customPortDTO.setPort(8443);
        customPortDTO.setDatabase("proj");
        Assertions.assertEquals(
                "jdbc:odps:https://service.example.com:8443/api?project=proj",
                ((MaxComputeConnectionParam) processor.createConnectionParams(customPortDTO)).getJdbcUrl());
    }

    @Test
    void testCreateDatasourceParamDTO() {
        String connectionJson = "{\"user\":\"test_access_id\",\"password\":\"test_access_key\","
                + "\"address\":\"service.cn-hangzhou.maxcompute.aliyun.com\",\"database\":\"test_project\","
                + "\"jdbcUrl\":\"jdbc:odps:https://service.cn-hangzhou.maxcompute.aliyun.com/api?project=test_project\","
                + "\"driverClassName\":\"com.aliyun.odps.jdbc.OdpsDriver\"}";
        MaxComputeDataSourceParamDTO paramDTO =
                (MaxComputeDataSourceParamDTO) processor.createDatasourceParamDTO(connectionJson);
        Assertions.assertEquals("service.cn-hangzhou.maxcompute.aliyun.com", paramDTO.getHost());
        Assertions.assertEquals(443, paramDTO.getPort());
        Assertions.assertEquals("test_project", paramDTO.getDatabase());
        Assertions.assertEquals("test_access_id", paramDTO.getUserName());
    }

    @Test
    void testCheckDatasourceParam() {
        MaxComputeDataSourceParamDTO paramDTO = new MaxComputeDataSourceParamDTO();
        paramDTO.setHost("service.cn-hangzhou.maxcompute.aliyun.com");
        paramDTO.setDatabase("test_project");
        Assertions.assertDoesNotThrow(() -> processor.checkDatasourceParam(paramDTO));

        MaxComputeDataSourceParamDTO fullEndpointDTO = new MaxComputeDataSourceParamDTO();
        fullEndpointDTO.setHost("https://service.cn-hangzhou.maxcompute.aliyun.com/api");
        fullEndpointDTO.setDatabase("test_project");
        Assertions.assertDoesNotThrow(() -> processor.checkDatasourceParam(fullEndpointDTO));

        MaxComputeDataSourceParamDTO invalidDTO = new MaxComputeDataSourceParamDTO();
        invalidDTO.setHost("");
        invalidDTO.setDatabase("test_project");
        Assertions.assertThrows(IllegalArgumentException.class, () -> processor.checkDatasourceParam(invalidDTO));
    }

    @Test
    void testDriverClassAvailable() throws Exception {
        Class<?> driverClass = Class.forName(DataSourceConstants.COM_ODPS_JDBC_DRIVER);
        Driver driver = (Driver) driverClass.getDeclaredConstructor().newInstance();
        Assertions.assertTrue(driver.acceptsURL("jdbc:odps:https://service.cn-hangzhou.maxcompute.aliyun.com/api?project=p"));
        Assertions.assertEquals(DataSourceConstants.COM_ODPS_JDBC_DRIVER, processor.getDatasourceDriver());
        Assertions.assertEquals(DbType.MAXCOMPUTE, processor.getDbType());
    }

    @Test
    void testPluginDiscovery() {
        Assertions.assertTrue(
                DataSourcePluginManager.getDataSourceProcessor(DbType.MAXCOMPUTE) instanceof MaxComputeDataSourceProcessor);
        Assertions.assertNotNull(DataSourcePluginManager.getDataSourceChannel(DbType.MAXCOMPUTE));
    }

    @Test
    void testSplitAndRemoveComment() {
        String sql = "-- line comment\n"
                + "set odps.sql.type.system.odps2=true;\n"
                + "/* block comment */\n"
                + "insert overwrite table t1 select 'a;b' as name, \"c;d\" as value from dual;\n"
                + "select * from t1 where name = 'it''s';\n";
        List<String> statements = processor.splitAndRemoveComment(sql);
        Assertions.assertEquals(3, statements.size());
        Assertions.assertEquals("set odps.sql.type.system.odps2=true", statements.get(0));
        Assertions.assertEquals(
                "insert overwrite table t1 select 'a;b' as name, \"c;d\" as value from dual",
                statements.get(1));
        Assertions.assertEquals("select * from t1 where name = 'it''s'", statements.get(2));
    }
}
