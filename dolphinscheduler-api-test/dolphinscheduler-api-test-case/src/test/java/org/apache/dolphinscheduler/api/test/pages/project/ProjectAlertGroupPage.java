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

package org.apache.dolphinscheduler.api.test.pages.project;

import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.utils.RequestClient;

import java.util.List;
import java.util.Map;

public final class ProjectAlertGroupPage {

    private final Map<String, String> headers;
    private final RequestClient client = new RequestClient();

    public ProjectAlertGroupPage(String sessionId) {
        headers = Map.of("sessionId", sessionId);
    }

    public HttpResponse list(long project) {
        return client.get("/projects/" + project + "/alert-groups", headers, Map.of());
    }

    public HttpResponse sync(long project, List<Integer> groups) {
        return client.postJson("/projects/" + project + "/alert-groups", headers, Map.of("alertGroupIds", groups));
    }
}
