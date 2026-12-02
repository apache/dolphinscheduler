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

package org.apache.dolphinscheduler.api.validator;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

/**
 * Validates that a tenant exists, and that the login user is allowed to run as that tenant.
 * <p>
 * {@link #validate(String)} only checks existence. {@link #validate(User, String)} also enforces the user-tenant
 * binding: an administrator may use any existing tenant, and a general user may use only the tenant stored on the
 * user. There is no separate tenant-grant relation.
 * </p>
 */
@Slf4j
@Component
public class TenantExistValidator implements IValidator<String> {

    private final TenantDao tenantDao;

    public TenantExistValidator(TenantDao tenantDao) {
        this.tenantDao = tenantDao;
    }

    @Override
    public void validate(String tenantCode) {
        queryExistingTenant(tenantCode);
    }

    /**
     * Require the tenant to exist and to be usable by {@code loginUser}.
     * <p>
     * A missing tenant is rejected before the binding check, including when the caller omitted {@code tenantCode} and
     * the API substituted the built-in {@code default} tenant. That code remains valid for an administrator and for a
     * general user who is bound to it.
     * </p>
     */
    public void validate(User loginUser, String tenantCode) {
        if (loginUser == null) {
            throw new IllegalArgumentException("login user should not be null");
        }
        Tenant tenant = queryExistingTenant(tenantCode);
        if (loginUser.getUserType() == UserType.ADMIN_USER) {
            return;
        }
        if (tenant.getId() == null || tenant.getId() != loginUser.getTenantId()) {
            throw new ServiceException(Status.USER_TENANT_NOT_BOUND, loginUser.getUserName(), tenantCode);
        }
    }

    private Tenant queryExistingTenant(String tenantCode) {
        return tenantDao.queryByCode(tenantCode)
                .orElseThrow(() -> new IllegalArgumentException(String.format("Tenant: [%s] not exists", tenantCode)));
    }
}
