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

package org.apache.dolphinscheduler.api.controller;

import static java.util.Collections.singletonList;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.DataSourceService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.dao.entity.DataSource;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.CommonUtils;
import org.apache.dolphinscheduler.plugin.datasource.hive.param.HiveDataSourceParamDTO;
import org.apache.dolphinscheduler.spi.enums.DbType;
import org.apache.dolphinscheduler.spi.params.base.ParamsOptions;

import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class DataSourceControllerReadTest {

    @Mock
    private DataSourceService service;

    @InjectMocks
    private DataSourceController controller;

    private final User user = new User();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON).requestAttr(Constants.SESSION_USER, user))
                .build();
    }

    @Test
    void queryDataSourcePreservesPluginFields() throws Exception {
        HiveDataSourceParamDTO source = new HiveDataSourceParamDTO();
        source.setId(7);
        source.setName("warehouse");
        source.setPassword(Constants.XXXXXX);
        source.setPrincipal("hive@example");
        when(service.queryDataSource(7, user)).thenReturn(source);

        success(get("/datasources/7"))
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.name").value("warehouse"))
                .andExpect(jsonPath("$.data.type").value("HIVE"))
                .andExpect(jsonPath("$.data.password").value(Constants.XXXXXX))
                .andExpect(jsonPath("$.data.principal").value("hive@example"));
    }

    @ParameterizedTest
    @EnumSource(value = Status.class, names = {"RESOURCE_NOT_EXIST", "USER_NO_OPERATION_PERM"})
    void queryDataSourcePreservesServiceError(Status error) throws Exception {
        when(service.queryDataSource(7, user)).thenThrow(new ServiceException(error));

        mvc.perform(get("/datasources/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(error.getCode()))
                .andExpect(jsonPath("$.msg").value(error.getMsg()));
    }

    @Test
    void listForwardsTypeAndOptionalProject() throws Exception {
        DataSource source = new DataSource();
        source.setName("orders");
        when(service.queryDataSourceList(user, DbType.MYSQL.getCode(), 42L)).thenReturn(singletonList(source));
        when(service.queryDataSourceList(user, DbType.MYSQL.getCode(), null)).thenReturn(Collections.emptyList());

        success(get("/datasources/list").param("type", "MYSQL").param("projectCode", "42"))
                .andExpect(jsonPath("$.data[0].name").value("orders"));
        success(get("/datasources/list").param("type", "MYSQL"))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void pagingEscapesSearchAndPreservesPageInfo() throws Exception {
        DataSource source = new DataSource();
        source.setName("100% complete");
        PageInfo<DataSource> page = new PageInfo<>(2, 5);
        page.setTotal(6);
        page.setTotalList(singletonList(source));
        when(service.queryDataSourceListPaging(user, "100////%", 2, 5)).thenReturn(page);

        success(get("/datasources").param("searchVal", "100%").param("pageNo", "2").param("pageSize", "5"))
                .andExpect(jsonPath("$.data.totalList[0].name").value("100% complete"))
                .andExpect(jsonPath("$.data.total").value(6))
                .andExpect(jsonPath("$.data.pageSize").value(5))
                .andExpect(jsonPath("$.data.currentPage").value(2))
                .andExpect(jsonPath("$.data.totalPage").value(2));
    }

    @ParameterizedTest
    @CsvSource({"0,10", "-1,10", "1,0", "1,-1"})
    void invalidPagingStopsBeforeService(String pageNo, String pageSize) throws Exception {
        mvc.perform(get("/datasources").param("pageNo", pageNo).param("pageSize", pageSize))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void kerberosStateIsBoolean(boolean enabled) throws Exception {
        try (MockedStatic<CommonUtils> utils = mockStatic(CommonUtils.class)) {
            utils.when(CommonUtils::getKerberosStartupState).thenReturn(enabled);
            success(get("/datasources/kerberos-startup-state"))
                    .andExpect(jsonPath("$.data").isBoolean())
                    .andExpect(jsonPath("$.data").value(enabled));
        }
    }

    @Test
    void metadataQueriesReturnOptionsAndForwardProject() throws Exception {
        when(service.getDatabases(user, 7, 42L)).thenReturn(singletonList(new ParamsOptions("Sales", "sales", false)));
        when(service.getTables(user, 7, "sales", 42L))
                .thenReturn(singletonList(new ParamsOptions("Orders", "orders", false)));
        when(service.getTableColumns(user, 7, "sales", "orders", 42L))
                .thenReturn(singletonList(new ParamsOptions("ID", "id", false)));

        success(metadata("databases")).andExpect(jsonPath("$.data[0].value").value("sales"));
        success(metadata("tables").param("database", "sales"))
                .andExpect(jsonPath("$.data[0].label").value("Orders"))
                .andExpect(jsonPath("$.data[0].value").value("orders"))
                .andExpect(jsonPath("$.data[0].disabled").value(false));
        success(metadata("tableColumns").param("database", "sales").param("tableName", "orders"))
                .andExpect(jsonPath("$.data[0].value").value("id"));
    }

    @Test
    void databasesWithoutProjectCanReturnEmptyList() throws Exception {
        when(service.getDatabases(user, 7, null)).thenReturn(Collections.emptyList());
        success(get("/datasources/databases").param("datasourceId", "7"))
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = Status.class, names = {"RESOURCE_NOT_EXIST_OR_NO_PERMISSION", "GET_DATASOURCE_TABLES_ERROR"})
    void databasesPreserveServiceErrorOverApiException(Status error) throws Exception {
        when(service.getDatabases(user, 7, 42L)).thenThrow(new ServiceException(error));
        mvc.perform(metadata("databases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(error.getCode()));
    }

    @Test
    void tableColumnsPreserveConnectionFailure() throws Exception {
        when(service.getTableColumns(user, 7, "sales", "orders", 42L))
                .thenThrow(new ServiceException(Status.DATASOURCE_CONNECT_FAILED));
        mvc.perform(metadata("tableColumns").param("database", "sales").param("tableName", "orders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.DATASOURCE_CONNECT_FAILED.getCode()));
    }

    @Test
    void unexpectedDatabaseFailureUsesApiException() throws Exception {
        when(service.getDatabases(user, 7, 42L)).thenThrow(new IllegalStateException("offline"));
        mvc.perform(metadata("databases"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.GET_DATASOURCE_DATABASES_ERROR.getCode()));
    }

    private MockHttpServletRequestBuilder metadata(String endpoint) {
        return get("/datasources/" + endpoint).param("datasourceId", "7").param("projectCode", "42");
    }

    private ResultActions success(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
    }
}
