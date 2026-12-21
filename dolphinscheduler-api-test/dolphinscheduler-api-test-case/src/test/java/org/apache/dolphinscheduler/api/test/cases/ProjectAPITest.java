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

package org.apache.dolphinscheduler.api.test.cases;

import org.apache.dolphinscheduler.api.test.core.DolphinScheduler;
import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.entity.LoginResponseData;
import org.apache.dolphinscheduler.api.test.pages.LoginPage;
import org.apache.dolphinscheduler.api.test.pages.project.ProjectPage;
import org.apache.dolphinscheduler.api.test.utils.JSONUtils;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.LinkedHashMap;
import java.util.List;

import lombok.extern.slf4j.Slf4j;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junitpioneer.jupiter.DisableIfTestFails;

@DolphinScheduler(composeFiles = "docker/basic/docker-compose.yaml")
@Slf4j
@DisableIfTestFails
// TODO: Add more detailed permission control related cases after userPage test cases completed
public class ProjectAPITest {

    private static final String username = "admin";

    private static final String password = "dolphinscheduler123";

    private static String sessionId;

    private static User loginUser;

    private static ProjectPage projectPage;

    @BeforeAll
    public static void setup() {
        LoginPage loginPage = new LoginPage();
        HttpResponse loginHttpResponse = loginPage.login(username, password);
        sessionId =
                JSONUtils.convertValue(loginHttpResponse.getBody().getData(), LoginResponseData.class).getSessionId();
        projectPage = new ProjectPage(sessionId);
        loginUser = new User();
        loginUser.setUserName("admin");
        loginUser.setId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
    }

    @AfterAll
    public static void cleanup() {
        log.info("success cleanup");
    }

    @Test
    @Order(1)
    public void testQueryAllProjectList() {
        HttpResponse queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        Assertions.assertTrue(queryAllProjectListResponse.getBody().getSuccess());
        List<Project> projects = (List<Project>) queryAllProjectListResponse.getBody().getData();
        Assertions.assertEquals(projects.size(), 0);
    }

    @Test
    @Order(2)
    public void testCreateProject() {
        HttpResponse createProjectResponse = projectPage.createProject(loginUser, "project-test");
        Assertions.assertTrue(createProjectResponse.getBody().getSuccess());

        HttpResponse queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        Assertions.assertTrue(queryAllProjectListResponse.getBody().getData().toString().contains("project-test"));
    }

    @Test
    @Order(3)
    public void testUpdateProject() {
        HttpResponse queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        List<LinkedHashMap> projects = (List<LinkedHashMap>) queryAllProjectListResponse.getBody().getData();
        Long code = (Long) projects.get(0).get("code");

        HttpResponse updateProjectResponse =
                projectPage.updateProject(loginUser, code, "project-new", loginUser.getUserName());
        Assertions.assertTrue(updateProjectResponse.getBody().getSuccess());

        queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        Assertions.assertFalse(queryAllProjectListResponse.getBody().getData().toString().contains("project-test"));
        Assertions.assertTrue(queryAllProjectListResponse.getBody().getData().toString().contains("project-new"));
    }

    @Test
    @Order(4)
    public void testQueryProjectByCode() {
        HttpResponse queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        List<LinkedHashMap> projects = (List<LinkedHashMap>) queryAllProjectListResponse.getBody().getData();
        Long code = (Long) projects.get(0).get("code");
        String projectNameExpected = (String) projects.get(0).get("name");

        HttpResponse queryProjectByCodeResponse = projectPage.queryProjectByCode(loginUser, code);
        Assertions.assertTrue(queryProjectByCodeResponse.getBody().getSuccess());

        LinkedHashMap<String, Object> project = (LinkedHashMap) queryProjectByCodeResponse.getBody().getData();
        String projectNameActual = (String) project.get("name");
        Assertions.assertEquals(projectNameExpected, projectNameActual);
    }

    @Test
    @Order(5)
    public void testQueryProjectListPaging() {
        HttpResponse queryProjectListPagingResponse = projectPage.queryProjectListPaging(loginUser, 1, 1);
        Assertions.assertTrue(queryProjectListPagingResponse.getBody().getSuccess());
        Assertions.assertTrue(queryProjectListPagingResponse.getBody().getData().toString().contains("project-new"));
    }

    @Test
    @Order(6)
    public void testQueryProjectWithAuthorizedLevelListPaging() {
        HttpResponse queryProjectWithAuthorizedLevelListPagingResponse =
                projectPage.queryProjectWithAuthorizedLevelListPaging(loginUser, loginUser.getId(), 1, 1);
        Assertions.assertTrue(queryProjectWithAuthorizedLevelListPagingResponse.getBody().getSuccess());
        Assertions.assertTrue(queryProjectWithAuthorizedLevelListPagingResponse.getBody().getData().toString()
                .contains("project-new"));
    }

    @Test
    @Order(7)
    public void testQueryUnauthorizedProject() {
        HttpResponse queryUnauthorizedProjectResponse =
                projectPage.queryUnauthorizedProject(loginUser, loginUser.getId());
        Assertions.assertTrue(queryUnauthorizedProjectResponse.getBody().getSuccess());
        // System administrators can access a project without an explicit membership.
        Assertions.assertTrue(queryUnauthorizedProjectResponse.getBody().getData().toString().contains("project-new"));
    }

    @Test
    @Order(8)
    public void testQueryAuthorizedProject() {
        HttpResponse queryAuthorizedProjectResponse = projectPage.queryAuthorizedProject(loginUser, loginUser.getId());
        Assertions.assertTrue(queryAuthorizedProjectResponse.getBody().getSuccess());
        Assertions.assertTrue(((List<?>) queryAuthorizedProjectResponse.getBody().getData()).isEmpty());
    }

    @Test
    @Order(9)
    public void testQueryProjectWithAuthorizedLevel() {
        HttpResponse queryProjectWithAuthorizedLevelResponse =
                projectPage.queryProjectWithAuthorizedLevel(loginUser, loginUser.getId());
        Assertions.assertTrue(queryProjectWithAuthorizedLevelResponse.getBody().getSuccess());
        Assertions.assertTrue(
                queryProjectWithAuthorizedLevelResponse.getBody().getData().toString().contains("project-new"));
    }

    @Test
    @Order(10)
    public void testQueryAuthorizedUser() {
        HttpResponse queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        List<LinkedHashMap> projects = (List<LinkedHashMap>) queryAllProjectListResponse.getBody().getData();
        Long code = (Long) projects.get(0).get("code");
        HttpResponse queryAuthorizedUserResponse = projectPage.queryAuthorizedUser(loginUser, code);
        List<LinkedHashMap> users = (List<LinkedHashMap>) queryAuthorizedUserResponse.getBody().getData();
        Assertions.assertTrue(queryAuthorizedUserResponse.getBody().getSuccess());
        Assertions.assertTrue(users.isEmpty());
    }

    @Test
    @Order(11)
    public void testQueryProjectCreatedAndAuthorizedByUser() {
        HttpResponse queryProjectCreatedAndAuthorizedByUserResponse =
                projectPage.queryProjectCreatedAndAuthorizedByUser(loginUser);
        Assertions.assertTrue(queryProjectCreatedAndAuthorizedByUserResponse.getBody().getSuccess());
        Assertions.assertTrue(
                queryProjectCreatedAndAuthorizedByUserResponse.getBody().getData().toString().contains("project-new"));
    }

    @Test
    @Order(12)
    public void testQueryAllProjectListForDependent() {
        HttpResponse queryAllProjectListForDependentResponse = projectPage.queryAllProjectListForDependent(loginUser);
        Assertions.assertTrue(queryAllProjectListForDependentResponse.getBody().getSuccess());
        Assertions.assertTrue(
                queryAllProjectListForDependentResponse.getBody().getData().toString().contains("project-new"));
    }

    @Test
    @Order(13)
    public void testExplicitGrantUpdatesProjectAndMemberLists() {
        List<LinkedHashMap> projects = (List<LinkedHashMap>) projectPage.queryAllProjectList(loginUser)
                .getBody().getData();
        Long code = (Long) projects.get(0).get("code");
        Assertions.assertTrue(projectPage.grantProjectByCode(loginUser.getId(), code).getBody().getSuccess());

        HttpResponse unauthorized = projectPage.queryUnauthorizedProject(loginUser, loginUser.getId());
        Assertions.assertTrue(unauthorized.getBody().getSuccess());
        Assertions.assertTrue(((List<?>) unauthorized.getBody().getData()).isEmpty());
        HttpResponse authorized = projectPage.queryAuthorizedProject(loginUser, loginUser.getId());
        Assertions.assertTrue(authorized.getBody().getSuccess());
        Assertions.assertTrue(authorized.getBody().getData().toString().contains("project-new"));
        HttpResponse members = projectPage.queryAuthorizedUser(loginUser, code);
        Assertions.assertTrue(members.getBody().getSuccess());
        List<LinkedHashMap> users = (List<LinkedHashMap>) members.getBody().getData();
        Assertions.assertEquals(1, users.size());
        Assertions.assertEquals(loginUser.getId(), users.get(0).get("id"));
    }

    @Test
    @Order(14)
    public void testDeleteProject() {
        HttpResponse queryAllProjectListResponse = projectPage.queryAllProjectList(loginUser);
        List<LinkedHashMap> projects = (List<LinkedHashMap>) queryAllProjectListResponse.getBody().getData();
        Long code = (Long) projects.get(0).get("code");
        HttpResponse queryAllProjectListForDependentResponse = projectPage.deleteProject(loginUser, code);
        Assertions.assertTrue(queryAllProjectListForDependentResponse.getBody().getSuccess());
        Assertions.assertFalse(
                queryAllProjectListForDependentResponse.getBody().getData().toString().contains("project-new"));
    }
}
