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

package org.apache.dolphinscheduler.api.dto.resources.visitor;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.dolphinscheduler.api.dto.resources.Directory;
import org.apache.dolphinscheduler.api.dto.resources.ResourceComponent;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class ResourceTreeVisitorTest {

    @Test
    public void visit() {
        List<StorageEntity> resourceList = new ArrayList<>();

        StorageEntity resource1 = new StorageEntity();
        resource1.setFullName("/default/a");
        resource1.setPfullName("/default");
        resource1.setDirectory(true);

        StorageEntity resource2 = new StorageEntity();
        resource2.setFullName("/default/a/a1.txt");
        resource2.setPfullName("/default/a");

        resourceList.add(resource1);
        resourceList.add(resource2);

        ResourceTreeVisitor resourceTreeVisitor = new ResourceTreeVisitor(resourceList);
        ResourceComponent resourceComponent = resourceTreeVisitor.visit("/default");
        Assertions.assertNotNull(resourceComponent.getChildren());
    }

    @Test
    public void rootNode() {
        List<StorageEntity> resourceList = new ArrayList<>();

        StorageEntity resource1 = new StorageEntity();
        resource1.setFullName("/default/a");
        resource1.setPfullName("/default");
        resource1.setDirectory(true);

        StorageEntity resource2 = new StorageEntity();
        resource2.setFullName("/default/a/a1.txt");
        resource2.setPfullName("/default/a");

        resourceList.add(resource1);
        resourceList.add(resource2);

        ResourceTreeVisitor resourceTreeVisitor = new ResourceTreeVisitor(resourceList);
        Assertions.assertTrue(resourceTreeVisitor.rootNode(resource1, "/default"));
        Assertions.assertFalse(resourceTreeVisitor.rootNode(resource2, "/default"));
    }

    @Test
    public void childOfSameNameDirectoryIsAttachedOnlyToTheDirectory() {
        String baseDirectory = "/tmp/dolphinscheduler/default/resources";
        String readmePath = baseDirectory + "/README";
        // COS lists the common prefixes, so the directory comes before the object
        List<StorageEntity> resourceList = Arrays.asList(
                buildEntity(readmePath, baseDirectory, "README", true),
                buildEntity(readmePath, baseDirectory, "README", false),
                buildEntity(readmePath + "/child.sql", readmePath, "child.sql", false));

        ResourceTreeVisitor resourceTreeVisitor = new ResourceTreeVisitor(resourceList);
        List<ResourceComponent> rootEntries = resourceTreeVisitor.visit(baseDirectory).getChildren();

        assertThat(rootEntries).hasSize(2);
        ResourceComponent directoryEntry = rootEntries.stream()
                .filter(Directory.class::isInstance)
                .findFirst()
                .orElseThrow(() -> new AssertionError("the directory entry was not visited"));
        ResourceComponent fileEntry = rootEntries.stream()
                .filter(entry -> !(entry instanceof Directory))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the file entry was not visited"));

        // the object and the directory share the same fullName, only the directory owns the child
        assertThat(fileEntry.getChildren()).isEmpty();
        assertThat(directoryEntry.getChildren())
                .extracting(ResourceComponent::getFullName)
                .containsExactly(readmePath + "/child.sql");

        // the two entries need distinct identities, while the file keeps the exact object key
        assertThat(directoryEntry.getKey()).isEqualTo(readmePath + "/");
        assertThat(fileEntry.getKey()).isEqualTo(readmePath);
        assertThat(directoryEntry.getKey()).isNotEqualTo(fileEntry.getKey());
        assertThat(rootEntries).extracting(ResourceComponent::getKey)
                .containsExactly(readmePath + "/", readmePath);
    }

    @Test
    public void filesOnlyListingKeepsFilesWithoutADirectoryParentReachable() {
        String baseDirectory = "/tmp/dolphinscheduler/default/resources";
        String readmePath = baseDirectory + "/catalog/README";
        // A files-only listing (S3) has no directory entries, so catalog/README is a file and
        // catalog/README/notes.sql only shares its path prefix with that file
        List<StorageEntity> resourceList = Arrays.asList(
                buildEntity(readmePath, baseDirectory + "/catalog", "README", false),
                buildEntity(readmePath + "/notes.sql", readmePath, "notes.sql", false));

        List<ResourceComponent> rootEntries = new ResourceTreeVisitor(resourceList).visit(baseDirectory).getChildren();

        // the file cannot own the child, so the child must stay reachable as a root entry
        assertThat(rootEntries)
                .extracting(ResourceComponent::getFullName)
                .containsExactlyInAnyOrder(readmePath, readmePath + "/notes.sql");
    }

    private StorageEntity buildEntity(String fullName, String pfullName, String fileName, boolean isDirectory) {
        return StorageEntity.builder()
                .fullName(fullName)
                .pfullName(pfullName)
                .fileName(fileName)
                .isDirectory(isDirectory)
                .type(ResourceType.FILE)
                .build();
    }

}
