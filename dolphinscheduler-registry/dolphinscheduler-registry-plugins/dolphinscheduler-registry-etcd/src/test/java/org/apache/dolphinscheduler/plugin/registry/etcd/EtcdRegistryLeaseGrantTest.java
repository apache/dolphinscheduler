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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import io.etcd.jetcd.api.LeaseGrantRequest;
import io.etcd.jetcd.api.LeaseGrantResponse;
import io.etcd.jetcd.api.LeaseGrpc;
import io.etcd.jetcd.api.LeaseRevokeRequest;
import io.etcd.jetcd.api.LeaseRevokeResponse;
import io.etcd.jetcd.api.lock.LockGrpc;
import io.etcd.jetcd.api.lock.LockRequest;
import io.etcd.jetcd.api.lock.LockResponse;
import io.grpc.Context;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;

@Timeout(8)
class EtcdRegistryLeaseGrantTest {

    @Test
    void grantRetryUsesTheOriginalCleanupDeadline() throws Exception {
        long timeoutMillis = 1_000;
        CompletableFuture<Long> firstDeadline = new CompletableFuture<>();
        CompletableFuture<Long> retryDeadline = new CompletableFuture<>();
        ScheduledExecutorService replies = Executors.newSingleThreadScheduledExecutor();
        Server server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(new LeaseGrpc.LeaseImplBase() {

                    @Override
                    public void leaseGrant(LeaseGrantRequest request, StreamObserver<LeaseGrantResponse> observer) {
                        if (request.getTTL() == 1) {
                            // The registry also probes connectivity with a one-second lease.
                            observer.onNext(LeaseGrantResponse.getDefaultInstance());
                            observer.onCompleted();
                            return;
                        }
                        long deadline = System.nanoTime()
                                + Context.current().getDeadline().timeRemaining(TimeUnit.NANOSECONDS);
                        if (firstDeadline.complete(deadline)) {
                            replies.schedule(() -> observer.onError(Status.UNAVAILABLE.asRuntimeException()),
                                    650, TimeUnit.MILLISECONDS);
                        } else {
                            retryDeadline.complete(deadline);
                        }
                    }
                }).build();
        try {
            server.start();
            EtcdRegistryProperties properties = new EtcdRegistryProperties();
            properties.setEndpoints("http://127.0.0.1:" + server.getPort());
            try (EtcdRegistry registry = new EtcdRegistry(properties)) {
                assertTimeoutPreemptively(Duration.ofMillis(1_600),
                        () -> assertFalse(registry.acquireLock("/grant-retry", timeoutMillis)));

                long initial = firstDeadline.get(3, TimeUnit.SECONDS);
                long retry = retryDeadline.get(3, TimeUnit.SECONDS);
                // The server reconstructs each deadline from the remaining budget sent over the wire.
                assertTrue(Math.abs(retry - initial) < TimeUnit.MILLISECONDS.toNanos(100),
                        "The retry must share the original cleanup deadline");
            }
        } finally {
            replies.shutdownNow();
            server.shutdownNow();
        }
    }

    @Test
    void aGrantResponseAfterTheAcquisitionDeadlineStillRevokesTheLease() throws Exception {
        long timeoutMillis = 1_000;
        long leaseId = 123;
        CompletableFuture<ServerCallStreamObserver<LeaseGrantResponse>> delayedGrant = new CompletableFuture<>();
        CompletableFuture<Long> revokedLease = new CompletableFuture<>();
        AtomicInteger lockRequests = new AtomicInteger();
        ScheduledExecutorService replyTimer = Executors.newSingleThreadScheduledExecutor();
        Server server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(new LeaseGrpc.LeaseImplBase() {

                    @Override
                    public void leaseGrant(LeaseGrantRequest request, StreamObserver<LeaseGrantResponse> observer) {
                        if (request.getTTL() == 1) {
                            observer.onNext(LeaseGrantResponse.getDefaultInstance());
                            observer.onCompleted();
                            return;
                        }
                        // Delay beyond a transport deadline of timeoutMillis, measured from request arrival.
                        replyTimer.schedule(
                                () -> delayedGrant.complete((ServerCallStreamObserver<LeaseGrantResponse>) observer),
                                timeoutMillis + 100, TimeUnit.MILLISECONDS);
                    }

                    @Override
                    public void leaseRevoke(LeaseRevokeRequest request, StreamObserver<LeaseRevokeResponse> observer) {
                        observer.onNext(LeaseRevokeResponse.getDefaultInstance());
                        observer.onCompleted();
                        revokedLease.complete(request.getID());
                    }
                })
                .addService(new LockGrpc.LockImplBase() {

                    @Override
                    public void lock(LockRequest request, StreamObserver<LockResponse> observer) {
                        lockRequests.incrementAndGet();
                        observer.onError(Status.FAILED_PRECONDITION.asRuntimeException());
                    }
                }).build();
        try {
            server.start();
            EtcdRegistryProperties properties = new EtcdRegistryProperties();
            properties.setEndpoints("http://127.0.0.1:" + server.getPort());
            try (EtcdRegistry registry = new EtcdRegistry(properties)) {
                // A reply is only sent after the caller returns.
                assertTimeoutPreemptively(Duration.ofMillis(1_600),
                        () -> assertFalse(registry.acquireLock("/late-grant", timeoutMillis)));

                ServerCallStreamObserver<LeaseGrantResponse> grant = delayedGrant.get(3, TimeUnit.SECONDS);
                assertFalse(grant.isCancelled(), "The grant RPC must remain open for the late response");
                grant.onNext(LeaseGrantResponse.newBuilder().setID(leaseId).build());
                grant.onCompleted();

                assertEquals(leaseId, revokedLease.get(3, TimeUnit.SECONDS).longValue());
                assertEquals(0, lockRequests.get());
            }
        } finally {
            replyTimer.shutdownNow();
            server.shutdownNow();
        }
    }
}
