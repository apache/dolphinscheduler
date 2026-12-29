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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import com.fasterxml.jackson.databind.JsonNode;

/** Queries alerts accepted by the official Alertmanager API rather than a mock response. */
final class AlertManagerReceiver extends AlertTestReceiver {

    static final String IMAGE = "prom/alertmanager:v0.28.1";
    static final int HTTP_PORT = 9093;
    static final String ALERTS_PATH = "/api/v2/alerts";

    AlertManagerReceiver() {
        super(new GenericContainer<>(DockerImageName.parse(IMAGE)).withExposedPorts(HTTP_PORT)
                .withCopyFileToContainer(
                        MountableFile.forClasspathResource("docker/basic/alertmanager/alertmanager.yml"),
                        "/etc/alertmanager/alertmanager.yml")
                .withCommand("--config.file=/etc/alertmanager/alertmanager.yml", "--cluster.listen-address=")
                .waitingFor(Wait.forHttp("/-/ready").forPort(HTTP_PORT)).withStartupTimeout(STARTUP_TIMEOUT),
                HTTP_PORT, HTTP_PORT, DELIVERY_TIMEOUT);
    }

    @Override
    List<CapturedAlertDelivery> deliveries() throws IOException {
        List<CapturedAlertDelivery> deliveries = new ArrayList<>();
        for (JsonNode alert : request("GET", ALERTS_PATH, null)) {
            String body = JSONUtils.toJsonString(Map.of("labels", alert.get("labels"),
                    "annotations", alert.get("annotations")));
            deliveries.add(CapturedAlertDelivery.builder().protocol(CapturedAlertDelivery.Protocol.HTTP)
                    .method("GET").path(ALERTS_PATH).decodedUri(ALERTS_PATH)
                    .body(body).build());
        }
        return deliveries;
    }
}
