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

package org.apache.dolphinscheduler.api.permission;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.validator.resource.ResourceFilePath;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.plugin.task.api.TaskPluginManager;
import org.apache.dolphinscheduler.plugin.task.api.enums.ResourceType;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.resource.AbstractResourceParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.resource.ResourceParametersHelper;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class TaskParameterPermissionChecker {

    private final ProjectResourceAuthorizationDao resourceAuthorizationDao;

    private final TenantDao tenantDao;
    private final StorageOperator storageOperator;

    public void checkPermission(long projectCode, Collection<? extends TaskDefinition> taskDefinitions) {
        if (taskDefinitions == null || taskDefinitions.isEmpty()) {
            return;
        }

        Set<Integer> datasourceIds = new HashSet<>();
        Set<String> grantedRoots = null;
        for (TaskDefinition taskDefinition : taskDefinitions) {
            AbstractParameters taskParameters = TaskPluginManager.parseTaskParameters(
                    taskDefinition.getTaskType(), taskDefinition.getTaskParams());
            List<ResourceInfo> files = taskParameters.getResourceFilesList();
            Set<Path> destinations = Collections.emptySet();
            if (files != null && !files.isEmpty()) {
                if (grantedRoots == null) {
                    grantedRoots = tenantDao.queryByProject(projectCode).stream()
                            .map(tenant -> storageOperator.getStorageBaseDirectory(tenant.getTenantCode(),
                                    org.apache.dolphinscheduler.spi.enums.ResourceType.FILE))
                            .collect(Collectors.toSet());
                }
                destinations = checkResourceFiles(files, grantedRoots);
            }
            for (String reference : taskParameters.requiredResourcePaths()) {
                try {
                    if (!destinations.contains(Paths.get(reference).normalize())) {
                        throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                                "Task resource is not selected: " + reference);
                    }
                } catch (InvalidPathException e) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, reference);
                }
            }
            ResourceParametersHelper resources = taskParameters.getResources();
            if (resources == null) {
                continue;
            }
            Map<Integer, AbstractResourceParameters> datasourceResources =
                    resources.getResourceMap(ResourceType.DATASOURCE);
            if (datasourceResources == null) {
                continue;
            }
            datasourceResources.keySet().stream()
                    .filter(datasourceId -> datasourceId != null && datasourceId > 0)
                    .forEach(datasourceIds::add);
        }

        if (datasourceIds.isEmpty()) {
            return;
        }

        Set<String> authorizedDatasourceIds = resourceAuthorizationDao
                .queryByProjectAndType(projectCode, ProjectResourceType.DATASOURCE).stream()
                .map(ProjectResourceAuthorization::getResourceKey).collect(Collectors.toSet());
        for (Integer datasourceId : datasourceIds) {
            if (!authorizedDatasourceIds.contains(datasourceId.toString())) {
                log.warn("Project is not authorized to use datasource, projectCode:{}, datasourceId:{}.",
                        projectCode, datasourceId);
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
        }
    }

    private Set<Path> checkResourceFiles(List<ResourceInfo> files, Set<String> grantedRoots) {
        // The Worker downloads all files of one task into the same working directory.
        Map<Path, String> sources = new HashMap<>();
        for (ResourceInfo file : files) {
            String path = file == null ? null : file.getResourceName();
            if (grantedRoots.stream().noneMatch(root -> ResourceFilePath.matches(root, path, false))) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            String relative = storageOperator.getResourceMetaData(path).getResourceRelativePath();
            Path destination = Paths.get(relative).normalize();
            String previous = sources.putIfAbsent(destination, path);
            if (previous != null && !previous.equals(path)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                        "Conflicting task resource paths: " + relative);
            }
        }
        for (Path destination : sources.keySet()) {
            for (Path parent = destination.getParent(); parent != null; parent = parent.getParent()) {
                if (sources.containsKey(parent)) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                            "Conflicting task resource paths: " + parent + " and " + destination);
                }
            }
        }
        return sources.keySet();
    }
}
