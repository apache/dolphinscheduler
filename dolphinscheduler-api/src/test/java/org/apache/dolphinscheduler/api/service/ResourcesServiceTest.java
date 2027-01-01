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

package org.apache.dolphinscheduler.api.service;

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowsServiceException;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.resources.CreateDirectoryRequest;
import org.apache.dolphinscheduler.api.dto.resources.CreateFileFromContentRequest;
import org.apache.dolphinscheduler.api.enums.TenantStatus;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.impl.ResourcesServiceImpl;
import org.apache.dolphinscheduler.api.validator.resource.CreateDirectoryRequestTransformer;
import org.apache.dolphinscheduler.api.validator.resource.FileFromContentRequestTransformer;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.text.MessageFormat;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ResourcesServiceTest {

    @Mock
    private TenantDao tenantDao;
    @Mock
    private UserDao userDao;
    @Mock
    private StorageOperator storageOperator;
    @InjectMocks
    private ResourcesServiceImpl resources;
    @InjectMocks
    private CreateDirectoryRequestTransformer directoryTransformer;

    private final User user = new User();

    @BeforeEach
    void setUp() {
        user.setId(1);
        user.setTenantId(42);
        when(tenantDao.queryOptionalById(42)).thenReturn(Optional.empty());
    }

    @Test
    void queryFilesReportsMissingTenantId() {
        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> resources.queryResourceFiles(user, ResourceType.FILE));
        Assertions.assertEquals("Tenant-002", error.getCode());
        Assertions.assertEquals(MessageFormat.format(TenantStatus.TENANT_NOT_EXIST.getMsg(), 42), error.getMessage());
    }

    @Test
    void queryBaseDirectoryReportsMissingLoginTenant() {
        when(userDao.queryById(1)).thenReturn(user);
        assertThrowsServiceException(TenantStatus.CURRENT_LOGIN_USER_TENANT_NOT_EXIST,
                () -> resources.queryResourceBaseDir(user, ResourceType.FILE));
    }

    @Test
    void creatingResourcesRequiresLoginTenant() {
        CreateDirectoryRequest directory = CreateDirectoryRequest.builder()
                .loginUser(user).type(ResourceType.FILE).parentAbsoluteDirectory("/").directoryName("dir").build();
        assertThrowsServiceException(TenantStatus.CURRENT_LOGIN_USER_TENANT_NOT_EXIST,
                () -> directoryTransformer.transform(directory));

        FileFromContentRequestTransformer fileTransformer =
                new FileFromContentRequestTransformer(tenantDao, storageOperator);
        CreateFileFromContentRequest file = CreateFileFromContentRequest.builder()
                .loginUser(user).type(ResourceType.FILE).parentAbsoluteDirectory("/")
                .fileName("a.txt").fileContent("text").build();
        assertThrowsServiceException(TenantStatus.CURRENT_LOGIN_USER_TENANT_NOT_EXIST,
                () -> fileTransformer.transform(file));
    }
}
