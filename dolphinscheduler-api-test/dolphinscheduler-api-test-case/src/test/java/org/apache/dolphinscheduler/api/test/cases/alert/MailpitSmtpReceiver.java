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

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import com.fasterxml.jackson.databind.JsonNode;

/** Real SMTP/MIME handling is delegated to Mailpit; assertions use its message API. */
final class MailpitSmtpReceiver extends AlertTestReceiver {

    static final String IMAGE = "axllent/mailpit:v1.27.4";
    static final int SMTP_PORT = 1025;
    static final int API_PORT = 8025;

    MailpitSmtpReceiver() {
        super(new GenericContainer<>(DockerImageName.parse(IMAGE)).withExposedPorts(SMTP_PORT, API_PORT)
                .withEnv("MP_DISABLE_VERSION_CHECK", "true")
                .withEnv("MP_SMTP_DISABLE_RDNS", "true")
                .waitingFor(Wait.forHttp("/api/v1/messages").forPort(API_PORT))
                .withStartupTimeout(STARTUP_TIMEOUT), SMTP_PORT, API_PORT, DELIVERY_TIMEOUT);
    }

    @Override
    List<CapturedAlertDelivery> deliveries() throws IOException {
        List<CapturedAlertDelivery> deliveries = new ArrayList<>();
        for (JsonNode summary : request("GET", "/api/v1/messages", null).get("messages")) {
            String id = summary.get("ID").asText();
            JsonNode message = request("GET", "/api/v1/message/" + id, null);
            CapturedAlertDelivery.CapturedAlertDeliveryBuilder delivery = CapturedAlertDelivery.builder()
                    .protocol(CapturedAlertDelivery.Protocol.SMTP).method("DATA").path("").decodedUri("")
                    .subject(message.get("Subject").asText()).htmlBody(message.get("HTML").asText())
                    .textBody(message.get("Text").asText())
                    .body(message.get("Text").asText() + "\n" + message.get("HTML").asText())
                    .headers(headers(request("GET", "/api/v1/message/" + id + "/headers", null)));
            for (JsonNode recipient : message.get("To")) {
                delivery.recipient(recipient.get("Address").asText());
            }
            deliveries.add(delivery.build());
        }
        return deliveries;
    }
}
