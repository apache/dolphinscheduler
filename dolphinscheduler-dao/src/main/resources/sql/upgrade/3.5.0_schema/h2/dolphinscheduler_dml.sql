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
SET dept_project_code = (SELECT upstream.project_code FROM t_ds_workflow_definition upstream
                         WHERE upstream.code = lineage.dept_workflow_definition_code)
WHERE EXISTS (SELECT 1 FROM t_ds_workflow_definition upstream
              WHERE upstream.code = lineage.dept_workflow_definition_code
                AND lineage.dept_project_code <> upstream.project_code);

-- Built-in templates retain the legacy alert information and expose instance links.
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow failure (HTML)', 0, 'HTML', '[{{severity}}] Workflow failure: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default workflow failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow failure (MARKDOWN)', 0, 'MARKDOWN', '[{{severity}}] Workflow failure: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default workflow failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow failure (TEXT)', 0, 'TEXT', '[{{severity}}] Workflow failure: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
duration: {{duration}}', 1, 'Default workflow failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow failure (JSON)', 0, 'JSON', '[{{severity}}] Workflow failure: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default workflow failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow success (HTML)', 1, 'HTML', '[{{severity}}] Workflow success: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default workflow success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow success (MARKDOWN)', 1, 'MARKDOWN', '[{{severity}}] Workflow success: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default workflow success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow success (TEXT)', 1, 'TEXT', '[{{severity}}] Workflow success: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
duration: {{duration}}', 1, 'Default workflow success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow success (JSON)', 1, 'JSON', '[{{severity}}] Workflow success: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default workflow success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow blocked (HTML)', 2, 'HTML', '[{{severity}}] Workflow blocked: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default workflow blocked template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow blocked (MARKDOWN)', 2, 'MARKDOWN', '[{{severity}}] Workflow blocked: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default workflow blocked template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow blocked (TEXT)', 2, 'TEXT', '[{{severity}}] Workflow blocked: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
duration: {{duration}}', 1, 'Default workflow blocked template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow blocked (JSON)', 2, 'JSON', '[{{severity}}] Workflow blocked: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default workflow blocked template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow timeout (HTML)', 3, 'HTML', '[{{severity}}] Workflow timeout: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default workflow timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow timeout (MARKDOWN)', 3, 'MARKDOWN', '[{{severity}}] Workflow timeout: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default workflow timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow timeout (TEXT)', 3, 'TEXT', '[{{severity}}] Workflow timeout: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
duration: {{duration}}', 1, 'Default workflow timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Workflow timeout (JSON)', 3, 'JSON', '[{{severity}}] Workflow timeout: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default workflow timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task failure (HTML)', 5, 'HTML', '[{{severity}}] Task failure: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>taskInstanceId</th><td>{{taskInstanceId}}</td></tr><tr><th>taskCode</th><td>{{taskCode}}</td></tr><tr><th>taskName</th><td>{{taskName}}</td></tr><tr><th>taskType</th><td>{{taskType}}</td></tr><tr><th>taskState</th><td>{{taskState}}</td></tr><tr><th>retryTimes</th><td>{{retryTimes}}</td></tr><tr><th>taskStartTime</th><td>{{taskStartTime}}</td></tr><tr><th>taskEndTime</th><td>{{taskEndTime}}</td></tr><tr><th>taskHost</th><td>{{taskHost}}</td></tr><tr><th>taskPriority</th><td>{{taskPriority}}</td></tr><tr><th>logPath</th><td>{{logPath}}</td></tr><tr><th>errorLogSnippet</th><td>{{errorLogSnippet}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>taskInstanceUrl</th><td>{{taskInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default task failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task failure (MARKDOWN)', 5, 'MARKDOWN', '[{{severity}}] Task failure: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| taskInstanceId | {{taskInstanceId}} |
| taskCode | {{taskCode}} |
| taskName | {{taskName}} |
| taskType | {{taskType}} |
| taskState | {{taskState}} |
| retryTimes | {{retryTimes}} |
| taskStartTime | {{taskStartTime}} |
| taskEndTime | {{taskEndTime}} |
| taskHost | {{taskHost}} |
| taskPriority | {{taskPriority}} |
| logPath | {{logPath}} |
| errorLogSnippet | {{errorLogSnippet}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| taskInstanceUrl | {{taskInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default task failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task failure (TEXT)', 5, 'TEXT', '[{{severity}}] Task failure: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
taskInstanceId: {{taskInstanceId}}
taskCode: {{taskCode}}
taskName: {{taskName}}
taskType: {{taskType}}
taskState: {{taskState}}
retryTimes: {{retryTimes}}
taskStartTime: {{taskStartTime}}
taskEndTime: {{taskEndTime}}
taskHost: {{taskHost}}
taskPriority: {{taskPriority}}
logPath: {{logPath}}
errorLogSnippet: {{errorLogSnippet}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
taskInstanceUrl: {{taskInstanceUrl}}
duration: {{duration}}', 1, 'Default task failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task failure (JSON)', 5, 'JSON', '[{{severity}}] Task failure: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "taskInstanceId": "{{taskInstanceId}}", "taskCode": "{{taskCode}}", "taskName": "{{taskName}}", "taskType": "{{taskType}}", "taskState": "{{taskState}}", "retryTimes": "{{retryTimes}}", "taskStartTime": "{{taskStartTime}}", "taskEndTime": "{{taskEndTime}}", "taskHost": "{{taskHost}}", "taskPriority": "{{taskPriority}}", "logPath": "{{logPath}}", "errorLogSnippet": "{{errorLogSnippet}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "taskInstanceUrl": "{{taskInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default task failure template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task success (HTML)', 6, 'HTML', '[{{severity}}] Task success: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>taskInstanceId</th><td>{{taskInstanceId}}</td></tr><tr><th>taskCode</th><td>{{taskCode}}</td></tr><tr><th>taskName</th><td>{{taskName}}</td></tr><tr><th>taskType</th><td>{{taskType}}</td></tr><tr><th>taskState</th><td>{{taskState}}</td></tr><tr><th>retryTimes</th><td>{{retryTimes}}</td></tr><tr><th>taskStartTime</th><td>{{taskStartTime}}</td></tr><tr><th>taskEndTime</th><td>{{taskEndTime}}</td></tr><tr><th>taskHost</th><td>{{taskHost}}</td></tr><tr><th>taskPriority</th><td>{{taskPriority}}</td></tr><tr><th>logPath</th><td>{{logPath}}</td></tr><tr><th>errorLogSnippet</th><td>{{errorLogSnippet}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>taskInstanceUrl</th><td>{{taskInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default task success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task success (MARKDOWN)', 6, 'MARKDOWN', '[{{severity}}] Task success: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| taskInstanceId | {{taskInstanceId}} |
| taskCode | {{taskCode}} |
| taskName | {{taskName}} |
| taskType | {{taskType}} |
| taskState | {{taskState}} |
| retryTimes | {{retryTimes}} |
| taskStartTime | {{taskStartTime}} |
| taskEndTime | {{taskEndTime}} |
| taskHost | {{taskHost}} |
| taskPriority | {{taskPriority}} |
| logPath | {{logPath}} |
| errorLogSnippet | {{errorLogSnippet}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| taskInstanceUrl | {{taskInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default task success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task success (TEXT)', 6, 'TEXT', '[{{severity}}] Task success: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
taskInstanceId: {{taskInstanceId}}
taskCode: {{taskCode}}
taskName: {{taskName}}
taskType: {{taskType}}
taskState: {{taskState}}
retryTimes: {{retryTimes}}
taskStartTime: {{taskStartTime}}
taskEndTime: {{taskEndTime}}
taskHost: {{taskHost}}
taskPriority: {{taskPriority}}
logPath: {{logPath}}
errorLogSnippet: {{errorLogSnippet}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
taskInstanceUrl: {{taskInstanceUrl}}
duration: {{duration}}', 1, 'Default task success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task success (JSON)', 6, 'JSON', '[{{severity}}] Task success: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "taskInstanceId": "{{taskInstanceId}}", "taskCode": "{{taskCode}}", "taskName": "{{taskName}}", "taskType": "{{taskType}}", "taskState": "{{taskState}}", "retryTimes": "{{retryTimes}}", "taskStartTime": "{{taskStartTime}}", "taskEndTime": "{{taskEndTime}}", "taskHost": "{{taskHost}}", "taskPriority": "{{taskPriority}}", "logPath": "{{logPath}}", "errorLogSnippet": "{{errorLogSnippet}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "taskInstanceUrl": "{{taskInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default task success template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task timeout (HTML)', 7, 'HTML', '[{{severity}}] Task timeout: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>taskInstanceId</th><td>{{taskInstanceId}}</td></tr><tr><th>taskCode</th><td>{{taskCode}}</td></tr><tr><th>taskName</th><td>{{taskName}}</td></tr><tr><th>taskType</th><td>{{taskType}}</td></tr><tr><th>taskState</th><td>{{taskState}}</td></tr><tr><th>retryTimes</th><td>{{retryTimes}}</td></tr><tr><th>taskStartTime</th><td>{{taskStartTime}}</td></tr><tr><th>taskEndTime</th><td>{{taskEndTime}}</td></tr><tr><th>taskHost</th><td>{{taskHost}}</td></tr><tr><th>taskPriority</th><td>{{taskPriority}}</td></tr><tr><th>logPath</th><td>{{logPath}}</td></tr><tr><th>errorLogSnippet</th><td>{{errorLogSnippet}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>taskInstanceUrl</th><td>{{taskInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default task timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task timeout (MARKDOWN)', 7, 'MARKDOWN', '[{{severity}}] Task timeout: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| taskInstanceId | {{taskInstanceId}} |
| taskCode | {{taskCode}} |
| taskName | {{taskName}} |
| taskType | {{taskType}} |
| taskState | {{taskState}} |
| retryTimes | {{retryTimes}} |
| taskStartTime | {{taskStartTime}} |
| taskEndTime | {{taskEndTime}} |
| taskHost | {{taskHost}} |
| taskPriority | {{taskPriority}} |
| logPath | {{logPath}} |
| errorLogSnippet | {{errorLogSnippet}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| taskInstanceUrl | {{taskInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default task timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task timeout (TEXT)', 7, 'TEXT', '[{{severity}}] Task timeout: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
taskInstanceId: {{taskInstanceId}}
taskCode: {{taskCode}}
taskName: {{taskName}}
taskType: {{taskType}}
taskState: {{taskState}}
retryTimes: {{retryTimes}}
taskStartTime: {{taskStartTime}}
taskEndTime: {{taskEndTime}}
taskHost: {{taskHost}}
taskPriority: {{taskPriority}}
logPath: {{logPath}}
errorLogSnippet: {{errorLogSnippet}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
taskInstanceUrl: {{taskInstanceUrl}}
duration: {{duration}}', 1, 'Default task timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task timeout (JSON)', 7, 'JSON', '[{{severity}}] Task timeout: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "taskInstanceId": "{{taskInstanceId}}", "taskCode": "{{taskCode}}", "taskName": "{{taskName}}", "taskType": "{{taskType}}", "taskState": "{{taskState}}", "retryTimes": "{{retryTimes}}", "taskStartTime": "{{taskStartTime}}", "taskEndTime": "{{taskEndTime}}", "taskHost": "{{taskHost}}", "taskPriority": "{{taskPriority}}", "logPath": "{{logPath}}", "errorLogSnippet": "{{errorLogSnippet}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "taskInstanceUrl": "{{taskInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default task timeout template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task result (HTML)', 8, 'HTML', '{{#taskResultTitle}}{{taskResultTitle}}{{/taskResultTitle}}{{^taskResultTitle}}[{{severity}}] Task result: {{workflowInstanceName}}{{/taskResultTitle}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>taskInstanceId</th><td>{{taskInstanceId}}</td></tr><tr><th>taskCode</th><td>{{taskCode}}</td></tr><tr><th>taskName</th><td>{{taskName}}</td></tr><tr><th>taskType</th><td>{{taskType}}</td></tr><tr><th>taskState</th><td>{{taskState}}</td></tr><tr><th>retryTimes</th><td>{{retryTimes}}</td></tr><tr><th>taskStartTime</th><td>{{taskStartTime}}</td></tr><tr><th>taskEndTime</th><td>{{taskEndTime}}</td></tr><tr><th>taskHost</th><td>{{taskHost}}</td></tr><tr><th>taskPriority</th><td>{{taskPriority}}</td></tr><tr><th>logPath</th><td>{{logPath}}</td></tr><tr><th>errorLogSnippet</th><td>{{errorLogSnippet}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>taskInstanceUrl</th><td>{{taskInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr><tr><th>taskResultTitle</th><td>{{taskResultTitle}}</td></tr><tr><th>taskResult</th><td>{{taskResult}}</td></tr></table>', 1, 'Default task result template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task result (MARKDOWN)', 8, 'MARKDOWN', '{{#taskResultTitle}}{{taskResultTitle}}{{/taskResultTitle}}{{^taskResultTitle}}[{{severity}}] Task result: {{workflowInstanceName}}{{/taskResultTitle}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| taskInstanceId | {{taskInstanceId}} |
| taskCode | {{taskCode}} |
| taskName | {{taskName}} |
| taskType | {{taskType}} |
| taskState | {{taskState}} |
| retryTimes | {{retryTimes}} |
| taskStartTime | {{taskStartTime}} |
| taskEndTime | {{taskEndTime}} |
| taskHost | {{taskHost}} |
| taskPriority | {{taskPriority}} |
| logPath | {{logPath}} |
| errorLogSnippet | {{errorLogSnippet}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| taskInstanceUrl | {{taskInstanceUrl}} |
| duration | {{duration}} |
| taskResultTitle | {{taskResultTitle}} |
| taskResult | {{taskResult}} |', 1, 'Default task result template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task result (TEXT)', 8, 'TEXT', '{{#taskResultTitle}}{{taskResultTitle}}{{/taskResultTitle}}{{^taskResultTitle}}[{{severity}}] Task result: {{workflowInstanceName}}{{/taskResultTitle}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
taskInstanceId: {{taskInstanceId}}
taskCode: {{taskCode}}
taskName: {{taskName}}
taskType: {{taskType}}
taskState: {{taskState}}
retryTimes: {{retryTimes}}
taskStartTime: {{taskStartTime}}
taskEndTime: {{taskEndTime}}
taskHost: {{taskHost}}
taskPriority: {{taskPriority}}
logPath: {{logPath}}
errorLogSnippet: {{errorLogSnippet}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
taskInstanceUrl: {{taskInstanceUrl}}
duration: {{duration}}
taskResultTitle: {{taskResultTitle}}
taskResult: {{taskResult}}', 1, 'Default task result template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task result (JSON)', 8, 'JSON', '{{#taskResultTitle}}{{taskResultTitle}}{{/taskResultTitle}}{{^taskResultTitle}}[{{severity}}] Task result: {{workflowInstanceName}}{{/taskResultTitle}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "taskInstanceId": "{{taskInstanceId}}", "taskCode": "{{taskCode}}", "taskName": "{{taskName}}", "taskType": "{{taskType}}", "taskState": "{{taskState}}", "retryTimes": "{{retryTimes}}", "taskStartTime": "{{taskStartTime}}", "taskEndTime": "{{taskEndTime}}", "taskHost": "{{taskHost}}", "taskPriority": "{{taskPriority}}", "logPath": "{{logPath}}", "errorLogSnippet": "{{errorLogSnippet}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "taskInstanceUrl": "{{taskInstanceUrl}}", "duration": "{{duration}}", "taskResultTitle": "{{taskResultTitle}}", "taskResult": "{{taskResult}}"}', 1, 'Default task result template');

INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task retry (HTML)', 9, 'HTML', '[{{severity}}] Task retry: {{workflowInstanceName}}', '<table><tr><th>alertType</th><td>{{alertType}}</td></tr><tr><th>alertTime</th><td>{{alertTime}}</td></tr><tr><th>severity</th><td>{{severity}}</td></tr><tr><th>ruleName</th><td>{{ruleName}}</td></tr><tr><th>projectCode</th><td>{{projectCode}}</td></tr><tr><th>projectName</th><td>{{projectName}}</td></tr><tr><th>owner</th><td>{{owner}}</td></tr><tr><th>workflowDefinitionCode</th><td>{{workflowDefinitionCode}}</td></tr><tr><th>workflowDefinitionName</th><td>{{workflowDefinitionName}}</td></tr><tr><th>workflowDefinitionVersion</th><td>{{workflowDefinitionVersion}}</td></tr><tr><th>workflowInstanceId</th><td>{{workflowInstanceId}}</td></tr><tr><th>workflowInstanceName</th><td>{{workflowInstanceName}}</td></tr><tr><th>commandType</th><td>{{commandType}}</td></tr><tr><th>workflowExecutionStatus</th><td>{{workflowExecutionStatus}}</td></tr><tr><th>modifyBy</th><td>{{modifyBy}}</td></tr><tr><th>recovery</th><td>{{recovery}}</td></tr><tr><th>runTimes</th><td>{{runTimes}}</td></tr><tr><th>workflowStartTime</th><td>{{workflowStartTime}}</td></tr><tr><th>workflowEndTime</th><td>{{workflowEndTime}}</td></tr><tr><th>workflowHost</th><td>{{workflowHost}}</td></tr><tr><th>taskInstanceId</th><td>{{taskInstanceId}}</td></tr><tr><th>taskCode</th><td>{{taskCode}}</td></tr><tr><th>taskName</th><td>{{taskName}}</td></tr><tr><th>taskType</th><td>{{taskType}}</td></tr><tr><th>taskState</th><td>{{taskState}}</td></tr><tr><th>retryTimes</th><td>{{retryTimes}}</td></tr><tr><th>taskStartTime</th><td>{{taskStartTime}}</td></tr><tr><th>taskEndTime</th><td>{{taskEndTime}}</td></tr><tr><th>taskHost</th><td>{{taskHost}}</td></tr><tr><th>taskPriority</th><td>{{taskPriority}}</td></tr><tr><th>logPath</th><td>{{logPath}}</td></tr><tr><th>errorLogSnippet</th><td>{{errorLogSnippet}}</td></tr><tr><th>event</th><td>{{event}}</td></tr><tr><th>warnLevel</th><td>{{warnLevel}}</td></tr><tr><th>workflowInstanceUrl</th><td>{{workflowInstanceUrl}}</td></tr><tr><th>taskInstanceUrl</th><td>{{taskInstanceUrl}}</td></tr><tr><th>duration</th><td>{{duration}}</td></tr></table>', 1, 'Default task retry template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task retry (MARKDOWN)', 9, 'MARKDOWN', '[{{severity}}] Task retry: {{workflowInstanceName}}', 'Field | Value
| --- | --- |
| alertType | {{alertType}} |
| alertTime | {{alertTime}} |
| severity | {{severity}} |
| ruleName | {{ruleName}} |
| projectCode | {{projectCode}} |
| projectName | {{projectName}} |
| owner | {{owner}} |
| workflowDefinitionCode | {{workflowDefinitionCode}} |
| workflowDefinitionName | {{workflowDefinitionName}} |
| workflowDefinitionVersion | {{workflowDefinitionVersion}} |
| workflowInstanceId | {{workflowInstanceId}} |
| workflowInstanceName | {{workflowInstanceName}} |
| commandType | {{commandType}} |
| workflowExecutionStatus | {{workflowExecutionStatus}} |
| modifyBy | {{modifyBy}} |
| recovery | {{recovery}} |
| runTimes | {{runTimes}} |
| workflowStartTime | {{workflowStartTime}} |
| workflowEndTime | {{workflowEndTime}} |
| workflowHost | {{workflowHost}} |
| taskInstanceId | {{taskInstanceId}} |
| taskCode | {{taskCode}} |
| taskName | {{taskName}} |
| taskType | {{taskType}} |
| taskState | {{taskState}} |
| retryTimes | {{retryTimes}} |
| taskStartTime | {{taskStartTime}} |
| taskEndTime | {{taskEndTime}} |
| taskHost | {{taskHost}} |
| taskPriority | {{taskPriority}} |
| logPath | {{logPath}} |
| errorLogSnippet | {{errorLogSnippet}} |
| event | {{event}} |
| warnLevel | {{warnLevel}} |
| workflowInstanceUrl | {{workflowInstanceUrl}} |
| taskInstanceUrl | {{taskInstanceUrl}} |
| duration | {{duration}} |', 1, 'Default task retry template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task retry (TEXT)', 9, 'TEXT', '[{{severity}}] Task retry: {{workflowInstanceName}}', 'alertType: {{alertType}}
alertTime: {{alertTime}}
severity: {{severity}}
ruleName: {{ruleName}}
projectCode: {{projectCode}}
projectName: {{projectName}}
owner: {{owner}}
workflowDefinitionCode: {{workflowDefinitionCode}}
workflowDefinitionName: {{workflowDefinitionName}}
workflowDefinitionVersion: {{workflowDefinitionVersion}}
workflowInstanceId: {{workflowInstanceId}}
workflowInstanceName: {{workflowInstanceName}}
commandType: {{commandType}}
workflowExecutionStatus: {{workflowExecutionStatus}}
modifyBy: {{modifyBy}}
recovery: {{recovery}}
runTimes: {{runTimes}}
workflowStartTime: {{workflowStartTime}}
workflowEndTime: {{workflowEndTime}}
workflowHost: {{workflowHost}}
taskInstanceId: {{taskInstanceId}}
taskCode: {{taskCode}}
taskName: {{taskName}}
taskType: {{taskType}}
taskState: {{taskState}}
retryTimes: {{retryTimes}}
taskStartTime: {{taskStartTime}}
taskEndTime: {{taskEndTime}}
taskHost: {{taskHost}}
taskPriority: {{taskPriority}}
logPath: {{logPath}}
errorLogSnippet: {{errorLogSnippet}}
event: {{event}}
warnLevel: {{warnLevel}}
workflowInstanceUrl: {{workflowInstanceUrl}}
taskInstanceUrl: {{taskInstanceUrl}}
duration: {{duration}}', 1, 'Default task retry template');
INSERT INTO t_ds_alert_template (template_name, alert_type, format_type, title_template, content_template, is_built_in, description) VALUES ('Built-in Task retry (JSON)', 9, 'JSON', '[{{severity}}] Task retry: {{workflowInstanceName}}', '{"alertType": "{{alertType}}", "alertTime": "{{alertTime}}", "severity": "{{severity}}", "ruleName": "{{ruleName}}", "projectCode": "{{projectCode}}", "projectName": "{{projectName}}", "owner": "{{owner}}", "workflowDefinitionCode": "{{workflowDefinitionCode}}", "workflowDefinitionName": "{{workflowDefinitionName}}", "workflowDefinitionVersion": "{{workflowDefinitionVersion}}", "workflowInstanceId": "{{workflowInstanceId}}", "workflowInstanceName": "{{workflowInstanceName}}", "commandType": "{{commandType}}", "workflowExecutionStatus": "{{workflowExecutionStatus}}", "modifyBy": "{{modifyBy}}", "recovery": "{{recovery}}", "runTimes": "{{runTimes}}", "workflowStartTime": "{{workflowStartTime}}", "workflowEndTime": "{{workflowEndTime}}", "workflowHost": "{{workflowHost}}", "taskInstanceId": "{{taskInstanceId}}", "taskCode": "{{taskCode}}", "taskName": "{{taskName}}", "taskType": "{{taskType}}", "taskState": "{{taskState}}", "retryTimes": "{{retryTimes}}", "taskStartTime": "{{taskStartTime}}", "taskEndTime": "{{taskEndTime}}", "taskHost": "{{taskHost}}", "taskPriority": "{{taskPriority}}", "logPath": "{{logPath}}", "errorLogSnippet": "{{errorLogSnippet}}", "event": "{{event}}", "warnLevel": "{{warnLevel}}", "workflowInstanceUrl": "{{workflowInstanceUrl}}", "taskInstanceUrl": "{{taskInstanceUrl}}", "duration": "{{duration}}"}', 1, 'Default task retry template');
