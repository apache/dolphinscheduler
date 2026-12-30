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

package org.apache.dolphinscheduler.server.master.runner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.plugin.task.api.K8sTaskExecutionContext;
import org.apache.dolphinscheduler.server.master.config.MasterConfig;
import org.apache.dolphinscheduler.server.master.engine.graph.IWorkflowExecutionGraph;
import org.apache.dolphinscheduler.server.master.engine.task.execution.TaskExecutionContextCreateRequest;
import org.apache.dolphinscheduler.service.expand.CuringParamsService;
import org.apache.dolphinscheduler.service.process.ProcessService;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TaskExecutionContextFactoryTest {

    @Mock
    private ProcessService processService;

    @Mock
    private MasterConfig masterConfig;

    @Mock
    private CuringParamsService curingParamsService;

    @InjectMocks
    private TaskExecutionContextFactory factory;

    @Test
    void shouldIncludeClusterConfigAndNamespaceForSparkOnKubernetes() {
        when(processService.findConfigYamlByName("analytics")).thenReturn("test-config");

        K8sTaskExecutionContext context = createSparkContext(
                "{\"deployMode\":\"cluster\",\"namespace\":\"{\\\"name\\\":\\\"jobs\\\",\\\"cluster\\\":\\\"analytics\\\"}\"}");

        assertNotNull(context);
        assertEquals("test-config", context.getConfigYaml());
        assertEquals("jobs", context.getNamespace());
    }

    @Test
    void shouldSkipClusterLookupForSparkWithoutNamespace() {
        assertNull(createSparkContext("{\"deployMode\":\"cluster\"}"));
        verifyNoInteractions(processService);
    }

    private K8sTaskExecutionContext createSparkContext(String taskParams) {
        when(masterConfig.getMasterAddress()).thenReturn("localhost:5679");
        TaskInstance taskInstance = new TaskInstance();
        taskInstance.setId(1);
        taskInstance.setTaskType("SPARK");
        taskInstance.setTaskParams(taskParams);
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setTaskType("SPARK");
        taskDefinition.setTaskParams(taskParams);
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setId(1);
        workflowInstance.setWorkflowDefinitionCode(1L);

        TaskExecutionContextCreateRequest request = TaskExecutionContextCreateRequest.builder()
                .taskInstance(taskInstance)
                .taskDefinition(taskDefinition)
                .workflowInstance(workflowInstance)
                .workflowDefinition(new WorkflowDefinition())
                .workflowExecutionGraph(mock(IWorkflowExecutionGraph.class))
                .project(new Project())
                .build();
        return factory.createTaskExecutionContext(request).getK8sTaskExecutionContext();
    }
}
