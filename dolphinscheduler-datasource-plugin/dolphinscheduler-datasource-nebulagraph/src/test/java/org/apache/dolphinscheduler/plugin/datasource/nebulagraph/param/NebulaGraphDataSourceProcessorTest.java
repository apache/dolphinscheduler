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

package org.apache.dolphinscheduler.plugin.datasource.nebulagraph.param;

import org.apache.dolphinscheduler.plugin.datasource.api.constants.DataSourceConstants;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.PasswordUtils;
import org.apache.dolphinscheduler.spi.enums.DbType;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import com.google.common.collect.ImmutableMap;

@ExtendWith(MockitoExtension.class)
public class NebulaGraphDataSourceProcessorTest {

    private final NebulaGraphDataSourceProcessor nebulaGraphDataSourceProcessor =
            new NebulaGraphDataSourceProcessor();

    @Test
    public void testCreateConnectionParams() {
        Map<String, String> props = new HashMap<>();
        props.put("timeout", "5000");
        NebulaGraphDataSourceParamDTO paramDTO = new NebulaGraphDataSourceParamDTO();
        paramDTO.setHost("localhost");
        paramDTO.setPort(9669);
        paramDTO.setDatabase("basketballplayer");
        paramDTO.setUserName("root");
        paramDTO.setPassword("123456");
        paramDTO.setOther(props);
        try (MockedStatic<PasswordUtils> mockedStaticPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            mockedStaticPasswordUtils.when(() -> PasswordUtils.encodePassword(Mockito.anyString()))
                    .thenReturn("encoded");
            NebulaGraphConnectionParam connectionParams =
                    (NebulaGraphConnectionParam) nebulaGraphDataSourceProcessor.createConnectionParams(paramDTO);
            Assertions.assertEquals("jdbc:nebula://localhost:9669", connectionParams.getAddress());
            Assertions.assertEquals("jdbc:nebula://localhost:9669/basketballplayer",
                    connectionParams.getJdbcUrl());
            Assertions.assertEquals("encoded", connectionParams.getPassword());
            Assertions.assertEquals(DataSourceConstants.COM_NEBULA_GRAPH_JDBC_DRIVER,
                    connectionParams.getDriverClassName());
            Assertions.assertEquals(DataSourceConstants.NEBULA_GRAPH_VALIDATION_QUERY,
                    connectionParams.getValidationQuery());
        }
    }

    @Test
    public void testCreateConnectionParamsFromJson() {
        String connectionJson = "{\"user\":\"root\",\"password\":\"encoded\","
                + "\"address\":\"jdbc:nebula://localhost:9669\",\"database\":\"basketballplayer\","
                + "\"jdbcUrl\":\"jdbc:nebula://localhost:9669/basketballplayer\"}";
        NebulaGraphConnectionParam connectionParams =
                (NebulaGraphConnectionParam) nebulaGraphDataSourceProcessor.createConnectionParams(connectionJson);
        Assertions.assertNotNull(connectionParams);
        Assertions.assertEquals("root", connectionParams.getUser());
        Assertions.assertEquals("jdbc:nebula://localhost:9669/basketballplayer", connectionParams.getJdbcUrl());
    }

    @Test
    public void testCreateDatasourceParamDTO() {
        String connectionJson = "{\"user\":\"root\",\"password\":\"encoded\","
                + "\"address\":\"jdbc:nebula://localhost:9669\",\"database\":\"basketballplayer\","
                + "\"jdbcUrl\":\"jdbc:nebula://localhost:9669/basketballplayer\"}";
        BaseDataSourceParamDTO paramDTO = nebulaGraphDataSourceProcessor.createDatasourceParamDTO(connectionJson);
        NebulaGraphDataSourceParamDTO nebulaGraphParamDTO = (NebulaGraphDataSourceParamDTO) paramDTO;
        Assertions.assertEquals("localhost", nebulaGraphParamDTO.getHost());
        Assertions.assertEquals(9669, nebulaGraphParamDTO.getPort());
        Assertions.assertEquals("basketballplayer", nebulaGraphParamDTO.getDatabase());
        Assertions.assertEquals("root", nebulaGraphParamDTO.getUserName());
        Assertions.assertEquals(DbType.NEBULAGRAPH, nebulaGraphParamDTO.getType());
    }

    @Test
    public void testGetJdbcUrlWithOtherParams() {
        NebulaGraphConnectionParam connectionParam = new NebulaGraphConnectionParam();
        connectionParam.setJdbcUrl("jdbc:nebula://localhost:9669/basketballplayer");
        ImmutableMap<String, String> other = new ImmutableMap.Builder<String, String>()
                .put("timeout", "5000")
                .put("retry", "3")
                .build();
        connectionParam.setOther(other);
        Assertions.assertEquals(
                "jdbc:nebula://localhost:9669/basketballplayer?timeout=5000&retry=3",
                nebulaGraphDataSourceProcessor.getJdbcUrl(connectionParam));
    }

    @Test
    public void testCheckDatasourceParam() {
        NebulaGraphDataSourceParamDTO validParam = new NebulaGraphDataSourceParamDTO();
        validParam.setHost("127.0.0.1");
        validParam.setPort(9669);
        validParam.setDatabase("basketballplayer");
        validParam.setOther(ImmutableMap.of("timeout", "5000"));
        Assertions.assertDoesNotThrow(() -> nebulaGraphDataSourceProcessor.checkDatasourceParam(validParam));

        NebulaGraphDataSourceParamDTO illegalGraphSpace = new NebulaGraphDataSourceParamDTO();
        illegalGraphSpace.setHost("127.0.0.1");
        illegalGraphSpace.setPort(9669);
        illegalGraphSpace.setDatabase("basketball player");
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> nebulaGraphDataSourceProcessor.checkDatasourceParam(illegalGraphSpace));
    }

    @Test
    public void testGetDbType() {
        Assertions.assertEquals(DbType.NEBULAGRAPH, nebulaGraphDataSourceProcessor.getDbType());
    }

    @Test
    public void testGetValidationQuery() {
        Assertions.assertEquals(DataSourceConstants.NEBULA_GRAPH_VALIDATION_QUERY,
                nebulaGraphDataSourceProcessor.getValidationQuery());
    }

    @Test
    public void testCreateReturnsNewProcessor() {
        Assertions.assertNotNull(nebulaGraphDataSourceProcessor.create());
        Assertions.assertInstanceOf(NebulaGraphDataSourceProcessor.class,
                nebulaGraphDataSourceProcessor.create());
    }
}
