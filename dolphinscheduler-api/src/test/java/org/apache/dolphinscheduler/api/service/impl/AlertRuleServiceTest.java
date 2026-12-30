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

package org.apache.dolphinscheduler.api.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectAuthorizationService;
import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.PluginType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.PluginDefine;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.mapper.AlertPluginInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertRuleMapper;
import org.apache.dolphinscheduler.dao.mapper.PluginDefineMapper;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.service.alert.AlertRuleEvaluator;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationEventPublisher;

import com.fasterxml.jackson.databind.node.ObjectNode;

class AlertRuleServiceTest {

    private final AlertRuleDao rules = mock(AlertRuleDao.class);
    private final AlertTemplateDao templates = mock(AlertTemplateDao.class);
    private final AlertGroupDao groups = mock(AlertGroupDao.class);
    private final AlertPluginInstanceMapper instances = mock(AlertPluginInstanceMapper.class);
    private final PluginDefineMapper plugins = mock(PluginDefineMapper.class);
    private final WorkflowDefinitionDao workflows = mock(WorkflowDefinitionDao.class);
    private final ProjectAuthorizationService authorization = mock(ProjectAuthorizationService.class);
    private final ProjectResourceAuthorizationDao grants = mock(ProjectResourceAuthorizationDao.class);
    private final AlertRuleEvaluator evaluator = mock(AlertRuleEvaluator.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final AlertRuleServiceImpl service = new AlertRuleServiceImpl(publisher, rules, mock(AlertRuleMapper.class),
            templates, groups, instances, plugins, workflows, authorization, grants, evaluator);

    private User user(boolean admin) {
        User user = new User();
        user.setId(1);
        user.setUserType(admin ? UserType.ADMIN_USER : UserType.GENERAL_USER);
        return user;
    }

    private ObjectNode json(String value) {
        return JSONUtils.parseObject(value, ObjectNode.class);
    }

    private ObjectNode request(String scope) {
        return json("{\"ruleName\":\"Rule\",\"scopeType\":\"" + scope
                + "\",\"projectCode\":10,\"alertGroupId\":2,\"eventTypes\":[\"TASK_FAILURE\"]}");
    }

    private AlertRule existing() {
        AlertRule rule = new AlertRule();
        rule.setId(5);
        rule.setRuleName("Rule");
        rule.setScopeType(AlertRuleScopeType.PROJECT);
        rule.setProjectCode(10L);
        rule.setEnabled(true);
        rule.setSeverity(AlertSeverity.WARNING);
        rule.setEventTypes("[\"TASK_FAILURE\"]");
        rule.setAlertGroupId(2);
        rule.setTemplateId(3);
        rule.setChannelTemplateOverrides("{\"Email\":3}");
        return rule;
    }

    @Test
    void revokedGrantStillAllowsDisablingButNeverReenabling() {
        AlertRule rule = existing();
        when(rules.queryById(5)).thenReturn(rule);
        service.toggle(user(false), 5, false);
        assertEquals(false, rule.getEnabled());
        verify(authorization).requirePermission(org.mockito.ArgumentMatchers.any(), eq(10L),
                eq(ProjectPermission.DEVELOP));
        when(groups.queryById(2)).thenReturn(new AlertGroup());
        assertEquals(Status.ALERT_GROUP_NOT_GRANTED.getCode(), assertThrows(ServiceException.class,
                () -> service.toggle(user(false), 5, true)).getCode());
    }

    @Test
    void globalMutationsRequireSystemAdminButReadsArePublic() {
        assertEquals(Status.USER_NO_OPERATION_PERM.getCode(),
                assertThrows(ServiceException.class, () -> service.save(user(false), null, request("GLOBAL")))
                        .getCode());
        when(groups.queryById(2)).thenReturn(new AlertGroup());
        assertEquals(AlertRuleScopeType.GLOBAL, service.save(user(true), null, request("GLOBAL")).getScopeType());
        AlertRule rule = existing();
        when(rules.queryById(5)).thenReturn(rule);
        assertSame(rule, service.get(5));
        verifyNoInteractions(authorization, grants);
    }

    @Test
    void projectMutationRequiresProjectPermissionAndCanonicalGroupGrant() {
        when(groups.queryById(2)).thenReturn(new AlertGroup());
        assertEquals(Status.ALERT_GROUP_NOT_GRANTED.getCode(),
                assertThrows(ServiceException.class, () -> service.save(user(false), null, request("PROJECT")))
                        .getCode());
        verify(grants).isAuthorized(10L, ProjectResourceType.ALERT_GROUP, "2");
        when(grants.isAuthorized(10L, ProjectResourceType.ALERT_GROUP, "2")).thenReturn(true);
        User caller = user(false);
        service.save(caller, null, request("PROJECT"));
        verify(authorization, times(2)).requirePermission(caller, 10L, ProjectPermission.DEVELOP);
        verify(evaluator).invalidate();
    }

    @Test
    void omittedNullableFieldsArePreservedAndExplicitNullClears() {
        AlertRule rule = existing();
        when(rules.queryById(5)).thenReturn(rule);
        when(groups.queryById(2)).thenReturn(new AlertGroup());
        when(grants.isAuthorized(10L, ProjectResourceType.ALERT_GROUP, "2")).thenReturn(true);
        when(templates.queryById(3)).thenReturn(new AlertTemplate());
        when(plugins.queryByPluginType(PluginType.ALERT.getDesc()))
                .thenReturn(Collections.singletonList(new PluginDefine("Email", PluginType.ALERT.getDesc(), "{}")));
        AlertRule retained = service.save(user(false), 5, json("{\"description\":\"edited\"}"));
        assertEquals(3, retained.getTemplateId());
        assertEquals(rule.getChannelTemplateOverrides(), retained.getChannelTemplateOverrides());
        AlertRule cleared =
                service.save(user(false), 5, json("{\"templateId\":null,\"channelTemplateOverrides\":null}"));
        assertNull(cleared.getTemplateId());
        assertNull(cleared.getChannelTemplateOverrides());
        verify(rules, times(2)).updateById(any());
    }

    @Test
    void movingGlobalRuleToProjectCannotBypassOldScopeAuthorization() {
        AlertRule old = existing();
        old.setScopeType(AlertRuleScopeType.GLOBAL);
        when(rules.queryById(5)).thenReturn(old);
        assertThrows(ServiceException.class, () -> service.save(user(false), 5, request("PROJECT")));
        verifyNoInteractions(groups);
    }

    @Test
    void effectiveIncludesGlobalProjectAndOnlyMatchingWorkflowRulesAndDryRunDoesNotWrite() {
        AlertRule global = existing();
        global.setScopeType(AlertRuleScopeType.GLOBAL);
        AlertRule project = existing();
        AlertRule workflow = existing();
        workflow.setScopeType(AlertRuleScopeType.WORKFLOW);
        workflow.setWorkflowCodes("[20]");
        when(rules.queryEnabled()).thenReturn(Arrays.asList(global, project, workflow));
        assertEquals(3, service.effective(10L, 20L).size());
        assertEquals(2, service.effective(10L, 21L).size());
        assertEquals(1, service.effective(11L, 20L).size());
        AlertContext context = AlertContext.builder().alertType(AlertType.TASK_FAILURE).build();
        service.dryRun(context);
        verify(evaluator).evaluate(any());
        verify(rules, never()).insert(any());
    }

    @Test
    void projectPermissionFailureStopsMutationBeforeResourceLookup() {
        User caller = user(false);
        org.mockito.Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM))
                .when(authorization).requirePermission(caller, 10L, ProjectPermission.DEVELOP);
        assertThrows(ServiceException.class, () -> service.save(caller, null, request("PROJECT")));
        verifyNoInteractions(groups, grants);
    }

    @Test
    void workflowScopeRejectsDefinitionsOutsideTheSelectedProject() {
        when(groups.queryById(2)).thenReturn(new AlertGroup());
        when(grants.isAuthorized(10L, ProjectResourceType.ALERT_GROUP, "2")).thenReturn(true);
        WorkflowDefinition foreign = new WorkflowDefinition();
        foreign.setProjectCode(999L);
        when(workflows.queryByCode(20L)).thenReturn(java.util.Optional.of(foreign));
        ObjectNode request = request("WORKFLOW");
        request.putArray("workflowCodes").add(20);
        assertThrows(ServiceException.class, () -> service.save(user(false), null, request));
        verify(rules, never()).insert(any());
    }

    @Test
    void channelOverridesAcceptGroupInstanceIdsAndExactRegisteredAlertPluginNames() {
        AlertGroup group = new AlertGroup();
        group.setAlertInstanceIds(" 7 ,8");
        when(groups.queryById(2)).thenReturn(group);
        AlertPluginInstance instance = new AlertPluginInstance(1, "{}", "Email instance");
        instance.setId(7);
        when(instances.selectById(7)).thenReturn(instance);
        when(plugins.queryByPluginType(PluginType.ALERT.getDesc()))
                .thenReturn(Collections.singletonList(new PluginDefine("Email", PluginType.ALERT.getDesc(), "{}")));
        when(templates.queryById(3)).thenReturn(new AlertTemplate());
        ObjectNode request = request("GLOBAL");
        request.set("channelTemplateOverrides", json("{\"7\":3,\"Email\":3}"));

        AlertRule saved = service.save(user(true), null, request);

        assertEquals(json("{\"7\":3,\"Email\":3}"), json(saved.getChannelTemplateOverrides()));
        verify(rules).insert(saved);
        verify(plugins).queryByPluginType(PluginType.ALERT.getDesc());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " \t", "123", "0", "007", "999999999999999999999", "FakePlugin", "email", " Email"})
    void channelOverridesRejectBlankNonMemberAndUnknownKeys(String key) {
        AlertGroup group = new AlertGroup();
        group.setAlertInstanceIds("7");
        when(groups.queryById(2)).thenReturn(group);
        when(instances.selectById(123)).thenReturn(new AlertPluginInstance(1, "{}", "Another group"));
        when(plugins.queryByPluginType(PluginType.ALERT.getDesc()))
                .thenReturn(Collections.singletonList(new PluginDefine("Email", PluginType.ALERT.getDesc(), "{}")));
        ObjectNode request = request("GLOBAL");
        request.putObject("channelTemplateOverrides").put(key, 3);

        assertEquals(Status.ALERT_RULE_INVALID.getCode(),
                assertThrows(ServiceException.class, () -> service.save(user(true), null, request)).getCode());
        verify(rules, never()).insert(any());
    }

    @Test
    void channelOverridesRejectDeletedInstancesStillListedByTheGroup() {
        AlertGroup group = new AlertGroup();
        group.setAlertInstanceIds("7");
        when(groups.queryById(2)).thenReturn(group);
        ObjectNode request = request("GLOBAL");
        request.set("channelTemplateOverrides", json("{\"7\":3}"));
        assertEquals(Status.ALERT_RULE_INVALID.getCode(),
                assertThrows(ServiceException.class, () -> service.save(user(true), null, request)).getCode());
        verify(rules, never()).insert(any());
    }

    @Test
    void changingTheGroupRevalidatesPreservedChannelOverrides() {
        AlertRule old = existing();
        old.setChannelTemplateOverrides("{\"7\":3}");
        when(rules.queryById(5)).thenReturn(old);
        AlertGroup group = new AlertGroup();
        group.setAlertInstanceIds("8");
        when(groups.queryById(3)).thenReturn(group);
        when(grants.isAuthorized(10L, ProjectResourceType.ALERT_GROUP, "3")).thenReturn(true);
        when(templates.queryById(3)).thenReturn(new AlertTemplate());
        assertEquals(Status.ALERT_RULE_INVALID.getCode(),
                assertThrows(ServiceException.class, () -> service.save(user(false), 5, json("{\"alertGroupId\":3}")))
                        .getCode());
        verify(rules, never()).updateById(any());
    }
}
