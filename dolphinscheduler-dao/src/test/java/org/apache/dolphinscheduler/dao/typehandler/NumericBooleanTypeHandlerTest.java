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

package org.apache.dolphinscheduler.dao.typehandler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.anyBoolean;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import org.junit.jupiter.api.Test;

class NumericBooleanTypeHandlerTest {

    @Test
    void bindsNumericFlagsInsteadOfPostgreSqlBooleanParameters() throws Exception {
        NumericBooleanTypeHandler handler = new NumericBooleanTypeHandler();
        PreparedStatement statement = mock(PreparedStatement.class);
        handler.setNonNullParameter(statement, 1, true, JdbcType.SMALLINT);
        handler.setNonNullParameter(statement, 2, false, JdbcType.TINYINT);
        verify(statement).setInt(1, 1);
        verify(statement).setInt(2, 0);
        verify(statement, never()).setBoolean(anyInt(), anyBoolean());
        ResultSet result = mock(ResultSet.class);
        when(result.getInt("enabled")).thenReturn(1);
        assertEquals(true, handler.getNullableResult(result, "enabled"));
        when(result.getInt(1)).thenReturn(0);
        assertEquals(false, handler.getNullableResult(result, 1));
        when(result.wasNull()).thenReturn(true);
        assertNull(handler.getNullableResult(result, 1));
        CallableStatement callable = mock(CallableStatement.class);
        when(callable.getInt(1)).thenReturn(1);
        assertEquals(true, handler.getNullableResult(callable, 1));
    }
}
