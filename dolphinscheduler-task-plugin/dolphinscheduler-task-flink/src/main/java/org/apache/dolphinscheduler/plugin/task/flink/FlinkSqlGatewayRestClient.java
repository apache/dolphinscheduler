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

import static org.apache.dolphinscheduler.plugin.task.flink.FlinkSqlGatewayExecutor.columnIndex;

import org.apache.dolphinscheduler.plugin.task.api.TaskException;

import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Minimal SQL Gateway REST v1 transport (FLIP-293 wire contract, stable since Flink 1.16 and
 * unchanged through the 2.x line).
 *
 * <p>This is the fallback transport for gateway mode: the Java 8 JDBC driver negotiates the
 * gateway REST version on connect and aborts when the gateway advertises a version its enum does
 * not know (e.g. a 2.3 gateway listing V4). The REST v1 endpoints used here exist on every
 * gateway from 1.18 to 2.x, so this client works against both without any negotiation.
 */
@Slf4j
class FlinkSqlGatewayRestClient {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;
    private static final int SHORT_CALL_READ_TIMEOUT_MILLIS = 30_000;

    private final String gatewayUrl;
    private final String catalog;
    private final String database;
    private final Properties sessionProperties;

    FlinkSqlGatewayRestClient(String jdbcUrl) {
        this(jdbcUrl, null);
    }

    FlinkSqlGatewayRestClient(String jdbcUrl, Properties extraProperties) {
        GatewayEndpoint endpoint = parseJdbcUrl(jdbcUrl);
        this.gatewayUrl = endpoint.baseUrl;
        this.catalog = endpoint.catalog;
        this.database = endpoint.database;
        this.sessionProperties = new Properties();
        if (extraProperties != null) {
            this.sessionProperties.putAll(extraProperties);
        }
        if (endpoint.queryProperties != null) {
            this.sessionProperties.putAll(endpoint.queryProperties);
        }
    }

    /**
     * A JDBC gateway URL split the same way the Flink JDBC driver's {@code DriverUri} splits it:
     * {@code jdbc:flink://host:port/catalog/database?k=v} yields a REST base URL plus an optional
     * session catalog, database and query properties, so the fallback transport keeps the
     * connection semantics of the JDBC path (review comment 4).
     */
    @Getter
    static class GatewayEndpoint {

        private final String baseUrl;
        private final String catalog;
        private final String database;
        private final Properties queryProperties;

        GatewayEndpoint(String baseUrl, String catalog, String database, Properties queryProperties) {
            this.baseUrl = baseUrl;
            this.catalog = catalog;
            this.database = database;
            this.queryProperties = queryProperties;
        }
    }

    /**
     * Translates a JDBC gateway URL ({@code jdbc:flink://host:port[/catalog/database][?props]})
     * into the REST endpoint parts. An explicit http(s) URL is passed through unchanged.
     */
    static GatewayEndpoint parseJdbcUrl(String jdbcUrl) {
        if (StringUtils.isBlank(jdbcUrl)) {
            throw new TaskException("Flink sql gateway url is blank");
        }
        String rest = jdbcUrl.trim();
        if (rest.startsWith("jdbc:flink://")) {
            rest = rest.substring("jdbc:flink://".length());
        } else if (rest.startsWith("jdbc:flink:")) {
            rest = rest.substring("jdbc:flink:".length());
        }
        Properties queryProperties = null;
        int queryIndex = rest.indexOf('?');
        if (queryIndex >= 0) {
            String query = rest.substring(queryIndex + 1);
            rest = rest.substring(0, queryIndex);
            queryProperties = new Properties();
            for (String pair : query.split("&")) {
                if (pair.isEmpty()) {
                    continue;
                }
                int eq = pair.indexOf('=');
                String key = eq < 0 ? pair : pair.substring(0, eq);
                String value = eq < 0 ? "" : pair.substring(eq + 1);
                if (!key.isEmpty()) {
                    queryProperties.setProperty(key, value);
                }
            }
        }
        String catalog = null;
        String database = null;
        // Path segments after host:port select the session catalog/database, mirroring the JDBC
        // driver; strip them from the REST base URL.
        int pathIndex = rest.indexOf('/');
        if (pathIndex >= 0 && !rest.startsWith("http://") && !rest.startsWith("https://")) {
            String path = rest.substring(pathIndex + 1);
            rest = rest.substring(0, pathIndex);
            String[] segments = path.split("/");
            if (segments.length > 0 && !segments[0].isEmpty()) {
                catalog = segments[0];
            }
            if (segments.length > 1 && !segments[1].isEmpty()) {
                database = segments[1];
            }
        }
        if (!rest.startsWith("http://") && !rest.startsWith("https://")) {
            rest = "http://" + rest;
        }
        while (rest.endsWith("/")) {
            rest = rest.substring(0, rest.length() - 1);
        }
        return new GatewayEndpoint(rest, catalog, database, queryProperties);
    }

    /**
     * Back-compat view of {@link #parseJdbcUrl}: the REST base URL only.
     */
    static String toRestBaseUrl(String jdbcUrl) {
        return parseJdbcUrl(jdbcUrl).getBaseUrl();
    }

    /**
     * Opens a REST session carrying only the fields the gateway's {@code OpenSessionRequestBody}
     * actually defines ({@code sessionName} + {@code properties}). The JDBC URL's catalog/database
     * are NOT sent here — the gateway ignores unknown top-level fields (review round 2, comment
     * 2); the caller selects them with {@code USE CATALOG}/{@code USE} statements after opening,
     * mirroring the JDBC driver's {@code FlinkConnection}.
     */
    String openSession() throws IOException {
        ObjectNode body = MAPPER.createObjectNode();
        if (sessionProperties != null && !sessionProperties.isEmpty()) {
            ObjectNode properties = body.putObject("properties");
            for (String name : sessionProperties.stringPropertyNames()) {
                properties.put(name, sessionProperties.getProperty(name));
            }
        }
        JsonNode response = post("/v1/sessions", body);
        String sessionHandle = response.path("sessionHandle").asText();
        if (StringUtils.isBlank(sessionHandle)) {
            throw new IOException("Gateway open session response has no sessionHandle: " + response);
        }
        return sessionHandle;
    }

    /** The session catalog parsed from the JDBC URL path (may be null). */
    String getCatalog() {
        return catalog;
    }

    /** The session database parsed from the JDBC URL path (may be null). */
    String getDatabase() {
        return database;
    }

    String executeStatement(String sessionHandle, String sql) throws IOException {
        ObjectNode body = MAPPER.createObjectNode();
        body.put("statement", sql);
        JsonNode response = post("/v1/sessions/" + sessionHandle + "/statements", body);
        String operationHandle = response.path("operationHandle").asText();
        if (StringUtils.isBlank(operationHandle)) {
            throw new IOException("Gateway execute statement response has no operationHandle: " + response);
        }
        return operationHandle;
    }

    String getOperationStatus(String sessionHandle, String operationHandle) throws IOException {
        JsonNode response = request("GET",
                "/v1/sessions/" + sessionHandle + "/operations/" + operationHandle + "/status", null,
                SHORT_CALL_READ_TIMEOUT_MILLIS);
        return response.path("status").asText();
    }

    /**
     * Best-effort error detail of a failed terminal operation. The gateway stores the underlying
     * exception on the operation and surfaces it through the result-fetch endpoint (review round
     * 2, comment 7 — the plain {@code GET .../operations/{o}} detail endpoint is not exposed);
     * a fetch on an ERROR operation answers with the stored exception chain. Verified on a live
     * gateway: a syntax error surfaces as {@code Caused by: ...SqlParserException: SQL parse
     * failed...}. Returns the deepest {@code Caused by} cause (the actual diagnostic), falling
     * back to the first error line; empty when none; never throws.
     */
    String getOperationError(String sessionHandle, String operationHandle) {
        try {
            // The gateway answers a result fetch on an ERROR operation with HTTP 500 and the
            // stored exception chain in the error body (verified live) — read the body even on
            // error status instead of letting request() discard it.
            JsonNode response = requestIncludingErrorBody("GET",
                    "/v1/sessions/" + sessionHandle + "/operations/" + operationHandle + "/result/0",
                    SHORT_CALL_READ_TIMEOUT_MILLIS);
            JsonNode errors = response.path("errors");
            if (!errors.isArray() || errors.size() == 0) {
                return "";
            }
            // The real gateway splits the response: errors[0] is a generic banner and the
            // exception chain (with the "Caused by" entries) lives in a later element — scan
            // all of them and keep the one carrying the chain (verified against a live gateway).
            String text = null;
            for (JsonNode error : errors) {
                String candidate = error.asText("");
                if (candidate.contains("Caused by:")) {
                    text = candidate;
                    break;
                }
            }
            if (text == null) {
                text = errors.get(0).asText("");
            }
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("Caused by: ([^\\r\\n]+)").matcher(text);
            String last = null;
            while (m.find()) {
                last = m.group(1);
            }
            if (last != null) {
                return last.trim();
            }
            return text.length() > 500 ? text.substring(0, 500) : text;
        } catch (IOException e) {
            log.warn("Fetch gateway operation error detail failed (ignored): {}", e.getMessage());
            return "";
        }
    }

    /**
     * Fetches result pages incrementally. Only the columns, the job-id/job-status values needed
     * for outcome interpretation and up to {@code maxPrintRows} sample rows are retained — a
     * large batch SELECT no longer buffers the whole result in worker memory (review round 2,
     * comment 8). The EOS fetch blocks server-side until the operation reaches a terminal state.
     */
    ResultPages fetchJobOutcome(String sessionHandle, String operationHandle, int maxPrintRows) throws IOException {
        String uri = "/v1/sessions/" + sessionHandle + "/operations/" + operationHandle + "/result/0?fetchType=EOS";
        List<String> columns = null;
        List<List<String>> sampleRows = new ArrayList<>();
        int jobIdIndex = -1;
        int statusIndex = -1;
        int printed = 0;
        while (uri != null) {
            JsonNode response = request("GET", uri, null, 0);
            JsonNode results = response.path("results");
            if (columns == null && results.has("columns")) {
                columns = new ArrayList<>();
                for (JsonNode column : results.path("columns")) {
                    columns.add(column.path("name").asText());
                }
                jobIdIndex = columnIndex(columns, "job id", "job_id", "jobid") - 1;
                statusIndex = columnIndex(columns, "status") - 1;
            }
            for (JsonNode row : results.path("data")) {
                List<String> fields = new ArrayList<>();
                for (JsonNode field : row.path("fields")) {
                    fields.add(field.isNull() ? null : field.asText());
                }
                boolean keep = (jobIdIndex >= 0 && jobIdIndex < fields.size()
                        && StringUtils.isNotBlank(fields.get(jobIdIndex)))
                        || (statusIndex >= 0 && statusIndex < fields.size()
                                && isJobStatusValue(fields.get(statusIndex)));
                if (!keep && maxPrintRows > 0 && printed < maxPrintRows) {
                    keep = true;
                    printed++;
                }
                if (keep) {
                    sampleRows.add(fields);
                }
            }
            if ("EOS".equals(response.path("resultType").asText())) {
                break;
            }
            String nextResultUri = response.path("nextResultUri").asText(null);
            uri = StringUtils.isBlank(nextResultUri) ? null : nextResultUri;
        }
        return new ResultPages(columns == null ? new ArrayList<>() : columns, sampleRows);
    }

    private static boolean isJobStatusValue(String value) {
        if (value == null) {
            return false;
        }
        switch (value.trim().toUpperCase(Locale.ROOT)) {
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

    void cancelOperation(String sessionHandle, String operationHandle) throws IOException {
        request("POST", "/v1/sessions/" + sessionHandle + "/operations/" + operationHandle + "/cancel", new byte[0],
                SHORT_CALL_READ_TIMEOUT_MILLIS);
    }

    void closeSession(String sessionHandle) throws IOException {
        request("DELETE", "/v1/sessions/" + sessionHandle, null, SHORT_CALL_READ_TIMEOUT_MILLIS);
    }

    private JsonNode post(String uri, ObjectNode body) throws IOException {
        return request("POST", uri, MAPPER.writeValueAsBytes(body), SHORT_CALL_READ_TIMEOUT_MILLIS);
    }

    private JsonNode request(String method, String uri, byte[] body, int readTimeoutMillis) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(gatewayUrl + uri).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        connection.setReadTimeout(readTimeoutMillis);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Content-Type", "application/json");
        if (body != null) {
            connection.setDoOutput(true);
            connection.getOutputStream().write(body);
        }
        int code = connection.getResponseCode();
        InputStream in = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String text = in == null ? "" : readAll(in);
        if (code >= 400) {
            throw new IOException(
                    "Gateway " + method + " " + uri + " failed: HTTP " + code + (text.isEmpty() ? "" : " " + text));
        }
        return text.isEmpty() ? MAPPER.createObjectNode() : MAPPER.readTree(text);
    }

    /**
     * Like {@link #request}, but an error status is returned as a parsed body instead of an
     * exception — the gateway carries the stored operation exception in the error body of a
     * result fetch on a failed operation (HTTP 500, verified live).
     */
    private JsonNode requestIncludingErrorBody(String method, String uri, int readTimeoutMillis) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(gatewayUrl + uri).openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLIS);
        connection.setReadTimeout(readTimeoutMillis);
        connection.setRequestMethod(method);
        connection.setRequestProperty("Content-Type", "application/json");
        int code = connection.getResponseCode();
        InputStream in = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String text = in == null ? "" : readAll(in);
        if (text.isEmpty()) {
            return MAPPER.createObjectNode();
        }
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            // non-JSON error body: surface it as a synthetic errors element
            ObjectNode synthetic = MAPPER.createObjectNode();
            synthetic.putArray("errors").add(text);
            return synthetic;
        }
    }

    private static String readAll(InputStream in) throws IOException {
        StringBuilder builder = new StringBuilder();
        byte[] buffer = new byte[4096];
        int read;
        while ((read = in.read(buffer)) > 0) {
            builder.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
        }
        in.close();
        return builder.toString();
    }

    /**
     * The terminal-state result set of one statement, mirroring what the JDBC driver would
     * surface: named columns plus stringified row fields.
     */
    @Getter
    static class ResultPages {

        private final List<String> columns;
        private final List<List<String>> rows;

        ResultPages(List<String> columns, List<List<String>> rows) {
            this.columns = columns;
            this.rows = rows;
        }

        List<String> getColumns() {
            return columns;
        }

        List<List<String>> getRows() {
            return rows;
        }
    }
}
