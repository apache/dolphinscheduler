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
    void noPotentialRuleSkipsAllContextLookupsButStillWritesCompletion() {
        org.apache.dolphinscheduler.dao.repository.ProjectDao projects =
                mock(org.apache.dolphinscheduler.dao.repository.ProjectDao.class);
        org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionLogDao definitions =
                mock(org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionLogDao.class);
        org.apache.dolphinscheduler.dao.repository.UserDao users =
                mock(org.apache.dolphinscheduler.dao.repository.UserDao.class);
        org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao taskDefinitions =
                mock(org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao.class);
        AlertContextBuilder builder =
                new AlertContextBuilder(new AlertContextProperties(), projects, definitions, users, taskDefinitions);
        AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
        org.apache.dolphinscheduler.dao.repository.TaskInstanceDao tasks =
                mock(org.apache.dolphinscheduler.dao.repository.TaskInstanceDao.class);
        WorkflowAlertManager manager = new WorkflowAlertManager(builder, evaluator);
        WorkflowInstance workflow = new WorkflowInstance();
        TaskInstance task = new TaskInstance();
        manager.persistTaskCompletion(tasks, workflow, task, AlertType.TASK_SUCCESS);
        verify(tasks).updateById(task);
        verifyNoInteractions(projects, definitions, users, taskDefinitions);
        manager.sendTaskRetryAlert(workflow, task);
        manager.sendTaskTimeoutAlert(workflow, task);
        manager.sendWorkflowTimeoutAlert(workflow);
        verifyNoInteractions(projects, definitions, users, taskDefinitions);
    }

    @Test
    void configuredButDisabledOrFilteredSqlRulePreventsLegacyFallback() {
        for (boolean potential : new boolean[]{false, true}) {
            AlertContextBuilder builder = mock(AlertContextBuilder.class);
            AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
            when(evaluator.hasTaskResultRule(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyLong())).thenReturn(true);
            when(evaluator.hasPotentialMatch(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.any())).thenReturn(potential);
            org.mockito.Mockito.lenient()
                    .when(builder.build(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                            org.mockito.ArgumentMatchers.any()))
                    .thenReturn(AlertFieldSchemaRegistry.sampleContext(AlertType.TASK_RESULT));
            TaskAlertInfo result = new TaskAlertInfo();
            result.setAlertGroupId(99);
            result.setContent("[]");
            new WorkflowAlertManager(builder, evaluator).sendTaskResultAlert(new WorkflowInstance(), new TaskInstance(),
                    result);
            verify(evaluator, org.mockito.Mockito.never()).fireLegacyTaskResult(org.mockito.ArgumentMatchers.any(),
                    org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any());
        }
    }

    @Test
    void taskResultsUseRulesEvenWithoutLegacyInlineGroup() {
        AlertContextBuilder builder = mock(AlertContextBuilder.class);
        AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
        org.mockito.Mockito.lenient().when(evaluator.hasPotentialMatch(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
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
        org.mockito.Mockito.lenient().when(evaluator.hasPotentialMatch(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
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
        org.mockito.Mockito.lenient().when(evaluator.hasPotentialMatch(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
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
        org.mockito.Mockito.lenient().when(evaluator.hasPotentialMatch(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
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
