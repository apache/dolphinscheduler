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

import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.sql.ClasspathSqlScriptParser;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Checks the new SQL blocks in H2 compatibility modes; native dialect integration is separate. */
class AlertSchemaScriptsTest {

    @Test
    void fullAndUpgradeScriptsHaveEquivalentAlertSchemaAndSeedsForAllDialects() throws Exception {
        for (String dialect : new String[]{"h2", "mysql", "postgresql"}) {
            List<Map<String, Object>> fullSeeds = loadAlertSchema(dialect, false);
            Assertions.assertEquals(fullSeeds, loadAlertSchema(dialect, true), dialect);
        }
    }

    @Test
    void mysqlAlertStorageUsesUtf8mb4AndMediumtextBudgets() throws Exception {
        List<String> fresh = new ClasspathSqlScriptParser("sql/dolphinscheduler_mysql.sql").getAllSql();
        String alert = fresh.stream().filter(sql -> sql.contains("CREATE TABLE `t_ds_alert` ")).findFirst().get();
        Assertions.assertTrue(alert.contains("CHARSET=utf8mb4"));
        Assertions.assertTrue(alert.contains("COLLATE = utf8mb4_bin"));
        Assertions.assertTrue(alert.contains("`content` mediumtext"));
        Assertions.assertTrue(fresh.stream().anyMatch(sql -> sql.contains("event_context mediumtext")));
        String template =
                fresh.stream().filter(sql -> sql.contains("CREATE TABLE t_ds_alert_template")).findFirst().get();
        Assertions.assertTrue(template.contains("content_template mediumtext"));
        List<String> upgrade =
                new ClasspathSqlScriptParser("sql/upgrade/3.5.0_schema/mysql/dolphinscheduler_ddl.sql").getAllSql();
        Assertions.assertTrue(
                upgrade.stream().anyMatch(sql -> sql.contains("t_ds_alert CONVERT TO CHARACTER SET utf8mb4")));
        Assertions.assertTrue(upgrade.stream().anyMatch(sql -> sql.contains("content mediumtext")));
        Assertions.assertTrue(upgrade.stream().anyMatch(sql -> sql.contains("event_context mediumtext")));
    }

    private List<Map<String, Object>> loadAlertSchema(String dialect, boolean upgrade) throws Exception {
        String mode = dialect.equals("postgresql") ? "PostgreSQL" : "MySQL";
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:alert-sql-" + UUID.randomUUID()
                + ";MODE=" + mode + ";DATABASE_TO_LOWER=true;DB_CLOSE_DELAY=-1", "sa", ""));
        jdbc.execute("create table t_ds_alert (id int primary key, content text)");
        jdbc.execute("create table t_ds_alert_plugin_instance (id int primary key)");
        String script = upgrade ? "sql/upgrade/3.5.0_schema/" + dialect + "/dolphinscheduler_ddl.sql"
                : "sql/dolphinscheduler_" + dialect + ".sql";
        List<String> statements = new ClasspathSqlScriptParser(script).getAllSql();
        boolean alertSection = false;
        for (String sql : statements) {
            if (sql.contains("CREATE TABLE t_ds_alert_template")) {
                alertSection = true;
            }
            if (alertSection && !sql.contains("CONVERT TO CHARACTER SET")) {
                jdbc.execute(sql);
            }
        }
        Assertions.assertTrue(alertSection, script);
        if (upgrade) {
            for (String sql : new ClasspathSqlScriptParser("sql/upgrade/3.5.0_schema/" + dialect
                    + "/dolphinscheduler_dml.sql").getAllSql()) {
                if (sql.contains("INSERT INTO t_ds_alert_template")) {
                    jdbc.execute(sql);
                }
            }
        }
        List<Map<String, Object>> templates = jdbc.queryForList("select template_name, alert_type, format_type, "
                + "title_template, content_template, is_built_in from t_ds_alert_template order by template_name");
        Assertions.assertEquals(36, templates.size());
        for (Map<String, Object> template : templates) {
            int alertCode = ((Number) template.get("alert_type")).intValue();
            AlertType alertType = java.util.Arrays.stream(AlertType.values())
                    .filter(type -> type.getCode() == alertCode).findFirst().get();
            Set<String> keys = AlertFieldSchemaRegistry.getFields(alertType).stream()
                    .map(AlertFieldSchemaRegistry.FieldDefinition::getKey).collect(Collectors.toSet());
            Matcher variables = Pattern.compile("\\{\\{(\\w+)}}")
                    .matcher(template.get("title_template").toString() + template.get("content_template"));
            while (variables.find()) {
                Assertions.assertTrue(keys.contains(variables.group(1)), variables.group(1));
            }
        }
        jdbc.update("insert into t_ds_alert (id, rule_id, template_id, severity, task_instance_id, event_context) "
                + "values (1, 2, 3, 'CRITICAL', 4, '{}')");
        jdbc.update("insert into t_ds_alert_plugin_instance (id, default_template_id) values (1, 3)");
        jdbc.update("insert into t_ds_alert_rule (rule_name, scope_type, project_code, event_types, alert_group_id) "
                + "values ('rule', 'PROJECT', 100, '[]', 1)");
        Assertions.assertEquals(1, jdbc.queryForObject("select enabled from t_ds_alert_rule", Integer.class));
        return templates;
    }
}
