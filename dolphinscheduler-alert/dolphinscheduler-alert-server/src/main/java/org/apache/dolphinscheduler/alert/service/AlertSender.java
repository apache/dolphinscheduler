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

package org.apache.dolphinscheduler.alert.service;

import org.apache.dolphinscheduler.alert.api.AlertChannel;
import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.alert.config.AlertConfig;
import org.apache.dolphinscheduler.alert.plugin.AlertPluginManager;
import org.apache.dolphinscheduler.alert.template.RenderedAlert;
import org.apache.dolphinscheduler.common.enums.AlertStatus;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.AlertDao;
import org.apache.dolphinscheduler.dao.entity.Alert;
import org.apache.dolphinscheduler.dao.entity.AlertPluginInstance;
import org.apache.dolphinscheduler.extract.alert.request.AlertSendResponse;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;

@Slf4j
@Component
public class AlertSender extends AbstractEventSender<Alert> {

    private final AlertDao alertDao;

    private final AlertTemplateService alertTemplateService;

    public AlertSender(AlertDao alertDao,
                       AlertPluginManager alertPluginManager,
                       AlertConfig alertConfig, AlertTemplateService alertTemplateService) {
        super(alertPluginManager, alertConfig.getWaitTimeout());
        this.alertDao = alertDao;
        this.alertTemplateService = alertTemplateService;
    }

    /**
     * sync send alert handler
     *
     * @param alertGroupId alertGroupId
     * @param title        title
     * @param content      content
     * @return AlertSendResponseCommand
     */
    public AlertSendResponse syncHandler(int alertGroupId, String title, String content) {
        List<AlertPluginInstance> alertInstanceList = alertDao.listInstanceByAlertGroupId(alertGroupId);
        AlertData alertData = AlertData.builder()
                .content(content)
                .title(title)
                .build();

        boolean sendResponseStatus = true;
        List<AlertSendResponse.AlertSendResponseResult> sendResponseResults = new ArrayList<>();

        if (CollectionUtils.isEmpty(alertInstanceList)) {
            AlertSendResponse.AlertSendResponseResult alertSendResponseResult =
                    new AlertSendResponse.AlertSendResponseResult();
            String message = String.format("Alert GroupId %s send error : not found alert instance", alertGroupId);
            alertSendResponseResult.setSuccess(false);
            alertSendResponseResult.setMessage(message);
            sendResponseResults.add(alertSendResponseResult);
            log.error("Alert GroupId {} send error : not found alert instance", alertGroupId);
            return new AlertSendResponse(false, sendResponseResults);
        }

        for (AlertPluginInstance instance : alertInstanceList) {
            AlertResult alertResult = doSendEvent(instance, alertData);
            if (alertResult != null) {
                AlertSendResponse.AlertSendResponseResult alertSendResponseResult =
                        new AlertSendResponse.AlertSendResponseResult(
                                alertResult.isSuccess(),
                                alertResult.getMessage());
                sendResponseStatus = sendResponseStatus && alertSendResponseResult.isSuccess();
                sendResponseResults.add(alertSendResponseResult);
            }
        }

        return new AlertSendResponse(sendResponseStatus, sendResponseResults);
    }

    @Override
    public List<AlertPluginInstance> getAlertPluginInstanceList(Alert event) {
        return alertDao.listInstanceByAlertGroupId(event.getAlertGroupId());
    }

    @Override
    public AlertData getAlertData(Alert event) {
        if (event.getAlertType() == null) {
            log.error("Alert {} has null alertType, refusing to send. This indicates the Alert Server version "
                    + "is older than the Master that created the alert. Please upgrade the Alert Server first "
                    + "(see upgrade guide: Alert Server -> Master -> Worker).", event.getId());
            throw new IllegalArgumentException(
                    "Cannot build AlertData with null alertType for alert " + event.getId());
        }
        Map<String, Object> context = null;
        if (StringUtils.isNotBlank(event.getEventContext())) {
            context = Objects.requireNonNull(JSONUtils.parseObject(event.getEventContext(),
                    new TypeReference<Map<String, Object>>() {
                    }), "event_context must be a JSON object");
        }
        return AlertData.builder()
                .id(event.getId())
                .content(event.getContent())
                .log(event.getLog())
                .title(event.getTitle())
                .rawContext(context)
                .alertType(event.getAlertType().getCode())
                .build();
    }

    @Override
    protected AlertData prepareAlertData(Alert event, AlertPluginInstance instance, AlertData alertData) {
        if (alertData.getRawContext() == null) {
            return alertData;
        }
        Optional<AlertChannel> channel = alertPluginManager.getAlertChannel(instance.getPluginDefineId());
        if (!channel.isPresent()) {
            return alertData;
        }
        if (!channel.get().supportsPreRenderedAlerts()) {
            log.warn("Alert {} plugin instance {} does not support templates; sending its legacy payload",
                    event.getId(), instance.getId());
            return AlertData.builder().id(alertData.getId()).title(alertData.getTitle()).content(alertData.getContent())
                    .log(alertData.getLog()).alertType(alertData.getAlertType()).build();
        }
        String pluginName = alertPluginManager.getPluginName(instance.getPluginDefineId()).orElse("");
        RenderedAlert rendered = alertTemplateService.render(event, instance, pluginName, alertData.getRawContext());
        return AlertData.builder().id(alertData.getId()).alertType(alertData.getAlertType())
                .title(rendered.getTitle()).content(rendered.getContent())
                .renderedTitle(rendered.getTitle()).renderedContent(rendered.getContent())
                .formatType(rendered.getFormatType()).preRendered(true).explicitTemplate(rendered.isExplicitTemplate())
                .legacyContent(event.getContent()).rawContext(rendered.getRawContext())
                .log(rendered.isFallbackUsed() ? "Built-in template fallback: " + rendered.getRenderingError()
                        : rendered.isTruncated() ? "Rendered alert truncated at output limit" : null)
                .build();
    }

    @Override
    public Integer getEventId(Alert event) {
        return event.getId();
    }

    @Override
    public void onError(Alert event, String log) {
        alertDao.updateAlert(AlertStatus.EXECUTION_FAILURE, log, event.getId());
    }

    @Override
    public void onPartialSuccess(Alert event, String log) {
        alertDao.updateAlert(AlertStatus.EXECUTION_PARTIAL_SUCCESS, log, event.getId());
    }

    @Override
    public void onSuccess(Alert event, String log) {
        alertDao.updateAlert(AlertStatus.EXECUTION_SUCCESS, log, event.getId());
    }
}
