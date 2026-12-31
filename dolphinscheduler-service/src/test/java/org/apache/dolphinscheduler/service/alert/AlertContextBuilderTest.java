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

package org.apache.dolphinscheduler.service.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.common.utils.DateUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionLogDao;
import org.apache.dolphinscheduler.plugin.task.api.enums.TaskExecutionStatus;

import java.util.Date;

import org.junit.jupiter.api.Test;

class AlertContextBuilderTest {

    @Test
    void exportsWorkflowTaskMetadataUrlsAndBoundedErrorText() {
        AlertContextProperties properties = new AlertContextProperties();
        properties.setUiBaseUrl("https://ds/ui///");
        ProjectDao projects = mock(ProjectDao.class);
        WorkflowDefinitionLogDao definitions = mock(WorkflowDefinitionLogDao.class);
        UserDao users = mock(UserDao.class);
        TaskDefinitionLogDao taskDefinitions = mock(TaskDefinitionLogDao.class);
        Project project = new Project();
        project.setName("Project");
        project.setUserId(2);
        User owner = new User();
        owner.setUserName("owner");
        when(users.queryById(2)).thenReturn(owner);
        when(projects.queryByCode(10L)).thenReturn(project);
        WorkflowDefinitionLog definition = new WorkflowDefinitionLog();
        definition.setName("Definition");
        definition.setOperator(1);
        when(definitions.queryByDefinitionCodeAndVersion(20L, 2)).thenReturn(definition);
        User user = new User();
        user.setUserName("editor");
        when(users.queryById(1)).thenReturn(user);
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setId(30);
        workflow.setProjectCode(10L);
        workflow.setWorkflowDefinitionCode(20L);
        workflow.setWorkflowDefinitionVersion(2);
        workflow.setState(WorkflowExecutionStatus.FAILURE);
        workflow.setCommandType(CommandType.START_PROCESS);
        workflow.setStartTime(new Date(0));
        workflow.setEndTime(new Date(90000));
        TaskInstance task = new TaskInstance();
        task.setId(40);
        task.setTaskCode(50L);
        task.setTaskDefinitionVersion(3);
        task.setFirstSubmitTime(new Date(2000));
        task.setSubmitTime(new Date(5000));
        task.setMaxRetryTimes(5);
        task.setRetryInterval(2);
        task.setWorkerGroup("batch");
        task.setEnvironmentCode(600L);
        task.setExecutorName("runner");
        task.setAppLink("https://example.org/app/1");
        task.setExecutePath("/work/task/1");
        task.setPid(1234);
        task.setDryRun(1);
        TaskDefinitionLog taskDefinition = new TaskDefinitionLog();
        taskDefinition.setName("Task definition v3");
        taskDefinition.setVersion(3);
        taskDefinition.setDescription("Historical description");
        taskDefinition.setOperator(3);
        when(taskDefinitions.queryByDefinitionCodeAndVersion(50L, 3)).thenReturn(taskDefinition);
        User taskEditor = new User();
        taskEditor.setUserName("task editor");
        when(users.queryById(3)).thenReturn(taskEditor);
        task.setName("Task");
        task.setTaskType("SHELL");
        task.setState(TaskExecutionStatus.FAILURE);
        task.setStartTime(new Date(10000));
        task.setEndTime(new Date(70000));
        task.setRetryTimes(2);
        task.setLogPath("/worker/task.log");
        String error = String.join("", java.util.Collections.nCopies(5000, "e"));
        AlertContextBuilder builder =
                new AlertContextBuilder(properties, projects, definitions, users, taskDefinitions);
        AlertContext context = builder.build(AlertType.TASK_FAILURE, workflow, task, error);
        assertEquals(60L, context.getDuration());
        assertEquals(50L, context.getTaskDefinitionCode());
        assertEquals("Task definition v3", context.getTaskDefinitionName());
        assertEquals(3, context.getTaskDefinitionVersion());
        assertEquals("Historical description", context.getTaskDefinitionDescription());
        assertEquals("task editor", context.getTaskModifyBy());
        assertEquals("Task", context.getTaskInstanceName());
        assertEquals("FAILURE", context.getTaskExecutionStatus());
        assertEquals(DateUtils.dateToString(new Date(2000)), context.toTemplateMap().get("taskFirstSubmitTime"));
        assertEquals(DateUtils.dateToString(new Date(5000)), context.toTemplateMap().get("taskSubmitTime"));
        assertEquals(5, context.getTaskMaxRetryTimes());
        assertEquals(2, context.getTaskRetryInterval());
        assertEquals("batch", context.getTaskWorkerGroup());
        assertEquals(600L, context.getTaskEnvironmentCode());
        assertEquals("runner", context.getTaskExecutorName());
        assertEquals("https://example.org/app/1", context.getTaskAppLink());
        assertEquals("/work/task/1", context.getTaskExecutePath());
        assertEquals(1234, context.getTaskPid());
        assertEquals(1, context.getTaskDryRun());
        assertEquals(60L, context.getTaskDuration());
        assertEquals("editor", context.getModifyBy());
        assertEquals("owner", context.getOwner());
        assertEquals("https://ds/ui/projects/10/workflow/instances/30", context.getWorkflowInstanceUrl());
        assertTrue(context.getTaskInstanceUrl().contains("taskCode=50"));
        assertEquals(4096, context.getErrorLogSnippet().length());
        AlertTriggerEvent frozen = new AlertTriggerEvent(context);
        task.setName("changed");
        context.setTaskName("also changed");
        assertEquals("Task", frozen.getContext().get("taskName"));
        assertThrows(UnsupportedOperationException.class, () -> frozen.getContext().put("bad", new Object()));
        AlertContext wfContext = builder.build(AlertType.WORKFLOW_INSTANCE_FAILURE, workflow, null);
        assertEquals(90L, wfContext.getDuration());
        assertNull(wfContext.getTaskInstanceId());
        assertNull(wfContext.getErrorLogSnippet());
        assertNull(wfContext.getTaskDefinitionCode());
        assertNull(wfContext.getTaskDuration());
        verify(taskDefinitions).queryByDefinitionCodeAndVersion(50L, 3);
        verifyNoMoreInteractions(taskDefinitions);
    }

    @Test
    void missingTaskDefinitionKeepsInstanceMetadataAndDatabaseFailuresPropagate() {
        ProjectDao projects = mock(ProjectDao.class);
        Project project = new Project();
        project.setName("Project");
        when(projects.queryByCode(10L)).thenReturn(project);
        TaskDefinitionLogDao definitions = mock(TaskDefinitionLogDao.class);
        AlertContextBuilder builder = new AlertContextBuilder(new AlertContextProperties(), projects,
                mock(WorkflowDefinitionLogDao.class), mock(UserDao.class), definitions);
        WorkflowInstance workflow = new WorkflowInstance();
        workflow.setProjectCode(10L);
        workflow.setWorkflowDefinitionCode(20L);
        workflow.setWorkflowDefinitionVersion(1);
        workflow.setState(WorkflowExecutionStatus.FAILURE);
        TaskInstance task = new TaskInstance();
        task.setId(40);
        task.setTaskCode(50L);
        task.setTaskDefinitionVersion(7);
        task.setName("Instance fallback");
        task.setState(TaskExecutionStatus.FAILURE);
        AlertContext context = builder.build(AlertType.TASK_FAILURE, workflow, task);
        assertEquals("Instance fallback", context.getTaskDefinitionName());
        assertEquals("Instance fallback", context.getTaskInstanceName());
        assertEquals(50L, context.getTaskDefinitionCode());
        assertEquals(7, context.getTaskDefinitionVersion());
        assertNull(context.getTaskDefinitionDescription());
        assertNull(context.getTaskModifyBy());
        verify(definitions).queryByDefinitionCodeAndVersion(50L, 7);

        TaskDefinitionLog unnamed = new TaskDefinitionLog();
        unnamed.setCode(50L);
        unnamed.setVersion(7);
        unnamed.setDescription("Recorded description without a name");
        when(definitions.queryByDefinitionCodeAndVersion(50L, 7)).thenReturn(unnamed);
        AlertContext unnamedContext = builder.build(AlertType.TASK_FAILURE, workflow, task);
        assertEquals("Instance fallback", unnamedContext.getTaskDefinitionName());
        assertEquals("Recorded description without a name", unnamedContext.getTaskDefinitionDescription());
        assertNull(unnamedContext.getTaskModifyBy());

        when(definitions.queryByDefinitionCodeAndVersion(50L, 7))
                .thenThrow(new IllegalStateException("database unavailable"));
        assertThrows(IllegalStateException.class, () -> builder.build(AlertType.TASK_FAILURE, workflow, task));
    }

}
