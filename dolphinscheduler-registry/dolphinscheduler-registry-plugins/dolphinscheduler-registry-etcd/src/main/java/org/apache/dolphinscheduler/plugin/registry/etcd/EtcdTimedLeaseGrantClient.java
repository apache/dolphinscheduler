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

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import net.jodah.failsafe.Failsafe;
import net.jodah.failsafe.FailsafeExecutor;
import net.jodah.failsafe.RetryPolicy;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.common.util.concurrent.MoreExecutors;

import io.etcd.jetcd.ClientBuilder;
import io.etcd.jetcd.Util;
import io.etcd.jetcd.api.LeaseGrantRequest;
import io.etcd.jetcd.api.LeaseGrpc;
import io.etcd.jetcd.api.LeaseRevokeRequest;
import io.etcd.jetcd.auth.AuthInterceptor;
import io.etcd.jetcd.common.exception.ErrorCode;
import io.etcd.jetcd.common.exception.EtcdException;
import io.etcd.jetcd.resolver.IPNameResolver;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.Context;
import io.grpc.Deadline;
import io.grpc.ManagedChannel;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.netty.NettyChannelBuilder;
import io.netty.channel.ChannelOption;

@Slf4j
final class EtcdTimedLeaseGrantClient implements AutoCloseable {

    private static final Context.Key<Deadline> LEASE_DEADLINE = Context.key("etcd-lease-deadline");
    private static final String LEASE_ALREADY_EXISTS = "etcdserver: lease already exists";
    private static final long REVOKE_TIMEOUT_SECONDS = 1;

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final ManagedChannel channel;
    private final LeaseGrpc.LeaseFutureStub stub;
    private final FailsafeExecutor<Object> retry;

    EtcdTimedLeaseGrantClient(ClientBuilder config) {
        RetryPolicy<Object> retryPolicy = new RetryPolicy<>()
                .handleIf(EtcdTimedLeaseGrantClient::isRetryable)
                .withBackoff(config.retryDelay(), config.retryMaxDelay(), config.retryChronoUnit());
        if (config.retryMaxDuration() != null) {
            retryPolicy = retryPolicy.withMaxDuration(config.retryMaxDuration());
        }
        retry = Failsafe.with(retryPolicy).with(executor);

        String endpoints = config.endpoints().stream()
                .map(endpoint -> endpoint.getHost() + ":" + endpoint.getPort())
                .collect(Collectors.joining(","));
        String authority = config.authority();
        NettyChannelBuilder channelBuilder = NettyChannelBuilder.forTarget(
                IPNameResolver.SCHEME + "://" + (authority == null ? "" : authority) + "/" + endpoints);
        if (authority != null) {
            channelBuilder.overrideAuthority(authority);
        }
        if (config.sslContext() == null) {
            channelBuilder.usePlaintext();
        } else {
            channelBuilder.sslContext(config.sslContext());
        }
        if (config.connectTimeout() != null) {
            channelBuilder.withOption(ChannelOption.CONNECT_TIMEOUT_MILLIS,
                    (int) config.connectTimeout().toMillis());
        }
        if (config.loadBalancerPolicy() != null) {
            channelBuilder.defaultLoadBalancingPolicy(config.loadBalancerPolicy());
        }
        // Authenticate calls made by jetcd's interceptor use the same deadline as the lease request.
        channel = channelBuilder.intercept(new ClientInterceptor() {

            @Override
            public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(MethodDescriptor<ReqT, RespT> method,
                                                                       CallOptions options,
                                                                       Channel next) {
                Deadline deadline = LEASE_DEADLINE.get();
                return next.newCall(method,
                        deadline != null && options.getDeadline() == null ? options.withDeadline(deadline) : options);
            }
        }, new AuthInterceptor(config)).build();
        LeaseGrpc.LeaseFutureStub grantStub = LeaseGrpc.newFutureStub(channel);
        stub = config.waitForReady() ? grantStub.withWaitForReady() : grantStub;
    }

    CompletableFuture<Long> grant(long ttl, Deadline deadline) {
        long leaseId = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        LeaseGrantRequest request = LeaseGrantRequest.newBuilder().setID(leaseId).setTTL(ttl).build();
        AtomicBoolean possiblyCommitted = new AtomicBoolean();
        return execute(deadline, () -> toCompletableFuture(stub.withDeadline(deadline).leaseGrant(request))
                .handle((response, failure) -> {
                    if (failure == null) {
                        return response.getID();
                    }
                    Status status = Status.fromThrowable(failure);
                    if (possiblyCommitted.get() && status.getCode() == Status.Code.FAILED_PRECONDITION
                            && LEASE_ALREADY_EXISTS.equals(status.getDescription())) {
                        // etcd confirms that the lease from an earlier attempt already exists.
                        return leaseId;
                    }
                    if (status.getCode() == Status.Code.UNAVAILABLE
                            || status.getCode() == Status.Code.DEADLINE_EXCEEDED
                            || status.getCode() == Status.Code.CANCELLED) {
                        possiblyCommitted.set(true);
                    }
                    throw new CompletionException(failure);
                })).whenComplete((response, failure) -> {
                    // All grant attempts have ended. Clean up the known ID even if no grant response arrived.
                    if (failure != null && possiblyCommitted.get()) {
                        revoke(leaseId);
                    }
                });
    }

    void revoke(long leaseId) {
        Deadline deadline = Deadline.after(REVOKE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        LeaseRevokeRequest request = LeaseRevokeRequest.newBuilder().setID(leaseId).build();
        execute(deadline, () -> toCompletableFuture(stub.withDeadline(deadline).leaseRevoke(request)))
                .whenComplete((response, failure) -> {
                    if (failure != null && Status.fromThrowable(failure).getCode() != Status.Code.NOT_FOUND) {
                        log.warn("Failed to revoke lease after unsuccessful lock acquisition: {}", leaseId, failure);
                    }
                });
    }

    private <T> CompletableFuture<T> execute(Deadline deadline, Supplier<CompletableFuture<T>> attempt) {
        return retry.getStageAsync(() -> {
            if (deadline.isExpired()) {
                throw Status.DEADLINE_EXCEEDED.asRuntimeException();
            }
            // Reattach the original deadline on every attempt, including retries scheduled on other threads.
            return Context.current().withValue(LEASE_DEADLINE, deadline).call(attempt::get);
        });
    }

    private static boolean isRetryable(Throwable failure) {
        if (Util.isRetryable(failure)) {
            return true;
        }
        // jetcd translates Authenticate errors without preserving the original gRPC status as a cause.
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof EtcdException && ((EtcdException) cause).getErrorCode() == ErrorCode.UNAVAILABLE) {
                return true;
            }
        }
        return false;
    }

    private static <T> CompletableFuture<T> toCompletableFuture(ListenableFuture<T> future) {
        CompletableFuture<T> response = new CompletableFuture<>();
        Futures.addCallback(future, new FutureCallback<T>() {

            @Override
            public void onSuccess(T value) {
                response.complete(value);
            }

            @Override
            public void onFailure(Throwable failure) {
                response.completeExceptionally(failure);
            }
        }, MoreExecutors.directExecutor());
        return response;
    }

    @Override
    public void close() {
        channel.shutdownNow();
        executor.shutdownNow();
    }
}
