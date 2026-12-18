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

-- Historical permissions are retained in the legacy tables without migration.

-- Store the project that owns the referenced workflow.
UPDATE t_ds_workflow_task_lineage lineage
JOIN t_ds_workflow_definition upstream ON upstream.code = lineage.dept_workflow_definition_code
SET lineage.dept_project_code = upstream.project_code
WHERE lineage.dept_project_code <> upstream.project_code;

START TRANSACTION;

-- Bind both ends of each historical edge to the exact pre-upgrade definition.
CREATE TEMPORARY TABLE ds_snapshot_source (
    workflow_code bigint NOT NULL, workflow_version int NOT NULL, task_code bigint NOT NULL,
    old_id int NOT NULL, PRIMARY KEY (workflow_code, workflow_version, task_code),
    UNIQUE (old_id, workflow_code, workflow_version)
);
INSERT INTO ds_snapshot_source (workflow_code, workflow_version, task_code, old_id)
SELECT r.workflow_code, r.workflow_version, r.task_code, t.id
FROM (
    SELECT workflow_definition_code AS workflow_code, workflow_definition_version AS workflow_version,
           project_code, pre_task_code AS task_code, pre_task_version AS task_version
    FROM t_ds_workflow_task_relation_log WHERE pre_task_code <> 0
    UNION
    SELECT workflow_definition_code, workflow_definition_version, project_code, post_task_code, post_task_version
    FROM t_ds_workflow_task_relation_log
) r
JOIN t_ds_task_definition_log t ON t.workflow_definition_code = 0 AND t.code = r.task_code
    AND t.version = r.task_version AND t.project_code = r.project_code;

INSERT INTO t_ds_task_definition_log (workflow_definition_code, code, version,
    name, description, project_code, user_id, task_type,
    task_execute_type, task_params, flag, task_priority, worker_group,
    environment_code, fail_retry_times, fail_retry_interval, timeout_flag, timeout_notify_strategy,
    timeout, delay_time, resource_ids, operator, task_group_id,
    task_group_priority, operate_time, cpu_quota, memory_max, create_time,
    update_time)
SELECT m.workflow_code, t.code, m.workflow_version,
    t.name, t.description, t.project_code, t.user_id, t.task_type,
    t.task_execute_type, t.task_params, t.flag, t.task_priority, t.worker_group,
    t.environment_code, t.fail_retry_times, t.fail_retry_interval, t.timeout_flag, t.timeout_notify_strategy,
    t.timeout, t.delay_time, t.resource_ids, t.operator, t.task_group_id,
    t.task_group_priority, t.operate_time, t.cpu_quota, t.memory_max, t.create_time,
    t.update_time
FROM ds_snapshot_source m JOIN t_ds_task_definition_log t ON t.id = m.old_id;

-- Instance edits can change the parent's version after execution. Retain the original
-- task log when the recorded task cannot be assigned to one workflow snapshot.
CREATE TEMPORARY TABLE ds_snapshot_unique (
    workflow_code bigint NOT NULL, old_id int NOT NULL, workflow_version int NOT NULL, PRIMARY KEY (workflow_code, old_id)
);
INSERT INTO ds_snapshot_unique
SELECT workflow_code, old_id, MIN(workflow_version)
FROM ds_snapshot_source GROUP BY workflow_code, old_id HAVING COUNT(*) = 1;

CREATE TEMPORARY TABLE ds_snapshot_instance (
    instance_id int PRIMARY KEY, snapshot_id int NOT NULL, snapshot_version int NOT NULL
);
INSERT INTO ds_snapshot_instance (instance_id, snapshot_id, snapshot_version)
SELECT i.id, COALESCE(s.id, old.id), COALESCE(s.version, old.version)
FROM t_ds_task_instance i
JOIN t_ds_task_definition_log old ON old.workflow_definition_code = 0
    AND old.code = i.task_code AND old.version = i.task_definition_version
    AND (i.project_code IS NULL OR i.project_code = old.project_code)
LEFT JOIN t_ds_workflow_instance w ON w.id = i.workflow_instance_id
LEFT JOIN ds_snapshot_source m ON m.workflow_code = w.workflow_definition_code
    AND m.workflow_version = w.workflow_definition_version AND m.task_code = i.task_code AND m.old_id = old.id
LEFT JOIN ds_snapshot_unique u ON u.workflow_code = w.workflow_definition_code AND u.old_id = old.id
LEFT JOIN t_ds_task_definition_log s ON s.workflow_definition_code = w.workflow_definition_code
    AND s.version = COALESCE(m.workflow_version, u.workflow_version) AND s.code = i.task_code;

UPDATE t_ds_task_instance i JOIN ds_snapshot_instance m ON i.id = m.instance_id
SET i.task_definition_log_id = m.snapshot_id, i.task_definition_version = m.snapshot_version;

-- Reserve every referenced code, including nodes that only exist in history.
CREATE TEMPORARY TABLE ds_snapshot_current (task_code bigint PRIMARY KEY, workflow_code bigint NOT NULL, project_code bigint NOT NULL);
INSERT INTO ds_snapshot_current (task_code, workflow_code, project_code)
SELECT task_code, MIN(workflow_definition_code), MIN(project_code)
FROM (
    SELECT pre_task_code AS task_code, workflow_definition_code, project_code FROM t_ds_workflow_task_relation
    UNION ALL SELECT post_task_code, workflow_definition_code, project_code FROM t_ds_workflow_task_relation
    UNION ALL SELECT pre_task_code, workflow_definition_code, project_code FROM t_ds_workflow_task_relation_log
    UNION ALL SELECT post_task_code, workflow_definition_code, project_code FROM t_ds_workflow_task_relation_log
) refs WHERE task_code <> 0 GROUP BY task_code;

UPDATE t_ds_task_definition t JOIN ds_snapshot_current m ON t.code = m.task_code
SET t.workflow_definition_code = m.workflow_code;
UPDATE t_ds_task_definition t JOIN t_ds_workflow_task_relation r ON r.post_task_code = t.code
    AND r.project_code = t.project_code AND r.post_task_version = t.version
SET t.version = r.workflow_definition_version;

INSERT INTO t_ds_task_definition (code, workflow_definition_code, project_code, version, task_type, create_time, update_time)
SELECT m.task_code, m.workflow_code, m.project_code, -1, '', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP
FROM ds_snapshot_current m LEFT JOIN t_ds_task_definition t ON t.code = m.task_code WHERE t.id IS NULL;

UPDATE t_ds_workflow_task_relation SET post_task_version = workflow_definition_version,
    pre_task_version = CASE WHEN pre_task_code = 0 THEN 0 ELSE workflow_definition_version END;
UPDATE t_ds_workflow_task_relation_log SET post_task_version = workflow_definition_version,
    pre_task_version = CASE WHEN pre_task_code = 0 THEN 0 ELSE workflow_definition_version END;
UPDATE t_ds_workflow_task_lineage SET task_definition_version = workflow_definition_version
WHERE task_definition_code <> 0;

-- Remove only superseded source rows. Preserve standalone history and original
-- definitions still needed by executions that predate an instance edit.
DELETE FROM t_ds_task_definition_log
WHERE workflow_definition_code = 0
  AND EXISTS (SELECT 1 FROM ds_snapshot_source m WHERE m.old_id = t_ds_task_definition_log.id)
  AND NOT EXISTS (SELECT 1 FROM t_ds_task_instance i WHERE i.task_definition_log_id = t_ds_task_definition_log.id);

COMMIT;
