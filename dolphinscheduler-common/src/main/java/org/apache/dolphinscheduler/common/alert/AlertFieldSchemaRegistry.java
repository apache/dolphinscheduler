/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.dolphinscheduler.common.alert;

import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import lombok.Value;

/** Discoverable template contract, shared by variable completion and preview. */
public final class AlertFieldSchemaRegistry {

    private AlertFieldSchemaRegistry() {
    }

    @Value
    public static class FieldDefinition {

        String key;
        String label;
        String category;
        String type;
        String description;
        Object sampleValue;
    }

    public static List<FieldDefinition> getFields(AlertType alertType) {
        Map<String, Object> sample = sampleContext(alertType).toTemplateMap();
        List<FieldDefinition> fields = new ArrayList<>();
        fields.add(new FieldDefinition("uiBaseUrl", "UI base URL", "System", "string", "UI base URL",
                sample.get("uiBaseUrl")));
        fields.add(new FieldDefinition("alertTime", "Alert time", "System", "string", "Alert time",
                sample.get("alertTime")));
        fields.add(new FieldDefinition("severity", "Severity", "System", "string", "Severity", sample.get("severity")));
        fields.add(
                new FieldDefinition("ruleName", "Rule name", "System", "string", "Rule name", sample.get("ruleName")));
        fields.add(new FieldDefinition("alertType", "Alert type", "System", "string", "Alert type",
                sample.get("alertType")));
        fields.add(new FieldDefinition("projectCode", "Project code", "Workflow", "number", "Project code",
                sample.get("projectCode")));
        fields.add(new FieldDefinition("projectName", "Project name", "Workflow", "string", "Project name",
                sample.get("projectName")));
        fields.add(new FieldDefinition("owner", "Owner", "Workflow", "string", "Owner", sample.get("owner")));
        fields.add(new FieldDefinition("workflowDefinitionCode", "Workflow definition code", "Workflow", "number",
                "Workflow definition code", sample.get("workflowDefinitionCode")));
        fields.add(new FieldDefinition("workflowDefinitionName", "Workflow definition name", "Workflow", "string",
                "Workflow definition name", sample.get("workflowDefinitionName")));
        fields.add(new FieldDefinition("workflowDefinitionVersion", "Workflow definition version", "Workflow", "number",
                "Workflow definition version", sample.get("workflowDefinitionVersion")));
        fields.add(new FieldDefinition("workflowInstanceId", "Workflow instance id", "Workflow", "number",
                "Workflow instance id", sample.get("workflowInstanceId")));
        fields.add(new FieldDefinition("workflowInstanceName", "Workflow instance name", "Workflow", "string",
                "Workflow instance name", sample.get("workflowInstanceName")));
        fields.add(new FieldDefinition("workflowExecutionStatus", "Workflow execution status", "Workflow", "string",
                "Workflow execution status", sample.get("workflowExecutionStatus")));
        fields.add(new FieldDefinition("commandType", "Command type", "Workflow", "string", "Command type",
                sample.get("commandType")));
        fields.add(new FieldDefinition("modifyBy", "Modify by", "Workflow", "string", "Modify by",
                sample.get("modifyBy")));
        fields.add(
                new FieldDefinition("recovery", "Recovery", "Workflow", "string", "Recovery", sample.get("recovery")));
        fields.add(new FieldDefinition("runTimes", "Run times", "Workflow", "number", "Run times",
                sample.get("runTimes")));
        fields.add(new FieldDefinition("workflowStartTime", "Workflow start time", "Workflow", "string",
                "Workflow start time", sample.get("workflowStartTime")));
        fields.add(new FieldDefinition("workflowEndTime", "Workflow end time", "Workflow", "string",
                "Workflow end time", sample.get("workflowEndTime")));
        fields.add(new FieldDefinition("workflowHost", "Workflow host", "Workflow", "string", "Workflow host",
                sample.get("workflowHost")));
        fields.add(new FieldDefinition("event", "Event", "System", "string", "Event", sample.get("event")));
        fields.add(new FieldDefinition("warnLevel", "Warn level", "System", "string", "Warn level",
                sample.get("warnLevel")));
        fields.add(new FieldDefinition("workflowInstanceUrl", "Workflow instance URL", "Workflow", "string",
                "Workflow instance URL", sample.get("workflowInstanceUrl")));
        fields.add(new FieldDefinition("duration", "Duration (seconds)", "System", "number",
                "Elapsed task or workflow time in seconds", sample.get("duration")));
        if (alertType == null || alertType.name().startsWith("TASK_")) {
            fields.add(new FieldDefinition("taskDefinitionCode", "Task definition code", "Task", "number",
                    "Versioned task definition code, also exposed as taskCode", sample.get("taskDefinitionCode")));
            fields.add(new FieldDefinition("taskDefinitionName", "Task definition name", "Task", "string",
                    "Name of the task definition used for this execution", sample.get("taskDefinitionName")));
            fields.add(new FieldDefinition("taskDefinitionVersion", "Task definition version", "Task", "number",
                    "Task definition version recorded by the task instance", sample.get("taskDefinitionVersion")));
            fields.add(new FieldDefinition("taskDefinitionDescription", "Task definition description", "Task", "string",
                    "Description of the recorded task definition version", sample.get("taskDefinitionDescription")));
            fields.add(new FieldDefinition("taskModifyBy", "Task modified by", "Task", "string",
                    "Username of the operator of the recorded task definition version", sample.get("taskModifyBy")));
            fields.add(new FieldDefinition("taskInstanceName", "Task instance name", "Task", "string",
                    "Name of this task execution, also exposed as taskName", sample.get("taskInstanceName")));
            fields.add(new FieldDefinition("taskExecutionStatus", "Task execution status", "Task", "string",
                    "Task execution status, also exposed as taskState", sample.get("taskExecutionStatus")));
            fields.add(new FieldDefinition("taskFirstSubmitTime", "Task first submit time", "Task", "string",
                    "First submission time in the server time zone", sample.get("taskFirstSubmitTime")));
            fields.add(new FieldDefinition("taskSubmitTime", "Task submit time", "Task", "string",
                    "Submission time for this task attempt in the server time zone", sample.get("taskSubmitTime")));
            fields.add(new FieldDefinition("taskMaxRetryTimes", "Task maximum retry times", "Task", "number",
                    "Maximum number of retries configured for the task instance", sample.get("taskMaxRetryTimes")));
            fields.add(new FieldDefinition("taskRetryInterval", "Task retry interval (minutes)", "Task", "number",
                    "Interval between task retry attempts in minutes", sample.get("taskRetryInterval")));
            fields.add(new FieldDefinition("taskWorkerGroup", "Task worker group", "Task", "string",
                    "Worker group selected for this task execution", sample.get("taskWorkerGroup")));
            fields.add(new FieldDefinition("taskEnvironmentCode", "Task environment code", "Task", "number",
                    "Environment code selected for this task execution", sample.get("taskEnvironmentCode")));
            fields.add(new FieldDefinition("taskExecutorName", "Task executor name", "Task", "string",
                    "Executor username recorded on the task instance", sample.get("taskExecutorName")));
            fields.add(new FieldDefinition("taskAppLink", "Task application link", "Task", "string",
                    "External application URL recorded by the task", sample.get("taskAppLink")));
            fields.add(new FieldDefinition("taskExecutePath", "Task execution path", "Task", "string",
                    "Working directory of the task execution", sample.get("taskExecutePath")));
            fields.add(new FieldDefinition("taskPid", "Task process id", "Task", "number",
                    "Operating system process id of the running task", sample.get("taskPid")));
            fields.add(new FieldDefinition("taskDryRun", "Task dry run", "Task", "number",
                    "Dry-run flag recorded on the task instance (0 or 1)", sample.get("taskDryRun")));
            fields.add(new FieldDefinition("taskDuration", "Task duration (seconds)", "Task", "number",
                    "Task elapsed time in seconds, up to alert time if still running", sample.get("taskDuration")));
            fields.add(new FieldDefinition("taskInstanceId", "Task instance id", "Task", "number", "Task instance id",
                    sample.get("taskInstanceId")));
            fields.add(new FieldDefinition("taskCode", "Task code", "Task", "number", "Task code",
                    sample.get("taskCode")));
            fields.add(new FieldDefinition("taskName", "Task name", "Task", "string", "Task name",
                    sample.get("taskName")));
            fields.add(new FieldDefinition("taskType", "Task type", "Task", "string", "Task type",
                    sample.get("taskType")));
            fields.add(new FieldDefinition("taskState", "Task state", "Task", "string", "Task state",
                    sample.get("taskState")));
            fields.add(new FieldDefinition("retryTimes", "Retry times", "Task", "number", "Retry times",
                    sample.get("retryTimes")));
            fields.add(new FieldDefinition("taskStartTime", "Task start time", "Task", "string", "Task start time",
                    sample.get("taskStartTime")));
            fields.add(new FieldDefinition("taskEndTime", "Task end time", "Task", "string", "Task end time",
                    sample.get("taskEndTime")));
            fields.add(new FieldDefinition("taskHost", "Task host", "Task", "string", "Task host",
                    sample.get("taskHost")));
            fields.add(new FieldDefinition("taskPriority", "Task priority", "Task", "string", "Task priority",
                    sample.get("taskPriority")));
            fields.add(new FieldDefinition("logPath", "Log path", "Task", "string", "Log path", sample.get("logPath")));
            fields.add(new FieldDefinition("taskResultTitle", "Task result title", "Task", "string",
                    "SQL task result title after parameter substitution", sample.get("taskResultTitle")));
            fields.add(new FieldDefinition("taskResult", "Task result", "Task", "string", "Task result output",
                    sample.get("taskResult")));
            fields.add(new FieldDefinition("errorLogSnippet", "Error log snippet", "Task", "string",
                    "Error log snippet", sample.get("errorLogSnippet")));
            fields.add(new FieldDefinition("taskInstanceUrl", "Task instance URL", "Task", "string",
                    "Task instance URL", sample.get("taskInstanceUrl")));
        }
        return Collections.unmodifiableList(fields);
    }

    public static AlertContext sampleContext(AlertType alertType) {
        alertType = alertType == null ? AlertType.TASK_FAILURE : alertType;
        Date start = new Date(1704067200000L);
        Date end = new Date(1704067260000L);
        AlertContext context = AlertContext.builder()
                .uiBaseUrl("http://localhost:12345/dolphinscheduler/ui")
                .alertTime(end).alertType(alertType).severity(AlertSeverity.WARNING).ruleName("Example rule")
                .projectCode(100L).projectName("Example project").owner("admin")
                .workflowDefinitionCode(200L).workflowDefinitionName("Example workflow").workflowDefinitionVersion(1)
                .workflowInstanceId(300).workflowInstanceName("Example workflow instance")
                .workflowExecutionStatus(alertType == AlertType.WORKFLOW_INSTANCE_SUCCESS ? "SUCCESS" : "FAILURE")
                .commandType("START_PROCESS").modifyBy("admin").recovery("NO").runTimes(1)
                .workflowStartTime(start).workflowEndTime(end).workflowHost("localhost:5679")
                .event(alertType.name()).warnLevel("MIDDLE")
                .build();
        if (alertType.name().startsWith("TASK_")) {
            context.setTaskDefinitionCode(500L);
            context.setTaskDefinitionName("Example task definition");
            context.setTaskDefinitionVersion(2);
            context.setTaskDefinitionDescription("Runs an example shell command");
            context.setTaskModifyBy("admin");
            context.setTaskInstanceName("Example task");
            context.setTaskFirstSubmitTime(new Date(start.getTime() - 10000));
            context.setTaskSubmitTime(new Date(start.getTime() - 5000));
            context.setTaskMaxRetryTimes(3);
            context.setTaskRetryInterval(1);
            context.setTaskWorkerGroup("default");
            context.setTaskEnvironmentCode(600L);
            context.setTaskExecutorName("admin");
            context.setTaskAppLink("https://example.org/applications/400");
            context.setTaskExecutePath("/tmp/dolphinscheduler/execute/400");
            context.setTaskPid(12345);
            context.setTaskDryRun(0);
            context.setTaskInstanceId(400);
            context.setTaskCode(500L);
            context.setTaskName("Example task");
            context.setTaskType("SHELL");
            context.setTaskState(alertType == AlertType.TASK_SUCCESS || alertType == AlertType.TASK_RESULT
                    ? "SUCCESS"
                    : "FAILURE");
            context.setTaskExecutionStatus(context.getTaskState());
            context.setRetryTimes(alertType == AlertType.TASK_RETRY ? 2 : 1);
            context.setTaskResultTitle("Query result");
            context.setTaskResult("[{\"result\":\"Example task result\"}]");
            context.setTaskStartTime(start);
            context.setTaskEndTime(end);
            context.setTaskHost("localhost:1234");
            context.setTaskPriority("MEDIUM");
            context.setLogPath("/logs/example.log");
            context.setErrorLogSnippet("Example task output");
        }
        return context;
    }
}
