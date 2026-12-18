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

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.resources.DownloadFileDto;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;

import org.junit.jupiter.api.Test;

class DownloadFileDtoValidatorTest {

    @Test
    void testValidateRejectsSiblingBeforeCheckingStorage() {
        StorageOperator storageOperator = mock(StorageOperator.class, CALLS_REAL_METHODS);
        when(storageOperator.getStorageBaseDirectory()).thenReturn("/tmp/dolphinscheduler");
        DownloadFileDtoValidator validator = new DownloadFileDtoValidator(storageOperator, mock(TenantDao.class));
        DownloadFileDto request = DownloadFileDto.builder()
                .fileAbsolutePath("/tmp/dolphinscheduler-sibling/default/resources/config.yaml")
                .build();

        assertThrows(ServiceException.class, () -> validator.validate(request));
        verify(storageOperator, never()).exists(anyString());
    }
}
