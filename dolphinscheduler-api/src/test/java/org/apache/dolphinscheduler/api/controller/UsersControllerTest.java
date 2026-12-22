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

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.UsersService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

public class UsersControllerTest extends AbstractControllerTest {

    private static final Logger logger = LoggerFactory.getLogger(UsersControllerTest.class);

    @SpyBean
    private UsersService usersService;

    @Autowired
    private TenantDao tenantDao;

    @Test
    public void testCreateUser() throws Exception {
        User created = new User();
        created.setUserName("user_test");
        doReturn(created).when(usersService)
                .createUser(user, "user_test", "123456qwe?", "12343534@qq.com", 109, "15800000000", 1);

        mockMvc.perform(createUserRequest("user_test").param("state", "1"))
                .andExpect(status().isCreated())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.userName").value("user_test"));
        verify(usersService).verifyUserName("user_test");
    }

    @Test
    public void testCreateUserWithExistingUserName() throws Exception {
        doThrow(new ServiceException(Status.USER_NAME_EXIST)).when(usersService).verifyUserName("user_test");

        mockMvc.perform(createUserRequest("user_test").param("state", "1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.USER_NAME_EXIST.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
        verify(usersService, never())
                .createUser(user, "user_test", "123456qwe?", "12343534@qq.com", 109, "15800000000", 1);
    }

    @Test
    public void testCreateUserWithoutState() throws Exception {
        mockMvc.perform(createUserRequest("user_test"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.CREATE_USER_ERROR.getCode()));
    }

    @Test
    public void testCreateUserWithEmptyUserName() throws Exception {
        mockMvc.perform(createUserRequest("").param("state", "1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.USER_NAME_NULL.getCode()));
        verify(usersService, never())
                .createUser(user, "", "123456qwe?", "12343534@qq.com", 109, "15800000000", 1);
    }

    private MockHttpServletRequestBuilder createUserRequest(String userName) {
        return post("/users/create")
                .header(SESSION_ID, sessionId)
                .param("userName", userName)
                .param("userPassword", "123456qwe?")
                .param("tenantId", "109")
                .param("email", "12343534@qq.com")
                .param("phone", "15800000000");
    }

    @Test
    public void testQueryUserList() throws Exception {
        User listed = new User();
        listed.setUserName("user_test");
        PageInfo<User> page = new PageInfo<>(2, 10);
        page.setTotal(11);
        page.setTotalList(Collections.singletonList(listed));
        doReturn(page).when(usersService).queryUserList(user, "user%", 2, 10);

        mockMvc.perform(get("/users/list-paging")
                .header(SESSION_ID, sessionId)
                .param("pageNo", "2")
                .param("pageSize", "10")
                .param("searchVal", "user%"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.total").value(11))
                .andExpect(jsonPath("$.data.currentPage").value(2))
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.totalList[0].userName").value("user_test"));
    }

    @Test
    public void testQueryUserListWithInvalidPageNumber() throws Exception {
        mockMvc.perform(get("/users/list-paging")
                .header(SESSION_ID, sessionId)
                .param("pageNo", "0")
                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
        verify(usersService, never()).queryUserList(user, null, 0, 10);
    }

    @Test
    public void testQueryUserListWithoutPermission() throws Exception {
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM)).when(usersService)
                .queryUserList(user, null, 1, 10);

        mockMvc.perform(get("/users/list-paging")
                .header(SESSION_ID, sessionId)
                .param("pageNo", "1")
                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    @Transactional
    public void createAndEditWithoutTenant() throws Exception {
        mockMvc.perform(post("/users/create").header(SESSION_ID, sessionId)
                .param("userName", "no_tenant_user")
                .param("state", "1")
                .param("userPassword", "123456qwe?")
                .param("email", "no_tenant_user@example.com"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        User created = usersService.queryUser("no_tenant_user");
        Assertions.assertEquals(-1, created.getTenantId());
        MultiValueMap<String, String> params = userUpdateParams(created, -1);
        params.remove("tenantId");
        params.set("email", "updated@example.com");
        mockMvc.perform(post("/users/update").header(SESSION_ID, sessionId).params(params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        Assertions.assertEquals("updated@example.com", usersService.queryUser(created.getId()).getEmail());
    }

    @Test
    @Transactional
    public void testCreateUserWithoutQueue() throws Exception {
        Tenant tenant = new Tenant("analytics", "Analytics");
        Assertions.assertEquals(1, tenantDao.insert(tenant));

        mockMvc.perform(post("/users/create")
                .header(SESSION_ID, sessionId)
                .param("userName", "analyst")
                .param("userPassword", "123456qwe?")
                .param("tenantId", tenant.getId().toString())
                .param("email", "analyst@example.com")
                .param("state", "1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.tenantId").value(-1))
                .andExpect(jsonPath("$.data.queue").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.queueName").doesNotHaveJsonPath());
    }

    @Test
    public void testUpdateUser() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("id", "32");
        paramsMap.add("userName", "user_test");
        paramsMap.add("userPassword", "123456qwe?");
        paramsMap.add("tenantId", "9");
        paramsMap.add("email", "12343534@qq.com");
        paramsMap.add("phone", "15800000000");

        MvcResult mvcResult = mockMvc.perform(post("/users/update")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.UPDATE_USER_ERROR.getCode(), result.getCode().intValue());
    }

    @Test
    @Transactional
    public void testUpdateIgnoresLegacyTenantWithUnchangedEmailUsername() throws Exception {
        String username = "user@example.com";
        User target = usersService.createUser(UserType.GENERAL_USER, username, username);
        Tenant tenant = new Tenant("email-user-tenant", "Tenant for the user edit test");
        Assertions.assertEquals(1, tenantDao.insert(tenant));

        mockMvc.perform(post("/users/update")
                .header(SESSION_ID, sessionId)
                .params(userUpdateParams(target, tenant.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        User updated = usersService.queryUser(target.getId());
        Assertions.assertEquals(username, updated.getUserName());
        Assertions.assertEquals(target.getTenantId(), updated.getTenantId());
    }

    @Test
    @Transactional
    public void testUpdateUserRejectsChangedEmailUsername() throws Exception {
        String username = "user@example.com";
        User target = usersService.createUser(UserType.GENERAL_USER, username, username);
        MultiValueMap<String, String> params = userUpdateParams(target, target.getTenantId());
        params.set("userName", "changed@example.com");

        mockMvc.perform(post("/users/update").header(SESSION_ID, sessionId).params(params))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        Assertions.assertEquals(username, usersService.queryUser(target.getId()).getUserName());
    }

    private MultiValueMap<String, String> userUpdateParams(User target, int tenantId) {
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("id", target.getId().toString());
        params.add("userName", target.getUserName());
        params.add("userPassword", "");
        params.add("tenantId", String.valueOf(tenantId));
        params.add("email", target.getEmail());
        params.add("state", String.valueOf(target.getState()));
        return params;
    }

    @Test
    public void testGrantProject() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("userId", "32");
        paramsMap.add("projectIds", "3");

        MvcResult mvcResult = mockMvc.perform(post("/users/grant-project")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.USER_NOT_EXIST.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testGrantProjectByCode() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("userId", "32");
        paramsMap.add("projectCode", "3682329499136");

        MvcResult mvcResult = this.mockMvc
                .perform(post("/users/grant-project-by-code")
                        .header(SESSION_ID, this.sessionId)
                        .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.USER_NOT_EXIST.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testRevokeProject() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("userId", "32");
        paramsMap.add("projectCode", "3682329499136");

        MvcResult mvcResult = this.mockMvc.perform(post("/users/revoke-project")
                .header(SESSION_ID, this.sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.PROJECT_NOT_EXIST.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testGrantDataSource() throws Exception {
        mockMvc.perform(post("/users/grant-datasource").header(SESSION_ID, sessionId).param("userId", "2"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void testGetUserInfo() throws Exception {
        MvcResult mvcResult = mockMvc.perform(get("/users/get-user-info")
                .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testListAll() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("userName", "test");

        MvcResult mvcResult = mockMvc.perform(get("/users/list-all")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data[0]", aMapWithSize(2)))
                .andExpect(jsonPath("$.data[0].id").isNumber())
                .andExpect(jsonPath("$.data[0].userName").isString())
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testVerifyUserName() throws Exception {
        mockMvc.perform(get("/users/verify-user-name")
                .header(SESSION_ID, sessionId)
                .param("userName", "available"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
        verify(usersService).verifyUserName("available");
    }

    @Test
    public void testVerifyEmptyUserName() throws Exception {
        mockMvc.perform(get("/users/verify-user-name")
                .header(SESSION_ID, sessionId)
                .param("userName", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NAME_NULL.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    public void testVerifyExistingUserName() throws Exception {
        doThrow(new ServiceException(Status.USER_NAME_EXIST)).when(usersService).verifyUserName("user_test");

        mockMvc.perform(get("/users/verify-user-name")
                .header(SESSION_ID, sessionId)
                .param("userName", "user_test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NAME_EXIST.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    public void testDelUserById() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("id", "32");

        MvcResult mvcResult = mockMvc.perform(post("/users/delete")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.USER_NOT_EXIST.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testQueryList() throws Exception {

        MvcResult mvcResult = mockMvc.perform(get("/users/list")
                .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testRegisterUser() throws Exception {
        User registered = new User();
        registered.setUserName("user_test");
        doReturn(registered).when(usersService)
                .registerUser("user_test", "123456qwe?", "123456qwe?", "12343534@qq.com");

        mockMvc.perform(registerUserRequest("user_test"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.userName").value("user_test"));
        verify(usersService).verifyUserName("user_test");
    }

    @Test
    @Transactional
    public void testRegisterUserPreservesPassword() throws Exception {
        String userName = "user_literal";
        String password = "pass%word|123";
        mockMvc.perform(registerUserRequest(userName, password))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        Assertions.assertNotNull(usersService.queryUser(userName, password));
    }

    @Test
    public void testRegisterUserWithExistingUserName() throws Exception {
        doThrow(new ServiceException(Status.USER_NAME_EXIST)).when(usersService).verifyUserName("user_test");

        mockMvc.perform(registerUserRequest("user_test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NAME_EXIST.getCode()))
                .andExpect(jsonPath("$.data", nullValue()));
        verify(usersService, never()).registerUser("user_test", "123456qwe?", "123456qwe?", "12343534@qq.com");
    }

    @Test
    public void testRegisterUserWithEmptyUserName() throws Exception {
        mockMvc.perform(registerUserRequest(""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NAME_NULL.getCode()));
        verify(usersService, never()).registerUser("", "123456qwe?", "123456qwe?", "12343534@qq.com");
    }

    private MockHttpServletRequestBuilder registerUserRequest(String userName) {
        return registerUserRequest(userName, "123456qwe?");
    }

    private MockHttpServletRequestBuilder registerUserRequest(String userName, String password) {
        return post("/users/register")
                .header(SESSION_ID, sessionId)
                .param("userName", userName)
                .param("userPassword", password)
                .param("repeatPassword", password)
                .param("email", "12343534@qq.com");
    }

    @Test
    @Disabled
    public void testActivateUser() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("userName", "user_test");

        MvcResult mvcResult = mockMvc.perform(post("/users/activate")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
    }

    @Test
    public void testBatchActivateUser() throws Exception {
        List<String> userNames = new ArrayList<>();
        userNames.add("user_sky_cxl");
        userNames.add("19990323");
        userNames.add("test_sky_post_11");
        String jsonUserNames = JSONUtils.toJsonString(userNames);
        MvcResult mvcResult = mockMvc.perform(post("/users/batch/activate")
                .header(SESSION_ID, sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonUserNames))
                .andExpect(status().isOk())
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
    }
}
