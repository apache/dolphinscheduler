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

import static java.util.Collections.singletonList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.configuration.DynamicTaskTypeConfiguration;
import org.apache.dolphinscheduler.api.dto.taskType.DynamicTaskInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DynamicTaskTypeControllerTest {

    @Mock
    private DynamicTaskTypeConfiguration configuration;

    @InjectMocks
    private DynamicTaskTypeController controller;

    private final User user = new User();

    @Test
    void listsCategoriesAndTheirTaskTypes() {
        DynamicTaskInfo task = new DynamicTaskInfo("SQL", "SQL task", "sql", "{}");
        when(configuration.getTaskCategories()).thenReturn(singletonList("universal"));
        when(configuration.getTaskTypesByCategory("universal")).thenReturn(singletonList(task));

        Result<List<String>> categories = controller.listDynamicTaskCategories(user);
        assertTrue(categories.isSuccess());
        assertEquals(singletonList("universal"), categories.getData());

        Result<List<DynamicTaskInfo>> types = controller.listDynamicTaskTypes(user, "universal");
        assertTrue(types.isSuccess());
        assertEquals(singletonList(task), types.getData());
    }

    @Test
    void unknownCategoryReturnsEmptyList() {
        when(configuration.getTaskTypesByCategory("unknown")).thenReturn(Collections.emptyList());

        Result<List<DynamicTaskInfo>> result = controller.listDynamicTaskTypes(user, "unknown");
        assertTrue(result.isSuccess());
        assertTrue(result.getData().isEmpty());
    }
}
