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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.apache.dolphinscheduler.api.audit.OperatorLog;
import org.apache.dolphinscheduler.api.audit.enums.AuditType;
import org.apache.dolphinscheduler.api.service.AlertRuleService;
import org.apache.dolphinscheduler.api.service.AlertTemplateService;
import org.apache.dolphinscheduler.api.service.ProjectAlertGroupService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.User;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

class AlertRuleTemplateControllerTest {

    @Test
    void everyAlertEndpointDocumentsItsOperationAndParameters() {
        for (Class<?> controller : new Class<?>[]{AlertTemplateController.class, AlertRuleController.class,
                ProjectAlertGroupController.class}) {
            assertNotNull(controller.getAnnotation(Tag.class));
            for (Method method : controller.getDeclaredMethods()) {
                if (!Arrays.stream(method.getAnnotations())
                        .anyMatch(annotation -> annotation.annotationType().getSimpleName().endsWith("Mapping"))) {
                    continue;
                }
                Operation operation =
                        method.getAnnotation(Operation.class);
                assertNotNull(operation, method.toString());
                Assertions.assertFalse(operation.summary().isEmpty());
                Assertions.assertFalse(operation.description().isEmpty());
                for (java.lang.reflect.Parameter parameter : method.getParameters()) {
                    io.swagger.v3.oas.annotations.Parameter documented =
                            parameter.getAnnotation(io.swagger.v3.oas.annotations.Parameter.class);
                    assertNotNull(documented, parameter.toString());
                    if (parameter.getType() == User.class) {
                        Assertions.assertTrue(documented.hidden());
                    } else {
                        Assertions.assertFalse(documented.description().isEmpty());
                    }
                }
            }
        }
    }

    @Test
    void authenticatedRegularUsersCanReadTemplatesRulesAndVariables() throws Exception {
        AlertTemplateService templates = mock(AlertTemplateService.class);
        AlertRuleService rules = mock(AlertRuleService.class);
        MockMvc mvc = MockMvcBuilders
                .standaloneSetup(new AlertTemplateController(templates), new AlertRuleController(rules)).build();
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        when(templates.get(1)).thenReturn(new AlertTemplate());
        when(rules.get(2)).thenReturn(new AlertRule());
        for (String url : new String[]{"/alert-templates/1", "/alert-templates/list", "/alert-templates/variables",
                "/alert-rules/2", "/alert-rules/effective?projectCode=10"}) {
            mvc.perform(get(url).accept(MediaType.APPLICATION_JSON)
                    .requestAttr(Constants.SESSION_USER, user)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("0"));
        }
        mvc.perform(get("/alert-templates/1")).andExpect(status().isBadRequest());
    }

    @Test
    void variablesWithoutAlertTypeIncludeTaskDefinitionAndInstanceFieldsForRegularUsers() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AlertTemplateController(mock(AlertTemplateService.class)))
                .build();
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        mvc.perform(get("/alert-templates/variables").accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, user))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("0"))
                .andExpect(jsonPath("$.data[*].key").value(Matchers.hasItems("uiBaseUrl",
                        "workflowDefinitionCode", "taskDefinitionCode", "taskDefinitionName", "taskDefinitionVersion",
                        "taskInstanceName", "taskExecutionStatus", "taskDuration")));
        mvc.perform(get("/alert-templates/variables").accept(MediaType.APPLICATION_JSON)
                .param("alertType", "WORKFLOW_INSTANCE_FAILURE")
                .requestAttr(Constants.SESSION_USER, user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].key").value(Matchers.not(
                        Matchers.hasItem("taskDefinitionName"))));
    }

    @Test
    void mutationsCarryTheirAuditMetadata() {
        for (Method method : AlertTemplateController.class.getDeclaredMethods()) {
            if (Arrays.asList("create", "update", "delete", "cloneTemplate").contains(method.getName())) {
                assertNotNull(method.getAnnotation(OperatorLog.class));
            }
        }
        for (Method method : AlertRuleController.class.getDeclaredMethods()) {
            if (Arrays.asList("create", "update", "delete", "toggle").contains(method.getName())) {
                assertNotNull(method.getAnnotation(OperatorLog.class));
            }
        }
        assertNotNull(AuditType.ALARM_TEMPLATE_CREATE);
        assertNotNull(AuditType.ALARM_RULE_TOGGLE);
    }

    @Test
    void projectAlertGroupRoutesAcceptTheGrantSetContract() throws Exception {
        ProjectAlertGroupService groups =
                mock(ProjectAlertGroupService.class);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new ProjectAlertGroupController(groups)).build();
        User admin = new User();
        admin.setUserType(UserType.ADMIN_USER);
        mvc.perform(get("/projects/10/alert-groups").accept(MediaType.APPLICATION_JSON)
                .requestAttr(Constants.SESSION_USER, admin)).andExpect(status().isOk());
        mvc.perform(
                MockMvcRequestBuilders.post("/projects/10/alert-groups")
                        .accept(MediaType.APPLICATION_JSON)
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(Constants.SESSION_USER, admin).content("{\"alertGroupIds\":[1,2]}"))
                .andExpect(status().isOk());
        Mockito.verify(groups).sync(admin, 10L, new HashSet<>(Arrays.asList(1, 2)));
    }
}
