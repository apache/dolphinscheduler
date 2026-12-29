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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
    private final FlinkTask task = new FlinkTask(context);
    private final TaskCallBack callback = mock(TaskCallBack.class);
    private final YarnClient client = mock(YarnClient.class);
    private final IShellInterceptor shell = mock(IShellInterceptor.class);

    @Test
    void waitsForTheSubmittedApplicationAfterSqlClientExits() throws Exception {
        submit(BATCH + "SET 'execution.target' = '${target}';", 0,
                "previous application_1234567890123_0002\n\u001B[34;1m[INFO] Deploy script in application mode: \u001B[0m\n"
                        + CLUSTER_ID);
        verify(callback).updateRemoteApplicationInfo(17, new ApplicationInfo(ID));
        assertEquals(ID, context.getAppIds());
        assertEquals(0, context.getProcessId());

        ApplicationReport accepted = report(YarnApplicationState.ACCEPTED, FinalApplicationStatus.UNDEFINED);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport finished = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(accepted, running, finished);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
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
    void retryAfterResourceManagerOutageTracksTheOriginalApplication() throws Exception {
        submit(TARGET, "SET execution.runtime-mode='${mode}'; SELECT 1;", 0, CLUSTER_ID);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport success = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID)))
                .thenThrow(new IOException(), new IOException(), new IOException(), new IOException())
                .thenReturn(running, success);
        try (
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class);
                MockedStatic<ShellInterceptorBuilderFactory> factory =
                        mockStatic(ShellInterceptorBuilderFactory.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());

            // The Master creates a new instance and copies the previous appLink into appIds.
            TaskExecutionContext retry = new TaskExecutionContext();
            retry.setTaskInstanceId(18);
            retry.setTaskParams(context.getTaskParams());
            retry.setPrepareParamsMap(context.getPrepareParamsMap());
            retry.setAppIds(context.getAppIds());
            FlinkTask next = new FlinkTask(retry);
            next.init();
            next.handle(callback);
            assertEquals(ID, next.getAppIds());
            assertEquals(Collections.singletonList(ID), next.getApplicationIds());
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, next.getExitStatus());
            assertEquals(TaskExecutionStatus.SUCCESS, next.getExitStatus());
            factory.verifyNoInteractions();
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
    @ValueSource(strings = {"FAILED", "FINISHED"})
    void retrySubmitsOnceWhenYarnConfirmsFailure(YarnApplicationState state) throws Exception {
        String replacement = "application_1234567890123_0002";
        context.setAppIds(ID);
        ApplicationReport failed = report(state, FinalApplicationStatus.FAILED);
        ApplicationReport success = report(YarnApplicationState.FINISHED, FinalApplicationStatus.SUCCEEDED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(failed);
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

    @Test
    void retryCannotResubmitWhenMonitoringFailsToStart() throws Exception {
        context.setAppIds(ID);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenThrow(new IllegalStateException("RM unavailable"));
            submit(BATCH + TARGET, 0, CLUSTER_ID);
            assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
            assertEquals(ID, context.getAppIds());
            verify(shell, Mockito.never()).execute();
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
        submit(BATCH + TARGET, 0, CLUSTER_ID);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport killed = report(YarnApplicationState.KILLED, FinalApplicationStatus.KILLED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, running, killed);
        try (
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class);
                MockedStatic<OSUtils> os = mockStatic(OSUtils.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            os.when(() -> OSUtils.getSudoCmd(Mockito.eq("tenant"), Mockito.anyString())).thenReturn("kill-command");
            os.when(() -> OSUtils.exeCmd("kill-command")).thenThrow(new IOException("kill rejected")).thenReturn("");
            assertThrows(TaskException.class, task::cancelApplication);
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            task.cancelApplication();
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            verify(client, Mockito.never()).stop();
            assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
            verify(client).stop();
            os.verify(() -> OSUtils.exeCmd("kill-command"), times(2));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "unrelated " + ID, CLUSTER_ID + " suffix",
            CLUSTER_ID + "\nCluster ID: application_1234567890123_0002"})
    void rejectsMissingOrAmbiguousClusterIds(String output) throws Exception {
        submit(BATCH + TARGET, 0, output);
        assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
        assertTrue(task.getApplicationIds().isEmpty());
        try (MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class)) {
            task.cancelApplication();
            processes.verifyNoInteractions();
        }
    }

    @Test
    void preservesClientFailure() throws Exception {
        submit(BATCH + TARGET, 1, CLUSTER_ID);
        assertEquals(TaskExecutionStatus.FAILURE, task.getExitStatus());
    }

    @Test
    void handlesCancellationBeforeTheClientFinishesReportingTheId() throws Exception {
        Mockito.doAnswer(invocation -> {
            task.cancelApplication();
            return null;
        }).when(callback).updateTaskInstanceInfo(17);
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
            processes.verify(() -> ProcessUtils.cancelYarnApplication(context, ID));
            assertEquals(ID, context.getAppIds());
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
        }
    }

    @Test
    void cancelsOnlyThisApplicationOnce() throws Exception {
        submit(BATCH + TARGET, 0, CLUSTER_ID);
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport killed = report(YarnApplicationState.KILLED, FinalApplicationStatus.KILLED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, running, killed);
        try (
                MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class);
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            task.cancelApplication();
            task.cancelApplication();
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
            verify(client, Mockito.never()).stop();
            assertEquals(ID, context.getAppIds());
            processes.verify(() -> ProcessUtils.cancelYarnApplication(context, ID));
            processes.verifyNoMoreInteractions();
            assertEquals(TaskExecutionStatus.KILL, task.getExitStatus());
            verify(client).stop();
        }
    }

    @ParameterizedTest
    @CsvSource({"FINISHED,SUCCEEDED,SUCCESS", "FAILED,FAILED,FAILURE"})
    void cancellationDoesNotOverrideAConcurrentTerminalResult(YarnApplicationState state,
                                                              FinalApplicationStatus result,
                                                              TaskExecutionStatus expected) throws Exception {
        submit(BATCH + TARGET, 0, CLUSTER_ID);
        ApplicationReport terminal = report(state, result);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(terminal);
        try (
                MockedStatic<ProcessUtils> processes = mockStatic(ProcessUtils.class);
                MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            task.cancelApplication();
            assertEquals(expected, task.getExitStatus());
            task.cancelApplication();
            processes.verify(() -> ProcessUtils.cancelYarnApplication(context, ID));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SET execution.target=yarn-session;", "SET execution.target=local;",
            "RESET 'execution.target';", "RESET;", "SET execution.runtime-mode=streaming;"})
    void respectsOverridesAndLeavesOtherTargetsAlone(String override) throws Exception {
        submit(BATCH + TARGET + override, 0, "Connected to " + ID);
        assertEquals(TaskExecutionStatus.SUCCESS, task.getExitStatus());
    }

    @Test
    void tracksBatchDeclaredOnlyInTheMainScriptAfterParameterReplacement() throws Exception {
        submit(TARGET, "SET 'execution.runtime-mode' = '${mode}'; SELECT 1;", 0, CLUSTER_ID);
        verify(callback).updateRemoteApplicationInfo(17, new ApplicationInfo(ID));
        ApplicationReport running = report(YarnApplicationState.RUNNING, FinalApplicationStatus.UNDEFINED);
        ApplicationReport failed = report(YarnApplicationState.FAILED, FinalApplicationStatus.FAILED);
        when(client.getApplicationReport(ApplicationId.fromString(ID))).thenReturn(running, failed);
        try (MockedStatic<YarnClient> yarn = mockStatic(YarnClient.class)) {
            yarn.when(YarnClient::createYarnClient).thenReturn(client);
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, task.getExitStatus());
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

        Process process = mock(Process.class);
        when(process.getInputStream()).thenReturn(new ByteArrayInputStream(output.getBytes(StandardCharsets.UTF_8)));
        when(process.waitFor(Mockito.anyLong(), Mockito.eq(TimeUnit.SECONDS))).thenReturn(true);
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
