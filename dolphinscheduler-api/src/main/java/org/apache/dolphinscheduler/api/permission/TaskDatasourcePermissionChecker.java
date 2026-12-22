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
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.dao.entity.DataSource;
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.repository.DataSourceDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.plugin.datasource.api.plugin.DataSourcePluginManager;
import org.apache.dolphinscheduler.plugin.task.api.TaskPluginManager;
import org.apache.dolphinscheduler.plugin.task.api.enums.ResourceType;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.SqlParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.resource.AbstractResourceParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.resource.ResourceParametersHelper;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

@Slf4j
@Component
public class TaskDatasourcePermissionChecker {

    private final ProjectResourceAuthorizationDao resourceAuthorizationDao;

    private final DataSourceDao dataSourceDao;

    public TaskDatasourcePermissionChecker(ProjectResourceAuthorizationDao resourceAuthorizationDao,
                                           DataSourceDao dataSourceDao) {
        this.dataSourceDao = dataSourceDao;
        this.resourceAuthorizationDao = resourceAuthorizationDao;
    }

    public void checkPermission(long projectCode, Collection<? extends TaskDefinition> taskDefinitions) {
        if (taskDefinitions == null || taskDefinitions.isEmpty()) {
            return;
        }

        List<SqlParameters> sqlTasks = new ArrayList<>();
        Set<Integer> datasourceIds = new HashSet<>();
        for (TaskDefinition taskDefinition : taskDefinitions) {
            AbstractParameters taskParameters = TaskPluginManager.parseTaskParameters(
                    taskDefinition.getTaskType(), taskDefinition.getTaskParams());
            if (taskParameters instanceof SqlParameters) {
                SqlParameters sql = (SqlParameters) taskParameters;
                if (sql.getDatasource() <= 0) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "SQL datasource");
                }
                sqlTasks.add(sql);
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
        if (!sqlTasks.isEmpty()) {
            validateSqlTasks(sqlTasks);
        }
    }

    private void validateSqlTasks(List<SqlParameters> tasks) {
        Set<Integer> ids = tasks.stream().map(SqlParameters::getDatasource).collect(Collectors.toSet());
        Map<Integer, DataSource> sources = dataSourceDao.queryByIds(ids).stream()
                .collect(Collectors.toMap(DataSource::getId, source -> source));
        for (SqlParameters task : tasks) {
            DataSource source = sources.get(task.getDatasource());
            if (source == null) {
                throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
            }
            if (!DataSourcePluginManager.supportsSqlTask(source.getType())) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "unsupported SQL datasource type");
            }
            if (!source.getType().name().equals(task.getType())) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "SQL datasource type mismatch");
            }
            String setting = task.getSqlSessionSetting();
            if (setting != null && !setting.isEmpty()) {
                try {
                    DataSourcePluginManager.getSqlDataSourceProcessor(source.getType())
                            .createSqlConnectionParams(source.getConnectionParams(), setting);
                } catch (IllegalArgumentException e) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "SQL session setting");
                }
            }
        }
    }
}
