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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectResourceAuthorizationService;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import org.junit.jupiter.api.Test;

class ProjectAlertGroupApiServiceTest {

    @Test
    void syncUsesCanonicalUnifiedGrantsAndReturnsGroupDetails() {
        ProjectResourceAuthorizationService grants = mock(ProjectResourceAuthorizationService.class);
        AlertGroupDao groups = mock(AlertGroupDao.class);
        ProjectAlertGroupServiceImpl service = new ProjectAlertGroupServiceImpl(grants, groups);
        User user = new User();
        user.setUserType(UserType.ADMIN_USER);
        ProjectResourceAuthorization old = new ProjectResourceAuthorization();
        old.setResourceKey("1");
        when(grants.queryAuthorizations(user, 10L, ProjectResourceType.ALERT_GROUP))
                .thenReturn(Collections.singletonList(old));
        service.sync(user, 10L, new HashSet<>(Arrays.asList(2, 3)));
        verify(grants).grantResource(user, 10L, ProjectResourceType.ALERT_GROUP, "2");
        verify(grants).grantResource(user, 10L, ProjectResourceType.ALERT_GROUP, "3");
        verify(grants).revokeResource(user, 10L, ProjectResourceType.ALERT_GROUP, "1");
        user.setUserType(UserType.GENERAL_USER);
        assertThrows(ServiceException.class, () -> service.sync(user, 10L, Collections.singleton(2)));
    }
}
