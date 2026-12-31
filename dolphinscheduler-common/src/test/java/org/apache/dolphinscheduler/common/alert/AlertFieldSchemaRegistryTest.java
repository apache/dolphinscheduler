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

import org.apache.dolphinscheduler.common.enums.AlertType;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class AlertFieldSchemaRegistryTest {

    @Test
    void sqlMockResultIsTabularJsonForAttachmentTestSend() {
        String result = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT).getTaskResult();
        Assertions.assertEquals("Example task result",
                org.apache.dolphinscheduler.common.utils.JSONUtils.parseArray(result)
                        .get(0).get("result").asText());
    }

    @Test
    void everyAlertTypeHasConsistentDiscoverableFieldsAndSample() {
        for (AlertType alertType : AlertType.values()) {
            List<AlertFieldSchemaRegistry.FieldDefinition> fields = AlertFieldSchemaRegistry.getFields(alertType);
            Map<String, Object> sample = AlertFieldSchemaRegistry.sampleContext(alertType).toTemplateMap();
            Set<String> keys = new HashSet<>();
            for (AlertFieldSchemaRegistry.FieldDefinition field : fields) {
                Assertions.assertTrue(keys.add(field.getKey()), field.getKey());
                Assertions.assertFalse(field.getLabel().isEmpty());
                Assertions.assertFalse(field.getCategory().isEmpty());
                Assertions.assertFalse(field.getDescription().isEmpty());
                Assertions.assertTrue(sample.containsKey(field.getKey()), field.getKey());
                Assertions.assertEquals(sample.get(field.getKey()), field.getSampleValue());
                Assertions.assertNotNull(field.getSampleValue(), field.getKey());
            }
            Assertions.assertTrue(keys.contains("uiBaseUrl"));
            Assertions.assertTrue(keys.contains("workflowInstanceUrl"));
            Assertions.assertTrue(keys.contains("duration"));
            Assertions.assertEquals(alertType.name().startsWith("TASK_"), keys.contains("taskInstanceId"));
            Assertions.assertEquals(alertType.name().startsWith("TASK_"), keys.contains("taskInstanceUrl"));
        }

    }

    @Test
    void taskSchemaCoversEveryExportedContextVariable() {
        Set<String> keys = AlertFieldSchemaRegistry.getFields(AlertType.TASK_FAILURE).stream()
                .map(AlertFieldSchemaRegistry.FieldDefinition::getKey).collect(Collectors.toSet());
        Assertions.assertEquals(new AlertContext().toTemplateMap().keySet(), keys);
    }

    @Test
    void genericTemplatesExposeEveryCategoryAndTaskAliasesHaveSamples() {
        List<AlertFieldSchemaRegistry.FieldDefinition> fields = AlertFieldSchemaRegistry.getFields(null);
        Set<String> keys = fields.stream().map(AlertFieldSchemaRegistry.FieldDefinition::getKey)
                .collect(Collectors.toSet());
        Assertions.assertEquals(new AlertContext().toTemplateMap().keySet(), keys);
        Set<String> categories = fields.stream().map(AlertFieldSchemaRegistry.FieldDefinition::getCategory)
                .collect(Collectors.toSet());
        Assertions.assertEquals(new HashSet<>(java.util.Arrays.asList("System", "Workflow", "Task")), categories);
        fields.forEach(field -> Assertions.assertNotNull(field.getSampleValue(), field.getKey()));

        for (AlertType type : AlertType.values()) {
            if (!type.name().startsWith("TASK_")) {
                continue;
            }
            AlertContext sample = AlertFieldSchemaRegistry.sampleContext(type);
            Assertions.assertEquals(sample.getTaskCode(), sample.getTaskDefinitionCode());
            Assertions.assertEquals(sample.getTaskName(), sample.getTaskInstanceName());
            Assertions.assertEquals(sample.getTaskState(), sample.getTaskExecutionStatus());
            Assertions.assertEquals(60L, sample.getTaskDuration());
            for (AlertFieldSchemaRegistry.FieldDefinition field : AlertFieldSchemaRegistry.getFields(type)) {
                if (field.getKey().startsWith("task") && !field.getKey().equals("taskCode")) {
                    Assertions.assertEquals("Task", field.getCategory(), field.getKey());
                    Assertions.assertTrue(field.getType().equals("number") || field.getType().equals("string"));
                }
            }
        }
    }

    @Test
    void schemasAreImmutableAndSamplesAreIndependent() {
        Assertions.assertThrows(UnsupportedOperationException.class,
                () -> AlertFieldSchemaRegistry.getFields(AlertType.TASK_SUCCESS).clear());
        AlertContext first = AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_SUCCESS);
        first.setTaskName("modified");
        Assertions.assertEquals("Example task",
                AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_SUCCESS).getTaskName());

    }
}
