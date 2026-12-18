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

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.OpenAPI;

class OpenApiControllerTest extends AbstractControllerTest {

    private static final String API_DOCS = "/v3/api-docs/v1";
    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{([^}]+)}");

    @Test
    void testParameterLocations() throws Exception {
        byte[] json = mockMvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        OpenAPI document = Json.mapper().readValue(json, OpenAPI.class);

        document.getPaths().forEach((path, pathItem) -> {
            Set<String> expectedPathParameters = new HashSet<>();
            Matcher matcher = PATH_VARIABLE.matcher(path);
            while (matcher.find()) {
                expectedPathParameters.add(matcher.group(1));
            }
            pathItem.readOperations().forEach(operation -> {
                Set<String> pathParameters = new HashSet<>();
                if (operation.getParameters() != null) {
                    operation.getParameters().forEach(parameter -> {
                        assertTrue(parameter.getIn() != null, operation.getOperationId() + "." + parameter.getName());
                        if ("path".equals(parameter.getIn())) {
                            assertEquals(Boolean.TRUE, parameter.getRequired(), operation.getOperationId());
                            pathParameters.add(parameter.getName());
                        }
                    });
                }
                assertEquals(expectedPathParameters, pathParameters, operation.getOperationId());
            });
        });
    }

    @Test
    void testInferredParameterTypeAndDefault() throws Exception {
        String project = "$.paths['/projects/{projectCode}";
        String deleteCode = project + "/workflow-definition/{code}'].delete.parameters[?(@.name == 'code')]";
        String releaseState =
                project + "/task-definition/{code}/release'].post.parameters[?(@.name == 'releaseState')]";
        mockMvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andExpect(jsonPath(deleteCode + ".schema.format", hasItem("int64")))
                .andExpect(jsonPath(releaseState + ".required", hasItem(false)))
                .andExpect(jsonPath(releaseState + ".schema.default", hasItem("OFFLINE")));
    }

    @Test
    void testRequestAndResponseContent() throws Exception {
        String multipart = ".requestBody.content['multipart/form-data'].schema";
        String upload = "$.paths['/resources'].post" + multipart;
        String update = "$.paths['/resources'].put" + multipart;
        String updateForm = "$.paths['/resources'].put.requestBody.content['application/x-www-form-urlencoded'].schema";
        String download = "$.paths['/resources/download'].get.responses['200']";
        mockMvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andExpect(jsonPath(upload + ".properties.file.format").value("binary"))
                .andExpect(jsonPath(upload + ".required", containsInAnyOrder("type", "name", "file", "currentDir")))
                .andExpect(jsonPath(update + ".required", containsInAnyOrder("fullName", "name")))
                .andExpect(jsonPath(update + ".properties.isDirectory.type").value("boolean"))
                .andExpect(jsonPath(updateForm + ".required", containsInAnyOrder("fullName", "name")))
                .andExpect(jsonPath(updateForm + ".properties.isDirectory.type").value("boolean"))
                .andExpect(jsonPath(download + ".content['application/octet-stream'].schema.format").value("binary"))
                .andExpect(jsonPath(download + ".headers['Content-Disposition']").exists());
    }

    @Test
    void testExtensibleDataSourceRequest() throws Exception {
        ResultActions docs = mockMvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.DataSourceRequest.additionalProperties").value(true))
                .andExpect(jsonPath("$.components.schemas.DataSourceRequest.required", hasItem("type")))
                .andExpect(jsonPath("$.components.schemas.DataSourceRequest.properties.type.type").value("string"));

        String[] operations = {"['/datasources'].post", "['/datasources/{id}'].put", "['/datasources/connect'].post"};
        for (String operation : operations) {
            String content = "$.paths" + operation + ".requestBody.content['application/json']";
            docs.andExpect(jsonPath(content + ".schema['$ref']").value("#/components/schemas/DataSourceRequest"))
                    .andExpect(jsonPath(content + ".examples.MySQL.value.type").value("MYSQL"))
                    .andExpect(jsonPath(content + ".examples.K8S.value.type").value("K8S"))
                    .andExpect(jsonPath(content + ".examples.K8S.value.kubeConfig").isString())
                    .andExpect(jsonPath(content + ".examples.K8S.value.namespace").value("default"));
        }
    }

    @Test
    void testTokenSecurity() throws Exception {
        mockMvc.perform(get(API_DOCS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.token.type").value("apiKey"))
                .andExpect(jsonPath("$.components.securitySchemes.token.in").value("header"))
                .andExpect(jsonPath("$.components.securitySchemes.token.name").value("token"))
                .andExpect(jsonPath("$.security[0].token").isEmpty())
                .andExpect(jsonPath("$.paths['/login'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/users/register'].post.security").isEmpty())
                .andExpect(jsonPath("$.paths['/projects'].get.security").doesNotExist());
    }
}
