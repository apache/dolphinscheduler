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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.service.AlertGroupService;
import org.apache.dolphinscheduler.api.service.SessionService;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.ResourceAdminDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:resource-admin-api;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;"
})
@Transactional
class ResourceAdminControllerTest extends AbstractControllerTest {

    @Autowired
    private AlertGroupService alertGroupService;
    @Autowired
    private ResourceAdminDao adminDao;
    @Autowired
    private SessionService sessionService;
    @Autowired
    private UserDao userDao;

    @Test
    void manageAdministratorsThroughAuthenticatedRequests() throws Exception {
        User member = new User();
        member.setUserName("resource-member");
        member.setUserType(UserType.GENERAL_USER);
        member.setState(1);
        userDao.insert(member);
        String memberSession = sessionService.createSessionIfAbsent(member).getId();

        int groupId = alertGroupService.createAlertGroup(user, "admin-test", "", "").getId();
        String path = "/resource-admins/ALERT_GROUP/" + groupId;
        mockMvc.perform(get(path).header(SESSION_ID, sessionId))
                .andExpect(jsonPath("$.data[0]").value(user.getId()));
        mockMvc.perform(put(path + "/" + member.getId()).header(SESSION_ID, memberSession))
                .andExpect(jsonPath("$.code").value(Status.USER_NO_OPERATION_PERM.getCode()));
        mockMvc.perform(put(path + "/" + member.getId()).header(SESSION_ID, sessionId))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        mockMvc.perform(delete(path + "/" + user.getId()).header(SESSION_ID, memberSession))
                .andExpect(jsonPath("$.code").value(Status.SUCCESS.getCode()));
        mockMvc.perform(get(path).header(SESSION_ID, memberSession))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0]").value(member.getId()));

        alertGroupService.deleteAlertGroupById(user, groupId);
        Assertions.assertTrue(adminDao.listUserIds(ProjectResourceType.ALERT_GROUP, groupId).isEmpty());
    }
}
