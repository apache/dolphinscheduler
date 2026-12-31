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

package org.apache.dolphinscheduler.plugin.alert.http;

import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.model.OkHttpRequestHeaderContentType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.util.HashMap;
import java.util.Map;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PreRenderedPayloadTest {

    @Test
    void postAndPutSendTheRenderedBodyWithTheMatchingMediaType() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            for (String verb : new String[]{"POST", "PUT"}) {
                for (AlertFormatType format : AlertFormatType.values()) {
                    server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));
                    Map<String, String> params = params(server.url("/alert").toString(), verb);
                    AlertData data = AlertData.builder().preRendered(true).explicitTemplate(true).formatType(format)
                            .renderedTitle("title").renderedContent("{\"content\":\"rendered\"}").build();
                    Assertions.assertTrue(new HttpSender(params).sendAlert(data).isSuccess());
                    RecordedRequest request = server.takeRequest();
                    Assertions.assertEquals(verb, request.getMethod());
                    Assertions.assertEquals(data.getRenderedContent(), request.getBody().readUtf8());
                    Assertions.assertEquals("secret", request.getHeader("X-Token"));
                    Assertions.assertEquals(data.getRenderedContent(), request.getHeader("X-Rendered"));
                    Assertions.assertTrue(request.getHeader("Content-Type").startsWith(format == AlertFormatType.JSON
                            ? "application/json"
                            : format == AlertFormatType.HTML ? "text/html" : "text/plain"));
                }
            }
        }
    }

    @Test
    void automaticPostAndPutKeepConfiguredEnvelopeAndContentType() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            for (String verb : new String[]{"POST", "PUT"}) {
                for (OkHttpRequestHeaderContentType type : OkHttpRequestHeaderContentType.values()) {
                    server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));
                    Map<String, String> params = params(server.url("/automatic").toString(), verb);
                    params.put(HttpAlertConstants.NAME_CONTENT_TYPE, type.getValue());
                    params.put(HttpAlertConstants.NAME_BODY_PARAMS, "{\"text\":\"${msg}\",\"token\":\"abc\"}");
                    AlertData data = AlertData.builder().preRendered(true).explicitTemplate(false)
                            .renderedContent("{\"message\":\"rendered\"}").formatType(AlertFormatType.JSON).build();
                    Assertions.assertTrue(new HttpSender(params).sendAlert(data).isSuccess());
                    RecordedRequest request = server.takeRequest();
                    Assertions.assertEquals(verb, request.getMethod());
                    Assertions.assertTrue(request.getHeader("Content-Type").startsWith(type.getValue()));
                    Assertions.assertEquals("secret", request.getHeader("X-Token"));
                    Assertions.assertEquals(data.getRenderedContent(), request.getHeader("X-Rendered"));
                    String body = request.getBody().readUtf8();
                    Assertions.assertEquals("abc", JSONUtils.toMap(body).get("token"));
                    Assertions.assertEquals(data.getRenderedContent(), JSONUtils.toMap(body).get("text"));
                }
            }
        }
    }

    @Test
    void automaticRenderingWithoutConfiguredBodySendsRawContent() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));
            Map<String, String> params = params(server.url("/raw").toString(), "POST");
            params.remove(HttpAlertConstants.NAME_BODY_PARAMS);
            AlertData data = AlertData.builder().preRendered(true).formatType(AlertFormatType.JSON)
                    .renderedContent("{\"raw\":true}").build();
            Assertions.assertTrue(new HttpSender(params).sendAlert(data).isSuccess());
            Assertions.assertEquals(data.getRenderedContent(), server.takeRequest().getBody().readUtf8());
        }
    }

    @Test
    void legacyPostStillUsesConfiguredBodyPlaceholders() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));
            AlertData legacy = new AlertData(1, "title", "legacy", null, 0);
            Assertions.assertTrue(
                    new HttpSender(params(server.url("/alert").toString(), "POST")).sendAlert(legacy).isSuccess());
            Assertions.assertEquals("legacy", JSONUtils.toMap(server.takeRequest().getBody().readUtf8()).get("old"));
        }
    }

    @Test
    void renderedGetUsesConfiguredUrlPlaceholders() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse().setResponseCode(200).setBody("ok"));
            AlertData data = AlertData.builder().preRendered(true).renderedContent("rendered <& body")
                    .formatType(AlertFormatType.TEXT).build();
            Assertions.assertTrue(new HttpSender(params(server.url("/alert").toString() + "?msg=${msg}", "GET"))
                    .sendAlert(data).isSuccess());
            Assertions.assertEquals(data.getRenderedContent(),
                    server.takeRequest().getRequestUrl().queryParameter("msg"));
        }
    }

    private Map<String, String> params(String url, String verb) {
        Map<String, String> params = new HashMap<>();
        params.put(HttpAlertConstants.NAME_URL, url);
        params.put(HttpAlertConstants.NAME_REQUEST_TYPE, verb);
        params.put(HttpAlertConstants.NAME_CONTENT_TYPE, OkHttpRequestHeaderContentType.APPLICATION_JSON.getValue());
        params.put(HttpAlertConstants.NAME_HEADER_PARAMS, "{\"X-Token\":\"secret\",\"X-Rendered\":\"${msg}\"}");
        params.put(HttpAlertConstants.NAME_BODY_PARAMS, "{\"old\":\"${msg}\"}");
        return params;
    }
}
