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

package org.apache.dolphinscheduler.tools.lineage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.WorkflowTaskLineage;
import org.apache.dolphinscheduler.dao.model.WorkflowTaskLineageSource;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskLineageDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationDao;
import org.apache.dolphinscheduler.plugin.task.api.task.DependentLogicTaskChannelFactory;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MigrateLineageServiceTest {

    @Mock
    private WorkflowTaskRelationDao workflowTaskRelationDao;

    @Mock
    private WorkflowTaskLineageDao workflowTaskLineageDao;

    @InjectMocks
    private MigrateLineageService migrateLineageService;

    @Captor
    private ArgumentCaptor<List<WorkflowTaskLineage>> lineageCaptor;

    @Test
    void migratesEachWorkflowWithItsReferencedTaskVersion() {
        when(workflowTaskRelationDao.queryLineageSourcesByTaskType(DependentLogicTaskChannelFactory.NAME))
                .thenReturn(Arrays.asList(
                        lineageSource(100L, 4, 11L, 1, 300L, 301L, 302L),
                        lineageSource(200L, 5, 11L, 2, 400L, 401L, 402L)));

        migrateLineageService.migrateLineageOnce();

        verify(workflowTaskLineageDao).batchInsert(lineageCaptor.capture());
        assertThat(lineageCaptor.getValue())
                .extracting(WorkflowTaskLineage::getWorkflowDefinitionCode,
                        WorkflowTaskLineage::getWorkflowDefinitionVersion,
                        WorkflowTaskLineage::getTaskDefinitionCode,
                        WorkflowTaskLineage::getTaskDefinitionVersion,
                        WorkflowTaskLineage::getDeptProjectCode,
                        WorkflowTaskLineage::getDeptWorkflowDefinitionCode,
                        WorkflowTaskLineage::getDeptTaskDefinitionCode)
                .containsExactlyInAnyOrder(
                        tuple(100L, 4, 11L, 1, 300L, 301L, 302L),
                        tuple(200L, 5, 11L, 2, 400L, 401L, 402L));
    }

    private WorkflowTaskLineageSource lineageSource(long workflowCode, int workflowVersion, long taskCode,
                                                    int taskVersion, long upstreamProjectCode,
                                                    long upstreamWorkflowCode, long upstreamTaskCode) {
        WorkflowTaskLineageSource source = new WorkflowTaskLineageSource();
        source.setWorkflowDefinitionCode(workflowCode);
        source.setWorkflowDefinitionVersion(workflowVersion);
        source.setTaskDefinitionCode(taskCode);
        source.setTaskDefinitionVersion(taskVersion);
        source.setTaskParams(String.format(
                "{\"dependence\":{\"dependTaskList\":[{\"dependItemList\":["
                        + "{\"projectCode\":%d,\"definitionCode\":%d,\"depTaskCode\":%d}]}]}}",
                upstreamProjectCode, upstreamWorkflowCode, upstreamTaskCode));
        return source;
    }
}
