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

package org.apache.dolphinscheduler.alert.service;

import org.apache.dolphinscheduler.alert.api.AlertChannel;
import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertInfo;
import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.alert.api.ShowType;
import org.apache.dolphinscheduler.alert.config.AlertConfig;
import org.apache.dolphinscheduler.alert.plugin.AlertPluginManager;
import org.apache.dolphinscheduler.alert.rpc.AlertOperatorImpl;
import org.apache.dolphinscheduler.alert.service.impl.AlertTemplateServiceImpl;
import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.alert.template.RenderedAlert;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.extract.alert.request.AlertTemplateTestSendRequest;
import org.apache.dolphinscheduler.plugin.alert.email.EmailAlertChannel;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import javax.mail.Message;
import javax.mail.Multipart;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeUtility;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

class AlertTemplateDispatchTest {

    @TempDir
    Path attachmentDirectory;

    @Test
    void templateTestSendCarriesContextThroughRpcAndGeneratesActualEmailAttachments() throws Exception {
        for (ShowType type : new ShowType[]{ShowType.ATTACHMENT, ShowType.TABLE_ATTACHMENT}) {
            for (boolean sql : new boolean[]{true, false}) {
                Map<String, Object> context =
                        sql ? AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT).toTemplateMap()
                                : Collections.singletonMap("projectName", "Historical project");
                AlertTemplate template =
                        AlertTemplateServiceTest.template(1, AlertFormatType.HTML, "<b>{{projectName}}</b>");
                template.setTitleTemplate("Preview {{projectName}}");
                RenderedAlert rendered = new AlertTemplateRenderer().render(template, context);
                Map<String, String> params = new HashMap<>();
                params.put("receivers", "receiver@example.test");
                params.put("serverHost", "127.0.0.1");
                params.put("serverPort", "25");
                params.put("sender", "sender@example.test");
                params.put("enableSmtpAuth", "false");
                params.put("starttlsEnable", "false");
                params.put("sslEnable", "false");
                params.put("smtpSslTrust", "127.0.0.1");
                params.put("showType", type.getDescp());
                params.put("xls.file.path", attachmentDirectory.toString());
                AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
                Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(new EmailAlertChannel()));
                AlertSender sender = new AlertSender(Mockito.mock(AlertDao.class), manager, new AlertConfig(),
                        Mockito.mock(AlertTemplateService.class));
                AlertOperatorImpl operator = new AlertOperatorImpl();
                ReflectionTestUtils.setField(operator, "alertSender", sender);
                AlertTemplateTestSendRequest request = new AlertTemplateTestSendRequest(1,
                        JSONUtils.toJsonString(params),
                        rendered.getTitle(), rendered.getContent(), rendered.getFormatType(), rendered.getRawContext());
                AlertTemplateTestSendRequest decoded =
                        JSONUtils.parseObject(JSONUtils.toJsonString(request), AlertTemplateTestSendRequest.class);
                try (MockedStatic<Transport> transport = Mockito.mockStatic(Transport.class)) {
                    transport.when(() -> Transport.send(Mockito.any(Message.class))).thenAnswer(call -> {
                        MimeMessage message = call.getArgument(0);
                        message.saveChanges();
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        message.writeTo(bytes);
                        MimeMessage mime = new MimeMessage(Session.getInstance(new Properties()),
                                new ByteArrayInputStream(bytes.toByteArray()));
                        Assertions.assertEquals(rendered.getTitle(), mime.getSubject());
                        Multipart parts = (Multipart) mime.getContent();
                        Assertions.assertEquals(2, parts.getCount());
                        Assertions.assertTrue(
                                MimeUtility.decodeText(parts.getBodyPart(1).getFileName()).endsWith(".xlsx"));
                        if (type == ShowType.TABLE_ATTACHMENT) {
                            Assertions.assertTrue(
                                    ((String) parts.getBodyPart(0).getContent()).contains(rendered.getContent()));
                        }
                        try (XSSFWorkbook workbook = new XSSFWorkbook(parts.getBodyPart(1).getInputStream())) {
                            Assertions.assertEquals(sql ? "result" : "projectName",
                                    workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
                            Assertions.assertEquals(sql ? "Example task result" : "Historical project",
                                    workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
                        }
                        return null;
                    });
                    Assertions.assertTrue(operator.sendTemplateTestAlert(decoded).isSuccess());
                    transport.verify(() -> Transport.send(Mockito.any(Message.class)));
                }
            }
        }
    }

    @Test
    void ruleWithoutTemplateKeepsAutomaticOriginAndLegacyTabularSourcePerChannel() {
        AlertDao dao = Mockito.mock(AlertDao.class);
        AlertTemplateDao templates = Mockito.mock(AlertTemplateDao.class);
        AlertRuleDao rules = Mockito.mock(AlertRuleDao.class);
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        Alert event = event();
        event.setContent("[{\"key\":\"legacy value\"}]");
        event.setRuleId(7);
        event.setEventContext("{\"value\":\"rendered value\"}");
        Mockito.when(rules.queryById(7)).thenReturn(new AlertRule());
        Mockito.when(templates.queryBuiltIn(AlertType.TASK_FAILURE, AlertFormatType.JSON))
                .thenReturn(AlertTemplateServiceTest.template(99, AlertFormatType.JSON, "{\"value\":\"{{value}}\"}"));
        Mockito.when(dao.listInstanceByAlertGroupId(1))
                .thenReturn(java.util.Collections.singletonList(instance(10, 1)));
        Mockito.when(manager.getPluginName(1)).thenReturn(Optional.of("Http"));
        AlertChannel channel = Mockito.mock(AlertChannel.class);
        Mockito.when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        List<AlertData> sent = new ArrayList<>();
        Mockito.when(channel.process(Mockito.any())).thenAnswer(call -> {
            sent.add(((AlertInfo) call.getArgument(0)).getAlertData());
            return AlertResult.success();
        });
        Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(channel));
        new AlertSender(dao, manager, new AlertConfig(),
                new AlertTemplateServiceImpl(new AlertTemplateRenderer(), templates, rules)).sendEvent(event);
        Assertions.assertEquals(1, sent.size());
        Assertions.assertTrue(sent.get(0).isPreRendered());
        Assertions.assertFalse(sent.get(0).isExplicitTemplate());
        Assertions.assertEquals(event.getContent(), sent.get(0).getLegacyContent());
        Assertions.assertEquals("{\"value\":\"rendered value\"}", sent.get(0).getRenderedContent());
    }

    @Test
    void oneSnapshotRendersIndependentHtmlAndMarkdownChannels() {
        AlertDao dao = Mockito.mock(AlertDao.class);
        AlertTemplateDao templates = Mockito.mock(AlertTemplateDao.class);
        AlertRuleDao rules = Mockito.mock(AlertRuleDao.class);
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        AlertTemplateService service = new AlertTemplateServiceImpl(new AlertTemplateRenderer(), templates, rules);
        AlertSender sender = new AlertSender(dao, manager, new AlertConfig(), service);
        Alert alert = event();
        alert.setRuleId(1);
        alert.setEventContext("{\"ruleName\":\"failure\",\"value\":\"<unsafe>\"}");
        AlertRule rule = new AlertRule();
        rule.setChannelTemplateOverrides("{\"10\":1,\"DingTalk\":2}");
        Mockito.when(rules.queryById(1)).thenReturn(rule);
        Mockito.when(templates.queryById(1))
                .thenReturn(AlertTemplateServiceTest.template(1, AlertFormatType.HTML, "{{value}}"));
        Mockito.when(templates.queryById(2))
                .thenReturn(AlertTemplateServiceTest.template(2, AlertFormatType.MARKDOWN, "**{{value}}**"));
        Mockito.when(dao.listInstanceByAlertGroupId(1)).thenReturn(Arrays.asList(instance(10, 1), instance(11, 2)));
        Mockito.when(manager.getPluginName(1)).thenReturn(Optional.of("Email"));
        Mockito.when(manager.getPluginName(2)).thenReturn(Optional.of("DingTalk"));
        List<AlertData> sent = new ArrayList<>();
        AlertChannel channel = Mockito.mock(AlertChannel.class);
        Mockito.when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        Mockito.when(channel.process(Mockito.any())).thenAnswer(call -> {
            sent.add(((AlertInfo) call.getArgument(0)).getAlertData());
            return AlertResult.success();
        });
        Mockito.when(manager.getAlertChannel(Mockito.anyInt())).thenReturn(Optional.of(channel));
        sender.sendEvent(alert);
        Assertions.assertEquals(2, sent.size());
        Assertions.assertEquals("&lt;unsafe&gt;", sent.get(0).getRenderedContent());
        Assertions.assertEquals("**<unsafe\\>**", sent.get(1).getRenderedContent());
        Assertions.assertEquals(alert.getContent(), sent.get(0).getLegacyContent());
        Assertions.assertTrue(sent.get(0).isExplicitTemplate());
        Assertions.assertEquals(AlertFormatType.HTML, sent.get(0).getFormatType());
        Assertions.assertEquals(AlertFormatType.MARKDOWN, sent.get(1).getFormatType());
        Assertions.assertTrue(sent.stream().allMatch(AlertData::isPreRendered));
        Assertions.assertEquals(sent.get(0).getRawContext(), sent.get(1).getRawContext());
        Assertions.assertEquals(sent.get(0).getContent(), sent.get(0).getRenderedContent());
        Mockito.verify(dao).updateAlert(Mockito.eq(AlertStatus.EXECUTION_SUCCESS), Mockito.anyString(), Mockito.eq(10));
    }

    @Test
    void legacyNullAndBlankSnapshotsKeepTheExistingPayload() {
        AlertTemplateService renderer = Mockito.mock(AlertTemplateService.class);
        AlertSender sender = new AlertSender(Mockito.mock(AlertDao.class), Mockito.mock(AlertPluginManager.class),
                new AlertConfig(), renderer);
        Alert event = event();
        for (String snapshot : new String[]{null, "", "  "}) {
            event.setEventContext(snapshot);
            AlertData legacy = sender.getAlertData(event);
            Assertions.assertSame(legacy, sender.prepareAlertData(event, instance(1, 1), legacy));
            Assertions.assertFalse(legacy.isPreRendered());
            Assertions.assertEquals("legacy content", legacy.getContent());
        }
        Mockito.verifyNoInteractions(renderer);
        event.setEventContext("null");
        Assertions.assertThrows(NullPointerException.class, () -> sender.getAlertData(event));
        event.setEventContext("not JSON");
        Assertions.assertThrows(IllegalArgumentException.class, () -> sender.getAlertData(event));
    }

    @Test
    void templateTestSendUsesPreRenderedDataAndPropagatesDeliveryResult() {
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        AlertSender sender = new AlertSender(Mockito.mock(AlertDao.class), manager, new AlertConfig(),
                Mockito.mock(AlertTemplateService.class));
        List<AlertData> sent = new ArrayList<>();
        AlertChannel channel = Mockito.mock(AlertChannel.class);
        Mockito.when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        Mockito.when(channel.process(Mockito.any())).thenAnswer(call -> {
            AlertInfo info = call.getArgument(0);
            sent.add(info.getAlertData());
            Assertions.assertEquals("value", info.getAlertParams().get("key"));
            return AlertResult.success();
        });
        Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(channel));
        Assertions.assertTrue(
                sender.syncTemplateTestSend(1, "{\"key\":\"value\"}", "Preview", "Rendered", AlertFormatType.TEXT,
                        Collections.singletonMap("projectName", "Project"))
                        .isSuccess());
        Assertions.assertTrue(sent.get(0).isPreRendered());
        Assertions.assertTrue(sent.get(0).isExplicitTemplate());
        Assertions.assertEquals("Project", sent.get(0).getRawContext().get("projectName"));
        Assertions.assertEquals("Rendered", sent.get(0).getRenderedContent());
        Assertions.assertFalse(
                sender.syncTemplateTestSend(2, "{\"key\":\"value\"}", "Preview", "Rendered", AlertFormatType.TEXT)
                        .isSuccess());
    }

    @Test
    void templateTestSendRejectsNonObjectPluginParametersBeforeDelivery() {
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        AlertChannel channel = Mockito.mock(AlertChannel.class);
        Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(channel));
        Mockito.when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        AlertSender sender = new AlertSender(Mockito.mock(AlertDao.class), manager, new AlertConfig(),
                Mockito.mock(AlertTemplateService.class));
        for (String params : new String[]{"null", "[]", "not JSON"}) {
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> sender.syncTemplateTestSend(1, params, "title", "content", AlertFormatType.TEXT));
        }
        Mockito.verify(channel, Mockito.never()).process(Mockito.any());
    }

    @Test
    void fallbackWarningsReachThePersistedDeliveryLog() {
        AlertDao dao = Mockito.mock(AlertDao.class);
        AlertTemplateDao templates = Mockito.mock(AlertTemplateDao.class);
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        AlertTemplateService service =
                new AlertTemplateServiceImpl(new AlertTemplateRenderer(), templates, Mockito.mock(AlertRuleDao.class));
        AlertSender sender = new AlertSender(dao, manager, new AlertConfig(), service);
        Alert event = event();
        event.setTemplateId(1);
        event.setEventContext("{\"ruleName\":\"rule\"}");
        Mockito.when(dao.listInstanceByAlertGroupId(1))
                .thenReturn(java.util.Collections.singletonList(instance(10, 1)));
        Mockito.when(manager.getPluginName(1)).thenReturn(Optional.of("Email"));
        AlertChannel channel = Mockito.mock(AlertChannel.class);
        Mockito.when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        Mockito.when(channel.process(Mockito.any())).thenReturn(AlertResult.success());
        Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(channel));
        Mockito.when(templates.queryById(1))
                .thenReturn(AlertTemplateServiceTest.template(1, AlertFormatType.HTML, "{{#broken}}"));
        Mockito.when(templates.queryBuiltIn(AlertType.TASK_FAILURE, AlertFormatType.HTML))
                .thenReturn(AlertTemplateServiceTest.template(99, AlertFormatType.HTML, "safe"));
        sender.sendEvent(event);
        Mockito.verify(dao).updateAlert(Mockito.eq(AlertStatus.EXECUTION_SUCCESS),
                Mockito.contains("Built-in template fallback"), Mockito.eq(10));
    }

    @Test
    void aChannelRenderingFailureDoesNotPreventOtherChannelsFromSending() {
        AlertDao dao = Mockito.mock(AlertDao.class);
        AlertTemplateDao templates = Mockito.mock(AlertTemplateDao.class);
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        AlertTemplateService service =
                new AlertTemplateServiceImpl(new AlertTemplateRenderer(), templates, Mockito.mock(AlertRuleDao.class));
        AlertSender sender = new AlertSender(dao, manager, new AlertConfig(), service);
        Alert event = event();
        event.setEventContext("{\"ruleName\":\"rule\"}");
        AlertPluginInstance second = instance(11, 2);
        second.setDefaultTemplateId(2);
        Mockito.when(dao.listInstanceByAlertGroupId(1)).thenReturn(Arrays.asList(instance(10, 1), second));
        Mockito.when(manager.getPluginName(1)).thenReturn(Optional.of("Email"));
        Mockito.when(manager.getPluginName(2)).thenReturn(Optional.of("DingTalk"));
        AlertChannel missingTemplateChannel = Mockito.mock(AlertChannel.class);
        Mockito.when(missingTemplateChannel.supportsPreRenderedAlerts()).thenReturn(true);
        Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(missingTemplateChannel));
        Mockito.when(templates.queryById(2))
                .thenReturn(AlertTemplateServiceTest.template(2, AlertFormatType.MARKDOWN, "safe"));
        AlertChannel channel = Mockito.mock(AlertChannel.class);
        Mockito.when(channel.process(Mockito.any())).thenReturn(AlertResult.success());
        Mockito.when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        Mockito.when(manager.getAlertChannel(2)).thenReturn(Optional.of(channel));
        sender.sendEvent(event);
        Mockito.verify(channel).process(Mockito.any());
        Mockito.verify(dao).updateAlert(Mockito.eq(AlertStatus.EXECUTION_PARTIAL_SUCCESS), Mockito.anyString(),
                Mockito.eq(10));
    }

    @Test
    void unmodifiedThirdPartyChannelsKeepLegacyDataForNewEventSnapshots() {
        AlertDao dao = Mockito.mock(AlertDao.class);
        AlertTemplateService templates = Mockito.mock(AlertTemplateService.class);
        AlertPluginManager manager = Mockito.mock(AlertPluginManager.class);
        List<AlertData> sent = new ArrayList<>();
        AlertChannel thirdParty = info -> {
            sent.add(info.getAlertData());
            return AlertResult.success();
        };
        Mockito.when(manager.getAlertChannel(1)).thenReturn(Optional.of(thirdParty));
        Mockito.when(dao.listInstanceByAlertGroupId(1))
                .thenReturn(java.util.Collections.singletonList(instance(10, 1)));
        Alert event = event();
        event.setEventContext("{\"ruleName\":\"rule\"}");
        AlertSender sender = new AlertSender(dao, manager, new AlertConfig(), templates);
        sender.sendEvent(event);
        Assertions.assertEquals("legacy content", sent.get(0).getContent());
        Assertions.assertFalse(sent.get(0).isPreRendered());
        Assertions.assertNull(sent.get(0).getRawContext());
        Mockito.verifyNoInteractions(templates);
        Assertions.assertFalse(
                sender.syncTemplateTestSend(1, "{}", "title", "content", AlertFormatType.TEXT).isSuccess());
        Assertions.assertEquals(1, sent.size());
    }

    private Alert event() {
        Alert event = new Alert();
        event.setId(10);
        event.setAlertGroupId(1);
        event.setTitle("legacy title");
        event.setContent("legacy content");
        event.setAlertType(AlertType.TASK_FAILURE);
        return event;
    }

    private AlertPluginInstance instance(int id, int defineId) {
        AlertPluginInstance instance = new AlertPluginInstance(defineId, "{}", "instance-" + id);
        instance.setId(id);
        return instance;
    }
}
