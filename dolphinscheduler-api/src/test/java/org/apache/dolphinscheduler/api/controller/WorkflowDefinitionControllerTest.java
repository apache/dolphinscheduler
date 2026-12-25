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

import static org.mockito.Mockito.doNothing;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.dto.treeview.TreeViewDto;
import org.apache.dolphinscheduler.api.dto.workflow.WorkflowDefinitionVariablesDTO;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.impl.WorkflowDefinitionServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.api.vo.WorkflowDefinitionCopyVO;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionTypeEnum;
import org.apache.dolphinscheduler.dao.entity.DagData;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.utils.GlobalParameterUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
public class WorkflowDefinitionControllerTest {

    @InjectMocks
    private WorkflowDefinitionController workflowDefinitionController;

    @Mock
    private WorkflowDefinitionServiceImpl processDefinitionService;

    protected User user;

    @BeforeEach
    public void before() {
        User loginUser = new User();
        loginUser.setId(1);
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("admin");
        user = loginUser;
    }

    @Test
    public void testCreateWorkflowDefinition() {
        long projectCode = 1L;
        String name = "dag_test";
        String description = "desc test";
        String globalParams = "[]";
        String locations = "[]";
        int timeout = 0;
        String relationJson = "[]";
        String taskDefinitionJson = "[]";

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setName(name);
        workflowDefinition.setGlobalParams(sensitiveGlobalParams());

        Mockito.when(processDefinitionService.createWorkflowDefinition(user, projectCode, name, description,
                globalParams, locations, timeout, relationJson, taskDefinitionJson, "",
                WorkflowExecutionTypeEnum.PARALLEL))
                .thenReturn(workflowDefinition);

        Result<WorkflowDefinition> response = workflowDefinitionController.createWorkflowDefinition(user, projectCode,
                name, description, globalParams, locations, timeout, relationJson, taskDefinitionJson, "",
                WorkflowExecutionTypeEnum.PARALLEL);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
        assertMaskedAndOriginalUnchanged(workflowDefinition.getGlobalParams(),
                response.getData().getGlobalParams());
    }

    @Test
    public void testVerifyWorkflowDefinitionName() {
        long projectCode = 1L;
        String name = "dag_test";

        Mockito.doThrow(new ServiceException(Status.WORKFLOW_DEFINITION_NAME_EXIST, name))
                .when(processDefinitionService).verifyWorkflowDefinitionName(user, projectCode, name, 0);

        Assertions.assertThrows(ServiceException.class,
                () -> workflowDefinitionController.verifyWorkflowDefinitionName(user, projectCode, name, 0));
    }

    @Test
    public void updateWorkflowDefinition() {
        String relationJson = "[]";
        String taskDefinitionJson = "[]";
        String locations = "{}";
        long projectCode = 1L;
        String name = "dag_test";
        String description = "desc test";
        String globalParams = "[]";
        int timeout = 0;
        long code = 123L;

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(code);
        workflowDefinition.setGlobalParams(sensitiveGlobalParams());

        Mockito.when(processDefinitionService.updateWorkflowDefinition(user, projectCode, name, code, description,
                globalParams, locations, timeout, relationJson, taskDefinitionJson,
                WorkflowExecutionTypeEnum.PARALLEL)).thenReturn(workflowDefinition);

        Result<WorkflowDefinition> response = workflowDefinitionController.updateWorkflowDefinition(user, projectCode,
                name, code, description, globalParams, locations, timeout, relationJson, taskDefinitionJson,
                WorkflowExecutionTypeEnum.PARALLEL, ReleaseState.OFFLINE);
        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
        assertMaskedAndOriginalUnchanged(workflowDefinition.getGlobalParams(),
                response.getData().getGlobalParams());
    }

    @Test
    public void testReleaseWorkflowDefinition() {
        long projectCode = 1L;
        long id = 1L;

        doNothing().when(processDefinitionService)
                .offlineWorkflowDefinition(user, projectCode, id);
        Result<Boolean> response =
                workflowDefinitionController.releaseWorkflowDefinition(user, projectCode, id, ReleaseState.OFFLINE);
        Assertions.assertTrue(response != null && response.isSuccess());
    }

    @Test
    public void testQueryWorkflowDefinitionByCode() {
        long projectCode = 1L;
        long code = 1L;

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(code);
        workflowDefinition.setGlobalParams(sensitiveGlobalParams());
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setTaskParams(sensitiveTaskParams());
        DagData dagData = new DagData(workflowDefinition, Collections.emptyList(),
                Collections.singletonList(taskDefinition));

        Mockito.when(processDefinitionService.queryWorkflowDefinitionByCode(user, projectCode, code))
                .thenReturn(dagData);
        Result<DagData> response = workflowDefinitionController.queryWorkflowDefinitionByCode(user, projectCode, code);

        Assertions.assertEquals(Status.SUCCESS.getCode(), response.getCode().intValue());
        assertMaskedAndOriginalUnchanged(workflowDefinition.getGlobalParams(),
                response.getData().getWorkflowDefinition().getGlobalParams());
        assertMaskedAndOriginalUnchanged(taskDefinition.getTaskParams(),
                response.getData().getTaskDefinitionList().get(0).getTaskParams());
    }

    @Test
    public void testQueryWorkflowDefinitionByVersionMasksSensitiveParameters() {
        long projectCode = 1L;
        long code = 1L;
        int version = 2;
        WorkflowDefinitionLog definition = new WorkflowDefinitionLog();
        definition.setCode(code);
        definition.setVersion(version);
        definition.setGlobalParams(sensitiveGlobalParams());
        TaskDefinition task = new TaskDefinition();
        task.setTaskParams(sensitiveTaskParams());
        DagData dagData = new DagData(definition, Collections.emptyList(), Collections.singletonList(task));
        Mockito.when(processDefinitionService.queryWorkflowDefinitionByVersion(user, projectCode, code, version))
                .thenReturn(dagData);

        Result<DagData> response =
                workflowDefinitionController.queryWorkflowDefinitionByVersion(user, projectCode, code, version);

        Assertions.assertTrue(response.isSuccess());
        Assertions.assertEquals(version, response.getData().getWorkflowDefinition().getVersion());
        assertMaskedAndOriginalUnchanged(definition.getGlobalParams(),
                response.getData().getWorkflowDefinition().getGlobalParams());
        assertMaskedAndOriginalUnchanged(task.getTaskParams(),
                response.getData().getTaskDefinitionList().get(0).getTaskParams());
    }

    @Test
    public void testBatchCopyWorkflowDefinition() {
        long projectCode = 1L;
        long targetProjectCode = 2L;
        long targetWorkflowDefinitionCode = 3L;
        String code = "1";
        List<WorkflowDefinitionCopyVO> copyResponses = Collections.singletonList(
                new WorkflowDefinitionCopyVO(targetProjectCode, targetWorkflowDefinitionCode));

        Mockito.when(processDefinitionService.batchCopyWorkflowDefinition(user, projectCode, code, targetProjectCode))
                .thenReturn(copyResponses);
        Result<List<WorkflowDefinitionCopyVO>> response =
                workflowDefinitionController.copyWorkflowDefinition(user, projectCode, code, targetProjectCode);

        Assertions.assertTrue(response.isSuccess());
        Assertions.assertEquals(copyResponses, response.getData());
    }

    @Test
    public void testQueryWorkflowDefinitionList() {
        long projectCode = 1L;

        Mockito.when(processDefinitionService.queryWorkflowDefinitionList(user, projectCode))
                .thenReturn(Collections.emptyList());
        Result<List<DagData>> response = workflowDefinitionController.queryWorkflowDefinitionList(user, projectCode);

        Assertions.assertTrue(response != null && response.isSuccess());
    }

    public List<WorkflowDefinition> getDefinitionList() {
        List<WorkflowDefinition> resourceList = new ArrayList<>();
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setName("dag_test");
        workflowDefinition.setId(1);
        resourceList.add(workflowDefinition);
        return resourceList;
    }

    @Test
    public void testDeleteWorkflowDefinitionByCode() {
        long projectCode = 1L;
        long code = 1L;
        Assertions.assertDoesNotThrow(
                () -> workflowDefinitionController.deleteWorkflowDefinitionByCode(user, projectCode, code));
    }

    @Test
    public void testGetNodeListByDefinitionId() {
        long projectCode = 1L;
        Long code = 1L;

        Mockito.when(processDefinitionService.getTaskNodeListByDefinitionCode(user, projectCode, code))
                .thenReturn(Collections.emptyList());
        Result response = workflowDefinitionController.getNodeListByDefinitionCode(user, projectCode, code);

        Assertions.assertTrue(response != null && response.isSuccess());
    }

    @Test
    public void testGetNodeListByDefinitionIdList() {
        long projectCode = 1L;
        String codeList = "1,2,3";

        Mockito.when(processDefinitionService.getNodeListMapByDefinitionCodes(user, projectCode, codeList))
                .thenReturn(new HashMap<>());
        Result response = workflowDefinitionController.getNodeListMapByDefinitionCodes(user, projectCode, codeList);

        Assertions.assertTrue(response != null && response.isSuccess());
    }

    @Test
    public void testQueryProcessDefinitionAllByProjectId() {
        long projectCode = 1L;

        Mockito.when(processDefinitionService.queryAllWorkflowDefinitionByProjectCode(user, projectCode))
                .thenReturn(Collections.emptyList());
        Result response = workflowDefinitionController.queryAllWorkflowDefinitionByProjectCode(user, projectCode);

        Assertions.assertTrue(response != null && response.isSuccess());
    }

    @Test
    public void testViewTree() throws Exception {
        long projectCode = 1L;
        int processId = 1;
        int limit = 2;
        User user = new User();

        Mockito.when(processDefinitionService.viewTree(user, projectCode, processId, limit))
                .thenReturn(new TreeViewDto());
        Result response = workflowDefinitionController.viewTree(user, projectCode, processId, limit);

        Assertions.assertTrue(response != null && response.isSuccess());
    }

    @Test
    public void testQueryWorkflowDefinitionListPaging() {
        long projectCode = 1L;
        int pageNo = 1;
        int pageSize = 10;
        String searchVal = "";
        int userId = 1;

        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setGlobalParams(sensitiveGlobalParams());
        PageInfo<WorkflowDefinition> pageInfo = new PageInfo<>(1, 10);
        pageInfo.setTotalList(Collections.singletonList(workflowDefinition));

        Mockito.when(
                processDefinitionService.queryWorkflowDefinitionListPaging(user, projectCode, searchVal, "", userId,
                        pageNo, pageSize, null, null))
                .thenReturn(pageInfo);
        Result<PageInfo<WorkflowDefinition>> response = workflowDefinitionController
                .queryWorkflowDefinitionListPaging(user, projectCode, searchVal, "", userId, pageNo, pageSize,
                        null, null);

        Assertions.assertTrue(response != null && response.isSuccess());
        assertMaskedAndOriginalUnchanged(workflowDefinition.getGlobalParams(),
                response.getData().getTotalList().get(0).getGlobalParams());
    }

    @Test
    public void testQueryWorkflowDefinitionVersions() {

        long projectCode = 1L;
        WorkflowDefinitionLog workflowDefinitionLog = new WorkflowDefinitionLog();
        workflowDefinitionLog.setGlobalParams(sensitiveGlobalParams());
        PageInfo<WorkflowDefinitionLog> pageInfo = new PageInfo<>(1, 10);
        pageInfo.setTotalList(Collections.singletonList(workflowDefinitionLog));
        pageInfo.setTotal(21);
        workflowDefinitionLog.setOperator(42);
        Mockito.when(processDefinitionService.queryWorkflowDefinitionVersions(
                user, projectCode, 1, 10, 1))
                .thenReturn(pageInfo);
        Result<PageInfo<WorkflowDefinitionLog>> result = workflowDefinitionController.queryWorkflowDefinitionVersions(
                user, projectCode, 1, 10, 1);

        Assertions.assertEquals(Status.SUCCESS.getCode(), (int) result.getCode());
        Assertions.assertEquals(Status.SUCCESS.getMsg(), result.getMsg());
        PageInfo<WorkflowDefinitionLog> maskedPage = result.getData();
        Assertions.assertEquals(21, maskedPage.getTotal());
        Assertions.assertEquals(3, maskedPage.getTotalPage());
        Assertions.assertEquals(42, maskedPage.getTotalList().get(0).getOperator());
        assertMaskedAndOriginalUnchanged(workflowDefinitionLog.getGlobalParams(),
                maskedPage.getTotalList().get(0).getGlobalParams());
    }

    private MockHttpServletRequestBuilder queryWorkflowDefinitionVersionsRequest(int pageNo, int pageSize) {
        return get("/projects/1/workflow-definition/2/versions")
                .accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, user)
                .param("pageNo", String.valueOf(pageNo))
                .param("pageSize", String.valueOf(pageSize));
    }

    @Test
    public void testQueryWorkflowDefinitionVersionsInvalidPagination() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(workflowDefinitionController)
                .setControllerAdvice(new ApiExceptionHandler()).build();

        mvc.perform(queryWorkflowDefinitionVersionsRequest(0, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        mvc.perform(queryWorkflowDefinitionVersionsRequest(1, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode()));
        Mockito.verifyNoInteractions(processDefinitionService);
    }

    @Test
    public void testQueryWorkflowDefinitionVersionsResponses() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(workflowDefinitionController)
                .setControllerAdvice(new ApiExceptionHandler()).build();
        Mockito.when(processDefinitionService.queryWorkflowDefinitionVersions(user, 1L, 1, 10, 2L))
                .thenReturn(new PageInfo<>(1, 10))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), 1L))
                .thenThrow(new IllegalStateException("query failed"));

        mvc.perform(queryWorkflowDefinitionVersionsRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.total").value(0))
                .andExpect(jsonPath("$.data.totalList").isEmpty())
                .andExpect(jsonPath("$.data.pageSize").value(10))
                .andExpect(jsonPath("$.data.currentPage").value(1));
        mvc.perform(queryWorkflowDefinitionVersionsRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()));
        mvc.perform(queryWorkflowDefinitionVersionsRequest(1, 10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.QUERY_WORKFLOW_DEFINITION_VERSIONS_ERROR.getCode()));
    }

    @Test
    public void testSwitchWorkflowDefinitionVersion() {
        long projectCode = 1L;
        doNothing().when(processDefinitionService).switchWorkflowDefinitionVersion(user, projectCode, 1, 10);
        Result result = workflowDefinitionController.switchWorkflowDefinitionVersion(user, projectCode, 1, 10);

        Assertions.assertEquals(Status.SUCCESS.getCode(), (int) result.getCode());
    }

    @Test
    public void testDeleteWorkflowDefinitionVersion() {
        long projectCode = 1L;
        long workflowCode = 1L;
        int workflowVersion = 10;
        doNothing().when(processDefinitionService).deleteWorkflowDefinitionVersion(user, projectCode, workflowCode,
                workflowVersion);
        workflowDefinitionController.deleteWorkflowDefinitionVersion(user, projectCode, workflowCode, workflowVersion);
    }

    @Test
    public void testViewVariables() {
        long projectCode = 1L;

        Map<String, Object> localParam = new LinkedHashMap<>();
        localParam.put(TaskConstants.LOCAL_PARAMS_LIST, Collections.singletonList(sensitive("token", "abc")));
        WorkflowDefinitionVariablesDTO variables = new WorkflowDefinitionVariablesDTO(
                Collections.singletonList(sensitive("pwd", "Secret123")),
                Collections.singletonMap("shell-1", localParam));
        Mockito.when(processDefinitionService.viewVariables(user, projectCode, 1L))
                .thenReturn(variables);

        Result result = workflowDefinitionController.viewVariables(user, projectCode, 1L);

        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode().intValue());
        WorkflowDefinitionVariablesDTO masked = (WorkflowDefinitionVariablesDTO) result.getData();
        Assertions.assertEquals(TaskConstants.SENSITIVE_DATA_MASK, masked.getGlobalParams().get(0).getValue());
        Assertions.assertEquals("Secret123", variables.getGlobalParams().get(0).getValue());
        @SuppressWarnings("unchecked")
        List<Property> maskedLocalParams =
                (List<Property>) masked.getLocalParams().get("shell-1").get(TaskConstants.LOCAL_PARAMS_LIST);
        Assertions.assertEquals(TaskConstants.SENSITIVE_DATA_MASK, maskedLocalParams.get(0).getValue());
        @SuppressWarnings("unchecked")
        List<Property> originalLocalParams =
                (List<Property>) variables.getLocalParams().get("shell-1").get(TaskConstants.LOCAL_PARAMS_LIST);
        Assertions.assertEquals("abc", originalLocalParams.get(0).getValue());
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

    private static void assertMaskedAndOriginalUnchanged(String original, String masked) {
        Assertions.assertTrue(original.contains("Secret123") || original.contains("\"abc\""));
        Assertions.assertFalse(original.contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertTrue(masked.contains(TaskConstants.SENSITIVE_DATA_MASK));
        Assertions.assertFalse(masked.contains("Secret123"));
        Assertions.assertFalse(masked.contains("\"abc\""));
    }

}
