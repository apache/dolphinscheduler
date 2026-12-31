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

package org.apache.dolphinscheduler.tools.datasource.upgrader.v350;

import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.common.constants.DateConstants;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.sql.SqlScriptRunner;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.plugin.api.dialect.DatabaseDialect;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.plugin.task.api.model.TaskAlertInfo;
import org.apache.dolphinscheduler.plugin.task.api.utils.ParameterUtils;
import org.apache.dolphinscheduler.service.alert.AlertContextBuilder;
import org.apache.dolphinscheduler.service.alert.AlertContextProperties;
import org.apache.dolphinscheduler.service.alert.AlertRuleEvaluator;
import org.apache.dolphinscheduler.service.alert.WorkflowAlertManager;
import org.apache.dolphinscheduler.tools.datasource.upgrader.UpgradeDao;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import com.baomidou.mybatisplus.annotation.DbType;
import com.fasterxml.jackson.databind.JsonNode;

class LegacyAlertRuleMigrationTest {

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;
    private LegacyAlertRuleMigration migration;

    @BeforeEach
    void setup() throws Exception {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:alert-migration-" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=true;DB_CLOSE_DELAY=-1", "sa", "");
        new SqlScriptRunner(dataSource, "sql/dolphinscheduler_h2.sql").execute();
        jdbc = new JdbcTemplate(dataSource);
        migration = new LegacyAlertRuleMigration(dataSource);
        jdbc.update("insert into t_ds_alertgroup (id, group_name) values (99, 'legacy alerts')");
    }

    @ParameterizedTest
    @ValueSource(ints = {512, 513})
    void titleBudgetIsValidatedBeforeAnyMigrationWritesCommit(int length) {
        workflow(10, 100);
        schedule(1, 10, 2, 99);
        task(50, 0, 0);
        relation(10, 50, 1, 1);
        String title = String.join("", Collections.nCopies(length, "x"));
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("sendEmail", true);
        config.put("groupId", 99);
        config.put("title", title);
        String params = JSONUtils.toJsonString(config);
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50", params);
        if (length == 513) {
            Assertions.assertThrows(IllegalArgumentException.class, migration::migrate);
            Assertions.assertEquals(0, count("t_ds_alert_rule"));
            Assertions.assertEquals(0, count("t_ds_project_resource_authorization"));
            Assertions.assertEquals(params, jdbc.queryForObject(
                    "select task_params from t_ds_task_definition where code=50", String.class));
        } else {
            migration.migrate();
            AlertRule rule = migratedSqlRule();
            AlertRuleEvaluator.validate(rule);
            AlertRuleDao dao = Mockito.mock(AlertRuleDao.class);
            Mockito.when(dao.queryAll()).thenReturn(Collections.singletonList(rule));
            Mockito.when(dao.queryEnabled()).thenReturn(Collections.singletonList(rule));
            AlertRuleEvaluator evaluator =
                    new AlertRuleEvaluator(dao,
                            Mockito.mock(AlertDao.class),
                            new AlertContextProperties());
            Assertions.assertTrue(evaluator.hasPotentialMatch(
                    AlertType.TASK_RESULT, 100L, 10L));
            rule.setEnabled(false);
            Mockito.when(dao.queryEnabled()).thenReturn(Collections.emptyList());
            evaluator.invalidate();
            Assertions.assertFalse(evaluator.hasPotentialMatch(AlertType.TASK_RESULT, 100L, 10L));
        }
    }

    @Test
    void nonStringSqlTitleFailsBeforeRetiringItsInlineDestination() {
        workflow(10, 100);
        task(50, 0, 0);
        relation(10, 50, 1, 1);
        String params = "{\"sendEmail\":true,\"groupId\":99,\"title\":{\"invalid\":true}}";
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50", params);
        Assertions.assertThrows(IllegalArgumentException.class, migration::migrate);
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
        Assertions.assertEquals(params,
                jdbc.queryForObject("select task_params from t_ds_task_definition where code=50", String.class));
    }

    @Test
    void deletingMigratedSqlRuleCannotReviveRetiredInlineGroup() {
        workflow(10, 100);
        task(50, 0, 0);
        relation(10, 50, 1, 1);
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50",
                "{\"sendEmail\":true,\"groupId\":99,\"title\":\"Report ${bizdate}\"}");
        jdbc.update(
                "insert into t_ds_task_definition_log (code, project_code, name, version, task_type, task_params, timeout_flag, timeout_notify_strategy, create_time) "
                        + "select code, project_code, name, version, task_type, task_params, timeout_flag, timeout_notify_strategy, create_time from t_ds_task_definition where code=50");
        migration.migrate();
        migration.migrate();
        for (String table : new String[]{"t_ds_task_definition", "t_ds_task_definition_log"}) {
            JsonNode params = JSONUtils.parseObject(jdbc.queryForObject(
                    "select task_params from " + table + " where code=50", String.class), JsonNode.class);
            Assertions.assertEquals(0, params.get("groupId").asInt());
            Assertions.assertTrue(params.get("sendEmail").asBoolean());
            Assertions.assertEquals("Report ${bizdate}", params.get("title").asText());
        }
        AlertRule migratedRule = migratedSqlRule();
        AlertRuleDao dao = Mockito.mock(AlertRuleDao.class);
        Mockito.when(dao.queryAll()).thenReturn(Collections.singletonList(migratedRule));
        Mockito.when(dao.queryEnabled()).thenReturn(Collections.singletonList(migratedRule));
        AlertDao alerts = Mockito.mock(AlertDao.class);
        AlertRuleEvaluator evaluator =
                new AlertRuleEvaluator(dao, alerts,
                        new AlertContextProperties());
        Assertions.assertTrue(evaluator.hasPotentialMatch(AlertType.TASK_RESULT, 100L, 10L));
        jdbc.update("delete from t_ds_alert_rule");
        migration.migrate();
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
        Mockito.when(dao.queryAll()).thenReturn(Collections.emptyList());
        Mockito.when(dao.queryEnabled()).thenReturn(Collections.emptyList());
        evaluator.invalidate();
        AlertContextBuilder builder = Mockito.mock(AlertContextBuilder.class);
        WorkflowAlertManager manager = new WorkflowAlertManager(builder, evaluator);
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setProjectCode(100L);
        workflow.setWorkflowDefinitionCode(10L);
        TaskInstance task = new TaskInstance();
        task.setTaskCode(50);
        TaskAlertInfo result = new TaskAlertInfo();
        result.setAlertGroupId(0);
        manager.sendTaskResultAlert(workflow, task, result);
        Mockito.verifyNoInteractions(alerts, builder);
    }

    private AlertRule migratedSqlRule() {
        AlertRule rule = new AlertRule();
        rule.setRuleName("legacy-sql-result-50-10");
        rule.setScopeType(AlertRuleScopeType.WORKFLOW);
        rule.setProjectCode(100L);
        rule.setWorkflowCodes("[10]");
        rule.setEventTypes("[\"TASK_RESULT\"]");
        rule.setEnabled(true);
        rule.setSeverity(AlertSeverity.WARNING);
        rule.setConditionConfig(jdbc.queryForObject(
                "select condition_config from t_ds_alert_rule where rule_name=?", String.class, rule.getRuleName()));
        return rule;
    }

    @Test
    void unusedNoneScheduleDefaultsAreRetiredAfterTimeoutMigration() {
        workflow(10, 100);
        schedule(1, 10, 0, 1);
        migration.migrate();
        Assertions.assertEquals(0,
                jdbc.queryForObject("select warning_group_id from t_ds_schedules where id=1", Integer.class));
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
    }

    @Test
    void migratesSqlResultsAndIndependentWorkflowTimeoutRoutingIdempotently() {
        workflow(10, 100);
        schedule(1, 10, 0, 99);
        jdbc.update("update t_ds_workflow_definition set timeout=5 where code=10");
        task(50, 0, 0);
        relation(10, 50, 1, 1);
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50",
                "{\"sendEmail\":true,\"groupId\":99,\"title\":\"Legacy result title\"}");
        migration.migrate();
        migration.migrate();
        Assertions.assertEquals("[\"WORKFLOW_INSTANCE_TIMEOUT\"]", events("legacy-workflow-timeout-10"));
        Assertions.assertEquals("[\"TASK_RESULT\"]", events("legacy-sql-result-50-10"));
        Assertions.assertEquals(2, count("t_ds_alert_rule"));
        Assertions.assertEquals("{\"taskCodes\":[50],\"migratedTaskResultTitle\":\"Legacy result title\"}",
                jdbc.queryForObject(
                        "select condition_config from t_ds_alert_rule where rule_name='legacy-sql-result-50-10'",
                        String.class));
        Assertions.assertNull(jdbc.queryForObject(
                "select template_id from t_ds_alert_rule where rule_name='legacy-sql-result-50-10'", Integer.class));
        Assertions.assertEquals(1, count("t_ds_project_resource_authorization"));
    }

    @Test
    void explicitSchedulesIncludingNoneTakePrecedenceOverProjectPreference() {
        workflow(10, 100);
        workflow(20, 100);
        workflow(30, 100);
        schedule(1, 10, 2, 99);
        schedule(2, 20, 0, 99);
        preference(1, 100, "{\"warningType\":2,\"alertGroups\":99}", 1);
        migration.migrate();
        Assertions.assertEquals(2, count("t_ds_alert_rule"));
        Assertions.assertEquals("WORKFLOW", jdbc.queryForObject(
                "select scope_type from t_ds_alert_rule where rule_name='legacy-project-preference-1'", String.class));
        Assertions.assertEquals("[30]",
                jdbc.queryForObject(
                        "select workflow_codes from t_ds_alert_rule where rule_name='legacy-project-preference-1'",
                        String.class));
        Assertions.assertEquals(1,
                jdbc.queryForObject("select count(*) from t_ds_alert_rule where workflow_codes='[10]'", Integer.class));
        Assertions.assertEquals(0,
                jdbc.queryForObject("select count(*) from t_ds_alert_rule where workflow_codes='[20]'", Integer.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Original SQL title", "Revenue \"A&B\" \\test", "Report {{literal}}",
            "{{{raw}}} {{=<% %>=}} <%other%> }}", "{{line}}\n{{next}}"})
    void migratedTitleSurvivesSavingSqlTaskWithoutTheRemovedTitleField(String originalTitle) {
        workflow(10, 100);
        task(50, 0, 0);
        relation(10, 50, 1, 1);
        Map<String, Object> params = new HashMap<>();
        params.put("sendEmail", true);
        params.put("groupId", 99);
        params.put("title", originalTitle);
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50",
                JSONUtils.toJsonString(params));
        migration.migrate();
        params.remove("title");
        jdbc.update("update t_ds_task_definition set task_params=? where code=50",
                JSONUtils.toJsonString(params));
        AlertTemplate template = new AlertTemplate();
        template.setFormatType(AlertFormatType.TEXT);
        template.setTitleTemplate("{{taskResultTitle}}");
        template.setContentTemplate("{{{taskResult}}}");
        Map<String, Object> context = new HashMap<>();
        JsonNode condition = JSONUtils.parseObject(jdbc.queryForObject(
                "select condition_config from t_ds_alert_rule where rule_name='legacy-sql-result-50-10'", String.class),
                JsonNode.class);
        context.put("taskResultTitle", condition.get("migratedTaskResultTitle").asText());
        context.put("literal", "must not replace the original literal");
        context.put("taskResult", "[{\"value\":42}]");
        AlertTemplateRenderer renderer = new AlertTemplateRenderer();
        Assertions.assertTrue(renderer.validate(template.getTitleTemplate(), template.getContentTemplate()).isValid());
        Assertions.assertEquals(originalTitle, renderer.render(template, context).getTitle());
        Assertions.assertEquals(context.get("taskResult"), renderer.render(template, context).getContent());
        template.setTitleTemplate("{{taskResultTitle}}");
        context.put("taskResultTitle", "renamed task query result sets");
        Assertions.assertEquals(context.get("taskResultTitle"), renderer.render(template, context).getTitle());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Report ${bizdate}", "Report $[yyyy-MM-dd]",
            "Report ${bizdate} / $[yyyyMMdd] {{literal}}"})
    void migratedDynamicTitleUsesRuntimeParametersOnEveryExecution(String originalTitle) {
        workflow(10, 100);
        task(50, 0, 0);
        relation(10, 50, 1, 1);
        Map<String, Object> params = new HashMap<>();
        params.put("sendEmail", true);
        params.put("groupId", 99);
        params.put("title", originalTitle);
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50",
                JSONUtils.toJsonString(params));
        migration.migrate();
        // Editing unrelated properties keeps the legacy dynamic title available to SqlTask.
        params.put("displayRows", 25);
        jdbc.update("update t_ds_task_definition set task_params=? where code=50", JSONUtils.toJsonString(params));
        String savedTitle = JSONUtils.parseObject(jdbc.queryForObject(
                "select task_params from t_ds_task_definition where code=50", String.class),
                JsonNode.class).get("title").asText();
        AlertTemplate template = new AlertTemplate();
        template.setFormatType(AlertFormatType.TEXT);
        template.setTitleTemplate("{{taskResultTitle}}");
        template.setContentTemplate("{{{taskResult}}}");
        Assertions.assertEquals("{{taskResultTitle}}", template.getTitleTemplate());
        AlertTemplateRenderer renderer = new AlertTemplateRenderer();
        for (String date : new String[]{"2026-12-29", "2026-12-30"}) {
            Map<String, String> runtimeParameters = new HashMap<>();
            runtimeParameters.put("bizdate", date);
            runtimeParameters.put(DateConstants.PARAMETER_DATETIME, date.replace("-", "") + "000000");
            String runtimeTitle = ParameterUtils.convertParameterPlaceholders(savedTitle, runtimeParameters);
            String expected = originalTitle.replace("${bizdate}", date).replace("$[yyyy-MM-dd]", date)
                    .replace("$[yyyyMMdd]", date.replace("-", ""));
            Map<String, Object> context = new HashMap<>();
            context.put("taskResultTitle", runtimeTitle);
            context.put("taskResult", "[]");
            context.put("literal", "must not be re-interpolated");
            Assertions.assertEquals(expected, runtimeTitle);
            Assertions.assertEquals(expected, renderer.render(template, context).getTitle());
        }
    }

    @Test
    void migratesSqlTaskLogReferencedByCurrentWorkflowEvenWhenLatestDefinitionDisablesEmail() {
        workflow(10, 100);
        task(50, 0, 0);
        jdbc.update("update t_ds_task_definition set task_type='SQL', task_params=? where code=50",
                "{\"sendEmail\":true,\"groupId\":99,\"title\":\"Report {{literal}}\"}");
        jdbc.update(
                "insert into t_ds_task_definition_log (code, name, version, project_code, task_type, task_params, create_time, user_id) "
                        + "select code, name, version, project_code, task_type, task_params, create_time, user_id from t_ds_task_definition where code=50");
        jdbc.update("update t_ds_task_definition set version=2, task_params='{\"sendEmail\":false}' where code=50");
        relation(10, 50, 1, 1);
        migration.migrate();
        migration.migrate();
        Assertions.assertEquals(1, count("t_ds_alert_rule"));
        Assertions.assertEquals("[\"TASK_RESULT\"]", events("legacy-sql-result-50-10"));
        Assertions.assertEquals(1, count("t_ds_project_resource_authorization"));
    }

    @Test
    void migratesSchedulesAndPreferenceJsonAndRemainsIdempotent() {
        workflow(10, 100);
        schedule(1, 10, 1, 99);
        workflow(20, 100);
        schedule(2, 20, 2, 99);
        workflow(30, 200);
        schedule(3, 30, 3, 99);
        workflow(40, 200);
        schedule(4, 40, 0, 99);
        preference(1, 300, "{\"warningType\":\"FAILURE\",\"alertGroups\":99}", 1);
        preference(2, 400, "{\"warningType\":3,\"warningGroupId\":99}", 0);
        preference(3, 500, "{\"warningType\":\"NONE\"}", 1);
        preference(4, 600, "{\"workerGroup\":\"default\"}", 1);
        migration.migrate();
        migration.migrate();
        Assertions.assertEquals(5, count("t_ds_alert_rule"));
        Assertions.assertEquals(4, count("t_ds_project_resource_authorization"));
        Assertions.assertEquals("[\"WORKFLOW_INSTANCE_SUCCESS\"]", events("legacy-schedule-1"));
        Assertions.assertEquals("[\"WORKFLOW_INSTANCE_FAILURE\"]", events("legacy-schedule-2"));
        Assertions.assertEquals(
                "[\"WORKFLOW_INSTANCE_SUCCESS\",\"WORKFLOW_INSTANCE_FAILURE\"]",
                events("legacy-schedule-3"));
        Assertions.assertEquals("{\"workflowStates\":[\"FAILURE\"]}", jdbc.queryForObject(
                "select condition_config from t_ds_alert_rule where rule_name='legacy-schedule-2'", String.class));
        Assertions.assertEquals("{}", jdbc.queryForObject(
                "select condition_config from t_ds_alert_rule where rule_name='legacy-schedule-3'", String.class));
        Assertions.assertEquals("[10]", jdbc.queryForObject(
                "select workflow_codes from t_ds_alert_rule where rule_name='legacy-schedule-1'", String.class));
        Assertions.assertEquals("PROJECT", jdbc.queryForObject(
                "select scope_type from t_ds_alert_rule where rule_name='legacy-project-preference-1'", String.class));
        Assertions.assertEquals(0, jdbc.queryForObject(
                "select enabled from t_ds_alert_rule where rule_name='legacy-project-preference-2'", Integer.class));
        Assertions.assertEquals("99",
                jdbc.queryForObject("select resource_key from t_ds_project_resource_authorization "
                        + "where project_code=100 and resource_type='ALERT_GROUP'", String.class));
        jdbc.update("delete from t_ds_project_resource_authorization where project_code=100");
        migration.migrate();
        Assertions.assertEquals(5, count("t_ds_alert_rule"));
        Assertions.assertEquals(4, count("t_ds_project_resource_authorization"));
    }

    @Test
    void migratesOnlyWarningTimeoutsForCurrentTaskAndWorkflowVersions() {
        workflow(10, 100);
        workflow(20, 100);
        schedule(1, 10, 0, 99);
        jdbc.update("update t_ds_workflow_definition set warning_group_id=99 where code=20");
        task(50, 0, 1);
        task(51, 1, 1);
        task(52, 2, 1);
        task(53, 0, 0);
        task(54, 0, 1);
        relation(10, 50, 1, 1);
        relation(20, 50, 1, 1);
        relation(10, 51, 1, 1);
        relation(10, 52, 1, 1);
        relation(10, 53, 1, 1);
        relation(10, 54, 2, 1);
        relation(20, 54, 1, 2);
        migration.migrate();
        migration.migrate();
        Assertions.assertEquals(3, count("t_ds_alert_rule"));
        Assertions.assertEquals(1, count("t_ds_project_resource_authorization"));
        Assertions.assertEquals("[\"TASK_TIMEOUT\"]", events("legacy-task-timeout-50-10"));
        Assertions.assertEquals("{\"taskCodes\":[50]}", jdbc.queryForObject(
                "select condition_config from t_ds_alert_rule where rule_name='legacy-task-timeout-50-10'",
                String.class));
    }

    @Test
    void migratesReferencedTaskVersionWhenTheLatestDefinitionHasChanged() {
        workflow(10, 100);
        schedule(1, 10, 0, 99);
        task(50, 0, 1);
        jdbc.update("insert into t_ds_task_definition_log (code, name, version, project_code, task_type, "
                + "timeout_flag, timeout_notify_strategy, create_time) "
                + "select code, name, version, project_code, task_type, timeout_flag, timeout_notify_strategy, create_time "
                + "from t_ds_task_definition where code=50");
        jdbc.update("update t_ds_task_definition set version=2, timeout_notify_strategy=1 where code=50");
        relation(10, 50, 1, 1);
        migration.migrate();
        Assertions.assertEquals(1, count("t_ds_alert_rule"));
        Assertions.assertEquals("[\"TASK_TIMEOUT\"]", events("legacy-task-timeout-50-10"));
    }

    @Test
    void invalidRoutingAbortsAndRollsBackRulesAndGrants() {
        workflow(10, 100);
        schedule(1, 10, 2, 99);
        preference(1, 200, "{\"warningType\":\"FAILURE\",\"alertGroups\":987}", 1);
        IllegalArgumentException failure = Assertions.assertThrows(IllegalArgumentException.class, migration::migrate);
        Assertions.assertTrue(failure.getMessage().contains("legacy-project-preference-1"));
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
        Assertions.assertEquals(0, count("t_ds_project_resource_authorization"));
    }

    @Test
    void malformedPreferencesAreVisibleFailures() {
        preference(1, 100, "broken JSON", 1);
        Assertions.assertThrows(IllegalArgumentException.class, migration::migrate);
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
    }

    @Test
    void fractionalAlertGroupIdsAreRejectedWithoutTruncation() {
        preference(1, 100, "{\"warningType\":\"FAILURE\",\"alertGroups\":99.5}", 1);
        Assertions.assertThrows(IllegalArgumentException.class, migration::migrate);
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
        Assertions.assertEquals(0, count("t_ds_project_resource_authorization"));
    }

    @Test
    void timeoutWithoutPersistedRoutingRequiresOperatorAction() {
        workflow(10, 100);
        task(50, 0, 1);
        relation(10, 50, 1, 1);
        IllegalStateException failure = Assertions.assertThrows(IllegalStateException.class, migration::migrate);
        Assertions.assertTrue(failure.getMessage().contains("legacy-task-timeout-50-10"));
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
    }

    @Test
    void actualUpgradeLoadsSchemaSeedsAndMigratesBeforeVersionAdvance() {
        workflow(10, 100);
        schedule(1, 10, 2, 99);
        removeNewSchema();
        UpgradeDao upgradeDao = upgradeDao();
        upgradeDao.upgradeDolphinScheduler("3.5.0_schema");
        Assertions.assertEquals(36, count("t_ds_alert_template"));
        Assertions.assertEquals(1, count("t_ds_alert_rule"));
        Assertions.assertEquals("3.5.0", jdbc.queryForObject("select version from t_ds_version", String.class));
    }

    @Test
    void migrationFailureDoesNotAdvanceSchemaVersion() {
        preference(1, 100, "{\"warningType\":\"FAILURE\"}", 1);
        removeNewSchema();
        Assertions.assertThrows(RuntimeException.class, () -> upgradeDao().upgradeDolphinScheduler("3.5.0_schema"));
        Assertions.assertEquals("3.4.3", jdbc.queryForObject("select version from t_ds_version", String.class));
        Assertions.assertEquals(0, count("t_ds_alert_rule"));
    }

    private UpgradeDao upgradeDao() {
        DatabaseDialect dialect = Mockito.mock(DatabaseDialect.class);
        Mockito.when(dialect.tableExists("t_ds_version")).thenReturn(true);
        UpgradeDao dao = new UpgradeDao();
        ReflectionTestUtils.setField(dao, "dataSource", dataSource);
        ReflectionTestUtils.setField(dao, "dbType", DbType.H2);
        ReflectionTestUtils.setField(dao, "databaseDialect", dialect);
        return dao;
    }

    private void removeNewSchema() {
        jdbc.execute("drop table t_ds_alert_rule");
        jdbc.execute("drop table t_ds_alert_template");
        jdbc.execute("drop table t_ds_project_user_permission");
        jdbc.execute("drop table t_ds_project_resource_authorization");
        jdbc.execute("drop table t_ds_resource_admin");
        for (String column : new String[]{"rule_id", "template_id", "severity", "task_instance_id", "event_context"}) {
            jdbc.execute("alter table t_ds_alert drop column " + column);
        }
        jdbc.execute("alter table t_ds_alert_plugin_instance drop column default_template_id");
        jdbc.update("update t_ds_version set version='3.4.3'");
    }

    private void workflow(long code, long projectCode) {
        jdbc.update("insert into t_ds_workflow_definition (code, project_code, name, version, create_time) "
                + "values (?, ?, ?, 1, CURRENT_TIMESTAMP)", code, projectCode, "workflow-" + code);
    }

    private void schedule(int id, long workflowCode, int warningType, int groupId) {
        jdbc.update("insert into t_ds_schedules (id, workflow_definition_code, start_time, end_time, crontab, "
                + "failure_strategy, user_id, release_state, warning_type, warning_group_id, create_time, update_time) "
                + "values (?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, '* * * * * ?', 0, 1, 1, ?, ?, "
                + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)", id, workflowCode, warningType, groupId);
    }

    private void preference(int id, long projectCode, String preferences, int state) {
        jdbc.update(
                "insert into t_ds_project_preference (id, code, project_code, preferences, user_id, state, create_time) "
                        + "values (?, ?, ?, ?, 1, ?, CURRENT_TIMESTAMP)",
                id, projectCode, projectCode, preferences, state);
    }

    private void task(long code, int strategy, int enabled) {
        jdbc.update("insert into t_ds_task_definition (code, name, project_code, task_type, timeout_flag, "
                + "timeout_notify_strategy, timeout, version, create_time) "
                + "values (?, ?, 100, 'SHELL', ?, ?, 30, 1, CURRENT_TIMESTAMP)", code, "task-" + code, enabled,
                strategy);
    }

    private void relation(long workflowCode, long taskCode, int taskVersion, int workflowVersion) {
        jdbc.update("insert into t_ds_workflow_task_relation (project_code, workflow_definition_code, "
                + "workflow_definition_version, pre_task_code, pre_task_version, post_task_code, post_task_version, create_time) "
                + "values (100, ?, ?, 0, 0, ?, ?, CURRENT_TIMESTAMP)", workflowCode, workflowVersion, taskCode,
                taskVersion);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private String events(String ruleName) {
        return jdbc.queryForObject("select event_types from t_ds_alert_rule where rule_name=?", String.class, ruleName);
    }
}
