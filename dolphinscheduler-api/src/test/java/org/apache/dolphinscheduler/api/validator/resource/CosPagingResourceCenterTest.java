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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.resources.PagingResourceItemRequest;
import org.apache.dolphinscheduler.api.service.impl.ResourcesServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.vo.ResourceItemVO;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Paging a path whose name is also a valid directory name, such as {@code README}.
 * <p> The resource type is optional: folder navigation declares it, while an API client which pages
 * an existing file keeps the exact-file lookup.
 */
@ExtendWith(MockitoExtension.class)
class CosPagingResourceCenterTest {

    private static final String BASE_DIRECTORY = "/tmp/dolphinscheduler";

    private static final String README_PATH = "/tmp/dolphinscheduler/default/resources/README";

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

        resourcesService = new ResourcesServiceImpl();
        ReflectionTestUtils.setField(resourcesService, "storageOperator", storageOperator);
        ReflectionTestUtils.setField(resourcesService, "pagingResourceItemRequestTransformer",
                new PagingResourceItemRequestTransformer(storageOperator, tenantDao));
        ReflectionTestUtils.setField(resourcesService, "createDirectoryDtoValidator",
                new CreateDirectoryDtoValidator(storageOperator, tenantDao));
    }

    @Test
    void pagingADirectoryListsItsChildren() {
        when(storageOperator.listStorageEntity(README_PATH, true))
                .thenReturn(Collections.singletonList(
                        buildEntity(README_PATH + "/child.sql", README_PATH, "child.sql", false)));

        PageInfo<ResourceItemVO> pageInfo = resourcesService.pagingResourceItem(buildRequest(true));

        verify(storageOperator).listStorageEntity(README_PATH, true);
        verify(storageOperator, never()).listStorageEntity(README_PATH);
        assertThat(pageInfo.getTotalList())
                .extracting(ResourceItemVO::getFullName)
                .containsExactly(README_PATH + "/child.sql");
    }

    @Test
    void pagingAFileKeepsTheExactFileLookup() {
        when(storageOperator.listStorageEntity(README_PATH))
                .thenReturn(Collections.singletonList(
                        buildEntity(README_PATH, BASE_DIRECTORY + "/default/resources", "README", false)));

        PageInfo<ResourceItemVO> pageInfo = resourcesService.pagingResourceItem(buildRequest(null));

        // an API client which does not declare the type still pages the file entry itself
        verify(storageOperator).listStorageEntity(README_PATH);
        verify(storageOperator, never()).listStorageEntity(README_PATH, true);
        assertThat(pageInfo.getTotalList())
                .extracting(ResourceItemVO::getFullName)
                .containsExactly(README_PATH);
    }

    private PagingResourceItemRequest buildRequest(Boolean resourceIsDirectory) {
        return PagingResourceItemRequest.builder()
                .loginUser(loginUser)
                .resourceAbsolutePath(README_PATH)
                .resourceType(ResourceType.FILE)
                .resourceNameKeyWord("")
                .resourceIsDirectory(resourceIsDirectory)
                .pageNo(1)
                .pageSize(10)
                .build();
    }

    private StorageEntity buildEntity(String fullName, String pfullName, String fileName, boolean isDirectory) {
        return StorageEntity.builder()
                .fullName(fullName)
                .pfullName(pfullName)
                .fileName(fileName)
                .isDirectory(isDirectory)
                .type(ResourceType.FILE)
                .build();
    }
}
