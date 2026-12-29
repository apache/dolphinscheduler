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
import org.apache.dolphinscheduler.dao.entity.ProjectResourceAuthorization;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.TenantDao;
import org.apache.dolphinscheduler.plugin.storage.api.ResourceMetadata;
import org.apache.dolphinscheduler.plugin.storage.api.StorageOperator;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class TaskParameterPermissionCheckerTest {

    @Mock
    private ProjectResourceAuthorizationDao resourceAuthorizationDao;

    @Mock
    private TenantDao tenantDao;
    @Mock
    private StorageOperator storageOperator;

    private TaskParameterPermissionChecker checker;

    @BeforeEach
    public void setUp() {
        checker = new TaskParameterPermissionChecker(resourceAuthorizationDao, tenantDao, storageOperator);
    }

    @Test
    public void shouldRejectDatasourceNotGrantedToTargetProject() {
        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(remoteShellTask())));
        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), exception.getCode());
        Mockito.verify(resourceAuthorizationDao).queryByProjectAndType(100L, ProjectResourceType.DATASOURCE);
    }

    @Test
    public void shouldUseDestinationProjectInsteadOfSubmittedTaskProject() {
        TaskDefinition task = remoteShellTask();
        task.setProjectCode(200L);
        Mockito.when(resourceAuthorizationDao.queryByProjectAndType(100L, ProjectResourceType.DATASOURCE))
                .thenReturn(Collections.singletonList(datasourceGrant(42)));
        Assertions.assertDoesNotThrow(() -> checker.checkPermission(100L, Collections.singletonList(task)));
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(200L, Collections.singletonList(task)));
    }

    @Test
    public void shouldCheckSharedDatasourceOnlyOncePerRequest() {
        Mockito.when(resourceAuthorizationDao.queryByProjectAndType(100L, ProjectResourceType.DATASOURCE))
                .thenReturn(Collections.singletonList(datasourceGrant(42)));
        checker.checkPermission(100L, Arrays.asList(remoteShellTask(), remoteShellTask()));
        Mockito.verify(resourceAuthorizationDao).queryByProjectAndType(100L, ProjectResourceType.DATASOURCE);
    }

    @Test
    public void shouldSkipDatasourceCheckForTaskWithoutDatasource() {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("SHELL");
        task.setTaskParams("{\"rawScript\":\"echo test\"}");
        checker.checkPermission(100L, Collections.singletonList(task));
        Mockito.verifyNoInteractions(resourceAuthorizationDao);
    }

    @Test
    public void shouldSkipDatasourceCheckWhenNoTasksAreSubmitted() {
        checker.checkPermission(100L, null);
        checker.checkPermission(100L, Collections.emptyList());
        Mockito.verifyNoInteractions(resourceAuthorizationDao);
    }

    @Test
    public void shouldRejectUnauthorizedDatasourceAlongsideTaskWithoutDatasource() {
        TaskDefinition shellTask = new TaskDefinition();
        shellTask.setTaskType("SHELL");
        shellTask.setTaskParams("{\"rawScript\":\"echo test\"}");

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Arrays.asList(shellTask, remoteShellTask())));
        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), exception.getCode());
        Mockito.verify(resourceAuthorizationDao).queryByProjectAndType(100L, ProjectResourceType.DATASOURCE);
    }

    @Test
    public void shouldRejectRequestWhenOnlySomeDatasourcesAreGranted() {
        Mockito.when(resourceAuthorizationDao.queryByProjectAndType(100L, ProjectResourceType.DATASOURCE))
                .thenReturn(Collections.singletonList(datasourceGrant(42)));
        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Arrays.asList(remoteShellTask(42), remoteShellTask(43))));
        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), exception.getCode());
        Mockito.verify(resourceAuthorizationDao).queryByProjectAndType(100L, ProjectResourceType.DATASOURCE);
    }

    @Test
    public void shouldAcceptAllGrantedDatasourcesWithOneProjectGrantQuery() {
        Mockito.when(resourceAuthorizationDao.queryByProjectAndType(100L, ProjectResourceType.DATASOURCE))
                .thenReturn(Arrays.asList(datasourceGrant(42), datasourceGrant(43)));
        Assertions.assertDoesNotThrow(
                () -> checker.checkPermission(100L, Arrays.asList(remoteShellTask(42), remoteShellTask(43))));
        Mockito.verify(resourceAuthorizationDao).queryByProjectAndType(100L, ProjectResourceType.DATASOURCE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"SHELL", "DMS", "MLFLOW"})
    void filesUseTargetProjectGrantsAndCollisionsAreLocalToOneTask(String taskType) {
        Tenant a = grantedTenant("a", "job.sh");
        Tenant b = grantedTenant("b", "shared.sh");
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Arrays.asList(a, b));
        TaskDefinition task = taskWithFiles(taskType, "/a/resources/job.sh", "/b/resources/shared.sh");
        task.setProjectCode(100L);
        checker.checkPermission(100L, Collections.singletonList(task));
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(200L, Collections.singletonList(task)));
        Mockito.when(storageOperator.getResourceMetaData("/b/resources/job.sh"))
                .thenReturn(ResourceMetadata.builder().resourceRelativePath("job.sh").build());
        TaskDefinition conflict = taskWithFiles(taskType, "/a/resources/job.sh", "/b/resources/job.sh");
        ServiceException collision = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(conflict)));
        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), collision.getCode());
        checker.checkPermission(100L,
                Arrays.asList(task, taskWithFiles(taskType, "/b/resources/job.sh", "/b/resources/job.sh")));
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.singletonList(a));
        ServiceException revoked = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), revoked.getCode());
    }

    @ParameterizedTest
    @CsvSource({
            "job.sh, job.sh/",
            "job.sh/, job.sh",
            "lib.jar, lib.jar/config.json",
            "lib.jar/config.json, lib.jar"
    })
    void shouldRejectConflictingLocalResourcePaths(String first, String second) {
        Tenant a = grantedTenant("a", first);
        Tenant b = grantedTenant("b", second);
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Arrays.asList(a, b));
        TaskDefinition task = taskWithFiles("SHELL", "/a/resources/" + first, "/b/resources/" + second);

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), exception.getCode());
    }

    @Test
    void shouldAllowFilesWithSimilarPathPrefixes() {
        Tenant a = grantedTenant("a", "lib/job");
        Tenant b = grantedTenant("b", "lib/jobs/config.json");
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Arrays.asList(a, b));
        TaskDefinition task = taskWithFiles("SHELL", "/a/resources/lib/job", "/b/resources/lib/jobs/config.json");

        checker.checkPermission(100L, Collections.singletonList(task));
    }

    @Test
    void javaMainJarRequiresProjectGrantWithoutResourceList() {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("JAVA");
        task.setTaskParams("{\"runType\":\"FAT_JAR\",\"mainJar\":{\"resourceName\":\"/b/resources/main.jar\"}}");
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        Tenant tenant = grantedTenant("b", "main.jar");
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.singletonList(tenant));
        checker.checkPermission(100L, Collections.singletonList(task));
    }

    @Test
    void sqlFileRequiresProjectGrant() {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("SQL");
        task.setTaskParams("{\"sqlSource\":\"FILE\",\"sqlResource\":\"/b/resources/job.sql\"}");
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
    }

    @Test
    void sqlSourceDeterminesWhetherToCheckFileGrants() {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("SQL");
        task.setTaskParams("{\"sqlSource\":\"SCRIPT\",\"sql\":\"select 1\",\"sqlResource\":\"/b/resources/job.sql\"}");
        checker.checkPermission(100L, Collections.singletonList(task));
        task.setTaskParams("{\"sqlSource\":\"FILE\",\"sql\":\"select 1\",\"sqlResource\":\"/b/resources/job.sql\"}");
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
    }

    @Test
    void inlineSeaTunnelIgnoresThePreviousConfigFile() {
        checkModeSwitch("SEATUNNEL", "job.conf",
                "\"startupScript\":\"seatunnel.sh\",\"useCustom\":false",
                "\"startupScript\":\"seatunnel.sh\",\"useCustom\":true,\"rawScript\":\"env {}\"");
    }

    @Test
    void datasourceDataxChecksJsonDependencies() {
        Mockito.when(resourceAuthorizationDao.queryByProjectAndType(100L, ProjectResourceType.DATASOURCE))
                .thenReturn(Arrays.asList(datasourceGrant(42), datasourceGrant(43)));
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("DATAX");
        String params =
                "{\"customConfig\":0,\"dataSource\":42,\"dataTarget\":43,\"sql\":\"select 1\",\"targetTable\":\"t\"";
        task.setTaskParams(params + ",\"resourceList\":[{\"resourceName\":\"/a/resources/aux.json\"}]}");
        Tenant tenant = grantedTenant("a", "aux.json");
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.singletonList(tenant));
        checker.checkPermission(100L, Collections.singletonList(task));

        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.emptyList());
        ServiceException revoked = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), revoked.getCode());
        task.setTaskParams(params + "}");
        checker.checkPermission(100L, Collections.singletonList(task));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tableMappings", "replicationTaskSettings"})
    void dmsRequiresSelectedFileForStaticReferences(String field) {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("DMS");
        String reference = "{\"" + field + "\":\"file://config/old.json\"";
        task.setTaskParams(reference + "}");
        ServiceException missing = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), missing.getCode());

        Tenant tenant = grantedTenant("a", "other/old.json");
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.singletonList(tenant));
        String files = ",\"resourceList\":[{\"resourceName\":\"/a/resources/other/old.json\"}]}";
        task.setTaskParams(reference + files);
        ServiceException mismatch = Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(), mismatch.getCode());

        task.setTaskParams("{\"" + field + "\":\"file://./other/old.json\"" + files);
        checker.checkPermission(100L, Collections.singletonList(task));
    }

    @Test
    void dmsChecksOnlyStaticReferencesInTheActiveConfiguration() {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("DMS");
        task.setTaskParams("{\"tableMappings\":\"{}\",\"replicationTaskSettings\":\"{}\"}");
        checker.checkPermission(100L, Collections.singletonList(task));

        String json = "{\"isJsonFormat\":true,\"tableMappings\":\"file://inactive.json\",\"jsonData\":"
                + "\"{\\\"TableMappings\\\":\\\"file://${mapping}\\\","
                + "\\\"ReplicationTaskSettings\\\":\\\"file://settings-$[yyyyMMdd].json\\\"}\"}";
        task.setTaskParams(json);
        checker.checkPermission(100L, Collections.singletonList(task));
        task.setTaskParams(json.replace("${mapping}", "mapping.json"));
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        task.setTaskParams(json.replace("$[yyyyMMdd]", "today"));
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        task.setTaskParams("{\"isRestartTask\":true,\"tableMappings\":\"file://mapping.json\"}");
        checker.checkPermission(100L, Collections.singletonList(task));
    }

    @Test
    void restartingDmsIgnoresThePreviousSettingsFile() {
        checkModeSwitch("DMS", "settings.json",
                "\"isRestartTask\":false,\"replicationTaskSettings\":\"file://settings.json\"",
                "\"isRestartTask\":true,\"replicationTaskArn\":\"arn\",\"replicationTaskSettings\":\"file://settings.json\"");
    }

    private void checkModeSwitch(String type, String file, String active, String inactive) {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType(type);
        String files = ",\"resourceList\":[{\"resourceName\":\"/a/resources/" + file + "\"}]}";
        task.setTaskParams("{" + active + files);
        Tenant tenant = grantedTenant("a", file);
        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.singletonList(tenant));
        checker.checkPermission(100L, Collections.singletonList(task));

        Mockito.when(tenantDao.queryByProject(100L)).thenReturn(Collections.emptyList());
        Assertions.assertThrows(ServiceException.class,
                () -> checker.checkPermission(100L, Collections.singletonList(task)));
        task.setTaskParams("{" + inactive + files);
        checker.checkPermission(100L, Collections.singletonList(task));
    }

    private Tenant grantedTenant(String code, String file) {
        Tenant tenant = new Tenant();
        tenant.setTenantCode(code);
        String root = "/" + code + "/resources";
        Mockito.when(storageOperator.getStorageBaseDirectory(code, ResourceType.FILE)).thenReturn(root);
        Mockito.when(storageOperator.getResourceMetaData(root + "/" + file))
                .thenReturn(ResourceMetadata.builder().resourceRelativePath(file).build());
        return tenant;
    }

    private TaskDefinition taskWithFiles(String taskType, String first, String second) {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType(taskType);
        task.setTaskParams("{\"resourceList\":[{\"resourceName\":\"" + first
                + "\"},{\"resourceName\":\"" + second + "\"}]}");
        return task;
    }

    private ProjectResourceAuthorization datasourceGrant(int datasourceId) {
        ProjectResourceAuthorization grant = new ProjectResourceAuthorization();
        grant.setProjectCode(100L);
        grant.setResourceType(ProjectResourceType.DATASOURCE);
        grant.setResourceKey(Integer.toString(datasourceId));
        return grant;
    }

    private TaskDefinition remoteShellTask() {
        return remoteShellTask(42);
    }

    private TaskDefinition remoteShellTask(int datasourceId) {
        TaskDefinition task = new TaskDefinition();
        task.setTaskType("REMOTESHELL");
        task.setTaskParams("{\"rawScript\":\"echo test\",\"type\":\"SSH\",\"datasource\":" + datasourceId + "}");
        return task;
    }
}
