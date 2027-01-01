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

import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;

import org.apache.commons.lang3.StringUtils;
import org.apache.hadoop.fs.CommonConfigurationKeys;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.service.ServiceOperations;
import org.apache.hadoop.yarn.api.records.ApplicationId;
import org.apache.hadoop.yarn.api.records.ApplicationReport;
import org.apache.hadoop.yarn.api.records.FinalApplicationStatus;
import org.apache.hadoop.yarn.client.api.YarnClient;
import org.apache.hadoop.yarn.conf.YarnConfiguration;
import org.apache.hadoop.yarn.exceptions.YarnException;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import lombok.extern.slf4j.Slf4j;

/** Tracks the dedicated application returned by a single Flink SQL Client submission. */
@Slf4j
final class FlinkSqlYarnApplication {

    private static final Pattern CLUSTER_ID = Pattern.compile(
            "\\s*Cluster ID:\\s*(" + TaskConstants.YARN_APPLICATION_REGEX + ")\\s*");
    private static final Pattern ANSI_COLOR = Pattern.compile("\u001B\\[[0-9;]*m");
    private static final Pattern SQL_TOKEN = Pattern.compile(
            "'(?:''|[^'])*+'|\"(?:\"\"|[^\"])*+\"|`(?:``|[^`])*+`|--[^\\r\\n]*|/\\*[\\s\\S]*?\\*/|;");
    private static final Pattern OPTION = Pattern.compile(
            "(?i)(SET|RESET)\\s+['\"]?(execution\\.(?:target|runtime-mode))['\"]?(?:\\s*=\\s*['\"]?([\\w-]+)['\"]?)?");
    private static final Pattern JOB_STATEMENT = Pattern.compile(
            "(?is)^(?:\\(\\s*)*+(?:SELECT|WITH|VALUES|TABLE|INSERT|UPDATE|DELETE|MERGE|EXECUTE|BEGIN\\s+STATEMENT\\s+SET|CALL)\\b"
                    + "|^(?:CREATE(?:\\s+OR\\s+REPLACE)?|REPLACE)\\s+(?:TEMPORARY\\s+)?TABLE\\b.*\\bAS\\s+\\(?\\s*(?:SELECT|WITH|VALUES|TABLE)\\b");
    private static final String RUNTIME_MODE = "execution.runtime-mode";
    private static final int MAX_REPORT_FAILURES = 3;

    private final Set<String> clusterIds = new HashSet<>();
    private YarnClient client;
    private int reportFailures;
    private volatile Status status = Status.RUNNING;

    // Distinguish terminal YARN reports from monitoring failures when deciding whether to resubmit.
    private enum Status {

        RUNNING(TaskExecutionStatus.RUNNING_EXECUTION),
        SUCCEEDED(TaskExecutionStatus.SUCCESS),
        KILLED(TaskExecutionStatus.KILL),
        FAILED(TaskExecutionStatus.FAILURE),
        UNKNOWN_RESULT(TaskExecutionStatus.FAILURE),
        MONITORING_FAILED(TaskExecutionStatus.FAILURE);

        private final TaskExecutionStatus taskStatus;

        Status(TaskExecutionStatus taskStatus) {
            this.taskStatus = taskStatus;
        }
    }

    static boolean isBatchApplication(FlinkParameters parameters) {
        if (parameters.getProgramType() != ProgramType.SQL) {
            return false;
        }
        // The SQL Client chooses the deployment target before shipping the main script to the cluster.
        Map<String, String> init = readOptions(parameters.getInitScript());
        if (!FlinkConstants.FLINK_YARN_APPLICATION.equalsIgnoreCase(init.get("execution.target"))) {
            return false;
        }
        // The script can override the runtime mode before submitting its job. RESET restores the defaults
        // passed to the application, including an explicit mode from the initialization script.
        Map<String, String> script = readOptions(parameters.getRawScript());
        return "batch".equalsIgnoreCase(script.getOrDefault(RUNTIME_MODE, init.get(RUNTIME_MODE)));
    }

    private static Map<String, String> readOptions(String script) {
        if (StringUtils.isBlank(script)) {
            return Collections.emptyMap();
        }
        Map<String, String> options = new HashMap<>();
        StringBuilder statement = new StringBuilder();
        String source = script + "\n;";
        Matcher tokens = SQL_TOKEN.matcher(source);
        int start = 0;
        while (tokens.find()) {
            statement.append(source, start, tokens.start());
            start = tokens.end();
            String token = tokens.group();
            if (";".equals(token)) {
                String sql = statement.toString().trim();
                if (JOB_STATEMENT.matcher(sql).find()) {
                    break;
                }
                Matcher option = OPTION.matcher(sql);
                if ("RESET".equalsIgnoreCase(sql) || "RESET ALL".equalsIgnoreCase(sql)) {
                    options.clear();
                } else if (option.matches()) {
                    String key = option.group(2).toLowerCase(Locale.ROOT);
                    if ("RESET".equalsIgnoreCase(option.group(1))) {
                        options.remove(key);
                    } else if (option.group(3) != null) {
                        options.put(key, option.group(3));
                    }
                }
                statement.setLength(0);
            } else if (token.startsWith("--") || token.startsWith("/*")) {
                statement.append(' ');
            } else {
                statement.append(token);
            }
        }
        return options;
    }

    void collectClusterId(String line) {
        Matcher matcher = CLUSTER_ID.matcher(ANSI_COLOR.matcher(line).replaceAll(""));
        if (matcher.matches()) {
            clusterIds.add(matcher.group(1));
        }
    }

    List<String> getClusterIds() {
        return clusterIds.size() == 1 ? Collections.singletonList(clusterIds.iterator().next())
                : Collections.emptyList();
    }

    /** A retry inherits the previous application ID, even when only monitoring failed. */
    void resume(String id) {
        if (!id.matches(TaskConstants.YARN_APPLICATION_REGEX)) {
            throw new TaskException("Cannot reconcile an invalid or ambiguous YARN application ID");
        }
        clusterIds.add(id);
        poll(id);
    }

    boolean isRetryingReport() {
        return status == Status.RUNNING && reportFailures > 0;
    }

    boolean isMonitoringFailed() {
        return status == Status.MONITORING_FAILED;
    }

    boolean canResubmit(boolean failureRecovery) {
        return status == Status.FAILED || (failureRecovery && status == Status.KILLED);
    }

    // A retry already queried YARN to decide whether the previous application could be resumed.
    TaskExecutionStatus initialStatus(String id) {
        return client == null ? poll(id) : status.taskStatus;
    }

    TaskExecutionStatus poll(String id) {
        if (status != Status.RUNNING) {
            return status.taskStatus;
        }
        try {
            // Reuse the ResourceManager connection across polls.
            if (client == null) {
                client = YarnClient.createYarnClient();
                client.init(configuration());
                client.start();
            }
            ApplicationReport report = client.getApplicationReport(ApplicationId.fromString(id));
            reportFailures = 0;
            status = toStatus(report);
            log.info("Flink SQL application {} is {} with final status {}", id,
                    report.getYarnApplicationState(), report.getFinalApplicationStatus());
        } catch (IOException | YarnException e) {
            if (++reportFailures >= MAX_REPORT_FAILURES) {
                log.error("Failed to retrieve YARN application report for {} after {} attempts", id, reportFailures, e);
                status = Status.MONITORING_FAILED;
            } else {
                log.warn("Cannot retrieve YARN application report for {}, retrying on the next status check", id, e);
            }
        } catch (RuntimeException e) {
            log.error("Cannot monitor Flink SQL application {}", id, e);
            status = Status.MONITORING_FAILED;
        } finally {
            if (status != Status.RUNNING) {
                close();
            }
        }
        return status.taskStatus;
    }

    void close() {
        ServiceOperations.stopQuietly(client);
        client = null;
    }

    boolean isTerminated() {
        Status current = status;
        return current != Status.RUNNING && current != Status.MONITORING_FAILED;
    }

    private static Status toStatus(ApplicationReport report) {
        switch (report.getYarnApplicationState()) {
            case FINISHED:
                if (report.getFinalApplicationStatus() == FinalApplicationStatus.SUCCEEDED) {
                    return Status.SUCCEEDED;
                }
                if (report.getFinalApplicationStatus() == FinalApplicationStatus.KILLED) {
                    return Status.KILLED;
                }
                return report.getFinalApplicationStatus() == FinalApplicationStatus.FAILED
                        ? Status.FAILED
                        : Status.UNKNOWN_RESULT;
            case FAILED:
                return Status.FAILED;
            case KILLED:
                return Status.KILLED;
            default:
                return Status.RUNNING;
        }
    }

    private static YarnConfiguration configuration() {
        YarnConfiguration conf = new YarnConfiguration();
        if (conf.getResource(YarnConfiguration.YARN_SITE_CONFIGURATION_FILE) == null) {
            String directory =
                    StringUtils.firstNonBlank(System.getenv("YARN_CONF_DIR"), System.getenv("HADOOP_CONF_DIR"));
            if (directory == null && StringUtils.isNotBlank(System.getenv("HADOOP_HOME"))) {
                directory = Paths.get(System.getenv("HADOOP_HOME"), "etc", "hadoop").toString();
            }
            if (directory != null) {
                conf.addResource(
                        new Path(Paths.get(directory, YarnConfiguration.YARN_SITE_CONFIGURATION_FILE).toUri()));
            }
        }
        // Retry on the next poll instead of waiting for the YARN client's default 15 minute reconnect loop.
        conf.setInt(YarnConfiguration.RESOURCEMANAGER_CONNECT_MAX_WAIT_MS, 5000);
        conf.setInt(YarnConfiguration.RESOURCEMANAGER_CONNECT_RETRY_INTERVAL_MS, 1000);
        conf.setInt(CommonConfigurationKeys.IPC_CLIENT_CONNECT_TIMEOUT_KEY, 3000);
        conf.setInt(CommonConfigurationKeys.IPC_CLIENT_RPC_TIMEOUT_KEY, 5000);
        conf.setInt(CommonConfigurationKeys.IPC_CLIENT_CONNECT_MAX_RETRIES_KEY, 0);
        conf.setInt(CommonConfigurationKeys.IPC_CLIENT_CONNECT_MAX_RETRIES_ON_SOCKET_TIMEOUTS_KEY, 0);
        return conf;
    }
}
