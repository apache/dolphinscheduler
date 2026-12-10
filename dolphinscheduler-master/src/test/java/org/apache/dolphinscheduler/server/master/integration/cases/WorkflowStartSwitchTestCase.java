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

import static com.google.common.truth.Truth.assertThat;
import static org.awaitility.Awaitility.await;

import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.extract.master.command.RunWorkflowCommandParam;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.server.master.AbstractMasterIntegrationTestCase;
import org.apache.dolphinscheduler.server.master.integration.WorkflowOperator;
import org.apache.dolphinscheduler.server.master.integration.WorkflowTestCaseContext;

import java.time.Duration;
import java.util.stream.Stream;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Integration tests for workflow start switch task scenarios.
 */
public class WorkflowStartSwitchTestCase extends AbstractMasterIntegrationTestCase {

    /**
     * Each case is: a description, the yaml whose switch task holds the conditions, and the branch expected to run.
     */
    private static Stream<Arguments> switchBranchCases() {
        return Stream.of(
                Arguments.of("A single matching condition runs its branch",
                        "/it/start/workflow_with_one_success_switch_two_fake_task.yaml",
                        "success_branch"),
                Arguments.of("No matching condition falls back to the default branch",
                        "/it/start/workflow_with_one_failed_switch_two_fake_task.yaml",
                        "default_branch"),
                Arguments.of("Multiple matching conditions run only the first matching branch",
                        "/it/start/workflow_with_switch_first_matching_branch.yaml",
                        "first_matching_branch"),
                Arguments.of("An earlier false condition is skipped and the later matching branch runs",
                        "/it/start/workflow_with_switch_second_matching_branch.yaml",
                        "second_matching_branch"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("switchBranchCases")
    public void testStartWorkflow_with_switchTask_runsExpectedBranchOnly(final String description,
                                                                         final String yaml,
                                                                         final String expectedBranch) {
        final WorkflowTestCaseContext context = workflowTestCaseContextFactory.initializeContextFromYaml(yaml);
        final WorkflowDefinition workflowDefinition = context.getOneWorkflow();

        final WorkflowOperator.WorkflowTriggerDTO workflowTriggerDTO = WorkflowOperator.WorkflowTriggerDTO.builder()
                .workflowDefinition(workflowDefinition)
                .runWorkflowCommandParam(new RunWorkflowCommandParam())
                .build();
        final Integer workflowInstanceId = workflowOperator.manualTriggerWorkflow(workflowTriggerDTO);

        await()
                .atMost(Duration.ofMinutes(1))
                .untilAsserted(() -> {
                    assertThat(repository.queryWorkflowInstance(workflowInstanceId).getState())
                            .isEqualTo(WorkflowExecutionStatus.SUCCESS);

                    Assertions.assertThat(repository.queryTaskInstance(workflowInstanceId))
                            .allSatisfy(taskInstance -> assertThat(taskInstance.getState())
                                    .isEqualTo(TaskExecutionStatus.SUCCESS))
                            .extracting(TaskInstance::getName)
                            .containsExactlyInAnyOrder("switch_task", expectedBranch);
                });

        masterContainer.assertAllResourceReleased();
    }

}
