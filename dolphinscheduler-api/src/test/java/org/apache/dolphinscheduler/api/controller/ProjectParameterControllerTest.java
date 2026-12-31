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
import org.apache.dolphinscheduler.api.service.impl.ProjectParameterServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.ProjectParameter;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;

import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
public class ProjectParameterControllerTest {

    private static final String REQUEST_PATH = "/projects/1/project-parameter";

    @InjectMocks
    private ProjectParameterController projectParameterController;

    @Mock
    private ProjectParameterServiceImpl projectParameterService;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(projectParameterController)
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON).locale(Locale.US))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    public void testCreateProjectParameter() {
        User loginUser = getGeneralUser();

        Mockito.when(projectParameterService.createProjectParameter(Mockito.any(), Mockito.anyLong(), Mockito.any(),
                Mockito.any(), Mockito.any())).thenReturn(getSuccessResult());
        Result result = projectParameterController.createProjectParameter(loginUser, 1, "key", "value",
                DataType.VARCHAR.name());
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    @Test
    public void testUpdateProjectParameter() {
        User loginUser = getGeneralUser();

        Mockito.when(projectParameterService.updateProjectParameter(Mockito.any(), Mockito.anyLong(), Mockito.anyLong(),
                Mockito.any(), Mockito.any(), Mockito.any())).thenReturn(getSuccessResult());
        Result result = projectParameterController.updateProjectParameter(loginUser, 1, 1L, "key", "value",
                DataType.LONG.name());
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    @Test
    public void testDeleteProjectParametersByCode() {
        User loginUser = getGeneralUser();

        Mockito.when(projectParameterService.deleteProjectParametersByCode(Mockito.any(), Mockito.anyLong(),
                Mockito.anyLong())).thenReturn(getSuccessResult());
        Result result = projectParameterController.deleteProjectParametersByCode(loginUser, 1, 1);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    @Test
    public void testBatchDeleteProjectParametersByCodes() {
        User loginUser = getGeneralUser();

        Mockito.when(projectParameterService.batchDeleteProjectParametersByCodes(Mockito.any(), Mockito.anyLong(),
                Mockito.any())).thenReturn(getSuccessResult());
        Result result = projectParameterController.batchDeleteProjectParametersByCodes(loginUser, 1, "1");
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    @Test
    public void testQueryProjectParameterListPaging() throws Exception {
        User loginUser = getGeneralUser();
        String dataType = DataType.VARCHAR.name();
        ProjectParameter projectParameter = ProjectParameter.builder()
                .code(42L)
                .projectCode(1L)
                .paramName("key")
                .paramValue("value")
                .paramDataType(dataType)
                .build();
        PageInfo<ProjectParameter> pageInfo = new PageInfo<>(2, 10);
        pageInfo.setTotal(11);
        pageInfo.setTotalList(Collections.singletonList(projectParameter));
        Mockito.when(
                projectParameterService.queryProjectParameterListPaging(loginUser, 1L, 10, 2, "key%", dataType))
                .thenReturn(pageInfo);

        mockMvc.perform(get(REQUEST_PATH)
                .requestAttr(Constants.SESSION_USER, loginUser)
                .param("pageNo", "2")
                .param("pageSize", "10")
                .param("searchVal", "key%")
                .param("projectParameterDataType", dataType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("success"))
                .andExpect(jsonPath("$.data.total").value(11))
                .andExpect(jsonPath("$.data.totalPage").value(2))
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.currentPage").value(2))
                .andExpect(jsonPath("$.data.pageNo").value(10))
                .andExpect(jsonPath("$.data.totalList.length()").value(1))
                .andExpect(jsonPath("$.data.totalList[0].code").value(42))
                .andExpect(jsonPath("$.data.totalList[0].projectCode").value(1))
                .andExpect(jsonPath("$.data.totalList[0].paramName").value("key"))
                .andExpect(jsonPath("$.data.totalList[0].paramValue").value("value"))
                .andExpect(jsonPath("$.data.totalList[0].paramDataType").value(dataType));
    }

    @ParameterizedTest
    @CsvSource({"0, 10, pageNo", "1, 0, pageSize"})
    public void testQueryProjectParameterListPagingWithInvalidPagination(String pageNo, String pageSize,
                                                                         String invalidParameter) throws Exception {
        mockMvc.perform(get(REQUEST_PATH)
                .requestAttr(Constants.SESSION_USER, getGeneralUser())
                .param("pageNo", pageNo)
                .param("pageSize", pageSize))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()))
                .andExpect(jsonPath("$.msg").value("request parameter " + invalidParameter + " is not valid"))
                .andExpect(jsonPath("$.data").value(nullValue()));
        Mockito.verifyNoInteractions(projectParameterService);
    }

    @Test
    public void testQueryProjectParameterListPagingWithoutViewPermission() throws Exception {
        User loginUser = getGeneralUser();
        ServiceException exception =
                new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, loginUser.getUserName(), 1L);
        Mockito.when(projectParameterService.queryProjectParameterListPaging(loginUser, 1L, 10, 1, null, null))
                .thenThrow(exception);

        mockMvc.perform(get(REQUEST_PATH)
                .requestAttr(Constants.SESSION_USER, loginUser)
                .param("pageNo", "1")
                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()))
                .andExpect(jsonPath("$.msg").value(exception.getMessage()))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    public void testQueryProjectParameterByCode() throws Exception {
        User loginUser = getGeneralUser();
        String dataType = DataType.VARCHAR.name();
        ProjectParameter projectParameter = ProjectParameter.builder()
                .code(42L)
                .projectCode(1L)
                .paramName("key")
                .paramValue("value")
                .paramDataType(dataType)
                .build();
        Mockito.when(projectParameterService.queryProjectParameterByCode(loginUser, 1L, 42L))
                .thenReturn(projectParameter);

        mockMvc.perform(get(REQUEST_PATH + "/42").requestAttr(Constants.SESSION_USER, loginUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.code").value("0"))
                .andExpect(jsonPath("$.msg").value("success"))
                .andExpect(jsonPath("$.data.code").isNumber())
                .andExpect(jsonPath("$.data.code").value(42))
                .andExpect(jsonPath("$.data.projectCode").value(1))
                .andExpect(jsonPath("$.data.paramName").value("key"))
                .andExpect(jsonPath("$.data.paramValue").value("value"))
                .andExpect(jsonPath("$.data.paramDataType").value(dataType));
    }

    @Test
    public void testQueryProjectParameterByCodeWhenMissing() throws Exception {
        User loginUser = getGeneralUser();
        ServiceException exception = new ServiceException(Status.PROJECT_PARAMETER_NOT_EXISTS, "42");
        Mockito.when(projectParameterService.queryProjectParameterByCode(loginUser, 1L, 42L)).thenThrow(exception);

        mockMvc.perform(get(REQUEST_PATH + "/42").requestAttr(Constants.SESSION_USER, loginUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").isString())
                .andExpect(jsonPath("$.code").value(Status.PROJECT_PARAMETER_NOT_EXISTS.getCode()))
                .andExpect(jsonPath("$.msg").value(exception.getMessage()))
                .andExpect(jsonPath("$.data").value(nullValue()));
    }

    @Test
    public void testQueryProjectParameterByCodeWithoutViewPermission() throws Exception {
        User loginUser = getGeneralUser();
        ServiceException exception =
                new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, loginUser.getUserName(), 1L);
        Mockito.when(projectParameterService.queryProjectParameterByCode(loginUser, 1L, 42L)).thenThrow(exception);

        mockMvc.perform(get(REQUEST_PATH + "/42").requestAttr(Constants.SESSION_USER, loginUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()))
                .andExpect(jsonPath("$.msg").value(exception.getMessage()))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(result -> Assertions.assertSame(exception, result.getResolvedException()));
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
