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

package org.apache.dolphinscheduler.api.service.impl;

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertDoesNotThrow;
import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowsServiceException;
import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.ENVIRONMENT_CREATE;
import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.ENVIRONMENT_DELETE;
import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.ENVIRONMENT_UPDATE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.dto.EnvironmentDto;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.ResourcePermissionCheckService;
import org.apache.dolphinscheduler.api.service.ProjectAuthorizationService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.ServiceTestUtil;
import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.CodeGenerateUtils;
import org.apache.dolphinscheduler.dao.entity.Environment;
import org.apache.dolphinscheduler.dao.entity.EnvironmentWorkerGroupRelation;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.mapper.EnvironmentMapper;
import org.apache.dolphinscheduler.dao.mapper.EnvironmentWorkerGroupRelationMapper;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.assertj.core.util.Lists;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class EnvironmentServiceTest {

    private static final Logger baseServiceLogger = LoggerFactory.getLogger(BaseServiceImpl.class);
    private static final Logger environmentServiceLogger = LoggerFactory.getLogger(EnvironmentServiceImpl.class);

    @InjectMocks
    private EnvironmentServiceImpl environmentService;

    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Mock
    private ProjectAuthorizationService projectAuthorizationService;

    @Mock
    private EnvironmentMapper environmentMapper;

    @Mock
    private EnvironmentWorkerGroupRelationMapper relationMapper;

    @Mock
    private TaskDefinitionDao taskDefinitionDao;

    @Mock
    private ResourcePermissionCheckService resourcePermissionCheckService;

    public static final String testUserName = "environmentServerTest";

    public static final String environmentName = "Env1";

    public static final String workerGroups = "[\"default\"]";

    @Test
    public void testCreateEnvironment() {
        User loginUser = getGeneralUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.ENVIRONMENT,
                loginUser.getId(), ENVIRONMENT_CREATE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.ENVIRONMENT, null,
                0, baseServiceLogger)).thenReturn(true);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM, () -> environmentService
                .createEnvironment(loginUser, environmentName, getConfig(), getDesc(), workerGroups));

        User adminUser = getAdminUser();
        assertThrowsServiceException(Status.ENVIRONMENT_CONFIG_IS_NULL,
                () -> environmentService.createEnvironment(adminUser, environmentName, "", getDesc(), workerGroups));
        assertThrowsServiceException(Status.ENVIRONMENT_NAME_IS_NULL,
                () -> environmentService.createEnvironment(adminUser, "", getConfig(), getDesc(), workerGroups));
        assertThrowsServiceException(Status.ENVIRONMENT_WORKER_GROUPS_IS_INVALID,
                () -> environmentService.createEnvironment(adminUser, environmentName, getConfig(), getDesc(), "test"));

        when(environmentMapper.queryByEnvironmentName(environmentName)).thenReturn(getEnvironment());
        assertThrowsServiceException(Status.ENVIRONMENT_NAME_EXISTS, () -> environmentService
                .createEnvironment(adminUser, environmentName, getConfig(), getDesc(), workerGroups));

        when(environmentMapper.insert(any(Environment.class))).thenReturn(1);
        when(relationMapper.insert(any(EnvironmentWorkerGroupRelation.class))).thenReturn(1);

        assertThrowsServiceException(Status.DESCRIPTION_TOO_LONG_ERROR,
                () -> environmentService.createEnvironment(adminUser, "testName", "test",
                        ServiceTestUtil.randomStringWithLengthN(512), workerGroups));
        assertDoesNotThrow(
                () -> environmentService.createEnvironment(adminUser, "testName", "test", "test", workerGroups));

        when(environmentMapper.insert(any(Environment.class))).thenReturn(-1);
        assertThrowsServiceException(Status.CREATE_ENVIRONMENT_ERROR,
                () -> environmentService.createEnvironment(adminUser, "testName", "test", "test", workerGroups));

        try (MockedStatic<CodeGenerateUtils> ignored = Mockito.mockStatic(CodeGenerateUtils.class)) {
            when(CodeGenerateUtils.genCode()).thenThrow(CodeGenerateUtils.CodeGenerateException.class);

            assertThrows(CodeGenerateUtils.CodeGenerateException.class,
                    () -> environmentService.createEnvironment(adminUser, "testName", "test", "test", workerGroups));
        }
    }

    @Test
    public void testCheckParams() {
        assertThrowsServiceException(Status.ENVIRONMENT_WORKER_GROUPS_IS_INVALID,
                () -> environmentService.checkParams(environmentName, getConfig(), "test"));
    }

    @Test
    public void testUpdateEnvironmentByCode() {
        final User loginUser = getGeneralUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.ENVIRONMENT, loginUser.getId(),
                ENVIRONMENT_UPDATE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.ENVIRONMENT, null, 0,
                baseServiceLogger)).thenReturn(true);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM, () -> environmentService
                .updateEnvironmentByCode(loginUser, 1L, environmentName, getConfig(), getDesc(), workerGroups));

        final User adminUser = getAdminUser();
        assertThrowsServiceException(Status.ENVIRONMENT_CONFIG_IS_NULL, () -> environmentService
                .updateEnvironmentByCode(adminUser, 1L, environmentName, "", getDesc(), workerGroups));

        assertThrowsServiceException(Status.ENVIRONMENT_NAME_IS_NULL, () -> environmentService
                .updateEnvironmentByCode(adminUser, 1L, "", getConfig(), getDesc(), workerGroups));

        assertThrowsServiceException(Status.ENVIRONMENT_WORKER_GROUPS_IS_INVALID, () -> environmentService
                .updateEnvironmentByCode(adminUser, 1L, environmentName, getConfig(), getDesc(), "test"));

        when(environmentMapper.queryByEnvironmentName(environmentName)).thenReturn(getEnvironment());
        assertThrowsServiceException(Status.ENVIRONMENT_NAME_EXISTS, () -> environmentService
                .updateEnvironmentByCode(adminUser, 2L, environmentName, getConfig(), getDesc(), workerGroups));

        when(environmentMapper.update(any(Environment.class), any(Wrapper.class))).thenReturn(-1);
        assertThrowsServiceException(Status.UPDATE_ENVIRONMENT_ERROR,
                () -> environmentService.updateEnvironmentByCode(adminUser, 1L, "testName", "test", "test",
                        workerGroups));

        when(environmentMapper.update(any(Environment.class), any(Wrapper.class))).thenReturn(1);

        assertThrowsServiceException(Status.DESCRIPTION_TOO_LONG_ERROR,
                () -> environmentService.updateEnvironmentByCode(adminUser, 2L, environmentName, getConfig(),
                        ServiceTestUtil.randomStringWithLengthN(512), workerGroups));

        assertDoesNotThrow(() -> environmentService.updateEnvironmentByCode(adminUser, 1L, "testName", "test", "test",
                workerGroups));

        assertDoesNotThrow(() -> environmentService.updateEnvironmentByCode(adminUser, 1L, "testName", "test", "test",
                ""));

        when(relationMapper.queryByEnvironmentCode(any()))
                .thenReturn(Collections.singletonList(getEnvironmentWorkerGroup()));
        assertDoesNotThrow(() -> environmentService.updateEnvironmentByCode(adminUser, 1L, "testName", "test", "test",
                ""));
    }

    @Test
    public void testQueryAllEnvironmentList() {
        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(AuthorizationType.ENVIRONMENT,
                1, environmentServiceLogger)).thenReturn(Collections.emptySet());
        List<EnvironmentDto> emptyResult = environmentService.queryAllEnvironmentList(getAdminUser());
        assertEquals(0, emptyResult.size());

        Set<Integer> ids = new HashSet<>();
        ids.add(1);
        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(AuthorizationType.ENVIRONMENT,
                1, environmentServiceLogger)).thenReturn(ids);
        when(environmentMapper.queryAllEnvironmentList()).thenReturn(Lists.newArrayList(getEnvironment()));

        List<EnvironmentDto> oneResult = environmentService.queryAllEnvironmentList(getAdminUser());
        assertEquals(1, oneResult.size());

        when(environmentMapper.queryAllEnvironmentList()).thenReturn(Collections.emptyList());
        List<EnvironmentDto> noneResult = environmentService.queryAllEnvironmentList(getAdminUser());
        assertEquals(0, noneResult.size());
    }

    @Test
    void adminPagingMapsWorkerGroupsByEnvironmentCode() {
        Environment unassigned = getEnvironment();
        unassigned.setCode(2L);
        IPage<Environment> page = new Page<>(2, 2);
        page.setRecords(Arrays.asList(getEnvironment(), unassigned));
        page.setTotal(5L);
        when(environmentMapper.queryEnvironmentListPaging(any(Page.class), Mockito.eq(environmentName)))
                .thenReturn(page);
        EnvironmentWorkerGroupRelation second = getEnvironmentWorkerGroup();
        second.setWorkerGroup("analytics");
        when(relationMapper.selectList(null)).thenReturn(Arrays.asList(getEnvironmentWorkerGroup(), second));

        PageInfo<EnvironmentDto> result =
                environmentService.queryEnvironmentListPaging(getAdminUser(), 2, 2, environmentName);

        assertEquals(5, result.getTotal());
        assertEquals(2, result.getCurrentPage());
        assertEquals(2, result.getPageSize());
        assertEquals(3, result.getTotalPage());
        assertEquals(2, result.getTotalList().size());
        EnvironmentDto first = result.getTotalList().get(0);
        assertEquals(1L, first.getCode());
        assertEquals(environmentName, first.getName());
        assertEquals(Arrays.asList("new_worker_group", "analytics"), first.getWorkerGroups());
        assertEquals(Collections.emptyList(), result.getTotalList().get(1).getWorkerGroups());
    }

    @Test
    void pagingWithoutAuthorizedIdsReturnsEmptyPageBeforeQuerying() {
        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(
                AuthorizationType.ENVIRONMENT, 1, environmentServiceLogger)).thenReturn(Collections.emptySet());

        PageInfo<EnvironmentDto> result =
                environmentService.queryEnvironmentListPaging(getGeneralUser(), 3, 10, environmentName);

        assertEquals(0, result.getTotal());
        assertEquals(3, result.getCurrentPage());
        assertEquals(10, result.getPageSize());
        assertEquals(Collections.emptyList(), result.getTotalList());
        Mockito.verifyNoInteractions(environmentMapper, relationMapper);
    }

    @Test
    void pagingQueriesOnlyAuthorizedEnvironmentIds() {
        when(resourcePermissionCheckService.userOwnedResourceIdsAcquisition(
                AuthorizationType.ENVIRONMENT, 1, environmentServiceLogger)).thenReturn(Collections.singleton(1));
        Page<Environment> page = new Page<>(1, 10, 1);
        page.setRecords(Collections.singletonList(getEnvironment()));
        when(environmentMapper.queryEnvironmentListPagingByIds(any(Page.class),
                Mockito.eq(Collections.singletonList(1)), Mockito.eq(environmentName))).thenReturn(page);

        PageInfo<EnvironmentDto> result =
                environmentService.queryEnvironmentListPaging(getGeneralUser(), 1, 10, environmentName);

        assertEquals(1, result.getTotal());
        assertEquals(1, result.getTotalList().get(0).getId());
        Mockito.verify(environmentMapper, Mockito.never()).queryEnvironmentListPaging(any(), any());
    }

    @Test
    void emptyEnvironmentPageSkipsWorkerGroupLookup() {
        when(environmentMapper.queryEnvironmentListPaging(any(Page.class), Mockito.eq(environmentName)))
                .thenReturn(new Page<Environment>(2, 10, 3));

        PageInfo<EnvironmentDto> result =
                environmentService.queryEnvironmentListPaging(getAdminUser(), 2, 10, environmentName);

        assertEquals(3, result.getTotal());
        assertEquals(Collections.emptyList(), result.getTotalList());
        Mockito.verifyNoInteractions(relationMapper);
    }

    @Test
    public void testQueryEnvironmentByName() {
        when(environmentMapper.queryByEnvironmentName(environmentName)).thenReturn(null);
        assertThrowsServiceException(Status.QUERY_ENVIRONMENT_BY_NAME_ERROR,
                () -> environmentService.queryEnvironmentByName(environmentName));

        when(environmentMapper.queryByEnvironmentName(environmentName)).thenReturn(getEnvironment());
        EnvironmentDto dto = environmentService.queryEnvironmentByName(environmentName);
        Assertions.assertEquals(environmentName, dto.getName());
        Assertions.assertNotNull(dto.getWorkerGroups());
    }

    @Test
    public void testQueryEnvironmentByCode() {
        when(environmentMapper.queryByEnvironmentCode(1L)).thenReturn(null);
        assertThrowsServiceException(Status.QUERY_ENVIRONMENT_BY_CODE_ERROR,
                () -> environmentService.queryEnvironmentByCode(getAdminUser(), 1L, null));

        when(environmentMapper.queryByEnvironmentCode(1L)).thenReturn(getEnvironment());
        EnvironmentDto dto = environmentService.queryEnvironmentByCode(getAdminUser(), 1L, null);
        Assertions.assertEquals(1L, dto.getCode());
        Assertions.assertEquals(getConfig(), dto.getConfig());
        Assertions.assertNotNull(dto.getWorkerGroups());
    }

    @Test
    public void environmentDetailsRequireProjectResourceGrant() {
        User user = getGeneralUser();
        Environment environment = getEnvironment();
        environment.setId(42);
        environment.setCode(900L);
        when(environmentMapper.queryByEnvironmentCode(900L)).thenReturn(environment);
        Mockito.doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(projectAuthorizationService).requireResourceUse(user, 100L, ProjectPermission.VIEW,
                        ProjectResourceType.ENVIRONMENT, "42");

        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                () -> environmentService.queryEnvironmentByCode(user, 900L, 100L));
        Mockito.verifyNoInteractions(relationMapper);

        Mockito.doNothing().when(projectAuthorizationService).requireResourceUse(user, 100L, ProjectPermission.VIEW,
                ProjectResourceType.ENVIRONMENT, "42");
        EnvironmentDto metadata = environmentService.queryEnvironmentByCode(user, 900L, 100L);
        assertEquals(900L, metadata.getCode());
        Assertions.assertNull(metadata.getConfig());
        Assertions.assertEquals(getConfig(), environment.getConfig());
    }

    @Test
    public void environmentDetailsWithoutProjectRequireAdministrator() {
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> environmentService.queryEnvironmentByCode(getGeneralUser(), 1L, null));
        Mockito.verifyNoInteractions(environmentMapper, relationMapper);
    }

    @Test
    public void environmentDetailsRequireProjectVisibilityBeforeLookup() {
        User user = getGeneralUser();
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM))
                .when(projectAuthorizationService).requirePermission(user, 100L, ProjectPermission.VIEW);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> environmentService.queryEnvironmentByCode(user, 900L, 100L));
        Mockito.verifyNoInteractions(environmentMapper, relationMapper);
    }

    @Test
    public void administratorAlsoRequiresProjectEnvironmentGrant() {
        User user = getAdminUser();
        when(environmentMapper.queryByEnvironmentCode(1L)).thenReturn(getEnvironment());
        Mockito.doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(projectAuthorizationService).requireResourceUse(user, 100L, ProjectPermission.VIEW,
                        ProjectResourceType.ENVIRONMENT, "1");
        assertThrowsServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION,
                () -> environmentService.queryEnvironmentByCode(user, 1L, 100L));
        Mockito.verifyNoInteractions(relationMapper);
    }

    @Test
    public void testDeleteEnvironmentByCode() {
        User generalUser = getGeneralUser();
        when(resourcePermissionCheckService.operationPermissionCheck(AuthorizationType.ENVIRONMENT,
                generalUser.getId(), ENVIRONMENT_DELETE, baseServiceLogger)).thenReturn(true);
        when(resourcePermissionCheckService.resourcePermissionCheck(AuthorizationType.ENVIRONMENT, null,
                0, baseServiceLogger)).thenReturn(true);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> environmentService.deleteEnvironmentByCode(generalUser, 1L));

        User adminUser = getAdminUser();
        when(taskDefinitionDao.countByEnvironmentCode(1L)).thenReturn(1L);
        assertThrowsServiceException(Status.DELETE_ENVIRONMENT_RELATED_TASK_EXISTS,
                () -> environmentService.deleteEnvironmentByCode(adminUser, 1L));

        when(taskDefinitionDao.countByEnvironmentCode(1L)).thenReturn(0L);
        Environment deletedEnvironment = new Environment();
        deletedEnvironment.setId(42);
        when(environmentMapper.queryByEnvironmentCode(1L)).thenReturn(deletedEnvironment);
        when(environmentMapper.deleteByCode(1L)).thenReturn(1);
        assertDoesNotThrow(() -> environmentService.deleteEnvironmentByCode(adminUser, 1L));
        Mockito.verify(resourceAuthorizationDao).revokeByResource(ProjectResourceType.ENVIRONMENT, "42");

        when(environmentMapper.deleteByCode(1L)).thenReturn(-1);
        assertThrowsServiceException(Status.DELETE_ENVIRONMENT_ERROR,
                () -> environmentService.deleteEnvironmentByCode(adminUser, 1L));
    }

    @Test
    public void testVerifyEnvironment() {
        assertThrowsServiceException(Status.ENVIRONMENT_NAME_IS_NULL,
                () -> environmentService.verifyEnvironment(getAdminUser(), ""));

        when(environmentMapper.queryByEnvironmentName(environmentName)).thenReturn(getEnvironment());
        assertThrowsServiceException(Status.ENVIRONMENT_NAME_EXISTS,
                () -> environmentService.verifyEnvironment(getAdminUser(), environmentName));

        when(environmentMapper.queryByEnvironmentName(environmentName)).thenReturn(null);
        assertDoesNotThrow(() -> environmentService.verifyEnvironment(getAdminUser(), environmentName));
    }

    private Environment getEnvironment() {
        Environment environment = new Environment();
        environment.setId(1);
        environment.setCode(1L);
        environment.setName(environmentName);
        environment.setConfig(getConfig());
        environment.setDescription(getDesc());
        environment.setOperator(1);
        return environment;
    }

    private EnvironmentWorkerGroupRelation getEnvironmentWorkerGroup() {
        EnvironmentWorkerGroupRelation relation = new EnvironmentWorkerGroupRelation();
        relation.setEnvironmentCode(1L);
        relation.setWorkerGroup("new_worker_group");
        return relation;
    }

    /**
     * create an environment description
     */
    private String getDesc() {
        return "create an environment to test ";
    }

    /**
     * create an environment config
     */
    private String getConfig() {
        return "export HADOOP_HOME=/opt/hadoop-2.6.5\n"
                + "export HADOOP_CONF_DIR=/etc/hadoop/conf\n"
                + "export SPARK_HOME=/opt/soft/spark\n"
                + "export PYTHON_LAUNCHER=/opt/soft/python/bin/python3\n"
                + "export JAVA_HOME=/opt/java/jdk1.8.0_181-amd64\n"
                + "export HIVE_HOME=/opt/soft/hive\n"
                + "export FLINK_HOME=/opt/soft/flink\n"
                + "export DATAX_LAUNCHER=/opt/soft/datax/bin/python3\n"
                + "export YARN_CONF_DIR=\"/etc/hadoop/conf\"\n"
                + "\n"
                + "export PATH=$HADOOP_HOME/bin:$SPARK_HOME/bin:$PYTHON_LAUNCHER:$JAVA_HOME/bin:$HIVE_HOME/bin:$FLINK_HOME/bin:$DATAX_LAUNCHER:$PATH\n"
                + "\n"
                + "export HADOOP_CLASSPATH=`hadoop classpath`\n"
                + "\n"
                + "#echo \"HADOOP_CLASSPATH=\"$HADOOP_CLASSPATH";
    }

    /**
     * create general user
     */
    private User getGeneralUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName(testUserName);
        loginUser.setId(1);
        return loginUser;
    }

    /**
     * create admin user
     */
    private User getAdminUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.ADMIN_USER);
        loginUser.setUserName(testUserName);
        loginUser.setId(1);
        return loginUser;
    }
}
