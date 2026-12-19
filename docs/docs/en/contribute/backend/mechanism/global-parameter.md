# Global Parameter development document

After the user defines the parameter with the direction OUT, it is saved in the localParam of the task.

## Usage of parameters

Getting the direct predecessor node `preTasks` of the current `taskInstance` to be created from the DAG, get the `varPool` of `preTasks`, merge this varPool (List) into one `varPool`, and in the merging process, if parameters with the same parameter name are found, they will be handled according to the following logics:

* If all the values are null, the merged value is null
* If one and only one value is non-null, then the merged value is the non-null value
* If all the values are not null, it would be the earliest value of the endtime of taskInstance taken by VarPool.

The direction of all the merged properties is updated to IN during the merge process.

The result of the merge is saved in taskInstance.varPool.

The worker receives and parses the varPool into the format of `Map<String,Property>`, where the key of the map is property.prop, which is the parameter name.

When the processor processes the parameters, it will merge the varPool and localParam and globalParam parameters, and if there are parameters with duplicate names during the merging process, they will be replaced according to the following priorities, with the higher priority being retained and the lower priority being replaced:

* globalParam: high
* varPool: middle
* localParam: low

The parameters are replaced with the corresponding values using regular expressions compared to ${parameter name} before the node content is executed.

## Parameter setting

Currently, only SQL and SHELL nodes are supported to get parameters.

Get the parameter with direction OUT from localParam, and do the following way according to the type of different nodes.

### SQL node

For queries, each OUT parameter name must match a result column label. A missing label fails the task even when the query returns no rows.

* A `LIST` parameter collects the column values as a JSON array of strings. Zero rows produce `[]`, one empty string produces `[""]`, and one literal `[]` produces `["[]"]`.
* A non-`LIST` parameter takes the value from exactly one row. Zero or multiple rows cause a `TaskException`.
* In downstream SQL, an empty list expands to SQL `NULL` without a JDBC bind. `WHERE code IN (${codes})` then selects no rows. SQL null semantics also apply to `NOT IN (NULL)`, which excludes all rows in a `WHERE` clause.

For non-query statements, the first OUT parameter receives the update count of the last main statement. Result column validation does not apply.

### SHELL node

The result of the processor execution is returned as `Map<String,String>`.

The user needs to define `${setValue(key=value)}` in the output when defining the shell script.

Remove `${setValue()}` when processing parameters, split by "=", with the 0th being the key and the 1st being the value.

Similarly match the OUT parameter name and key defined by the user when defining the task, and use value as the value of that parameter.

Return parameter processing

* The result of acquired Processor is String.
* Determine whether the processor is empty or not, and exit if it is empty.
* Determine whether the localParam is empty or not, and exit if it is empty.
* Get the parameter of localParam which is OUT, and exit if it is empty.
* Format String as per appeal format (`List<Map<String,String>>` for SQL, `Map<String,String>>` for shell).

Assign the parameters with matching values to varPool (List, which contains the original IN's parameters)

* Format the varPool as json and pass it to master.
* The parameters that are OUT would be written into the localParam after the master has received the varPool.

