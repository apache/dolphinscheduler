# Incompatible

This document records the incompatible updates between each version. You need to check this document before you upgrade to related version.

## 3.0.0

* Copy and import workflow without 'copy' suffix [#10607](https://github.com/apache/dolphinscheduler/pull/10607)
* Use semicolon as default sql segment separator [#10869](https://github.com/apache/dolphinscheduler/pull/10869)

## 3.2.0

* Rename attribute `data-quality.jar.name` to `data-quality.jar.dir` in `common.properties` and represent for directory ([#15563](https://github.com/apache/dolphinscheduler/pull/15563))
* Remove default key for attribute `data-quality.jar.name` in `common.properties` ([#15551](https://github.com/apache/dolphinscheduler/pull/15551))
* Remove `deleteSource` in `download()` of `StorageOperate` ([#14084](https://github.com/apache/dolphinscheduler/pull/14084))
* Change the default unix shell executor from sh to bash ([#12180](https://github.com/apache/dolphinscheduler/pull/12180)).
* Remove the spark version of spark task ([#11860](https://github.com/apache/dolphinscheduler/pull/11860)).
* Change regex matching sql params in SQL task plugin ([#13378](https://github.com/apache/dolphinscheduler/pull/13378))
* Change env `PYTHON_HOME` to `PYTHON_LAUNCHER` and `DATAX_HOME` to `DATAX_LAUNCHER` ([#14523](https://github.com/apache/dolphinscheduler/pull/14523))
* Upgrade mysql driver version from 8.0.16 to 8.0.33 ([#14684](https://github.com/apache/dolphinscheduler/pull/14684))
* Add required field `database` in /datasources/tables && /datasources/tableColumns Api [#14406](https://github.com/apache/dolphinscheduler/pull/14406)
* Remove parameter `description` from public interfaces of new resource center  ([#14394](https://github.com/apache/dolphinscheduler/pull/14394))

## 3.3.0

* Remove the `udf-manage` function from the `resource center` ([#16209](https://github.com/apache/dolphinscheduler/pull/16209))
* Remove the `Pigeon` from the `Task Plugin` ([#16218](https://github.com/apache/dolphinscheduler/pull/16218))
* Uniformly name `process` in code as `workflow` ([#16515](https://github.com/apache/dolphinscheduler/pull/16515))
* Deprecated upgrade code of 1.x and 2.x ([#16543](https://github.com/apache/dolphinscheduler/pull/16543))
* Remove the `Data Quality` module ([#16794](https://github.com/apache/dolphinscheduler/pull/16794))
* Remove the `registry-disconnect-strategy` in `application.yaml` ([#16821](https://github.com/apache/dolphinscheduler/pull/16821))
* Remove `exec-threads` in worker's `application.yaml`, please use `physical-task-config`;Remove `master-async-task-executor-thread-pool-size` in master's `application.yaml`, please use `logic-task-config` ([#16790](https://github.com/apache/dolphinscheduler/pull/16790))
* Drop unused column `other_params_json` in `t_ds_worker_group` ([#16860](https://github.com/apache/dolphinscheduler/pull/16860))
* Remove the `Dynamic` from the `Task Plugin` ([#16482](https://github.com/apache/dolphinscheduler/pull/16842))

## 3.4.0

* Renamed the publicKey field to privateKey in the SSH connection parameters under the datasource configuration. ([#17666](https://github.com/apache/dolphinscheduler/pull/17666))
* Add table t_ds_serial_command. ([#17531](https://github.com/apache/dolphinscheduler/pull/17531))
* Remove the default value of `python-gateway.auth-token` at `api-server/application.yaml`. ([#17801](https://github.com/apache/dolphinscheduler/pull/17801))
* Refactor the task plugins which use ShellCommandExecutor ([#17790](https://github.com/apache/dolphinscheduler/pull/17790))
* Remove the `Pytorch` from the `Task Plugin` ([#17808](https://github.com/apache/dolphinscheduler/pull/17808)), if you are still using this task type, please delete the data with `task_type = 'PYTORCH'` in `t_ds_task_definition` and `t_ds_task_definition_log` before upgrading.

## 3.4.1

* Remove import and export of workflow definition. ([#17940](https://github.com/apache/dolphinscheduler/issues/17940))

## 3.4.3

* HTTP tasks now preserve the real response body for non-200 statuses, including 4xx/5xx, instead of a synthetic error string. `BODY_CONTAINS` and `BODY_NOT_CONTAINS` evaluate this real body without checking the status code, so existing body checks may produce different task results. Use status-code validation when error statuses must fail the task. Missing bodies are returned as empty strings; both body checks reject empty bodies. ([#18688](https://github.com/apache/dolphinscheduler/pull/18688))

* Add the `missed_fire_policy` column to `t_ds_schedules`. Existing schedules default to `FIRE_ALL_MISSED` to preserve the previous Quartz `IgnoreMisfires` behavior. ([#18464](https://github.com/apache/dolphinscheduler/pull/18464))

* Remove the obsolete Dynamic Task query API. ([#18556](https://github.com/apache/dolphinscheduler/issues/18556))

* Remove the obsolete task update-with-upstream API `PUT /projects/{projectCode}/task-definition/{code}/with-upstream`. ([#18568](https://github.com/apache/dolphinscheduler/issues/18568))

* Remove the obsolete cluster query API `GET /cluster/query-by-code`.

* The workflow instance list APIs (`GET /projects/{projectCode}/workflow-instances`, `GET /projects/{projectCode}/workflow-instances/top-n`, `GET /projects/{projectCode}/workflow-instances/trigger`) no longer return the following properties in the response body:

  * **Removed heavy fields**: `commandParam`, `globalParams`, `historyCmd`, `varPool`, `stateHistory`
  * **Removed transient fields**: `stateDescList`, `workflowDefinition`, `dagData`, `queue`, `locations`, `dependenceScheduleTimes`
  * **Removed derived properties**: `cmdTypeIfComplement`, `complementData` (related to complement-data executions; use the detail API to obtain them)
  * To obtain any of these fields, use the detail API `GET /projects/{projectCode}/workflow-instances/{id}` instead, which continues to return the full `WorkflowInstance` object. ([#18444](https://github.com/apache/dolphinscheduler/pull/18444))

## 3.5.0

* The top-level `code` in REST API `Result` responses is now a JSON string. The success code changes from `0` to `"0"`, and error codes such as `10009` become strings such as `"10009"`. Upgrade the UI with the API server and update clients to compare codes as strings. Java clients using `Result`, `Status` or `ServiceException` must adapt to the new signatures and recompile. HTTP status codes and identifiers such as `data.code` keep their existing types. ([#15183](https://github.com/apache/dolphinscheduler/issues/15183))
* List searches such as project and workflow definition searches now match `%`, `_` and `\` literally in `searchVal`. For example, `a_b` no longer matches `axb`. Pass the search text without SQL escaping. ([#18916](https://github.com/apache/dolphinscheduler/issues/18916))
* Removed `ParameterUtils.handleEscapes(String)` from `dolphinscheduler-task-api`. Plugins that used it must remove those calls and rebuild. ([#18916](https://github.com/apache/dolphinscheduler/issues/18916))
* **Datasource management is now restricted to system administrators**: ordinary users lose access to datasource creation, global listing, details and sensitive configuration, modification, connection testing and deletion. Historical creator status and personal grants do not preserve these management capabilities. Ordinary users can still use project resource selectors with `projectCode` and project `VIEW` to query granted datasources, and configure or execute tasks within their project operation permissions.
* For ordinary users, paginated `GET /datasources` now returns permission error `30001` instead of an empty page. Only administrators can call `GET /datasources/kerberos-startup-state`. With `projectCode`, `GET /datasources/list` returns only `id`, `name`, `type` and `note`, omitting `connectionParams`. ([#18948](https://github.com/apache/dolphinscheduler/issues/18948))
* Any signed-in user can create a project and receives `ADMIN` on that project. System administrators and project administrators can edit or delete the project and appoint or remove project administrators, including themselves. Upgrading from 3.4.x does not automatically grant `ADMIN` to existing project creators. Assign it explicitly where needed. The Python Gateway’s `createOrGrantProject` follows the same creation rules and still requires `DEVELOP` for existing projects.
* Project grants have moved from Security Center to **Project Management → Member Permissions**. Legacy `/users` project grant and revoke endpoints still work for regular members. If the target holds project `ADMIN`, they return error `30004` and roll back the entire batch. Use `PUT /projects/{projectCode}/members/{userId}/permissions` to replace explicit permissions, including `ADMIN`.
* If you ran an earlier 3.5.0 development build, revoke `MANAGE_MEMBERS` grants before upgrading and update API clients to use `ADMIN`. Review existing grants, including those automatically assigned to creators. Regrant `ADMIN` selectively because it also includes `VIEW`, `DEVELOP` and `EXECUTE`. Separately granted permissions remain in effect.
* Project operation permissions are `VIEW`, `DEVELOP`, `EXECUTE` and `ADMIN`. Development includes definition publishing. Execution includes schedule management. Workflow version switching requires the workflow and schedule to be offline. Global resource-name verification is administrator-only.
* Cascading instance deletion requires `DEVELOP` on every affected instance project, including child instances, before any deletion.
* Workflow copying no longer copies schedules, within the same project or across projects. Configure schedules separately with destination-project `EXECUTE` and the required resource grants.
* Authorization now assigns project operation permissions to users and resource-use grants to projects. The upgrade creates `t_ds_project_user_permission` and `t_ds_project_resource_authorization`. Legacy authorization tables and data are retained, but historical permissions are not migrated automatically. Administrators must assign project member permissions and project resource grants before users can query, configure, publish or manually execute project tasks.
* The upgrade creates an empty `t_ds_resource_admin` table. System administrators can appoint administrators for existing data sources, alert groups and task groups. Historical creator records and project use grants do not confer administrator rights.
* Resource queries within a project must include `projectCode` and are filtered by the project's `VIEW` permission and resource grants. Global resource catalogs without a project parameter are restricted to administrators. Personal datasource and Kubernetes namespace authorization APIs are removed; grant these resources to projects instead.
* [#18784](https://github.com/apache/dolphinscheduler/issues/18784) removes Queue Management from the Security Center and the `/queues` API. Tenant and user APIs no longer use or return queue fields.
  * Python Gateway keeps deprecated overloads of `createTenant` and `createUser` that ignore the queue argument so older Python SDKs can still submit workflows. Omit this argument in new code. Clients must remove the queue argument from `updateTenant` and `updateUser` and stop calling `getQueueId()` and `getQueueName()`.
  * Back up the metadata database and stop old servers before upgrading. The upgrade drops `t_ds_tenant.queue_id` and `t_ds_user.queue`. It preserves users, tenants, their relationships and all rows of `t_ds_queue`. Fresh installations create an empty `t_ds_queue` so their schema matches upgraded databases. DolphinScheduler no longer reads or writes this table.
  * Task-level `yarnQueue` and queue options in `others` are unchanged.
* Project resource grants are checked when saving, publishing, manually starting or rerunning workflows. Revoking a resource grant does not recheck existing running or queued instances, scheduled triggers or automatic retries, and does not take existing schedules offline.
* Workflow startup parameters (`commandParam` and merged `globalParams`) are now persisted when creating the workflow instance, and start commands no longer carry these parameters. Before upgrading to 3.5.0, stop new triggers and let the old Master drain pending start commands from both the regular queue (`t_ds_command`) and the serial queue (`t_ds_serial_command`, including `SERIAL_WAIT` instances). Upgrade all Masters together; mixed-version Master execution is not supported for this change. Parameters already lost by pausing a never-started instance cannot be reconstructed automatically. ([#18801](https://github.com/apache/dolphinscheduler/issues/18801))
* Python Gateway no longer provides a default `api.python-gateway.auth-token`. Set a non-blank token when enabling the gateway. API, Master, Worker, Alert and Standalone no longer provide default Actuator credentials; set both `management.security.username` and `management.security.password` to non-blank values before enabling `management.security.enabled`. Missing or blank required credentials cause startup to fail. Disabled features do not require credentials. ([#18812](https://github.com/apache/dolphinscheduler/issues/18812))
* Remove the workflow move API `POST /projects/{projectCode}/workflow-definition/batch-move`. Existing workflow/task project ownership can no longer be changed by updates, instance synchronization, or version switching. Inconsistent historical ownership is rejected; no automatic migration is performed. Use cross-project copying to create new definitions; copying does not preserve workflow identity or execution history. ([#18806](https://github.com/apache/dolphinscheduler/issues/18806))
  * Historical workflow versions referenced by existing instances, including finished instances, can no longer be deleted. Editing an instance requires its recorded workflow definition version to exist and belong to the same project, even with `syncDefine=false`. If that version was deleted before upgrading, editing is rejected with `WORKFLOW_DEFINITION_NOT_EXIST`; submitting a complete DAG does not reconstruct the missing version. To continue execution, start a new instance from a valid workflow definition in the same project.
* Internal RPC authentication is disabled by default. Upgrade all services before coordinating `rpc.authentication.enabled=true` with the same `rpc.authentication.secret` in each service's `common.properties`; authenticated and unauthenticated services cannot communicate. Credentials are cached for the process lifetime, so enablement and rotation require restarting services. See [RPC authentication](../security/authentication-type.md#inter-service-rpc-authentication).
* Master, Worker and Alert Server now generate heartbeat snapshots on RPC requests and share a thread-safe system-metrics cache with a one-second refresh interval. `BaseHeartBeatTask` and the Master/Worker/Alert heartbeat task subclasses have been removed; custom integrations that extend them must manage scheduling explicitly. Alert Server no longer schedules registry heartbeat writes. It registers stable process identity at startup and restores registration on reconnect. `alert.max-heartbeat-interval` is removed; API queries Alert heartbeat data directly over RPC when requested.
* Master, Worker and Alert heartbeat metrics are renamed to distinguish heartbeat-data requests from the retired periodic registry heartbeat count:

  |         Old metric          |             New metric              |
  |-----------------------------|-------------------------------------|
  | `ds.master.heartbeat.count` | `ds.master.heartbeat.request.count` |
  | `ds.worker.heartbeat.count` | `ds.worker.heartbeat.request.count` |
  | `ds.alert.heartbeat.count`  | `ds.alert.heartbeat.request.count`  |

  The new counters count calls entering `getServerMetadata()`, including local reads and requests whose snapshot generation fails. Their rate describes polling/query demand. Update dashboards that reference the retired names, and use service health checks for liveness alerts. Prometheus export names change accordingly, for example `ds_master_heartbeat_count_total` becomes `ds_master_heartbeat_request_count_total` (likewise for Worker and Alert).

* Master, Worker and Alert Server registry nodes now store only stable process identity. Each Master cluster uses one thread to fetch its role's heartbeat data synchronously over RPC, waiting the configured interval after each round. Registration identities and heartbeat metadata are stored separately. Failed, empty or foreign-instance responses keep the last successful metadata and its `heartbeatReceivedTime` unchanged, without publishing an update event. Cached Worker status remains eligible for scheduling until a later valid heartbeat changes it or registry membership is removed; a Worker without a successful heartbeat remains ineligible. RPC failures do not remove membership or trigger failover. API queries Master/Worker/Alert heartbeat data directly on each request, without a heartbeat cache. Upgrade Master, Worker, Alert and API together: mixed-version rolling upgrades are not supported. Configure the Master heartbeat-fetch interval with `master.heartbeat-fetch-interval` (default `3s`); `max-heartbeat-interval` now controls failover-mark checks rather than heartbeat publication. Monitoring responses may contain a null `heartBeatInfo` and `lastHeartbeatTime` when a node heartbeat query fails, and expose `metadataStale` for unavailable heartbeat data. ([#18768](https://github.com/apache/dolphinscheduler/issues/18768))

* API heartbeat RPC queries share eight threads and a queue of at most 64 tasks. Each query keeps at most eight node requests outstanding and has a five-second deadline after registry discovery, including queueing time. Rejected, expired and unfinished nodes retain their registration details with null heartbeat data and `metadataStale=true`; Worker Group queries fail explicitly if any Worker is unavailable. Unstarted tasks are removed when the query ends. Running RPCs retain their transport timeouts, and late results cannot modify the returned response.

* Alert registration and heartbeat identity use the RPC port configured by `alert.port`. If `alert.alert-server-address` is explicitly configured, its port must match `alert.port`; startup validation rejects a mismatch.

* Configured Worker Group queries fail explicitly with the affected Worker addresses when any registered Worker heartbeat cannot be obtained. This applies to both group options and paging; monitoring queries still return registered nodes with unavailable heartbeat data marked explicitly.

* `AlertSender#getAlertData` now explicitly rejects a null `alertType` by throwing `IllegalArgumentException` with an error log, instead of throwing a raw `NullPointerException`. During a rolling upgrade, **the Alert Server must be upgraded before Master/Worker**, otherwise an old Alert Server cannot recognize newly introduced `alert_type` enum values (e.g. `TASK_RESULT`) and alert delivery will fail. See the [upgrade guide](upgrade.md#rolling-upgrade-order) for details.([#18549](https://github.com/apache/dolphinscheduler/pull/18549))

* SQL task-result alert content is size-limited: by default at most 30 rows are kept, string field values longer than 100 characters are truncated with an ellipsis, and the serialized content is bounded to 60000 UTF-8 bytes (below the 65535-byte capacity of the MySQL TEXT column); rows beyond the budget are represented by an omission marker. These defaults are tunable via `sql.task.alert.max.rows`, `sql.task.alert.max.row.value.length` and `sql.task.alert.max.content.bytes` in `common.properties` (worker restart required). ([#18549](https://github.com/apache/dolphinscheduler/pull/18549))

* API now registers its identity and serves metadata RPC on `api.rpc-port` (default `12346`). Open this internal port between API instances and override it if the port is already in use. The API HTTP port is unchanged. Master/Worker/DB monitoring URLs redirect to the new cluster overview; the DB menu entry is removed.

* Switch now escapes double quotes in string parameter values automatically. If you added backslashes solely to escape double quotes for Switch, use the original text after upgrading (for example, enter `ACME "Books"` instead of `ACME \"Books\"` in the parameter value field). Keep backslashes that are part of the data and any escaping required by JSON. ([#18910](https://github.com/apache/dolphinscheduler/pull/18910))

* SQL tasks now insert the values of raw `!{param}` placeholders into the SQL as is. Previously, `$` and `\` in these values were treated as regular expression replacement characters. If you added backslashes solely to work around this, remove them before upgrading: change `\$` to `$` (for example, `'\$.price'` to `'$.price'`) and `\\` to `\` (for example, `'\\d+'` to `'\d+'`). Keep backslashes that should be part of the executed SQL. `${param}` placeholders are not affected. ([#19021](https://github.com/apache/dolphinscheduler/pull/19021))

* **Consolidation of alert configuration into Alert Rules and Mustache Alert Templates (DSIP-109)** ([#18873](https://github.com/apache/dolphinscheduler/issues/18873)):

  * Legacy inline alert routing inputs (`warningType`, `warningGroupId`, `groupId`, `title`) have been removed from the Workflow Start, Schedule, Project Preferences, Task Timeout, and SQL Query Task UI forms in favor of centralized **Alert Rules**. Task Timeout forms retain timeout threshold and fail-on-timeout controls; SQL Query tasks retain the `sendEmail` switch to opt in to `TASK_RESULT` events.
  * Legacy `warningType` / `warningGroupId` REST API parameters remain accepted as `@Deprecated` with warning logs to avoid breaking existing API/CLI callers immediately, while runtime lifecycle routing is governed by Alert Rules (unmigrated legacy SQL tasks with `groupId > 0` and no configured `TASK_RESULT` rule—enabled or disabled—keep a deprecation-logged fallback delivery during transition).
  * Schema changes add `t_ds_alert_template` (seeded with 36 built-in templates) and `t_ds_alert_rule`; extend `t_ds_alert` (`rule_id`, `template_id`, `severity`, `task_instance_id`, `event_context`, converting MySQL `t_ds_alert` to `utf8mb4` and upgrading large text columns to `mediumtext`) and `t_ds_alert_plugin_instance` (`default_template_id`); and add `AlertType.TASK_RETRY` (code `9`).
  * The 3.5.0 schema upgrade runs an automated data migration converting legacy schedules, project preferences (respecting explicit schedule choices, including `NONE`, to avoid duplicate or unwanted notifications), workflow timeouts (`timeout > 0`), task timeout warnings (`WARN`/`WARNFAILED`), and SQL query result notifications (`sendEmail = true` with `groupId > 0`) into `t_ds_alert_rule`, and automatically inserts the required `ALERT_GROUP` grants into `t_ds_project_resource_authorization`. That data-migration step itself executes in a single JDBC transaction (rolling back inserted rules and grants and leaving `t_ds_version` unchanged on failure, whereas DDL already executed earlier in the upgrade is not rolled back on MySQL). Back up the metadata database before upgrading and verify that no task with timeout warning enabled lacks a persisted workflow/schedule `warning_group_id`; if migration aborts on missing routing, restore from backup, fix or disable that task timeout warning, and rerun the upgrade.
  * Unused server-crash alert dead code has been removed: `AlertDao#sendServerStoppedAlert`, `ADMIN_ALERT_GROUP_ID`, `alert.alarm-suppression.crash`, `ServerAlertContent`, `AlertMapper#insertAlertWhenServerCrash`, and `AlertEvent.SERVER_DOWN`. `AlertType.FAULT_TOLERANCE_WARNING` (code `4`) is retained as `@Deprecated` for historical DB compatibility; `ListenerEventType.SERVER_DOWN` is unchanged.
  * Alert plugin SPI backward compatibility: `AlertChannel#supportsPreRenderedAlerts()` defaults to `false`, so unmodified third-party plugins continue receiving legacy payloads (`preRendered = false`). Custom plugins can opt in to Mustache pre-rendered delivery by returning `true` and reading the new `AlertData` fields.

### Project authorization model

See [Security (Authorization System)](../security/security.md#granted-permissions) for operation permissions, resource grants, cross-project checks and when revocation takes effect.

The following diagrams compare the legacy authorization model with project-scoped authorization introduced in 3.5.0.

![Legacy authorization model](../../../../img/architecture-design/project-scoped-authorization-before.png)

![Project-scoped authorization model](../../../../img/architecture-design/project-scoped-authorization.png)

