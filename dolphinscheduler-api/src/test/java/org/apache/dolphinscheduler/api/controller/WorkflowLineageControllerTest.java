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

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.WorkflowLineageService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.dao.entity.DependentLineageTask;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkFlowLineage;
import org.apache.dolphinscheduler.dao.entity.WorkFlowRelation;
import org.apache.dolphinscheduler.dao.entity.WorkFlowRelationDetail;

import java.util.Collections;
import java.util.Date;
import java.util.Locale;
import java.util.Optional;
import java.util.TimeZone;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class WorkflowLineageControllerTest {

    private static final String LINEAGES = "/projects/1/lineages";
    private final User loginUser = new User();

    @Mock
    private WorkflowLineageService service;

    @InjectMocks
    private WorkflowLineageController controller;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        MappingJackson2HttpMessageConverter converter = new MappingJackson2HttpMessageConverter(
                Jackson2ObjectMapperBuilder.json().timeZone(TimeZone.getTimeZone("UTC"))
                        .simpleDateFormat("yyyy-MM-dd HH:mm:ss").build());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .defaultRequest(get("/").requestAttr(Constants.SESSION_USER, loginUser)
                        .accept(MediaType.APPLICATION_JSON).locale(Locale.US))
                .setMessageConverters(converter)
                .setControllerAdvice(new ApiExceptionHandler())
                .alwaysExpect(status().isOk())
                .build();
    }

    @Test
    void queryByCodeReturnsNestedLineage() throws Exception {
        when(service.queryWorkFlowLineageByCode(loginUser, 1L, 2L)).thenReturn(lineage());

        assertLineage("/2");
    }

    @Test
    void queryListReturnsNestedLineage() throws Exception {
        when(service.queryWorkFlowLineage(loginUser, 1L)).thenReturn(lineage());

        assertLineage("/list");
    }

    private WorkFlowLineage lineage() {
        WorkFlowRelationDetail detail = new WorkFlowRelationDetail();
        detail.setWorkFlowCode(2L);
        detail.setWorkFlowName("child");
        detail.setWorkFlowPublishStatus("1");
        detail.setScheduleStartTime(new Date(0));
        detail.setSchedulePublishStatus(1);
        detail.setSourceWorkFlowCode("5");
        WorkFlowLineage lineage = new WorkFlowLineage();
        lineage.setWorkFlowRelationList(Collections.singletonList(new WorkFlowRelation(5L, 2L)));
        lineage.setWorkFlowRelationDetailList(Collections.singletonList(detail));
        return lineage;
    }

    private void assertLineage(String path) throws Exception {
        String relation = "$.data.data.workFlowRelationList[0]";
        String detail = "$.data.data.workFlowRelationDetailList[0]";
        mockMvc.perform(get(LINEAGES + path))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("success"))
                .andExpect(jsonPath("$.data", aMapWithSize(1)))
                .andExpect(jsonPath("$.data.data", aMapWithSize(2)))
                .andExpect(jsonPath(relation, aMapWithSize(2)))
                .andExpect(jsonPath(relation + ".sourceWorkFlowCode").value(5))
                .andExpect(jsonPath(relation + ".targetWorkFlowCode").value(2))
                .andExpect(jsonPath(detail, aMapWithSize(8)))
                .andExpect(jsonPath(detail + ".workFlowCode").value(2))
                .andExpect(jsonPath(detail + ".workFlowName").value("child"))
                .andExpect(jsonPath(detail + ".workFlowPublishStatus").isString())
                .andExpect(jsonPath(detail + ".workFlowPublishStatus").value("1"))
                .andExpect(jsonPath(detail + ".scheduleStartTime").value("1970-01-01 00:00:00"))
                .andExpect(jsonPath(detail + ".scheduleEndTime", nullValue()))
                .andExpect(jsonPath(detail + ".crontab", nullValue()))
                .andExpect(jsonPath(detail + ".schedulePublishStatus").isNumber())
                .andExpect(jsonPath(detail + ".schedulePublishStatus").value(1))
                .andExpect(jsonPath(detail + ".sourceWorkFlowCode").isString())
                .andExpect(jsonPath(detail + ".sourceWorkFlowCode").value("5"));
    }

    @Test
    void queryByCodePreservesEmptyArrays() throws Exception {
        WorkFlowLineage empty = new WorkFlowLineage();
        empty.setWorkFlowRelationList(Collections.emptyList());
        empty.setWorkFlowRelationDetailList(Collections.emptyList());
        when(service.queryWorkFlowLineageByCode(loginUser, 1L, 2L)).thenReturn(empty);

        mockMvc.perform(get(LINEAGES + "/2"))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.data.workFlowRelationList", hasSize(0)))
                .andExpect(jsonPath("$.data.data.workFlowRelationDetailList", hasSize(0)));
    }

    @Test
    void queryByCodePreservesServiceError() throws Exception {
        ServiceException error = new ServiceException(Status.WORKFLOW_DEFINITION_NOT_EXIST, 2L);
        when(service.queryWorkFlowLineageByCode(loginUser, 1L, 2L)).thenThrow(error);

        assertError(get(LINEAGES + "/2"), Status.WORKFLOW_DEFINITION_NOT_EXIST, error.getMessage());
    }

    @Test
    void queryByCodeReportsUnexpectedError() throws Exception {
        when(service.queryWorkFlowLineageByCode(loginUser, 1L, 2L)).thenThrow(new IllegalStateException("failed"));

        assertError(get(LINEAGES + "/2"), Status.QUERY_WORKFLOW_LINEAGE_ERROR, "query workflow lineage error:failed");
    }

    @Test
    void queryListMapsPermissionErrorToLineageError() throws Exception {
        when(service.queryWorkFlowLineage(loginUser, 1L))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, "user", 1L));

        assertError(get(LINEAGES + "/list"), Status.QUERY_WORKFLOW_LINEAGE_ERROR, "query workflow lineage error");
    }

    @Test
    void queryListOmitsUnexpectedExceptionDetails() throws Exception {
        when(service.queryWorkFlowLineage(loginUser, 1L)).thenThrow(new IllegalStateException("failed"));

        assertError(get(LINEAGES + "/list"), Status.QUERY_WORKFLOW_LINEAGE_ERROR, "query workflow lineage error");
    }

    private MockHttpServletRequestBuilder verifyDelete() {
        return post(LINEAGES + "/tasks/verify-delete").param("workflowDefinitionCode", "2").param("taskCode", "3");
    }

    @Test
    void verifyDeleteReturnsNullWhenAllowed() throws Exception {
        when(service.taskDependentMsg(loginUser, 1L, 2L, 3L)).thenReturn(Optional.empty());

        mockMvc.perform(verifyDelete())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.msg").value("success"))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    void verifyDeletePreservesDependencyMessage() throws Exception {
        when(service.taskDependentMsg(loginUser, 1L, 2L, 3L)).thenReturn(Optional.of("used by child:task"));

        assertError(verifyDelete(), Status.INTERNAL_SERVER_ERROR_ARGS, "Internal Server Error: used by child:task");
    }

    @Test
    void verifyDeletePreservesServiceError() throws Exception {
        ServiceException error = new ServiceException(Status.PROJECT_NOT_FOUND, 1L);
        when(service.taskDependentMsg(loginUser, 1L, 2L, 3L)).thenThrow(error);

        assertError(verifyDelete(), Status.PROJECT_NOT_FOUND, error.getMessage());
    }

    @Test
    void verifyDeleteReportsUnexpectedError() throws Exception {
        when(service.taskDependentMsg(loginUser, 1L, 2L, 3L)).thenThrow(new IllegalStateException("failed"));

        assertError(verifyDelete(), Status.TASK_WITH_DEPENDENT_ERROR, "task used in other tasks:failed");
    }

    private MockHttpServletRequestBuilder dependentTasks() {
        return get(LINEAGES + "/query-dependent-tasks").param("workFlowCode", "2");
    }

    @Test
    void queryDependentTasksReturnsNestedArray() throws Exception {
        DependentLineageTask task = new DependentLineageTask(4294967296L, 4L, "child", 5L, "task");
        when(service.queryDependentWorkflowDefinitions(loginUser, 1L, 2L, 3L))
                .thenReturn(Collections.singletonList(task));

        mockMvc.perform(dependentTasks().param("taskCode", "3"))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data", aMapWithSize(1)))
                .andExpect(jsonPath("$.data.data").isArray())
                .andExpect(jsonPath("$.data.data[0]", aMapWithSize(5)))
                .andExpect(jsonPath("$.data.data[0].projectCode").value(4294967296L))
                .andExpect(jsonPath("$.data.data[0].workflowDefinitionCode").value(4))
                .andExpect(jsonPath("$.data.data[0].workflowDefinitionName").value("child"))
                .andExpect(jsonPath("$.data.data[0].taskDefinitionCode").value(5))
                .andExpect(jsonPath("$.data.data[0].taskDefinitionName").value("task"));
    }

    @Test
    void queryDependentTasksAcceptsMissingTaskCode() throws Exception {
        when(service.queryDependentWorkflowDefinitions(loginUser, 1L, 2L, null)).thenReturn(Collections.emptyList());

        mockMvc.perform(dependentTasks())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.data", hasSize(0)));
    }

    @Test
    void queryDependentTasksPreservesServiceError() throws Exception {
        ServiceException error = new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, "user", 1L);
        when(service.queryDependentWorkflowDefinitions(loginUser, 1L, 2L, null)).thenThrow(error);

        assertError(dependentTasks(), Status.USER_NO_OPERATION_PROJECT_PERM, error.getMessage());
    }

    @Test
    void queryDependentTasksReportsUnexpectedError() throws Exception {
        when(service.queryDependentWorkflowDefinitions(loginUser, 1L, 2L, null))
                .thenThrow(new IllegalStateException("failed"));

        assertError(dependentTasks(), Status.QUERY_WORKFLOW_LINEAGE_ERROR, "query workflow lineage error:failed");
    }

    private void assertError(MockHttpServletRequestBuilder request, Status status, String message) throws Exception {
        mockMvc.perform(request)
                .andExpect(jsonPath("$.code").value(status.getCode()))
                .andExpect(jsonPath("$.msg").value(message))
                .andExpect(jsonPath("$.data", nullValue()));
    }
}
