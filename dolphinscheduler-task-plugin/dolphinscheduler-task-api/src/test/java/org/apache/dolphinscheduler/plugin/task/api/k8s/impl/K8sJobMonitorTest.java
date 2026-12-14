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

package org.apache.dolphinscheduler.plugin.task.api.k8s.impl;

import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.EXIT_CODE_FAILURE;
import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.EXIT_CODE_SUCCESS;
import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.RUNNING_CODE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.plugin.task.api.model.TaskResponse;
import org.apache.dolphinscheduler.plugin.task.api.utils.K8sJobInformerRegistry.JobInformerRegistration;
import org.apache.dolphinscheduler.plugin.task.api.utils.K8sUtils;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobBuilder;
import io.fabric8.kubernetes.api.model.batch.v1.JobStatus;
import io.fabric8.kubernetes.client.informers.ResourceEventHandler;

public class K8sJobMonitorTest {

    private static final long AWAIT_SECONDS = 20L;

    private final String namespace = "namespace";
    private final int taskInstanceId = 1000;
    private final String taskName = "k8s_task_test";
    private Job job;
    private K8sUtils k8sUtils;
    private TaskExecutionContext taskRequest;

    @BeforeEach
    public void before() {
        taskRequest = new TaskExecutionContext();
        taskRequest.setTaskInstanceId(taskInstanceId);
        taskRequest.setTaskName(taskName);
        k8sUtils = mock(K8sUtils.class);
        job = new JobBuilder()
                .withNewMetadata()
                .withName(String.format("%s-%s", taskName, taskInstanceId))
                .withNamespace(namespace)
                .endMetadata()
                .build();
    }

    @Test
    public void testGetK8sJobStatusTreatsNullJobAndNullStatusAsRunning() {
        assertEquals(RUNNING_CODE, K8sJobMonitor.getK8sJobStatus(null));
        assertEquals(RUNNING_CODE, K8sJobMonitor.getK8sJobStatus(jobWithoutStatus()));
        assertEquals(EXIT_CODE_SUCCESS, K8sJobMonitor.getK8sJobStatus(jobWithStatus(1, null)));
        assertEquals(EXIT_CODE_FAILURE, K8sJobMonitor.getK8sJobStatus(jobWithStatus(null, 1)));
    }

    @Test
    public void testMonitorOnUpdateSuccess() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorOnUpdateFailed() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onUpdate(job, jobWithStatus(null, 1));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorOnDelete() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onDelete(job, false);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorOnAddSuccess() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onAdd(jobWithStatus(1, null));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorOnAddFailed() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onAdd(jobWithStatus(null, 1));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorOnAddWithoutStatusStaysRunning() throws Exception {
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace))).thenReturn(jobWithoutStatus());
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onAdd(jobWithoutStatus());
        assertTrue(harness.thread.isAlive());
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorOnAddRunning() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onAdd(jobWithStatus(null, null));
        assertTrue(harness.thread.isAlive());
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorInformerStartFailed() throws Exception {
        doThrow(new RuntimeException("informer start failed")).when(k8sUtils)
                .registerBatchJobListener(eq(namespace), eq(job.getMetadata().getName()), any());
        TaskResponse taskResponse = new TaskResponse();
        Thread thread = new Thread(() -> createMonitor(taskRequest).monitorUntilTerminal(job, taskResponse));
        thread.start();
        thread.join(AWAIT_SECONDS * 1000);
        assertFalse(thread.isAlive());
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testInformerStartFailureIsNotOverwrittenByLaterSuccess() throws Exception {
        CompletableFuture<Void> startFuture = new CompletableFuture<>();
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse, startFuture);
        startFuture.completeExceptionally(new RuntimeException("too old resource version"));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorIgnoreRunningUpdate() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onUpdate(job, jobWithStatus(null, null));
        assertTrue(harness.thread.isAlive());
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorDoesNotOverwriteFirstTerminalStatus() throws Exception {
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        harness.handler.onDelete(job, false);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorTimeout() throws Exception {
        taskRequest.setTaskTimeoutStrategy(TaskTimeoutStrategy.FAILED);
        taskRequest.setTaskTimeout(1);

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testTimeoutFailureIsNotOverwrittenByLaterSuccess() throws Exception {
        taskRequest.setTaskTimeoutStrategy(TaskTimeoutStrategy.FAILED);
        taskRequest.setTaskTimeout(1);

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest), taskResponse);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
        harness.handler.onUpdate(job, jobWithStatus(1, null));
        harness.handler.onAdd(jobWithStatus(1, null));
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
    }

    @Test
    public void testMonitorJobStatusPollingSuccess() throws Exception {
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace)))
                .thenReturn(jobWithStatus(1, null));

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest, 1L,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES), taskResponse);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
        verify(k8sUtils).getJob(eq(job.getMetadata().getName()), eq(namespace));
    }

    @Test
    public void testNullStatusPollsStayRunningUntilTerminalStatus() throws Exception {
        CountDownLatch nullStatusPolls = new CountDownLatch(K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES);
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace))).thenAnswer(invocation -> {
            nullStatusPolls.countDown();
            return jobWithoutStatus();
        });

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest, 1L,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES), taskResponse);
        assertTrue(nullStatusPolls.await(AWAIT_SECONDS, TimeUnit.SECONDS),
                "expected several successful GETs of a Job with a null status");
        assertTrue(harness.thread.isAlive(), "null status must not be counted as a poll failure");
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace)))
                .thenReturn(jobWithStatus(1, null));
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testNullStatusGetsDoNotAccumulatePollFailures() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        CountDownLatch reachedTerminalPoll = new CountDownLatch(1);
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace))).thenAnswer(invocation -> {
            int call = calls.incrementAndGet();
            if (call == 1 || call == 2 || call == 6 || call == 7) {
                throw new RuntimeException("apiserver unreachable");
            }
            if (call >= 8) {
                reachedTerminalPoll.countDown();
                return jobWithStatus(1, null);
            }
            return jobWithoutStatus();
        });

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest, 1L,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES), taskResponse);
        assertTrue(reachedTerminalPoll.await(AWAIT_SECONDS, TimeUnit.SECONDS),
                "polling stopped early, exit=" + taskResponse.getExitStatusCode() + ", calls=" + calls.get());
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
        assertTrue(calls.get() >= 8);
    }

    @Test
    public void testMonitorJobStatusPollingDeleted() throws Exception {
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace))).thenReturn(null);

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest, 1L,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES), taskResponse);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
        verify(k8sUtils).getJob(eq(job.getMetadata().getName()), eq(namespace));
    }

    @Test
    public void testFewerThanThreeGetFailuresDoNotFailTheTask() throws Exception {
        CountDownLatch twoFailures = new CountDownLatch(2);
        CountDownLatch releaseThirdGet = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace))).thenAnswer(invocation -> {
            int call = calls.incrementAndGet();
            if (call <= 2) {
                twoFailures.countDown();
                throw new RuntimeException("apiserver unreachable");
            }
            assertTrue(releaseThirdGet.await(AWAIT_SECONDS, TimeUnit.SECONDS));
            return jobWithStatus(1, null);
        });

        taskRequest.setTaskTimeoutStrategy(TaskTimeoutStrategy.WARN);
        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest, 1L,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES), taskResponse);
        assertTrue(twoFailures.await(AWAIT_SECONDS, TimeUnit.SECONDS));
        assertTrue(harness.thread.isAlive(), "two GET failures must not fail the task");
        releaseThirdGet.countDown();
        finishWatcher(harness);
        assertEquals(EXIT_CODE_SUCCESS, taskResponse.getExitStatusCode());
    }

    @Test
    public void testThreeConsecutiveGetFailuresFailTheTask() throws Exception {
        taskRequest.setTaskTimeoutStrategy(TaskTimeoutStrategy.WARN);
        when(k8sUtils.getJob(eq(job.getMetadata().getName()), eq(namespace)))
                .thenThrow(new RuntimeException("apiserver unreachable"));

        TaskResponse taskResponse = new TaskResponse();
        WatcherHarness harness = startMonitor(createMonitor(taskRequest, 1L,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES), taskResponse);
        finishWatcher(harness);
        assertEquals(EXIT_CODE_FAILURE, taskResponse.getExitStatusCode());
        verify(k8sUtils, atLeast(K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES))
                .getJob(eq(job.getMetadata().getName()), eq(namespace));
    }

    private K8sJobMonitor createMonitor(TaskExecutionContext taskExecutionContext) {
        return createMonitor(taskExecutionContext, K8sJobMonitor.DEFAULT_POLL_INTERVAL_SECONDS,
                K8sJobMonitor.DEFAULT_MAX_CONSECUTIVE_POLL_FAILURES);
    }

    private K8sJobMonitor createMonitor(TaskExecutionContext taskExecutionContext,
                                        long pollIntervalSeconds,
                                        int maxConsecutivePollFailures) {
        return new K8sJobMonitor(k8sUtils, taskExecutionContext, pollIntervalSeconds, maxConsecutivePollFailures);
    }

    private WatcherHarness startMonitor(K8sJobMonitor monitor, TaskResponse taskResponse) throws InterruptedException {
        return startMonitor(monitor, taskResponse, CompletableFuture.completedFuture(null));
    }

    private WatcherHarness startMonitor(K8sJobMonitor monitor,
                                        TaskResponse taskResponse,
                                        CompletableFuture<Void> startFuture) throws InterruptedException {
        WatcherHarness harness = new WatcherHarness();
        harness.registration = mock(JobInformerRegistration.class);
        when(harness.registration.started()).thenReturn(startFuture);
        CountDownLatch handlerReady = new CountDownLatch(1);
        AtomicReference<ResourceEventHandler<Job>> handlerRef = new AtomicReference<>();
        when(k8sUtils.registerBatchJobListener(eq(namespace), eq(job.getMetadata().getName()), any()))
                .thenAnswer(invocation -> {
                    handlerRef.set(invocation.getArgument(2));
                    handlerReady.countDown();
                    return harness.registration;
                });
        harness.thread = new Thread(() -> monitor.monitorUntilTerminal(job, taskResponse));
        harness.thread.start();
        assertTrue(handlerReady.await(AWAIT_SECONDS, TimeUnit.SECONDS));
        harness.handler = handlerRef.get();
        return harness;
    }

    private void finishWatcher(WatcherHarness harness) throws InterruptedException {
        harness.thread.join(AWAIT_SECONDS * 1000);
        assertFalse(harness.thread.isAlive(), "monitor did not reach a terminal state");
        verify(harness.registration).close();
    }

    private Job jobWithoutStatus() {
        Job watchedJob = new Job();
        watchedJob.setMetadata(job.getMetadata());
        return watchedJob;
    }

    private Job jobWithStatus(Integer succeeded, Integer failed) {
        JobStatus status = new JobStatus();
        status.setSucceeded(succeeded);
        status.setFailed(failed);
        Job watchedJob = new Job();
        watchedJob.setMetadata(job.getMetadata());
        watchedJob.setStatus(status);
        return watchedJob;
    }

    private static final class WatcherHarness {

        private JobInformerRegistration registration;
        private ResourceEventHandler<Job> handler;
        private Thread thread;
    }
}
