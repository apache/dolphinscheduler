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

package org.apache.dolphinscheduler.plugin.datasource.oceanbase.param;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.constants.DataSourceConstants;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.PasswordUtils;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OceanBaseDataSourceProcessorTest {

    private final OceanBaseDataSourceProcessor processor = new OceanBaseDataSourceProcessor();

    @Test
    void createDatasourceParamDTO_preservesCompatibleMode() {
        OceanBaseDataSourceParamDTO dto = createParamDTO("mysql");
        try (MockedStatic<PasswordUtils> mockedPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            mockedPasswordUtils.when(() -> PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("encoded");
            OceanBaseConnectionParam connectionParam = (OceanBaseConnectionParam) processor.createConnectionParams(dto);
            Assertions.assertEquals("mysql", connectionParam.getCompatibleMode());

            String connectionJson = JSONUtils.toJsonString(connectionParam);
            OceanBaseDataSourceParamDTO loaded =
                    (OceanBaseDataSourceParamDTO) processor.createDatasourceParamDTO(connectionJson);
            Assertions.assertEquals("mysql", loaded.getCompatibleMode());
            Assertions.assertEquals("default", loaded.getDatabase());
            Assertions.assertEquals("root", loaded.getUserName());
            Assertions.assertEquals("localhost", loaded.getHost());
            Assertions.assertEquals(Integer.valueOf(2881), loaded.getPort());
        }
    }

    @Test
    void createConnectionParams_fromLoadedDTO_succeeds() {
        try (MockedStatic<PasswordUtils> mockedPasswordUtils = Mockito.mockStatic(PasswordUtils.class)) {
            mockedPasswordUtils.when(() -> PasswordUtils.encodePassword(Mockito.anyString())).thenReturn("encoded");
            OceanBaseConnectionParam original =
                    (OceanBaseConnectionParam) processor.createConnectionParams(createParamDTO("oracle"));
            String connectionJson = JSONUtils.toJsonString(original);

            OceanBaseDataSourceParamDTO loaded =
                    (OceanBaseDataSourceParamDTO) processor.createDatasourceParamDTO(connectionJson);
            OceanBaseConnectionParam reloaded =
                    (OceanBaseConnectionParam) processor.createConnectionParams(loaded);
            Assertions.assertEquals("oracle", reloaded.getCompatibleMode());
            Assertions.assertEquals(DataSourceConstants.ORACLE_VALIDATION_QUERY, reloaded.getValidationQuery());
        }
    }

    private OceanBaseDataSourceParamDTO createParamDTO(String compatibleMode) {
        OceanBaseDataSourceParamDTO dto = new OceanBaseDataSourceParamDTO();
        dto.setUserName("root");
        dto.setPassword("123456");
        dto.setDatabase("default");
        dto.setHost("localhost");
        dto.setPort(2881);
        dto.setCompatibleMode(compatibleMode);
        return dto;
    }
}
