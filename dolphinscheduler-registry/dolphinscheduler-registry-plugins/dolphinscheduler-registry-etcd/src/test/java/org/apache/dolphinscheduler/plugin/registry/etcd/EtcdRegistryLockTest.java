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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.registry.api.RegistryException;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.util.ReflectionTestUtils;

import io.etcd.jetcd.ByteSequence;
import io.etcd.jetcd.Client;
import io.etcd.jetcd.Lease;
import io.etcd.jetcd.Lock;
import io.etcd.jetcd.api.lock.LockGrpc;
import io.etcd.jetcd.api.lock.LockRequest;
import io.etcd.jetcd.lease.LeaseGrantResponse;
import io.etcd.jetcd.lease.LeaseRevokeResponse;
import io.etcd.jetcd.lock.LockResponse;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;

@Timeout(5)
class EtcdRegistryLockTest {

    private static final long LEASE_ID = 123;

    private final String key = "/lock-" + UUID.randomUUID();
    private final Client client = mock(Client.class);
    private final Lease lease = mock(Lease.class);
    private final Lock lock = mock(Lock.class);
    private final EtcdLockRequestCancellation lockRequestCancellation = new EtcdLockRequestCancellation();
    private final Channel channel = mock(Channel.class);
    @SuppressWarnings("unchecked")
    private final ClientCall<LockRequest, io.etcd.jetcd.api.lock.LockResponse> call = mock(ClientCall.class);
    private final EtcdRegistry registry = mock(EtcdRegistry.class, CALLS_REAL_METHODS);
    private final CompletableFuture<LockResponse> request = new CompletableFuture<>();
    private final CompletableFuture<LeaseRevokeResponse> revocation = new CompletableFuture<>();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(registry, "client", client);
        ReflectionTestUtils.setField(registry, "etcdRegistryProperties", new EtcdRegistryProperties());
        ReflectionTestUtils.setField(registry, "lockRequestCancellation", lockRequestCancellation);
        when(client.getLeaseClient()).thenReturn(lease);
        when(client.getLockClient()).thenReturn(lock);
        LeaseGrantResponse grant = mock(LeaseGrantResponse.class);
        when(grant.getID()).thenReturn(LEASE_ID);
        when(lease.grant(anyLong())).thenReturn(CompletableFuture.completedFuture(grant));
        when(channel.newCall(LockGrpc.getLockMethod(), CallOptions.DEFAULT)).thenReturn(call);
        when(lock.lock(any(ByteSequence.class), eq(LEASE_ID))).thenAnswer(invocation -> {
            sendLockRequest();
            return request;
        });
        // An unresponsive cleanup RPC must not keep the caller waiting.
        when(lease.revoke(LEASE_ID)).thenReturn(revocation);
    }

    @AfterEach
    void tearDown() {
        registry.releaseLock(key);
    }

    @Test
    void timeoutCancelsRequestAndRevokesLeaseWithoutWaiting() {
        assertFalse(registry.acquireLock(key, 1));

        verify(call).cancel(anyString(), isNull());
        verify(lease).revoke(LEASE_ID);
        assertFalse(revocation.isDone());
    }

    @Test
    void timeoutBeforeRpcDispatchCancelsTheLateCall() {
        when(lock.lock(any(ByteSequence.class), eq(LEASE_ID))).thenReturn(request);
        assertFalse(registry.acquireLock(key, 1));

        sendLockRequest();

        verify(call, never()).sendMessage(any());
        verify(call, never()).halfClose();
        verify(call).cancel(anyString(), isNull());
    }

    @Test
    void acquisitionRacingWithTimeoutStillRevokesLease() {
        CompletableFuture<LockResponse> lateRequest = new CompletableFuture<LockResponse>() {

            @Override
            public LockResponse get(long timeout, TimeUnit unit) throws TimeoutException {
                complete(mock(LockResponse.class));
                throw new TimeoutException("Acquisition completed after the caller timed out");
            }
        };
        when(lock.lock(any(ByteSequence.class), eq(LEASE_ID))).thenReturn(lateRequest);

        assertFalse(registry.acquireLock(key, 1));

        assertTrue(lateRequest.isDone());
        verify(lease).revoke(LEASE_ID);
    }

    @Test
    void interruptionPreservesInterruptAndCleansUpLease() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(RegistryException.class, () -> registry.acquireLock(key, 1_000));
            assertTrue(Thread.currentThread().isInterrupted());
            verify(call).cancel(anyString(), isNull());
            verify(lease).revoke(LEASE_ID);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void failedRequestRevokesLease() {
        request.completeExceptionally(new IllegalStateException("Lock request failed"));

        assertThrows(RegistryException.class, () -> registry.acquireLock(key, 1_000));

        verify(lease).revoke(LEASE_ID);
    }

    @Test
    void failedGrantDoesNotRevokeAnUnknownLease() {
        CompletableFuture<LeaseGrantResponse> grant = new CompletableFuture<>();
        grant.completeExceptionally(new IllegalStateException("Lease grant failed"));
        when(lease.grant(anyLong())).thenReturn(grant);

        assertThrows(RegistryException.class, () -> registry.acquireLock(key, 1_000));

        verify(lease, never()).revoke(anyLong());
        verify(lock, never()).lock(any(ByteSequence.class), anyLong());
    }

    @Test
    void cleanupSubmissionFailurePreservesTimeoutResult() {
        when(lease.revoke(LEASE_ID)).thenThrow(new IllegalStateException("Client is closed"));

        assertFalse(registry.acquireLock(key, 1));

        verify(call).cancel(anyString(), isNull());
    }

    @Test
    void successfulAcquisitionKeepsLeaseUntilFinalReentrantRelease() {
        request.complete(mock(LockResponse.class));

        assertTrue(registry.acquireLock(key, 1_000));
        assertTrue(registry.acquireLock(key, 1_000));
        verify(lock).lock(any(ByteSequence.class), eq(LEASE_ID));
        verify(lease).keepAlive(eq(LEASE_ID), any());
        verify(lease, never()).revoke(LEASE_ID);

        registry.releaseLock(key);
        verify(lease, never()).revoke(LEASE_ID);
        registry.releaseLock(key);
        verify(lease, times(1)).revoke(LEASE_ID);
    }

    private void sendLockRequest() {
        ClientCall<LockRequest, io.etcd.jetcd.api.lock.LockResponse> intercepted =
                lockRequestCancellation.interceptCall(LockGrpc.getLockMethod(), CallOptions.DEFAULT, channel);
        intercepted.sendMessage(LockRequest.newBuilder().setLease(LEASE_ID).build());
        intercepted.halfClose();
    }
}
