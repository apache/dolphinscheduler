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

package org.apache.dolphinscheduler.alert.service.impl;

import org.apache.dolphinscheduler.alert.service.AlertTemplateService;
import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer.CompiledAlertTemplate;
import org.apache.dolphinscheduler.alert.template.RenderedAlert;
import org.apache.dolphinscheduler.common.alert.AlertMetadataChangedEvent;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.Value;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.google.common.base.Ticker;
import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;

/** Server-local caches only read alert metadata, never workflow/task business tables. */
@Service
public class AlertTemplateServiceImpl implements AlertTemplateService {

    private final AlertTemplateRenderer renderer;
    private final LoadingCache<Integer, CompiledAlertTemplate> templates;
    private final LoadingCache<Integer, Optional<CachedRule>> rules;
    private final LoadingCache<String, CompiledAlertTemplate> builtIns;

    @Autowired
    public AlertTemplateServiceImpl(AlertTemplateRenderer renderer, AlertTemplateDao templateDao,
                                    AlertRuleDao ruleDao) {
        this(renderer, templateDao, ruleDao, 60000, Ticker.systemTicker());
    }

    public AlertTemplateServiceImpl(AlertTemplateRenderer renderer, AlertTemplateDao templateDao, AlertRuleDao ruleDao,
                                    long ttlMillis, Ticker ticker) {
        this.renderer = renderer;
        templates = CacheBuilder.newBuilder().maximumSize(1000).ticker(ticker)
                .expireAfterWrite(ttlMillis, TimeUnit.MILLISECONDS)
                .build(new CacheLoader<Integer, CompiledAlertTemplate>() {

                    public CompiledAlertTemplate load(Integer id) {
                        AlertTemplate template = templateDao.queryById(id);
                        if (template == null) {
                            throw new IllegalArgumentException("Alert template not found: " + id);
                        }
                        return renderer.compile(template);
                    }
                });
        rules = CacheBuilder.newBuilder().maximumSize(1000).ticker(ticker)
                .expireAfterWrite(ttlMillis, TimeUnit.MILLISECONDS)
                .build(new CacheLoader<Integer, Optional<CachedRule>>() {

                    public Optional<CachedRule> load(Integer id) {
                        AlertRule rule = ruleDao.queryById(id);
                        if (rule == null) {
                            return Optional.empty();
                        }
                        Map<String, Integer> overrides = rule.getChannelTemplateOverrides() == null
                                ? Collections.emptyMap()
                                : JSONUtils.parseObject(rule.getChannelTemplateOverrides(),
                                        new TypeReference<Map<String, Integer>>() {
                                        });
                        return Optional
                                .of(new CachedRule(rule.getTemplateId(), Collections.unmodifiableMap(overrides)));
                    }
                });
        builtIns = CacheBuilder.newBuilder().maximumSize(128).ticker(ticker)
                .expireAfterWrite(ttlMillis, TimeUnit.MILLISECONDS)
                .build(new CacheLoader<String, CompiledAlertTemplate>() {

                    public CompiledAlertTemplate load(String key) {
                        String[] parts = key.split(":");
                        AlertTemplate template = templateDao.queryBuiltIn(AlertType.valueOf(parts[0]),
                                AlertFormatType.valueOf(parts[1]));
                        if (template == null) {
                            throw new IllegalStateException("Built-in alert template not found: " + key);
                        }
                        return renderer.compile(template);
                    }
                });
    }

    @Override
    public RenderedAlert render(Alert alert, AlertPluginInstance instance, String pluginName,
                                Map<String, Object> context) {
        AlertFormatType format = defaultFormatForPlugin(pluginName);
        String builtInKey = alert.getAlertType().name() + ":" + format.name();
        AtomicBoolean explicitTemplate = new AtomicBoolean();
        RenderedAlert rendered = renderer.renderWithFallback(() -> {
            CachedRule rule = alert.getRuleId() == null ? null : rules.getUnchecked(alert.getRuleId()).orElse(null);
            Integer templateId = null;
            if (rule != null) {
                templateId = rule.getOverrides().get(String.valueOf(instance.getId()));
                if (templateId == null) {
                    templateId = rule.getOverrides().get(pluginName);
                }
            }
            if (templateId == null) {
                templateId = alert.getTemplateId() != null ? alert.getTemplateId()
                        : rule == null ? null : rule.getTemplateId();
            }
            if (templateId == null) {
                templateId = instance.getDefaultTemplateId();
            }
            explicitTemplate.set(templateId != null);
            return templateId == null ? builtIns.getUnchecked(builtInKey) : templates.getUnchecked(templateId);
        }, () -> builtIns.getUnchecked(builtInKey), context);
        return rendered.withExplicitTemplate(explicitTemplate.get());
    }

    @Value
    private static class CachedRule {

        Integer templateId;
        Map<String, Integer> overrides;
    }

    public static AlertFormatType defaultFormatForPlugin(String pluginName) {
        switch (pluginName.toLowerCase(Locale.ROOT)) {
            case "email":
                return AlertFormatType.HTML;
            case "http":
                return AlertFormatType.JSON;
            case "dingtalk":
            case "feishu":
            case "wechat":
            case "slack":
            case "webexteams":
                return AlertFormatType.MARKDOWN;
            default:
                return AlertFormatType.TEXT;
        }
    }

    @Override
    public void invalidateTemplate(int id) {
        templates.invalidate(id);
        builtIns.invalidateAll();
    }

    @Override
    public void invalidateRule(int id) {
        rules.invalidate(id);
    }

    @Override
    public void invalidateAll() {
        templates.invalidateAll();
        rules.invalidateAll();
        builtIns.invalidateAll();
    }

    @EventListener
    public void onMetadataChanged(AlertMetadataChangedEvent event) {
        if (event.getTemplateId() != null) {
            invalidateTemplate(event.getTemplateId());
        }
        if (event.getRuleId() != null) {
            invalidateRule(event.getRuleId());
        }
    }
}
