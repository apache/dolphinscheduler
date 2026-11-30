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

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.WorkflowTaskLineage;
import org.apache.dolphinscheduler.dao.model.WorkflowTaskLineageSource;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskLineageDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowTaskRelationDao;
import org.apache.dolphinscheduler.plugin.task.api.model.DependentItem;
import org.apache.dolphinscheduler.plugin.task.api.model.DependentTaskModel;
import org.apache.dolphinscheduler.plugin.task.api.parameters.DependentParameters;
import org.apache.dolphinscheduler.plugin.task.api.task.DependentLogicTaskChannelFactory;

import org.apache.commons.collections.CollectionUtils;

import java.util.ArrayList;
import java.util.List;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class MigrateLineageService {

    @Autowired
    private WorkflowTaskLineageDao workflowTaskLineageDao;

    @Autowired
    private WorkflowTaskRelationDao workflowTaskRelationDao;

    public void migrateLineageOnce() {
        try {
            List<WorkflowTaskLineage> workflowTaskLineageList = getAllProcessLineages();
            int insertResult = workflowTaskLineageDao.batchInsert(workflowTaskLineageList);
            if (insertResult > 0) {
                log.info("Migrate lineage successfully, insert count: {}", insertResult);
            } else {
                log.info("No lineage to migrate.");
            }
        } catch (Exception e) {
            log.error("Failed to migrate lineage:", e);
        }
    }

    private List<WorkflowTaskLineage> getAllProcessLineages() {
        List<WorkflowTaskLineageSource> lineageSources =
                workflowTaskRelationDao.queryLineageSourcesByTaskType(DependentLogicTaskChannelFactory.NAME);
        List<WorkflowTaskLineage> workflowTaskLineageList = new ArrayList<>();

        for (WorkflowTaskLineageSource source : lineageSources) {
            appendTaskLineages(source, workflowTaskLineageList);
        }
        return workflowTaskLineageList;
    }

    private void appendTaskLineages(WorkflowTaskLineageSource source,
                                    List<WorkflowTaskLineage> taskLineageList) {
        DependentParameters dependentParameters =
                JSONUtils.parseObject(source.getTaskParams(), DependentParameters.class);
        if (dependentParameters != null) {
            List<DependentTaskModel> dependTaskList =
                    dependentParameters.getDependence().getDependTaskList();
            if (!CollectionUtils.isEmpty(dependTaskList)) {
                for (DependentTaskModel taskModel : dependTaskList) {
                    List<DependentItem> dependItemList = taskModel.getDependItemList();
                    for (DependentItem dependentItem : dependItemList) {
                        WorkflowTaskLineage workflowTaskLineage = new WorkflowTaskLineage();
                        workflowTaskLineage.setWorkflowDefinitionCode(source.getWorkflowDefinitionCode());
                        workflowTaskLineage.setWorkflowDefinitionVersion(source.getWorkflowDefinitionVersion());
                        workflowTaskLineage.setTaskDefinitionCode(source.getTaskDefinitionCode());
                        workflowTaskLineage.setTaskDefinitionVersion(source.getTaskDefinitionVersion());
                        workflowTaskLineage.setDeptProjectCode(dependentItem.getProjectCode());
                        workflowTaskLineage.setDeptWorkflowDefinitionCode(dependentItem.getDefinitionCode());
                        workflowTaskLineage.setDeptTaskDefinitionCode(dependentItem.getDepTaskCode());
                        taskLineageList.add(workflowTaskLineage);
                    }
                }
            }
        }
    }

}
