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

import org.apache.dolphinscheduler.common.utils.FileUtils;
import org.apache.dolphinscheduler.plugin.storage.api.AbstractStorageOperator;
import org.apache.dolphinscheduler.plugin.storage.api.ResourceMetadata;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.plugin.storage.api.constants.StorageConstants;

import org.apache.commons.lang3.StringUtils;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.ClientConfig;
import com.qcloud.cos.auth.BasicCOSCredentials;
import com.qcloud.cos.auth.COSCredentials;
import com.qcloud.cos.exception.CosServiceException;
import com.qcloud.cos.http.HttpProtocol;
import com.qcloud.cos.model.COSObject;
import com.qcloud.cos.model.COSObjectSummary;
import com.qcloud.cos.model.CopyObjectRequest;
import com.qcloud.cos.model.CopyResult;
import com.qcloud.cos.model.DeleteObjectsRequest;
import com.qcloud.cos.model.DeleteObjectsResult;
import com.qcloud.cos.model.GetObjectRequest;
import com.qcloud.cos.model.ListObjectsRequest;
import com.qcloud.cos.model.ObjectListing;
import com.qcloud.cos.model.ObjectMetadata;
import com.qcloud.cos.model.PutObjectRequest;
import com.qcloud.cos.model.UploadResult;
import com.qcloud.cos.region.Region;
import com.qcloud.cos.transfer.Copy;
import com.qcloud.cos.transfer.Download;
import com.qcloud.cos.transfer.TransferManager;
import com.qcloud.cos.transfer.TransferManagerConfiguration;
import com.qcloud.cos.transfer.Upload;

@Slf4j
public class CosStorageOperator extends AbstractStorageOperator implements Closeable, StorageOperator {

    private static final int TRANSFER_THREAD_POOL_SIZE = 16;

    private static final int MAX_KEYS = 1000;

    private static final long MULTIPART_UPLOAD_BYTES_THRESHOLD = 5 * 1024 * 1024L;
    private static final long MIN_UPLOAD_PART_BYTES = 1024 * 1024L;

    private final String bucketName;

    private final COSClient cosClient;

    private final TransferManager cosTransferManager;

    public CosStorageOperator(CosStorageProperties cosStorageProperties) {
        super(cosStorageProperties.getResourceUploadPath());
        String secretId = cosStorageProperties.getAccessKeyId();
        String secretKey = cosStorageProperties.getAccessKeySecret();
        COSCredentials cosCredentials = new BasicCOSCredentials(secretId, secretKey);
        String regionName = cosStorageProperties.getRegion();
        ClientConfig clientConfig = new ClientConfig(new Region(regionName));
        clientConfig.setHttpProtocol(HttpProtocol.https);
        this.cosClient = new COSClient(cosCredentials, clientConfig);
        this.bucketName = cosStorageProperties.getBucketName();
        ensureBucketSuccessfullyCreated(bucketName);
        this.cosTransferManager = getCosTransferManager();
    }

    @Override
    public void close() throws IOException {
        this.cosTransferManager.shutdownNow(true);
    }

    @Override
    public String getStorageBaseDirectory() {
        // All directory should end with File.separator
        if (resourceBaseAbsolutePath.startsWith(File.separator)) {
            String warnMessage =
                    String.format("%s -> %s should not start with %s in tencent cos",
                            StorageConstants.RESOURCE_UPLOAD_PATH,
                            resourceBaseAbsolutePath, File.separator);
            log.warn(warnMessage);
            return resourceBaseAbsolutePath.substring(1);
        }
        return resourceBaseAbsolutePath;
    }

    @SneakyThrows
    @Override
    public void createStorageDir(String directoryAbsolutePath) {
        String cosKey = transformAbsolutePathToCOSKey(directoryAbsolutePath);
        if (cosClient.doesObjectExist(bucketName, cosKey)) {
            throw new FileAlreadyExistsException("directory: " + cosKey + " already exists");
        }
        ObjectMetadata metadata = new ObjectMetadata();
        metadata.setContentLength(0L);
        InputStream emptyContent = new ByteArrayInputStream(new byte[0]);
        PutObjectRequest putObjectRequest = new PutObjectRequest(bucketName, cosKey, emptyContent, metadata);
        cosClient.putObject(putObjectRequest);
    }

    @SneakyThrows
    @Override
    public void download(String srcFilePath, String dstFilePath, boolean overwrite) {
        String cosKey = transformAbsolutePathToCOSKey(srcFilePath);
        Path dsTempFolder = Paths.get(FileUtils.DATA_BASEDIR).normalize().toAbsolutePath();
        Path fileDownloadPathNormalized = dsTempFolder.resolve(dstFilePath).normalize().toAbsolutePath();
        if (!fileDownloadPathNormalized.startsWith(dsTempFolder)) {
            // if the destination file path is NOT in DS temp folder (e.g., '/tmp/dolphinscheduler'),
            // an IllegalArgumentException should be thrown.
            throw new IllegalArgumentException("failed to download to " + fileDownloadPathNormalized);
        }
        File dstFile = fileDownloadPathNormalized.toFile();
        if (dstFile.isDirectory()) {
            Files.delete(dstFile.toPath());
        } else {
            FileUtils.createDirectoryWithPermission(dstFile.getParentFile().toPath(), FileUtils.PERMISSION_755);
        }

        GetObjectRequest getObjectRequest = new GetObjectRequest(bucketName, cosKey);
        Download download = cosTransferManager.download(getObjectRequest, dstFile);
        download.waitForCompletion();
    }

    @Override
    public boolean exists(String fileName) {
        String cosKey = transformAbsolutePathToCOSKey(fileName);
        return cosClient.doesObjectExist(bucketName, cosKey);
    }

    @Override
    public boolean existsForRecursiveDelete(String resourceAbsolutePath) {
        // Validation and deletion must agree on which entry a slashless path denotes, otherwise a
        // path can pass the existence check and then delete something else entirely.
        return resolveResourceKind(resourceAbsolutePath) != ResourceKind.MISSING;
    }

    @Override
    public boolean existsForRecursiveDelete(String resourceAbsolutePath, boolean resourceIsDirectory) {
        String cosKey = normalizeToCOSKey(resourceAbsolutePath);
        if (resourceIsDirectory) {
            String directoryKey = directoryKey(cosKey);
            // a directory marker, or child objects left under the prefix after the marker was removed
            return cosClient.doesObjectExist(bucketName, directoryKey)
                    || hasObjectsWithPrefix(directoryKey);
        }
        // the exact object key: it must not be satisfied by a same-name directory prefix
        return cosClient.doesObjectExist(bucketName, cosKey);
    }

    private boolean hasObjectsWithPrefix(String prefix) {
        ListObjectsRequest listObjectsRequest = new ListObjectsRequest();
        listObjectsRequest.setBucketName(bucketName);
        listObjectsRequest.setPrefix(prefix);
        listObjectsRequest.setMaxKeys(1);
        ObjectListing objectListing = cosClient.listObjects(listObjectsRequest);
        return objectListing != null && !objectListing.getObjectSummaries().isEmpty();
    }

    @Override
    public void delete(String filePath, boolean recursive) {
        ResourceKind resourceKind = resolveResourceKind(filePath);
        if (resourceKind == ResourceKind.AMBIGUOUS) {
            throw new IllegalArgumentException(String.format(
                    "The path %s matches both an object and a directory, please delete it with an explicit resource type",
                    filePath));
        }
        if (resourceKind == ResourceKind.MISSING) {
            return;
        }
        delete(filePath, recursive, resourceKind == ResourceKind.DIRECTORY);
    }

    @Override
    public void delete(String filePath, boolean recursive, boolean resourceIsDirectory) {
        String cosKey = normalizeToCOSKey(filePath);
        if (resourceIsDirectory) {
            String directoryKey = directoryKey(cosKey);
            if (recursive) {
                deleteObjectsByPrefix(directoryKey);
            } else {
                cosClient.deleteObject(bucketName, directoryKey);
            }
            return;
        }
        cosClient.deleteObject(bucketName, cosKey);
    }

    /**
     * Resolve which entry a path denotes when the caller did not specify the resource type.
     * <p> A trailing slash is taken as explicit directory intent. A slashless path is only resolved
     * when storage holds exactly one candidate; when both an object and a same-name directory exist
     * the intent is unknown and must be reported as {@link ResourceKind#AMBIGUOUS} instead of
     * silently picking one and deleting the wrong entry.
     */
    private ResourceKind resolveResourceKind(String filePath) {
        String cosKey = normalizeToCOSKey(filePath);
        if (cosKey.endsWith("/")) {
            return hasDirectoryContent(cosKey) ? ResourceKind.DIRECTORY : ResourceKind.MISSING;
        }
        boolean objectExists = cosClient.doesObjectExist(bucketName, cosKey);
        boolean directoryExists = hasDirectoryContent(directoryKey(cosKey));
        if (objectExists && directoryExists) {
            return ResourceKind.AMBIGUOUS;
        }
        if (objectExists) {
            return ResourceKind.FILE;
        }
        return directoryExists ? ResourceKind.DIRECTORY : ResourceKind.MISSING;
    }

    private boolean hasDirectoryContent(String directoryKey) {
        return cosClient.doesObjectExist(bucketName, directoryKey)
                || hasObjectsWithPrefix(directoryKey);
    }

    private String directoryKey(String cosKey) {
        return cosKey.endsWith("/") ? cosKey : cosKey + "/";
    }

    private enum ResourceKind {

        FILE,
        DIRECTORY,
        AMBIGUOUS,
        MISSING
    }

    private void deleteObjectsByPrefix(String prefix) {
        String marker = null;
        boolean truncated;
        do {
            ListObjectsRequest listObjectsRequest = new ListObjectsRequest();
            listObjectsRequest.setBucketName(bucketName);
            listObjectsRequest.setPrefix(prefix);
            listObjectsRequest.setMaxKeys(MAX_KEYS);
            if (marker != null) {
                listObjectsRequest.setMarker(marker);
            }
            ObjectListing objectListing = cosClient.listObjects(listObjectsRequest);
            List<String> keys = objectListing.getObjectSummaries().stream()
                    .map(COSObjectSummary::getKey)
                    .collect(Collectors.toList());
            if (!keys.isEmpty()) {
                deleteObjectsAndConfirm(keys);
            }
            truncated = objectListing.isTruncated();
            if (truncated) {
                marker = StringUtils.isNotBlank(objectListing.getNextMarker())
                        ? objectListing.getNextMarker()
                        : (keys.isEmpty() ? null : keys.get(keys.size() - 1));
            } else {
                marker = null;
            }
        } while (truncated && marker != null);
    }

    private void deleteObjectsAndConfirm(List<String> keys) {
        DeleteObjectsRequest deleteObjectsRequest = new DeleteObjectsRequest(bucketName);
        List<DeleteObjectsRequest.KeyVersion> keyList = keys.stream()
                .map(DeleteObjectsRequest.KeyVersion::new)
                .collect(Collectors.toList());
        deleteObjectsRequest.setKeys(keyList);
        deleteObjectsRequest.setQuiet(false);
        DeleteObjectsResult deleteObjectsResult = cosClient.deleteObjects(deleteObjectsRequest);
        Set<String> confirmed = new HashSet<>();
        if (deleteObjectsResult != null && deleteObjectsResult.getDeletedObjects() != null) {
            for (DeleteObjectsResult.DeletedObject deletedObject : deleteObjectsResult.getDeletedObjects()) {
                confirmed.add(deletedObject.getKey());
            }
        }
        List<String> unconfirmed = keys.stream()
                .filter(key -> !confirmed.contains(key))
                .collect(Collectors.toList());
        if (!unconfirmed.isEmpty()) {
            throw new IllegalStateException("COS did not confirm deletion of objects: " + unconfirmed);
        }
    }

    @SneakyThrows
    @Override
    public void copy(String srcPath, String dstPath, boolean deleteSource, boolean overwrite) {
        String srcCosKey = transformAbsolutePathToCOSKey(srcPath);
        String destCosKey = transformAbsolutePathToCOSKey(dstPath);
        CopyObjectRequest copyObjectRequest = new CopyObjectRequest(bucketName, srcCosKey, bucketName, destCosKey);
        Copy copy = cosTransferManager.copy(copyObjectRequest, cosClient, null);

        CopyResult copyResult = copy.waitForCopyResult();
        if (copyResult != null && deleteSource) {
            cosClient.deleteObject(bucketName, srcPath);
        }
    }

    @SneakyThrows
    @Override
    public void upload(String srcFile, String dstPath, boolean deleteSource, boolean overwrite) {
        dstPath = transformAbsolutePathToCOSKey(dstPath);

        if (cosClient.doesObjectExist(bucketName, dstPath)) {
            if (!overwrite) {
                throw new CosServiceException("file: " + dstPath + " already exists");
            } else {
                cosClient.deleteObject(bucketName, dstPath);
            }
        }

        PutObjectRequest putObjectRequest = new PutObjectRequest(bucketName, dstPath, new File(srcFile));
        Upload upload = cosTransferManager.upload(putObjectRequest);
        UploadResult uploadResult = upload.waitForUploadResult();
        if (uploadResult != null && deleteSource) {
            Files.delete(Paths.get(srcFile));
        }
    }

    @SneakyThrows
    @Override
    public List<String> fetchFileContent(String filePath, int skipLineNums, int limit) {
        String cosKey = transformAbsolutePathToCOSKey(filePath);

        COSObject cosObject = cosClient.getObject(bucketName, cosKey);
        try (
                InputStreamReader inputStreamReader = new InputStreamReader(cosObject.getObjectContent());
                BufferedReader bufferedReader = new BufferedReader(inputStreamReader)) {
            return bufferedReader
                    .lines()
                    .skip(skipLineNums)
                    .limit(limit)
                    .collect(Collectors.toList());
        }
    }

    @Override
    public List<StorageEntity> listStorageEntity(String path) {
        /*
         * If the incoming path ends with File.separator, it is assumed that the incoming intent is to access the
         * directory and direct query If the incoming path does not end with `File.separator`, it is considered that the
         * incoming intent could be either a file or a directory, and a determination needs to be made. If the object is
         * queried as a file, return the file; otherwise, query it as a directory.
         */
        if (!path.endsWith(File.separator)) {
            boolean objectExists = cosClient.doesObjectExist(bucketName, path);
            if (!objectExists) {
                path = path + File.separator;
            }
        }
        return listStorageEntityByPrefix(path);
    }

    @Override
    public List<StorageEntity> listStorageEntity(String path, boolean resourceIsDirectory) {
        if (!resourceIsDirectory) {
            return listStorageEntity(path);
        }
        // The caller already knows this entry is a directory, so list its prefix even when an object
        // with the same slashless name exists. Otherwise the object would be returned instead of the
        // directory contents and the children of README/ would never be listed.
        return listStorageEntityByPrefix(directoryKey(normalizeToCOSKey(path)));
    }

    private List<StorageEntity> listStorageEntityByPrefix(String resourceAbsolutePath) {
        List<StorageEntity> storageEntitys = new ArrayList<>();
        String marker = null;
        ObjectListing result;
        do {
            ListObjectsRequest request = new ListObjectsRequest();
            request.setBucketName(bucketName);
            request.setPrefix(resourceAbsolutePath);
            request.setDelimiter(File.separator);
            request.setMarker(marker);

            result = cosClient.listObjects(request);
            // add directories
            storageEntitys.addAll(result.getCommonPrefixes()
                    .stream()
                    .filter(x -> !resourceAbsolutePath.equals(x))
                    .map(key -> {
                        ObjectMetadata metadata = new ObjectMetadata();
                        COSObject object = new COSObject();
                        object.setObjectMetadata(metadata);
                        object.setKey(key);
                        return transformCOSObjectToStorageEntity(object, true);
                    }).collect(Collectors.toList()));
            // add files
            storageEntitys.addAll(result.getObjectSummaries()
                    .stream()
                    .filter(x -> !x.getKey().endsWith(File.separator))
                    .map((COSObjectSummary summary) -> {
                        ObjectMetadata metadata = new ObjectMetadata();
                        metadata.setContentLength(summary.getSize());
                        metadata.setLastModified(summary.getLastModified());
                        COSObject object = new COSObject();
                        object.setObjectMetadata(metadata);
                        object.setKey(summary.getKey());
                        return transformCOSObjectToStorageEntity(object, false);
                    })
                    .collect(Collectors.toList()));

            marker = result.getNextMarker();
        } while (result.isTruncated() && marker != null);
        return storageEntitys;
    }

    @Override
    public List<StorageEntity> listFileStorageEntityRecursively(String resourceAbsolutePath) {
        resourceAbsolutePath = transformCOSKeyToAbsolutePath(resourceAbsolutePath);

        Set<String> visited = new HashSet<>();
        List<StorageEntity> storageEntityList = new ArrayList<>();
        LinkedList<String> foldersToFetch = new LinkedList<>();
        foldersToFetch.addLast(resourceAbsolutePath);

        while (!foldersToFetch.isEmpty()) {
            String pathToExplore = foldersToFetch.pop();
            visited.add(pathToExplore);
            List<StorageEntity> storageEntities = listStorageEntity(pathToExplore, true);
            for (StorageEntity entity : storageEntities) {
                if (entity.isDirectory()) {
                    if (visited.contains(entity.getFullName())) {
                        continue;
                    }
                    foldersToFetch.add(entity.getFullName());
                }
            }
            storageEntityList.addAll(storageEntities);
        }

        return storageEntityList;
    }

    @Override
    public StorageEntity getStorageEntity(String resourceAbsolutePath) {
        String cosKey = transformCOSKeyToAbsolutePath(resourceAbsolutePath);

        COSObject object = cosClient.getObject(bucketName, cosKey);
        return transformCOSObjectToStorageEntity(object);
    }

    private void ensureBucketSuccessfullyCreated(String bucketName) {
        if (StringUtils.isBlank(bucketName)) {
            throw new IllegalArgumentException(CosStorageConstants.TENCENT_CLOUD_COS_BUCKET_NAME + " is empty");
        }

        if (!cosClient.doesBucketExist(bucketName)) {
            throw new IllegalArgumentException(
                    "bucketName: " + bucketName + " is not exists, you need to create them by yourself");
        }

        log.info("bucketName: {} has been found", bucketName);
    }

    protected StorageEntity transformCOSObjectToStorageEntity(COSObject object, boolean isDirectory) {
        ObjectMetadata metadata = object.getObjectMetadata();
        String fileAbsolutePath = transformCOSKeyToAbsolutePath(object.getKey());
        ResourceMetadata resourceMetaData = getResourceMetaData(fileAbsolutePath);

        return StorageEntity.builder()
                .fileName(new File(fileAbsolutePath).getName())
                .fullName(fileAbsolutePath)
                .pfullName(resourceMetaData.getResourceParentAbsolutePath())
                .type(resourceMetaData.getResourceType())
                .isDirectory(isDirectory)
                .size(metadata.getContentLength())
                .relativePath(resourceMetaData.getResourceRelativePath())
                .createTime(metadata.getLastModified())
                .updateTime(metadata.getLastModified())
                .build();
    }

    protected StorageEntity transformCOSObjectToStorageEntity(COSObject object) {
        return transformCOSObjectToStorageEntity(object, object.getKey().endsWith("/"));
    }

    private String normalizeToCOSKey(String absolutePath) {
        return absolutePath.replace(File.separatorChar, '/');
    }

    private String transformAbsolutePathToCOSKey(String absolutePath) {
        ResourceMetadata resourceMetaData = getResourceMetaData(absolutePath);
        if (resourceMetaData.isDirectory()) {
            return FileUtils.concatFilePath(absolutePath, File.separator);
        }
        return absolutePath;
    }

    private String transformCOSKeyToAbsolutePath(String cosKey) {
        if (cosKey.endsWith("/")) {
            return cosKey.substring(0, cosKey.length() - 1);
        }
        return cosKey;
    }

    private TransferManager getCosTransferManager() {
        ExecutorService threadPool = Executors.newFixedThreadPool(TRANSFER_THREAD_POOL_SIZE);
        TransferManager transferManager = new TransferManager(cosClient, threadPool);
        TransferManagerConfiguration transferManagerConfiguration = new TransferManagerConfiguration();
        transferManagerConfiguration.setMultipartUploadThreshold(MULTIPART_UPLOAD_BYTES_THRESHOLD);
        transferManagerConfiguration.setMinimumUploadPartSize(MIN_UPLOAD_PART_BYTES);
        transferManager.setConfiguration(transferManagerConfiguration);
        return transferManager;
    }
}
