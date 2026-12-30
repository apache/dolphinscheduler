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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.common.utils.OSUtils;
import org.apache.dolphinscheduler.plugin.task.api.TaskCallBack;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.plugin.task.api.model.ApplicationInfo;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.shell.IShellInterceptor;
import org.apache.dolphinscheduler.plugin.task.api.shell.IShellInterceptorBuilder;
import org.apache.dolphinscheduler.plugin.task.api.shell.ShellInterceptorBuilderFactory;
import org.apache.dolphinscheduler.plugin.task.api.utils.ProcessUtils;

import org.apache.hadoop.yarn.api.records.ApplicationId;
import org.apache.hadoop.yarn.api.records.ApplicationReport;
import org.apache.hadoop.yarn.api.records.FinalApplicationStatus;
import org.apache.hadoop.yarn.api.records.YarnApplicationState;
import org.apache.hadoop.yarn.client.api.YarnClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class FlinkSqlYarnApplicationTest {

    private static final String ID = "application_1234567890123_0001";
    private static final String CLUSTER_ID = "Cluster ID: " + ID;
    private static final String BATCH = "SET 'execution.runtime-mode' = 'batch';\r\n";
    private static final String STREAMING = "SET 'execution.runtime-mode' = 'streaming';";
    private static final String TARGET = "SET 'execution.target' = 'yarn-application';";

    @TempDir
    Path tempDir;
    private final TaskExecutionContext context = new TaskExecutionContext();
    private final FlinkTask task = Mockito.spy(new FlinkTask(context));
    private final TaskCallBack callback = mock(TaskCallBack.class);
    private final YarnClient client = mock(YarnClient.class);
    private final IShellInterceptor shell = mock(IShellInterceptor.class);
    private final Process process = mock(Process.class);

    @BeforeEach
    void setUp() throws InterruptedException {
        Mockito.doNothing().when(task).waitForNextPoll();
        when(process.waitFor(Mockito.anyLong(), Mockito.eq(TimeUnit.SECONDS))).thenReturn(true);
    }

    @Test
    void waitsForTheSubmittedApplicationAfterSqlClientExits() throws Exception {
        ApplicationReport accepted = report(YarnApplicationState.ACCEPTED, FinalApplicationStatus.UNDEFINED);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport finished = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(accepted, running, finished);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + "SET 'execution.target' = '${target}';", 0,
                    "previous application_1234567890123_0002\n\u001B[34;1m[INFO] Deploy script in application mode: \u001B[0m\n"
                            + CLUSTER_ID);
            verify(callback, Mockito.only()).updateRemoteApplicationInfo(17, new ApplicationInfo(ID));
            assertEquals(ID, context.getAppIds());
            assertEquals(0, context.getProcessId());
            verify(task).submitApplication();
            verify(task).trackApplicationStatus();
            verify(task, times(2)).waitForNextPoll();
            // The Worker reads the final result for both alerts and state mapping.
            assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
            assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
            verify(client, times(3)).getApplicationReport(ApplicationId.fromString(ID));
            verify(client).start();
            verify(client).stop();
        }
    }

    @ParameterizedTest
    @CsvSource({"FAILED,FAILED,FAILURE", "KILLED,KILLED,KILL", "FINISHED,FAILED,FAILURE",
            "FINISHED,UNDEFINED,FAILURE", "RUNNING,SUCCEEDED,RUNNING_EXECUTION"})
    void requiresBothSuccessfulTerminalStates(YarnApplicationState state, FinalApplicationStatus result,
                                              TaskExecutionStatus expected) throws Exception {
        ApplicationReport report = report(state, result);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(report);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            assertEquals(expected, new FlinkSqlYarnApplication().poll(ID));
        }
    }

    @Test
    void retriesTransientErrorsButFailsAfterRepeatedReportFailures() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        when(client.getApplicationReport(ApplicationId.fromString(ID)))
                .thenThrow(new IOException()).thenReturn(running).thenThrow(new IOException());
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            FlinkSqlYarnApplication application = new FlinkSqlYarnApplication();
            for (int i = 0; i < 4; i++) {
                assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, application.poll(ID));
            }
            assertEquals(TaskExecutionStatus.FAILURE, application.poll(ID));
            verify(client).stop();
        }
    }

    @Test
    void reportsOneContextUpdateAndReusesTheApplicationIdOnRetry() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport success = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID)))
                .thenThrow(new IOException(), new IOException(), new IOException(), new IOException())
                .thenReturn(running, success);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(TARGET, "SET execution.runtime-mode='${mode}'; SELECT 1;", 0, CLUSTER_ID);
            verify(task, times(2)).waitForNextPoll();
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());

            FlinkTask next = retryFromReportedContext(ID);
            next.handle(callback);
            assertEquals(ID, next.getAppIds());
            assertEquals(Collections.singletonList(ID), next.getApplicationIds());
            assertEquals(TaskExecutionStatus.SUCCESS, next.getExitStatus());
            verify(next, Mockito.never()).submitApplication();
            verify(next, times(2)).waitForNextPoll();
            verify(shell).execute();
        }
    }

    @ParameterizedTest
    @CsvSource({"FINISHED,SUCCEEDED,SUCCESS", "KILLED,KILLED,KILL", "FINISHED,KILLED,KILL",
            "FINISHED,UNDEFINED,FAILURE"})
    void retryDoesNotResubmitWithoutConfirmedFailure(YarnApplicationState state, FinalApplicationStatus result,
                                                     TaskExecutionStatus expected) throws Exception {
        context.setAppIds(ID);
        ApplicationReport previous = report(state, result);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(previous);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 0, "Cluster ID: application_1234567890123_0002");
            assertEquals(expected, task.getExitStatus());
            assertEquals(ID, context.getAppIds());
            verify(shell, Mockito.never()).execute();
            verify(client).stop();
        }
    }

    @ParameterizedTest
    @CsvSource({"FAILED,FAILED,false,false", "FINISHED,FAILED,false,false", "KILLED,KILLED,true,false",
            "FINISHED,KILLED,true,false", "KILLED,KILLED,true,true"})
    void resubmitsAfterFailureOrExplicitRecoveryOfAKilledApplication(YarnApplicationState state,
                                                                     FinalApplicationStatus result,
                                                                     boolean recovery,
                                                                     boolean transientError) throws Exception {
        String replacement = "application_1234567890123_0002";
        context.setAppIds(ID);
        context.setFailureRecovery(recovery);
        ApplicationReport failed = report(state, result);
        ApplicationReport success = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        if (transientError) {
            when(client.getApplicationReport(ApplicationId.fromString(ID))).thenThrow(new IOException())
                    .thenReturn(failed);
        } else {
            when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(failed);
        }
        when(client.getApplicationReport(ApplicationId.fromString(replacement))).thenReturn(success);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 0, "Cluster ID: " + replacement);
            verify(shell).execute();
            verify(callback).updateRemoteApplicationInfo(17, new ApplicationInfo(replacement));
            assertEquals(replacement, context.getAppIds());
            assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cannotResubmitWhenMonitoringFailsToStart(boolean recovery) throws Exception {
        context.setFailureRecovery(recovery);
        context.setAppIds(ID);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenThrow(new IllegalStateException("RM unavailable"));
            submit(BATCH + TARGET, 0, CLUSTER_ID);
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
            assertEquals(ID, context.getAppIds());
            verify(shell, Mockito.never()).execute();
            Mockito.verifyNoInteractions(callback);
        }
    }

    @Test
    void recoveryStopsAfterRepeatedReportFailuresWithoutSubmitting() throws Exception {
        context.setAppIds(ID);
        context.setFailureRecovery(true);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenThrow(new IOException());
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 0, "");
            verify(client, times(3)).getApplicationReport(ApplicationId.fromString(ID));
            verify(shell, Mockito.never()).execute();
            Mockito.verifyNoInteractions(callback);
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
        }
    }

    @Test
    void monitoringOutageAfterReattachmentDoesNotOverrideAnExternalKill() throws Exception {
        context.setAppIds(ID);
        context.setFailureRecovery(true);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport killed = report(YarnApplicationState.KILLED, FinalApplicationStatus.KILLED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running)
                .thenThrow(new IOException(), new IOException(), new IOException()).thenReturn(killed);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 0, "");
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
            FlinkTask retry = retryFromReportedContext(ID);
            retry.handle(callback);
            assertEquals(TaskExecutionStatus.KILL, retry.getExitStatus());
            verify(retry, Mockito.never()).submitApplication();
            verify(shell, Mockito.never()).execute();
        }
    }

    @Test
    void recoveryReattachesIfTheApplicationIsStillRunning() throws Exception {
        context.setAppIds(ID);
        context.setFailureRecovery(true);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport success = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, success);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 0, "");
            verify(shell, Mockito.never()).execute();
            assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
        }
    }

    @Test
    void retryRejectsAmbiguousApplicationIdsBeforeSubmitting() throws Exception {
        context.setAppIds(ID + ",application_1234567890123_0002");
        assertThrows(TaskException.class, () -> submit(BATCH + TARGET, 0, CLUSTER_ID));
        verify(shell, Mockito.never()).execute();
    }

    @Test
    void failedKillLeavesTheApplicationRunningAndCanBeRetried() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport killed = report(YarnApplicationState.KILLED, FinalApplicationStatus.KILLED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, running, killed);
        try (
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class);
                MockedStatic<OSUtils> os = mockStatic(OSUtils.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            os.when(() -> OSUtils.getSudoCmd(Mockito.eq("tenant"), Mockito.anyString())).thenReturn("kill-command");
            os.when(() -> OSUtils.exeCmd("kill-command")).thenThrow(new IOException("kill rejected")).thenReturn("");
            Mockito.doAnswer(invocation -> {
                assertThrows(TaskException.class, task::cancelApplication);
                return null;
            }).doAnswer(invocation -> {
                task.cancelApplication();
                verify(client, Mockito.never()).stop();
                return null;
            }).when(task).waitForNextPoll();
            submit(BATCH + TARGET, 0, CLUSTER_ID);
            assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
            verify(client).stop();
            os.verify(() -> OSUtils.exeCmd("kill-command"), times(2));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "unrelated " + ID, CLUSTER_ID + " suffix",
            CLUSTER_ID + "\nCluster ID: application_1234567890123_0002"})
    void successfulClientWithoutUniqueIdBlocksResubmissionOnRetry(String output) throws Exception {
        submit(BATCH + TARGET, 0, output);
        assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
        assertTrue(task.getApplicationIds().isEmpty());
        assertEquals(TaskConstants.UNRESOLVED_YARN_APPLICATION, context.getAppIds());
        FlinkTask retry = retryFromReportedContext(TaskConstants.UNRESOLVED_YARN_APPLICATION);
        try (MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class)) {
            retry.handle(callback);
            assertEquals(TaskExecutionStatus.FAILURE, retry.getExitStatus());
            assertTrue(retry.getApplicationIds().isEmpty());
            verify(retry, Mockito.never()).submitApplication();
            verify(retry, Mockito.never()).trackApplicationStatus();
            verify(shell).execute();
            retry.cancelApplication();
            task.cancelApplication();
            processes.verifyNoInteractions();
        }
    }

    @Test
    void unresolvedSubmissionReplacesTheFailedApplicationId() throws Exception {
        context.setAppIds(ID);
        ApplicationReport failed = report(YarnApplicationState.FAILED, FinalApplicationStatus.FAILED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(failed);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 0, "");
            FlinkTask retry = retryFromReportedContext(TaskConstants.UNRESOLVED_YARN_APPLICATION);
            retry.handle(callback);
            assertEquals(TaskExecutionStatus.FAILURE, retry.getExitStatus());
            verify(client).getApplicationReport(ApplicationId.fromString(ID));
            verify(retry, Mockito.never()).submitApplication();
        }
    }

    @Test
    void recoveryCannotResubmitAnUnresolvedApplication() throws Exception {
        context.setAppIds(TaskConstants.UNRESOLVED_YARN_APPLICATION);
        context.setFailureRecovery(true);
        submit(BATCH + TARGET, 0, CLUSTER_ID);
        verify(shell, Mockito.never()).execute();
        assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
    }

    @Test
    void failedClientWithoutIdDoesNotBlockRetries() throws Exception {
        submit(BATCH + TARGET, 1, "");
        assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
        Mockito.verifyNoInteractions(callback);
    }

    @Test
    void preservesClientFailure() throws Exception {
        submit(BATCH + TARGET, 1, CLUSTER_ID);
        assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
    }

    @Test
    void closesYarnClientWhenTrackingIsInterrupted() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running);
        Mockito.doThrow(new InterruptedException()).when(task).waitForNextPoll();
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            assertThrows(TaskException.class, () -> submit(BATCH + TARGET, 0, CLUSTER_ID));
            assertTrue(Thread.interrupted());
            verify(client).stop();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void killedClientDoesNotImplyKilledApplication() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport finished = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, finished);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(BATCH + TARGET, 137, CLUSTER_ID);
            assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
            verify(client).stop();
        }
    }

    @Test
    void handlesCancellationBeforeTheClientFinishesReportingTheId() throws Exception {
        Mockito.doAnswer(invocation -> {
            task.cancelApplication();
            return true;
        }).when(process).waitFor(Mockito.anyLong(), Mockito.eq(TimeUnit.SECONDS));
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport killed = report(YarnApplicationState.KILLED, FinalApplicationStatus.KILLED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, killed);
        try (
                MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class);
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            processes.when(() -> ProcessUtils.kill(context)).thenReturn(true);
            processes.when(() -> ProcessUtils.getApplicationStatus(null, "17")).thenReturn(TaskExecutionStatus.SUCCESS);
            submit(BATCH + TARGET, 137, CLUSTER_ID);
            processes.verify(() -> ProcessUtils.kill(context));
            processes.verify(() -> ProcessUtils.cancelApplication(context, ID));
            assertEquals(ID, context.getAppIds());
            verify(task).waitForNextPoll();
            assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
        }
    }

    @Test
    void cancelsOnlyThisApplicationOnce() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport killed = report(YarnApplicationState.KILLED, FinalApplicationStatus.KILLED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, running, killed);
        try (
                MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class);
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            processes.when(() -> ProcessUtils.getApplicationStatus(null, "17")).thenReturn(TaskExecutionStatus.SUCCESS);
            Mockito.doAnswer(invocation -> {
                task.cancelApplication();
                return null;
            }).when(task).waitForNextPoll();
            submit(BATCH + TARGET, 0, CLUSTER_ID);
            verify(task, times(2)).waitForNextPoll();
            assertEquals(ID, context.getAppIds());
            processes.verify(() -> ProcessUtils.cancelApplication(context, ID));
            assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
            verify(client).stop();
        }
    }

    @ParameterizedTest
    @CsvSource({"FINISHED,SUCCEEDED,SUCCESS", "FAILED,FAILED,FAILURE"})
    void cancellationDoesNotOverrideAConcurrentTerminalResult(YarnApplicationState state,
                                                              FinalApplicationStatus result,
                                                              TaskExecutionStatus expected) throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport terminal = report(state, result);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, terminal);
        try (
                MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class);
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            processes.when(() -> ProcessUtils.getApplicationStatus(null, "17")).thenReturn(TaskExecutionStatus.SUCCESS);
            Mockito.doAnswer(invocation -> {
                task.cancelApplication();
                return null;
            }).when(task).waitForNextPoll();
            submit(BATCH + TARGET, 0, CLUSTER_ID);
            assertEquals(expected, task.getExitStatus());
            task.cancelApplication();
            processes.verify(() -> ProcessUtils.cancelApplication(context, ID));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SET execution.target=yarn-session;", "SET execution.target=local;",
            "RESET 'execution.target';", "RESET;", "SET execution.runtime-mode=streaming;"})
    void respectsOverridesAndLeavesOtherTargetsAlone(String override) throws Exception {
        submit(BATCH + TARGET + override, 0, "Connected to " + ID);
        verify(callback).updateTaskInstanceInfo(17);
        verify(task, Mockito.never()).submitApplication();
        verify(task, Mockito.never()).trackApplicationStatus();
        assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
    }

    @Test
    void tracksBatchDeclaredOnlyInTheMainScriptAfterParameterReplacement() throws Exception {
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport failed = report(YarnApplicationState.FAILED, FinalApplicationStatus.FAILED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, failed);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            submit(TARGET, "SET 'execution.runtime-mode' = '${mode}'; SELECT 1;", 0, CLUSTER_ID);
            verify(callback).updateRemoteApplicationInfo(17, new ApplicationInfo(ID));
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
        }
    }

    @Test
    void doesNotTrackStreamingOverrideEvenWhenAnApplicationIdIsPrinted() throws Exception {
        submit(TARGET + BATCH, STREAMING + "INSERT INTO sink SELECT * FROM src;", 0, CLUSTER_ID);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
            yarn.verifyNoInteractions();
        }
        verify(callback, Mockito.never()).updateRemoteApplicationInfo(Mockito.anyInt(), Mockito.any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            BATCH + "SELECT 1;",
            STREAMING + BATCH + "INSERT INTO sink SELECT * FROM src;",
            "CREATE TEMPORARY VIEW v AS SELECT 1; /* test */ SET execution.runtime-mode=BATCH; SELECT * FROM v;",
            "SET /* hint */ 'execution.runtime-mode' = 'BATCH'; -- comment\nSELECT 1;",
            BATCH + "SELECT 1; " + STREAMING,
            BATCH + "CREATE TABLE target AS SELECT * FROM src; " + STREAMING,
            "SET execution.runtime-mode=\"batch\"; SELECT 1;",
            BATCH + "WITH t AS (SELECT 1) SELECT * FROM t; RESET;",
            BATCH + "EXECUTE STATEMENT SET BEGIN INSERT INTO t SELECT 1; END; " + STREAMING
    })
    void usesTheBatchModeInEffectWhenTheJobIsSubmitted(String script) {
        assertTrue(isBatchApplication(TARGET + STREAMING, script));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT 1;",
            "-- " + BATCH + " SELECT 1;",
            "/* " + BATCH + " */ SELECT 1;",
            "SET 'pipeline.name' = 'x; SET execution.runtime-mode=batch;'; SELECT 1;",
            "CREATE VIEW `x; SET execution.runtime-mode=batch;` AS SELECT 1; SELECT 1;",
            "INSERT INTO sink SELECT * FROM src;" + BATCH,
            BATCH + "RESET 'execution.runtime-mode'; SELECT 1;",
            BATCH + "RESET; SELECT 1;",
            BATCH + "SET execution.runtime-mode=automatic; SELECT 1;"
    })
    void ignoresCommentsQuotedTextLateAndResetSettings(String script) {
        assertFalse(isBatchApplication(TARGET, script));
    }

    @Test
    void resetInTheMainScriptRestoresTheDeploymentDefaults() {
        assertTrue(isBatchApplication(TARGET + BATCH, STREAMING + "RESET 'execution.runtime-mode'; SELECT 1;"));
        assertFalse(isBatchApplication(TARGET + STREAMING, BATCH + "RESET; SELECT 1;"));
    }

    @Test
    void onlyTheInitializationScriptCanSelectApplicationDeployment() {
        assertFalse(isBatchApplication(null, TARGET + BATCH + "SELECT 1;"));
        assertFalse(isBatchApplication("SET execution.target=yarn-session;", TARGET + BATCH + "SELECT 1;"));
        assertTrue(isBatchApplication(TARGET + BATCH, "SET execution.target=local; SELECT 1;"));
    }

    private boolean isBatchApplication(String init, String script) {
        FlinkParameters params = new FlinkParameters();
        params.setProgramType(ProgramType.SQL);
        params.setInitScript(init);
        params.setRawScript(script);
        return FlinkSqlYarnApplication.isBatchApplication(params);
    }

    @Test
    void detectsOnlyExplicitBatchSqlOptions() {
        FlinkParameters params = new FlinkParameters();
        params.setProgramType(ProgramType.SQL);
        params.setRawScript("SELECT 1;");
        params.setInitScript(TARGET);
        assertFalse(FlinkSqlYarnApplication.isBatchApplication(params));
        params.setInitScript(
                BATCH + "/* " + TARGET + " */ -- " + TARGET + "\nSELECT '; SET execution.target=yarn-application;';");
        assertFalse(FlinkSqlYarnApplication.isBatchApplication(params));
        params.setInitScript("-- test\nset execution.runtime-mode=BATCH; /* comment */ " + TARGET);
        assertTrue(FlinkSqlYarnApplication.isBatchApplication(params));
        params.setProgramType(ProgramType.JAVA);
        assertFalse(FlinkSqlYarnApplication.isBatchApplication(params));
    }

    private ApplicationReport report(YarnApplicationState state, FinalApplicationStatus result) {
        ApplicationReport report = mock(ApplicationReport.class);
        when(report.getYarnApplicationState()).thenReturn(state);
        when(report.getFinalApplicationStatus()).thenReturn(result);
        return report;
    }

    private FlinkTask retryFromReportedContext(String expectedAppLink) throws InterruptedException {
        ArgumentCaptor<ApplicationInfo> update = ArgumentCaptor.forClass(ApplicationInfo.class);
        verify(callback, Mockito.only()).updateRemoteApplicationInfo(Mockito.eq(17), update.capture());
        String appLink = update.getValue().getAppIds();
        assertEquals(expectedAppLink, appLink);
        TaskExecutionContext retry = new TaskExecutionContext();
        retry.setTaskInstanceId(18);
        retry.setTaskParams(context.getTaskParams());
        retry.setPrepareParamsMap(context.getPrepareParamsMap());
        retry.setAppIds(appLink);
        FlinkTask next = Mockito.spy(new FlinkTask(retry));
        Mockito.doNothing().when(next).waitForNextPoll();
        next.init();
        return next;
    }

    private void submit(String init, int exitCode, String output) throws Exception {
        submit(init, "SELECT 1;", exitCode, output);
    }

    private void submit(String init, String script, int exitCode, String output) throws Exception {
        FlinkParameters params = new FlinkParameters();
        params.setProgramType(ProgramType.SQL);
        params.setDeployMode(FlinkDeployMode.STANDALONE);
        params.setInitScript(init);
        params.setRawScript(script);
        context.setTaskParams(JSONUtils.toJsonString(params));
        context.setTaskInstanceId(17);
        context.setTenantCode("tenant");
        context.setTaskAppId("17");
        context.setStartTime(System.currentTimeMillis());
        context.setTaskTimeout(60);
        context.setExecutePath(tempDir.toString());
        context.setPrepareParamsMap(new HashMap<>());
        context.getPrepareParamsMap().put("target", new Property("target", null, null, "yarn-application"));
        context.getPrepareParamsMap().put("mode", new Property("mode", null, null, "batch"));
        Path log = tempDir.resolve("task.log");
        Files.write(log, Collections.singletonList("Cluster ID: application_1234567890123_9999"),
                StandardCharsets.UTF_8);
        context.setLogPath(log.toString());

        when(process.getInputStream()).thenReturn(new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8)));
        when(process.exitValue()).thenReturn(exitCode);
        IShellInterceptorBuilder builder = mock(IShellInterceptorBuilder.class, RETURNS_SELF);
        when(builder.build()).thenReturn(shell);
        when(shell.execute()).thenReturn(process);
        try (MockedStatic<ShellInterceptorBuilderFactory> factory = mockStatic(ShellInterceptorBuilderFactory.class)) {
            factory.when(ShellInterceptorBuilderFactory::newBuilder).thenReturn(builder);
            task.init();
            task.handle(callback);
        }
    }
}
