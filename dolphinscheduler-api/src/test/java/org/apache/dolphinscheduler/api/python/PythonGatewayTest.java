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

package org.apache.dolphinscheduler.api.python;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.api.service.ResourcesService;
import org.apache.dolphinscheduler.api.service.TenantService;
import org.apache.dolphinscheduler.api.service.UsersService;
import org.apache.dolphinscheduler.api.service.WorkflowDefinitionService;
import org.apache.dolphinscheduler.dao.entity.DataSource;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.DataSourceDao;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.spi.enums.DbType;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.Arrays;
import java.util.Date;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * python gate test
 */
@ExtendWith(MockitoExtension.class)
public class PythonGatewayTest {

    @InjectMocks
    private PythonGateway pythonGateway;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Mock
    private TaskDefinitionDao taskDefinitionDao;

    @Mock
    private ResourcesService resourcesService;

    @Mock
    private TenantService tenantService;

    @Mock
    private UsersService usersService;

    @Mock
    private DataSourceDao dataSourceDao;

    @Mock
    private ProjectService projectService;

    @Mock
    private WorkflowDefinitionService workflowDefinitionService;

    @Test
    void datasourceLookupRequiresAnUnambiguousNameAndOptionalType() {
        DataSource mysql = new DataSource();
        mysql.setType(DbType.MYSQL);
        DataSource postgres = new DataSource();
        postgres.setType(DbType.POSTGRESQL);
        Mockito.when(dataSourceDao.queryDataSourceByName("example")).thenReturn(Arrays.asList(mysql, postgres));

        Assertions.assertSame(mysql, pythonGateway.getDatasource("example", "mysql"));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pythonGateway.getDatasource("example", null));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pythonGateway.getDatasource("example", "oracle"));
    }

    @Test
    public void testGetWorkflowInfoWithExistingName() {
        User user = getTestUser();
        Project project = getTestProject();
        WorkflowDefinition workflow = getTestProcessDefinition();
        Mockito.when(usersService.queryUser(user.getUserName())).thenReturn(user);
        Mockito.when(projectService.queryByName(user, project.getName())).thenReturn(project);
        Status status = Status.WORKFLOW_DEFINITION_NAME_EXIST;
        Mockito.doThrow(new ServiceException(new String(status.getCode()), status.getMsg()))
                .when(workflowDefinitionService)
                .verifyWorkflowDefinitionName(user, project.getCode(), workflow.getName(), 0L);
        Mockito.when(workflowDefinitionDao.queryByDefineName(project.getCode(), workflow.getName()))
                .thenReturn(workflow);

        Map<String, Object> info =
                pythonGateway.getWorkflowInfo(user.getUserName(), project.getName(), workflow.getName());
        Assertions.assertEquals(workflow.getCode(), info.get("code"));
    }

    @Test
    public void testLegacySdkQueueArgumentsAreIgnored() throws Exception {
        Tenant tenant = new Tenant("tenant", "description");
        User user = getTestUser();
        Mockito.when(tenantService.createTenantIfNotExists("tenant", "description")).thenReturn(tenant);
        Mockito.when(usersService.createUserIfNotExists("ut-user", "password", "email", "phone", "tenant", 1))
                .thenReturn(user);

        Assertions.assertSame(tenant, pythonGateway.createTenant("tenant", "description", "legacy-queue"));
        Assertions.assertSame(user,
                pythonGateway.createUser("ut-user", "password", "email", "phone", "tenant", "legacy-queue", 1));
    }

    @Test
    public void testGetCodeAndVersion() {
        Project project = getTestProject();
        Mockito.when(projectDao.queryByName(project.getName())).thenReturn(project);

        WorkflowDefinition workflowDefinition = getTestProcessDefinition();
        Mockito.when(workflowDefinitionDao.queryByDefineName(project.getCode(), workflowDefinition.getName()))
                .thenReturn(workflowDefinition);

        TaskDefinition taskDefinition = getTestTaskDefinition();
        Mockito.when(taskDefinitionDao.queryByName(project.getCode(), workflowDefinition.getCode(),
                taskDefinition.getName())).thenReturn(taskDefinition);

        Map<String, Long> result = pythonGateway.getCodeAndVersion(project.getName(), workflowDefinition.getName(),
                taskDefinition.getName());
        Assertions.assertEquals(result.get("code").longValue(), taskDefinition.getCode());
    }

    @Test
    public void testGetDependentInfo() {
        Project project = getTestProject();
        Mockito.when(projectDao.queryByName(project.getName())).thenReturn(project);

        WorkflowDefinition workflowDefinition = getTestProcessDefinition();
        Mockito.when(workflowDefinitionDao.queryByDefineName(project.getCode(), workflowDefinition.getName()))
                .thenReturn(workflowDefinition);

        TaskDefinition taskDefinition = getTestTaskDefinition();
        Mockito.when(taskDefinitionDao.queryByName(project.getCode(), workflowDefinition.getCode(),
                taskDefinition.getName())).thenReturn(taskDefinition);

        Map<String, Object> result = pythonGateway.getDependentInfo(project.getName(), workflowDefinition.getName(),
                taskDefinition.getName());
        Assertions.assertEquals((long) result.get("taskDefinitionCode"), taskDefinition.getCode());
    }

    @Test
    public void testQueryResourcesFileInfo() throws Exception {
        User user = getTestUser();
        StorageEntity storageEntity = getTestResource();

        Mockito.when(resourcesService.queryFileStatus(user.getUserName(), storageEntity.getFullName()))
                .thenReturn(storageEntity);
        StorageEntity result = pythonGateway.queryResourcesFileInfo(user.getUserName(), storageEntity.getFullName());
        Assertions.assertEquals(result.getFullName(), storageEntity.getFullName());
    }

    private StorageEntity getTestResource() {
        StorageEntity storageEntity = new StorageEntity();
        storageEntity.setType(ResourceType.FILE);
        storageEntity.setFullName("/dev/test.py");
        return storageEntity;
    }

    private User getTestUser() {
        User user = new User();
        user.setId(1);
        user.setUserName("ut-user");
        return user;
    }

    private Project getTestProject() {
        Project project = new Project();
        project.setName("ut-project");
        project.setUserId(111);
        project.setCode(1L);
        project.setCreateTime(new Date());
        project.setUpdateTime(new Date());
        return project;
    }

    private WorkflowDefinition getTestProcessDefinition() {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(1L);
        workflowDefinition.setName("ut-process-definition");
        workflowDefinition.setProjectCode(1L);
        workflowDefinition.setUserId(111);
        workflowDefinition.setUpdateTime(new Date());
        workflowDefinition.setCreateTime(new Date());
        return workflowDefinition;
    }

    private TaskDefinition getTestTaskDefinition() {
        TaskDefinition taskDefinition = new TaskDefinition();
        taskDefinition.setCode(888888L);
        taskDefinition.setName("ut-task-definition");
        taskDefinition.setProjectCode(1L);
        taskDefinition.setTaskType("SHELL");
        taskDefinition.setUserId(111);
        taskDefinition.setResourceIds("1");
        taskDefinition.setWorkerGroup("default");
        taskDefinition.setEnvironmentCode(1L);
        taskDefinition.setVersion(1);
        taskDefinition.setCreateTime(new Date());
        taskDefinition.setUpdateTime(new Date());
        return taskDefinition;
    }

    @Test
    public void fileInfoUsesRequestingUser() {
        StorageEntity file = Mockito.mock(StorageEntity.class);
        Mockito.when(file.getFileName()).thenReturn("job.sh");
        Mockito.when(resourcesService.queryFileStatus("alice", "/tenant/resources/job.sh")).thenReturn(file);
        Assertions.assertEquals("job.sh",
                pythonGateway.getResourcesFileInfo("alice", "/tenant/resources/job.sh").get("name"));
    }

}
