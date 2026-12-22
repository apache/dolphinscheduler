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

public class DefaultJdbcSqlExecutor implements SqlExecutor {

    private PreparedStatement current;
    private boolean stopped;

    private synchronized void activate(PreparedStatement statement) throws SQLException {
        if (stopped) {
            throw new SQLException("SQL executor is cancelled or closed");
        }
        current = statement;
    }

    @Override
    public ResultSet executeQuery(PreparedStatement statement) throws SQLException {
        activate(statement);
        // Keep the statement available for cancellation while the caller fetches rows.
        return statement.executeQuery();
    }

    @Override
    public int executeUpdate(PreparedStatement statement) throws SQLException {
        activate(statement);
        try {
            return statement.executeUpdate();
        } finally {
            clearStatement();
        }
    }

    private synchronized void clearStatement() {
        current = null;
    }

    @Override
    public void cancel() throws SQLException {
        PreparedStatement statement;
        synchronized (this) {
            if (stopped) {
                return;
            }
            stopped = true;
            statement = current;
        }
        // Never hold the monitor across a blocking driver call.
        if (statement != null && !statement.isClosed()) {
            statement.cancel();
        }
    }

    @Override
    public synchronized void close() {
        stopped = true;
        current = null;
    }
}
