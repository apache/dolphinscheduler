# NebulaGraph

## 数据源参数

| **数据源**       | **描述**                                              |
|------------------|-------------------------------------------------------|
| 数据源           | 选择 NEBULAGRAPH。                                    |
| 数据源名称       | 输入数据源的名称。                                    |
| 描述             | 输入数据源的描述。                                    |
| IP/主机名        | 输入 NebulaGraph graphd 服务的 IP。                   |
| 端口             | 输入 NebulaGraph graphd 端口，默认 `9669`。           |
| 数据库名         | 输入要连接的图空间（graph space）。                   |
| 用户名           | 设置连接 NebulaGraph 的用户名。                       |
| 密码             | 设置连接 NebulaGraph 的密码。                         |
| jdbc连接参数     | NebulaGraph 连接的参数设置，JSON 格式。               |

## 是否原生支持

- 否，请参考 [伪集群](../installation/pseudo-cluster.md) 中 `下载插件依赖` 一节激活该数据源。
- 驱动 Maven 依赖 [org.nebula-contrib:nebula-jdbc:3.3.0](https://mvnrepository.com/artifact/org.nebula-contrib/nebula-jdbc/3.3.0)

## SQL 任务用法

标准 SQL 任务会在配置的图空间上执行 nGQL，请按语句类型选择模式：

| 语句                                                                 | SQL 任务模式 |
|----------------------------------------------------------------------|--------------|
| `LOOKUP`、`GO`、`MATCH`、`FETCH`、`SUBGRAPH`、`FIND`                 | 查询模式     |
| `CREATE SPACE`、`INSERT VERTEX`、`UPDATE STATISTICS` 等 DDL/DML      | 非查询模式   |

nebula-jdbc 的 `executeQuery` 只接受上表中的查询关键字，其它语句必须以非查询模式提交。

## 注意事项

- 图空间是 JDBC URL 的一部分（`jdbc:nebula://host:port/graphSpace`），创建数据源前需要先创建对应的图空间。
- 连接校验会在配置的图空间上执行 `YIELD 1`。
