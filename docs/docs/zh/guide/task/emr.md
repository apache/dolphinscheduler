# Amazon EMR

## 综述

Amazon EMR 任务类型，用于在AWS上操作EMR集群并执行计算任务。
后台使用 [aws-java-sdk](https://aws.amazon.com/cn/sdk-for-java/) 将JSON参数转换为任务对象，提交到AWS，目前支持两种程序类型：

* `RUN_JOB_FLOW` 使用 [API_RunJobFlow](https://docs.aws.amazon.com/emr/latest/APIReference/API_RunJobFlow.html#API_RunJobFlow_Examples) 提交 [RunJobFlowRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/RunJobFlowRequest.html) 对象
* `ADD_JOB_FLOW_STEPS` 使用 [API_AddJobFlowSteps](https://docs.aws.amazon.com/emr/latest/APIReference/API_AddJobFlowSteps.html#API_AddJobFlowSteps_Examples) 提交 [AddJobFlowStepsRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/AddJobFlowStepsRequest.html) 对象

## 前置条件

- 在每个可能执行任务的 Worker 上配置 `aws.emr`，参见 [AWS 认证配置](../../architecture/configuration.md#aws-认证配置)。Amazon EMR on EC2 使用该配置指定的凭证提供器。此任务类型不使用 SDK 默认凭证链，包括标准 AWS 凭证环境变量和 `~/.aws/credentials`。
- 使用 `ADD_JOB_FLOW_STEPS` 时，填写配置区域内可接收步骤的集群的 `JobFlowId`。Worker 身份需要 `elasticmapreduce:AddJobFlowSteps` 提交步骤、`elasticmapreduce:DescribeStep` 查询状态，以及 `elasticmapreduce:CancelSteps` 取消步骤。如果目标集群要求每个步骤都指定运行时角色，还需在 `stepsDefineJson` 中设置 `ExecutionRoleArn`，并确保 Worker 身份的 `elasticmapreduce:AddJobFlowSteps` 权限策略在 `Resource` 中指定集群 ARN（或 `*`），同时通过 `elasticmapreduce:ExecutionRoleArn` 条件（如 `ArnEquals` 或 `ArnLike`）允许该执行角色。
- 使用 `RUN_JOB_FLOW` 时，Worker 身份需要 `elasticmapreduce:RunJobFlow` 创建集群、`elasticmapreduce:DescribeCluster` 查询状态，以及 `elasticmapreduce:TerminateJobFlows` 终止集群。如果 `jobFlowDefineJson` 传入 `ServiceRole`、`JobFlowRole` 或 `AutoScalingRole`（用于实例组自动扩缩容），还需检查对相应角色的 `iam:PassRole` 权限。如果 `jobFlowDefineJson` 包含 `Tags`，Worker 身份还需要 `elasticmapreduce:AddTags` 权限。在尚未存在 `AWSServiceRoleForEMRCleanup` 角色的 AWS 账户中首次启动集群时，Worker 身份还需要 `iam:CreateServiceLinkedRole` 权限（或提前创建该服务关联角色）。Worker 身份用于签名，EMR 服务和集群实例分别使用请求中的 `ServiceRole`、`JobFlowRole` 和 `AutoScalingRole`。

如使用 Serverless 任务类型，请参见 [Amazon EMR Serverless](https://github.com/apache/dolphinscheduler/blob/dev/docs/docs/zh/guide/task/emr-serverless.md)。

## 任务参数

- 默认参数说明请参考[DolphinScheduler任务参数附录](appendix.md)`默认任务参数`一栏。

|     **任务参数**      |                                                                                                                                                          **描述**                                                                                                                                                          |
|-------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| 程序类型              | 选择程序类型，如果是`RUN_JOB_FLOW`，则需要填写`jobFlowDefineJson`，如果是`ADD_JOB_FLOW_STEPS`，则需要填写`stepsDefineJson`                                                                                                                                                                                                                         |
| jobFlowDefineJson | [RunJobFlowRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/RunJobFlowRequest.html) 对象对应的JSON，详细JSON定义参见 [API_RunJobFlow_Examples](https://docs.aws.amazon.com/emr/latest/APIReference/API_RunJobFlow.html#API_RunJobFlow_Examples)                          |
| stepsDefineJson   | [AddJobFlowStepsRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/AddJobFlowStepsRequest.html) 对象对应的JSON，详细JSON定义参见 [API_AddJobFlowSteps_Examples](https://docs.aws.amazon.com/emr/latest/APIReference/API_AddJobFlowSteps.html#API_AddJobFlowSteps_Examples) |

## 任务样例

### 创建EMR集群并运行Steps

该样例展示了如何创建`RUN_JOB_FLOW`类型`EMR`任务节点，以执行`SparkPi`为例，该任务会创建一个`EMR`集群，并且执行`SparkPi`示例程序。
![RUN_JOB_FLOW](../../../../img/tasks/demo/emr_run_job_flow.png)

jobFlowDefineJson 参数样例

```json
{
  "Name": "SparkPi",
  "ReleaseLabel": "emr-5.34.0",
  "Applications": [
    {
      "Name": "Spark"
    }
  ],
  "Instances": {
    "InstanceGroups": [
      {
        "Name": "Primary node",
        "InstanceRole": "MASTER",
        "InstanceType": "m4.xlarge",
        "InstanceCount": 1
      }
    ],
    "KeepJobFlowAliveWhenNoSteps": false,
    "TerminationProtected": false
  },
  "Steps": [
    {
      "Name": "calculate_pi",
      "ActionOnFailure": "CONTINUE",
      "HadoopJarStep": {
        "Jar": "command-runner.jar",
        "Args": [
          "/usr/lib/spark/bin/run-example",
          "SparkPi",
          "15"
        ]
      }
    }
  ],
  "JobFlowRole": "EMR_EC2_DefaultRole",
  "ServiceRole": "EMR_DefaultRole"
}
```

### 向运行中的EMR集群添加Step

该样例展示了如何创建`ADD_JOB_FLOW_STEPS`类型`EMR`任务节点，以执行`SparkPi`为例，该任务会向运行中的`EMR`集群添加一个`SparkPi`示例程序。
![ADD_JOB_FLOW_STEPS](../../../../img/tasks/demo/emr_add_job_flow_steps.png)
![JobFlowId](../../../../img/tasks/demo/emr_jobFlowId.png)

stepsDefineJson 参数样例

```json
{
  "JobFlowId": "j-3V628TKAERHP8",
  "Steps": [
    {
      "Name": "calculate_pi",
      "ActionOnFailure": "CONTINUE",
      "HadoopJarStep": {
        "Jar": "command-runner.jar",
        "Args": [
          "/usr/lib/spark/bin/run-example",
          "SparkPi",
          "15"
        ]
      }
    }
  ]
}
```

## 故障排查

如果 `AddJobFlowSteps` 返回 `UnrecognizedClientException: The security token included in the request is invalid`，请检查用于请求签名的凭证。

1. 找到实际执行任务的 Worker，在任务日志中定位首条 AWS 错误，记录 API、错误码和 AWS 请求 ID。如果后续 `CancelSteps` 调用也失败，先排查最初的提交错误。
2. 核对该 Worker 上生效的 `aws.emr` 配置及其覆盖项。使用静态凭证时，检查访问密钥 ID 和私有访问密钥是否匹配、密钥是否仍处于启用状态，以及是否误用了需要会话令牌的临时凭证。使用 EC2 实例角色时，检查实例配置文件的关联情况，以及 Worker 能否访问实例元数据服务。
3. 确认凭证有效后，核对 AWS 账户、区域、端点和 `JobFlowId`。如果用 `aws sts get-caller-identity` 检查账户和调用者，请确保 CLI 和 Worker 使用同一身份。
4. 如果 AWS 返回 `AccessDenied`，按前置条件中列出的操作检查 Worker 身份的权限。对于 `ADD_JOB_FLOW_STEPS`，若集群要求步骤运行时角色，请确认已在 `stepsDefineJson` 中设置 `ExecutionRoleArn`，并检查 Worker 身份的 `elasticmapreduce:AddJobFlowSteps` 策略是否在 `Resource` 中包含目标集群 ARN（或 `*`）且通过 `elasticmapreduce:ExecutionRoleArn` 条件允许该角色。对于 `RUN_JOB_FLOW`，如果使用实例组自动扩缩容并传入了 `AutoScalingRole`，还需检查对该角色的 `iam:PassRole` 权限；如果 `jobFlowDefineJson` 包含 `Tags`，还需检查 `elasticmapreduce:AddTags` 权限；首次启动集群时，还需确认账户中是否已存在 `AWSServiceRoleForEMRCleanup` 角色，或 Worker 身份是否具备 `iam:CreateServiceLinkedRole` 权限。

DolphinScheduler 3.2.2 的 Amazon EMR 任务使用 `common.properties` 中的 `resource.aws.access.key.id`、`resource.aws.secret.access.key` 和 `resource.aws.region`。

## 注意事项：

- EMR 任务类型的故障转移尚未实现。目前，DolphinScheduler 仅支持对 yarn task type 进行故障转移。其他任务类型，如 EMR 任务、k8s 任务尚未准备好。
- `stepsDefineJson` 一个任务定义仅支持关联单个step，这样可以更好的保证任务状态的可靠性。

