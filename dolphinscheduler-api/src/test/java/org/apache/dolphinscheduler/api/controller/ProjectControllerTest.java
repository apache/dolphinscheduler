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
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.User;

import java.text.MessageFormat;
import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ProjectControllerTest {

    protected User user;

    @InjectMocks
    private ProjectController projectController;

    @Mock
    private ProjectService projectService;

    @BeforeEach
    public void before() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("admin");
        user = loginUser;
    }

    @Test
    public void testUpdateProject() {
        Result result = new Result();
        putMsg(result, Status.SUCCESS);

        long projectCode = 1L;
        String projectName = "test";
        String desc = "";
        Mockito.when(projectService.update(user, projectCode, projectName, desc)).thenReturn(result);
        Result response = projectController.updateProject(user, projectCode, projectName, desc);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode());
    }

    @Test
    public void testQueryProjectByCode() {
        Project project = getProject();
        Mockito.when(projectService.queryByCode(user, project.getCode())).thenReturn(project);

        Result<Project> response = projectController.queryProjectByCode(user, project.getCode());

        Assertions.assertTrue(response.isSuccess());
        Assertions.assertEquals(Status.SUCCESS.getMsg(), response.getMsg());
        Assertions.assertSame(project, response.getData());
    }

    @Test
    public void testQueryProjectByCodePropagatesServiceException() {
        ServiceException expected = new ServiceException(Status.PROJECT_NOT_EXIST);
        Mockito.when(projectService.queryByCode(user, 999L)).thenThrow(expected);

        ServiceException actual = Assertions.assertThrows(ServiceException.class,
                () -> projectController.queryProjectByCode(user, 999L));

        Assertions.assertSame(expected, actual);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"test", "abc%", "abc\ndef"})
    public void testQueryProjectListPaging(String searchVal) {
        PageInfo<Project> page = new PageInfo<>(1, 10);
        page.setTotal(1);
        page.setTotalList(Collections.singletonList(getProject()));
        Mockito.when(projectService.queryProjectListPaging(user, 10, 1, searchVal)).thenReturn(page);

        Result<PageInfo<Project>> response = projectController.queryProjectListPaging(user, searchVal, 10, 1);

        Mockito.verify(projectService).queryProjectListPaging(user, 10, 1, searchVal);
        Assertions.assertTrue(response.isSuccess());
        Assertions.assertSame(page, response.getData());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"test", "abc%", "abc\ndef"})
    public void testQueryProjectWithAuthorizedLevelListPaging(String searchVal) {
        PageInfo<Project> page = new PageInfo<>(2, 10);
        Mockito.when(projectService.queryProjectWithAuthorizedLevelListPaging(3, user, 10, 2, searchVal))
                .thenReturn(page);

        Result<PageInfo<Project>> response =
                projectController.queryProjectWithAuthorizedLevelListPaging(user, 3, searchVal, 10, 2);

        Mockito.verify(projectService).queryProjectWithAuthorizedLevelListPaging(3, user, 10, 2, searchVal);
        Assertions.assertTrue(response.isSuccess());
        Assertions.assertSame(page, response.getData());
    }

    @ParameterizedTest
    @CsvSource({"0,10", "-1,10", "1,0", "1,-1"})
    public void testProjectPagingRejectsInvalidParameters(int pageNo, int pageSize) {
        ServiceException listError = Assertions.assertThrows(ServiceException.class,
                () -> projectController.queryProjectListPaging(user, null, pageSize, pageNo));
        ServiceException authorizationError = Assertions.assertThrows(ServiceException.class,
                () -> projectController.queryProjectWithAuthorizedLevelListPaging(user, 2, null, pageSize, pageNo));

        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), listError.getCode());
        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), authorizationError.getCode());
        Mockito.verifyNoInteractions(projectService);
    }

    @Test
    public void testQueryUnauthorizedProject() throws Exception {
        Mockito.when(projectService.queryUnauthorizedProject(user, 2)).thenReturn(Collections.emptyList());

        expectList(get("/projects/unauth-project").param("userId", "2"))
                .andExpect(jsonPath("$.data").isEmpty());
        Mockito.verify(projectService).queryUnauthorizedProject(user, 2);
    }

    @Test
    public void testQueryAuthorizedProject() throws Exception {
        Mockito.when(projectService.queryAuthorizedProject(user, 2))
                .thenReturn(Collections.singletonList(getProject()));

        expectList(get("/projects/authed-project").param("userId", "2"))
                .andExpect(jsonPath("$.data[0].code").value(1));
    }

    @Test
    public void testQueryProjectWithAuthorizedLevel() throws Exception {
        Project project = getProject();
        project.setPerm(Constants.ALL_PERMISSIONS);
        Mockito.when(projectService.queryProjectWithAuthorizedLevel(user, 2))
                .thenReturn(Collections.singletonList(project));

        expectList(get("/projects/project-with-authorized-level").param("userId", "2"))
                .andExpect(jsonPath("$.data[0].perm").value(Constants.ALL_PERMISSIONS));
    }

    @Test
    public void testQueryAuthorizedUser() throws Exception {
        User member = new User();
        member.setId(2);
        member.setUserName("member");
        member.setUserPassword("hidden");
        Mockito.when(projectService.queryAuthorizedUser(user, 3682329499136L))
                .thenReturn(Collections.singletonList(member));

        expectList(get("/projects/authed-user").param("projectCode", "3682329499136"))
                .andExpect(jsonPath("$.data[0].id").value(2))
                .andExpect(jsonPath("$.data[0].userName").value("member"))
                .andExpect(jsonPath("$.data[0].userPassword").doesNotExist());
    }

    @Test
    public void testQueryAuthorizedUserProjectNotExist() throws Exception {
        expectAuthorizedUserError(new ServiceException(Status.PROJECT_NOT_EXIST));
    }

    @Test
    public void testQueryAuthorizedUserPermissionDenied() throws Exception {
        expectAuthorizedUserError(
                new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), 100L));
    }

    @Test
    public void testQueryAllProjectList() throws Exception {
        Mockito.when(projectService.queryAllProjectList(user)).thenReturn(Collections.singletonList(getProject()));

        expectList(get("/projects/list"))
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].name").value("test"));
    }

    @Test
    public void testQueryProjectCreatedAndAuthorizedByUser() throws Exception {
        Mockito.when(projectService.queryProjectCreatedAndAuthorizedByUser(user))
                .thenReturn(Collections.singletonList(getProject()));

        expectList(get("/projects/created-and-authed"))
                .andExpect(jsonPath("$.data[0].code").value(1))
                .andExpect(jsonPath("$.data[0].name").value("test"));
    }

    @Test
    public void testQueryAllProjectListForDependent() throws Exception {
        Project project = Project.builder().code(42L).name("dependent").build();
        Mockito.when(projectService.queryAllProjectListForDependent(user))
                .thenReturn(Collections.singletonList(project));

        expectList(get("/projects/list-dependent"))
                .andExpect(jsonPath("$.data[0].code").value(42))
                .andExpect(jsonPath("$.data[0].name").value("dependent"));
    }

    private ResultActions performGet(MockHttpServletRequestBuilder request) throws Exception {
        return MockMvcBuilders.standaloneSetup(projectController)
                .setControllerAdvice(new ApiExceptionHandler())
                .build()
                .perform(request.accept(MediaType.APPLICATION_JSON).requestAttr(Constants.SESSION_USER, user))
                .andExpect(status().isOk());
    }

    private ResultActions expectList(MockHttpServletRequestBuilder request) throws Exception {
        return performGet(request)
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").isArray());
    }

    private void expectAuthorizedUserError(ServiceException error) throws Exception {
        Mockito.when(projectService.queryAuthorizedUser(user, 100L)).thenThrow(error);

        performGet(get("/projects/authed-user").param("projectCode", "100"))
                .andExpect(jsonPath("$.code").value(error.getCode()))
                .andExpect(jsonPath("$.msg").value(error.getMessage()))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    private Project getProject() {
        Project project = new Project();
        project.setCode(1L);
        project.setId(1);
        project.setName("test");
        project.setUserId(1);
        return project;
    }

    private void putMsg(Result result, Status status, Object... statusParams) {
        result.setCode(status.getCode());
        if (statusParams != null && statusParams.length > 0) {
            result.setMsg(MessageFormat.format(status.getMsg(), statusParams));
        } else {
            result.setMsg(status.getMsg());
        }
    }
}
