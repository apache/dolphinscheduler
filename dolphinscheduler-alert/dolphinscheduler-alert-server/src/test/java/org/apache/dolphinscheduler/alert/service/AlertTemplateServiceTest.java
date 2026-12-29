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

import org.apache.dolphinscheduler.alert.service.impl.AlertTemplateServiceImpl;
import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.alert.template.RenderedAlert;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;

import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import com.google.common.base.Ticker;

class AlertTemplateServiceTest {

    private AlertTemplateDao templates;
    private AlertRuleDao rules;
    private AlertTemplateRenderer renderer;
    private AlertTemplateService service;
    private Alert alert;
    private AlertPluginInstance instance;
    private AlertRule rule;
    private AtomicLong clock;

    @BeforeEach
    void setup() {
        templates = Mockito.mock(AlertTemplateDao.class);
        rules = Mockito.mock(AlertRuleDao.class);
        renderer = Mockito.spy(new AlertTemplateRenderer());
        clock = new AtomicLong();
        service = new AlertTemplateServiceImpl(renderer, templates, rules, 1000, new Ticker() {

            public long read() {
                return clock.get();
            }
        });
        alert = new Alert();
        alert.setId(10);
        alert.setAlertType(AlertType.TASK_FAILURE);
        alert.setRuleId(7);
        instance = new AlertPluginInstance();
        instance.setId(10);
        rule = new AlertRule();
        rule.setTemplateId(4);
        Mockito.when(rules.queryById(7)).thenReturn(rule);
        for (int id = 1; id <= 5; id++) {
            Mockito.lenient().when(templates.queryById(id))
                    .thenReturn(template(id, AlertFormatType.TEXT, "template-" + id));
        }
        Mockito.lenient().when(templates.queryBuiltIn(AlertType.TASK_FAILURE, AlertFormatType.HTML))
                .thenReturn(template(99, AlertFormatType.HTML, "built-in {{value}}"));
    }

    @Test
    void explicitTemplateMetadataTracksEverySelectionLevelAndAutomaticDefault() {
        Assertions.assertTrue(render().isExplicitTemplate());
        rule.setTemplateId(null);
        service.invalidateAll();
        Assertions.assertFalse(render().isExplicitTemplate());
        instance.setDefaultTemplateId(5);
        Assertions.assertTrue(render().isExplicitTemplate());
        instance.setDefaultTemplateId(null);
        alert.setTemplateId(3);
        Assertions.assertTrue(render().isExplicitTemplate());
        alert.setTemplateId(null);
        rule.setChannelTemplateOverrides("{\"Email\":2}");
        service.invalidateAll();
        Assertions.assertTrue(render().isExplicitTemplate());
        rule.setChannelTemplateOverrides("{\"10\":1}");
        service.invalidateAll();
        Assertions.assertTrue(render().isExplicitTemplate());
    }

    @Test
    void instanceOverrideWinsOverPluginNameAndBothPrimaryTemplatesAndInstanceDefault() {
        rule.setChannelTemplateOverrides("{\"10\":1,\"Email\":2}");
        alert.setTemplateId(3);
        instance.setDefaultTemplateId(5);
        Assertions.assertEquals("template-1", render().getContent());
    }

    @Test
    void pluginNameOverrideWinsOverPrimaryTemplate() {
        rule.setChannelTemplateOverrides("{\"Email\":2}");
        alert.setTemplateId(3);
        Assertions.assertEquals("template-2", render().getContent());
    }

    @Test
    void alertPrimaryThenRulePrimaryThenInstanceDefaultThenBuiltIn() {
        alert.setTemplateId(3);
        instance.setDefaultTemplateId(5);
        Assertions.assertEquals("template-3", render().getContent());
        alert.setTemplateId(null);
        Assertions.assertEquals("template-4", render().getContent());
        rule.setTemplateId(null);
        service.invalidateRule(7);
        Assertions.assertEquals("template-5", render().getContent());
        instance.setDefaultTemplateId(null);
        Assertions.assertEquals("built-in &lt;&amp;", render().getContent());
        Mockito.verify(templates).queryBuiltIn(AlertType.TASK_FAILURE, AlertFormatType.HTML);
    }

    @Test
    void compiledTemplatesAndParsedRulesHaveTtlAndExplicitInvalidation() {
        rule.setChannelTemplateOverrides("{\"10\":1}");
        Assertions.assertEquals("template-1", render().getContent());
        rule.setChannelTemplateOverrides("{\"10\":2}");
        Assertions.assertEquals("template-1", render().getContent());
        Mockito.verify(templates, Mockito.times(1)).queryById(1);
        Mockito.verify(renderer, Mockito.times(1)).compile(Mockito.any(AlertTemplate.class));
        Mockito.verify(rules, Mockito.times(1)).queryById(7);
        service.invalidateRule(7);
        Assertions.assertEquals("template-2", render().getContent());
        Mockito.when(templates.queryById(2)).thenReturn(template(2, AlertFormatType.TEXT, "changed"));
        Assertions.assertEquals("template-2", render().getContent());
        service.invalidateTemplate(2);
        Assertions.assertEquals("changed", render().getContent());
        clock.set(TimeUnit.SECONDS.toNanos(2));
        Assertions.assertEquals("changed", render().getContent());
        Mockito.verify(templates, Mockito.times(3)).queryById(2);
        Mockito.verify(rules, Mockito.times(3)).queryById(7);
        service.invalidateAll();
        render();
        Mockito.verify(templates, Mockito.times(4)).queryById(2);
    }

    @Test
    void invalidCustomTemplateFallsBackAndExposesTheError() {
        rule.setTemplateId(3);
        Mockito.when(templates.queryById(3)).thenReturn(template(3, AlertFormatType.TEXT, "{{#invalid}}"));
        RenderedAlert result = render();
        Assertions.assertTrue(result.isFallbackUsed());
        Assertions.assertNotNull(result.getRenderingError());
        Assertions.assertEquals("built-in &lt;&amp;", result.getContent());
    }

    @Test
    void unknownTemplateAndInvalidOverridesUseBuiltInFallback() {
        rule.setTemplateId(100);
        Assertions.assertTrue(render().isFallbackUsed());
        rule.setChannelTemplateOverrides("not JSON");
        service.invalidateRule(7);
        Assertions.assertTrue(render().isFallbackUsed());
    }

    @Test
    void defaultFormatsAreChannelSpecific() {
        Assertions.assertEquals(AlertFormatType.HTML, AlertTemplateServiceImpl.defaultFormatForPlugin("Email"));
        Assertions.assertEquals(AlertFormatType.JSON, AlertTemplateServiceImpl.defaultFormatForPlugin("HTTP"));
        Assertions.assertEquals(AlertFormatType.MARKDOWN, AlertTemplateServiceImpl.defaultFormatForPlugin("DingTalk"));
        Assertions.assertEquals(AlertFormatType.TEXT, AlertTemplateServiceImpl.defaultFormatForPlugin("custom"));
    }

    private RenderedAlert render() {
        return service.render(alert, instance, "Email", Collections.singletonMap("value", "<&"));
    }

    static AlertTemplate template(int id, AlertFormatType format, String content) {
        AlertTemplate result = new AlertTemplate();
        result.setId(id);
        result.setFormatType(format);
        result.setTitleTemplate("{{ruleName}}");
        result.setContentTemplate(content);
        return result;
    }
}
