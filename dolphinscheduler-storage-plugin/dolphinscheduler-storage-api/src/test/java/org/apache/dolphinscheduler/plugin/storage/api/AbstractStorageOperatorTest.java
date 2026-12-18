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

package org.apache.dolphinscheduler.plugin.storage.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import org.apache.dolphinscheduler.common.utils.FileUtils;

import org.junit.jupiter.api.Test;

class AbstractStorageOperatorTest {

    @Test
    void testGetResourceMetaDataWithLocalPath() {
        assertResourceDirectoryBoundary("/dolphinscheduler", "/dolphinscheduler");
    }

    @Test
    void testGetResourceMetaDataWithTrailingSeparator() {
        assertResourceDirectoryBoundary("/dolphinscheduler/", "/dolphinscheduler");
    }

    @Test
    void testGetResourceMetaDataWithHdfsUri() {
        assertResourceDirectoryBoundary("hdfs://namenode/dolphinscheduler", "hdfs://namenode/dolphinscheduler");
    }

    @Test
    void testGetResourceMetaDataWithObjectKey() {
        assertResourceDirectoryBoundary("dolphinscheduler", "dolphinscheduler");
    }

    @Test
    void testNullResourcePath() {
        StorageOperator storageOperator = mock(StorageOperator.class, CALLS_REAL_METHODS);
        when(storageOperator.getStorageBaseDirectory()).thenReturn("/dolphinscheduler");
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> storageOperator.isResourcePathUnderStorageBaseDirectory(null));
        assertEquals("Resource path should not be empty", exception.getMessage());
    }

    @Test
    void testEmptyResourcePath() {
        StorageOperator storageOperator = mock(StorageOperator.class, CALLS_REAL_METHODS);
        when(storageOperator.getStorageBaseDirectory()).thenReturn("/dolphinscheduler");
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> storageOperator.isResourcePathUnderStorageBaseDirectory(""));
        assertEquals("Resource path should not be empty", exception.getMessage());
    }

    @Test
    void testNullStorageBaseDirectory() {
        StorageOperator storageOperator = mock(StorageOperator.class, CALLS_REAL_METHODS);
        when(storageOperator.getStorageBaseDirectory()).thenReturn(null);
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> storageOperator.isResourcePathUnderStorageBaseDirectory("/dolphinscheduler/default/resources"));
        assertEquals("Storage base directory should not be empty", exception.getMessage());
    }

    @Test
    void testEmptyStorageBaseDirectory() {
        StorageOperator storageOperator = mock(StorageOperator.class, CALLS_REAL_METHODS);
        when(storageOperator.getStorageBaseDirectory()).thenReturn("");
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> storageOperator.isResourcePathUnderStorageBaseDirectory("/dolphinscheduler/default/resources"));
        assertEquals("Storage base directory should not be empty", exception.getMessage());
    }

    @Test
    void testBothPathsEmpty() {
        StorageOperator storageOperator = mock(StorageOperator.class, CALLS_REAL_METHODS);
        when(storageOperator.getStorageBaseDirectory()).thenReturn("");
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> storageOperator.isResourcePathUnderStorageBaseDirectory(""));
        assertEquals("Resource path should not be empty", exception.getMessage());
    }

    private void assertResourceDirectoryBoundary(String baseDirectory, String baseWithoutSeparator) {
        StorageOperator storageOperator = mock(AbstractStorageOperator.class,
                withSettings().useConstructor(baseDirectory).defaultAnswer(CALLS_REAL_METHODS));
        String resourcePath = FileUtils.concatFilePath(baseWithoutSeparator, "default", "resources", "config.yaml");
        String siblingResourcePath = FileUtils.concatFilePath(baseWithoutSeparator + "-sibling", "default", "resources",
                "config.yaml");

        ResourceMetadata metadata = storageOperator.getResourceMetaData(resourcePath);
        assertEquals("default", metadata.getTenant());
        assertEquals("config.yaml", metadata.getResourceRelativePath());
        assertThrows(IllegalArgumentException.class, () -> storageOperator.getResourceMetaData(siblingResourcePath));
        assertThrows(IllegalArgumentException.class,
                () -> storageOperator.getResourceMetaData("other" + resourcePath));
    }
}
