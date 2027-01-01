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

package org.apache.dolphinscheduler.api.service;

import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkerGroup;
import org.apache.dolphinscheduler.dao.entity.WorkerGroupPageDetail;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface WorkerGroupService {

    /**
     * Create or update a worker group
     *
     * @param loginUser login user
     * @param id worker group id
     * @param name worker group name
     * @param addrList addr list
     * @param description   description
     * @return create or update result code
     */
    WorkerGroup saveWorkerGroup(User loginUser, int id, String name, String addrList, String description);

    /**
     * Query worker group paging
     *
     * @param loginUser login user
     * @param pageNo page number
     * @param searchVal search value
     * @param pageSize page size
     * @return worker group list page
     */
    PageInfo<WorkerGroupPageDetail> queryAllGroupPaging(User loginUser, Integer pageNo, Integer pageSize,
                                                        String searchVal);

    /**
     * Query all worker group
     *
     * @param loginUser login user
     * @return distinct worker group names available to the user
     */
    List<String> queryAllGroup(User loginUser);

    /**
     * Query persisted worker-group memberships visible to the user without fetching Worker metadata.
     *
     * @param loginUser login user
     * @return persisted worker groups and their configured addresses
     */
    List<WorkerGroupPageDetail> queryWorkerGroupMemberships(User loginUser);

    /**
     * Delete worker group by id
     * @param loginUser login user
     * @param id worker group id
     */
    void deleteWorkerGroupById(User loginUser, Integer id);

    /**
     * Query all worker address list
     *
     * @return all worker address set
     */
    Set<String> getWorkerAddressList(User loginUser);

    /**
     * Query worker group by workflow definition codes
     * @param workflowDefinitionCodeList workflowDefinitionCodeList
     * @return worker group map
     */
    Map<Long, String> queryWorkerGroupByWorkflowDefinitionCodes(List<Long> workflowDefinitionCodeList);

    List<WorkerGroupPageDetail> getConfigWorkerGroupPageDetail();

}
