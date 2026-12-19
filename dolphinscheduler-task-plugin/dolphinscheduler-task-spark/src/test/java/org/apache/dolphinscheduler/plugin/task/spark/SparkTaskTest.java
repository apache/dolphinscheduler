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

package org.apache.dolphinscheduler.plugin.task.spark;

import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.EXIT_CODE_HARD_KILL;
import static org.apache.dolphinscheduler.plugin.task.spark.SparkConstants.TYPE_FILE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;

import org.apache.dolphinscheduler.common.thread.ThreadUtils;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.K8sTaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.resource.ResourceContext;
import org.apache.dolphinscheduler.plugin.task.api.shell.IShellInterceptorBuilder;
import org.apache.dolphinscheduler.plugin.task.api.shell.ShellInterceptorBuilderFactory;
import org.apache.dolphinscheduler.plugin.task.api.utils.ProcessUtils;

import org.apache.commons.io.FileUtils;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import io.fabric8.kubernetes.client.dsl.LogWatch;

@ExtendWith(MockitoExtension.class)
public class SparkTaskTest {

    private static final int SPARK_SUBMIT_PID = 12345;
    private static final String K8S_MASTER = "k8s://https://test.invalid:6443";
    private static final String KUBECONFIG = "apiVersion: v1\nkind: Config\n"
            + "clusters:\n- name: test\n  cluster:\n    server: https://test.invalid:6443\n"
            + "contexts:\n- name: test\n  context:\n    cluster: test\n    user: test\n"
            + "current-context: test\nusers:\n- name: test\n  user: {}\n";

    @Test
    public void testBuildCommandWithSparkSql() throws Exception {
        String parameters = buildSparkParametersWithSparkSql();
        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(parameters);
        Mockito.when(taskExecutionContext.getExecutePath()).thenReturn("/tmp");
        Mockito.when(taskExecutionContext.getTaskAppId()).thenReturn("5536");

        ResourceContext resourceContext = Mockito.mock(ResourceContext.class);
        Mockito.when(taskExecutionContext.getResourceContext()).thenReturn(resourceContext);
        ResourceContext.ResourceItem resourceItem = new ResourceContext.ResourceItem();
        resourceItem.setResourceAbsolutePathInLocal("test");
        Mockito.when(resourceContext.getResourceItem(any())).thenReturn(resourceItem);

        try (MockedStatic<FileUtils> fileUtilsMockedStatic = Mockito.mockStatic(FileUtils.class)) {
            fileUtilsMockedStatic
                    .when(() -> FileUtils
                            .readFileToString(any(File.class), any(Charset.class)))
                    .thenReturn("test");

            SparkTask sparkTask = Mockito.spy(new SparkTask(taskExecutionContext));
            sparkTask.init();
            Assertions.assertEquals(
                    "${SPARK_HOME}/bin/spark-sql " +
                            "--master yarn " +
                            "--deploy-mode client " +
                            "--conf spark.driver.cores=1 " +
                            "--conf spark.driver.memory=512M " +
                            "--conf spark.executor.instances=2 " +
                            "--conf spark.executor.cores=2 " +
                            "--conf spark.executor.memory=1G " +
                            "--name sparksql " +
                            "-f /tmp/5536_node.sql",
                    sparkTask.getScript());
        }
    }

    @Test
    public void testBuildCommandWithSparkSubmit() {
        String parameters = JSONUtils.toJsonString(buildSparkParametersWithSparkSubmit());
        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        ResourceContext.ResourceItem resourceItem = new ResourceContext.ResourceItem();
        resourceItem.setResourceAbsolutePathInStorage("/lib/dolphinscheduler-task-spark.jar");
        resourceItem.setResourceAbsolutePathInLocal("/lib/dolphinscheduler-task-spark.jar");
        ResourceContext resourceContext = new ResourceContext();
        resourceContext.addResourceItem(resourceItem);

        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(parameters);
        Mockito.when(taskExecutionContext.getResourceContext()).thenReturn(resourceContext);
        SparkTask sparkTask = Mockito.spy(new SparkTask(taskExecutionContext));
        sparkTask.init();
        Assertions.assertEquals(
                "${SPARK_HOME}/bin/spark-submit " +
                        "--master yarn " +
                        "--deploy-mode client " +
                        "--class org.apache.dolphinscheduler.plugin.task.spark.SparkTaskTest " +
                        "--conf spark.driver.cores=1 " +
                        "--conf spark.driver.memory=512M " +
                        "--conf spark.executor.instances=2 " +
                        "--conf spark.executor.cores=2 " +
                        "--conf spark.executor.memory=1G " +
                        "--name spark " +
                        "/lib/dolphinscheduler-task-spark.jar",
                sparkTask.getScript());
    }

    @Test
    public void testBuildCommandWithSparkSubmitMaster() {
        String parameters = buildSparkParametersWithMaster();
        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        ResourceContext.ResourceItem resourceItem = new ResourceContext.ResourceItem();
        resourceItem.setResourceAbsolutePathInStorage("/lib/dolphinscheduler-task-spark.jar");
        resourceItem.setResourceAbsolutePathInLocal("/lib/dolphinscheduler-task-spark.jar");
        ResourceContext resourceContext = new ResourceContext();
        resourceContext.addResourceItem(resourceItem);

        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(parameters);
        Mockito.when(taskExecutionContext.getResourceContext()).thenReturn(resourceContext);
        SparkTask sparkTask = Mockito.spy(new SparkTask(taskExecutionContext));
        sparkTask.init();
        Assertions.assertEquals(
                "${SPARK_HOME}/bin/spark-submit " +
                        "--master spark://localhost:7077 " +
                        "--deploy-mode client " +
                        "--class org.apache.dolphinscheduler.plugin.task.spark.SparkTaskTest " +
                        "--conf spark.driver.cores=1 " +
                        "--conf spark.driver.memory=512M " +
                        "--conf spark.executor.instances=2 " +
                        "--conf spark.executor.cores=2 " +
                        "--conf spark.executor.memory=1G " +
                        "--name spark " +
                        "/lib/dolphinscheduler-task-spark.jar",
                sparkTask.getScript());
    }

    @Test
    public void testKubernetesClientSucceedsWithoutDriverPod() throws Exception {
        assertClientSubmission(K8S_MASTER, K8S_MASTER);
    }

    @Test
    public void testKubernetesClientInfersMasterFromKubeconfig() throws Exception {
        assertClientSubmission(null, K8S_MASTER);
    }

    @Test
    public void testKubernetesClientKeepsShellMaster() throws Exception {
        assertClientSubmission("\"$SPARK_MASTER\"", "\"$SPARK_MASTER\"");
    }

    private void assertClientSubmission(String master, String expectedMaster) throws Exception {
        TaskExecutionContext context = buildSparkContext(master, "client");
        try (MockedStatic<ProcessUtils> processes = Mockito.mockStatic(ProcessUtils.class)) {
            String command = runSparkTask(context, 0, false);
            Assertions.assertNotNull(context.getK8sTaskExecutionContext());
            Assertions.assertTrue(command.contains("--master " + expectedMaster));
            Assertions.assertTrue(command.contains("--deploy-mode client"));
            Assertions.assertTrue(command.contains("spark.kubernetes.namespace=jobs"));
            Assertions.assertFalse(command.contains("spark.kubernetes.driver.label."));
            processes.verifyNoInteractions();
        }
    }

    @Test
    public void testKubernetesClientCancellationOnlyKillsLocalProcess() throws Exception {
        TaskExecutionContext context = buildSparkContext(K8S_MASTER, "client");
        try (MockedStatic<ProcessUtils> processes = Mockito.mockStatic(ProcessUtils.class)) {
            processes.when(() -> ProcessUtils.kill(context)).thenAnswer(invocation -> {
                Assertions.assertEquals(SPARK_SUBMIT_PID, context.getProcessId());
                return true;
            });
            runSparkTask(context, EXIT_CODE_HARD_KILL, true);
            Assertions.assertNotNull(context.getK8sTaskExecutionContext());
            processes.verify(() -> ProcessUtils.kill(context));
            processes.verifyNoMoreInteractions();
        }
    }

    @Test
    public void testKubernetesClientPreservesNonZeroExitCode() throws Exception {
        TaskExecutionContext context = buildSparkContext(K8S_MASTER, "client");
        try (MockedStatic<ProcessUtils> processes = Mockito.mockStatic(ProcessUtils.class)) {
            runSparkTask(context, 7, false);
            Assertions.assertNotNull(context.getK8sTaskExecutionContext());
            processes.verifyNoInteractions();
        }
    }

    @Test
    public void testKubernetesClusterCollectsDriverLogs() throws Exception {
        assertClusterSubmission(K8S_MASTER, K8S_MASTER);
    }

    @Test
    public void testKubernetesClusterInfersMasterFromKubeconfig() throws Exception {
        assertClusterSubmission("", K8S_MASTER);
    }

    @Test
    public void testKubernetesClusterKeepsShellMaster() throws Exception {
        assertClusterSubmission("${SPARK_MASTER}", "${SPARK_MASTER}");
    }

    private void assertClusterSubmission(String master, String expectedMaster) throws Exception {
        TaskExecutionContext context = buildSparkContext(master, "cluster");
        K8sTaskExecutionContext kubernetes = context.getK8sTaskExecutionContext();
        LogWatch watcher = Mockito.mock(LogWatch.class);
        ByteArrayInputStream logs = new ByteArrayInputStream("driver output\n".getBytes(StandardCharsets.UTF_8));
        Mockito.when(watcher.getOutput()).thenReturn(logs);
        try (MockedStatic<ProcessUtils> processes = Mockito.mockStatic(ProcessUtils.class)) {
            processes.when(() -> ProcessUtils.getPodLogWatcher(kubernetes, "42", "")).thenReturn(watcher);
            processes.when(() -> ProcessUtils.getApplicationStatus(kubernetes, "42"))
                    .thenReturn(TaskExecutionStatus.SUCCESS);

            String command = runSparkTask(context, 0, false);
            Assertions.assertSame(kubernetes, context.getK8sTaskExecutionContext());
            Assertions.assertTrue(command.contains("--master " + expectedMaster));
            Assertions.assertTrue(command.contains("--deploy-mode cluster"));
            Assertions.assertTrue(command.contains("spark.kubernetes.namespace=jobs"));
            Assertions.assertTrue(command.contains("spark.kubernetes.driver.label.dolphinscheduler-label=42"));
            Assertions.assertEquals(0, logs.available());
            Mockito.verify(watcher).close();
            processes.verify(() -> ProcessUtils.getApplicationStatus(kubernetes, "42"));
            processes.verify(() -> ProcessUtils.cancelApplication(context));
        }
    }

    @Test
    public void testYarnCancellationIgnoresStaleNamespace() throws Exception {
        assertYarnCancellation(buildSparkContext("yarn", "cluster"));
    }

    @Test
    public void testYarnCancellationWithResolvedMasterParameter() throws Exception {
        TaskExecutionContext context = buildSparkContext("${SPARK_MASTER}", "cluster");
        context.setPrepareParamsMap(Collections.singletonMap("SPARK_MASTER",
                Property.builder().prop("SPARK_MASTER").value("yarn").build()));
        assertYarnCancellation(context);
    }

    private void assertYarnCancellation(TaskExecutionContext context) throws Exception {
        context.setAppIds("application_1234567890000_0001");
        try (MockedStatic<ProcessUtils> processes = Mockito.mockStatic(ProcessUtils.class)) {
            processes.when(() -> ProcessUtils.kill(context)).thenReturn(true);
            String command = runSparkTask(context, EXIT_CODE_HARD_KILL, true);
            Assertions.assertTrue(command.contains("--master yarn"));
            Assertions.assertFalse(command.contains("spark.kubernetes."));
            Assertions.assertNull(context.getK8sTaskExecutionContext());
            processes.verify(() -> ProcessUtils.kill(context));
            processes.verify(() -> ProcessUtils.cancelApplication(context));
            processes.verifyNoMoreInteractions();
        }
    }

    private TaskExecutionContext buildSparkContext(String master, String deployMode) {
        SparkParameters parameters = buildSparkParametersWithSparkSubmit();
        parameters.setMaster(master);
        parameters.setDeployMode(deployMode);
        parameters.setNamespace("{\"name\":\"jobs\",\"cluster\":\"test\"}");
        ResourceContext resources = new ResourceContext();
        resources.addResourceItem(
                new ResourceContext.ResourceItem(parameters.getMainJar().getResourceName(), "app.jar"));
        return TaskExecutionContext.builder()
                .taskType("SPARK")
                .taskInstanceId(42)
                .taskParams(JSONUtils.toJsonString(parameters))
                .resourceContext(resources)
                .k8sTaskExecutionContext(new K8sTaskExecutionContext(KUBECONFIG, "jobs"))
                .taskAppId("42")
                .logPath("spark.log")
                .startTime(System.currentTimeMillis())
                .taskTimeout(60)
                .build();
    }

    private String runSparkTask(TaskExecutionContext context, int exitCode, boolean cancel) throws Exception {
        SparkTask task = new SparkTask(context);
        task.init();
        Process process = new SparkSubmitProcess(exitCode, cancel ? task::cancel : null);
        IShellInterceptorBuilder builder = Mockito.mock(IShellInterceptorBuilder.class, Mockito.RETURNS_SELF);
        Mockito.when(builder.build()).thenReturn(() -> process);

        // Run log collection on the test thread so it sees the same static mocks.
        ScheduledExecutorService executor = Mockito.mock(ScheduledExecutorService.class);
        Mockito.doAnswer(invocation -> {
            invocation.getArgument(0, Runnable.class).run();
            return null;
        }).when(executor).execute(any(Runnable.class));
        try (
                MockedStatic<ThreadUtils> threads = Mockito.mockStatic(ThreadUtils.class);
                MockedStatic<ShellInterceptorBuilderFactory> builders =
                        Mockito.mockStatic(ShellInterceptorBuilderFactory.class)) {
            threads.when(() -> ThreadUtils.newSingleDaemonScheduledExecutorService(anyString())).thenReturn(executor);
            builders.when(ShellInterceptorBuilderFactory::newBuilder).thenReturn(builder);

            task.handle(null);

            Assertions.assertEquals(exitCode, task.getExitStatusCode());
            if (cancel) {
                Assertions.assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
            } else {
                Assertions.assertEquals(exitCode == 0 ? TaskExecutionStatus.SUCCESS : TaskExecutionStatus.FAILURE,
                        task.getExitStatus());
            }
            if (context.getK8sTaskExecutionContext() == null) {
                Mockito.verify(builder, Mockito.never()).k8sConfigYaml(any());
            } else {
                Mockito.verify(builder).k8sConfigYaml(KUBECONFIG);
            }
            ArgumentCaptor<String> command = ArgumentCaptor.forClass(String.class);
            Mockito.verify(builder).appendScript(command.capture());
            return command.getValue();
        }
    }

    private static final class SparkSubmitProcess extends Process {

        // AbstractCommandExecutor reads this field reflectively before waiting for spark-submit.
        private final int pid = SPARK_SUBMIT_PID;
        private final int exitCode;
        private final Runnable onWait;

        private SparkSubmitProcess(int exitCode, Runnable onWait) {
            this.exitCode = exitCode;
            this.onWait = onWait;
        }

        @Override
        public boolean waitFor(long timeout, TimeUnit unit) {
            waitFor();
            return true;
        }

        @Override
        public int waitFor() {
            if (onWait != null) {
                onWait.run();
            }
            return exitCode;
        }

        @Override
        public int exitValue() {
            return exitCode;
        }

        @Override
        public InputStream getInputStream() {
            return new ByteArrayInputStream(new byte[0]);
        }

        @Override
        public OutputStream getOutputStream() {
            throw new UnsupportedOperationException();
        }

        @Override
        public InputStream getErrorStream() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void destroy() {
            throw new UnsupportedOperationException();
        }
    }

    private String buildSparkParametersWithSparkSql() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setLocalParams(Collections.emptyList());
        sparkParameters.setRawScript("selcet 11111;");
        sparkParameters.setProgramType(ProgramType.SQL);
        sparkParameters.setSqlExecutionType(TYPE_FILE);
        sparkParameters.setMainClass("");
        sparkParameters.setDeployMode("client");
        sparkParameters.setAppName("sparksql");
        sparkParameters.setOthers("");
        sparkParameters.setDriverCores(1);
        sparkParameters.setDriverMemory("512M");
        sparkParameters.setNumExecutors(2);
        sparkParameters.setExecutorMemory("1G");
        sparkParameters.setExecutorCores(2);

        ResourceInfo resourceInfo1 = new ResourceInfo();
        resourceInfo1.setResourceName("testSparkParameters1.jar");
        List<ResourceInfo> resourceInfos = new ArrayList<>(Arrays.asList(
                resourceInfo1));
        sparkParameters.setResourceList(resourceInfos);

        return JSONUtils.toJsonString(sparkParameters);
    }

    private SparkParameters buildSparkParametersWithSparkSubmit() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setLocalParams(Collections.emptyList());
        sparkParameters.setProgramType(ProgramType.SCALA);
        sparkParameters.setMainClass("org.apache.dolphinscheduler.plugin.task.spark.SparkTaskTest");
        sparkParameters.setDeployMode("client");
        sparkParameters.setAppName("spark");
        sparkParameters.setOthers("");
        sparkParameters.setDriverCores(1);
        sparkParameters.setDriverMemory("512M");
        sparkParameters.setNumExecutors(2);
        sparkParameters.setExecutorMemory("1G");
        sparkParameters.setExecutorCores(2);
        ResourceInfo resourceInfo = new ResourceInfo();
        resourceInfo.setResourceName("/lib/dolphinscheduler-task-spark.jar");
        sparkParameters.setMainJar(resourceInfo);
        return sparkParameters;
    }

    private String buildSparkParametersWithMaster() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setLocalParams(Collections.emptyList());
        sparkParameters.setProgramType(ProgramType.SCALA);
        sparkParameters.setMainClass("org.apache.dolphinscheduler.plugin.task.spark.SparkTaskTest");
        sparkParameters.setDeployMode("client");
        sparkParameters.setAppName("spark");
        sparkParameters.setMaster("spark://localhost:7077");
        sparkParameters.setOthers("");
        sparkParameters.setDriverCores(1);
        sparkParameters.setDriverMemory("512M");
        sparkParameters.setNumExecutors(2);
        sparkParameters.setExecutorMemory("1G");
        sparkParameters.setExecutorCores(2);
        ResourceInfo resourceInfo = new ResourceInfo();
        resourceInfo.setResourceName("/lib/dolphinscheduler-task-spark.jar");
        sparkParameters.setMainJar(resourceInfo);
        return JSONUtils.toJsonString(sparkParameters);
    }

}
