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

package org.apache.dolphinscheduler.plugin.task.dms;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.resource.ResourceContext;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import com.amazonaws.services.databasemigrationservice.AWSDatabaseMigrationService;
import com.amazonaws.services.databasemigrationservice.model.CreateReplicationTaskRequest;
import com.amazonaws.services.databasemigrationservice.model.CreateReplicationTaskResult;
import com.amazonaws.services.databasemigrationservice.model.InvalidResourceStateException;
import com.amazonaws.services.databasemigrationservice.model.ReplicationTask;

@ExtendWith(MockitoExtension.class)
public class DmsTaskTest {

    @Mock
    DmsHook dmsHook;

    DmsTask dmsTask;

    @BeforeEach
    public void before() throws Exception {
        DmsParameters dmsParameters = new DmsParameters();
        dmsTask = initTask(dmsParameters);
        Field testAField = dmsTask.getClass().getDeclaredField("dmsHook");
        testAField.set(dmsTask, dmsHook);
    }

    @Test
    public void testCreateTaskJson() {
        String jsonData = "{\n" +
                "  \"ReplicationTaskIdentifier\":\"task6\",\n" +
                "  \"SourceEndpointArn\":\"arn:aws:dms:ap-southeast-1:511640773671:endpoint:Z7SUEAL273SCT7OCPYNF5YNDHJDDFRATGNQISOQ\",\n"
                +
                "  \"TargetEndpointArn\":\"arn:aws:dms:ap-southeast-1:511640773671:endpoint:aws-mysql57-target\",\n" +
                "  \"ReplicationInstanceArn\":\"arn:aws:dms:ap-southeast-1:511640773671:rep:dms2c2g\",\n" +
                "  \"MigrationType\":\"full-load\",\n" +
                "  \"TableMappings\":\"file://table-mapping.json\",\n" +
                "  \"ReplicationTaskSettings\":\"file://ReplicationTaskSettings.json\",\n" +
                "  \"Tags\":[\n" +
                "    {\n" +
                "      \"Key\":\"key1\",\n" +
                "      \"Value\":\"value1\"\n" +
                "    }\n" +
                "  ]\n" +
                "}";

        DmsParameters dmsParameters = new DmsParameters();
        dmsParameters.setIsJsonFormat(true);
        dmsParameters.setJsonData(jsonData);

        DmsTask dmsTask = initTask(dmsParameters);
        dmsTask.convertJsonParameters();
        DmsParameters dmsParametersNew = dmsTask.getParameters();
        Assertions.assertEquals("task6", dmsParametersNew.getReplicationTaskIdentifier());
        Assertions.assertEquals(
                "arn:aws:dms:ap-southeast-1:511640773671:endpoint:Z7SUEAL273SCT7OCPYNF5YNDHJDDFRATGNQISOQ",
                dmsParametersNew.getSourceEndpointArn());
        Assertions.assertEquals("arn:aws:dms:ap-southeast-1:511640773671:endpoint:aws-mysql57-target",
                dmsParametersNew.getTargetEndpointArn());
        Assertions.assertEquals("arn:aws:dms:ap-southeast-1:511640773671:rep:dms2c2g",
                dmsParametersNew.getReplicationInstanceArn());
        Assertions.assertEquals("full-load", dmsParametersNew.getMigrationType());
        Assertions.assertEquals("file://table-mapping.json", dmsParametersNew.getTableMappings());
        Assertions.assertEquals("file://ReplicationTaskSettings.json", dmsParametersNew.getReplicationTaskSettings());
        Assertions.assertEquals("key1", dmsParametersNew.getTags().get(0).getKey());
        Assertions.assertEquals("value1", dmsParametersNew.getTags().get(0).getValue());
    }

    @Test
    void readsSelectedFilesForJsonTask(@TempDir Path directory) throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setExecutePath(directory.toString());
        context.setResourceContext(new ResourceContext());
        DmsParameters params = new DmsParameters();
        params.setIsJsonFormat(true);
        context.setPrepareParamsMap(
                Collections.singletonMap("mapping", Property.builder().value("mapping.json").build()));
        params.setJsonData("{\"TableMappings\":\"file://config/${mapping}\","
                + "\"ReplicationTaskSettings\":\"file://settings.json\"}");
        Assertions.assertEquals(Collections.singletonList("settings.json"), params.requiredResourcePaths());
        params.setResourceList(Arrays.asList(
                downloadedResource(context, directory.resolve("config/mapping.json"), "{\"rules\":[]}"),
                downloadedResource(context, directory.resolve("settings.json"), "{\"Logging\":{}}")));
        context.setTaskParams(JSONUtils.toJsonString(params));
        DmsTask task = new DmsTask(context);
        task.init();
        task.dmsHook = Mockito.spy(task.dmsHook);
        AWSDatabaseMigrationService client = mock(AWSDatabaseMigrationService.class);
        task.dmsHook.setClient(client);
        when(client.createReplicationTask(Mockito.any()))
                .thenReturn(new CreateReplicationTaskResult().withReplicationTask(new ReplicationTask()));
        Mockito.doReturn(true).when(task.dmsHook).awaitReplicationTaskStatus(DmsHook.STATUS.READY);

        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.checkCreateReplicationTask());
        ArgumentCaptor<CreateReplicationTaskRequest> request =
                ArgumentCaptor.forClass(CreateReplicationTaskRequest.class);
        Mockito.verify(client).createReplicationTask(request.capture());
        Assertions.assertEquals("{\"rules\":[]}", request.getValue().getTableMappings());
        Assertions.assertEquals("{\"Logging\":{}}", request.getValue().getReplicationTaskSettings());
    }

    @Test
    void resolvesFilePlaceholdersForNonJsonTask(@TempDir Path directory) throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setExecutePath(directory.toString());
        context.setResourceContext(new ResourceContext());
        Map<String, Property> variables = new HashMap<>();
        variables.put("mapping", Property.builder().value("mapping.json").build());
        variables.put(TaskConstants.PARAMETER_DATETIME, Property.builder().value("20240506090000").build());
        context.setPrepareParamsMap(variables);

        DmsParameters params = new DmsParameters();
        params.setTableMappings("file://config/${mapping}");
        params.setReplicationTaskSettings("file://settings-$[yyyyMMdd].json");
        params.setResourceList(Arrays.asList(
                downloadedResource(context, directory.resolve("config/mapping.json"), "{\"rules\":[]}"),
                downloadedResource(context, directory.resolve("settings-20240506.json"), "{\"Logging\":{}}")));
        context.setTaskParams(JSONUtils.toJsonString(params));
        DmsTask task = new DmsTask(context);
        task.init();
        task.dmsHook = dmsHook;
        when(dmsHook.createReplicationTask()).thenReturn(true);

        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, task.checkCreateReplicationTask());
        Mockito.verify(dmsHook).setTableMappings("{\"rules\":[]}");
        Mockito.verify(dmsHook).setReplicationTaskSettings("{\"Logging\":{}}");
    }

    @Test
    void rejectsUnselectedFileAfterSubstitution(@TempDir Path directory) throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        context.setExecutePath(directory.toString());
        context.setPrepareParamsMap(
                Collections.singletonMap("settings", Property.builder().value("other.json").build()));
        Files.createFile(directory.resolve("other.json"));
        DmsParameters params = new DmsParameters();
        params.setTableMappings("{\"rules\":[]}");
        params.setReplicationTaskSettings("file://${settings}");
        context.setTaskParams(JSONUtils.toJsonString(params));
        DmsTask task = new DmsTask(context);
        task.init();
        task.dmsHook = dmsHook;

        TaskException error = Assertions.assertThrows(TaskException.class, task::checkCreateReplicationTask);
        Assertions.assertEquals("DMS resource is not selected for this task: file://other.json",
                error.getCause().getMessage());
        Mockito.verify(dmsHook, Mockito.never()).createReplicationTask();
    }

    @Test
    void preservesInlineConfiguration() throws Exception {
        dmsTask.getParameters().setTableMappings("{\"rules\":[]}");
        dmsTask.getParameters().setReplicationTaskSettings("{}");
        when(dmsHook.createReplicationTask()).thenReturn(true);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, dmsTask.checkCreateReplicationTask());
        Mockito.verify(dmsHook).setTableMappings("{\"rules\":[]}");
        Mockito.verify(dmsHook).setReplicationTaskSettings("{}");
    }

    @Test
    void rejectsFilesOutsideSelectedResources(@TempDir Path directory) throws Exception {
        TaskExecutionContext context = new TaskExecutionContext();
        Path work = Files.createDirectory(directory.resolve("work"));
        context.setExecutePath(work.toString());
        context.setResourceContext(new ResourceContext());
        DmsParameters params = new DmsParameters();
        Path selected = work.resolve("selected.json");
        params.setResourceList(Collections.singletonList(downloadedResource(context, selected, "{}")));
        Files.createFile(work.resolve("unselected.json"));
        Files.createFile(directory.resolve("outside.json"));
        context.setTaskParams(JSONUtils.toJsonString(params));
        DmsTask task = new DmsTask(context);
        task.init();
        task.dmsHook = dmsHook;
        for (String path : Arrays.asList(selected.toString(), "../outside.json", "unselected.json")) {
            task.getParameters().setTableMappings("file://" + path);
            TaskException error = Assertions.assertThrows(TaskException.class, task::checkCreateReplicationTask, path);
            Assertions.assertInstanceOf(IOException.class, error.getCause());
        }
        Mockito.verify(dmsHook, Mockito.never()).createReplicationTask();
    }

    private ResourceInfo downloadedResource(TaskExecutionContext context, Path file, String content) throws Exception {
        Files.createDirectories(file.getParent());
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
        ResourceInfo resource = new ResourceInfo();
        resource.setResourceName("/tenant/resources/" + Paths.get(context.getExecutePath()).relativize(file));
        context.getResourceContext().addResourceItem(ResourceContext.ResourceItem.builder()
                .resourceAbsolutePathInStorage(resource.getResourceName())
                .resourceAbsolutePathInLocal(file.toString()).build());
        return resource;
    }

    @Test
    public void testCheckCreateReplicationTask() throws Exception {

        DmsParameters dmsParameters = dmsTask.getParameters();

        dmsParameters.setIsRestartTask(true);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, dmsTask.checkCreateReplicationTask());

        dmsParameters.setIsRestartTask(false);
        when(dmsHook.createReplicationTask()).thenReturn(true);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, dmsTask.checkCreateReplicationTask());

        when(dmsHook.createReplicationTask()).thenReturn(false);
        dmsTask.checkCreateReplicationTask();
        Assertions.assertEquals(TaskConstants.EXIT_CODE_FAILURE, dmsTask.checkCreateReplicationTask());
    }

    @Test
    public void testStartReplicationTask() {
        when(dmsHook.startReplicationTask()).thenReturn(true);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, dmsTask.startReplicationTask());

        when(dmsHook.startReplicationTask()).thenReturn(false);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_FAILURE, dmsTask.startReplicationTask());
    }

    @Test
    public void testStartReplicationTaskRestartTestConnection() {

        DmsParameters parameters = dmsTask.getParameters();
        parameters.setIsRestartTask(false);
        when(dmsHook.testConnectionEndpoint()).thenReturn(true);
        when(dmsHook.startReplicationTask())
                .thenThrow(new InvalidResourceStateException("Test connection"))
                .thenReturn(true);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_SUCCESS, dmsTask.startReplicationTask());

        when(dmsHook.startReplicationTask())
                .thenThrow(new InvalidResourceStateException("Test connection"))
                .thenReturn(false);
        Assertions.assertEquals(TaskConstants.EXIT_CODE_FAILURE, dmsTask.startReplicationTask());
    }

    @Test
    public void testStartReplicationTaskRestartOtherException() {

        DmsParameters parameters = dmsTask.getParameters();
        parameters.setIsRestartTask(false);
        when(dmsHook.startReplicationTask()).thenThrow(new InvalidResourceStateException("other error"));
        Assertions.assertEquals(TaskConstants.EXIT_CODE_FAILURE, dmsTask.startReplicationTask());
    }

    @Test
    public void testIsStopTaskWhenCdc() {
        DmsParameters parameters = dmsTask.getParameters();
        parameters.setIsRestartTask(false);

        ReplicationTask replicationTask = mock(ReplicationTask.class);
        when(dmsTask.dmsHook.describeReplicationTasks()).thenReturn(replicationTask);

        when(replicationTask.getMigrationType()).thenReturn("cdc");
        parameters.setCdcStopPosition("now");
        Assertions.assertFalse(dmsTask.isStopTaskWhenCdc());

        when(replicationTask.getMigrationType()).thenReturn("full-load-and-cdc");
        parameters.setCdcStopPosition("now");
        Assertions.assertFalse(dmsTask.isStopTaskWhenCdc());

        when(replicationTask.getMigrationType()).thenReturn("full-load-and-cdc");
        parameters.setCdcStopPosition(null);
        Assertions.assertTrue(dmsTask.isStopTaskWhenCdc());

        when(replicationTask.getMigrationType()).thenReturn("full-load");
        parameters.setCdcStopPosition(null);
        Assertions.assertFalse(dmsTask.isStopTaskWhenCdc());
    }

    private DmsTask initTask(DmsParameters dmsParameters) {
        TaskExecutionContext taskExecutionContext = createContext(dmsParameters);
        DmsTask dmsTask = new DmsTask(taskExecutionContext);
        dmsTask.init();
        return dmsTask;
    }

    public TaskExecutionContext createContext(DmsParameters dmsParameters) {
        String parameters = JSONUtils.toJsonString(dmsParameters);
        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(parameters);
        return taskExecutionContext;
    }
}
