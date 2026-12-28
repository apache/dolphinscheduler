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

package org.apache.dolphinscheduler.plugin.task.sqoop.generator;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.DataSourceUtils;
import org.apache.dolphinscheduler.plugin.task.sqoop.SqoopQueryType;
import org.apache.dolphinscheduler.plugin.task.sqoop.SqoopTaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.sqoop.generator.sources.HanaSourceGenerator;
import org.apache.dolphinscheduler.plugin.task.sqoop.generator.sources.MySQLSourceGenerator;
import org.apache.dolphinscheduler.plugin.task.sqoop.generator.sources.OracleSourceGenerator;
import org.apache.dolphinscheduler.plugin.task.sqoop.generator.sources.SqlServerSourceGenerator;
import org.apache.dolphinscheduler.plugin.task.sqoop.parameter.SqoopParameters;
import org.apache.dolphinscheduler.spi.datasource.BaseConnectionParam;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class SqoopSourceQueryConditionTest {

    private static final ISourceGenerator[] ALL_GENERATORS = {new MySQLSourceGenerator(), new OracleSourceGenerator(),
            new SqlServerSourceGenerator(), new HanaSourceGenerator()};

    @Test
    void testCustomQueryWithoutWhereClause() {
        assertConditionKeyword("WHERE",
                "select id from warehouse",
                "select id, somewhere_id from t",
                "select 'no where here' as note from t",
                "select id as `where` from t",
                "select id as [where] from t",
                "select id from t /* where */",
                "select id from t -- where\n",
                "select * from (select id from t where id > 1) x",
                "select id, (select max(v) from u where u.id = t.id) from t");
    }

    @Test
    void testCustomQueryWithWhereClause() {
        assertConditionKeyword("AND",
                "select id from t where id > 1",
                "SELECT id FROM t WHERE(id > 1)",
                "select * from (select id from t) x where id > 1",
                "select id from t where name = 'a)b'",
                "select id from t where id in (select id from u)",
                "select id from t /* ( */\nwhere id > 1");
    }

    @Test
    void testConditionStartsOnNewLineAfterTrailingLineComment() {
        assertCondition(ALL_GENERATORS, "\nWHERE", "select id from t -- where");
        assertCondition(ALL_GENERATORS, "\nAND",
                "select id from t where id > 1 -- note",
                "select id from t -- first\nwhere id > 1 -- second");
        assertCondition(ALL_GENERATORS, " AND",
                "select id from t -- note\nwhere id > 1",
                "select id from t where note = '-- text'");
    }

    @Test
    void testCustomQueryWithMySqlSyntax() {
        ISourceGenerator[] generators = {new MySQLSourceGenerator()};

        assertConditionKeyword(generators, "WHERE",
                "select id from t # where\n",
                "select 'it\\'s where' from t");
        assertConditionKeyword(generators, "AND",
                "select id from t # it's (\nwhere id > 1",
                "select id, amount--1 as adjusted from t where id > 0",
                "select id from t --\twhere (\nwhere id > 0");
        assertCondition(generators, "\nWHERE",
                "select id from t # where",
                "select id from t# where",
                "select id from t --");
        assertCondition(generators, "\nAND",
                "select id from t where id > 0 # note");
    }

    @Test
    void testCustomQueryWithMySqlExecutableComment() {
        ISourceGenerator[] generators = {new MySQLSourceGenerator()};

        assertConditionKeyword(generators, "AND",
                "select id from t /*! WHERE id > 0 */",
                "select id from t /*!50110 where id > 0 */",
                "select id from t /*!80000where id > 0 */",
                "select /*! 2 */* 3 as n from t where id > 0");
        assertConditionKeyword(generators, "WHERE",
                "select /*! STRAIGHT_JOIN */ id from t",
                "select id from t /*! force index (a) */ /* where */",
                "select id from t /*+ where */");
        // only MySQL executes these comments
        assertConditionKeyword(new ISourceGenerator[]{new OracleSourceGenerator(), new SqlServerSourceGenerator(),
                new HanaSourceGenerator()}, "WHERE",
                "select id from t /*! where id > 0 */");
    }

    @Test
    void testCustomQueryWithSqlServerNestedBlockComment() {
        ISourceGenerator[] generators = {new SqlServerSourceGenerator()};

        assertConditionKeyword(generators, "AND",
                "select id from t\n/* outer /* inner */ it's disabled */\nwhere id > 0",
                "select id from t /* a /* b /* c */ ( */ ( */ where id > 0");
        assertConditionKeyword(generators, "WHERE",
                "select id from t /* outer /* inner */ where id > 0 */");
        // elsewhere the first end marker closes the comment
        assertConditionKeyword(new ISourceGenerator[]{new MySQLSourceGenerator(), new OracleSourceGenerator(),
                new HanaSourceGenerator()}, "AND",
                "select id from t /* outer /* inner */ where id > 0");
    }

    @Test
    void testCustomQueryWithOracleAlternativeQuoting() {
        ISourceGenerator[] generators = {new OracleSourceGenerator()};

        assertConditionKeyword(generators, "AND",
                "select q'[it's valid]' as note from t where id > 0",
                "select Q'{it's (}' as note from t where id > 0",
                "select nq'<it's>' as note from t where id > 0",
                "select q'(it's)' as note from t where id > 0",
                "select q'!it's!' as note from t where id > 0",
                "select id as q from t where name = 'a)b'");
        assertConditionKeyword(generators, "WHERE",
                "select q'[it's where]' as note from t");
    }

    @Test
    void testCustomQueryWithSqlServerQuotedIdentifier() {
        assertConditionKeyword(new ISourceGenerator[]{new SqlServerSourceGenerator()}, "WHERE",
                "select id as [a]] where] from t");
    }

    private void assertConditionKeyword(String keyword, String... queries) {
        assertConditionKeyword(ALL_GENERATORS, keyword, queries);
    }

    private void assertConditionKeyword(ISourceGenerator[] generators, String keyword, String... queries) {
        assertCondition(generators, " " + keyword, queries);
    }

    private void assertCondition(ISourceGenerator[] generators, String separatorAndKeyword, String... queries) {
        try (MockedStatic<DataSourceUtils> dataSourceUtils = Mockito.mockStatic(DataSourceUtils.class)) {
            dataSourceUtils.when(() -> DataSourceUtils.buildConnectionParams(Mockito.any(), Mockito.any()))
                    .thenReturn(Mockito.mock(BaseConnectionParam.class));

            for (String query : queries) {
                Map<String, Object> sourceParams = new HashMap<>();
                sourceParams.put("srcQueryType", SqoopQueryType.SQL.getCode());
                sourceParams.put("srcQuerySql", query);
                SqoopParameters sqoopParameters = new SqoopParameters();
                sqoopParameters.setSourceParams(JSONUtils.toJsonString(sourceParams));

                for (ISourceGenerator generator : generators) {
                    String script = generator.generate(sqoopParameters, new SqoopTaskExecutionContext());

                    String expected = "--query \"" + query + separatorAndKeyword + " \\$CONDITIONS\"";
                    Assertions.assertTrue(script.contains(expected),
                            () -> generator.getClass().getSimpleName() + ": " + script);
                }
            }
        }
    }
}
