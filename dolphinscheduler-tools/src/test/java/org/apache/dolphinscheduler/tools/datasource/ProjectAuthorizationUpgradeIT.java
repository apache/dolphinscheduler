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

package org.apache.dolphinscheduler.tools.datasource;

import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.sql.SqlScriptRunner;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.mapper.ProjectMapper;
import org.apache.dolphinscheduler.dao.mapper.ProjectResourceAuthorizationMapper;
import org.apache.dolphinscheduler.dao.mapper.ResourceAdminMapper;
import org.apache.dolphinscheduler.dao.plugin.api.dialect.DatabaseDialect;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ResourceAdminDao;
import org.apache.dolphinscheduler.dao.repository.impl.ProjectResourceAuthorizationDaoImpl;
import org.apache.dolphinscheduler.tools.datasource.upgrader.UpgradeDao;
import org.apache.dolphinscheduler.tools.datasource.utils.SchemaUtils;

import org.apache.ibatis.session.SqlSession;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;

class ProjectAuthorizationUpgradeIT {

    @Test
    void upgradeH2KeepsExistingResourcesWithoutInferringAdmins() throws Exception {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:resource-admin-upgrade;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;", "sa", "");
        new SqlScriptRunner(dataSource, "sql/dolphinscheduler_h2.sql").execute();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        verifyResourceAdmins(jdbc);
        removeAlertSchema(jdbc);
        jdbc.execute("drop table t_ds_resource_admin");
        jdbc.execute("drop table t_ds_project_user_permission");
        jdbc.execute("drop table t_ds_project_resource_authorization");
        jdbc.execute("alter table t_ds_audit_log alter column detail varchar(255)");
        jdbc.update("update t_ds_version set version = '3.4.3'");
        jdbc.update("insert into t_ds_alertgroup (id, group_name, create_user_id) values (900, 'existing', 100)");

        DatabaseDialect dialect = Mockito.mock(DatabaseDialect.class);
        Mockito.when(dialect.tableExists("t_ds_version")).thenReturn(true);
        UpgradeDao upgradeDao = new UpgradeDao();
        ReflectionTestUtils.setField(upgradeDao, "dataSource", dataSource);
        ReflectionTestUtils.setField(upgradeDao, "dbType", DbType.H2);
        ReflectionTestUtils.setField(upgradeDao, "databaseDialect", dialect);
        upgradeDao.upgradeDolphinScheduler("3.5.0_schema");

        Assertions.assertEquals("3.5.0", jdbc.queryForObject("select version from t_ds_version", String.class));
        Assertions.assertEquals(100, jdbc.queryForObject(
                "select create_user_id from t_ds_alertgroup where id = 900", Integer.class));
        verifyResourceAdmins(jdbc);
        verifyAuditDetails(jdbc);
    }

    @ParameterizedTest
    @EnumSource(value = DbType.class, names = {"MYSQL", "POSTGRE_SQL"})
    void upgradePreservesLegacyPermissionsAndExistingExecutions(DbType dbType) throws Exception {
        try (
                JdbcDatabaseContainer<?> database = dbType == DbType.MYSQL
                        ? new MySQLContainer<>("mysql:8.0")
                        : new PostgreSQLContainer<>("postgres:16.0")) {
            database.start();
            DriverManagerDataSource dataSource = new DriverManagerDataSource(database.getJdbcUrl(),
                    database.getUsername(), database.getPassword());
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            new SqlScriptRunner(dataSource, "sql/dolphinscheduler_" + dbType.getDb() + ".sql").execute();
            Assertions.assertEquals("3.5.0", jdbc.queryForObject("select version from t_ds_version", String.class));
            Assertions.assertEquals(0,
                    jdbc.queryForObject("select count(*) from t_ds_project_user_permission", Integer.class));
            Assertions.assertEquals(0,
                    jdbc.queryForObject("select count(*) from t_ds_project_resource_authorization", Integer.class));

            verifyResourceAdmins(jdbc);
            Assertions.assertEquals(0, jdbc.queryForObject("select count(*) from t_ds_queue", Integer.class));
            verifyNoQueueColumns(jdbc);
            verifyAuditDetails(jdbc);
            jdbc.execute(dbType == DbType.MYSQL
                    ? "alter table t_ds_audit_log modify column detail varchar(100), modify column model_name varchar(100)"
                    : "alter table t_ds_audit_log alter column detail type varchar(255)");
            // Reconstruct the pre-3.5.0 state using the same legacy schema.
            jdbc.execute("drop table t_ds_project_user_permission");
            jdbc.execute("drop table t_ds_project_resource_authorization");
            removeAlertSchema(jdbc);
            jdbc.execute("drop table t_ds_resource_admin");
            jdbc.update("insert into t_ds_alertgroup (id, group_name, create_user_id, create_time, update_time) "
                    + "values (900, 'existing', 100, current_timestamp, current_timestamp)");
            jdbc.update("update t_ds_version set version = '3.4.3'");
            jdbc.update("insert into t_ds_queue (id, queue_name, queue) values (42, 'Legacy Queue', 'legacy')");
            jdbc.execute("alter table t_ds_tenant add column queue_id int");
            jdbc.execute("alter table t_ds_user add column queue varchar(64)");
            // Older PostgreSQL installations can have an unmatched default tenant queue ID.
            jdbc.update("update t_ds_tenant set queue_id = ?", dbType == DbType.POSTGRE_SQL ? 0 : 42);
            jdbc.update("update t_ds_user set queue = 'legacy'");
            List<Map<String, Object>> legacyQueues = jdbc.queryForList(
                    "select id, queue, queue_name from t_ds_queue order by id");
            List<Map<String, Object>> tenants = jdbc.queryForList("select id, tenant_code from t_ds_tenant");
            List<Map<String, Object>> users = jdbc.queryForList("select id, user_name, tenant_id from t_ds_user");
            jdbc.update(
                    "insert into t_ds_relation_project_user (id, user_id, project_id, perm) values (900, 100, 200, 7)");
            jdbc.update(
                    "insert into t_ds_relation_datasource_user (id, user_id, datasource_id, perm) values (900, 100, 300, 7)");
            jdbc.update(
                    "insert into t_ds_task_instance (id, task_type, task_code, project_code, state) values (900, 'SHELL', 333, 200, 1)");
            jdbc.update("insert into t_ds_schedules (id, workflow_definition_code, start_time, end_time, crontab, "
                    + "failure_strategy, user_id, release_state, warning_type, create_time, update_time) "
                    + "values (900, 333, current_timestamp, current_timestamp, '0 0 * * * ?', 0, 100, 1, 0, "
                    + "current_timestamp, current_timestamp)");

            DatabaseDialect dialect = Mockito.mock(DatabaseDialect.class);
            Mockito.when(dialect.tableExists("t_ds_version")).thenReturn(true);
            UpgradeDao upgradeDao = Mockito.spy(new UpgradeDao());
            ReflectionTestUtils.setField(upgradeDao, "dataSource", dataSource);
            ReflectionTestUtils.setField(upgradeDao, "dbType", dbType);
            ReflectionTestUtils.setField(upgradeDao, "databaseDialect", dialect);
            DolphinSchedulerManager manager = new DolphinSchedulerManager(Collections.emptyList());
            ReflectionTestUtils.setField(manager, "upgradeDao", upgradeDao);
            ReflectionTestUtils.setField(manager, "databaseDialect", dialect);

            // Tools test resources contain a separate upgrade root; select the production steps explicitly.
            try (MockedStatic<SchemaUtils> schema = Mockito.mockStatic(SchemaUtils.class, Mockito.CALLS_REAL_METHODS)) {
                schema.when(SchemaUtils::getAllSchemaList)
                        .thenReturn(Arrays.asList("3.4.3_schema", "3.5.0_schema"));
                manager.upgradeDolphinScheduler();

                Assertions.assertEquals("3.5.0", jdbc.queryForObject("select version from t_ds_version", String.class));
                Assertions.assertEquals(legacyQueues, jdbc.queryForList(
                        "select id, queue, queue_name from t_ds_queue order by id"));
                verifyNoQueueColumns(jdbc);
                Assertions.assertEquals(tenants, jdbc.queryForList("select id, tenant_code from t_ds_tenant"));
                Assertions.assertEquals(users, jdbc.queryForList("select id, user_name, tenant_id from t_ds_user"));
                Assertions.assertEquals(0,
                        jdbc.queryForObject("select count(*) from t_ds_project_user_permission", Integer.class));
                Assertions.assertEquals(0,
                        jdbc.queryForObject("select count(*) from t_ds_project_resource_authorization", Integer.class));
                Assertions.assertEquals(7,
                        jdbc.queryForObject("select perm from t_ds_relation_project_user where id = 900",
                                Integer.class));
                Assertions.assertEquals(7,
                        jdbc.queryForObject("select perm from t_ds_relation_datasource_user where id = 900",
                                Integer.class));
                Assertions.assertEquals(1,
                        jdbc.queryForObject("select state from t_ds_task_instance where id = 900", Integer.class));
                Assertions.assertEquals(1,
                        jdbc.queryForObject("select release_state from t_ds_schedules where id = 900", Integer.class));

                verifyResourceAdmins(jdbc);
                verifyAuditDetails(jdbc);

                Assertions.assertEquals(100, jdbc.queryForObject(
                        "select create_user_id from t_ds_alertgroup where id = 900", Integer.class));
                String memberGrant = "insert into t_ds_project_user_permission (project_code, user_id, permission) "
                        + "values (200, 100, 'VIEW')";
                jdbc.update(memberGrant);
                Assertions.assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(memberGrant));
                String resourceGrant = "insert into t_ds_project_resource_authorization "
                        + "(project_code, resource_type, resource_key) values (200, 'WORKER_GROUP', ?)";
                jdbc.update(resourceGrant, "workers");
                jdbc.update(resourceGrant, "Workers");
                jdbc.update(resourceGrant, "workers ");
                jdbc.update(resourceGrant, "工作组");
                Assertions.assertThrows(DataIntegrityViolationException.class,
                        () -> jdbc.update(resourceGrant, "workers"));
                Assertions.assertEquals(1,
                        jdbc.queryForObject("select count(*) from t_ds_project_resource_authorization "
                                + "where resource_key = 'workers'", Integer.class));

                Assertions.assertEquals("工作组", jdbc.queryForObject(
                        "select resource_key from t_ds_project_resource_authorization where resource_key = ?",
                        String.class, "工作组"));
                manager.upgradeDolphinScheduler();

                Assertions.assertEquals(1,
                        jdbc.queryForObject("select count(*) from t_ds_project_user_permission", Integer.class));
                Assertions.assertEquals(4,
                        jdbc.queryForObject("select count(*) from t_ds_project_resource_authorization", Integer.class));
                MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
                factory.setDataSource(dataSource);
                MybatisConfiguration configuration = new MybatisConfiguration();
                configuration.addMapper(ProjectResourceAuthorizationMapper.class);
                configuration.addMapper(ProjectMapper.class);
                configuration.addMapper(ResourceAdminMapper.class);
                factory.setConfiguration(configuration);
                jdbc.update("insert into t_ds_project (code, name, user_id, create_time) "
                        + "values (200, 'authorization-lock', 1, current_timestamp)");
                try (SqlSession session = factory.getObject().openSession(true)) {
                    Assertions.assertEquals("authorization-lock",
                            session.getMapper(ProjectMapper.class).queryByCodeForUpdate(200L).getName());
                    ResourceAdminDao admins = new ResourceAdminDao(session.getMapper(ResourceAdminMapper.class));
                    Assertions.assertTrue(admins.lockResource(ProjectResourceType.ALERT_GROUP, 900));
                    Assertions.assertTrue(admins.lockUser(1));
                    admins.grant(ProjectResourceType.ALERT_GROUP, 900, 1);
                    Assertions.assertTrue(admins.isAdmin(ProjectResourceType.ALERT_GROUP, 900, 1));
                    Assertions.assertFalse(admins.isAdmin(ProjectResourceType.TASK_GROUP, 900, 1));
                    Assertions.assertTrue(admins.revoke(ProjectResourceType.ALERT_GROUP, 900, 1));
                    Assertions.assertTrue(admins.listUserIds(ProjectResourceType.ALERT_GROUP, 900).isEmpty());
                    ProjectResourceAuthorizationDao grants = new ProjectResourceAuthorizationDaoImpl(
                            session.getMapper(ProjectResourceAuthorizationMapper.class));
                    Assertions.assertTrue(grants.isAuthorized(200L, ProjectResourceType.WORKER_GROUP, "工作组"));
                    Assertions.assertFalse(grants.isAuthorized(200L, ProjectResourceType.WORKER_GROUP, "workers  "));
                    Assertions.assertEquals(Arrays.asList("workers", "Workers", "workers ", "工作组"),
                            grants.queryByProjectAndType(200L, ProjectResourceType.WORKER_GROUP).stream()
                                    .sorted(java.util.Comparator.comparing(ProjectResourceAuthorization::getId))
                                    .map(ProjectResourceAuthorization::getResourceKey).collect(Collectors.toList()));
                    grants.revokeAuthorization(200L, ProjectResourceType.WORKER_GROUP, "workers");
                    Assertions.assertFalse(grants.isAuthorized(200L, ProjectResourceType.WORKER_GROUP, "workers"));
                    Assertions.assertTrue(grants.isAuthorized(200L, ProjectResourceType.WORKER_GROUP, "Workers"));
                    Assertions.assertTrue(grants.isAuthorized(200L, ProjectResourceType.WORKER_GROUP, "workers "));
                }
                Mockito.verify(upgradeDao).upgradeDolphinScheduler("3.5.0_schema");
                Mockito.verify(upgradeDao, Mockito.never()).upgradeDolphinScheduler("3.4.3_schema");
            }
        }
    }

    private void verifyResourceAdmins(JdbcTemplate jdbc) {
        Assertions.assertEquals(0, jdbc.queryForObject("select count(*) from t_ds_resource_admin", Integer.class));
        String grant = "insert into t_ds_resource_admin (resource_type, resource_id, user_id) values (?, 900, ?)";
        jdbc.update(grant, "ALERT_GROUP", 100);
        jdbc.update(grant, "ALERT_GROUP", 101);
        jdbc.update(grant, "TASK_GROUP", 100);
        Assertions.assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(grant, "ALERT_GROUP", 100));
        Assertions.assertEquals(3, jdbc.update("delete from t_ds_resource_admin where resource_id = 900"));
    }

    private void verifyNoQueueColumns(JdbcTemplate jdbc) {
        Assertions.assertEquals(0, jdbc.queryForObject("select count(*) from information_schema.columns where "
                + "(table_name = 't_ds_tenant' and column_name = 'queue_id') "
                + "or (table_name = 't_ds_user' and column_name = 'queue')", Integer.class));
    }

    private void verifyAuditDetails(JdbcTemplate jdbc) {
        for (String key : Arrays.asList("workers", String.join("", Collections.nCopies(255, "w")),
                String.join("", Collections.nCopies(255, "\u0001")))) {
            Map<String, Object> changes = new LinkedHashMap<>();
            changes.put("resourceType", "WORKER_GROUP");
            changes.put("resourceKey", key);
            changes.put("before", false);
            changes.put("after", true);
            String detail = JSONUtils.toJsonString(changes);
            jdbc.update("insert into t_ds_audit_log (user_id, model_id, model_name, model_type, "
                    + "operation_type, description, detail, latency, create_time) "
                    + "values (1, 999, ?, 'PROJECT', 'AUTHORIZE', ?, ?, 0, current_timestamp)",
                    String.join("", Collections.nCopies(255, "p")), "grant-project-resource", detail);
            String stored = jdbc.queryForObject("select detail from t_ds_audit_log where model_id = 999",
                    String.class);
            Assertions.assertEquals(detail, stored);
            Assertions.assertEquals(key, JSONUtils.parseObject(stored, Map.class).get("resourceKey"));
            jdbc.update("delete from t_ds_audit_log where model_id = 999");
        }
    }

    private void removeAlertSchema(JdbcTemplate jdbc) {
        jdbc.execute("drop table t_ds_alert_rule");
        jdbc.execute("drop table t_ds_alert_template");
        for (String column : new String[]{"rule_id", "template_id", "severity", "task_instance_id", "event_context"}) {
            jdbc.execute("alter table t_ds_alert drop column " + column);
        }
        jdbc.execute("alter table t_ds_alert_plugin_instance drop column default_template_id");
    }

}
