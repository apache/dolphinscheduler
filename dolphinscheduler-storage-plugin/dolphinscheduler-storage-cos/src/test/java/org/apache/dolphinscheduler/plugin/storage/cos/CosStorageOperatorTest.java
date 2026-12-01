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

package org.apache.dolphinscheduler.plugin.storage.cos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.utils.FileUtils;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.model.COSObjectSummary;
import com.qcloud.cos.model.DeleteObjectsRequest;
import com.qcloud.cos.model.DeleteObjectsResult;
import com.qcloud.cos.model.ListObjectsRequest;
import com.qcloud.cos.model.ObjectListing;
import com.qcloud.cos.transfer.TransferManager;

@ExtendWith(MockitoExtension.class)
public class CosStorageOperatorTest {

    private static final String BUCKET = "test-bucket";

    private static final String UPLOAD_PATH =
            FileUtils.concatFilePath("tmp", "dolphinscheduler");

    private static final String RESOURCE_DIR =
            FileUtils.concatFilePath("tmp", "dolphinscheduler", "default", "resources") + File.separator;

    private static final String DIRECTORY =
            FileUtils.concatFilePath("tmp", "dolphinscheduler", "default", "resources", "dir1");

    private COSClient mockCosClient;
    private CosStorageOperator cosStorageOperator;

    @BeforeEach
    public void setUp() {
        try (
                MockedConstruction<TransferManager> ignored = Mockito.mockConstruction(TransferManager.class);
                MockedConstruction<COSClient> construction = Mockito.mockConstruction(COSClient.class,
                        (mock, context) -> {
                            when(mock.doesBucketExist(BUCKET)).thenReturn(true);
                            lenient().when(mock.deleteObjects(any(DeleteObjectsRequest.class)))
                                    .thenAnswer(invocation -> {
                                        DeleteObjectsRequest request = invocation.getArgument(0);
                                        List<DeleteObjectsResult.DeletedObject> deletedList = new ArrayList<>();
                                        for (DeleteObjectsRequest.KeyVersion kv : request.getKeys()) {
                                            DeleteObjectsResult.DeletedObject deletedObject =
                                                    new DeleteObjectsResult.DeletedObject();
                                            deletedObject.setKey(kv.getKey());
                                            deletedList.add(deletedObject);
                                        }
                                        return new DeleteObjectsResult(deletedList);
                                    });
                        })) {
            CosStorageProperties properties = CosStorageProperties.builder()
                    .region("ap-guangzhou")
                    .accessKeyId("testAccessKey")
                    .accessKeySecret("testSecretKey")
                    .bucketName(BUCKET)
                    .resourceUploadPath(UPLOAD_PATH)
                    .build();
            cosStorageOperator = new CosStorageOperator(properties);
            mockCosClient = construction.constructed().get(0);
        }
    }

    private String toCosDirKey(String absolutePath) {
        String key = absolutePath.replace(File.separatorChar, '/');
        return key.endsWith("/") ? key : key + "/";
    }

    private String toCosKey(String absolutePath) {
        return absolutePath.replace(File.separatorChar, '/');
    }

    private ObjectListing mockObjectListing(List<COSObjectSummary> summaries, List<String> commonPrefixes,
                                            boolean truncated, String nextMarker) {
        ObjectListing objectListing = new ObjectListing();
        objectListing.getObjectSummaries().addAll(summaries);
        objectListing.setCommonPrefixes(commonPrefixes);
        objectListing.setTruncated(truncated);
        objectListing.setNextMarker(nextMarker);
        return objectListing;
    }

    private ObjectListing listResult(boolean truncated, String nextMarker, String... keys) {
        ObjectListing result = new ObjectListing();
        result.setTruncated(truncated);
        result.setNextMarker(nextMarker);
        for (String key : keys) {
            result.getObjectSummaries().add(createSummary(key, 1L));
        }
        return result;
    }

    private COSObjectSummary createSummary(String key, long size) {
        COSObjectSummary summary = new COSObjectSummary();
        summary.setKey(key);
        summary.setSize(size);
        summary.setLastModified(new Date());
        return summary;
    }

    @Test
    public void testListStorageEntity_followsNextMarkerAcrossPages() {
        ObjectListing firstPage = mockObjectListing(
                Collections.singletonList(createSummary(RESOURCE_DIR + "page1.sql", 1L)),
                Collections.singletonList(RESOURCE_DIR + "dir1/"),
                true,
                "marker-1");
        ObjectListing lastPage = mockObjectListing(
                Collections.singletonList(createSummary(RESOURCE_DIR + "page2.sql", 2L)),
                Collections.singletonList(RESOURCE_DIR + "dir2/"),
                false,
                null);

        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(firstPage, lastPage);

        List<StorageEntity> result = cosStorageOperator.listStorageEntity(RESOURCE_DIR);

        assertThat(result)
                .extracting(StorageEntity::getFileName)
                .containsExactlyInAnyOrder("dir1", "dir2", "page1.sql", "page2.sql");

        ArgumentCaptor<ListObjectsRequest> requests = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient, times(2)).listObjects(requests.capture());
        assertThat(requests.getAllValues().get(1).getMarker()).isEqualTo("marker-1");
    }

    @Test
    public void testListStorageEntity_lastPageOnly_requestsOnce() {
        ObjectListing onlyPage = mockObjectListing(
                Collections.singletonList(createSummary(RESOURCE_DIR + "page1.sql", 1L)),
                Collections.emptyList(),
                false,
                null);

        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(onlyPage);

        List<StorageEntity> result = cosStorageOperator.listStorageEntity(RESOURCE_DIR);

        assertThat(result).extracting(StorageEntity::getFileName).containsExactly("page1.sql");
        verify(mockCosClient, times(1)).listObjects(any(ListObjectsRequest.class));
    }

    @Test
    void deleteDirectoryRecursivelyRemovesEveryObjectUnderThePrefix() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listResult(false, null,
                dirKey,
                dirKey + "b.sql",
                dirKey + "sub/c.sql",
                dirKey + "README"));

        cosStorageOperator.delete(DIRECTORY, true, true);

        ArgumentCaptor<ListObjectsRequest> listCaptor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient).listObjects(listCaptor.capture());
        assertThat(listCaptor.getValue().getBucketName()).isEqualTo(BUCKET);
        assertThat(listCaptor.getValue().getPrefix()).isEqualTo(dirKey);
        assertThat(listCaptor.getValue().getDelimiter()).isNull();
        assertThat(listCaptor.getValue().getMaxKeys()).isEqualTo(1000);

        ArgumentCaptor<DeleteObjectsRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(mockCosClient).deleteObjects(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().getBucketName()).isEqualTo(BUCKET);
        assertThat(deleteCaptor.getValue().getQuiet()).isFalse();
        assertThat(deleteCaptor.getValue().getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(
                                dirKey,
                                dirKey + "b.sql",
                                dirKey + "sub/c.sql",
                                dirKey + "README");
        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
    }

    @Test
    void deleteSelectedFileWhenSameNameDirectoryExists() {
        String fileKey = toCosKey(DIRECTORY); // exact object "README"
        String dirKey = toCosDirKey(DIRECTORY); // directory marker "README/"
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(true);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);

        cosStorageOperator.delete(DIRECTORY, true, false);

        verify(mockCosClient).deleteObject(eq(BUCKET), eq(fileKey));
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
        verify(mockCosClient, never()).deleteObjects(any(DeleteObjectsRequest.class));
        verify(mockCosClient, never()).deleteObject(eq(BUCKET), eq(dirKey));
    }

    @Test
    void deleteSelectedDirectoryWhenSameNameFileExists() {
        String fileKey = toCosKey(DIRECTORY);
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(true);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null, dirKey));

        cosStorageOperator.delete(DIRECTORY, true, true);

        verify(mockCosClient).listObjects(any(ListObjectsRequest.class));
        ArgumentCaptor<DeleteObjectsRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(mockCosClient).deleteObjects(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(dirKey);
        verify(mockCosClient, never()).deleteObject(eq(BUCKET), eq(fileKey));
    }

    @Test
    void deleteDirectoryRecursivelyLeavesSameNameFileSiblingUntouched() {
        String fileKey = toCosKey(DIRECTORY); // exact object "dir1"
        String dirKey = toCosDirKey(DIRECTORY); // directory prefix "dir1/"
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null, dirKey + "b.sql", dirKey + "sub/c.sql"));

        cosStorageOperator.delete(DIRECTORY, true, true);

        ArgumentCaptor<ListObjectsRequest> listCaptor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient).listObjects(listCaptor.capture());
        assertThat(listCaptor.getValue().getPrefix()).isEqualTo(dirKey);

        ArgumentCaptor<DeleteObjectsRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(mockCosClient).deleteObjects(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(dirKey + "b.sql", dirKey + "sub/c.sql");
        // the exact object sharing the name with the directory is not part of the prefix
        assertThat(deleteCaptor.getValue().getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .doesNotContain(fileKey);
        verify(mockCosClient, never()).deleteObject(eq(BUCKET), eq(fileKey));
    }

    @Test
    void deleteDirectoryRecursivelyPagesUntilTheListingIsComplete() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(
                listResult(true, "marker-2", dirKey + "a.sql"),
                listResult(false, null, dirKey, dirKey + "b.sql"));

        cosStorageOperator.delete(DIRECTORY, true, true);

        ArgumentCaptor<ListObjectsRequest> listCaptor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient, times(2)).listObjects(listCaptor.capture());
        assertThat(listCaptor.getAllValues().get(0).getMarker()).isNull();
        assertThat(listCaptor.getAllValues().get(1).getMarker()).isEqualTo("marker-2");
        assertThat(listCaptor.getAllValues().get(0).getPrefix()).isEqualTo(dirKey);
        assertThat(listCaptor.getAllValues().get(1).getPrefix()).isEqualTo(dirKey);

        ArgumentCaptor<DeleteObjectsRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(mockCosClient, times(2)).deleteObjects(deleteCaptor.capture());
        assertThat(deleteCaptor.getAllValues().get(0).getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(dirKey + "a.sql");
        assertThat(deleteCaptor.getAllValues().get(1).getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(dirKey, dirKey + "b.sql");
        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
    }

    @Test
    void deleteDirectoryRecursivelyPagesUsingLastKeyWhenNextMarkerIsNull() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(
                listResult(true, null, dirKey + "a.sql"),
                listResult(false, null, dirKey, dirKey + "b.sql"));

        cosStorageOperator.delete(DIRECTORY, true, true);

        ArgumentCaptor<ListObjectsRequest> listCaptor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient, times(2)).listObjects(listCaptor.capture());
        assertThat(listCaptor.getAllValues().get(0).getMarker()).isNull();
        assertThat(listCaptor.getAllValues().get(1).getMarker()).isEqualTo(dirKey + "a.sql");

        verify(mockCosClient, times(2)).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @Test
    void deleteDirectoryRecursivelyWithNoObjectsDoesNotCallDelete() {
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listResult(false, null));

        cosStorageOperator.delete(DIRECTORY, true, true);

        verify(mockCosClient).listObjects(any(ListObjectsRequest.class));
        verify(mockCosClient, never()).deleteObjects(any(DeleteObjectsRequest.class));
        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
    }

    @Test
    void deleteDirectoryNonRecursivelyOnlyRemovesItsMarker() {
        String dirKey = toCosDirKey(DIRECTORY);
        cosStorageOperator.delete(DIRECTORY, false, true);

        verify(mockCosClient).deleteObject(eq(BUCKET), eq(dirKey));
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
        verify(mockCosClient, never()).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @Test
    void deleteFileOnlyRemovesThatObject() {
        String filePath = FileUtils.concatFilePath(UPLOAD_PATH, "default", "resources", "file.sql");
        String fileKey = toCosKey(filePath);
        cosStorageOperator.delete(filePath, true, false);

        verify(mockCosClient).deleteObject(eq(BUCKET), eq(fileKey));
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
        verify(mockCosClient, never()).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @Test
    void deleteWithoutTypeRejectsWhenAnObjectAndADirectoryShareTheSameName() {
        String fileKey = toCosKey(DIRECTORY);
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(true);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> cosStorageOperator.delete(DIRECTORY, true));
        assertThat(exception.getMessage()).contains("explicit resource type");
        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
        verify(mockCosClient, never()).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @Test
    void deleteTrailingSlashDirectoryRecursivelyRemovesChildrenWhenMarkerExists() {
        String dirKey = toCosDirKey(DIRECTORY);
        String fileKey = toCosKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(true);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null, dirKey, dirKey + "a.sql"));

        // an explicit trailing slash is directory intent even when an object shares the name
        cosStorageOperator.delete(DIRECTORY + "/", true);

        ArgumentCaptor<ListObjectsRequest> listCaptor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient).listObjects(listCaptor.capture());
        assertThat(listCaptor.getValue().getPrefix()).isEqualTo(dirKey);

        ArgumentCaptor<DeleteObjectsRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(mockCosClient).deleteObjects(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(dirKey, dirKey + "a.sql");
        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
    }

    @Test
    void deleteWithoutTypeRecursivelyRemovesMarkerlessDottedDirectory() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(false);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null, dirKey + "child.sql"),
                        listResult(false, null, dirKey + "child.sql"));

        cosStorageOperator.delete(DIRECTORY, true);

        ArgumentCaptor<ListObjectsRequest> listCaptor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient, times(2)).listObjects(listCaptor.capture());
        assertThat(listCaptor.getAllValues()).allSatisfy(
                request -> assertThat(request.getPrefix()).isEqualTo(dirKey));

        ArgumentCaptor<DeleteObjectsRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectsRequest.class);
        verify(mockCosClient).deleteObjects(deleteCaptor.capture());
        assertThat(deleteCaptor.getValue().getKeys().stream()
                .map(DeleteObjectsRequest.KeyVersion::getKey)
                .collect(Collectors.toList()))
                        .containsExactly(dirKey + "child.sql");
        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
    }

    @Test
    void deleteWithoutTypeIsNoOpWhenNothingExists() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(false);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null));

        cosStorageOperator.delete(DIRECTORY, true);

        verify(mockCosClient, never()).deleteObject(anyString(), anyString());
        verify(mockCosClient, never()).deleteObjects(any(DeleteObjectsRequest.class));
    }

    @Test
    void listStorageEntityReportsTrueTypeForDotlessFileAndDottedDirectory() {
        String dotlessFileKey = RESOURCE_DIR + "README";
        String dottedDirKey = RESOURCE_DIR + "assets.v1/";
        ObjectListing listing = mockObjectListing(
                Collections.singletonList(createSummary(dotlessFileKey, 1L)),
                Collections.singletonList(dottedDirKey),
                false,
                null);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listing);

        List<StorageEntity> result = cosStorageOperator.listStorageEntity(RESOURCE_DIR);

        assertThat(result).extracting(StorageEntity::getFullName)
                .containsExactly(dottedDirKey.substring(0, dottedDirKey.length() - 1), dotlessFileKey);
        assertThat(result)
                .filteredOn(entity -> entity.getFullName().equals(dotlessFileKey))
                .extracting(StorageEntity::isDirectory)
                .containsExactly(false);
        assertThat(result)
                .filteredOn(entity -> entity.getFullName().equals(dottedDirKey.substring(0, dottedDirKey.length() - 1)))
                .extracting(StorageEntity::isDirectory)
                .containsExactly(true);
    }

    @Test
    void listStorageEntityWithDirectoryTypeListsChildrenWhenSameNameObjectExists() {
        String slashlessPath = RESOURCE_DIR + "README";
        String directoryPrefix = slashlessPath + File.separator;
        ObjectListing listing = mockObjectListing(
                Collections.singletonList(createSummary(directoryPrefix + "child.sql", 1L)),
                Collections.emptyList(),
                false,
                null);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listing);

        List<StorageEntity> result = cosStorageOperator.listStorageEntity(slashlessPath, true);

        ArgumentCaptor<ListObjectsRequest> captor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient).listObjects(captor.capture());
        assertThat(captor.getValue().getPrefix()).isEqualTo(toCosDirKey(slashlessPath));
        assertThat(result).extracting(StorageEntity::getFileName).containsExactly("child.sql");
    }

    @Test
    void listFileStorageEntityRecursivelyListsChildrenOfSameNameDirectory() {
        String rootPrefix = RESOURCE_DIR;
        String readmePrefix = rootPrefix + "README" + File.separator;
        ObjectListing rootListing = mockObjectListing(
                Collections.emptyList(),
                Collections.singletonList(readmePrefix),
                false,
                null);
        ObjectListing readmeListing = mockObjectListing(
                Collections.singletonList(createSummary(readmePrefix + "child.sql", 1L)),
                Collections.emptyList(),
                false,
                null);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(rootListing, readmeListing);

        List<StorageEntity> result = cosStorageOperator.listFileStorageEntityRecursively(RESOURCE_DIR);

        assertThat(result).extracting(StorageEntity::getFileName).contains("child.sql");
        ArgumentCaptor<ListObjectsRequest> captor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient, times(2)).listObjects(captor.capture());
        assertThat(captor.getAllValues().get(0).getPrefix()).isEqualTo(toCosDirKey(rootPrefix));
        assertThat(captor.getAllValues().get(1).getPrefix()).isEqualTo(toCosDirKey(readmePrefix));
    }

    @Test
    void existsForRecursiveDeleteTreatsLeftoverPrefixWithChildrenAsExisting() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(false);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null, dirKey + "b.sql"));

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY)).isTrue();

        ArgumentCaptor<ListObjectsRequest> captor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient).listObjects(captor.capture());
        assertThat(captor.getValue().getPrefix()).isEqualTo(dirKey);
        assertThat(captor.getValue().getMaxKeys()).isEqualTo(1);
    }

    @Test
    void existsForRecursiveDeleteIsFalseWhenDirectoryHasNoMarkerAndNoChildren() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(false);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null));

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY)).isFalse();
    }

    @Test
    void existsForRecursiveDeleteDoesNotListChildrenWhenDirectoryMarkerExists() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY)).isTrue();
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
    }

    @Test
    void existsForRecursiveDeleteIsFalseWhenFileObjectIsMissing() {
        String filePath = FileUtils.concatFilePath(UPLOAD_PATH, "default", "resources", "file.sql");
        String fileKey = toCosKey(filePath);
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(false);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null));

        assertThat(cosStorageOperator.existsForRecursiveDelete(filePath)).isFalse();
    }

    @Test
    void existsForRecursiveDeleteNormalizesATrailingSlashBeforeListingChildren() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(false);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class)))
                .thenReturn(listResult(false, null, dirKey + "child.txt"));

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY + "/")).isTrue();

        ArgumentCaptor<ListObjectsRequest> captor = ArgumentCaptor.forClass(ListObjectsRequest.class);
        verify(mockCosClient).listObjects(captor.capture());
        assertThat(captor.getValue().getPrefix()).isEqualTo(dirKey);
    }

    @Test
    void existsForRecursiveDeleteTypedFileWithExactObjectExists() {
        String fileKey = toCosKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(true);

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY, false)).isTrue();
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
    }

    @Test
    void existsForRecursiveDeleteTypedFileIsFalseWhenOnlySameNameDirectoryPrefixExists() {
        String fileKey = toCosKey(DIRECTORY);
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, fileKey)).thenReturn(false);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY, false)).isFalse();
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
    }

    @Test
    void existsForRecursiveDeleteTypedDirectoryWithMarkerExists() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.doesObjectExist(BUCKET, dirKey)).thenReturn(true);

        assertThat(cosStorageOperator.existsForRecursiveDelete(DIRECTORY, true)).isTrue();
        verify(mockCosClient, never()).listObjects(any(ListObjectsRequest.class));
    }

    @Test
    void deleteDirectoryRecursivelyFailsWhenCosConfirmsOnlyASubset() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listResult(false, null,
                dirKey,
                dirKey + "b.sql",
                dirKey + "sub/c.sql"));

        DeleteObjectsResult.DeletedObject deletedMarker = new DeleteObjectsResult.DeletedObject();
        deletedMarker.setKey(dirKey);
        DeleteObjectsResult partialResult = new DeleteObjectsResult(Collections.singletonList(deletedMarker));
        when(mockCosClient.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(partialResult);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> cosStorageOperator.delete(DIRECTORY, true, true));
        assertThat(exception.getMessage()).contains(dirKey + "b.sql");
        assertThat(exception.getMessage()).contains(dirKey + "sub/c.sql");
        assertThat(exception.getMessage()).contains("COS did not confirm deletion of objects");
    }

    @Test
    void deleteDirectoryRecursivelyFailsWhenCosReturnsANullDeleteResult() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listResult(false, null,
                dirKey,
                dirKey + "b.sql"));
        when(mockCosClient.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(null);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> cosStorageOperator.delete(DIRECTORY, true, true));
        assertThat(exception.getMessage()).contains("COS did not confirm deletion of objects");
        assertThat(exception.getMessage()).contains(dirKey);
        assertThat(exception.getMessage()).contains(dirKey + "b.sql");
    }

    @Test
    void deleteDirectoryRecursivelyFailsWhenCosReturnsANullDeletedObjectsList() {
        String dirKey = toCosDirKey(DIRECTORY);
        when(mockCosClient.listObjects(any(ListObjectsRequest.class))).thenReturn(listResult(false, null,
                dirKey,
                dirKey + "b.sql"));
        DeleteObjectsResult deleteObjectsResult = mock(DeleteObjectsResult.class);
        when(deleteObjectsResult.getDeletedObjects()).thenReturn(null);
        when(mockCosClient.deleteObjects(any(DeleteObjectsRequest.class))).thenReturn(deleteObjectsResult);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> cosStorageOperator.delete(DIRECTORY, true, true));
        assertThat(exception.getMessage()).contains("COS did not confirm deletion of objects");
        assertThat(exception.getMessage()).contains(dirKey);
        assertThat(exception.getMessage()).contains(dirKey + "b.sql");
    }
}
