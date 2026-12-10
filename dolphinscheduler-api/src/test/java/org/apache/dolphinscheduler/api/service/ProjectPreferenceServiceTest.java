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

import org.apache.dolphinscheduler.api.AssertionsHelper;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.impl.ProjectPreferenceServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.ProjectPreference;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.mapper.ProjectPreferenceMapper;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;

import org.apache.ibatis.builder.MapperBuilderAssistant;

import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ProjectPreferenceServiceTest {

    @InjectMocks
    private ProjectPreferenceServiceImpl projectPreferenceService;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private ProjectPreferenceMapper projectPreferenceMapper;

    @Mock
    private ProjectServiceImpl projectService;

    @Captor
    private ArgumentCaptor<LambdaQueryWrapper<ProjectPreference>> preferenceQueryCaptor;

    protected final static long projectCode = 1L;

    @BeforeAll
    static void initializeProjectPreferenceTableInfo() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""),
                ProjectPreference.class);
    }

    @Test
    public void testUpdateProjectPreference() {
        User loginUser = getGeneralUser();

        // no permission
        Mockito.doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService)
                .checkProjectPermission(Mockito.any(), Mockito.<Project>any(), Mockito.eq(ProjectPermission.DEVELOP));
        Assertions.assertThrows(ServiceException.class,
                () -> projectPreferenceService.updateProjectPreference(loginUser, projectCode, "value"));

        // when preference exists in project
        Mockito.when(projectPreferenceMapper.selectOne(Mockito.any())).thenReturn(null);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));

        // success
        Mockito.doNothing().when(projectService).checkProjectPermission(Mockito.any(), Mockito.<Project>any(),
                Mockito.eq(ProjectPermission.DEVELOP));

        Mockito.when(projectPreferenceMapper.insert(Mockito.any())).thenReturn(1);

        Result result = projectPreferenceService.updateProjectPreference(loginUser, projectCode, "value");
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());

        // database operatation fail
        Mockito.when(projectPreferenceMapper.insert(Mockito.any())).thenReturn(-1);
        result = projectPreferenceService.updateProjectPreference(loginUser, projectCode, "value");
        Assertions.assertEquals(Status.CREATE_PROJECT_PREFERENCE_ERROR.getCode(), result.getCode());

        // when preference exists in project
        Mockito.when(projectPreferenceMapper.selectOne(Mockito.any())).thenReturn(getProjectPreference());

        // success
        Mockito.when(projectPreferenceMapper.updateById(Mockito.any())).thenReturn(1);
        result = projectPreferenceService.updateProjectPreference(loginUser, projectCode, "value");
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());

        // database operation fail
        Mockito.when(projectPreferenceMapper.updateById(Mockito.any())).thenReturn(-1);
        result = projectPreferenceService.updateProjectPreference(loginUser, projectCode, "value");
        Assertions.assertEquals(Status.UPDATE_PROJECT_PREFERENCE_ERROR.getCode(), result.getCode());
    }

    @Test
    public void testQueryProjectPreferenceByProjectCode() {
        User loginUser = getGeneralUser();
        Project project = getProject(projectCode);
        ProjectPreference projectPreference = getProjectPreference();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(projectPreferenceMapper.selectOne(Mockito.any())).thenReturn(projectPreference);

        Assertions.assertSame(projectPreference,
                projectPreferenceService.queryProjectPreferenceByProjectCode(loginUser, projectCode));
        Mockito.verify(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        verifyPreferenceQuery(projectCode);
    }

    @Test
    public void testQueryProjectPreferenceByProjectCodeWhenUnconfigured() {
        User loginUser = getGeneralUser();
        long unconfiguredProjectCode = 2L;
        Mockito.when(projectDao.queryByCode(unconfiguredProjectCode)).thenReturn(getProject(unconfiguredProjectCode));

        Assertions.assertNull(
                projectPreferenceService.queryProjectPreferenceByProjectCode(loginUser, unconfiguredProjectCode));
        verifyPreferenceQuery(unconfiguredProjectCode);
    }

    @Test
    public void testQueryProjectPreferenceByProjectCodeWithoutViewPermission() {
        User loginUser = getGeneralUser();
        Project project = getProject(projectCode);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);

        AssertionsHelper.assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> projectPreferenceService.queryProjectPreferenceByProjectCode(loginUser, projectCode));
        Mockito.verifyNoInteractions(projectPreferenceMapper);
    }

    @Test
    public void testEnableProjectPreference() {
        User loginUser = getGeneralUser();

        // no permission
        Mockito.doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService)
                .checkProjectPermission(Mockito.any(), Mockito.<Project>any(), Mockito.eq(ProjectPermission.DEVELOP));
        Assertions.assertThrows(ServiceException.class,
                () -> projectPreferenceService.enableProjectPreference(loginUser, projectCode, 1));

        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        Mockito.doNothing().when(projectService).checkProjectPermission(Mockito.any(), Mockito.<Project>any(),
                Mockito.eq(ProjectPermission.DEVELOP));

        // success
        Mockito.when(projectPreferenceMapper.selectOne(Mockito.any())).thenReturn(getProjectPreference());
        Mockito.when(projectPreferenceMapper.updateById(Mockito.any())).thenReturn(1);
        Result result = projectPreferenceService.enableProjectPreference(loginUser, projectCode, 2);
        Assertions.assertEquals(Status.SUCCESS.getCode(), result.getCode());

        // db operation fail
        Mockito.when(projectPreferenceMapper.selectOne(Mockito.any())).thenReturn(getProjectPreference());
        Mockito.when(projectPreferenceMapper.updateById(Mockito.any())).thenReturn(-1);
        result = projectPreferenceService.enableProjectPreference(loginUser, projectCode, 2);
        Assertions.assertEquals(Status.UPDATE_PROJECT_PREFERENCE_STATE_ERROR.getCode(), result.getCode());
    }

    private void verifyPreferenceQuery(long expectedProjectCode) {
        Mockito.verify(projectPreferenceMapper).selectOne(preferenceQueryCaptor.capture());
        LambdaQueryWrapper<ProjectPreference> query = preferenceQueryCaptor.getValue();
        String sql = query.getSqlSegment();
        Map<String, Object> bindings = query.getParamNameValuePairs();

        Assertions.assertEquals(1, bindings.size());
        Map.Entry<String, Object> binding = bindings.entrySet().iterator().next();
        Assertions.assertEquals("(project_code = #{ew.paramNameValuePairs." + binding.getKey() + "})", sql);
        Assertions.assertEquals(expectedProjectCode, binding.getValue());
    }

    private User getGeneralUser() {
        User loginUser = new User();
        loginUser.setUserType(UserType.GENERAL_USER);
        loginUser.setUserName("userName");
        loginUser.setId(1);
        return loginUser;
    }

    private Project getProject(long projectCode) {
        Project project = new Project();
        project.setCode(projectCode);
        project.setId(1);
        project.setName("test");
        project.setUserId(1);
        return project;
    }

    private ProjectPreference getProjectPreference() {
        ProjectPreference projectPreference = new ProjectPreference();
        projectPreference.setId(1);
        projectPreference.setCode(1);
        projectPreference.setProjectCode(projectCode);
        projectPreference.setPreferences("value");
        projectPreference.setState(1);
        return projectPreference;
    }
}
