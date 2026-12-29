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
import org.apache.dolphinscheduler.api.service.AlertRuleService;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.List;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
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
@RequestMapping("alert-rules")
@RequiredArgsConstructor
@Tag(name = "AlertRule", description = "Alert management API")
public class AlertRuleController {

    private final AlertRuleService service;

    @GetMapping
    @Operation(summary = "Query alert rules", description = "Return a page of alert rules using the supplied search and filter values. All authenticated users can read this resource.")
    public Result<PageInfo<AlertRule>> page(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                            @RequestParam(defaultValue = "1") @Parameter(description = "Page number, starting at 1") int pageNo,
                                            @RequestParam(defaultValue = "20") @Parameter(description = "Maximum number of results per page") int pageSize,
                                            @RequestParam(required = false) @Parameter(description = "Name search text") String searchVal,
                                            @RequestParam(required = false) @Parameter(description = "Project code") Long projectCode,
                                            @RequestParam(required = false) @Parameter(description = "Rule scope: GLOBAL, PROJECT or WORKFLOW") AlertRuleScopeType scopeType,
                                            @RequestParam(required = false) @Parameter(description = "Filter by rule enabled state") Boolean enabled) {
        return Result.success(service.page(pageNo, pageSize, searchVal, projectCode, scopeType, enabled));
    }

    @GetMapping("{id}")
    @Operation(summary = "Get alert rule", description = "Return the configuration identified by its ID. Available to all authenticated users.")
    public Result<AlertRule> get(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                 @PathVariable @Parameter(description = "Resource ID") int id) {
        return Result.success(service.get(id));
    }

    @GetMapping("effective")
    @Operation(summary = "List effective alert rules", description = "Return enabled global, project and workflow rules that apply to the supplied project and optional workflow.")
    public Result<List<AlertRule>> effective(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                             @RequestParam @Parameter(description = "Project code") long projectCode,
                                             @RequestParam(required = false) @Parameter(description = "Workflow definition code") Long workflowCode) {
        return Result.success(service.effective(projectCode, workflowCode));
    }

    @PostMapping
    @Operation(summary = "Create alert rule", description = "Validate rule conditions, project permissions and the selected alert group grant before creating a rule. Global rules require a system administrator.")
    @OperatorLog(auditType = AuditType.ALARM_RULE_CREATE)
    public Result<AlertRule> create(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                    @RequestBody @Parameter(description = "Request payload") ObjectNode request) {
        return Result.success(service.save(user, null, request));
    }

    @PutMapping("{id}")
    @Operation(summary = "Update alert rule", description = "Update a rule after authorization and routing validation. Omitted optional fields are preserved; explicit null values clear them.")
    @OperatorLog(auditType = AuditType.ALARM_RULE_UPDATE)
    public Result<AlertRule> update(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                    @PathVariable @Parameter(description = "Resource ID") int id,
                                    @RequestBody @Parameter(description = "Request payload") ObjectNode request) {
        return Result.success(service.save(user, id, request));
    }

    @DeleteMapping("{id}")
    @Operation(summary = "Delete alert rule", description = "Delete a rule after checking global or project mutation permissions, then invalidate cached alert metadata.")
    @OperatorLog(auditType = AuditType.ALARM_RULE_DELETE)
    public Result<Void> delete(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                               @PathVariable @Parameter(description = "Resource ID") int id) {
        service.delete(user, id);
        return Result.success();
    }

    @PatchMapping("{id}/toggle")
    @Operation(summary = "Toggle alert rule", description = "Enable or disable an alert rule after checking mutation permissions and invalidate cached rule metadata.")
    @OperatorLog(auditType = AuditType.ALARM_RULE_TOGGLE)
    public Result<AlertRule> toggle(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                    @PathVariable @Parameter(description = "Resource ID") int id,
                                    @javax.validation.Valid @RequestBody @Parameter(description = "Request payload") ToggleRequest request) {
        return Result.success(service.toggle(user, id, request.getEnabled()));
    }

    @PostMapping("dry-run")
    @Operation(summary = "Evaluate alert rules without sending", description = "Return enabled rules matching a simulated event and context without creating or delivering alerts.")
    public Result<List<AlertRule>> dryRun(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                          @RequestBody @Parameter(description = "Simulated alert event and scalar context") AlertContext context) {
        return Result.success(service.dryRun(context));
    }

    @lombok.Data
    public static class ToggleRequest {

        @javax.validation.constraints.NotNull
        private Boolean enabled;
    }
}
