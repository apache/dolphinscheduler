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

import org.apache.dolphinscheduler.api.dto.resources.DownloadFileDto;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.local.LocalStorageOperator;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Download validation against the default (filesystem) storage, where a real directory exists.
 * <p> The exact-key check alone does not reject directories outside COS, so the validator must still
 * refuse to download a directory before it is recursively copied into temporary storage.
 */
@ExtendWith(MockitoExtension.class)
class LocalFileDownloadResourceCenterTest {

    @TempDir
    Path tempDir;

    @Mock
    private TenantDao tenantDao;

    private String baseDirectory;

    private String resourceDirectory;

    private DownloadFileDtoValidator downloadFileDtoValidator;

    private User loginUser;

    @BeforeEach
    void setup() throws Exception {
        baseDirectory = tempDir.toAbsolutePath() + File.separator;
        // a resource path is <base>/<tenant>/resources/<name>, which resource metadata parsing expects
        resourceDirectory = baseDirectory + "default" + File.separator + "resources" + File.separator;
        Files.createDirectories(tempDir.resolve("default").resolve("resources"));
        loginUser = new User();
        loginUser.setTenantId(1);
        loginUser.setUserType(UserType.ADMIN_USER);
        LocaleContextHolder.setLocale(Locale.ENGLISH);

        downloadFileDtoValidator =
                new DownloadFileDtoValidator(new LocalStorageOperator(baseDirectory), tenantDao);
    }

    @Test
    void downloadRejectsALocalDirectory() throws Exception {
        Files.createDirectory(tempDir.resolve("default").resolve("resources").resolve("report"));
        String directoryPath = resourceDirectory + "report";

        assertThrowServiceException(
                "Internal Server Error: The path is not a file: " + directoryPath,
                () -> downloadFileDtoValidator.validate(buildDto(directoryPath)));
    }

    @Test
    void downloadSucceedsForADotlessLocalFile() throws Exception {
        Files.write(tempDir.resolve("default").resolve("resources").resolve("README"), "readme".getBytes());
        String filePath = resourceDirectory + "README";

        assertDoesNotThrow(() -> downloadFileDtoValidator.validate(buildDto(filePath)));
    }

    private DownloadFileDto buildDto(String fileAbsolutePath) {
        return DownloadFileDto.builder()
                .loginUser(loginUser)
                .fileAbsolutePath(fileAbsolutePath)
                .build();
    }
}
