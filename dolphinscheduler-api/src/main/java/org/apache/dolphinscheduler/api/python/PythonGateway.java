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

package org.apache.dolphinscheduler.api.python;

import org.apache.dolphinscheduler.api.configuration.ApiConfig;
import org.apache.dolphinscheduler.api.dto.resources.ResourceComponent;
import org.apache.dolphinscheduler.api.dto.workflow.WorkflowTriggerRequest;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.permission.TaskResourcePermissionChecker;
import org.apache.dolphinscheduler.api.permission.TaskSubWorkflowPermissionChecker;
import org.apache.dolphinscheduler.api.service.EnvironmentService;
import org.apache.dolphinscheduler.api.service.ExecutorService;
import org.apache.dolphinscheduler.api.service.ProjectService;
import org.apache.dolphinscheduler.api.service.ResourcesService;
import org.apache.dolphinscheduler.api.service.SchedulerService;
import org.apache.dolphinscheduler.api.service.TaskDefinitionService;
import org.apache.dolphinscheduler.api.service.TenantService;
import org.apache.dolphinscheduler.api.service.UsersService;
import org.apache.dolphinscheduler.api.service.WorkflowDefinitionService;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.enums.FailureStrategy;
import org.apache.dolphinscheduler.common.enums.Flag;
import org.apache.dolphinscheduler.common.enums.Priority;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ReleaseState;
import org.apache.dolphinscheduler.common.enums.TaskDependType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.enums.WarningType;
import org.apache.dolphinscheduler.common.enums.WorkflowExecutionTypeEnum;
import org.apache.dolphinscheduler.common.utils.CodeGenerateUtils;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.DataSource;
import org.apache.dolphinscheduler.dao.entity.Project;
import org.apache.dolphinscheduler.dao.entity.Schedule;
import org.apache.dolphinscheduler.dao.entity.TaskDefinition;
import org.apache.dolphinscheduler.dao.entity.TaskDefinitionLog;
import org.apache.dolphinscheduler.dao.entity.Tenant;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.repository.DataSourceDao;
import org.apache.dolphinscheduler.dao.repository.ProjectDao;
import org.apache.dolphinscheduler.dao.repository.ScheduleDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionDao;
import org.apache.dolphinscheduler.dao.repository.TaskDefinitionLogDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.plugin.storage.api.StorageEntity;
import org.apache.dolphinscheduler.plugin.task.api.utils.TaskTypeUtils;
import org.apache.dolphinscheduler.spi.enums.ResourceType;

import py4j.GatewayServer;
import py4j.GatewayServer.GatewayServerBuilder;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.annotation.PostConstruct;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class PythonGateway {

    private static final FailureStrategy DEFAULT_FAILURE_STRATEGY = FailureStrategy.CONTINUE;
    private static final Priority DEFAULT_PRIORITY = Priority.MEDIUM;
    private static final Long DEFAULT_ENVIRONMENT_CODE = -1L;

    // We use admin user's user_id to skip some permission issue from python gateway service
    private static final int ADMIN_USER_ID = 1;

    @Autowired
    private WorkflowDefinitionDao workflowDefinitionDao;

    @Autowired
    private ProjectService projectService;

    @Autowired
    private TenantService tenantService;

    @Autowired
    private EnvironmentService environmentService;

    @Autowired
    private TaskResourcePermissionChecker taskResourcePermissionChecker;

    @Autowired
    private TaskSubWorkflowPermissionChecker taskSubWorkflowPermissionChecker;

    @Autowired
    private ExecutorService executorService;

    @Autowired
    private WorkflowDefinitionService workflowDefinitionService;

    @Autowired
    private TaskDefinitionService taskDefinitionService;

    @Autowired
    private UsersService usersService;

    @Autowired
    private ResourcesService resourceService;

    @Autowired
    private ProjectDao projectDao;

    @Autowired
    private TaskDefinitionDao taskDefinitionDao;

    @Autowired
    private TaskDefinitionLogDao taskDefinitionLogDao;

    @Autowired
    private SchedulerService schedulerService;

    @Autowired
    private ScheduleDao scheduleDao;

    @Autowired
    private DataSourceDao dataSourceDao;

    @Autowired
    private ApiConfig apiConfig;

    // TODO replace this user to build in admin user if we make sure build in one could not be change
    private final User dummyAdminUser = new User() {

        {
            setId(ADMIN_USER_ID);
            setUserName("dummyUser");
            setUserType(UserType.ADMIN_USER);
        }
    };

    public String ping() {
        return "PONG";
    }

    // TODO Should we import package in python client side? utils package can but service can not, why
    // Core api
    public Map<String, Object> genTaskCodeList(Integer genNum) {
        Map<String, Object> result = new HashMap<>();
        try {
            List<Long> taskCodes = taskDefinitionService.genTaskCodeList(genNum);
            result.put(Constants.STATUS, Status.SUCCESS);
            result.put(Constants.MSG, Status.SUCCESS.getMsg());
            result.put(Constants.DATA_LIST, taskCodes);
        } catch (ServiceException e) {
            result.put(Constants.STATUS, Status.DATA_IS_NOT_VALID);
            result.put(Constants.MSG, e.getMessage());
        }
        return result;
    }

    public Map<String, Long> getCodeAndVersion(String projectName, String workflowDefinitionName,
                                               String taskName) {
        Project project = projectDao.queryByName(projectName);
        Map<String, Long> result = new HashMap<>();
        // project do not exists, mean task not exists too, so we should directly return init value
        if (project == null) {
            result.put("code", CodeGenerateUtils.genCode());
            result.put("version", 0L);
            return result;
        }

        WorkflowDefinition workflowDefinition =
                workflowDefinitionDao.queryByDefineName(project.getCode(), workflowDefinitionName);
        // In the case project exists, but current workflow still not created, we should also return the init
        // version of it
        if (workflowDefinition == null) {
            result.put("code", CodeGenerateUtils.genCode());
            result.put("version", 0L);
            return result;
        }

        TaskDefinition taskDefinition =
                taskDefinitionDao.queryByName(project.getCode(), workflowDefinition.getCode(), taskName);
        if (taskDefinition == null) {
            result.put("code", CodeGenerateUtils.genCode());
            result.put("version", 0L);
        } else {
            result.put("code", taskDefinition.getCode());
            result.put("version", (long) taskDefinition.getVersion());
        }
        return result;
    }

    /**
     * create or update workflow.
     * If workflow do not exists in Project=`projectCode` would create a new one
     * If workflow already exists in Project=`projectCode` would update it
     *
     * @param userName           user name who create or update workflow
     * @param projectName        project name which workflow belongs to
     * @param name               workflow name
     * @param description        description
     * @param globalParams       global params
     * @param schedule           schedule for workflow, will not set schedule if null,
     *                           and if would always fresh exists schedule if not null
     * @param onlineSchedule     Whether set the workflow's schedule to online state
     * @param warningType        warning type
     * @param warningGroupId     warning group id
     * @param timeout            timeout for workflow working, if running time longer than timeout,
     *                           task will mark as fail
     * @param workerGroup        run task in which worker group
     * @param taskRelationJson   relation json for nodes
     * @param taskDefinitionJson taskDefinitionJson
     * @param otherParamsJson    otherParamsJson handle other params
     * @return create result code
     */
    public Long createOrUpdateWorkflow(String userName,
                                       String projectName,
                                       String name,
                                       String description,
                                       String globalParams,
                                       String schedule,
                                       boolean onlineSchedule,
                                       String warningType,
                                       int warningGroupId,
                                       int timeout,
                                       String workerGroup,
                                       int releaseState,
                                       String taskRelationJson,
                                       String taskDefinitionJson,
                                       String otherParamsJson,
                                       String executionType) {
        return createOrUpdateWorkflow(userName, projectName, name, description, globalParams, schedule, onlineSchedule,
                warningType, warningGroupId, timeout, workerGroup, releaseState, taskRelationJson, taskDefinitionJson,
                otherParamsJson, executionType, null);
    }

    public Long createOrUpdateWorkflow(String userName,
                                       String projectName,
                                       String name,
                                       String description,
                                       String globalParams,
                                       String schedule,
                                       boolean onlineSchedule,
                                       String warningType,
                                       int warningGroupId,
                                       int timeout,
                                       String workerGroup,
                                       int releaseState,
                                       String taskRelationJson,
                                       String taskDefinitionJson,
                                       String otherParamsJson,
                                       String executionType,
                                       String tenantCode) {
        if (schedule != null) {
            requireExecutionTenant(tenantCode);
        }
        User user = usersService.queryUser(userName);
        Project project = projectDao.queryByName(projectName);
        long projectCode = project.getCode();

        WorkflowDefinition workflowDefinition = getWorkflow(user, projectCode, name);
        if (schedule != null) {
            taskResourcePermissionChecker.checkExecutionSettings(projectCode, workerGroup, DEFAULT_ENVIRONMENT_CODE,
                    tenantCode, warningGroupId);
            // Only submitted subworkflow nodes inherit execution settings. The saved DAG may be different.
            List<TaskDefinitionLog> subWorkflowTasks = JSONUtils.toList(taskDefinitionJson, TaskDefinitionLog.class)
                    .stream()
                    .filter(task -> TaskTypeUtils.isSubWorkflowTask(task.getTaskType()))
                    .collect(Collectors.toList());
            if (onlineSchedule) {
                taskSubWorkflowPermissionChecker.checkExecutionPermission(user, subWorkflowTasks, workflowDefinition,
                        workerGroup, DEFAULT_ENVIRONMENT_CODE, tenantCode, warningGroupId);
            } else {
                taskSubWorkflowPermissionChecker.checkResourcePermission(user, subWorkflowTasks, workflowDefinition,
                        workerGroup, DEFAULT_ENVIRONMENT_CODE, tenantCode, warningGroupId);
            }
        }
        WorkflowExecutionTypeEnum executionTypeEnum = WorkflowExecutionTypeEnum.valueOf(executionType);
        long workflowDefinitionCode;
        // create or update workflow
        if (workflowDefinition != null) {
            workflowDefinitionCode = workflowDefinition.getCode();
            // make sure workflow offline which could edit
            workflowDefinitionService.offlineWorkflowDefinition(user, projectCode, workflowDefinitionCode);
            workflowDefinitionService.updateWorkflowDefinition(user, projectCode, name,
                    workflowDefinitionCode, description, globalParams,
                    null, timeout, taskRelationJson, taskDefinitionJson,
                    executionTypeEnum);
        } else {
            workflowDefinition = workflowDefinitionService.createWorkflowDefinition(user, projectCode, name,
                    description, globalParams,
                    null, timeout, taskRelationJson, taskDefinitionJson, otherParamsJson,
                    executionTypeEnum);
            workflowDefinitionCode = workflowDefinition.getCode();
        }

        // Fresh workflow schedule
        if (schedule != null) {
            createOrUpdateSchedule(user, projectCode, workflowDefinitionCode, schedule, onlineSchedule, workerGroup,
                    warningType, warningGroupId, tenantCode);
        }
        if (ReleaseState.ONLINE.equals(ReleaseState.getEnum(releaseState))) {
            workflowDefinitionService.onlineWorkflowDefinition(user, projectCode, workflowDefinitionCode);
        } else if (ReleaseState.OFFLINE.equals(ReleaseState.getEnum(releaseState))) {
            workflowDefinitionService.offlineWorkflowDefinition(user, projectCode, workflowDefinitionCode);
        }
        return workflowDefinitionCode;
    }

    /**
     * get workflow
     *
     * @param user         user who create or update schedule
     * @param projectCode  project which workflow belongs to
     * @param workflowName workflow name
     */
    private WorkflowDefinition getWorkflow(User user, long projectCode, String workflowName) {
        try {
            workflowDefinitionService.verifyWorkflowDefinitionName(user, projectCode, workflowName, 0);
            // name available -> workflow does not exist yet
            return null;
        } catch (ServiceException e) {
            if (e.getCode() == Status.WORKFLOW_DEFINITION_NAME_EXIST.getCode()) {
                return workflowDefinitionDao.queryByDefineName(projectCode, workflowName);
            }
            throw e;
        }
    }

    /**
     * create or update workflow schedule.
     * It would always use latest schedule define in workflow-as-code, and set schedule online when
     * it's not null
     *
     * @param user           user who create or update schedule
     * @param projectCode    project which workflow belongs to
     * @param workflowCode   workflow code
     * @param schedule       schedule expression
     * @param onlineSchedule Whether set the workflow's schedule to online state
     * @param workerGroup    work group
     * @param warningType    warning type
     * @param warningGroupId warning group id
     * @param tenantCode execution tenant
     */
    private void createOrUpdateSchedule(User user,
                                        long projectCode,
                                        long workflowCode,
                                        String schedule,
                                        boolean onlineSchedule,
                                        String workerGroup,
                                        String warningType,
                                        int warningGroupId,
                                        String tenantCode) {
        Schedule scheduleObj = scheduleDao.queryByWorkflowDefinitionCode(workflowCode);
        // create or update schedule
        int scheduleId;
        if (scheduleObj == null) {
            workflowDefinitionService.onlineWorkflowDefinition(user, projectCode, workflowCode);
            Schedule createdSchedule = schedulerService.insertSchedule(user, projectCode, workflowCode,
                    schedule, WarningType.valueOf(warningType),
                    warningGroupId, DEFAULT_FAILURE_STRATEGY, DEFAULT_PRIORITY, workerGroup, tenantCode,
                    DEFAULT_ENVIRONMENT_CODE);
            scheduleId = createdSchedule.getId();
        } else {
            scheduleId = scheduleObj.getId();
            workflowDefinitionService.offlineWorkflowDefinition(user, projectCode, workflowCode);
            schedulerService.updateSchedule(user, projectCode, scheduleId, schedule, WarningType.valueOf(warningType),
                    warningGroupId, DEFAULT_FAILURE_STRATEGY, DEFAULT_PRIORITY, workerGroup, tenantCode,
                    DEFAULT_ENVIRONMENT_CODE);
        }
        if (onlineSchedule) {
            // set workflow online to make sure we can set schedule online
            workflowDefinitionService.onlineWorkflowDefinition(user, projectCode, workflowCode);
            schedulerService.onlineScheduler(user, projectCode, scheduleId);
        }
    }

    private void requireExecutionTenant(String tenantCode) {
        if (StringUtils.isBlank(tenantCode)) {
            throw new IllegalArgumentException("tenantCode is required for workflow execution");
        }
    }

    public void execWorkflowInstance(String userName,
                                     String projectName,
                                     String workflowName,
                                     String workerGroup,
                                     String warningType,
                                     Integer warningGroupId,
                                     String tenantCode) {
        requireExecutionTenant(tenantCode);
        User user = usersService.queryUser(userName);
        Project project = projectDao.queryByName(projectName);
        WorkflowDefinition workflowDefinition =
                workflowDefinitionDao.queryByDefineName(project.getCode(), workflowName);

        taskResourcePermissionChecker.checkExecutionSettings(project.getCode(), workerGroup, null,
                tenantCode, warningGroupId);
        List<TaskDefinitionLog> tasks = taskDefinitionLogDao.queryByWorkflowDefinitionCodeAndVersion(
                workflowDefinition.getCode(), workflowDefinition.getVersion());
        taskSubWorkflowPermissionChecker.checkExecutionPermission(user, tasks, workflowDefinition,
                workerGroup, null, tenantCode, warningGroupId);
        // make sure workflow online
        workflowDefinitionService.onlineWorkflowDefinition(user, project.getCode(), workflowDefinition.getCode());

        WorkflowTriggerRequest workflowTriggerRequest = WorkflowTriggerRequest.builder()
                .loginUser(user)
                .projectCode(project.getCode())
                .workflowDefinitionCode(workflowDefinition.getCode())
                .workerGroup(workerGroup)
                .tenantCode(tenantCode)
                .failureStrategy(DEFAULT_FAILURE_STRATEGY)
                .workflowInstancePriority(DEFAULT_PRIORITY)
                .warningType(WarningType.of(warningType))
                .warningGroupId(warningGroupId)
                .execType(CommandType.START_PROCESS)
                .taskDependType(TaskDependType.TASK_POST)
                .dryRun(Flag.NO)
                .build();
        executorService.triggerWorkflowDefinition(workflowTriggerRequest);
    }

    /*
     * Create a project, or require development permission on an existing project.
     */
    public void createOrGrantProject(String userName, String name, String desc) {
        User user = usersService.queryUser(userName);

        Project project;
        project = projectDao.queryByName(name);
        if (project == null) {
            projectService.createProject(user, name, desc);
        } else {
            projectService.checkProjectPermission(user, project, ProjectPermission.DEVELOP);
        }
    }

    public Project queryProjectByName(String userName, String projectName) {
        User user = usersService.queryUser(userName);
        return projectService.queryByName(user, projectName);
    }

    public void updateProject(String userName, Long projectCode, String projectName, String desc) {
        User user = usersService.queryUser(userName);
        projectService.update(user, projectCode, projectName, desc);
    }

    public void deleteProject(String userName, Long projectCode) {
        User user = usersService.queryUser(userName);
        projectService.deleteProject(user, projectCode);
    }

    public Tenant createTenant(String tenantCode, String desc) {
        return tenantService.createTenantIfNotExists(tenantCode, desc);
    }

    /**
     * @deprecated Use {@link #createTenant(String, String)}. Older Python SDKs pass {@code queueName}
     *             on every workflow submission, even for existing tenants. The argument is ignored.
     *             Remove this overload once no supported Python SDK calls it.
     */
    @Deprecated
    public Tenant createTenant(String tenantCode, String desc, String queueName) {
        return createTenant(tenantCode, desc);
    }

    public Tenant queryTenantByCode(String tenantCode) {
        return tenantService.queryByTenantCode(tenantCode);
    }

    public void updateTenant(String userName, int id, String tenantCode, String desc) throws Exception {
        User user = usersService.queryUser(userName);
        tenantService.updateTenant(user, id, tenantCode, desc);
    }

    public void deleteTenantById(String userName, Integer tenantId) throws Exception {
        User user = usersService.queryUser(userName);
        tenantService.deleteTenantById(user, tenantId);
    }

    public User createUser(String userName,
                           String userPassword,
                           String email,
                           String phone,
                           String tenantCode,
                           int state) throws IOException {
        return usersService.createUserIfNotExists(userName, userPassword, email, phone, tenantCode, state);
    }

    /**
     * @deprecated Use {@link #createUser(String, String, String, String, String, int)}. Older Python SDKs
     *             pass {@code queue} on every workflow submission, even for existing users. The argument is ignored.
     *             Remove this overload once no supported Python SDK calls it.
     */
    @Deprecated
    public User createUser(String userName,
                           String userPassword,
                           String email,
                           String phone,
                           String tenantCode,
                           String queue,
                           int state) throws IOException {
        return createUser(userName, userPassword, email, phone, tenantCode, state);
    }

    public User queryUser(int id) {
        User user = usersService.queryUser(id);
        if (user == null) {
            throw new RuntimeException("User not found");
        }
        return user;
    }

    public User updateUser(String userName, String userPassword, String email, String phone, String tenantCode,
                           int state) throws Exception {
        return usersService.createUserIfNotExists(userName, userPassword, email, phone, tenantCode, state);
    }

    public User deleteUser(String userName, int id) throws Exception {
        User user = usersService.queryUser(userName);
        usersService.deleteUserById(user, id);
        return usersService.queryUser(userName);
    }

    /**
     * Get single datasource by given datasource name. if type is not null,
     * it will return the datasource match the type.
     *
     * @param datasourceName datasource name of datasource
     * @param type           datasource type
     */
    public DataSource getDatasource(String datasourceName, String type) {

        List<DataSource> dataSourceList = dataSourceDao.queryDataSourceByName(datasourceName);
        if (dataSourceList == null || dataSourceList.isEmpty()) {
            String msg = String.format("Can not find any datasource by name %s", datasourceName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }

        List<DataSource> dataSourceListMatchType = dataSourceList.stream()
                .filter(dataSource -> type == null || StringUtils.equalsIgnoreCase(dataSource.getType().name(), type))
                .collect(Collectors.toList());

        log.info("Get the datasource list match the type are: {}", dataSourceListMatchType);
        if (dataSourceListMatchType.size() > 1) {
            String msg = String.format("Get more than one datasource by name %s", datasourceName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }

        return dataSourceListMatchType.stream().findFirst().orElseThrow(() -> {
            String msg = String.format("Can not find any datasource by name %s and type %s", datasourceName, type);
            log.error(msg);
            return new IllegalArgumentException(msg);
        });
    }

    /**
     * Get workflow object by given workflow name. It returns map contain workflow id, name, code.
     * Useful in Python API create sub workflow task which need workflow information.
     *
     * @param userName     user who create or update schedule
     * @param projectName  project name which workflow belongs to
     * @param workflowName workflow name
     */
    public Map<String, Object> getWorkflowInfo(String userName, String projectName,
                                               String workflowName) {
        Map<String, Object> result = new HashMap<>();

        User user = usersService.queryUser(userName);
        Project project = projectService.queryByName(user, projectName);
        long projectCode = project.getCode();
        WorkflowDefinition workflowDefinition = getWorkflow(user, projectCode, workflowName);
        // get workflow info
        if (workflowDefinition != null) {
            // make sure workflow online
            workflowDefinitionService.onlineWorkflowDefinition(user, projectCode, workflowDefinition.getCode());
            result.put("id", workflowDefinition.getId());
            result.put("name", workflowDefinition.getName());
            result.put("code", workflowDefinition.getCode());
        } else {
            String msg = String.format("Can not find valid workflow by name %s", workflowName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }

        return result;
    }

    /**
     * Get project, workflow, task code.
     * Useful in Python API create dependent task which need workflow information.
     *
     * @param projectName  project name which workflow belongs to
     * @param workflowName workflow name
     * @param taskName     task name
     */
    public Map<String, Object> getDependentInfo(String projectName, String workflowName, String taskName) {
        Map<String, Object> result = new HashMap<>();

        Project project = projectDao.queryByName(projectName);
        if (project == null) {
            String msg = String.format("Can not find valid project by name %s", projectName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }
        long projectCode = project.getCode();
        result.put("projectCode", projectCode);

        WorkflowDefinition workflowDefinition =
                workflowDefinitionDao.queryByDefineName(projectCode, workflowName);
        if (workflowDefinition == null) {
            String msg = String.format("Can not find valid workflow by name %s", workflowName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }
        result.put("workflowDefinitionCode", workflowDefinition.getCode());

        if (taskName != null) {
            TaskDefinition taskDefinition =
                    taskDefinitionDao.queryByName(projectCode, workflowDefinition.getCode(), taskName);
            result.put("taskDefinitionCode", taskDefinition.getCode());
        }
        return result;
    }

    /**
     * Get resource by given program type and full name. It returns map contain resource id, name.
     * Useful in Python API create flink or spark task which need workflow information.
     *
     * @param fullName    full name of the resource
     */
    public Map<String, Object> getResourcesFileInfo(String fullName) {
        Map<String, Object> result = new HashMap<>();

        List<ResourceComponent> resourceComponents =
                resourceService.queryResourceFiles(dummyAdminUser, ResourceType.FILE);
        List<ResourceComponent> namedResources = resourceComponents.stream()
                .filter(s -> fullName.equals(s.getFullName()))
                .collect(Collectors.toList());
        if (CollectionUtils.isEmpty(namedResources)) {
            String msg = String.format("Can not find valid resource by name %s", fullName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }

        result.put("name", namedResources.get(0).getName());
        return result;
    }

    /**
     * Get environment info by given environment name. It return environment code.
     * Useful in Python API create task which need environment information.
     *
     * @param environmentName name of the environment
     */
    public Long getEnvironmentInfo(String environmentName) {
        try {
            return environmentService.queryEnvironmentByName(environmentName).getCode();
        } catch (ServiceException e) {
            String msg = String.format("Can not find valid environment by name %s", environmentName);
            log.error(msg);
            throw new IllegalArgumentException(msg);
        }
    }

    /**
     * Get resource by given resource type and full name. It return map contain resource id, name.
     * Useful in Python API create task which need workflow information.
     *
     * @param userName user who query resource
     * @param fullName full name of the resource
     * @return StorageEntity object which contains necessary information about resource
     */
    public StorageEntity queryResourcesFileInfo(String userName, String fullName) throws Exception {
        return resourceService.queryFileStatus(userName, fullName);
    }

    public String getGatewayVersion() {
        return PythonGateway.class.getPackage().getImplementationVersion();
    }

    @PostConstruct
    public void init() {
        if (apiConfig.getPythonGateway().isEnabled()) {
            this.start();
        }
    }

    private void start() {
        try {
            ApiConfig.PythonGatewayConfiguration pythonGatewayConfiguration = apiConfig.getPythonGateway();
            InetAddress gatewayHost = InetAddress.getByName(pythonGatewayConfiguration.getGatewayServerAddress());
            GatewayServerBuilder serverBuilder = new GatewayServer.GatewayServerBuilder()
                    .entryPoint(this)
                    .javaAddress(gatewayHost)
                    .javaPort(pythonGatewayConfiguration.getGatewayServerPort())
                    .connectTimeout(pythonGatewayConfiguration.getConnectTimeout())
                    .readTimeout(pythonGatewayConfiguration.getReadTimeout());
            if (!StringUtils.isEmpty(pythonGatewayConfiguration.getAuthToken())) {
                serverBuilder.authToken(pythonGatewayConfiguration.getAuthToken());
            }

            GatewayServer.turnLoggingOn();
            log.info("PythonGatewayService started on: " + gatewayHost.toString());
            serverBuilder.build().start();
        } catch (UnknownHostException e) {
            log.error("exception occurred while constructing PythonGatewayService().", e);
        }
    }
}
