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

package org.apache.dolphinscheduler.plugin.task.flink;

import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.resource.ResourceContext;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class FlinkArgsUtilsTest {

    private String joinStringListWithSpace(List<String> stringList) {
        return String.join(" ", stringList);
    }

    private FlinkParameters buildTestFlinkParametersWithDeployMode(FlinkDeployMode flinkDeployMode) {
        FlinkParameters flinkParameters = new FlinkParameters();
        flinkParameters.setProgramType(ProgramType.SCALA);
        flinkParameters.setDeployMode(flinkDeployMode);
        flinkParameters.setParallelism(4);
        ResourceInfo resourceInfo = new ResourceInfo();
        resourceInfo.setResourceName("/opt/job.jar");
        flinkParameters.setMainJar(resourceInfo);
        flinkParameters.setMainClass("org.example.Main");
        flinkParameters.setSlot(4);
        flinkParameters.setAppName("demo-app-name");
        flinkParameters.setJobManagerMemory("1024m");
        flinkParameters.setTaskManagerMemory("1024m");

        return flinkParameters;
    }
    private TaskExecutionContext buildTestTaskExecutionContext() {
        TaskExecutionContext taskExecutionContext = new TaskExecutionContext();
        taskExecutionContext.setTaskAppId("app-id");
        taskExecutionContext.setExecutePath("/tmp/execution");

        ResourceContext.ResourceItem resourceItem = new ResourceContext.ResourceItem();
        resourceItem.setResourceAbsolutePathInLocal("/opt/job.jar");
        resourceItem.setResourceAbsolutePathInStorage("/opt/job.jar");

        ResourceContext resourceContext = new ResourceContext();
        resourceContext.addResourceItem(resourceItem);
        taskExecutionContext.setResourceContext(resourceContext);
        return taskExecutionContext;
    }

    @Test
    public void testRunJarInApplicationMode() throws Exception {
        FlinkParameters flinkParameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        List<String> commandLine = FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), flinkParameters);

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run-application -t yarn-application -ys 4 -ynm demo-app-name -yjm 1024m -ytm 1024m -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(commandLine));
    }

    @Test
    public void testFlink2ApplicationUsesRunAndDynamicProperties() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setProgramType(ProgramType.JAVA);
        parameters.setFlinkVersion("2.x");
        parameters.setAppName("demo app");
        parameters.setJobManagerMemory("1024");
        parameters.setTaskManagerMemory("2G");
        parameters.setYarnQueue("analytics");
        parameters.setOthers("-Dexecution.checkpointing.interval=30s");
        parameters.setMainArgs("--input /data");

        Assertions.assertTrue(parameters.checkParameters());
        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -t yarn-application -Dtaskmanager.numberOfTaskSlots=4"
                        + " -Dyarn.application.name=demo\\ app -Djobmanager.memory.process.size=1024m"
                        + " -Dtaskmanager.memory.process.size=2G -p 4 -Dexecution.checkpointing.interval=30s"
                        + " -Dyarn.application.queue=analytics -c org.example.Main /opt/job.jar --input /data",
                joinStringListWithSpace(
                        FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), parameters)));
    }

    @Test
    public void testFlink2TrimsMemoryBeforeApplyingUnits() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setFlinkVersion("2.x");
        parameters.setJobManagerMemory(" 1024 ");
        parameters.setTaskManagerMemory(" 2G ");
        List<String> args = FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), parameters);
        Assertions.assertTrue(args.contains("-Djobmanager.memory.process.size=1024m"));
        Assertions.assertTrue(args.contains("-Dtaskmanager.memory.process.size=2G"));
    }

    @Test
    public void testFlink2RequiresMainResourceEvenWithAnEmptySqlField() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setFlinkVersion("2.x");
        parameters.setRawScript("");
        for (ProgramType type : new ProgramType[]{ProgramType.JAVA, ProgramType.SCALA, ProgramType.PYTHON}) {
            parameters.setProgramType(type);
            parameters.setMainJar(null);
            Assertions.assertFalse(parameters.checkParameters(), type.name());
            ResourceInfo empty = new ResourceInfo();
            empty.setResourceName(" ");
            parameters.setMainJar(empty);
            Assertions.assertFalse(parameters.checkParameters(), type.name());
        }
    }

    @Test
    public void testFlink2KeepsJarPathAsOneArgument() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setFlinkVersion("2.x");
        parameters.setMainArgs("--input /data");
        TaskExecutionContext context = buildTestTaskExecutionContext();
        context.getResourceContext().getResourceItem("/opt/job.jar")
                .setResourceAbsolutePathInLocal("/tmp/user's files/my job.jar");
        for (ProgramType type : new ProgramType[]{ProgramType.JAVA, ProgramType.SCALA}) {
            parameters.setProgramType(type);
            String command = joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters));
            Assertions.assertTrue(command.endsWith(" '/tmp/user'\\''s files/my job.jar' --input /data"), command);
        }
    }

    @Test
    public void testFlink2ApplicationHonorsExplicitQueueAndOptionalFields() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setFlinkVersion("2.x");
        parameters.setSlot(0);
        parameters.setJobManagerMemory(null);
        parameters.setTaskManagerMemory("");
        parameters.setAppName(null);
        parameters.setOthers("-Dyarn.application.queue=override");
        parameters.setYarnQueue("fallback");

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -t yarn-application -p 4 -Dyarn.application.queue=override"
                        + " -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(
                        FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), parameters)));
    }

    private FlinkParameters pythonApplication() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setFlinkVersion("2.x");
        parameters.setProgramType(ProgramType.PYTHON);
        parameters.getMainJar().setResourceName("hdfs:///resources/python/word_count.py");
        return parameters;
    }

    private TaskExecutionContext pythonContext(FlinkParameters parameters, String localScript) {
        TaskExecutionContext context = buildTestTaskExecutionContext();
        ResourceContext.ResourceItem script = new ResourceContext.ResourceItem();
        script.setResourceAbsolutePathInStorage(parameters.getMainJar().getResourceName());
        script.setResourceAbsolutePathInLocal(localScript);
        context.getResourceContext().addResourceItem(script);
        return context;
    }

    @Test
    public void testFlink2PythonApplicationShipsMainFileAndRunsModule() {
        FlinkParameters parameters = pythonApplication();
        parameters.setOthers("-pyexec /opt/python3");
        parameters.setYarnQueue("analytics");
        parameters.setMainArgs("-p ${partitions} --input /data");
        TaskExecutionContext context = pythonContext(parameters, "/tmp/task's files/python/word_count.py");
        context.setPrepareParamsMap(
                Collections.singletonMap("partitions", new Property("partitions", null, null, "3")));

        Assertions.assertTrue(parameters.checkParameters());
        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -t yarn-application -Dtaskmanager.numberOfTaskSlots=4"
                        + " -Dyarn.application.name=demo-app-name -Djobmanager.memory.process.size=1024m"
                        + " -Dtaskmanager.memory.process.size=1024m -p 4 -Dyarn.application.queue=analytics"
                        + " -Dyarn.ship-files='/tmp/task'\\''s files/python/word_count.py'"
                        + " -pyexec /opt/python3 -pyfs word_count.py -pym word_count -- -- -- -p 3 --input /data",
                joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters)));
    }

    @Test
    public void testFlink2PythonApplicationProtectsScriptOptionsFromAllThreeParsers() {
        FlinkParameters parameters = pythonApplication();
        TaskExecutionContext context = pythonContext(parameters, "/opt/word_count.py");
        for (String scriptArgs : new String[]{"-p 3", "-pyexec custom", "--input /data"}) {
            parameters.setMainArgs(scriptArgs);
            List<String> command = FlinkArgsUtils.buildRunCommandLine(context, parameters);
            Assertions.assertEquals("word_count -- -- -- " + scriptArgs,
                    joinStringListWithSpace(command.subList(command.indexOf("-pym") + 1, command.size())));
        }
    }

    @Test
    public void testFlink2PythonApplicationPreservesPythonDependencies() {
        FlinkParameters parameters = pythonApplication();
        TaskExecutionContext context = pythonContext(parameters, "/opt/word_count.py");
        for (String option : new String[]{"-pyfs ", "--pyFiles=", "-Dpython.files="}) {
            parameters.setOthers("-pyexec python3 " + option + "'hdfs:///libs/helpers.zip,hdfs:///libs/more.py'");
            String command = joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters));
            Assertions.assertTrue(command.endsWith(" -Dyarn.ship-files='/opt/word_count.py'"
                    + " -pyexec python3 -pyfs word_count.py,'hdfs:///libs/helpers.zip,hdfs:///libs/more.py'"
                    + " -pym word_count"), command);
        }
    }

    @Test
    public void testFlink2PythonApplicationMergesQuotedDependencyOptions() {
        FlinkParameters parameters = pythonApplication();
        TaskExecutionContext context = pythonContext(parameters, "/opt/word_count.py");
        for (String option : new String[]{"-D'python.files=lib one.zip'", "-D \"python.files=lib one.zip\"",
                "'-pyfs' 'lib one.zip'", "--pyFiles=\"lib one.zip\""}) {
            parameters.setOthers("-pyexec python3 " + option + " -Dlabel=ok");
            String command = joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters));
            String files = option.contains("\"") ? "\"lib one.zip\"" : "'lib one.zip'";
            Assertions.assertTrue(command.endsWith("-pyexec python3 -pyfs word_count.py," + files
                    + " -Dlabel=ok -pym word_count"), command);
        }
    }

    @Test
    public void testFlink2PythonApplicationIgnoresFlagsInsideQuotedValues() {
        FlinkParameters parameters = pythonApplication();
        parameters.setOthers("-Dlabel='example -pym other' -Dnote=\"use -pyfs here -Dyarn.ship-files=a\"");
        TaskExecutionContext context = pythonContext(parameters, "/opt/word_count.py");
        String command = joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters));
        Assertions.assertTrue(command.endsWith(parameters.getOthers() + " -pyfs word_count.py -pym word_count"),
                command);
    }

    @Test
    public void testPythonScriptEntryPointOutsideFlink2Application() {
        FlinkParameters parameters = pythonApplication();
        TaskExecutionContext context = pythonContext(parameters, "/opt/word_count.py");
        parameters.setFlinkVersion(">=1.12");
        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run-application -t yarn-application -ys 4 -ynm demo-app-name"
                        + " -yjm 1024m -ytm 1024m -p 4 -py /opt/word_count.py",
                joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters)));

        parameters.setFlinkVersion("2.x");
        parameters.setDeployMode(FlinkDeployMode.LOCAL);
        Assertions.assertEquals("${FLINK_HOME}/bin/flink run -p 4 -py /opt/word_count.py",
                joinStringListWithSpace(FlinkArgsUtils.buildRunCommandLine(context, parameters)));
    }

    @Test
    public void testFlink2PythonApplicationRequiresAModuleFile() {
        FlinkParameters parameters = pythonApplication();
        for (String path : new String[]{"/opt/job.jar", "/opt/job.v2.py", "/tmp/a;b/job.py"}) {
            TaskExecutionContext context = pythonContext(parameters, path);
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> FlinkArgsUtils.buildRunCommandLine(context, parameters), path);
        }
    }

    @Test
    public void testFlink2PythonApplicationRejectsConflictingEntryOptions() {
        FlinkParameters parameters = pythonApplication();
        TaskExecutionContext context = pythonContext(parameters, "/opt/word_count.py");
        for (String option : new String[]{"-py other.py", "-pym other", "-pyfs deps.zip --pyFiles=more.zip",
                "-Dyarn.ship-files=/opt/deps", "-D'yarn.ship-files=/opt/deps'", "-D \"yarn.ship-files=/opt/deps\"",
                "\"-Dyarn.ship-files=/opt/deps\"", "'-D' 'yarn.ship-files=/opt/deps'", "'--pyModule' other",
                "-pyfs", "--pyFiles=", "-pyfs ''", "-pyfs -pyexec python3"}) {
            parameters.setOthers("-pyexec python3 " + option);
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> FlinkArgsUtils.buildRunCommandLine(context, parameters), option);
        }
    }

    @Test
    public void testFlink2RejectsPerJobAndRetainsLocalMode() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.CLUSTER);
        parameters.setFlinkVersion("2.x");
        Assertions.assertFalse(parameters.checkParameters());
        parameters.setDeployMode(null);
        Assertions.assertFalse(parameters.checkParameters());
        parameters.setDeployMode(FlinkDeployMode.LOCAL);
        Assertions.assertTrue(parameters.checkParameters());
        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(
                        FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), parameters)));
    }

    @Test
    public void testFlink1KeepsCustomTargetWithoutAddingYarnOptions() {
        for (FlinkDeployMode mode : new FlinkDeployMode[]{FlinkDeployMode.LOCAL, FlinkDeployMode.STANDALONE}) {
            FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(mode);
            parameters.setFlinkVersion(">=1.12");
            parameters.setOthers("-t kubernetes-session -Dkubernetes.cluster-id=demo");
            parameters.setYarnQueue("default");

            Assertions.assertTrue(parameters.checkParameters());
            Assertions.assertEquals(
                    "${FLINK_HOME}/bin/flink run -p 4 -t kubernetes-session -Dkubernetes.cluster-id=demo"
                            + " -c org.example.Main /opt/job.jar",
                    joinStringListWithSpace(
                            FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), parameters)));
        }
    }

    @Test
    public void testFlink1ApplicationKeepsLegacyCommand() {
        FlinkParameters parameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.APPLICATION);
        parameters.setFlinkVersion(">=1.12");
        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run-application -t yarn-application -ys 4 -ynm demo-app-name"
                        + " -yjm 1024m -ytm 1024m -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(
                        FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), parameters)));
    }

    @Test
    public void testRunJarInClusterMode() {
        FlinkParameters flinkParameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.CLUSTER);
        flinkParameters.setFlinkVersion("1.11");
        List<String> commandLine1 =
                FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), flinkParameters);

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -m yarn-cluster -ys 4 -ynm demo-app-name -yjm 1024m -ytm 1024m -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(commandLine1));

        flinkParameters.setFlinkVersion("<1.10");
        List<String> commandLine2 =
                FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), flinkParameters);

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -m yarn-cluster -ys 4 -ynm demo-app-name -yjm 1024m -ytm 1024m -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(commandLine2));

        flinkParameters.setFlinkVersion(">=1.12");
        List<String> commandLine3 =
                FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), flinkParameters);

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -t yarn-per-job -ys 4 -ynm demo-app-name -yjm 1024m -ytm 1024m -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(commandLine3));
    }

    @Test
    public void testRunJarInLocalMode() {
        FlinkParameters flinkParameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.LOCAL);
        List<String> commandLine = FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), flinkParameters);

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/flink run -p 4 -c org.example.Main /opt/job.jar",
                joinStringListWithSpace(commandLine));
    }

    @Test
    public void testRunSql() {
        FlinkParameters flinkParameters = buildTestFlinkParametersWithDeployMode(FlinkDeployMode.CLUSTER);
        flinkParameters.setProgramType(ProgramType.SQL);
        List<String> commandLine = FlinkArgsUtils.buildRunCommandLine(buildTestTaskExecutionContext(), flinkParameters);

        Assertions.assertEquals(
                "${FLINK_HOME}/bin/sql-client.sh -i /tmp/execution/app-id_init.sql -f /tmp/execution/app-id_node.sql",
                joinStringListWithSpace(commandLine));
    }

    @Test
    public void testInitOptionsInLocalMode() {
        List<String> initOptions =
                FlinkArgsUtils.buildInitOptionsForSql(buildTestFlinkParametersWithDeployMode(FlinkDeployMode.LOCAL));
        Assertions.assertEquals(2, initOptions.size());
        Assertions.assertTrue(initOptions.contains("set execution.target=local"));
        Assertions.assertTrue(initOptions.contains("set parallelism.default=4"));
    }

    @Test
    public void testInitOptionsInClusterMode() throws Exception {
        List<String> initOptions = FlinkArgsUtils
                .buildInitOptionsForSql(buildTestFlinkParametersWithDeployMode(FlinkDeployMode.CLUSTER));
        Assertions.assertEquals(6, initOptions.size());
        Assertions.assertTrue(initOptions.contains("set execution.target=yarn-per-job"));
        Assertions.assertTrue(initOptions.contains("set taskmanager.numberOfTaskSlots=4"));
        Assertions.assertTrue(initOptions.contains("set yarn.application.name=demo-app-name"));
        Assertions.assertTrue(initOptions.contains("set jobmanager.memory.process.size=1024m"));
        Assertions.assertTrue(initOptions.contains("set taskmanager.memory.process.size=1024m"));
        Assertions.assertTrue(initOptions.contains("set parallelism.default=4"));
    }
}
