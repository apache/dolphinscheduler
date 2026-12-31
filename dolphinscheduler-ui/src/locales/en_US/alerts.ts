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

export default {
  select_task: 'Search and select a task',
  select_workflow_first: 'Select a workflow first',
  select_workflow: 'Search and select a workflow',
  select_project_first: 'Select a project first',
  status: 'Status',
  basic_information: 'Basic Information',
  scope_triggers: 'Scope & Triggers',
  notification_routing: 'Notification Routing & Templates',
  advanced_conditions: 'Advanced Conditions (Optional)',
  channel_overrides_hint:
    'Override the template for specific channels in the selected Alert Group.',
  workflow_instance_id: 'Or enter a workflow instance ID',
  templates: 'Alert Template Management',
  rules: 'Alert Rule Management',
  project_rules: 'Project Alert Rules',
  active_count: '{count} active rules',
  no_effective: 'No alert rules matched (optional — configure only if needed)',
  name: 'Name',
  name_required: 'A template name is required.',
  event: 'Applicable event',
  events_label: 'Trigger events',
  format: 'Format',
  source: 'Source',
  built_in: 'Built-in',
  custom: 'Custom',
  actions: 'Actions',
  edit: 'Edit',
  view: 'View',
  clone: 'Clone',
  copy: 'copy',
  delete: 'Delete',
  confirm_delete: 'Delete this item?',
  preview: 'Live Preview',
  test_send: 'Test Send',
  new_template: 'Create Template',
  workbench: 'Template Workbench',
  view_template: 'View Template',
  description: 'Description',
  title_template: 'Title template',
  content_template: 'Content template',
  find_variable: 'Search variables...',
  variables: 'Variables',
  copy_variable: 'Copy variable',
  copied: 'Copied {value}',
  copy_failed: 'Copy failed. Please copy manually.',
  copy_content: 'Copy content',
  variable_hint_readonly: 'Click any variable to copy its Mustache token',
  variable_hint_edit: 'Click to insert at cursor, or click icon to copy',
  no_variables: 'No matching variables',
  rendered_title: 'Rendered Title',
  preview_empty: 'No preview available',
  read_only_hint: 'Built-in templates are read-only; clone to customize',
  editor_autocomplete_hint: 'Type {{ for variable autocomplete',
  chars_count: '{count} chars',
  sample_value: 'Sample',
  system: 'System & URLs',
  workflow: 'Workflow',
  task: 'Task',
  truncated: 'The rendered output was truncated.',
  fallback:
    'A built-in fallback template was used. Review the rendering error.',
  mock: 'Mock data',
  historical: 'Historical workflow instance',
  workflow_instance: 'Select a workflow instance (latest 100)',
  task_instance_optional: 'Task instance ID (optional)',
  refresh: 'Refresh',
  admin_send: 'Test sending requires alert instance management permission.',
  instance: 'Saved alert instance',
  sent: 'Test notification sent.',
  send: 'Send',
  close: 'Close',
  save: 'Save',
  scope: 'Scope',
  severity: 'Severity',
  group: 'Alert Group',
  template: 'Alert Template',
  enabled: 'Enabled',
  disabled: 'Disabled',
  dry_run: 'Dry Run',
  new_rule: 'Create Rule',
  view_rule: 'View Rule',
  configure_rule: 'Configure Rule',
  project: 'Project',
  workflows: 'Workflow definitions',
  min_retry: 'Minimum retry count',
  min_duration: 'Minimum duration (seconds)',
  task_types: 'Task types',
  task_codes: 'Task codes',
  workflow_states: 'Workflow states',
  comma_codes: 'Comma-separated positive task codes',
  task_codes_invalid: 'Task codes must be positive safe integers.',
  rule_required:
    'Name, scope identifiers, events and a granted alert group are required.',
  no_granted_groups:
    'No alert groups are granted to this project. Ask an administrator to grant a group in Project Resource Authorization.',
  channel_overrides: 'Per-channel template overrides (optional)',
  inherit_template: 'Inherit rule / instance / built-in default',
  channel_name: 'Search and select an alert plugin (e.g. Email)',
  add_override: 'Add channel name override',
  instance_id: 'Instance #{id}',
  instance_ids_hint:
    'Overrides use stable instance IDs. Instance names are visible to administrators.',
  dry_run_hint:
    'Evaluates saved enabled rules against the simulated event. No alert is persisted or sent.',
  evaluate: 'Evaluate rules',
  projectCode: 'Project',
  workflowCode: 'Workflow definition',
  taskCode: 'Task',
  retryTimes: 'Retry count',
  duration: 'Duration in seconds',
  search: 'Search',
  propagation:
    'Independent servers refresh configuration periodically (default 60 seconds).',
  default_template: 'Default Template',
  test_template: 'Test Send Template',
  built_in_default: 'Built-in default',
  legacy_send: 'Legacy test message',
  stored_instance_hint:
    'Template tests use the saved instance settings. Save changes before testing them.',
  group_grant_hint:
    'Granted alert groups can be bound to project and workflow alert rules.',
  timeout_enabled: 'Enable timeout',
  fail_on_timeout: 'Terminate task on timeout',
  ALARM_TEMPLATE: 'Alert Template',
  ALARM_RULE: 'Alert Rule',
  events: {
    FAULT_TOLERANCE_WARNING: 'Fault tolerance warning (historical)',
    WORKFLOW_INSTANCE_FAILURE: 'Workflow failure',
    WORKFLOW_INSTANCE_SUCCESS: 'Workflow success',
    WORKFLOW_INSTANCE_BLOCKED: 'Workflow blocked / serial wait',
    WORKFLOW_INSTANCE_TIMEOUT: 'Workflow timeout',
    TASK_FAILURE: 'Task failure',
    TASK_SUCCESS: 'Task success',
    TASK_TIMEOUT: 'Task timeout',
    TASK_RESULT: 'Task result',
    TASK_RETRY: 'Task retry'
  },
  scopes: {
    GLOBAL: 'Global',
    PROJECT: 'Project',
    WORKFLOW: 'Workflow'
  }
}
