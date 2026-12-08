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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.etcd.jetcd.ByteSequence;
import io.etcd.jetcd.Client;
import io.etcd.jetcd.api.AuthGrpc;
import io.etcd.jetcd.api.AuthenticateRequest;
import io.etcd.jetcd.api.AuthenticateResponse;
import io.etcd.jetcd.api.LeaseGrantRequest;
import io.etcd.jetcd.api.LeaseGrantResponse;
import io.etcd.jetcd.api.LeaseGrpc;
import io.etcd.jetcd.api.LeaseRevokeRequest;
import io.etcd.jetcd.api.LeaseRevokeResponse;
import io.etcd.jetcd.api.lock.LockGrpc;
import io.etcd.jetcd.api.lock.LockRequest;
import io.etcd.jetcd.api.lock.LockResponse;
import io.grpc.Context;
import io.grpc.Deadline;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;

@Timeout(8)
class EtcdRegistryLeaseGrantTest {

    @Test
    void retriesAuthenticationWithinTheOriginalDeadline() throws Exception {
        CompletableFuture<Long> firstDeadline = new CompletableFuture<>();
        CompletableFuture<Long> retryDeadline = new CompletableFuture<>();
        AtomicInteger grants = new AtomicInteger();
        Server server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(new AuthGrpc.AuthImplBase() {

                    @Override
                    public void authenticate(AuthenticateRequest request,
                                             StreamObserver<AuthenticateResponse> observer) {
                        long deadline = System.nanoTime()
                                + Context.current().getDeadline().timeRemaining(TimeUnit.NANOSECONDS);
                        if (firstDeadline.complete(deadline)) {
                            observer.onError(Status.UNAVAILABLE.asRuntimeException());
                        } else {
                            retryDeadline.complete(deadline);
                            observer.onNext(AuthenticateResponse.newBuilder().setToken("test-token").build());
                            observer.onCompleted();
                        }
                    }
                }).addService(new LeaseGrpc.LeaseImplBase() {

                    @Override
                    public void leaseGrant(LeaseGrantRequest request, StreamObserver<LeaseGrantResponse> observer) {
                        grants.incrementAndGet();
                        observer.onNext(LeaseGrantResponse.newBuilder().setID(request.getID()).build());
                        observer.onCompleted();
                    }
                }).build().start();
        try (
                EtcdTimedLeaseGrantClient client = new EtcdTimedLeaseGrantClient(Client.builder()
                        .endpoints("http://127.0.0.1:" + server.getPort())
                        .user(ByteSequence.from("test-user", StandardCharsets.UTF_8))
                        .password(ByteSequence.from("test-password", StandardCharsets.UTF_8)))) {
            long id = client.grant(30, Deadline.after(3, TimeUnit.SECONDS)).get(4, TimeUnit.SECONDS);
            assertTrue(id > 0);
            assertEquals(1, grants.get());
            assertTrue(Math.abs(firstDeadline.get() - retryDeadline.get()) < TimeUnit.MILLISECONDS.toNanos(100));
        } finally {
            server.shutdownNow();
        }
    }

    @ParameterizedTest
    @EnumSource(value = Status.Code.class, names = {"UNAVAILABLE", "DEADLINE_EXCEEDED"})
    void revokesTheCommittedLeaseAfterItsGrantResponseIsLost(Status.Code grantFailure) throws Exception {
        Set<Long> leases = ConcurrentHashMap.newKeySet();
        AtomicInteger allocatedIds = new AtomicInteger(100);
        AtomicInteger lockRequests = new AtomicInteger();
        CompletableFuture<StreamObserver<LeaseGrantResponse>> lostGrant = new CompletableFuture<>();
        CompletableFuture<Long> firstId = new CompletableFuture<>();
        CompletableFuture<Long> retryId = new CompletableFuture<>();
        CompletableFuture<Long> revokedId = new CompletableFuture<>();
        CompletableFuture<Long> revokeBudgetMillis = new CompletableFuture<>();
        Server server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(new LeaseGrpc.LeaseImplBase() {

                    @Override
                    public void leaseGrant(LeaseGrantRequest request, StreamObserver<LeaseGrantResponse> observer) {
                        if (request.getTTL() == 1) {
                            observer.onNext(LeaseGrantResponse.getDefaultInstance());
                            observer.onCompleted();
                            return;
                        }
                        long id = request.getID() == 0 ? allocatedIds.incrementAndGet() : request.getID();
                        boolean created = leases.add(id);
                        if (firstId.complete(id)) {
                            lostGrant.complete(observer);
                            return;
                        }
                        retryId.complete(id);
                        if (!created) {
                            observer.onError(Status.FAILED_PRECONDITION
                                    .withDescription("etcdserver: lease already exists").asRuntimeException());
                            return;
                        }
                        observer.onNext(LeaseGrantResponse.newBuilder().setID(id).build());
                        observer.onCompleted();
                    }

                    @Override
                    public void leaseRevoke(LeaseRevokeRequest request, StreamObserver<LeaseRevokeResponse> observer) {
                        leases.remove(request.getID());
                        Deadline deadline = Context.current().getDeadline();
                        revokeBudgetMillis.complete(deadline == null ? Long.MAX_VALUE
                                : deadline.timeRemaining(TimeUnit.MILLISECONDS));
                        observer.onNext(LeaseRevokeResponse.getDefaultInstance());
                        observer.onCompleted();
                        revokedId.complete(request.getID());
                    }
                }).addService(new LockGrpc.LockImplBase() {

                    @Override
                    public void lock(LockRequest request, StreamObserver<LockResponse> observer) {
                        lockRequests.incrementAndGet();
                        observer.onError(Status.INTERNAL.asRuntimeException());
                    }
                }).build().start();
        try {
            EtcdRegistryProperties properties = new EtcdRegistryProperties();
            properties.setEndpoints("http://127.0.0.1:" + server.getPort());
            try (EtcdRegistry registry = new EtcdRegistry(properties)) {
                assertTimeoutPreemptively(Duration.ofMillis(1_600),
                        () -> assertFalse(registry.acquireLock("/lost-grant", 1_000)));
                if (grantFailure == Status.Code.UNAVAILABLE) {
                    lostGrant.get(3, TimeUnit.SECONDS).onError(Status.UNAVAILABLE.asRuntimeException());
                }
                // In the deadline case the server never replies and gRPC expires the committed grant.

                long revoked = revokedId.get(3, TimeUnit.SECONDS);
                if (grantFailure == Status.Code.UNAVAILABLE) {
                    assertEquals(firstId.get(), retryId.get());
                } else {
                    assertFalse(retryId.isDone());
                }
                assertEquals(firstId.get().longValue(), revoked);
                assertTrue(leases.isEmpty());
                assertEquals(0, lockRequests.get());
                long budget = revokeBudgetMillis.get();
                assertTrue(budget > 0 && budget <= 1_100, "LeaseRevoke must have its own bounded deadline");
            }
        } finally {
            server.shutdownNow();
        }
    }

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
        CompletableFuture<Long> grantedLease = new CompletableFuture<>();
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
                        grantedLease.complete(request.getID());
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
                long leaseId = grantedLease.get();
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
