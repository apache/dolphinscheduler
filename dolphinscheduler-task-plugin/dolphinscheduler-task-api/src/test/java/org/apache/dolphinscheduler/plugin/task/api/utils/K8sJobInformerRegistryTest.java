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

package org.apache.dolphinscheduler.plugin.task.api.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.utils.K8sJobInformerRegistry.JobInformerRegistration;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.api.model.batch.v1.JobBuilder;
import io.fabric8.kubernetes.api.model.batch.v1.JobStatus;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.informers.ResourceEventHandler;
import io.fabric8.kubernetes.client.informers.SharedIndexInformer;
import io.fabric8.kubernetes.client.informers.cache.Store;

public class K8sJobInformerRegistryTest {

    private final List<Probe> probes = new ArrayList<>();
    private K8sJobInformerRegistry registry;

    @AfterEach
    public void tearDown() {
        if (registry != null) {
            registry.clear();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testShareOneInformerAndDispatchByJobName() {
        SharedIndexInformer<Job> sharedInformer = mock(SharedIndexInformer.class);
        when(sharedInformer.start()).thenReturn(CompletableFuture.completedFuture(null));
        AtomicReference<ResourceEventHandler<Job>> dispatcherRef = new AtomicReference<>();
        doAnswer(invocation -> {
            dispatcherRef.set(invocation.getArgument(0));
            return null;
        }).when(sharedInformer).addEventHandler(any());
        AtomicInteger informerCreated = new AtomicInteger();
        registry = new K8sJobInformerRegistry((client, namespace) -> {
            informerCreated.incrementAndGet();
            return sharedInformer;
        });

        KubernetesClient client = mock(KubernetesClient.class);
        AtomicInteger jobAEvents = new AtomicInteger();
        AtomicInteger jobBEvents = new AtomicInteger();

        JobInformerRegistration registrationA = registry.register(client, "ns", "job-a", countingHandler(jobAEvents));
        JobInformerRegistration registrationB = registry.register(client, "ns", "job-b", countingHandler(jobBEvents));

        assertEquals(1, informerCreated.get());
        assertEquals(1, registry.size());
        assertSame(registrationA.started(), registrationB.started());

        ResourceEventHandler<Job> dispatcher = dispatcherRef.get();
        dispatcher.onUpdate(job("job-a"), job("job-a"));
        dispatcher.onUpdate(job("job-b"), job("job-b"));
        dispatcher.onUpdate(job("job-other"), job("job-other"));

        assertEquals(1, jobAEvents.get());
        assertEquals(1, jobBEvents.get());

        registrationA.close();
        assertEquals(1, registry.size());
        verify(sharedInformer, times(0)).stop();

        registrationB.close();
        assertEquals(0, registry.size());
        verify(sharedInformer, times(1)).stop();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testReplaysTerminalJobAlreadyInStore() {
        SharedIndexInformer<Job> informer = mock(SharedIndexInformer.class);
        when(informer.start()).thenReturn(CompletableFuture.completedFuture(null));
        Store<Job> store = mock(Store.class);
        Job succeeded = succeededJob("job-a");
        when(informer.getStore()).thenReturn(store);
        when(store.getByKey("ns/job-a")).thenReturn(succeeded);
        when(store.getByKey("ns/job-b")).thenReturn(null);
        registry = new K8sJobInformerRegistry((client, namespace) -> informer);
        KubernetesClient client = mock(KubernetesClient.class);

        AtomicReference<Job> replayed = new AtomicReference<>();
        registry.register(client, "ns", "job-a", new ResourceEventHandler<Job>() {

            @Override
            public void onAdd(Job obj) {
                replayed.set(obj);
            }

            @Override
            public void onUpdate(Job oldObj, Job newObj) {
                replayed.set(newObj);
            }

            @Override
            public void onDelete(Job obj, boolean deletedFinalStateUnknown) {
                replayed.set(obj);
            }
        });
        assertSame(succeeded, replayed.get());

        AtomicInteger jobBEvents = new AtomicInteger();
        registry.register(client, "ns", "job-b", countingHandler(jobBEvents));
        assertEquals(0, jobBEvents.get());
        assertEquals(1, registry.size());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testRegisterAfterCloseUsesNewInformer() {
        SharedIndexInformer<Job> first = informer();
        SharedIndexInformer<Job> second = informer();
        AtomicReference<ResourceEventHandler<Job>> secondDispatcher = new AtomicReference<>();
        doAnswer(invocation -> {
            secondDispatcher.set(invocation.getArgument(0));
            return null;
        }).when(second).addEventHandler(any());
        AtomicInteger created = new AtomicInteger();
        registry = new K8sJobInformerRegistry((client, namespace) -> created.getAndIncrement() == 0 ? first : second);

        KubernetesClient client = mock(KubernetesClient.class);
        registry.register(client, "ns", "job-a", countingHandler(new AtomicInteger())).close();
        assertEquals(0, registry.size());
        verify(first).stop();

        AtomicInteger events = new AtomicInteger();
        JobInformerRegistration registration = registry.register(client, "ns", "job-a", countingHandler(events));
        secondDispatcher.get().onUpdate(job("job-a"), succeededJob("job-a"));
        assertEquals(1, events.get());
        registration.close();
        verify(second).stop();
    }

    @Test
    public void testSeparateInformerPerClientAndNamespace() {
        AtomicInteger created = new AtomicInteger();
        registry = new K8sJobInformerRegistry((client, namespace) -> {
            created.incrementAndGet();
            return informer();
        });
        KubernetesClient first = mock(KubernetesClient.class);
        KubernetesClient second = mock(KubernetesClient.class);
        registry.register(first, "ns-a", "job-a", countingHandler(new AtomicInteger()));
        registry.register(first, "ns-b", "job-a", countingHandler(new AtomicInteger()));
        registry.register(second, "ns-a", "job-a", countingHandler(new AtomicInteger()));
        registry.register(first, "ns-a", "job-b", countingHandler(new AtomicInteger()));
        assertEquals(3, created.get());
        assertEquals(3, registry.size());
    }

    @Test
    public void testDuplicateRegistrationKeepsTheFirstListener() {
        AtomicReference<ResourceEventHandler<Job>> dispatcherRef = new AtomicReference<>();
        registry = new K8sJobInformerRegistry((client, namespace) -> {
            SharedIndexInformer<Job> informer = informer();
            doAnswer(invocation -> {
                dispatcherRef.set(invocation.getArgument(0));
                return null;
            }).when(informer).addEventHandler(any());
            return informer;
        });
        KubernetesClient client = mock(KubernetesClient.class);
        AtomicInteger events = new AtomicInteger();
        registry.register(client, "ns", "job-a", countingHandler(events));
        assertThrows(TaskException.class,
                () -> registry.register(client, "ns", "job-a", countingHandler(new AtomicInteger())));
        assertEquals(1, registry.size());
        dispatcherRef.get().onUpdate(job("job-a"), job("job-a"));
        assertEquals(1, events.get());
    }

    @Test
    public void testListenerExceptionDoesNotBlockOtherJobs() {
        AtomicReference<ResourceEventHandler<Job>> dispatcherRef = new AtomicReference<>();
        registry = new K8sJobInformerRegistry((client, namespace) -> {
            SharedIndexInformer<Job> informer = informer();
            doAnswer(invocation -> {
                dispatcherRef.set(invocation.getArgument(0));
                return null;
            }).when(informer).addEventHandler(any());
            return informer;
        });
        KubernetesClient client = mock(KubernetesClient.class);
        registry.register(client, "ns", "job-a", new ResourceEventHandler<Job>() {

            @Override
            public void onAdd(Job obj) {
                throw new IllegalStateException("listener failed");
            }

            @Override
            public void onUpdate(Job oldObj, Job newObj) {
                throw new IllegalStateException("listener failed");
            }

            @Override
            public void onDelete(Job obj, boolean deletedFinalStateUnknown) {
                throw new IllegalStateException("listener failed");
            }
        });
        AtomicInteger jobBEvents = new AtomicInteger();
        registry.register(client, "ns", "job-b", countingHandler(jobBEvents));
        ResourceEventHandler<Job> dispatcher = dispatcherRef.get();
        dispatcher.onUpdate(job("job-a"), job("job-a"));
        dispatcher.onUpdate(job("job-b"), job("job-b"));
        assertEquals(1, jobBEvents.get());
    }

    @Test
    public void testFailedStartIsNotReused() {
        CompletableFuture<Void> failed = new CompletableFuture<>();
        failed.completeExceptionally(new RuntimeException("watch failed"));
        AtomicInteger created = new AtomicInteger();
        registry = new K8sJobInformerRegistry((client, namespace) -> {
            SharedIndexInformer<Job> informer = informer();
            if (created.getAndIncrement() == 0) {
                when(informer.start()).thenReturn(failed);
            }
            return informer;
        });
        KubernetesClient client = mock(KubernetesClient.class);
        TaskException error = assertThrows(TaskException.class,
                () -> registry.register(client, "ns", "job-a", countingHandler(new AtomicInteger())));
        assertTrue(error.getCause() instanceof RuntimeException);
        assertEquals(0, registry.size());

        JobInformerRegistration registration =
                registry.register(client, "ns", "job-b", countingHandler(new AtomicInteger()));
        assertEquals(2, created.get());
        assertFalse(registration.started().isCompletedExceptionally());
        registration.close();
    }

    @Test
    public void testAsyncStartFailureDropsTheEntry() {
        CompletableFuture<Void> startFuture = new CompletableFuture<>();
        AtomicInteger created = new AtomicInteger();
        registry = new K8sJobInformerRegistry((client, namespace) -> {
            SharedIndexInformer<Job> createdInformer = informer();
            if (created.getAndIncrement() == 0) {
                when(createdInformer.start()).thenReturn(startFuture);
            }
            return createdInformer;
        });
        KubernetesClient client = mock(KubernetesClient.class);
        JobInformerRegistration registration =
                registry.register(client, "ns", "job-a", countingHandler(new AtomicInteger()));
        assertEquals(1, registry.size());
        startFuture.completeExceptionally(new RuntimeException("watch dropped"));
        assertEquals(0, registry.size());
        assertTrue(registration.started().isCompletedExceptionally());
        assertTrue(registration.stopped().isCompletedExceptionally());

        JobInformerRegistration replacement =
                registry.register(client, "ns", "job-b", countingHandler(new AtomicInteger()));
        assertEquals(2, created.get());
        assertFalse(replacement.started().isCompletedExceptionally());
        replacement.close();
    }

    @Test
    public void testRegisterDuringCloseStillReceivesEvents() throws Exception {
        registry = new K8sJobInformerRegistry((client, namespace) -> trackedInformer());
        KubernetesClient client = mock(KubernetesClient.class);
        for (int i = 0; i < 30; i++) {
            probes.clear();
            JobInformerRegistration registrationA =
                    registry.register(client, "ns", "job-a", countingHandler(new AtomicInteger()));
            JobInformerRegistration registrationB =
                    registry.register(client, "ns", "job-b", countingHandler(new AtomicInteger()));
            AtomicInteger hits = new AtomicInteger();
            AtomicReference<JobInformerRegistration> registrationC = new AtomicReference<>();
            AtomicReference<Throwable> failure = new AtomicReference<>();
            CountDownLatch start = new CountDownLatch(1);
            Thread closeA = worker(start, failure, registrationA::close);
            Thread closeB = worker(start, failure, registrationB::close);
            Thread registerC = worker(start, failure,
                    () -> registrationC.set(
                            registry.register(client, "ns", "job-c", countingHandler(hits))));
            closeA.start();
            closeB.start();
            registerC.start();
            start.countDown();
            closeA.join(5000);
            closeB.join(5000);
            registerC.join(5000);
            assertFalse(closeA.isAlive());
            assertFalse(closeB.isAlive());
            assertFalse(registerC.isAlive());
            if (failure.get() != null) {
                throw new AssertionError(failure.get());
            }
            JobInformerRegistration registered = registrationC.get();
            assertNotNull(registered);
            int running = 0;
            for (Probe probe : probes) {
                if (!probe.stopped.get()) {
                    running++;
                    probe.dispatcher.get().onUpdate(job("job-c"), succeededJob("job-c"));
                }
            }
            assertEquals(1, running);
            assertEquals(1, hits.get());
            registered.close();
            assertEquals(0, registry.size());
        }
    }

    private SharedIndexInformer<Job> trackedInformer() {
        Probe probe = new Probe();
        probes.add(probe);
        SharedIndexInformer<Job> informer = informer();
        doAnswer(invocation -> {
            probe.dispatcher.set(invocation.getArgument(0));
            return null;
        }).when(informer).addEventHandler(any());
        doAnswer(invocation -> {
            probe.stopped.set(true);
            return null;
        }).when(informer).stop();
        return informer;
    }

    private static Thread worker(CountDownLatch start, AtomicReference<Throwable> failure, Runnable action) {
        return new Thread(() -> {
            try {
                start.await();
                action.run();
            } catch (Throwable error) {
                failure.compareAndSet(null, error);
            }
        });
    }

    @SuppressWarnings("unchecked")
    private static SharedIndexInformer<Job> informer() {
        SharedIndexInformer<Job> informer = mock(SharedIndexInformer.class);
        when(informer.start()).thenReturn(CompletableFuture.completedFuture(null));
        return informer;
    }

    private static ResourceEventHandler<Job> countingHandler(AtomicInteger counter) {
        return new ResourceEventHandler<Job>() {

            @Override
            public void onAdd(Job obj) {
                counter.incrementAndGet();
            }

            @Override
            public void onUpdate(Job oldObj, Job newObj) {
                counter.incrementAndGet();
            }

            @Override
            public void onDelete(Job obj, boolean deletedFinalStateUnknown) {
                counter.incrementAndGet();
            }
        };
    }

    private static Job job(String name) {
        return new JobBuilder()
                .withNewMetadata()
                .withName(name)
                .withNamespace("ns")
                .endMetadata()
                .build();
    }

    private static Job succeededJob(String name) {
        JobStatus status = new JobStatus();
        status.setSucceeded(1);
        return new JobBuilder()
                .withNewMetadata()
                .withName(name)
                .withNamespace("ns")
                .endMetadata()
                .withStatus(status)
                .build();
    }

    private static final class Probe {

        private final AtomicReference<ResourceEventHandler<Job>> dispatcher = new AtomicReference<>();
        private final AtomicBoolean stopped = new AtomicBoolean();
    }
}
