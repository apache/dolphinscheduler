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

import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.TaskGroup;
import org.apache.dolphinscheduler.dao.entity.TaskGroupQueue;

import org.apache.ibatis.annotations.Param;

import java.util.Date;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

/**
 * the Dao interfaces of task group queue
 *
 * @author yinrui
 * @since 2021-08-07
 */
public interface TaskGroupQueueMapper extends BaseMapper<TaskGroupQueue> {

    /**
     * select task group queues by some conditions
     *
     * @param page    page
     * @param groupId group id
     * @return task group queue list
     */
    IPage<TaskGroupQueue> queryTaskGroupQueuePaging(IPage<TaskGroupQueue> page,
                                                    @Param("groupId") int groupId);

    TaskGroupQueue queryByTaskId(@Param("taskId") int taskId);

    /**
     * query by status
     *
     * @param status status
     * @return result
     */
    List<TaskGroupQueue> queryByStatus(@Param("status") int status);

    /**
     * delete by task id
     *
     * @param taskId task id
     * @return affected rows
     */
    int deleteByTaskId(@Param("taskId") int taskId);

    /**
     * update status by task id
     *
     * @param taskId task id
     * @param status status
     * @return
     */
    int updateStatusByTaskId(@Param("taskId") int taskId, @Param("status") int status);

    /**
     * Query the {@link TaskGroupQueue}, who's priority > the given <code>priority</code>
     */
    List<TaskGroupQueue> queryHighPriorityTasks(@Param("groupId") int groupId, @Param("priority") int priority,
                                                @Param("status") int status);

    TaskGroupQueue queryTheHighestPriorityTasks(@Param("groupId") int groupId, @Param("status") int status,
                                                @Param("forceStart") int forceStart, @Param("inQueue") int inQueue);

    void updateInQueue(@Param("inQueue") int inQueue, @Param("id") int id);

    void updateForceStart(@Param("queueId") int queueId, @Param("forceStart") int forceStart);

    int updateInQueueLimit1(@Param("oldValue") int oldValue, @Param("newValue") int newValue, @Param("groupId") int id,
                            @Param("status") int status);

    int updateInQueueCAS(@Param("oldValue") int oldValue, @Param("newValue") int newValue, @Param("id") int id);

    void modifyPriority(@Param("queueId") int queueId, @Param("priority") int priority);

    IPage<TaskGroupQueue> queryTaskGroupQueueByTaskGroupIdPaging(Page<TaskGroupQueue> page,
                                                                 @Param("taskName") String taskName,
                                                                 @Param("workflowName") String workflowName,
                                                                 @Param("status") Integer status,
                                                                 @Param("groupId") int groupId,
                                                                 @Param("projects") List<Project> projects);

    /**
     * Distinct task groups that appear in queues belonging to the given projects.
     */
    List<TaskGroup> queryTaskGroupsInVisibleProjects(@Param("projects") List<Project> projects);

    void deleteByTaskInstanceIds(@Param("taskInstanceIds") List<Integer> taskInstanceIds);

    void deleteByWorkflowInstanceId(@Param("workflowInstanceId") Integer workflowInstanceId);

    void deleteByWorkflowInstanceIds(@Param("workflowInstanceIds") List<Integer> workflowInstanceIds);

    void deleteByTaskGroupIds(@Param("taskGroupIds") List<Integer> taskGroupIds);

    void updateTaskGroupPriorityByTaskInstanceId(@Param("taskInstanceId") Integer taskInstanceId,
                                                 @Param("priority") int taskGroupPriority);

    List<TaskGroupQueue> queryAllInQueueTaskGroupQueueByGroupId(@Param("taskGroupId") Integer taskGroupId,
                                                                @Param("inQueue") int inQueue);

    List<TaskGroupQueue> queryAllTaskGroupQueueByInQueue(@Param("inQueue") int inQueue);

    List<TaskGroupQueue> queryByTaskInstanceId(@Param("taskInstanceId") Integer taskInstanceId);

    int acquireTaskGroupQueue(@Param("id") Integer id,
                              @Param("waitingStatus") int waitingStatus,
                              @Param("acquiredStatus") int acquiredStatus,
                              @Param("inQueue") int inQueue,
                              @Param("forceStart") int forceStart,
                              @Param("updateTime") Date updateTime);

    int deleteByTaskInstanceIdAndStatus(@Param("taskInstanceId") Integer taskInstanceId,
                                        @Param("status") int status);

    List<TaskGroupQueue> queryUsingTaskGroupQueueByGroupId(@Param("taskGroupId") Integer taskGroupId,
                                                           @Param("status") int status,
                                                           @Param("inQueue") int inQueue,
                                                           @Param("forceStart") int forceStart);

    int countUsingTaskGroupQueueByGroupId(@Param("taskGroupId") Integer taskGroupId,
                                          @Param("status") int status,
                                          @Param("inQueue") int inQueue,
                                          @Param("forceStart") int forceStart);

    List<TaskGroupQueue> queryInQueueTaskGroupQueue(@Param("inQueue") int inQueue,
                                                    @Param("minTaskGroupQueueId") int minTaskGroupQueueId,
                                                    @Param("limit") int limit);

    List<TaskGroupQueue> queryWaitNotifyForceStartTaskGroupQueue(@Param("inQueue") int inQueue,
                                                                 @Param("forceStart") int forceStart,
                                                                 @Param("minTaskGroupQueueId") int minTaskGroupQueueId,
                                                                 @Param("limit") int limit);
}
