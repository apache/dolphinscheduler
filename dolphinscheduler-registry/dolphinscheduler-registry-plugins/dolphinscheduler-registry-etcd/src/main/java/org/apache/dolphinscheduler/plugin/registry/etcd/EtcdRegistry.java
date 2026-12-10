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

package org.apache.dolphinscheduler.plugin.registry.etcd;

import org.apache.dolphinscheduler.registry.api.ConnectionListener;
import org.apache.dolphinscheduler.registry.api.Event;
import org.apache.dolphinscheduler.registry.api.Registry;
import org.apache.dolphinscheduler.registry.api.RegistryException;
import org.apache.dolphinscheduler.registry.api.SubscribeListener;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import javax.net.ssl.SSLException;

import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;

import org.springframework.util.StringUtils;

import com.google.common.base.Splitter;

import io.etcd.jetcd.ByteSequence;
import io.etcd.jetcd.Client;
import io.etcd.jetcd.ClientBuilder;
import io.etcd.jetcd.KeyValue;
import io.etcd.jetcd.Lease;
import io.etcd.jetcd.Lock;
import io.etcd.jetcd.Util;
import io.etcd.jetcd.Watch;
import io.etcd.jetcd.op.Op;
import io.etcd.jetcd.options.DeleteOption;
import io.etcd.jetcd.options.GetOption;
import io.etcd.jetcd.options.PutOption;
import io.etcd.jetcd.options.WatchOption;
import io.etcd.jetcd.support.Observers;
import io.etcd.jetcd.watch.WatchEvent;
import io.grpc.Deadline;
import io.grpc.Status;
import io.grpc.netty.GrpcSslContexts;
import io.netty.handler.ssl.SslContext;

/**
 * This is one of the implementation of {@link Registry}, with this implementation, you need to rely on Etcd cluster to
 * store the DolphinScheduler master/worker's metadata and do the server registry/unRegistry.
 */
@Slf4j
public class EtcdRegistry implements Registry {

    private final EtcdRegistryProperties etcdRegistryProperties;
    private final Client client;
    private final EtcdTimedLeaseGrantClient timedLeaseGrantClient;
    private EtcdConnectionStateListener etcdConnectionStateListener;

    private EtcdKeepAliveLeaseManager etcdKeepAliveLeaseManager;

    public static final String FOLDER_SEPARATOR = "/";
    // save the lock info for thread
    // key:lockKey Value:leaseId
    private static final ThreadLocal<Map<String, LockEntry>> threadLocalLockMap = new ThreadLocal<>();

    private final Map<String, Watch.Watcher> watcherMap = new ConcurrentHashMap<>();
    private final EtcdLockRequestCancellation lockRequestCancellation = new EtcdLockRequestCancellation();

    public EtcdRegistry(EtcdRegistryProperties registryProperties) throws SSLException {
        this.etcdRegistryProperties = registryProperties;
        ClientBuilder clientBuilder = Client.builder()
                .endpoints(Util.toURIs(Splitter.on(",").trimResults().splitToList(registryProperties.getEndpoints())))
                .namespace(byteSequence(registryProperties.getNamespace()))
                .connectTimeout(registryProperties.getConnectionTimeout())
                .retryChronoUnit(ChronoUnit.MILLIS)
                .retryDelay(registryProperties.getRetryDelay().toMillis())
                .retryMaxDelay(registryProperties.getRetryMaxDelay().toMillis())
                .retryMaxDuration(registryProperties.getRetryMaxDuration())
                .interceptor(lockRequestCancellation);
        if (StringUtils.hasLength(registryProperties.getUser())
                && StringUtils.hasLength(registryProperties.getPassword())) {
            clientBuilder.user(byteSequence(registryProperties.getUser()));
            clientBuilder.password(byteSequence(registryProperties.getPassword()));
        }
        if (StringUtils.hasLength(registryProperties.getLoadBalancerPolicy())) {
            clientBuilder.loadBalancerPolicy(registryProperties.getLoadBalancerPolicy());
        }
        if (StringUtils.hasLength(registryProperties.getAuthority())) {
            clientBuilder.authority(registryProperties.getAuthority());
        }
        if (StringUtils.hasLength(registryProperties.getCertFile())
                && StringUtils.hasLength(registryProperties.getKeyCertChainFile())
                && StringUtils.hasLength(registryProperties.getKeyFile())) {
            String userDir = System.getProperty("user.dir") + "/";
            File certFile = new File(userDir + registryProperties.getCertFile());
            File keyCertChainFile = new File(userDir + registryProperties.getKeyCertChainFile());
            File keyFile = new File(userDir + registryProperties.getKeyFile());
            SslContext context = GrpcSslContexts.forClient()
                    .trustManager(certFile)
                    .keyManager(keyCertChainFile, keyFile)
                    .build();
            clientBuilder.sslContext(context);
        }
        client = clientBuilder.build();
        timedLeaseGrantClient = new EtcdTimedLeaseGrantClient(clientBuilder);
        log.info("Started Etcd Registry...");
        etcdConnectionStateListener = new EtcdConnectionStateListener(client);
        etcdKeepAliveLeaseManager = new EtcdKeepAliveLeaseManager(client);

        log.info("Starting Etcd ConnectionListener...");
        etcdConnectionStateListener.start();
        log.info("Started Etcd ConnectionListener...");

    }

    @Override
    public void start() {
        // The start has been set in the constructor
    }

    @Override
    public boolean isConnected() {
        return client.getKVClient().get(byteSequence("/")).join() != null;
    }

    @Override
    public void connectUntilTimeout(@NonNull Duration timeout) throws RegistryException {
        // The connectTimeout has been set in the constructor
    }

    /**
     * @param path     The prefix of the key being listened to
     * @param listener
     * @return if subcribe Returns true if no exception was thrown
     */
    @Override
    public void subscribe(String path, SubscribeListener listener) {
        try {
            ByteSequence watchKey = byteSequence(path);
            WatchOption watchOption =
                    WatchOption.newBuilder().withPrevKV(true).isPrefix(true).build();
            watcherMap.computeIfAbsent(path,
                    $ -> client.getWatchClient().watch(watchKey, watchOption, watchResponse -> {
                        for (WatchEvent event : watchResponse.getEvents()) {
                            final String eventPath = event.getKeyValue().getKey().toString(StandardCharsets.UTF_8);
                            switch (listener.getSubscribeScope()) {
                                case PATH_ONLY:
                                    if (eventPath.equals(path)) {
                                        listener.notify(toEvent(event, path));
                                    }
                                    break;
                                case CHILDREN_ONLY:
                                    if (!eventPath.equals(path)) {
                                        listener.notify(toEvent(event, path));
                                    }
                                    break;
                                case ALL:
                                    listener.notify(toEvent(event, path));
                                    break;
                                default:
                                    throw new RegistryException("Unknown event scope: " + listener.getSubscribeScope());
                            }
                        }
                    }));
        } catch (Exception e) {
            throw new RegistryException("Failed to subscribe listener for key: " + path, e);
        }
    }

    @Override
    public void addConnectionStateListener(ConnectionListener listener) {
        etcdConnectionStateListener.addConnectionListener(listener);
    }

    /**
     * @return Returns the value corresponding to the key
     * @throws throws an exception if the key does not exist
     */
    @Override
    public String get(String key) {
        try {
            List<KeyValue> keyValues = client.getKVClient().get(byteSequence(key)).get().getKvs();
            return keyValues.iterator().next().getValue().toString(StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("etcd get data error", e);
        } catch (Exception e) {
            throw new RegistryException("etcd get data error, key = " + key, e);
        }
    }

    /**
     * @param deleteOnDisconnect Does the put data disappear when the client disconnects
     */
    @Override
    public void put(String key, String value, boolean deleteOnDisconnect) {
        try {
            if (deleteOnDisconnect) {
                // keep the key by lease, if disconnected, the lease will expire and the key will delete
                long leaseId = etcdKeepAliveLeaseManager.getOrCreateKeepAliveLease(key,
                        etcdRegistryProperties.getTtl().get(ChronoUnit.SECONDS));
                PutOption putOption = PutOption.newBuilder().withLeaseId(leaseId).build();
                client.getKVClient().put(byteSequence(key), byteSequence(value), putOption).get();
            } else {
                client.getKVClient().put(byteSequence(key), byteSequence(value)).get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("Failed to put registry key: " + key, e);
        } catch (ExecutionException e) {
            throw new RegistryException("Failed to put registry key: " + key, e);
        }
    }

    /**
     * delete all keys that contain the prefix {@Code key}
     */
    @Override
    public void delete(String key) {
        try {
            String exactKey = key.endsWith(FOLDER_SEPARATOR) && key.length() > FOLDER_SEPARATOR.length()
                    ? key.substring(0, key.length() - FOLDER_SEPARATOR.length())
                    : key;
            String prefix = exactKey.endsWith(FOLDER_SEPARATOR) ? exactKey : exactKey + FOLDER_SEPARATOR;
            DeleteOption prefixDeleteOption = DeleteOption.newBuilder().withPrefix(byteSequence(prefix)).build();
            if (exactKey.equals(prefix)) {
                client.getKVClient().delete(byteSequence(prefix), prefixDeleteOption).get();
            } else {
                client.getKVClient().txn()
                        .Then(Op.delete(byteSequence(exactKey), DeleteOption.DEFAULT),
                                Op.delete(byteSequence(prefix), prefixDeleteOption))
                        .commit().get();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("Failed to delete registry key: " + key, e);
        } catch (ExecutionException e) {
            throw new RegistryException("Failed to delete registry key: " + key, e);
        }
    }

    /**
     * Get all child objects, split by "/"
     */
    @Override
    public Collection<String> children(String key) {
        // Make sure the string end with '/'
        // eg:change key = /nodes to /nodes/
        String prefix = key.endsWith(FOLDER_SEPARATOR) ? key : key + FOLDER_SEPARATOR;
        GetOption getOption = GetOption.newBuilder().isPrefix(true).withSortField(GetOption.SortTarget.KEY)
                .withSortOrder(GetOption.SortOrder.ASCEND).build();
        try {
            List<KeyValue> keyValues = client.getKVClient().get(byteSequence(prefix), getOption).get().getKvs();
            return keyValues.stream().map(e -> getSubNodeKeyName(prefix, e.getKey().toString(StandardCharsets.UTF_8)))
                    .distinct().collect(Collectors.toList());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("etcd get children error", e);
        } catch (ExecutionException e) {
            throw new RegistryException("etcd get children error, key: " + key, e);
        }
    }

    /**
     * If "/" exists in the child object, get the string prefixed with "/"
     */
    private String getSubNodeKeyName(final String prefix, final String fullPath) {
        String pathWithoutPrefix = fullPath.substring(prefix.length());
        return pathWithoutPrefix.contains(FOLDER_SEPARATOR)
                ? pathWithoutPrefix.substring(0, pathWithoutPrefix.indexOf(FOLDER_SEPARATOR))
                : pathWithoutPrefix;
    }

    @Override
    public boolean exists(String key) {
        GetOption getOption = GetOption.newBuilder().withCountOnly(true).build();
        try {
            if (client.getKVClient().get(byteSequence(key), getOption).get().getCount() >= 1) {
                return true;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("etcd check key is existed error", e);
        } catch (ExecutionException e) {
            throw new RegistryException("etcd check key is existed error, key: " + key, e);
        }
        return false;
    }

    /**
     * get the lock with a lease
     */
    @Override
    public boolean acquireLock(String lockKey) {
        Map<String, LockEntry> threadHeldLocks = getThreadHeldLocks();
        if (acquireBasedOnThreadHeldLocks(lockKey, threadHeldLocks)) {
            return true;
        }

        Lock lockClient = client.getLockClient();
        Lease leaseClient = client.getLeaseClient();
        // get the lock with a lease
        try {
            long leaseId = leaseClient.grant(etcdRegistryProperties.getTtl().get(ChronoUnit.SECONDS)).get().getID();
            // keep the lease
            client.getLeaseClient().keepAlive(leaseId, Observers.observer(response -> {
            }));
            lockClient.lock(byteSequence(lockKey), leaseId).get();

            // save the leaseId for release Lock
            threadHeldLocks.put(lockKey, new LockEntry(leaseId));
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("etcd get lock error", e);
        } catch (Exception e) {
            throw new RegistryException("etcd get lock error, lockKey: " + lockKey, e);
        }
    }

    private static boolean acquireBasedOnThreadHeldLocks(String lockKey, Map<String, LockEntry> threadHeldLocks) {
        LockEntry lockEntry = threadHeldLocks.get(lockKey);
        if (lockEntry != null) {
            lockEntry.lockCount.incrementAndGet();
            return true;
        }
        return false;
    }

    private static Map<String, LockEntry> getThreadHeldLocks() {
        Map<String, LockEntry> lockEntryMap = threadLocalLockMap.get();
        if (null == lockEntryMap) {
            lockEntryMap = new HashMap<>();
            threadLocalLockMap.set(lockEntryMap);
        }
        return lockEntryMap;
    }

    @Override
    public boolean acquireLock(String key, long timeout) {
        Map<String, LockEntry> threadHeldLocks = getThreadHeldLocks();
        if (acquireBasedOnThreadHeldLocks(key, threadHeldLocks)) {
            return true;
        }
        if (timeout <= 0) {
            return false;
        }

        Lock lockClient = client.getLockClient();
        Lease leaseClient = client.getLeaseClient();
        Deadline deadline = Deadline.after(timeout, TimeUnit.MILLISECONDS);
        // Allow a late grant without extending the caller's wait.
        Deadline grantDeadline = deadline.offset(1, TimeUnit.SECONDS);
        CompletableFuture<Long> grantRequest = null;
        long leaseId = 0;
        CompletableFuture<Void> cancellation = new CompletableFuture<>();
        boolean acquired = false;
        try {
            grantRequest = timedLeaseGrantClient.grant(etcdRegistryProperties.getTtl().get(ChronoUnit.SECONDS),
                    grantDeadline);
            leaseId = grantRequest.get(deadline.timeRemaining(TimeUnit.NANOSECONDS), TimeUnit.NANOSECONDS);
            if (deadline.isExpired()) {
                throw new TimeoutException();
            }
            lockRequestCancellation.lock(lockClient, byteSequence(key), leaseId, cancellation)
                    .get(deadline.timeRemaining(TimeUnit.NANOSECONDS), TimeUnit.NANOSECONDS);
            // An already-completed future can return even after the wait budget expired.
            if (deadline.isExpired()) {
                throw new TimeoutException();
            }
            // keep the lease
            client.getLeaseClient().keepAlive(leaseId, Observers.observer(response -> {
            }));

            // save the leaseId for release Lock
            threadHeldLocks.put(key, new LockEntry(leaseId));
            acquired = true;
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RegistryException("etcd get lock error", e);
        } catch (Exception e) {
            if (e instanceof TimeoutException
                    || (leaseId == 0 && Status.fromThrowable(e).getCode() == Status.Code.DEADLINE_EXCEEDED)) {
                log.debug("Acquire lock: {} in {}/ms timeout", key, timeout);
                return false;
            }
            throw new RegistryException("etcd get lock error, lockKey: " + key, e);
        } finally {
            if (!acquired) {
                cancellation.complete(null);
                if (leaseId != 0) {
                    revokeLeaseAfterFailedAcquisition(leaseClient, leaseId, key);
                } else if (grantRequest != null) {
                    // An interrupted or timed-out caller can still receive a successful grant.
                    grantRequest.thenAccept(timedLeaseGrantClient::revoke);
                }
            }
        }
    }

    private void revokeLeaseAfterFailedAcquisition(Lease leaseClient, long leaseId, String key) {
        // Revocation also removes a lock acquired concurrently with timeout. Do not wait during cleanup.
        try {
            leaseClient.revoke(leaseId).whenComplete((response, failure) -> {
                if (failure != null) {
                    log.warn("Failed to revoke lease after unsuccessful lock acquisition: {}", key, failure);
                }
            });
        } catch (Exception cleanupException) {
            log.warn("Failed to revoke lease after unsuccessful lock acquisition: {}", key, cleanupException);
        }
    }

    /**
     * release the lock by revoking the leaseId
     */
    @Override
    public boolean releaseLock(String key) {
        try {
            Map<String, LockEntry> lockEntryMap = threadLocalLockMap.get();
            if (lockEntryMap == null) {
                return true;
            }
            LockEntry lockEntry = lockEntryMap.get(key);
            if (lockEntry == null) {
                return true;
            }
            int newLockCount = lockEntry.lockCount.decrementAndGet();
            if (newLockCount > 0) {
                return true;
            }
            if (newLockCount < 0) {
                throw new IllegalMonitorStateException("Etcd lock count has gone negative for lock: " + key);
            }
            client.getLeaseClient().revoke(lockEntry.leaseId);
            lockEntryMap.remove(key);
            if (lockEntryMap.isEmpty()) {
                threadLocalLockMap.remove();
            }
        } catch (Exception e) {
            throw new RegistryException("etcd release lock error, lockKey: " + key, e);
        }
        return true;
    }

    @Override
    public void close() throws IOException {
        // When the client closes, the watch also closes.
        try {
            timedLeaseGrantClient.close();
        } finally {
            client.close();
        }
    }

    private static ByteSequence byteSequence(String val) {
        return ByteSequence.from(val, StandardCharsets.UTF_8);
    }

    private Event toEvent(final WatchEvent watchEvent, final String watchedPath) {
        Event.Type eventType = null;
        switch (watchEvent.getEventType()) {
            case PUT:
                if (watchEvent.getPrevKV().getKey().isEmpty()) {
                    eventType = Event.Type.ADD;
                } else {
                    eventType = Event.Type.UPDATE;
                }
                break;
            case DELETE:
                eventType = Event.Type.REMOVE;
                break;
            default:
                break;
        }
        final KeyValue keyValue = watchEvent.getKeyValue();
        return Event.builder()
                .type(eventType)
                .watchedPath(watchedPath)
                .eventPath(Optional.ofNullable(keyValue).map(kv -> kv.getKey().toString(StandardCharsets.UTF_8))
                        .orElse(null))
                .eventData(Optional
                        .ofNullable(eventType == Event.Type.REMOVE ? watchEvent.getPrevKV() : watchEvent.getKeyValue())
                        .map(kv -> kv.getValue().toString(StandardCharsets.UTF_8))
                        .orElse(null))
                .build();
    }

    private static class LockEntry {

        final Long leaseId;
        final AtomicInteger lockCount = new AtomicInteger(1);

        private LockEntry(Long leaseId) {
            this.leaseId = leaseId;
        }
    }

}
