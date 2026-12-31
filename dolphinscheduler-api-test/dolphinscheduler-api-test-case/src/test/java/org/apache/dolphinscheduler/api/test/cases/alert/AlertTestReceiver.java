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

import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.shaded.org.awaitility.Awaitility;
import org.testcontainers.shaded.org.awaitility.core.ConditionTimeoutException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;

/** Owns one mature receiver container and polls its inspection API for actual deliveries. */
@Slf4j
abstract class AlertTestReceiver implements AutoCloseable {

    static final String LOOPBACK_HOST = "127.0.0.1";
    static final String DOCKER_HOST = "host.docker.internal";
    static final String JSON_CONTENT_TYPE = "application/json";
    static final String FORM_CONTENT_TYPE = "application/x-www-form-urlencoded";
    static final String TEXT_CONTENT_TYPE = "text/plain";
    static final Duration STARTUP_TIMEOUT = Duration.ofSeconds(60);
    static final Duration DELIVERY_TIMEOUT = Duration.ofSeconds(90);
    static final Duration POLL_INTERVAL = Duration.ofMillis(200);

    protected final GenericContainer<?> container;
    private final int deliveryPort;
    private final int adminPort;
    private final Duration deliveryTimeout;
    private final OkHttpClient httpClient = new OkHttpClient.Builder()
            .callTimeout(Duration.ofSeconds(10)).build();
    private Set<CapturedAlertDelivery> previousDeliveries = Collections.emptySet();
    private boolean closed;

    AlertTestReceiver(GenericContainer<?> container, int deliveryPort, int adminPort, Duration timeout) {
        this.container = container;
        this.deliveryPort = deliveryPort;
        this.adminPort = adminPort;
        this.deliveryTimeout = timeout;
        if (Boolean.getBoolean("m1_chip")) {
            container.withCreateContainerCmdModifier(command -> command.withPlatform("linux/arm64"));
        }
    }

    void start() throws IOException {
        container.start();
        log.info("Started alert receiver image={}, container={}, endpoint={}:{}", container.getDockerImageName(),
                container.getContainerId(), getHost(), getPort());
    }

    String getHost() {
        return System.getProperty("alert.receiver.host",
                Boolean.getBoolean("local") ? LOOPBACK_HOST : DOCKER_HOST);
    }

    int getPort() {
        return container.getMappedPort(deliveryPort);
    }

    String getAdminBaseUrl() {
        return "http://" + container.getHost() + ":" + container.getMappedPort(adminPort);
    }

    boolean isRunning() {
        return container.isRunning();
    }

    void clear() throws IOException {
        previousDeliveries = new HashSet<>(deliveries());
    }

    CapturedAlertDelivery take(String marker) {
        AtomicReference<List<CapturedAlertDelivery>> observed = new AtomicReference<>(Collections.emptyList());
        try {
            Optional<CapturedAlertDelivery> found = Awaitility.await().pollInterval(POLL_INTERVAL)
                    .atMost(deliveryTimeout).until(() -> {
                        List<CapturedAlertDelivery> current = deliveries();
                        observed.set(current);
                        return current.stream().filter(delivery -> !previousDeliveries.contains(delivery))
                                .filter(delivery -> delivery.contains(marker)).findFirst();
                    }, Optional::isPresent);
            log.info("Observed alert delivery protocol={}, method={}, path={}, marker={}", found.get().getProtocol(),
                    found.get().getMethod(), found.get().getPath(), marker);
            return found.get();
        } catch (ConditionTimeoutException exception) {
            String summaries = observed.get().stream().map(CapturedAlertDelivery::rawSummary)
                    .collect(Collectors.joining("\n"));
            log.error("Alert delivery timed out image={}, marker={}, observed={}", container.getDockerImageName(),
                    marker, summaries);
            throw new AssertionError("No delivery containing " + marker + " within " + deliveryTimeout
                    + "; image=" + container.getDockerImageName() + "; observed:\n" + summaries
                    + "\nContainer logs:\n" + container.getLogs(), exception);
        }
    }

    abstract List<CapturedAlertDelivery> deliveries() throws IOException;

    protected JsonNode request(String method, String path, Object payload) throws IOException {
        RequestBody body = payload == null ? null
                : RequestBody.create(JSONUtils.toJsonString(payload),
                        MediaType.parse(JSON_CONTENT_TYPE));
        Request request = new Request.Builder().url(getAdminBaseUrl() + path).method(method, body).build();
        try (Response response = httpClient.newCall(request).execute()) {
            String text = response.body().string();
            if (!response.isSuccessful()) {
                log.error("Receiver inspection failed image={}, method={}, path={}, status={}, response={}",
                        container.getDockerImageName(), method, path, response.code(), text);
                throw new IOException(method + " " + request.url() + " returned HTTP " + response.code() + ": " + text);
            }
            return text.isEmpty() ? NullNode.getInstance() : JSONUtils.parseObject(text, JsonNode.class);
        }
    }

    protected static Map<String, String> headers(JsonNode node) {
        Map<String, String> values = new LinkedHashMap<>();
        node.fields().forEachRemaining(entry -> {
            if (entry.getValue().isArray()) {
                List<String> parts = new ArrayList<>();
                entry.getValue().forEach(value -> parts.add(value.asText()));
                values.put(entry.getKey(), String.join(", ", parts));
            } else {
                values.put(entry.getKey(), entry.getValue().asText());
            }
        });
        return values;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        log.info("Stopping alert receiver image={}, container={}", container.getDockerImageName(),
                container.getContainerId());
        try {
            container.stop();
        } finally {
            httpClient.dispatcher().executorService().shutdown();
            httpClient.connectionPool().evictAll();
        }
    }
}
