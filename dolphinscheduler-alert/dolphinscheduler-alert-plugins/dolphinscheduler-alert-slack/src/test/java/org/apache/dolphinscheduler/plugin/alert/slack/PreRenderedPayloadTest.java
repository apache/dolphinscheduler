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

package org.apache.dolphinscheduler.plugin.alert.slack;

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
        String property = "dolphinscheduler.alert.endpoint.slack";
        String old = System.getProperty(property);
        System.setProperty(property, "http://127.0.0.1:18080/slack/");
        try {
            sendsRenderedContentWithoutLegacyFormatting();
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
                    .renderedTitle("Report *literal* <@U012AB3CD> & \"quote\" \\test ```code``` _under_ ~strike~")
                    .renderedContent("raw **<value>** \" quote").formatType(format)
                    .build();
            JsonNode payload = send(data);
            Assertions.assertEquals(data.getRenderedTitle() + "\n" + data.getRenderedContent(),
                    payload.path("text").asText());
            Assertions.assertFalse(payload.path("mrkdwn").asBoolean());
            Assertions.assertEquals("none", payload.path("parse").asText());
            JsonNode title = payload.path("blocks").get(0).path("text");
            Assertions.assertEquals("plain_text", title.path("type").asText());
            Assertions.assertFalse(title.path("emoji").asBoolean());
            Assertions.assertEquals(data.getRenderedTitle(), title.path("text").asText());
            JsonNode body = payload.path("blocks").get(1).path("text");
            Assertions.assertEquals(format == AlertFormatType.MARKDOWN ? "mrkdwn" : "plain_text",
                    body.path("type").asText());
            Assertions.assertEquals(data.getRenderedContent(), body.path("text").asText());
            Assertions.assertFalse(payload.has("attachments"));
        }
    }

    @Test
    void longMarkdownRemainsIntactInOneAttachment() throws Exception {
        String prefix = String.join("", java.util.Collections.nCopies(2995, "x"));
        String code = String.join("", java.util.Collections.nCopies(4000, "x"));
        for (String content : new String[]{prefix + "\n<https://example.org|details>",
                "`" + code + "`", prefix + " *some critical label*",
                "```java\n" + code + "\n```", String.join("", java.util.Collections.nCopies(3100, "🚨"))}) {
            String title = "Report *literal* <@U012AB3CD> & \"quote\" \\test ```code```";
            AlertData data = AlertData.builder().preRendered(true).renderedTitle(title)
                    .renderedContent(content).formatType(AlertFormatType.MARKDOWN).build();
            JsonNode payload = send(data);
            Assertions.assertEquals(title + "\n" + content, payload.path("text").asText());
            Assertions.assertFalse(payload.path("mrkdwn").asBoolean());
            Assertions.assertEquals("none", payload.path("parse").asText());
            Assertions.assertEquals(1, payload.path("blocks").size());
            JsonNode titleBlock = payload.path("blocks").get(0).path("text");
            Assertions.assertEquals("plain_text", titleBlock.path("type").asText());
            Assertions.assertFalse(titleBlock.path("emoji").asBoolean());
            Assertions.assertEquals(title, titleBlock.path("text").asText());
            Assertions.assertEquals(1, payload.path("attachments").size());
            JsonNode attachment = payload.path("attachments").get(0);
            Assertions.assertEquals(content, attachment.path("text").asText());
            Assertions.assertEquals(1, attachment.path("mrkdwn_in").size());
            Assertions.assertEquals("text", attachment.path("mrkdwn_in").get(0).asText());
        }
    }

    @Test
    void exactly3000MarkdownCodePointsUseOneIntactBodySection() throws Exception {
        String content = String.join("", java.util.Collections.nCopies(3000, "🚨"));
        AlertData data = AlertData.builder().preRendered(true).renderedTitle("Title")
                .renderedContent(content).formatType(AlertFormatType.MARKDOWN).build();
        JsonNode payload = send(data);
        Assertions.assertEquals(2, payload.path("blocks").size());
        JsonNode body = payload.path("blocks").get(1).path("text");
        Assertions.assertEquals("mrkdwn", body.path("type").asText());
        Assertions.assertEquals(content, body.path("text").asText());
        Assertions.assertFalse(payload.has("attachments"));
    }

    @Test
    void longNonMarkdownBodiesUsePlainUnicodeSafeSections() throws Exception {
        String content = String.join("", java.util.Collections.nCopies(3100, "🚨"));
        for (AlertFormatType format : new AlertFormatType[]{AlertFormatType.TEXT, AlertFormatType.HTML}) {
            AlertData data = AlertData.builder().preRendered(true).renderedTitle("Title")
                    .renderedContent(content).formatType(format).build();
            JsonNode payload = send(data);
            Assertions.assertEquals(3, payload.path("blocks").size());
            StringBuilder captured = new StringBuilder();
            for (int index = 0; index < payload.path("blocks").size(); index++) {
                JsonNode block = payload.path("blocks").get(index).path("text");
                Assertions.assertEquals("plain_text", block.path("type").asText());
                Assertions.assertFalse(block.path("emoji").asBoolean());
                String value = block.path("text").asText();
                Assertions.assertTrue(value.codePointCount(0, value.length()) <= 3000);
                if (index > 0) {
                    captured.append(value);
                }
            }
            Assertions.assertEquals(content, captured.toString());
            Assertions.assertFalse(payload.has("attachments"));
        }
    }

    @Test
    void legacyDataRetainsItsOriginalFormatting() throws Exception {
        AlertData data = new AlertData(1, "Legacy title", "[{\"key\":\"value\"}]", null, 0);
        JsonNode payload = send(data);
        Assertions.assertTrue(payload.path("attachments").get(0).path("text").asText().contains("value"));
    }

    private JsonNode send(AlertData data) throws Exception {
        Map<String, String> config = new HashMap<>();
        config.put(SlackParamsConstants.SLACK_WEB_HOOK_URL_NAME,
                System.getProperty("dolphinscheduler.alert.endpoint.slack", "https://hooks.slack.com/services/")
                        + "test");
        config.put(SlackParamsConstants.SLACK_BOT_NAME, "DS");
        AtomicReference<String> wire = new AtomicReference<>();
        CloseableHttpClient client = Mockito.mock(CloseableHttpClient.class);
        HttpClientBuilder builder = Mockito.mock(HttpClientBuilder.class);
        Mockito.when(builder.setRetryHandler(Mockito.any())).thenReturn(builder);
        Mockito.when(builder.build()).thenReturn(client);
        Mockito.when(client.execute(Mockito.any(HttpUriRequest.class))).thenAnswer(call -> {
            HttpUriRequest request = call.getArgument(0);
            Assertions.assertTrue(request.getURI().toString().startsWith(
                    System.getProperty("dolphinscheduler.alert.endpoint.slack", "https://hooks.slack.com/services/")));
            CloseableHttpResponse received = Mockito.mock(CloseableHttpResponse.class);
            Mockito.when(received.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
            String response = "ok";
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
            Assertions.assertEquals("ok", new SlackSender(config).sendMessage(data));
        }
        return JSONUtils.parseObject(wire.get(), JsonNode.class);
    }
}
