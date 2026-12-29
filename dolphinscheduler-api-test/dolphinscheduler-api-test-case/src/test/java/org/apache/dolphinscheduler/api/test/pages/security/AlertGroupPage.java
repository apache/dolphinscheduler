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

public final class AlertGroupPage {

    private final Map<String, String> headers;
    private final RequestClient client = new RequestClient();

    public AlertGroupPage(String sessionId) {
        headers = Map.of("sessionId", sessionId);
    }

    public HttpResponse create(String name, int instance) {
        return client.post("/alert-groups", headers,
                Map.of("groupName", name, "alertInstanceIds", instance, "description", "Alert API test"));
    }

    public HttpResponse list() {
        return client.get("/alert-groups/list", headers, Map.of());
    }

    public HttpResponse update(int id, String name, int instance) {
        return client.put("/alert-groups/" + id, headers, Map.of("groupName", name, "alertInstanceIds", instance));
    }

    public HttpResponse delete(int id) {
        return client.delete("/alert-groups/" + id, headers, Map.of());
    }
}
