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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import javax.net.ssl.SSLException;

import lombok.extern.slf4j.Slf4j;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.etcd.jetcd.launcher.EtcdCluster;
import io.etcd.jetcd.test.EtcdClusterExtension;

@Slf4j
class EtcdRegistryLockTimeoutTest {

    private static EtcdCluster etcdCluster;

    private EtcdRegistry registry;

    @BeforeAll
    public static void setUpTestingServer() {
        etcdCluster = EtcdClusterExtension.builder()
                .withNodes(1)
                .withImage("ibmcom/etcd:3.2.24")
                .build()
                .cluster();
        etcdCluster.start();
    }

    @AfterAll
    public static void tearDownTestingServer() throws IOException {
        if (etcdCluster != null) {
            etcdCluster.close();
        }
    }

    @BeforeEach
    public void setUp() throws SSLException {
        EtcdRegistryProperties properties = new EtcdRegistryProperties();
        properties.setEndpoints(etcdCluster.clientEndpoints().stream()
                .map(URI::toString).collect(Collectors.joining(",")));
        properties.setTtl(Duration.ofSeconds(20));
        registry = new EtcdRegistry(properties);
    }

    @AfterEach
    public void tearDown() throws IOException {
        if (registry != null) {
            registry.close();
        }
    }

    @Test
    void testTimedOutAcquisitionDoesNotRetainTheLock() throws Exception {
        String lockKey = "lock-timeout-" + UUID.randomUUID();
        CountDownLatch lockHeld = new CountDownLatch(1);
        CountDownLatch releaseLock = new CountDownLatch(1);
        ExecutorService holderThread = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> holder = holderThread.submit(() -> {
                if (!registry.acquireLock(lockKey, 10_000)) {
                    return false;
                }
                lockHeld.countDown();
                releaseLock.await(30, TimeUnit.SECONDS);
                registry.releaseLock(lockKey);
                return true;
            });
            try {
                assertTrue(lockHeld.await(30, TimeUnit.SECONDS), "the holder should acquire the lock");

                // a contender gives up while the lock is still held
                assertFalse(registry.acquireLock(lockKey, 500), "the contender should not acquire the held lock");

                releaseLock.countDown();
                assertTrue(holder.get(30, TimeUnit.SECONDS), "the holder should release the lock");

                // the timed out attempt must not keep the lock, otherwise the next contender has to
                // wait until the abandoned lease expires before it can acquire
                long begin = System.currentTimeMillis();
                assertTrue(registry.acquireLock(lockKey, 10_000), "the next contender should acquire the lock");
                long elapsed = System.currentTimeMillis() - begin;
                log.info("Next contender acquired the lock in {}ms", elapsed);
                registry.releaseLock(lockKey);
            } finally {
                releaseLock.countDown();
            }
        } finally {
            holderThread.shutdownNow();
        }
    }
}
