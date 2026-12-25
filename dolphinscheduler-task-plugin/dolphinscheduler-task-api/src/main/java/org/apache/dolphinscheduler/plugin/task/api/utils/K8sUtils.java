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

import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.LOG_LINES;

import org.apache.dolphinscheduler.plugin.task.api.TaskException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Function;

import lombok.extern.slf4j.Slf4j;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.batch.v1.Job;
import io.fabric8.kubernetes.client.Config;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import io.fabric8.kubernetes.client.informers.ResourceEventHandler;

@Slf4j
public class K8sUtils {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private static final Function<String, KubernetesClient> DEFAULT_CLIENT_FACTORY = configYaml -> {
        Config config = Config.fromKubeconfig(configYaml);
        return new KubernetesClientBuilder().withConfig(config).build();
    };

    /**
     * Keyed by the SHA-256 of the kubeconfig. The kubeconfig text is not retained.
     * Slots stay for the life of the worker; each slot is one lock object, not a live client.
     */
    private static final ConcurrentMap<String, CacheSlot> CLIENT_SLOTS = new ConcurrentHashMap<>();

    private static volatile Function<String, KubernetesClient> clientFactory = DEFAULT_CLIENT_FACTORY;

    private KubernetesClient client;

    private SharedClient sharedClient;

    private final Object clientLock = new Object();

    /**
     * Calls in progress, including a stop that retained the client.
     * {@link #release()} keeps the client until this returns to zero.
     */
    private int activeCalls;

    /** {@link #release()} ran while {@link #activeCalls} was still positive. */
    private boolean closeWhenIdle;

    /** Clients opened by {@link #retainClient(String)} after this task had already released. */
    private int clientsOpenedForStop;

    public void createJob(String namespace, Job job) {
        KubernetesClient current = enterClient();
        try {
            current.batch()
                    .v1()
                    .jobs()
                    .inNamespace(namespace)
                    .create(job);
        } catch (Exception e) {
            throw new TaskException("fail to create job", e);
        } finally {
            exitClient();
        }
    }

    public void deleteJob(String jobName, String namespace) {
        KubernetesClient current = enterClient();
        try {
            current.batch()
                    .v1()
                    .jobs()
                    .inNamespace(namespace)
                    .withName(jobName)
                    .delete();
        } catch (Exception e) {
            throw new TaskException("fail to delete job", e);
        } finally {
            exitClient();
        }
    }

    public Job getJob(String jobName, String namespace) {
        KubernetesClient current = enterClient();
        try {
            return current.batch()
                    .v1()
                    .jobs()
                    .inNamespace(namespace)
                    .withName(jobName)
                    .get();
        } catch (Exception e) {
            throw new TaskException("fail to get job: " + jobName, e);
        } finally {
            exitClient();
        }
    }

    public Boolean jobExist(String jobName, String namespace) {
        return getJob(jobName, namespace) != null;
    }

    /**
     * Registers a per-job listener on the shared namespace Job informer for this client.
     */
    public K8sJobInformerRegistry.JobInformerRegistration registerBatchJobListener(String namespace,
                                                                                   String jobName,
                                                                                   ResourceEventHandler<Job> handler) {
        KubernetesClient current = enterClient();
        try {
            return K8sJobInformerRegistry.getInstance().register(current, namespace, jobName, handler);
        } finally {
            exitClient();
        }
    }

    public String getPodLog(String jobName, String namespace) {
        KubernetesClient current;
        try {
            current = enterClient();
        } catch (Exception e) {
            log.error("fail to getPodLog", e);
            log.error("response bodies : {}", e.getMessage());
            return null;
        }
        try {
            List<Pod> podList = current.pods().inNamespace(namespace).list().getItems();
            String podName = null;
            for (Pod pod : podList) {
                podName = pod.getMetadata().getName();
                if (podName.contains("-") && jobName.equals(podName.substring(0, podName.lastIndexOf("-")))) {
                    break;
                }
            }
            return current.pods().inNamespace(namespace)
                    .withName(podName)
                    .tailingLines(LOG_LINES)
                    .getLog(Boolean.TRUE);
        } catch (Exception e) {
            log.error("fail to getPodLog", e);
            log.error("response bodies : {}", e.getMessage());
        } finally {
            exitClient();
        }
        return null;
    }

    public void buildClient(String configYaml) {
        SharedClient replaced;
        synchronized (clientLock) {
            replaced = buildClientLocked(configYaml);
        }
        if (replaced != null) {
            replaced.release();
        }
    }

    /**
     * Keeps this task's client alive across a stop.
     * When {@link #release()} has already dropped it, opens another client for the stop.
     */
    public void retainClient(String configYaml) {
        synchronized (clientLock) {
            if (sharedClient == null) {
                buildClientLocked(configYaml);
                clientsOpenedForStop++;
            }
            activeCalls++;
        }
    }

    /**
     * Drops one {@link #retainClient(String)} hold. Closes the client once the task has released it and no call is
     * left.
     */
    public void releaseRetainedClient() {
        exitClient();
    }

    /**
     * Drops this task's reference. The shared client stays open until in-flight calls finish, and is closed when the
     * last task releases it.
     */
    public void release() {
        SharedClient closing;
        synchronized (clientLock) {
            if (sharedClient == null) {
                return;
            }
            closeWhenIdle = true;
            if (activeCalls > 0) {
                return;
            }
            closing = detachLocked();
        }
        if (closing != null) {
            closing.release();
        }
    }

    private SharedClient buildClientLocked(String configYaml) {
        try {
            SharedClient acquired = acquire(cacheKey(configYaml), configYaml);
            SharedClient previous = this.sharedClient;
            this.sharedClient = acquired;
            this.client = acquired.client;
            return previous;
        } catch (Exception e) {
            throw new TaskException("fail to build k8s ApiClient", e);
        }
    }

    private KubernetesClient enterClient() {
        synchronized (clientLock) {
            if (client == null) {
                throw new TaskException("k8s client is closed");
            }
            activeCalls++;
            return client;
        }
    }

    private void exitClient() {
        SharedClient closing;
        synchronized (clientLock) {
            if (activeCalls == 0) {
                return;
            }
            activeCalls--;
            if (activeCalls > 0) {
                return;
            }
            if (!closeWhenIdle && clientsOpenedForStop == 0) {
                return;
            }
            closing = detachLocked();
        }
        if (closing != null) {
            closing.release();
        }
    }

    private SharedClient detachLocked() {
        SharedClient current = this.sharedClient;
        this.sharedClient = null;
        this.client = null;
        this.closeWhenIdle = false;
        this.clientsOpenedForStop = 0;
        return current;
    }

    private static SharedClient acquire(String cacheKey, String configYaml) {
        CacheSlot slot = CLIENT_SLOTS.computeIfAbsent(cacheKey, ignored -> new CacheSlot());
        synchronized (slot) {
            if (slot.shared != null) {
                slot.shared.refs++;
                return slot.shared;
            }
        }
        KubernetesClient created = clientFactory.apply(configYaml);
        synchronized (slot) {
            if (slot.shared != null) {
                slot.shared.refs++;
                closeQuietly(created);
                return slot.shared;
            }
            SharedClient shared = new SharedClient(slot, created);
            shared.refs = 1;
            slot.shared = shared;
            return shared;
        }
    }

    private static String cacheKey(String configYaml) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(configYaml.getBytes(StandardCharsets.UTF_8));
            char[] chars = new char[hash.length * 2];
            for (int i = 0; i < hash.length; i++) {
                int value = hash[i] & 0xff;
                chars[i * 2] = HEX[value >>> 4];
                chars[i * 2 + 1] = HEX[value & 0x0f];
            }
            return new String(chars);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void closeQuietly(KubernetesClient kubernetesClient) {
        try {
            kubernetesClient.close();
        } catch (Exception e) {
            log.warn("failed to close k8s client: {}", e.getMessage());
        }
    }

    static void setClientFactoryForTest(Function<String, KubernetesClient> factory) {
        clientFactory = factory;
    }

    static void clearClientCacheForTest() {
        for (CacheSlot slot : CLIENT_SLOTS.values()) {
            KubernetesClient toClose;
            synchronized (slot) {
                toClose = slot.shared == null ? null : slot.shared.client;
                slot.shared = null;
            }
            if (toClose != null) {
                closeQuietly(toClose);
            }
        }
        CLIENT_SLOTS.clear();
        clientFactory = DEFAULT_CLIENT_FACTORY;
    }

    static boolean cacheKeyedByRawConfig(String configYaml) {
        return CLIENT_SLOTS.containsKey(configYaml);
    }

    static int cacheSize() {
        return CLIENT_SLOTS.size();
    }

    KubernetesClient getClientForTest() {
        return client;
    }

    private static final class CacheSlot {

        private SharedClient shared;
    }

    private static final class SharedClient {

        private final CacheSlot slot;
        private final KubernetesClient client;
        private int refs;

        private SharedClient(CacheSlot slot, KubernetesClient client) {
            this.slot = slot;
            this.client = client;
        }

        private void release() {
            KubernetesClient toClose = null;
            synchronized (slot) {
                if (slot.shared != this) {
                    return;
                }
                refs--;
                if (refs > 0) {
                    return;
                }
                slot.shared = null;
                toClose = client;
            }
            if (toClose != null) {
                K8sJobInformerRegistry.getInstance().closeClient(toClose);
                closeQuietly(toClose);
            }
        }
    }
}
