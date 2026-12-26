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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.service.SessionService;
import org.apache.dolphinscheduler.api.service.UsersService;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserPermissionDao;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.DataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.DataSourceUtils;
import org.apache.dolphinscheduler.plugin.datasource.mysql.param.MySQLConnectionParam;
import org.apache.dolphinscheduler.spi.enums.DbType;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

public class DataSourceControllerTest extends AbstractControllerTest {

    private static final Logger logger = LoggerFactory.getLogger(DataSourceControllerTest.class);

    private static final String MYSQL_BODY = "{\"type\":\"MYSQL\",\"name\":\"example\",\"host\":\"localhost\","
            + "\"port\":3306,\"database\":\"example\",\"userName\":\"example\",\"password\":\"test\"}";

    @Autowired
    private UsersService usersService;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Autowired
    private ProjectUserPermissionDao userPermissionDao;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    public void initSetUp() {
        setUp();
    }

    @AfterEach
    public void afterEach() throws Exception {
        after();
    }

    @Test
    @Transactional
    void administratorCanManageAndTestDataSources() throws Exception {
        MvcResult created = mockMvc.perform(post("/datasources").header(SESSION_ID, sessionId)
                .contentType(MediaType.APPLICATION_JSON).content(MYSQL_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andReturn();
        int id = JSONUtils.parseObject(created.getResponse().getContentAsString()).get("data").get("id").asInt();
        mockMvc.perform(put("/datasources/{id}", id).header(SESSION_ID, sessionId)
                .contentType(MediaType.APPLICATION_JSON).content(MYSQL_BODY.replaceFirst("example", "updated")))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        mockMvc.perform(get("/datasources/{id}", id).header(SESSION_ID, sessionId))
                .andExpect(jsonPath("$.data.name").value("updated"))
                .andExpect(jsonPath("$.data.password").value(Constants.XXXXXX));

        DataSourceProcessor processor = Mockito.spy(DataSourceUtils.getDatasourceProcessor(DbType.MYSQL));
        Mockito.doReturn(true).when(processor).checkDataSourceConnectivity(Mockito.any());
        try (
                MockedStatic<DataSourceUtils> utils =
                        Mockito.mockStatic(DataSourceUtils.class, Mockito.CALLS_REAL_METHODS)) {
            utils.when(() -> DataSourceUtils.getDatasourceProcessor(DbType.MYSQL)).thenReturn(processor);
            mockMvc.perform(post("/datasources/connect").header(SESSION_ID, sessionId)
                    .contentType(MediaType.APPLICATION_JSON).content(MYSQL_BODY))
                    .andExpect(jsonPath("$.data").value(true));
            mockMvc.perform(get("/datasources/{id}/connect-test", id).header(SESSION_ID, sessionId))
                    .andExpect(jsonPath("$.data").value(true));
            Mockito.verify(processor, Mockito.times(2)).checkDataSourceConnectivity(Mockito.any());
        }

        mockMvc.perform(delete("/datasources/{id}", id).header(SESSION_ID, sessionId))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        mockMvc.perform(get("/datasources/{id}", id).header(SESSION_ID, sessionId))
                .andExpect(jsonPath("$.code").value(Status.RESOURCE_NOT_EXIST.getCode()));
    }

    @Test
    @Transactional
    void ordinaryUserCannotManageDataSources() throws Exception {
        User member = createProjectViewerWithDataSource();
        String session = sessionService.createSessionIfAbsent(member).getId();
        for (MockHttpServletRequestBuilder request : Arrays.asList(
                post("/datasources").contentType(MediaType.APPLICATION_JSON).content(MYSQL_BODY),
                put("/datasources/42").contentType(MediaType.APPLICATION_JSON).content(MYSQL_BODY),
                get("/datasources/42"), delete("/datasources/42"),
                get("/datasources").param("pageNo", "1").param("pageSize", "10"),
                get("/datasources/list").param("type", "MYSQL"),
                get("/datasources/verify-name").param("name", "example"),
                post("/datasources/connect").contentType(MediaType.APPLICATION_JSON).content(MYSQL_BODY),
                get("/datasources/42/connect-test"), get("/datasources/kerberos-startup-state"))) {
            mockMvc.perform(request.header(SESSION_ID, session))
                    .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()));
        }
    }

    @Test
    @Transactional
    void projectSelectorOnlyReturnsGrantedDataSourcesWithoutConnectionParams() throws Exception {
        User member = createProjectViewerWithDataSource();
        String session = sessionService.createSessionIfAbsent(member).getId();

        mockMvc.perform(get("/datasources/list").header(SESSION_ID, session)
                .param("type", "MYSQL").param("projectCode", "101"))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data[0].id").value(42))
                .andExpect(jsonPath("$.data[0].name").value("example"))
                .andExpect(jsonPath("$.data[0].type").value("MYSQL"))
                .andExpect(jsonPath("$.data[0].note").value("project source"))
                .andExpect(jsonPath("$.data[0].connectionParams").doesNotHaveJsonPath());
        mockMvc.perform(get("/datasources/list").header(SESSION_ID, session)
                .param("type", "MYSQL").param("projectCode", "102"))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data").isEmpty());

        resourceAuthorizationDao.revokeAuthorization(101L, ProjectResourceType.DATASOURCE, "42");
        mockMvc.perform(get("/datasources/list").header(SESSION_ID, session)
                .param("type", "MYSQL").param("projectCode", "101"))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data").isEmpty());
    }

    private User createProjectViewerWithDataSource() {
        User member = usersService.createUser(UserType.GENERAL_USER, "datasource_viewer", null);
        jdbc.update("insert into t_ds_project (code, name, create_time) values (101, 'project_a', now()),"
                + " (102, 'project_b', now())");
        jdbc.update("insert into t_ds_project_user_permission (project_code, user_id, permission)"
                + " values (101, ?, 'VIEW'), (102, ?, 'VIEW')", member.getId(), member.getId());
        jdbc.update("insert into t_ds_datasource (id, name, note, type, user_id, connection_params, create_time)"
                + " values (42, 'example', 'project source', ?, ?, 'secret', now())", DbType.MYSQL.getCode(),
                member.getId());
        jdbc.update("insert into t_ds_project_resource_authorization (project_code, resource_type, resource_key)"
                + " values (101, 'DATASOURCE', '42')");
        return member;
    }

    @Test
    @Transactional
    void metadataRequiresViewAndCurrentProjectGrant() throws Exception {
        User member = createProjectViewerWithDataSource();
        String session = sessionService.createSessionIfAbsent(member).getId();
        try (MockedStatic<DataSourceUtils> utils = Mockito.mockStatic(DataSourceUtils.class)) {
            assertMetadataAccess(session, null, Status.USER_NO_OPERATION_PERM);
            assertMetadataAccess(session, "102", Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            assertMetadataAccess(sessionId, "102", Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            utils.verifyNoInteractions();

            Connection connection = Mockito.mock(Connection.class);
            Statement statement = Mockito.mock(Statement.class);
            DatabaseMetaData metadata = Mockito.mock(DatabaseMetaData.class);
            ResultSet rows = Mockito.mock(ResultSet.class);
            Mockito.when(connection.createStatement()).thenReturn(statement);
            Mockito.when(statement.executeQuery(Mockito.anyString())).thenReturn(rows);
            Mockito.when(connection.getMetaData()).thenReturn(metadata);
            Mockito.when(metadata.getConnection()).thenReturn(connection);
            Mockito.when(metadata.getTables(Mockito.eq("db"), Mockito.isNull(), Mockito.eq("%"), Mockito.any()))
                    .thenReturn(rows);
            Mockito.when(metadata.getColumns("db", null, "tbl", "%")).thenReturn(rows);
            MySQLConnectionParam params = new MySQLConnectionParam();
            utils.when(() -> DataSourceUtils.buildConnectionParams(DbType.MYSQL, "secret")).thenReturn(params);
            utils.when(() -> DataSourceUtils.getConnection(DbType.MYSQL, params)).thenReturn(connection);
            assertMetadataAccess(session, "101", Status.SUCCESS);
            assertMetadataAccess(sessionId, "101", Status.SUCCESS);
            assertMetadataAccess(sessionId, null, Status.SUCCESS);

            userPermissionDao.revokePermission(101L, member.getId(), ProjectPermission.VIEW);
            assertMetadataAccess(session, "101", Status.USER_NO_OPERATION_PROJECT_PERM);
            resourceAuthorizationDao.revokeAuthorization(101L, ProjectResourceType.DATASOURCE, "42");
            assertMetadataAccess(sessionId, "101", Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
    }

    private void assertMetadataAccess(String session, String projectCode, Status expected) throws Exception {
        for (String path : Arrays.asList("databases", "tables", "tableColumns")) {
            MockHttpServletRequestBuilder request = get("/datasources/" + path).header(SESSION_ID, session)
                    .param("datasourceId", "42").param("database", "db").param("tableName", "tbl");
            if (projectCode != null) {
                request.param("projectCode", projectCode);
            }
            mockMvc.perform(request).andExpect(jsonPath("$.code").value(expected.getCode()));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "type, MYSQL"
    })
    public void testQueryDataSourceList(String key, String dbType) throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add(key, dbType);
        MvcResult mvcResult = mockMvc.perform(get("/datasources/list")
                .header("sessionId", sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testQueryDataSourceListPaging() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("searchVal", "mysql");
        paramsMap.add("pageNo", "1");
        paramsMap.add("pageSize", "1");
        MvcResult mvcResult = mockMvc.perform(get("/datasources")
                .header("sessionId", sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @ParameterizedTest
    @CsvSource({
            "name, sourceName"
    })
    public void testVerifyDataSourceName(String key, String dbType) throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add(key, dbType);
        MvcResult mvcResult = mockMvc.perform(get("/datasources/verify-name")
                .header("sessionId", sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testAuthedDatasource() throws Exception {
        mockMvc.perform(get("/datasources/authed-datasource").header(SESSION_ID, sessionId).param("userId", "2"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    public void testUnauthDatasource() throws Exception {
        mockMvc.perform(get("/datasources/unauth-datasource").header(SESSION_ID, sessionId).param("userId", "2"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    public void testGetKerberosStartupState() throws Exception {
        MvcResult mvcResult = mockMvc.perform(get("/datasources/kerberos-startup-state")
                .header("sessionId", sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }
}
