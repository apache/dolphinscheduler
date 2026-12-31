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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.alert.api.AlertChannel;
import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertInfo;
import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.alert.config.AlertConfig;
import org.apache.dolphinscheduler.alert.plugin.AlertPluginManager;
import org.apache.dolphinscheduler.alert.service.impl.AlertTemplateServiceImpl;
import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.service.alert.AlertContextProperties;
import org.apache.dolphinscheduler.service.alert.AlertRuleEvaluator;
import org.apache.dolphinscheduler.service.alert.AlertTriggerEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/** Production rule evaluation, persisted JSON snapshot, template selection and channel dispatch in one test. */
class AlertRuleDispatchIntegrationTest {

    @Test
    void oneRuleEventRendersDistinctHtmlAndMarkdownPayloadsFromTheSameSnapshot() {
        AlertRule rule = new AlertRule();
        rule.setId(1);
        rule.setRuleName("Failure rule");
        rule.setScopeType(AlertRuleScopeType.PROJECT);
        rule.setProjectCode(100L);
        rule.setEnabled(true);
        rule.setAlertGroupId(2);
        rule.setSeverity(AlertSeverity.CRITICAL);
        rule.setEventTypes("[\"TASK_FAILURE\"]");
        rule.setChannelTemplateOverrides("{\"Email\":10,\"DingTalk\":11}");
        AlertRuleDao rules = mock(AlertRuleDao.class);
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        when(rules.queryById(1)).thenReturn(rule);
        AlertDao alerts = mock(AlertDao.class);
        when(alerts.addAlert(any())).thenAnswer(call -> {
            ((Alert) call.getArgument(0)).setId(100);
            return 1;
        });
        AlertRuleEvaluator evaluator = new AlertRuleEvaluator(rules, alerts, new AlertContextProperties());
        org.apache.dolphinscheduler.common.alert.AlertContext context =
                AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_FAILURE);
        context.setTaskName("<broken>");
        Alert event = evaluator.fire(new AlertTriggerEvent(context)).get(0);
        context.setTaskName("changed after persistence");
        AlertTemplateDao templates = mock(AlertTemplateDao.class);
        for (int id : new int[]{10, 11}) {
            AlertTemplate template = new AlertTemplate();
            template.setId(id);
            template.setAlertType(AlertType.TASK_FAILURE);
            template.setFormatType(id == 10 ? AlertFormatType.HTML : AlertFormatType.MARKDOWN);
            template.setTitleTemplate("{{ruleName}}");
            template.setContentTemplate(id == 10 ? "<b>{{taskName}}</b>" : "**{{taskName}}**");
            when(templates.queryById(id)).thenReturn(template);
        }
        AlertPluginInstance email = new AlertPluginInstance(1, "{}", "email");
        email.setId(20);
        AlertPluginInstance ding = new AlertPluginInstance(2, "{}", "ding");
        ding.setId(21);
        when(alerts.listInstanceByAlertGroupId(2)).thenReturn(Arrays.asList(email, ding));
        AlertPluginManager plugins = mock(AlertPluginManager.class);
        when(plugins.getPluginName(1)).thenReturn(Optional.of("Email"));
        when(plugins.getPluginName(2)).thenReturn(Optional.of("DingTalk"));
        List<AlertData> payloads = new ArrayList<>();
        AlertChannel channel = mock(AlertChannel.class);
        when(channel.supportsPreRenderedAlerts()).thenReturn(true);
        when(channel.process(any())).thenAnswer(call -> {
            payloads.add(((AlertInfo) call.getArgument(0)).getAlertData());
            return AlertResult.success();
        });
        when(plugins.getAlertChannel(anyInt())).thenReturn(Optional.of(channel));
        AlertSender sender = new AlertSender(alerts, plugins, new AlertConfig(),
                new AlertTemplateServiceImpl(new AlertTemplateRenderer(), templates, rules));
        sender.sendEvent(event);
        assertEquals(2, payloads.size());
        assertEquals("<b>&lt;broken&gt;</b>", payloads.get(0).getRenderedContent());
        assertEquals("**<broken\\>**", payloads.get(1).getRenderedContent());
        assertEquals(payloads.get(0).getRawContext(), payloads.get(1).getRawContext());
        assertEquals("Failure rule", payloads.get(0).getRenderedTitle());
        verify(alerts).updateAlert(eq(AlertStatus.EXECUTION_SUCCESS), anyString(), eq(100));
    }
}
