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

package org.apache.dolphinscheduler.extract.base.future;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.apache.dolphinscheduler.extract.base.IRpcResponse;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class ResponseFutureTest {

    @Test
    void timeoutRemovesFutureFromStaticTable() throws Exception {
        ResponseFuture future = new ResponseFuture(2026122001L, 20L);

        assertNull(future.waitResponse());
        assertNull(ResponseFuture.getFuture(2026122001L));
    }

    @Test
    void normalResponseIsReturnedAndRemovedFromStaticTable() throws Exception {
        ResponseFuture future = new ResponseFuture(2026122002L, 1000L);
        IRpcResponse response = mock(IRpcResponse.class);

        future.putResponse(response);

        assertSame(response, future.waitResponse());
        assertNull(ResponseFuture.getFuture(2026122002L));
    }

    @Test
    void interruptedWaitRemovesFutureFromStaticTable() throws Exception {
        ResponseFuture future = new ResponseFuture(2026122003L, 10000L);
        AtomicBoolean interrupted = new AtomicBoolean(false);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread waiter = new Thread(() -> {
            try {
                future.waitResponse();
            } catch (InterruptedException e) {
                interrupted.set(true);
                Thread.currentThread().interrupt();
            } catch (Throwable throwable) {
                failure.set(throwable);
            }
        });
        waiter.start();
        waiter.interrupt();
        waiter.join(5000L);

        assertFalse(waiter.isAlive(), "waiter thread should finish");
        assertNull(failure.get(), "unexpected waiter failure: " + failure.get());
        assertTrue(interrupted.get(), "waiter should receive InterruptedException");
        assertNull(ResponseFuture.getFuture(2026122003L));
    }

    @Test
    void lateResponseAfterTimeoutDoesNotReinsertFuture() throws Exception {
        ResponseFuture future = new ResponseFuture(2026122004L, 20L);

        assertNull(future.waitResponse());
        future.putResponse(mock(IRpcResponse.class));

        assertNull(ResponseFuture.getFuture(2026122004L));
    }
}
