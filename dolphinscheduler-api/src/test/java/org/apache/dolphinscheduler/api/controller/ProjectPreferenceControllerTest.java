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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.impl.ProjectPreferenceServiceImpl;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.ProjectPreference;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.Locale;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ProjectPreferenceControllerTest {

    private static final String REQUEST_PATH = "/projects/1/project-preference";

    @InjectMocks
    private ProjectPreferenceController projectPreferenceController;

    @Mock
    private ProjectPreferenceServiceImpl projectPreferenceService;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(projectPreferenceController)
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON).locale(Locale.US))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    public void testUpdateProjectPreference() {
        User loginUser = getGeneralUser();

        Mockito.when(projectPreferenceService.updateProjectPreference(Mockito.any(), Mockito.anyLong(),
                Mockito.anyString())).thenReturn(getSuccessResult());

        Result result = projectPreferenceController.updateProjectPreference(loginUser, 1, "value");
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    @Test
    public void testQueryProjectPreferenceByProjectCode() throws Exception {
        User loginUser = getGeneralUser();
        ProjectPreference projectPreference = ProjectPreference.builder()
                .code(42L)
                .projectCode(1L)
                .preferences("value")
                .state(1)
                .build();
        Mockito.when(projectPreferenceService.queryProjectPreferenceByProjectCode(loginUser, 1L))
                .thenReturn(projectPreference);

        mockMvc.perform(get(REQUEST_PATH).requestAttr(Constants.SESSION_USER, loginUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("success"))
                .andExpect(jsonPath("$.data.code").value(42))
                .andExpect(jsonPath("$.data.projectCode").value(1))
                .andExpect(jsonPath("$.data.preferences").value("value"))
                .andExpect(jsonPath("$.data.state").value(1));
    }

    @Test
    public void testQueryProjectPreferenceByProjectCodeWhenUnconfigured() throws Exception {
        User loginUser = getGeneralUser();
        Mockito.when(projectPreferenceService.queryProjectPreferenceByProjectCode(loginUser, 1L)).thenReturn(null);

        mockMvc.perform(get(REQUEST_PATH).requestAttr(Constants.SESSION_USER, loginUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("success"))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    public void testQueryProjectPreferenceByProjectCodeWithoutViewPermission() throws Exception {
        User loginUser = getGeneralUser();
        ServiceException exception =
                new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, loginUser.getUserName(), 1L);
        Mockito.when(projectPreferenceService.queryProjectPreferenceByProjectCode(loginUser, 1L)).thenThrow(exception);

        mockMvc.perform(get(REQUEST_PATH).requestAttr(Constants.SESSION_USER, loginUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()))
                .andExpect(jsonPath("$.msg").value(exception.getMessage()))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    public void testEnableProjectPreference() {
        User loginUser = getGeneralUser();

        Mockito.when(
                projectPreferenceService.enableProjectPreference(Mockito.any(), Mockito.anyLong(), Mockito.anyInt()))
                .thenReturn(getSuccessResult());
        Result result = projectPreferenceController.enableProjectPreference(loginUser, 1, 1);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    private User getGeneralUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("userName");
        loginUser.setId(1);
        return loginUser;
    }

    private Result getSuccessResult() {
        Result result = new Result();
        result.setCode(Status.SUCCESS.getCode());
        result.setMsg(Status.SUCCESS.getMsg());
        return result;
    }

}
