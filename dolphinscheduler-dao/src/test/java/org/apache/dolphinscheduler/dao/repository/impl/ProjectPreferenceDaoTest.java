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

package org.apache.dolphinscheduler.dao.repository.impl;

import org.apache.dolphinscheduler.dao.BaseDaoTest;
import org.apache.dolphinscheduler.dao.entity.ProjectPreference;
import org.apache.dolphinscheduler.dao.repository.ProjectPreferenceDao;

import java.util.Date;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ProjectPreferenceDaoTest extends BaseDaoTest {

    @Autowired
    private ProjectPreferenceDao projectPreferenceDao;

    @Test
    void queryByProjectCodeOnlyReturnsTheRequestedProjectPreference() {
        projectPreferenceDao.insert(ProjectPreference.builder()
                .code(11L)
                .projectCode(101L)
                .preferences("first")
                .createTime(new Date())
                .build());
        projectPreferenceDao.insert(ProjectPreference.builder()
                .code(22L)
                .projectCode(202L)
                .preferences("second")
                .createTime(new Date())
                .build());

        ProjectPreference preference = projectPreferenceDao.queryByProjectCode(202L);
        Assertions.assertEquals(22L, preference.getCode());
        Assertions.assertEquals("second", preference.getPreferences());
        Assertions.assertNull(projectPreferenceDao.queryByProjectCode(303L));
    }
}
