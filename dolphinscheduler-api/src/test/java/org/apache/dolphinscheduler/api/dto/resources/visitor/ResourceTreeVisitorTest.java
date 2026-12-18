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

import org.apache.dolphinscheduler.api.dto.resources.Directory;
import org.apache.dolphinscheduler.api.dto.resources.FileLeaf;
import org.apache.dolphinscheduler.api.dto.resources.ResourceComponent;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;

import java.util.ArrayList;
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

        StorageEntity resource2 = new StorageEntity();
        resource1.setFullName("/default/a/a1.txt");
        resource1.setPfullName("/default/a");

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

        StorageEntity resource2 = new StorageEntity();
        resource1.setFullName("/default/a/a1.txt");
        resource1.setPfullName("/default/a");

        resourceList.add(resource1);
        resourceList.add(resource2);

        ResourceTreeVisitor resourceTreeVisitor = new ResourceTreeVisitor(resourceList);
        Assertions.assertTrue(resourceTreeVisitor.rootNode(resource1, "/default"));
        Assertions.assertFalse(resourceTreeVisitor.rootNode(resource2, "/default"));
    }

    @Test
    public void childrenOfASameNamedPairBelongToTheDirectoryOnly() {
        List<StorageEntity> resourceList = new ArrayList<>();
        resourceList.add(newEntity("/default/reports", "/default", true));
        resourceList.add(newEntity("/default/reports", "/default", false));
        resourceList.add(newEntity("/default/reports/summary.csv", "/default/reports", false));

        List<ResourceComponent> nodes =
                new ResourceTreeVisitor(resourceList).visit("/default").getChildren();

        Assertions.assertEquals(2, nodes.size());
        ResourceComponent directory = nodes.get(0);
        ResourceComponent file = nodes.get(1);
        Assertions.assertTrue(directory instanceof Directory);
        Assertions.assertEquals(1, directory.getChildren().size());
        Assertions.assertTrue(file instanceof FileLeaf);
        Assertions.assertTrue(file.getChildren().isEmpty());
        // distinct keys for the selector, the file keeps its path
        Assertions.assertEquals("/default/reports/", directory.getKey());
        Assertions.assertEquals("/default/reports", file.getKey());
    }

    @Test
    public void aFolderTypedAsAFileKeepsItsChildren() {
        // other storages type a folder with a dot in its name as a file, its children must stay where they are
        List<StorageEntity> resourceList = new ArrayList<>();
        resourceList.add(newEntity("/default/data.v1", "/default", false));
        resourceList.add(newEntity("/default/data.v1/a.csv", "/default/data.v1", false));

        List<ResourceComponent> nodes =
                new ResourceTreeVisitor(resourceList).visit("/default").getChildren();

        Assertions.assertEquals(1, nodes.size());
        Assertions.assertEquals(1, nodes.get(0).getChildren().size());
        Assertions.assertEquals("/default/data.v1", nodes.get(0).getKey());
    }

    private static StorageEntity newEntity(String fullName, String pfullName, boolean directory) {
        StorageEntity entity = new StorageEntity();
        entity.setFullName(fullName);
        entity.setPfullName(pfullName);
        entity.setDirectory(directory);
        entity.setFileName(fullName.substring(fullName.lastIndexOf('/') + 1));
        return entity;
    }
}
