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

import org.apache.dolphinscheduler.api.audit.ProjectAuthorizationAuditLogger;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectAuthorizationService;
import org.apache.dolphinscheduler.api.vo.UserSimpleInfoVO;
import org.apache.dolphinscheduler.common.enums.AuditOperationType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.ProjectUserPermission;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ProjectUserPermissionDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;

import java.util.Date;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.NonNull;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectAuthorizationServiceImpl implements ProjectAuthorizationService {

    private final ProjectAuthorizationAuditLogger auditLogger;
    private final UserDao userDao;
    private final ProjectDao projectDao;
    private final ProjectUserPermissionDao userPermissionDao;
    private final ProjectResourceAuthorizationDao resourceAuthorizationDao;

    public ProjectAuthorizationServiceImpl(ProjectDao projectDao,
                                           ProjectUserPermissionDao userPermissionDao,
                                           ProjectResourceAuthorizationDao resourceAuthorizationDao,
                                           UserDao userDao,
                                           ProjectAuthorizationAuditLogger auditLogger) {
        this.auditLogger = auditLogger;
        this.userDao = userDao;
        this.projectDao = projectDao;
        this.userPermissionDao = userPermissionDao;
        this.resourceAuthorizationDao = resourceAuthorizationDao;
    }

    @Override
    public List<UserSimpleInfoVO> queryAssignableMembers(User loginUser, long projectCode) {
        requirePermission(loginUser, projectCode, ProjectPermission.ADMIN);
        return userDao.queryAll().stream().map(UserSimpleInfoVO::new).collect(Collectors.toList());
    }

    @Override
    public Set<ProjectPermission> queryMemberPermissions(User loginUser, long projectCode, int userId) {
        requirePermission(loginUser, projectCode,
                loginUser.getId() == userId ? ProjectPermission.VIEW : ProjectPermission.ADMIN);
        requireUser(userId);
        Set<ProjectPermission> permissions = EnumSet.noneOf(ProjectPermission.class);
        userPermissionDao.queryByProjectAndUser(projectCode, userId)
                .forEach(grant -> permissions.add(grant.getPermission()));
        return permissions;
    }

    @Transactional
    @Override
    public void replaceMemberPermissions(User loginUser, long projectCode, int userId,
                                         Set<ProjectPermission> permissions) {
        replaceMemberPermissions(loginUser, projectCode, userId, permissions, false);
    }

    @Transactional
    @Override
    public void replaceLegacyMemberPermissions(User loginUser, long projectCode, int userId,
                                               Set<ProjectPermission> permissions) {
        replaceMemberPermissions(loginUser, projectCode, userId, permissions, true);
    }

    private void replaceMemberPermissions(User loginUser, long projectCode, int userId,
                                          Set<ProjectPermission> permissions, boolean legacy) {
        requirePermission(loginUser, projectCode, ProjectPermission.ADMIN);
        requireUser(userId);
        if (permissions == null || permissions.stream().anyMatch(java.util.Objects::isNull)) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "permissions");
        }
        Project project = projectDao.queryByCodeForUpdate(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_EXIST);
        }
        Set<ProjectPermission> previousPermissions = EnumSet.noneOf(ProjectPermission.class);
        // Read the current grants after acquiring the project lock, even in a repeatable-read transaction.
        userPermissionDao.queryByProjectAndUserForUpdate(projectCode, userId)
                .forEach(grant -> previousPermissions.add(grant.getPermission()));
        if (legacy && (previousPermissions.contains(ProjectPermission.ADMIN)
                || permissions.contains(ProjectPermission.ADMIN))) {
            throw new ServiceException(Status.PROJECT_ADMIN_REQUIRES_MEMBER_API, String.valueOf(projectCode),
                    String.valueOf(userId));
        }
        userPermissionDao.revokeAllPermissions(projectCode, userId);
        Date now = new Date();
        for (ProjectPermission permission : permissions) {
            ProjectUserPermission grant = new ProjectUserPermission();
            grant.setProjectCode(projectCode);
            grant.setUserId(userId);
            grant.setPermission(permission);
            grant.setCreateTime(now);
            userPermissionDao.insert(grant);
        }
        Map<String, Object> changes = new LinkedHashMap<>();
        changes.put("targetUserId", userId);
        changes.put("before", previousPermissions);
        changes.put("after", EnumSet.copyOf(permissions.isEmpty()
                ? EnumSet.noneOf(ProjectPermission.class)
                : permissions));
        auditLogger.record(loginUser, project, AuditOperationType.UPDATE, "replace-member-permissions", changes);
    }

    private void requireUser(int userId) {
        if (userDao.queryById(userId) == null) {
            throw new ServiceException(Status.USER_NOT_EXIST, userId);
        }
    }

    @Override
    public Project requirePermission(@NonNull User user, long projectCode, @NonNull ProjectPermission permission) {
        Project project = projectDao.queryByCode(projectCode);
        if (project == null) {
            throw new ServiceException(Status.PROJECT_NOT_EXIST);
        }
        if (user.getUserType() != UserType.ADMIN_USER
                && !userPermissionDao.hasPermission(projectCode, user.getId(), permission)) {
            throw new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), projectCode);
        }
        return project;
    }

    @Override
    public void requireResourceUse(@NonNull User user, long projectCode, @NonNull ProjectPermission permission,
                                   @NonNull ProjectResourceType resourceType, @NonNull String resourceKey) {
        requirePermission(user, projectCode, permission);
        if (!resourceAuthorizationDao.isAuthorized(projectCode, resourceType, resourceKey)) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
    }
}
