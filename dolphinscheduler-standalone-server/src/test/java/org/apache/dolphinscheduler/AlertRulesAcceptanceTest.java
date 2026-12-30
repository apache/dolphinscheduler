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

package org.apache.dolphinscheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertInfo;
import org.apache.dolphinscheduler.alert.config.AlertConfig;
import org.apache.dolphinscheduler.alert.plugin.AlertPluginManager;
import org.apache.dolphinscheduler.alert.service.AlertSender;
import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.api.audit.ProjectAuthorizationAuditLogger;
import org.apache.dolphinscheduler.api.dto.alert.AlertPreviewRequest;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ResourceAdminService;
import org.apache.dolphinscheduler.api.service.WorkerGroupService;
import org.apache.dolphinscheduler.api.service.impl.AlertRuleServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.AlertTemplateServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectAlertGroupServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectAuthorizationServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectResourceAuthorizationServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.PluginType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.DaoConfiguration;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertSendStatus;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.PluginDefine;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.mapper.AlertGroupMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertPluginInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertRuleMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertSendStatusMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertTemplateMapper;
import org.apache.dolphinscheduler.dao.mapper.PluginDefineMapper;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.dao.repository.DataSourceDao;
import org.apache.dolphinscheduler.dao.repository.IEnvironmentDao;
import org.apache.dolphinscheduler.dao.repository.K8sNamespaceDao;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserPermissionDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.TaskGroupDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;
import org.apache.dolphinscheduler.dao.repository.WorkerGroupDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.plugin.alert.http.HttpAlertChannel;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.registry.api.RegistryClient;
import org.apache.dolphinscheduler.service.alert.AlertContextBuilder;
import org.apache.dolphinscheduler.service.alert.AlertContextProperties;
import org.apache.dolphinscheduler.service.alert.AlertRuleEvaluator;
import org.apache.dolphinscheduler.service.alert.AlertTriggerEvent;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;

import org.apache.commons.io.IOUtils;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;

/** Real H2 persistence and HTTP plugin delivery across the API, service and alert-server boundaries. */
@SpringBootTest(classes = DaoConfiguration.class, webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.config.name=alert-rules-acceptance",
        "logging.config=classpath:logback-test.xml",
        "spring.datasource.url=jdbc:h2:mem:alert-rules-acceptance;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:sql/dolphinscheduler_h2.sql",
        "mybatis-plus.mapper-locations=classpath:org/apache/dolphinscheduler/dao/mapper/*Mapper.xml",
        "mybatis-plus.configuration.map-underscore-to-camel-case=true"
})
@ActiveProfiles("h2")
@Transactional
class AlertRulesAcceptanceTest {

    @Autowired
    private ProjectDao projects;
    @Autowired
    private ProjectUserPermissionDao members;
    @Autowired
    private ProjectResourceAuthorizationDao grants;
    @Autowired
    private UserDao users;
    @Autowired
    private AlertGroupDao groups;
    @Autowired
    private AlertGroupMapper groupMapper;
    @Autowired
    private AlertPluginInstanceMapper instanceMapper;
    @Autowired
    private AlertTemplateDao templates;
    @Autowired
    private AlertTemplateMapper templateMapper;
    @Autowired
    private AlertRuleDao rules;
    @Autowired
    private AlertRuleMapper ruleMapper;
    @Autowired
    private PluginDefineMapper pluginDefineMapper;
    @Autowired
    private WorkflowDefinitionDao definitions;
    @Autowired
    private WorkflowDefinitionLogDao definitionLogs;
    @Autowired
    private WorkflowInstanceDao workflows;
    @Autowired
    private TaskInstanceDao tasks;
    @Autowired
    private AlertDao alerts;
    @Autowired
    private AlertMapper alertMapper;

    @Autowired
    private AlertSendStatusMapper sendStatuses;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void refreshedSnapshotStopsRevokedProjectRuleAndKeepsGlobalAndGrantedRules() {
        for (long project : new long[]{100, 101}) {
            org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization grant =
                    new org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization();
            grant.setProjectCode(project);
            grant.setResourceType(ProjectResourceType.ALERT_GROUP);
            grant.setResourceKey("1");
            grants.insert(grant);
        }
        for (long project : new long[]{0, 100, 101}) {
            AlertRule rule = new AlertRule();
            rule.setRuleName("grant-refresh-" + project);
            rule.setScopeType(project == 0 ? org.apache.dolphinscheduler.common.enums.AlertRuleScopeType.GLOBAL
                    : org.apache.dolphinscheduler.common.enums.AlertRuleScopeType.PROJECT);
            rule.setProjectCode(project);
            rule.setEnabled(true);
            rule.setSeverity(org.apache.dolphinscheduler.common.enums.AlertSeverity.WARNING);
            rule.setEventTypes("[\"TASK_FAILURE\"]");
            rule.setConditionConfig("{}");
            rule.setAlertGroupId(1);
            rules.insert(rule);
        }
        AlertRuleEvaluator evaluator = new AlertRuleEvaluator(rules, alerts, new AlertContextProperties());
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_FAILURE);
        assertEquals(2, evaluator.fire(new AlertTriggerEvent(context)).size());
        org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization revoked =
                new org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization();
        revoked.setProjectCode(100L);
        grants.deleteByCondition(revoked);
        evaluator.invalidate();
        context.setTaskInstanceId(401);
        assertEquals(1, evaluator.fire(new AlertTriggerEvent(context)).size());
        context.setProjectCode(101L);
        context.setTaskInstanceId(402);
        assertEquals(2, evaluator.fire(new AlertTriggerEvent(context)).size());
    }

    @Test
    void sqlRuleKeepsAutomaticHttpEnvelopeAndUnmodifiedThirdPartyRows() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> mediaType = new AtomicReference<>();
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/sql", exchange -> {
            body.set(IOUtils.toString(exchange.getRequestBody(), StandardCharsets.UTF_8));
            mediaType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        http.start();
        try {
            PluginDefine plugin = new PluginDefine("Http", PluginType.ALERT.getDesc(), "{}");
            pluginDefineMapper.insert(plugin);
            for (boolean migratedStatic : new boolean[]{true, false}) {
                Map<String, String> params = new LinkedHashMap<>();
                params.put("url", "http://127.0.0.1:" + http.getAddress().getPort() + "/sql");
                params.put("requestType", "POST");
                params.put("contentType", "application/json");
                params.put("bodyParams", "{\"text\":\"${msg}\",\"token\":\"abc\"}");
                AlertPluginInstance channel =
                        new AlertPluginInstance(plugin.getId(), JSONUtils.toJsonString(params),
                                "sql-http-" + migratedStatic);
                instanceMapper.insert(channel);
                AlertGroup group = new AlertGroup();
                group.setGroupName("SQL compatibility " + migratedStatic);
                group.setAlertInstanceIds(channel.getId().toString());
                groupMapper.insert(group);
                AlertRule rule = new AlertRule();
                rule.setRuleName("SQL compatibility " + migratedStatic);
                rule.setScopeType(org.apache.dolphinscheduler.common.enums.AlertRuleScopeType.GLOBAL);
                rule.setEnabled(true);
                rule.setSeverity(org.apache.dolphinscheduler.common.enums.AlertSeverity.WARNING);
                rule.setEventTypes("[\"TASK_RESULT\"]");
                rule.setAlertGroupId(group.getId());
                rule.setConditionConfig(migratedStatic ? "{\"migratedTaskResultTitle\":\"Report {{literal}}\"}" : "{}");
                rules.insert(rule);
                AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
                context.setTaskInstanceId(migratedStatic ? 9001 : 9002);
                context.setTaskResultTitle("Report 2026-12-30");
                context.setTaskResult("[{\"value\":42}]");
                Alert event = new AlertRuleEvaluator(rules, alerts, new AlertContextProperties())
                        .fire(new AlertTriggerEvent(context)).get(0);
                String expectedTitle = migratedStatic ? "Report {{literal}}" : "Report 2026-12-30";
                assertEquals(expectedTitle, event.getTitle());
                assertEquals(context.getTaskResult(), event.getContent());
                AlertPluginManager manager = mock(AlertPluginManager.class);
                when(manager.getPluginName(plugin.getId())).thenReturn(Optional.of("Http"));
                when(manager.getAlertChannel(plugin.getId())).thenReturn(Optional.of(new HttpAlertChannel()));
                new AlertSender(alerts, manager, new AlertConfig(),
                        new org.apache.dolphinscheduler.alert.service.impl.AlertTemplateServiceImpl(
                                new AlertTemplateRenderer(), templates, rules)).sendEvent(event);
                assertTrue(mediaType.get().startsWith("application/json"));
                assertEquals("abc", JSONUtils.toMap(body.get()).get("token"));
                assertTrue(JSONUtils.toMap(body.get()).get("text").contains(expectedTitle));
                sendStatuses.delete(
                        new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<org.apache.dolphinscheduler.dao.entity.AlertSendStatus>()
                                .eq("alert_id", event.getId()));
                List<AlertData> legacy = new ArrayList<>();
                org.apache.dolphinscheduler.alert.api.AlertChannel thirdParty = info -> {
                    legacy.add(info.getAlertData());
                    return org.apache.dolphinscheduler.alert.api.AlertResult.success();
                };
                when(manager.getAlertChannel(plugin.getId())).thenReturn(Optional.of(thirdParty));
                new AlertSender(alerts, manager, new AlertConfig(),
                        mock(org.apache.dolphinscheduler.alert.service.AlertTemplateService.class)).sendEvent(event);
                assertEquals(expectedTitle, legacy.get(0).getTitle());
                assertEquals("[{\"value\":42}]", legacy.get(0).getContent());
                assertFalse(legacy.get(0).isPreRendered());
                rules.deleteById(rule.getId());
            }
        } finally {
            http.stop(0);
        }
    }

    @Test
    void migratedStaticAndDynamicSqlTitlesRemainPlainMimeSubjectsWithEscapedHtmlBodies() throws Exception {
        String title = "Revenue \"A&B\" \\test";
        for (boolean staticTitle : new boolean[]{true, false}) {
            AlertRule rule = new AlertRule();
            rule.setRuleName("SQL MIME " + staticTitle);
            rule.setScopeType(org.apache.dolphinscheduler.common.enums.AlertRuleScopeType.GLOBAL);
            rule.setEnabled(true);
            rule.setSeverity(org.apache.dolphinscheduler.common.enums.AlertSeverity.WARNING);
            rule.setEventTypes("[\"TASK_RESULT\"]");
            rule.setAlertGroupId(1);
            rule.setConditionConfig(staticTitle
                    ? JSONUtils.toJsonString(Collections.singletonMap("migratedTaskResultTitle", title))
                    : "{}");
            rules.insert(rule);
            AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
            context.setTaskResultTitle(staticTitle ? "edited task query result sets" : title);
            context.setTaskResult("[{\"value\":42}]");
            Alert event = new AlertRuleEvaluator(rules, alerts, new AlertContextProperties())
                    .fire(new AlertTriggerEvent(context)).get(0);
            org.apache.dolphinscheduler.alert.template.RenderedAlert rendered =
                    new org.apache.dolphinscheduler.alert.service.impl.AlertTemplateServiceImpl(
                            new AlertTemplateRenderer(), templates, rules)
                                    .render(event, new AlertPluginInstance(), "Email",
                                            JSONUtils.parseObject(event.getEventContext(), Map.class));
            assertEquals(title, rendered.getTitle());
            assertTrue(rendered.getContent().contains("Revenue &quot;A&amp;B&quot; \\test"));
            Map<String, String> params = new LinkedHashMap<>();
            params.put("receivers", "receiver@example.org");
            params.put("serverHost", "127.0.0.1");
            params.put("serverPort", "25");
            params.put("sender", "sender@example.org");
            params.put("enableSmtpAuth", "false");
            params.put("starttlsEnable", "false");
            params.put("sslEnable", "false");
            params.put("smtpSslTrust", "127.0.0.1");
            params.put("showType", org.apache.dolphinscheduler.alert.api.ShowType.TABLE_ATTACHMENT.getDescp());
            org.apache.dolphinscheduler.alert.api.AlertInfo info =
                    new org.apache.dolphinscheduler.alert.api.AlertInfo();
            info.setAlertParams(params);
            info.setAlertData(AlertData.builder().preRendered(true).renderedTitle(rendered.getTitle())
                    .renderedContent(rendered.getContent()).formatType(rendered.getFormatType())
                    .rawContext(rendered.getRawContext()).build());
            try (
                    org.mockito.MockedStatic<javax.mail.Transport> transport =
                            org.mockito.Mockito.mockStatic(javax.mail.Transport.class)) {
                transport.when(() -> javax.mail.Transport.send(any(javax.mail.Message.class))).thenAnswer(call -> {
                    javax.mail.internet.MimeMessage message = call.getArgument(0);
                    message.saveChanges();
                    java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                    message.writeTo(bytes);
                    javax.mail.internet.MimeMessage captured = new javax.mail.internet.MimeMessage(
                            javax.mail.Session.getInstance(new java.util.Properties()),
                            new java.io.ByteArrayInputStream(bytes.toByteArray()));
                    assertEquals(title, captured.getSubject());
                    javax.mail.Multipart parts = (javax.mail.Multipart) captured.getContent();
                    assertTrue(((String) parts.getBodyPart(0).getContent())
                            .contains("Revenue &quot;A&amp;B&quot; \\test"));
                    return null;
                });
                assertTrue(new org.apache.dolphinscheduler.plugin.alert.email.EmailAlertChannel().process(info)
                        .isSuccess());
                transport.verify(() -> javax.mail.Transport.send(any(javax.mail.Message.class)));
            }
            rules.deleteById(rule.getId());
        }
    }

    @Test
    void legacySqlResultLinksToWorkflowAndTaskAndIsDeletedWithItsDeliveryStatus() {
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
        context.setTaskResult("[{\"value\":42}]");
        AlertRuleEvaluator evaluator = new AlertRuleEvaluator(rules, alerts, new AlertContextProperties());
        evaluator.fireLegacyTaskResult(new AlertTriggerEvent(context), 1, "Legacy SQL result");
        Alert loaded = alertMapper.selectByWorkflowInstanceId(context.getWorkflowInstanceId()).get(0);
        assertEquals(context.getProjectCode(), loaded.getProjectCode());
        assertEquals(context.getWorkflowDefinitionCode(), loaded.getWorkflowDefinitionCode());
        assertEquals(context.getTaskInstanceId(), loaded.getTaskInstanceId());
        assertEquals(context.getTaskResult(), loaded.getContent());
        assertNull(loaded.getEventContext());
        assertEquals(1, alerts.addAlertSendStatus(AlertStatus.EXECUTION_SUCCESS, "sent", loaded.getId(), 1));
        alerts.deleteByWorkflowInstanceId(context.getWorkflowInstanceId());
        assertNull(alertMapper.selectById(loaded.getId()));
        assertEquals(0L, sendStatuses.selectCount(new QueryWrapper<AlertSendStatus>().eq("alert_id", loaded.getId())));
    }

    @Test
    void builtinMarkdownTablesKeepTheirRowsWhenTaskNamesContainMarkup() {
        AlertTemplate markdown = templates.queryBuiltIn(AlertType.TASK_FAILURE, AlertFormatType.MARKDOWN);
        AlertTemplateRenderer renderer = new AlertTemplateRenderer();
        Map<String, Object> context = AlertFieldSchemaRegistry
                .sampleContext(AlertType.TASK_FAILURE).toTemplateMap();
        String ordinary = renderer.render(markdown, context).getContent();
        context.put("taskName", "name|`[x]\\b\nnew row");
        String escaped = renderer.render(markdown, context).getContent();
        assertEquals(ordinary.chars().filter(character -> character == '\n').count(),
                escaped.chars().filter(character -> character == '\n').count());
        assertTrue(escaped.contains("name\\|\\`\\[x\\]\\\\b<br>new row"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void taskAndAlertPersistenceShareRollbackBoundaryBeforeReplay() {
        TaskInstance task = new TaskInstance();
        task.setName("completion rollback");
        task.setState(TaskExecutionStatus.RUNNING_EXECUTION);
        task.setTaskType("SHELL");
        assertEquals(1, tasks.insert(task));
        try {
            AlertContextBuilder builder = mock(AlertContextBuilder.class);
            AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
            when(evaluator.hasPotentialMatch(any(), any(), any())).thenReturn(true);
            when(builder.build(any(), any(), any()))
                    .thenReturn(AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_SUCCESS));
            when(evaluator.fire(any())).thenThrow(new DataAccessResourceFailureException("alert unavailable"))
                    .thenReturn(Collections.emptyList());
            WorkflowAlertManager target = new WorkflowAlertManager(builder, evaluator);
            ProxyFactory proxy = new ProxyFactory(target);
            proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
            WorkflowAlertManager manager = (WorkflowAlertManager) proxy.getProxy();
            TaskInstance completed = tasks.queryById(task.getId());
            completed.setState(TaskExecutionStatus.SUCCESS);
            WorkflowInstance workflow = new WorkflowInstance();
            assertThrows(DataAccessResourceFailureException.class,
                    () -> manager.persistTaskCompletion(tasks, workflow, completed, AlertType.TASK_SUCCESS));
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, tasks.queryById(task.getId()).getState());
            manager.persistTaskCompletion(tasks, workflow, completed, AlertType.TASK_SUCCESS);
            assertEquals(TaskExecutionStatus.SUCCESS, tasks.queryById(task.getId()).getState());
        } finally {
            tasks.deleteById(task.getId());
        }
    }

    @Test
    void projectGrantToPersistedSnapshotToRealPreRenderedPluginDelivery() throws Exception {
        User admin = new User();
        admin.setId(1);
        admin.setUserType(UserType.ADMIN_USER);
        User regular = new User();
        regular.setId(2);
        regular.setUserName("project-user");
        regular.setUserType(UserType.GENERAL_USER);
        users.insert(regular);
        Project project = new Project();
        project.setCode(91001L);
        project.setName("Acceptance project");
        project.setUserId(1);
        project.setCreateTime(new Date());
        project.setUpdateTime(new Date());
        projects.insert(project);
        ProjectAuthorizationAuditLogger audit = mock(ProjectAuthorizationAuditLogger.class);
        ProjectAuthorizationServiceImpl authorization =
                new ProjectAuthorizationServiceImpl(projects, members, grants, users, audit);
        // Grant the regular user access through the real project membership authorization pipeline.
        authorization.replaceMemberPermissions(admin, project.getCode(), regular.getId(),
                EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP));
        ProjectResourceAuthorizationServiceImpl resources = new ProjectResourceAuthorizationServiceImpl(
                audit, mock(ResourceAdminService.class), projects, authorization, grants, mock(DataSourceDao.class),
                mock(WorkerGroupDao.class), mock(WorkerGroupService.class), mock(TenantDao.class),
                mock(IEnvironmentDao.class), groups, mock(K8sNamespaceDao.class), mock(TaskGroupDao.class));
        ProjectAlertGroupServiceImpl projectGroups = new ProjectAlertGroupServiceImpl(resources, groups);
        AlertGroup group = new AlertGroup();
        group.setGroupName("Acceptance channels");
        group.setCreateUserId(admin.getId());
        group.setCreateTime(new Date());
        group.setUpdateTime(new Date());
        groupMapper.insert(group);
        AlertContextProperties properties = new AlertContextProperties();
        properties.setUiBaseUrl("https://scheduler.example///");
        AlertRuleEvaluator evaluator = new AlertRuleEvaluator(rules, alerts, properties);
        AlertContextBuilder contextBuilder =
                new AlertContextBuilder(properties, projects, definitionLogs, users, mock(TaskDefinitionLogDao.class));
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        AlertTemplateRenderer renderer = new AlertTemplateRenderer();
        AlertTemplateServiceImpl templateService = new AlertTemplateServiceImpl(publisher, templates, templateMapper,
                rules, instanceMapper, workflows, tasks, authorization, contextBuilder, renderer,
                mock(RegistryClient.class));
        AlertRuleServiceImpl ruleService = new AlertRuleServiceImpl(publisher, rules, ruleMapper, templates, groups,
                instanceMapper, pluginDefineMapper, definitions, authorization, grants, evaluator);

        AlertTemplate builtIn = templates.queryBuiltIn(AlertType.WORKFLOW_INSTANCE_FAILURE, AlertFormatType.HTML);
        assertNotNull(builtIn);
        assertEquals(builtIn.getId(), templateService.get(builtIn.getId()).getId());
        assertEquals(Status.ALERT_TEMPLATE_BUILT_IN.getCode(), assertThrows(ServiceException.class,
                () -> templateService.save(regular, builtIn.getId(), JSONUtils.parseObject("{}", ObjectNode.class)))
                        .getCode());
        AlertTemplate custom = templateService.save(regular, null, JSONUtils.parseObject(
                "{\"templateName\":\"Acceptance HTML\",\"alertType\":\"WORKFLOW_INSTANCE_FAILURE\","
                        + "\"formatType\":\"HTML\",\"titleTemplate\":\"{{ruleName}}\","
                        + "\"contentTemplate\":\"<a href='{{workflowInstanceUrl}}'>{{workflowInstanceName}}</a>\"}",
                ObjectNode.class));
        AlertTemplate json = templateService.save(regular, null, JSONUtils.parseObject(
                "{\"templateName\":\"Acceptance JSON\",\"alertType\":\"WORKFLOW_INSTANCE_FAILURE\","
                        + "\"formatType\":\"JSON\",\"titleTemplate\":\"{{ruleName}}\","
                        + "\"contentTemplate\":\"{\\\"url\\\":\\\"{{workflowInstanceUrl}}\\\","
                        + "\\\"name\\\":\\\"{{workflowInstanceName}}\\\"}\"}",
                ObjectNode.class));
        AlertPreviewRequest preview = new AlertPreviewRequest();
        preview.setTemplateId(custom.getId());
        preview.setSampleContext(Collections.singletonMap("workflowInstanceUrl", "https://scheduler.example/preview"));
        assertTrue(templateService.preview(regular, preview).getRenderedContent()
                .contains("https://scheduler.example/preview"));
        assertTrue(templateService.list(null, null, null).stream().anyMatch(t -> t.getId().equals(custom.getId())));

        ObjectNode ruleRequest = JSONUtils.parseObject("{\"ruleName\":\"Acceptance failure 🚨\","
                + "\"scopeType\":\"PROJECT\",\"projectCode\":91001,\"eventTypes\":[\"WORKFLOW_INSTANCE_FAILURE\"],"
                + "\"severity\":\"CRITICAL\",\"conditionConfig\":{},\"enabled\":true}", ObjectNode.class);
        ruleRequest.put("alertGroupId", group.getId());
        ruleRequest.put("templateId", custom.getId());
        assertEquals(Status.ALERT_GROUP_NOT_GRANTED.getCode(),
                assertThrows(ServiceException.class, () -> ruleService.save(regular, null, ruleRequest)).getCode());
        assertEquals(1, projectGroups.sync(admin, project.getCode(), Collections.singleton(group.getId())).size());
        assertTrue(grants.isAuthorized(project.getCode(), ProjectResourceType.ALERT_GROUP, group.getId().toString()));
        ObjectNode global = ruleRequest.deepCopy();
        global.put("scopeType", "GLOBAL");
        global.putNull("projectCode");
        assertEquals(Status.USER_NO_OPERATION_PERM.getCode(),
                assertThrows(ServiceException.class, () -> ruleService.save(regular, null, global)).getCode());
        global.put("ruleName", "Global guard");
        global.put("enabled", false);
        AlertRule globalRule = ruleService.save(admin, null, global);
        assertEquals(globalRule.getId(), ruleService.get(globalRule.getId()).getId());
        assertEquals(Status.USER_NO_OPERATION_PERM.getCode(), assertThrows(ServiceException.class,
                () -> ruleService.save(regular, globalRule.getId(),
                        JSONUtils.parseObject("{\"enabled\":true}", ObjectNode.class))).getCode());

        AtomicReference<String> receivedHtml = new AtomicReference<>();
        AtomicReference<String> receivedJson = new AtomicReference<>();
        HttpServer http = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        http.createContext("/html", exchange -> {
            receivedHtml.set(IOUtils.toString(exchange.getRequestBody(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        http.createContext("/json", exchange -> {
            receivedJson.set(IOUtils.toString(exchange.getRequestBody(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        http.start();
        try {
            PluginDefine httpPlugin = new PluginDefine("Http", PluginType.ALERT.getDesc(), "{}");
            pluginDefineMapper.insert(httpPlugin);
            List<Integer> ids = new ArrayList<>();
            for (String path : new String[]{"html", "json"}) {
                Map<String, String> params = new LinkedHashMap<>();
                params.put("url", "http://127.0.0.1:" + http.getAddress().getPort() + "/" + path);
                params.put("requestType", "POST");
                params.put("contentType", "application/json");
                AlertPluginInstance instance =
                        new AlertPluginInstance(httpPlugin.getId(), JSONUtils.toJsonString(params), path);
                instanceMapper.insert(instance);
                ids.add(instance.getId());
            }
            group.setAlertInstanceIds(ids.get(0) + "," + ids.get(1));
            groupMapper.updateById(group);
            ObjectNode overrides = JSONUtils.parseObject("{}", ObjectNode.class);
            overrides.put("Http", custom.getId());
            overrides.put(ids.get(1).toString(), json.getId());
            ruleRequest.set("channelTemplateOverrides", overrides);
            AlertRule rule = ruleService.save(regular, null, ruleRequest);
            assertEquals(rule.getId(), ruleService.get(rule.getId()).getId());
            assertEquals(1, ruleService.page(1, 20, "Acceptance", null, null, null).getTotalList().size());

            WorkflowInstance workflow = new WorkflowInstance();
            workflow.setId(7001);
            workflow.setProjectCode(project.getCode());
            workflow.setWorkflowDefinitionCode(8001L);
            workflow.setWorkflowDefinitionVersion(1);
            workflow.setName("<broken> \"quoted\"\nline");
            workflow.setState(WorkflowExecutionStatus.FAILURE);
            workflow.setStartTime(new Date(1000));
            workflow.setEndTime(new Date(61000));
            AlertContext context = contextBuilder.build(AlertType.WORKFLOW_INSTANCE_FAILURE, workflow, null);
            Alert persisted = evaluator.fire(new AlertTriggerEvent(context)).get(0);
            context.setWorkflowInstanceName("changed after event");
            Alert loaded = alertMapper.selectById(persisted.getId());
            assertEquals(rule.getId(), loaded.getRuleId());
            assertEquals("Acceptance failure 🚨: workflow instance failure", loaded.getTitle());
            assertEquals(custom.getId(), loaded.getTemplateId());
            assertNotNull(loaded.getEventContext());
            assertTrue(JSONUtils.parseObject(loaded.getContent(), JsonNode.class)
                    .isArray());
            String url = "https://scheduler.example/projects/91001/workflow/instances/7001";
            assertEquals(url, JSONUtils.toMap(loaded.getEventContext()).get("workflowInstanceUrl"));

            List<AlertData> delivered = new ArrayList<>();
            HttpAlertChannel channel = spy(new HttpAlertChannel());
            doAnswer(call -> {
                delivered.add(((AlertInfo) call.getArgument(0)).getAlertData());
                return call.callRealMethod();
            }).when(channel).process(any());
            AlertPluginManager plugins = mock(AlertPluginManager.class);
            when(plugins.getPluginName(httpPlugin.getId())).thenReturn(Optional.of("Http"));
            when(plugins.getAlertChannel(httpPlugin.getId())).thenReturn(Optional.of(channel));
            new AlertSender(alerts, plugins, new AlertConfig(),
                    new org.apache.dolphinscheduler.alert.service.impl.AlertTemplateServiceImpl(renderer, templates,
                            rules))
                                    .sendEvent(loaded);
            assertEquals(2, delivered.size());
            assertTrue(delivered.stream().allMatch(AlertData::isPreRendered));
            assertTrue(receivedHtml.get().contains(url));
            assertTrue(receivedHtml.get().contains("&lt;broken&gt;"));
            assertEquals(url, JSONUtils.toMap(receivedJson.get()).get("url"));
            assertEquals(workflow.getName(), JSONUtils.toMap(receivedJson.get()).get("name"));
            assertEquals(delivered.get(0).getRawContext(), delivered.get(1).getRawContext());
            assertFalse(receivedHtml.get().contains("changed after event"));
            assertEquals(AlertStatus.EXECUTION_SUCCESS, alertMapper.selectById(loaded.getId()).getAlertStatus());
            ruleService.delete(admin, globalRule.getId());
            assertThrows(ServiceException.class, () -> templateService.delete(regular, custom.getId()));
            ProjectServiceImpl projectService =
                    new ProjectServiceImpl();
            Map<String, Object> dependencies = new LinkedHashMap<>();
            dependencies.put("projectDao", projects);
            dependencies.put("alertRuleDao", rules);
            dependencies.put("eventPublisher", publisher);
            dependencies.put("projectAuthorizationService", authorization);
            dependencies.put("workflowDefinitionDao", definitions);
            dependencies.put("projectUserPermissionDao", members);
            dependencies.put("projectResourceAuthorizationDao", grants);
            dependencies.forEach((name, value) -> ReflectionTestUtils
                    .setField(projectService, name, value));
            assertEquals(Status.SUCCESS.getCode(), projectService.deleteProject(admin, project.getCode()).getCode());
            assertTrue(rules.queryEnabled().isEmpty());
            templateService.delete(regular, custom.getId());
            assertNull(templates.queryById(custom.getId()));
        } finally {
            http.stop(0);
        }
    }
}
