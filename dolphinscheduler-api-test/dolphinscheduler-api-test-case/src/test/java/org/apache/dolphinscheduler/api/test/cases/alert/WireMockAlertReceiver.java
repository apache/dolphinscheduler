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

import static org.apache.http.HttpStatus.SC_OK;

import org.apache.http.entity.ContentType;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.dockerjava.api.model.ExposedPort;
import com.github.dockerjava.api.model.PortBinding;
import com.github.dockerjava.api.model.Ports;

/** WireMock owns HTTP parsing, protocol responses and the request journal. */
final class WireMockAlertReceiver extends AlertTestReceiver {

    static final String IMAGE = "wiremock/wiremock:3.13.1";
    static final int CONTAINER_PORT = 8080;
    static final int DEFAULT_HTTP_PORT = 18080;
    static final String HTTP_PORT_PROPERTY = "alert.receiver.http-port";
    static final String SLACK_PATH = "/slack/";
    static final String WECHAT_PATH = "/wechat/cgi-bin/";
    static final String TELEGRAM_PATH = "/telegram/";

    WireMockAlertReceiver() {
        this(Integer.parseInt(System.getProperty(HTTP_PORT_PROPERTY, Integer.toString(DEFAULT_HTTP_PORT))),
                DELIVERY_TIMEOUT);
    }

    WireMockAlertReceiver(int hostPort, Duration timeout) {
        super(new GenericContainer<>(DockerImageName.parse(IMAGE)).withExposedPorts(CONTAINER_PORT)
                .waitingFor(Wait.forHttp("/__admin/health").forPort(CONTAINER_PORT))
                .withStartupTimeout(STARTUP_TIMEOUT), CONTAINER_PORT, CONTAINER_PORT, timeout);
        if (hostPort != 0) {
            container.withCreateContainerCmdModifier(command -> command.getHostConfig().withPortBindings(
                    new PortBinding(Ports.Binding.bindPort(hostPort), new ExposedPort(CONTAINER_PORT))));
        }
    }

    @Override
    void start() throws IOException {
        super.start();
        stub("POST", SLACK_PATH + ".*", TEXT_CONTENT_TYPE, "ok");
        stub("GET", WECHAT_PATH + "gettoken", JSON_CONTENT_TYPE,
                "{\"access_token\":\"local-token\",\"expires_in\":7200,\"errcode\":0}");
        stub("POST", WECHAT_PATH + "(message|appchat)/send", JSON_CONTENT_TYPE,
                "{\"errcode\":0,\"errmsg\":\"ok\"}");
        stub("POST", "/dingtalk", JSON_CONTENT_TYPE, "{\"errcode\":0,\"errmsg\":\"ok\"}");
        stub("POST", "/feishu", JSON_CONTENT_TYPE, "{\"code\":0,\"msg\":\"success\"}");
        stub("POST", TELEGRAM_PATH + "bot[^/]+/sendMessage", JSON_CONTENT_TYPE,
                "{\"ok\":true,\"result\":{\"message_id\":1}}");
        stub("POST", "/webex", JSON_CONTENT_TYPE, "{\"id\":\"local-message\"}");
        stub("POST", "/pagerduty", JSON_CONTENT_TYPE,
                "{\"status\":\"success\",\"message\":\"Event processed\",\"dedup_key\":\"local\"}");
        stub("POST", "/", JSON_CONTENT_TYPE,
                "{\"Code\":\"OK\",\"Message\":\"OK\",\"CallId\":\"local-call\",\"RequestId\":\"local-request\"}");
        stub("POST", "/(http|script)", JSON_CONTENT_TYPE, "{}");
    }

    private void stub(String method, String path, String contentType, String body) throws IOException {
        request("POST", "/__admin/mappings", Map.of("request", Map.of("method", method, "urlPathPattern", path),
                "response", Map.of("status", SC_OK, "headers", Map.of("Content-Type", contentType), "body", body)));
    }

    @Override
    void clear() throws IOException {
        request("DELETE", "/__admin/requests", null);
        super.clear();
    }

    @Override
    List<CapturedAlertDelivery> deliveries() throws IOException {
        List<CapturedAlertDelivery> deliveries = new ArrayList<>();
        for (JsonNode event : request("GET", "/__admin/requests", null).get("requests")) {
            JsonNode received = event.get("request");
            if (!event.get("wasMatched").asBoolean()) {
                throw new AssertionError("Unmatched WireMock request: " + received);
            }
            String uri = received.get("url").asText();
            String path = URI.create(uri).getPath();
            if (path.equals(WECHAT_PATH + "gettoken")) {
                continue;
            }
            Map<String, String> headers = headers(received.get("headers"));
            String body = received.path("body").asText();
            String contentType = headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase("Content-Type"))
                    .map(Map.Entry::getValue).findFirst().orElse("");
            if (!contentType.isEmpty()
                    && ContentType.parse(contentType).getMimeType().equalsIgnoreCase(FORM_CONTENT_TYPE)) {
                body = URLDecoder.decode(body, StandardCharsets.UTF_8);
            }
            deliveries.add(CapturedAlertDelivery.builder().protocol(CapturedAlertDelivery.Protocol.HTTP)
                    .method(received.get("method").asText()).path(path)
                    .decodedUri(URLDecoder.decode(uri, StandardCharsets.UTF_8)).headers(headers).body(body).build());
        }
        return deliveries;
    }
}
