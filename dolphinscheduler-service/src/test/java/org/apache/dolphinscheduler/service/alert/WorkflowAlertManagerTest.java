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

package org.apache.dolphinscheduler.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.plugin.task.api.model.TaskAlertInfo;

import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;

class WorkflowAlertManagerTest {

    @Test
    void taskResultsUseRulesEvenWithoutLegacyInlineGroup() {
        AlertContextBuilder builder = mock(AlertContextBuilder.class);
        AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
        WorkflowAlertManager manager = new WorkflowAlertManager(builder, evaluator);
        WorkflowInstance workflow = new WorkflowInstance();
        TaskInstance task = new TaskInstance();
        when(builder.build(AlertType.TASK_RESULT, workflow, task))
                .thenReturn(AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT));
        TaskAlertInfo result = new TaskAlertInfo();
        result.setContent("[{\"result\":\"ok\"}]");
        manager.sendTaskResultAlert(workflow, task, result);
        ArgumentCaptor<AlertTriggerEvent> event = ArgumentCaptor.forClass(AlertTriggerEvent.class);
        verify(evaluator).fire(event.capture());
        assertEquals(AlertType.TASK_RESULT, event.getValue().getAlertType());
        assertEquals(result.getContent(), event.getValue().getContext().get("taskResult"));
    }

    @Test
    void legacySqlRoutingIsUsedOnlyWhenNoRuleMatches() {
        AlertContextBuilder builder = mock(AlertContextBuilder.class);
        AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
        WorkflowAlertManager manager = new WorkflowAlertManager(builder, evaluator);
        WorkflowInstance workflow = new WorkflowInstance();
        TaskInstance task = new TaskInstance();
        when(builder.build(AlertType.TASK_RESULT, workflow, task))
                .thenReturn(AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT));
        TaskAlertInfo result = new TaskAlertInfo();
        result.setAlertGroupId(99);
        result.setTitle("Legacy query");
        result.setContent("[]");
        when(evaluator.fire(ArgumentMatchers.any())).thenReturn(Collections.emptyList());
        manager.sendTaskResultAlert(workflow, task, result);
        verify(evaluator).fireLegacyTaskResult(ArgumentMatchers.any(), ArgumentMatchers.eq(99),
                ArgumentMatchers.eq("Legacy query"));
    }

    @Test
    void matchingTaskResultRuleSuppressesDeprecatedInlineDelivery() {
        AlertContextBuilder builder = mock(AlertContextBuilder.class);
        AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
        WorkflowAlertManager manager = new WorkflowAlertManager(builder, evaluator);
        WorkflowInstance workflow = new WorkflowInstance();
        TaskInstance task = new TaskInstance();
        when(builder.build(AlertType.TASK_RESULT, workflow, task))
                .thenReturn(AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT));
        TaskAlertInfo result = new TaskAlertInfo();
        result.setAlertGroupId(99);
        result.setTitle("Legacy query");
        result.setContent("[]");
        when(evaluator.fire(ArgumentMatchers.any())).thenReturn(Collections.singletonList(
                Alert.builder().alertGroupId(2).build()));
        manager.sendTaskResultAlert(workflow, task, result);
        Mockito.verify(evaluator, Mockito.never()).fireLegacyTaskResult(
                ArgumentMatchers.any(), ArgumentMatchers.anyInt(),
                ArgumentMatchers.any());
    }

    @Test
    void absentTaskResultDoesNotEmitAndRetryUsesUpcomingAttempt() {
        AlertContextBuilder builder = mock(AlertContextBuilder.class);
        AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
        WorkflowAlertManager manager = new WorkflowAlertManager(builder, evaluator);
        WorkflowInstance workflow = new WorkflowInstance();
        TaskInstance task = new TaskInstance();
        task.setRetryTimes(1);
        manager.sendTaskResultAlert(workflow, task, null);
        verifyNoInteractions(evaluator);
        when(builder.build(AlertType.TASK_RETRY, workflow, task))
                .thenReturn(AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RETRY));
        manager.sendTaskRetryAlert(workflow, task);
        ArgumentCaptor<AlertTriggerEvent> event = ArgumentCaptor.forClass(AlertTriggerEvent.class);
        verify(evaluator).fire(event.capture());
        assertEquals(2, event.getValue().getContext().get("retryTimes"));
    }
}
