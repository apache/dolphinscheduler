# DolphinScheduler Upgrade

## Prepare

### Check Incompatible Change

You should check [incompatible change](./incompatible.md) before you upgrade, because some incompatible change may break your current function.

### Backup Previous Version's Files and Database

To prevent data loss by some miss-operation, it is recommended to back up data before upgrading. The backup way according to your environment.

### Download the Latest Version Installation Package

Download the latest binary distribute package from [download](https://dolphinscheduler.apache.org/en-us/download) and then put it in the different
directory where current service running. And all below command is running in this directory.

## Upgrade

### Stop All Services of DolphinScheduler

Stop all services of dolphinscheduler according to your deployment method..

### Upgrade Database

Set the following environment variables ({user} and {password} are changed to your database username and password), and then run the upgrade script.

Using MySQL as an example, change the value if you use other databases. Please manually download the [mysql-connector-java driver jar](https://downloads.MySQL.com/archives/c-j/)
jar package and add it to the `./tools/libs` directory, then export the following environment variables

        ```shell
        export DATABASE=${DATABASE:-mysql}
        export SPRING_PROFILES_ACTIVE=${DATABASE}
        export SPRING_DATASOURCE_URL="jdbc:mysql://127.0.0.1:3306/dolphinscheduler?useUnicode=true&characterEncoding=UTF-8&useSSL=false"
        export SPRING_DATASOURCE_USERNAME={user}
        export SPRING_DATASOURCE_PASSWORD={password}
        ```

Execute database upgrade script: `sh ./tools/bin/upgrade-schema.sh`

### Migrate Resource

After refactoring resource center in version 3.2.0, original resources become unmanaged. You can assign a target tenant and execute one-time migration script. All resources will be migrated to directory `.migrate` of target tenant.

#### Example

Assign an existed target tenant `abc`, the base resource path is `/dolphinscheduler/abc/`.

Execute script: `sh ./tools/bin/migrate-resource.sh abc`.

Execution result:

- The original file resource `a/b.sh` migrates to `/dolphinscheduler/abc/resources/.migrate/a/b.sh`.
- The original UDF resource `x/y.jar` migrates to `/dolphinscheduler/abc/udf/.migrate/x/y.jar`.
- Update UDF function's bound resource info.

### Upgrade Lineage

Execute script: `sh ./tools/bin/migrate-lineage.sh`.

Execution result:

- Migrate lineage data to new table `t_ds_workflow_task_lineage`.
- This script only performs upsert operations, not deletes. You can delete it manually if you need to.

### Upgrade Service

- If you deploy with Pseudo-Cluster deployment, change it according to [Pseudo-Cluster](../installation/pseudo-cluster.md) section "Modify Configuration".
- If you deploy with Cluster deployment, change it according to [Cluster](../installation/cluster.md) section "Modify Configuration".

## Notice

#### Upgrade version restriction

- After version 3.3.X and later, we only support upgrading from 3.0.0. For versions lower than this, please download the historical version and upgrade to 3.0.0.
- After version 3.3.X and later, binary packages no longer provide plugins dependencies by default, so when you use them for the first time, you need to download and install them yourself. For more information, please refer to [Pseudo-Cluster](../installation/pseudo-cluster.md).

#### Rolling Upgrade Order

When performing a rolling upgrade, **the Alert Server must be upgraded before Master/Worker** (recommended sequence: `DB schema upgrade → Alert Server → API Server → Master → Worker → UI`).

Starting from 3.5.0, the Master may persist new `alert_type` enum values (such as `TASK_RESULT` = 8 and `TASK_RETRY` = 9) along with `event_context` snapshots into `t_ds_alert`. If the Alert Server has not yet been upgraded to a version that includes those enum values, MyBatis will deserialize unknown values as `null`, causing `AlertSender` to fail while building alert data and leaving alerts stuck in `WAIT_EXECUTION`.

Upgrading in the order "Alert Server → API Server → Master → Worker → UI" avoids this risk. The upgraded Alert Server also remains backward-compatible with historical `t_ds_alert` rows where `event_context` is `NULL`.

#### If the upgrade fails

If the upgrade order was not followed (e.g. Master/Worker has already been upgraded before the Alert Server) and new `alert_type` values have been persisted to the `t_ds_alert` table, follow these steps to recover:

1. Upgrade the Alert Server to a version that includes the new enum values and restart it. Alerts stuck in `WAIT_EXECUTION` will be picked up and delivered normally.
2. If the Alert Server cannot be upgraded immediately, stop the old Alert Server first, then back up and clean up the affected alerts so they cannot keep blocking alert delivery:

   ```sql
   -- 1. back up the affected alerts
   create table t_ds_alert_bak as select * from t_ds_alert where alert_type in (8, 9);
   -- 2. remove them from the active table
   delete from t_ds_alert where alert_type in (8, 9);
   ```

#### 3.5.0 Alert Rule Migration and Post-Upgrade Checks

When running `sh ./tools/bin/upgrade-schema.sh` to upgrade to 3.5.0, the upgrade tool runs the legacy alert data migration right after the 3.5.0 DDL/DML scripts and before advancing `t_ds_version`:

- **What gets migrated automatically**: Non-`NONE` schedules, project preferences (as a `PROJECT` rule when the project has no schedules, or scoped only to existing workflows without an explicit schedule so schedule choices—including `NONE`—are preserved without duplicate alerts), workflow timeouts (`timeout > 0`), task timeout warnings (`WARN` / `WARNFAILED`), and SQL query result notifications (`sendEmail = true` with `groupId > 0`) are converted into equivalent `t_ds_alert_rule` rows, and the referenced `(project_code, ALERT_GROUP, alert_group_id)` grants are automatically written to `t_ds_project_resource_authorization`. Static SQL titles are preserved in the migrated rule's `condition_config.migratedTaskResultTitle` (while dynamic `${...}` / `$[...]` titles stay evaluated at runtime), without creating custom templates so existing channel formats and HTTP `bodyParams` envelopes remain intact.
- **Pre-upgrade check and recovery**: The data-migration step itself runs inside a single JDBC transaction (rolling back inserted rules and grants and leaving `t_ds_version` unchanged on error), whereas DDL statements already executed earlier in the upgrade are not rolled back automatically on MySQL—so `upgrade-schema.sh` cannot be blindly rerun without restoring the database first. Always **back up the metadata database before upgrading**, and verify that no task with timeout warning (`WARN` / `WARNFAILED`) enabled lacks a persisted workflow or schedule `warning_group_id`. If the migration aborts on missing routing, restore from backup, configure persisted routing (or disable that timeout warning), and rerun the upgrade.
- **Recommended post-upgrade configuration**:
  - Set `alert.ui-base-url` (for example `https://your-ds-host/dolphinscheduler/ui`) in Master and API Server `application.yaml` to enable clickable `{{workflowInstanceUrl}}` and `{{taskInstanceUrl}}` links in alert templates.
  - The Master/API rule evaluator cache refreshes on `alert.rule-cache-ttl-seconds` (60 seconds by default); the Alert Server's compiled template and channel-override caches refresh on a fixed 60-second interval.

#### Precautions after the upgrade

The alert plugin may have some dirty data. After the upgrade, clear it manually by referring to SQL.

```sql
delete from t_ds_alertgroup where group_name = 'global alert group' and description = 'global alert group';
```

