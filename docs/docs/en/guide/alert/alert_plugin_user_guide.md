# Alert Component User Guide

## Alert Plugins and Alert Groups

DolphinScheduler organizes alerting into four composable layers:

1. **Alert Plugin Instances (Contact Points)**: Configure concrete delivery channels (Email, DingTalk, FeiShu, WeChat, Slack, HTTP Webhook, Prometheus AlertManager, Script, etc.) and optionally bind a **Default Template**.
2. **Alert Groups**: Bundle one or more plugin instances into a delivery target. Administrators (or resource administrators) grant Alert Groups to projects under **Project Management → Resource Authorization**.
3. **Alert Templates (Mustache)**: Define reusable titles and message bodies using `{{variable}}` placeholders across `HTML`, `MARKDOWN`, `TEXT`, and `JSON` formats. Templates are publicly readable by all signed-in users.
4. **Alert Rules**: Centralize trigger conditions and notification routing (binding an Alert Group and templates), replacing legacy inline alert settings previously scattered across workflow start, schedule, project preference, task timeout, and SQL task forms.

The alarm module supports the following scenarios:

<img src="../../../../img/alert/alert_scenarios_en.png">

### Creating Alert Instances and Alert Groups

1. Go to `Security -> Alarm Instance Management`, create an alert instance, select the plugin type, and fill in the channel parameters.
   - Optionally select a **Default Template**, which applies whenever a matching rule does not specify a rule template or channel override.
   - Use **Test Send** to verify connectivity; saved instances also support sending a test message rendered with a chosen template.
2. Go to `Security -> Alarm Group Management`, create an alert group, and bind one or more alert instances. The dialog displays each selected instance's bound default template.
3. To use an alert group in project- or workflow-scoped rules, grant it to the target project under **Project Management → Resource Authorization**.

![alert-instance01](../../../../img/new_ui/dev/alert/alert_instance01.png)

![alert-instance02](../../../../img/new_ui/dev/alert/alert_instance02.png)

![alert-instance03](../../../../img/new_ui/dev/alert/alert_instance03.png)

![alert-instance04](../../../../img/new_ui/dev/alert/alert_instance04.png)

## Alert Template Management (Mustache)

Starting in 3.5.0, all authenticated users can browse and reuse shared templates under `Security -> Alert Template Management`. DolphinScheduler ships with 36 read-only built-in templates (9 active alert event types × 4 output formats). You can use them directly or click **Clone** to customize your own.

### Template Syntax and Format-Aware Escaping

Templates use logic-less Mustache syntax backed by a sanitized scalar-only context map (no expression evaluation or Java reflection, preventing SSTI):

- Variable substitution: `{{workflowInstanceName}}`
- Conditional / inverted sections: `{{#taskName}}Task: {{taskName}}{{/taskName}}`, `{{^taskName}}Workflow-level event{{/taskName}}`
- Unescaped raw output: `{{{rawField}}}` (only when intentional raw HTML or Markdown markup is desired)

Escaping adapts automatically to the template format:

|   Format   |                                                                     Escaping behavior                                                                     |                  Typical channels                  |
|------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------|
| `HTML`     | HTML-escaped by default to prevent XSS and broken tables; `{{{...}}}` outputs raw HTML                                                                    | Email, WebexTeams, Telegram                        |
| `MARKDOWN` | Escapes Markdown syntax characters (`\|`, backticks, brackets, backslashes) and line breaks to preserve table structure; `{{{...}}}` outputs raw Markdown | DingTalk, FeiShu, WeChat, Slack                    |
| `JSON`     | Escapes quotes, backslashes, line breaks, and control characters, then validates the rendered JSON document                                               | HTTP Webhook, Prometheus AlertManager, AliyunVoice |
| `TEXT`     | Plain text without HTML escaping                                                                                                                          | Script, PagerDuty, plain-text channels             |

> If rendering fails at delivery time, the Alert Server automatically falls back to the built-in default template for that event and format and logs the error so alerts are not silently dropped.

### Template Workbench and Live Preview

Click **Create Template** or **Edit / View** to open the three-pane workbench:

- **Variable Sidebar**: Lists available variables grouped by **System & URLs**, **Workflow**, and **Task** with search, descriptions, and sample values. Click to insert at the cursor in edit mode, or click the copy icon (or the item in view mode) to copy `{{variable}}`.
- **Editor Pane**: Monaco Editor with syntax highlighting and `{{` variable autocomplete.
- **Live Preview Pane**: Debounced preview using either **Mock data** or a **Historical workflow instance** (requires `VIEW` permission on that project). HTML previews render inside a script-disabled sandboxed `iframe`. Administrators can also click **Test Send** to deliver the rendered preview through any saved alert plugin instance.

### Available Variables

- **System & URLs**: `uiBaseUrl`, `workflowInstanceUrl`, `taskInstanceUrl`, `alertTime`, `severity`, `ruleName`, `alertType`, `event`, `warnLevel`, `duration`
- **Workflow**: `projectCode`, `projectName`, `owner`, `workflowDefinitionCode`, `workflowDefinitionName`, `workflowDefinitionVersion`, `workflowInstanceId`, `workflowInstanceName`, `workflowExecutionStatus`, `commandType`, `modifyBy`, `recovery`, `runTimes`, `workflowStartTime`, `workflowEndTime`, `workflowHost`
- **Task (available on task events)**:
  - Task definition: `taskDefinitionCode`, `taskDefinitionName`, `taskDefinitionVersion`, `taskDefinitionDescription`, `taskModifyBy`
  - Task instance: `taskInstanceId`, `taskCode`, `taskName`, `taskInstanceName`, `taskType`, `taskState`, `taskExecutionStatus`, `retryTimes`, `taskMaxRetryTimes`, `taskRetryInterval`, `taskFirstSubmitTime`, `taskSubmitTime`, `taskStartTime`, `taskEndTime`, `taskDuration`, `taskHost`, `taskPriority`, `taskWorkerGroup`, `taskEnvironmentCode`, `taskExecutorName`, `taskAppLink`, `taskExecutePath`, `taskPid`, `taskDryRun`, `logPath`, `taskResult`, `taskResultTitle`, `errorLogSnippet`

> **Enabling direct instance links**: Set `alert.ui-base-url` (for example `https://ds.example.com/dolphinscheduler/ui`) in Master and API Server `application.yaml` so `{{workflowInstanceUrl}}` and `{{taskInstanceUrl}}` are populated automatically.

## Alert Rule Management

Alert Rules serve as the single source of truth for workflow and task notifications, accessible from `Security -> Alert Rule Management` (all rules) and inside each project under **Project Alert Rules**. **Alert rules are completely optional**—neither projects nor global scope require rules unless you want notifications.

### Rule Configuration

- **Scope**:
  - `GLOBAL`: Managed by system administrators; applies to all projects.
  - `PROJECT`: Applies to all workflows and tasks in the selected project.
  - `WORKFLOW`: Applies only to selected workflow definitions within the project.
- **Trigger Events (9 active types)**: Workflow failure, Workflow success, Workflow blocked (serial wait), Workflow timeout, Task failure, Task success, Task timeout, Task result (when a SQL query task opts in to result notifications), and Task retry.
- **Advanced Conditions (Optional)**: Filter matches by minimum retry count, minimum duration (seconds), task types, task codes, and workflow states.
- **Routing & Per-Channel Template Overrides**:
  - Bind an Alert Group (`PROJECT` and `WORKFLOW` rules only allow Alert Groups granted to that project) and an optional primary template.
  - When a single Alert Group combines channels with different formats (for example Email HTML, DingTalk Markdown, and HTTP JSON), expand **Per-channel template overrides (optional)** to assign channel-specific templates by plugin instance or registered plugin type.

### Template Resolution Precedence

The Alert Server renders each channel instance independently using the following precedence (highest to lowest):

1. **Per-channel template override** (instance ID match > registered plugin name match)
2. **Rule primary template**
3. **Alert plugin instance default template**
4. **Built-in default template** (matched by event type and channel format)

> **HTTP Channel (POST / PUT) Note**: During automatic built-in default rendering (no explicit template configured), a configured `Body` envelope and `Content-Type` are preserved. When an explicit template is chosen (via rule template, channel override, plugin instance default template, or template test-send), the rendered content is sent directly as the raw body with `Content-Type` derived from `formatType`, so any required envelope fields must be included inside the template itself (see [HTTP Alert](http.md)).

### Dry Run and Cache Refresh

- Click **Dry Run** in the toolbar and pick a simulated event (with cascading Project / Workflow / Task selectors) to inspect which enabled rules match without persisting or sending notifications.
- In distributed deployments, the Master/API rule evaluator cache refreshes on `alert.rule-cache-ttl-seconds` (60 seconds by default), while the Alert Server's compiled template and channel-override caches refresh on a fixed 60-second interval.

### Consolidated Workflow and Task Forms

Legacy inline `warningType` / `warningGroupId` / alert group selectors have been removed from Workflow Start, Schedule, Project Preferences, Task Timeout, and SQL Query Task forms, and replaced with a read-only summary of currently matching Alert Rules. Task Timeout forms retain timeout threshold and fail-on-timeout controls; SQL Query Task forms retain the result notification switch (`sendEmail`), which emits `TASK_RESULT` events routed by Alert Rules.
