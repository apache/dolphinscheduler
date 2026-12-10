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

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.plugin.registry.RegistryTestCase;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import lombok.SneakyThrows;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;

import io.etcd.jetcd.launcher.EtcdCluster;
import io.etcd.jetcd.test.EtcdClusterExtension;

@SpringBootTest(classes = EtcdRegistryProperties.class)
@SpringBootApplication(scanBasePackageClasses = EtcdRegistryProperties.class)
public class EtcdRegistryTestCase extends RegistryTestCase<EtcdRegistry> {

    @Autowired
    private EtcdRegistryProperties etcdRegistryProperties;

    private static EtcdCluster etcdCluster;

    @SneakyThrows
    @BeforeAll
    public static void setUpTestingServer() {
        if (System.getProperty("registry.endpoints") != null) {
            return;
        }
        etcdCluster = newSingleMemberCluster();
        etcdCluster.start();
        System.clearProperty("registry.endpoints");
        System.setProperty("registry.endpoints",
                etcdCluster.clientEndpoints().stream().map(URI::toString).collect(Collectors.joining(",")));
    }

    @SneakyThrows
    @Override
    public EtcdRegistry createRegistry() {
        return new EtcdRegistry(etcdRegistryProperties);
    }

    @Test
    void timedOutLockDoesNotDelayNextContenderUntilLeaseExpiry() throws Exception {
        String configuredEndpoints = etcdRegistryProperties.getEndpoints();
        boolean useExternalMember = etcdCluster == null && !configuredEndpoints.contains(",");
        // A local run can supply its own single member. The default and multi-endpoint runs use an isolated member.
        try (EtcdCluster lockCluster = useExternalMember ? null : newSingleMemberCluster()) {
            EtcdRegistryProperties lockProperties = new EtcdRegistryProperties();
            String endpoint = configuredEndpoints.trim();
            if (lockCluster == null) {
                BeanUtils.copyProperties(etcdRegistryProperties, lockProperties);
            } else {
                lockCluster.start();
                endpoint = lockCluster.clientEndpoints().iterator().next().toString();
            }
            lockProperties.setEndpoints(endpoint);
            lockProperties.setTtl(Duration.ofSeconds(30));
            String metricsUrl = endpoint + "/metrics";
            if (useExternalMember) {
                // A member requiring client certificates can expose metrics on a separate listener.
                metricsUrl = System.getProperty("registry.test.metrics-url", metricsUrl);
            }
            URL metrics = new URL(metricsUrl);
            String selectorPath = "/coordinator-" + System.nanoTime();
            String electionLock = selectorPath + "-lock";
            ExecutorService executor = Executors.newSingleThreadExecutor();
            try (
                    EtcdRegistry holder = new EtcdRegistry(lockProperties);
                    EtcdRegistry contender = new EtcdRegistry(lockProperties);
                    EtcdRegistry standby = new EtcdRegistry(lockProperties)) {
                assertTrue(holder.acquireLock(electionLock));
                try {
                    int initialWatchers = countWatchers(metrics);
                    Future<Boolean> attempt = executor.submit(() -> contender.acquireLock(electionLock, 2_000));
                    await("contender starts watching the holder")
                            .atMost(Duration.ofSeconds(2)).until(() -> countWatchers(metrics) > initialWatchers);
                    assertFalse(attempt.get(4, TimeUnit.SECONDS));
                    await("contender stops watching while the holder still owns the lock")
                            .atMost(Duration.ofSeconds(3)).until(() -> countWatchers(metrics) == initialWatchers);
                } finally {
                    assertTrue(holder.releaseLock(electionLock));
                }
                assertFalse(holder.exists(selectorPath));
                Future<Boolean> takeover = executor.submit(() -> {
                    if (!standby.acquireLock(electionLock, 3_000)) {
                        return false;
                    }
                    try {
                        standby.put(selectorPath, "standby", true);
                        return true;
                    } finally {
                        standby.releaseLock(electionLock);
                    }
                });
                assertTrue(takeover.get(5, TimeUnit.SECONDS));
                assertTrue(holder.exists(selectorPath));
            } finally {
                executor.shutdownNow();
            }
        }
    }

    @Test
    void deletingNodeDoesNotDeleteSiblingWithMatchingBytePrefix() throws Exception {
        try (EtcdRegistry registry = createRegistry()) {
            String node = "/nodes/worker";
            String sibling = "/nodes/workers/keep";
            registry.put(node + "/id", "worker", false);
            registry.put(sibling, "keep", false);

            registry.delete(node);

            assertFalse(registry.exists(node + "/id"), "deleting /nodes/worker left a child node");
            assertTrue(registry.exists(sibling), "deleting /nodes/worker removed sibling /nodes/workers");
        }
    }

    @Test
    void deletingNodeWithTrailingSeparatorDeletesExactNodeAndChildrenOnly() throws Exception {
        try (EtcdRegistry registry = createRegistry()) {
            String node = "/nodes/worker";
            String child = node + "/id";
            String sibling = "/nodes/workers/keep";
            registry.put(node, "worker", false);
            registry.put(child, "worker", false);
            registry.put(sibling, "keep", false);

            registry.delete(node + "/");

            assertFalse(registry.exists(node), "deleting the node path left the exact key");
            assertFalse(registry.exists(child), "deleting the node path left a child key");
            assertTrue(registry.exists(sibling), "deleting the node path removed a sibling key");
        }
    }

    @Test
    void deletingRootDeletesAllKeys() throws Exception {
        try (EtcdRegistry registry = createRegistry()) {
            registry.put("/", "root", false);
            registry.put("/nodes/worker/id", "worker", false);

            registry.delete("/");

            assertFalse(registry.exists("/"), "deleting the root left the exact key");
            assertFalse(registry.exists("/nodes/worker/id"), "deleting the root left a child key");
        }
    }

    private static EtcdCluster newSingleMemberCluster() {
        return EtcdClusterExtension.builder()
                .withNodes(1)
                .withImage("ibmcom/etcd:3.2.24")
                .build()
                .cluster();
    }

    private static int countWatchers(URL metrics) throws IOException {
        String metricName = "etcd_debugging_mvcc_watcher_total ";
        URLConnection connection = metrics.openConnection();
        connection.setConnectTimeout(1_000);
        connection.setReadTimeout(1_000);
        try (
                BufferedReader reader =
                        new BufferedReader(
                                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            return reader.lines()
                    .filter(line -> line.startsWith(metricName))
                    .mapToInt(line -> Integer.parseInt(line.substring(metricName.length())))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Missing etcd watcher metric"));
        }
    }

    @SneakyThrows
    @AfterAll
    public static void tearDownTestingServer() {
        try (EtcdCluster cluster = etcdCluster) {
        } finally {
            if (etcdCluster != null) {
                System.clearProperty("registry.endpoints");
            }
        }
    }
}
