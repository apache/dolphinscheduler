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

import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

class AlertTemplateDaoTest extends BaseDaoTest {

    @Autowired
    private AlertTemplateDao dao;

    @Test
    void fullH2SchemaSeedsEverySupportedEventAndFormat() {
        for (AlertType type : AlertType.values()) {
            if (type == AlertType.FAULT_TOLERANCE_WARNING) {
                continue;
            }
            for (AlertFormatType format : AlertFormatType.values()) {
                AlertTemplate template = dao.queryBuiltIn(type, format);
                Assertions.assertNotNull(template, type + " " + format);
                Assertions.assertTrue(template.getIsBuiltIn());
                Assertions.assertEquals(type, template.getAlertType());
                Assertions.assertEquals(format, template.getFormatType());
                Assertions.assertTrue(template.getContentTemplate().contains("{{workflowInstanceUrl}}"));
                Assertions.assertTrue(template.getContentTemplate().contains("{{duration}}"));
                if (type.name().startsWith("TASK_")) {
                    Assertions.assertTrue(template.getContentTemplate().contains("{{taskInstanceUrl}}"));
                    Assertions.assertTrue(template.getContentTemplate().contains("{{errorLogSnippet}}"));
                }
            }
        }
        Assertions.assertEquals(36, dao.queryAll().size());
    }

    @Test
    void roundTripsCustomTemplateAndEnforcesUniqueNames() {
        AlertTemplate template = new AlertTemplate();
        template.setTemplateName("custom-template");
        template.setAlertType(AlertType.TASK_FAILURE);
        template.setFormatType(AlertFormatType.MARKDOWN);
        template.setTitleTemplate("{{ruleName}}");
        template.setContentTemplate("{{taskName}}: {{errorLogSnippet}}");
        template.setIsBuiltIn(false);
        template.setDescription("description");
        template.setCreateUserId(1);
        Assertions.assertEquals(1, dao.insert(template));
        Assertions.assertNotNull(template.getId());
        AlertTemplate loaded = dao.queryByName("custom-template");
        Assertions.assertEquals(template.getId(), loaded.getId());
        Assertions.assertEquals(AlertType.TASK_FAILURE, loaded.getAlertType());
        Assertions.assertEquals(AlertFormatType.MARKDOWN, loaded.getFormatType());
        Assertions.assertEquals(template.getContentTemplate(), loaded.getContentTemplate());
        Assertions.assertFalse(loaded.getIsBuiltIn());
        loaded.setContentTemplate("Updated {{taskName}}");
        loaded.setDescription(null);
        Assertions.assertTrue(dao.updateById(loaded));
        Assertions.assertEquals("Updated {{taskName}}", dao.queryById(loaded.getId()).getContentTemplate());
        Assertions.assertNull(dao.queryById(loaded.getId()).getDescription());
        template.setId(null);
        Assertions.assertThrows(DuplicateKeyException.class, () -> dao.insert(template));
        Assertions.assertTrue(dao.deleteById(loaded.getId()));
        Assertions.assertNull(dao.queryByName("custom-template"));
    }
}
