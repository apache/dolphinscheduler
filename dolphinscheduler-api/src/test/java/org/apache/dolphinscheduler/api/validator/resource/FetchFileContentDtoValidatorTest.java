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

package org.apache.dolphinscheduler.api.validator.resource;

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowServiceException;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.AssertionsHelper;
import org.apache.dolphinscheduler.api.dto.resources.FetchFileContentDto;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.i18n.LocaleContextHolder;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class FetchFileContentDtoValidatorTest {

    @Mock
    private StorageOperator storageOperator;

    @Mock
    private TenantDao tenantDao;

    @InjectMocks
    private FetchFileContentDtoValidator fetchFileContentDtoValidator;

    private static final String BASE_DIRECTORY = "/tmp/dolphinscheduler";

    private User loginUser;

    @BeforeEach
    public void setup() {
        when(storageOperator.getStorageBaseDirectory()).thenReturn(BASE_DIRECTORY);
        loginUser = new User();
        loginUser.setId(1);
        LocaleContextHolder.setLocale(Locale.ENGLISH);
    }

    @Test
    void testValidate_skipLineNumInvalid() {
        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp")
                .skipLineNum(-1)
                .limit(-1)
                .build();
        assertThrowServiceException(
                "Internal Server Error: skipLineNum must be greater than or equal to 0",
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));

    }

    @Test
    void testValidate_limitInvalid() {
        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp")
                .skipLineNum(0)
                .limit(0)
                .build();
        assertThrowServiceException(
                "Internal Server Error: limit must be -1 or greater than 0",
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));
    }

    @Test
    void testValidate_notUnderBaseDirectory() {
        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp")
                .skipLineNum(0)
                .limit(-1)
                .build();
        assertThrowServiceException(
                "Internal Server Error: Invalidated resource path: /tmp",
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));

    }

    @Test
    public void testValidate_filePathContainsIllegalSymbolic() {
        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp/dolphinscheduler/default/resources/..")
                .skipLineNum(0)
                .limit(-1)
                .build();
        assertThrowServiceException(
                "Internal Server Error: Invalidated resource path: /tmp/dolphinscheduler/default/resources/..",
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));
    }

    @Test
    public void testValidate_IsNotFile() {
        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp/dolphinscheduler/default/resources/a")
                .skipLineNum(0)
                .limit(-1)
                .build();
        assertThrowServiceException(
                "Internal Server Error: The path is not a file: /tmp/dolphinscheduler/default/resources/a",
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));
    }

    @Test
    public void testValidate_fileNoPermission() {
        Tenant tenant = new Tenant();
        tenant.setTenantCode("test");
        when(tenantDao.queryByUserPermission(loginUser.getId(), ProjectPermission.VIEW))
                .thenReturn(Collections.singletonList(tenant));
        when(storageOperator.getStorageBaseDirectory(tenant.getTenantCode(), ResourceType.FILE))
                .thenReturn(BASE_DIRECTORY + "/" + tenant.getTenantCode() + "/resources");

        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp/dolphinscheduler/default/resources/a.sql")
                .skipLineNum(0)
                .limit(-1)
                .build();
        assertThrowServiceException(
                Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getMsg(),
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));
    }

    @Test
    void validate_fileExtensionInvalid() {
        Tenant tenant = new Tenant();
        tenant.setTenantCode("default");
        when(tenantDao.queryByUserPermission(loginUser.getId(), ProjectPermission.VIEW))
                .thenReturn(Collections.singletonList(tenant));
        when(storageOperator.getStorageBaseDirectory(tenant.getTenantCode(), ResourceType.FILE))
                .thenReturn(BASE_DIRECTORY + "/" + tenant.getTenantCode() + "/resources");

        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp/dolphinscheduler/default/resources/a.jar")
                .skipLineNum(0)
                .limit(-1)
                .build();
        when(storageOperator.exists(fetchFileContentDto.getResourceFileAbsolutePath())).thenReturn(false);
        assertThrowServiceException(
                "Internal Server Error: The file type: jar cannot be fetched",
                () -> fetchFileContentDtoValidator.validate(fetchFileContentDto));
    }

    @Test
    void validate() {
        Tenant tenant = new Tenant();
        tenant.setTenantCode("default");
        when(tenantDao.queryByUserPermission(loginUser.getId(), ProjectPermission.VIEW))
                .thenReturn(Collections.singletonList(tenant));
        when(storageOperator.getStorageBaseDirectory(tenant.getTenantCode(), ResourceType.FILE))
                .thenReturn(BASE_DIRECTORY + "/" + tenant.getTenantCode() + "/resources");

        FetchFileContentDto fetchFileContentDto = FetchFileContentDto.builder()
                .loginUser(loginUser)
                .resourceFileAbsolutePath("/tmp/dolphinscheduler/default/resources/a.sql")
                .skipLineNum(0)
                .limit(-1)
                .build();
        when(storageOperator.exists(fetchFileContentDto.getResourceFileAbsolutePath())).thenReturn(false);
        AssertionsHelper.assertDoesNotThrow(() -> fetchFileContentDtoValidator.validate(fetchFileContentDto));
    }
}
