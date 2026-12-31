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

import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import javax.sql.DataSource;

import lombok.extern.slf4j.Slf4j;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Converts legacy routing settings after the 3.5.0 DDL/DML and before advancing the schema version.
 * Uses JDBC only: the live DAO entities may describe a different schema during upgrades.
 */
@Slf4j
public final class LegacyAlertRuleMigration {

    private static final Pattern SQL_TITLE_PLACEHOLDER = Pattern.compile("\\$\\{[^}]+\\}|\\$\\[[^\\]]+\\]");

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public LegacyAlertRuleMigration(DataSource dataSource) {
        jdbc = new JdbcTemplate(dataSource);
        transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    public void migrate() {
        transaction.execute(status -> {
            migrateSchedules();
            migrateProjectPreferences();
            migrateTaskTimeouts();
            migrateWorkflowTimeouts();
            migrateSqlResults();
            // Timeout destinations have already been captured in rules before retiring unused inline defaults.
            for (Integer id : jdbc.queryForList("select s.id from t_ds_schedules s where s.warning_type=0 "
                    + "and not exists (select 1 from t_ds_alert_rule r where r.workflow_codes="
                    + "concat('[',s.workflow_definition_code,']') and r.event_types like '%TIMEOUT%')",
                    Integer.class)) {
                jdbc.update("update t_ds_schedules set warning_group_id=0 where id=?", id);
            }
            return null;
        });
        log.info("Completed legacy alert rule and project alert group authorization migration");
    }

    private void migrateSchedules() {
        jdbc.query("select s.id, s.workflow_definition_code, s.warning_type, s.warning_group_id, s.user_id, "
                + "w.project_code from t_ds_schedules s join t_ds_workflow_definition w "
                + "on w.code = s.workflow_definition_code where s.warning_type <> 0", rs -> {
                    String source = "legacy-schedule-" + rs.getInt("id");
                    int warningType = rs.getInt("warning_type");
                    List<String> events = workflowEvents(warningType);
                    insertRule(source, "WORKFLOW", rs.getLong("project_code"),
                            "[" + rs.getLong("workflow_definition_code") + "]", events,
                            warningType == 2 ? "{\"workflowStates\":[\"FAILURE\"]}" : "{}",
                            rs.getInt("warning_group_id"), true, rs.getInt("user_id"));
                });
    }

    private void migrateProjectPreferences() {
        jdbc.query("select id, project_code, preferences, user_id, state from t_ds_project_preference", rs -> {
            String source = "legacy-project-preference-" + rs.getInt("id");
            JsonNode preferences = JSONUtils.parseObject(rs.getString("preferences"), JsonNode.class);
            if (preferences == null || !preferences.isObject()) {
                throw new IllegalArgumentException("Expected JSON object in " + source);
            }
            JsonNode type = preferences.get("warningType");
            if (type == null || type.isNull()) {
                return;
            }
            int warningType = type.isIntegralNumber() ? type.intValue() : WarningType.valueOf(type.asText()).getCode();
            if (warningType == 0) {
                return;
            }
            // The preference UI persists alertGroups; also accept the warningGroupId API spelling.
            JsonNode group = preferences.hasNonNull("alertGroups")
                    ? preferences.get("alertGroups")
                    : preferences.get("warningGroupId");
            if (group == null || !group.isIntegralNumber() || !group.canConvertToInt()) {
                throw new IllegalArgumentException("Missing numeric alert group in " + source);
            }
            long project = rs.getLong("project_code");
            int scheduled = jdbc.queryForObject("select count(*) from t_ds_schedules s join t_ds_workflow_definition w "
                    + "on w.code=s.workflow_definition_code where w.project_code=?", Integer.class, project);
            List<Long> workflows = scheduled == 0 ? Collections.emptyList()
                    : jdbc.queryForList(
                            "select w.code from t_ds_workflow_definition w where w.project_code=? and not exists "
                                    + "(select 1 from t_ds_schedules s where s.workflow_definition_code=w.code) order by w.code",
                            Long.class, project);
            if (scheduled == 0 || !workflows.isEmpty()) {
                insertRule(source, scheduled == 0 ? "PROJECT" : "WORKFLOW", project,
                        scheduled == 0 ? null : JSONUtils.toJsonString(workflows), workflowEvents(warningType),
                        warningType == 2 ? "{\"workflowStates\":[\"FAILURE\"]}" : "{}",
                        group.intValue(), rs.getInt("state") == 1, rs.getInt("user_id"));
            }
        });
    }

    private void migrateTaskTimeouts() {
        // Tasks have no alert-group column. Routing belongs to their owning workflow/schedule.
        // Current workflows can still reference an older task version from the definition log.
        jdbc.query("select distinct t.code as task_code, t.project_code, t.user_id, w.code as workflow_code, "
                + "coalesce(s.warning_group_id, w.warning_group_id) as alert_group_id "
                + "from (select code, project_code, user_id, version, timeout_flag, timeout_notify_strategy "
                + "from t_ds_task_definition union select code, project_code, user_id, version, "
                + "timeout_flag, timeout_notify_strategy from t_ds_task_definition_log) t "
                + "join t_ds_workflow_task_relation r "
                + "on r.post_task_code = t.code and r.post_task_version = t.version "
                + "join t_ds_workflow_definition w on w.code = r.workflow_definition_code "
                + "and w.version = r.workflow_definition_version "
                + "left join t_ds_schedules s on s.workflow_definition_code = w.code "
                + "where t.timeout_flag = 1 and t.timeout_notify_strategy in (0, 2)", rs -> {
                    long taskCode = rs.getLong("task_code");
                    long workflowCode = rs.getLong("workflow_code");
                    String source = "legacy-task-timeout-" + taskCode + "-" + workflowCode;
                    int groupId = rs.getInt("alert_group_id");
                    if (groupId <= 0) {
                        throw new IllegalStateException("Cannot migrate " + source
                                + ": configure a workflow/schedule alert group before upgrading");
                    }
                    insertRule(source, "WORKFLOW", rs.getLong("project_code"), "[" + workflowCode + "]",
                            Collections.singletonList("TASK_TIMEOUT"), "{\"taskCodes\":[" + taskCode + "]}",
                            groupId, true, rs.getInt("user_id"));
                });
    }

    private void migrateWorkflowTimeouts() {
        jdbc.query(
                "select w.code, w.project_code, w.user_id, coalesce(s.warning_group_id, w.warning_group_id) as group_id "
                        + "from t_ds_workflow_definition w left join t_ds_schedules s on s.workflow_definition_code=w.code "
                        + "where w.timeout > 0 and coalesce(s.warning_group_id, w.warning_group_id) > 0",
                rs -> {
                    long code = rs.getLong("code");
                    insertRule("legacy-workflow-timeout-" + code, "WORKFLOW", rs.getLong("project_code"),
                            "[" + code + "]",
                            Collections.singletonList("WORKFLOW_INSTANCE_TIMEOUT"), "{}", rs.getInt("group_id"), true,
                            rs.getInt("user_id"));
                });
    }

    private void migrateSqlResults() {
        List<Runnable> retireInlineRoutes = new ArrayList<>();
        jdbc.query(
                "select distinct t.code, t.version, t.project_code, t.user_id, t.task_params, w.code as workflow_code "
                        + "from (select code, project_code, user_id, version, task_type, task_params from t_ds_task_definition "
                        + "union select code, project_code, user_id, version, task_type, task_params from t_ds_task_definition_log) t "
                        + "join t_ds_workflow_task_relation r on r.post_task_code=t.code and r.post_task_version=t.version "
                        + "join t_ds_workflow_definition w on w.code=r.workflow_definition_code and w.version=r.workflow_definition_version "
                        + "where t.task_type='SQL'",
                rs -> {
                    JsonNode params = JSONUtils.parseObject(rs.getString("task_params"), JsonNode.class);
                    if (params == null || !params.path("sendEmail").asBoolean()
                            || params.path("groupId").asInt() <= 0) {
                        return;
                    }
                    long task = rs.getLong("code");
                    long workflow = rs.getLong("workflow_code");
                    String name = "legacy-sql-result-" + task + "-" + workflow;
                    Map<String, Object> conditions = new LinkedHashMap<>();
                    conditions.put("taskCodes", Collections.singletonList(task));
                    JsonNode titleValue = params.get("title");
                    if (titleValue != null && !titleValue.isNull() && !titleValue.isTextual()) {
                        throw new IllegalArgumentException("Invalid SQL title for " + name + ": expected a string");
                    }
                    String title = params.path("title").asText("");
                    if (!title.trim().isEmpty() && !SQL_TITLE_PLACEHOLDER.matcher(title).find()) {
                        if (title.length() > 512) {
                            throw new IllegalArgumentException("Invalid migratedTaskResultTitle for " + name
                                    + ": expected a string of at most 512 characters");
                        }
                        conditions.put("migratedTaskResultTitle", title);
                    }
                    insertRule(name, "WORKFLOW", rs.getLong("project_code"), "[" + workflow + "]",
                            Collections.singletonList("TASK_RESULT"), JSONUtils.toJsonString(conditions),
                            params.get("groupId").asInt(), true, rs.getInt("user_id"));
                    int version = rs.getInt("version");
                    String original = rs.getString("task_params");
                    ((ObjectNode) params).put("groupId", 0);
                    String retired = params.toString();
                    retireInlineRoutes.add(() -> {
                        for (String table : Arrays.asList("t_ds_task_definition", "t_ds_task_definition_log")) {
                            jdbc.update(
                                    "update " + table
                                            + " set task_params=? where code=? and version=? and task_params=?",
                                    retired, task, version, original);
                        }
                    });
                });
        retireInlineRoutes.forEach(Runnable::run);
    }

    private List<String> workflowEvents(int warningType) {
        switch (warningType) {
            case 1:
                return Collections.singletonList("WORKFLOW_INSTANCE_SUCCESS");
            case 2:
                return Collections.singletonList("WORKFLOW_INSTANCE_FAILURE");
            case 3:
                // Legacy final states (including stop/pause) are classified as success or failure.
                return Arrays.asList("WORKFLOW_INSTANCE_SUCCESS", "WORKFLOW_INSTANCE_FAILURE");
            default:
                throw new IllegalArgumentException("Unsupported legacy warning_type: " + warningType);
        }
    }

    private void insertRule(String name, String scope, long projectCode, String workflows, List<String> events,
                            String condition, int groupId, boolean enabled, int userId) {
        if (groupId <= 0 || jdbc.queryForObject("select count(*) from t_ds_alertgroup where id = ?",
                Integer.class, groupId) == 0) {
            throw new IllegalArgumentException("Invalid alert group " + groupId + " for " + name);
        }
        int inserted = jdbc.update("insert into t_ds_alert_rule (rule_name, scope_type, project_code, workflow_codes, "
                + "event_types, condition_config, severity, alert_group_id, enabled, description, create_user_id) "
                + "select ?, ?, ?, ?, ?, ?, 'WARNING', ?, ?, ?, ? where not exists "
                + "(select 1 from t_ds_alert_rule where rule_name = ?)",
                name, scope, projectCode, workflows, JSONUtils.toJsonString(events), condition,
                groupId, enabled ? 1 : 0, "Migrated from " + name, userId, name);
        jdbc.update("insert into t_ds_project_resource_authorization (project_code, resource_type, resource_key) "
                + "select ?, 'ALERT_GROUP', ? where not exists (select 1 from t_ds_project_resource_authorization "
                + "where project_code = ? and resource_type = 'ALERT_GROUP' and resource_key = ?)",
                projectCode, Integer.toString(groupId), projectCode, Integer.toString(groupId));
        log.info("Legacy alert migration: source={}, projectCode={}, alertGroupId={}, inserted={}",
                name, projectCode, groupId, inserted);
    }
}
