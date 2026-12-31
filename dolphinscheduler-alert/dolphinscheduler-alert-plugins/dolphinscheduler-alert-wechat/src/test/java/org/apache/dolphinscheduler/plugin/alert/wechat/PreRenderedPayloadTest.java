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

package org.apache.dolphinscheduler.plugin.alert.wechat;

import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import org.apache.http.HttpVersion;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpEntityEnclosingRequestBase;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClientBuilder;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.message.BasicStatusLine;
import org.apache.http.util.EntityUtils;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import com.fasterxml.jackson.databind.JsonNode;

class PreRenderedPayloadTest {

    @Test
    void operatorEndpointOverrideUsesConfiguredOrigin() throws Exception {
        String property = "dolphinscheduler.alert.endpoint.wechat";
        String old = System.getProperty(property);
        System.setProperty(property, "http://127.0.0.1:18080/wechat/");
        try {
            sendsRenderedContentWithoutLegacyFormatting();
            AlertData chat = AlertData.builder().preRendered(true).renderedTitle("chat")
                    .renderedContent("local app chat").formatType(AlertFormatType.TEXT).build();
            Assertions.assertEquals("local app chat",
                    send(chat, WeChatType.APPCHAT).path("text").path("content").asText());
        } finally {
            if (old == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, old);
            }
        }
    }

    @Test
    void sendsRenderedContentWithoutLegacyFormatting() throws Exception {
        for (AlertFormatType format : new AlertFormatType[]{AlertFormatType.MARKDOWN, AlertFormatType.TEXT,
                AlertFormatType.HTML}) {
            AlertData data = AlertData.builder().preRendered(true).title("legacy").content("invalid legacy JSON")
                    .renderedTitle("Rendered title").renderedContent("raw **<value>** \" quote").formatType(format)
                    .build();
            JsonNode payload = send(data);
            Assertions.assertEquals(data.getRenderedContent(),
                    payload.path(data.getFormatType() == AlertFormatType.MARKDOWN ? "markdown" : "text").path("content")
                            .asText());
        }
    }

    @Test
    void legacyDataRetainsItsOriginalFormatting() throws Exception {
        AlertData data = new AlertData(1, "Legacy title", "[{\"key\":\"value\"}]", null, 0);
        JsonNode payload = send(data);
        Assertions.assertTrue(payload.path("markdown").path("content").asText().contains("key:value"));
    }

    private JsonNode send(AlertData data) throws Exception {
        return send(data, WeChatType.APP);
    }

    private JsonNode send(AlertData data, WeChatType type) throws Exception {
        Map<String, String> config = new HashMap<>();
        config.put(WeChatAlertParamsConstants.NAME_ENTERPRISE_WE_CHAT_AGENT_ID, "100");
        config.put(WeChatAlertParamsConstants.NAME_ENTERPRISE_WE_CHAT_CORP_ID, "corp");
        config.put(WeChatAlertParamsConstants.NAME_ENTERPRISE_WE_CHAT_SECRET, "secret");
        config.put(WeChatAlertParamsConstants.NAME_ENTERPRISE_WE_CHAT_USERS, "user");
        config.put(WeChatAlertParamsConstants.NAME_ENTERPRISE_WE_CHAT_SEND_TYPE, type.getDescp());
        config.put(org.apache.dolphinscheduler.alert.api.AlertConstants.NAME_SHOW_TYPE, "markdown");
        AtomicReference<String> wire = new AtomicReference<>();
        CloseableHttpClient client = Mockito.mock(CloseableHttpClient.class);
        HttpClientBuilder builder = Mockito.mock(HttpClientBuilder.class);
        Mockito.when(builder.setRetryHandler(Mockito.any())).thenReturn(builder);
        Mockito.when(builder.build()).thenReturn(client);
        Mockito.when(client.execute(Mockito.any(HttpUriRequest.class))).thenAnswer(call -> {
            HttpUriRequest request = call.getArgument(0);
            Assertions.assertTrue(request.getURI().toString().startsWith(
                    System.getProperty("dolphinscheduler.alert.endpoint.wechat", "https://qyapi.weixin.qq.com")));
            CloseableHttpResponse received = Mockito.mock(CloseableHttpResponse.class);
            Mockito.when(received.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
            String response = "{\"errcode\":0,\"errmsg\":\"ok\"}";
            if (request instanceof HttpEntityEnclosingRequestBase) {
                wire.set(EntityUtils.toString(((HttpEntityEnclosingRequestBase) request).getEntity(),
                        StandardCharsets.UTF_8));
            } else {
                response = "{\"access_token\":\"token\"}";
            }
            Mockito.when(received.getEntity()).thenReturn(new StringEntity(response, StandardCharsets.UTF_8));
            return received;
        });
        try (MockedStatic<HttpClients> clients = Mockito.mockStatic(HttpClients.class)) {
            clients.when(HttpClients::custom).thenReturn(builder);
            Assertions.assertTrue(new WeChatSender(config).sendEnterpriseWeChat(data).isSuccess());
        }
        return JSONUtils.parseObject(wire.get(), JsonNode.class);
    }
}
