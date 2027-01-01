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

import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.TaskGroupQueueStatus;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionStatus;
import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskGroup;
import org.apache.dolphinscheduler.dao.entity.TaskGroupQueue;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

public class TaskGroupQueueMapperTest extends BaseDaoTest {

    @Autowired
    TaskGroupQueueMapper taskGroupQueueMapper;

    @Autowired
    private ProjectMapper projectMapper;

    @Autowired
    private WorkflowDefinitionMapper workflowDefinitionMapper;

    @Autowired
    private WorkflowInstanceMapper workflowInstanceMapper;

    @Autowired
    private TaskGroupMapper taskGroupMapper;

    int userId = 1;

    public TaskGroupQueue insertOne() {
        TaskGroupQueue taskGroupQueue = new TaskGroupQueue();
        taskGroupQueue.setTaskName("task1");
        taskGroupQueue.setGroupId(10);
        taskGroupQueue.setWorkflowInstanceId(11);
        taskGroupQueue.setPriority(10);
        taskGroupQueue.setStatus(TaskGroupQueueStatus.ACQUIRE_SUCCESS);
        Date date = new Date(System.currentTimeMillis());
        taskGroupQueue.setUpdateTime(date);
        taskGroupQueue.setUpdateTime(date);

        taskGroupQueueMapper.insert(taskGroupQueue);
        return taskGroupQueue;
    }

    /**
     * test update
     */
    @Test
    public void testUpdate() {
        TaskGroupQueue taskGroupQueue = insertOne();
        taskGroupQueue.setStatus(TaskGroupQueueStatus.ACQUIRE_SUCCESS);
        taskGroupQueue.setUpdateTime(new Date(System.currentTimeMillis()));
        int i = taskGroupQueueMapper.updateById(taskGroupQueue);
        Assertions.assertEquals(i, 1);
    }

    /**
     * test delete
     */
    @Test
    public void testDelete() {
        TaskGroupQueue taskGroupQueue = insertOne();
        int i = taskGroupQueueMapper.deleteByTaskId(taskGroupQueue.getId());
        Assertions.assertEquals(i, 0);
    }

    /**
     * test select
     */
    @Test
    public void testSelect() {
        TaskGroupQueue taskGroupQueue = insertOne();
        TaskGroupQueue result = taskGroupQueueMapper.selectById(taskGroupQueue.getId());
        Assertions.assertEquals(result.getTaskName(), "task1");

        List<TaskGroupQueue> taskGroupQueues = taskGroupQueueMapper.queryByStatus(taskGroupQueue.getStatus().getCode());
        Assertions.assertEquals(taskGroupQueues.size(), 1);

    }

    @Test
    public void testUpdateStatusByTaskId() {
        TaskGroupQueue taskGroupQueue = insertOne();
        int i = taskGroupQueueMapper.updateStatusByTaskId(taskGroupQueue.getTaskId(), 7);
        Assertions.assertEquals(i, 1);
    }

    @Test
    public void testDeleteByTaskId() {
        TaskGroupQueue taskGroupQueue = insertOne();
        int i = taskGroupQueueMapper.deleteByTaskId(taskGroupQueue.getTaskId());
        Assertions.assertEquals(i, 1);
    }

    @Test
    public void queuedInstanceRemainsVisibleAfterWorkflowDefinitionVersionAdvances() {
        Project project = insertProject(18973001L, "queue-project");
        WorkflowDefinition definition = insertWorkflowDefinition(18973011L, project.getCode(), 2);
        WorkflowInstance instance = insertWorkflowInstance(definition, 1, "queued-v1");
        TaskGroup taskGroup = insertTaskGroup("shared-group");
        TaskGroupQueue queue = insertQueue(taskGroup.getId(), instance.getId(), "queued-task");

        Page<TaskGroupQueue> page = new Page<>(1, 10);
        IPage<TaskGroupQueue> paging = taskGroupQueueMapper.queryTaskGroupQueueByTaskGroupIdPaging(
                page, null, null, null, taskGroup.getId(), Collections.singletonList(project));
        Assertions.assertEquals(1, paging.getRecords().size());
        Assertions.assertEquals(queue.getId(), paging.getRecords().get(0).getId());
        Assertions.assertEquals(instance.getName(), paging.getRecords().get(0).getWorkflowInstanceName());
        Assertions.assertEquals(project.getName(), paging.getRecords().get(0).getProjectName());

        List<TaskGroup> filterOptions =
                taskGroupQueueMapper.queryTaskGroupsInVisibleProjects(Collections.singletonList(project));
        Assertions.assertEquals(1, filterOptions.size());
        Assertions.assertEquals(taskGroup.getId(), filterOptions.get(0).getId());
        Assertions.assertEquals(taskGroup.getName(), filterOptions.get(0).getName());
    }

    private Project insertProject(long code, String name) {
        Project project = new Project();
        project.setName(name);
        project.setCode(code);
        project.setUserId(userId);
        project.setCreateTime(new Date());
        project.setUpdateTime(new Date());
        projectMapper.insert(project);
        return project;
    }

    private WorkflowDefinition insertWorkflowDefinition(long code, long projectCode, int version) {
        WorkflowDefinition definition = new WorkflowDefinition();
        definition.setCode(code);
        definition.setName("wf-" + code);
        definition.setProjectCode(projectCode);
        definition.setVersion(version);
        definition.setReleaseState(ReleaseState.ONLINE);
        definition.setUserId(userId);
        definition.setCreateTime(new Date());
        definition.setUpdateTime(new Date());
        workflowDefinitionMapper.insert(definition);
        return definition;
    }

    private WorkflowInstance insertWorkflowInstance(WorkflowDefinition definition, int version, String name) {
        WorkflowInstance instance = new WorkflowInstance();
        instance.setName(name);
        instance.setWorkflowDefinitionCode(definition.getCode());
        instance.setWorkflowDefinitionVersion(version);
        instance.setProjectCode(definition.getProjectCode());
        instance.setState(WorkflowExecutionStatus.RUNNING_EXECUTION);
        instance.setIsSubWorkflow(Flag.NO);
        instance.setStartTime(new Date());
        workflowInstanceMapper.insert(instance);
        return instance;
    }

    private TaskGroup insertTaskGroup(String name) {
        TaskGroup taskGroup = new TaskGroup();
        taskGroup.setName(name);
        taskGroup.setUserId(userId);
        taskGroup.setStatus(Flag.YES);
        taskGroup.setGroupSize(10);
        taskGroup.setCreateTime(new Date());
        taskGroup.setUpdateTime(new Date());
        taskGroupMapper.insert(taskGroup);
        return taskGroup;
    }

    private TaskGroupQueue insertQueue(int groupId, int workflowInstanceId, String taskName) {
        TaskGroupQueue queue = new TaskGroupQueue();
        queue.setTaskName(taskName);
        queue.setGroupId(groupId);
        queue.setWorkflowInstanceId(workflowInstanceId);
        queue.setPriority(10);
        queue.setInQueue(1);
        queue.setStatus(TaskGroupQueueStatus.WAIT_QUEUE);
        queue.setCreateTime(new Date());
        queue.setUpdateTime(new Date());
        taskGroupQueueMapper.insert(queue);
        return queue;
    }
}
