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

package org.apache.dolphinscheduler.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.api.dto.alert.AlertPreviewRequest;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectAuthorizationService;
import org.apache.dolphinscheduler.api.vo.AlertTemplatePreviewVO;
import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.model.Server;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.mapper.AlertPluginInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertTemplateMapper;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.extract.alert.IAlertOperator;
import org.apache.dolphinscheduler.extract.alert.request.AlertSendResponse;
import org.apache.dolphinscheduler.extract.alert.request.AlertTemplateTestSendRequest;
import org.apache.dolphinscheduler.extract.base.client.Clients;
import org.apache.dolphinscheduler.registry.api.RegistryClient;
import org.apache.dolphinscheduler.registry.api.enums.RegistryNodeType;
import org.apache.dolphinscheduler.service.alert.AlertContextBuilder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.context.ApplicationEventPublisher;

import com.fasterxml.jackson.databind.node.ObjectNode;

class AlertTemplateApiServiceTest {

    private final AlertTemplateDao templates = mock(AlertTemplateDao.class);
    private final AlertRuleDao rules = mock(AlertRuleDao.class);
    private final AlertPluginInstanceMapper instances = mock(AlertPluginInstanceMapper.class);
    private final WorkflowInstanceDao workflows = mock(WorkflowInstanceDao.class);
    private final TaskInstanceDao tasks = mock(TaskInstanceDao.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final AlertContextBuilder builder = mock(AlertContextBuilder.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final RegistryClient registry = mock(RegistryClient.class);
    private final AlertTemplateServiceImpl service =
            new AlertTemplateServiceImpl(publisher, templates, mock(AlertTemplateMapper.class), rules, instances,
                    workflows, tasks, authorization, builder, new AlertTemplateRenderer(), registry);

    private User user() {
        User user = new User();
        user.setId(1);
        user.setUserType(UserType.GENERAL_USER);
        return user;
    }

    private AlertTemplate template() {
        AlertTemplate template = new AlertTemplate();
        template.setId(1);
        template.setTemplateName("Template");
        template.setAlertType(AlertType.WORKFLOW_INSTANCE_FAILURE);
        template.setFormatType(AlertFormatType.HTML);
        template.setTitleTemplate("{{workflowInstanceName}}");
        template.setContentTemplate("<b>{{projectName}}</b>");
        template.setCreateUserId(1);
        template.setIsBuiltIn(false);
        return template;
    }

    @Test
    void builtInAndOtherUsersTemplatesAreImmutableButPubliclyReadable() {
        AlertTemplate template = template();
        template.setIsBuiltIn(true);
        when(templates.queryById(1)).thenReturn(template);
        assertSame(template, service.get(1));
        assertEquals(Status.ALERT_TEMPLATE_BUILT_IN.getCode(),
                assertThrows(ServiceException.class, () -> service.delete(user(), 1)).getCode());
        assertThrows(ServiceException.class,
                () -> service.save(user(), 1, JSONUtils.parseObject("{}", ObjectNode.class)));
        template.setIsBuiltIn(false);
        template.setCreateUserId(2);
        assertEquals(Status.USER_NO_OPERATION_PERM.getCode(),
                assertThrows(ServiceException.class, () -> service.delete(user(), 1)).getCode());
    }

    @Test
    void syntaxSizeAndServerOwnedFieldsAreValidated() {
        AlertTemplate template = template();
        when(templates.queryById(1)).thenReturn(template);
        assertEquals(Status.ALERT_TEMPLATE_INVALID.getCode(), assertThrows(ServiceException.class,
                () -> service.save(user(), 1,
                        JSONUtils.parseObject("{\"contentTemplate\":\"{{#unclosed}}\"}", ObjectNode.class))).getCode());
        assertThrows(ServiceException.class,
                () -> service.save(user(), 1, JSONUtils.parseObject("{\"createUserId\":2}", ObjectNode.class)));
    }

    @Test
    void referencedRuleOverridesAndPluginDefaultsPreventDeletion() {
        when(templates.queryById(1)).thenReturn(template());
        AlertRule rule = new AlertRule();
        rule.setChannelTemplateOverrides("{\"Email\":1}");
        when(rules.queryAll()).thenReturn(Collections.singletonList(rule));
        assertEquals(Status.ALERT_TEMPLATE_IN_USE.getCode(),
                assertThrows(ServiceException.class, () -> service.delete(user(), 1)).getCode());
        when(rules.queryAll()).thenReturn(Collections.emptyList());
        when(instances.selectCount(any())).thenReturn(1L);
        assertThrows(ServiceException.class, () -> service.delete(user(), 1));
        verify(templates, never()).deleteById(anyInt());
    }

    @Test
    void mockPreviewAndHistoricalPreviewRequireProjectViewBeforeReadingContext() {
        when(templates.queryById(1)).thenReturn(template());
        AlertPreviewRequest request = new AlertPreviewRequest();
        request.setTemplateId(1);
        assertTrue(service.preview(user(), request).getRenderedContent().contains("Example project"));
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(30);
        workflow.setProjectCode(10L);
        when(workflows.queryById(30)).thenReturn(workflow);
        request.setWorkflowInstanceId(30);
        User caller = user();
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM)).when(authorization).requirePermission(caller, 10L,
                ProjectPermission.VIEW);
        assertThrows(ServiceException.class, () -> service.preview(caller, request));
        verifyNoInteractions(builder);
        reset(authorization);
        when(builder.build(AlertType.WORKFLOW_INSTANCE_FAILURE, workflow, null))
                .thenReturn(AlertContext.builder().projectName("<real>").build());
        assertEquals("<b>&lt;real&gt;</b>", service.preview(caller, request).getRenderedContent());
        verify(authorization).requirePermission(caller, 10L, ProjectPermission.VIEW);
    }

    @Test
    void taskTemplatePreviewExposesAllNewVariablesForSamplesAndAuthorizedHistoricalInstances() {
        List<String> keys = Arrays.asList("taskDefinitionCode", "taskDefinitionName", "taskDefinitionVersion",
                "taskDefinitionDescription", "taskModifyBy", "taskInstanceName", "taskExecutionStatus",
                "taskFirstSubmitTime", "taskSubmitTime", "taskMaxRetryTimes", "taskRetryInterval", "taskWorkerGroup",
                "taskEnvironmentCode", "taskExecutorName", "taskAppLink", "taskExecutePath", "taskPid", "taskDryRun",
                "taskDuration");
        AlertTemplate template = template();
        template.setAlertType(AlertType.TASK_FAILURE);
        template.setFormatType(AlertFormatType.TEXT);
        template.setTitleTemplate("{{taskDefinitionName}} v{{taskDefinitionVersion}}");
        template.setContentTemplate(keys.stream().map(key -> key + "={{" + key + "}};")
                .collect(java.util.stream.Collectors.joining()));
        when(templates.queryById(1)).thenReturn(template);
        AlertPreviewRequest request = new AlertPreviewRequest();
        request.setTemplateId(1);
        Map<String, Object> sample = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_FAILURE).toTemplateMap();
        String mockContent = service.preview(user(), request).getRenderedContent();
        keys.forEach(key -> assertTrue(mockContent.contains(key + "=" + sample.get(key) + ";"), key));

        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(30);
        workflow.setProjectCode(10L);
        when(workflows.queryById(30)).thenReturn(workflow);
        TaskInstance task = new TaskInstance();
        task.setId(40);
        task.setWorkflowInstanceId(30);
        when(tasks.queryById(40)).thenReturn(task);
        AlertContext historical = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_FAILURE);
        historical.setTaskDefinitionName("Historical task definition");
        historical.setTaskDefinitionVersion(8);
        historical.setTaskInstanceName("Historical task instance");
        historical.setTaskExecutorName("historical runner");
        when(builder.build(AlertType.TASK_FAILURE, workflow, task)).thenReturn(historical);
        request.setWorkflowInstanceId(30);
        request.setTaskInstanceId(40);
        User caller = user();
        AlertTemplatePreviewVO preview = service.preview(caller, request);
        assertEquals("Historical task definition v8", preview.getRenderedTitle());
        Map<String, Object> actual = historical.toTemplateMap();
        keys.forEach(key -> assertTrue(preview.getRenderedContent().contains(key + "=" + actual.get(key) + ";"), key));
        verify(authorization).requirePermission(caller, 10L, ProjectPermission.VIEW);
        verify(builder).build(AlertType.TASK_FAILURE, workflow, task);
    }

    @Test
    void templateTestSendAuthorizesSelectedInstanceAndUsesCanonicalStoredParams() {
        AlertTemplateServiceImpl authorized = spy(service);
        doReturn(true).when(authorized).canOperatorPermissions(any(), any(), any(), anyString());
        AlertPluginInstance instance = new AlertPluginInstance(7, "{\"token\":\"stored\"}", "Email");
        instance.setId(8);
        when(instances.selectById(8)).thenReturn(instance);
        when(templates.queryById(1)).thenReturn(template());
        Server server = new Server();
        server.setHost("localhost");
        server.setPort(50052);
        when(registry.getServerList(RegistryNodeType.ALERT_SERVER)).thenReturn(Collections.singletonList(server));
        IAlertOperator operator = mock(IAlertOperator.class);
        Clients.JdkDynamicRpcClientProxyBuilder<IAlertOperator> proxy =
                mock(Clients.JdkDynamicRpcClientProxyBuilder.class);
        when(proxy.withHost(anyString())).thenReturn(operator);
        when(operator.sendTemplateTestAlert(any())).thenReturn(AlertSendResponse.success(Collections.emptyList()));
        try (MockedStatic<Clients> clients = mockStatic(Clients.class)) {
            clients.when(() -> Clients.withService(IAlertOperator.class)).thenReturn(proxy);
            AlertPreviewRequest request = new AlertPreviewRequest();
            request.setTemplateId(1);
            request.setPluginInstanceId(8);
            assertEquals(AlertFormatType.HTML, authorized.testSend(user(), request).getFormatType());
            ArgumentCaptor<AlertTemplateTestSendRequest> rpc =
                    ArgumentCaptor.forClass(AlertTemplateTestSendRequest.class);
            verify(authorized).canOperatorPermissions(any(), isNull(),
                    eq(org.apache.dolphinscheduler.common.enums.AuthorizationType.ALERT_PLUGIN_INSTANCE), anyString());
            verify(operator).sendTemplateTestAlert(rpc.capture());
            assertEquals(instance.getPluginInstanceParams(), rpc.getValue().getPluginInstanceParams());
            assertEquals(7, rpc.getValue().getPluginDefineId());
            assertTrue(rpc.getValue().getRenderedContent().contains("Example project"));
            assertEquals("Example project", rpc.getValue().getRawContext().get("projectName"));
            assertTrue(rpc.getValue().getRawContext().values().stream().allMatch(value -> value == null
                    || value instanceof String || value instanceof Number || value instanceof Boolean));
            WorkflowInstance workflow = new WorkflowInstance();
            workflow.setId(30);
            workflow.setProjectCode(10L);
            when(workflows.queryById(30)).thenReturn(workflow);
            AlertContext historical = AlertFieldSchemaRegistry.sampleContext(template().getAlertType());
            historical.setProjectName("Historical project");
            when(builder.build(template().getAlertType(), workflow, null)).thenReturn(historical);
            request.setWorkflowInstanceId(30);
            authorized.testSend(user(), request);
            verify(operator, org.mockito.Mockito.times(2)).sendTemplateTestAlert(rpc.capture());
            assertEquals("Historical project", rpc.getValue().getRawContext().get("projectName"));
        }
        AlertTemplateServiceImpl denied = spy(service);
        doReturn(false).when(denied).canOperatorPermissions(any(), any(), any(), anyString());
        AlertPreviewRequest request = new AlertPreviewRequest();
        request.setPluginInstanceId(8);
        assertThrows(ServiceException.class, () -> denied.testSend(user(), request));
    }

    @Test
    void cloningBuiltInCreatesAnOwnedEditableCopy() {
        AlertTemplate builtin = template();
        builtin.setIsBuiltIn(true);
        when(templates.queryById(1)).thenReturn(builtin);
        AlertTemplate copy = service.cloneTemplate(user(), 1, "My copy");
        assertEquals("My copy", copy.getTemplateName());
        assertEquals(1, copy.getCreateUserId());
        org.junit.jupiter.api.Assertions.assertFalse(copy.getIsBuiltIn());
        verify(templates).insert(copy);
    }
}
