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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class AlertContextTest {

    @Test
    void baseUrlNormalizesAllTrailingSlashShapesLinearly() {
        for (String base : new String[]{"https://example.test", "https://example.test/", "https://example.test////",
                "/", "////"}) {
            AlertContext context = AlertContext.builder().uiBaseUrl(base).projectCode(1L).workflowInstanceId(2).build();
            Assertions.assertEquals((base.startsWith("https") ? "https://example.test" : "")
                    + "/projects/1/workflow/instances/2", context.getWorkflowInstanceUrl());
        }
    }

    @Test
    void buildsUrlsUsingExistingUiRoutesAndNormalizesSlashes() {
        AlertContext context = AlertContext.builder().uiBaseUrl("https://ds.example/ui///")
                .projectCode(11L).workflowInstanceId(22).taskCode(33L).taskInstanceId(44).build();
        Assertions.assertEquals("https://ds.example/ui/projects/11/workflow/instances/22",
                context.getWorkflowInstanceUrl());
        Assertions.assertEquals("https://ds.example/ui/projects/11/task/instances?workflowInstanceId=22&taskCode=33",
                context.getTaskInstanceUrl());
        context.setUiBaseUrl("https://ds.example/ui");
        Assertions.assertEquals("https://ds.example/ui/projects/11/workflow/instances/22",
                context.getWorkflowInstanceUrl());
    }

    @Test
    void omitsUnavailableLinks() {
        AlertContext context = new AlertContext();
        Assertions.assertNull(context.getWorkflowInstanceUrl());
        Assertions.assertNull(context.getTaskInstanceUrl());
        context.setUiBaseUrl("");
        context.setProjectCode(1L);
        context.setWorkflowInstanceId(2);
        Assertions.assertNull(context.getWorkflowInstanceUrl());
        context.setUiBaseUrl("https://ds.example");
        Assertions.assertNotNull(context.getWorkflowInstanceUrl());
        Assertions.assertNull(context.getTaskInstanceUrl());
    }

    @Test
    void computesWorkflowAndTaskDurationsInSeconds() {
        AlertContext context = AlertContext.builder().workflowStartTime(new Date(1000))
                .workflowEndTime(new Date(61000)).alertTime(new Date(91000)).build();
        Assertions.assertEquals(60L, context.getDuration());
        context.setWorkflowEndTime(null);
        Assertions.assertEquals(90L, context.getDuration());
        context.setTaskInstanceId(1);
        Assertions.assertNull(context.getDuration());
        context.setTaskStartTime(new Date(10000));
        context.setTaskEndTime(new Date(30000));
        Assertions.assertEquals(20L, context.getDuration());
        context.setTaskEndTime(null);
        Assertions.assertEquals(81L, context.getDuration());
        context.setAlertTime(null);
        Assertions.assertNull(context.getDuration());
    }

    @Test
    void exportsTaskDefinitionAndInstanceParametersAsScalars() {
        Date submitted = new Date(1000);
        Date firstSubmitted = new Date(0);
        AlertContext context = AlertContext.builder().taskDefinitionCode(50L).taskDefinitionName("Definition")
                .taskDefinitionVersion(3).taskDefinitionDescription("Description").taskModifyBy("editor")
                .taskInstanceName("Instance").taskExecutionStatus("RUNNING_EXECUTION")
                .taskFirstSubmitTime(firstSubmitted).taskSubmitTime(submitted).taskMaxRetryTimes(4)
                .taskRetryInterval(2).taskWorkerGroup("batch").taskEnvironmentCode(600L)
                .taskExecutorName("runner").taskAppLink("https://example.org/app/1")
                .taskExecutePath("/work/task/1").taskPid(1234).taskDryRun(1)
                .taskStartTime(new Date(2000)).taskEndTime(new Date(17000)).build();
        Map<String, Object> expected = new LinkedHashMap<>();
        expected.put("taskDefinitionCode", 50L);
        expected.put("taskDefinitionName", "Definition");
        expected.put("taskDefinitionVersion", 3);
        expected.put("taskDefinitionDescription", "Description");
        expected.put("taskModifyBy", "editor");
        expected.put("taskInstanceName", "Instance");
        expected.put("taskExecutionStatus", "RUNNING_EXECUTION");
        expected.put("taskFirstSubmitTime", DateUtils.dateToString(firstSubmitted));
        expected.put("taskSubmitTime", DateUtils.dateToString(submitted));
        expected.put("taskMaxRetryTimes", 4);
        expected.put("taskRetryInterval", 2);
        expected.put("taskWorkerGroup", "batch");
        expected.put("taskEnvironmentCode", 600L);
        expected.put("taskExecutorName", "runner");
        expected.put("taskAppLink", "https://example.org/app/1");
        expected.put("taskExecutePath", "/work/task/1");
        expected.put("taskPid", 1234);
        expected.put("taskDryRun", 1);
        expected.put("taskDuration", 15L);
        context.setTaskResultTitle("Report {{literal}}");
        expected.put("taskResultTitle", "Report {{literal}}");
        Map<String, Object> values = context.toTemplateMap();
        expected.forEach((key, value) -> Assertions.assertEquals(value, values.get(key), key));
        Assertions.assertTrue(values.values().stream().allMatch(value -> value == null
                || value instanceof String || value instanceof Number || value instanceof Boolean));
    }

    @Test
    void taskDurationUsesTaskTimesWithoutChangingLegacyWorkflowDuration() {
        AlertContext context = AlertContext.builder().workflowStartTime(new Date(0))
                .workflowEndTime(new Date(90000)).alertTime(new Date(80000)).build();
        Assertions.assertNull(context.getTaskDuration());
        Assertions.assertEquals(90L, context.getDuration());
        context.setTaskStartTime(new Date(10000));
        Assertions.assertEquals(70L, context.getTaskDuration());
        context.setTaskEndTime(new Date(30999));
        Assertions.assertEquals(20L, context.getTaskDuration());
        Assertions.assertEquals(90L, context.getDuration());
        context.setTaskEndTime(null);
        context.setAlertTime(null);
        Assertions.assertNull(context.getTaskDuration());
    }

    @Test
    void exportsOnlyScalarsAndFormattedDatesWithoutBeanAccess() {
        AlertContext context = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_FAILURE);
        Map<String, Object> values = context.toTemplateMap();
        Assertions.assertEquals("WARNING", values.get("severity"));
        Assertions.assertEquals("TASK_FAILURE", values.get("alertType"));
        Assertions.assertEquals(60L, values.get("duration"));
        Assertions.assertTrue(values.get("workflowStartTime") instanceof String);
        values.values().forEach(value -> Assertions.assertTrue(value == null || value instanceof String
                || value instanceof Number || value instanceof Boolean, "Unsafe template value: " + value));
        Assertions.assertFalse(values.containsKey("class"));
        context.setSeverity(AlertSeverity.CRITICAL);
        context.setTaskName("changed");
        Assertions.assertEquals("WARNING", values.get("severity"));
        Assertions.assertEquals("Example task", values.get("taskName"));
    }

    @Test
    void emptyContextStillExposesTheCompleteContract() {
        Map<String, Object> values = new AlertContext().toTemplateMap();
        Assertions.assertTrue(values.containsKey("duration"));
        Assertions.assertTrue(values.containsKey("errorLogSnippet"));
        Assertions.assertTrue(values.values().stream().allMatch(value -> value == null));
    }
}
