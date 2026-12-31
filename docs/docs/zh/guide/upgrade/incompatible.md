# 不向前兼容的更新

本文档记录了各版本之间不兼容的更新内容。在升级到相关版本前，请检查本文档。

## 3.0.0

* 复制和导入工作流不再添加 'copy' 后缀 [#10607](https://github.com/apache/dolphinscheduler/pull/10607)
* 使用分号作为默认的 SQL 语句分隔符 [#10869](https://github.com/apache/dolphinscheduler/pull/10869)

## 3.2.0

* 将 `common.properties` 中 `data-quality.jar.name` 属性重命名为 `data-quality.jar.dir` 并表示目录 ([#15563](https://github.com/apache/dolphinscheduler/pull/15563))
* 移除 `common.properties` 中 `data-quality.jar.name` 属性的默认键值 ([#15551](https://github.com/apache/dolphinscheduler/pull/15551))
* 移除 `StorageOperate` 的 `download()` 中的 `deleteSource` 参数 ([#14084](https://github.com/apache/dolphinscheduler/pull/14084))
* 将默认的 Unix Shell 执行器从 sh 改为 bash ([#12180](https://github.com/apache/dolphinscheduler/pull/12180))
* 从 Spark 任务中移除 Spark 版本参数 ([#11860](https://github.com/apache/dolphinscheduler/pull/11860))
* 更新了SQL任务中用于匹配变量的正则表达式 ([#13378](https://github.com/apache/dolphinscheduler/pull/13378))
* 更改了环境变量名称，将 `PYTHON_HOME` 改为 `PYTHON_LAUNCHER`， 将 `DATAX_HOME` 改为 `DATAX_LAUNCHER` ([#14523](https://github.com/apache/dolphinscheduler/pull/14523))
* 将mysql驱动版本从8.0.16升级至8.0.33 ([#14684](https://github.com/apache/dolphinscheduler/pull/14684))
* 在 /datasources/tables && /datasources/tableColumns 接口中添加了必选字段`database` [#14406](https://github.com/apache/dolphinscheduler/pull/14406)
* 资源中心相关接口删除请求参数 `description` ([#14394](https://github.com/apache/dolphinscheduler/pull/14394))

## 3.3.0

* 从 `资源中心` 中移除 `udf-manage` 功能 ([#16209](https://github.com/apache/dolphinscheduler/pull/16209))
* 从 `任务插件` 中移除 `Pigeon` 类型 ([#16218](https://github.com/apache/dolphinscheduler/pull/16218))
* 统一代码中的 `process` 为 `workflow` ([#16515](https://github.com/apache/dolphinscheduler/pull/16515))
* 废弃从 1.x 至 2.x 的升级代码  ([#16543](https://github.com/apache/dolphinscheduler/pull/16543))
* 移除 `数据质量` 模块  ([#16794](https://github.com/apache/dolphinscheduler/pull/16794))
* 在`application.yaml`中移除`registry-disconnect-strategy`配置 ([#16821](https://github.com/apache/dolphinscheduler/pull/16821))
* 在 `worker` 的 `application.yaml` 中移除 `exec-threads`，使用`physical-task-config`替代;在master的`application.yaml`中移除`master-async-task-executor-thread-pool-size`使用`logic-task-config`替代 ([#16790](https://github.com/apache/dolphinscheduler/pull/16790))
* 在 `t_ds_worker_group` 表中移除 无用的 `other_params_json` 字段 ([#16860](https://github.com/apache/dolphinscheduler/pull/16860))
* 从 `任务插件` 中移除 `Dynamic` 类型 ([#16482](https://github.com/apache/dolphinscheduler/pull/16842))

## 3.4.0

* 将数据源配置下SSH连接参数中的publicKey字段重命名为privateKey。 ([#17666](https://github.com/apache/dolphinscheduler/pull/17666))
* 添加数据表 t_ds_serial_command。 ([#17531](https://github.com/apache/dolphinscheduler/pull/17531))
* 移除 `api-server/application.yaml` 中 `python-gateway.auth-token` 的默认值。 ([#17801](https://github.com/apache/dolphinscheduler/pull/17801))
* 重构使用 ShellCommandExecutor 的任务插件 ([#17790](https://github.com/apache/dolphinscheduler/pull/17790))
* 从 `任务插件` 中移除 `Pytorch` 类型 ([#17808](https://github.com/apache/dolphinscheduler/pull/17808))，如果您仍在使用该任务类型，请在升级前删除 `t_ds_task_definition` 和 `t_ds_task_definition_log` 中 `task_type = 'PYTORCH'` 的数据。

## 3.4.1

* 移除导入导出工作流([#17940](https://github.com/apache/dolphinscheduler/issues/17940))

## 3.4.3

* 为 `t_ds_schedules` 表新增 `missed_fire_policy` 字段。现有定时默认使用 `FIRE_ALL_MISSED`，以保持原有 Quartz `IgnoreMisfires` 行为。([#18464](https://github.com/apache/dolphinscheduler/pull/18464))

* 移除已废弃的 Dynamic Task 查询接口。([#18556](https://github.com/apache/dolphinscheduler/issues/18556))

* 移除已废弃的任务及其上游关系更新接口 `PUT /projects/{projectCode}/task-definition/{code}/with-upstream`。([#18568](https://github.com/apache/dolphinscheduler/issues/18568))

* 移除已废弃的集群查询接口 `GET /cluster/query-by-code`。

* 工作流实例列表接口（`GET /projects/{projectCode}/workflow-instances`、`GET /projects/{projectCode}/workflow-instances/top-n`、`GET /projects/{projectCode}/workflow-instances/trigger`）的响应体不再返回以下属性：

  * **移除的大字段**：`commandParam`、`globalParams`、`historyCmd`、`varPool`、`stateHistory`
  * **移除的非数据库字段**：`stateDescList`、`workflowDefinition`、`dagData`、`queue`、`locations`、`dependenceScheduleTimes`
  * **移除的派生属性**：`cmdTypeIfComplement`、`complementData`（补数执行相关，如需获取请使用详情接口）
  * 如需获取这些字段，请使用详情接口 `GET /projects/{projectCode}/workflow-instances/{id}`，该接口仍返回完整的 `WorkflowInstance` 对象 ([#18444](https://github.com/apache/dolphinscheduler/pull/18444))

## 3.5.0

* REST API 的 `Result` 响应顶层字段 `code` 改为 JSON 字符串。成功码由 `0` 改为 `"0"`，原有错误码也改为对应的字符串，例如 `10009` 改为 `"10009"`。请同步升级 UI 和 API 服务端，并将客户端的状态码判断改为字符串比较。使用 `Result`、`Status` 或 `ServiceException` 的 Java 客户端需要适配新签名并重新编译。HTTP 状态码和 `data.code` 等业务标识的类型保持不变。 ([#15183](https://github.com/apache/dolphinscheduler/issues/15183))
* 项目、工作流定义等列表的 `searchVal` 参数现在按字面量匹配 `%`、`_` 和 `\`。例如，搜索 `a_b` 不再匹配 `axb`。请直接传入搜索内容，无需进行 SQL 转义。([#18916](https://github.com/apache/dolphinscheduler/issues/18916))
* `dolphinscheduler-task-api` 已移除 `ParameterUtils.handleEscapes(String)`。调用过该方法的插件需移除相关调用并重新编译。([#18916](https://github.com/apache/dolphinscheduler/issues/18916))
* **数据源管理收敛为系统管理员专属操作**：普通用户不再具有数据源创建、全局列表查询、详情与敏感配置访问、修改、连接测试和删除权限，历史创建者身份及个人授权不会保留这些管理能力。普通用户仍可通过带 `projectCode` 的项目资源选择接口，凭项目 `VIEW` 查询已授权数据源，并按项目操作权限配置或执行任务。
* 普通用户调用分页接口 `GET /datasources` 时，返回值由空页变为权限错误 `30001`。仅管理员可调用 `GET /datasources/kerberos-startup-state`。传入 `projectCode` 时，`GET /datasources/list` 仅返回 `id`、`name`、`type` 和 `note`，不再返回 `connectionParams` 字段。 ([#18948](https://github.com/apache/dolphinscheduler/issues/18948))
* 所有登录用户都可以创建项目，并自动获得该项目的 `ADMIN` 权限。系统管理员和项目管理员可以修改或删除项目、任免项目管理员（包括自己）。从 3.4.x 升级时，历史项目创建者不会自动获得 `ADMIN`，请按需显式授权。Python Gateway 的 `createOrGrantProject` 遵循相同的创建规则，已有项目仍校验 `DEVELOP`。
* 安全中心的项目授权入口已移除，请在“项目管理 → 成员权限”中授权。旧版 `/users` 项目授权和撤权接口仍支持普通成员。目标成员已持有项目 `ADMIN` 时，旧接口返回错误码 `30004`，整批操作回滚。请使用 `PUT /projects/{projectCode}/members/{userId}/permissions` 全量替换显式权限，包括 `ADMIN`。
* 如果使用过早期 3.5.0 开发版本，请在升级前撤销 `MANAGE_MEMBERS`，并将 API 客户端改为使用 `ADMIN`。请复核已有授权，包括创建者曾自动获得的权限。由于 `ADMIN` 包含 `VIEW`、`DEVELOP` 和 `EXECUTE`，请按需重新授予。单独授予的权限仍然有效。
* 项目操作权限为 `VIEW`、`DEVELOP`、`EXECUTE`、`ADMIN` 四项。开发权限包含定义发布，执行权限包含定时调度管理。切换工作流版本需工作流与定时均已下线。全局资源名称校验限制为系统管理员。
* 级联删除实例前，检查所有受影响实例（包括子实例）所属项目的 `DEVELOP` 权限。
* 同项目及跨项目复制工作流均不再复制定时调度；需凭目标项目 `EXECUTE` 权限及所需资源授权单独配置调度。
* 权限模型改为“用户拥有项目操作权限，项目获得资源使用授权”。升级程序新增 `t_ds_project_user_permission` 和 `t_ds_project_resource_authorization` 两张表，保留旧授权表及数据，但不自动迁移历史权限。管理员需要重新分配项目成员权限及项目资源授权，用户才能继续查询、配置、发布或人工执行项目任务。
* 升级会创建空表 `t_ds_resource_admin`。存量数据源、告警组和任务组的管理员由系统管理员按需指定。历史创建者记录和项目使用授权不会自动转为资源管理员授权。
* 项目内的资源查询需要传入 `projectCode`，按项目 `VIEW` 权限及资源授权过滤；不带项目参数的全局资源目录仅管理员可查询。移除数据源和命名空间的个人授权接口，改为向项目授权。
* [#18784](https://github.com/apache/dolphinscheduler/issues/18784) 移除了安全中心的队列管理和 `/queues` API。租户和用户接口不再使用或返回队列字段。
  * 为兼容旧版 Python SDK 提交工作流，Python Gateway 保留了已弃用的 `createTenant` 和 `createUser` 重载，并忽略队列参数。新代码请使用不带队列参数的方法。客户端需移除 `updateTenant` 和 `updateUser` 的队列参数，并停止调用 `getQueueId()` 和 `getQueueName()`。
  * 升级前请备份元数据库并停止旧版服务。升级会删除 `t_ds_tenant.queue_id` 和 `t_ds_user.queue` 两个关联列，保留用户、租户、用户与租户的绑定关系以及 `t_ds_queue` 表和全部历史记录。为使新装库与升级库的表结构一致，新装环境会创建空的 `t_ds_queue` 表。DolphinScheduler 不再读写该表。
  * 任务参数 `yarnQueue` 和 `others` 中的队列选项保持不变。
* 保存、发布和人工启动、重跑时检查项目资源授权。撤销资源授权不重新鉴权既有运行或排队实例、后台定时触发和自动重试，也不会自动下线已有定时。
* 工作流启动参数（`commandParam` 和合并后的 `globalParams`）改为在创建实例时持久化，启动命令不再携带这些参数。升级到 3.5.0 前，请停止新增触发，并等待旧版 Master 消费完普通队列（`t_ds_command`）和串行队列（`t_ds_serial_command`，包括 `SERIAL_WAIT` 实例）中的待启动命令。所有 Master 需统一升级，本次变更不支持新旧版 Master 混合执行。尚未执行的实例因暂停而已经丢失的参数无法自动恢复。([#18801](https://github.com/apache/dolphinscheduler/issues/18801))
* Python Gateway 不再提供默认的 `api.python-gateway.auth-token`，启用时必须显式配置非空白 token。API、Master、Worker、Alert 和 Standalone 不再提供默认的 Actuator 账号密码；开启 `management.security.enabled` 前，必须为 `management.security.username` 和 `management.security.password` 配置非空白值。缺少必需凭据或凭据仅含空白字符时，服务启动失败；未启用的功能无需配置凭据。([#18812](https://github.com/apache/dolphinscheduler/issues/18812))
* 移除工作流移动接口 `POST /projects/{projectCode}/workflow-definition/batch-move`。更新、实例同步及版本切换不再允许改变已有工作流或任务的项目归属；历史归属不一致的数据会被拒绝，不执行自动迁移。可通过跨项目复制创建新定义，但复制不保留原工作流标识或执行历史。 ([#18806](https://github.com/apache/dolphinscheduler/issues/18806))
  * 被已有实例引用的历史工作流版本不再允许删除，包括已结束的实例。编辑实例时，其记录的工作流定义版本必须存在且属于同一项目，`syncDefine=false` 也不例外。如果该版本在升级前已被删除，编辑会返回 `WORKFLOW_DEFINITION_NOT_EXIST`，提交完整 DAG 也不会重建缺失版本。需要继续执行时，请从同一项目内的有效工作流定义启动新实例。
* 内部 RPC 认证默认关闭。升级全部服务后，再协调所有服务在各自的 `common.properties` 中开启 `rpc.authentication.enabled=true` 并配置相同的 `rpc.authentication.secret`，认证开启与关闭的服务不能互通。凭据在进程内缓存，启用认证和轮换密钥需要重启服务。参见 [RPC 认证](../security/authentication-type.md#服务间-rpc-认证)。
* Master、Worker 和 Alert Server 现在按 RPC 请求生成心跳快照，并发请求共享一秒刷新间隔的线程安全系统指标缓存。`BaseHeartBeatTask` 及 Master、Worker、Alert 的心跳任务子类已移除，自定义扩展如继承这些类，需要自行管理调度。Alert Server 取消定期写注册心跳，只在启动时注册稳定进程身份，并在重连时恢复注册。`alert.max-heartbeat-interval` 已移除，API 在收到查询请求时直接通过 RPC 获取 Alert 心跳。
* Master、Worker 和 Alert 的心跳指标改名，用于区分心跳数据请求次数与原来的定时注册心跳次数：

  |             旧指标             |                 新指标                 |
  |-----------------------------|-------------------------------------|
  | `ds.master.heartbeat.count` | `ds.master.heartbeat.request.count` |
  | `ds.worker.heartbeat.count` | `ds.worker.heartbeat.request.count` |
  | `ds.alert.heartbeat.count`  | `ds.alert.heartbeat.request.count`  |

  新计数器统计进入 `getServerMetadata()` 的调用，包括本地读取和快照生成失败的请求；其速率反映轮询和查询量。升级时需更新引用旧指标的仪表盘，并改用服务健康检查判断存活。Prometheus 导出名称也相应变化，例如 `ds_master_heartbeat_count_total` 改为 `ds_master_heartbeat_request_count_total`（Worker、Alert 同理）。

* Master、Worker 和 Alert Server 的注册节点改为只保存稳定的进程身份。Master 的两个 Cluster 各自使用单线程同步拉取对应角色的心跳，每轮结束后等待配置间隔再执行下一轮；注册信息与心跳元数据分别维护。拉取失败、返回为空或进程身份不匹配时，保留最后成功获取的元数据及其 `heartbeatReceivedTime`，不发布更新事件。Worker 继续按缓存状态参与调度，直到后续有效心跳更新状态或注册节点被移除；尚未成功获取过心跳的 Worker 不参与分配。RPC 拉取失败不会移除注册信息或触发 failover；API 在每次请求时直接查询 Master/Worker/Alert 心跳，不维护心跳缓存。Master、Worker、Alert 和 API 必须协调升级，不支持新旧版本混合滚动升级。Master 的服务间心跳数据拉取间隔通过 `master.heartbeat-fetch-interval`（默认 `3s`）配置；`max-heartbeat-interval` 改为控制 failover 标记检查间隔，不再控制心跳数据写入。节点心跳查询失败时，监控响应的 `heartBeatInfo` 和 `lastHeartbeatTime` 可能为 null，新增 `metadataStale` 表示心跳数据不可用。([#18768](https://github.com/apache/dolphinscheduler/issues/18768))

* API 心跳 RPC 查询共享 8 个线程和最多 64 个任务的队列。每次查询最多保留 8 个待完成的节点请求，在注册发现完成后共享 5 秒的总超时，排队时间也计入其中。被拒绝、过期和未完成的节点保留注册信息，心跳数据为 null，并标记 `metadataStale=true`；任意 Worker 不可用时，Worker Group 查询明确报错。查询结束时移除尚未执行的任务。运行中的 RPC 继续受原有传输超时控制，晚到结果不会修改已返回的响应。

* Alert 注册信息和心跳身份统一使用 `alert.port` 配置的 RPC 端口。显式配置 `alert.alert-server-address` 时，其端口必须与 `alert.port` 一致，否则启动校验失败。

* 查询配置型 Worker Group 时，只要任一已注册 Worker 的心跳不可用，接口就明确返回查询失败并列出受影响的 Worker 地址；分组选项与分页接口均遵循这一行为。监控查询仍返回已注册节点，并明确标记不可用的心跳数据。

* `AlertSender#getAlertData` 对 null `alertType` 增加了显式拒绝（抛 `IllegalArgumentException` 并记录错误日志），而非直接抛 `NullPointerException`。滚动升级时**必须先升级 Alert Server，再升级 Master/Worker**，否则旧 Alert Server 无法识别新增的 `alert_type` 枚举值（如 `TASK_RESULT`），会导致告警投递失败。详见[升级文档](upgrade.md#滚动升降级顺序)。([#18549](https://github.com/apache/dolphinscheduler/pull/18549))

* SQL 任务结果告警内容有大小限制：默认最多保留 30 行，超过 100 字符的字符串字段值会被截断并以省略号标记；序列化后内容总大小限制在 60000 UTF-8 字节以内（兼容 MySQL TEXT 列 65535 字节容量），超出预算的行以省略标记对象表示。以上默认值可通过 `common.properties` 中的 `sql.task.alert.max.rows`、`sql.task.alert.max.row.value.length`、`sql.task.alert.max.content.bytes` 配置调整，修改后需重启 Worker 生效。 ([#18549](https://github.com/apache/dolphinscheduler/pull/18549))

* API 新增节点身份注册，并通过 `api.rpc-port`（默认 `12346`）提供元数据 RPC。需允许 API 实例之间访问该内部端口；如果端口已被占用，请修改配置。API HTTP 端口不变。原 Master、Worker、DB 监控地址跳转至集群总览，独立 DB 菜单入口移除。

* Switch 现在会自动转义字符串参数值中的双引号。升级后，如果你曾专门为 Switch 在双引号前添加反斜杠，请在参数值输入框中改用原文，例如将 `ACME \"Books\"` 改为 `ACME "Books"`。请保留数据本身的反斜杠和 JSON 格式要求的转义。([#18910](https://github.com/apache/dolphinscheduler/pull/18910))

* SQL 任务现在会将 `!{param}` 占位符的参数值原样写入 SQL。此前，参数值中的 `$` 和 `\` 会被当作正则替换的特殊字符处理。如果你曾专门为此添加反斜杠，请在升级前移除：将 `\$` 改为 `$`（例如将 `'\$.price'` 改为 `'$.price'`），将 `\\` 改为 `\`（例如将 `'\\d+'` 改为 `'\d+'`）。请保留最终执行的 SQL 中需要的反斜杠。`${param}` 占位符不受影响。([#19021](https://github.com/apache/dolphinscheduler/pull/19021))

* **告警配置收敛至可配置告警规则与自定义 Mustache 模板（DSIP-109）** ([#18873](https://github.com/apache/dolphinscheduler/issues/18873))：

  * 工作流启动、定时调度、项目偏好、任务超时与 SQL 查询任务的前端表单移除内联 `warningType`、`warningGroupId`、`groupId`、`title` 告警路由输入，统一改为在「告警规则管理」或「项目告警规则」中集中配置。任务超时仍保留超时阈值与超时失败策略；SQL 查询任务保留 `sendEmail` 开关用于触发 `TASK_RESULT` 事件。
  * 旧 REST API 中的 `warningType`、`warningGroupId` 参数仍作为 `@Deprecated` 参数接收并输出弃用日志，避免外部脚本立即中断，但运行期生命周期告警路由统一由告警规则驱动（仅对尚未配置任何 `TASK_RESULT` 规则（含已禁用规则）且仍携带旧 `groupId > 0` 的未迁移 SQL 任务，记录弃用日志并保留旧版兼容投递）。
  * 元数据库新增 `t_ds_alert_template`（预置 36 条内置模板）与 `t_ds_alert_rule`；扩展 `t_ds_alert`（新增 `rule_id`、`template_id`、`severity`、`task_instance_id`、`event_context`，MySQL 字符集统一转为 `utf8mb4`，大文本列升级为 `mediumtext`）和 `t_ds_alert_plugin_instance`（新增 `default_template_id`）；新增 `AlertType.TASK_RETRY`（code = `9`）。
  * `3.5.0` 升级工具会执行历史告警数据迁移，将存量非 `NONE` 定时调度、项目偏好（存在定时调度的项目仅覆盖未配置定时的工作流，尊重包括 `NONE` 在内的定时显式配置并避免重复告警）、工作流超时（`timeout > 0`）、任务超时（`WARN`/`WARNFAILED`）和 SQL 查询结果通知（`sendEmail = true` 且 `groupId > 0`）转为 `t_ds_alert_rule`，并自动向 `t_ds_project_resource_authorization` 补齐对应的 `ALERT_GROUP` 项目授权。该数据迁移步骤本身在单个 JDBC 事务内执行（失败时回滚新写入的规则与授权且不推进 `t_ds_version`，但此前已经执行的 MySQL DDL 不会自动回滚）；因此升级前**务必先备份元数据库**并检查是否存在开启任务超时 `WARN` 却未在工作流或定时调度持久化 `warning_group_id` 的任务。如遇该报错中止，请先从备份恢复并补齐路由（或关闭超时告警）后再重新执行升级。
  * 清理未使用的服务宕机告警死代码：移除 `AlertDao#sendServerStoppedAlert`、`ADMIN_ALERT_GROUP_ID`、`alert.alarm-suppression.crash`、`ServerAlertContent`、`AlertMapper#insertAlertWhenServerCrash` 及 `AlertEvent.SERVER_DOWN`。`AlertType.FAULT_TOLERANCE_WARNING`（code = `4`）保留为 `@Deprecated` 以兼容历史告警记录，`ListenerEventType.SERVER_DOWN` 不受影响。
  * 告警插件 SPI 向后兼容：`AlertChannel` 新增默认返回 `false` 的 `supportsPreRenderedAlerts()`，未改造的第三方自定义插件继续接收原有 `preRendered = false` 载荷；如需启用 Mustache 预渲染，请覆写该方法返回 `true` 并读取 `AlertData` 的预渲染字段。

### 项目权限模型

完整的操作权限、项目资源授权、跨项目校验及撤权生效边界见[安全中心（权限系统）](../security/security.md#授予权限)。

以下架构图对比旧权限模型与 3.5.0 引入的项目权限模型。

![旧权限模型](../../../../img/architecture-design/project-scoped-authorization-before.png)

![项目权限模型](../../../../img/architecture-design/project-scoped-authorization.png)

