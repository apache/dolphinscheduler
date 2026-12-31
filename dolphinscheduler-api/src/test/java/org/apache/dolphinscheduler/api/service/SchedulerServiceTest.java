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

import org.apache.dolphinscheduler.api.dto.ScheduleParam;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.TaskResourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskSubWorkflowPermissionChecker;
import org.apache.dolphinscheduler.api.service.impl.SchedulerServiceImpl;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.validator.TenantExistValidator;
import org.apache.dolphinscheduler.api.vo.ScheduleVO;
import org.apache.dolphinscheduler.common.enums.FailureStrategy;
import org.apache.dolphinscheduler.common.enums.Priority;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.ScheduleMissedFirePolicy;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.Schedule;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ScheduleDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.scheduler.api.SchedulerApi;

import java.text.MessageFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class SchedulerServiceTest extends BaseServiceTestTool {

    @InjectMocks
    private SchedulerServiceImpl schedulerService;

    @Mock
    private ScheduleDao scheduleDao;

    @Mock
    private ProjectDao projectDao;

    @Mock
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Mock
    private ProjectService projectService;

    @Mock
    private ExecutorService executorService;

    @Mock
    private TenantExistValidator tenantExistValidator;

    @Mock
    private TaskResourcePermissionChecker taskResourcePermissionChecker;

    @Mock
    private TaskDefinitionLogDao taskDefinitionLogDao;

    @Mock
    private TaskSubWorkflowPermissionChecker taskSubWorkflowPermissionChecker;

    @Mock
    private SchedulerApi schedulerApi;

    protected static User user;
    protected Exception exception;
    private static final String userName = "userName";
    private static final String projectName = "projectName";
    private static final long projectCode = 1L;
    private static final int userId = 1;
    private static final String processDefinitionName = "processDefinitionName";
    private static final long processDefinitionCode = 2L;
    private static final int processDefinitionVersion = 3;
    private static final int scheduleId = 3;
    private static final long environmentCode = 4L;

    @BeforeEach
    public void setUp() {
        user = new User();
        user.setUserName(userName);
        user.setId(userId);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, processDefinitionCode})
    public void testQuerySchedule(long workflowDefinitionCode) {
        Project project = getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        if (workflowDefinitionCode != 0L) {
            Mockito.when(workflowDefinitionDao.queryByCode(workflowDefinitionCode))
                    .thenReturn(Optional.of(getProcessDefinition()));
        }
        Schedule schedule = getSchedule();
        schedule.setCrontab("0 0 6 * * ? *");
        schedule.setStartTime(new Date(0L));
        schedule.setEndTime(new Date(86_400_000L));
        Page<Schedule> schedulePage = new Page<>(2, 10, 11);
        schedulePage.setRecords(Collections.singletonList(schedule));
        Mockito.when(scheduleDao.queryByProjectAndWorkflowDefinitionCodePaging(
                Mockito.argThat(page -> page.getCurrent() == 2 && page.getSize() == 10),
                Mockito.eq(projectCode), Mockito.eq(workflowDefinitionCode), Mockito.eq("test")))
                .thenReturn(schedulePage);

        PageInfo<ScheduleVO> pageInfo =
                schedulerService.querySchedule(user, projectCode, workflowDefinitionCode, "test", 2, 10);

        Mockito.verify(projectService).checkProjectPermission(user, project, ProjectPermission.VIEW);
        if (workflowDefinitionCode == 0L) {
            Mockito.verifyNoInteractions(workflowDefinitionDao);
        }
        Assertions.assertEquals(11, pageInfo.getTotal());
        Assertions.assertEquals(2, pageInfo.getCurrentPage());
        Assertions.assertEquals(10, pageInfo.getPageNo());
        Assertions.assertEquals(10, pageInfo.getPageSize());
        Assertions.assertEquals(1, pageInfo.getTotalList().size());
        ScheduleVO scheduleVO = pageInfo.getTotalList().get(0);
        Assertions.assertEquals(scheduleId, scheduleVO.getId());
        Assertions.assertEquals(processDefinitionCode, scheduleVO.getWorkflowDefinitionCode());
        Assertions.assertEquals("0 0 6 * * ? *", scheduleVO.getCrontab());
    }

    @Test
    public void testQueryScheduleRejectsMissingWorkflowDefinition() {
        long workflowDefinitionCode = 4_294_967_296L;
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject());
        Mockito.when(workflowDefinitionDao.queryByCode(workflowDefinitionCode)).thenReturn(Optional.empty());

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.querySchedule(user, projectCode, workflowDefinitionCode, "", 1, 10));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(), exception.getCode());
        Assertions.assertEquals(MessageFormat.format(Status.WORKFLOW_DEFINITION_NOT_EXIST.getMsg(), "4294967296"),
                exception.getMessage());
        Mockito.verifyNoInteractions(scheduleDao);
    }

    @Test
    public void testQueryScheduleRejectsWorkflowDefinitionFromAnotherProject() {
        long workflowDefinitionCode = 4_294_967_297L;
        WorkflowDefinition workflowDefinition = getProcessDefinition();
        workflowDefinition.setCode(workflowDefinitionCode);
        workflowDefinition.setProjectCode(projectCode + 1);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject());
        Mockito.when(workflowDefinitionDao.queryByCode(workflowDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.querySchedule(user, projectCode, workflowDefinitionCode, "", 1, 10));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(), exception.getCode());
        Assertions.assertEquals(MessageFormat.format(Status.WORKFLOW_DEFINITION_NOT_EXIST.getMsg(), "4294967297"),
                exception.getMessage());
        Mockito.verifyNoInteractions(scheduleDao);
    }

    @Test
    public void testQueryScheduleRejectsUserWithoutViewPermission() {
        Project project = getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        ServiceException permissionDenied =
                new ServiceException(Status.USER_NO_OPERATION_PROJECT_PERM, user.getUserName(), projectCode);
        Mockito.doThrow(permissionDenied)
                .when(projectService).checkProjectPermission(user, project, ProjectPermission.VIEW);

        ServiceException exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.querySchedule(user, projectCode, processDefinitionCode, "", 1, 10));
        Assertions.assertSame(permissionDenied, exception);
        Assertions.assertEquals(Status.USER_NO_OPERATION_PROJECT_PERM.getCode(), exception.getCode());
        Mockito.verifyNoInteractions(workflowDefinitionDao, scheduleDao);
    }

    @Test
    public void testScheduleParamMissedFirePolicyPresence() {
        String scheduleWithoutPolicy = "{\"startTime\":\"2019-12-16 00:00:00\","
                + "\"endTime\":\"2019-12-17 00:00:00\",\"crontab\":\"0 0 6 * * ? *\"}";
        String scheduleWithPolicy = "{\"startTime\":\"2019-12-16 00:00:00\","
                + "\"endTime\":\"2019-12-17 00:00:00\",\"crontab\":\"0 0 6 * * ? *\","
                + "\"missedFirePolicy\":\"SKIP_MISSED\"}";

        ScheduleParam withoutPolicy = JSONUtils.parseObject(scheduleWithoutPolicy, ScheduleParam.class);
        ScheduleParam withPolicy = JSONUtils.parseObject(scheduleWithPolicy, ScheduleParam.class);

        Assertions.assertEquals(ScheduleMissedFirePolicy.FIRE_ALL_MISSED, withoutPolicy.getMissedFirePolicy());
        Assertions.assertFalse(withoutPolicy.isMissedFirePolicySet());
        Assertions.assertEquals(ScheduleMissedFirePolicy.SKIP_MISSED, withPolicy.getMissedFirePolicy());
        Assertions.assertTrue(withPolicy.isMissedFirePolicySet());
    }

    @ParameterizedTest
    @EnumSource(ScheduleMissedFirePolicy.class)
    public void testInsertScheduleWithMissedFirePolicy(ScheduleMissedFirePolicy missedFirePolicy) {
        Project project = this.getProject();
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        Schedule insertedSchedule = new Schedule();
        insertedSchedule.setId(scheduleId);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(null);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));
        Mockito.when(scheduleDao.queryById(Mockito.any())).thenReturn(insertedSchedule);

        Schedule result = schedulerService.insertSchedule(
                user, projectCode, processDefinitionCode, scheduleExpression(missedFirePolicy), WarningType.NONE, 0,
                FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode);

        ArgumentCaptor<Schedule> scheduleCaptor = ArgumentCaptor.forClass(Schedule.class);
        Mockito.verify(scheduleDao).insert(scheduleCaptor.capture());
        Assertions.assertEquals(missedFirePolicy, scheduleCaptor.getValue().getMissedFirePolicy());
        Assertions.assertSame(insertedSchedule, result);
    }

    @Test
    public void testInsertScheduleDefaultsMissedFirePolicy() {
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(null);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(this.getProcessDefinition()));
        Mockito.when(scheduleDao.queryById(Mockito.anyInt())).thenReturn(new Schedule());

        schedulerService.insertSchedule(
                user, projectCode, processDefinitionCode, scheduleExpression(null), WarningType.NONE, 0,
                FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode);

        ArgumentCaptor<Schedule> scheduleCaptor = ArgumentCaptor.forClass(Schedule.class);
        Mockito.verify(scheduleDao).insert(scheduleCaptor.capture());
        Assertions.assertEquals(ScheduleMissedFirePolicy.FIRE_ALL_MISSED,
                scheduleCaptor.getValue().getMissedFirePolicy());
    }

    @Test
    public void testInsertScheduleRejectsExplicitNullMissedFirePolicy() {
        assertInsertScheduleRejectsInvalidMissedFirePolicy("null");
    }

    @Test
    public void testInsertScheduleRejectsUnknownMissedFirePolicy() {
        assertInsertScheduleRejectsInvalidMissedFirePolicy("\"FIRE_ONCE_NWO\"");
    }

    @ParameterizedTest
    @EnumSource(ScheduleMissedFirePolicy.class)
    public void testUpdateScheduleWithMissedFirePolicy(ScheduleMissedFirePolicy missedFirePolicy) {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));

        schedulerService.updateSchedule(
                user, projectCode, scheduleId, scheduleExpression(missedFirePolicy), WarningType.NONE, 0,
                FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode);

        Assertions.assertEquals(missedFirePolicy, schedule.getMissedFirePolicy());
    }

    @Test
    public void testUpdateSchedulePreservesMissedFirePolicyWhenOmitted() {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        schedule.setMissedFirePolicy(ScheduleMissedFirePolicy.SKIP_MISSED);
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));

        schedulerService.updateSchedule(
                user, projectCode, scheduleId, scheduleExpression(null), WarningType.NONE, 0,
                FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode);

        Assertions.assertEquals(ScheduleMissedFirePolicy.SKIP_MISSED, schedule.getMissedFirePolicy());
    }

    @Test
    public void testUpdateScheduleRejectsExplicitNullMissedFirePolicy() {
        assertUpdateScheduleRejectsInvalidMissedFirePolicy("null");
    }

    @Test
    public void testUpdateScheduleRejectsUnknownMissedFirePolicy() {
        assertUpdateScheduleRejectsInvalidMissedFirePolicy("\"FIRE_ONCE_NWO\"");
    }

    private void assertInsertScheduleRejectsInvalidMissedFirePolicy(String missedFirePolicyValue) {
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(null);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(this.getProcessDefinition()));

        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.insertSchedule(
                        user, projectCode, processDefinitionCode,
                        scheduleExpressionWithPolicyValue(missedFirePolicyValue),
                        WarningType.NONE, 0, FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode",
                        environmentCode));

        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(),
                ((ServiceException) exception).getCode());
        Mockito.verify(scheduleDao, Mockito.never()).insert(Mockito.any());
    }

    private void assertUpdateScheduleRejectsInvalidMissedFirePolicy(String missedFirePolicyValue) {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        schedule.setMissedFirePolicy(ScheduleMissedFirePolicy.SKIP_MISSED);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(this.getProcessDefinition()));

        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.updateSchedule(
                        user, projectCode, scheduleId, scheduleExpressionWithPolicyValue(missedFirePolicyValue),
                        WarningType.NONE, 0, FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode",
                        environmentCode));

        Assertions.assertEquals(Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode(),
                ((ServiceException) exception).getCode());
        Assertions.assertEquals(ScheduleMissedFirePolicy.SKIP_MISSED, schedule.getMissedFirePolicy());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
    }

    private String scheduleExpression(ScheduleMissedFirePolicy missedFirePolicy) {
        String policy = missedFirePolicy == null ? "" : ",\"missedFirePolicy\":\"" + missedFirePolicy.name() + "\"";
        return scheduleExpressionWithPolicy(policy);
    }

    private String scheduleExpressionWithPolicyValue(String missedFirePolicyValue) {
        return scheduleExpressionWithPolicy(",\"missedFirePolicy\":" + missedFirePolicyValue);
    }

    private String scheduleExpressionWithPolicy(String policy) {
        return "{\"startTime\":\"2019-12-16 00:00:00\",\"endTime\":\"2019-12-17 00:00:00\","
                + "\"crontab\":\"0 0 6 * * ? *\",\"timezoneId\":\"Asia/Shanghai\"" + policy + "}";
    }

    @Test
    public void testDeleteScheduleByNonOwnerWithManageSchedulesPermission() {
        user.setUserType(UserType.GENERAL_USER);
        Schedule schedule = getSchedule();
        schedule.setUserId(userId + 1);
        schedule.setReleaseState(ReleaseState.OFFLINE);
        Project project = getProject();
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(getProcessDefinition()));
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(scheduleDao.deleteById(scheduleId)).thenReturn(true);

        Assertions.assertDoesNotThrow(() -> schedulerService.deleteSchedulesById(user, scheduleId));

        Mockito.verify(projectService).checkProjectPermission(user, project, ProjectPermission.EXECUTE);
        Mockito.verify(scheduleDao).deleteById(scheduleId);
    }

    @Test
    public void testDeleteSchedules() {
        user.setUserType(UserType.GENERAL_USER);
        Schedule schedule = this.getSchedule();
        schedule.setUserId(userId + 1);

        // error schedule not exists
        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.deleteSchedulesById(user, scheduleId));
        Assertions.assertEquals(Status.SCHEDULE_NOT_EXISTS.getCode(), ((ServiceException) exception).getCode());

        // error schedule already online
        schedule.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.deleteSchedulesById(user, scheduleId));
        Assertions.assertEquals(Status.SCHEDULE_STATE_ONLINE.getCode(), ((ServiceException) exception).getCode());
        schedule.setReleaseState(ReleaseState.OFFLINE);

        // error process definition not exists
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.deleteSchedulesById(user, scheduleId));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(),
                ((ServiceException) exception).getCode());

        // error project permissions
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(this.getProcessDefinition()));
        Project project = this.getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM)).when(projectService)
                .checkProjectPermission(user, project, ProjectPermission.EXECUTE);
        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.deleteSchedulesById(user, scheduleId));
        Assertions.assertEquals(Status.USER_NO_WRITE_PROJECT_PERM.getCode(),
                ((ServiceException) exception).getCode());

        // error delete mapper
        Mockito.doNothing().when(projectService).checkProjectPermission(user, project,
                ProjectPermission.EXECUTE);
        Mockito.when(scheduleDao.deleteById(scheduleId)).thenReturn(false);
        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.deleteSchedulesById(user, scheduleId));
        Assertions.assertEquals(Status.DELETE_SCHEDULE_BY_ID_ERROR.getCode(), ((ServiceException) exception).getCode());

        // success
        Mockito.when(scheduleDao.deleteById(scheduleId)).thenReturn(true);
        Assertions.assertDoesNotThrow(() -> schedulerService.deleteSchedulesById(user, scheduleId));
    }

    @Test
    public void testInsertScheduleWorkflowNotExists() {
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.empty());

        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.insertSchedule(
                        user, projectCode, processDefinitionCode, scheduleExpression(null), WarningType.NONE, 0,
                        FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(),
                ((ServiceException) exception).getCode());
    }

    @Test
    public void testInsertScheduleWorkflowFromAnotherProject() {
        Project project = this.getProject();
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setProjectCode(999L);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));

        exception = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.insertSchedule(
                        user, projectCode, processDefinitionCode, scheduleExpression(null), WarningType.NONE, 0,
                        FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_EXIST.getCode(),
                ((ServiceException) exception).getCode());
    }

    @Test
    public void testInsertScheduleOfflineWorkflow() {
        Project project = this.getProject();
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setReleaseState(ReleaseState.OFFLINE);
        Schedule insertedSchedule = new Schedule();
        insertedSchedule.setId(scheduleId);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(null);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));
        Mockito.when(scheduleDao.queryById(Mockito.any())).thenReturn(insertedSchedule);

        Schedule result = schedulerService.insertSchedule(
                user, projectCode, processDefinitionCode, scheduleExpression(null), WarningType.NONE, 0,
                FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode);

        ArgumentCaptor<Schedule> scheduleCaptor = ArgumentCaptor.forClass(Schedule.class);
        Mockito.verify(scheduleDao).insert(scheduleCaptor.capture());
        Assertions.assertSame(insertedSchedule, result);
        Assertions.assertEquals(ReleaseState.OFFLINE, scheduleCaptor.getValue().getReleaseState());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @Test
    public void testOnlineSchedulerRejectsOfflineWorkflow() {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setReleaseState(ReleaseState.OFFLINE);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));

        ServiceException ex = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.onlineScheduler(user, projectCode, scheduleId));
        Assertions.assertEquals(Status.WORKFLOW_DEFINITION_NOT_RELEASE.getCode(), ex.getCode());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @Test
    public void testOnlineSchedulerRejectsOfflineSubWorkflow() {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(this.getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(workflowDefinition)).thenReturn(false);

        ServiceException ex = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.onlineScheduler(user, projectCode, scheduleId));
        Assertions.assertEquals(Status.SUB_WORKFLOW_DEFINITION_NOT_RELEASE.getCode(), ex.getCode());
        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @Test
    public void testOnlineSchedulerSucceedsWhenSubWorkflowOnline() {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setReleaseState(ReleaseState.ONLINE);
        Project project = this.getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(workflowDefinition)).thenReturn(true);

        schedulerService.onlineScheduler(user, projectCode, scheduleId);

        Assertions.assertEquals(ReleaseState.ONLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao).updateById(schedule);
        Mockito.verify(schedulerApi).insertOrUpdateScheduleTask(project.getId(), schedule);
    }

    @Test
    public void testLegacyNoneScheduleIgnoresUnusedUnauthorizedGroup() {
        Schedule schedule = this.getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        schedule.setWarningType(WarningType.NONE);
        schedule.setWarningGroupId(1);
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setReleaseState(ReleaseState.ONLINE);
        Project project = this.getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(workflowDefinition)).thenReturn(true);

        schedulerService.onlineScheduler(user, projectCode, scheduleId);

        Mockito.verify(taskResourcePermissionChecker).checkExecutionSettings(
                Mockito.eq(workflowDefinition.getProjectCode()), Mockito.any(), Mockito.any(), Mockito.any(),
                Mockito.eq(0));
        Assertions.assertEquals(ReleaseState.ONLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao).updateById(schedule);
        Mockito.verify(schedulerApi).insertOrUpdateScheduleTask(project.getId(), schedule);
    }

    @Test
    public void testReadOnlyUserCannotChangeSchedule() {
        Project project = this.getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);
        Mockito.doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM)).when(projectService)
                .checkProjectPermission(user, project, ProjectPermission.EXECUTE);
        Mockito.doThrow(new ServiceException(Status.USER_NO_WRITE_PROJECT_PERM)).when(projectService)
                .checkProjectPermission(user, projectCode, ProjectPermission.EXECUTE);

        Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.insertSchedule(
                        user, projectCode, processDefinitionCode, scheduleExpression(null), WarningType.NONE, 0,
                        FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode));
        Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.updateSchedule(
                        user, projectCode, scheduleId, scheduleExpression(null), WarningType.NONE, 0,
                        FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode));
        Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.updateScheduleByWorkflowDefinitionCode(
                        user, projectCode, processDefinitionCode, scheduleExpression(null), WarningType.NONE, 0,
                        FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenantCode", environmentCode));
        Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.onlineScheduler(user, projectCode, scheduleId));
        Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.offlineScheduler(user, projectCode, scheduleId));

        Mockito.verify(scheduleDao, Mockito.never()).insert(Mockito.any());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
    }

    @Test
    public void testProjectCodeCannotAuthorizeScheduleFromAnotherProject() {
        Schedule schedule = this.getSchedule();
        WorkflowDefinition workflowDefinition = this.getProcessDefinition();
        workflowDefinition.setProjectCode(2L);
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(workflowDefinition));

        ServiceException onlineEx = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.onlineScheduler(user, projectCode, scheduleId));
        ServiceException offlineEx = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.offlineScheduler(user, projectCode, scheduleId));

        Assertions.assertEquals(Status.SCHEDULE_NOT_EXISTS.getCode(), onlineEx.getCode());
        Assertions.assertEquals(Status.SCHEDULE_NOT_EXISTS.getCode(), offlineEx.getCode());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    private Project getProject() {
        Project project = new Project();
        project.setId(1);
        project.setName(projectName);
        project.setCode(projectCode);
        project.setUserId(userId);
        return project;
    }

    private WorkflowDefinition getProcessDefinition() {
        WorkflowDefinition workflowDefinition = new WorkflowDefinition();
        workflowDefinition.setName(processDefinitionName);
        workflowDefinition.setCode(processDefinitionCode);
        workflowDefinition.setProjectCode(projectCode);
        workflowDefinition.setVersion(processDefinitionVersion);
        workflowDefinition.setUserId(userId);
        return workflowDefinition;
    }

    private Schedule getSchedule() {
        Schedule schedule = new Schedule();
        schedule.setId(scheduleId);
        schedule.setWorkflowDefinitionCode(processDefinitionCode);
        schedule.setEnvironmentCode(environmentCode);
        schedule.setUserId(userId);
        return schedule;
    }

    @Test
    public void enablingScheduleRejectsDependentTargetWithoutViewBeforeRegisteringTrigger() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode)).thenReturn(Optional.of(definition));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(definition)).thenReturn(true);
        TaskDefinitionLog task = new TaskDefinitionLog();
        task.setTaskType("DEPENDENT");
        task.setTaskParams("{\"dependence\":{\"dependTaskList\":[{\"dependItemList\":["
                + "{\"projectCode\":99,\"definitionCode\":42,\"depTaskCode\":0,\"parameterPassing\":true}]}]}}");
        Mockito.when(taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(processDefinitionCode,
                processDefinitionVersion)).thenReturn(Collections.singletonList(task));
        WorkflowDefinition target = new WorkflowDefinition();
        target.setCode(42L);
        target.setProjectCode(99L);
        Mockito.when(workflowDefinitionDao.queryByCodes(Collections.singleton(42L)))
                .thenReturn(Collections.singletonList(target));
        Mockito.doNothing().when(projectService).checkProjectPermission(user, projectCode, ProjectPermission.EXECUTE);
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM)).when(projectService)
                .checkProjectPermission(user, 99L, ProjectPermission.VIEW);
        ReflectionTestUtils.setField(schedulerService, "taskSubWorkflowPermissionChecker",
                new TaskSubWorkflowPermissionChecker(workflowDefinitionDao, projectService, taskDefinitionLogDao,
                        taskResourcePermissionChecker));

        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.onlineScheduler(user, projectCode, scheduleId));

        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), error.getCode());
        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @Test
    public void testOnlineScheduleRejectsRevokedResourcesBeforeRegisteringTrigger() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode)).thenReturn(Optional.of(definition));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(definition)).thenReturn(true);
        Mockito.doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(taskResourcePermissionChecker).checkExecutionSettings(projectCode, schedule.getWorkerGroup(),
                        schedule.getEnvironmentCode(), schedule.getTenantCode(), schedule.getWarningGroupId());

        Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.onlineScheduler(user, projectCode, scheduleId));

        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any(Schedule.class));
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update", "online", "updateByWorkflow",
            "onlineByWorkflow"})
    public void testScheduleManagementRejectsRevokedNestedResources(String operation) {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        schedule.setWorkerGroup("parent-workers");
        schedule.setTenantCode("parent-tenant");
        schedule.setWarningGroupId(20);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode))
                .thenReturn("create".equals(operation) ? null : schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode)).thenReturn(Optional.of(definition));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(definition)).thenReturn(true);
        TaskDefinitionLog reference =
                new TaskDefinitionLog();
        reference.setTaskType("SUB_WORKFLOW");
        reference.setTaskParams("{\"workflowDefinitionCode\":42}");
        TaskDefinitionLog childTask =
                new TaskDefinitionLog();
        childTask.setTaskType("SHELL");
        WorkflowDefinition child = new WorkflowDefinition();
        child.setCode(42L);
        child.setVersion(7);
        child.setProjectCode(99L);
        child.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(processDefinitionCode,
                processDefinitionVersion)).thenReturn(Collections.singletonList(reference));
        Mockito.when(workflowDefinitionDao.queryByCodes(Collections.singleton(42L)))
                .thenReturn(Collections.singletonList(child));
        Mockito.when(taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(42L, 7))
                .thenReturn(Collections.singletonList(childTask));
        Mockito.doThrow(new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION))
                .when(taskResourcePermissionChecker)
                .checkPermission(99L, Collections.singletonList(childTask));
        ReflectionTestUtils.setField(schedulerService, "taskSubWorkflowPermissionChecker",
                new TaskSubWorkflowPermissionChecker(workflowDefinitionDao, projectService, taskDefinitionLogDao,
                        taskResourcePermissionChecker));

        ServiceException exception = Assertions.assertThrows(ServiceException.class, () -> {
            switch (operation) {
                case "create":
                    schedulerService.insertSchedule(user, projectCode, processDefinitionCode, scheduleExpression(null),
                            WarningType.NONE, 20, FailureStrategy.CONTINUE, Priority.MEDIUM, "parent-workers",
                            "parent-tenant", environmentCode);
                    break;
                case "update":
                    schedulerService.updateSchedule(user, projectCode, scheduleId, scheduleExpression(null),
                            WarningType.NONE, 20, FailureStrategy.CONTINUE, Priority.MEDIUM, "parent-workers",
                            "parent-tenant", environmentCode);
                    break;
                case "updateByWorkflow":
                    schedulerService.updateScheduleByWorkflowDefinitionCode(user, projectCode, processDefinitionCode,
                            scheduleExpression(null), WarningType.NONE, 20, FailureStrategy.CONTINUE, Priority.MEDIUM,
                            "parent-workers", "parent-tenant", environmentCode);
                    break;
                case "onlineByWorkflow":
                    schedulerService.onlineSchedulerByWorkflowCode(user, processDefinitionCode);
                    break;
                default:
                    schedulerService.onlineScheduler(user, projectCode, scheduleId);
            }
        });

        Assertions.assertEquals(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION.getCode(), exception.getCode());
        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao, Mockito.never()).insert(Mockito.any(Schedule.class));
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any(Schedule.class));
        Mockito.verifyNoInteractions(schedulerApi);
        Mockito.verify(taskResourcePermissionChecker).checkExecutionSettings(99L, "parent-workers", environmentCode,
                "parent-tenant", 20);
    }

    @ParameterizedTest
    @ValueSource(strings = {"online", "onlineByWorkflow"})
    public void enablingScheduleRejectsOfflineGrandchildBeforeRegisteringTrigger(String operation) {
        Schedule schedule = prepareScheduleWithOfflineGrandchild();

        ServiceException exception = Assertions.assertThrows(ServiceException.class, () -> {
            if ("online".equals(operation)) {
                schedulerService.onlineScheduler(user, projectCode, scheduleId);
            } else {
                schedulerService.onlineSchedulerByWorkflowCode(user, processDefinitionCode);
            }
        });

        Assertions.assertEquals(Status.SUB_WORKFLOW_DEFINITION_NOT_RELEASE.getCode(), exception.getCode());
        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any(Schedule.class));
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "update", "updateByWorkflow"})
    public void offlineScheduleConfigurationAllowsOfflineGrandchildAndChecksItsResources(String operation) {
        prepareScheduleWithOfflineGrandchild();
        if ("create".equals(operation)) {
            Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(null);
            schedulerService.insertSchedule(user, projectCode, processDefinitionCode, scheduleExpression(null),
                    WarningType.NONE, 0, FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenant",
                    environmentCode);
            ArgumentCaptor<Schedule> inserted = ArgumentCaptor.forClass(Schedule.class);
            Mockito.verify(scheduleDao).insert(inserted.capture());
            Assertions.assertEquals(ReleaseState.OFFLINE, inserted.getValue().getReleaseState());
        } else if ("update".equals(operation)) {
            schedulerService.updateSchedule(user, projectCode, scheduleId, scheduleExpression(null), WarningType.NONE,
                    0, FailureStrategy.CONTINUE, Priority.MEDIUM, "default", "tenant", environmentCode);
        } else {
            schedulerService.updateScheduleByWorkflowDefinitionCode(user, projectCode, processDefinitionCode,
                    scheduleExpression(null), WarningType.NONE, 0, FailureStrategy.CONTINUE, Priority.MEDIUM,
                    "default", "tenant", environmentCode);
        }

        Mockito.verify(taskResourcePermissionChecker).checkExecutionSettings(100L, "default", environmentCode,
                "tenant", 0);
        Mockito.verify(taskResourcePermissionChecker).checkPermission(100L, Collections.emptyList());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    private Schedule prepareScheduleWithOfflineGrandchild() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.OFFLINE);
        WorkflowDefinition parent = getProcessDefinition();
        parent.setReleaseState(ReleaseState.ONLINE);
        WorkflowDefinition child = new WorkflowDefinition();
        child.setCode(42L);
        child.setVersion(7);
        child.setProjectCode(99L);
        child.setReleaseState(ReleaseState.ONLINE);
        WorkflowDefinition grandchild = new WorkflowDefinition();
        grandchild.setCode(43L);
        grandchild.setProjectCode(100L);
        grandchild.setReleaseState(ReleaseState.OFFLINE);
        TaskDefinitionLog reference = new TaskDefinitionLog();
        reference.setTaskType("SUB_WORKFLOW");
        reference.setTaskParams("{\"workflowDefinitionCode\":42}");
        TaskDefinitionLog nestedReference = new TaskDefinitionLog();
        nestedReference.setTaskType("SUB_WORKFLOW");
        nestedReference.setTaskParams("{\"workflowDefinitionCode\":43}");
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject());
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode)).thenReturn(Optional.of(parent));
        Mockito.when(executorService.checkSubWorkflowDefinitionValid(parent)).thenReturn(true);
        Mockito.when(taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(processDefinitionCode,
                processDefinitionVersion)).thenReturn(Collections.singletonList(reference));
        Mockito.when(workflowDefinitionDao.queryByCodes(Collections.singleton(42L)))
                .thenReturn(Collections.singletonList(child));
        Mockito.when(taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(42L, 7))
                .thenReturn(Collections.singletonList(nestedReference));
        Mockito.when(workflowDefinitionDao.queryByCodes(Collections.singleton(43L)))
                .thenReturn(Collections.singletonList(grandchild));
        ReflectionTestUtils.setField(schedulerService, "taskSubWorkflowPermissionChecker",
                new TaskSubWorkflowPermissionChecker(workflowDefinitionDao, projectService, taskDefinitionLogDao,
                        taskResourcePermissionChecker));
        return schedule;
    }

    @Test
    public void testOfflineScheduleDoesNotRequireResourceGrants() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.ONLINE);
        WorkflowDefinition definition = getProcessDefinition();
        Mockito.when(scheduleDao.queryById(scheduleId)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode)).thenReturn(Optional.of(definition));
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(getProject());

        schedulerService.offlineScheduler(user, projectCode, scheduleId);

        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(projectService).checkProjectPermission(user, projectCode, ProjectPermission.EXECUTE);
        Mockito.verifyNoInteractions(taskResourcePermissionChecker, taskDefinitionLogDao);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cascadingScheduleOfflineDoesNotRequireExecuteWhenNothingChanges(boolean scheduleExists) {
        if (scheduleExists) {
            Schedule schedule = getSchedule();
            schedule.setReleaseState(ReleaseState.OFFLINE);
            Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(schedule);
        }

        schedulerService.offlineSchedulerByWorkflowCode(user, projectCode, processDefinitionCode);

        Mockito.verifyNoInteractions(projectService, schedulerApi);
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
    }

    @Test
    void cascadingScheduleOfflineRequiresExecuteBeforeChangingOnlineSchedule() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(schedule);
        Mockito.doThrow(new ServiceException(Status.USER_NO_OPERATION_PERM)).when(projectService)
                .checkProjectPermission(user, projectCode, ProjectPermission.EXECUTE);

        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.offlineSchedulerByWorkflowCode(user, projectCode, processDefinitionCode));

        Assertions.assertEquals(Status.USER_NO_OPERATION_PERM.getCode(), error.getCode());
        Assertions.assertEquals(ReleaseState.ONLINE, schedule.getReleaseState());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(schedulerApi);
    }

    @Test
    void cascadingScheduleOfflineWithExecuteRemovesTriggerWithoutCheckingResourceGrants() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.ONLINE);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode))
                .thenReturn(Optional.of(getProcessDefinition()));
        Project project = getProject();
        Mockito.when(projectDao.queryByCode(projectCode)).thenReturn(project);

        schedulerService.offlineSchedulerByWorkflowCode(user, projectCode, processDefinitionCode);

        Assertions.assertEquals(ReleaseState.OFFLINE, schedule.getReleaseState());
        Mockito.verify(projectService).checkProjectPermission(user, projectCode, ProjectPermission.EXECUTE);
        Mockito.verify(scheduleDao).updateById(schedule);
        Mockito.verify(schedulerApi).deleteScheduleTask(project.getId(), schedule.getId());
        Mockito.verifyNoInteractions(taskResourcePermissionChecker, taskDefinitionLogDao);
    }

    @Test
    void cascadingScheduleOfflineRejectsScheduleFromAnotherProject() {
        Schedule schedule = getSchedule();
        schedule.setReleaseState(ReleaseState.ONLINE);
        WorkflowDefinition definition = getProcessDefinition();
        definition.setProjectCode(projectCode + 1);
        Mockito.when(scheduleDao.queryByWorkflowDefinitionCode(processDefinitionCode)).thenReturn(schedule);
        Mockito.when(workflowDefinitionDao.queryByCode(processDefinitionCode)).thenReturn(Optional.of(definition));

        ServiceException error = Assertions.assertThrows(ServiceException.class,
                () -> schedulerService.offlineSchedulerByWorkflowCode(user, projectCode, processDefinitionCode));

        Assertions.assertEquals(Status.SCHEDULE_NOT_EXISTS.getCode(), error.getCode());
        Mockito.verify(scheduleDao, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(schedulerApi);
    }

}
