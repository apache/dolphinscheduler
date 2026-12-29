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

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectAlertGroupService;
import org.apache.dolphinscheduler.api.service.ProjectResourceAuthorizationService;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProjectAlertGroupServiceImpl implements ProjectAlertGroupService {

    private final ProjectResourceAuthorizationService authorizationService;
    private final AlertGroupDao groupDao;

    @Override
    public List<AlertGroup> list(User user, long projectCode) {
        List<Integer> ids = authorizationService.queryAuthorizations(user, projectCode, ProjectResourceType.ALERT_GROUP)
                .stream().map(grant -> Integer.valueOf(grant.getResourceKey())).collect(Collectors.toList());
        return ids.isEmpty() ? Collections.emptyList() : groupDao.queryByIds(ids);
    }

    @Override
    @Transactional
    public List<AlertGroup> sync(User user, long projectCode, Set<Integer> alertGroupIds) {
        if (user.getUserType() != UserType.ADMIN_USER) {
            throw new ServiceException(Status.USER_NO_OPERATION_PERM);
        }
        if (alertGroupIds == null || alertGroupIds.stream().anyMatch(id -> id == null || id <= 0)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "alertGroupIds");
        }
        Set<String> desired = alertGroupIds.stream().map(String::valueOf).collect(Collectors.toSet());
        List<ProjectResourceAuthorization> existing =
                authorizationService.queryAuthorizations(user, projectCode, ProjectResourceType.ALERT_GROUP);
        for (String key : desired) {
            authorizationService.grantResource(user, projectCode, ProjectResourceType.ALERT_GROUP, key);
        }
        for (ProjectResourceAuthorization grant : existing) {
            if (!desired.contains(grant.getResourceKey())) {
                authorizationService.revokeResource(user, projectCode, ProjectResourceType.ALERT_GROUP,
                        grant.getResourceKey());
            }
        }
        return list(user, projectCode);
    }
}
