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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import io.fabric8.kubernetes.client.KubernetesClient;

public class K8sUtilsTest {

    @AfterEach
    public void tearDown() {
        K8sUtils.clearClientCacheForTest();
    }

    @Test
    public void testSameConfigSharesClientUntilLastRelease() {
        KubernetesClient client = mock(KubernetesClient.class);
        K8sUtils.setClientFactoryForTest(yaml -> client);
        K8sUtils first = new K8sUtils();
        K8sUtils second = new K8sUtils();
        first.buildClient("kubeconfig-a");
        second.buildClient("kubeconfig-a");

        assertSame(client, first.getClientForTest());
        assertSame(client, second.getClientForTest());
        assertFalse(K8sUtils.cacheKeyedByRawConfig("kubeconfig-a"));
        assertEquals(1, K8sUtils.cacheSize());

        first.release();
        verify(client, never()).close();
        second.release();
        verify(client, times(1)).close();
        second.release();
        verify(client, times(1)).close();
    }

    @Test
    public void testDifferentConfigDoesNotShareClient() {
        KubernetesClient firstClient = mock(KubernetesClient.class);
        KubernetesClient secondClient = mock(KubernetesClient.class);
        K8sUtils.setClientFactoryForTest(yaml -> "a".equals(yaml) ? firstClient : secondClient);
        K8sUtils first = new K8sUtils();
        K8sUtils second = new K8sUtils();
        first.buildClient("a");
        second.buildClient("b");

        assertSame(firstClient, first.getClientForTest());
        assertSame(secondClient, second.getClientForTest());
        assertEquals(2, K8sUtils.cacheSize());

        first.release();
        verify(firstClient).close();
        verify(secondClient, never()).close();
        second.release();
        verify(secondClient).close();
    }

    @Test
    public void testReleaseThenBuildCreatesNewClient() {
        AtomicInteger created = new AtomicInteger();
        KubernetesClient firstClient = mock(KubernetesClient.class);
        KubernetesClient secondClient = mock(KubernetesClient.class);
        K8sUtils.setClientFactoryForTest(yaml -> created.getAndIncrement() == 0 ? firstClient : secondClient);

        K8sUtils first = new K8sUtils();
        first.buildClient("kubeconfig-a");
        first.release();
        verify(firstClient).close();

        K8sUtils second = new K8sUtils();
        second.buildClient("kubeconfig-a");
        assertNotSame(firstClient, second.getClientForTest());
        assertSame(secondClient, second.getClientForTest());
        second.release();
        verify(secondClient).close();
    }

    @Test
    public void testReleaseWithoutClientIsNoop() {
        new K8sUtils().release();
        assertEquals(0, K8sUtils.cacheSize());
    }

    @Test
    public void testReleaseDuringStopDoesNotCloseUntilStopFinishes() {
        KubernetesClient client = mock(KubernetesClient.class);
        K8sUtils.setClientFactoryForTest(yaml -> client);
        K8sUtils utils = new K8sUtils();
        utils.buildClient("kubeconfig-a");
        utils.retainClient("kubeconfig-a");

        utils.release();
        verify(client, never()).close();
        assertSame(client, utils.getClientForTest());

        utils.releaseRetainedClient();
        verify(client, times(1)).close();
    }

    @Test
    public void testStopAfterReleaseOpensANewClient() {
        AtomicInteger created = new AtomicInteger();
        KubernetesClient firstClient = mock(KubernetesClient.class);
        KubernetesClient secondClient = mock(KubernetesClient.class);
        K8sUtils.setClientFactoryForTest(yaml -> created.getAndIncrement() == 0 ? firstClient : secondClient);

        K8sUtils utils = new K8sUtils();
        utils.buildClient("kubeconfig-a");
        utils.release();
        verify(firstClient).close();

        utils.retainClient("kubeconfig-a");
        assertSame(secondClient, utils.getClientForTest());
        utils.releaseRetainedClient();
        verify(secondClient).close();
    }

    @Test
    public void testRetainedStopDoesNotCloseAClientAnotherTaskStillHolds() {
        KubernetesClient client = mock(KubernetesClient.class);
        K8sUtils.setClientFactoryForTest(yaml -> client);
        K8sUtils first = new K8sUtils();
        K8sUtils second = new K8sUtils();
        first.buildClient("kubeconfig-a");
        second.buildClient("kubeconfig-a");

        first.retainClient("kubeconfig-a");
        first.release();
        first.releaseRetainedClient();
        verify(client, never()).close();
        assertSame(client, second.getClientForTest());

        second.release();
        verify(client, times(1)).close();
    }
}
