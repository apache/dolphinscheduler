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

package org.apache.dolphinscheduler.plugin.alert.prometheus;

import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.common.utils.FileUtils;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.net.InetSocketAddress;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;

class PrometheusAlertTimeTest {

    private final TimeZone defaultTimeZone = TimeZone.getDefault();

    @AfterEach
    void resetTimeZone() {
        TimeZone.setDefault(defaultTimeZone);
    }

    @Test
    void alertAheadOfUtcStartsNowAndIsNotSentAsResolved() throws Exception {
        assertStartsNowAndIsNotSentAsResolved("Asia/Shanghai");
    }

    @Test
    void alertInUtcStartsNowAndIsNotSentAsResolved() throws Exception {
        assertStartsNowAndIsNotSentAsResolved("UTC");
    }

    @Test
    void alertBehindUtcStartsNowAndIsNotSentAsResolved() throws Exception {
        assertStartsNowAndIsNotSentAsResolved("America/New_York");
    }

    private void assertStartsNowAndIsNotSentAsResolved(String timeZone) throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone(timeZone));

        Instant before = Instant.now().truncatedTo(ChronoUnit.MILLIS);
        JsonNode alert = sendAlert();
        Instant after = Instant.now();

        Instant startsAt = Instant.parse(alert.get("startsAt").asText());
        Assertions.assertFalse(startsAt.isBefore(before), startsAt + " is before " + before);
        Assertions.assertFalse(startsAt.isAfter(after), startsAt + " is after " + after);
        Assertions.assertFalse(alert.has("endsAt"), "an alert that has already ended is treated as resolved");
    }

    private JsonNode sendAlert() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            requestBody.set(FileUtils.readFile2Str(exchange.getRequestBody()));
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            Map<String, String> config = new HashMap<>();
            config.put(PrometheusAlertConstants.NAME_ALERT_MANAGER_URL,
                    "http://localhost:" + server.getAddress().getPort());
            AlertData alertData = new AlertData();
            alertData.setTitle("test title");
            alertData.setContent("[{\"id\":1}]");
            AlertResult result = new PrometheusAlertSender(config).sendMessage(alertData);
            Assertions.assertTrue(result.isSuccess(), result.getMessage());
            return JSONUtils.parseArray(requestBody.get()).get(0);
        } finally {
            server.stop(0);
        }
    }
}
