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

import org.apache.dolphinscheduler.common.sql.SqlScriptRunner;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.JdbcDatabaseContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.PostgreSQLContainer;

import com.baomidou.mybatisplus.annotation.DbType;

class WorkflowSnapshotUpgradeIT {

    @ParameterizedTest
    @EnumSource(value = DbType.class, names = {"MYSQL", "POSTGRE_SQL"})
    void expandsSharedDefinitionsAndPreservesExecutedTaskContent(DbType dbType) throws Exception {
        try (
                JdbcDatabaseContainer<?> database = dbType == DbType.MYSQL
                        ? new MySQLContainer<>("mysql:8.0")
                        : new PostgreSQLContainer<>("postgres:16.0")) {
            database.start();
            DriverManagerDataSource source = new DriverManagerDataSource(database.getJdbcUrl(),
                    database.getUsername(), database.getPassword());
            JdbcTemplate jdbc = new JdbcTemplate(source);
            new SqlScriptRunner(source, "sql/dolphinscheduler_" + dbType.getDb() + ".sql").execute();
            new SqlScriptRunner(source, "workflow-snapshot-history.sql").execute();
            jdbc.update("delete from t_ds_task_definition where code = 11");
            new SqlScriptRunner(source, "sql/upgrade/3.5.0_schema/" + dbType.getDb() + "/dolphinscheduler_dml.sql")
                    .execute();

            Assertions.assertEquals(5, jdbc.queryForObject("select count(*) from t_ds_task_definition_log "
                    + "where workflow_definition_code = 10", Integer.class));
            Assertions.assertEquals(2, jdbc.queryForObject("select count(*) from t_ds_task_definition_log "
                    + "where code = 12 and task_params = 'shared' and workflow_definition_code = 10", Integer.class));
            Assertions.assertEquals(0, jdbc.queryForObject("select count(*) from t_ds_task_definition_log "
                    + "where workflow_definition_code = 10 and version = 3 and code = 12", Integer.class));
            Assertions.assertEquals(1, jdbc.queryForObject("select count(*) from t_ds_workflow_task_relation_log "
                    + "where workflow_definition_code = 10 and workflow_definition_version = 3 and post_task_code = 12",
                    Integer.class));
            Assertions.assertEquals(0, jdbc.queryForObject("select count(*) from t_ds_workflow_task_relation_log "
                    + "where post_task_version <> workflow_definition_version or "
                    + "(pre_task_code <> 0 and pre_task_version <> workflow_definition_version)", Integer.class));
            Assertions.assertEquals(2, jdbc.queryForObject("select version from t_ds_task_definition where code = 12",
                    Integer.class));
            Assertions.assertEquals(2, jdbc.queryForObject("select count(*) from t_ds_task_definition "
                    + "where workflow_definition_code = 10 and (code = 12 or (code = 11 and version = -1))",
                    Integer.class));
            String taskForInstance = "select d.task_params from t_ds_task_instance i "
                    + "join t_ds_task_definition_log d on d.id = i.task_definition_log_id where i.id = ?";
            Assertions.assertEquals("shared", jdbc.queryForObject(taskForInstance, String.class, 911));
            Assertions.assertEquals("shared", jdbc.queryForObject(taskForInstance, String.class, 912));
            Assertions.assertEquals("old", jdbc.queryForObject(taskForInstance, String.class, 913));
            Assertions.assertEquals(2, jdbc.queryForObject("select task_definition_version from t_ds_task_instance "
                    + "where id = 912", Integer.class));
            Assertions.assertEquals("shared", jdbc.queryForObject(taskForInstance, String.class, 914));
            Assertions.assertEquals(1, jdbc.queryForObject("select count(*) from t_ds_task_definition_log "
                    + "where workflow_definition_code = 0", Integer.class));
        }
    }
}
