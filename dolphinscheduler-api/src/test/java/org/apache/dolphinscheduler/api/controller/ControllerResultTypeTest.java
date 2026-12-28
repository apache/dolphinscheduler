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

package org.apache.dolphinscheduler.api.controller;

import static org.apache.commons.lang3.reflect.TypeUtils.WILDCARD_ALL;
import static org.apache.commons.lang3.reflect.TypeUtils.parameterize;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.apache.dolphinscheduler.api.dto.FavTaskDto;
import org.apache.dolphinscheduler.api.dto.taskType.DynamicTaskInfo;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.dao.entity.DataSource;
import org.apache.dolphinscheduler.dao.entity.K8sNamespace;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import org.apache.dolphinscheduler.spi.enums.DbType;
import org.apache.dolphinscheduler.spi.params.base.ParamsOptions;

import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ControllerResultTypeTest {

    @ParameterizedTest(name = "{0}.{1}")
    @MethodSource("readEndpoints")
    void declaresExactResultType(Class<?> controller, String methodName, Type payload,
                                 Class<?>[] parameters) throws NoSuchMethodException {
        Method method = controller.getMethod(methodName, parameters);
        assertEquals(parameterize(Result.class, payload), method.getGenericReturnType());
    }

    static Stream<Arguments> readEndpoints() {
        Type options = parameterize(List.class, ParamsOptions.class);
        Type strings = parameterize(List.class, String.class);
        return Stream.of(
                endpoint(DataSourceController.class, "queryDataSource", BaseDataSourceParamDTO.class, User.class,
                        int.class),
                endpoint(DataSourceController.class, "queryDataSourceList", parameterize(List.class, WILDCARD_ALL),
                        User.class, DbType.class, Long.class),
                endpoint(DataSourceController.class, "queryDataSourceListPaging",
                        parameterize(PageInfo.class, DataSource.class),
                        User.class, String.class, Integer.class, Integer.class),
                endpoint(DataSourceController.class, "getKerberosStartupState", Boolean.class, User.class),
                endpoint(DataSourceController.class, "getTables", options, User.class, Integer.class, String.class,
                        Long.class),
                endpoint(DataSourceController.class, "getTableColumns", options, User.class, Integer.class,
                        String.class,
                        String.class, Long.class),
                endpoint(DataSourceController.class, "getDatabases", options, User.class, Integer.class, Long.class),
                endpoint(CloudController.class, "listDataFactory", strings, User.class),
                endpoint(CloudController.class, "listResourceGroup", strings, User.class),
                endpoint(CloudController.class, "listPipeline", strings, User.class, String.class, String.class),
                endpoint(DynamicTaskTypeController.class, "listDynamicTaskCategories", strings, User.class),
                endpoint(DynamicTaskTypeController.class, "listDynamicTaskTypes",
                        parameterize(List.class, DynamicTaskInfo.class),
                        User.class, String.class),
                endpoint(FavTaskController.class, "listTaskType", parameterize(List.class, FavTaskDto.class),
                        User.class),
                endpoint(K8sNamespaceController.class, "queryAvailableNamespaceList",
                        parameterize(List.class, K8sNamespace.class),
                        User.class, long.class),
                endpoint(AlertGroupController.class, "verifyGroupName", Void.class, User.class, String.class),
                endpoint(AlertPluginInstanceController.class, "verifyGroupName", Void.class, User.class, String.class));
    }

    private static Arguments endpoint(Class<?> controller, String method, Type payload, Class<?>... parameters) {
        return Arguments.of(controller, method, payload, parameters);
    }
}
