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
import org.apache.dolphinscheduler.api.service.AuditService;
import org.apache.dolphinscheduler.api.service.ResourceAdminService;
import org.apache.dolphinscheduler.common.enums.AuditModelType;
import org.apache.dolphinscheduler.common.enums.AuditOperationType;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.AuditLog;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.ResourceAdminDao;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ResourceAdminServiceImpl implements ResourceAdminService {

    private final ResourceAdminDao adminDao;
    private final AuditService auditService;

    @Override
    @Transactional
    public List<Integer> listAdministrators(User operator, ProjectResourceType type, int resourceId) {
        requireAdministrator(operator, type, resourceId);
        return adminDao.listUserIds(type, resourceId);
    }

    @Override
    @Transactional
    public void grant(User operator, ProjectResourceType type, int resourceId, int userId) {
        requireAdministrator(operator, type, resourceId);
        if (!adminDao.isAdmin(type, resourceId, userId)) {
            addAdministrator(operator, type, resourceId, userId);
        }
    }

    @Override
    @Transactional
    public void revoke(User operator, ProjectResourceType type, int resourceId, int userId) {
        requireAdministrator(operator, type, resourceId);
        if (adminDao.revoke(type, resourceId, userId)) {
            recordChange(operator, type, resourceId, userId, false);
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void assignCreator(User creator, ProjectResourceType type, int resourceId) {
        requireResource(type, resourceId);
        addAdministrator(creator, type, resourceId, creator.getId());
    }

    private void addAdministrator(User operator, ProjectResourceType type, int resourceId, int userId) {
        if (!adminDao.lockUser(userId)) {
            throw new ServiceException(Status.USER_NOT_EXIST, userId);
        }
        adminDao.grant(type, resourceId, userId);
        recordChange(operator, type, resourceId, userId, true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeAll(ProjectResourceType type, int resourceId) {
        adminDao.revokeByResource(type, resourceId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAdministrator(User operator, ProjectResourceType type, int resourceId) {
        requireResource(type, resourceId);
        if (operator.getUserType() != UserType.ADMIN_USER && !adminDao.isAdmin(type, resourceId, operator.getId())) {
            throw new ServiceException(Status.USER_NO_OPERATION_PERM);
        }
    }

    private void requireResource(ProjectResourceType type, int resourceId) {
        if (type == null || resourceId <= 0 || !adminDao.lockResource(type, resourceId)) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
    }

    private void recordChange(User operator, ProjectResourceType type, int resourceId, int userId, boolean granted) {
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("resourceType", type);
        changes.put("targetUserId", userId);
        changes.put("before", !granted);
        changes.put("after", granted);
        AuditLog audit = new AuditLog();
        audit.setUserId(operator.getId());
        audit.setModelType(AuditModelType.RESOURCE.getName());
        audit.setModelId((long) resourceId);
        audit.setModelName(type.name() + ":" + resourceId);
        audit.setOperationType((granted ? AuditOperationType.AUTHORIZE : AuditOperationType.UN_AUTHORIZE).getName());
        audit.setDescription(granted ? "grant-resource-admin" : "revoke-resource-admin");
        audit.setDetail(JSONUtils.toJsonString(changes));
        audit.setCreateTime(new Date());
        auditService.addAudit(audit);
    }
}
