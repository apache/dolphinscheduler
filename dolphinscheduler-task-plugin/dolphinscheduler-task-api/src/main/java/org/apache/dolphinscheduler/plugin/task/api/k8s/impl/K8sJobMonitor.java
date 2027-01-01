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

import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskTimeoutStrategy;
import org.apache.dolphinscheduler.plugin.task.api.model.TaskResponse;
import org.apache.dolphinscheduler.plugin.task.api.utils.K8sJobInformerRegistry;
import org.apache.dolphinscheduler.plugin.task.api.utils.K8sUtils;
import org.apache.dolphinscheduler.plugin.task.api.utils.LogUtils;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import lombok.extern.slf4j.Slf4j;
import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobStatus;
import io.fabric8.kubernetes.client.informers.ResourceEventHandler;

/**
 * Monitors a submitted Kubernetes Batch Job until it reaches a terminal state.
 * Each task registers a per-job listener on a shared namespace Job informer. Registration replays the Job currently
 * in the informer store. If that informer stops, the task fails instead of waiting for a later delete event.
 * Every success or failure is published once, so a later callback cannot overwrite it.
 */
@Slf4j
public class K8sJobMonitor {

    private final K8sUtils k8sUtils;
    private final TaskExecutionContext taskRequest;

    public K8sJobMonitor(K8sUtils k8sUtils, TaskExecutionContext taskRequest) {
        this.k8sUtils = k8sUtils;
        this.taskRequest = taskRequest;
    }

    public void monitorUntilTerminal(Job job, TaskResponse taskResponse) {
        final String jobName = job.getMetadata().getName();
        final String namespace = job.getMetadata().getNamespace();
        final CountDownLatch countDownLatch = new CountDownLatch(1);
        final AtomicBoolean completed = new AtomicBoolean(false);
        K8sJobInformerRegistry.JobInformerRegistration registration = null;
        try {
            registration = k8sUtils.registerBatchJobListener(namespace, jobName,
                    createBatchJobEventHandler(taskResponse, countDownLatch, completed));
            final K8sJobInformerRegistry.JobInformerRegistration registered = registration;
            registered.started().whenComplete((ignored, error) -> failOnInformerLoss(error, jobName, taskResponse,
                    countDownLatch, completed));
            registered.stopped().whenComplete((ignored, error) -> failOnInformerLoss(error, jobName, taskResponse,
                    countDownLatch, completed));
            awaitJobCompletion(countDownLatch);
        } catch (InterruptedException e) {
            log.error("job failed in k8s: {}", e.getMessage(), e);
            completeOnce(completed, countDownLatch, taskResponse, EXIT_CODE_FAILURE, jobName);
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.error("job failed in k8s: {}", e.getMessage(), e);
            completeOnce(completed, countDownLatch, taskResponse, EXIT_CODE_FAILURE, jobName);
        } finally {
            if (registration != null) {
                registration.close();
            }
        }
    }

    private void failOnInformerLoss(Throwable error,
                                    String jobName,
                                    TaskResponse taskResponse,
                                    CountDownLatch countDownLatch,
                                    AtomicBoolean completed) {
        if (error == null) {
            return;
        }
        withTaskLogContext(() -> {
            log.error("[K8sJobMonitor-{}] fail in k8s: {}", jobName, error.getMessage(), error);
            completeOnce(completed, countDownLatch, taskResponse, EXIT_CODE_FAILURE, jobName);
        });
    }

    private ResourceEventHandler<Job> createBatchJobEventHandler(TaskResponse taskResponse,
                                                                 CountDownLatch countDownLatch,
                                                                 AtomicBoolean completed) {
        return new ResourceEventHandler<Job>() {

            @Override
            public void onAdd(Job watchedJob) {
                withTaskLogContext(() -> {
                    log.info("event received, job: {}, action: ADD", watchedJob.getMetadata().getName());
                    handleBatchJobTerminalStatus(watchedJob, taskResponse, countDownLatch, completed);
                });
            }

            @Override
            public void onUpdate(Job oldJob, Job watchedJob) {
                withTaskLogContext(() -> {
                    log.info("event received, job: {}, action: UPDATE", watchedJob.getMetadata().getName());
                    handleBatchJobTerminalStatus(watchedJob, taskResponse, countDownLatch, completed);
                });
            }

            @Override
            public void onDelete(Job watchedJob, boolean deletedFinalStateUnknown) {
                withTaskLogContext(() -> {
                    if (completed.get()) {
                        return;
                    }
                    log.info("event received, job: {}, action: DELETE", watchedJob.getMetadata().getName());
                    log.error("[K8sJobMonitor-{}] fail in k8s", watchedJob.getMetadata().getName());
                    completeOnce(completed, countDownLatch, taskResponse, EXIT_CODE_FAILURE,
                            watchedJob.getMetadata().getName());
                });
            }
        };
    }

    private void awaitJobCompletion(CountDownLatch countDownLatch) throws InterruptedException, TaskException {
        boolean timeoutFlag = taskRequest.getTaskTimeoutStrategy() == TaskTimeoutStrategy.FAILED
                || taskRequest.getTaskTimeoutStrategy() == TaskTimeoutStrategy.WARNFAILED;
        if (timeoutFlag) {
            if (!countDownLatch.await(taskRequest.getTaskTimeout(), TimeUnit.SECONDS)) {
                throw new TaskException("K8sTask is timeout");
            }
        } else {
            countDownLatch.await();
        }
    }

    private void withTaskLogContext(Runnable action) {
        try {
            LogUtils.setWorkflowAndTaskInstanceIDMDC(taskRequest.getWorkflowInstanceId(),
                    taskRequest.getTaskInstanceId());
            LogUtils.setTaskInstanceLogFullPathMDC(taskRequest.getLogPath());
            action.run();
        } finally {
            LogUtils.removeTaskInstanceLogFullPathMDC();
            LogUtils.removeWorkflowAndTaskInstanceIdMDC();
        }
    }

    private void handleBatchJobTerminalStatus(Job watchedJob, TaskResponse taskResponse,
                                              CountDownLatch countDownLatch,
                                              AtomicBoolean completed) {
        if (completed.get()) {
            return;
        }
        int jobStatus = getK8sJobStatus(watchedJob);
        String jobName = watchedJob.getMetadata().getName();
        log.info("job {} status {}", jobName, jobStatus);
        if (jobStatus == TaskConstants.RUNNING_CODE) {
            return;
        }
        completeOnce(completed, countDownLatch, taskResponse, jobStatus, jobName);
    }

    /**
     * A newly created Job may have no status object yet. That is still running, not a request failure.
     */
    static int getK8sJobStatus(Job job) {
        if (job == null || job.getStatus() == null) {
            return TaskConstants.RUNNING_CODE;
        }
        JobStatus jobStatus = job.getStatus();
        if (jobStatus.getSucceeded() != null && jobStatus.getSucceeded() == 1) {
            return EXIT_CODE_SUCCESS;
        } else if (jobStatus.getFailed() != null && jobStatus.getFailed() == 1) {
            return EXIT_CODE_FAILURE;
        } else {
            return TaskConstants.RUNNING_CODE;
        }
    }

    private static void completeOnce(AtomicBoolean completed,
                                     CountDownLatch countDownLatch,
                                     TaskResponse taskResponse,
                                     int jobStatus,
                                     String jobName) {
        if (completed.compareAndSet(false, true)) {
            setTaskStatus(jobStatus, jobName, taskResponse);
            countDownLatch.countDown();
        }
    }

    private static void setTaskStatus(int jobStatus, String jobName, TaskResponse taskResponse) {
        if (jobStatus == EXIT_CODE_SUCCESS || jobStatus == EXIT_CODE_FAILURE) {
            if (jobStatus == EXIT_CODE_SUCCESS) {
                log.info("[K8sJobMonitor-{}] succeed in k8s", jobName);
                taskResponse.setExitStatusCode(EXIT_CODE_SUCCESS);
            } else {
                log.error("[K8sJobMonitor-{}] fail in k8s", jobName);
                taskResponse.setExitStatusCode(EXIT_CODE_FAILURE);
            }
        }
    }
}
