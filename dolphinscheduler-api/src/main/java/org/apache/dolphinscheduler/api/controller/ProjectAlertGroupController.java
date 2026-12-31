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

import org.apache.dolphinscheduler.api.service.ProjectAlertGroupService;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.dao.entity.AlertGroup;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.List;
import java.util.Set;

import lombok.Data;
import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("projects/{projectCode}/alert-groups")
@RequiredArgsConstructor
@Tag(name = "ProjectAlertGroup", description = "Alert management API")
public class ProjectAlertGroupController {

    private final ProjectAlertGroupService service;

    @GetMapping
    @Operation(summary = "List project alert groups", description = "Return alert groups granted to a project through unified project resource authorization.")
    public Result<List<AlertGroup>> list(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                         @PathVariable @Parameter(description = "Project code") long projectCode) {
        return Result.success(service.list(user, projectCode));
    }

    /**
     * Replaces the granted set through the same authorization service as the generic resource endpoint.
     */
    @PostMapping
    @Operation(summary = "Replace project alert group grants", description = "Replace the project's granted alert groups through unified project resource authorization. Requires administrator access.")
    public Result<List<AlertGroup>> sync(@RequestAttribute(Constants.SESSION_USER) @Parameter(hidden = true) User user,
                                         @PathVariable @Parameter(description = "Project code") long projectCode,
                                         @RequestBody @Parameter(description = "Request payload") SyncRequest request) {
        return Result.success(service.sync(user, projectCode, request.getAlertGroupIds()));
    }

    @Data
    public static class SyncRequest {

        private Set<Integer> alertGroupIds;
    }
}
