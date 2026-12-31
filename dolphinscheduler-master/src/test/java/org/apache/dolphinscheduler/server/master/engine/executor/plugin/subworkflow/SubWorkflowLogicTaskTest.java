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

package org.apache.dolphinscheduler.server.master.engine.executor.plugin.subworkflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.enums.FailureStrategy;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.Priority;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceMapDao;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstancePauseResponse;
import org.apache.dolphinscheduler.extract.master.transportor.workflow.WorkflowInstanceStopResponse;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;
import org.apache.dolphinscheduler.server.master.engine.workflow.execution.IWorkflowExecution;
import org.apache.dolphinscheduler.task.executor.ITaskExecutor;
import org.apache.dolphinscheduler.task.executor.eventbus.TaskExecutorEventBus;

import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;

class SubWorkflowLogicTaskTest {

    @Test
    void killBeforeStartSkipsTriggeringSubWorkflowAndMarksKilled() throws Exception {
        final TestFixture fixture = createFixture(777);

        fixture.task.kill();
        fixture.task.start();

        assertEquals(0, fixture.triggerCalls.get());
        assertEquals(0, fixture.stopCalls.get());
        assertEquals(0, fixture.pauseCalls.get());
        assertNull(fixture.taskExecutionContext.getAppIds());
        assertEquals(TaskExecutionStatus.KILL, fixture.task.getTaskExecutionState());
    }

    @Test
    void pauseBeforeStartSkipsTriggeringSubWorkflowAndMarksPaused() throws Exception {
        final TestFixture fixture = createFixture(778);

        fixture.task.pause();
        fixture.task.start();

        assertEquals(0, fixture.triggerCalls.get());
        assertEquals(0, fixture.pauseCalls.get());
        assertEquals(0, fixture.stopCalls.get());
        assertNull(fixture.taskExecutionContext.getAppIds());
        assertEquals(TaskExecutionStatus.PAUSE, fixture.task.getTaskExecutionState());
    }

    @Test
    void killDuringStartRetriesWhileSubWorkflowIsSubmittedSuccessUntilRunning() throws Exception {
        final TestFixture fixture = createFixture(779);
        fixture.subWorkflowState.set(WorkflowExecutionStatus.SUBMITTED_SUCCESS);

        runBlockedStartAndInvokeControl(fixture, () -> {
            fixture.task.kill();
            assertEquals(0, fixture.stopCalls.get());
        });

        assertEquals(1, fixture.triggerCalls.get());
        assertEquals("{\"subWorkflowInstanceId\":779}", fixture.taskExecutionContext.getAppIds());
        // Initial stop attempt in start() failed because sub-workflow is still SUBMITTED_SUCCESS.
        assertEquals(1, fixture.stopCalls.get());
        verify(fixture.controlClient, never()).pauseWorkflowInstance(any());

        // Still SUBMITTED_SUCCESS on first state track -> retries stop and keeps pending.
        assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
        assertEquals(2, fixture.stopCalls.get());

        // Sub-workflow transitions to RUNNING_EXECUTION -> next track retries stop and succeeds.
        fixture.subWorkflowState.set(WorkflowExecutionStatus.RUNNING_EXECUTION);
        assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
        assertEquals(3, fixture.stopCalls.get());

        // Pending kill is now cleared; subsequent track before STOP does not resend stop RPC.
        assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
        assertEquals(3, fixture.stopCalls.get());

        // Sub-workflow finishes in STOP -> task state reports KILL.
        fixture.subWorkflowState.set(WorkflowExecutionStatus.STOP);
        assertEquals(TaskExecutionStatus.KILL, fixture.task.getTaskExecutionState());
        assertEquals(3, fixture.stopCalls.get());
    }

    @Test
    void pauseDuringStartRetriesWhileSubWorkflowIsSubmittedSuccessUntilRunning() throws Exception {
        final TestFixture fixture = createFixture(780);
        fixture.subWorkflowState.set(WorkflowExecutionStatus.SUBMITTED_SUCCESS);

        runBlockedStartAndInvokeControl(fixture, () -> {
            fixture.task.pause();
            assertEquals(0, fixture.pauseCalls.get());
        });

        assertEquals(1, fixture.triggerCalls.get());
        assertEquals("{\"subWorkflowInstanceId\":780}", fixture.taskExecutionContext.getAppIds());
        assertEquals(1, fixture.pauseCalls.get());
        verify(fixture.controlClient, never()).stopWorkflowInstance(any());

        // Sub-workflow enters RUNNING_EXECUTION -> next state track retries pause and succeeds.
        fixture.subWorkflowState.set(WorkflowExecutionStatus.RUNNING_EXECUTION);
        assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
        assertEquals(2, fixture.pauseCalls.get());

        // Pending pause is now cleared; further tracking does not resend pause RPC.
        fixture.subWorkflowState.set(WorkflowExecutionStatus.PAUSE);
        assertEquals(TaskExecutionStatus.PAUSE, fixture.task.getTaskExecutionState());
        assertEquals(2, fixture.pauseCalls.get());
    }

    @Test
    void killOverridesPendingPauseDuringStart() throws Exception {
        final TestFixture fixture = createFixture(781);
        fixture.subWorkflowState.set(WorkflowExecutionStatus.RUNNING_EXECUTION);

        runBlockedStartAndInvokeControl(fixture, () -> {
            fixture.task.pause();
            fixture.task.kill();
            fixture.task.pause();
            assertEquals(0, fixture.pauseCalls.get());
            assertEquals(0, fixture.stopCalls.get());
        });

        assertEquals(1, fixture.triggerCalls.get());
        assertEquals(1, fixture.stopCalls.get());
        verify(fixture.controlClient, never()).pauseWorkflowInstance(any());
    }

    @Test
    void pendingIntentIsClearedWhenSubWorkflowAlreadyFinished() throws Exception {
        final TestFixture fixture = createFixture(782);
        fixture.subWorkflowState.set(WorkflowExecutionStatus.SUCCESS);

        runBlockedStartAndInvokeControl(fixture, () -> fixture.task.kill());

        assertEquals(1, fixture.stopCalls.get());
        // Sub-workflow is already SUCCESS; tracking returns SUCCESS and clears pending kill without retrying.
        assertEquals(TaskExecutionStatus.SUCCESS, fixture.task.getTaskExecutionState());
        assertEquals(1, fixture.stopCalls.get());
    }

    @Test
    void pollingWhileStopRpcIsInFlightDoesNotIssueDuplicateStop() throws Exception {
        final TestFixture fixture = createStartedFixture(783);

        fixture.blockStop.set(true);
        runBlockedControlAndVerifyNoDuplicatePolling(fixture, true);
        assertEquals(1, fixture.stopCalls.get());

        fixture.subWorkflowState.set(WorkflowExecutionStatus.STOP);
        assertEquals(TaskExecutionStatus.KILL, fixture.task.getTaskExecutionState());
        assertEquals(1, fixture.stopCalls.get());
    }

    @Test
    void pollingWhilePauseRpcIsInFlightDoesNotIssueDuplicatePause() throws Exception {
        final TestFixture fixture = createStartedFixture(784);

        fixture.blockPause.set(true);
        runBlockedControlAndVerifyNoDuplicatePolling(fixture, false);
        assertEquals(1, fixture.pauseCalls.get());

        fixture.subWorkflowState.set(WorkflowExecutionStatus.PAUSE);
        assertEquals(TaskExecutionStatus.PAUSE, fixture.task.getTaskExecutionState());
        assertEquals(1, fixture.pauseCalls.get());
    }

    @Test
    void killArrivingDuringInFlightPauseIssuesStopAfterPauseReturns() throws Exception {
        final TestFixture fixture = createStartedFixture(785);
        fixture.blockPause.set(true);

        final AtomicReference<Throwable> pauseError = new AtomicReference<>();
        final Thread pauseThread = new Thread(() -> {
            try {
                fixture.task.pause();
            } catch (Throwable throwable) {
                pauseError.set(throwable);
            }
        }, "subworkflow-pause-test");
        pauseThread.start();
        try {
            assertTrue(fixture.pauseEntered.await(5, TimeUnit.SECONDS));
            assertEquals(1, fixture.pauseCalls.get());

            fixture.task.kill();
            assertEquals(0, fixture.stopCalls.get());
            assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
            // The pause has been accepted by the child, which enters READY_PAUSE before the RPC returns.
            fixture.subWorkflowState.set(WorkflowExecutionStatus.READY_PAUSE);
        } finally {
            fixture.allowPauseReturn.countDown();
            pauseThread.join(5000);
        }

        assertFalse(pauseThread.isAlive());
        assertNull(pauseError.get());
        assertEquals(1, fixture.pauseCalls.get());
        assertEquals(1, fixture.stopCalls.get());
        assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
        assertEquals(1, fixture.stopCalls.get());

        // Even if the child reaches PAUSE, the superseding kill request must be honored.
        fixture.subWorkflowState.set(WorkflowExecutionStatus.PAUSE);
        assertEquals(TaskExecutionStatus.KILL, fixture.task.getTaskExecutionState());
    }

    @Test
    void pendingKillIsHonoredWhenSubWorkflowReachesPauseBeforeStopApplies() throws Exception {
        final TestFixture fixture = createStartedFixture(786);
        fixture.blockPause.set(true);

        final AtomicReference<Throwable> pauseError = new AtomicReference<>();
        final Thread pauseThread = new Thread(() -> {
            try {
                fixture.task.pause();
            } catch (Throwable throwable) {
                pauseError.set(throwable);
            }
        }, "subworkflow-pause-test");
        pauseThread.start();
        try {
            assertTrue(fixture.pauseEntered.await(5, TimeUnit.SECONDS));
            assertEquals(1, fixture.pauseCalls.get());

            fixture.task.kill();
            // The child completes the pause before a stop request can be accepted.
            fixture.subWorkflowState.set(WorkflowExecutionStatus.PAUSE);
        } finally {
            fixture.allowPauseReturn.countDown();
            pauseThread.join(5000);
        }

        assertFalse(pauseThread.isAlive());
        assertNull(pauseError.get());
        assertEquals(1, fixture.stopCalls.get());
        assertEquals(TaskExecutionStatus.KILL, fixture.task.getTaskExecutionState());
        assertEquals(1, fixture.stopCalls.get());
    }

    private TestFixture createStartedFixture(final int subWorkflowInstanceId) throws Exception {
        final TestFixture fixture = createFixture(subWorkflowInstanceId);
        fixture.subWorkflowState.set(WorkflowExecutionStatus.RUNNING_EXECUTION);
        final AtomicReference<Throwable> startError = new AtomicReference<>();
        final Thread startThread = new Thread(() -> {
            try {
                fixture.task.start();
            } catch (Throwable throwable) {
                startError.set(throwable);
            }
        }, "subworkflow-start-test");
        startThread.start();
        try {
            assertTrue(fixture.triggerEntered.await(5, TimeUnit.SECONDS));
            fixture.allowTriggerReturn.countDown();
            startThread.join(5000);
        } finally {
            fixture.allowTriggerReturn.countDown();
            startThread.join(5000);
        }
        assertFalse(startThread.isAlive());
        assertNull(startError.get());
        return fixture;
    }

    private void runBlockedControlAndVerifyNoDuplicatePolling(final TestFixture fixture,
                                                              final boolean kill) throws Exception {
        final AtomicReference<Throwable> controlError = new AtomicReference<>();
        final Thread controlThread = new Thread(() -> {
            try {
                if (kill) {
                    fixture.task.kill();
                } else {
                    fixture.task.pause();
                }
            } catch (Throwable throwable) {
                controlError.set(throwable);
            }
        }, "subworkflow-control-test");
        controlThread.start();
        try {
            if (kill) {
                assertTrue(fixture.stopEntered.await(5, TimeUnit.SECONDS));
                assertEquals(1, fixture.stopCalls.get());
            } else {
                assertTrue(fixture.pauseEntered.await(5, TimeUnit.SECONDS));
                assertEquals(1, fixture.pauseCalls.get());
            }

            // Poll concurrently while the first RPC is still blocked; no second RPC should be issued.
            for (int i = 0; i < 3; i++) {
                assertEquals(TaskExecutionStatus.RUNNING_EXECUTION, fixture.task.getTaskExecutionState());
            }
            if (kill) {
                assertEquals(1, fixture.stopCalls.get());
            } else {
                assertEquals(1, fixture.pauseCalls.get());
            }
        } finally {
            fixture.allowStopReturn.countDown();
            fixture.allowPauseReturn.countDown();
            controlThread.join(5000);
        }
        assertFalse(controlThread.isAlive());
        assertNull(controlError.get());
    }

    private void runBlockedStartAndInvokeControl(final TestFixture fixture,
                                                 final ThrowingRunnable controlAction) throws Exception {
        final AtomicReference<Throwable> startError = new AtomicReference<>();
        final Thread startThread = new Thread(() -> {
            try {
                fixture.task.start();
            } catch (Throwable throwable) {
                startError.set(throwable);
            }
        }, "subworkflow-start-test");
        startThread.start();

        try {
            if (!fixture.triggerEntered.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("start did not reach triggerSubWorkflow", startError.get());
            }
            controlAction.run();
        } finally {
            fixture.allowTriggerReturn.countDown();
            startThread.join(5000);
        }

        assertFalse(startThread.isAlive(), "start thread should finish");
        if (startError.get() != null) {
            throw new AssertionError("start failed", startError.get());
        }
    }

    private TestFixture createFixture(final int subWorkflowInstanceId) throws Exception {
        final int taskInstanceId = 501;
        final long parentWorkflowInstanceId = 601L;

        final TaskExecutionContext taskExecutionContext = new TaskExecutionContext();
        taskExecutionContext.setTaskInstanceId(taskInstanceId);
        taskExecutionContext.setTaskName("subworkflow-init-window-test");
        taskExecutionContext.setWorkflowInstanceId((int) parentWorkflowInstanceId);
        taskExecutionContext.setExecutorId(1);
        taskExecutionContext.setTaskParams("{\"workflowDefinitionCode\":1002}");
        taskExecutionContext.setAppIds(null);

        final WorkflowInstance parentInstance = new WorkflowInstance();
        parentInstance.setId((int) parentWorkflowInstanceId);
        parentInstance.setProjectCode(100L);
        parentInstance.setFailureStrategy(FailureStrategy.CONTINUE);
        parentInstance.setWarningType(WarningType.NONE);
        parentInstance.setWarningGroupId(0);
        parentInstance.setWorkflowInstancePriority(Priority.MEDIUM);
        parentInstance.setWorkerGroup("default");
        parentInstance.setTenantCode("default");
        parentInstance.setEnvironmentCode(-1L);
        parentInstance.setDryRun(Flag.NO.getCode());
        parentInstance.setCommandParam(
                "{\"commandType\":\"START_PROCESS\",\"commandParams\":[],\"startNodes\":[],\"timeZone\":\"UTC\",\"subWorkflowInstance\":false}");
        parentInstance.setGlobalParams("[]");
        parentInstance.setVarPool("[]");
        parentInstance.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);

        final IWorkflowExecution workflowExecution = mock(IWorkflowExecution.class);
        when(workflowExecution.getWorkflowInstance()).thenReturn(parentInstance);

        final WorkflowDefinitionDao workflowDefinitionDao = mock(WorkflowDefinitionDao.class);
        final WorkflowDefinition subDefinition = new WorkflowDefinition();
        subDefinition.setCode(1002L);
        subDefinition.setVersion(1);
        subDefinition.setProjectCode(100L);
        when(workflowDefinitionDao.queryByCode(1002L)).thenReturn(Optional.of(subDefinition));

        final WorkflowInstanceMapDao workflowInstanceMapDao = mock(WorkflowInstanceMapDao.class);
        when(workflowInstanceMapDao.queryWorkflowMapByParent((int) parentWorkflowInstanceId, taskInstanceId))
                .thenReturn(null);

        final AtomicReference<WorkflowExecutionStatus> subWorkflowState =
                new AtomicReference<>(WorkflowExecutionStatus.SUBMITTED_SUCCESS);
        final WorkflowInstanceDao workflowInstanceDao = mock(WorkflowInstanceDao.class);
        when(workflowInstanceDao.queryById(subWorkflowInstanceId)).thenAnswer(invocation -> {
            final WorkflowInstance instance = new WorkflowInstance();
            instance.setId(subWorkflowInstanceId);
            instance.setState(subWorkflowState.get());
            return instance;
        });

        final CountDownLatch triggerEntered = new CountDownLatch(1);
        final CountDownLatch allowTriggerReturn = new CountDownLatch(1);
        final AtomicInteger stopCalls = new AtomicInteger();
        final AtomicInteger pauseCalls = new AtomicInteger();
        final AtomicInteger triggerCalls = new AtomicInteger();
        final CountDownLatch stopEntered = new CountDownLatch(1);
        final CountDownLatch allowStopReturn = new CountDownLatch(1);
        final AtomicBoolean blockStop = new AtomicBoolean(false);
        final CountDownLatch pauseEntered = new CountDownLatch(1);
        final CountDownLatch allowPauseReturn = new CountDownLatch(1);
        final AtomicBoolean blockPause = new AtomicBoolean(false);

        final SubWorkflowControlClient controlClient = mock(SubWorkflowControlClient.class);
        when(controlClient.triggerSubWorkflow(any())).thenAnswer(invocation -> {
            triggerCalls.incrementAndGet();
            triggerEntered.countDown();
            allowTriggerReturn.await(5, TimeUnit.SECONDS);
            return subWorkflowInstanceId;
        });
        when(controlClient.stopWorkflowInstance(any())).thenAnswer(invocation -> {
            stopCalls.incrementAndGet();
            final WorkflowExecutionStatus state = subWorkflowState.get();
            if (state != WorkflowExecutionStatus.RUNNING_EXECUTION
                    && state != WorkflowExecutionStatus.READY_PAUSE) {
                return WorkflowInstanceStopResponse
                        .fail("SubWorkflow instance is not running or ready to pause, cannot stop");
            }
            if (blockStop.getAndSet(false)) {
                stopEntered.countDown();
                allowStopReturn.await(5, TimeUnit.SECONDS);
            }
            return WorkflowInstanceStopResponse.success();
        });
        when(controlClient.pauseWorkflowInstance(any())).thenAnswer(invocation -> {
            pauseCalls.incrementAndGet();
            if (subWorkflowState.get() != WorkflowExecutionStatus.RUNNING_EXECUTION) {
                return WorkflowInstancePauseResponse.fail("SubWorkflow instance is not running, cannot pause");
            }
            if (blockPause.getAndSet(false)) {
                pauseEntered.countDown();
                allowPauseReturn.await(5, TimeUnit.SECONDS);
            }
            return WorkflowInstancePauseResponse.success();
        });

        final ApplicationContext applicationContext = mock(ApplicationContext.class);
        when(applicationContext.getBean(WorkflowDefinitionDao.class)).thenReturn(workflowDefinitionDao);
        when(applicationContext.getBean(WorkflowInstanceMapDao.class)).thenReturn(workflowInstanceMapDao);
        when(applicationContext.getBean(WorkflowInstanceDao.class)).thenReturn(workflowInstanceDao);
        when(applicationContext.getBean(SubWorkflowControlClient.class)).thenReturn(controlClient);

        final ITaskExecutor taskExecutor = mock(ITaskExecutor.class);
        when(taskExecutor.getId()).thenReturn(taskInstanceId);
        when(taskExecutor.getTaskExecutionContext()).thenReturn(taskExecutionContext);
        when(taskExecutor.getTaskExecutorEventBus()).thenReturn(new TaskExecutorEventBus());

        final SubWorkflowLogicTask task = new SubWorkflowLogicTask(taskExecutionContext, workflowExecution,
                taskExecutor, applicationContext);
        return new TestFixture(task, taskExecutionContext, controlClient, subWorkflowState,
                triggerEntered, allowTriggerReturn, triggerCalls, stopCalls, pauseCalls,
                stopEntered, allowStopReturn, blockStop, pauseEntered, allowPauseReturn, blockPause);
    }

    @FunctionalInterface
    private interface ThrowingRunnable {

        void run() throws Exception;
    }

    private static final class TestFixture {

        private final SubWorkflowLogicTask task;
        private final TaskExecutionContext taskExecutionContext;
        private final SubWorkflowControlClient controlClient;
        private final AtomicReference<WorkflowExecutionStatus> subWorkflowState;
        private final CountDownLatch triggerEntered;
        private final CountDownLatch allowTriggerReturn;
        private final AtomicInteger triggerCalls;
        private final AtomicInteger stopCalls;
        private final AtomicInteger pauseCalls;
        private final CountDownLatch stopEntered;
        private final CountDownLatch allowStopReturn;
        private final AtomicBoolean blockStop;
        private final CountDownLatch pauseEntered;
        private final CountDownLatch allowPauseReturn;
        private final AtomicBoolean blockPause;

        private TestFixture(final SubWorkflowLogicTask task,
                            final TaskExecutionContext taskExecutionContext,
                            final SubWorkflowControlClient controlClient,
                            final AtomicReference<WorkflowExecutionStatus> subWorkflowState,
                            final CountDownLatch triggerEntered,
                            final CountDownLatch allowTriggerReturn,
                            final AtomicInteger triggerCalls,
                            final AtomicInteger stopCalls,
                            final AtomicInteger pauseCalls,
                            final CountDownLatch stopEntered,
                            final CountDownLatch allowStopReturn,
                            final AtomicBoolean blockStop,
                            final CountDownLatch pauseEntered,
                            final CountDownLatch allowPauseReturn,
                            final AtomicBoolean blockPause) {
            this.task = task;
            this.taskExecutionContext = taskExecutionContext;
            this.controlClient = controlClient;
            this.subWorkflowState = subWorkflowState;
            this.triggerEntered = triggerEntered;
            this.allowTriggerReturn = allowTriggerReturn;
            this.triggerCalls = triggerCalls;
            this.stopCalls = stopCalls;
            this.pauseCalls = pauseCalls;
            this.stopEntered = stopEntered;
            this.allowStopReturn = allowStopReturn;
            this.blockStop = blockStop;
            this.pauseEntered = pauseEntered;
            this.allowPauseReturn = allowPauseReturn;
            this.blockPause = blockPause;
        }
    }
}
