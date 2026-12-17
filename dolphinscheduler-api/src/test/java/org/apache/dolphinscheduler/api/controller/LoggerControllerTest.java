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

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.LoggerService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.dao.entity.ResponseTaskLog;
import org.apache.dolphinscheduler.dao.entity.User;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
public class LoggerControllerTest {

    private final User loginUser = new User();

    @Mock
    private LoggerService loggerService;

    @InjectMocks
    private LoggerController loggerController;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(loggerController)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    public void testQueryLog() throws Exception {
        String message = "first line\r\nsecond line\r\n";
        when(loggerService.queryLog(loginUser, 1501, 7, 1000)).thenReturn(new ResponseTaskLog(2, message));

        mockMvc.perform(queryLogRequest(7))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.lineNum").value(2))
                .andExpect(jsonPath("$.data.message").value(message));
    }

    @ParameterizedTest
    @EnumSource(value = Status.class, names = {
            "TASK_INSTANCE_NOT_FOUND", "TASK_INSTANCE_HOST_IS_NULL", "USER_NO_OPERATION_PROJECT_PERM"
    })
    public void testQueryLogServiceError(Status error) throws Exception {
        ServiceException exception = new ServiceException(error, "test_user", 1L);
        when(loggerService.queryLog(loginUser, 1501, 0, 1000)).thenThrow(exception);

        mockMvc.perform(queryLogRequest(0))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(error.getCode()))
                .andExpect(jsonPath("$.msg").value(exception.getMessage()))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    private MockHttpServletRequestBuilder queryLogRequest(int skipLineNum) {
        return get("/log/detail")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, loginUser)
                .param("taskInstanceId", "1501")
                .param("skipLineNum", String.valueOf(skipLineNum))
                .param("limit", "1000");
    }

    @Test
    public void testDownloadTaskLog() throws Exception {
        byte[] log = "task log".getBytes(StandardCharsets.UTF_8);
        when(loggerService.getLogBytes(loginUser, 1501)).thenReturn(log);

        mockMvc.perform(get("/log/download-log")
                .requestAttr(Constants.SESSION_USER, loginUser)
                .param("taskInstanceId", "1501"))
                .andExpect(status().isOk())
                .andExpect(content().bytes(log));
    }
}
