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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AlertEndpointConfigTest {

    @Test
    void slackProductionDefaultStaysStrictAndOperatorOverrideCannotEscapeOrigin() {
        String key = "dolphinscheduler.alert.endpoint.slack";
        String old = System.getProperty(key);
        System.clearProperty(key);
        try {
            assertTrue(AlertEndpointConfig.allowedSlackWebhook("https://hooks.slack.com/services/test"));
            assertFalse(AlertEndpointConfig.allowedSlackWebhook("http://127.0.0.1:18080/slack/test"));
            assertFalse(AlertEndpointConfig.allowedSlackWebhook("https://evil.test/services/test"));
            System.setProperty(key, "http://127.0.0.1:18080/slack/");
            assertTrue(AlertEndpointConfig.allowedSlackWebhook("http://127.0.0.1:18080/slack/test"));
            assertFalse(AlertEndpointConfig.allowedSlackWebhook("http://127.0.0.1:18080@evil.test/slack/test"));
            assertFalse(AlertEndpointConfig.allowedSlackWebhook("http://127.0.0.1:18081/slack/test"));
            assertFalse(AlertEndpointConfig.allowedSlackWebhook("http://127.0.0.1:18080/other/test"));
        } finally {
            if (old == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, old);
            }
        }
    }
}
