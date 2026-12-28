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

import org.apache.dolphinscheduler.api.dto.EnvironmentDto;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.dao.entity.Environment;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.List;

public interface EnvironmentService {

    /**
     * create environment
     *
     * @param loginUser login user
     * @param name environment name
     * @param config environment config
     * @param desc environment desc
     * @param workerGroups worker groups
     */
    Long createEnvironment(User loginUser, String name, String config, String desc, String workerGroups);

    /**
     * query environment
     *
     * @param name environment name
     */
    EnvironmentDto queryEnvironmentByName(String name);

    /**
     * query environment
     *
     * @param code environment code
     */
    EnvironmentDto queryEnvironmentByCode(User loginUser, Long code, Long projectCode);

    /**
     * delete environment
     *
     * @param loginUser login user
     * @param code environment code
     */
    void deleteEnvironmentByCode(User loginUser, Long code);

    /**
     * update environment
     *
     * @param loginUser login user
     * @param code environment code
     * @param name environment name
     * @param config environment config
     * @param desc environment desc
     * @param workerGroups worker groups
     */
    Environment updateEnvironmentByCode(User loginUser, Long code, String name, String config, String desc,
                                        String workerGroups);

    /**
     * query environment paging
     *
     * @param pageNo page number
     * @param searchVal search value
     * @param pageSize page size
     * @return environment list page
     */
    PageInfo<EnvironmentDto> queryEnvironmentListPaging(User loginUser, Integer pageNo, Integer pageSize,
                                                        String searchVal);

    /**
     * query all environment
     *
     * @param loginUser
     */
    List<EnvironmentDto> queryAllEnvironmentList(User loginUser);

    List<EnvironmentDto> queryAllEnvironmentList(User loginUser, Long projectCode);

    /**
     * verify environment name
     *
     * @param environmentName environment name
     */
    void verifyEnvironment(User loginUser, String environmentName);

}
