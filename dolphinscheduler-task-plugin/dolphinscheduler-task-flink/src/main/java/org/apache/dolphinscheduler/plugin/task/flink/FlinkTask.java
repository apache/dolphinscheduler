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

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.AbstractYarnTask;
import org.apache.dolphinscheduler.plugin.task.api.ShellCommandExecutor;
import org.apache.dolphinscheduler.plugin.task.api.TaskCallBack;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.model.ApplicationInfo;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.model.TaskResponse;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;
import org.apache.dolphinscheduler.plugin.task.api.shell.IShellInterceptorBuilder;
import org.apache.dolphinscheduler.plugin.task.api.shell.ShellInterceptorBuilderFactory;
import org.apache.dolphinscheduler.plugin.task.api.utils.ParameterUtils;
import org.apache.dolphinscheduler.plugin.task.api.utils.ProcessUtils;

import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class FlinkTask extends AbstractYarnTask {

    private FlinkParameters flinkParameters;

    private TaskExecutionContext taskExecutionContext;

    private volatile FlinkSqlYarnApplication sqlApplication;
    private TaskCallBack taskCallBack;
    private int clientExitCode = TaskConstants.EXIT_CODE_SUCCESS;
    private volatile boolean cancelDuringSubmission;
    private boolean submissionFinished;
    private boolean killRequested;

    /**
     * rules for flink application ID
     */
    protected static final Pattern FLINK_APPLICATION_REGEX = Pattern.compile(TaskConstants.FLINK_APPLICATION_REGEX);

    public FlinkTask(TaskExecutionContext taskExecutionContext) {
        super(taskExecutionContext);
        this.taskExecutionContext = taskExecutionContext;
    }

    @Override
    public void init() {

        flinkParameters = JSONUtils.parseObject(taskExecutionContext.getTaskParams(), FlinkParameters.class);
        log.info("Initialize flink task params {}", JSONUtils.toPrettyJsonString(flinkParameters));

        if (flinkParameters == null || !flinkParameters.checkParameters()) {
            throw new RuntimeException("flink task params is not valid");
        }
        resolveScriptParameters(flinkParameters);
        if (FlinkSqlYarnApplication.isBatchApplication(flinkParameters)) {
            sqlApplication = new FlinkSqlYarnApplication();
        }
    }

    /**
     * create command
     *
     * @return command
     */
    @Override
    protected String getScript() {
        return buildScript(flinkParameters);
    }

    @Override
    public List<String> getApplicationIds() {
        return sqlApplication == null ? super.getApplicationIds() : sqlApplication.getClusterIds();
    }

    @Override
    public void handle(TaskCallBack taskCallBack) {
        if (sqlApplication == null) {
            super.handle(taskCallBack);
            return;
        }
        // AbstractYarnTask.handle runs the shell directly and bypasses the remote task hooks.
        this.taskCallBack = taskCallBack;
        try {
            String previousId = taskExecutionContext.getAppIds();
            if (StringUtils.isNotEmpty(previousId) && sqlApplication.resume(previousId)) {
                log.info("Resuming Flink SQL application {} without resubmitting the script", previousId);
                setAppIds(previousId);
            } else {
                if (cancelDuringSubmission) {
                    setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
                    return;
                }
                if (StringUtils.isNotEmpty(previousId)) {
                    log.info("Previous Flink SQL application {} failed on YARN, submitting a new application",
                            previousId);
                    taskExecutionContext.setAppIds(null);
                    sqlApplication = new FlinkSqlYarnApplication();
                }
                submitApplication();
            }
            if (finishSubmission()) {
                trackApplicationStatus();
            }
        } finally {
            this.taskCallBack = null;
            sqlApplication.close();
        }
    }

    @Override
    public void submitApplication() {
        try {
            IShellInterceptorBuilder<?, ?> builder = ShellInterceptorBuilderFactory.newBuilder()
                    .properties(ParameterUtils.convert(taskExecutionContext.getPrepareParamsMap()))
                    .appendScript(getScript().replace("\r\n", System.lineSeparator()));
            TaskResponse response = new ShellCommandExecutor(taskExecutionContext)
                    .run(builder, taskCallBack, sqlApplication::collectClusterId);
            setAppIds(String.join(TaskConstants.COMMA, getApplicationIds()));
            clientExitCode = response.getExitStatusCode();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TaskException("Flink SQL submission interrupted", e);
        } catch (Exception e) {
            throw new TaskException("Failed to submit Flink SQL application", e);
        }
    }

    private synchronized boolean finishSubmission() {
        submissionFinished = true;
        // The SQL client has exited. Its PID must not be used to cancel a detached application.
        taskExecutionContext.setProcessId(0);
        setProcessId(0);
        taskExecutionContext.setAppIds(getAppIds());
        if (StringUtils.isEmpty(getAppIds())) {
            log.error("Expected exactly one YARN Cluster ID from the Flink SQL client");
            setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
            return false;
        }
        if (taskCallBack != null) {
            taskCallBack.updateRemoteApplicationInfo(taskExecutionContext.getTaskInstanceId(),
                    new ApplicationInfo(getAppIds()));
        }
        if (cancelDuringSubmission) {
            requestApplicationKill();
        } else if (clientExitCode != TaskConstants.EXIT_CODE_SUCCESS
                && clientExitCode != TaskConstants.EXIT_CODE_KILL
                && clientExitCode != TaskConstants.EXIT_CODE_HARD_KILL
                && clientExitCode != TaskConstants.EXIT_CODE_SIGINT_KILL) {
            setExitStatusCode(clientExitCode);
            return false;
        }
        return true;
    }

    @Override
    public void trackApplicationStatus() {
        try {
            TaskExecutionStatus status = sqlApplication.initialStatus(getAppIds());
            while (status.isRunning()) {
                waitForNextPoll();
                status = sqlApplication.poll(getAppIds());
            }
            if (status.isSuccess()) {
                setExitStatusCode(TaskConstants.EXIT_CODE_SUCCESS);
            } else if (status.isKill()) {
                setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
            } else {
                setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TaskException("Interrupted while tracking Flink SQL application " + getAppIds(), e);
        }
    }

    void waitForNextPoll() throws InterruptedException {
        Thread.sleep(TaskConstants.DEFAULT_LOOP_STATUS_INTERVAL.toMillis());
    }

    @Override
    public synchronized void cancelApplication() {
        if (sqlApplication == null) {
            super.cancelApplication();
        } else if (!submissionFinished) {
            // The SQL client may still be writing the Cluster ID. Drain its output before targeting YARN.
            cancelDuringSubmission = true;
            if (!ProcessUtils.kill(taskExecutionContext)) {
                throw new TaskException("Failed to stop the Flink SQL client");
            }
        } else if (StringUtils.isNotEmpty(getAppIds())) {
            requestApplicationKill();
        }
    }

    private void requestApplicationKill() {
        if (killRequested || sqlApplication.isTerminated()) {
            return;
        }
        ProcessUtils.cancelApplication(taskExecutionContext, getAppIds());
        // A successful request is not a terminal state. Keep polling until YARN confirms it.
        killRequested = true;
    }

    /**
     * Apply parameter replacement to initScript/rawScript, generate script files and build run command.
     *
     * @param params flink parameters
     * @return run command string
     */
    protected String buildScriptWithParameterReplacement(FlinkParameters params) {
        resolveScriptParameters(params);
        return buildScript(params);
    }

    private void resolveScriptParameters(FlinkParameters params) {
        Map<String, Property> paramsMap = taskExecutionContext.getPrepareParamsMap();
        Map<String, String> stringParams = ParameterUtils.convert(paramsMap);

        if (StringUtils.isNotBlank(params.getInitScript())) {
            params.setInitScript(
                    ParameterUtils.convertParameterPlaceholders(params.getInitScript(), stringParams));
        }
        if (StringUtils.isNotBlank(params.getRawScript())) {
            params.setRawScript(
                    ParameterUtils.convertParameterPlaceholders(params.getRawScript(), stringParams));
        }
    }

    private String buildScript(FlinkParameters params) {
        FileUtils.generateScriptFile(taskExecutionContext, params);
        List<String> args = FlinkArgsUtils.buildRunCommandLine(taskExecutionContext, params);
        return args.stream().collect(Collectors.joining(" "));
    }

    @Override
    public AbstractParameters getParameters() {
        return flinkParameters;
    }

    /**
     * find app id
     *
     * @param line line
     * @return appid
     */
    protected String findAppId(String line) {
        Matcher matcher = FLINK_APPLICATION_REGEX.matcher(line);
        if (matcher.find()) {
            String str = matcher.group();
            return str.substring(6);
        }
        return null;
    }
}
