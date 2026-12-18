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

INSERT INTO t_ds_task_definition_log (code, version, project_code, task_type, task_params, create_time, update_time)
VALUES (11, 1, 100, 'SHELL', 'old', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (11, 2, 100, 'SHELL', 'changed', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (12, 1, 100, 'SHELL', 'shared', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO t_ds_workflow_task_relation_log
    (project_code, workflow_definition_code, workflow_definition_version, pre_task_code, pre_task_version,
     post_task_code, post_task_version, create_time, update_time)
VALUES (100, 10, 1, 0, 0, 11, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (100, 10, 1, 11, 1, 12, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (100, 10, 2, 0, 0, 11, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (100, 10, 2, 11, 2, 12, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
INSERT INTO t_ds_workflow_task_relation
    (project_code, workflow_definition_code, workflow_definition_version, pre_task_code, pre_task_version,
     post_task_code, post_task_version, create_time, update_time)
SELECT project_code, workflow_definition_code, workflow_definition_version, pre_task_code, pre_task_version,
       post_task_code, post_task_version, create_time, update_time
FROM t_ds_workflow_task_relation_log WHERE workflow_definition_version = 2;
INSERT INTO t_ds_task_definition (code, version, project_code, task_type, create_time, update_time)
VALUES (11, 2, 100, 'SHELL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (12, 1, 100, 'SHELL', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

INSERT INTO t_ds_workflow_instance (id, workflow_definition_code, workflow_definition_version, project_code, executor_id)
VALUES (101, 10, 1, 100, 1), (102, 10, 2, 100, 1), (103, 10, 2, 100, 1);
INSERT INTO t_ds_task_instance (id, task_type, task_code, task_definition_version, workflow_instance_id)
VALUES (911, 'SHELL', 12, 1, 101), (912, 'SHELL', 12, 1, 102), (913, 'SHELL', 11, 1, 103);

-- Task 12 ran before an instance edit. Its old task version occurs in two snapshots
-- and the edited instance now points to a third version referencing a deleted task definition.
INSERT INTO t_ds_workflow_task_relation_log
    (project_code, workflow_definition_code, workflow_definition_version, pre_task_code, pre_task_version,
     post_task_code, post_task_version, create_time, update_time)
VALUES (100, 10, 3, 0, 0, 11, 2, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
       (100, 10, 3, 11, 2, 12, 9, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
INSERT INTO t_ds_workflow_instance (id, workflow_definition_code, workflow_definition_version, project_code, executor_id)
VALUES (104, 10, 3, 100, 1);
INSERT INTO t_ds_task_instance (id, task_type, task_code, task_definition_version, workflow_instance_id)
VALUES (914, 'SHELL', 12, 1, 104);
