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

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertDoesNotThrow;
import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowsServiceException;
import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.WORKER_GROUP_CREATE;
import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.WORKER_GROUP_DELETE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.ResourcePermissionCheckService;
import org.apache.dolphinscheduler.api.service.impl.BaseServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.WorkerGroupServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WorkerGroupSource;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.model.Server;
import org.apache.dolphinscheduler.common.model.WorkerHeartBeat;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.EnvironmentWorkerGroupRelation;
import org.apache.dolphinscheduler.dao.entity.Schedule;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkerGroup;
import org.apache.dolphinscheduler.dao.entity.WorkerGroupPageDetail;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.mapper.EnvironmentWorkerGroupRelationMapper;
import org.apache.dolphinscheduler.dao.model.WorkflowInstanceSummaryDto;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.ScheduleDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkerGroupDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.registry.api.RegistryClient;
import org.apache.dolphinscheduler.registry.api.enums.RegistryNodeType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class WorkerGroupServiceTest {

    private static final Logger baseServiceLogger = LoggerFactory.getLogger(BaseServiceImpl.class);

    private static final Logger serviceLogger = LoggerFactory.getLogger(WorkerGroupService.class);

    @InjectMocks
    private WorkerGroupServiceImpl workerGroupService;

    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Mock
    private WorkerGroupDao workerGroupDao;

    @Mock
    private WorkflowInstanceDao workflowInstanceDao;

    @Mock
    private RegistryClient registryClient;

    @Mock
    private MonitorService monitorService;

    @Mock
    private ResourcePermissionCheckService resourcePermissionCheckService;

    @Mock
    private EnvironmentWorkerGroupRelationMapper environmentWorkerGroupRelationMapper;

    @Mock
    private TaskDefinitionDao taskDefinitionDao;

    @Mock
    private ScheduleDao scheduleDao;

    private final String GROUP_NAME = "testWorkerGroup";

    @Test
    void testConfiguredGroupsUseCurrentWorkerMetadata() {
        Server available = new Server();
        available.setHeartBeatInfo(JSONUtils.toJsonString(WorkerHeartBeat.builder().host("localhost").port(1234)
                .startupTime(1).reportTime(100).workerGroup("analytics").build()));
        when(monitorService.listServer(RegistryNodeType.WORKER))
                .thenReturn(java.util.Collections.singletonList(available));
        Assertions.assertEquals(1, workerGroupService.getConfigWorkerGroupPageDetail().size());
        Assertions.assertEquals("analytics", workerGroupService.getConfigWorkerGroupPageDetail().get(0).getName());
    }

    @Test
    void testConfiguredGroupsFailWithAllUnavailableAddresses() {
        Server pending = new Server();
        pending.setHost("pending");
        pending.setPort(1234);
        Server another = new Server();
        another.setHost("another");
        another.setPort(1235);
        Server available = new Server();
        available.setHeartBeatInfo(JSONUtils.toJsonString(WorkerHeartBeat.builder().host("localhost").port(1234)
                .startupTime(1).reportTime(100).workerGroup("analytics").build()));
        when(monitorService.listServer(RegistryNodeType.WORKER))
                .thenReturn(java.util.Arrays.asList(pending, available, another));
        ServiceException error = Assertions.assertThrows(ServiceException.class,
                workerGroupService::getConfigWorkerGroupPageDetail);
        Assertions.assertEquals(Status.QUERY_WORKER_GROUP_FAIL.getCode(), error.getCode());
        Assertions.assertTrue(error.getMessage().contains("pending:1234"));
        Assertions.assertTrue(error.getMessage().contains("another:1235"));
    }

    @Test
    void testGroupOptionsAndPagingFailInsteadOfReturningPartialGroups() {
        Server pending = new Server();
        pending.setHost("pending");
        pending.setPort(1234);
        when(monitorService.listServer(RegistryNodeType.WORKER))
                .thenReturn(java.util.Collections.singletonList(pending));
        when(workerGroupDao.queryAllWorkerGroup()).thenReturn(java.util.Collections.emptyList());
        User admin = new User();
        admin.setUserType(UserType.ADMIN_USER);
        ServiceException optionsError = Assertions.assertThrows(ServiceException.class,
                () -> workerGroupService.queryAllGroup(admin));
        Assertions.assertEquals(Status.QUERY_WORKER_GROUP_FAIL.getCode(), optionsError.getCode());
        Assertions.assertTrue(optionsError.getMessage().contains("pending:1234"));
        ServiceException pagingError = Assertions.assertThrows(ServiceException.class,
                () -> workerGroupService.queryAllGroupPaging(admin, 1, 10, null));
        Assertions.assertEquals(Status.QUERY_WORKER_GROUP_FAIL.getCode(), pagingError.getCode());
        Assertions.assertTrue(pagingError.getMessage().contains("pending:1234"));
    }

    @Test
    void testPersistedMembershipsDoNotDependOnWorkerMetadata() {
        User admin = new User();
        admin.setUserType(UserType.ADMIN_USER);
        WorkerGroup group = new WorkerGroup();
        group.setName("analytics");
        group.setAddrList("worker:1235,offline:1235");
        when(workerGroupDao.queryAllWorkerGroup()).thenReturn(Collections.singletonList(group));
        List<WorkerGroupPageDetail> memberships = workerGroupService.queryWorkerGroupMemberships(admin);
        Assertions.assertEquals(1, memberships.size());
        Assertions.assertEquals("analytics", memberships.get(0).getName());
        Assertions.assertEquals("worker:1235,offline:1235", memberships.get(0).getAddrList());
        Mockito.verifyNoInteractions(monitorService, registryClient, resourcePermissionCheckService);
    }

    @Test
    void testPersistedMembershipsAreEmptyForNonAdmin() {
        Assertions.assertTrue(workerGroupService.queryWorkerGroupMemberships(getLoginUser()).isEmpty());
        Mockito.verifyNoInteractions(workerGroupDao, monitorService, registryClient, resourcePermissionCheckService);
    }

    private User getLoginUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("workerGroupTestUser");
        loginUser.setId(1);
        return loginUser;
    }

    @Test
    public void giveNoPermission_whenSaveWorkerGroup_expectNoOperation() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_CREATE, baseServiceLogger)).thenReturn(false);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(false);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM, () -> {
            workerGroupService.saveWorkerGroup(loginUser, 1, GROUP_NAME, "localhost:0000", "test group");
        });
    }

    @Test
    public void giveNullName_whenSaveWorkerGroup_expectNAME_NULL() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_CREATE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);
        assertThrowsServiceException(Status.NAME_NULL, () -> {
            workerGroupService.saveWorkerGroup(loginUser, 1, "", "localhost:0000", "test group");
        });
    }

    @Test
    public void giveSameUserName_whenSaveWorkerGroup_expectNAME_EXIST() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_CREATE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);

        Map<String, String> serverMaps = new HashMap<>();
        serverMaps.put("localhost:0000", "");

        when(registryClient.getServerMaps(RegistryNodeType.WORKER)).thenReturn(serverMaps);
        when(workerGroupDao.insert(Mockito.any())).thenThrow(DuplicateKeyException.class);
        assertThrowsServiceException(Status.NAME_EXIST, () -> {
            workerGroupService.saveWorkerGroup(loginUser, 0, GROUP_NAME, "localhost:0000", "test group");
        });
    }

    @Test
    public void giveInvalidAddress_whenSaveWorkerGroup_expectADDRESS_INVALID() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_CREATE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);
        when(workerGroupDao.queryById(1)).thenReturn(null);
        when(workerGroupDao.queryWorkerGroupByName(GROUP_NAME)).thenReturn(null);
        Map<String, String> serverMaps = new HashMap<>();
        serverMaps.put("localhost1:0000", "");
        when(registryClient.getServerMaps(RegistryNodeType.WORKER)).thenReturn(serverMaps);
        assertThrowsServiceException(Status.WORKER_ADDRESS_INVALID, () -> {
            workerGroupService.saveWorkerGroup(loginUser, 1, GROUP_NAME, "localhost:0000", "test group");
        });
    }

    @Test
    public void giveValidWorkerGroup_whenSaveWorkerGroup_expectSuccess() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_CREATE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);

        when(workerGroupDao.queryWorkerGroupByName(GROUP_NAME)).thenReturn(null);
        Map<String, String> serverMaps = new HashMap<>();
        serverMaps.put("localhost:0000", "");
        when(registryClient.getServerMaps(RegistryNodeType.WORKER)).thenReturn(serverMaps);
        when(workerGroupDao.insert(any())).thenReturn(1);
        TransactionSynchronizationManager.initSynchronization();
        try {
            workerGroupService.saveWorkerGroup(loginUser, 0, GROUP_NAME, "localhost:0000", "test group");
            Mockito.verify(registryClient, Mockito.never()).getServerList(RegistryNodeType.MASTER);
            Assertions.assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size());
            TransactionSynchronizationManager.getSynchronizations().get(0).afterCommit();
            Mockito.verify(registryClient).getServerList(RegistryNodeType.MASTER);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"task", "schedule", "environment"})
    public void renamingReferencedWorkerGroupIsRejected(String reference) {
        User operator = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(Mockito.any(), Mockito.anyInt(),
                Mockito.anyString(), Mockito.any())).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(Mockito.any(), Mockito.any(),
                Mockito.anyInt(), Mockito.any())).thenReturn(true);
        WorkerGroup group = getWorkerGroup(1);
        when(workerGroupDao.queryById(1)).thenReturn(group);
        Status expected;
        if ("task".equals(reference)) {
            TaskDefinition task = new TaskDefinition();
            task.setName("using old workers");
            when(taskDefinitionDao.queryByWorkerGroup(group.getName()))
                    .thenReturn(java.util.Collections.singletonList(task));
            expected = Status.WORKER_GROUP_DEPENDENT_TASK_EXISTS;
        } else if ("schedule".equals(reference)) {
            Schedule schedule = new Schedule();
            schedule.setWorkflowDefinitionCode(100L);
            when(scheduleDao.queryScheduleByWorkerGroup(group.getName()))
                    .thenReturn(java.util.Collections.singletonList(schedule));
            WorkflowDefinition definition = new WorkflowDefinition();
            definition.setName("scheduled workflow");
            when(workflowDefinitionDao.queryByCode(100L)).thenReturn(java.util.Optional.of(definition));
            expected = Status.WORKER_GROUP_DEPENDENT_SCHEDULER_EXISTS;
        } else {
            when(environmentWorkerGroupRelationMapper.selectList(Mockito.any()))
                    .thenReturn(java.util.Collections.singletonList(new EnvironmentWorkerGroupRelation()));
            expected = Status.WORKER_GROUP_DEPENDENT_ENVIRONMENT_EXISTS;
        }
        assertThrowsServiceException(expected,
                () -> workerGroupService.saveWorkerGroup(operator, 1, "new-name", "", ""));
        Mockito.verify(workerGroupDao, Mockito.never()).updateById(Mockito.any(WorkerGroup.class));
        Mockito.verifyNoInteractions(resourceAuthorizationDao);
    }

    @Test
    public void renamingWorkerGroupRevokesOldNameGrants() {
        User user = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(Mockito.any(), Mockito.anyInt(),
                Mockito.anyString(), Mockito.any())).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(Mockito.any(), Mockito.any(),
                Mockito.anyInt(), Mockito.any())).thenReturn(true);
        WorkerGroup group = getWorkerGroup(1);
        String oldName = group.getName();
        when(workerGroupDao.queryById(1)).thenReturn(group);
        Map<String, String> serverMaps = new HashMap<>();
        serverMaps.put("localhost:0000", "");
        when(registryClient.getServerMaps(RegistryNodeType.WORKER)).thenReturn(serverMaps);

        workerGroupService.saveWorkerGroup(user, 1, "renamed-workers", "localhost:0000", "");

        Mockito.verify(resourceAuthorizationDao).revokeByResource(ProjectResourceType.WORKER_GROUP, oldName);
        Mockito.clearInvocations(resourceAuthorizationDao);
        workerGroupService.saveWorkerGroup(user, 1, "renamed-workers", "localhost:0000", "updated description");
        Mockito.verifyNoInteractions(resourceAuthorizationDao);
    }

    @Test
    public void giveValidParams_whenQueryAllGroupPaging_expectSuccess() {
        User loginUser = getLoginUser();
        loginUser.setUserType(UserType.ADMIN_USER);
        when(workerGroupDao.queryAllWorkerGroup()).thenReturn(java.util.Collections.singletonList(getWorkerGroup(1)));

        PageInfo<WorkerGroupPageDetail> page = workerGroupService.queryAllGroupPaging(loginUser, 1, 1, null);
        Assertions.assertEquals(1, page.getTotal());
        Assertions.assertEquals(1, page.getTotalList().size());
        WorkerGroupPageDetail group = page.getTotalList().get(0);
        Assertions.assertEquals(GROUP_NAME, group.getName());
        Assertions.assertEquals(WorkerGroupSource.UI, group.getSource());
        Assertions.assertFalse(group.isSystemDefault());
    }

    @Test
    void configuredGroupsPrecedeFilteredUiPagesAndDoNotCountTowardsTotal() {
        User admin = getLoginUser();
        admin.setUserType(UserType.ADMIN_USER);
        WorkerGroup other = getWorkerGroup(2);
        other.setName("other");
        when(workerGroupDao.queryAllWorkerGroup())
                .thenReturn(Arrays.asList(getWorkerGroup(1), other, getWorkerGroup(3)));
        Server server = new Server();
        server.setHeartBeatInfo(JSONUtils.toJsonString(WorkerHeartBeat.builder().host("localhost").port(1234)
                .startupTime(1).reportTime(100).workerGroup("analytics").build()));
        when(monitorService.listServer(RegistryNodeType.WORKER)).thenReturn(Collections.singletonList(server));

        PageInfo<WorkerGroupPageDetail> page = workerGroupService.queryAllGroupPaging(admin, 2, 1, "Worker");

        Assertions.assertEquals(2, page.getTotal());
        Assertions.assertEquals(2, page.getTotalPage());
        Assertions.assertEquals(2, page.getCurrentPage());
        Assertions.assertEquals(1, page.getPageSize());
        Assertions.assertEquals(2, page.getTotalList().size());
        WorkerGroupPageDetail configured = page.getTotalList().get(0);
        Assertions.assertEquals("analytics", configured.getName());
        Assertions.assertEquals(WorkerGroupSource.CONFIG, configured.getSource());
        Assertions.assertTrue(configured.isSystemDefault());
        Assertions.assertEquals(3, page.getTotalList().get(1).getId());

        PageInfo<WorkerGroupPageDetail> pastEnd = workerGroupService.queryAllGroupPaging(admin, 3, 1, "Worker");
        Assertions.assertEquals(2, pastEnd.getTotal());
        Assertions.assertEquals(Collections.singletonList(configured), pastEnd.getTotalList());
    }

    @Test
    void emptyWorkerGroupPageHasNoEntries() {
        User admin = getLoginUser();
        admin.setUserType(UserType.ADMIN_USER);
        PageInfo<WorkerGroupPageDetail> page = workerGroupService.queryAllGroupPaging(admin, 1, 10, null);
        Assertions.assertEquals(0, page.getTotal());
        Assertions.assertTrue(page.getTotalList().isEmpty());
    }

    @Test
    public void testQueryAllGroup() {
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> workerGroupService.queryAllGroup(getLoginUser()));
        Mockito.verifyNoInteractions(workerGroupDao, registryClient, resourcePermissionCheckService);
    }

    @Test
    public void giveNotExistsWorkerGroup_whenDeleteWorkerGroupById_expectNotExists() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_DELETE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);
        when(workerGroupDao.queryById(1)).thenReturn(null);

        assertThrowsServiceException(Status.DELETE_WORKER_GROUP_NOT_EXIST,
                () -> workerGroupService.deleteWorkerGroupById(loginUser, 1));
    }

    @Test
    public void giveRunningProcess_whenDeleteWorkerGroupById_expectFailed() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_DELETE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);
        WorkerGroup workerGroup = getWorkerGroup(1);
        when(workerGroupDao.queryById(1)).thenReturn(workerGroup);
        WorkflowInstanceSummaryDto workflowInstance = new WorkflowInstanceSummaryDto();
        workflowInstance.setId(1);
        List<WorkflowInstanceSummaryDto> workflowInstances = new ArrayList<WorkflowInstanceSummaryDto>();
        workflowInstances.add(workflowInstance);
        when(workflowInstanceDao.queryByWorkerGroupNameAndStatus(workerGroup.getName(),
                WorkflowExecutionStatus.NOT_TERMINAL_STATES))
                        .thenReturn(workflowInstances);

        assertThrowsServiceException(Status.DELETE_WORKER_GROUP_BY_ID_FAIL,
                () -> workerGroupService.deleteWorkerGroupById(loginUser, 1));
    }

    @Test
    public void giveValidParams_whenDeleteWorkerGroupById_expectSuccess() {
        User loginUser = getLoginUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.WORKER_GROUP, 1,
                WORKER_GROUP_DELETE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.WORKER_GROUP, null, 1,
                baseServiceLogger)).thenReturn(true);
        WorkerGroup workerGroup = getWorkerGroup(1);
        when(workerGroupDao.queryById(1)).thenReturn(workerGroup);
        when(workflowInstanceDao.queryByWorkerGroupNameAndStatus(workerGroup.getName(),
                WorkflowExecutionStatus.NOT_TERMINAL_STATES)).thenReturn(null);

        when(taskDefinitionDao.queryByWorkerGroup(Mockito.any())).thenReturn(null);

        when(scheduleDao.queryScheduleByWorkerGroup(Mockito.any())).thenReturn(null);

        assertDoesNotThrow(() -> workerGroupService.deleteWorkerGroupById(loginUser, 1));
        Mockito.verify(resourceAuthorizationDao).revokeByResource(ProjectResourceType.WORKER_GROUP,
                workerGroup.getName());
    }

    @Test
    public void administratorCanQueryWorkerGroupCatalog() {
        User user = getLoginUser();
        user.setUserType(UserType.ADMIN_USER);
        when(workerGroupDao.queryAllWorkerGroup()).thenReturn(java.util.Collections.singletonList(getWorkerGroup(1)));
        Assertions.assertEquals(java.util.Collections.singletonList(GROUP_NAME),
                workerGroupService.queryAllGroup(user));
        Mockito.verifyNoInteractions(resourcePermissionCheckService);
    }

    @Test
    public void workerGroupCatalogPagingRequiresAdministratorBeforeQueryingRegistry() {
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> workerGroupService.queryAllGroupPaging(getLoginUser(), 1, 10, null));
        Mockito.verifyNoInteractions(workerGroupDao, monitorService, registryClient, resourcePermissionCheckService);
    }

    /**
     * get Group
     */
    private WorkerGroup getWorkerGroup(int id) {
        WorkerGroup workerGroup = new WorkerGroup();
        workerGroup.setName(GROUP_NAME);
        workerGroup.setId(id);
        return workerGroup;
    }

}
