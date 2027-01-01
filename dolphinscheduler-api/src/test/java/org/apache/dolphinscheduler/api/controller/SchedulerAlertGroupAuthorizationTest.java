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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.permission.TaskDatasourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskResourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskSubWorkflowPermissionChecker;
import org.apache.dolphinscheduler.api.service.ExecutorService;
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.api.service.impl.SchedulerServiceImpl;
import org.apache.dolphinscheduler.api.validator.TenantExistValidator;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.Schedule;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.IEnvironmentDao;
import org.apache.dolphinscheduler.dao.repository.K8sNamespaceDao;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ScheduleDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.scheduler.api.SchedulerApi;

import java.util.Collections;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
public class SchedulerAlertGroupAuthorizationTest {

    private static final long PROJECT_CODE = 123L;
    private static final long WORKFLOW_CODE = 40L;
    private static final int SCHEDULE_ID = 37;
    private static final String SCHEDULE_JSON =
            "{\"startTime\":\"2019-12-16 00:00:00\",\"endTime\":\"2019-12-17 00:00:00\",\"crontab\":\"0 0 6 * * ? *\",\"timezoneId\":\"UTC\"}";

    @Mock
    private ProjectService projectService;
    @Mock
    private ExecutorService executorService;
    @Mock
    private ScheduleDao scheduleDao;
    @Mock
    private ProjectDao projectDao;
    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;
    @Mock
    private SchedulerApi schedulerApi;
    @Mock
    private TenantExistValidator tenantExistValidator;
    @Mock
    private TaskDefinitionLogDao taskDefinitionLogDao;
    @Mock
    private TaskSubWorkflowPermissionChecker taskSubWorkflowPermissionChecker;
    @Mock
    private TaskDatasourcePermissionChecker datasourcePermissionChecker;
    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;
    @Mock
    private IEnvironmentDao environmentDao;
    @Mock
    private TenantDao tenantDao;
    @Mock
    private K8sNamespaceDao namespaceDao;

    private MockMvc mockMvc;
    private User loginUser;

    @BeforeEach
    void setUp() {
        TaskResourcePermissionChecker permissionChecker = new TaskResourcePermissionChecker(
                datasourcePermissionChecker, resourceAuthorizationDao, environmentDao, tenantDao, namespaceDao);

        SchedulerServiceImpl schedulerService = new SchedulerServiceImpl();
        ReflectionTestUtils.setField(schedulerService, "projectService", projectService);
        ReflectionTestUtils.setField(schedulerService, "executorService", executorService);
        ReflectionTestUtils.setField(schedulerService, "scheduleDao", scheduleDao);
        ReflectionTestUtils.setField(schedulerService, "projectDao", projectDao);
        ReflectionTestUtils.setField(schedulerService, "workflowDefinitionDao", workflowDefinitionDao);
        ReflectionTestUtils.setField(schedulerService, "schedulerApi", schedulerApi);
        ReflectionTestUtils.setField(schedulerService, "tenantExistValidator", tenantExistValidator);
        ReflectionTestUtils.setField(schedulerService, "taskResourcePermissionChecker", permissionChecker);
        ReflectionTestUtils.setField(schedulerService, "taskDefinitionLogDao", taskDefinitionLogDao);
        ReflectionTestUtils.setField(schedulerService, "taskSubWorkflowPermissionChecker",
                taskSubWorkflowPermissionChecker);

        SchedulerController controller = new SchedulerController();
        ReflectionTestUtils.setField(controller, "schedulerService", schedulerService);

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter())
                .build();

        loginUser = new User();
        loginUser.setId(2);
        loginUser.setUserName("general");
        loginUser.setUserType(UserType.GENERAL_USER);

        Project project = new Project();
        project.setCode(PROJECT_CODE);
        project.setName("demo");

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(WORKFLOW_CODE);
        workflowDefinition.setVersion(1);
        workflowDefinition.setName("wf");
        workflowDefinition.setProjectCode(PROJECT_CODE);

        Tenant tenant = new Tenant();
        tenant.setId(3);
        tenant.setTenantCode("default");

        when(projectDao.queryByCode(PROJECT_CODE)).thenReturn(project);
        when(workflowDefinitionDao.queryByCode(WORKFLOW_CODE)).thenReturn(Optional.of(workflowDefinition));
        when(tenantDao.queryByCode("default")).thenReturn(Optional.of(tenant));
        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.WORKER_GROUP, "default"))
                .thenReturn(true);
        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.TENANT, "3"))
                .thenReturn(true);
        when(taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(WORKFLOW_CODE, 1))
                .thenReturn(Collections.emptyList());
    }

    @Test
    void createScheduleAlertGroupGrantChecks() throws Exception {
        when(scheduleDao.queryByWorkflowDefinitionCode(WORKFLOW_CODE)).thenReturn(null);

        // Omitted warningGroupId -> defaults to 0, no alert group grant required
        mockMvc.perform(createRequest(null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        // Explicitly unset warningGroupId=0 -> no alert group grant required
        mockMvc.perform(createRequest("0"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        verify(resourceAuthorizationDao, never())
                .isAuthorized(anyLong(), eq(ProjectResourceType.ALERT_GROUP), anyString());

        // Selected warningGroupId=5 requires a valid project grant
        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(true);
        mockMvc.perform(createRequest("5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        // Rejected after revocation
        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(false);
        mockMvc.perform(createRequest("5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode()));
    }

    @Test
    void updateScheduleByIdAlertGroupGrantChecks() throws Exception {
        when(scheduleDao.queryById(SCHEDULE_ID)).thenReturn(offlineSchedule());

        mockMvc.perform(updateByIdRequest(null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        mockMvc.perform(updateByIdRequest("0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        verify(resourceAuthorizationDao, never())
                .isAuthorized(anyLong(), eq(ProjectResourceType.ALERT_GROUP), anyString());

        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(true);
        mockMvc.perform(updateByIdRequest("5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(false);
        mockMvc.perform(updateByIdRequest("5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode()));
    }

    @Test
    void updateScheduleByWorkflowDefinitionCodeAlertGroupGrantChecks() throws Exception {
        when(scheduleDao.queryByWorkflowDefinitionCode(WORKFLOW_CODE)).thenReturn(offlineSchedule());

        mockMvc.perform(updateByCodeRequest(null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        mockMvc.perform(updateByCodeRequest("0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        verify(resourceAuthorizationDao, never())
                .isAuthorized(anyLong(), eq(ProjectResourceType.ALERT_GROUP), anyString());

        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(true);
        mockMvc.perform(updateByCodeRequest("5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));

        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(false);
        mockMvc.perform(updateByCodeRequest("5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode()));
    }

    @ParameterizedTest
    @EnumSource(value = WarningType.class, names = {"FAILURE", "SUCCESS", "ALL"})
    void enabledNotificationsRequirePositiveAuthorizedAlertGroupAcrossAllScheduleEndpoints(WarningType warningType) throws Exception {
        when(scheduleDao.queryByWorkflowDefinitionCode(WORKFLOW_CODE)).thenReturn(null);
        mockMvc.perform(createRequest(null, warningType))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mockMvc.perform(createRequest("0", warningType))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));

        when(scheduleDao.queryById(SCHEDULE_ID)).thenReturn(offlineSchedule());
        mockMvc.perform(updateByIdRequest(null, warningType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mockMvc.perform(updateByIdRequest("0", warningType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));

        when(scheduleDao.queryByWorkflowDefinitionCode(WORKFLOW_CODE)).thenReturn(offlineSchedule());
        mockMvc.perform(updateByCodeRequest(null, warningType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mockMvc.perform(updateByCodeRequest("0", warningType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));

        verify(scheduleDao, never()).insert(any(Schedule.class));
        verify(scheduleDao, never()).updateById(any(Schedule.class));

        // Positive authorized group succeeds
        when(resourceAuthorizationDao.isAuthorized(PROJECT_CODE, ProjectResourceType.ALERT_GROUP, "5"))
                .thenReturn(true);
        when(scheduleDao.queryByWorkflowDefinitionCode(WORKFLOW_CODE)).thenReturn(null);
        mockMvc.perform(createRequest("5", warningType))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        mockMvc.perform(updateByIdRequest("5", warningType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        when(scheduleDao.queryByWorkflowDefinitionCode(WORKFLOW_CODE)).thenReturn(offlineSchedule());
        mockMvc.perform(updateByCodeRequest("5", warningType))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
    }

    private Schedule offlineSchedule() {
        Schedule schedule = new Schedule();
        schedule.setId(SCHEDULE_ID);
        schedule.setWorkflowDefinitionCode(WORKFLOW_CODE);
        schedule.setReleaseState(ReleaseState.OFFLINE);
        return schedule;
    }

    private MockHttpServletRequestBuilder createRequest(String warningGroupId) {
        return createRequest(warningGroupId, null);
    }

    private MockHttpServletRequestBuilder createRequest(String warningGroupId, WarningType warningType) {
        MockHttpServletRequestBuilder builder = post("/projects/{projectCode}/schedules", PROJECT_CODE)
                .requestAttr(Constants.SESSION_USER, loginUser)
                .param("workflowDefinitionCode", String.valueOf(WORKFLOW_CODE))
                .param("schedule", SCHEDULE_JSON);
        if (warningType != null) {
            builder.param("warningType", warningType.name());
        }
        if (warningGroupId != null) {
            builder.param("warningGroupId", warningGroupId);
        }
        return builder;
    }

    private MockHttpServletRequestBuilder updateByIdRequest(String warningGroupId) {
        return updateByIdRequest(warningGroupId, null);
    }

    private MockHttpServletRequestBuilder updateByIdRequest(String warningGroupId, WarningType warningType) {
        MockHttpServletRequestBuilder builder = put("/projects/{projectCode}/schedules/{id}", PROJECT_CODE, SCHEDULE_ID)
                .requestAttr(Constants.SESSION_USER, loginUser)
                .param("schedule", SCHEDULE_JSON);
        if (warningType != null) {
            builder.param("warningType", warningType.name());
        }
        if (warningGroupId != null) {
            builder.param("warningGroupId", warningGroupId);
        }
        return builder;
    }

    private MockHttpServletRequestBuilder updateByCodeRequest(String warningGroupId) {
        return updateByCodeRequest(warningGroupId, null);
    }

    private MockHttpServletRequestBuilder updateByCodeRequest(String warningGroupId, WarningType warningType) {
        MockHttpServletRequestBuilder builder =
                put("/projects/{projectCode}/schedules/update/{code}", PROJECT_CODE, WORKFLOW_CODE)
                        .requestAttr(Constants.SESSION_USER, loginUser)
                        .param("schedule", SCHEDULE_JSON);
        if (warningType != null) {
            builder.param("warningType", warningType.name());
        }
        if (warningGroupId != null) {
            builder.param("warningGroupId", warningGroupId);
        }
        return builder;
    }
}
