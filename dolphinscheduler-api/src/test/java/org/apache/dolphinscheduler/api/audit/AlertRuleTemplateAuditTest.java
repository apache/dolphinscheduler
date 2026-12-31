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

package org.apache.dolphinscheduler.api.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.audit.operator.impl.AlertRuleAuditOperatorImpl;
import org.apache.dolphinscheduler.api.audit.operator.impl.AlertTemplateAuditOperatorImpl;
import org.apache.dolphinscheduler.api.controller.AlertRuleController;
import org.apache.dolphinscheduler.api.controller.AlertTemplateController;
import org.apache.dolphinscheduler.api.service.AuditService;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.AuditLog;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.service.bean.SpringApplicationContext;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import com.fasterxml.jackson.databind.node.ObjectNode;

class AlertRuleTemplateAuditTest {

    @Test
    void annotatedTemplateCreationAndRuleToggleRecordNamesAndModelIdentities() throws Exception {
        AuditService audits = mock(AuditService.class);
        User user = new User();
        user.setId(1);
        AlertTemplate template = new AlertTemplate();
        template.setId(2);
        template.setTemplateName("Template");
        AlertTemplateDao templates = mock(AlertTemplateDao.class);
        when(templates.queryById(any())).thenReturn(template);
        AlertTemplateAuditOperatorImpl templateOperator = new AlertTemplateAuditOperatorImpl();
        ReflectionTestUtils.setField(templateOperator, "dao", templates);
        ReflectionTestUtils.setField(templateOperator, "auditService", audits);
        AlertRule rule = new AlertRule();
        rule.setId(3);
        rule.setRuleName("Rule");
        AlertRuleDao rules = mock(AlertRuleDao.class);
        when(rules.queryById(any())).thenReturn(rule);
        AlertRuleAuditOperatorImpl ruleOperator = new AlertRuleAuditOperatorImpl();
        ReflectionTestUtils.setField(ruleOperator, "dao", rules);
        ReflectionTestUtils.setField(ruleOperator, "auditService", audits);
        OperatorLogAspect aspect = new OperatorLogAspect();
        JoinPoint join = mock(JoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(join.getSignature()).thenReturn(signature);
        try (MockedStatic<SpringApplicationContext> context = mockStatic(SpringApplicationContext.class)) {
            context.when(() -> SpringApplicationContext.getBean(AlertTemplateAuditOperatorImpl.class))
                    .thenReturn(templateOperator);
            context.when(() -> SpringApplicationContext.getBean(AlertRuleAuditOperatorImpl.class))
                    .thenReturn(ruleOperator);
            when(signature.getMethod())
                    .thenReturn(AlertTemplateController.class.getMethod("create", User.class, ObjectNode.class));
            when(signature.getParameterNames()).thenReturn(new String[]{"user", "request"});
            when(join.getArgs()).thenReturn(new Object[]{user, null});
            aspect.before(join);
            aspect.afterReturning(Result.success(template));
            ArgumentCaptor<AuditLog> templateLog = ArgumentCaptor.forClass(AuditLog.class);
            verify(audits).addAudit(templateLog.capture());
            assertEquals("AlarmTemplate", templateLog.getValue().getModelType());
            assertEquals(2L, templateLog.getValue().getModelId());
            assertEquals("Template", templateLog.getValue().getModelName());
            org.mockito.Mockito.clearInvocations(audits);
            when(signature.getMethod()).thenReturn(AlertRuleController.class.getMethod("toggle", User.class, int.class,
                    AlertRuleController.ToggleRequest.class));
            when(signature.getParameterNames()).thenReturn(new String[]{"user", "id", "request"});
            when(join.getArgs()).thenReturn(new Object[]{user, 3, null});
            aspect.before(join);
            aspect.afterReturning(Result.success(rule));
            ArgumentCaptor<AuditLog> ruleLog = ArgumentCaptor.forClass(AuditLog.class);
            verify(audits).addAudit(ruleLog.capture());
            assertEquals("AlarmRule", ruleLog.getValue().getModelType());
            assertEquals(3L, ruleLog.getValue().getModelId());
            assertEquals("Rule", ruleLog.getValue().getModelName());
        }
    }
}
