# DolphinScheduler 升级

## 准备工作

### 检查不向前兼容的更改

在升级之前，您应该检查 [incompatible change](./incompatible.md)，因为一些不兼容的更改可能会破坏您当前的功能。

### 备份上一版本文件和数据库

为了防止操作错误导致数据丢失，建议升级之前备份数据，备份方法请结合你数据库的情况来定

### 下载新版本的安装包

在[下载](https://dolphinscheduler.apache.org/zh-cn/download)页面下载最新版本的二进制安装包，并将二进制包放到与当前 dolphinscheduler 服务不一样的路径中，以下升级操作都需要在新版本的目录进行。

## 升级步骤

### 停止 dolphinscheduler 所有服务

根据你部署方式停止 dolphinscheduler 的所有服务。

### 数据库升级

设置相关环境变量（{user}和{password}改成你数据库的用户名和密码），然后运行升级脚本。

下面以 MySQL 为例，别的数据库仅需要修改成对应的配置即可。请先手动下载 [mysql-connector-java 驱动 jar](https://downloads.MySQL.com/archives/c-j/)
jar 包 并添加到 `./tools/libs` 目录下，设置以下环境变量

        ```shell
        export DATABASE=${DATABASE:-mysql}
        export SPRING_PROFILES_ACTIVE=${DATABASE}
        export SPRING_DATASOURCE_URL="jdbc:mysql://127.0.0.1:3306/dolphinscheduler?useUnicode=true&characterEncoding=UTF-8&useSSL=false"
        export SPRING_DATASOURCE_USERNAME={user}
        export SPRING_DATASOURCE_PASSWORD={password}
        ```

执行数据库升级脚本：`sh ./tools/bin/upgrade-schema.sh`

### 资源迁移

3.2.0 版本资源中心重构，原资源中心内的资源将不受管理，您可以指定迁移到的目标租户，然后运行一次性资源迁移脚本，所有资源会迁移到目标租户的 .migrate 目录下。

#### 示例：

指定已存在目标租户 `abc`，其资源根目录为 `/dolphinscheduler/abc/`。

执行脚本：`sh ./tools/bin/migrate-resource.sh abc`。

执行结果：

- 原文件资源 `a/b.sh` 迁移至 `/dolphinscheduler/abc/resources/.migrate/a/b.sh`。
- 原 UDF 资源 `x/y.jar` 迁移至 `/dolphinscheduler/abc/udf/.migrate/x/y.jar`。
- 更新 UDF 函数绑定资源信息。

### 血缘升级

执行脚本：`sh ./tools/bin/migrate-lineage.sh`。

执行结果：

- 原血缘数据迁移至新血缘表 `t_ds_workflow_task_lineage`。
- 此脚本仅执行 upsert 操作，不执行删除操作，如果需要删除，您可以手动删除。

### 服务升级

#### 修改配置内容

- 伪集群部署请参照[伪集群部署(Pseudo-Cluster)](../installation/pseudo-cluster.md)中的 `修改相关配置`
- 集群部署请参照[集群部署(Cluster)](../installation/cluster.md)中的 `修改相关配置`

## 注意事项

#### 升级版本限制

- 在 3.3.X 以及之后的版本，我们仅支持从 3.0.0 开始进行升级，低于此版本的请下载历史版本升级至 3.0.0。
- 在 3.3.X 以及之后的版本，二进制包不再默认提供插件依赖，因此第一次使用时，需要自行下载安装。具体请参考请参照[伪集群部署(Pseudo-Cluster)](../installation/pseudo-cluster.md)

#### 滚动升降级顺序

在滚动升降级场景下，**必须先升级 Alert Server，再升级 Master/Worker**（推荐顺序：`数据库升级 → Alert Server → API Server → Master → Worker → UI`）。

从 3.5.0 起，Master 可能向 `t_ds_alert` 表写入新的 `alert_type` 枚举值（如 `TASK_RESULT` = 8、`TASK_RETRY` = 9）及 `event_context` 事件快照。如果 Alert Server 尚未升级到包含这些枚举值的版本，MyBatis 会将未知的枚举值反序列化为 `null`，导致 `AlertSender` 在构建告警数据时抛出异常，告警将卡在 `WAIT_EXECUTION` 状态无法投递。

按照"Alert Server → API Server → Master → Worker → UI"的顺序升级可消除此风险；新版 Alert Server 也能平滑兼容旧版 `event_context` 为 `NULL` 的历史告警记录。

#### 如果升级失败

如果未按上述顺序升级（例如在 Alert Server 之前先升级了 Master/Worker），且新的 `alert_type` 枚举值已写入 `t_ds_alert` 表，请按以下步骤恢复：

1. 将 Alert Server 升级到包含新枚举值的版本并重启，卡在 `WAIT_EXECUTION` 状态的告警会被正常拉取并投递。
2. 如果暂时无法升级 Alert Server，请先停止旧版 Alert Server，再备份并清理受影响告警，避免其持续阻塞告警投递：

   ```sql
   -- 1. 备份受影响告警
   create table t_ds_alert_bak as select * from t_ds_alert where alert_type in (8, 9);
   -- 2. 从主表清理
   delete from t_ds_alert where alert_type in (8, 9);
   ```

#### 3.5.0 告警规则迁移与配置检查

执行 `sh ./tools/bin/upgrade-schema.sh` 升级到 3.5.0 时，升级工具会在 `3.5.0` DDL/DML 之后、更新 `t_ds_version` 之前自动执行历史告警数据迁移：

- **自动迁移范围**：存量非 `NONE` 的定时调度、项目偏好（项目无定时调度时迁移为 `PROJECT` 级规则；项目存在定时调度时仅覆盖当前未配置定时的工作流，以尊重各工作流定时的显式选择包括 `NONE` 并避免重复告警）、工作流超时（`timeout > 0`）、任务超时告警（`WARN` / `WARNFAILED`）及 SQL 查询结果通知（`sendEmail = true` 且已配置 `groupId`），都会转为等效的 `t_ds_alert_rule` 记录，并同步向 `t_ds_project_resource_authorization` 写入对应的 `ALERT_GROUP` 项目授权。静态 SQL 标题会保存在规则的 `condition_config.migratedTaskResultTitle` 中（动态 `${...}` / `$[...]` 标题保留为运行时任务参数），不会额外创建自定义模板，从而保持各通道默认格式与 HTTP `bodyParams` 信封不受影响。
- **升级前必查与失败恢复**：历史数据迁移本身运行在单个 JDBC 事务内（失败时回滚新写入的规则与授权且不推进 `t_ds_version`），但此前已执行的 MySQL DDL 不会自动回滚，无法在未恢复库的情况下直接重复执行 `upgrade-schema.sh`。升级前请务必**先备份元数据库**，并提前核查是否存在开启了任务超时 `WARN`/`WARNFAILED`、但所属工作流和定时调度均未持久化 `warning_group_id` 的任务；若升级因缺失路由中止，请先从备份恢复并补齐告警组（或关闭超时告警）后再重新执行升级。
- **升级后推荐配置**：
  - 在 Master 与 API Server 的 `application.yaml` 中按需设置 `alert.ui-base-url`（例如 `https://your-ds-host/dolphinscheduler/ui`），即可在告警模板中自动生成可点击的 `{{workflowInstanceUrl}}` 与 `{{taskInstanceUrl}}` 链接。
  - Master 与 API 侧的规则评估器缓存支持通过 `alert.rule-cache-ttl-seconds` 调整刷新周期（默认 60 秒）；Alert Server 侧的编译模板与通道覆盖缓存按固定 60 秒周期刷新。

#### 升级后的注意事项

在历史版本中可能告警插件会有一些脏数据，升级后请参考一下 SQL 手动清理。

```sql
delete from t_ds_alertgroup where group_name = 'global alert group' and description = 'global alert group';
```

