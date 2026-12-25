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

import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.dao.entity.ProjectUserPermission;

import org.apache.ibatis.annotations.Param;

import java.util.Collection;
import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;

public interface ProjectUserPermissionMapper extends BaseMapper<ProjectUserPermission> {

    List<ProjectUserPermission> queryByProjectsAndUser(@Param("projectCodes") Collection<Long> projectCodes,
                                                       @Param("userId") int userId);

    int countPermission(@Param("projectCode") long projectCode, @Param("userId") int userId,
                        @Param("permission") ProjectPermission permission);

    List<ProjectUserPermission> queryByProjectAndUser(@Param("projectCode") long projectCode,
                                                      @Param("userId") int userId,
                                                      @Param("forUpdate") boolean forUpdate);

    void revokeAllPermissions(@Param("projectCode") long projectCode, @Param("userId") int userId);

    void revokeAllPermissionsByUserId(@Param("userId") int userId);

    void revokePermission(@Param("projectCode") long projectCode, @Param("userId") int userId,
                          @Param("permission") ProjectPermission permission);
}
