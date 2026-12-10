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

package org.apache.dolphinscheduler.plugin.storage.s3;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.FileAlreadyExistsException;

import org.junit.jupiter.api.Test;

import com.amazonaws.services.s3.AmazonS3;

class S3StorageOperatorCopyOverwriteRegressionTest {

    @Test
    void doesNotReplaceExistingDestinationWhenOverwriteIsFalse() {
        AmazonS3 s3 = mock(AmazonS3.class);
        when(s3.doesObjectExist("bucket", "base/tenant/resources/existing.sql")).thenReturn(true);
        S3StorageOperator operator = new S3StorageOperator("bucket", "base", s3);

        assertThrows(FileAlreadyExistsException.class,
                () -> operator.copy("base/tenant/resources/source.sql", "base/tenant/resources/existing.sql", true,
                        false));

        verify(s3, never()).copyObject("bucket", "base/tenant/resources/source.sql", "bucket",
                "base/tenant/resources/existing.sql");
        verify(s3, never()).deleteObject("bucket", "base/tenant/resources/source.sql");
    }

    @Test
    void replacesExistingDestinationWhenOverwriteIsTrue() {
        AmazonS3 s3 = mock(AmazonS3.class);
        when(s3.doesObjectExist("bucket", "base/tenant/resources/existing.sql")).thenReturn(true);
        S3StorageOperator operator = new S3StorageOperator("bucket", "base", s3);

        operator.copy("base/tenant/resources/source.sql", "base/tenant/resources/existing.sql", false, true);

        verify(s3).copyObject("bucket", "base/tenant/resources/source.sql", "bucket",
                "base/tenant/resources/existing.sql");
    }

    @Test
    void copiesToAbsentDestinationWhenOverwriteIsFalse() {
        AmazonS3 s3 = mock(AmazonS3.class);
        when(s3.doesObjectExist("bucket", "base/tenant/resources/new.sql")).thenReturn(false);
        S3StorageOperator operator = new S3StorageOperator("bucket", "base", s3);

        operator.copy("base/tenant/resources/source.sql", "base/tenant/resources/new.sql", false, false);

        verify(s3).copyObject("bucket", "base/tenant/resources/source.sql", "bucket",
                "base/tenant/resources/new.sql");
    }
}
