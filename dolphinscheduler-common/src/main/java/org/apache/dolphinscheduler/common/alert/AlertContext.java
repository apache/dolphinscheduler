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
import org.apache.dolphinscheduler.common.utils.DateUtils;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Snapshot of an alert event. Templates receive only the explicitly exported scalar values,
 * never this bean or domain objects. Times use the server's configured time zone.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AlertContext {

    private String uiBaseUrl;

    private Date alertTime;

    private AlertSeverity severity;

    private String ruleName;

    private AlertType alertType;

    private Long projectCode;

    private String projectName;

    private String owner;

    private Long workflowDefinitionCode;

    private String workflowDefinitionName;

    private Integer workflowDefinitionVersion;

    private Integer workflowInstanceId;

    private String workflowInstanceName;

    private String workflowExecutionStatus;

    private String commandType;

    private String modifyBy;

    private String recovery;

    private Integer runTimes;

    private Date workflowStartTime;

    private Date workflowEndTime;

    private String workflowHost;

    private Integer taskInstanceId;

    private Long taskCode;

    private String taskName;

    private String taskType;

    private String taskState;

    private Integer retryTimes;

    private Date taskStartTime;

    private Date taskEndTime;

    private String taskHost;

    private String taskPriority;

    private String logPath;

    private String event;

    private String warnLevel;

    private String errorLogSnippet;

    private String taskResult;
    private String taskResultTitle;

    private Long taskDefinitionCode;

    private String taskDefinitionName;

    private Integer taskDefinitionVersion;

    private String taskDefinitionDescription;

    private String taskModifyBy;

    private String taskInstanceName;

    private String taskExecutionStatus;

    private Date taskFirstSubmitTime;

    private Date taskSubmitTime;

    private Integer taskMaxRetryTimes;

    private Integer taskRetryInterval;

    private String taskWorkerGroup;

    private Long taskEnvironmentCode;

    private String taskExecutorName;

    private String taskAppLink;

    private String taskExecutePath;

    private Integer taskPid;

    private Integer taskDryRun;

    public String getWorkflowInstanceUrl() {
        if (uiBaseUrl == null || uiBaseUrl.isEmpty() || projectCode == null || workflowInstanceId == null) {
            return null;
        }
        return normalizeBaseUrl() + "/projects/" + projectCode + "/workflow/instances/" + workflowInstanceId;
    }

    /** The task list accepts workflowInstanceId and taskCode as filters. */
    public String getTaskInstanceUrl() {
        if (uiBaseUrl == null || uiBaseUrl.isEmpty() || projectCode == null
                || workflowInstanceId == null || taskCode == null) {
            return null;
        }
        return normalizeBaseUrl() + "/projects/" + projectCode + "/task/instances?workflowInstanceId="
                + workflowInstanceId + "&taskCode=" + taskCode;
    }

    private String normalizeBaseUrl() {
        int end = uiBaseUrl.length();
        while (end > 0 && uiBaseUrl.charAt(end - 1) == '/') {
            end--;
        }
        return uiBaseUrl.substring(0, end);
    }

    /** Elapsed seconds for the task, or workflow for workflow events, up to alertTime if still running. */
    public Long getDuration() {
        Date start = taskInstanceId == null ? workflowStartTime : taskStartTime;
        Date end = taskInstanceId == null ? workflowEndTime : taskEndTime;
        if (start == null || (end == null && alertTime == null)) {
            return null;
        }
        return ((end == null ? alertTime : end).getTime() - start.getTime()) / 1000;
    }

    /** Task elapsed seconds, independently of the workflow duration, up to alertTime while running. */
    public Long getTaskDuration() {
        if (taskStartTime == null || (taskEndTime == null && alertTime == null)) {
            return null;
        }
        return ((taskEndTime == null ? alertTime : taskEndTime).getTime() - taskStartTime.getTime()) / 1000;
    }

    public Map<String, Object> toTemplateMap() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("uiBaseUrl", uiBaseUrl);
        values.put("alertTime",
                alertTime == null ? null : DateUtils.dateToString(alertTime));
        values.put("severity", severity == null ? null : severity.name());
        values.put("ruleName", ruleName);
        values.put("alertType", alertType == null ? null : alertType.name());
        values.put("projectCode", projectCode);
        values.put("projectName", projectName);
        values.put("owner", owner);
        values.put("workflowDefinitionCode", workflowDefinitionCode);
        values.put("workflowDefinitionName", workflowDefinitionName);
        values.put("workflowDefinitionVersion", workflowDefinitionVersion);
        values.put("workflowInstanceId", workflowInstanceId);
        values.put("workflowInstanceName", workflowInstanceName);
        values.put("workflowExecutionStatus", workflowExecutionStatus);
        values.put("commandType", commandType);
        values.put("modifyBy", modifyBy);
        values.put("recovery", recovery);
        values.put("runTimes", runTimes);
        values.put("workflowStartTime", workflowStartTime == null ? null
                : DateUtils.dateToString(workflowStartTime));
        values.put("workflowEndTime",
                workflowEndTime == null ? null : DateUtils.dateToString(workflowEndTime));
        values.put("workflowHost", workflowHost);
        values.put("taskInstanceId", taskInstanceId);
        values.put("taskCode", taskCode);
        values.put("taskName", taskName);
        values.put("taskType", taskType);
        values.put("taskState", taskState);
        values.put("retryTimes", retryTimes);
        values.put("taskStartTime",
                taskStartTime == null ? null : DateUtils.dateToString(taskStartTime));
        values.put("taskEndTime",
                taskEndTime == null ? null : DateUtils.dateToString(taskEndTime));
        values.put("taskHost", taskHost);
        values.put("taskPriority", taskPriority);
        values.put("logPath", logPath);
        values.put("event", event);
        values.put("warnLevel", warnLevel);
        values.put("errorLogSnippet", errorLogSnippet);
        values.put("taskResult", taskResult);
        values.put("taskResultTitle", taskResultTitle);
        values.put("taskDefinitionCode", taskDefinitionCode);
        values.put("taskDefinitionName", taskDefinitionName);
        values.put("taskDefinitionVersion", taskDefinitionVersion);
        values.put("taskDefinitionDescription", taskDefinitionDescription);
        values.put("taskModifyBy", taskModifyBy);
        values.put("taskInstanceName", taskInstanceName);
        values.put("taskExecutionStatus", taskExecutionStatus);
        values.put("taskFirstSubmitTime",
                taskFirstSubmitTime == null ? null : DateUtils.dateToString(taskFirstSubmitTime));
        values.put("taskSubmitTime", taskSubmitTime == null ? null : DateUtils.dateToString(taskSubmitTime));
        values.put("taskMaxRetryTimes", taskMaxRetryTimes);
        values.put("taskRetryInterval", taskRetryInterval);
        values.put("taskWorkerGroup", taskWorkerGroup);
        values.put("taskEnvironmentCode", taskEnvironmentCode);
        values.put("taskExecutorName", taskExecutorName);
        values.put("taskAppLink", taskAppLink);
        values.put("taskExecutePath", taskExecutePath);
        values.put("taskPid", taskPid);
        values.put("taskDryRun", taskDryRun);
        values.put("taskDuration", getTaskDuration());
        values.put("workflowInstanceUrl", getWorkflowInstanceUrl());
        values.put("taskInstanceUrl", getTaskInstanceUrl());
        values.put("duration", getDuration());
        return values;
    }
}
