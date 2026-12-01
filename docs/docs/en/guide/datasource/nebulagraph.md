# NebulaGraph

## Datasource Parameters

|      **Datasource**      |                      **Description**                      |
|--------------------------|-----------------------------------------------------------|
| Datasource               | Select NEBULAGRAPH.                                       |
| Datasource Name          | Enter the name of the datasource.                         |
| Description              | Enter a description of the datasource.                    |
| IP/Host Name             | Enter the NebulaGraph graphd service IP.                  |
| Port                     | Enter the NebulaGraph graphd port, default `9669`.        |
| Database Name            | Enter the graph space to connect to.                      |
| Username                 | Set the username for the NebulaGraph connection.          |
| Password                 | Set the password for the NebulaGraph connection.          |
| jdbc connect parameters  | Parameter settings for the NebulaGraph connection, in JSON format. |

## Native Supported

- No, read section example in [pseudo-cluster](../installation/pseudo-cluster.md) `Download Plugins Dependencies` section to activate this datasource.
- Driver Maven dependency [org.nebula-contrib:nebula-jdbc:3.3.0](https://mvnrepository.com/artifact/org.nebula-contrib/nebula-jdbc/3.3.0)

## SQL Task Usage

The standard SQL task runs nGQL against the configured graph space. Choose the mode according to the statement:

| Statement                                                                   | SQL task mode |
|-----------------------------------------------------------------------------|---------------|
| `LOOKUP`, `GO`, `MATCH`, `FETCH`, `SUBGRAPH`, `FIND`                        | query mode    |
| DDL/DML such as `CREATE SPACE`, `INSERT VERTEX`, `UPDATE STATISTICS`        | non-query mode |

nebula-jdbc only accepts the query keywords above in `executeQuery`; any other statement must be submitted in non-query mode.

## Notes

- The graph space is part of the JDBC URL (`jdbc:nebula://host:port/graphSpace`), so it must exist before the datasource is created.
- Connection validation runs `YIELD 1` against the configured graph space.
