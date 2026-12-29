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

package org.apache.dolphinscheduler.api.service.impl;

import static org.apache.dolphinscheduler.api.constants.ApiFuncIdentificationConstant.ALARM_INSTANCE_MANAGE;

import org.apache.dolphinscheduler.alert.template.AlertTemplateRenderer;
import org.apache.dolphinscheduler.alert.template.RenderedAlert;
import org.apache.dolphinscheduler.alert.template.TemplateValidationResult;
import org.apache.dolphinscheduler.api.dto.alert.AlertPreviewRequest;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.AlertTemplateService;
import org.apache.dolphinscheduler.api.service.ProjectAuthorizationService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.vo.AlertTemplatePreviewVO;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.alert.AlertMetadataChangedEvent;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.enums.AuthorizationType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.model.Server;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.TaskInstance;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowInstance;
import org.apache.dolphinscheduler.dao.mapper.AlertPluginInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertTemplateMapper;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.dao.repository.TaskInstanceDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowInstanceDao;
import org.apache.dolphinscheduler.extract.alert.IAlertOperator;
import org.apache.dolphinscheduler.extract.alert.request.AlertSendResponse;
import org.apache.dolphinscheduler.extract.alert.request.AlertTemplateTestSendRequest;
import org.apache.dolphinscheduler.extract.base.client.Clients;
import org.apache.dolphinscheduler.extract.base.utils.Host;
import org.apache.dolphinscheduler.registry.api.RegistryClient;
import org.apache.dolphinscheduler.registry.api.enums.RegistryNodeType;
import org.apache.dolphinscheduler.service.alert.AlertContextBuilder;

import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@Service("apiAlertTemplateService")
@Slf4j
@RequiredArgsConstructor
public class AlertTemplateServiceImpl extends BaseServiceImpl implements AlertTemplateService {

    private final ApplicationEventPublisher eventPublisher;
    private final AlertTemplateDao templateDao;
    private final AlertTemplateMapper templateMapper;
    private final AlertRuleDao ruleDao;
    private final AlertPluginInstanceMapper instanceMapper;
    private final WorkflowInstanceDao workflowDao;
    private final TaskInstanceDao taskDao;
    private final ProjectAuthorizationService projectAuthorization;
    private final AlertContextBuilder contextBuilder;
    private final AlertTemplateRenderer renderer;
    private final RegistryClient registryClient;

    @Override
    public PageInfo<AlertTemplate> page(int pageNo, int pageSize, String search, AlertType type, AlertFormatType format,
                                        Boolean builtIn) {
        AlertRequestMapper.page(pageNo, pageSize);
        QueryWrapper<AlertTemplate> query =
                filter(type, format, builtIn).like(search != null && !search.isEmpty(), "template_name", search);
        return PageInfo.of(templateMapper.selectPage(new Page<>(pageNo, pageSize), query));
    }

    @Override
    public List<AlertTemplate> list(AlertType type, AlertFormatType format, Boolean builtIn) {
        return templateMapper.selectList(filter(type, format, builtIn));
    }

    private QueryWrapper<AlertTemplate> filter(AlertType type, AlertFormatType format, Boolean builtIn) {
        return new QueryWrapper<AlertTemplate>().eq(type != null, "alert_type", type == null ? null : type.getCode())
                .eq(format != null, "format_type", format == null ? null : format.name())
                .eq(builtIn != null, "is_built_in", builtIn == null ? null : builtIn ? 1 : 0).orderByAsc("id");
    }

    @Override
    public AlertTemplate get(int id) {
        AlertTemplate template = templateDao.queryById(id);
        if (template == null) {
            throw new ServiceException(Status.ALERT_TEMPLATE_NOT_FOUND);
        }
        return template;
    }

    private void requireMutation(User user, AlertTemplate template) {
        if (Boolean.TRUE.equals(template.getIsBuiltIn())) {
            throw new ServiceException(Status.ALERT_TEMPLATE_BUILT_IN);
        }
        if (user.getUserType() != UserType.ADMIN_USER && !Objects.equals(user.getId(), template.getCreateUserId())) {
            throw new ServiceException(Status.USER_NO_OPERATION_PERM);
        }
    }

    @Override
    @Transactional
    public AlertTemplate save(User user, Integer id, ObjectNode request) {
        AlertTemplate template = id == null ? new AlertTemplate() : get(id);
        if (id != null) {
            requireMutation(user, template);
        }
        template = AlertRequestMapper.merge(request, template,
                "templateName,alertType,formatType,titleTemplate,contentTemplate,description", "");
        if (template.getTemplateName() == null || template.getTemplateName().trim().isEmpty()
                || template.getTemplateName().length() > 255
                || template.getAlertType() == null || template.getFormatType() == null
                || template.getTitleTemplate() == null || template.getContentTemplate() == null
                || template.getDescription() != null && template.getDescription().length() > 512) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "templateName/alertType/formatType");
        }
        TemplateValidationResult validation =
                renderer.validate(template.getTitleTemplate(), template.getContentTemplate());
        if (!validation.isValid()) {
            throw new ServiceException(Status.ALERT_TEMPLATE_INVALID, String.join("; ", validation.getErrors()));
        }
        AlertTemplate sameName = templateDao.queryByName(template.getTemplateName());
        if (sameName != null && !Objects.equals(sameName.getId(), id)) {
            throw new ServiceException(Status.ALERT_TEMPLATE_NAME_EXISTS);
        }
        template.setUpdateTime(new Date());
        if (id == null) {
            template.setCreateUserId(user.getId());
            template.setIsBuiltIn(false);
            template.setCreateTime(new Date());
            templateDao.insert(template);
        } else {
            templateDao.updateById(template);
        }
        eventPublisher.publishEvent(new AlertMetadataChangedEvent(template.getId(), null));
        // API rendering compiles on demand; alert-server compiled caches expire within their configured TTL.
        log.info("User {} saved alert template {}", user.getId(), template.getId());
        return template;
    }

    @Override
    @Transactional
    public void delete(User user, int id) {
        AlertTemplate template = get(id);
        requireMutation(user, template);
        boolean referenced = ruleDao.queryAll().stream().anyMatch(rule -> {
            if (Objects.equals(rule.getTemplateId(), id)) {
                return true;
            }
            JsonNode overrides = JSONUtils.parseObject(rule.getChannelTemplateOverrides(), JsonNode.class);
            if (overrides == null) {
                return false;
            }
            Iterator<JsonNode> values = overrides.elements();
            while (values.hasNext()) {
                if (values.next().asInt() == id) {
                    return true;
                }
            }
            return false;
        });
        if (referenced || instanceMapper
                .selectCount(new QueryWrapper<AlertPluginInstance>().eq("default_template_id", id)) > 0) {
            throw new ServiceException(Status.ALERT_TEMPLATE_IN_USE);
        }
        templateDao.deleteById(id);
        eventPublisher.publishEvent(new AlertMetadataChangedEvent(id, null));
    }

    @Override
    @Transactional
    public AlertTemplate cloneTemplate(User user, int id, String name) {
        AlertTemplate template = get(id);
        ObjectNode request = JSONUtils.parseObject("{}", ObjectNode.class);
        request.put("templateName", name);
        request.put("alertType", template.getAlertType().name());
        request.put("formatType", template.getFormatType().name());
        request.put("titleTemplate", template.getTitleTemplate());
        request.put("contentTemplate", template.getContentTemplate());
        request.put("description", template.getDescription());
        return save(user, null, request);
    }

    private RenderedAlert render(User user, AlertPreviewRequest request) {
        AlertTemplate template;
        if (request.getTemplateId() != null) {
            template = get(request.getTemplateId());
        } else {
            template = new AlertTemplate();
            template.setTitleTemplate(request.getTitleTemplate());
            template.setContentTemplate(request.getContentTemplate());
            template.setAlertType(request.getAlertType());
            template.setFormatType(request.getFormatType());
        }
        if (template.getAlertType() == null || template.getFormatType() == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "alertType/formatType");
        }
        Map<String, Object> context;
        if (request.getWorkflowInstanceId() != null) {
            WorkflowInstance workflow = workflowDao.queryById(request.getWorkflowInstanceId());
            if (workflow == null) {
                throw new ServiceException(Status.WORKFLOW_INSTANCE_NOT_EXIST);
            }
            projectAuthorization.requirePermission(user, workflow.getProjectCode(), ProjectPermission.VIEW);
            TaskInstance task =
                    request.getTaskInstanceId() == null ? null : taskDao.queryById(request.getTaskInstanceId());
            if (request.getTaskInstanceId() != null
                    && (task == null || !Objects.equals(task.getWorkflowInstanceId(), workflow.getId()))) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "taskInstanceId");
            }
            context = contextBuilder.build(template.getAlertType(), workflow, task).toTemplateMap();
        } else {
            context = request.getSampleContext() == null
                    ? AlertFieldSchemaRegistry.sampleContext(template.getAlertType()).toTemplateMap()
                    : request.getSampleContext();
        }
        AlertTemplate selected = template;
        return renderer.renderWithFallback(() -> renderer.compile(selected),
                () -> renderer.compile(Objects.requireNonNull(
                        templateDao.queryBuiltIn(selected.getAlertType(), selected.getFormatType()),
                        "built-in template")),
                context);
    }

    @Override
    public AlertTemplatePreviewVO preview(User user, AlertPreviewRequest request) {
        return new AlertTemplatePreviewVO(render(user, request));
    }

    @Override
    public AlertTemplatePreviewVO testSend(User user, AlertPreviewRequest request) {
        if (request.getPluginInstanceId() == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "pluginInstanceId");
        }
        if (!canOperatorPermissions(user, null,
                AuthorizationType.ALERT_PLUGIN_INSTANCE, ALARM_INSTANCE_MANAGE)) {
            throw new ServiceException(Status.USER_NO_OPERATION_PERM);
        }
        AlertPluginInstance instance = instanceMapper.selectById(request.getPluginInstanceId());
        if (instance == null) {
            throw new ServiceException(Status.RESOURCE_NOT_EXIST_OR_NO_PERMISSION);
        }
        RenderedAlert rendered = render(user, request);
        List<Server> servers = registryClient.getServerList(RegistryNodeType.ALERT_SERVER);
        if (servers.isEmpty()) {
            throw new ServiceException(Status.ALERT_SERVER_NOT_EXIST);
        }
        Server server = servers.get(0);
        AlertTemplateTestSendRequest rpc =
                new AlertTemplateTestSendRequest(instance.getPluginDefineId(), instance.getPluginInstanceParams(),
                        rendered.getTitle(), rendered.getContent(), rendered.getFormatType(), rendered.getRawContext());
        AlertSendResponse response = Clients.withService(IAlertOperator.class)
                .withHost(new Host(server.getHost(), server.getPort()).getAddress())
                .sendTemplateTestAlert(rpc);
        if (!response.isSuccess()) {
            throw new ServiceException(Status.ALERT_TEST_SENDING_FAILED,
                    JSONUtils.toJsonString(response.getResResults()));
        }
        return new AlertTemplatePreviewVO(rendered);
    }
}
