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

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertDoesNotThrow;
import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowServiceException;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.resources.DownloadFileDto;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;

import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Downloading a file whose name has no extension, such as {@code README}, from Resource Center.
 * <p> Such a name used to be rejected by the extension check and looked up as {@code README/}.
 */
@ExtendWith(MockitoExtension.class)
class CosFileDownloadResourceCenterTest {

    private static final String BASE_DIRECTORY = "/tmp/dolphinscheduler";

    private static final String FILE_PATH = "/tmp/dolphinscheduler/default/resources/README";

    @Mock
    private StorageOperator storageOperator;

    @Mock
    private TenantDao tenantDao;

    private DownloadFileDtoValidator downloadFileDtoValidator;

    private User loginUser;

    @BeforeEach
    void setup() {
        when(storageOperator.getStorageBaseDirectory()).thenReturn(BASE_DIRECTORY);
        loginUser = new User();
        loginUser.setTenantId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        downloadFileDtoValidator = new DownloadFileDtoValidator(storageOperator, tenantDao);
    }

    @Test
    void downloadSucceedsForADotlessFile() {
        when(storageOperator.existsForRecursiveDelete(FILE_PATH, false)).thenReturn(true);
        when(storageOperator.getStorageEntity(FILE_PATH)).thenReturn(fileEntity());

        assertDoesNotThrow(() -> downloadFileDtoValidator.validate(buildDto()));
        verify(storageOperator).existsForRecursiveDelete(FILE_PATH, false);
    }

    @Test
    void downloadFailsWhenOnlyTheSameNameDirectoryExists() {
        when(storageOperator.existsForRecursiveDelete(FILE_PATH, false)).thenReturn(false);

        assertThrowServiceException(
                "Internal Server Error: Thr resource is not exists: " + FILE_PATH,
                () -> downloadFileDtoValidator.validate(buildDto()));
    }

    private StorageEntity fileEntity() {
        return StorageEntity.builder()
                .fullName(FILE_PATH)
                .fileName("README")
                .isDirectory(false)
                .build();
    }

    private DownloadFileDto buildDto() {
        return DownloadFileDto.builder()
                .loginUser(loginUser)
                .fileAbsolutePath(FILE_PATH)
                .build();
    }
}
