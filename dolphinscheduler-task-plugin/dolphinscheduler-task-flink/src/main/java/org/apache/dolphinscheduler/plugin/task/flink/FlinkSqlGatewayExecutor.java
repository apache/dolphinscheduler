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
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.SqlSourceType;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.resource.ResourceContext;
import org.apache.dolphinscheduler.plugin.task.api.utils.ParameterUtils;

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import lombok.extern.slf4j.Slf4j;

/**
 * Submits Flink SQL to a remote SQL Gateway.
 *
 * <p>Primary transport is JDBC ({@code flink-sql-jdbc-driver-bundle}, scope provided). The Java 8
 * driver negotiates the gateway REST version on connect and aborts when the gateway advertises a
 * version its enum does not know (e.g. a Flink 2.3 gateway listing V4). In that case this executor
 * falls back to speaking gateway REST v1 directly (see {@link FlinkSqlGatewayRestClient}), whose
 * wire contract has been stable from Flink 1.18 through the 2.x line.
 *
 * <p>Kept off {@link org.apache.dolphinscheduler.plugin.task.api.AbstractYarnTask#handle}
 * so the sql-client.sh path is not involved.
 */
@Slf4j
public class FlinkSqlGatewayExecutor {

    static final String DML_SYNC_SQL = "SET 'table.dml-sync'='true'";

    private static final long REST_STATUS_POLL_INTERVAL_MILLIS = 500;

    private final TaskExecutionContext taskExecutionContext;
    private final FlinkParameters parameters;
    private final FlinkTask task;

    private final Object lock = new Object();
    private volatile boolean killed;
    private volatile Connection connection;
    private volatile Statement statement;

    // REST fallback state (active only when the JDBC driver cannot negotiate the gateway versions)
    private volatile boolean restMode;
    private volatile FlinkSqlGatewayRestClient restClient;
    private volatile String restSessionHandle;
    private volatile String restOperationHandle;

    public FlinkSqlGatewayExecutor(TaskExecutionContext taskExecutionContext,
                                   FlinkParameters parameters,
                                   FlinkTask task) {
        this.taskExecutionContext = taskExecutionContext;
        this.parameters = parameters;
        this.task = task;
    }

    public void handle() throws TaskException {
        try {
            if (stopIfKilled()) {
                return;
            }
            String jdbcUrl = resolvePlaceholderParams(parameters.getFlinkJdbcUrl());
            Properties props = parameters.toJdbcProperties();
            if (!restMode) {
                log.info("Connecting flink sql gateway with jdbcUrl: {}", jdbcUrl);
                try {
                    Connection opened = DriverManager.getConnection(jdbcUrl, props);
                    synchronized (lock) {
                        if (killed) {
                            closeQuietly(opened);
                            task.setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
                            return;
                        }
                        connection = opened;
                        statement = connection.createStatement();
                    }
                } catch (Exception e) {
                    if (!isRestVersionNegotiationFailure(e)) {
                        throw e;
                    }
                    log.info(
                            "JDBC driver cannot negotiate the gateway REST version list (gateway advertises a version the Java 8 driver enum does not know), falling back to gateway REST v1 transport");
                    restMode = true;
                }
            }
            if (restMode) {
                openRestSessionIfNeeded();
            }

            executeAndInterpret(DML_SYNC_SQL, "sync");
            executeScriptIfPresent(resolveScriptContent(parameters.getInitScriptType(),
                    parameters.getInitScript(), parameters.getInitScriptResourceList()), "init");
            executeScriptIfPresent(resolveScriptContent(parameters.getRawScriptType(),
                    parameters.getRawScript(), parameters.getResourceList()), "main");

            if (stopIfKilled()) {
                return;
            }
            task.setExitStatusCode(TaskConstants.EXIT_CODE_SUCCESS);
        } catch (Exception e) {
            if (killed || task.getExitStatusCode() == TaskConstants.EXIT_CODE_KILL) {
                log.info("flink sql gateway task has been killed");
                task.setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
                return;
            }
            task.setExitStatusCode(TaskConstants.EXIT_CODE_FAILURE);
            throw new TaskException("Execute flink sql gateway task failed", e);
        } finally {
            if (restMode && killed) {
                cancelRestOperationQuietly();
            }
            closeRestSessionQuietly();
            closeQuietly(statement);
            closeQuietly(connection);
        }
    }

    public void cancel() throws TaskException {
        if (restMode) {
            String toCancel;
            synchronized (lock) {
                killed = true;
                task.setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
                toCancel = restOperationHandle;
            }
            try {
                if (restClient != null && restSessionHandle != null && toCancel != null) {
                    restClient.cancelOperation(restSessionHandle, toCancel);
                }
            } catch (Exception e) {
                throw new TaskException("Cancel flink sql gateway task failed", e);
            }
            return;
        }
        Statement toCancel;
        Connection toClose;
        synchronized (lock) {
            killed = true;
            task.setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
            toCancel = statement;
            toClose = connection;
        }
        try {
            if (toCancel != null) {
                toCancel.cancel();
            }
        } catch (Exception e) {
            throw new TaskException("Cancel flink sql gateway task failed", e);
        } finally {
            closeQuietly(toCancel);
            closeQuietly(toClose);
        }
    }

    /**
     * A submitted job is success only after a terminal FINISHED status.
     * FAILED / CANCELED after a successful submit is still a task failure.
     * A sequence that never reaches a terminal state is not success.
     */
    static SubmitOutcome interpretStatusSequence(List<String> statuses) {
        if (statuses == null || statuses.isEmpty()) {
            return SubmitOutcome.NOT_FINISHED;
        }
        SubmitOutcome outcome = SubmitOutcome.NOT_FINISHED;
        for (String status : statuses) {
            if (status == null) {
                continue;
            }
            String normalized = status.trim().toUpperCase(Locale.ROOT);
            if ("FAILED".equals(normalized) || "CANCELED".equals(normalized) || "CANCELLED".equals(normalized)) {
                return SubmitOutcome.FAILURE;
            }
            if ("FINISHED".equals(normalized)) {
                outcome = SubmitOutcome.SUCCESS;
            }
        }
        return outcome;
    }

    /**
     * A job-id column alone means the statement was accepted, not that the batch finished.
     * The caller must confirm the job reached a terminal FINISHED state via
     * {@link #awaitJobTerminalState(String)}; this method only classifies the result shape.
     */
    static SubmitOutcome interpretSubmitResult(boolean hasResultSet, boolean jobIdOnly, boolean statusPresent,
                                               List<String> statuses) {
        if (!hasResultSet) {
            return SubmitOutcome.SUCCESS;
        }
        if (statusPresent) {
            return interpretStatusSequence(statuses);
        }
        if (jobIdOnly) {
            return SubmitOutcome.JOB_SUBMITTED;
        }
        return SubmitOutcome.SUCCESS;
    }

    private boolean stopIfKilled() {
        if (!killed) {
            return false;
        }
        task.setExitStatusCode(TaskConstants.EXIT_CODE_KILL);
        return true;
    }

    private String resolvePlaceholderParams(String content) {
        if (content == null) {
            return null;
        }
        Map<String, Property> paramsMap = taskExecutionContext.getPrepareParamsMap();
        Map<String, String> stringParams = ParameterUtils.convert(paramsMap);
        return ParameterUtils.convertParameterPlaceholders(content, stringParams);
    }

    private String resolveScriptContent(SqlSourceType scriptType, String inlineScript,
                                        List<ResourceInfo> resourceList) throws Exception {
        if (scriptType == SqlSourceType.FILE && resourceList != null && !resourceList.isEmpty()) {
            String resourceName = resourceList.get(0).getResourceName();
            ResourceContext resourceContext = taskExecutionContext.getResourceContext();
            String localPath = resourceContext.getResourceItem(resourceName).getResourceAbsolutePathInLocal();
            String content = FileUtils.readFileToString(new File(localPath), StandardCharsets.UTF_8);
            log.info("Load sql script from resource file: {}, {} chars", localPath, content.length());
            return resolvePlaceholderParams(content);
        }
        if (scriptType == SqlSourceType.SCRIPT && StringUtils.isNotBlank(inlineScript)) {
            return resolvePlaceholderParams(inlineScript);
        }
        return inlineScript;
    }

    private void executeScriptIfPresent(String script, String tag) throws Exception {
        if (StringUtils.isBlank(script)) {
            return;
        }
        List<String> sqlList = splitSql(script, parameters.getStatementSeparator());
        for (int i = 0; i < sqlList.size(); i++) {
            if (stopIfKilled()) {
                return;
            }
            String sql = sqlList.get(i);
            String trimmed = stripLeadingCommentsAndBlanks(sql == null ? "" : sql);
            if (trimmed.isEmpty()) {
                continue;
            }
            if (disablesDmlSync(trimmed)) {
                // The executor enforces synchronous DML by injecting dml-sync=true before the
                // scripts; a script statement that turns it back off would make a later INSERT
                // return a job id before the job finishes and be misread as success. Fail fast
                // here; job-state tracking below is the second layer of defense.
                throw new TaskException("Script statement #" + (i + 1) + " (" + tag
                        + ") would disable synchronous DML execution (table.dml-sync), which the "
                        + "executor relies on to wait for job completion. Remove the statement: "
                        + trimmed);
            }
            log.info("[{}] execute #{} sql: {}", tag, i + 1, trimmed);
            executeAndInterpret(trimmed, tag);
        }
    }

    /**
     * Whether one statement would turn {@code table.dml-sync} off (or reset it to the default
     * {@code false}): an explicit SET to false, a RESET of that key, or an unscoped RESET/RESET
     * ALL that wipes every dynamic config including this one. Case/whitespace-insensitive.
     */
    static boolean disablesDmlSync(String sql) {
        if (sql == null) {
            return false;
        }
        String normalized = sql.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        if (normalized.endsWith(";")) {
            normalized = normalized.substring(0, normalized.length() - 1).trim();
        }
        if (normalized.matches("SET \\S*TABLE\\.DML-SYNC\\S* ?= ?'(FALSE|OFF)'")) {
            return true;
        }
        if (normalized.equals("RESET 'TABLE.DML-SYNC'") || normalized.equals("RESET TABLE.DML-SYNC")) {
            return true;
        }
        return normalized.equals("RESET") || normalized.equals("RESET ALL");
    }

    private void executeAndInterpret(String sql, String tag) throws Exception {
        if (stopIfKilled()) {
            return;
        }
        if (restMode) {
            restExecuteAndInterpret(sql, tag);
            return;
        }
        boolean hasResultSet = statement.execute(sql);
        SubmitOutcome outcome = readOutcome(hasResultSet);
        if (outcome == SubmitOutcome.FAILURE) {
            throw new TaskException("Flink job failed after submission, tag=" + tag);
        }
        if (outcome == SubmitOutcome.NOT_FINISHED) {
            throw new TaskException("Flink job was submitted but did not reach a terminal success state, tag=" + tag);
        }
    }

    private void restExecuteAndInterpret(String sql, String tag) throws Exception {
        String operationHandle = restClient.executeStatement(restSessionHandle, sql);
        synchronized (lock) {
            restOperationHandle = operationHandle;
        }
        log.info("[{}] submitted gateway operation: {}", tag, operationHandle);
        String status = awaitRestTerminalStatus(operationHandle);
        if (status == null) {
            return;
        }
        if (!"FINISHED".equals(status)) {
            throw new TaskException("Flink sql gateway operation finished with status " + status
                    + ", tag=" + tag + getRestOperationErrorDetail(operationHandle));
        }
        FlinkSqlGatewayRestClient.ResultPages results = restClient.fetchAllResults(restSessionHandle, operationHandle);
        String jobId = extractJobId(results.getColumns(), results.getRows());
        SubmitOutcome outcome = interpretRestResult(results.getColumns(), results.getRows());
        if (outcome == SubmitOutcome.JOB_SUBMITTED) {
            // A lone job-id column is an acceptance receipt: track the job to a terminal state
            // before reporting success (review comment 1, second layer).
            outcome = awaitRestJobTerminalState(jobId);
        }
        if (outcome == SubmitOutcome.FAILURE) {
            throw new TaskException("Flink job failed after submission, tag=" + tag);
        }
        if (outcome == SubmitOutcome.NOT_FINISHED) {
            throw new TaskException("Flink job was submitted but did not reach a terminal success state, tag=" + tag);
        }
    }

    /**
     * The job id of a result set, if any column carries one (first non-blank value).
     */
    static String extractJobId(List<String> columns, List<List<String>> rows) {
        int jobIdIndex = columnIndex(columns, "job id", "job_id", "jobid");
        if (jobIdIndex <= 0 || rows == null) {
            return null;
        }
        for (List<String> row : rows) {
            if (jobIdIndex <= row.size() && StringUtils.isNotBlank(row.get(jobIdIndex - 1))) {
                return row.get(jobIdIndex - 1);
            }
        }
        return null;
    }

    /**
     * Polls the gateway operation status until a terminal state. Returns the terminal status, or
     * {@code null} when the task was killed while waiting. Terminal statuses follow the Flink
     * {@code OperationStatus} enum: CANCELED, CLOSED, ERROR, FINISHED, TIMEOUT (RUNNING, PENDING,
     * SUBMITTED, RESTARTING keep polling).
     */
    private String awaitRestTerminalStatus(String operationHandle) throws Exception {
        while (true) {
            if (stopIfKilled()) {
                return null;
            }
            String status = restClient.getOperationStatus(restSessionHandle, operationHandle);
            if (isRestTerminalStatus(status)) {
                return status;
            }
            Thread.sleep(REST_STATUS_POLL_INTERVAL_MILLIS);
        }
    }

    /**
     * SQL Gateway terminal operation statuses (Flink {@code OperationStatus}). A SQL syntax error
     * surfaces as {@code ERROR}, not {@code FAILED}; {@code TIMEOUT} and {@code CLOSED} also end
     * the operation. Anything unrecognized keeps polling (forward compatibility).
     */
    static boolean isRestTerminalStatus(String status) {
        if (status == null) {
            return false;
        }
        switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "FINISHED":
            case "FAILED":
            case "CANCELED":
            case "CANCELLED":
            case "ERROR":
            case "TIMEOUT":
            case "CLOSED":
                return true;
            default:
                return false;
        }
    }

    /**
     * REST fallback detection: the Java 8 driver aborts inside {@code ExecutorImpl} when the
     * gateway REST version list contains a version its enum does not know
     * ({@code IllegalArgumentException: No enum constant ...SqlGatewayRestAPIVersion.V4}).
     */
    static boolean isRestVersionNegotiationFailure(Throwable t) {
        Throwable current = t;
        while (current != null) {
            String message = current.getMessage();
            if (current instanceof IllegalArgumentException && message != null
                    && message.startsWith("No enum constant")
                    && message.contains("SqlGatewayRestAPIVersion")) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /**
     * Interprets the terminal REST result pages with the same semantics as the JDBC result
     * reading: a status column decides via {@link #interpretStatusSequence}, a lone job-id column
     * is only an acceptance receipt (the caller tracks the job to a terminal state), and a
     * statement without result columns reached its terminal state.
     */
    static SubmitOutcome interpretRestResult(List<String> columns, List<List<String>> rows) {
        if (columns == null || columns.isEmpty()) {
            return SubmitOutcome.SUCCESS;
        }
        int statusIndex = columnIndex(columns, "status");
        int jobIdIndex = columnIndex(columns, "job id", "job_id", "jobid");
        List<String> statuses = new ArrayList<>();
        String jobId = null;
        if (rows != null) {
            for (List<String> row : rows) {
                if (jobIdIndex > 0 && jobIdIndex <= row.size() && StringUtils.isNotBlank(row.get(jobIdIndex - 1))) {
                    jobId = row.get(jobIdIndex - 1);
                }
                if (statusIndex > 0 && statusIndex <= row.size()) {
                    statuses.add(row.get(statusIndex - 1));
                }
            }
        }
        // A column merely named "status" is only a job-status column when it accompanies a job-id
        // column (the gateway's job listing shape) and its values look like Flink job statuses.
        // An ordinary query such as SELECT 'ACTIVE' AS status — or SELECT 'FAILED' AS status,
        // whose single value happens to fall in the status domain — must not be misread as a job
        // status sequence (review comment 5).
        boolean statusColumnIsJobStatus = statusIndex > 0 && jobIdIndex > 0 && statuses.stream().allMatch(
                FlinkSqlGatewayExecutor::isKnownJobStatusValue);
        boolean jobIdOnly = jobId != null && !statusColumnIsJobStatus && columns.size() == 1;
        return interpretSubmitResult(true, jobIdOnly, statusColumnIsJobStatus, statuses);
    }

    /**
     * Whether a value looks like a Flink job status (case-insensitive), covering the values the
     * gateway surfaces for batch jobs. Null/blank values are not job statuses.
     */
    static boolean isKnownJobStatusValue(String value) {
        if (value == null) {
            return false;
        }
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        switch (normalized) {
            case "FINISHED":
            case "RUNNING":
            case "FAILED":
            case "CANCELED":
            case "CANCELLED":
            case "ERROR":
            case "TIMEOUT":
            case "CLOSED":
            case "SUBMITTED":
            case "PENDING":
            case "RESTARTING":
            case "NOT_FINISHED":
                return true;
            default:
                return false;
        }
    }

    /**
     * Second layer of defense for review comment 1: a lone job-id result is only an acceptance
     * receipt, so the submitted job is tracked to a terminal state before success is reported.
     * In REST mode the gateway itself is polled ({@code GET /v1/jobs/{id}}); in JDBC mode the
     * synchronous-DML contract holds (the script cannot disable it — see
     * {@link #disablesDmlSync(String)}), so the driver has already waited for the terminal state
     * and the job id is a finished success.
     */
    private SubmitOutcome awaitJobTerminalState(String jobId) throws Exception {
        if (restMode) {
            return awaitRestJobTerminalState(jobId);
        }
        return SubmitOutcome.SUCCESS;
    }

    /**
     * Polls the gateway REST v1 job status until a terminal state. FINISHED maps to success;
     * FAILED / CANCELED map to failure; anything else (including an unreachable job status
     * endpoint) is conservatively treated as not finished.
     */
    private SubmitOutcome awaitRestJobTerminalState(String jobId) throws Exception {
        while (true) {
            if (stopIfKilled()) {
                return SubmitOutcome.NOT_FINISHED;
            }
            String status = restClient.getJobStatus(jobId);
            log.info("flink sql gateway job {} status: {}", jobId, status);
            if (status == null) {
                return SubmitOutcome.NOT_FINISHED;
            }
            String normalized = status.trim().toUpperCase(Locale.ROOT);
            if ("FINISHED".equals(normalized)) {
                return SubmitOutcome.SUCCESS;
            }
            if ("FAILED".equals(normalized) || "CANCELED".equals(normalized) || "CANCELLED".equals(normalized)) {
                return SubmitOutcome.FAILURE;
            }
            Thread.sleep(REST_STATUS_POLL_INTERVAL_MILLIS);
        }
    }

    private void openRestSessionIfNeeded() throws Exception {
        if (restClient != null && restSessionHandle != null) {
            return;
        }
        FlinkSqlGatewayRestClient client = new FlinkSqlGatewayRestClient(
                resolvePlaceholderParams(parameters.getFlinkJdbcUrl()), parameters.toJdbcProperties());
        String sessionHandle = client.openSession();
        log.info("Opened gateway REST v1 session: {}", sessionHandle);
        synchronized (lock) {
            if (killed) {
                closeRestSessionQuietly(client, sessionHandle);
                return;
            }
            restClient = client;
            restSessionHandle = sessionHandle;
        }
    }

    /**
     * Best-effort gateway error detail for a non-FINISHED terminal operation (SQL syntax errors
     * surface as ERROR with a root cause on the operation endpoint). Returns an empty string when
     * the detail is unavailable; never throws.
     */
    private String getRestOperationErrorDetail(String operationHandle) {
        try {
            if (restClient != null && restSessionHandle != null) {
                String detail = restClient.getOperationError(restSessionHandle, operationHandle);
                return detail == null || detail.isEmpty() ? "" : " detail: " + detail;
            }
        } catch (Exception e) {
            log.warn("Fetch gateway REST operation error detail failed (ignored): {}", e.getMessage());
        }
        return "";
    }

    private void cancelRestOperationQuietly() {
        try {
            if (restClient != null && restSessionHandle != null && restOperationHandle != null) {
                restClient.cancelOperation(restSessionHandle, restOperationHandle);
            }
        } catch (Exception e) {
            log.warn("Cancel gateway REST operation failed (ignored): {}", e.getMessage());
        }
    }

    private void closeRestSessionQuietly() {
        String sessionHandle;
        synchronized (lock) {
            sessionHandle = restSessionHandle;
            restSessionHandle = null;
            restOperationHandle = null;
        }
        if (restClient != null && sessionHandle != null) {
            closeRestSessionQuietly(restClient, sessionHandle);
        }
    }

    private void closeRestSessionQuietly(FlinkSqlGatewayRestClient client, String sessionHandle) {
        try {
            client.closeSession(sessionHandle);
        } catch (Exception e) {
            log.warn("Close gateway REST session failed (ignored): {}", e.getMessage());
        }
    }

    private SubmitOutcome readOutcome(boolean hasResultSet) throws SQLException, Exception {
        if (!hasResultSet) {
            int updateCount = statement.getUpdateCount();
            log.info("updateCount={}", updateCount);
            return SubmitOutcome.SUCCESS;
        }
        try (ResultSet rs = statement.getResultSet()) {
            if (rs == null) {
                return SubmitOutcome.SUCCESS;
            }
            ResultSetMetaData meta = rs.getMetaData();
            int statusIndex = columnIndex(meta, "status");
            int jobIdIndex = columnIndex(meta, "job id", "job_id", "jobid");
            List<String> statuses = new ArrayList<>();
            String jobId = null;
            int row = 0;
            int maxPrint = Math.max(parameters.getMaxPrintRows(), 0);
            while (rs.next()) {
                row++;
                if (jobIdIndex > 0 && StringUtils.isNotBlank(rs.getString(jobIdIndex))) {
                    jobId = rs.getString(jobIdIndex);
                    log.info("flink sql gateway job id: {}", jobId);
                }
                if (statusIndex > 0) {
                    statuses.add(rs.getString(statusIndex));
                }
                if (maxPrint > 0 && row <= maxPrint) {
                    log.info("query result row {}", row);
                }
            }
            // Same rule as the REST path: a status column is a job-status column only when it
            // accompanies a job-id column and its values look like Flink job statuses.
            boolean statusColumnIsJobStatus = statusIndex > 0 && jobIdIndex > 0 && statuses.stream().allMatch(
                    FlinkSqlGatewayExecutor::isKnownJobStatusValue);
            boolean jobIdOnly = jobId != null && !statusColumnIsJobStatus && meta.getColumnCount() == 1;
            SubmitOutcome outcome = interpretSubmitResult(true, jobIdOnly, statusColumnIsJobStatus, statuses);
            if (outcome == SubmitOutcome.JOB_SUBMITTED) {
                return awaitJobTerminalState(jobId);
            }
            return outcome;
        }
    }

    private static int columnIndex(ResultSetMetaData meta, String... names) throws SQLException {
        for (int i = 1; i <= meta.getColumnCount(); i++) {
            String label = meta.getColumnLabel(i);
            if (label == null) {
                continue;
            }
            String normalized = label.trim().toLowerCase(Locale.ROOT);
            for (String name : names) {
                if (name.equals(normalized)) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int columnIndex(List<String> labels, String... names) {
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            if (label == null) {
                continue;
            }
            String normalized = label.trim().toLowerCase(Locale.ROOT);
            for (String name : names) {
                if (name.equals(normalized)) {
                    return i + 1;
                }
            }
        }
        return -1;
    }

    static List<String> splitSql(String script, String separator) {
        String sep = StringUtils.isBlank(separator) ? ";" : separator;
        List<String> parts = new ArrayList<>();
        if (script == null) {
            return parts;
        }
        StringBuilder current = new StringBuilder();
        int i = 0;
        while (i < script.length()) {
            if (script.startsWith("--", i)) {
                int newline = script.indexOf('\n', i);
                if (newline < 0) {
                    current.append(script.substring(i));
                    break;
                }
                current.append(script, i, newline + 1);
                i = newline + 1;
                continue;
            }
            if (script.startsWith("/*", i)) {
                int end = script.indexOf("*/", i + 2);
                if (end < 0) {
                    current.append(script.substring(i));
                    break;
                }
                current.append(script, i, end + 2);
                i = end + 2;
                continue;
            }
            if (script.charAt(i) == '\'') {
                current.append('\'');
                i++;
                while (i < script.length()) {
                    char quoted = script.charAt(i);
                    current.append(quoted);
                    i++;
                    if (quoted == '\\' && i < script.length()) {
                        current.append(script.charAt(i));
                        i++;
                        continue;
                    }
                    if (quoted == '\'') {
                        if (i < script.length() && script.charAt(i) == '\'') {
                            current.append('\'');
                            i++;
                            continue;
                        }
                        break;
                    }
                }
                continue;
            }
            if (script.startsWith(sep, i)) {
                parts.add(current.toString());
                current.setLength(0);
                i += sep.length();
                continue;
            }
            current.append(script.charAt(i));
            i++;
        }
        parts.add(current.toString());
        return parts;
    }

    /**
     * Strip leading line comments (-- ...) and blank lines so that Flink parser
     * receives only the actual statement (e.g. SET pipeline.name='...').
     */
    static String stripLeadingCommentsAndBlanks(String sql) {
        if (sql == null) {
            return "";
        }
        String[] lines = sql.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String trimmed = lines[i].trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("--")) {
                return String.join("\n", Arrays.copyOfRange(lines, i, lines.length)).trim();
            }
        }
        return "";
    }

    private static void closeQuietly(AutoCloseable c) {
        if (c == null) {
            return;
        }
        try {
            c.close();
        } catch (Exception ignored) {
            // ignored
        }
    }

    enum SubmitOutcome {
        SUCCESS,
        FAILURE,
        NOT_FINISHED,
        /** A lone job-id column: accepted, not yet confirmed terminal. */
        JOB_SUBMITTED
    }
}
