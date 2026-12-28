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

package org.apache.dolphinscheduler.plugin.task.api;

import org.apache.dolphinscheduler.plugin.task.api.model.TaskResponse;
import org.apache.dolphinscheduler.plugin.task.api.shell.IShellInterceptorBuilder;
import org.apache.dolphinscheduler.plugin.task.api.shell.ShellInterceptorBuilderFactory;

import java.nio.file.Path;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class ShellCommandExecutorTest {

    @TempDir
    Path tempDir;

    @Test
    public void sparkClientModeSucceedsWithoutDriverPod() throws Exception {
        Assertions.assertEquals(0, runSparkShell("client").getExitStatusCode());
    }

    @Test
    public void sparkLocalModeSucceedsWithoutDriverPod() throws Exception {
        Assertions.assertEquals(0, runSparkShell("local").getExitStatusCode());
    }

    private TaskResponse runSparkShell(String deployMode) throws Exception {
        TaskExecutionContext taskRequest = new TaskExecutionContext();
        taskRequest.setTaskInstanceId(1);
        taskRequest.setTaskType("SPARK");
        taskRequest.setTaskName("spark-" + deployMode);
        taskRequest.setTaskAppId("spark-" + deployMode + "-1");
        taskRequest.setTaskParams("{\"deployMode\":\"" + deployMode
                + "\",\"namespace\":\"{\\\"name\\\":\\\"jobs\\\",\\\"cluster\\\":\\\"production\\\"}\"}");
        taskRequest.setExecutePath(tempDir.toString());
        taskRequest.setLogPath(tempDir.resolve(deployMode + ".log").toString());
        taskRequest.setTenantCode(System.getProperty("user.name"));
        taskRequest.setStartTime(System.currentTimeMillis());
        taskRequest.setTaskTimeout(30);
        taskRequest.setK8sTaskExecutionContext(new K8sTaskExecutionContext("invalid-kubeconfig", "jobs"));

        IShellInterceptorBuilder builder = ShellInterceptorBuilderFactory.newBuilder()
                .appendScript("echo spark-" + deployMode + "-ok");
        return new ShellCommandExecutor(taskRequest).run(builder, null);
    }
}
