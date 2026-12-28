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

package org.apache.dolphinscheduler.api.service;

import org.apache.dolphinscheduler.api.controller.AbstractControllerTest;
import org.apache.dolphinscheduler.api.dto.resources.CreateFileDto;
import org.apache.dolphinscheduler.api.dto.resources.CreateFileRequest;
import org.apache.dolphinscheduler.api.enums.ExecuteType;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.executor.workflow.RepeatRunningWorkflowInstanceExecutorDelegate;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.api.validator.resource.CreateDirectoryDtoValidator;
import org.apache.dolphinscheduler.api.validator.resource.CreateFileDtoValidator;
import org.apache.dolphinscheduler.api.validator.resource.FileRequestTransformer;
import org.apache.dolphinscheduler.api.vo.resources.ResourceRoot;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.Priority;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.TimeoutFlag;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionTypeEnum;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstanceRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;
import org.apache.dolphinscheduler.dao.mapper.ProjectMapper;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.TaskDefinitionMapper;
import org.apache.dolphinscheduler.dao.mapper.TenantMapper;
import org.apache.dolphinscheduler.dao.mapper.UserMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowDefinitionMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowInstanceRelationMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationLogMapper;
import org.apache.dolphinscheduler.dao.mapper.WorkflowTaskRelationMapper;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.node.ObjectNode;

@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:workflow_authorization_lifecycle;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=true;"
})
@Transactional
public class WorkflowAuthorizationLifecycleTest extends AbstractControllerTest {

    private static final long PROJECT_CODE = 8877201L;
    private static final long WORKFLOW_CODE = 8877211L;
    private static final long CHILD_WORKFLOW_CODE = 8877212L;
    private static final long SHELL_TASK_CODE = 8877221L;
    private static final long DEPENDENT_TASK_CODE = 8877222L;

    @Autowired
    private WorkflowDefinitionService workflowDefinitionService;
    @Autowired
    private WorkflowInstanceService workflowInstanceService;
    @Autowired
    private ExecutorService executorService;
    @Autowired
    private TenantMapper tenantMapper;
    @Autowired
    private ResourcesService resourcesService;
    @Autowired
    private StorageOperator storageOperator;
    @Autowired
    private CreateDirectoryDtoValidator resourceValidator;
    @Autowired
    private FileRequestTransformer fileRequestTransformer;
    @Autowired
    private CreateFileDtoValidator fileValidator;
    @MockBean
    private RepeatRunningWorkflowInstanceExecutorDelegate repeatRunningDelegate;
    @Autowired
    private ProjectResourceAuthorizationService projectResourceAuthorizationService;
    @Autowired
    private ProjectAuthorizationService projectAuthorizationService;
    @Autowired
    private WorkflowLineageService workflowLineageService;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private UsersService usersService;
    @Autowired
    private ProjectService projectService;
    @Autowired
    private ProjectMapper projectMapper;
    @Autowired
    private WorkflowDefinitionMapper workflowDefinitionMapper;
    @Autowired
    private WorkflowDefinitionLogMapper workflowDefinitionLogMapper;
    @Autowired
    private TaskDefinitionMapper taskDefinitionMapper;
    @Autowired
    private TaskDefinitionLogMapper taskDefinitionLogMapper;
    @Autowired
    private WorkflowTaskRelationMapper workflowTaskRelationMapper;
    @Autowired
    private WorkflowTaskRelationLogMapper workflowTaskRelationLogMapper;
    @Autowired
    private WorkflowInstanceMapper workflowInstanceMapper;
    @Autowired
    private WorkflowInstanceRelationMapper workflowInstanceRelationMapper;

    @BeforeEach
    public void createProject() {
        Project project = new Project();
        project.setCode(PROJECT_CODE);
        project.setName("authorization-lifecycle");
        project.setUserId(user.getId());
        project.setCreateTime(new Date());
        projectMapper.insert(project);
        projectResourceAuthorizationService.grantResource(user, PROJECT_CODE, ProjectResourceType.WORKER_GROUP,
                "default");
    }

    @Test
    public void resourceAccessRequiresPermissionAndTenantGrantOnTheSameProject() {
        Tenant tenant = new Tenant();
        tenant.setTenantCode("shared");
        tenantMapper.insert(tenant);
        User member = new User();
        member.setUserName("resource-member");
        member.setUserType(UserType.GENERAL_USER);
        member.setTenantId(tenant.getId());
        userMapper.insert(member);
        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, member.getId(),
                Collections.singleton(ProjectPermission.VIEW));
        Assertions.assertTrue(resourcesService.queryResourceRoots(member).isEmpty());
        projectResourceAuthorizationService.grantResource(user, PROJECT_CODE, ProjectResourceType.TENANT,
                tenant.getId().toString());
        ResourceRoot root = resourcesService.queryResourceRoots(member).get(0);
        Assertions.assertEquals("shared", root.getTenantCode());
        Assertions.assertEquals(EnumSet.of(ProjectPermission.VIEW), root.getPermissions());
        String path = storageOperator.getStorageBaseDirectory("shared", ResourceType.FILE) + "/job.sh";
        resourceValidator.requirePermission(member, path, ProjectPermission.VIEW);
        Assertions.assertThrows(ServiceException.class,
                () -> resourceValidator.requirePermission(member, path, ProjectPermission.DEVELOP));

        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, member.getId(),
                EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP));
        Assertions.assertEquals(EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP),
                resourcesService.queryResourceRoots(member).get(0).getPermissions());
        resourceValidator.requirePermission(member, path, ProjectPermission.DEVELOP);

        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, member.getId(),
                Collections.singleton(ProjectPermission.ADMIN));
        List<ResourceRoot> roots = resourcesService.queryResourceRoots(member);
        Assertions.assertEquals(1, roots.size());
        Assertions.assertEquals(EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP),
                roots.get(0).getPermissions());
        resourceValidator.requirePermission(member, path, ProjectPermission.VIEW);
        resourceValidator.requirePermission(member, path, ProjectPermission.DEVELOP);

        projectResourceAuthorizationService.revokeResource(user, PROJECT_CODE, ProjectResourceType.TENANT,
                tenant.getId().toString());
        Assertions.assertThrows(ServiceException.class,
                () -> resourceValidator.requirePermission(member, path, ProjectPermission.VIEW));
        Assertions.assertThrows(ServiceException.class,
                () -> resourceValidator.requirePermission(member, path, ProjectPermission.DEVELOP));
        Assertions.assertTrue(resourcesService.queryResourceRoots(member).isEmpty());
    }

    @Test
    public void resourceRootsCombineOnlyPermissionsFromProjectsGrantedTheTenant() {
        Tenant tenant = new Tenant();
        tenant.setTenantCode("shared-files");
        tenantMapper.insert(tenant);
        User member = new User();
        member.setUserName("file-contributor");
        member.setUserType(UserType.GENERAL_USER);
        userMapper.insert(member);
        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, member.getId(),
                Collections.singleton(ProjectPermission.DEVELOP));
        projectResourceAuthorizationService.grantResource(user, PROJECT_CODE, ProjectResourceType.TENANT,
                tenant.getId().toString());

        Project other = new Project();
        other.setCode(PROJECT_CODE + 1);
        other.setName("resource-viewer");
        other.setUserId(user.getId());
        other.setCreateTime(new Date());
        projectMapper.insert(other);
        projectAuthorizationService.replaceMemberPermissions(user, other.getCode(), member.getId(),
                Collections.singleton(ProjectPermission.VIEW));

        List<ResourceRoot> roots = resourcesService.queryResourceRoots(member);
        Assertions.assertEquals(1, roots.size());
        Assertions.assertEquals(EnumSet.of(ProjectPermission.DEVELOP), roots.get(0).getPermissions());
        String path = roots.get(0).getFullName() + "/job.sh";
        resourceValidator.requirePermission(member, path, ProjectPermission.DEVELOP);
        Assertions.assertThrows(ServiceException.class,
                () -> resourceValidator.requirePermission(member, path, ProjectPermission.VIEW));

        projectResourceAuthorizationService.grantResource(user, other.getCode(), ProjectResourceType.TENANT,
                tenant.getId().toString());
        roots = resourcesService.queryResourceRoots(member);
        Assertions.assertEquals(1, roots.size());
        Assertions.assertEquals(EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP),
                roots.get(0).getPermissions());
        resourceValidator.requirePermission(member, path, ProjectPermission.VIEW);
    }

    @Test
    public void uploadUsesSelectedTenantAndRejectsAmbiguousRoot() {
        User member = new User();
        member.setUserName("file-developer");
        member.setUserType(UserType.GENERAL_USER);
        userMapper.insert(member);
        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, member.getId(),
                EnumSet.of(ProjectPermission.VIEW, ProjectPermission.DEVELOP));
        for (String code : Arrays.asList("files-a", "files-b")) {
            Tenant tenant = new Tenant();
            tenant.setTenantCode(code);
            tenantMapper.insert(tenant);
            projectResourceAuthorizationService.grantResource(user, PROJECT_CODE, ProjectResourceType.TENANT,
                    tenant.getId().toString());
        }
        CreateFileRequest request = CreateFileRequest.builder()
                .loginUser(member).type(ResourceType.FILE).fileName("job.sh")
                .file(new MockMultipartFile("file", new byte[]{1}))
                .parentAbsoluteDirectory("/").build();
        Assertions.assertThrows(ServiceException.class, () -> fileRequestTransformer.transform(request));
        String root = storageOperator.getStorageBaseDirectory("files-b", ResourceType.FILE);
        request.setParentAbsoluteDirectory(root);
        CreateFileDto upload = fileRequestTransformer.transform(request);
        Assertions.assertEquals(root + "/job.sh", upload.getFileAbsolutePath());
        fileValidator.validate(upload);
        request.setParentAbsoluteDirectory(storageOperator.getStorageBaseDirectory("files-c", ResourceType.FILE));
        Assertions.assertThrows(ServiceException.class,
                () -> fileValidator.validate(fileRequestTransformer.transform(request)));
    }

    @Test
    public void projectCreatorReceivesOnlyAdminAndLosesAccessAfterRevocation() {
        User creator = new User();
        creator.setUserName("project-creator");
        creator.setUserType(UserType.GENERAL_USER);
        userMapper.insert(creator);
        Result<?> result = projectService.createProject(creator, "member-created", "description");
        Assertions.assertTrue(result.isSuccess());
        Project project = (Project) result.getData();
        long code = project.getCode();
        Assertions.assertEquals(creator.getId(), project.getUserId());
        Assertions.assertEquals(Collections.singleton(ProjectPermission.ADMIN),
                projectAuthorizationService.queryMemberPermissions(creator, code, creator.getId()));
        Assertions.assertThrows(ServiceException.class, () -> projectService.deleteProject(creator, PROJECT_CODE));

        User successor = new User();
        successor.setUserName("project-successor");
        successor.setUserType(UserType.GENERAL_USER);
        userMapper.insert(successor);
        projectAuthorizationService.replaceMemberPermissions(creator, code, successor.getId(),
                Collections.singleton(ProjectPermission.ADMIN));
        projectAuthorizationService.replaceMemberPermissions(successor, code, creator.getId(), Collections.emptySet());
        Assertions.assertThrows(ServiceException.class, () -> projectService.update(creator, code, "changed", ""));
        Assertions.assertThrows(ServiceException.class, () -> projectService.deleteProject(creator, code));
        Assertions.assertThrows(ServiceException.class,
                () -> projectAuthorizationService.requirePermission(creator, code, ProjectPermission.VIEW));
        Assertions.assertTrue(projectService.deleteProject(successor, code).isSuccess());
        Assertions.assertNull(projectMapper.queryByCode(code));
    }

    @Test
    public void legacyProjectGrantsCannotDemoteProjectAdmins() {
        User manager = new User();
        manager.setUserName("legacy-grant-target");
        manager.setUserType(UserType.GENERAL_USER);
        userMapper.insert(manager);
        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, manager.getId(),
                Collections.singleton(ProjectPermission.ADMIN));
        String projectId = String.valueOf(projectMapper.queryByCode(PROJECT_CODE).getId());

        ServiceException denied = Assertions.assertThrows(ServiceException.class,
                () -> usersService.grantProject(user, manager.getId(), projectId));
        Assertions.assertEquals(Status.PROJECT_ADMIN_REQUIRES_MEMBER_API.getCode(), denied.getCode());
        Assertions.assertThrows(ServiceException.class,
                () -> usersService.grantProjectWithReadPerm(user, manager.getId(), projectId));
        Assertions.assertThrows(ServiceException.class,
                () -> usersService.revokeProjectById(user, manager.getId(), projectId));
        Assertions.assertThrows(ServiceException.class,
                () -> usersService.grantProjectByCode(user, manager.getId(), PROJECT_CODE));
        Assertions.assertThrows(ServiceException.class,
                () -> usersService.revokeProject(user, manager.getId(), PROJECT_CODE));
        Assertions.assertEquals(Collections.singleton(ProjectPermission.ADMIN),
                projectAuthorizationService.queryMemberPermissions(user, PROJECT_CODE, manager.getId()));
    }

    @Test
    public void projectAdminCanDelegateOnlyWithinTheProject() {
        User manager = new User();
        manager.setUserName("project-manager");
        manager.setUserType(UserType.GENERAL_USER);
        userMapper.insert(manager);
        User member = new User();
        member.setUserName("project-member");
        member.setUserType(UserType.GENERAL_USER);
        userMapper.insert(member);
        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, manager.getId(),
                Collections.singleton(ProjectPermission.ADMIN));

        PageInfo<Project> page =
                (PageInfo<Project>) projectService.queryProjectListPaging(manager, 10, 1, null).getData();
        Assertions.assertEquals(1, page.getTotal());
        Assertions.assertEquals(EnumSet.allOf(ProjectPermission.class), page.getTotalList().get(0).getPermissions());
        Assertions.assertTrue(projectService.update(manager, PROJECT_CODE, "renamed", "desc").isSuccess());
        Assertions.assertEquals(Collections.singleton(ProjectPermission.ADMIN),
                projectAuthorizationService.queryMemberPermissions(manager, PROJECT_CODE, manager.getId()));
        Assertions.assertThrows(ServiceException.class, () -> projectResourceAuthorizationService.revokeResource(
                manager, PROJECT_CODE, ProjectResourceType.WORKER_GROUP, "default"));

        projectAuthorizationService.replaceMemberPermissions(manager, PROJECT_CODE, member.getId(),
                Collections.singleton(ProjectPermission.ADMIN));
        projectAuthorizationService.replaceMemberPermissions(member, PROJECT_CODE, manager.getId(),
                Collections.singleton(ProjectPermission.VIEW));
        Assertions.assertThrows(ServiceException.class, () -> projectAuthorizationService.replaceMemberPermissions(
                manager, PROJECT_CODE, manager.getId(), Collections.singleton(ProjectPermission.ADMIN)));
        projectAuthorizationService.replaceMemberPermissions(member, PROJECT_CODE, member.getId(),
                Collections.emptySet());
        Assertions.assertThrows(ServiceException.class,
                () -> projectAuthorizationService.requirePermission(member, PROJECT_CODE, ProjectPermission.VIEW));
    }

    @Test
    public void developOnlyMemberCanDeleteOfflineWorkflow() {
        createWorkflow(WORKFLOW_CODE, 1);
        User member = new User();
        member.setUserName("develop-only-member");
        member.setUserType(UserType.GENERAL_USER);
        userMapper.insert(member);
        projectAuthorizationService.replaceMemberPermissions(user, PROJECT_CODE, member.getId(),
                Collections.singleton(ProjectPermission.DEVELOP));

        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> workflowLineageService.taskDependentMsg(member, PROJECT_CODE, WORKFLOW_CODE, 0));
        Assertions.assertEquals(Status.USER_NO_OPERATION_PROJECT_PERM.getCode(), error.getCode());

        workflowDefinitionService.deleteWorkflowDefinitionByCode(member, WORKFLOW_CODE);

        Assertions.assertNull(workflowDefinitionMapper.queryByCode(WORKFLOW_CODE));
    }

    @ParameterizedTest
    @CsvSource({"8877211,8877221,true", "8877211,8877223,false", "8877212,8877221,false"})
    public void editHistoricalInstanceChecksDependentReferences(long referencedWorkflow, long referencedTask,
                                                                boolean valid) {
        createHistoricalTasks(referencedWorkflow, referencedTask);
        WorkflowInstance instance = createInstance(
                workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(WORKFLOW_CODE, 1), Flag.NO);
        List<TaskDefinitionLog> tasks = Arrays.asList(
                taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(SHELL_TASK_CODE, 1),
                taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(DEPENDENT_TASK_CODE, 1));
        String taskJson = JSONUtils.toJsonString(tasks);
        String relationJson = JSONUtils.toJsonString(
                workflowTaskRelationLogMapper.queryByWorkflowCodeAndVersion(WORKFLOW_CODE, 1));

        if (valid) {
            workflowInstanceService.updateWorkflowInstance(user, PROJECT_CODE, instance.getId(), relationJson,
                    taskJson, null, false, "[]", "[]", 60);
            WorkflowInstance updated = workflowInstanceMapper.selectById(instance.getId());
            Assertions.assertEquals(60, updated.getTimeout());
            Assertions.assertTrue(updated.getWorkflowDefinitionVersion() > 2);

            Tenant tenant = new Tenant();
            tenant.setTenantCode("lifecycle-tenant");
            tenantMapper.insert(tenant);
            projectResourceAuthorizationService.grantResource(user, PROJECT_CODE, ProjectResourceType.TENANT,
                    tenant.getId().toString());
            updated.setTenantCode(tenant.getTenantCode());
            workflowInstanceMapper.updateById(updated);

            executorService.controlWorkflowInstance(user, instance.getId(), ExecuteType.REPEAT_RUNNING);
            Mockito.verify(repeatRunningDelegate).execute(Mockito.any());
        } else {
            ServiceException error = Assertions.assertThrows(ServiceException.class,
                    () -> workflowInstanceService.updateWorkflowInstance(user, PROJECT_CODE, instance.getId(),
                            relationJson, taskJson, null, false, "[]", "[]", 60));
            Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), error.getCode());
            Assertions.assertEquals(1, workflowInstanceMapper.selectById(instance.getId())
                    .getWorkflowDefinitionVersion());
        }
        Assertions.assertEquals(2, workflowDefinitionMapper.queryByCode(WORKFLOW_CODE).getVersion());
    }

    @ParameterizedTest
    @ValueSource(strings = {"omitted", "explicit-mismatch", "persisted-mismatch", "unlinked"})
    public void editHistoricalInstanceChecksBrowserTaskMembershipAndOwnership(String scenario) {
        createHistoricalTasks(WORKFLOW_CODE, SHELL_TASK_CODE);
        WorkflowInstance instance = createInstance(
                workflowDefinitionLogMapper.queryByDefinitionCodeAndVersion(WORKFLOW_CODE, 1), Flag.NO);
        TaskDefinitionLog shell = taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(SHELL_TASK_CODE, 1);
        TaskDefinitionLog dependent = taskDefinitionLogMapper.queryByDefinitionCodeAndVersion(DEPENDENT_TASK_CODE, 1);
        ObjectNode editedShell = JSONUtils.parseObject(JSONUtils.toJsonString(shell), ObjectNode.class);
        editedShell.put("description", "Updated in the DAG editor");
        editedShell.remove("projectCode");
        if ("explicit-mismatch".equals(scenario)) {
            editedShell.put("projectCode", PROJECT_CODE + 1);
        } else if ("persisted-mismatch".equals(scenario)) {
            shell.setProjectCode(PROJECT_CODE + 1);
            taskDefinitionLogMapper.updateById(shell);
        }
        String taskJson = JSONUtils.toJsonString(Arrays.asList(editedShell, dependent));
        List<WorkflowTaskRelationLog> relations =
                workflowTaskRelationLogMapper.queryByWorkflowCodeAndVersion(WORKFLOW_CODE, 1);
        if ("unlinked".equals(scenario)) {
            relations.removeIf(relation -> relation.getPostTaskCode() == SHELL_TASK_CODE);
        }
        String relationJson = JSONUtils.toJsonString(relations);

        if ("omitted".equals(scenario)) {
            workflowInstanceService.updateWorkflowInstance(user, PROJECT_CODE, instance.getId(), relationJson,
                    taskJson, null, false, "[]", "[]", 60);
            WorkflowInstance updated = workflowInstanceMapper.selectById(instance.getId());
            Assertions.assertTrue(updated.getWorkflowDefinitionVersion() > 2);
        } else {
            ServiceException error = Assertions.assertThrows(ServiceException.class,
                    () -> workflowInstanceService.updateWorkflowInstance(user, PROJECT_CODE, instance.getId(),
                            relationJson, taskJson, null, false, "[]", "[]", 60));
            Status expected = "unlinked".equals(scenario) ? Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION
                    : Status.PROJECT_WORKFLOW_NOT_MATCH;
            Assertions.assertEquals(expected.getCode(), error.getCode());
            Assertions.assertEquals(1, workflowInstanceMapper.selectById(instance.getId())
                    .getWorkflowDefinitionVersion());
        }
    }

    @Test
    public void definitionUpdateCanAddTaskAndSameWorkflowReferenceTogether() {
        WorkflowDefinition workflow = createWorkflow(WORKFLOW_CODE, 1);
        List<TaskDefinitionLog> tasks = workflowTasks(WORKFLOW_CODE, SHELL_TASK_CODE);
        tasks.forEach(task -> task.setProjectCode(0));
        String taskJson = JSONUtils.toJsonString(tasks);
        String relationJson = JSONUtils.toJsonString(Arrays.asList(
                rootTaskRelation(SHELL_TASK_CODE), rootTaskRelation(DEPENDENT_TASK_CODE)));

        workflowDefinitionService.updateWorkflowDefinition(user, PROJECT_CODE, workflow.getName(), WORKFLOW_CODE,
                "", "[]", "[]", 0, relationJson, taskJson, WorkflowExecutionTypeEnum.PARALLEL);

        Assertions.assertEquals(2, workflowTaskRelationMapper.queryByWorkflowDefinitionCode(WORKFLOW_CODE).size());
        Assertions.assertNotNull(taskDefinitionMapper.queryByCode(SHELL_TASK_CODE));
        Assertions.assertNotNull(taskDefinitionMapper.queryByCode(DEPENDENT_TASK_CODE));
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    public void instanceWithMissingVersionLogCanBeDeletedButNotViewedOrEdited(boolean deleteDefinition,
                                                                              boolean currentVersion) {
        WorkflowDefinition definition = createWorkflow(WORKFLOW_CODE, 1);
        WorkflowInstance instance = createInstance(definition, Flag.NO);
        if (!currentVersion) {
            definition.setVersion(2);
            workflowDefinitionMapper.updateById(definition);
            workflowDefinitionLogMapper.insert(new WorkflowDefinitionLog(definition));
        }
        workflowDefinitionLogMapper.deleteByWorkflowDefinitionCodeAndVersion(WORKFLOW_CODE, 1);

        ServiceException detailError = Assertions.assertThrows(ServiceException.class,
                () -> workflowInstanceService.queryWorkflowInstanceById(user, PROJECT_CODE, instance.getId()));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(), detailError.getCode());
        ServiceException ganttError = Assertions.assertThrows(ServiceException.class,
                () -> workflowInstanceService.viewGantt(user, PROJECT_CODE, instance.getId()));
        Assertions.assertEquals(Status.WORKFLOW_INSTANCE_NOT_EXIST.getCode(), ganttError.getCode());
        ServiceException editError = Assertions.assertThrows(ServiceException.class,
                () -> workflowInstanceService.updateWorkflowInstance(user, PROJECT_CODE, instance.getId(),
                        "[]", "[]", null, false, "[]", "[]", 60));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(), editError.getCode());

        if (deleteDefinition) {
            workflowDefinitionService.deleteWorkflowDefinitionByCode(user, WORKFLOW_CODE);
            Assertions.assertNull(workflowDefinitionMapper.queryByCode(WORKFLOW_CODE));
        } else {
            workflowInstanceService.deleteWorkflowInstanceById(user, instance.getId());
            Assertions.assertNotNull(workflowDefinitionMapper.queryByCode(WORKFLOW_CODE));
        }
        Assertions.assertNull(workflowInstanceMapper.selectById(instance.getId()));
    }

    @Test
    public void restoreVersionUsesItsOwnTaskSetForSelfReferences() {
        createHistoricalTasks(WORKFLOW_CODE, SHELL_TASK_CODE);

        workflowDefinitionService.switchWorkflowDefinitionVersion(user, PROJECT_CODE, WORKFLOW_CODE, 1);

        Assertions.assertEquals(1, workflowDefinitionMapper.queryByCode(WORKFLOW_CODE).getVersion());
        Assertions.assertEquals(2, workflowTaskRelationMapper.queryByWorkflowDefinitionCode(WORKFLOW_CODE).size());
        Assertions.assertNotNull(taskDefinitionMapper.queryByCode(SHELL_TASK_CODE));
        Assertions.assertNotNull(taskDefinitionMapper.queryByCode(DEPENDENT_TASK_CODE));
    }

    @ParameterizedTest
    @CsvSource({"8877211,8877223", "8877212,8877221"})
    public void restoreVersionRejectsMissingSelfTaskOrExternalCurrentTask(long referencedWorkflow,
                                                                          long referencedTask) {
        createHistoricalTasks(referencedWorkflow, referencedTask);

        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> workflowDefinitionService.switchWorkflowDefinitionVersion(user, PROJECT_CODE, WORKFLOW_CODE, 1));

        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), error.getCode());
        Assertions.assertEquals(2, workflowDefinitionMapper.queryByCode(WORKFLOW_CODE).getVersion());
        Assertions.assertTrue(workflowTaskRelationMapper.queryByWorkflowDefinitionCode(WORKFLOW_CODE).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    public void parentRemainsDeletableAfterChildDeletion(boolean historicalDanglingLink, boolean deleteDefinition) {
        WorkflowDefinition parentDefinition = createWorkflow(WORKFLOW_CODE, 1);
        WorkflowDefinition childDefinition = createWorkflow(CHILD_WORKFLOW_CODE, 1);
        WorkflowInstance parent = createInstance(parentDefinition, Flag.NO);
        WorkflowInstance child = createInstance(childDefinition, Flag.YES);
        WorkflowInstanceRelation relation = new WorkflowInstanceRelation();
        relation.setParentWorkflowInstanceId(parent.getId());
        relation.setParentTaskInstanceId(8877231);
        relation.setWorkflowInstanceId(child.getId());
        workflowInstanceRelationMapper.insert(relation);

        if (historicalDanglingLink) {
            workflowInstanceMapper.deleteById(child.getId());
        } else {
            workflowInstanceService.deleteWorkflowInstanceById(user, child.getId());
            Assertions.assertNull(workflowInstanceRelationMapper.selectById(relation.getId()));
        }
        Assertions.assertNotNull(workflowInstanceMapper.selectById(parent.getId()));

        if (deleteDefinition) {
            workflowDefinitionService.deleteWorkflowDefinitionByCode(user, WORKFLOW_CODE);
            Assertions.assertNull(workflowDefinitionMapper.queryByCode(WORKFLOW_CODE));
        } else {
            workflowInstanceService.deleteWorkflowInstanceById(user, parent.getId());
        }

        Assertions.assertNull(workflowInstanceMapper.selectById(parent.getId()));
        Assertions.assertNull(workflowInstanceMapper.selectById(child.getId()));
        Assertions.assertNull(workflowInstanceRelationMapper.selectById(relation.getId()));
        Assertions.assertNotNull(workflowDefinitionMapper.queryByCode(CHILD_WORKFLOW_CODE));
    }

    private void createHistoricalTasks(long referencedWorkflow, long referencedTask) {
        WorkflowDefinition workflow = createWorkflow(WORKFLOW_CODE, 1);
        for (TaskDefinitionLog task : workflowTasks(referencedWorkflow, referencedTask)) {
            taskDefinitionLogMapper.insert(task);
            workflowTaskRelationLogMapper.insert(rootTaskRelation(task.getCode()));
        }
        workflow.setVersion(2);
        workflowDefinitionMapper.updateById(workflow);
        workflowDefinitionLogMapper.insert(new WorkflowDefinitionLog(workflow));
        if (referencedWorkflow != WORKFLOW_CODE) {
            createWorkflow(referencedWorkflow, 2);
        }
    }

    private List<TaskDefinitionLog> workflowTasks(long referencedWorkflow, long referencedTask) {
        TaskDefinitionLog shell = historicalTask(SHELL_TASK_CODE, "SHELL",
                "{\"localParams\":[],\"resourceList\":[],\"rawScript\":\"echo test\"}");
        TaskDefinitionLog dependent = historicalTask(DEPENDENT_TASK_CODE, "DEPENDENT",
                String.format("{\"localParams\":[],\"resourceList\":[],\"dependence\":{\"relation\":\"AND\","
                        + "\"dependTaskList\":[{\"relation\":\"AND\",\"dependItemList\":[{\"projectCode\":%d,"
                        + "\"definitionCode\":%d,\"depTaskCode\":%d,\"cycle\":\"day\",\"dateValue\":\"last1Days\"}]}]}}",
                        PROJECT_CODE, referencedWorkflow, referencedTask));
        return Arrays.asList(shell, dependent);
    }

    private WorkflowTaskRelationLog rootTaskRelation(long taskCode) {
        WorkflowTaskRelationLog relation = new WorkflowTaskRelationLog();
        relation.setProjectCode(PROJECT_CODE);
        relation.setWorkflowDefinitionCode(WORKFLOW_CODE);
        relation.setWorkflowDefinitionVersion(1);
        relation.setPreTaskCode(0L);
        relation.setPreTaskVersion(0);
        relation.setPostTaskCode(taskCode);
        relation.setPostTaskVersion(1);
        relation.setCreateTime(new Date());
        relation.setUpdateTime(new Date());
        return relation;
    }

    private TaskDefinitionLog historicalTask(long code, String type, String parameters) {
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setCode(code);
        task.setProjectCode(PROJECT_CODE);
        task.setVersion(1);
        task.setName("historical-" + code);
        task.setUserId(user.getId());
        task.setTaskType(type);
        task.setTaskParams(parameters);
        task.setWorkerGroup("default");
        task.setFlag(Flag.YES);
        task.setTaskPriority(Priority.MEDIUM);
        task.setTimeoutFlag(TimeoutFlag.CLOSE);
        task.setCreateTime(new Date());
        task.setUpdateTime(new Date());
        return task;
    }

    private WorkflowDefinition createWorkflow(long code, int version) {
        WorkflowDefinition workflow = new WorkflowDefinition();
        workflow.setCode(code);
        workflow.setProjectCode(PROJECT_CODE);
        workflow.setVersion(version);
        workflow.setName("lifecycle-" + code);
        workflow.setUserId(user.getId());
        workflow.setReleaseState(ReleaseState.OFFLINE);
        workflow.setFlag(Flag.YES);
        workflow.setGlobalParams("[]");
        workflow.setCreateTime(new Date());
        workflow.setUpdateTime(new Date());
        workflowDefinitionMapper.insert(workflow);
        workflowDefinitionLogMapper.insert(new WorkflowDefinitionLog(workflow));
        return workflow;
    }

    private WorkflowInstance createInstance(WorkflowDefinition workflow, Flag subWorkflow) {
        WorkflowInstance instance = new WorkflowInstance();
        instance.setName(workflow.getName());
        instance.setProjectCode(workflow.getProjectCode());
        instance.setWorkflowDefinitionCode(workflow.getCode());
        instance.setWorkflowDefinitionVersion(workflow.getVersion());
        instance.setState(WorkflowExecutionStatus.SUCCESS);
        instance.setIsSubWorkflow(subWorkflow);
        instance.setExecutorId(user.getId());
        workflowInstanceMapper.insert(instance);
        return instance;
    }
}
