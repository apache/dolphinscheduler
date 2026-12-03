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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.resources.DeleteResourceRequest;
import org.apache.dolphinscheduler.api.service.impl.ResourcesServiceImpl;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;

import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Deleting a file whose name has no extension, such as {@code README}, from Resource Center.
 * <p> Such a name is also a valid directory name, so the generic {@code exists} lookup appends
 * {@code /} and probes the directory marker instead of the object itself.
 */
@ExtendWith(MockitoExtension.class)
class CosFileDeleteResourceCenterTest {

    private static final String BASE_DIRECTORY = "/tmp/dolphinscheduler";

    private static final String FILE_PATH = "/tmp/dolphinscheduler/default/resources/README";

    @Mock
    private StorageOperator storageOperator;

    @Mock
    private TenantDao tenantDao;

    private ResourcesServiceImpl resourcesService;

    private User loginUser;

    @BeforeEach
    void setup() {
        when(storageOperator.getStorageBaseDirectory()).thenReturn(BASE_DIRECTORY);
        loginUser = new User();
        loginUser.setTenantId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        DeleteResourceDtoValidator deleteResourceDtoValidator =
                new DeleteResourceDtoValidator(storageOperator, tenantDao);
        resourcesService = new ResourcesServiceImpl();
        ReflectionTestUtils.setField(resourcesService, "deleteResourceDtoValidator", deleteResourceDtoValidator);
        ReflectionTestUtils.setField(resourcesService, "storageOperator", storageOperator);
    }

    @Test
    void deleteSucceedsWhenOnlyTheExactObjectExists() {
        when(storageOperator.existsForRecursiveDelete(FILE_PATH, false)).thenReturn(true);

        DeleteResourceRequest deleteRequest = DeleteResourceRequest.builder()
                .loginUser(loginUser)
                .resourceAbsolutePath(FILE_PATH)
                .resourceIsDirectory(false)
                .build();

        assertDoesNotThrow(() -> resourcesService.delete(deleteRequest));
        verify(storageOperator).delete(FILE_PATH, true, false);
        // the generic lookup appends "/" for dotless names and would have missed the object
        verify(storageOperator, never()).exists(FILE_PATH);
    }

    @Test
    void deleteFailsWhenOnlyTheSameNameDirectoryWithChildrenExists() {
        // only "report.sql/child.sql" exists: the slashless delete must not remove that directory
        when(storageOperator.existsForRecursiveDelete(FILE_PATH, false)).thenReturn(false);

        DeleteResourceRequest deleteRequest = DeleteResourceRequest.builder()
                .loginUser(loginUser)
                .resourceAbsolutePath(FILE_PATH)
                .resourceIsDirectory(false)
                .build();

        assertThrowServiceException(
                "Internal Server Error: Thr resource is not exists: " + FILE_PATH,
                () -> resourcesService.delete(deleteRequest));
        verify(storageOperator, never()).delete(FILE_PATH, true, false);
    }

    @Test
    void deleteDirectoryRecursivelySucceedsWhenTheDirectoryIsExplicit() {
        when(storageOperator.existsForRecursiveDelete(FILE_PATH, true)).thenReturn(true);

        DeleteResourceRequest deleteRequest = DeleteResourceRequest.builder()
                .loginUser(loginUser)
                .resourceAbsolutePath(FILE_PATH)
                .resourceIsDirectory(true)
                .build();

        assertDoesNotThrow(() -> resourcesService.delete(deleteRequest));
        verify(storageOperator).delete(FILE_PATH, true, true);
    }
}
