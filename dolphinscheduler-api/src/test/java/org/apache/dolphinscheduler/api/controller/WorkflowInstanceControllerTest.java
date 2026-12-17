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
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.dto.workflowInstance.SubWorkflowInstanceDTO;
import org.apache.dolphinscheduler.api.dto.workflowInstance.WorkflowInstanceTaskListDTO;
import org.apache.dolphinscheduler.api.dto.workflowInstance.WorkflowInstanceVariablesDTO;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.WorkflowInstanceService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.api.vo.WorkflowInstanceSummaryVO;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.DagData;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskInstanceDependentDetails;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.model.WorkflowInstanceSummaryDto;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.utils.GlobalParameterUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

public class WorkflowInstanceControllerTest extends AbstractControllerTest {

    @MockBean
    private WorkflowInstanceService workflowInstanceService;

    /**
     * All properties that were present on {@link WorkflowInstance} but are
     * intentionally removed from {@link WorkflowInstanceSummaryVO} and thus from
     * the list/topN/trigger API response. This list must stay in sync with the
     * incompatible-change documentation in incompatible.md (version 3.4.3).
     */
    private static final List<String> REMOVED_RESPONSE_PROPERTIES = java.util.Arrays.asList(
            // Heavy DB-backed fields removed from the SQL projection
            "commandParam", "globalParams", "historyCmd", "varPool", "stateHistory",
            // Transient (non-DB) fields that were always null in list responses
            "stateDescList", "workflowDefinition", "dagData", "queue",
            "locations", "dependenceScheduleTimes",
            // Derived getter properties
            "cmdTypeIfComplement", "complementData");

    @Test
    public void testQueryWorkflowInstanceList() throws Exception {
        WorkflowInstanceSummaryVO dto = new WorkflowInstanceSummaryVO();
        dto.setId(1);
        dto.setName("test-workflow");
        PageInfo<WorkflowInstanceSummaryVO> pageInfo = new PageInfo<>(2, 10);
        pageInfo.setTotalList(Collections.singletonList(dto));
        pageInfo.setTotal(11);

        Mockito.when(workflowInstanceService
                .queryWorkflowInstanceList(Mockito.any(User.class), Mockito.eq(1113L), Mockito.eq(91L),
                        Mockito.eq("2019-12-15 00:00:00"), Mockito.eq("2019-12-16 00:00:00"), Mockito.eq("cxc////%"),
                        Mockito.isNull(), Mockito.eq(WorkflowExecutionStatus.SUCCESS), Mockito.eq("192.168.1.13"),
                        Mockito.eq(2), Mockito.eq(10)))
                .thenReturn(pageInfo);

        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("workflowDefinitionCode", "91");
        paramsMap.add("searchVal", "cxc%");
        paramsMap.add("stateType", WorkflowExecutionStatus.SUCCESS.name());
        paramsMap.add("host", "192.168.1.13");
        paramsMap.add("startDate", "2019-12-15 00:00:00");
        paramsMap.add("endDate", "2019-12-16 00:00:00");
        paramsMap.add("pageNo", "2");
        paramsMap.add("pageSize", "10");

        MvcResult mvcResult = mockMvc.perform(get("/projects/1113/workflow-instances")
                .header("sessionId", sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.data.total").value(11))
                .andExpect(jsonPath("$.data.currentPage").value(2))
                .andExpect(jsonPath("$.data.pageNo").value(10))
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.totalList[0].id").value(1))
                .andExpect(jsonPath("$.data.totalList[0].name").value("test-workflow"))
                .andReturn();
        String responseBody = mvcResult.getResponse().getContentAsString();
        Result result = JSONUtils.parseObject(responseBody, Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());

        // Parse the JSON tree and navigate to the DTO object in the response
        com.fasterxml.jackson.databind.node.ObjectNode root = JSONUtils.parseObject(responseBody);
        com.fasterxml.jackson.databind.JsonNode dtoNode =
                root.path("data").path("totalList").path(0);
        Assertions.assertTrue(dtoNode.isObject(),
                "Response data.totalList[0] should be a JSON object (the DTO)");
        java.util.Set<String> jsonKeys = new java.util.HashSet<>();
        dtoNode.fieldNames().forEachRemaining(jsonKeys::add);

        // Verify that none of the removed properties appear in the serialized response
        for (String removed : REMOVED_RESPONSE_PROPERTIES) {
            Assertions.assertFalse(jsonKeys.contains(removed),
                    "List endpoint response JSON should not contain key '" + removed
                            + "' — it is removed from WorkflowInstanceSummaryVO");
        }

        // Positive assertion: verify all expected DTO fields are present in the response.
        // This catches accidental omission of fields that should be retained.
        java.util.Set<String> expectedKeys = new java.util.HashSet<>(java.util.Arrays.asList(
                "id", "name", "workflowDefinitionCode", "workflowDefinitionVersion",
                "projectCode", "state", "recovery", "startTime", "endTime",
                "runTimes", "host", "commandType", "taskDependType",
                "maxTryTimes", "failureStrategy", "warningType", "warningGroupId",
                "scheduleTime", "commandStartTime",
                "isSubWorkflow", "executorId", "workflowInstancePriority",
                "workerGroup", "environmentCode", "timeout", "tenantCode",
                "dryRun", "nextWorkflowInstanceId", "restartTime", "duration",
                "executorName"));
        for (String expected : expectedKeys) {
            Assertions.assertTrue(jsonKeys.contains(expected),
                    "List endpoint response JSON should contain key '" + expected
                            + "' — it is a required DTO field");
        }
    }

    @Test
    public void testQueryWorkflowInstanceListRejectsInvalidPageNo() throws Exception {
        mockMvc.perform(get("/projects/1113/workflow-instances")
                .header(SESSION_ID, sessionId)
                .param("pageNo", "0")
                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));

        Mockito.verifyNoInteractions(workflowInstanceService);
    }

    @Test
    public void testQueryWorkflowInstanceListRejectsUserWithoutViewPermission() throws Exception {
        Mockito.when(workflowInstanceService.queryWorkflowInstanceList(
                Mockito.any(User.class), Mockito.eq(1113L), Mockito.eq(0L), Mockito.isNull(), Mockito.isNull(),
                Mockito.isNull(), Mockito.isNull(), Mockito.isNull(), Mockito.isNull(),
                Mockito.eq(1), Mockito.eq(10)))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), 1113L));

        mockMvc.perform(get("/projects/1113/workflow-instances")
                .header(SESSION_ID, sessionId)
                .param("pageNo", "1")
                .param("pageSize", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()));
    }

    @Test
    public void testQueryTaskListByWorkflowInstanceId() throws Exception {
        Mockito
                .when(workflowInstanceService.queryTaskListByWorkflowInstanceId(Mockito.any(), Mockito.anyLong(),
                        Mockito.any()))
                .thenThrow(new ServiceException(Status.PROJECT_NOT_FOUND));

        MvcResult mvcResult = mockMvc
                .perform(get("/projects/{projectCode}/workflow-instances/{id}/tasks", "1113", "123")
                        .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.PROJECT_NOT_FOUND.getCode(), result.getCode().intValue());
    }

    @Test
    public void testQueryTaskListByWorkflowInstanceIdMasksSensitiveTaskParams() throws Exception {
        TaskInstanceDependentDetails taskInstance = new TaskInstanceDependentDetails();
        taskInstance.setTaskParams(sensitiveTaskParams());
        WorkflowInstanceTaskListDTO dto = new WorkflowInstanceTaskListDTO("SUCCESS",
                Collections.singletonList(taskInstance));
        Mockito.when(workflowInstanceService.queryTaskListByWorkflowInstanceId(Mockito.any(), Mockito.anyLong(),
                Mockito.any()))
                .thenReturn(dto);

        MvcResult mvcResult = mockMvc
                .perform(get("/projects/{projectCode}/workflow-instances/{id}/tasks", "1113", "123")
                        .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        String responseBody = mvcResult.getResponse().getContentAsString();
        Result result = JSONUtils.parseObject(responseBody, Result.class);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        com.fasterxml.jackson.databind.node.ObjectNode root = JSONUtils.parseObject(responseBody);
        String taskParams = root.path("data").path("taskList").path(0).path("taskParams").toString();
        Assertions.assertTrue(taskParams.contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(taskParams.contains("abc"));
        Assertions.assertTrue(taskInstance.getTaskParams().contains("abc"));
    }

    @Test
    public void testUpdateWorkflowInstance() throws Exception {
        WorkflowDefinition mockResult = new WorkflowDefinition();
        mockResult.setGlobalParams(sensitiveGlobalParams());
        Mockito.when(workflowInstanceService
                .updateWorkflowInstance(Mockito.any(), Mockito.anyLong(), Mockito.anyInt(), Mockito.anyString(),
                        Mockito.anyString(), Mockito.anyString(), Mockito.anyBoolean(), Mockito.anyString(),
                        Mockito.anyString(), Mockito.anyInt()))
                .thenReturn(mockResult);

        String json =
                "[{\"name\":\"\",\"pre_task_code\":0,\"pre_task_version\":0,\"post_task_code\":123456789,\"post_task_version\":1,"
                        + "\"condition_type\":0,\"condition_params\":\"{}\"},{\"name\":\"\",\"pre_task_code\":123456789,\"pre_task_version\":1,"
                        + "\"post_task_code\":123451234,\"post_task_version\":1,\"condition_type\":0,\"condition_params\":\"{}\"}]";

        String locations = "{\"tasks-36196\":{\"name\":\"ssh_test1\",\"targetarr\":\"\",\"x\":141,\"y\":70}}";

        MultiValueMap<String, String> paramsMap = new LinkedMultiValueMap<>();
        paramsMap.add("taskRelationJson", json);
        paramsMap.add("taskDefinitionJson", "");
        paramsMap.add("workflowInstanceId", "91");
        paramsMap.add("scheduleTime", "2019-12-15 00:00:00");
        paramsMap.add("syncDefine", "false");
        paramsMap.add("locations", locations);
        paramsMap.add("tenantCode", "123");

        MvcResult mvcResult = mockMvc.perform(put("/projects/{projectCode}/workflow-instances/{id}", "1113", "123")
                .header("sessionId", sessionId)
                .params(paramsMap))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        com.fasterxml.jackson.databind.node.ObjectNode updateRoot =
                JSONUtils.parseObject(mvcResult.getResponse().getContentAsString());
        String maskedGlobalParams = updateRoot.path("data").path("globalParams").asText();
        Assertions.assertTrue(maskedGlobalParams.contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(maskedGlobalParams.contains("Secret123"));
        Assertions.assertTrue(mockResult.getGlobalParams().contains("Secret123"));
    }

    @Test
    public void testQueryWorkflowInstanceById() throws Exception {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setGlobalParams(sensitiveGlobalParams());
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setTaskParams(sensitiveTaskParams());
        workflowInstance.setDagData(new DagData(new WorkflowDefinition(), Collections.emptyList(),
                Collections.singletonList(taskDefinition)));
        Mockito.when(
                workflowInstanceService.queryWorkflowInstanceById(Mockito.any(), Mockito.anyLong(), Mockito.anyInt()))
                .thenReturn(workflowInstance);
        MvcResult mvcResult = mockMvc.perform(get("/projects/{projectCode}/workflow-instances/{id}", "1113", "123")
                .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        com.fasterxml.jackson.databind.node.ObjectNode instanceRoot =
                JSONUtils.parseObject(mvcResult.getResponse().getContentAsString());
        String maskedPayload = instanceRoot.path("data").toString();
        Assertions.assertTrue(maskedPayload.contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(maskedPayload.contains("Secret123"));
        Assertions.assertFalse(maskedPayload.contains("\"abc\""));
        Assertions.assertTrue(workflowInstance.getGlobalParams().contains("Secret123"));
        Assertions.assertTrue(taskDefinition.getTaskParams().contains("abc"));
    }

    @Test
    public void testQuerySubWorkflowInstanceIncludesActualProjectCode() throws Exception {
        SubWorkflowInstanceDTO child = new SubWorkflowInstanceDTO(1204, 4294967296L);
        Mockito.when(workflowInstanceService.querySubWorkflowInstanceByTaskId(Mockito.any(), Mockito.eq(1113L),
                Mockito.eq(1203))).thenReturn(child);

        mockMvc.perform(get("/projects/1113/workflow-instances/query-sub-by-parent")
                .header(SESSION_ID, sessionId).param("taskId", "1203"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data", aMapWithSize(2)))
                .andExpect(jsonPath("$.data.subWorkflowInstanceId").isNumber())
                .andExpect(jsonPath("$.data.subWorkflowInstanceId").value(1204))
                .andExpect(jsonPath("$.data.projectCode").isNumber())
                .andExpect(jsonPath("$.data.projectCode").value(4294967296L));
    }

    @Test
    public void testQuerySubWorkflowInstanceByTaskId() throws Exception {
        ServiceException error = new ServiceException(Status.TASK_INSTANCE_NOT_EXISTS, 1203);
        Mockito.when(workflowInstanceService.querySubWorkflowInstanceByTaskId(Mockito.any(), Mockito.eq(1113L),
                Mockito.eq(1203))).thenThrow(error);

        mockMvc.perform(get("/projects/1113/workflow-instances/query-sub-by-parent")
                .header(SESSION_ID, sessionId).param("taskId", "1203"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value(Status.TASK_INSTANCE_NOT_EXISTS.getCode()))
                .andExpect(jsonPath("$.msg").value(error.getMessage()))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    public void testQuerySubWorkflowInstanceUnexpectedError() throws Exception {
        Mockito.when(workflowInstanceService.querySubWorkflowInstanceByTaskId(Mockito.any(), Mockito.eq(1113L),
                Mockito.eq(1203))).thenThrow(new IllegalStateException("lookup failed"));

        mockMvc.perform(get("/projects/1113/workflow-instances/query-sub-by-parent")
                .header(SESSION_ID, sessionId).header("language", "en_US").param("taskId", "1203"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code")
                        .value(Status.QUERY_SUB_WORKFLOW_INSTANCE_DETAIL_INFO_BY_TASK_ID_ERROR.getCode()))
                .andExpect(jsonPath("$.msg")
                        .value("query sub workflow instance detail info by task id error:lookup failed"))
                .andExpect(jsonPath("$.data", nullValue()));
    }

    @Test
    public void testQueryParentInstanceBySubId() throws Exception {
        Mockito.when(
                workflowInstanceService.queryParentInstanceBySubId(Mockito.any(), Mockito.anyLong(), Mockito.anyInt()))
                .thenThrow(new ServiceException(Status.WORKFLOW_INSTANCE_NOT_SUB_WORKFLOW_INSTANCE));

        MvcResult mvcResult = mockMvc
                .perform(get("/projects/{projectCode}/workflow-instances/query-parent-by-sub", "1113")
                        .header(SESSION_ID, sessionId)
                        .param("subId", "1204"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.WORKFLOW_INSTANCE_NOT_SUB_WORKFLOW_INSTANCE.getCode(),
                result.getCode().intValue());
    }

    @Test
    public void testViewVariables() throws Exception {
        Map<String, Object> localParam = new LinkedHashMap<>();
        localParam.put(TaskConstants.LOCAL_PARAMS_LIST, Collections.singletonList(sensitive("token", "abc")));
        WorkflowInstanceVariablesDTO mockResult =
                new WorkflowInstanceVariablesDTO(Collections.singletonList(sensitive("pwd", "Secret123")),
                        Collections.singletonMap("shell-1", localParam));
        Mockito.when(workflowInstanceService.viewVariables(Mockito.any(), Mockito.eq(1113L), Mockito.eq(123)))
                .thenReturn(mockResult);
        MvcResult mvcResult = mockMvc
                .perform(get("/projects/{projectCode}/workflow-instances/{id}/view-variables", "1113", "123")
                        .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        com.fasterxml.jackson.databind.node.ObjectNode variablesRoot =
                JSONUtils.parseObject(mvcResult.getResponse().getContentAsString());
        Assertions.assertEquals(TaskConstants.SENSITIVE_DATA_MASK,
                variablesRoot.path("data").path("globalParams").path(0).path("value").asText());
        Assertions.assertEquals("Secret123", mockResult.getGlobalParams().get(0).getValue());
        Assertions.assertEquals(TaskConstants.SENSITIVE_DATA_MASK,
                variablesRoot.path("data").path("localParams").path("shell-1")
                        .path(TaskConstants.LOCAL_PARAMS_LIST).path(0).path("value").asText());
    }

    @Test
    public void testDeleteWorkflowInstanceById() throws Exception {
        Mockito.doNothing().when(workflowInstanceService).deleteWorkflowInstanceById(Mockito.any(), Mockito.anyInt());

        MvcResult mvcResult = mockMvc.perform(delete("/projects/{projectCode}/workflow-instances/{id}", "1113", "123")
                .header(SESSION_ID, sessionId))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
    }

    @Test
    public void testBatchDeleteWorkflowInstanceByIds() throws Exception {
        Mockito.doNothing().when(workflowInstanceService).deleteWorkflowInstanceById(Mockito.any(), Mockito.anyInt());
        MvcResult mvcResult = mockMvc.perform(post("/projects/{projectCode}/workflow-instances/batch-delete", "1113")
                .header(SESSION_ID, sessionId)
                .param("workflowInstanceIds", "1205,1206"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();

        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
    }

    @Test
    public void queryWorkflowInstancesByTriggerCode() throws Exception {
        Mockito.when(workflowInstanceService
                .queryByTriggerCode(Mockito.any(), Mockito.anyLong(), Mockito.anyLong()))
                .thenReturn(new ArrayList<>());

        MvcResult mvcResult = mockMvc.perform(get("/projects/1113/workflow-instances/trigger")
                .header("sessionId", sessionId)
                .param("triggerCode", "12051206"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andReturn();
        Result result = JSONUtils.parseObject(mvcResult.getResponse().getContentAsString(), Result.class);
        Assertions.assertNotNull(result);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
    }

    @Test
    public void testWorkflowInstanceSummaryVO_omitsRemovedProperties() {
        // Verify via reflection that WorkflowInstanceSummaryVO does NOT declare
        // the 5 heavy DB-backed fields removed from the list API response contract.
        List<String> heavyFields = java.util.Arrays.asList(
                "commandParam", "globalParams", "historyCmd", "varPool", "stateHistory");
        for (String field : heavyFields) {
            Assertions.assertThrows(NoSuchFieldException.class,
                    () -> WorkflowInstanceSummaryVO.class.getDeclaredField(field),
                    "WorkflowInstanceSummaryVO should NOT declare field '" + field
                            + "' — it was intentionally removed from the list API response contract");
        }
    }

    @Test
    public void testWorkflowInstanceSummaryVO_includesRequiredFields() {
        // Verify that all fields present in listSql are also declared in the DTO.
        List<String> requiredFields = java.util.Arrays.asList(
                "id", "name", "workflowDefinitionCode", "workflowDefinitionVersion",
                "projectCode", "state", "recovery", "startTime", "endTime",
                "runTimes", "host", "commandType", "taskDependType",
                "maxTryTimes", "failureStrategy", "warningType", "warningGroupId",
                "scheduleTime", "commandStartTime",
                "isSubWorkflow", "executorId", "workflowInstancePriority",
                "workerGroup", "environmentCode", "timeout", "tenantCode",
                "dryRun", "nextWorkflowInstanceId", "restartTime", "duration",
                "executorName");
        for (String field : requiredFields) {
            Assertions.assertDoesNotThrow(() -> WorkflowInstanceSummaryVO.class.getDeclaredField(field),
                    "WorkflowInstanceSummaryVO should declare field '" + field
                            + "' — it must be present in the list API response contract");
        }
    }

    @Test
    public void testFromSummaryDto_MapsAllFields() {
        WorkflowInstanceSummaryDto dto = new WorkflowInstanceSummaryDto();
        dto.setId(1);
        dto.setName("test-workflow");
        dto.setWorkflowDefinitionCode(123456L);
        dto.setWorkflowDefinitionVersion(1);
        dto.setProjectCode(789L);
        dto.setState(WorkflowExecutionStatus.SUCCESS);
        dto.setExecutorName("admin");
        dto.setDuration("1h 2m");

        WorkflowInstanceSummaryVO result = WorkflowInstanceSummaryVO.fromSummaryDto(dto);

        Assertions.assertEquals(1, result.getId());
        Assertions.assertEquals("test-workflow", result.getName());
        Assertions.assertEquals(123456L, result.getWorkflowDefinitionCode());
        Assertions.assertEquals(WorkflowExecutionStatus.SUCCESS, result.getState());
        Assertions.assertEquals("admin", result.getExecutorName());
        Assertions.assertEquals("1h 2m", result.getDuration());
    }

    private static String sensitiveGlobalParams() {
        return GlobalParameterUtils.serializeGlobalParameter(Collections.singletonList(sensitive("pwd", "Secret123")));
    }

    private static String sensitiveTaskParams() {
        return "{\"localParams\":[{\"prop\":\"token\",\"direct\":\"IN\",\"type\":\"VARCHAR\","
                + "\"value\":\"abc\",\"sensitive\":true}]}";
    }

    private static Property sensitive(String prop, String value) {
        return Property.builder()
                .prop(prop)
                .direct(Direct.IN)
                .type(DataType.VARCHAR)
                .value(value)
                .sensitive(true)
                .build();
    }
}
