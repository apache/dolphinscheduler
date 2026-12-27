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
import org.apache.dolphinscheduler.plugin.task.api.TaskCallBack;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.model.ApplicationInfo;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;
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
    private volatile boolean cancelled;
    private boolean submissionFinished;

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
    }

    /**
     * create command
     *
     * @return command
     */
    @Override
    protected String getScript() {
        String script = buildScriptWithParameterReplacement(flinkParameters);
        if (FlinkSqlYarnApplication.isBatchApplication(flinkParameters)) {
            sqlApplication = new FlinkSqlYarnApplication();
        }
        return script;
    }

    @Override
    protected void onProcessOutput(String line) {
        if (sqlApplication != null) {
            sqlApplication.collectClusterId(line);
        }
    }

    @Override
    public List<String> getApplicationIds() {
        return sqlApplication == null ? super.getApplicationIds() : sqlApplication.getClusterIds();
    }

    @Override
    public void handle(TaskCallBack taskCallBack) {
        super.handle(taskCallBack);
        if (sqlApplication != null) {
            finishSubmission(taskCallBack);
        }
    }

    private synchronized void finishSubmission(TaskCallBack taskCallBack) {
        submissionFinished = true;
        // The SQL client has exited. Its PID must not be used to cancel a detached application.
        taskExecutionContext.setProcessId(0);
        setProcessId(0);
        taskExecutionContext.setAppIds(getAppIds());
        if (StringUtils.isEmpty(getAppIds())) {
            if (super.getExitStatus().isSuccess()) {
                log.error("Expected exactly one YARN Cluster ID from the Flink SQL client");
                setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
            }
            return;
        }
        if (cancelled) {
            ProcessUtils.cancelApplication(taskExecutionContext);
        } else if (taskCallBack != null) {
            taskCallBack.updateRemoteApplicationInfo(taskExecutionContext.getTaskInstanceId(),
                    new ApplicationInfo(getAppIds()));
        }
    }

    @Override
    public TaskExecutionStatus getExitStatus() {
        TaskExecutionStatus clientStatus = super.getExitStatus();
        if (sqlApplication == null) {
            return clientStatus;
        }
        if (cancelled) {
            return TaskExecutionStatus.KILL;
        }
        if (!clientStatus.isSuccess()) {
            return clientStatus;
        }
        TaskExecutionStatus status = sqlApplication.poll(getAppIds());
        return cancelled ? TaskExecutionStatus.KILL : status;
    }

    @Override
    public synchronized void cancelApplication() {
        if (sqlApplication == null) {
            super.cancelApplication();
        } else if (!cancelled) {
            cancelled = true;
            sqlApplication.cancel();
            // Never fall back to scanning SQL text or previous attempts for IDs to kill.
            if (!submissionFinished) {
                ProcessUtils.kill(taskExecutionContext);
            } else if (StringUtils.isNotEmpty(getAppIds())) {
                ProcessUtils.cancelApplication(taskExecutionContext);
            }
        }
    }

    /**
     * Apply parameter replacement to initScript/rawScript, generate script files and build run command.
     *
     * @param params flink parameters
     * @return run command string
     */
    protected String buildScriptWithParameterReplacement(FlinkParameters params) {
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
