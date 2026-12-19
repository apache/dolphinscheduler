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

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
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
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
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
    public void testQueryUnauthorizedProject() {
        Result result = new Result();
        putMsg(result, Status.SUCCESS);
        Mockito.when(projectService.queryUnauthorizedProject(user, 2)).thenReturn(result);
        Result response = projectController.queryUnauthorizedProject(user, 2);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
    }

    @Test
    public void testQueryAuthorizedProject() {
        Result result = new Result();
        putMsg(result, Status.SUCCESS);
        Mockito.when(projectService.queryAuthorizedProject(user, 2)).thenReturn(result);
        Result response = projectController.queryAuthorizedProject(user, 2);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
    }

    @Test
    public void testQueryAuthorizedUser() {
        Result result = new Result();
        this.putMsg(result, Status.SUCCESS);

        Mockito.when(this.projectService.queryAuthorizedUser(this.user, 3682329499136L)).thenReturn(result);
        Result response = this.projectController.queryAuthorizedUser(this.user, 3682329499136L);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
    }

    @Test
    public void testQueryAllProjectList() {
        User user = new User();
        user.setId(0);
        Result result = new Result();
        putMsg(result, Status.SUCCESS);
        Mockito.when(projectService.queryAllProjectList(user)).thenReturn(result);
        Result response = projectController.queryAllProjectList(user);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
    }
    @Test
    public void testQueryAllProjectListForDependent() {
        User user = new User();
        user.setId(0);
        Result result = new Result();
        putMsg(result, Status.SUCCESS);
        Mockito.when(projectService.queryAllProjectListForDependent(user)).thenReturn(result);
        Result response = projectController.queryAllProjectListForDependent(user);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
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
