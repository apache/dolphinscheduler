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

public final class AlertRulePage {

    private final Map<String, String> headers;
    private final RequestClient client = new RequestClient();

    public AlertRulePage(String sessionId) {
        headers = Map.of("sessionId", sessionId);
    }

    public HttpResponse create(Map<String, Object> body) {
        return client.postJson("/alert-rules", headers, body);
    }

    public HttpResponse update(int id, Map<String, Object> body) {
        return client.putJson("/alert-rules/" + id, headers, body);
    }

    public HttpResponse get(int id) {
        return client.get("/alert-rules/" + id, headers, Map.of());
    }

    public HttpResponse page(Map<String, Object> filter) {
        return client.get("/alert-rules", headers, filter);
    }

    public HttpResponse delete(int id) {
        return client.delete("/alert-rules/" + id, headers, Map.of());
    }

    public HttpResponse toggle(int id, boolean enabled) {
        return client.patchJson("/alert-rules/" + id + "/toggle", headers, Map.of("enabled", enabled));
    }

    public HttpResponse effective(long project) {
        return client.get("/alert-rules/effective", headers, Map.of("projectCode", project));
    }

    public HttpResponse dryRun(Map<String, Object> context) {
        return client.postJson("/alert-rules/dry-run", headers, context);
    }
}
