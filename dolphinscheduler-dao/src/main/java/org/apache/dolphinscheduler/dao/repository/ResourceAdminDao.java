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

package org.apache.dolphinscheduler.dao.repository;

import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.dao.mapper.ResourceAdminMapper;

import java.util.List;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ResourceAdminDao {

    private final ResourceAdminMapper mapper;

    // Serialize changes even when the resource has no administrator rows yet.
    public boolean lockResource(ProjectResourceType type, int id) {
        switch (type) {
            case DATASOURCE:
                return mapper.lockDataSource(id) != null;
            case ALERT_GROUP:
                return mapper.lockAlertGroup(id) != null;
            case TASK_GROUP:
                return mapper.lockTaskGroup(id) != null;
            default:
                return false;
        }
    }

    public boolean lockUser(int userId) {
        return mapper.lockUser(userId) != null;
    }

    public List<Integer> listUserIds(ProjectResourceType type, int id) {
        return mapper.listUserIds(type, id);
    }

    public boolean isAdmin(ProjectResourceType type, int id, int userId) {
        return mapper.countGrant(type, id, userId) > 0;
    }

    public void grant(ProjectResourceType type, int id, int userId) {
        mapper.grant(type, id, userId);
    }

    public boolean revoke(ProjectResourceType type, int id, int userId) {
        return mapper.revoke(type, id, userId) > 0;
    }

    public void revokeByResource(ProjectResourceType type, int id) {
        mapper.revokeByResource(type, id);
    }

    public void revokeByUser(int userId) {
        mapper.revokeByUser(userId);
    }
}
