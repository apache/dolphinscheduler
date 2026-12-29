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

package org.apache.dolphinscheduler.alert.api;

import java.net.URI;

/** Operator-only endpoint settings. REST plugin parameters never set these JVM properties. */
public final class AlertEndpointConfig {

    private AlertEndpointConfig() {
    }

    public static String endpoint(String channel, String production) {
        return System.getProperty("dolphinscheduler.alert.endpoint." + channel, production);
    }

    public static boolean allowedSlackWebhook(String webhook) {
        String prefix = System.getProperty("dolphinscheduler.alert.endpoint.slack");
        if (prefix == null) {
            return webhook.startsWith("https://hooks.slack.com/services/");
        }
        URI base = URI.create(prefix);
        URI target = URI.create(webhook);
        if (base.getHost() == null || !("http".equals(base.getScheme()) || "https".equals(base.getScheme()))) {
            throw new IllegalArgumentException("Invalid operator Slack endpoint: " + prefix);
        }
        return target.getUserInfo() == null && base.getScheme().equals(target.getScheme())
                && base.getHost().equals(target.getHost()) && base.getPort() == target.getPort()
                && target.getRawPath().startsWith(base.getRawPath());
    }
}
