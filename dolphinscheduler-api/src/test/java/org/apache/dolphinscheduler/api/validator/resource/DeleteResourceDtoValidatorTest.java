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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.resources.DeleteResourceDto;
import org.apache.dolphinscheduler.api.dto.resources.DeleteResourceRequest;
import org.apache.dolphinscheduler.api.dto.resources.PagingResourceItemRequest;
import org.apache.dolphinscheduler.api.dto.resources.RenameDirectoryDto;
import org.apache.dolphinscheduler.api.dto.resources.RenameDirectoryRequest;
import org.apache.dolphinscheduler.api.dto.resources.RenameFileRequest;
import org.apache.dolphinscheduler.api.service.impl.ResourcesServiceImpl;
import org.apache.dolphinscheduler.api.vo.ResourceItemVO;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.abs.AbsStorageOperator;
import org.apache.dolphinscheduler.plugin.storage.abs.AbsStorageProperties;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import com.azure.core.http.HttpHeaders;
import com.azure.core.http.rest.PagedIterable;
import com.azure.core.http.rest.Response;
import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.models.BlobContainerItem;
import com.azure.storage.blob.models.BlobItem;
import com.azure.storage.blob.models.BlobItemProperties;
import com.azure.storage.blob.models.BlobProperties;
import com.azure.storage.blob.models.BlobStorageException;
import com.azure.storage.blob.models.ListBlobsOptions;

/**
 * Runs the validator against the real {@link AbsStorageOperator}, whose directories are the marker blobs
 * {@code <path>/} while the resource center sends the path without the trailing separator.
 */
class DeleteResourceDtoValidatorTest {

    private static final String DIRECTORY = "dolphinscheduler/default/resources/dir1";

    private BlobContainerClient containerClient;

    private DeleteResourceDtoValidator deleteResourceDtoValidator;

    private AbsStorageOperator storageOperator;

    private User adminUser;

    @BeforeEach
    void setup() {
        LocaleContextHolder.setLocale(Locale.ENGLISH);
        containerClient = mock(BlobContainerClient.class);
        storageOperator = createAbsStorageOperator(containerClient);
        deleteResourceDtoValidator =
                new DeleteResourceDtoValidator(storageOperator, mock(TenantDao.class));
        adminUser = new User();
        adminUser.setUserType(UserType.ADMIN_USER);
    }

    @Test
    void testValidate_directoryMarkerIsAccepted() {
        mockBlobExists(DIRECTORY, false);
        mockBlobExists(DIRECTORY + "/", true);

        assertDoesNotThrow(() -> deleteResourceDtoValidator.validate(newDeleteResourceDto(DIRECTORY)));
    }

    @Test
    void testValidate_fileIsAccepted() {
        mockBlobExists(DIRECTORY + "/a.sh", true);

        assertDoesNotThrow(() -> deleteResourceDtoValidator.validate(newDeleteResourceDto(DIRECTORY + "/a.sh")));
    }

    @Test
    void testValidate_percentNamedBlobIsAcceptedWhenOnlyItExists() {
        // The SDK url-decodes blob names, so the literal name has to be encoded for the existence check
        mockBlobExists(DIRECTORY + "/report%2520final.csv", true);
        mockBlobExists(DIRECTORY + "/report%20final.csv", false);

        assertDoesNotThrow(
                () -> deleteResourceDtoValidator.validate(newDeleteResourceDto(DIRECTORY + "/report%20final.csv")));
    }

    @Test
    void testValidate_missingDirectoryIsRejected() {
        mockBlobExists(DIRECTORY, false);
        mockBlobExists(DIRECTORY + "/", false);

        mockChildren(DIRECTORY);

        assertThrowServiceException(
                "Internal Server Error: Thr resource is not exists: " + DIRECTORY,
                () -> deleteResourceDtoValidator.validate(newDeleteResourceDto(DIRECTORY)));
    }

    @Test
    void deleteWithoutTheTypeRemovesTheExactFileOfASameNamedPair() {
        // a request without the row type keeps the behaviour from before the directory support: the exact file
        BlobClient exact = mockBlobExists(DIRECTORY, true);
        mockPlainBlobProperties(exact);
        mockBlobExists(DIRECTORY + "/", false);
        String childName = DIRECTORY + "/summary.csv";
        BlobClient child = mockBlobExists(childName, true);
        mockChildren(DIRECTORY, childName);

        deleteThroughResourceCenter();

        verify(exact).deleteIfExists();
        verify(child, never()).deleteIfExists();
    }

    @Test
    void childOnlyPrefixCanBeDeletedButNotRenamed() {
        BlobClient exact = mockBlobExists(DIRECTORY, false);
        BlobStorageException missing = mock(BlobStorageException.class);
        when(missing.getStatusCode()).thenReturn(404);
        when(exact.getPropertiesWithResponse(null, null, null)).thenThrow(missing);
        mockBlobExists(DIRECTORY + "/", false);
        String childName = DIRECTORY + "/summary.csv";
        BlobClient child = mockBlobExists(childName, true);
        mockChildren(DIRECTORY, childName);

        // rename copies the exact source blob, which is not there, so it has to fail in the validation
        assertThrowServiceException(
                "Internal Server Error: Thr resource is not exists: " + DIRECTORY,
                () -> new RenameDirectoryDtoValidator(storageOperator, mock(TenantDao.class)).validate(
                        RenameDirectoryDto.builder().loginUser(adminUser).originDirectoryAbsolutePath(DIRECTORY)
                                .targetDirectoryAbsolutePath(DIRECTORY + "2").build()));
        deleteThroughResourceCenter();

        verify(child).deleteIfExists();
    }

    @Test
    void deleteMarkerlessDirectoryRemovesChild() {
        BlobClient exact = mockBlobExists(DIRECTORY, false);
        BlobStorageException missing = mock(BlobStorageException.class);
        when(missing.getStatusCode()).thenReturn(404);
        when(exact.getPropertiesWithResponse(null, null, null)).thenThrow(missing);
        mockBlobExists(DIRECTORY + "/", false);
        String childName = DIRECTORY + "/summary.csv";
        BlobClient child = mockBlobExists(childName, true);
        mockChildren(DIRECTORY, childName);

        deleteThroughResourceCenter();

        verify(child).deleteIfExists();
    }

    @Test
    void deleteTheFileRowOfASameNamedPairKeepsTheDirectory() {
        BlobClient exact = mockBlobExists(DIRECTORY, true);
        mockPlainBlobProperties(exact);
        mockBlobExists(DIRECTORY + "/", false);
        String childName = DIRECTORY + "/summary.csv";
        BlobClient child = mockBlobExists(childName, true);
        mockChildren(DIRECTORY, childName);

        deleteThroughResourceCenter(false);

        verify(exact).deleteIfExists();
        verify(child, never()).deleteIfExists();
    }

    @Test
    void deleteTheDirectoryRowOfASameNamedPairKeepsTheFile() {
        BlobClient exact = mockBlobExists(DIRECTORY, true);
        mockPlainBlobProperties(exact);
        mockBlobExists(DIRECTORY + "/", false);
        String childName = DIRECTORY + "/summary.csv";
        BlobClient child = mockBlobExists(childName, true);
        mockChildren(DIRECTORY, childName);

        deleteThroughResourceCenter(true);

        verify(child).deleteIfExists();
        verify(exact, never()).deleteIfExists();
        verify(exact, never()).deleteIfExistsWithResponse(isNull(), Mockito.any(), isNull(), isNull());
    }

    @Test
    void deleteTheFileRowIsRejectedWhenOnlyTheDirectoryExists() {
        BlobClient exact = mockBlobExists(DIRECTORY, false);
        BlobStorageException missing = mock(BlobStorageException.class);
        when(missing.getStatusCode()).thenReturn(404);
        when(exact.getPropertiesWithResponse(null, null, null)).thenThrow(missing);
        mockBlobExists(DIRECTORY + "/", false);
        String childName = DIRECTORY + "/summary.csv";
        BlobClient child = mockBlobExists(childName, true);
        mockChildren(DIRECTORY, childName);

        assertThrowServiceException(
                "Internal Server Error: Thr resource is not exists: " + DIRECTORY,
                () -> deleteThroughResourceCenter(false));
        verify(child, never()).deleteIfExists();
    }

    @Test
    void deleteTheFileRowIsRejectedWhenTheKeyIsAHierarchicalDirectory() {
        BlobClient exact = mockBlobExists(DIRECTORY, true);
        @SuppressWarnings("unchecked")
        Response<BlobProperties> properties = mock(Response.class);
        HttpHeaders headers = new HttpHeaders();
        headers.set("x-ms-resource-type", "directory");
        when(properties.getHeaders()).thenReturn(headers);
        when(properties.getValue()).thenReturn(mock(BlobProperties.class));
        when(exact.getPropertiesWithResponse(null, null, null)).thenReturn(properties);

        assertThrowServiceException(
                "Internal Server Error: Thr resource is not exists: " + DIRECTORY,
                () -> deleteThroughResourceCenter(false));
        verify(exact, never()).deleteIfExists();
    }

    @Test
    void renameTheDirectoryRowIsRejectedAndKeepsTheSameNamedFile() {
        // the blob "dir1" and the directory "dir1/" share the name, ABS copy() would move the blob
        BlobClient exact = mockBlobExists(DIRECTORY, true);
        mockPlainBlobProperties(exact);
        ResourcesServiceImpl service = newRenameService();

        assertThrowServiceException(
                "Internal Server Error: Renaming a directory is not supported by this storage: " + DIRECTORY,
                () -> service.renameDirectory(RenameDirectoryRequest.builder().loginUser(adminUser)
                        .directoryAbsolutePath(DIRECTORY).newDirectoryName("archive").isDirectory(true).build()));
        verify(exact, never()).getBlobUrl();
        verify(exact, never()).delete();
    }

    @Test
    void renameTheDottedDirectoryRowIsRejectedAndKeepsTheSameNamedFile() {
        // a new name with a dot takes the file route, the row type still says directory
        String path = DIRECTORY + "/reports.v1";
        BlobClient exact = mockBlobExists(path, true);
        mockPlainBlobProperties(exact);
        ResourcesServiceImpl service = newRenameService();

        assertThrowServiceException(
                "Internal Server Error: Renaming a directory is not supported by this storage: " + path,
                () -> service.renameFile(RenameFileRequest.builder().loginUser(adminUser)
                        .fileAbsolutePath(path).newFileName("reports.v2").isDirectory(true).build()));
        verify(exact, never()).getBlobUrl();
        verify(exact, never()).delete();
    }

    @Test
    void renameADirectoryWithoutTheRowTypeIsStillRejected() {
        // an API call without the row type on the directory route
        when(containerClient.getBlobClient(Mockito.anyString())).thenReturn(mock(BlobClient.class));
        mockBlobExists(DIRECTORY + "/", true);
        ResourcesServiceImpl service = newRenameService();

        assertThrowServiceException(
                "Internal Server Error: Renaming a directory is not supported by this storage: " + DIRECTORY,
                () -> service.renameDirectory(RenameDirectoryRequest.builder().loginUser(adminUser)
                        .directoryAbsolutePath(DIRECTORY).newDirectoryName("archive").build()));
    }

    private ResourcesServiceImpl newRenameService() {
        ResourcesServiceImpl service = new ResourcesServiceImpl();
        ReflectionTestUtils.setField(service, "storageOperator", storageOperator);
        ReflectionTestUtils.setField(service, "renameDirectoryRequestTransformer",
                new RenameDirectoryRequestTransformer());
        ReflectionTestUtils.setField(service, "renameDirectoryDtoValidator",
                new RenameDirectoryDtoValidator(storageOperator, mock(TenantDao.class)));
        RenameFileRequestTransformer renameFileRequestTransformer = new RenameFileRequestTransformer();
        ReflectionTestUtils.setField(renameFileRequestTransformer, "storageOperator", storageOperator);
        ReflectionTestUtils.setField(service, "renameFileRequestTransformer", renameFileRequestTransformer);
        ReflectionTestUtils.setField(service, "renameFileDtoValidator",
                new RenameFileDtoValidator(storageOperator, mock(TenantDao.class)));
        return service;
    }

    @Test
    void deletePercentNamedFileThroughResourceCenter() {
        // only "report%20final.csv" exists, the decoded "report final.csv" does not
        String path = DIRECTORY + "/report%20final.csv";
        BlobClient percentNamed = mockBlobExists(DIRECTORY + "/report%2520final.csv", true);
        mockPlainBlobProperties(percentNamed);
        BlobClient decoded = mockBlobExists(DIRECTORY + "/report%20final.csv", false);

        deleteThroughResourceCenter(path, null);
        deleteThroughResourceCenter(path, false);

        verify(percentNamed, Mockito.times(2)).deleteIfExists();
        verify(decoded, never()).deleteIfExists();
    }

    @Test
    void browseTheDirectoryRowOfASameNamedPairListsOnlyItsChildren() {
        // the blob "reports.v1" and the directory "reports.v1/" share the name, and the extension looks like a file
        String path = DIRECTORY + "/reports.v1";
        BlobItem child = new BlobItem().setName(path + "/child.csv").setIsPrefix(false)
                .setProperties(new BlobItemProperties().setContentLength(10L));
        BlobItem sameNamedBlob = new BlobItem().setName(path).setIsPrefix(false)
                .setProperties(new BlobItemProperties().setContentLength(10L));
        mockHierarchy(path + "/", child);
        mockHierarchy(path, sameNamedBlob, new BlobItem().setName(path + "/").setIsPrefix(true));

        assertEquals(Collections.singletonList(path + "/child.csv"), browse(path, true));
        // without the row type the name is read by its extension, as before
        assertEquals(Collections.singletonList(path), browse(path, null));
    }

    private void mockHierarchy(String prefix, BlobItem... items) {
        @SuppressWarnings("unchecked")
        PagedIterable<BlobItem> blobItems = mock(PagedIterable.class);
        when(blobItems.iterator()).thenAnswer(invocation -> Arrays.asList(items).iterator());
        when(containerClient.listBlobsByHierarchy(Mockito.eq("/"),
                argThat((ListBlobsOptions options) -> options != null && prefix.equals(options.getPrefix())),
                isNull())).thenReturn(blobItems);
    }

    private List<String> browse(String path, Boolean isDirectory) {
        ResourcesServiceImpl service = new ResourcesServiceImpl();
        TenantDao tenantDao = mock(TenantDao.class);
        ReflectionTestUtils.setField(service, "storageOperator", storageOperator);
        ReflectionTestUtils.setField(service, "createDirectoryDtoValidator",
                new CreateDirectoryDtoValidator(storageOperator, tenantDao));
        ReflectionTestUtils.setField(service, "pagingResourceItemRequestTransformer",
                new PagingResourceItemRequestTransformer(storageOperator, tenantDao));
        return service.pagingResourceItem(PagingResourceItemRequest.builder()
                .loginUser(adminUser)
                .resourceAbsolutePath(path)
                .resourceType(ResourceType.FILE)
                .resourceNameKeyWord("")
                .isDirectory(isDirectory)
                .pageNo(1)
                .pageSize(20)
                .build()).getTotalList().stream().map(ResourceItemVO::getFullName).collect(Collectors.toList());
    }

    private void mockPlainBlobProperties(BlobClient blobClient) {
        // a flat-namespace blob has no x-ms-resource-type header, only a hierarchical directory has
        @SuppressWarnings("unchecked")
        Response<BlobProperties> properties = mock(Response.class);
        when(properties.getHeaders()).thenReturn(new HttpHeaders());
        when(properties.getValue()).thenReturn(mock(BlobProperties.class));
        when(blobClient.getPropertiesWithResponse(null, null, null)).thenReturn(properties);
    }

    private void deleteThroughResourceCenter() {
        deleteThroughResourceCenter(null);
    }

    private void deleteThroughResourceCenter(Boolean isDirectory) {
        deleteThroughResourceCenter(DIRECTORY, isDirectory);
    }

    private void deleteThroughResourceCenter(String path, Boolean isDirectory) {
        ResourcesServiceImpl service = new ResourcesServiceImpl();
        ReflectionTestUtils.setField(service, "storageOperator", storageOperator);
        ReflectionTestUtils.setField(service, "deleteResourceDtoValidator", deleteResourceDtoValidator);
        service.delete(DeleteResourceRequest.builder().loginUser(adminUser).resourceAbsolutePath(path)
                .isDirectory(isDirectory).build());
    }

    private void mockChildren(String path, String... names) {
        @SuppressWarnings("unchecked")
        PagedIterable<BlobItem> items = mock(PagedIterable.class);
        when(items.iterator()).thenAnswer(invocation -> Arrays.stream(names)
                .map(name -> new BlobItem().setName(name)).iterator());
        when(containerClient.listBlobs(argThat((ListBlobsOptions options) -> (path + "/").equals(options.getPrefix())),
                isNull())).thenReturn(items);
    }

    private DeleteResourceDto newDeleteResourceDto(String resourceAbsolutePath) {
        return DeleteResourceDto.builder()
                .loginUser(adminUser)
                .resourceAbsolutePath(resourceAbsolutePath)
                .build();
    }

    private BlobClient mockBlobExists(String name, boolean exists) {
        BlobClient blobClient = mock(BlobClient.class);
        when(blobClient.exists()).thenReturn(exists);
        when(containerClient.getBlobClient(name)).thenReturn(blobClient);
        return blobClient;
    }

    private AbsStorageOperator createAbsStorageOperator(BlobContainerClient containerClient) {
        BlobServiceClient serviceClient = mock(BlobServiceClient.class);
        @SuppressWarnings("unchecked")
        PagedIterable<BlobContainerItem> containers = mock(PagedIterable.class);
        when(containers.iterator())
                .thenReturn(Collections.singletonList(new BlobContainerItem().setName("test-container")).iterator());
        when(serviceClient.listBlobContainers()).thenReturn(containers);
        when(serviceClient.getBlobContainerClient("test-container")).thenReturn(containerClient);

        AbsStorageProperties properties = AbsStorageProperties.builder()
                .storageAccountName("test-account")
                .connectionString("test-connection-string")
                .containerName("test-container")
                .resourceUploadPath("/dolphinscheduler")
                .build();
        try (
                MockedConstruction<BlobServiceClientBuilder> construction =
                        Mockito.mockConstruction(BlobServiceClientBuilder.class, (builder, context) -> {
                            when(builder.endpoint("https://test-account.blob.core.windows.net/")).thenReturn(builder);
                            when(builder.connectionString("test-connection-string")).thenReturn(builder);
                            when(builder.buildClient()).thenReturn(serviceClient);
                        })) {
            return new AbsStorageOperator(properties);
        }
    }
}
