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
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class FlinkSqlGatewayExecutorTest {

    @Test
    public void splitSqlShouldUseDefaultSemicolonWhenSeparatorIsBlank() {
        List<String> sqlList = FlinkSqlGatewayExecutor.splitSql("SET a=1;SELECT 2", " ");
        Assertions.assertEquals(2, sqlList.size());
        Assertions.assertEquals("SET a=1", sqlList.get(0));
        Assertions.assertEquals("SELECT 2", sqlList.get(1));
    }

    @Test
    public void splitSqlShouldSupportCustomSeparator() {
        List<String> sqlList = FlinkSqlGatewayExecutor.splitSql("SET a=1@@SELECT 2", "@@");
        Assertions.assertEquals(2, sqlList.size());
        Assertions.assertEquals("SET a=1", sqlList.get(0));
        Assertions.assertEquals("SELECT 2", sqlList.get(1));
    }

    @Test
    public void splitSqlShouldEscapeRegexSpecialCharactersInSeparator() {
        List<String> sqlList = FlinkSqlGatewayExecutor.splitSql("SET a=1|SELECT 2", "|");
        Assertions.assertEquals(2, sqlList.size());
        Assertions.assertEquals("SET a=1", sqlList.get(0));
        Assertions.assertEquals("SELECT 2", sqlList.get(1));
    }

    @Test
    public void stripLeadingCommentsAndBlanksShouldRemoveLeadingCommentAndBlankLines() {
        String sql = FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks(
                "-- job comment\n\n-- another comment\nSET pipeline.name='demo'");
        Assertions.assertEquals("SET pipeline.name='demo'", sql);
    }

    @Test
    public void stripLeadingCommentsAndBlanksShouldKeepStatementWithoutComments() {
        String sql = FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks("SELECT 1");
        Assertions.assertEquals("SELECT 1", sql);
    }

    @Test
    public void stripLeadingCommentsAndBlanksShouldReturnEmptyWhenOnlyComments() {
        Assertions.assertEquals("", FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks("-- comment only\n\n"));
        Assertions.assertEquals("", FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks(null));
    }

    @Test
    public void stripLeadingCommentsAndBlanksShouldKeepInlineCommentInsideStatement() {
        String sql = FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks("SELECT 1 -- trailing comment");
        Assertions.assertEquals("SELECT 1 -- trailing comment", sql);
    }

    @Test
    public void splitSqlShouldKeepSeparatorInsideQuotedLiteral() {
        List<String> sqlList = FlinkSqlGatewayExecutor.splitSql("SELECT 'a;b';SELECT 2", ";");
        Assertions.assertEquals(2, sqlList.size());
        Assertions.assertEquals("SELECT 'a;b'", sqlList.get(0));
        Assertions.assertEquals("SELECT 2", sqlList.get(1));
    }

    @Test
    public void splitSqlShouldKeepEscapedQuoteAndDoubledQuote() {
        List<String> sqlList = FlinkSqlGatewayExecutor.splitSql("SELECT 'a\\';b';SELECT 2", ";");
        Assertions.assertEquals(2, sqlList.size());
        Assertions.assertEquals("SELECT 'a\\';b'", sqlList.get(0));

        List<String> doubled = FlinkSqlGatewayExecutor.splitSql("SELECT 'a'';b';SELECT 2", ";");
        Assertions.assertEquals(2, doubled.size());
        Assertions.assertEquals("SELECT 'a'';b'", doubled.get(0));
    }

    @Test
    public void splitSqlShouldKeepSeparatorInsideLineAndBlockComments() {
        List<String> lineComment = FlinkSqlGatewayExecutor.splitSql("SELECT 1 -- a;b\n;SELECT 2", ";");
        Assertions.assertEquals(2, lineComment.size());
        Assertions.assertEquals("SELECT 1 -- a;b\n", lineComment.get(0));

        List<String> blockComment = FlinkSqlGatewayExecutor.splitSql("SELECT 1 /* a;b */;SELECT 2", ";");
        Assertions.assertEquals(2, blockComment.size());
        Assertions.assertEquals("SELECT 1 /* a;b */", blockComment.get(0));
        Assertions.assertEquals("SELECT 2", blockComment.get(1));
    }

    @Test
    public void interpretStatusSequenceShouldFailWhenJobFailsAfterSubmit() {
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("RUNNING", "FAILED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("RUNNING", "CANCELED")));
    }

    @Test
    public void interpretStatusSequenceShouldSucceedOnlyOnFinished() {
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("RUNNING", "FINISHED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.NOT_FINISHED,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("RUNNING")));
        // No rows at all: nothing reached a terminal state — NOT_FINISHED, never SUCCESS.
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.NOT_FINISHED,
                FlinkSqlGatewayExecutor.interpretStatusSequence(new ArrayList<>()));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.NOT_FINISHED,
                FlinkSqlGatewayExecutor.interpretStatusSequence(null));
        // Both spellings of canceled are job failures; case is irrelevant.
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("CANCELED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("cancelled")));
        // A failure after an earlier FINISHED still fails (last state wins for failures).
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretStatusSequence(
                        java.util.Arrays.asList("FINISHED", "RUNNING", "FAILED")));
        // Unknown status values never count as success.
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.NOT_FINISHED,
                FlinkSqlGatewayExecutor.interpretStatusSequence(java.util.Arrays.asList("INITIALIZED", "SCHEDULED")));
    }

    @Test
    public void interpretSubmitResultShouldMarkJobIdAloneAsSubmitted() {
        // A lone job-id column is only an acceptance receipt; the executor tracks the job to a
        // terminal state before reporting success (review comment 1).
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.JOB_SUBMITTED,
                FlinkSqlGatewayExecutor.interpretSubmitResult(true, true, false, null));
        // No result set at all (e.g. a DDL): nothing to interpret — SUCCESS.
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretSubmitResult(false, true, true,
                        java.util.Arrays.asList("FAILED")));
        // A status column present: the outcome comes from the status sequence, whatever the
        // job-id column says.
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretSubmitResult(true, true, true,
                        java.util.Arrays.asList("RUNNING", "FAILED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretSubmitResult(true, true, true,
                        java.util.Arrays.asList("RUNNING", "FINISHED")));
        // A result set that is neither a job-id receipt nor a status sequence (unexpected
        // shape from a job-control statement): treated as SUCCESS rather than guessed.
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretSubmitResult(true, false, false, null));
    }

    @Test
    public void disablesDmlSyncShouldCatchSetFalseAndResets() {
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'='false'"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "  set   'table.dml-sync' = 'false' ; "));
        // Unquoted values are valid Flink SQL too (review round 2, comment 1).
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET table.dml-sync=false"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'=false"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET table.dml-sync = off;"));
        // Double-quoted value and trailing line comment are also accepted SET forms.
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'=\"false\""));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'='false' -- speed up for debugging"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET table.dml-sync=false -- comment"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "RESET 'table.dml-sync'"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync("reset;"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync("RESET ALL;"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'='true'"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET table.dml-sync=true"));
        // The key match is exact: other configs whose name merely contains the key are untouched.
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'my_table.dml-sync-extra'='false'"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync2'='false'"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'other.config'='false'"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "INSERT INTO db.t SELECT * FROM db.s"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(null));
        // A back-quoted key is a different config name in the Flink SET parser
        // ([^'\\s]+ keeps the backticks literally), so it does not touch table.dml-sync.
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET `table.dml-sync`=false"));
        // A block comment before the keyword does not hide the statement either.
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "/* speed */ SET table.dml-sync=false"));
        // Only the leading-comment-stripped statement reaches this check in production
        // (executeScriptIfPresent strips first) — a leading -- comment is already gone.
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "-- SET table.dml-sync=false\nSELECT 1"));
    }

    @Test
    public void isJobControlStatementShouldSeparateQueriesFromSubmits() {
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isJobControlStatement(
                "INSERT INTO db.t SELECT * FROM db.s"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isJobControlStatement(
                "INSERT OVERWRITE db.t SELECT * FROM db.s"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isJobControlStatement(
                "-- comment\nINSERT INTO db.t VALUES (1)"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isJobControlStatement(
                "EXECUTE STATEMENT SET BEGIN INSERT INTO a SELECT * FROM b; END"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isJobControlStatement(
                "CREATE TABLE t AS SELECT * FROM s"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isJobControlStatement(
                "SELECT 'order-123' AS job_id, 'FAILED' AS status"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isJobControlStatement(
                "SELECT * FROM db.t"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isJobControlStatement(null));
    }

    @Test
    public void interpretRestResultShouldNotMisreadOrdinaryJobIdStatusQuery() {
        // SELECT 'order-123' AS job_id, 'FAILED' AS status satisfies both the column-name and
        // value-domain checks, but it is a plain query: SUCCESS (review round 2, comment 4).
        List<List<String>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(Arrays.asList("order-123", "FAILED")));
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Arrays.asList("job_id", "status")), rows, false));
        // The same shape from a real job-control statement still decides.
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Arrays.asList("job_id", "status")), rows, true));
        // Empty result set of an ordinary query: SUCCESS.
        Assertions.assertEquals(FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Arrays.asList("job_id", "status")),
                        new ArrayList<>(), false));
    }

    @Test
    public void splitSqlShouldKeepStatementSetBlocksIntact() {
        // The member INSERTs inside EXECUTE STATEMENT SET BEGIN ... END are not statement
        // boundaries (review round 2, comment 5).
        String script = "EXECUTE STATEMENT SET BEGIN\n"
                + "INSERT INTO sink1 SELECT * FROM source1;\n"
                + "INSERT INTO sink2 SELECT * FROM source2;\n"
                + "END;\n"
                + "INSERT INTO sink3 SELECT * FROM source3;";
        List<String> parts = FlinkSqlGatewayExecutor.splitSql(script, ";");
        List<String> statements = new ArrayList<>();
        for (String part : parts) {
            String s = FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks(part);
            if (!s.isEmpty()) {
                statements.add(s);
            }
        }
        Assertions.assertEquals(2, statements.size());
        Assertions.assertTrue(statements.get(0).startsWith("EXECUTE STATEMENT SET BEGIN"));
        Assertions.assertTrue(statements.get(0).contains("INSERT INTO sink1"));
        Assertions.assertTrue(statements.get(0).contains("INSERT INTO sink2"));
        Assertions.assertTrue(statements.get(0).trim().endsWith("END"));
        Assertions.assertEquals("INSERT INTO sink3 SELECT * FROM source3", statements.get(1));
    }

    @Test
    public void splitSqlShouldKeepTrickyContentInsideStatementSetBlocks() {
        // A string literal or a comment containing "END" must not close the block.
        String script = "EXECUTE STATEMENT SET BEGIN\n"
                + "INSERT INTO sink1 VALUES ('END');\n"
                + "-- END\n"
                + "INSERT INTO sink2 SELECT * FROM source2;\n"
                + "END;\n"
                + "SELECT 1";
        List<String> parts = FlinkSqlGatewayExecutor.splitSql(script, ";");
        List<String> statements = new ArrayList<>();
        for (String part : parts) {
            String stripped = FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks(part);
            if (!stripped.isEmpty()) {
                statements.add(stripped);
            }
        }
        Assertions.assertEquals(2, statements.size());
        Assertions.assertTrue(statements.get(0).contains("INSERT INTO sink1"), statements.get(0));
        Assertions.assertTrue(statements.get(0).contains("INSERT INTO sink2"), statements.get(0));
        Assertions.assertTrue(statements.get(0).trim().endsWith("END"));
        Assertions.assertEquals("SELECT 1", statements.get(1));
    }

    @Test
    public void splitSqlShouldHandleEmptyStatementSetAndMissingTrailingSeparator() {
        // An empty block (BEGIN immediately followed by END) is one statement; a statement
        // after the block without a trailing separator is still split correctly.
        String script = "EXECUTE STATEMENT SET BEGIN\nEND\nINSERT INTO sink1 SELECT * FROM source1";
        List<String> parts = FlinkSqlGatewayExecutor.splitSql(script, ";");
        List<String> statements = new ArrayList<>();
        for (String part : parts) {
            String stripped = FlinkSqlGatewayExecutor.stripLeadingCommentsAndBlanks(part);
            if (!stripped.isEmpty()) {
                statements.add(stripped);
            }
        }
        Assertions.assertEquals(2, statements.size());
        Assertions.assertTrue(statements.get(0).startsWith("EXECUTE STATEMENT SET BEGIN"));
        Assertions.assertTrue(statements.get(0).trim().endsWith("END"));
        Assertions.assertEquals("INSERT INTO sink1 SELECT * FROM source1", statements.get(1));
    }

    @Test
    public void isRestTerminalStatusShouldCoverAllGatewayTerminalStates() {
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestTerminalStatus("FINISHED"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestTerminalStatus("FAILED"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestTerminalStatus("CANCELED"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestTerminalStatus("ERROR"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestTerminalStatus("TIMEOUT"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.isRestTerminalStatus("CLOSED"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isRestTerminalStatus("RUNNING"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isRestTerminalStatus("PENDING"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.isRestTerminalStatus(null));
    }

    @Test
    public void interpretRestResultShouldIgnoreOrdinaryStatusColumn() {
        // SELECT 'ACTIVE' AS status — a valid query whose status column is not a job status;
        // it must not be misread as a job status sequence (review comment 5).
        List<List<String>> rows = new ArrayList<>();
        rows.add(new ArrayList<>(Collections.singletonList("ACTIVE")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Collections.singletonList("status")), rows, false));
        // SELECT 'FAILED' AS status — likewise an ordinary value, not a failed job.
        rows = new ArrayList<>();
        rows.add(new ArrayList<>(Collections.singletonList("FAILED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Collections.singletonList("status")), rows, false));
        // A real job-status column (values from the Flink status domain) still decides.
        rows = new ArrayList<>();
        rows.add(new ArrayList<>(Collections.singletonList("FAILED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Arrays.asList("job id", "status")),
                        new ArrayList<>(Arrays.asList(
                                new ArrayList<>(Arrays.asList("abc", "FAILED")),
                                new ArrayList<>(Arrays.asList("def", "FINISHED")))),
                        true));
    }

    @Test
    public void getOperationErrorShouldExtractDeepestCausedBy() {
        // The gateway surfaces the stored exception chain through the result-fetch endpoint;
        // the deepest "Caused by" is the actual diagnostic (review round 2, comment 7).
        String chain = "{\"errors\":[\"Internal server error.\",\"<Exception on server side:\\n"
                + "org.apache.flink.table.gateway.api.utils.SqlGatewayException: Failed to fetchResults.\\n"
                + "\\tat org.apache.flink.table.gateway.rest.handler.statement.FetchResultsHandler.handleRequest(FetchResultsHandler.java:91)\\n"
                + "Caused by: org.apache.flink.table.gateway.service.utils.SqlExecutionException: Failed to execute the operation.\\n"
                + "\\tat org.apache.flink.table.gateway.service.operation.OperationManager$Operation.processThrowable(OperationManager.java:415)\\n"
                + "Caused by: org.apache.flink.table.api.SqlParserException: SQL parse failed. Encountered token FROM at line 1, column 12.\\n"
                + "\"]}";
        com.sun.net.httpserver.HttpServer server;
        try {
            server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(0), 0);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        java.util.concurrent.atomic.AtomicReference<String> pathRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        server.createContext("/", exchange -> {
            pathRef.set(exchange.getRequestURI().getPath());
            // The real gateway answers a result fetch on an ERROR operation with HTTP 500 and
            // the exception chain in the error body (verified live) — the stub mirrors that.
            byte[] resp = chain.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            FlinkSqlGatewayRestClient stub = new FlinkSqlGatewayRestClient("http://localhost:" + port);
            String detail = stub.getOperationError("s-1", "op-1");
            Assertions.assertTrue(pathRef.get().endsWith("/result/0"),
                    "error detail must come from the result-fetch endpoint, got: " + pathRef.get());
            Assertions.assertTrue(detail.contains("SqlParserException"),
                    "deepest Caused by expected, got: " + detail);
            Assertions.assertTrue(detail.contains("SQL parse failed"),
                    "diagnostic message expected, got: " + detail);
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void getOperationErrorShouldAlsoWorkWhenGatewayAnswers200() {
        // Some gateway versions may answer the error fetch with HTTP 200 and the exception
        // chain in the body instead of HTTP 500 — the extraction must work for both shapes.
        String chain = "{\"errors\":[\"Internal server error.\",\"<Exception on server side:\\n"
                + "org.apache.flink.table.gateway.api.utils.SqlGatewayException: Failed to fetchResults.\\n"
                + "Caused by: org.apache.flink.table.api.SqlParserException: SQL parse failed. Encountered token FROM at line 1, column 12.\\n"
                + "\"]}";
        com.sun.net.httpserver.HttpServer server;
        try {
            server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(0), 0);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        server.createContext("/", exchange -> {
            byte[] resp = chain.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            FlinkSqlGatewayRestClient stub = new FlinkSqlGatewayRestClient("http://localhost:" + port);
            String detail = stub.getOperationError("s-1", "op-1");
            Assertions.assertTrue(detail.contains("SqlParserException"),
                    "deepest Caused by expected on a 200 answer too, got: " + detail);
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void getOperationErrorShouldSurfaceNonJsonErrorBody() {
        // A plain-text error body (no JSON envelope) must still reach the caller instead of
        // being swallowed as an empty detail.
        com.sun.net.httpserver.HttpServer server;
        try {
            server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress(0), 0);
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        server.createContext("/", exchange -> {
            byte[] resp = "Gateway internal error: operation failed".getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, resp.length);
            exchange.getResponseBody().write(resp);
            exchange.close();
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            FlinkSqlGatewayRestClient stub = new FlinkSqlGatewayRestClient("http://localhost:" + port);
            String detail = stub.getOperationError("s-1", "op-1");
            Assertions.assertTrue(detail.contains("Gateway internal error"),
                    "plain-text error body expected, got: " + detail);
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void verifySessionContextShouldPassOnMatchAndFailOnMismatch() {
        // After USE, the effective context read back from the gateway must match the request —
        // a silent no-op selection aborts before user SQL runs (review round 2, comment 2).
        Assertions.assertNull(FlinkSqlGatewayExecutor.verifySessionContext(
                "catalog", "dict_hive_prod", "dict_hive_prod"));
        // Case-insensitive match passes.
        Assertions.assertNull(FlinkSqlGatewayExecutor.verifySessionContext(
                "catalog", "Dict_Hive_Prod", "dict_hive_prod"));
        // Mismatch (USE silently ignored) must fail with both values in the message.
        String msg = FlinkSqlGatewayExecutor.verifySessionContext(
                "catalog", "dict_hive_prod", "default_catalog");
        Assertions.assertNotNull(msg);
        Assertions.assertTrue(msg.contains("dict_hive_prod") && msg.contains("default_catalog"), msg);
        // Null read-back (no row) also fails.
        Assertions.assertNotNull(FlinkSqlGatewayExecutor.verifySessionContext(
                "database", "mydb", null));
    }
}
