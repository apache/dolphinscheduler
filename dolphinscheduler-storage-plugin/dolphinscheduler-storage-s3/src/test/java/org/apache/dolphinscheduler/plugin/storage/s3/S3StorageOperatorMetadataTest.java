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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;

import org.junit.jupiter.api.Test;

import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.ListObjectsV2Request;
import com.amazonaws.services.s3.model.ListObjectsV2Result;
import com.amazonaws.services.s3.model.ObjectMetadata;
import com.amazonaws.services.s3.model.S3ObjectSummary;

class S3StorageOperatorMetadataTest {

    @Test
    void recursiveListingIncludesRelativePath() {
        AmazonS3 client = mock(AmazonS3.class);
        S3StorageOperator operator = new S3StorageOperator("bucket", "tmp/dolphinscheduler", client);
        String root = "tmp/dolphinscheduler/tenantA/resources";
        S3ObjectSummary summary = new S3ObjectSummary();
        summary.setKey(root + "/scripts/job.sh");
        ListObjectsV2Result page = new ListObjectsV2Result();
        page.getObjectSummaries().add(summary);
        when(client.listObjectsV2(any(ListObjectsV2Request.class))).thenReturn(page);

        StorageEntity file = operator.listFileStorageEntityRecursively(root).get(0);
        assertEquals("scripts/job.sh", file.getRelativePath());
    }

    @Test
    void repeatedLookupsShouldNotOpenObjectStreams() {
        AmazonS3 client = mock(AmazonS3.class);
        S3StorageOperator operator = new S3StorageOperator("bucket", "tmp/dolphinscheduler", client);
        String key = "tmp/dolphinscheduler/default/resources/dir/job.sql";
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(42L);
        when(client.getObjectMetadata("bucket", key)).thenReturn(metadata);

        for (int i = 0; i < 2; i++) {
            StorageEntity file = operator.getStorageEntity(key);
            assertEquals("dir/job.sql", file.getRelativePath());
            assertEquals(42L, file.getSize());
        }
        verify(client, times(2)).getObjectMetadata("bucket", key);
        verify(client, never()).getObject("bucket", key);
    }
}
