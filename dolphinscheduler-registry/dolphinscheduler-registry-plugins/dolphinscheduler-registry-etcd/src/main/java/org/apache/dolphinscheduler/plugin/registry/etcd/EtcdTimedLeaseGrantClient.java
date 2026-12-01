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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

import net.jodah.failsafe.Failsafe;
import net.jodah.failsafe.FailsafeExecutor;
import net.jodah.failsafe.RetryPolicy;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.MoreExecutors;

import io.etcd.jetcd.ClientBuilder;
import io.etcd.jetcd.Util;
import io.etcd.jetcd.api.LeaseGrantRequest;
import io.etcd.jetcd.api.LeaseGrpc;
import io.etcd.jetcd.auth.AuthInterceptor;
import io.etcd.jetcd.lease.LeaseGrantResponse;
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

final class EtcdTimedLeaseGrantClient implements AutoCloseable {

    private static final Context.Key<Deadline> GRANT_DEADLINE = Context.key("etcd-lease-grant-deadline");

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final ManagedChannel channel;
    private final LeaseGrpc.LeaseFutureStub stub;
    private final FailsafeExecutor<LeaseGrantResponse> retry;

    EtcdTimedLeaseGrantClient(ClientBuilder config) {
        RetryPolicy<LeaseGrantResponse> retryPolicy = new RetryPolicy<LeaseGrantResponse>()
                .handleIf(Util::isRetryable)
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
        // Authenticate calls made by jetcd's interceptor use the same deadline as the grant.
        channel = channelBuilder.intercept(new ClientInterceptor() {

            @Override
            public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(MethodDescriptor<ReqT, RespT> method,
                                                                       CallOptions options,
                                                                       Channel next) {
                Deadline deadline = GRANT_DEADLINE.get();
                return next.newCall(method,
                        deadline != null && options.getDeadline() == null ? options.withDeadline(deadline) : options);
            }
        }, new AuthInterceptor(config)).build();
        LeaseGrpc.LeaseFutureStub grantStub = LeaseGrpc.newFutureStub(channel);
        stub = config.waitForReady() ? grantStub.withWaitForReady() : grantStub;
    }

    CompletableFuture<LeaseGrantResponse> grant(long ttl, Deadline deadline) {
        LeaseGrantRequest request = LeaseGrantRequest.newBuilder().setTTL(ttl).build();
        return retry.getStageAsync(() -> {
            if (deadline.isExpired()) {
                throw Status.DEADLINE_EXCEEDED.asRuntimeException();
            }
            // Reattach the original deadline on every attempt, including retries scheduled on other threads.
            return Context.current().withValue(GRANT_DEADLINE, deadline).call(() -> {
                CompletableFuture<LeaseGrantResponse> response = new CompletableFuture<>();
                Futures.addCallback(stub.withDeadline(deadline).leaseGrant(request),
                        new FutureCallback<io.etcd.jetcd.api.LeaseGrantResponse>() {

                            @Override
                            public void onSuccess(io.etcd.jetcd.api.LeaseGrantResponse value) {
                                response.complete(new LeaseGrantResponse(value));
                            }

                            @Override
                            public void onFailure(Throwable failure) {
                                response.completeExceptionally(failure);
                            }
                        }, MoreExecutors.directExecutor());
                return response;
            });
        });
    }

    @Override
    public void close() {
        channel.shutdownNow();
        executor.shutdownNow();
    }
}
