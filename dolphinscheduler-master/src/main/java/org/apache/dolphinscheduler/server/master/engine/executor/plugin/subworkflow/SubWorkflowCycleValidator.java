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

package org.apache.dolphinscheduler.server.master.engine.executor.plugin.subworkflow;

import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstanceRelation;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceMapDao;
import org.apache.dolphinscheduler.server.master.exception.MasterTaskExecuteException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

@Component
public class SubWorkflowCycleValidator {

    private final WorkflowInstanceDao workflowInstanceDao;

    private final WorkflowInstanceMapDao workflowInstanceMapDao;

    public SubWorkflowCycleValidator(final WorkflowInstanceDao workflowInstanceDao,
                                     final WorkflowInstanceMapDao workflowInstanceMapDao) {
        this.workflowInstanceDao = workflowInstanceDao;
        this.workflowInstanceMapDao = workflowInstanceMapDao;
    }

    public void validate(final WorkflowInstance workflowInstance,
                         final long targetWorkflowDefinitionCode) throws MasterTaskExecuteException {
        final List<Long> workflowChain = new ArrayList<>();
        final Set<Integer> visitedInstanceIds = new HashSet<>();
        WorkflowInstance current = workflowInstance;
        while (current != null) {
            if (!visitedInstanceIds.add(current.getId())) {
                throw new MasterTaskExecuteException(
                        "Cyclic workflow instance relation detected while starting sub workflow: "
                                + current.getId());
            }
            workflowChain.add(current.getWorkflowDefinitionCode());
            if (Objects.equals(current.getWorkflowDefinitionCode(), targetWorkflowDefinitionCode)) {
                final List<Long> cyclePath = new ArrayList<>(workflowChain);
                Collections.reverse(cyclePath);
                cyclePath.add(targetWorkflowDefinitionCode);
                throw new MasterTaskExecuteException("Cyclic sub workflow dependency detected: "
                        + cyclePath.stream().map(String::valueOf).collect(Collectors.joining(" -> ")));
            }
            final WorkflowInstanceRelation relation =
                    workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(current.getId());
            if (relation == null) {
                return;
            }
            current = workflowInstanceDao.queryById(relation.getParentWorkflowInstanceId());
        }
    }
}
