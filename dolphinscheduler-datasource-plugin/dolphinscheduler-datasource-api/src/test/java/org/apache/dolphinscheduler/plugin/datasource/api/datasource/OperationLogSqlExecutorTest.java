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

package org.apache.dolphinscheduler.plugin.datasource.api.datasource;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;

class OperationLogSqlExecutorTest {

    @Test
    void retriesUntilHandleIsReadyAndDrainsRemainingBatches() throws Exception {
        CountDownLatch early = new CountDownLatch(1);
        AtomicInteger batches = new AtomicInteger();
        AtomicReference<String> context = new AtomicReference<>();
        OperationLogSqlExecutor executor = new OperationLogSqlExecutor() {

            @Override
            protected List<String> fetchLogs(PreparedStatement statement, int limit) throws SQLException {
                switch (batches.incrementAndGet()) {
                    case 1:
                        throw new SQLException("no handle yet");
                    case 2:
                        return Collections.emptyList();
                    case 3:
                        context.set(MDC.get("task"));
                        early.countDown();
                        return Collections.singletonList("early");
                    case 4:
                        return Collections.singletonList("final");
                    default:
                        return Collections.emptyList();
                }
            }
        };
        PreparedStatement statement = Mockito.mock(PreparedStatement.class);
        Mockito.when(statement.executeUpdate()).thenAnswer(call -> {
            Assertions.assertTrue(early.await(5, TimeUnit.SECONDS));
            return 12;
        });
        try (MDC.MDCCloseable ignored = MDC.putCloseable("task", "attempt")) {
            Assertions.assertEquals(12, executor.executeUpdate(statement));
        }
        Assertions.assertEquals("attempt", context.get());
        Assertions.assertEquals(5, batches.get());
    }

    @Test
    void logFailureCannotReplaceSqlFailure() throws Exception {
        OperationLogSqlExecutor executor = new OperationLogSqlExecutor() {

            @Override
            protected List<String> fetchLogs(PreparedStatement statement, int limit) throws SQLException {
                throw new SQLException("log failure");
            }
        };
        PreparedStatement statement = Mockito.mock(PreparedStatement.class);
        SQLException sql = new SQLException("SQL failure");
        Mockito.when(statement.executeQuery()).thenThrow(sql);
        Assertions.assertSame(sql, Assertions.assertThrows(SQLException.class, () -> executor.executeQuery(statement)));
    }
    @Test
    void cancelledStatementStopsReadingAndLeavesAnotherAttemptRunning() throws Exception {
        CountDownLatch polling = new CountDownLatch(2);
        CountDownLatch finish = new CountDownLatch(1);
        class Attempt extends OperationLogSqlExecutor {

            private volatile Thread reader;

            @Override
            protected List<String> fetchLogs(PreparedStatement statement, int limit) {
                if (reader == null) {
                    reader = Thread.currentThread();
                    polling.countDown();
                }
                return Collections.emptyList();
            }
        }
        Attempt first = new Attempt();
        Attempt second = new Attempt();
        PreparedStatement a = Mockito.mock(PreparedStatement.class);
        PreparedStatement b = Mockito.mock(PreparedStatement.class);
        CountDownLatch cancelled = new CountDownLatch(1);
        Mockito.doAnswer(call -> {
            cancelled.countDown();
            return null;
        }).when(a).cancel();
        Mockito.when(a.executeUpdate()).thenAnswer(call -> cancelled.await(5, TimeUnit.SECONDS) ? 1 : 0);
        Mockito.when(b.executeUpdate()).thenAnswer(call -> finish.await(5, TimeUnit.SECONDS) ? 2 : 0);
        ExecutorService tasks = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> one = tasks.submit(() -> first.executeUpdate(a));
            Future<Integer> two = tasks.submit(() -> second.executeUpdate(b));
            Assertions.assertTrue(polling.await(5, TimeUnit.SECONDS));
            first.cancel();
            Assertions.assertEquals(1, one.get(5, TimeUnit.SECONDS));
            Assertions.assertFalse(first.reader.isAlive());
            Assertions.assertFalse(two.isDone());
            Assertions.assertNotSame(first.reader, second.reader);
            finish.countDown();
            Assertions.assertEquals(2, two.get(5, TimeUnit.SECONDS));
            Assertions.assertFalse(second.reader.isAlive());
            Mockito.verify(b, Mockito.never()).cancel();
        } finally {
            finish.countDown();
            tasks.shutdownNow();
        }
    }
}
