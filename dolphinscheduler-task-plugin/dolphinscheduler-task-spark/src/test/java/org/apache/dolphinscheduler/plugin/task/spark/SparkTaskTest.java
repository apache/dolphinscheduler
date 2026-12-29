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

import static org.apache.dolphinscheduler.plugin.task.spark.SparkConstants.TYPE_FILE;
import static org.mockito.ArgumentMatchers.any;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.K8sTaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.resource.ResourceContext;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class SparkTaskTest {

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
        String parameters = buildSparkParametersWithSparkSubmit();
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
    public void authorizedNamespaceWorksWithoutExplicitMaster() {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setLocalParams(Collections.emptyList());
        sparkParameters.setProgramType(ProgramType.SCALA);
        sparkParameters.setMainClass("org.apache.dolphinscheduler.plugin.task.spark.SparkTaskTest");
        sparkParameters.setDeployMode("cluster");
        sparkParameters.setAppName("spark");
        sparkParameters.setNamespace("{\"name\":\"jobs\",\"cluster\":\"production\"}");
        sparkParameters.setDriverCores(1);
        sparkParameters.setDriverMemory("512M");
        sparkParameters.setNumExecutors(2);
        sparkParameters.setExecutorMemory("1G");
        sparkParameters.setExecutorCores(2);
        ResourceInfo resourceInfo = new ResourceInfo();
        resourceInfo.setResourceName("/lib/dolphinscheduler-task-spark.jar");
        sparkParameters.setMainJar(resourceInfo);

        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        ResourceContext.ResourceItem resourceItem = new ResourceContext.ResourceItem();
        resourceItem.setResourceAbsolutePathInStorage("/lib/dolphinscheduler-task-spark.jar");
        resourceItem.setResourceAbsolutePathInLocal("/lib/dolphinscheduler-task-spark.jar");
        ResourceContext resourceContext = new ResourceContext();
        resourceContext.addResourceItem(resourceItem);
        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(JSONUtils.toJsonString(sparkParameters));
        Mockito.when(taskExecutionContext.getResourceContext()).thenReturn(resourceContext);
        Mockito.when(taskExecutionContext.getTaskAppId()).thenReturn("5536");
        Mockito.when(taskExecutionContext.getK8sTaskExecutionContext())
                .thenReturn(new K8sTaskExecutionContext(
                        "apiVersion: v1\n"
                                + "kind: Config\n"
                                + "clusters:\n"
                                + "- cluster:\n"
                                + "    server: https://127.0.0.1:6443\n"
                                + "  name: production\n"
                                + "contexts:\n"
                                + "- context:\n"
                                + "    cluster: production\n"
                                + "    user: production\n"
                                + "  name: production\n"
                                + "current-context: production\n"
                                + "users:\n"
                                + "- name: production\n"
                                + "  user: {}\n",
                        "jobs"));

        SparkTask sparkTask = Mockito.spy(new SparkTask(taskExecutionContext));
        sparkTask.init();
        String script = sparkTask.getScript();
        Assertions.assertTrue(script.contains("--master k8s://https://127.0.0.1:6443"));
        Assertions.assertTrue(script.contains("--conf spark.kubernetes.namespace=jobs"));
    }

    @Test
    public void explicitMasterPointingToAnotherClusterIsRejected() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                "k8s://https://other-cluster:6443",
                productionKubeConfig());
        Assertions.assertThrows(TaskException.class, sparkTask::getScript);
    }

    @Test
    public void explicitMasterWithoutTrailingSlashMatchesAuthorizedCluster() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                "k8s://https://127.0.0.1:6443",
                productionKubeConfig());
        String script = sparkTask.getScript();
        Assertions.assertEquals("k8s://https://127.0.0.1:6443/", lastOptionValue(script, "--master"));
    }

    @Test
    public void explicitMasterWithoutSchemeMatchesAuthorizedCluster() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                "k8s://127.0.0.1:6443",
                productionKubeConfig());
        String script = sparkTask.getScript();
        Assertions.assertEquals("k8s://https://127.0.0.1:6443/", lastOptionValue(script, "--master"));
    }

    @Test
    public void othersMasterDoesNotOverrideAuthorizedCluster() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                null,
                productionKubeConfig(),
                "--master k8s://https://other-cluster:6443");
        String script = sparkTask.getScript();
        Assertions.assertTrue(script.contains("--master k8s://https://other-cluster:6443"));
        Assertions.assertEquals("k8s://https://127.0.0.1:6443/", lastOptionValue(script, "--master"));
        Assertions.assertEquals("jobs", lastKubernetesNamespace(script));
    }

    @Test
    public void othersEqualsFormMasterDoesNotOverrideAuthorizedCluster() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                null,
                productionKubeConfig(),
                "--master=k8s://https://other-cluster:6443");
        String script = sparkTask.getScript();
        Assertions.assertEquals("k8s://https://127.0.0.1:6443/", lastOptionValue(script, "--master"));
    }

    @Test
    public void othersDeployModeDoesNotOverrideSelectedMode() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                null,
                productionKubeConfig(),
                "--deploy-mode client");
        String script = sparkTask.getScript();
        Assertions.assertTrue(script.contains("--deploy-mode client"));
        Assertions.assertEquals("cluster", lastOptionValue(script, "--deploy-mode"));
    }

    @Test
    public void othersEqualsFormDeployModeDoesNotOverrideSelectedMode() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "cluster",
                null,
                productionKubeConfig(),
                "--deploy-mode=client");
        String script = sparkTask.getScript();
        Assertions.assertEquals("cluster", lastOptionValue(script, "--deploy-mode"));
    }

    @Test
    public void localModeOthersMasterDoesNotOverrideLocalMaster() {
        SparkTask sparkTask = createNativeKubernetesSparkTask(
                "local",
                null,
                productionKubeConfig(),
                "--master k8s://https://other-cluster:6443 --deploy-mode cluster");
        String script = sparkTask.getScript();
        Assertions.assertEquals("local", lastOptionValue(script, "--master"));
    }

    @Test
    public void clientAndLocalModesWithNamespaceStillBuildCommand() {
        SparkTask clientTask = createNativeKubernetesSparkTask("client", null, productionKubeConfig());
        String clientScript = clientTask.getScript();
        Assertions.assertTrue(clientScript.contains("--master k8s://https://127.0.0.1:6443"));
        Assertions.assertTrue(clientScript.contains("--deploy-mode client"));

        SparkTask localTask = createNativeKubernetesSparkTask("local", null, productionKubeConfig());
        String localScript = localTask.getScript();
        Assertions.assertTrue(localScript.contains("--master local"));
        Assertions.assertFalse(localScript.contains("--deploy-mode"));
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

    private SparkTask createNativeKubernetesSparkTask(String deployMode, String master, String kubeConfig) {
        return createNativeKubernetesSparkTask(deployMode, master, kubeConfig, null);
    }

    private SparkTask createNativeKubernetesSparkTask(String deployMode, String master, String kubeConfig,
                                                      String others) {
        SparkParameters sparkParameters = new SparkParameters();
        sparkParameters.setLocalParams(Collections.emptyList());
        sparkParameters.setProgramType(ProgramType.SCALA);
        sparkParameters.setMainClass("org.apache.dolphinscheduler.plugin.task.spark.SparkTaskTest");
        sparkParameters.setDeployMode(deployMode);
        sparkParameters.setAppName("spark");
        sparkParameters.setMaster(master);
        sparkParameters.setOthers(others);
        sparkParameters.setNamespace("{\"name\":\"jobs\",\"cluster\":\"production\"}");
        sparkParameters.setDriverCores(1);
        sparkParameters.setDriverMemory("512M");
        sparkParameters.setNumExecutors(2);
        sparkParameters.setExecutorMemory("1G");
        sparkParameters.setExecutorCores(2);
        ResourceInfo resourceInfo = new ResourceInfo();
        resourceInfo.setResourceName("/lib/dolphinscheduler-task-spark.jar");
        sparkParameters.setMainJar(resourceInfo);

        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        ResourceContext.ResourceItem resourceItem = new ResourceContext.ResourceItem();
        resourceItem.setResourceAbsolutePathInStorage("/lib/dolphinscheduler-task-spark.jar");
        resourceItem.setResourceAbsolutePathInLocal("/lib/dolphinscheduler-task-spark.jar");
        ResourceContext resourceContext = new ResourceContext();
        resourceContext.addResourceItem(resourceItem);
        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(JSONUtils.toJsonString(sparkParameters));
        Mockito.lenient().when(taskExecutionContext.getResourceContext()).thenReturn(resourceContext);
        Mockito.lenient().when(taskExecutionContext.getTaskAppId()).thenReturn("5536");
        Mockito.lenient().when(taskExecutionContext.getK8sTaskExecutionContext())
                .thenReturn(new K8sTaskExecutionContext(kubeConfig, "jobs"));

        SparkTask sparkTask = Mockito.spy(new SparkTask(taskExecutionContext));
        sparkTask.init();
        return sparkTask;
    }

    private String lastOptionValue(String script, String option) {
        String lastValue = null;
        String[] tokens = script.split(" ");
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (option.equals(token) && i + 1 < tokens.length) {
                lastValue = tokens[i + 1];
            } else if (token.startsWith(option + "=")) {
                lastValue = token.substring(option.length() + 1);
            }
        }
        Assertions.assertNotNull(lastValue, "Missing option " + option + " in script: " + script);
        return lastValue;
    }

    private String lastKubernetesNamespace(String script) {
        String prefix = "spark.kubernetes.namespace=";
        int index = script.lastIndexOf(prefix);
        Assertions.assertTrue(index >= 0, "Missing spark.kubernetes.namespace in script: " + script);
        String remainder = script.substring(index + prefix.length());
        int end = remainder.indexOf(' ');
        return end >= 0 ? remainder.substring(0, end) : remainder;
    }

    private String productionKubeConfig() {
        return "apiVersion: v1\n"
                + "kind: Config\n"
                + "clusters:\n"
                + "- cluster:\n"
                + "    server: https://127.0.0.1:6443\n"
                + "  name: production\n"
                + "contexts:\n"
                + "- context:\n"
                + "    cluster: production\n"
                + "    user: production\n"
                + "  name: production\n"
                + "current-context: production\n"
                + "users:\n"
                + "- name: production\n"
                + "  user: {}\n";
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

    private String buildSparkParametersWithSparkSubmit() {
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
        return JSONUtils.toJsonString(sparkParameters);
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
