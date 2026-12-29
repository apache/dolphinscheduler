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

package org.apache.dolphinscheduler.api.test.pages.security;

import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.utils.RequestClient;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.util.Map;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.type.TypeReference;

public final class AlertPluginInstancePage {

    private final Map<String, String> headers;
    private final RequestClient client = new RequestClient();

    public AlertPluginInstancePage(String sessionId) {
        headers = Map.of("sessionId", sessionId);
    }

    public HttpResponse create(int plugin, String name, String params) {
        return client.post("/alert-plugin-instances", headers,
                Map.of("pluginDefineId", plugin, "instanceName", name, "pluginInstanceParams", descriptors(params)));
    }

    public HttpResponse list() {
        return client.get("/alert-plugin-instances/list", headers, Map.of());
    }

    public HttpResponse update(int id, String name, String params, Integer template, boolean clear) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("instanceName", name);
        body.put("pluginInstanceParams", descriptors(params));
        if (template != null) {
            body.put("defaultTemplateId", template);
        }
        body.put("clearDefaultTemplate", clear);
        return client.put("/alert-plugin-instances/" + id, headers, body);
    }

    public HttpResponse testSend(int plugin, int instance, int template) {
        return client.post("/alert-plugin-instances/test-send", headers, Map.of("pluginDefineId", plugin,
                "pluginInstanceId", instance, "templateId", template, "pluginInstanceParams", "[]"));
    }

    private String descriptors(String params) {
        Map<String, Object> values = JSONUtils.parseObject(params, new TypeReference<Map<String, Object>>() {
        });
        return JSONUtils.toJsonString(values.entrySet().stream().map(entry -> Map.of(
                "field", entry.getKey(), "title", entry.getKey(), "type", "input", "value", entry.getValue()))
                .collect(Collectors.toList()));
    }

    public HttpResponse delete(int id) {
        return client.delete("/alert-plugin-instances/" + id, headers, Map.of());
    }
}
