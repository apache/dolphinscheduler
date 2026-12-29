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

package org.apache.dolphinscheduler.api.test.cases.alert;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import javax.mail.Message;
import javax.mail.Session;
import javax.mail.Transport;
import javax.mail.internet.InternetAddress;
import javax.mail.internet.MimeBodyPart;
import javax.mail.internet.MimeMessage;
import javax.mail.internet.MimeMultipart;

import org.junit.jupiter.api.Test;

/** Self-contained receiver integration tests: Docker only, no DolphinScheduler process or fixed host ports. */
class AlertTestReceiverTest {

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @Test
    void wireMockCapturesJsonFormsAndCaseInsensitiveHeaders() throws Exception {
        try (WireMockAlertReceiver receiver = new WireMockAlertReceiver(0, Duration.ofSeconds(5))) {
            receiver.start();
            send(receiver, "POST", "/http?event=a%20b", "application/json", "{\"text\":\"你好 + json\"}");
            CapturedAlertDelivery json = receiver.take("你好");
            assertEquals(CapturedAlertDelivery.Protocol.HTTP, json.getProtocol());
            assertEquals("POST", json.getMethod());
            assertEquals("/http", json.getPath());
            assertEquals("/http?event=a b", json.getDecodedUri());
            assertEquals("application/json", json.getHeader("content-TYPE"));
            assertTrue(json.hasHeader("CONTENT-type"));
            assertEquals("{\"text\":\"你好 + json\"}", json.getBody());
            assertThrows(UnsupportedOperationException.class, () -> json.getHeaders().put("modified", "value"));

            receiver.clear();
            assertTrue(receiver.deliveries().isEmpty());
            send(receiver, "POST", "/http", "Application/X-WWW-Form-Urlencoded; charset=UTF-8",
                    "message=form+body%2B%0Aline");
            assertEquals("message=form body+\nline", receiver.take("form body").getBody());
        }
    }

    @Test
    void wireMockReturnsExactProviderResponsesAndRejectsUnmatchedRequests() throws Exception {
        try (WireMockAlertReceiver receiver = new WireMockAlertReceiver(0, Duration.ofSeconds(5))) {
            receiver.start();
            assertEquals("ok", send(receiver, "POST", "/slack/test", "application/json", "{}").body());
            HttpResponse<String> token = send(receiver, "GET", "/wechat/cgi-bin/gettoken?corpid=local", null, null);
            assertEquals("local-token",
                    JSONUtils.toJsonNode(JSONUtils.toMap(token.body())).get("access_token").asText());
            assertEquals(200,
                    send(receiver, "POST", "/wechat/cgi-bin/appchat/send", "application/json", "{}").statusCode());
            assertTrue(send(receiver, "POST", "/", "application/json", "{}").body().contains("\"Code\":\"OK\""));
            for (String path : List.of("/wechat/cgi-bin/message/send", "/dingtalk", "/feishu",
                    "/telegram/botlocal-token/sendMessage", "/webex", "/pagerduty", "/script")) {
                assertEquals(200, send(receiver, "POST", path, "application/json", "{}").statusCode(), path);
            }
            assertEquals(10, receiver.deliveries().size());
            assertEquals(404, send(receiver, "GET", "/unknown", null, null).statusCode());
            AssertionError failure = assertThrows(AssertionError.class, receiver::deliveries);
            assertTrue(failure.getMessage().contains("Unmatched WireMock request"));
            receiver.clear();
            assertTrue(receiver.deliveries().isEmpty());
        }
    }

    @Test
    void receiverReportsObservedPayloadOnTimeoutAndClosesIdempotently() throws Exception {
        WireMockAlertReceiver receiver = new WireMockAlertReceiver(0, Duration.ofMillis(400));
        try (WireMockAlertReceiver ignored = receiver) {
            receiver.start();
            send(receiver, "POST", "/http", "text/plain", "observed-marker");
            AssertionError failure = assertThrows(AssertionError.class, () -> receiver.take("missing-marker"));
            assertTrue(failure.getMessage().contains("missing-marker"));
            assertTrue(failure.getMessage().contains("observed-marker"));
            assertTrue(failure.getMessage().contains(WireMockAlertReceiver.IMAGE));
        }
        receiver.close();
        assertFalse(receiver.isRunning());
    }

    @Test
    void mailpitAcceptsRealSmtpMimeRecipientsAndDotStuffedText() throws Exception {
        try (MailpitSmtpReceiver receiver = new MailpitSmtpReceiver()) {
            receiver.start();
            Properties properties = new Properties();
            properties.setProperty("mail.smtp.host", receiver.container.getHost());
            properties.setProperty("mail.smtp.port", Integer.toString(receiver.getPort()));
            properties.setProperty("mail.smtp.connectiontimeout", "5000");
            properties.setProperty("mail.smtp.timeout", "5000");
            MimeMessage message = new MimeMessage(Session.getInstance(properties));
            message.setFrom(new InternetAddress("sender@example.test"));
            message.setRecipient(Message.RecipientType.TO, new InternetAddress("receiver@example.test"));
            message.setSubject("邮件 receiver-marker", "UTF-8");
            MimeBodyPart text = new MimeBodyPart();
            text.setText(".first\r\n..second\r\nreceiver-marker", "UTF-8");
            MimeBodyPart html = new MimeBodyPart();
            html.setContent("<p>&lt;safe&gt; receiver-marker</p>", "text/html; charset=UTF-8");
            MimeMultipart parts = new MimeMultipart("alternative");
            parts.addBodyPart(text);
            parts.addBodyPart(html);
            message.setContent(parts);
            Transport.send(message);

            CapturedAlertDelivery delivery = receiver.take("receiver-marker");
            assertEquals(CapturedAlertDelivery.Protocol.SMTP, delivery.getProtocol());
            assertEquals("邮件 receiver-marker", delivery.getSubject());
            assertEquals(List.of("receiver@example.test"), delivery.getRecipients());
            assertTrue(delivery.getTextBody().startsWith(".first"));
            assertTrue(delivery.getTextBody().contains("..second"));
            assertTrue(delivery.getHtmlBody().contains("&lt;safe&gt;"));
            assertTrue(delivery.getHeader("to").contains("receiver@example.test"));
            receiver.clear();
            assertThrows(UnsupportedOperationException.class, () -> delivery.getRecipients().add("other"));
        }
    }

    @Test
    void alertManagerAcceptsValidAlertsTracksUpdatesAndRejectsInvalidPayloads() throws Exception {
        try (AlertManagerReceiver receiver = new AlertManagerReceiver()) {
            receiver.start();
            List<Map<String, Object>> payload = List.of(Map.of("labels", Map.of("alertname", "manager-marker"),
                    "annotations", Map.of("description", "original")));
            assertEquals(200, send(receiver, "POST", AlertManagerReceiver.ALERTS_PATH,
                    "application/json", JSONUtils.toJsonString(payload)).statusCode());
            assertTrue(receiver.take("manager-marker").getBody().contains("original"));
            receiver.clear();
            List<Map<String, Object>> updated = List.of(Map.of("labels", Map.of("alertname", "manager-marker"),
                    "annotations", Map.of("description", "updated")));
            assertEquals(200, send(receiver, "POST", AlertManagerReceiver.ALERTS_PATH,
                    "application/json", JSONUtils.toJsonString(updated)).statusCode());
            assertTrue(receiver.take("manager-marker").getBody().contains("updated"));
            assertEquals(400,
                    send(receiver, "POST", AlertManagerReceiver.ALERTS_PATH, "application/json", "{}").statusCode());
        }
    }

    private HttpResponse<String> send(AlertTestReceiver receiver, String method, String path,
                                      String contentType, String body) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(receiver.getAdminBaseUrl() + path))
                .timeout(Duration.ofSeconds(5));
        if (contentType != null) {
            request.header("Content-Type", contentType);
        }
        return client.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }
}
