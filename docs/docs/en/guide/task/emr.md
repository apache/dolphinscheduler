# Amazon EMR

## Overview

Amazon EMR task type, for operation EMR clusters on AWS and running computing tasks.
Using [aws-java-sdk](https://aws.amazon.com/cn/sdk-for-java/) in the background code, to transfer JSON parameters to task object and submit to AWS, Two program types are currently supported:

* `RUN_JOB_FLOW` Using [API_RunJobFlow](https://docs.aws.amazon.com/emr/latest/APIReference/API_RunJobFlow.html#API_RunJobFlow_Examples) submit [RunJobFlowRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/RunJobFlowRequest.html) object
* `ADD_JOB_FLOW_STEPS` Using [API_AddJobFlowSteps](https://docs.aws.amazon.com/emr/latest/APIReference/API_AddJobFlowSteps.html#API_AddJobFlowSteps_Examples) submit [AddJobFlowStepsRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/AddJobFlowStepsRequest.html) object

## Prerequisites

- Configure `aws.emr` on every Worker that can run the task. See [AWS Authentication](../../architecture/configuration.md#aws-authentication). Amazon EMR on EC2 uses the provider selected in that configuration. The SDK default credential chain, including standard AWS credential environment variables and `~/.aws/credentials`, is unavailable to this task type.
- For `ADD_JOB_FLOW_STEPS`, use the `JobFlowId` of a cluster in the configured Region that can accept steps. The Worker identity needs `elasticmapreduce:AddJobFlowSteps` to submit a step, `elasticmapreduce:DescribeStep` to track it, and `elasticmapreduce:CancelSteps` to cancel it. On clusters that require a runtime role for every step, set `ExecutionRoleArn` in `stepsDefineJson` and ensure the Worker identity’s `elasticmapreduce:AddJobFlowSteps` policy targets the cluster ARN (or `*`) in `Resource` and allows that execution role via the `elasticmapreduce:ExecutionRoleArn` condition (for example, `ArnEquals` or `ArnLike`).
- For `RUN_JOB_FLOW`, the Worker identity needs `elasticmapreduce:RunJobFlow` to create the cluster, `elasticmapreduce:DescribeCluster` to track it, and `elasticmapreduce:TerminateJobFlows` to terminate it. When passing `ServiceRole`, `JobFlowRole`, or `AutoScalingRole` (for instance-group automatic scaling) in `jobFlowDefineJson`, check `iam:PassRole` for those roles. If `jobFlowDefineJson` includes `Tags`, the Worker identity also needs `elasticmapreduce:AddTags`. On a first launch in an account where `AWSServiceRoleForEMRCleanup` does not yet exist, the Worker identity also needs `iam:CreateServiceLinkedRole` (or the role must be created beforehand). The Worker identity signs the request, while `ServiceRole`, `JobFlowRole`, and `AutoScalingRole` are used by EMR and the cluster instances.

For the serverless task type, see [Amazon EMR Serverless](https://github.com/apache/dolphinscheduler/blob/dev/docs/docs/en/guide/task/emr-serverless.md).

## Create Task

* Click `Project Management -> Project Name -> Workflow Definition`, click the `Create Workflow` button to enter the DAG editing page.
* Drag `AmazonEMR` task from the toolbar to the artboard to complete the creation.

## Task Parameters

- Please refer to [DolphinScheduler Task Parameters Appendix](appendix.md) `Default Task Parameters` section for default parameters.

|   **Parameter**   |                                                                                                                                                                       **Description**                                                                                                                                                                       |
|-------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Program Type      | Select the program type. If it is `RUN_JOB_FLOW`, you need to fill in `jobFlowDefineJson`, if it is `ADD_JOB_FLOW_STEPS`, you need to fill in `stepsDefineJson`.                                                                                                                                                                                            |
| jobFlowDefineJson | JSON corresponding to the [RunJobFlowRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/RunJobFlowRequest.html) object, for details refer to [API_RunJobFlow_Examples](https://docs.aws.amazon.com/emr/latest/APIReference/API_RunJobFlow.html#API_RunJobFlow_Examples).                          |
| stepsDefineJson   | JSON corresponding to the [AddJobFlowStepsRequest](https://docs.aws.amazon.com/AWSJavaSDK/latest/javadoc/com/amazonaws/services/elasticmapreduce/model/AddJobFlowStepsRequest.html) object, for details refer to [API_AddJobFlowSteps_Examples](https://docs.aws.amazon.com/emr/latest/APIReference/API_AddJobFlowSteps.html#API_AddJobFlowSteps_Examples). |

## Task Example

### Create an EMR cluster and run Steps

This example shows how to create an `EMR` task node of type `RUN_JOB_FLOW`. Taking the execution of `SparkPi` as an example, the task will create an `EMR` cluster and execute the `SparkPi` sample program.
![RUN_JOB_FLOW](../../../../img/tasks/demo/emr_run_job_flow.png)

jobFlowDefineJson example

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

### Add a Step to a Running EMR Cluster

This example shows how to create an `EMR` task node of type `ADD_JOB_FLOW_STEPS`. Taking the execution of `SparkPi` as an example, the task will add a `SparkPi` sample program to the running `EMR` cluster.
![ADD_JOB_FLOW_STEPS](../../../../img/tasks/demo/emr_add_job_flow_steps.png)
![JobFlowId](../../../../img/tasks/demo/emr_jobFlowId.png)

stepsDefineJson example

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

## Troubleshooting

If `AddJobFlowSteps` fails with `UnrecognizedClientException: The security token included in the request is invalid`, check the credentials used to sign the request:

1. Find the Worker that ran the task and locate the first AWS error in its task log. Record the API, error code, and AWS request ID. If a later `CancelSteps` call also fails, start with the original submission error.
2. Verify the effective `aws.emr` configuration on that Worker, including any overrides. For static credentials, check that the access key ID and secret access key match, that the key is still active, and that the credentials do not require a session token. For an EC2 instance role, verify the attached instance profile and access to the instance metadata service.
3. Once the credentials are valid, confirm the AWS account, Region, endpoint, and `JobFlowId`. If you use `aws sts get-caller-identity` to check the account and caller, make sure the CLI uses the same identity as the Worker.
4. If AWS returns `AccessDenied`, check the Worker identity’s permissions for the operation listed in the prerequisites. For `ADD_JOB_FLOW_STEPS` on a cluster that requires step runtime roles, verify that `ExecutionRoleArn` is set in `stepsDefineJson` and that the Worker identity’s `elasticmapreduce:AddJobFlowSteps` policy allows the target cluster ARN (or `*`) in `Resource` and permits that role via the `elasticmapreduce:ExecutionRoleArn` condition. For `RUN_JOB_FLOW`, also check `iam:PassRole` for `AutoScalingRole` when using instance-group automatic scaling, check `elasticmapreduce:AddTags` when `jobFlowDefineJson` includes `Tags`, and check whether `AWSServiceRoleForEMRCleanup` exists or the Worker identity has `iam:CreateServiceLinkedRole` on a first launch.

DolphinScheduler 3.2.2 uses `resource.aws.access.key.id`, `resource.aws.secret.access.key`, and `resource.aws.region` in `common.properties` for the Amazon EMR task.

## Notice

- Failover on EMR Task type has not been implemented. In this time, DolphinScheduler only supports failover on yarn task type . Other task type, such as EMR task, k8s task not ready yet.
- `stepsDefineJson` A task definition only supports the association of a single step, which can better ensure the reliability of the task state.

