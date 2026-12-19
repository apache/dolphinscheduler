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

import org.apache.dolphinscheduler.plugin.task.api.TaskException;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Consumer;

import lombok.extern.slf4j.Slf4j;
import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.informers.ResourceEventHandler;
import io.fabric8.kubernetes.client.informers.SharedIndexInformer;
import io.fabric8.kubernetes.client.informers.cache.Cache;
import io.fabric8.kubernetes.client.informers.cache.Store;

/**
 * Shares one namespace-scoped Job informer per client and namespace.
 * The watch lists every Job in the namespace. Listeners are bound and removed under one lock, and a new listener
 * receives the Job already in the store. Events are dispatched by job name.
 */
@Slf4j
public class K8sJobInformerRegistry {

    private static final K8sJobInformerRegistry INSTANCE = new K8sJobInformerRegistry();

    private final ConcurrentMap<InformerKey, SharedInformerEntry> entries = new ConcurrentHashMap<>();
    private final BiFunction<KubernetesClient, String, SharedIndexInformer<Job>> informerFactory;

    public static K8sJobInformerRegistry getInstance() {
        return INSTANCE;
    }

    private K8sJobInformerRegistry() {
        this(K8sJobInformerRegistry::newNamespaceInformer);
    }

    K8sJobInformerRegistry(BiFunction<KubernetesClient, String, SharedIndexInformer<Job>> informerFactory) {
        this.informerFactory = Objects.requireNonNull(informerFactory, "informerFactory");
    }

    static SharedIndexInformer<Job> newNamespaceInformer(KubernetesClient client, String namespace) {
        return client.batch()
                .v1()
                .jobs()
                .inNamespace(namespace)
                .runnableInformer(0L);
    }

    public JobInformerRegistration register(KubernetesClient client,
                                            String namespace,
                                            String jobName,
                                            ResourceEventHandler<Job> handler) {
        Objects.requireNonNull(client, "client");
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(jobName, "jobName");
        Objects.requireNonNull(handler, "handler");

        InformerKey key = new InformerKey(client, namespace);
        while (true) {
            SharedInformerEntry entry = getOrCreate(key, client, namespace);
            Job snapshot;
            CompletableFuture<Void> stopped;
            synchronized (entry) {
                if (entry.closed) {
                    continue;
                }
                ResourceEventHandler<Job> previous = entry.handlers.putIfAbsent(jobName, handler);
                if (previous != null) {
                    throw new TaskException("job listener already registered: " + namespace + "/" + jobName);
                }
                stopped = new CompletableFuture<>();
                entry.stoppedFutures.put(jobName, stopped);
                snapshot = entry.find(namespace, jobName);
            }
            replay(handler, snapshot);
            return registration(key, entry, jobName, handler, stopped);
        }
    }

    void closeClient(KubernetesClient client) {
        if (client == null) {
            return;
        }
        for (InformerKey key : new ArrayList<>(entries.keySet())) {
            if (key.client != client) {
                continue;
            }
            SharedInformerEntry entry = entries.remove(key);
            if (entry != null) {
                synchronized (entry) {
                    entry.closeInformer();
                }
            }
        }
    }

    void clear() {
        for (SharedInformerEntry entry : entries.values()) {
            synchronized (entry) {
                entry.closeInformer();
            }
        }
        entries.clear();
    }

    int size() {
        return entries.size();
    }

    private SharedInformerEntry getOrCreate(InformerKey key, KubernetesClient client, String namespace) {
        while (true) {
            SharedInformerEntry current = entries.get(key);
            if (current != null && !current.closed) {
                return current;
            }
            SharedInformerEntry created = createEntry(key, client, namespace);
            if (created.closed) {
                throw startFailure(created);
            }
            if (current == null) {
                SharedInformerEntry existing = entries.putIfAbsent(key, created);
                if (existing == null) {
                    return created;
                }
                created.closeInformer();
                continue;
            }
            if (entries.replace(key, current, created)) {
                return created;
            }
            created.closeInformer();
        }
    }

    private SharedInformerEntry createEntry(InformerKey key, KubernetesClient client, String namespace) {
        try {
            SharedIndexInformer<Job> informer = informerFactory.apply(client, namespace);
            SharedInformerEntry entry = new SharedInformerEntry(informer);
            informer.addEventHandler(entry.dispatcher);
            CompletableFuture<Void> started = informer.start();
            entry.startFuture = started;
            started.whenComplete((ignored, error) -> {
                if (error != null) {
                    entry.fail(key, entries);
                }
            });
            return entry;
        } catch (Exception e) {
            throw new TaskException("fail to register batch job informer", e);
        }
    }

    private JobInformerRegistration registration(InformerKey key,
                                                 SharedInformerEntry entry,
                                                 String jobName,
                                                 ResourceEventHandler<Job> handler,
                                                 CompletableFuture<Void> stopped) {
        return new JobInformerRegistration() {

            private final AtomicBoolean closed = new AtomicBoolean();

            @Override
            public CompletableFuture<Void> started() {
                return entry.startFuture;
            }

            @Override
            public CompletableFuture<Void> stopped() {
                return stopped;
            }

            @Override
            public void close() {
                if (closed.compareAndSet(false, true)) {
                    unregister(key, entry, jobName, handler);
                }
            }
        };
    }

    private void unregister(InformerKey key,
                            SharedInformerEntry entry,
                            String jobName,
                            ResourceEventHandler<Job> handler) {
        synchronized (entry) {
            entry.handlers.remove(jobName, handler);
            entry.stoppedFutures.remove(jobName);
            if (entry.handlers.isEmpty() && !entry.closed) {
                entry.closeInformer();
                entries.remove(key, entry);
            }
        }
    }

    private static void replay(ResourceEventHandler<Job> handler, Job job) {
        if (job == null) {
            return;
        }
        String jobName = job.getMetadata() == null ? null : job.getMetadata().getName();
        try {
            handler.onAdd(job);
        } catch (Exception e) {
            log.warn("job informer listener failed on replay for {}: {}", jobName, e.getMessage());
        }
    }

    private static TaskException startFailure(SharedInformerEntry entry) {
        Throwable cause = null;
        try {
            entry.startFuture.getNow(null);
        } catch (CompletionException e) {
            cause = e.getCause() == null ? e : e.getCause();
        } catch (RuntimeException e) {
            cause = e;
        }
        return new TaskException("fail to register batch job informer", cause);
    }

    public interface JobInformerRegistration extends AutoCloseable {

        CompletableFuture<Void> started();

        /**
         * Completes exceptionally when the shared informer stops while this listener is still registered.
         */
        CompletableFuture<Void> stopped();

        @Override
        void close();
    }

    private static final class InformerKey {

        private final KubernetesClient client;
        private final String namespace;

        private InformerKey(KubernetesClient client, String namespace) {
            this.client = client;
            this.namespace = namespace;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof InformerKey)) {
                return false;
            }
            InformerKey that = (InformerKey) other;
            return this.client == that.client && this.namespace.equals(that.namespace);
        }

        @Override
        public int hashCode() {
            return 31 * System.identityHashCode(client) + namespace.hashCode();
        }
    }

    private static final class SharedInformerEntry {

        private final SharedIndexInformer<Job> informer;
        private final ConcurrentMap<String, ResourceEventHandler<Job>> handlers = new ConcurrentHashMap<>();
        private final ConcurrentMap<String, CompletableFuture<Void>> stoppedFutures = new ConcurrentHashMap<>();
        private final ResourceEventHandler<Job> dispatcher = new ResourceEventHandler<Job>() {

            @Override
            public void onAdd(Job job) {
                dispatch(job, handler -> handler.onAdd(job));
            }

            @Override
            public void onUpdate(Job oldJob, Job newJob) {
                dispatch(newJob, handler -> handler.onUpdate(oldJob, newJob));
            }

            @Override
            public void onDelete(Job job, boolean deletedFinalStateUnknown) {
                dispatch(job, handler -> handler.onDelete(job, deletedFinalStateUnknown));
            }

            private void dispatch(Job job, Consumer<ResourceEventHandler<Job>> call) {
                ResourceEventHandler<Job> handler = handlerFor(job);
                if (handler == null) {
                    return;
                }
                try {
                    call.accept(handler);
                } catch (Exception e) {
                    String jobName = job.getMetadata() == null ? null : job.getMetadata().getName();
                    log.warn("job informer listener failed for {}: {}", jobName, e.getMessage());
                }
            }

            private ResourceEventHandler<Job> handlerFor(Job job) {
                if (job == null || job.getMetadata() == null || job.getMetadata().getName() == null) {
                    return null;
                }
                return handlers.get(job.getMetadata().getName());
            }
        };

        private volatile CompletableFuture<Void> startFuture = CompletableFuture.completedFuture(null);
        private volatile boolean closed;

        private SharedInformerEntry(SharedIndexInformer<Job> informer) {
            this.informer = informer;
        }

        private Job find(String namespace, String jobName) {
            try {
                Store<Job> store = informer.getStore();
                if (store == null) {
                    return null;
                }
                return store.getByKey(Cache.namespaceKeyFunc(namespace, jobName));
            } catch (Exception e) {
                log.warn("failed to read job {} from informer store: {}", jobName, e.getMessage());
                return null;
            }
        }

        private void fail(InformerKey key, ConcurrentMap<InformerKey, SharedInformerEntry> entries) {
            synchronized (this) {
                if (closed) {
                    return;
                }
                log.warn("shared job informer failed to start in namespace {}: {}",
                        key.namespace, startError());
                closeInformer();
            }
            entries.remove(key, this);
        }

        private String startError() {
            try {
                startFuture.getNow(null);
                return "unknown";
            } catch (CompletionException e) {
                return e.getCause() == null ? e.getMessage() : e.getCause().getMessage();
            } catch (RuntimeException e) {
                return e.getMessage();
            }
        }

        private void closeInformer() {
            if (closed) {
                return;
            }
            closed = true;
            List<CompletableFuture<Void>> pending = new ArrayList<>(stoppedFutures.values());
            stoppedFutures.clear();
            try {
                informer.stop();
            } catch (Exception e) {
                log.warn("failed to stop shared job informer: {}", e.getMessage());
            }
            TaskException stopped = new TaskException("shared job informer stopped");
            for (CompletableFuture<Void> future : pending) {
                future.completeExceptionally(stopped);
            }
        }
    }
}
