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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstanceRelation;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceMapDao;
import org.apache.dolphinscheduler.server.master.exception.MasterTaskExecuteException;

import org.junit.jupiter.api.Test;

class SubWorkflowCycleValidatorTest {

    private final WorkflowInstanceDao workflowInstanceDao = mock(WorkflowInstanceDao.class);

    private final WorkflowInstanceMapDao workflowInstanceMapDao = mock(WorkflowInstanceMapDao.class);

    private final SubWorkflowCycleValidator validator =
            new SubWorkflowCycleValidator(workflowInstanceDao, workflowInstanceMapDao);

    @Test
    void rejectsDirectSelfCycle() {
        WorkflowInstance current = instance(1, 42L);

        MasterTaskExecuteException exception = assertThrows(MasterTaskExecuteException.class,
                () -> validator.validate(current, 42L, 1));

        assertTrue(exception.getMessage().contains("42 -> 42"));
        verify(workflowInstanceMapDao, never()).queryWorkflowMapBySubWorkflowId(1);
    }

    @Test
    void rejectsCycleInAncestorChain() {
        WorkflowInstance current = instance(3, 44L);
        WorkflowInstance parent = instance(2, 43L);
        WorkflowInstance root = instance(1, 42L);
        when(workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(3))
                .thenReturn(relation(2, 3));
        when(workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(2))
                .thenReturn(relation(1, 2));
        when(workflowInstanceDao.queryById(2)).thenReturn(parent);
        when(workflowInstanceDao.queryById(1)).thenReturn(root);

        MasterTaskExecuteException exception = assertThrows(MasterTaskExecuteException.class,
                () -> validator.validate(current, 42L, 1));

        assertTrue(exception.getMessage().contains("42 -> 43 -> 44 -> 42"));
        verify(workflowInstanceMapDao, never()).queryWorkflowMapBySubWorkflowId(1);
    }

    @Test
    void allowsSubWorkflowOutsideAncestorChain() {
        WorkflowInstance current = instance(2, 43L);
        WorkflowInstance root = instance(1, 42L);
        when(workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(2))
                .thenReturn(relation(1, 2));
        when(workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(1)).thenReturn(null);
        when(workflowInstanceDao.queryById(1)).thenReturn(root);

        assertDoesNotThrow(() -> validator.validate(current, 44L, 1));

        verify(workflowInstanceMapDao).queryWorkflowMapBySubWorkflowId(2);
        verify(workflowInstanceDao).queryById(1);
    }

    @Test
    void allowsHistoricalRerunPathWhenTargetVersionDiffersFromAncestorVersion() {
        WorkflowInstance current = instance(2, 43L, 2);
        WorkflowInstance root = instance(1, 42L, 1);
        when(workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(2))
                .thenReturn(relation(1, 2));
        when(workflowInstanceDao.queryById(1)).thenReturn(root);

        assertDoesNotThrow(() -> validator.validate(current, 42L, 2));

        verify(workflowInstanceDao).queryById(1);
    }

    @Test
    void rejectsCycleToAncestorWithMatchingDefinitionAndVersion() {
        WorkflowInstance current = instance(2, 43L, 2);
        WorkflowInstance root = instance(1, 42L, 1);
        when(workflowInstanceMapDao.queryWorkflowMapBySubWorkflowId(2))
                .thenReturn(relation(1, 2));
        when(workflowInstanceDao.queryById(1)).thenReturn(root);

        MasterTaskExecuteException exception = assertThrows(MasterTaskExecuteException.class,
                () -> validator.validate(current, 42L, 1));

        assertTrue(exception.getMessage().contains("42 -> 43 -> 42"));
    }

    private WorkflowInstance instance(int id, long workflowDefinitionCode) {
        return instance(id, workflowDefinitionCode, 1);
    }

    private WorkflowInstance instance(int id, long workflowDefinitionCode, int workflowDefinitionVersion) {
        WorkflowInstance workflowInstance = new WorkflowInstance();
        workflowInstance.setId(id);
        workflowInstance.setWorkflowDefinitionCode(workflowDefinitionCode);
        workflowInstance.setWorkflowDefinitionVersion(workflowDefinitionVersion);
        return workflowInstance;
    }

    private WorkflowInstanceRelation relation(int parentId, int subWorkflowId) {
        WorkflowInstanceRelation relation = new WorkflowInstanceRelation();
        relation.setParentWorkflowInstanceId(parentId);
        relation.setWorkflowInstanceId(subWorkflowId);
        return relation;
    }
}
