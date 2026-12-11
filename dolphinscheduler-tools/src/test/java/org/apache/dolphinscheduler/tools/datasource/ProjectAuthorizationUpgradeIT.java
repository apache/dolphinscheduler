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
import org.apache.dolphinscheduler.dao.plugin.api.dialect.DatabaseDialect;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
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

            verifyAuditDetails(jdbc);
            jdbc.execute(dbType == DbType.MYSQL
                    ? "alter table t_ds_audit_log modify column detail varchar(100), modify column model_name varchar(100)"
                    : "alter table t_ds_audit_log alter column detail type varchar(255)");
            // Reconstruct the pre-3.5.0 state using the same legacy schema.
            jdbc.execute(dbType == DbType.MYSQL
                    ? "drop index uk_task_workflow_version_code on t_ds_task_definition_log"
                    : "drop index uk_task_workflow_version_code");
            jdbc.execute(dbType == DbType.MYSQL
                    ? "drop index uk_task_definition_code on t_ds_task_definition"
                    : "drop index uk_task_definition_code");
            jdbc.execute(dbType == DbType.MYSQL
                    ? "drop index idx_task_owner on t_ds_task_definition"
                    : "drop index idx_task_owner");
            jdbc.execute("alter table t_ds_task_definition drop column workflow_definition_code");
            jdbc.execute("alter table t_ds_task_definition_log drop column workflow_definition_code");
            jdbc.execute("alter table t_ds_task_instance drop column task_definition_log_id");
            jdbc.execute("drop table t_ds_project_user_permission");
            jdbc.execute("drop table t_ds_project_resource_authorization");
            jdbc.update("update t_ds_version set version = '3.4.3'");
            if (dbType == DbType.POSTGRE_SQL) {
                // Reproduce the PostgreSQL 3.2.0 default tenant and a non-1 default queue id.
                jdbc.update("update t_ds_queue set id = 42, queue_name = 'Default Queue' where queue = 'default'");
                jdbc.update("update t_ds_tenant set queue_id = 0 where id = -1");
            }
            List<Map<String, Object>> legacyQueues = jdbc.queryForList(
                    "select id, queue, queue_name from t_ds_queue order by id");
            List<Map<String, Object>> legacyTenantQueues = jdbc.queryForList(
                    "select id, queue_id from t_ds_tenant order by id");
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
                String relationColumns = " (project_code, workflow_definition_code, workflow_definition_version, "
                        + "pre_task_code, pre_task_version, post_task_code, post_task_version, create_time, update_time) ";
                jdbc.update("insert into t_ds_workflow_task_relation" + relationColumns
                        + "values (200, 10, 2, 0, 0, 31, 1, current_timestamp, current_timestamp)");
                jdbc.update("insert into t_ds_workflow_task_relation_log" + relationColumns
                        + "values (200, 20, 1, 31, 1, 32, 1, current_timestamp, current_timestamp)");
                IllegalStateException conflict = Assertions.assertThrows(IllegalStateException.class,
                        manager::upgradeDolphinScheduler);
                Assertions.assertEquals("Task code 31 belongs to multiple workflows (10 and 20). "
                        + "Correct the workflow task relations before upgrading to 3.5.0.", conflict.getMessage());
                Assertions.assertFalse(jdbc.queryForObject(
                        "select count(*) > 0 from information_schema.tables where table_name = 't_ds_project_user_permission'",
                        Boolean.class));
                Assertions.assertEquals("3.4.3", jdbc.queryForObject("select version from t_ds_version", String.class));
                jdbc.update("update t_ds_workflow_task_relation_log set workflow_definition_code = 10 "
                        + "where workflow_definition_code = 20");
                jdbc.update(
                        "insert into t_ds_task_definition (code, project_code, task_type, create_time, update_time) "
                                + "values (31, 200, 'SHELL', current_timestamp, current_timestamp), "
                                + "(31, 200, 'SHELL', current_timestamp, current_timestamp)");
                IllegalStateException duplicate = Assertions.assertThrows(IllegalStateException.class,
                        manager::upgradeDolphinScheduler);
                Assertions
                        .assertTrue(duplicate.getMessage().contains("Duplicate current task definitions for code 31"));
                Assertions.assertEquals("3.4.3", jdbc.queryForObject("select version from t_ds_version", String.class));
                jdbc.update("delete from t_ds_task_definition where code = 31");
                manager.upgradeDolphinScheduler();

                Assertions.assertEquals("3.5.0", jdbc.queryForObject("select version from t_ds_version", String.class));
                Assertions.assertEquals(legacyQueues, jdbc.queryForList(
                        "select id, queue, queue_name from t_ds_queue order by id"));
                Assertions.assertEquals(legacyTenantQueues, jdbc.queryForList(
                        "select id, queue_id from t_ds_tenant order by id"));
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

                verifyAuditDetails(jdbc);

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
                factory.setConfiguration(configuration);
                jdbc.update("insert into t_ds_project (code, name, user_id, create_time) "
                        + "values (200, 'authorization-lock', 1, current_timestamp)");
                try (SqlSession session = factory.getObject().openSession(true)) {
                    Assertions.assertEquals("authorization-lock",
                            session.getMapper(ProjectMapper.class).queryByCodeForUpdate(200L).getName());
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
                Mockito.verify(upgradeDao, Mockito.times(3)).upgradeDolphinScheduler("3.5.0_schema");
                Mockito.verify(upgradeDao, Mockito.never()).upgradeDolphinScheduler("3.4.3_schema");
            }
        }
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

}
