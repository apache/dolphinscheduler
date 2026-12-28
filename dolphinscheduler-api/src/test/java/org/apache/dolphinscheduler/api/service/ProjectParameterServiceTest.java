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

import static org.apache.dolphinscheduler.api.utils.ServiceTestUtil.getGeneralUser;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.dolphinscheduler.api.AssertionsHelper;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.impl.ProjectParameterServiceImpl;
import org.apache.dolphinscheduler.api.service.impl.ProjectServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.utils.CodeGenerateUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.ProjectParameter;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.mapper.ProjectParameterMapper;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;

import java.text.MessageFormat;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ProjectParameterServiceTest {

    @InjectMocks
    private ProjectParameterServiceImpl projectParameterService;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private ProjectParameterMapper projectParameterMapper;

    @Mock
    private ProjectServiceImpl projectService;

    @Captor
    private ArgumentCaptor<Page<ProjectParameter>> pageCaptor;

    protected final static long projectCode = 1L;

    @Test
    public void testCreateProjectParameter() {
        User loginUser = getGeneralUser();

        // PERMISSION DENIED
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService)
                .checkProjectPermission(any(), Mockito.<Project>any(), Mockito.eq(ProjectPermission.DEVELOP));
        assertThrows(ServiceException.class,
                () -> projectParameterService.createProjectParameter(loginUser, projectCode, "key", "value",
                        DataType.VARCHAR.name()));

        doNothing().when(projectService).checkProjectPermission(any(), Mockito.<Project>any(),
                Mockito.eq(ProjectPermission.DEVELOP));

        // CODE GENERATION ERROR
        try (MockedStatic<CodeGenerateUtils> ignored = Mockito.mockStatic(CodeGenerateUtils.class)) {
            when(CodeGenerateUtils.genCode()).thenThrow(CodeGenerateUtils.CodeGenerateException.class);

            assertThrows(CodeGenerateUtils.CodeGenerateException.class,
                    () -> projectParameterService.createProjectParameter(loginUser, projectCode, "key", "value",
                            DataType.VARCHAR.name()));
        }

        // PROJECT_PARAMETER_ALREADY_EXISTS
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        when(projectParameterMapper.selectOne(Mockito.any())).thenReturn(getProjectParameter());
        Result result = projectParameterService.createProjectParameter(loginUser, projectCode, "key", "value",
                DataType.VARCHAR.name());
        assertEquals(Status.PROJECT_PARAMETER_ALREADY_EXISTS.getCode(), result.getCode());

        // INSERT DATA ERROR
        when(projectParameterMapper.selectOne(Mockito.any())).thenReturn(null);
        when(projectParameterMapper.insert(Mockito.any())).thenReturn(-1);
        result = projectParameterService.createProjectParameter(loginUser, projectCode, "key1", "value",
                DataType.VARCHAR.name());
        assertEquals(Status.CREATE_PROJECT_PARAMETER_ERROR.getCode(), result.getCode());

        // SUCCESS
        when(projectParameterMapper.insert(Mockito.any())).thenReturn(1);
        result = projectParameterService.createProjectParameter(loginUser, projectCode, "key1", "value",
                DataType.VARCHAR.name());
        assertEquals(Status.SUCCESS.getCode(), result.getCode());

        ProjectParameter projectParameter = (ProjectParameter) result.getData();
        assertEquals(loginUser.getId(), projectParameter.getOperator());
    }

    @Test
    public void testUpdateProjectParameter() {
        User loginUser = getGeneralUser();

        // NO PERMISSION
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService)
                .checkProjectPermission(any(), Mockito.<Project>any(), Mockito.eq(ProjectPermission.DEVELOP));
        assertThrows(ServiceException.class,
                () -> projectParameterService.updateProjectParameter(loginUser, projectCode, 1, "key", "value",
                        DataType.VARCHAR.name()));

        // PROJECT_PARAMETER_NOT_EXISTS
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        doNothing().when(projectService).checkProjectPermission(any(), Mockito.<Project>any(),
                Mockito.eq(ProjectPermission.DEVELOP));
        when(projectParameterMapper.queryByCode(Mockito.anyLong())).thenReturn(null);
        Result result = projectParameterService.updateProjectParameter(loginUser, projectCode, 1, "key", "value",
                DataType.VARCHAR.name());
        assertEquals(Status.PROJECT_PARAMETER_NOT_EXISTS.getCode(), result.getCode());

        // PROJECT_PARAMETER_ALREADY_EXISTS
        when(projectParameterMapper.queryByCode(Mockito.anyLong())).thenReturn(getProjectParameter());
        when(projectParameterMapper.selectOne(Mockito.any())).thenReturn(getProjectParameter());
        result = projectParameterService.updateProjectParameter(loginUser, projectCode, 1, "key", "value",
                DataType.VARCHAR.name());
        assertEquals(Status.PROJECT_PARAMETER_ALREADY_EXISTS.getCode(), result.getCode());

        // PROJECT_UPDATE_ERROR
        when(projectParameterMapper.selectOne(Mockito.any())).thenReturn(null);
        when(projectParameterMapper.updateById(Mockito.any())).thenReturn(-1);
        result = projectParameterService.updateProjectParameter(loginUser, projectCode, 1, "key1", "value",
                DataType.VARCHAR.name());
        assertEquals(Status.UPDATE_PROJECT_PARAMETER_ERROR.getCode(), result.getCode());

        // SUCCESS
        when(projectParameterMapper.updateById(Mockito.any())).thenReturn(1);
        result = projectParameterService.updateProjectParameter(loginUser, projectCode, 1, "key1", "value",
                DataType.LONG.name());
        assertEquals(Status.SUCCESS.getCode(), result.getCode());
        ProjectParameter projectParameter = (ProjectParameter) result.getData();
        assertNotNull(projectParameter.getOperator());
        assertNotNull(projectParameter.getUpdateTime());
        assertEquals(DataType.LONG.name(), projectParameter.getParamDataType());
    }

    @Test
    public void testDeleteProjectParametersByCode() {
        User loginUser = getGeneralUser();

        // NO PERMISSION
        doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM))
                .when(projectService)
                .checkProjectPermission(any(), Mockito.<Project>any(), Mockito.eq(ProjectPermission.DEVELOP));
        assertThrows(ServiceException.class,
                () -> projectParameterService.deleteProjectParametersByCode(loginUser, projectCode, 1));

        // PROJECT_PARAMETER_NOT_EXISTS
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        doNothing().when(projectService).checkProjectPermission(any(), Mockito.<Project>any(),
                Mockito.eq(ProjectPermission.DEVELOP));
        when(projectParameterMapper.queryByCode(Mockito.anyLong())).thenReturn(null);
        Result result = projectParameterService.deleteProjectParametersByCode(loginUser, projectCode, 1);
        assertEquals(Status.PROJECT_PARAMETER_NOT_EXISTS.getCode(), result.getCode());

        // DATABASE OPERATION ERROR
        when(projectParameterMapper.queryByCode(Mockito.anyLong())).thenReturn(getProjectParameter());
        when(projectParameterMapper.deleteById(Mockito.anyInt())).thenReturn(-1);
        result = projectParameterService.deleteProjectParametersByCode(loginUser, projectCode, 1);
        assertEquals(Status.DELETE_PROJECT_PARAMETER_ERROR.getCode(), result.getCode());

        // SUCCESS
        when(projectParameterMapper.deleteById(Mockito.anyInt())).thenReturn(1);
        result = projectParameterService.deleteProjectParametersByCode(loginUser, projectCode, 1);
        assertEquals(Status.SUCCESS.getCode(), result.getCode());
    }

    @Test
    public void testQueryProjectParameterByCode() {
        User loginUser = getGeneralUser();
        Project project = getProject(projectCode);
        ProjectParameter projectParameter = getProjectParameter();
        long code = projectParameter.getCode();
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        when(projectParameterMapper.queryByCode(code)).thenReturn(projectParameter);

        assertSame(projectParameter, projectParameterService.queryProjectParameterByCode(loginUser, projectCode, code));
        verify(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
    }

    @Test
    public void testQueryProjectParameterByCodeWhenMissing() {
        User loginUser = getGeneralUser();
        long code = 2345L;
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        when(projectParameterMapper.queryByCode(code)).thenReturn(null);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> projectParameterService.queryProjectParameterByCode(loginUser, projectCode, code));
        assertEquals(Status.PROJECT_PARAMETER_NOT_EXISTS.getCode(), exception.getCode());
        assertEquals(MessageFormat.format(Status.PROJECT_PARAMETER_NOT_EXISTS.getMsg(), String.valueOf(code)),
                exception.getMessage());
    }

    @Test
    public void testQueryProjectParameterByCodeFromAnotherProject() {
        User loginUser = getGeneralUser();
        ProjectParameter projectParameter = getProjectParameter();
        projectParameter.setProjectCode(projectCode + 1);
        projectParameter.setCode(2345L);
        long code = projectParameter.getCode();
        when(projectDao.queryByCode(projectCode)).thenReturn(getProject(projectCode));
        when(projectParameterMapper.queryByCode(code)).thenReturn(projectParameter);

        ServiceException exception = assertThrows(ServiceException.class,
                () -> projectParameterService.queryProjectParameterByCode(loginUser, projectCode, code));
        assertEquals(Status.PROJECT_PARAMETER_NOT_EXISTS.getCode(), exception.getCode());
        assertEquals(MessageFormat.format(Status.PROJECT_PARAMETER_NOT_EXISTS.getMsg(), String.valueOf(code)),
                exception.getMessage());
    }

    @Test
    public void testQueryProjectParameterByCodeWithoutViewPermission() {
        User loginUser = getGeneralUser();
        Project project = getProject(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);

        AssertionsHelper.assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> projectParameterService.queryProjectParameterByCode(loginUser, projectCode, 1));
        verifyNoInteractions(projectParameterMapper);
    }

    @Test
    public void testQueryProjectParameterListPaging() {
        User loginUser = getGeneralUser();
        Project project = getProject(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);

        int pageSize = 10;
        int pageNo = 2;
        String searchVal = "key";
        String dataType = DataType.VARCHAR.name();
        ProjectParameter projectParameter = getProjectParameter();
        Page<ProjectParameter> page = new Page<>(pageNo, pageSize, 21);
        page.setRecords(Collections.singletonList(projectParameter));
        when(projectParameterMapper.queryProjectParameterListPaging(any(), eq(projectCode), isNull(), eq(searchVal),
                eq(dataType))).thenReturn(page);

        PageInfo<ProjectParameter> pageInfo = projectParameterService.queryProjectParameterListPaging(loginUser,
                projectCode, pageSize, pageNo, searchVal, dataType);

        assertEquals(21, pageInfo.getTotal());
        assertEquals(Collections.singletonList(projectParameter), pageInfo.getTotalList());
        assertEquals(pageNo, pageInfo.getCurrentPage());
        assertEquals(pageSize, pageInfo.getPageSize());
        assertEquals(10, pageInfo.getPageNo());
        assertEquals(3, pageInfo.getTotalPage());
        verify(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);
        verify(projectParameterMapper).queryProjectParameterListPaging(pageCaptor.capture(), eq(projectCode), isNull(),
                eq(searchVal), eq(dataType));
        assertEquals(pageNo, pageCaptor.getValue().getCurrent());
        assertEquals(pageSize, pageCaptor.getValue().getSize());
    }

    @Test
    public void testQueryProjectParameterListPagingWithoutViewPermission() {
        User loginUser = getGeneralUser();
        Project project = getProject(projectCode);
        when(projectDao.queryByCode(projectCode)).thenReturn(project);
        doThrow(new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM))
                .when(projectService).checkProjectPermission(loginUser, project, ProjectPermission.VIEW);

        AssertionsHelper.assertThrowsServiceException(Status.USER_NO_OPERATION_PROJECT_PERM,
                () -> projectParameterService.queryProjectParameterListPaging(loginUser, projectCode, 10, 1, null,
                        null));
        verifyNoInteractions(projectParameterMapper);
    }

    @Test
    public void testBatchDeleteProjectParametersByCodes() {
        User loginUser = getGeneralUser();

        Result result = projectParameterService.batchDeleteProjectParametersByCodes(loginUser, projectCode, "");
        assertEquals(Status.PROJECT_PARAMETER_CODE_EMPTY.getCode(), result.getCode());

        when(projectParameterMapper.queryByCodes(any())).thenReturn(Collections.singletonList(getProjectParameter()));

        AssertionsHelper.assertThrowsServiceException(Status.PROJECT_PARAMETER_NOT_EXISTS,
                () -> projectParameterService.batchDeleteProjectParametersByCodes(loginUser, projectCode, "1,2"));

        projectParameterService.batchDeleteProjectParametersByCodes(loginUser, projectCode, "1");
    }

    private Project getProject(long projectCode) {
        Project project = new Project();
        project.setCode(projectCode);
        project.setId(1);
        project.setName("test");
        project.setUserId(1);
        return project;
    }

    private ProjectParameter getProjectParameter() {
        ProjectParameter projectParameter = new ProjectParameter();
        projectParameter.setId(1);
        projectParameter.setCode(1);
        projectParameter.setProjectCode(1);
        projectParameter.setParamName("key");
        projectParameter.setParamValue("value");
        return projectParameter;
    }
}
