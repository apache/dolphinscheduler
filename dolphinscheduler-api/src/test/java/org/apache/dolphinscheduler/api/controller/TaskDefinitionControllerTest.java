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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.TaskDefinitionService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.api.vo.TaskDefinitionVO;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;

import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
public class TaskDefinitionControllerTest {

    @InjectMocks
    private TaskDefinitionController taskDefinitionController;

    @Mock
    private TaskDefinitionService taskDefinitionService;

    private User user;

    @BeforeEach
    public void before() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("admin");
        user = loginUser;
    }

    @Test
    public void testQueryTaskDefinitionDetailMasksSensitiveLocalParams() {
        TaskDefinitionVO taskDefinitionVO = new TaskDefinitionVO();
        taskDefinitionVO.setTaskParams(sensitiveTaskParams());
        Mockito.when(taskDefinitionService.queryTaskDefinitionDetail(user, 1L, 2L))
                .thenReturn(taskDefinitionVO);

        Result<TaskDefinitionVO> response = taskDefinitionController.queryTaskDefinitionDetail(user, 1L, 2L);

        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
        Assertions.assertTrue(response.getData().getTaskParams().contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(response.getData().getTaskParams().contains("abc"));
        Assertions.assertTrue(taskDefinitionVO.getTaskParams().contains("abc"));
    }

    @Test
    public void testQueryTaskDefinitionVersionsMasksSensitiveLocalParams() {
        TaskDefinitionLog taskDefinitionLog = new TaskDefinitionLog();
        taskDefinitionLog.setTaskParams(sensitiveTaskParams());
        PageInfo<TaskDefinitionLog> pageInfo = new PageInfo<>(1, 10);
        pageInfo.setTotalList(Collections.singletonList(taskDefinitionLog));
        pageInfo.setTotal(21);
        taskDefinitionLog.setOperator(42);
        Mockito.when(taskDefinitionService.queryTaskDefinitionVersions(user, 1L, 2L, 1, 10))
                .thenReturn(pageInfo);

        Result<PageInfo<TaskDefinitionLog>> response =
                taskDefinitionController.queryTaskDefinitionVersions(user, 1L, 2L, 1, 10);

        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
        Assertions.assertEquals(Status.SUCCESS.getMsg(), response.getMsg());
        PageInfo<TaskDefinitionLog> maskedPage = response.getData();
        Assertions.assertEquals(21, maskedPage.getTotal());
        Assertions.assertEquals(3, maskedPage.getTotalPage());
        Assertions.assertEquals(42, maskedPage.getTotalList().get(0).getOperator());
        Assertions.assertTrue(
                maskedPage.getTotalList().get(0).getTaskParams().contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(maskedPage.getTotalList().get(0).getTaskParams().contains("abc"));
        Assertions.assertTrue(taskDefinitionLog.getTaskParams().contains("abc"));
    }

    private MockHttpServletRequestBuilder queryTaskDefinitionVersionsRequest(int pageNo, int pageSize) {
        return get("/projects/1/task-definition/2/versions")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, user)
                .param("pageNo", String.valueOf(pageNo))
                .param("pageSize", String.valueOf(pageSize));
    }

    @Test
    public void testQueryTaskDefinitionVersionsInvalidPagination() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(taskDefinitionController)
                .setControllerAdvice(new ApiExceptionHandler()).build();

        mvc.perform(queryTaskDefinitionVersionsRequest(0, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mvc.perform(queryTaskDefinitionVersionsRequest(1, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        Mockito.verifyNoInteractions(taskDefinitionService);
    }

    @Test
    public void testQueryTaskDefinitionVersionsResponses() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(taskDefinitionController)
                .setControllerAdvice(new ApiExceptionHandler()).build();
        Mockito.when(taskDefinitionService.queryTaskDefinitionVersions(user, 1L, 2L, 1, 10))
                .thenReturn(new PageInfo<>(1, 10))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), 1L))
                .thenThrow(new IllegalStateException("query failed"));

        mvc.perform(queryTaskDefinitionVersionsRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.totalList").isEmpty())
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.currentPage").value(1));
        mvc.perform(queryTaskDefinitionVersionsRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()));
        mvc.perform(queryTaskDefinitionVersionsRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.QUERY_TASK_DEFINITION_VERSIONS_ERROR.getCode()));
    }

    private static String sensitiveTaskParams() {
        return "{\"localParams\":[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\","
                + "\"value\":\"abc\",\"sensitive\":true}]}";
    }
}
