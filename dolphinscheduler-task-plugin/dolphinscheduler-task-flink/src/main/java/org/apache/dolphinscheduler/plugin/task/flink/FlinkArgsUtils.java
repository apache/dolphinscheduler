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
import org.apache.dolphinscheduler.plugin.task.api.utils.ArgsUtils;
import org.apache.dolphinscheduler.plugin.task.api.utils.ParameterUtils;

import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class FlinkArgsUtils {

    private FlinkArgsUtils() {
        throw new IllegalStateException("Utility class");
    }

    private static final String LOCAL_DEPLOY_MODE = "local";
    private static final String FLINK_VERSION_BEFORE_1_10 = "<1.10";
    private static final String FLINK_VERSION_AFTER_OR_EQUALS_1_12 = ">=1.12";
    private static final String FLINK_VERSION_AFTER_OR_EQUALS_1_13 = ">=1.13";
    private static final Pattern PYTHON_MODULE_FILE = Pattern.compile("([A-Za-z_]\\w*)\\.py");
    // Keep quoted values and escaped spaces in the same argument.
    private static final Pattern CLI_ARGUMENT = Pattern.compile(
            "(?:[^\\s'\"\\\\]++|'[^']*'|\"(?:[^\"\\\\]++|\\\\.)*+\"|\\\\.)++");

    /**
     *  default flink deploy mode
     */
    public static final FlinkDeployMode DEFAULT_DEPLOY_MODE = FlinkDeployMode.CLUSTER;

    /**
     * build flink run command line
     *
     * @param param flink parameters
     * @return argument list
     */
    public static List<String> buildRunCommandLine(TaskExecutionContext taskExecutionContext, FlinkParameters param) {
        switch (param.getProgramType()) {
            case SQL:
                return buildRunCommandLineForSql(taskExecutionContext, param);
            default:
                return buildRunCommandLineForOthers(taskExecutionContext, param);
        }
    }

    /**
     * build flink cancel command line
     * @param taskExecutionContext
     * @return
     */
    public static List<String> buildCancelCommandLine(TaskExecutionContext taskExecutionContext) {
        List<String> args = new ArrayList<>();
        args.add(FlinkConstants.FLINK_COMMAND);
        args.add(FlinkConstants.FLINK_CANCEL);
        args.add(taskExecutionContext.getAppIds());
        return args;
    }

    /**
     * build flink savepoint command line, the savepoint folder should be set in flink conf
     * @return
     */
    public static List<String> buildSavePointCommandLine(TaskExecutionContext taskExecutionContext) {
        List<String> args = new ArrayList<>();
        args.add(FlinkConstants.FLINK_COMMAND);
        args.add(FlinkConstants.FLINK_SAVEPOINT);
        args.add(taskExecutionContext.getAppIds());
        return args;
    }

    /**
     * build flink run command line for SQL
     *
     * @return argument list
     */
    private static List<String> buildRunCommandLineForSql(TaskExecutionContext taskExecutionContext,
                                                          FlinkParameters flinkParameters) {
        List<String> args = new ArrayList<>();

        args.add(FlinkConstants.FLINK_SQL_COMMAND);

        // -i
        String initScriptFilePath = FileUtils.getInitScriptFilePath(taskExecutionContext);
        args.add(FlinkConstants.FLINK_SQL_INIT_FILE);
        args.add(initScriptFilePath);

        // -f
        String scriptFilePath = FileUtils.getScriptFilePath(taskExecutionContext);
        args.add(FlinkConstants.FLINK_SQL_SCRIPT_FILE);
        args.add(scriptFilePath);

        String others = flinkParameters.getOthers();
        if (StringUtils.isNotEmpty(others)) {
            args.add(others);
        }
        return args;
    }

    public static List<String> buildInitOptionsForSql(FlinkParameters flinkParameters) {
        List<String> initOptions = new ArrayList<>();

        FlinkDeployMode deployMode =
                Optional.ofNullable(flinkParameters.getDeployMode()).orElse(FlinkDeployMode.CLUSTER);

        /**
         * Currently flink sql on yarn only supports yarn-per-job mode
         */
        if (FlinkDeployMode.LOCAL == deployMode) {
            // execution.target
            initOptions.add(String.format(FlinkConstants.FLINK_FORMAT_EXECUTION_TARGET, FlinkConstants.FLINK_LOCAL));
        } else if (FlinkDeployMode.STANDALONE == deployMode) {
            // standalone exec
        } else {
            // execution.target
            initOptions.add(
                    String.format(FlinkConstants.FLINK_FORMAT_EXECUTION_TARGET, FlinkConstants.FLINK_YARN_PER_JOB));

            // taskmanager.numberOfTaskSlots
            int slot = flinkParameters.getSlot();
            if (slot > 0) {
                initOptions.add(String.format(FlinkConstants.FLINK_FORMAT_TASKMANAGER_NUMBEROFTASKSLOTS, slot));
            }

            // yarn.application.name
            String appName = flinkParameters.getAppName();
            if (StringUtils.isNotEmpty(appName)) {
                initOptions.add(
                        String.format(FlinkConstants.FLINK_FORMAT_YARN_APPLICATION_NAME, ArgsUtils.escape(appName)));
            }

            // jobmanager.memory.process.size
            String jobManagerMemory = flinkParameters.getJobManagerMemory();
            if (StringUtils.isNotEmpty(jobManagerMemory)) {
                initOptions.add(
                        String.format(FlinkConstants.FLINK_FORMAT_JOBMANAGER_MEMORY_PROCESS_SIZE, jobManagerMemory));
            }

            // taskmanager.memory.process.size
            String taskManagerMemory = flinkParameters.getTaskManagerMemory();
            if (StringUtils.isNotEmpty(taskManagerMemory)) {
                initOptions.add(
                        String.format(FlinkConstants.FLINK_FORMAT_TASKMANAGER_MEMORY_PROCESS_SIZE, taskManagerMemory));
            }

            // yarn.application.queue
            String yarnQueue = flinkParameters.getYarnQueue();
            if (StringUtils.isNotEmpty(yarnQueue)) {
                initOptions.add(String.format(FlinkConstants.FLINK_FORMAT_YARN_APPLICATION_QUEUE, yarnQueue));
            }
        }

        // parallelism.default
        int parallelism = flinkParameters.getParallelism();
        if (parallelism > 0) {
            initOptions.add(String.format(FlinkConstants.FLINK_FORMAT_PARALLELISM_DEFAULT, parallelism));
        }

        return initOptions;
    }

    private static List<String> buildRunCommandLineForOthers(TaskExecutionContext taskExecutionContext,
                                                             FlinkParameters flinkParameters) {
        List<String> args = new ArrayList<>();

        args.add(FlinkConstants.FLINK_COMMAND);
        FlinkDeployMode deployMode = Optional.ofNullable(flinkParameters.getDeployMode()).orElse(DEFAULT_DEPLOY_MODE);
        String flinkVersion = flinkParameters.getFlinkVersion();
        // build run command
        switch (deployMode) {
            case CLUSTER:
                if (FLINK_VERSION_AFTER_OR_EQUALS_1_12.equals(flinkVersion)
                        || FLINK_VERSION_AFTER_OR_EQUALS_1_13.equals(flinkVersion)) {
                    args.add(FlinkConstants.FLINK_RUN); // run
                    args.add(FlinkConstants.FLINK_EXECUTION_TARGET); // -t
                    args.add(FlinkConstants.FLINK_YARN_PER_JOB); // yarn-per-job
                } else {
                    args.add(FlinkConstants.FLINK_RUN); // run
                    args.add(FlinkConstants.FLINK_RUN_MODE); // -m
                    args.add(FlinkConstants.FLINK_YARN_CLUSTER); // yarn-cluster
                }
                break;
            case APPLICATION:
                args.add(flinkParameters.usesFlink2Cli() ? FlinkConstants.FLINK_RUN
                        : FlinkConstants.FLINK_RUN_APPLICATION);
                args.add(FlinkConstants.FLINK_EXECUTION_TARGET); // -t
                args.add(FlinkConstants.FLINK_YARN_APPLICATION); // yarn-application
                break;
            case LOCAL:
                args.add(FlinkConstants.FLINK_RUN); // run
                break;
            case STANDALONE:
                args.add(FlinkConstants.FLINK_RUN); // run
                break;
        }

        String others = flinkParameters.getOthers();

        // build args
        switch (deployMode) {
            case CLUSTER:
            case APPLICATION:
                if (flinkParameters.usesFlink2Cli()) {
                    addFlink2ApplicationOptions(args, flinkParameters);
                    break;
                }
                int slot = flinkParameters.getSlot();
                if (slot > 0) {
                    args.add(FlinkConstants.FLINK_YARN_SLOT);
                    args.add(String.format("%d", slot)); // -ys
                }

                String appName = flinkParameters.getAppName();
                if (StringUtils.isNotEmpty(appName)) { // -ynm
                    args.add(FlinkConstants.FLINK_APP_NAME);
                    args.add(ArgsUtils.escape(appName));
                }

                // judge flink version, the parameter -yn has removed from flink 1.10
                if (flinkVersion == null || FLINK_VERSION_BEFORE_1_10.equals(flinkVersion)) {
                    int taskManager = flinkParameters.getTaskManager();
                    if (taskManager > 0) { // -yn
                        args.add(FlinkConstants.FLINK_TASK_MANAGE);
                        args.add(String.format("%d", taskManager));
                    }
                }
                String jobManagerMemory = flinkParameters.getJobManagerMemory();
                if (StringUtils.isNotEmpty(jobManagerMemory)) {
                    args.add(FlinkConstants.FLINK_JOB_MANAGE_MEM);
                    args.add(jobManagerMemory); // -yjm
                }

                String taskManagerMemory = flinkParameters.getTaskManagerMemory();
                if (StringUtils.isNotEmpty(taskManagerMemory)) { // -ytm
                    args.add(FlinkConstants.FLINK_TASK_MANAGE_MEM);
                    args.add(taskManagerMemory);
                }

                break;
            case LOCAL:
                break;
            case STANDALONE:
                break;
        }

        int parallelism = flinkParameters.getParallelism();
        if (parallelism > 0) {
            args.add(FlinkConstants.FLINK_PARALLELISM);
            args.add(String.format("%d", parallelism)); // -p
        }

        boolean pythonApplication = flinkParameters.usesFlink2PythonApplication();
        if (!pythonApplication && StringUtils.isNotEmpty(others)) {
            args.add(others);
        }

        // determine yarn queue
        determinedYarnQueue(args, flinkParameters, deployMode, flinkVersion);
        ProgramType programType = flinkParameters.getProgramType();
        String mainClass = flinkParameters.getMainClass();
        if (programType != null && programType != ProgramType.PYTHON && StringUtils.isNotEmpty(mainClass)) {
            args.add(FlinkConstants.FLINK_MAIN_CLASS); // -c
            args.add(flinkParameters.getMainClass()); // main class
        }

        ResourceInfo mainJar = flinkParameters.getMainJar();
        if (mainJar != null) {
            ResourceContext resourceContext = taskExecutionContext.getResourceContext();
            String mainFile =
                    resourceContext.getResourceItem(mainJar.getResourceName()).getResourceAbsolutePathInLocal();
            if (pythonApplication) {
                addPythonApplicationEntryPoint(args, mainFile, StringUtils.defaultString(others));
            } else {
                if (ProgramType.PYTHON == programType) {
                    args.add(FlinkConstants.FLINK_PYTHON);
                }
                args.add(flinkParameters.usesFlink2Cli() && !mainFile.matches("[\\w./-]+")
                        ? quotePath(mainFile)
                        : mainFile);
            }
        }

        String mainArgs = flinkParameters.getMainArgs();
        if (StringUtils.isNotEmpty(mainArgs)) {
            if (pythonApplication) {
                // Each Flink parser consumes one separator before passing the remaining arguments on.
                args.add("--"); // CliFrontend on the Worker
                args.add("--"); // ProgramOptionsUtils.configurePythonExecution on the JobManager
                args.add("--"); // PythonDriver
            }
            Map<String, Property> paramsMap = taskExecutionContext.getPrepareParamsMap();
            args.add(ParameterUtils.convertParameterPlaceholders(mainArgs, ParameterUtils.convert(paramsMap)));
        }

        return args;
    }

    private static String quotePath(String path) {
        return ArgsUtils.wrapperSingleQuotes(path.replace("'", "'\\''"));
    }

    private static void addPythonApplicationEntryPoint(List<String> args, String script, String others) {
        String fileName = new File(script).getName();
        Matcher module = PYTHON_MODULE_FILE.matcher(fileName);
        if (!module.matches() || script.contains(";")) {
            throw new IllegalArgumentException(
                    "Use a Python module file such as word_count.py in a path without semicolons: " + script);
        }
        // YARN localizes the file by name. The JobManager cannot use the Worker's absolute path.
        args.add(FlinkConstants.FLINK_YARN_SHIP_FILES + "=" + quotePath(script));
        addPythonFiles(args, fileName, others);
        args.add(FlinkConstants.FLINK_PYTHON_MODULE);
        args.add(module.group(1));
    }

    private static void addPythonFiles(List<String> args, String fileName, String others) {
        // Flink takes only the first -pyfs and it overrides -Dpython.files. Keep one combined list.
        Matcher arguments = CLI_ARGUMENT.matcher(others);
        String combined = null;
        while (arguments.find()) {
            int start = arguments.start();
            String argument = arguments.group();
            if ("-D".equals(unquoteOption(argument)) && arguments.find()) {
                argument = "-D" + arguments.group();
            }
            String key = StringUtils.substringBefore(argument, "=");
            String option = unquoteOption(key);
            if (StringUtils.equalsAny(option, FlinkConstants.FLINK_PYTHON, "--python",
                    FlinkConstants.FLINK_PYTHON_MODULE, "--pyModule", FlinkConstants.FLINK_YARN_SHIP_FILES)) {
                throw new IllegalArgumentException("Remove " + option
                        + " from optional parameters. The selected Python file defines the YARN application entry point.");
            }
            if (!StringUtils.equalsAny(option, FlinkConstants.FLINK_PYTHON_FILES, "--pyFiles", "-Dpython.files")) {
                continue;
            }
            if (combined != null) {
                throw new IllegalArgumentException(
                        "Specify Python dependencies in a single comma-separated -pyfs list.");
            }
            String files;
            if (key.length() < argument.length()) {
                // Retain quotes around the whole assignment, e.g. -D'python.files=lib one.zip'.
                files = key.replaceAll("[^'\"]", "") + argument.substring(key.length() + 1);
            } else {
                files = arguments.find() ? arguments.group() : "";
            }
            String value = unquoteOption(files);
            if (StringUtils.isBlank(value) || value.startsWith("-")) {
                throw new IllegalArgumentException("Missing file list for " + option);
            }
            combined = others.substring(0, start) + FlinkConstants.FLINK_PYTHON_FILES + " "
                    + fileName + "," + files + others.substring(arguments.end());
        }
        if (combined != null) {
            args.add(combined);
            return;
        }
        if (StringUtils.isNotEmpty(others)) {
            args.add(others);
        }
        args.add(FlinkConstants.FLINK_PYTHON_FILES);
        args.add(fileName);
    }

    private static String unquoteOption(String token) {
        return StringUtils.replaceChars(token, "'\"\\", null);
    }

    // Flink 2 uses the generic CLI for -t yarn-application. Pass resource settings as dynamic properties.
    private static void addFlink2ApplicationOptions(List<String> args, FlinkParameters parameters) {
        if (parameters.getSlot() > 0) {
            args.add("-Dtaskmanager.numberOfTaskSlots=" + parameters.getSlot());
        }
        if (StringUtils.isNotEmpty(parameters.getAppName())) {
            args.add("-Dyarn.application.name=" + ArgsUtils.escape(parameters.getAppName()));
        }
        addProcessMemory(args, "jobmanager.memory.process.size", parameters.getJobManagerMemory());
        addProcessMemory(args, "taskmanager.memory.process.size", parameters.getTaskManagerMemory());
    }

    private static void addProcessMemory(List<String> args, String key, String memory) {
        String size = StringUtils.trimToEmpty(memory);
        if (!size.isEmpty()) {
            // The legacy YARN CLI interprets a unitless value as MiB.
            args.add("-D" + key + "=" + (StringUtils.isNumeric(size) ? size + "m" : ArgsUtils.escape(size)));
        }
    }

    private static void determinedYarnQueue(List<String> args, FlinkParameters flinkParameters,
                                            FlinkDeployMode deployMode, String flinkVersion) {
        switch (deployMode) {
            case CLUSTER:
                if (FLINK_VERSION_AFTER_OR_EQUALS_1_12.equals(flinkVersion)
                        || FLINK_VERSION_AFTER_OR_EQUALS_1_13.equals(flinkVersion)) {
                    doAddQueue(args, flinkParameters, FlinkConstants.FLINK_YARN_QUEUE_FOR_TARGETS);
                } else {
                    doAddQueue(args, flinkParameters, FlinkConstants.FLINK_YARN_QUEUE_FOR_MODE);
                }
                break;
            case APPLICATION:
                doAddQueue(args, flinkParameters, FlinkConstants.FLINK_YARN_QUEUE_FOR_TARGETS);
                break;
        }
    }

    private static void doAddQueue(List<String> args, FlinkParameters flinkParameters, String option) {
        String others = flinkParameters.getOthers();
        if (StringUtils.isEmpty(others) || !others.contains(option)) {
            String yarnQueue = flinkParameters.getYarnQueue();
            if (StringUtils.isNotEmpty(yarnQueue)) {
                switch (option) {
                    case FlinkConstants.FLINK_YARN_QUEUE_FOR_TARGETS:
                        args.add(String.format(FlinkConstants.FLINK_YARN_QUEUE_FOR_TARGETS + "=%s", yarnQueue));
                        break;
                    case FlinkConstants.FLINK_YARN_QUEUE_FOR_MODE:
                        args.add(FlinkConstants.FLINK_YARN_QUEUE_FOR_MODE);
                        args.add(yarnQueue);
                        break;
                }
            }
        }
    }

}
