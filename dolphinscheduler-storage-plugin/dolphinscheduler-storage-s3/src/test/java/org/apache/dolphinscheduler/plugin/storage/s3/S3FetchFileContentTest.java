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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.model.S3Object;

class S3FetchFileContentTest {

    @Test
    void readsUtf8() {
        String path = "dolphinscheduler/default/resources/a.sql";
        S3Object s3Object = new S3Object();
        s3Object.setObjectContent(new ByteArrayInputStream("-- 每日汇总\nselect 1;\n".getBytes(StandardCharsets.UTF_8)));
        AmazonS3 s3Client = mock(AmazonS3.class);
        when(s3Client.getObject("test-bucket", path)).thenReturn(s3Object);

        assertEquals(Arrays.asList("-- 每日汇总", "select 1;"),
                new S3StorageOperator("test-bucket", "/dolphinscheduler", s3Client).fetchFileContent(path, 0, 10));
    }
}
