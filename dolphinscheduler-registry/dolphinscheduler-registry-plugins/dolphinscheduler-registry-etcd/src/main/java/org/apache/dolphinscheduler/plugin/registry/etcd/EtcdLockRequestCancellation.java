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

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import io.etcd.jetcd.ByteSequence;
import io.etcd.jetcd.Lock;
import io.etcd.jetcd.api.lock.LockGrpc;
import io.etcd.jetcd.api.lock.LockRequest;
import io.etcd.jetcd.lock.LockResponse;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ForwardingClientCall.SimpleForwardingClientCall;
import io.grpc.MethodDescriptor;

final class EtcdLockRequestCancellation implements ClientInterceptor {

    private final Map<Long, CompletableFuture<Void>> cancellations = new ConcurrentHashMap<>();

    CompletableFuture<LockResponse> lock(Lock client, ByteSequence key, long leaseId,
                                         CompletableFuture<Void> cancellation) {
        cancellations.put(leaseId, cancellation);
        try {
            // Keep the signal registered until jetcd finishes, including any retry queued at timeout.
            CompletableFuture<LockResponse> request = client.lock(key, leaseId);
            request.whenComplete((response, failure) -> cancellations.remove(leaseId));
            return request;
        } catch (RuntimeException e) {
            cancellations.remove(leaseId);
            throw e;
        }
    }

    @Override
    public <ReqT, RespT> ClientCall<ReqT, RespT> interceptCall(MethodDescriptor<ReqT, RespT> method,
                                                               CallOptions options,
                                                               Channel next) {
        ClientCall<ReqT, RespT> call = next.newCall(method, options);
        if (!LockGrpc.getLockMethod().getFullMethodName().equals(method.getFullMethodName())) {
            return call;
        }
        return new SimpleForwardingClientCall<ReqT, RespT>(call) {

            private CompletableFuture<Void> cancellation;

            @Override
            public void sendMessage(ReqT message) {
                cancellation = cancellations.get(((LockRequest) message).getLease());
                if (cancellation == null || !cancellation.isDone()) {
                    super.sendMessage(message);
                }
            }

            @Override
            public void halfClose() {
                if (cancellation == null || !cancellation.isDone()) {
                    super.halfClose();
                }
                if (cancellation != null) {
                    // gRPC's unary helper calls halfClose after sendMessage. Cancel only after
                    // forwarding or skipping halfClose, so it cannot invoke either on a cancelled call.
                    cancellation.thenRun(() -> cancel("Timed lock acquisition ended", null));
                }
            }
        };
    }
}
