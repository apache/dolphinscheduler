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
    }

    @Test
    public void interpretSubmitResultShouldMarkJobIdAloneAsSubmitted() {
        // A lone job-id column is only an acceptance receipt; the executor tracks the job to a
        // terminal state before reporting success (review comment 1).
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.JOB_SUBMITTED,
                FlinkSqlGatewayExecutor.interpretSubmitResult(true, true, false, null));
    }

    @Test
    public void disablesDmlSyncShouldCatchSetFalseAndResets() {
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'='false'"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "  set   'table.dml-sync' = 'false' ; "));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync(
                "RESET 'table.dml-sync'"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync("reset;"));
        Assertions.assertTrue(FlinkSqlGatewayExecutor.disablesDmlSync("RESET ALL;"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "SET 'table.dml-sync'='true'"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(
                "INSERT INTO db.t SELECT * FROM db.s"));
        Assertions.assertFalse(FlinkSqlGatewayExecutor.disablesDmlSync(null));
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
                        new ArrayList<>(Collections.singletonList("status")), rows));
        // SELECT 'FAILED' AS status — likewise an ordinary value, not a failed job.
        rows = new ArrayList<>();
        rows.add(new ArrayList<>(Collections.singletonList("FAILED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.SUCCESS,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Collections.singletonList("status")), rows));
        // A real job-status column (values from the Flink status domain) still decides.
        rows = new ArrayList<>();
        rows.add(new ArrayList<>(Collections.singletonList("FAILED")));
        Assertions.assertEquals(
                FlinkSqlGatewayExecutor.SubmitOutcome.FAILURE,
                FlinkSqlGatewayExecutor.interpretRestResult(
                        new ArrayList<>(Arrays.asList("job id", "status")),
                        new ArrayList<>(Arrays.asList(
                                new ArrayList<>(Arrays.asList("abc", "FAILED")),
                                new ArrayList<>(Arrays.asList("def", "FINISHED"))))));
    }
}
