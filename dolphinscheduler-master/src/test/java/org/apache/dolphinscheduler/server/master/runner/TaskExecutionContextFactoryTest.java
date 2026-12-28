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

import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.plugin.task.api.K8sTaskExecutionContext;
import org.apache.dolphinscheduler.service.process.ProcessService;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TaskExecutionContextFactoryTest {

    @Mock
    private ProcessService processService;

    @InjectMocks
    private TaskExecutionContextFactory factory;

    @Test
    void sparkTaskWithNamespaceReceivesKubernetesExecutionContext() {
        TaskInstance taskInstance = new TaskInstance();
        taskInstance.setTaskType("SPARK");
        taskInstance.setTaskParams(
                "{\"namespace\":\"{\\\"name\\\":\\\"jobs\\\",\\\"cluster\\\":\\\"production\\\"}\",\"deployMode\":\"cluster\"}");
        Mockito.when(processService.findConfigYamlByName("production")).thenReturn("spark-kube-config");

        K8sTaskExecutionContext context =
                ReflectionTestUtils.invokeMethod(factory, "getK8sTaskExecutionContext", taskInstance);

        Assertions.assertNotNull(context);
        Assertions.assertEquals("spark-kube-config", context.getConfigYaml());
        Assertions.assertEquals("jobs", context.getNamespace());
    }
}
