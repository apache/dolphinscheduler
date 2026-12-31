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

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;
import org.apache.dolphinscheduler.api.service.AlertRuleService;
import org.apache.dolphinscheduler.api.service.ProjectAuthorizationService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.alert.AlertMetadataChangedEvent;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.common.enums.PluginType;
import org.apache.dolphinscheduler.common.enums.ProjectPermission;
import org.apache.dolphinscheduler.common.enums.ProjectResourceType;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.PluginDefine;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.entity.WorkflowDefinition;
import org.apache.dolphinscheduler.dao.mapper.AlertPluginInstanceMapper;
import org.apache.dolphinscheduler.dao.mapper.AlertRuleMapper;
import org.apache.dolphinscheduler.dao.mapper.PluginDefineMapper;
import org.apache.dolphinscheduler.dao.repository.AlertGroupDao;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.dao.repository.ProjectResourceAuthorizationDao;
import org.apache.dolphinscheduler.dao.repository.WorkflowDefinitionDao;
import org.apache.dolphinscheduler.service.alert.AlertRuleEvaluator;
import org.apache.dolphinscheduler.service.alert.AlertTriggerEvent;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

@Service
@RequiredArgsConstructor
public class AlertRuleServiceImpl implements AlertRuleService {

    private final ApplicationEventPublisher eventPublisher;
    private final AlertRuleDao ruleDao;
    private final AlertRuleMapper ruleMapper;
    private final AlertTemplateDao templateDao;
    private final AlertGroupDao groupDao;
    private final AlertPluginInstanceMapper instanceMapper;
    private final PluginDefineMapper pluginDefineMapper;
    private final WorkflowDefinitionDao workflowDao;
    private final ProjectAuthorizationService projectAuthorization;
    private final ProjectResourceAuthorizationDao resourceAuthorization;
    private final AlertRuleEvaluator evaluator;

    @Override
    public PageInfo<AlertRule> page(int pageNo, int pageSize, String search, Long project, AlertRuleScopeType scope,
                                    Boolean enabled) {
        AlertRequestMapper.page(pageNo, pageSize);
        return PageInfo.of(ruleMapper.selectPage(new Page<>(pageNo, pageSize), new QueryWrapper<AlertRule>()
                .like(search != null && !search.isEmpty(), "rule_name", search)
                .eq(project != null, "project_code", project)
                .eq(scope != null, "scope_type", scope == null ? null : scope.name())
                .eq(enabled != null, "enabled", enabled == null ? null : enabled ? 1 : 0).orderByAsc("id")));
    }

    @Override
    public AlertRule get(int id) {
        AlertRule rule = ruleDao.queryById(id);
        if (rule == null) {
            throw new ServiceException(Status.ALERT_RULE_NOT_FOUND);
        }
        return rule;
    }

    @Override
    public List<AlertRule> effective(long project, Long workflow) {
        return ruleDao.queryEnabled().stream().filter(rule -> rule.getScopeType() == AlertRuleScopeType.GLOBAL
                || Objects.equals(rule.getProjectCode(), project) && (rule.getScopeType() == AlertRuleScopeType.PROJECT
                        || workflow != null && java.util.stream.StreamSupport
                                .stream(JSONUtils.parseObject(rule.getWorkflowCodes(), JsonNode.class).spliterator(),
                                        false)
                                .anyMatch(code -> code.asLong() == workflow)))
                .collect(Collectors.toList());
    }

    private void requireMutation(User user, AlertRule rule) {
        if (rule.getScopeType() == AlertRuleScopeType.GLOBAL) {
            if (user.getUserType() != UserType.ADMIN_USER) {
                throw new ServiceException(Status.USER_NO_OPERATION_PERM);
            }
        } else {
            if (rule.getProjectCode() == null) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "projectCode");
            }
            projectAuthorization.requirePermission(user, rule.getProjectCode(), ProjectPermission.DEVELOP);
        }
    }

    @Override
    @Transactional
    public AlertRule save(User user, Integer id, ObjectNode request) {
        AlertRule rule = id == null ? new AlertRule() : get(id);
        if (id != null) {
            requireMutation(user, rule);
        } else {
            rule.setEnabled(true);
            rule.setSeverity(AlertSeverity.WARNING);
            rule.setConditionConfig("{}");
        }

        rule = AlertRequestMapper.merge(request, rule,
                "ruleName,scopeType,projectCode,workflowCodes,eventTypes,conditionConfig,severity,alertGroupId,templateId,channelTemplateOverrides,enabled,description",
                "workflowCodes,eventTypes,conditionConfig,channelTemplateOverrides");
        if (rule.getRuleName() == null || rule.getRuleName().trim().isEmpty() || rule.getRuleName().length() > 255
                || rule.getScopeType() == null || rule.getAlertGroupId() == null || rule.getSeverity() == null
                || rule.getEnabled() == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                    "ruleName/scopeType/alertGroupId/severity/enabled");
        }
        if (rule.getConditionConfig() == null) {
            rule.setConditionConfig("{}");
        }
        if (rule.getDescription() != null && rule.getDescription().length() > 512) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "description (max 512)");
        }

        requireMutation(user, rule);
        try {
            AlertRuleEvaluator.validate(rule);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException(Status.ALERT_RULE_INVALID, ex.getMessage());
        }

        AlertGroup alertGroup = groupDao.queryById(rule.getAlertGroupId());
        if (alertGroup == null) {
            throw new ServiceException(Status.ALERT_GROUP_NOT_EXIST);
        }
        if (rule.getScopeType() != AlertRuleScopeType.GLOBAL
                && !resourceAuthorization.isAuthorized(rule.getProjectCode(),
                        ProjectResourceType.ALERT_GROUP, Integer.toString(rule.getAlertGroupId()))) {
            throw new ServiceException(Status.ALERT_GROUP_NOT_GRANTED);
        }

        if (rule.getScopeType() == AlertRuleScopeType.WORKFLOW) {
            for (JsonNode code : JSONUtils.parseObject(rule.getWorkflowCodes(), JsonNode.class)) {
                WorkflowDefinition definition = workflowDao.queryByCode(code.asLong())
                        .orElseThrow(() -> new ServiceException(Status.WORKFLOW_DEFINITION_NOT_EXIST));
                if (!Objects.equals(definition.getProjectCode(), rule.getProjectCode())) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "workflowCodes outside project");
                }
            }
        }

        validateTemplate(rule.getTemplateId());
        if (rule.getChannelTemplateOverrides() != null) {
            JsonNode overrides = JSONUtils.parseObject(rule.getChannelTemplateOverrides(), JsonNode.class);
            if (!overrides.isObject()) {
                throw new ServiceException(Status.ALERT_RULE_INVALID, "channelTemplateOverrides must be an object");
            }

            Set<String> instanceIds = alertGroup.getAlertInstanceIds() == null
                    ? Collections.emptySet()
                    : Arrays.stream(alertGroup.getAlertInstanceIds().split(","))
                            .map(String::trim).collect(Collectors.toSet());
            Set<String> alertPluginNames = null;
            Iterator<Map.Entry<String, JsonNode>> entries = overrides.fields();
            while (entries.hasNext()) {
                Map.Entry<String, JsonNode> entry = entries.next();
                String key = entry.getKey();
                if (key.trim().isEmpty()) {
                    throw new ServiceException(Status.ALERT_RULE_INVALID, "channel override key must not be blank");
                }

                if (key.matches("[0-9]+")) {
                    if (!instanceIds.contains(key) || instanceMapper.selectById(Integer.valueOf(key)) == null) {
                        throw new ServiceException(Status.ALERT_RULE_INVALID,
                                "channel override instance " + key + " does not belong to alert group "
                                        + rule.getAlertGroupId());
                    }
                } else {
                    if (alertPluginNames == null) {
                        alertPluginNames = pluginDefineMapper.queryByPluginType(PluginType.ALERT.getDesc()).stream()
                                .map(PluginDefine::getPluginName).collect(Collectors.toSet());
                    }
                    if (!alertPluginNames.contains(key)) {
                        throw new ServiceException(Status.ALERT_RULE_INVALID,
                                "channel override plugin is not a registered ALERT plugin: " + key);
                    }
                }

                JsonNode template = entry.getValue();
                if (!template.isInt()) {
                    throw new ServiceException(Status.ALERT_RULE_INVALID,
                            "channel override template id must be an integer");
                }
                validateTemplate(template.intValue());
            }
        }

        AlertRule sameName = ruleDao.queryByName(rule.getRuleName());
        if (sameName != null && !Objects.equals(sameName.getId(), id)) {
            throw new ServiceException(Status.ALERT_RULE_NAME_EXISTS);
        }

        rule.setUpdateTime(new Date());
        if (id == null) {
            rule.setCreateUserId(user.getId());
            rule.setCreateTime(new Date());
            ruleDao.insert(rule);
        } else {
            ruleDao.updateById(rule);
        }

        evaluator.invalidate();
        eventPublisher.publishEvent(new AlertMetadataChangedEvent(null, rule.getId()));
        return rule;
    }

    private void validateTemplate(Integer id) {
        if (id != null && templateDao.queryById(id) == null) {
            throw new ServiceException(Status.ALERT_TEMPLATE_NOT_FOUND);
        }
    }

    @Override
    @Transactional
    public void delete(User user, int id) {
        requireMutation(user, get(id));
        ruleDao.deleteById(id);
        eventPublisher.publishEvent(new AlertMetadataChangedEvent(null, id));

        evaluator.invalidate();
    }

    @Override
    @Transactional
    public AlertRule toggle(User user, int id, boolean enabled) {
        if (!enabled) {
            AlertRule rule = get(id);
            requireMutation(user, rule);
            rule.setEnabled(false);
            ruleDao.updateById(rule);
            eventPublisher.publishEvent(new AlertMetadataChangedEvent(null, id));
            evaluator.invalidate();
            return rule;
        }
        ObjectNode patch = JSONUtils.parseObject("{}", ObjectNode.class);
        patch.put("enabled", enabled);
        return save(user, id, patch);
    }

    @Override
    public List<AlertRule> dryRun(AlertContext context) {
        if (context.getAlertType() == null) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "alertType");
        }
        return evaluator.evaluate(new AlertTriggerEvent(context));
    }
}
