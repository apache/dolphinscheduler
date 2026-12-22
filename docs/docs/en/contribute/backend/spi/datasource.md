## DolphinScheduler Datasource SPI main design

#### How do I use data sources?

The data source center supports POSTGRESQL, HIVE/IMPALA, SPARK, CLICKHOUSE, SQLSERVER data sources by default.

If you are using MySQL or ORACLE data source, you need to place the corresponding driver package in the lib directory

#### How to do Datasource plugin development?

org.apache.dolphinscheduler.spi.datasource.DataSourceChannel
org.apache.dolphinscheduler.spi.datasource.DataSourceChannelFactory
org.apache.dolphinscheduler.spi.datasource.client.DataSourceClient

1. In the first step, the data source plug-in can implement the above interfaces and inherit the general client. For details, refer to the implementation of data source plug-ins such as sqlserver and mysql. The addition methods of all RDBMS plug-ins are the same.

2. Add the driver configuration in the data source plug-in pom.xml

We provide APIs for external access of all data sources in the dolphin scheduler data source API module

In additional, the `DataSourceChannelFactory` extends from `PrioritySPI`, this means you can set the plugin priority, when you have two plugin has the same name, you can customize the priority by override the `getIdentify` method. The high priority plugin will be load, but if you have two plugin with the same name and same priority, the server will throw `IllegalArgumentException` when load the plugin.

#### **Future plan**

Support data sources such as kafka, http, files, sparkSQL, FlinkSQL, etc.

## SQL task support

Keep the existing DataSourceProcessor service registration. To opt in, extend
`AbstractSqlDataSourceProcessor` for ordinary JDBC execution, or implement
`SqlDataSourceProcessor` and return a fresh `SqlExecutor` from each
`createSqlExecutor()` call. The instance returned by the processor's `create()`
must implement that contract. Never store task state on the shared processor.
The task owns the statements, result sets and connection. An executor must
support cancellation during execution and result fetching.

### Session settings and operation logs

`sqlSessionSetting` is optional. Leave it empty to use the saved connection
unchanged. Each task parses its own connection parameters. For example,
`hive.exec.compress.output=true` on Hive or `spark.sql.shuffle.partitions=8` on
Kyuubi with Spark sets a single session property before opening the connection.
Kyuubi accepts integer values from 1 through 1000. The setting applies to the
session even when a Spark engine is reused. It cannot configure engine startup,
authentication, network targets or credentials. Legacy `connParams` remains inert.

The plugins append the setting to the JDBC configuration section after any
session properties. To avoid ambiguous precedence, they reject overrides when
the saved URL already has a query or fragment, or names the same property.
This applies to generated URLs and Kyuubi raw URLs. The saved URL is unchanged.

Hive JDBC 2.3.9 and Kyuubi JDBC 1.7.0 fetch incremental operation logs while
a statement runs. The server must enable operation logging. Server long polling
can delay a batch. Each reader checks every 250 ms and drains at most ten
100-line batches after execution. Cancellation stops the reader. A log-fetch
failure does not change the SQL result.

### Local regression checks

Use disposable test servers. The PostgreSQL test creates and drops uniquely
named tables in the postgres database. Set `SQL_TEST_PASSWORD` to the password
for its postgres user. The driver tests use the test user, default session
settings and an eight-second sleep query. They require server operation logs
and the reflect function. The tested servers were PostgreSQL 16, HiveServer2
4.0.1 and Kyuubi 1.9.3 with Spark 3.5.2.

```bash
./mvnw -pl :dolphinscheduler-task-sql -am -Dtest=SqlTaskIT -Dsurefire.failIfNoSpecifiedTests=false test
./mvnw -pl :dolphinscheduler-datasource-hive,:dolphinscheduler-datasource-kyuubi -am \
  -Dtest=HiveSqlSessionIT,KyuubiSqlSessionIT -Dsurefire.failIfNoSpecifiedTests=false \
  -Dhive.test.url=jdbc:hive2://localhost:10000/default \
  -Dkyuubi.test.url=jdbc:kyuubi://localhost:10009/default test
```

Check each module's `target/surefire-reports` directory for the test results.
