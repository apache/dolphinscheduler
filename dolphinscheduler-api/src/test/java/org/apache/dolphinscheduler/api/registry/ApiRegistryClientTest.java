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

package org.apache.dolphinscheduler.api.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.configuration.ApiConfig;
import org.apache.dolphinscheduler.common.model.ApiServerHeartBeat;
import org.apache.dolphinscheduler.common.model.ServerIdentity;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.extract.base.server.RpcServer;
import org.apache.dolphinscheduler.meter.metrics.MetricsProvider;
import org.apache.dolphinscheduler.meter.metrics.SystemMetrics;
import org.apache.dolphinscheduler.registry.api.ConnectionListener;
import org.apache.dolphinscheduler.registry.api.ConnectionState;
import org.apache.dolphinscheduler.registry.api.RegistryClient;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.ExponentialBackoffRetry;
import org.apache.curator.test.KillSession;
import org.apache.curator.test.TestingServer;
import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.Watcher;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.server.WebServer;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

class ApiRegistryClientTest {

    @Test
    void registersStableIdentityAfterRpcStartsAndReturnsLiveMetadata() {
        RegistryClient registry = mock(RegistryClient.class);
        RpcServer rpc = mock(RpcServer.class);
        MetricsProvider metrics = mock(MetricsProvider.class);
        when(metrics.getSystemMetrics()).thenReturn(SystemMetrics.builder()
                .systemCpuUsagePercentage(0.25).systemMemoryUsedPercentage(0.5).build());
        ApiConfig config = new ApiConfig();
        config.setRpcPort(12346);
        try (ApiRegistryClient api = new ApiRegistryClient(registry, config, metrics, rpc)) {
            api.start(readyEvent(12345));
            api.start(readyEvent(12345));
            ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
            InOrder order = inOrder(rpc, registry);
            order.verify(rpc).registerServerMethodInvokerProvider(api);
            order.verify(rpc).start();
            order.verify(registry).addConnectionStateListener(any());
            order.verify(registry).remove(startsWith("/nodes/api/"));
            order.verify(registry).persistEphemeral(startsWith("/nodes/api/"), json.capture());
            ServerIdentity identity = JSONUtils.parseObject(json.getValue(), ServerIdentity.class);
            assertEquals(12346, identity.getPort());
            assertFalse(json.getValue().contains("cpuUsage"));
            ApiServerHeartBeat heartbeat = api.getServerMetadata();
            assertTrue(identity.matches(heartbeat));
            assertEquals(12345, heartbeat.getHttpPort());
            assertEquals(0.25, heartbeat.getCpuUsage());
            assertEquals(0.5, heartbeat.getMemoryUsage());
            verify(rpc, times(1)).start();
        }
        verify(rpc).close();
    }

    @Test
    void reconnectDoesNotReregisterAfterClose() {
        RegistryClient registry = mock(RegistryClient.class);
        RpcServer rpc = mock(RpcServer.class);
        ApiRegistryClient api = new ApiRegistryClient(registry, new ApiConfig(), mock(MetricsProvider.class), rpc);
        api.start(readyEvent(12345));
        ArgumentCaptor<ConnectionListener> listener = ArgumentCaptor.forClass(ConnectionListener.class);
        verify(registry).addConnectionStateListener(listener.capture());
        listener.getValue().onUpdate(ConnectionState.RECONNECTED);
        api.close();
        listener.getValue().onUpdate(ConnectionState.RECONNECTED);
        api.close();
        verify(registry, times(2)).remove(anyString());
        verify(registry, times(2)).persistEphemeral(anyString(), anyString());
        verify(rpc, times(1)).close();
    }

    @Test
    void rpcBindFailureDoesNotPublishIdentity() {
        RegistryClient registry = mock(RegistryClient.class);
        RpcServer rpc = mock(RpcServer.class);
        doThrow(new IllegalStateException("port in use")).when(rpc).start();
        try (
                ApiRegistryClient api =
                        new ApiRegistryClient(registry, new ApiConfig(), mock(MetricsProvider.class), rpc)) {
            assertThrows(IllegalStateException.class, () -> api.start(readyEvent(12345)));
            verify(registry, never()).remove(anyString());
            verify(registry, never()).persistEphemeral(anyString(), anyString());
        }
    }

    @Test
    @Timeout(30)
    void restartedApiOwnsRegistrationAfterPreviousSessionExpires() throws Exception {
        try (
                TestingServer server = new TestingServer();
                CuratorFramework previous = newRegistrySession(server);
                CuratorFramework replacement = newRegistrySession(server)) {
            RegistryClient previousRegistry = registryUsing(previous);
            RegistryClient replacementRegistry = registryUsing(replacement);
            try (
                    ApiRegistryClient oldApi = new ApiRegistryClient(previousRegistry, new ApiConfig(),
                            mock(MetricsProvider.class), mock(RpcServer.class));
                    ApiRegistryClient newApi = new ApiRegistryClient(replacementRegistry, new ApiConfig(),
                            mock(MetricsProvider.class), mock(RpcServer.class))) {
                oldApi.start(readyEvent(12345));
                ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
                verify(previousRegistry).persistEphemeral(path.capture(), anyString());
                long oldSession = previous.getZookeeperClient().getZooKeeper().getSessionId();
                assertEquals(oldSession, replacement.checkExists().forPath(path.getValue()).getEphemeralOwner());
                oldApi.close();
                // Closing the RPC server does not expire the previous registry session.
                newApi.start(readyEvent(12345));
                long newSession = replacement.getZookeeperClient().getZooKeeper().getSessionId();
                assertEquals(newSession, replacement.checkExists().forPath(path.getValue()).getEphemeralOwner());
                previous.create().withMode(CreateMode.EPHEMERAL).forPath("/previous-session");
                CountDownLatch oldSessionRemoved = new CountDownLatch(1);
                replacement.checkExists().usingWatcher((Watcher) event -> {
                    if (event.getType() == Watcher.Event.EventType.NodeDeleted) {
                        oldSessionRemoved.countDown();
                    }
                }).forPath("/previous-session");
                KillSession.kill(previous.getZookeeperClient().getZooKeeper());
                assertTrue(oldSessionRemoved.await(10, TimeUnit.SECONDS));
                assertEquals(newSession, replacement.checkExists().forPath(path.getValue()).getEphemeralOwner());
                assertEquals(1, replacement.getChildren().forPath("/nodes/api").size());
            }
        }
    }

    private CuratorFramework newRegistrySession(TestingServer server) throws Exception {
        CuratorFramework client = CuratorFrameworkFactory.builder().connectString(server.getConnectString())
                .sessionTimeoutMs(2000).connectionTimeoutMs(10000)
                .retryPolicy(new ExponentialBackoffRetry(100, 3)).build();
        client.start();
        assertTrue(client.blockUntilConnected(10, TimeUnit.SECONDS));
        return client;
    }

    private RegistryClient registryUsing(CuratorFramework client) {
        RegistryClient registry = mock(RegistryClient.class);
        doAnswer(call -> {
            String path = call.getArgument(0);
            if (client.checkExists().forPath(path) != null) {
                client.delete().forPath(path);
            }
            return null;
        }).when(registry).remove(anyString());
        doAnswer(call -> {
            String path = call.getArgument(0);
            String data = call.getArgument(1);
            // Match ZookeeperRegistry.put, including its update-without-changing-owner behavior.
            client.create().orSetData().creatingParentsIfNeeded().withMode(CreateMode.EPHEMERAL)
                    .forPath(path, data.getBytes(StandardCharsets.UTF_8));
            return null;
        }).when(registry).persistEphemeral(anyString(), anyString());
        return registry;
    }

    private ApplicationReadyEvent readyEvent(int port) {
        ApplicationReadyEvent event = mock(ApplicationReadyEvent.class);
        ServletWebServerApplicationContext context = mock(ServletWebServerApplicationContext.class);
        WebServer webServer = mock(WebServer.class);
        when(event.getApplicationContext()).thenReturn(context);
        when(context.getWebServer()).thenReturn(webServer);
        when(webServer.getPort()).thenReturn(port);
        return event;
    }
}
