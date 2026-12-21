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

package org.apache.dolphinscheduler.dao.mapper;

import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.Cluster;
import org.apache.dolphinscheduler.dao.entity.K8sNamespace;
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public class K8sNamespaceMapperTest extends BaseDaoTest {

    @Autowired
    K8sNamespaceMapper k8sNamespaceMapper;

    @Autowired
    ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Autowired
    ClusterMapper clusterMapper;

    /**
     * insert
     *
     * @return K8sNamespace
     */
    private K8sNamespace insertOne() {
        // insertOne
        K8sNamespace k8sNamespace = new K8sNamespace();
        k8sNamespace.setCode(999L);
        k8sNamespace.setNamespace("testNamespace");
        k8sNamespace.setClusterCode(100L);
        k8sNamespace.setClusterName("ds_null_k8s");
        k8sNamespace.setCreateTime(new Date());
        k8sNamespace.setUpdateTime(new Date());
        k8sNamespaceMapper.insert(k8sNamespace);
        return k8sNamespace;
    }

    @BeforeEach
    public void setUp() {
        clearTestData();
    }

    @AfterEach
    public void after() {
        clearTestData();
    }

    public void clearTestData() {
        k8sNamespaceMapper.selectList(null).stream().forEach(nanespace -> {
            resourceAuthorizationDao.revokeByResource(ProjectResourceType.K8S_NAMESPACE, nanespace.getId().toString());
            k8sNamespaceMapper.deleteById(nanespace.getId());
        });
        clusterMapper.deleteByCode(100L);
        clusterMapper.deleteByCode(200L);
    }

    /**
     * test update
     */
    @Test
    public void testUpdate() {
        // insertOne
        K8sNamespace k8sNamespace = insertOne();
        // update
        int update = k8sNamespaceMapper.updateById(k8sNamespace);
        Assertions.assertEquals(update, 1);
    }

    /**
     * test delete
     */
    @Test
    public void testDelete() {
        K8sNamespace k8sNamespace = insertOne();
        int delete = k8sNamespaceMapper.deleteById(k8sNamespace.getId());
        Assertions.assertEquals(delete, 1);
    }

    /**
     * test query
     */
    @Test
    public void testQuery() {
        insertOne();
        // query
        List<K8sNamespace> k8sNamespaces = k8sNamespaceMapper.selectList(null);
        Assertions.assertEquals(k8sNamespaces.size(), 1);
    }

    /**
     * test query k8sNamespaces by id
     */
    @Test
    public void testQueryByK8sNamespaceId() {
        K8sNamespace entity = insertOne();
        K8sNamespace k8sNamespace = k8sNamespaceMapper.selectById(entity.getId());
        Assertions.assertEquals(entity, k8sNamespace);
    }

    /**
     * test query k8s namespace by namespace code
     */
    @Test
    public void testQueryByNamespaceCode() {
        K8sNamespace entity = insertOne();

        K8sNamespace k8sNamespace = k8sNamespaceMapper.queryByNamespaceCode(entity.getCode());
        Assertions.assertNotNull(k8sNamespace);
        Assertions.assertEquals(entity.getId(), k8sNamespace.getId());
        Assertions.assertEquals(entity.getCode(), k8sNamespace.getCode());
        Assertions.assertEquals(entity.getNamespace(), k8sNamespace.getNamespace());
        Assertions.assertEquals(entity.getClusterCode(), k8sNamespace.getClusterCode());

        Assertions.assertNull(k8sNamespaceMapper.queryByNamespaceCode(entity.getCode() + 1));
    }

    /**
     * test query k8sNamespaces list paging
     */
    @Test
    public void testQueryK8sNamespaceListPaging() {
        K8sNamespace entity = insertOne();
        Page<K8sNamespace> page = new Page<>(1, 10);
        IPage<K8sNamespace> k8sNamespaceIPage = k8sNamespaceMapper.queryK8sNamespacePaging(page, "");
        List<K8sNamespace> k8sNamespaceList = k8sNamespaceIPage.getRecords();
        Assertions.assertEquals(k8sNamespaceList.size(), 1);

        k8sNamespaceIPage = k8sNamespaceMapper.queryK8sNamespacePaging(page, "abc");
        k8sNamespaceList = k8sNamespaceIPage.getRecords();
        Assertions.assertEquals(k8sNamespaceList.size(), 0);
    }

    @Test
    public void testProjectNamespaceVisibilityUsesExactGrantAndRevocation() {
        insertCluster(100L, "development");
        insertCluster(200L, "production");
        K8sNamespace namespace = insertOne();
        K8sNamespace otherCluster = new K8sNamespace();
        otherCluster.setCode(1000L);
        otherCluster.setNamespace(namespace.getNamespace());
        otherCluster.setClusterCode(200L);
        otherCluster.setCreateTime(new Date());
        otherCluster.setUpdateTime(new Date());
        k8sNamespaceMapper.insert(otherCluster);
        ProjectResourceAuthorization grant = new ProjectResourceAuthorization();
        grant.setProjectCode(100L);
        grant.setResourceType(ProjectResourceType.K8S_NAMESPACE);
        grant.setResourceKey(namespace.getId().toString());
        resourceAuthorizationDao.insert(grant);

        List<K8sNamespace> visible = k8sNamespaceMapper.queryByProject(100L);
        Assertions.assertEquals(1, visible.size());
        Assertions.assertEquals(namespace.getId(), visible.get(0).getId());
        Assertions.assertEquals(namespace.getNamespace(), visible.get(0).getNamespace());
        Assertions.assertEquals("development", visible.get(0).getClusterName());
        Assertions.assertTrue(k8sNamespaceMapper.queryByProject(200L).isEmpty());
        resourceAuthorizationDao.revokeAuthorization(100L, ProjectResourceType.K8S_NAMESPACE,
                namespace.getId().toString());
        Assertions.assertTrue(k8sNamespaceMapper.queryByProject(100L).isEmpty());
    }

    private void insertCluster(Long code, String name) {
        Cluster cluster = new Cluster();
        cluster.setName(name);
        cluster.setCode(code);
        cluster.setOperator(1);
        cluster.setConfig("{}");
        cluster.setCreateTime(new Date());
        cluster.setUpdateTime(new Date());
        clusterMapper.insert(cluster);
    }

}
