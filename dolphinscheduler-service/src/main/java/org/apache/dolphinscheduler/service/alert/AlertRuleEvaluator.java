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

package org.apache.dolphinscheduler.service.alert;

import org.apache.dolphinscheduler.common.alert.AlertMetadataChangedEvent;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Local TTL snapshot. Invalid rule JSON is an actionable configuration error.
 * Project resource revocations apply on the next TTL refresh (60 seconds by default) or explicit invalidation.
 */
@Slf4j
@Component
public class AlertRuleEvaluator {

    private static final int MAX_CONTEXT_FIELD_LENGTH = 4096;
    private static final int MAX_TASK_RESULT_LENGTH = 64 * 1024;
    private static final int MAX_CONTEXT_BYTES = 4 * 1024 * 1024;

    private static final Set<String> CONDITIONS = new HashSet<>(Arrays.asList(
            "retryTimes", "minRetryTimes", "durationSeconds", "minDurationSeconds", "taskTypes", "taskCodes",
            "workflowStates", "migratedTaskResultTitle"));
    private final AlertRuleDao ruleDao;
    private final AlertDao alertDao;
    private final AlertContextProperties properties;
    private final Clock clock;
    private volatile Snapshot snapshot;
    private volatile long loadedAt;

    @Autowired
    public AlertRuleEvaluator(AlertRuleDao ruleDao, AlertDao alertDao, AlertContextProperties properties) {
        this(ruleDao, alertDao, properties, Clock.systemUTC());
    }

    public AlertRuleEvaluator(AlertRuleDao ruleDao, AlertDao alertDao, AlertContextProperties properties, Clock clock) {
        this.ruleDao = ruleDao;
        this.alertDao = alertDao;
        this.properties = properties;
        this.clock = clock;
    }

    @EventListener
    public void metadataChanged(AlertMetadataChangedEvent event) {
        invalidate();
    }

    public synchronized void invalidate() {
        snapshot = null;
    }

    private Snapshot currentSnapshot() {
        Snapshot current = snapshot;
        if (current != null && clock.millis() - loadedAt < properties.getRuleCacheTtlSeconds() * 1000) {
            return current;
        }
        synchronized (this) {
            current = snapshot;
            if (current == null || clock.millis() - loadedAt >= properties.getRuleCacheTtlSeconds() * 1000) {
                List<CachedRule> enabled =
                        ruleDao.queryEnabled().stream().map(CachedRule::new).collect(Collectors.toList());
                List<CachedRule> configured =
                        ruleDao.queryAll().stream().map(CachedRule::new).collect(Collectors.toList());
                configured.addAll(enabled);
                current = new Snapshot(Collections.unmodifiableList(enabled), Collections.unmodifiableList(configured));
                loadedAt = clock.millis();
                snapshot = current;
                log.debug("Refreshed {} enabled alert rules", enabled.size());
            }
            return current;
        }
    }

    private static final class Snapshot {

        private final List<CachedRule> enabled;
        private final List<CachedRule> configured;

        private Snapshot(List<CachedRule> enabled, List<CachedRule> configured) {
            this.enabled = enabled;
            this.configured = configured;
        }
    }

    public boolean hasPotentialMatch(AlertType type, Long project, Long workflow) {
        return currentSnapshot().enabled.stream().anyMatch(rule -> Boolean.TRUE.equals(rule.rule.getEnabled())
                && rule.targets(type, project, workflow));
    }

    public boolean hasTaskResultRule(Long project, Long workflow, long task) {
        return currentSnapshot().configured.stream().anyMatch(rule -> rule.targets(AlertType.TASK_RESULT, project,
                workflow)
                && (!rule.conditions.has("taskCodes") || CachedRule.contains(rule.conditions.get("taskCodes"), task)));
    }

    /** Non-persisting evaluation used by dry-run and the production firing path. */
    public List<AlertRule> evaluate(AlertTriggerEvent event) {
        return currentSnapshot().enabled.stream().filter(rule -> rule.matches(event)).map(rule -> rule.rule)
                .collect(Collectors.toList());
    }

    public static void validate(AlertRule rule) {
        new CachedRule(rule);
    }

    @Transactional
    public void fireLegacyTaskResult(AlertTriggerEvent event, int groupId, String title) {
        Alert alert = Alert.builder().alertType(AlertType.TASK_RESULT).alertGroupId(groupId)
                .projectCode((Long) event.getContext().get("projectCode"))
                .workflowDefinitionCode((Long) event.getContext().get("workflowDefinitionCode"))
                .workflowInstanceId((Integer) event.getContext().get("workflowInstanceId"))
                .taskInstanceId((Integer) event.getContext().get("taskInstanceId"))
                .title(title == null ? "SQL task result" : title)
                .content((String) event.getContext().get("taskResult"))
                .alertStatus(AlertStatus.WAIT_EXECUTION).warningType(WarningType.SUCCESS)
                .createTime(new Date(clock.millis())).updateTime(new Date(clock.millis())).build();
        if (alertDao.addAlert(alert) != 1) {
            throw new IllegalStateException("Unable to persist legacy SQL result alert");
        }
    }

    @Transactional
    public List<Alert> fire(AlertTriggerEvent event) {
        List<Alert> alerts = new ArrayList<>();
        for (AlertRule rule : evaluate(event)) {
            Map<String, Object> context = new LinkedHashMap<>(event.getContext());
            JsonNode condition = JSONUtils.parseObject(rule.getConditionConfig(), JsonNode.class);
            if (event.getAlertType() == AlertType.TASK_RESULT && condition != null
                    && condition.has("migratedTaskResultTitle")) {
                context.put("taskResultTitle", condition.get("migratedTaskResultTitle").asText());
            }
            context.put("severity", rule.getSeverity().name());
            context.put("ruleName", rule.getRuleName());
            List<String> truncated = new ArrayList<>();
            for (Map.Entry<String, Object> entry : context.entrySet()) {
                if (!(entry.getValue() instanceof String)) {
                    continue;
                }
                String value = (String) entry.getValue();
                int limit = entry.getKey().equals("taskResult") ? MAX_TASK_RESULT_LENGTH : MAX_CONTEXT_FIELD_LENGTH;
                if (value.length() > limit) {
                    int end = Character.isHighSurrogate(value.charAt(limit - 1)) ? limit - 1 : limit;
                    String preview = value.substring(0, end);
                    if (entry.getKey().equals("taskResult")) {
                        Map<String, Object> bounded = new LinkedHashMap<>();
                        bounded.put("truncated", true);
                        bounded.put("preview", preview);
                        entry.setValue(JSONUtils.toJsonString(Collections.singletonList(bounded)));
                    } else {
                        entry.setValue(preview);
                    }
                    truncated.add(entry.getKey());
                }
            }
            if (!truncated.isEmpty()) {
                context.put("contextTruncated", true);
                context.put("truncatedFields", String.join(",", truncated));
                log.warn("Truncated alert context fields {} for rule {}", truncated, rule.getId());
            }
            String snapshot = JSONUtils.toJsonString(context);
            if (snapshot.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_CONTEXT_BYTES) {
                throw new IllegalArgumentException("Alert context exceeds 4 MiB UTF-8 budget for rule " + rule.getId());
            }
            Map<String, String> legacy = new LinkedHashMap<>();
            context.forEach((key, value) -> {
                if (value != null) {
                    legacy.put(key, value.toString());
                }
            });
            Alert alert =
                    Alert.builder().ruleId(rule.getId()).templateId(rule.getTemplateId()).severity(rule.getSeverity())
                            .alertGroupId(rule.getAlertGroupId()).alertType(event.getAlertType())
                            .projectCode((Long) context.get("projectCode"))
                            .workflowDefinitionCode((Long) context.get("workflowDefinitionCode"))
                            .workflowInstanceId((Integer) context.get("workflowInstanceId"))
                            .taskInstanceId((Integer) context.get("taskInstanceId"))
                            .title(event.getAlertType() == AlertType.TASK_RESULT
                                    && nonBlank(context.get("taskResultTitle"))
                                            ? (String) context.get("taskResultTitle")
                                            : rule.getRuleName() + ": " + event.getAlertType().getDescp())
                            .content(
                                    event.getAlertType() == AlertType.TASK_RESULT && nonBlank(context.get("taskResult"))
                                            ? (String) context.get("taskResult")
                                            : JSONUtils.toJsonString(Collections.singletonList(legacy)))
                            .eventContext(snapshot).alertStatus(AlertStatus.WAIT_EXECUTION)
                            .warningType(event.getAlertType() == AlertType.WORKFLOW_INSTANCE_SUCCESS
                                    || event.getAlertType() == AlertType.TASK_SUCCESS
                                    || event.getAlertType() == AlertType.TASK_RESULT
                                            ? WarningType.SUCCESS
                                            : WarningType.FAILURE)
                            .createTime(new Date(clock.millis())).updateTime(new Date(clock.millis())).build();
            if (alertDao.addAlert(alert) != 1) {
                throw new IllegalStateException("Unable to persist alert for rule " + rule.getId());
            }
            alerts.add(alert);
            log.info("Triggered alert rule {} ({}) for event {} workflow {} task {}", rule.getId(), rule.getRuleName(),
                    event.getAlertType(), alert.getWorkflowInstanceId(), alert.getTaskInstanceId());
        }
        return alerts;
    }

    private static boolean nonBlank(Object value) {
        return value instanceof String && !((String) value).trim().isEmpty();
    }

    private static final class CachedRule {

        private final AlertRule rule;
        private final JsonNode workflows;
        private final JsonNode events;
        private final JsonNode conditions;

        private CachedRule(AlertRule rule) {
            this.rule = rule;
            Objects.requireNonNull(rule.getScopeType(), "scopeType");
            workflows = parse(rule.getWorkflowCodes(), true);
            events = parse(rule.getEventTypes(), true);
            conditions = parse(rule.getConditionConfig(), false);
            if (!events.isArray() || events.size() == 0 || !conditions.isObject() || !workflows.isArray()) {
                throw new IllegalArgumentException(
                        "Invalid eventTypes/workflowCodes/conditionConfig for rule " + rule.getRuleName());
            }
            if (rule.getScopeType() != AlertRuleScopeType.GLOBAL && rule.getProjectCode() == null
                    || rule.getScopeType() == AlertRuleScopeType.WORKFLOW && workflows.size() == 0) {
                throw new IllegalArgumentException("Project and workflow scope require their identifiers");
            }
            for (JsonNode event : events) {
                AlertType.valueOf(event.asText());
            }
            for (JsonNode code : workflows) {
                if (!code.isIntegralNumber() || code.asLong() <= 0) {
                    throw new IllegalArgumentException("workflowCodes must be positive integers");
                }
            }
            conditions.fields().forEachRemaining(entry -> {
                String key = entry.getKey();
                JsonNode value = entry.getValue();
                if (!CONDITIONS.contains(key)) {
                    throw new IllegalArgumentException("Unknown alert condition: " + key);
                }
                if (key.equals("migratedTaskResultTitle")) {
                    if (!value.isTextual() || value.asText().length() > 512) {
                        throw new IllegalArgumentException(
                                "migratedTaskResultTitle must be a title of at most 512 characters");
                    }
                    return;
                }
                if (key.equals("taskTypes") || key.equals("taskCodes") || key.equals("workflowStates")) {
                    if (!value.isArray() || value.size() == 0) {
                        throw new IllegalArgumentException(key + " must be a nonempty array");
                    }
                    for (JsonNode item : value) {
                        if (key.equals("taskCodes") ? !item.isIntegralNumber() || item.asLong() <= 0
                                : !item.isTextual() || item.asText().isEmpty()) {
                            throw new IllegalArgumentException("Invalid value for " + key);
                        }
                    }
                } else if (!value.isIntegralNumber() || value.asLong() < 0) {
                    throw new IllegalArgumentException(key + " must be a nonnegative integer");
                }
            });
        }

        private boolean targets(AlertType type, Long project, Long workflow) {
            return contains(events, type.name()) && (rule.getScopeType() == AlertRuleScopeType.GLOBAL
                    || Objects.equals(rule.getProjectCode(), project)
                            && (rule.getScopeType() != AlertRuleScopeType.WORKFLOW
                                    || contains(workflows, workflow)));
        }

        private boolean matches(AlertTriggerEvent event) {
            Map<String, Object> context = event.getContext();
            if (!Boolean.TRUE.equals(rule.getEnabled())
                    || rule.getScopeType() != AlertRuleScopeType.GLOBAL
                            && !Objects.equals(rule.getProjectCode(), context.get("projectCode"))
                    || rule.getScopeType() == AlertRuleScopeType.WORKFLOW
                            && !contains(workflows, context.get("workflowDefinitionCode"))
                    || !contains(events, event.getAlertType().name())) {
                return false;
            }
            Iterator<Map.Entry<String, JsonNode>> iterator = conditions.fields();
            while (iterator.hasNext()) {
                Map.Entry<String, JsonNode> entry = iterator.next();
                String key = entry.getKey();
                if (key.equals("migratedTaskResultTitle")) {
                    continue;
                }
                JsonNode expected = entry.getValue();
                String field = key.equals("taskTypes") ? "taskType"
                        : key.equals("taskCodes") ? "taskCode"
                                : key.equals("workflowStates") ? "workflowExecutionStatus"
                                        : key.equals("retryTimes") || key.equals("minRetryTimes") ? "retryTimes"
                                                : "duration";
                Object actual = context.get(field);
                if (expected.isArray()) {
                    if (!contains(expected, actual)) {
                        return false;
                    }
                } else if (!(actual instanceof Number) || ((Number) actual).longValue() < expected.asLong()) {
                    return false;
                }
            }
            return true;
        }

        private static boolean contains(JsonNode values, Object actual) {
            if (actual == null) {
                return false;
            }
            for (JsonNode value : values) {
                if (value.asText().equals(actual.toString())) {
                    return true;
                }
            }
            return false;
        }

        private static JsonNode parse(String json, boolean array) {
            JsonNode parsed = JSONUtils
                    .parseObject(json == null || json.trim().isEmpty() ? (array ? "[]" : "{}") : json, JsonNode.class);
            if (parsed == null) {
                throw new IllegalArgumentException("Invalid alert rule JSON: " + json);
            }
            return parsed;
        }
    }
}
