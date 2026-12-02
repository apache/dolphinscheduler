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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.common.constants.TenantConstants;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class TenantExistValidatorTest {

    private static final int BOUND_TENANT_ID = 2;

    private static final String BOUND_TENANT_CODE = "bound-tenant";

    private static final String OTHER_TENANT_CODE = "other-tenant";

    @Mock
    private TenantDao tenantDao;

    private TenantExistValidator tenantExistValidator;

    @BeforeEach
    public void setUp() {
        tenantExistValidator = new TenantExistValidator(tenantDao);
    }

    @Test
    public void testMissingTenantIsRejectedBeforeBindingCheck() {
        when(tenantDao.queryByCode(OTHER_TENANT_CODE)).thenReturn(Optional.empty());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> tenantExistValidator.validate(generalUser(), OTHER_TENANT_CODE));

        assertEquals("Tenant: [other-tenant] not exists", exception.getMessage());
    }

    @Test
    public void testGeneralUserCanUseBoundTenant() {
        when(tenantDao.queryByCode(BOUND_TENANT_CODE))
                .thenReturn(Optional.of(tenant(BOUND_TENANT_ID, BOUND_TENANT_CODE)));

        tenantExistValidator.validate(generalUser(), BOUND_TENANT_CODE);
    }

    @Test
    public void testGeneralUserCanUseDefaultTenantWhenThatIsTheBoundTenant() {
        when(tenantDao.queryByCode(TenantConstants.DEFAULT_TENANT_CODE))
                .thenReturn(Optional.of(tenant(BOUND_TENANT_ID, TenantConstants.DEFAULT_TENANT_CODE)));

        tenantExistValidator.validate(generalUser(), TenantConstants.DEFAULT_TENANT_CODE);
    }

    @Test
    public void testGeneralUserCannotUseUnboundTenant() {
        when(tenantDao.queryByCode(OTHER_TENANT_CODE)).thenReturn(Optional.of(tenant(9, OTHER_TENANT_CODE)));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> tenantExistValidator.validate(generalUser(), OTHER_TENANT_CODE));

        assertEquals(Status.USER_TENANT_NOT_BOUND.getCode(), exception.getCode());
    }

    @Test
    public void testGeneralUserCannotUseDefaultTenantWhenBoundToAnotherTenant() {
        when(tenantDao.queryByCode(TenantConstants.DEFAULT_TENANT_CODE))
                .thenReturn(Optional.of(tenant(1, TenantConstants.DEFAULT_TENANT_CODE)));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> tenantExistValidator.validate(generalUser(), TenantConstants.DEFAULT_TENANT_CODE));

        assertEquals(Status.USER_TENANT_NOT_BOUND.getCode(), exception.getCode());
    }

    @Test
    public void testAdminCanUseAnyExistingTenant() {
        when(tenantDao.queryByCode(OTHER_TENANT_CODE)).thenReturn(Optional.of(tenant(9, OTHER_TENANT_CODE)));

        User admin = generalUser();
        admin.setUserType(UserType.ADMIN_USER);
        admin.setTenantId(BOUND_TENANT_ID);

        tenantExistValidator.validate(admin, OTHER_TENANT_CODE);
    }

    @Test
    public void testNullLoginUserIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> tenantExistValidator.validate(null, BOUND_TENANT_CODE));
    }

    private User generalUser() {
        User user = new User();
        user.setId(7);
        user.setUserName("general");
        user.setUserType(UserType.GENERAL_USER);
        user.setTenantId(BOUND_TENANT_ID);
        return user;
    }

    private Tenant tenant(int id, String tenantCode) {
        Tenant tenant = new Tenant();
        tenant.setId(id);
        tenant.setTenantCode(tenantCode);
        return tenant;
    }
}
