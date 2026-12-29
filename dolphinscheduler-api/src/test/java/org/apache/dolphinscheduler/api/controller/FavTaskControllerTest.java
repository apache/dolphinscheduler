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

import org.apache.dolphinscheduler.api.dto.FavTaskDto;
import org.apache.dolphinscheduler.api.service.FavTaskService;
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
class FavTaskControllerTest {

    @Mock
    private FavTaskService service;

    @InjectMocks
    private FavTaskController controller;

    private final User user = new User();

    @Test
    void returnsUserTaskTypesWithFavoritesAndCategories() {
        FavTaskDto favorite = new FavTaskDto("SQL", true, "universal");
        when(service.getFavTaskList(user)).thenReturn(singletonList(favorite));

        Result<List<FavTaskDto>> result = controller.listTaskType(user);
        assertTrue(result.isSuccess());
        assertEquals(singletonList(favorite), result.getData());
    }

    @Test
    void returnsEmptyTaskList() {
        when(service.getFavTaskList(user)).thenReturn(Collections.emptyList());

        Result<List<FavTaskDto>> result = controller.listTaskType(user);
        assertTrue(result.isSuccess());
        assertTrue(result.getData().isEmpty());
    }
}
