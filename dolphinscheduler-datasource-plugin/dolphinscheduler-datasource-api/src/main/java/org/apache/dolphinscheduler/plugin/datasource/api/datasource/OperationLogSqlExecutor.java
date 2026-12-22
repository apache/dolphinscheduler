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
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import lombok.extern.slf4j.Slf4j;

import org.slf4j.MDC;

/** Reads incremental batches on a single thread so the final drain cannot race a fetch. */
@Slf4j
public abstract class OperationLogSqlExecutor extends DefaultJdbcSqlExecutor {

    private static final int BATCH_SIZE = 100;
    private static final int MAX_FINAL_BATCHES = 10;

    private volatile boolean cancelled;

    protected abstract List<String> fetchLogs(PreparedStatement statement, int limit) throws SQLException;

    @Override
    public ResultSet executeQuery(PreparedStatement statement) throws SQLException {
        try (Poller ignored = new Poller(statement)) {
            return super.executeQuery(statement);
        }
    }

    @Override
    public int executeUpdate(PreparedStatement statement) throws SQLException {
        try (Poller ignored = new Poller(statement)) {
            return super.executeUpdate(statement);
        }
    }

    @Override
    public void cancel() throws SQLException {
        cancelled = true;
        super.cancel();
    }

    private final class Poller implements AutoCloseable {

        private final CountDownLatch finished = new CountDownLatch(1);
        private final PreparedStatement statement;
        private final Thread thread;

        private Poller(PreparedStatement statement) {
            this.statement = statement;
            Map<String, String> context = MDC.getCopyOfContextMap();
            thread = new Thread(() -> {
                try {
                    if (context != null) {
                        MDC.setContextMap(context);
                    }
                    while (!cancelled && !finished.await(250, TimeUnit.MILLISECONDS)) {
                        readBatch();
                    }
                    for (int i = 0; i < MAX_FINAL_BATCHES && !cancelled; i++) {
                        if (Thread.currentThread().isInterrupted() || !readBatch()) {
                            break;
                        }
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    MDC.clear();
                }
            }, "sql-operation-log");
            thread.setDaemon(true);
            thread.start();
        }

        private boolean readBatch() {
            try {
                List<String> lines = fetchLogs(statement, BATCH_SIZE);
                if (lines == null || lines.isEmpty()) {
                    return false;
                }
                for (String line : lines) {
                    if (cancelled || Thread.currentThread().isInterrupted()) {
                        return false;
                    }
                    log.info("{}", line);
                }
                return true;
            } catch (SQLException | RuntimeException unavailable) {
                // The operation handle can be unavailable until execute has started.
                log.debug("SQL operation logs unavailable");
                return false;
            }
        }

        @Override
        public void close() {
            finished.countDown();
            try {
                thread.join(2000);
                if (thread.isAlive()) {
                    thread.interrupt();
                    thread.join(250);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                if (thread.isAlive()) {
                    thread.interrupt();
                }
            }
        }
    }
}
