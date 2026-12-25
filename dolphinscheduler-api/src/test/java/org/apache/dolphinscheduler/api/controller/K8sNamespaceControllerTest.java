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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;

import java.util.Date;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

public class K8sNamespaceControllerTest extends AbstractControllerTest {

    private static final String NAMESPACE_CREATE_STRING = "namespace1";
    private static final Logger logger = LoggerFactory.getLogger(K8sNamespaceControllerTest.class);

    @Autowired
    private K8sNamespaceController controller;

    @Autowired
    private ProjectDao projectDao;

    @Test
    void queryNamespaceListPaging() throws Exception {
        mockMvc.perform(get("/k8s-namespace")
                .header(SESSION_ID, sessionId)
                .param("searchVal", "spark")
                .param("pageNo", "1")
                .param("pageSize", "20"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.currentPage").value(1))
                .andExpect(jsonPath("$.data.pageSize").value(20))
                .andExpect(jsonPath("$.data.totalPage").value(1))
                .andExpect(jsonPath("$.data.totalList[0].namespace").value("spark_test"));
    }

    @Test
    void rejectsZeroPageSize() throws Exception {
        mockMvc.perform(get("/k8s-namespace")
                .header(SESSION_ID, sessionId)
                .param("pageNo", "1")
                .param("pageSize", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
    }

    @Test
    void ordinaryUsersCannotListOrVerifyNamespaces() throws Exception {
        User ordinaryUser = new User();
        ordinaryUser.setUserType(UserType.GENERAL_USER);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler()).build();

        mvc.perform(get("/k8s-namespace")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, ordinaryUser)
                .param("pageNo", "1")
                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()));
        mvc.perform(post("/k8s-namespace/verify")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, ordinaryUser)
                .param("namespace", "spark_test")
                .param("clusterCode", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()));
        mvc.perform(post("/k8s-namespace")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, ordinaryUser)
                .param("namespace", "denied")
                .param("clusterCode", "0"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()));
        mvc.perform(post("/k8s-namespace/delete")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, ordinaryUser)
                .param("id", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()));
    }

    @Test
    void availableListRequiresProjectView() throws Exception {
        long projectCode = 18953001L;
        Project project = new Project();
        project.setCode(projectCode);
        project.setName("k8s-namespace-auth");
        project.setUserId(1);
        project.setCreateTime(new Date());
        project.setUpdateTime(new Date());
        projectDao.insert(project);

        mockMvc.perform(get("/k8s-namespace/available-list")
                .header(SESSION_ID, sessionId)
                .param("projectCode", String.valueOf(projectCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        User ordinaryUser = new User();
        ordinaryUser.setId(2);
        ordinaryUser.setUserName("ordinary");
        ordinaryUser.setUserType(UserType.GENERAL_USER);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler()).build();
        mvc.perform(get("/k8s-namespace/available-list")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, ordinaryUser)
                .param("projectCode", String.valueOf(projectCode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()));

        projectDao.deleteById(project.getId());
    }

    @Test
    public void createNamespace() throws Exception {

        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("namespace", NAMESPACE_CREATE_STRING);
        paramsMap.add("clusterCode", "0");

        MvcResult mvcResult = mockMvc.perform(post("/k8s-namespace")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isCreated()) // it can
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());// because we not have a k8s
                                                                                       // cluster in test env
        logger.info("create queue return result:{}", mvcResult.getResponse().getContentAsString());
    }

    @Test
    void verifyAvailableNamespaceReturnsSuccessWithoutData() throws Exception {
        mockMvc.perform(post("/k8s-namespace/verify")
                .header(SESSION_ID, sessionId)
                .param("namespace", "available-namespace")
                .param("clusterCode", "100"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void verifyExistingNamespacePreservesBusinessError() throws Exception {
        mockMvc.perform(post("/k8s-namespace/verify")
                .header(SESSION_ID, sessionId)
                .param("namespace", "spark_test")
                .param("clusterCode", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.K8S_NAMESPACE_EXIST.getCode()));
    }

    @Test
    void verifyDistinguishesEmptyAndMissingNamespace() throws Exception {
        mockMvc.perform(post("/k8s-namespace/verify")
                .header(SESSION_ID, sessionId)
                .param("namespace", "")
                .param("clusterCode", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mockMvc.perform(post("/k8s-namespace/verify")
                .header(SESSION_ID, sessionId)
                .param("clusterCode", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.VERIFY_K8S_NAMESPACE_ERROR.getCode()));
    }

    @Test
    public void deleteNamespaceById() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("id", "1");

        MvcResult mvcResult = mockMvc.perform(post("/k8s-namespace/delete")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());// there is no k8s cluster in
                                                                                       // test env
        logger.info(mvcResult.getResponse().getContentAsString());
    }

    @Test
    public void testQueryUnauthorizedNamespace() throws Exception {
        mockMvc.perform(get("/k8s-namespace/unauth-namespace").header(SESSION_ID, sessionId).param("userId", "2"))
                .andExpect(status().isNotFound());
    }

    @Test
    public void testQueryAuthorizedNamespace() throws Exception {
        mockMvc.perform(get("/k8s-namespace/authed-namespace").header(SESSION_ID, sessionId).param("userId", "2"))
                .andExpect(status().isNotFound());
    }
}
