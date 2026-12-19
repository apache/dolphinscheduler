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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.TaskInstanceService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.TaskExecuteType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;

import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

public class TaskInstanceControllerTest extends AbstractControllerTest {

    @InjectMocks
    private TaskInstanceController taskInstanceController;

    @Mock
    private TaskInstanceService taskInstanceService;

    @Test
    public void testQueryTaskListPaging() {

        Integer pageNo = 1;
        Integer pageSize = 20;
        TaskInstance taskInstance = new TaskInstance();
        taskInstance.setTaskParams("{\"localParams\":[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\","
                + "\"value\":\"abc\",\"sensitive\":true}]}");
        PageInfo<TaskInstance> pageInfo = new PageInfo<>(pageNo, pageSize);
        pageInfo.setTotalList(Collections.singletonList(taskInstance));
        pageInfo.setTotal(21);
        taskInstance.setVarPool("[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\","
                + "\"value\":\"secret\",\"sensitive\":true}]");
        taskInstance.setExecutorName("admin");
        taskInstance.setDuration("5s");

        String searchVal = "abc%";
        when(taskInstanceService.queryTaskListPaging(user, 1L, 1, "instance", "definition", "task", 8L, "admin",
                "2020-01-01 00:00:00", "2020-01-02 00:00:00", searchVal, TaskExecutionStatus.SUCCESS,
                "host", TaskExecuteType.BATCH, pageNo, pageSize)).thenReturn(pageInfo);
        Result<PageInfo<TaskInstance>> taskResult = taskInstanceController.queryTaskListPaging(
                user, 1L, 1, "instance", "definition", searchVal, "task", 8L, "admin", TaskExecutionStatus.SUCCESS,
                "host", "2020-01-01 00:00:00", "2020-01-02 00:00:00", TaskExecuteType.BATCH, pageNo, pageSize);
        Assertions.assertEquals(Integer.valueOf(Status.SUCCESS.getCode()), taskResult.getCode());
        Assertions.assertEquals(Status.SUCCESS.getMsg(), taskResult.getMsg());
        PageInfo<TaskInstance> maskedPage = taskResult.getData();
        Assertions.assertEquals(21, maskedPage.getTotal());
        Assertions.assertEquals(2, maskedPage.getTotalPage());
        TaskInstance masked = maskedPage.getTotalList().get(0);
        Assertions.assertEquals("admin", masked.getExecutorName());
        Assertions.assertEquals("5s", masked.getDuration());
        Assertions.assertTrue(masked.getVarPool().contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(masked.getVarPool().contains("secret"));
        Assertions.assertTrue(taskInstance.getVarPool().contains("secret"));
        Assertions.assertTrue(
                maskedPage.getTotalList().get(0).getTaskParams().contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(maskedPage.getTotalList().get(0).getTaskParams().contains("abc"));
        Assertions.assertTrue(taskInstance.getTaskParams().contains("abc"));
    }

    private MockHttpServletRequestBuilder queryTaskListPagingRequest(int pageNo, int pageSize) {
        return get("/projects/1/task-instances")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, user)
                .param("pageNo", String.valueOf(pageNo))
                .param("pageSize", String.valueOf(pageSize));
    }

    @Test
    public void testQueryTaskListPagingInvalidPagination() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(taskInstanceController)
                .setControllerAdvice(new ApiExceptionHandler()).build();

        mvc.perform(queryTaskListPagingRequest(0, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mvc.perform(queryTaskListPagingRequest(1, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        Mockito.verifyNoInteractions(taskInstanceService);
    }

    @Test
    public void testQueryTaskListPagingResponses() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(taskInstanceController)
                .setControllerAdvice(new ApiExceptionHandler()).build();
        Mockito.when(taskInstanceService.queryTaskListPaging(user, 1L, 0, null, null, null, null, null,
                null, null, null, null, null, TaskExecuteType.BATCH, 1, 10))
                .thenReturn(new PageInfo<>(1, 10))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), 1L))
                .thenThrow(new IllegalStateException("query failed"));

        mvc.perform(queryTaskListPagingRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.totalList").isEmpty())
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.currentPage").value(1));
        mvc.perform(queryTaskListPagingRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()));
        mvc.perform(queryTaskListPagingRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.QUERY_TASK_LIST_PAGING_ERROR.getCode()));
    }

    @Disabled
    @Test
    public void testForceTaskSuccess() throws Exception {
        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("taskInstanceId", "104");

        Mockito.doNothing().when(taskInstanceService).forceTaskSuccess(any(User.class), anyLong(), anyInt());

        MvcResult mvcResult = mockMvc.perform(post("/projects/{projectName}/task-instance/force-success", "cxc_1113")
                .header(SESSION_ID, sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
    }

}
