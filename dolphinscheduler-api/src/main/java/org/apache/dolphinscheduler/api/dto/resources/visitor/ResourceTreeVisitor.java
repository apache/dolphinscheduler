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
import java.util.Objects;

public class ResourceTreeVisitor implements Visitor {

    private List<StorageEntity> resourceList;

    public ResourceTreeVisitor() {
    }

    /**
     * constructor
     * @param resourceList resource list
     */
    public ResourceTreeVisitor(List<StorageEntity> resourceList) {
        this.resourceList = resourceList;
    }

    /**
     * visit
     * @return resoruce component
     */
    @Override
    public ResourceComponent visit(String rootPath) {
        ResourceComponent rootDirectory = new Directory();
        for (StorageEntity resource : resourceList) {
            // judge whether is root node
            if (rootNode(resource, rootPath)) {
                // if it is a root node.
                ResourceComponent tempResourceComponent = getResourceComponent(resource);
                rootDirectory.add(tempResourceComponent);
                if (collectsChildren(tempResourceComponent, resourceList)) {
                    tempResourceComponent.setChildren(setChildren(tempResourceComponent.getFullName(), resourceList));
                }
            }
        }
        return rootDirectory;
    }

    /**
     * set children
     * @param fullName   unique path
     * @param list  resource list
     * @return resource component list
     */
    public static List<ResourceComponent> setChildren(String fullName, List<StorageEntity> list) {
        // id is the unique value,
        List<ResourceComponent> childList = new ArrayList<>();
        for (StorageEntity resource : list) {
            if (Objects.equals(fullName, resource.getPfullName())) {
                ResourceComponent tempResourceComponent = getResourceComponent(resource);
                childList.add(tempResourceComponent);
            }
        }
        for (ResourceComponent resourceComponent : childList) {
            if (collectsChildren(resourceComponent, list)) {
                resourceComponent.setChildren(setChildren(resourceComponent.getFullName(), list));
            }
        }
        if (childList.size() == 0) {
            return new ArrayList<>();
        }
        return childList;
    }

    /**
     * A file and a directory can have the same full name, then only the directory gets the children. A node typed as a
     * file keeps them otherwise, as some storages type a directory with a dot in its name as a file.
     */
    private static boolean collectsChildren(ResourceComponent resourceComponent, List<StorageEntity> list) {
        return resourceComponent instanceof Directory || list.stream().noneMatch(
                resource -> resource.isDirectory()
                        && Objects.equals(resource.getFullName(), resourceComponent.getFullName()));
    }

    /**
     * Determine whether it is the root node
     * @param resource resource
     * @return true if it is the root node
     */
    public boolean rootNode(StorageEntity resource, String rootPath) {

        boolean isRootNode = true;
        if (!Objects.equals(resource.getPfullName(), rootPath)) {
            for (StorageEntity parent : resourceList) {
                if (Objects.equals(resource.getPfullName(), parent.getFullName())) {
                    isRootNode = false;
                    break;
                }
            }
        }

        return isRootNode;
    }

    /**
     * get resource component by resource
     * @param resource resource
     * @return resource component
     */
    private static ResourceComponent getResourceComponent(StorageEntity resource) {
        ResourceComponent tempResourceComponent;
        if (resource.isDirectory()) {
            tempResourceComponent = new Directory();
        } else {
            tempResourceComponent = new FileLeaf();
        }

        tempResourceComponent.setName(resource.getFileName());
        tempResourceComponent.setFullName(resource.getFullName());
        // A selector needs distinct keys for a directory and a file with the same name, a file keeps its path
        tempResourceComponent.setKey(resource.isDirectory() && !resource.getFullName().endsWith("/")
                ? resource.getFullName() + "/"
                : resource.getFullName());
        tempResourceComponent.setType(resource.getType());
        tempResourceComponent.setCurrentDir(resource.getRelativePath());
        return tempResourceComponent;
    }

}
