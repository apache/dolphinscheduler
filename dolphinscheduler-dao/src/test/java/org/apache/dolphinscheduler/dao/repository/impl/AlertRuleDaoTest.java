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

package org.apache.dolphinscheduler.dao.repository.impl;

import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

class AlertRuleDaoTest extends BaseDaoTest {

    @Autowired
    private AlertRuleDao dao;

    @Test
    void roundTripsRulesAndFiltersEnabledRules() {
        AlertRule rule = new AlertRule();
        rule.setRuleName("task-failure-rule");
        rule.setScopeType(AlertRuleScopeType.WORKFLOW);
        rule.setProjectCode(100L);
        rule.setWorkflowCodes("[200,201]");
        rule.setEventTypes("[\"TASK_FAILURE\"]");
        rule.setConditionConfig("{\"retryTimes\":2}");
        rule.setSeverity(AlertSeverity.CRITICAL);
        rule.setAlertGroupId(1);
        rule.setTemplateId(2);
        rule.setChannelTemplateOverrides("{\"1\":3}");
        rule.setEnabled(true);
        rule.setCreateUserId(1);
        rule.setDescription("Rule description");
        Assertions.assertEquals(1, dao.insert(rule));
        AlertRule loaded = dao.queryByName(rule.getRuleName());
        Assertions.assertEquals(rule.getId(), loaded.getId());
        Assertions.assertEquals(rule.getScopeType(), loaded.getScopeType());
        Assertions.assertEquals(rule.getSeverity(), loaded.getSeverity());
        Assertions.assertEquals(rule.getWorkflowCodes(), loaded.getWorkflowCodes());
        Assertions.assertEquals(rule.getConditionConfig(), loaded.getConditionConfig());
        Assertions.assertEquals(rule.getChannelTemplateOverrides(), loaded.getChannelTemplateOverrides());
        Assertions.assertEquals(1, dao.queryEnabled().size());
        loaded.setEnabled(false);
        loaded.setDescription(null);
        loaded.setTemplateId(null);
        loaded.setChannelTemplateOverrides(null);
        Assertions.assertTrue(dao.updateById(loaded));
        Assertions.assertTrue(dao.queryEnabled().isEmpty());
        Assertions.assertNull(dao.queryById(rule.getId()).getDescription());
        Assertions.assertNull(dao.queryById(rule.getId()).getTemplateId());
        Assertions.assertNull(dao.queryById(rule.getId()).getChannelTemplateOverrides());
        rule.setId(null);
        Assertions.assertThrows(DuplicateKeyException.class, () -> dao.insert(rule));
        Assertions.assertTrue(dao.deleteById(loaded.getId()));
        Assertions.assertNull(dao.queryByName(rule.getRuleName()));
    }

    @Test
    void deletingAProjectRemovesItsScopedTemplateReferencesOnly() {
        AlertRule project = new AlertRule();
        project.setRuleName("project 🚨");
        project.setScopeType(AlertRuleScopeType.PROJECT);
        project.setProjectCode(123L);
        project.setEventTypes("[\"TASK_RESULT\"]");
        project.setTemplateId(88);
        project.setEnabled(true);
        project.setAlertGroupId(1);
        dao.insert(project);
        Assertions.assertEquals("project 🚨", dao.queryById(project.getId()).getRuleName());
        Assertions.assertEquals(1, dao.queryEnabled().size());
        dao.deleteByProjectCode(123L);
        Assertions.assertNull(dao.queryById(project.getId()));
        Assertions.assertTrue(dao.queryEnabled().isEmpty());
    }

    @Test
    void globalRuleDoesNotRequireAProject() {
        AlertRule rule = new AlertRule();
        rule.setRuleName("global-rule");
        rule.setScopeType(AlertRuleScopeType.GLOBAL);
        rule.setEventTypes("[\"TASK_FAILURE\"]");
        rule.setSeverity(AlertSeverity.INFO);
        rule.setEnabled(true);
        rule.setAlertGroupId(1);
        dao.insert(rule);
        Assertions.assertNull(dao.queryById(rule.getId()).getProjectCode());
    }
}
