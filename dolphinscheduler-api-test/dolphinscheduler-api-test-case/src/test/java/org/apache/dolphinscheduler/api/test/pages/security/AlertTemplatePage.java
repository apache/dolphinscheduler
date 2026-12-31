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

import java.util.Map;

public final class AlertTemplatePage {

    private final Map<String, String> headers;
    private final RequestClient client = new RequestClient();

    public AlertTemplatePage(String sessionId) {
        headers = Map.of("sessionId", sessionId);
    }

    public HttpResponse create(Map<String, Object> body) {
        return client.postJson("/alert-templates", headers, body);
    }

    public HttpResponse update(int id, Map<String, Object> body) {
        return client.putJson("/alert-templates/" + id, headers, body);
    }

    public HttpResponse get(int id) {
        return client.get("/alert-templates/" + id, headers, Map.of());
    }

    public HttpResponse page(Map<String, Object> filter) {
        return client.get("/alert-templates", headers, filter);
    }

    public HttpResponse delete(int id) {
        return client.delete("/alert-templates/" + id, headers, Map.of());
    }

    public HttpResponse list() {
        return client.get("/alert-templates/list", headers, Map.of());
    }

    public HttpResponse variables(String type) {
        return client.get("/alert-templates/variables", headers, Map.of("alertType", type));
    }

    public HttpResponse clone(int id, String name) {
        return client.postJson("/alert-templates/" + id + "/clone", headers, Map.of("templateName", name));
    }

    public HttpResponse preview(Map<String, Object> body) {
        return client.postJson("/alert-templates/preview", headers, body);
    }

    public HttpResponse testSend(Map<String, Object> body) {
        return client.postJson("/alert-templates/test-send", headers, body);
    }
}
