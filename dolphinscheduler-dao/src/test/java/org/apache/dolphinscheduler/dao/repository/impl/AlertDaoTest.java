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

import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertSendStatus;
import org.apache.dolphinscheduler.dao.mapper.AlertMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertSendStatusMapper;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

class AlertDaoTest extends BaseDaoTest {

    @Autowired
    private AlertDao alertDao;

    @Autowired
    private AlertMapper alertMapper;

    @Autowired
    private AlertSendStatusMapper sendStatusMapper;

    @Test
    void legacySqlLinkageRoundTripsAndWorkflowDeletionRemovesAlertsAndSendStatuses() {
        Alert first = Alert.builder().title("SQL result").content("[{\"value\":42}]")
                .alertType(AlertType.TASK_RESULT).alertStatus(AlertStatus.WAIT_EXECUTION).alertGroupId(1)
                .projectCode(100L).workflowDefinitionCode(200L).workflowInstanceId(300).taskInstanceId(400).build();
        Assertions.assertEquals(1, alertDao.addAlert(first));
        Alert loaded = alertMapper.selectById(first.getId());
        Assertions.assertEquals(100L, loaded.getProjectCode());
        Assertions.assertEquals(200L, loaded.getWorkflowDefinitionCode());
        Assertions.assertEquals(300, loaded.getWorkflowInstanceId());
        Assertions.assertEquals(400, loaded.getTaskInstanceId());
        Assertions.assertNull(loaded.getEventContext());
        Assertions.assertEquals(first.getContent(), loaded.getContent());
        Assertions.assertEquals(1,
                alertDao.addAlertSendStatus(AlertStatus.EXECUTION_SUCCESS, "sent", first.getId(), 1));
        Alert second = Alert.builder().title(first.getTitle()).content(first.getContent())
                .alertType(AlertType.TASK_RESULT).alertStatus(AlertStatus.WAIT_EXECUTION).alertGroupId(1)
                .projectCode(100L).workflowDefinitionCode(200L).workflowInstanceId(301).taskInstanceId(401).build();
        Assertions.assertEquals(1, alertDao.addAlert(second));
        Assertions.assertNotEquals(first.getSign(), second.getSign());
        Assertions.assertEquals(1,
                alertDao.addAlertSendStatus(AlertStatus.EXECUTION_SUCCESS, "sent", second.getId(), 1));
        alertDao.deleteByWorkflowInstanceId(300);
        Assertions.assertNull(alertMapper.selectById(first.getId()));
        Assertions.assertEquals(0L, sendStatusMapper.selectCount(new QueryWrapper<AlertSendStatus>()
                .eq("alert_id", first.getId())));
        Assertions.assertNotNull(alertMapper.selectById(second.getId()));
        Assertions.assertEquals(1L, sendStatusMapper.selectCount(new QueryWrapper<AlertSendStatus>()
                .eq("alert_id", second.getId())));
    }

    @Test
    void testAlertDao() {
        Alert alert = new Alert();
        alert.setTitle("Mysql Exception");
        alert.setContent("[\"alarm time：2018-02-05\", \"service name：MYSQL_ALTER\", \"alarm name：MYSQL_ALTER_DUMP\", "
                + "\"get the alarm exception.！，interface error，exception information：timed out\", \"request address：http://blog.csdn.net/dreamInTheWorld/article/details/78539286\"]");
        alert.setAlertGroupId(1);
        alert.setAlertStatus(AlertStatus.WAIT_EXECUTION);
        alertDao.addAlert(alert);

        List<Alert> alerts = alertDao.listPendingAlerts(-1);
        Assertions.assertNotNull(alerts);
        Assertions.assertNotEquals(0, alerts.size());
    }

    @Test
    void testAddAlertSendStatus() {
        int insertCount = alertDao.addAlertSendStatus(AlertStatus.EXECUTION_SUCCESS, "success", 1, 1);
        Assertions.assertEquals(1, insertCount);
    }

}
