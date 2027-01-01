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

package org.apache.dolphinscheduler.task.executor.eventbus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.task.executor.ITaskExecutor;
import org.apache.dolphinscheduler.task.executor.ITaskExecutorRepository;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorDispatchedLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorFailedLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorFinalizeLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorKillLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorKilledLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorPauseLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorPausedLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorRuntimeContextChangedLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorStartedLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.events.TaskExecutorSuccessLifecycleEvent;
import org.apache.dolphinscheduler.task.executor.listener.ITaskExecutorLifecycleEventListener;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class TaskExecutorEventBusCoordinatorTest {

    @Test
    @SuppressWarnings("unchecked")
    void sameTaskExecutorIsNeverFiredConcurrentlyAndSubsequentEventIsConsumed() throws Exception {
        final int taskInstanceId = 20261220;
        final ITaskExecutor taskExecutor = mockTaskExecutor(taskInstanceId, 2);
        final ITaskExecutorRepository repository = mock(ITaskExecutorRepository.class);
        when(repository.getAll()).thenReturn(Collections.singletonList(taskExecutor));

        final TaskExecutorEventBusCoordinator coordinator =
                new TaskExecutorEventBusCoordinator("coordinator-test", repository);
        final CountDownLatch firstEventRelease = new CountDownLatch(1);
        final CountDownLatch firstEventEntered = new CountDownLatch(1);
        final CountDownLatch secondEventConsumed = new CountDownLatch(1);
        final AtomicInteger active = new AtomicInteger();
        final AtomicInteger maxActive = new AtomicInteger();
        final AtomicInteger invocations = new AtomicInteger();

        coordinator.registerTaskExecutorLifecycleEventListener(new BlockingLifecycleEventListener(() -> {
            final int concurrent = active.incrementAndGet();
            maxActive.accumulateAndGet(concurrent, Math::max);
            final int count = invocations.incrementAndGet();
            if (count == 1) {
                firstEventEntered.countDown();
                try {
                    firstEventRelease.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    active.decrementAndGet();
                }
            } else {
                active.decrementAndGet();
                secondEventConsumed.countDown();
            }
        }));

        final ThreadPoolExecutor controlledWorkerPool = newDaemonFixedPool("coordinator-test-worker-%d", 2);
        final CountDownLatch blockerRelease = new CountDownLatch(1);
        final CountDownLatch blockersStarted = new CountDownLatch(2);
        for (int i = 0; i < 2; i++) {
            controlledWorkerPool.submit(() -> {
                blockersStarted.countDown();
                try {
                    blockerRelease.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertTrue(blockersStarted.await(5, TimeUnit.SECONDS));

        setField(coordinator, "workerExecutorThreadPool", controlledWorkerPool);
        final Set<Integer> firingIds = (Set<Integer>) getField(coordinator, "firingTaskExecutorIds");

        try {
            // Saturated pool: explicitly trigger multiple ticks and assert only one firing task is queued.
            for (int i = 0; i < 5; i++) {
                fireTaskExecutorEventBus(coordinator);
            }
            assertEquals(1, controlledWorkerPool.getQueue().size(),
                    "only one firing task should be queued while the worker pool is saturated");
            assertTrue(firingIds.contains(taskInstanceId));

            blockerRelease.countDown();
            assertTrue(firstEventEntered.await(5, TimeUnit.SECONDS));
            // More ticks while the first event is still being processed must not add a second firing task.
            for (int i = 0; i < 5; i++) {
                fireTaskExecutorEventBus(coordinator);
            }
            assertEquals(0, controlledWorkerPool.getQueue().size());
            assertEquals(1, maxActive.get());
            assertEquals(1, invocations.get());

            // Release the first event and verify the claim is freed so the second event is consumed.
            firstEventRelease.countDown();
            awaitFiringIdsEmpty(firingIds);
            fireTaskExecutorEventBus(coordinator);
            assertTrue(secondEventConsumed.await(5, TimeUnit.SECONDS));
            assertEquals(2, invocations.get());
            assertEquals(1, maxActive.get());
            awaitFiringIdsEmpty(firingIds);
        } finally {
            blockerRelease.countDown();
            firstEventRelease.countDown();
            controlledWorkerPool.shutdownNow();
        }
    }

    private void awaitFiringIdsEmpty(final Set<Integer> firingIds) throws InterruptedException {
        final long deadline = System.currentTimeMillis() + 5000;
        while (!firingIds.isEmpty() && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertTrue(firingIds.isEmpty(), "firing claims should be released after event processing completes");
    }

    private ITaskExecutor mockTaskExecutor(final int taskInstanceId, final int eventCount) {
        final TaskExecutionContext taskExecutionContext = new TaskExecutionContext();
        taskExecutionContext.setTaskInstanceId(taskInstanceId);
        taskExecutionContext.setTaskName("coordinator-test-" + taskInstanceId);
        taskExecutionContext.setWorkflowInstanceId(100);
        taskExecutionContext.setHost("127.0.0.1");

        final ITaskExecutor taskExecutor = mock(ITaskExecutor.class);
        when(taskExecutor.getId()).thenReturn(taskInstanceId);
        when(taskExecutor.getTaskExecutionContext()).thenReturn(taskExecutionContext);

        final TaskExecutorEventBus eventBus = new TaskExecutorEventBus();
        for (int i = 0; i < eventCount; i++) {
            final TaskExecutorDispatchedLifecycleEvent event = TaskExecutorDispatchedLifecycleEvent.of(taskExecutor);
            event.setTaskInstanceId(taskInstanceId);
            eventBus.publish(event);
        }
        when(taskExecutor.getTaskExecutorEventBus()).thenReturn(eventBus);
        return taskExecutor;
    }

    private ThreadPoolExecutor newDaemonFixedPool(String name, int threads) {
        return new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS,
                new LinkedBlockingQueue<>(), runnable -> {
                    Thread thread = new Thread(runnable, name);
                    thread.setDaemon(true);
                    return thread;
                });
    }

    private void fireTaskExecutorEventBus(final TaskExecutorEventBusCoordinator coordinator) throws Exception {
        final Method fireMethod = TaskExecutorEventBusCoordinator.class.getDeclaredMethod("fireTaskExecutorEventBus");
        fireMethod.setAccessible(true);
        fireMethod.invoke(coordinator);
    }

    private void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private Object getField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static class BlockingLifecycleEventListener implements ITaskExecutorLifecycleEventListener {

        private final Runnable onEvent;

        private BlockingLifecycleEventListener(final Runnable onEvent) {
            this.onEvent = onEvent;
        }

        @Override
        public void onTaskExecutorDispatchedLifecycleEvent(final TaskExecutorDispatchedLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorStartedLifecycleEvent(final TaskExecutorStartedLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorRuntimeContextChangedEvent(final TaskExecutorRuntimeContextChangedLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorPauseLifecycleEvent(final TaskExecutorPauseLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorPausedLifecycleEvent(final TaskExecutorPausedLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorKillLifecycleEvent(final TaskExecutorKillLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorKilledLifecycleEvent(final TaskExecutorKilledLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorSuccessLifecycleEvent(final TaskExecutorSuccessLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorFailLifecycleEvent(final TaskExecutorFailedLifecycleEvent event) {
            onEvent.run();
        }

        @Override
        public void onTaskExecutorFinalizeLifecycleEvent(final TaskExecutorFinalizeLifecycleEvent event) {
            onEvent.run();
        }
    }
}
