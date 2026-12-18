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

package org.apache.dolphinscheduler.server.master.integration.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.dao.entity.Environment;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;
import org.apache.dolphinscheduler.dao.repository.IEnvironmentDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.extract.base.client.Clients;
import org.apache.dolphinscheduler.extract.master.IWorkflowControlClient;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceStopRequest;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceStopResponse;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.server.master.AbstractMasterIntegrationTestCase;
import org.apache.dolphinscheduler.server.master.integration.WorkflowTestCaseContext;
import org.apache.dolphinscheduler.service.process.ProcessService;

import org.apache.commons.lang3.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * The integration test for recover from failure tasks.
 */
public class WorkflowInstanceRecoverFailureTaskTestCase extends AbstractMasterIntegrationTestCase {

    @Autowired
    private ProcessService processService;

    @Autowired
    private WorkflowInstanceDao workflowInstanceDao;

    @Autowired
    private TaskDefinitionDao taskDefinitionDao;

    @Autowired
    private IEnvironmentDao environmentDao;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void recoverFailedTaskAfterEditingInstance(boolean replaceTask) {
        WorkflowTestCaseContext context = workflowTestCaseContextFactory.initializeContextFromYaml(
                "/it/recover_failure_tasks/failure_workflow_with_two_serial_fake_task.yaml");
        WorkflowDefinition workflow = context.getOneWorkflow();
        WorkflowInstance instance = context.getWorkflowInstances().get(0);
        TaskInstance failed = context.getTaskInstances().get(0);
        User operator = new User();
        operator.setId(instance.getExecutorId());
        int editedVersion = processService.saveWorkflowDefine(operator, workflow, false, false);
        workflow.setVersion(editedVersion);
        List<TaskDefinitionLog> tasks = context.getTasks().stream().map(TaskDefinitionLog::new)
                .collect(Collectors.toList());
        Environment editedEnvironment = new Environment();
        editedEnvironment.setCode(42L);
        editedEnvironment.setName("edited");
        editedEnvironment.setConfig("export RECOVERY_ENV=changed");
        environmentDao.insert(editedEnvironment);
        String editedParams = "{\"localParams\":[{\"prop\":\"marker\",\"direct\":\"IN\","
                + "\"type\":\"VARCHAR\",\"value\":\"edited\"}],\"varPool\":[],\"shellScript\":\"test '${marker}' = edited && test $RECOVERY_ENV = changed\"}";
        long editedTaskCode = replaceTask ? 100 : failed.getTaskCode();
        tasks.get(0).setCode(editedTaskCode);
        tasks.get(0).setTaskParams(editedParams);
        tasks.get(0).setWorkerGroup("edited-group");
        tasks.get(0).setEnvironmentCode(editedEnvironment.getCode());
        processService.saveTaskSnapshot(operator, workflow, tasks, false);
        List<WorkflowTaskRelationLog> relations = context.getTaskRelations().stream().map(WorkflowTaskRelationLog::new)
                .collect(Collectors.toList());
        for (WorkflowTaskRelationLog relation : relations) {
            if (relation.getPreTaskCode() == failed.getTaskCode()) {
                relation.setPreTaskCode(editedTaskCode);
            }
            if (relation.getPostTaskCode() == failed.getTaskCode()) {
                relation.setPostTaskCode(editedTaskCode);
            }
        }
        processService.saveTaskRelation(operator, workflow.getProjectCode(), workflow.getCode(), editedVersion,
                relations, false);
        instance.setWorkflowDefinitionVersion(editedVersion);
        workflowInstanceDao.updateById(instance);
        int editedLogId = taskDefinitionDao.findTaskDefinition(workflow.getCode(), editedTaskCode, editedVersion)
                .getId();
        assertThat(editedLogId).isNotEqualTo(failed.getTaskDefinitionLogId());

        workflowOperator.recoverFailureTasks(instance.getId());

        await().atMost(Duration.ofMinutes(1)).untilAsserted(() -> assertThat(repository
                .queryWorkflowInstance(instance.getId()).getState()).isEqualTo(WorkflowExecutionStatus.SUCCESS));
        assertThat(repository.queryTaskInstance(instance.getId()))
                .filteredOn(t -> failed.getName().equals(t.getName()))
                .hasSize(2)
                .anySatisfy(t -> {
                    assertThat(t.getFlag()).isEqualTo(Flag.NO);
                    assertThat(t.getTaskCode()).isEqualTo(failed.getTaskCode());
                    assertThat(t.getTaskDefinitionLogId()).isEqualTo(failed.getTaskDefinitionLogId());
                })
                .anySatisfy(t -> {
                    assertThat(t.getState()).isEqualTo(TaskExecutionStatus.SUCCESS);
                    assertThat(t.getTaskCode()).isEqualTo(editedTaskCode);
                    assertThat(t.getTaskDefinitionLogId()).isEqualTo(editedLogId);
                    assertThat(t.getTaskDefinitionVersion()).isEqualTo(editedVersion);
                    assertThat(t.getTaskParams()).isEqualTo(editedParams);
                    assertThat(t.getWorkerGroup()).isEqualTo("edited-group");
                    assertThat(t.getEnvironmentCode()).isEqualTo(editedEnvironment.getCode());
                });
        masterContainer.assertAllResourceReleased();
    }

    @Test
    @DisplayName("Test recover from failure tasks")
    public void testRepeatRunningWorkflow_with_taskOnly() {
        final String yaml = "/it/recover_failure_tasks/failure_workflow_with_two_serial_fake_task.yaml";
        final WorkflowTestCaseContext context = workflowTestCaseContextFactory.initializeContextFromYaml(yaml);

        final Integer workflowInstanceId = context.getWorkflowInstances().get(0).getId();
        workflowOperator.recoverFailureTasks(workflowInstanceId);

        await()
                .pollInterval(Duration.ofMillis(100))
                .atMost(Duration.ofMinutes(1))
                .untilAsserted(() -> {
                    assertThat(repository.queryWorkflowInstance(workflowInstanceId).getState())
                            .isEqualTo(WorkflowExecutionStatus.RUNNING_EXECUTION);
                });

        await()
                .atMost(Duration.ofMinutes(1))
                .untilAsserted(() -> {
                    final WorkflowInstance workflowInstance = repository.queryWorkflowInstance(workflowInstanceId);
                    assertThat(workflowInstance.getState())
                            .isEqualTo(WorkflowExecutionStatus.SUCCESS);
                    assertThat(workflowInstance.getRunTimes())
                            .isEqualTo(2);
                    final List<TaskInstance> taskInstances = repository.queryTaskInstance(workflowInstanceId);
                    assertThat(taskInstances)
                            .hasSize(3);

                    assertThat(taskInstances.get(0))
                            .matches(t -> "A".equals(t.getName()))
                            .matches(t -> t.getState() == TaskExecutionStatus.FAILURE)
                            .matches(t -> t.getFlag() == Flag.NO);

                    assertThat(taskInstances.get(1))
                            .matches(t -> "A".equals(t.getName()))
                            .matches(t -> t.getState() == TaskExecutionStatus.SUCCESS)
                            .matches(t -> t.getFlag() == Flag.YES)
                            .matches(t -> StringUtils.isNotEmpty(t.getLogPath()));

                    assertThat(taskInstances.get(2))
                            .matches(t -> t.getState() == TaskExecutionStatus.SUCCESS)
                            .matches(t -> t.getFlag() == Flag.YES)
                            .matches(t -> StringUtils.isNotEmpty(t.getLogPath()));
                });
        masterContainer.assertAllResourceReleased();
    }

    @Test
    @DisplayName("Test recover failure tasks preserves forced-success task state")
    public void testRecoverFailureTasks_preservesForcedSuccessTaskState() {
        final String yaml =
                "/it/recover_failure_tasks/failure_workflow_with_forced_success_predecessor.yaml";
        final WorkflowTestCaseContext context = workflowTestCaseContextFactory.initializeContextFromYaml(yaml);

        final Integer workflowInstanceId = context.getWorkflowInstances().get(0).getId();
        workflowOperator.recoverFailureTasks(workflowInstanceId);

        await()
                .atMost(Duration.ofMinutes(1))
                .untilAsserted(() -> {
                    final WorkflowInstance workflowInstance = repository.queryWorkflowInstance(workflowInstanceId);
                    assertThat(workflowInstance.getState())
                            .isEqualTo(WorkflowExecutionStatus.SUCCESS);
                    assertThat(workflowInstance.getRunTimes())
                            .isEqualTo(2);

                    final List<TaskInstance> taskInstances = repository.queryTaskInstance(workflowInstanceId);
                    assertThat(taskInstances)
                            .hasSize(3);

                    assertThat(taskInstances)
                            .filteredOn(t -> "A".equals(t.getName()))
                            .singleElement()
                            .matches(t -> t.getState() == TaskExecutionStatus.FORCED_SUCCESS)
                            .matches(t -> t.getFlag() == Flag.YES);

                    assertThat(taskInstances)
                            .filteredOn(t -> "B".equals(t.getName()))
                            .anySatisfy(t -> {
                                assertThat(t.getState()).isEqualTo(TaskExecutionStatus.FAILURE);
                                assertThat(t.getFlag()).isEqualTo(Flag.NO);
                            })
                            .anySatisfy(t -> {
                                assertThat(t.getState()).isEqualTo(TaskExecutionStatus.SUCCESS);
                                assertThat(t.getFlag()).isEqualTo(Flag.YES);
                                assertThat(t.getLogPath()).isNotEmpty();
                            });
                });
        masterContainer.assertAllResourceReleased();
    }

    @Test
    @DisplayName("Test recover a failure workflow from another master")
    public void testRecoverFailureWorkflow_from_another_master() {
        final String yaml = "/it/recover_failure_tasks/failure_workflow_from_another_master.yaml";
        final WorkflowTestCaseContext context = workflowTestCaseContextFactory.initializeContextFromYaml(yaml);
        final WorkflowDefinition workflow = context.getOneWorkflow();

        final Integer workflowInstanceId = context.getWorkflowInstances().get(0).getId();
        workflowOperator.recoverFailureTasks(workflowInstanceId);

        await()
                .atMost(Duration.ofMinutes(1))
                .untilAsserted(() -> {
                    assertThat(repository.queryWorkflowInstance(workflow))
                            .hasSize(1)
                            .anySatisfy(workflowInstance -> {
                                assertThat(workflowInstance.getState())
                                        .isEqualTo(WorkflowExecutionStatus.RUNNING_EXECUTION);
                                assertThat(workflowInstance.getName())
                                        .isEqualTo("workflow_with_one_fake_task_killed-20250322201900000");

                                final WorkflowInstanceStopResponse stopResponse = Clients
                                        .withService(IWorkflowControlClient.class)
                                        .withHost(workflowInstance.getHost())
                                        .stopWorkflowInstance(
                                                new WorkflowInstanceStopRequest(workflowInstance.getId()));

                                assertThat(stopResponse != null && stopResponse.isSuccess()).isTrue();
                            });
                });

        await()
                .atMost(Duration.ofMinutes(1))
                .untilAsserted(() -> {
                    assertThat(repository.queryWorkflowInstance(workflow))
                            .hasSize(1)
                            .anySatisfy(workflowInstance -> {
                                assertThat(workflowInstance.getState())
                                        .isEqualTo(WorkflowExecutionStatus.STOP);
                                assertThat(workflowInstance.getName())
                                        .isEqualTo("workflow_with_one_fake_task_killed-20250322201900000");
                            });
                });

        masterContainer.assertAllResourceReleased();
    }
}
