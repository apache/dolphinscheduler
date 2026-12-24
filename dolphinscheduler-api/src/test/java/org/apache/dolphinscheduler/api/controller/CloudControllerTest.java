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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ApiExceptionHandler;
import org.apache.dolphinscheduler.api.service.CloudService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.Collections;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class CloudControllerTest {

    @Mock
    private CloudService service;

    @InjectMocks
    private CloudController controller;

    private final User user = new User();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON).requestAttr(Constants.SESSION_USER, user))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void listsFactoryResourceGroupAndPipelineNames() throws Exception {
        when(service.listDataFactory(user)).thenReturn(singletonList("factory"));
        when(service.listResourceGroup(user)).thenReturn(singletonList("group"));
        when(service.listPipeline(user, "factory", "group")).thenReturn(singletonList("pipeline"));

        mvc.perform(get("/cloud/azure/datafactory/factories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data[0]").value("factory"));
        mvc.perform(get("/cloud/azure/datafactory/resourceGroups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data[0]").value("group"));
        mvc.perform(get("/cloud/azure/datafactory/pipelines")
                .param("factoryName", "factory").param("resourceGroupName", "group"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data[0]").value("pipeline"));
    }

    @Test
    void returnsEmptyFactoryList() throws Exception {
        when(service.listDataFactory(user)).thenReturn(Collections.emptyList());
        mvc.perform(get("/cloud/azure/datafactory/factories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void pipelineFailureUsesEndpointStatus() throws Exception {
        when(service.listPipeline(user, "factory", "group")).thenThrow(new IllegalStateException("offline"));
        mvc.perform(get("/cloud/azure/datafactory/pipelines")
                .param("factoryName", "factory").param("resourceGroupName", "group"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.LIST_AZURE_DATA_FACTORY_PIPELINE_ERROR.getCode()));
    }
}
