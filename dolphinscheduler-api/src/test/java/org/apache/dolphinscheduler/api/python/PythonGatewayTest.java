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

import org.apache.dolphinscheduler.api.permission.TaskResourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskSubWorkflowPermissionChecker;
import org.apache.dolphinscheduler.api.service.ExecutorService;
import org.apache.dolphinscheduler.api.service.ResourcesService;
import org.apache.dolphinscheduler.api.service.SchedulerService;
import org.apache.dolphinscheduler.api.service.TenantService;
import org.apache.dolphinscheduler.api.service.UsersService;
import org.apache.dolphinscheduler.api.service.WorkflowDefinitionService;
import org.apache.dolphinscheduler.common.enums.FailureStrategy;
import org.apache.dolphinscheduler.common.enums.Priority;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionTypeEnum;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.Schedule;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ScheduleDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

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
    private TaskResourcePermissionChecker taskResourcePermissionChecker;
    @Mock
    private TaskSubWorkflowPermissionChecker taskSubWorkflowPermissionChecker;
    @Mock
    private SchedulerService schedulerService;
    @Mock
    private ScheduleDao scheduleDao;
    @Mock
    private WorkflowDefinitionService workflowDefinitionService;
    @Mock
    private ExecutorService executorService;
    @Mock
    private ProjectDao projectDao;

    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Mock
    private TaskDefinitionDao taskDefinitionDao;
    @Mock
    private TaskDefinitionLogDao taskDefinitionLogDao;

    @Mock
    private ResourcesService resourcesService;

    @Mock
    private TenantService tenantService;

    @Mock
    private UsersService usersService;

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
    public void scheduleRequiresTenantBeforeWritingWorkflow() {
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> pythonGateway.createOrUpdateWorkflow("alice", "project", "daily", "", "[]", "{}", false,
                        "NONE", 0, 0, "default", 0, "[]", "[]", "{}", "PARALLEL"));
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> pythonGateway.createOrUpdateWorkflow("alice", "project", "daily", "", "[]", "{}", false,
                        "NONE", 0, 0, "default", 0, "[]", "[]", "{}", "PARALLEL", " "));
        Mockito.verifyNoInteractions(workflowDefinitionService, schedulerService);
    }

    @Test
    public void definitionOnlyNeedsNoTenantAndScheduleUsesExplicitTenant() {
        User user = new User();
        Project project = getTestProject();
        WorkflowDefinition workflow = getTestProcessDefinition();
        Mockito.when(usersService.queryUser("alice")).thenReturn(user);
        Mockito.when(projectDao.queryByName("project")).thenReturn(project);
        Mockito.when(workflowDefinitionService.createWorkflowDefinition(user, project.getCode(), "daily", "", "[]",
                null, 0, "[]", "[]", "{}", WorkflowExecutionTypeEnum.PARALLEL)).thenReturn(workflow);
        pythonGateway.createOrUpdateWorkflow("alice", "project", "daily", "", "[]", null, false,
                "NONE", 0, 0, "default", 0, "[]", "[]", "{}", "PARALLEL");
        Mockito.verifyNoInteractions(taskResourcePermissionChecker, taskSubWorkflowPermissionChecker, schedulerService);
        Schedule schedule = new Schedule();
        schedule.setId(7);
        Mockito.when(
                schedulerService.insertSchedule(user, project.getCode(), workflow.getCode(), "{}", WarningType.NONE,
                        0, FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "first", -1L))
                .thenReturn(schedule);
        pythonGateway.createOrUpdateWorkflow("alice", "project", "daily", "", "[]", "{}", false,
                "NONE", 0, 0, "default", 0, "[]", "[]", "{}", "PARALLEL", "first");
        Mockito.verify(taskResourcePermissionChecker).checkExecutionSettings(project.getCode(), "default", -1L, "first",
                0);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(workflow.getCode())).thenReturn(schedule);
        pythonGateway.createOrUpdateWorkflow("alice", "project", "daily", "", "[]", "{}", false,
                "NONE", 0, 0, "default", 0, "[]", "[]", "{}", "PARALLEL", "second");
        Mockito.verify(schedulerService).updateSchedule(user, project.getCode(), 7, "{}", WarningType.NONE, 0,
                FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "second", -1L);
    }

    @Test
    public void manualExecutionUsesExplicitTenant() {
        User user = new User();
        user.setTenantCode("legacy");
        Project project = getTestProject();
        WorkflowDefinition workflow = getTestProcessDefinition();
        Mockito.when(usersService.queryUser("alice")).thenReturn(user);
        Mockito.when(projectDao.queryByName("project")).thenReturn(project);
        Mockito.when(workflowDefinitionDao.queryByDefineName(project.getCode(), "daily")).thenReturn(workflow);
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> pythonGateway.execWorkflowInstance("alice", "project", "daily", "default", "NONE", 0, ""));
        Mockito.verifyNoInteractions(workflowDefinitionService, executorService);
        pythonGateway.execWorkflowInstance("alice", "project", "daily", "workers", "NONE", 3, "execution");
        Mockito.verify(taskResourcePermissionChecker).checkExecutionSettings(project.getCode(), "workers", null,
                "execution", 3);
        Mockito.verify(executorService).triggerWorkflowDefinition(
                Mockito.argThat(request -> "execution".equals(request.getTenantCode())
                        && request.getFailureStrategy() == FailureStrategy.CONTINUE
                        && request.getWorkflowInstancePriority() == Priority.MEDIUM));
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

}
