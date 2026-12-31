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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.alert.AlertMetadataChangedEvent;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fasterxml.jackson.databind.JsonNode;

class AlertRuleEvaluatorTest {

    private final AlertRuleDao rules = mock(AlertRuleDao.class);
    private final AlertDao alerts = mock(AlertDao.class);
    private final AlertContextProperties properties = new AlertContextProperties();
    private final Clock clock = mock(Clock.class);
    private final AlertRuleEvaluator evaluator = new AlertRuleEvaluator(rules, alerts, properties, clock);

    private AlertRule rule() {
        AlertRule rule = new AlertRule();
        rule.setId(1);
        rule.setRuleName("Rule");
        rule.setEnabled(true);
        rule.setScopeType(AlertRuleScopeType.GLOBAL);
        rule.setEventTypes("[\"TASK_FAILURE\"]");
        rule.setConditionConfig("{}");
        rule.setSeverity(AlertSeverity.CRITICAL);
        rule.setAlertGroupId(2);
        rule.setTemplateId(3);
        return rule;
    }

    private AlertContext context() {
        return AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_FAILURE);
    }

    @Test
    void migratedPreferenceAndExplicitScheduleScopesNeverOverlap() {
        AlertRule schedule = rule();
        schedule.setScopeType(AlertRuleScopeType.WORKFLOW);
        schedule.setProjectCode(100L);
        schedule.setWorkflowCodes("[10]");
        schedule.setEventTypes("[\"WORKFLOW_INSTANCE_FAILURE\"]");
        AlertRule preference = rule();
        preference.setScopeType(AlertRuleScopeType.WORKFLOW);
        preference.setProjectCode(100L);
        preference.setWorkflowCodes("[30]");
        preference.setEventTypes(schedule.getEventTypes());
        when(rules.queryEnabled()).thenReturn(Arrays.asList(schedule, preference));
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.WORKFLOW_INSTANCE_FAILURE);
        context.setWorkflowDefinitionCode(10L);
        assertEquals(1, evaluator.evaluate(new AlertTriggerEvent(context)).size());
        context.setWorkflowDefinitionCode(20L);
        assertTrue(evaluator.evaluate(new AlertTriggerEvent(context)).isEmpty());
        context.setWorkflowDefinitionCode(30L);
        assertEquals(1, evaluator.evaluate(new AlertTriggerEvent(context)).size());
    }

    @Test
    void disabledSqlRuleStillOwnsRoutingAndPotentialMatchIgnoresExpensiveConditions() {
        AlertRule configured = rule();
        configured.setEnabled(false);
        configured.setScopeType(AlertRuleScopeType.WORKFLOW);
        configured.setProjectCode(100L);
        configured.setWorkflowCodes("[200]");
        configured.setEventTypes("[\"TASK_RESULT\"]");
        configured.setConditionConfig("{\"taskCodes\":[300],\"minRetryTimes\":99}");
        when(rules.queryAll()).thenReturn(Collections.singletonList(configured));
        when(rules.queryEnabled()).thenReturn(Collections.emptyList());
        assertTrue(evaluator.hasTaskResultRule(100L, 200L, 300L));
        org.junit.jupiter.api.Assertions.assertFalse(evaluator.hasTaskResultRule(100L, 201L, 300L));
        org.junit.jupiter.api.Assertions.assertFalse(evaluator.hasPotentialMatch(AlertType.TASK_RESULT, 100L, 200L));
        configured.setEnabled(true);
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(configured));
        evaluator.invalidate();
        assertTrue(evaluator.hasPotentialMatch(AlertType.TASK_RESULT, 100L, 200L));
        org.junit.jupiter.api.Assertions.assertFalse(evaluator.hasPotentialMatch(AlertType.TASK_FAILURE, 100L, 200L));
    }

    @Test
    void sqlRowsAndMigratedTitleRemainLegacyCompatibleAndDoNotSelectBodyTemplate() {
        AlertRule rule = rule();
        rule.setTemplateId(null);
        rule.setEventTypes("[\"TASK_RESULT\"]");
        rule.setConditionConfig("{\"migratedTaskResultTitle\":\"Report {{literal}}\"}");
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        when(alerts.addAlert(any())).thenReturn(1);
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
        context.setTaskResultTitle("task query result sets");
        context.setTaskResult("[{\"value\":42}]");
        Alert fired = evaluator.fire(new AlertTriggerEvent(context)).get(0);
        assertEquals("Report {{literal}}", fired.getTitle());
        assertEquals(context.getTaskResult(), fired.getContent());
        org.junit.jupiter.api.Assertions.assertNull(fired.getTemplateId());
        assertEquals("Report {{literal}}", JSONUtils.toMap(fired.getEventContext()).get("taskResultTitle"));
    }

    @Test
    void emojiRuleNamesAndOversizedSqlResultsProduceValidBoundedJson() {
        AlertRule rule = rule();
        rule.setRuleName("告警 🚨");
        rule.setEventTypes("[\"TASK_RESULT\"]");
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        when(alerts.addAlert(any())).thenReturn(1);
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
        context.setTaskResult(String.join("", Collections.nCopies(100000, "🚨\n\"")));
        List<Alert> fired = evaluator.fire(new AlertTriggerEvent(context));
        assertEquals("Query result", fired.get(0).getTitle());
        JsonNode snapshot = JSONUtils.parseObject(fired.get(0).getEventContext(),
                JsonNode.class);
        assertTrue(snapshot.get("contextTruncated").asBoolean());
        assertTrue(JSONUtils.parseObject(snapshot.get("taskResult").asText(),
                JsonNode.class).isArray());
        assertTrue(fired.get(0).getEventContext().getBytes(StandardCharsets.UTF_8).length < 4194304);
    }

    @Test
    void migratedSqlRuleRoutesOnlyItsTaskAndSnapshotsLegacyTitleLiterally() {
        AlertRule rule = rule();
        rule.setScopeType(AlertRuleScopeType.WORKFLOW);
        rule.setProjectCode(100L);
        rule.setWorkflowCodes("[200]");
        rule.setEventTypes("[\"TASK_RESULT\"]");
        rule.setConditionConfig("{\"taskCodes\":[300]}");
        rule.setAlertGroupId(99);
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        when(alerts.addAlert(any())).thenReturn(1);
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
        context.setTaskCode(300L);
        context.setTaskResult("[{\"value\":42}]");
        context.setTaskResultTitle("Report {{literal}}");
        List<Alert> fired = evaluator.fire(new AlertTriggerEvent(context));
        assertEquals(99, fired.get(0).getAlertGroupId());
        assertEquals("Report {{literal}}", JSONUtils.toMap(fired.get(0).getEventContext()).get("taskResultTitle"));
        context.setTaskCode(301L);
        assertTrue(evaluator.fire(new AlertTriggerEvent(context)).isEmpty());
        verify(alerts).addAlert(any());
    }

    @Test
    void legacySqlFallbackRetainsItsDestinationTitleAndJsonArray() {
        when(alerts.addAlert(any())).thenReturn(1);
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT);
        context.setTaskResult("[{\"result\":42}]");
        evaluator.fireLegacyTaskResult(new AlertTriggerEvent(context), 99, "Report {{literal}}");
        ArgumentCaptor<Alert> captured = ArgumentCaptor.forClass(Alert.class);
        verify(alerts).addAlert(captured.capture());
        assertEquals(99, captured.getValue().getAlertGroupId());
        assertEquals(context.getProjectCode(), captured.getValue().getProjectCode());
        assertEquals(context.getWorkflowDefinitionCode(), captured.getValue().getWorkflowDefinitionCode());
        assertEquals(context.getWorkflowInstanceId(), captured.getValue().getWorkflowInstanceId());
        assertEquals(context.getTaskInstanceId(), captured.getValue().getTaskInstanceId());
        assertEquals("Report {{literal}}", captured.getValue().getTitle());
        assertEquals(context.getTaskResult(), captured.getValue().getContent());
        assertEquals(AlertType.TASK_RESULT, captured.getValue().getAlertType());
        org.junit.jupiter.api.Assertions.assertNull(captured.getValue().getEventContext());
    }

    @Test
    void migratedTimeoutRuleMatchesOnlyItsWorkflow() {
        AlertRule rule = rule();
        rule.setScopeType(AlertRuleScopeType.WORKFLOW);
        rule.setProjectCode(100L);
        rule.setWorkflowCodes("[200]");
        rule.setEventTypes("[\"WORKFLOW_INSTANCE_TIMEOUT\"]");
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.WORKFLOW_INSTANCE_TIMEOUT);
        assertEquals(1, evaluator.evaluate(new AlertTriggerEvent(context)).size());
        context.setWorkflowDefinitionCode(201L);
        assertTrue(evaluator.evaluate(new AlertTriggerEvent(context)).isEmpty());
    }

    @Test
    void scopeEventAndEnabledMatching() {
        AlertRule global = rule();
        AlertRule project = rule();
        project.setScopeType(AlertRuleScopeType.PROJECT);
        project.setProjectCode(100L);
        AlertRule workflow = rule();
        workflow.setScopeType(AlertRuleScopeType.WORKFLOW);
        workflow.setProjectCode(100L);
        workflow.setWorkflowCodes("[200]");
        AlertRule disabled = rule();
        disabled.setEnabled(false);
        when(rules.queryEnabled()).thenReturn(Arrays.asList(global, project, workflow, disabled));
        assertEquals(3, evaluator.evaluate(new AlertTriggerEvent(context())).size());
        AlertContext otherProject = context();
        otherProject.setProjectCode(999L);
        assertEquals(Collections.singletonList(global), evaluator.evaluate(new AlertTriggerEvent(otherProject)));
        AlertContext otherWorkflow = context();
        otherWorkflow.setWorkflowDefinitionCode(999L);
        assertEquals(2, evaluator.evaluate(new AlertTriggerEvent(otherWorkflow)).size());
        AlertContext success = context();
        success.setAlertType(AlertType.TASK_SUCCESS);
        assertTrue(evaluator.evaluate(new AlertTriggerEvent(success)).isEmpty());
        verifyNoInteractions(alerts);
    }

    @Test
    void migrationConditionsAndAliasesHaveThresholdSemantics() {
        Map<String, Boolean> cases = new LinkedHashMap<>();
        cases.put("{\"taskCodes\":[500]}", true);
        cases.put("{\"taskCodes\":[501]}", false);
        cases.put("{\"taskTypes\":[\"SHELL\"]}", true);
        cases.put("{\"taskTypes\":[\"SQL\"]}", false);
        cases.put("{\"workflowStates\":[\"FAILURE\"]}", true);
        cases.put("{\"workflowStates\":[\"SUCCESS\"]}", false);
        cases.put("{\"retryTimes\":1}", true);
        cases.put("{\"minRetryTimes\":2}", false);
        cases.put("{\"durationSeconds\":60}", true);
        cases.put("{\"minDurationSeconds\":61}", false);
        cases.put("{\"taskCodes\":[500],\"taskTypes\":[\"SHELL\"],\"minDurationSeconds\":59,\"minRetryTimes\":1}",
                true);
        for (Map.Entry<String, Boolean> entry : cases.entrySet()) {
            AlertRule rule = rule();
            rule.setConditionConfig(entry.getKey());
            when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
            evaluator.invalidate();
            assertEquals(entry.getValue(), !evaluator.evaluate(new AlertTriggerEvent(context())).isEmpty(),
                    entry.getKey());
        }
        AlertContext missing = context();
        missing.setRetryTimes(null);
        AlertRule rule = rule();
        rule.setConditionConfig("{\"retryTimes\":0}");
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule));
        evaluator.invalidate();
        assertTrue(evaluator.evaluate(new AlertTriggerEvent(missing)).isEmpty());
    }

    @Test
    void ttlAndExplicitInvalidationRefreshTheSnapshot() {
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule()));
        when(clock.millis()).thenReturn(1000L);
        evaluator.evaluate(new AlertTriggerEvent(context()));
        evaluator.evaluate(new AlertTriggerEvent(context()));
        verify(rules, times(1)).queryEnabled();
        when(clock.millis()).thenReturn(61000L);
        evaluator.evaluate(new AlertTriggerEvent(context()));
        verify(rules, times(2)).queryEnabled();
        evaluator.invalidate();
        evaluator.evaluate(new AlertTriggerEvent(context()));
        verify(rules, times(3)).queryEnabled();
    }

    @Test
    void projectMetadataChangesInvalidateTheEnabledRuleSnapshot() {
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule()), Collections.emptyList());
        assertEquals(1, evaluator.evaluate(new AlertTriggerEvent(context())).size());
        evaluator.metadataChanged(new AlertMetadataChangedEvent(null, null));
        assertTrue(evaluator.evaluate(new AlertTriggerEvent(context())).isEmpty());
        verify(rules, times(2)).queryEnabled();
    }

    @Test
    void firingFreezesPerRuleMetadataAndKeepsLegacyArrayPayload() {
        AlertRule first = rule();
        AlertRule second = rule();
        second.setId(2);
        second.setRuleName("Other");
        second.setSeverity(AlertSeverity.INFO);
        when(rules.queryEnabled()).thenReturn(Arrays.asList(first, second));
        when(alerts.addAlert(any())).thenReturn(1);
        AlertContext mutable = context();
        AlertTriggerEvent event = new AlertTriggerEvent(mutable);
        mutable.setTaskName("changed after emission");
        List<Alert> fired = evaluator.fire(event);
        assertEquals(2, fired.size());
        assertEquals(1, fired.get(0).getRuleId());
        assertEquals(3, fired.get(0).getTemplateId());
        assertEquals(400, fired.get(0).getTaskInstanceId());
        assertEquals(AlertStatus.WAIT_EXECUTION, fired.get(0).getAlertStatus());
        Map snapshot = JSONUtils.parseObject(fired.get(0).getEventContext(), Map.class);
        assertEquals("Example task", snapshot.get("taskName"));
        assertEquals("CRITICAL", snapshot.get("severity"));
        assertEquals("Rule", snapshot.get("ruleName"));
        assertTrue(fired.get(0).getContent().startsWith("["));
        assertTrue(fired.get(1).getEventContext().contains("Other"));
        assertEquals("Example rule", event.getContext().get("ruleName"));
        verify(alerts, times(2)).addAlert(any());
    }

    @Test
    void invalidConfigurationAndPersistenceFailuresAreVisible() {
        for (String json : Arrays.asList("{\"unknown\":1}", "{\"taskCodes\":[\"oops\"]}", "{\"retryTimes\":-1}",
                "{\"taskTypes\":[]}")) {
            AlertRule rule = rule();
            rule.setConditionConfig(json);
            assertThrows(IllegalArgumentException.class, () -> AlertRuleEvaluator.validate(rule));
        }
        when(rules.queryEnabled()).thenReturn(Collections.singletonList(rule()));
        when(alerts.addAlert(any())).thenReturn(0);
        assertThrows(IllegalStateException.class, () -> evaluator.fire(new AlertTriggerEvent(context())));
    }
}
