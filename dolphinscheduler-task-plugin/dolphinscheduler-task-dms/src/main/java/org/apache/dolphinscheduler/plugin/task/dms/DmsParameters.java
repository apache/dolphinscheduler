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

package org.apache.dolphinscheduler.plugin.task.dms;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import lombok.Data;

import com.amazonaws.services.databasemigrationservice.model.Tag;
import com.fasterxml.jackson.databind.JsonNode;

@Data
public class DmsParameters extends AbstractParameters {

    private Boolean isRestartTask = false;
    private Boolean isJsonFormat = false;
    private String jsonData;
    private String replicationTaskIdentifier;
    private String sourceEndpointArn;
    private String targetEndpointArn;
    private String replicationInstanceArn;
    private String migrationType;
    private String tableMappings;
    private String replicationTaskSettings;
    private Date cdcStartTime;
    private String cdcStartPosition;
    private String cdcStopPosition;
    private List<Tag> tags;
    private String taskData;
    private String resourceIdentifier;
    private String replicationTaskArn;
    private String startReplicationTaskType;

    private List<ResourceInfo> resourceList;

    @Override
    public List<ResourceInfo> getResourceFilesList() {
        return Boolean.TRUE.equals(isRestartTask) ? Collections.emptyList() : resourceList;
    }

    @Override
    public List<String> requiredResourcePaths() {
        if (Boolean.TRUE.equals(isRestartTask)) {
            return Collections.emptyList();
        }
        String mappings = tableMappings;
        String settings = replicationTaskSettings;
        if (Boolean.TRUE.equals(isJsonFormat) && jsonData != null) {
            JsonNode request;
            try {
                request = JSONUtils.parseObject(jsonData, JsonNode.class);
            } catch (IllegalArgumentException e) {
                // A template may only become valid JSON after the Worker substitutes parameters.
                return Collections.emptyList();
            }
            if (request == null) {
                return Collections.emptyList();
            }
            mappings = request.path("TableMappings").asText();
            settings = request.path("ReplicationTaskSettings").asText();
        }
        return Stream.of(mappings, settings)
                .filter(value -> value != null && value.startsWith("file://"))
                .filter(value -> !value.contains("${") && !value.contains("$["))
                .map(value -> value.substring("file://".length()))
                .collect(Collectors.toList());
    }

    @Override
    public boolean checkParameters() {
        boolean flag;
        if (isJsonFormat) {
            flag = jsonData != null;
        } else if (isRestartTask) {
            flag = replicationTaskArn != null;
        } else {
            flag = sourceEndpointArn != null && targetEndpointArn != null && replicationInstanceArn != null
                    && migrationType != null && replicationTaskIdentifier != null && tableMappings != null;
        }
        return flag;
    }

}
