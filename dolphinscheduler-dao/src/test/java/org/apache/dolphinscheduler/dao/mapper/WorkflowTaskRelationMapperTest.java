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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;
import org.apache.dolphinscheduler.dao.model.WorkflowTaskLineageSource;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationDao;

import java.util.Date;
import java.util.List;

import org.assertj.core.util.Arrays;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

public class WorkflowTaskRelationMapperTest extends BaseDaoTest {

    @Autowired
    private WorkflowTaskRelationMapper workflowTaskRelationMapper;

    @Autowired
    private WorkflowTaskRelationLogMapper workflowTaskRelationLogMapper;

    @Autowired
    private TaskDefinitionLogMapper taskDefinitionLogMapper;

    @Autowired
    private WorkflowDefinitionMapper workflowDefinitionMapper;

    @Autowired
    private WorkflowTaskRelationDao workflowTaskRelationDao;

    /**
     * insert
     *
     * @return ProcessDefinition
     */
    private WorkflowTaskRelation insertOne() {
        // insertOne
        WorkflowTaskRelation workflowTaskRelation = new WorkflowTaskRelation();
        workflowTaskRelation.setName("def 1");

        workflowTaskRelation.setProjectCode(1L);
        workflowTaskRelation.setWorkflowDefinitionCode(1L);
        workflowTaskRelation.setPostTaskCode(3L);
        workflowTaskRelation.setPreTaskCode(2L);
        workflowTaskRelation.setUpdateTime(new Date());
        workflowTaskRelation.setCreateTime(new Date());
        workflowTaskRelationMapper.insert(workflowTaskRelation);
        return workflowTaskRelation;
    }

    @Test
    public void testQueryByWorkflowDefinitionCode() {
        WorkflowTaskRelation workflowTaskRelation = insertOne();
        List<WorkflowTaskRelation> workflowTaskRelations = workflowTaskRelationMapper.queryByWorkflowDefinitionCode(1L);
        Assertions.assertNotEquals(0, workflowTaskRelations.size());
    }

    @Test
    public void testQueryByTaskCode() {
        WorkflowTaskRelation workflowTaskRelation = insertOne();
        List<WorkflowTaskRelation> workflowTaskRelations = workflowTaskRelationMapper.queryByTaskCode(2L);
        Assertions.assertNotEquals(0, workflowTaskRelations.size());
    }

    @Test
    public void testQueryByTaskCodes() {
        WorkflowTaskRelation workflowTaskRelation = insertOne();

        Long[] codes = Arrays.array(1L, 2L);
        List<WorkflowTaskRelation> workflowTaskRelations = workflowTaskRelationMapper.queryByTaskCodes(codes);
        Assertions.assertNotEquals(0, workflowTaskRelations.size());
    }

    @Test
    void queryLineageSourcesUsesReferencedVersionsAndReportsMissingLogs() {
        insertWorkflow(100L, 4);
        insertWorkflow(200L, 5);
        insertWorkflow(300L, 6);
        insertWorkflow(400L, 7);
        insertWorkflow(500L, 8);
        insertWorkflow(600L, 9);
        insertTaskDefinitionLog(88L, 1, "DEPENDENT", "{\"upstream\":301}");
        insertTaskDefinitionLog(88L, 2, "DEPENDENT", "{\"upstream\":401}");
        insertTaskDefinitionLog(88L, 3, "SHELL", "{}");
        insertTaskDefinitionLog(88L, 4, "DEPENDENT", "{\"upstream\":501}");
        insertTaskDefinitionLog(11L, 1, "SHELL", "{}");
        insertTaskDefinitionLog(22L, 1, "SHELL", "{}");
        insertRelation(100L, 4, 0L, 0, 11L, 1);
        insertRelation(100L, 4, 0L, 0, 22L, 1);
        insertRelation(100L, 4, 11L, 1, 88L, 1);
        insertRelation(100L, 4, 22L, 1, 88L, 1);
        insertRelation(200L, 5, 0L, 0, 88L, 2);
        insertRelation(300L, 6, 0L, 0, 88L, 3);
        insertRelation(400L, 7, 0L, 0, 88L, 5);
        // Neither a different workflow version nor a different task version satisfies the current relation.
        insertRelation(500L, 7, 0L, 0, 88L, 2);
        insertRelation(500L, 8, 0L, 0, 88L, 3);
        workflowTaskRelationMapper.insert(WorkflowTaskRelation.builder()
                .projectCode(1L)
                .workflowDefinitionCode(500L)
                .workflowDefinitionVersion(8)
                .postTaskCode(88L)
                .postTaskVersion(2)
                .createTime(new Date())
                .build());

        assertThat(workflowTaskRelationDao.queryLineageSourcesByTaskType("DEPENDENT"))
                .extracting(WorkflowTaskLineageSource::getWorkflowDefinitionCode,
                        WorkflowTaskLineageSource::getWorkflowDefinitionVersion,
                        WorkflowTaskLineageSource::getTaskDefinitionCode,
                        WorkflowTaskLineageSource::getTaskDefinitionVersion,
                        WorkflowTaskLineageSource::isTaskRelationLogged,
                        WorkflowTaskLineageSource::isTaskVersionFound,
                        WorkflowTaskLineageSource::getTaskParams)
                .containsExactlyInAnyOrder(
                        tuple(100L, 4, 88L, 1, true, true, "{\"upstream\":301}"),
                        tuple(200L, 5, 88L, 2, true, true, "{\"upstream\":401}"),
                        tuple(400L, 7, 88L, 5, true, false, null),
                        tuple(500L, 8, 88L, 2, false, true, "{\"upstream\":401}"));
    }

    @Test
    public void testDeleteByWorkflowDefinitionCode() {
        WorkflowTaskRelation workflowTaskRelation = insertOne();
        int i = workflowTaskRelationMapper.deleteByWorkflowDefinitionCode(1L, 1L);
        Assertions.assertNotEquals(0, i);
    }

    private void insertTaskDefinitionLog(long taskCode, int version, String taskType, String taskParams) {
        TaskDefinitionLog taskDefinitionLog = new TaskDefinitionLog();
        taskDefinitionLog.setCode(taskCode);
        taskDefinitionLog.setVersion(version);
        taskDefinitionLog.setProjectCode(1L);
        taskDefinitionLog.setTaskType(taskType);
        taskDefinitionLog.setTaskParams(taskParams);
        Date now = new Date();
        taskDefinitionLog.setCreateTime(now);
        taskDefinitionLog.setUpdateTime(now);
        taskDefinitionLogMapper.insert(taskDefinitionLog);
    }

    private void insertWorkflow(long code, int version) {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setCode(code);
        workflowDefinition.setVersion(version);
        workflowDefinition.setProjectCode(1L);
        workflowDefinition.setCreateTime(new Date());
        workflowDefinitionMapper.insert(workflowDefinition);
    }

    private void insertRelation(long workflowCode, int workflowVersion, long preTaskCode, int preTaskVersion,
                                long postTaskCode, int postTaskVersion) {
        workflowTaskRelationLogMapper.insert(new WorkflowTaskRelationLog(WorkflowTaskRelation.builder()
                .projectCode(1L)
                .workflowDefinitionCode(workflowCode)
                .workflowDefinitionVersion(workflowVersion)
                .preTaskCode(preTaskCode)
                .preTaskVersion(preTaskVersion)
                .postTaskCode(postTaskCode)
                .postTaskVersion(postTaskVersion)
                .createTime(new Date())
                .build()));
    }

}
