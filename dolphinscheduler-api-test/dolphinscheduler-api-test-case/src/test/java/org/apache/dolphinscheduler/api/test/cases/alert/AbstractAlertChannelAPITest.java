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

package org.apache.dolphinscheduler.api.test.cases.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.pages.LoginPage;
import org.apache.dolphinscheduler.api.test.pages.project.ProjectAlertGroupPage;
import org.apache.dolphinscheduler.api.test.pages.project.ProjectPage;
import org.apache.dolphinscheduler.api.test.pages.security.AlertGroupPage;
import org.apache.dolphinscheduler.api.test.pages.security.AlertPluginInstancePage;
import org.apache.dolphinscheduler.api.test.pages.security.AlertRulePage;
import org.apache.dolphinscheduler.api.test.pages.security.AlertTemplatePage;
import org.apache.dolphinscheduler.api.test.pages.security.UiPluginPage;
import org.apache.dolphinscheduler.api.test.pages.workflow.ExecutorPage;
import org.apache.dolphinscheduler.api.test.pages.workflow.WorkflowDefinitionPage;
import org.apache.dolphinscheduler.api.test.utils.RequestClient;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.FailureStrategy;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.User;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public abstract class AbstractAlertChannelAPITest {

    private final String unique = System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 8);
    protected String prefix;
    protected String session;
    protected String params;
    protected long projectCode;
    protected int pluginId;
    protected int instanceId;
    protected int groupId;
    protected AlertTemplatePage templates;
    protected AlertRulePage rules;
    protected AlertPluginInstancePage instances;
    private AlertGroupPage groups;
    private ProjectAlertGroupPage projectGroups;
    protected ProjectPage projects;
    protected User admin;
    protected AlertTestReceiver receiver;
    private final List<Integer> templateIds = new ArrayList<>();
    private final List<Integer> ruleIds = new ArrayList<>();
    protected final Map<AlertType, Integer> eventTemplates = new EnumMap<>(AlertType.class);
    protected final Map<AlertType, Integer> eventRules = new EnumMap<>(AlertType.class);
    private final List<Long> workflowCodes = new ArrayList<>();
    private final List<Integer> workflowInstanceIds = new ArrayList<>();

    protected abstract String channel();

    protected abstract String format();

    protected Map<String, String> headers() {
        return Map.of("sessionId", session);
    }

    protected JsonNode ok(HttpResponse response) {
        assertTrue(response.getStatusCode() >= 200 && response.getStatusCode() < 300, response.toString());
        assertEquals("0", response.getBody().getCode(), response.toString());
        return JSONUtils.parseObject(JSONUtils.toJsonString(response.getBody().getData()), JsonNode.class);
    }

    @BeforeAll
    void prepare() throws Exception {
        prefix = "alert_" + channel().replace(" ", "") + "_" + unique;
        session = ok(new LoginPage().login("admin", "dolphinscheduler123")).get("sessionId").asText();

        admin = new User();
        admin.setId(1);
        admin.setUserName("admin");
        admin.setUserType(UserType.ADMIN_USER);

        templates = new AlertTemplatePage(session);
        rules = new AlertRulePage(session);
        instances = new AlertPluginInstancePage(session);
        groups = new AlertGroupPage(session);
        projects = new ProjectPage(session);
        projectGroups = new ProjectAlertGroupPage(session);

        switch (channel()) {
            case "Email":
                receiver = new MailpitSmtpReceiver();
                break;
            case "Prometheus AlertManager":
                receiver = new AlertManagerReceiver();
                break;
            default:
                receiver = new WireMockAlertReceiver();
                break;
        }
        receiver.start();
        JsonNode plugins = ok(new UiPluginPage(session).alertPlugins());
        for (JsonNode plugin : plugins) {
            if (plugin.get("pluginName").asText().equals(channel())) {
                pluginId = plugin.get("id").asInt();
            }
        }
        assertTrue(pluginId > 0, "Missing plugin " + channel());

        ok(projects.createProject(admin, prefix));
        for (JsonNode project : ok(projects.queryAllProjectList(admin))) {
            if (project.get("name").asText().equals(prefix)) {
                projectCode = project.get("code").asLong();
            }
        }
        assertTrue(projectCode > 0);

        params = JSONUtils.toJsonString(configuration());
        instanceId = ok(instances.create(pluginId, prefix, params)).get("id").asInt();
        groupId = ok(groups.create(prefix, instanceId)).get("id").asInt();
        ok(projectGroups.sync(projectCode, List.of(groupId)));
        assertEquals(groupId, ok(projectGroups.list(projectCode)).get(0).get("id").asInt());

        ok(groups.update(groupId, prefix, instanceId));
        assertTrue(ok(groups.list()).toString().contains(prefix));
        assertTrue(ok(instances.list()).toString().contains(prefix));
    }

    protected Map<String, String> configuration() throws Exception {
        String host = receiver.getHost();
        String base = "http://" + host + ":" + receiver.getPort();
        Map<String, String> p = new HashMap<>();
        p.put("showType", "table");
        p.put("smtpSslTrust", "false");

        switch (channel()) {
            case "Email":
                p.putAll(Map.of("serverHost", host, "serverPort", Integer.toString(receiver.getPort()), "sender",
                        "sender@example.test", "receivers",
                        "receiver@example.test", "enableSmtpAuth", "false", "starttlsEnable", "false", "sslEnable",
                        "false"));
                break;
            case "Http":
                p.putAll(Map.of("url", base + "/http", "requestType", "POST", "contentType", "application/json",
                        "headerParams", "{\"X-Alert-Test\":\"local\"}"));
                break;
            case "DingTalk":
                p.putAll(Map.of("WebHook", base + "/dingtalk", "Keyword", "alert", "MsgType", "markdown",
                        "IsEnableProxy", "false", "IsAtAll", "false"));
                break;
            case "Feishu":
                p.putAll(Map.of("WebHook", base + "/feishu", "IsEnableProxy", "false"));
                break;
            case "Telegram":
                p.putAll(Map.of("botToken", "local-token", "chatId", "1", "parseMode", "Markdown", "IsEnableProxy",
                        "false"));
                break;
            case "Slack":
                p.putAll(Map.of("webHook", base + "/slack/test", "username", "local-bot"));
                break;
            case "PagerDuty":
                p.put("IntegrationKey", "local-key");
                break;
            case "WebexTeams":
                p.putAll(Map.of("BotAccessToken", "local-token", "Destination", "roomId", "RoomId", "local-room",
                        "AtSomeoneInRoom", "false"));
                break;
            case "WeChat":
                p.putAll(Map.of("corpId", "local-corp", "secret", "local-secret", "agentId/chatId", "1", "users",
                        "local-user", "sendType", "APP/应用", "showType", "markdown"));
                break;
            case "Prometheus AlertManager":
                p.putAll(Map.of("url", base, "annotations", "{}", "generatorURL", base));
                break;
            case "AliyunVoice":
                p.putAll(Map.of("calledNumber", "10000000000", "calledShowNumber", "local", "ttsCode", "local-code",
                        "address", "unused.example.test", "accessKeyId", "local-id", "accessKeySecret",
                        "local-secret"));
                break;
            case "Script":
                Path script = Path
                        .of(getClass().getClassLoader().getResource("docker/basic/alert-receiver/receive.sh").toURI());
                assertTrue(script.toFile().setExecutable(true) || script.toFile().canExecute());
                p.putAll(Map.of("type", "SHELL", "path",
                        Boolean.getBoolean("local") ? script.toString() : "/opt/alert-test/receive.sh", "userParams",
                        base + "/script"));
                break;
            default:
                throw new IllegalArgumentException(channel());
        }
        return p;
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = AlertType.class, names = {"WORKFLOW_INSTANCE_FAILURE", "WORKFLOW_INSTANCE_SUCCESS",
            "WORKFLOW_INSTANCE_BLOCKED", "WORKFLOW_INSTANCE_TIMEOUT", "TASK_FAILURE", "TASK_SUCCESS", "TASK_TIMEOUT",
            "TASK_RESULT", "TASK_RETRY"})
    @Order(1)
    void allAlertTypes(AlertType type) throws Exception {
        String marker = prefix + "_" + type.name();
        JsonNode variables = ok(templates.variables(type.name()));
        assertTrue(variables.toString().contains("workflowInstanceUrl"));
        assertTrue(variables.toString().contains("projectName"));
        if (type.name().startsWith("TASK_")) {
            assertTrue(variables.toString().contains("taskName"));
        }

        String text = marker
                + " project={{projectName}} url={{workflowInstanceUrl}} event={{event}} detail={{workflowInstanceName}} {{taskName}}";
        String content = format().equals("HTML") ? "<p>" + text + "</p>"
                : format().equals("JSON") ? "{\"content\":\"" + text + "\"}" : text;
        if (channel().equals("Prometheus AlertManager")) {
            content = "[{\"labels\":{\"alertname\":\"" + marker + "\"},\"annotations\":{\"description\":\"" + text
                    + "\"}}]";
        }

        Map<String, Object> body = new HashMap<>(Map.of("templateName", marker, "alertType", type.name(), "formatType",
                format(), "titleTemplate", marker + " {{event}}", "contentTemplate", content));
        int template = ok(templates.create(body)).get("id").asInt();
        templateIds.add(template);
        eventTemplates.put(type, template);
        assertEquals(template, ok(templates.get(template)).get("id").asInt());
        ok(templates.update(template, Map.of("description", "updated")));
        assertTrue(ok(templates.list()).toString().contains(marker));
        ok(templates.page(Map.of("pageNo", 1, "pageSize", 20, "searchVal", marker)));

        int clone = ok(templates.clone(template, marker + "_clone")).get("id").asInt();
        templateIds.add(clone);

        String url = "http://127.0.0.1:5173/projects/" + projectCode + "/workflow/instances/7001";
        Map<String, Object> sample = Map.of("projectName", prefix, "projectCode", projectCode, "workflowInstanceUrl",
                url, "event", type.name(), "workflowInstanceName", "<unsafe> \"quoted\"", "taskName", "task");
        Map<String, Object> preview = new HashMap<>(Map.of("templateId", template, "sampleContext", sample));
        JsonNode rendered = ok(templates.preview(preview));
        assertEquals(marker + " " + type.name(), rendered.get("renderedTitle").asText());
        assertFalse(rendered.get("fallbackUsed").asBoolean());
        assertFalse(rendered.get("truncated").asBoolean());
        assertTrue(rendered.get("renderedContent").asText().contains(url));
        assertTrue(rendered.get("renderedContent").asText().contains(prefix));
        if (format().equals("HTML")) {
            assertTrue(rendered.get("renderedContent").asText().contains("&lt;unsafe&gt;"));
        }
        if (format().equals("JSON")) {
            assertTrue(JSONUtils.checkJsonValid(rendered.get("renderedContent").asText()));
        }

        receiver.clear();
        preview.put("pluginInstanceId", instanceId);
        ok(templates.testSend(preview));
        CapturedAlertDelivery delivery = receiver.take(marker);
        assertTrue(delivery.contains(prefix), delivery::rawSummary);
        assertTrue(delivery.getBody().contains(url) || delivery.getDecodedUri().contains(url), delivery::rawSummary);
        assertFalse(delivery.contains("{{workflowInstanceUrl}}"), delivery::rawSummary);

        switch (channel()) {
            case "Email":
                assertEquals(CapturedAlertDelivery.Protocol.SMTP, delivery.getProtocol());
                assertEquals(rendered.get("renderedTitle").asText(), delivery.getSubject());
                assertTrue(delivery.getRecipients().contains("receiver@example.test"));
                assertTrue(delivery.getHtmlBody().contains("&lt;unsafe&gt;"), delivery::rawSummary);
                break;
            case "Telegram":
                assertEquals("/telegram/botlocal-token/sendMessage", delivery.getPath());
                break;
            case "WeChat":
                assertEquals("/wechat/cgi-bin/message/send", delivery.getPath());
                break;
            case "AliyunVoice":
                assertTrue(delivery.getDecodedUri().contains("TtsParam="));
                assertEquals("SingleCallByTts", delivery.getHeader("X-acs-action"));
                break;
            case "Prometheus AlertManager":
                assertEquals(AlertManagerReceiver.ALERTS_PATH, delivery.getPath());
                assertEquals(marker, JSONUtils.parseObject(delivery.getBody(), JsonNode.class)
                        .get("labels").get("alertname").asText());
                break;
            case "WebexTeams":
                assertEquals("/webex", delivery.getPath());
                assertEquals("Bearer local-token", delivery.getHeader("Authorization"));
                break;
            case "DingTalk":
                assertEquals("/dingtalk", delivery.getPath());
                break;
            case "Feishu":
                assertEquals("/feishu", delivery.getPath());
                break;
            case "Http":
                assertEquals("/http", delivery.getPath());
                assertEquals("local", delivery.getHeader("X-Alert-Test"));
                break;
            case "PagerDuty":
                assertEquals("/pagerduty", delivery.getPath());
                break;
            case "Slack":
                assertEquals("/slack/test", delivery.getPath());
                break;
            case "Script":
                assertEquals("/script", delivery.getPath());
                break;
            default:
                throw new IllegalArgumentException(channel());
        }

        ok(instances.update(instanceId, prefix, params, template, false));
        assertTrue(ok(instances.list()).toString().contains("defaultTemplateName"));
        if (type == AlertType.WORKFLOW_INSTANCE_FAILURE) {

            receiver.clear();
            ok(instances.testSend(pluginId, instanceId, template));
            assertTrue(receiver.take(marker).contains(marker));
        }

        Map<String, Object> rule = new HashMap<>(Map.of("ruleName", marker, "scopeType", "PROJECT", "projectCode",
                projectCode, "eventTypes", List.of(type.name()), "conditionConfig", Map.of(), "alertGroupId", groupId,
                "templateId", template, "channelTemplateOverrides",
                Map.of(Integer.toString(instanceId), template, channel(), clone), "enabled", true));
        int id = ok(rules.create(rule)).get("id").asInt();
        ruleIds.add(id);
        eventRules.put(type, id);
        assertEquals(id, ok(rules.get(id)).get("id").asInt());
        ok(rules.page(Map.of("pageNo", 1, "pageSize", 20, "projectCode", projectCode)));

        Map<String, Object> context = Map.of("alertType", type.name(), "projectCode", projectCode);
        assertTrue(containsId(ok(rules.dryRun(context)), id));
        assertTrue(containsId(ok(rules.effective(projectCode)), id));

        ok(rules.toggle(id, false));
        assertFalse(containsId(ok(rules.dryRun(context)), id));
        ok(rules.toggle(id, true));
        ok(rules.update(id, Map.of("channelTemplateOverrides", Map.of(channel(), template))));
    }

    protected boolean containsId(JsonNode array, int id) {
        for (JsonNode row : array) {
            if (row.get("id").asInt() == id) {
                return true;
            }
        }
        return false;
    }

    @ParameterizedTest(name = "live workflow {0}")
    @EnumSource(value = AlertType.class, names = {"WORKFLOW_INSTANCE_SUCCESS", "WORKFLOW_INSTANCE_FAILURE"})
    @Order(2)
    void workflowLifecycleDelivery(AlertType type) throws Exception {
        ok(projects.grantResource(projectCode, ProjectResourceType.WORKER_GROUP, "default"));
        ok(projects.grantResource(projectCode, ProjectResourceType.TENANT, "-1"));

        String resource =
                new String(getClass().getClassLoader().getResourceAsStream("workflow-json/test.json").readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
        ObjectNode definition = JSONUtils.parseObject(resource, ObjectNode.class);
        long task = System.currentTimeMillis() * 1000;
        ((ObjectNode) definition.get("taskDefinitionJson").get(0)).put("code", task);
        ((ObjectNode) definition.get("taskRelationJson").get(0)).put("postTaskCode", task);
        ((ObjectNode) definition.get("taskDefinitionJson").get(0).get("taskParams")).put("rawScript",
                type == AlertType.WORKFLOW_INSTANCE_SUCCESS ? "echo local-alert-success"
                        : "echo local-alert-failure; exit 1");
        definition.put("tenantCode", "default");

        WorkflowDefinitionPage workflow = new WorkflowDefinitionPage(session);
        String name = prefix + "_" + type.name();
        ok(workflow.createWorkflowDefinition(admin, projectCode, definition.toString(), name));
        long code = 0;
        for (JsonNode row : ok(workflow.queryAllWorkflowDefinitionByProjectCode(admin, projectCode))) {
            if (row.get("workflowDefinition").get("name").asText().equals(name)) {
                code = row.get("workflowDefinition").get("code").asLong();
            }
        }
        assertTrue(code > 0);
        workflowCodes.add(code);
        ok(workflow.releaseWorkflowDefinition(admin, projectCode, code, ReleaseState.ONLINE));

        int template = eventTemplates.get(type);
        ok(rules.update(eventRules.get(type), Map.of("channelTemplateOverrides", Map.of(
                type == AlertType.WORKFLOW_INSTANCE_SUCCESS ? Integer.toString(instanceId) : channel(), template))));

        receiver.clear();
        String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        JsonNode ids = ok(new ExecutorPage(session).startWorkflowInstance(admin, projectCode, code, time + "," + time,
                FailureStrategy.END, WarningType.NONE));
        for (JsonNode id : ids) {
            workflowInstanceIds.add(id.asInt());
        }
        CapturedAlertDelivery delivery = receiver.take(prefix + "_" + type.name());
        assertTrue(delivery.getBody().contains("/projects/" + projectCode + "/workflow/instances/")
                || delivery.getDecodedUri().contains("/projects/" + projectCode + "/workflow/instances/"),
                delivery::rawSummary);
        assertTrue(delivery.contains(prefix), delivery::rawSummary);
    }

    @AfterAll
    void cleanup() throws Exception {
        List<Throwable> errors = new ArrayList<>();
        for (int id : ruleIds) {
            try {
                ok(rules.delete(id));
            } catch (Throwable e) {
                errors.add(e);
            }
        }

        if (instanceId > 0) {
            try {
                ok(instances.update(instanceId, prefix, params, null, true));
            } catch (Throwable e) {
                errors.add(e);
            }
        }

        for (int id : templateIds) {
            try {
                ok(templates.delete(id));
            } catch (Throwable e) {
                errors.add(e);
            }
        }

        if (groupId > 0) {
            try {
                ok(projectGroups.sync(projectCode, List.of()));
                ok(groups.delete(groupId));
            } catch (Throwable e) {
                errors.add(e);
            }
        }

        if (instanceId > 0) {
            try {
                ok(instances.delete(instanceId));
            } catch (Throwable e) {
                errors.add(e);
            }
        }
        if (projectCode > 0) {
            try {

                WorkflowDefinitionPage workflow = new WorkflowDefinitionPage(session);
                for (int id : workflowInstanceIds) {
                    ok(new RequestClient().delete("/projects/" + projectCode + "/workflow-instances/" + id, headers(),
                            Map.of()));
                }

                for (long code : workflowCodes) {
                    ok(workflow.releaseWorkflowDefinition(admin, projectCode, code, ReleaseState.OFFLINE));
                    ok(workflow.deleteWorkflowDefinitionByCode(admin, projectCode, code));
                }
                ok(projects.deleteProject(admin, projectCode));
            } catch (Throwable e) {
                errors.add(e);
            }
        }
        try {
            if (receiver != null) {
                receiver.close();
            }
        } catch (Throwable e) {
            errors.add(e);
        }
        if (!errors.isEmpty()) {
            AssertionError failure = new AssertionError("Alert API cleanup failed");
            errors.forEach(failure::addSuppressed);
            throw failure;
        }
    }
}
