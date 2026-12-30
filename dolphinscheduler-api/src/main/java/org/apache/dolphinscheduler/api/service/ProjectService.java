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

import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.List;

public interface ProjectService {

    /**
     * create project
     *
     * @param loginUser login user
     * @param name project name
     * @param desc description
     * @return returns an error if it exists
     */
    Result createProject(User loginUser, String name, String desc);

    /**
     * query project details by code
     *
     * @param loginUser login user
     * @param projectCode project code
     * @return project details
     * @throws ServiceException if the project does not exist or the user lacks view permission
     */
    Project queryByCode(User loginUser, long projectCode);

    /**
     * query project details by name
     *
     * @param loginUser login user
     * @param projectName project name
     * @return project (throws {@link ServiceException} on not-found or no-perm)
     */
    Project queryByName(User loginUser, String projectName);

    void checkProjectPermission(User loginUser, Project project, ProjectPermission permission);

    void checkProjectPermission(User loginUser, long projectCode, ProjectPermission permission);

    /**
     * admin can view all projects
     *
     * @param loginUser login user
     * @param searchVal search value
     * @param pageSize page size
     * @param pageNo page number
     * @return page of projects visible to the login user
     */
    PageInfo<Project> queryProjectListPaging(User loginUser, Integer pageSize, Integer pageNo, String searchVal);

    /**
     * admin can view all projects
     *
     * @param userId user id
     * @param loginUser login user
     * @param searchVal search value
     * @param pageSize page size
     * @param pageNo page number
     * @return page of projects with the target user's authorization level
     */
    PageInfo<Project> queryProjectWithAuthorizedLevelListPaging(Integer userId, User loginUser, Integer pageSize,
                                                                Integer pageNo,
                                                                String searchVal);

    /**
     * delete project by code
     *
     * @param loginUser login user
     * @param projectCode project code
     * @return delete result code
     */
    Result deleteProject(User loginUser, Long projectCode);

    /**
     * updateWorkflowInstance project
     *
     * @param loginUser login user
     * @param projectCode project code
     * @param projectName project name
     * @param desc description
     * @return update result code
     */
    Result update(User loginUser, Long projectCode, String projectName, String desc);

    /**
     * query unauthorized project
     *
     * @param loginUser login user
     * @param userId user id
     * @return projects without an explicit VIEW or ADMIN grant for the target user
     */
    List<Project> queryUnauthorizedProject(User loginUser, Integer userId);

    /**
     * query authorized project
     *
     * @param loginUser login user
     * @param userId user id
     * @return projects with an explicit VIEW or ADMIN grant for the target user
     */
    List<Project> queryAuthorizedProject(User loginUser, Integer userId);

    /**
     * query all project with authorized level
     * @param loginUser login user
     * @return project list
     */
    List<Project> queryProjectWithAuthorizedLevel(User loginUser, Integer userId);

    /**
     * query authorized user
     *
     * @param loginUser     login user
     * @param projectCode   project code
     * @return users with at least one explicit permission in the project
     * @throws ServiceException if the project does not exist or the login user lacks view permission
     */
    List<User> queryAuthorizedUser(User loginUser, Long projectCode);

    /**
     * query authorized project list created by the login user
     *
     * @param loginUser login user
     * @return projects which the user have permission to see, Except for items created by this user
     */
    List<Project> queryProjectCreatedByUser(User loginUser);

    /**
     * query all projects visible to the login user
     * @param loginUser login user
     * @return project list
     */
    List<Project> queryAllProjectList(User loginUser);

    /**
     * query authorized and user create project list by user id
     * @param loginUser login user
     * @return project list
     */
    List<Project> queryProjectCreatedAndAuthorizedByUser(User loginUser);

    /**
     * query the projects visible to the login user for dependent nodes
     * @return project list
     */
    List<Project> queryAllProjectListForDependent(User loginUser);

    List<Long> getAuthorizedProjectCodes(User loginUser);
}
