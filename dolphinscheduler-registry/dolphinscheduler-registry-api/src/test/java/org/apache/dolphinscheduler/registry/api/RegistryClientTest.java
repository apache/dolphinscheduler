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

package org.apache.dolphinscheduler.registry.api;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.model.Server;
import org.apache.dolphinscheduler.common.model.ServerIdentity;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.registry.api.enums.RegistryNodeType;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;

class RegistryClientTest {

    @Test
    void apiDiscoveryNeedsOnlyStableRegistration() {
        assertStableRegistration(RegistryNodeType.API);
    }

    @Test
    void masterDiscoveryNeedsOnlyStableRegistration() {
        assertStableRegistration(RegistryNodeType.MASTER);
    }

    @Test
    void workerDiscoveryNeedsOnlyStableRegistration() {
        assertStableRegistration(RegistryNodeType.WORKER);
    }

    @Test
    void alertDiscoveryNeedsOnlyStableRegistration() {
        assertStableRegistration(RegistryNodeType.ALERT_SERVER);
    }

    @Test
    void strictDiscoveryRejectsPartialReadsButAllowsAnUnregisteredNode() {
        Registry registry = mock(Registry.class);
        when(registry.exists(anyString())).thenReturn(true);
        RegistryClient client = new RegistryClient(registry);
        RegistryNodeType type = RegistryNodeType.API;
        String root = type.getRegistryPath();
        String failedPath = root + "/localhost:1235";
        when(registry.children(root)).thenReturn(Arrays.asList("localhost:1234", "localhost:1235"));
        when(registry.get(root + "/localhost:1234")).thenReturn(registration());
        when(registry.get(failedPath)).thenThrow(new RegistryException("registry read failed"));

        assertThrows(RegistryException.class, () -> client.getServerListOrThrow(type));
        assertEquals(1, client.getServerList(type).size());

        when(registry.exists(failedPath)).thenReturn(false);
        assertEquals(1, client.getServerListOrThrow(type).size());
    }

    @Test
    void startsWhenAnotherServerCreatesARootNodeConcurrently() {
        Registry registry = mock(Registry.class);
        when(registry.exists(anyString())).thenReturn(true);
        String root = RegistryNodeType.API.getRegistryPath();
        when(registry.exists(root)).thenReturn(false, true);
        doThrow(new RegistryException("duplicate key")).when(registry).put(root, "", false);

        assertDoesNotThrow(() -> new RegistryClient(registry));
    }

    @Test
    void failsWhenARootNodeCannotBeCreated() {
        Registry registry = mock(Registry.class);
        when(registry.exists(anyString())).thenReturn(true);
        String root = RegistryNodeType.API.getRegistryPath();
        when(registry.exists(root)).thenReturn(false);
        RegistryException registryException = new RegistryException("registry write failed");
        doThrow(registryException).when(registry).put(root, "", false);

        assertSame(registryException, assertThrows(RegistryException.class, () -> new RegistryClient(registry)));
    }

    private void assertStableRegistration(RegistryNodeType type) {
        Registry registry = mock(Registry.class);
        when(registry.exists(anyString())).thenReturn(true);
        when(registry.children(type.getRegistryPath())).thenReturn(Collections.singletonList("localhost:1234"));
        when(registry.get(type.getRegistryPath() + "/localhost:1234"))
                .thenReturn(registration());
        Server server = new RegistryClient(registry).getServerList(type).get(0);
        assertEquals("localhost", server.getHost());
        assertEquals(1234, server.getPort());
        assertEquals(10, server.getId());
        assertEquals(100, server.getCreateTime().getTime());
        assertNull(server.getLastHeartbeatTime());
    }

    private String registration() {
        ServerIdentity identity = new ServerIdentity();
        identity.setHost("localhost");
        identity.setPort(1234);
        identity.setProcessId(10);
        identity.setStartupTime(100);
        return JSONUtils.toJsonString(identity);
    }
}
