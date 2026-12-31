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

CREATE TABLE t_ds_project_user_permission (
    id INT AUTO_INCREMENT NOT NULL,
    project_code BIGINT NOT NULL,
    user_id INT NOT NULL,
    permission VARCHAR(32) NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_project_user_permission UNIQUE (project_code, user_id, permission)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_user_permission_project ON t_ds_project_user_permission (user_id, permission, project_code);

-- Presence of a row grants the project use of the resource.
CREATE TABLE t_ds_project_resource_authorization (
    id INT AUTO_INCREMENT NOT NULL,
    project_code BIGINT NOT NULL,
    resource_type VARCHAR(32) NOT NULL,
    -- Up to 255 UTF-8 characters, preserving case and trailing spaces.
    resource_key VARBINARY(1020) NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uk_project_resource_authorization UNIQUE (project_code, resource_type, resource_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_resource_authorization_project ON t_ds_project_resource_authorization (resource_type, resource_key, project_code);

-- Resource administrators are independent of project permissions and project use grants.
CREATE TABLE t_ds_resource_admin (
    resource_type VARCHAR(32) NOT NULL,
    resource_id INT NOT NULL,
    user_id INT NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (resource_type, resource_id, user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
CREATE INDEX idx_resource_admin_user ON t_ds_resource_admin (user_id, resource_type, resource_id);

-- Preserve complete project authorization audit details.
ALTER TABLE t_ds_audit_log MODIFY COLUMN detail varchar(2048) DEFAULT NULL, MODIFY COLUMN model_name varchar(255) DEFAULT NULL;

-- Keep the legacy t_ds_queue table and its data on upgrade.
ALTER TABLE t_ds_tenant DROP COLUMN queue_id;
ALTER TABLE t_ds_user DROP COLUMN queue;

-- Custom alert templates and consolidated alert rules (DSIP-109).
CREATE TABLE t_ds_alert_template (
    id INT AUTO_INCREMENT NOT NULL PRIMARY KEY,
    template_name VARCHAR(255) NOT NULL,
    alert_type INT NOT NULL,
    format_type VARCHAR(16) NOT NULL,
    title_template TEXT NOT NULL,
    content_template mediumtext NOT NULL,
    is_built_in TINYINT NOT NULL DEFAULT 0,
    description VARCHAR(512),
    create_user_id INT,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_alert_template_name UNIQUE (template_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE t_ds_alert_rule (
    id INT AUTO_INCREMENT NOT NULL PRIMARY KEY,
    rule_name VARCHAR(255) NOT NULL,
    scope_type VARCHAR(16) NOT NULL,
    project_code BIGINT,
    workflow_codes TEXT,
    event_types TEXT NOT NULL,
    condition_config TEXT,
    severity VARCHAR(16) NOT NULL DEFAULT 'WARNING',
    alert_group_id INT NOT NULL,
    template_id INT,
    channel_template_overrides TEXT,
    enabled TINYINT NOT NULL DEFAULT 1,
    description VARCHAR(512),
    create_user_id INT,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_alert_rule_name UNIQUE (rule_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_alert_rule_scope ON t_ds_alert_rule (scope_type, project_code, enabled);

ALTER TABLE t_ds_alert ADD COLUMN rule_id INT;
ALTER TABLE t_ds_alert ADD COLUMN template_id INT;
ALTER TABLE t_ds_alert ADD COLUMN severity VARCHAR(16);
ALTER TABLE t_ds_alert ADD COLUMN task_instance_id INT;
ALTER TABLE t_ds_alert ADD COLUMN event_context mediumtext;
ALTER TABLE t_ds_alert_plugin_instance ADD COLUMN default_template_id INT;

ALTER TABLE t_ds_alert CONVERT TO CHARACTER SET utf8mb4;
ALTER TABLE t_ds_alert MODIFY COLUMN content mediumtext;
ALTER TABLE t_ds_alert MODIFY COLUMN event_context mediumtext;
