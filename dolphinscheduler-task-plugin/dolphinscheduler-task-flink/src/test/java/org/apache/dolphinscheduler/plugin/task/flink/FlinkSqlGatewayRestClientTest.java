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

import java.util.ArrayList;
import java.util.Arrays;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class FlinkSqlGatewayRestClientTest {

    @Test
    public void toRestBaseUrlShouldTranslateJdbcUrl() {
        Assertions.assertEquals("http://cmtt-dict-57:8083",
                FlinkSqlGatewayRestClient.toRestBaseUrl("jdbc:flink://cmtt-dict-57:8083"));
        Assertions.assertEquals("http://host:8083",
                FlinkSqlGatewayRestClient.toRestBaseUrl("jdbc:flink://host:8083/"));
        Assertions.assertEquals("https://host:9443",
                FlinkSqlGatewayRestClient.toRestBaseUrl("https://host:9443"));
        Assertions.assertThrows(Exception.class, () -> FlinkSqlGatewayRestClient.toRestBaseUrl(null));
        Assertions.assertThrows(Exception.class, () -> FlinkSqlGatewayRestClient.toRestBaseUrl(" "));
    }

    @Test
    public void parseJdbcUrlShouldSplitCatalogDatabaseAndQuery() {
        FlinkSqlGatewayRestClient.GatewayEndpoint plain =
                FlinkSqlGatewayRestClient.parseJdbcUrl("jdbc:flink://host:8083");
        Assertions.assertEquals("http://host:8083", plain.getBaseUrl());
        Assertions.assertNull(plain.getCatalog());
        Assertions.assertNull(plain.getDatabase());
        Assertions.assertNull(plain.getQueryProperties());

        FlinkSqlGatewayRestClient.GatewayEndpoint withPath =
                FlinkSqlGatewayRestClient.parseJdbcUrl("jdbc:flink://host:8083/catalog/db");
        Assertions.assertEquals("http://host:8083", withPath.getBaseUrl());
        Assertions.assertEquals("catalog", withPath.getCatalog());
        Assertions.assertEquals("db", withPath.getDatabase());

        FlinkSqlGatewayRestClient.GatewayEndpoint withQuery =
                FlinkSqlGatewayRestClient.parseJdbcUrl("jdbc:flink://host:8083?parallelism=4&planner=blink");
        Assertions.assertEquals("http://host:8083", withQuery.getBaseUrl());
        Assertions.assertEquals("4", withQuery.getQueryProperties().getProperty("parallelism"));
        Assertions.assertEquals("blink", withQuery.getQueryProperties().getProperty("planner"));
    }

    @Test
    public void openSessionShouldCarryCatalogDatabaseAndProperties() throws Exception {
        // A stub gateway: the open-session request body must carry the catalog/database from the
        // JDBC URL path and the jdbcProperties from the task params (review comment 4).
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(0), 0);
        java.util.concurrent.atomic.AtomicReference<String> bodyRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        server.createContext("/v1/sessions", exchange -> {
            if ("POST".equals(exchange.getRequestMethod())) {
                bodyRef.set(readBody(exchange.getRequestBody()));
                byte[] resp = "{\"sessionHandle\":\"s-1\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, resp.length);
                exchange.getResponseBody().write(resp);
                exchange.close();
            } else {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            java.util.Properties props = new java.util.Properties();
            props.setProperty("user", "flink");
            FlinkSqlGatewayRestClient client = new FlinkSqlGatewayRestClient(
                    "jdbc:flink://localhost:" + port + "/mycatalog/mydb", props);
            client.openSession();
            String body = bodyRef.get();
            // The open-session body carries only the fields OpenSessionRequestBody defines
            // (sessionName + properties); catalog/database are selected via USE statements
            // after opening (review round 2, comment 2).
            Assertions.assertTrue(body.contains("\"properties\""), body);
            Assertions.assertTrue(body.contains("\"user\":\"flink\""), body);
            Assertions.assertFalse(body.contains("\"catalog\""), body);
            Assertions.assertFalse(body.contains("\"database\""), body);
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void cancelOperationShouldUseCancelEndpoint() throws Exception {
        // The documented cancellation endpoint is POST /v1/sessions/{s}/operations/{o}/cancel;
        // DELETE on the operation resource is an undefined endpoint (review comment 3).
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(0), 0);
        java.util.concurrent.atomic.AtomicReference<String> methodRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> pathRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        server.createContext("/v1/sessions/s-1/operations/op-1/cancel", exchange -> {
            methodRef.set(exchange.getRequestMethod());
            pathRef.set(exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            FlinkSqlGatewayRestClient client = new FlinkSqlGatewayRestClient(
                    "http://localhost:" + port);
            client.cancelOperation("s-1", "op-1");
            Assertions.assertEquals("POST", methodRef.get());
            Assertions.assertEquals("/v1/sessions/s-1/operations/op-1/cancel", pathRef.get());
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void isRestVersionNegotiationFailureShouldMatchDriverEnumAbort() {
        IllegalArgumentException enumAbort = new IllegalArgumentException(
                "No enum constant org.apache.flink.table.gateway.rest.util.SqlGatewayRestAPIVersion.V4");
        RuntimeException wrapped = new RuntimeException("outer", enumAbort);
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestVersionNegotiationFailure(wrapped));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestVersionNegotiationFailure(enumAbort));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isRestVersionNegotiationFailure(
                new IllegalArgumentException("No enum constant something.else.V4")));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isRestVersionNegotiationFailure(
                new RuntimeException("connection refused")));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isRestVersionNegotiationFailure(null));
    }

    @Test
    public void interpretRestResultShouldMirrorJdbcSemantics() {
        // A status column decides via the shared sequence interpretation — but only for job-control
        // statements whose values look like Flink job statuses. A status column from an ordinary
        // query is an ordinary query result, not a job status sequence.
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        Arrays.asList("job id", "status"),
                        Arrays.asList(Arrays.asList("a", "RUNNING"), Arrays.asList("a", "FINISHED")), true));
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        Arrays.asList("job id", "status"),
                        Arrays.asList(Arrays.asList("abc123", "FAILED")), true));
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        Arrays.asList("job id", "status"),
                        Arrays.asList(Arrays.asList("abc123", "CANCELED")), true));
        // lone job-id column is an acceptance receipt: the caller tracks the job to a terminal
        // state (JOB_SUBMITTED), it is not a success by itself
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.JOB_SUBMITTED,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        Arrays.asList("job id"), Arrays.asList(Arrays.asList("abc123")), true));
        // no result columns: statement reached its terminal state
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(new ArrayList<>(), new ArrayList<>()));
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(null, null));
    }

    /**
     * Java-8-compatible full read of a stream ({@code InputStream.readAllBytes} is Java 9+ and
     * the project's test matrix still includes JDK 8 — review round 2, comment 3).
     */
    private static String readBody(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }
    @Test
    public void fetchJobOutcomeShouldPaginateAndKeepOnlyRelevantRows() throws Exception {
        // Multi-page fetch: page 1 has nextResultUri, page 2 is EOS. Only job-id / job-status
        // rows and up to maxPrintRows sample rows are retained — a big batch SELECT does not
        // buffer the whole result in worker memory (review round 2, comment 8).
        com.sun.net.httpserver.HttpServer server = com.sun.net.httpserver.HttpServer.create(
                new java.net.InetSocketAddress(0), 0);
        server.createContext("/v1/sessions/s-1/operations/op-1/result/0", exchange -> {
            String path = exchange.getRequestURI().getPath() + exchange.getRequestURI().getQuery();
            String body;
            if (path.contains("page=2")) {
                // page 2 row: blank job id and a non-status value — not kept (the sample
                // quota was already used on page 1)
                body = "{\"results\":{\"resultType\":\"EOS\",\"columns\":[{\"name\":\"job id\"},{\"name\":\"status\"}],"
                        + "\"data\":[{\"fields\":[\"\",\"y\"]}]}}";
            } else {
                body = "{\"results\":{\"resultType\":\"FETCH_DATA\",\"columns\":[{\"name\":\"job id\"},{\"name\":\"status\"}],"
                        + "\"data\":["
                        + "{\"fields\":[\"job-1\",\"RUNNING\"]},"
                        + "{\"fields\":[\"\",\"sample-b\"]}]},"
                        + "\"nextResultUri\":\"/v1/sessions/s-1/operations/op-1/result/0?fetchType=EOS&page=2\"}";
            }
            byte[] resp = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            FlinkSqlGatewayRestClient client = new FlinkSqlGatewayRestClient("http://localhost:" + port);
            FlinkSqlGatewayRestClient.ResultPages pages = client.fetchJobOutcome("s-1", "op-1", 1);
            Assertions.assertEquals(java.util.Arrays.asList("job id", "status"), pages.getColumns());
            // Kept: the job-status row from page 1 (rule) + the blank-id row (sample quota,
            // maxPrintRows=1). Not kept: the page-2 row — quota already used, no job id, no
            // job-status value.
            Assertions.assertEquals(2, pages.getRows().size(), String.valueOf(pages.getRows()));
            Assertions.assertEquals(java.util.Arrays.asList("job-1", "RUNNING"), pages.getRows().get(0));
            Assertions.assertEquals(java.util.Arrays.asList("", "sample-b"), pages.getRows().get(1));
        } finally {
            server.stop(0);
        }
    }
}
