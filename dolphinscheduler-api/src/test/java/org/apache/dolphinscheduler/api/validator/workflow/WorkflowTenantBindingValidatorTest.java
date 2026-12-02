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

package org.apache.dolphinscheduler.api.validator.workflow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.validator.StartParamListValidator;
import org.apache.dolphinscheduler.api.validator.TenantExistValidator;
import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.TenantDao;

import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class WorkflowTenantBindingValidatorTest {

    private static final int BOUND_TENANT_ID = 2;

    private static final String BOUND_TENANT_CODE = "bound-tenant";

    private static final String OTHER_TENANT_CODE = "other-tenant";

    @Mock
    private TenantDao tenantDao;

    private TriggerWorkflowDTOValidator triggerWorkflowDTOValidator;

    private BackfillWorkflowDTOValidator backfillWorkflowDTOValidator;

    @BeforeEach
    public void setUp() {
        TenantExistValidator tenantExistValidator = new TenantExistValidator(tenantDao);
        StartParamListValidator startParamListValidator = new StartParamListValidator();
        triggerWorkflowDTOValidator =
                new TriggerWorkflowDTOValidator(tenantExistValidator, startParamListValidator);
        backfillWorkflowDTOValidator =
                new BackfillWorkflowDTOValidator(tenantExistValidator, startParamListValidator);
    }

    @Test
    public void testGeneralUserCannotStartWorkflowWithUnboundTenant() {
        when(tenantDao.queryByCode(OTHER_TENANT_CODE)).thenReturn(Optional.of(tenant(9, OTHER_TENANT_CODE)));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> triggerWorkflowDTOValidator.validate(trigger(generalUser(), OTHER_TENANT_CODE)));

        assertEquals(Status.USER_TENANT_NOT_BOUND.getCode(), exception.getCode());
    }

    @Test
    public void testGeneralUserCanStartWorkflowWithBoundTenant() {
        when(tenantDao.queryByCode(BOUND_TENANT_CODE))
                .thenReturn(Optional.of(tenant(BOUND_TENANT_ID, BOUND_TENANT_CODE)));

        triggerWorkflowDTOValidator.validate(trigger(generalUser(), BOUND_TENANT_CODE));
    }

    @Test
    public void testAdminCanStartWorkflowWithAnyExistingTenant() {
        when(tenantDao.queryByCode(OTHER_TENANT_CODE)).thenReturn(Optional.of(tenant(9, OTHER_TENANT_CODE)));

        User admin = generalUser();
        admin.setUserType(UserType.ADMIN_USER);

        triggerWorkflowDTOValidator.validate(trigger(admin, OTHER_TENANT_CODE));
    }

    @Test
    public void testGeneralUserCannotBackfillWorkflowWithUnboundTenant() {
        when(tenantDao.queryByCode(OTHER_TENANT_CODE)).thenReturn(Optional.of(tenant(9, OTHER_TENANT_CODE)));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> backfillWorkflowDTOValidator.validate(backfill(generalUser(), OTHER_TENANT_CODE)));

        assertEquals(Status.USER_TENANT_NOT_BOUND.getCode(), exception.getCode());
    }

    @Test
    public void testGeneralUserCanBackfillWorkflowWithBoundTenant() {
        when(tenantDao.queryByCode(BOUND_TENANT_CODE))
                .thenReturn(Optional.of(tenant(BOUND_TENANT_ID, BOUND_TENANT_CODE)));

        backfillWorkflowDTOValidator.validate(backfill(generalUser(), BOUND_TENANT_CODE));
    }

    private TriggerWorkflowDTO trigger(User loginUser, String tenantCode) {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setReleaseState(ReleaseState.ONLINE);
        return TriggerWorkflowDTO.builder()
                .loginUser(loginUser)
                .workflowDefinition(workflowDefinition)
                .execType(CommandType.START_PROCESS)
                .tenantCode(tenantCode)
                .build();
    }

    private BackfillWorkflowDTO backfill(User loginUser, String tenantCode) {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setReleaseState(ReleaseState.ONLINE);
        return BackfillWorkflowDTO.builder()
                .loginUser(loginUser)
                .workflowDefinition(workflowDefinition)
                .execType(CommandType.COMPLEMENT_DATA)
                .tenantCode(tenantCode)
                .backfillParams(BackfillWorkflowDTO.BackfillParamsDTO.builder()
                        .backfillDateList(Collections.singletonList(ZonedDateTime.parse("2026-01-01T00:00:00Z")))
                        .expectedParallelismNumber(1)
                        .build())
                .build();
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
