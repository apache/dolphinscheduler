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

package org.apache.dolphinscheduler.api.controller;

import org.apache.dolphinscheduler.api.audit.OperatorLog;
import org.apache.dolphinscheduler.api.audit.enums.AuditType;
import org.apache.dolphinscheduler.api.dto.alert.AlertPreviewRequest;
import org.apache.dolphinscheduler.api.service.AlertTemplateService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.api.vo.AlertTemplatePreviewVO;
import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.List;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.node.ObjectNode;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("alert-templates")
@RequiredArgsConstructor
@Tag(name = "AlertTemplate", description = "Alert management API")
public class AlertTemplateController {

    private final AlertTemplateService service;

    @GetMapping
    @Operation(summary = "Query alert templates", description = "Return a page of alert templates using the supplied search and filter values. All authenticated users can read this resource.")
    public Result<PageInfo<AlertTemplate>> page(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                                @RequestParam(defaultValue = "1") @Parameter(description = "Page number, starting at 1") int pageNo,
                                                @RequestParam(defaultValue = "20") @Parameter(description = "Maximum number of results per page") int pageSize,
                                                @RequestParam(required = false) @Parameter(description = "Name search text") String searchVal,
                                                @RequestParam(required = false) @Parameter(description = "Alert event type; omit to include all types") AlertType alertType,
                                                @RequestParam(required = false) @Parameter(description = "Template output format") AlertFormatType formatType,
                                                @RequestParam(required = false) @Parameter(description = "Filter built-in or custom templates") Boolean isBuiltIn) {
        return Result.success(service.page(pageNo, pageSize, searchVal, alertType, formatType, isBuiltIn));
    }

    @GetMapping("list")
    @Operation(summary = "List alert templates", description = "Return all matching alert templates for selection by authenticated users.")
    public Result<List<AlertTemplate>> list(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                            @RequestParam(required = false) @Parameter(description = "Alert event type; omit to include all types") AlertType alertType,
                                            @RequestParam(required = false) @Parameter(description = "Template output format") AlertFormatType formatType,
                                            @RequestParam(required = false) @Parameter(description = "Filter built-in or custom templates") Boolean isBuiltIn) {
        return Result.success(service.list(alertType, formatType, isBuiltIn));
    }

    @GetMapping("{id}")
    @Operation(summary = "Get alert template", description = "Return the configuration identified by its ID. Available to all authenticated users.")
    public Result<AlertTemplate> get(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                     @PathVariable @Parameter(description = "Resource ID") int id) {
        return Result.success(service.get(id));
    }

    @GetMapping("variables")
    @Operation(summary = "List template variables", description = "Return variable definitions and samples for an alert type, or all supported fields when no alert type is supplied.")
    public Result<List<AlertFieldSchemaRegistry.FieldDefinition>> variables(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                                                            @RequestParam(required = false) @Parameter(description = "Alert event type; omit to include all types") AlertType alertType) {
        return Result.success(AlertFieldSchemaRegistry.getFields(alertType));
    }

    @PostMapping
    @Operation(summary = "Create alert template", description = "Validate and create a custom template owned by the caller.")
    @OperatorLog(auditType = AuditType.ALARM_TEMPLATE_CREATE)
    public Result<AlertTemplate> create(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                        @RequestBody @Parameter(description = "Request payload") ObjectNode request) {
        return Result.success(service.save(user, null, request));
    }

    @PutMapping("{id}")
    @Operation(summary = "Update alert template", description = "Validate and update a custom template. Built-in templates are immutable; only the creator or administrator may edit custom templates.")
    @OperatorLog(auditType = AuditType.ALARM_TEMPLATE_UPDATE)
    public Result<AlertTemplate> update(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                        @PathVariable @Parameter(description = "Resource ID") int id,
                                        @RequestBody @Parameter(description = "Request payload") ObjectNode request) {
        return Result.success(service.save(user, id, request));
    }

    @DeleteMapping("{id}")
    @Operation(summary = "Delete alert template", description = "Delete an authorized custom template. Built-in templates and templates referenced by a rule or plugin instance cannot be deleted.")
    @OperatorLog(auditType = AuditType.ALARM_TEMPLATE_DELETE)
    public Result<Void> delete(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                               @PathVariable @Parameter(description = "Resource ID") int id) {
        service.delete(user, id);
        return Result.success();
    }

    @PostMapping("{id}/clone")
    @Operation(summary = "Clone alert template", description = "Create a caller-owned custom copy of a built-in or custom template using a unique template name.")
    @OperatorLog(auditType = AuditType.ALARM_TEMPLATE_CREATE)
    public Result<AlertTemplate> cloneTemplate(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                               @PathVariable @Parameter(description = "Resource ID") int id,
                                               @RequestBody @Parameter(description = "Request payload") ObjectNode request) {
        return Result.success(service.cloneTemplate(user, id, request.path("templateName").asText()));
    }

    @PostMapping("preview")
    @Operation(summary = "Preview alert template", description = "Render an inline or saved template using mock data or an authorized historical workflow instance. Return rendering and truncation diagnostics.")
    public Result<AlertTemplatePreviewVO> preview(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                                  @RequestBody @Parameter(description = "Request payload") AlertPreviewRequest request) {
        return Result.success(service.preview(user, request));
    }

    @PostMapping("test-send")
    @Operation(summary = "Test alert template delivery", description = "Render a template and send it through a saved, authorized plugin instance using its canonical stored channel parameters.")
    public Result<AlertTemplatePreviewVO> testSend(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                                   @RequestBody @Parameter(description = "Request payload") AlertPreviewRequest request) {
        return Result.success(service.testSend(user, request));
    }
}
