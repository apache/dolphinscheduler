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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

class DefaultJdbcSqlExecutorTest {

    @Test
    void cancellationIsIsolatedEvenDuringFetch() throws Exception {
        AbstractSqlDataSourceProcessor processor =
                Mockito.mock(AbstractSqlDataSourceProcessor.class, Mockito.CALLS_REAL_METHODS);
        PreparedStatement first = Mockito.mock(PreparedStatement.class);
        PreparedStatement second = Mockito.mock(PreparedStatement.class);
        ResultSet rows = Mockito.mock(ResultSet.class);
        Mockito.when(first.executeQuery()).thenReturn(rows);
        Mockito.when(second.executeUpdate()).thenReturn(7);
        try (SqlExecutor a = processor.createSqlExecutor(); SqlExecutor b = processor.createSqlExecutor()) {
            Assertions.assertNotSame(a, b);
            Assertions.assertSame(rows, a.executeQuery(first));
            Assertions.assertEquals(7, b.executeUpdate(second));
            CompletableFuture.runAsync(() -> {
                try {
                    a.cancel();
                } catch (SQLException e) {
                    throw new AssertionError(e);
                }
            }).get(5, TimeUnit.SECONDS);
            Mockito.verify(first).cancel();
            Mockito.verify(second, Mockito.never()).cancel();
            Assertions.assertThrows(SQLException.class, () -> a.executeUpdate(first));
            Assertions.assertEquals(7, b.executeUpdate(second));
        }
        Mockito.verify(first, Mockito.never()).close();
        Mockito.verify(rows, Mockito.never()).close();
    }

    @Test
    void failureAndRepeatedCleanupAreSafe() throws Exception {
        PreparedStatement statement = Mockito.mock(PreparedStatement.class);
        SQLException failure = new SQLException("failure");
        Mockito.when(statement.executeQuery()).thenThrow(failure);
        SqlExecutor executor = new DefaultJdbcSqlExecutor();
        Assertions.assertSame(failure,
                Assertions.assertThrows(SQLException.class, () -> executor.executeQuery(statement)));
        executor.close();
        executor.close();
        executor.cancel();
        Mockito.verify(statement, Mockito.never()).cancel();
        Assertions.assertThrows(SQLException.class, () -> executor.executeUpdate(statement));
    }
}
