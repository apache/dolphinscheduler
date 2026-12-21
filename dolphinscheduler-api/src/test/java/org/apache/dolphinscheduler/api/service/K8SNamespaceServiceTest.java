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

import static org.apache.dolphinscheduler.api.AssertionsHelper.assertThrowsServiceException;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.k8s.K8sClientService;
import org.apache.dolphinscheduler.api.service.impl.K8SNamespaceServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Cluster;
import org.apache.dolphinscheduler.dao.entity.K8sNamespace;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.ClusterDao;
import org.apache.dolphinscheduler.dao.repository.K8sNamespaceDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;

import java.io.Serializable;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class K8SNamespaceServiceTest {

    @InjectMocks
    private K8SNamespaceServiceImpl k8sNamespaceService;

    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Mock
    private K8sNamespaceDao k8sNamespaceDao;

    @Mock
    private ProjectAuthorizationService projectAuthorizationService;

    @Mock
    private ClusterDao clusterDao;

    @Mock
    private K8sClientService k8sClientService;

    private String namespace = "default";
    private Long clusterCode = 100L;

    @Test
    public void queryListPaging() {
        IPage<K8sNamespace> page = new Page<>(2, 10, 11);
        page.setRecords(getNamespaceList());
        Mockito.when(k8sNamespaceDao.queryK8sNamespacePaging(
                Mockito.argThat(p -> p.getCurrent() == 2 && p.getSize() == 10), Mockito.eq(namespace)))
                .thenReturn(page);

        PageInfo<K8sNamespace> result = k8sNamespaceService.queryListPaging(getLoginUser(), namespace, 2, 10);

        Assertions.assertEquals(11, result.getTotal());
        Assertions.assertEquals(2, result.getCurrentPage());
        Assertions.assertEquals(10, result.getPageSize());
        Assertions.assertEquals(2, result.getTotalPage());
        Assertions.assertEquals(page.getRecords(), result.getTotalList());
    }

    @Test
    void emptyNamespacePageHasNoEntries() {
        Mockito.when(k8sNamespaceDao.queryK8sNamespacePaging(Mockito.any(), Mockito.isNull()))
                .thenReturn(new Page<>(1, 10));
        PageInfo<K8sNamespace> result = k8sNamespaceService.queryListPaging(getLoginUser(), null, 1, 10);
        Assertions.assertEquals(0, result.getTotal());
        Assertions.assertTrue(result.getTotalList().isEmpty());
    }

    @Test
    void ordinaryUserIsDeniedBeforeValidationOrLookup() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> k8sNamespaceService.queryListPaging(user, namespace, 1, 10));
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> k8sNamespaceService.registerK8sNamespace(user, namespace, clusterCode));
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> k8sNamespaceService.verifyNamespaceK8s(user, null, null));
        assertThrowsServiceException(Status.USER_NO_OPERATION_PERM,
                () -> k8sNamespaceService.deleteNamespaceById(user, 1));
        Mockito.verifyNoInteractions(k8sNamespaceDao, clusterDao, k8sClientService, resourceAuthorizationDao);
    }

    @Test
    public void createK8sNamespace() {
        // namespace is null
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> k8sNamespaceService.registerK8sNamespace(getLoginUser(), null, clusterCode));
        // k8s is null
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> k8sNamespaceService.registerK8sNamespace(getLoginUser(), namespace, null));
        // correct
        Mockito.when(clusterDao.queryByClusterCode(Mockito.anyLong())).thenReturn(getCluster());
        K8sNamespace created = k8sNamespaceService.registerK8sNamespace(getLoginUser(), namespace, clusterCode);
        Assertions.assertNotNull(created);
        Assertions.assertEquals(namespace, created.getNamespace());
        Assertions.assertEquals(clusterCode, created.getClusterCode());
    }

    @Test
    void verifyNamespaceRejectsInvalidParametersBeforeLookup() {
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> k8sNamespaceService.verifyNamespaceK8s(getLoginUser(), null, clusterCode));
        assertThrowsServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                () -> k8sNamespaceService.verifyNamespaceK8s(getLoginUser(), "", clusterCode));
        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> k8sNamespaceService.verifyNamespaceK8s(getLoginUser(), namespace, null));
        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), error.getCode());
        Assertions.assertEquals(MessageFormat.format(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getMsg(), Constants.CLUSTER),
                error.getMessage());
        Mockito.verifyNoInteractions(k8sNamespaceDao);
    }

    @Test
    void verifyNamespaceChecksUniquenessWithinCluster() {
        Mockito.when(k8sNamespaceDao.existNamespace(namespace, clusterCode)).thenReturn(true);
        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> k8sNamespaceService.verifyNamespaceK8s(getLoginUser(), namespace, clusterCode));
        Assertions.assertEquals(Status.K8S_NAMESPACE_EXIST.getCode(), error.getCode());
        Assertions.assertEquals(MessageFormat.format(Status.K8S_NAMESPACE_EXIST.getMsg(), namespace, clusterCode),
                error.getMessage());

        Assertions.assertDoesNotThrow(() -> k8sNamespaceService.verifyNamespaceK8s(getLoginUser(), namespace, 9999L));
        Mockito.verify(k8sNamespaceDao).existNamespace(namespace, 9999L);
    }

    @Test
    public void deleteNamespaceById() {
        Mockito.when(k8sNamespaceDao.deleteById(Mockito.<Serializable>any())).thenReturn(true);
        Mockito.when(k8sNamespaceDao.queryById(1)).thenReturn(getNamespace());

        Assertions.assertDoesNotThrow(() -> k8sNamespaceService.deleteNamespaceById(getLoginUser(), 1));
        Mockito.verify(resourceAuthorizationDao).revokeByResource(ProjectResourceType.K8S_NAMESPACE, "1");
    }

    @Test
    public void testQueryNamespaceAvailable() {
        List<K8sNamespace> k8sNamespaces = new ArrayList<>();
        K8sNamespace granted = new K8sNamespace();
        granted.setId(1);
        granted.setNamespace("jobs");
        granted.setClusterCode(100L);
        granted.setClusterName("production");
        k8sNamespaces.add(granted);

        Mockito.when(k8sNamespaceDao.queryByProject(100L)).thenReturn(k8sNamespaces);
        List<K8sNamespace> result = k8sNamespaceService.queryNamespaceAvailable(getLoginUser(), 100L);
        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals("jobs", result.get(0).getNamespace());
        Assertions.assertEquals("production", result.get(0).getClusterName());
        Mockito.verify(projectAuthorizationService).requirePermission(
                Mockito.argThat(loginUser -> loginUser != null && loginUser.getId() == 99999999),
                Mockito.eq(100L), Mockito.eq(ProjectPermission.VIEW));
        Mockito.verify(k8sNamespaceDao).queryByProject(100L);
    }

    @Test
    void availableListRequiresProjectViewBeforeLookup() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectAuthorizationService)
                .requirePermission(user, 100L, ProjectPermission.VIEW);

        assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> k8sNamespaceService.queryNamespaceAvailable(user, 100L));
        Mockito.verifyNoInteractions(k8sNamespaceDao);
    }

    @Test
    void availableListReturnsOnlyGrantedClusterNamespacePair() {
        User user = getLoginUser();
        user.setUserType(UserType.GENERAL_USER);
        K8sNamespace granted = new K8sNamespace();
        granted.setId(1);
        granted.setNamespace("jobs");
        granted.setClusterName("production");
        Mockito.when(k8sNamespaceDao.queryByProject(100L)).thenReturn(Collections.singletonList(granted));

        List<K8sNamespace> result = k8sNamespaceService.queryNamespaceAvailable(user, 100L);
        Assertions.assertEquals(1, result.size());
        Assertions.assertEquals("jobs", result.get(0).getNamespace());
        Assertions.assertEquals("production", result.get(0).getClusterName());
        Mockito.verify(projectAuthorizationService).requirePermission(user, 100L, ProjectPermission.VIEW);
    }

    @Test
    void availableListIsEmptyAfterGrantRevocation() {
        Mockito.when(k8sNamespaceDao.queryByProject(100L)).thenReturn(Collections.emptyList());
        List<K8sNamespace> result = k8sNamespaceService.queryNamespaceAvailable(getLoginUser(), 100L);
        Assertions.assertTrue(result.isEmpty());
        Mockito.verify(k8sNamespaceDao).queryByProject(100L);
    }

    private User getLoginUser() {

        User loginUser = new User();
        loginUser.setUserType(UserType.ADMIN_USER);
        loginUser.setId(99999999);
        return loginUser;
    }

    private K8sNamespace getNamespace() {
        K8sNamespace k8sNamespace = new K8sNamespace();
        k8sNamespace.setId(1);
        k8sNamespace.setClusterCode(clusterCode);
        k8sNamespace.setNamespace(namespace);
        return k8sNamespace;
    }

    private List<K8sNamespace> getNamespaceList() {
        List<K8sNamespace> k8sNamespaceList = new ArrayList<>();
        k8sNamespaceList.add(getNamespace());
        return k8sNamespaceList;
    }

    private Cluster getCluster() {
        Cluster cluster = new Cluster();
        cluster.setId(1);
        cluster.setCode(1L);
        cluster.setName("clusterName");
        cluster.setConfig("{}");
        cluster.setOperator(1);
        return cluster;
    }
}
