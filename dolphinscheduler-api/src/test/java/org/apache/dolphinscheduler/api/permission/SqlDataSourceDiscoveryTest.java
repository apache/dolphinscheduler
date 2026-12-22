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

package org.apache.dolphinscheduler.api.permission;

import org.apache.dolphinscheduler.plugin.datasource.api.plugin.DataSourcePluginManager;
import org.apache.dolphinscheduler.spi.enums.DbType;

import java.util.ArrayList;
import java.util.EnumSet;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SqlDataSourceDiscoveryTest {

    @Test
    void discoversRegisteredJdbcProcessorsInTypeOrder() {
        EnumSet<DbType> expected = EnumSet.complementOf(EnumSet.of(DbType.H2, DbType.SSH, DbType.K8S, DbType.ZEPPELIN,
                DbType.SAGEMAKER, DbType.ALIYUN_SERVERLESS_SPARK));
        Assertions.assertEquals(new ArrayList<>(expected), DataSourcePluginManager.getSqlDataSourceTypes());
        for (DbType type : DbType.values()) {
            Assertions.assertEquals(expected.contains(type), DataSourcePluginManager.supportsSqlTask(type));
            if (expected.contains(type)) {
                Assertions.assertSame(DataSourcePluginManager.getDataSourceProcessor(type),
                        DataSourcePluginManager.getSqlDataSourceProcessor(type));
            } else {
                IllegalArgumentException error = Assertions.assertThrows(IllegalArgumentException.class,
                        () -> DataSourcePluginManager.getSqlDataSourceProcessor(type));
                Assertions.assertTrue(error.getMessage().contains(type.name()));
                Assertions.assertTrue(
                        error.getMessage().contains(type == DbType.H2 ? "not registered" : "does not support"));
            }
        }
    }
}
