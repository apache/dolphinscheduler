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

import static java.util.Arrays.asList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelation;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskRelationLog;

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
    private WorkflowDefinitionMapper workflowDefinitionMapper;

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
    void queriesRelationsForTheCurrentWorkflowVersion() {
        insertWorkflow(100L, 4);
        insertRelation(100L, 3, 11L, 1, 88L, 2);
        insertRelation(100L, 4, 22L, 3, 88L, 5);
        insertRelation(200L, 4, 22L, 3, 88L, 5);

        for (List<? extends WorkflowTaskRelation> relations : asList(
                workflowTaskRelationMapper.queryCurrentRelations(),
                workflowTaskRelationLogMapper.queryCurrentRelations())) {
            assertThat(relations)
                    .extracting(WorkflowTaskRelation::getWorkflowDefinitionCode,
                            WorkflowTaskRelation::getWorkflowDefinitionVersion,
                            WorkflowTaskRelation::getPreTaskCode, WorkflowTaskRelation::getPreTaskVersion,
                            WorkflowTaskRelation::getPostTaskCode, WorkflowTaskRelation::getPostTaskVersion)
                    .containsExactly(tuple(100L, 4, 22L, 3, 88L, 5));
        }
    }

    @Test
    public void testDeleteByWorkflowDefinitionCode() {
        WorkflowTaskRelation workflowTaskRelation = insertOne();
        int i = workflowTaskRelationMapper.deleteByWorkflowDefinitionCode(1L, 1L);
        Assertions.assertNotEquals(0, i);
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
        WorkflowTaskRelation relation = WorkflowTaskRelation.builder()
                .projectCode(2L)
                .workflowDefinitionCode(workflowCode)
                .workflowDefinitionVersion(workflowVersion)
                .preTaskCode(preTaskCode)
                .preTaskVersion(preTaskVersion)
                .postTaskCode(postTaskCode)
                .postTaskVersion(postTaskVersion)
                .createTime(new Date())
                .build();
        workflowTaskRelationMapper.insert(relation);
        workflowTaskRelationLogMapper.insert(new WorkflowTaskRelationLog(relation));
    }

}
