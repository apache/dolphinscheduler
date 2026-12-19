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
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.K8sNamespaceService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.dao.entity.K8sNamespace;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class K8sNamespaceControllerReadTest {

    @Mock
    private K8sNamespaceService service;

    @InjectMocks
    private K8sNamespaceController controller;

    private final User user = new User();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new ApiExceptionHandler()).build();
    }

    @Test
    void listsAvailableNamespacesForProject() throws Exception {
        K8sNamespace namespace = new K8sNamespace();
        namespace.setNamespace("analytics");
        when(service.queryNamespaceAvailable(user, 42L)).thenReturn(singletonList(namespace));

        mvc.perform(availableNamespaces())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data[0].namespace").value("analytics"));
    }

    @Test
    void returnsEmptyListForProjectWithoutNamespaces() throws Exception {
        when(service.queryNamespaceAvailable(user, 42L)).thenReturn(Collections.emptyList());

        mvc.perform(availableNamespaces())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void preservesProjectPermissionError() throws Exception {
        when(service.queryNamespaceAvailable(user, 42L))
                .thenThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, "alice", 42L));

        mvc.perform(availableNamespaces())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PROJECT_PERM.getCode()));
    }

    private MockHttpServletRequestBuilder availableNamespaces() {
        return get("/k8s-namespace/available-list").accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, user).param("projectCode", "42");
    }
}
