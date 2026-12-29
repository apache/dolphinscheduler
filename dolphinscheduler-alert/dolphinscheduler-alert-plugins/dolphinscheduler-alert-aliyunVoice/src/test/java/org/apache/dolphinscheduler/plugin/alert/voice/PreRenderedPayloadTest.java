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

package org.apache.dolphinscheduler.plugin.alert.voice;

import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertInfo;
import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

import com.aliyun.dyvmsapi20170525.Client;
import com.aliyun.dyvmsapi20170525.models.SingleCallByTtsRequest;
import com.aliyun.dyvmsapi20170525.models.SingleCallByTtsResponse;
import com.aliyun.dyvmsapi20170525.models.SingleCallByTtsResponseBody;

class PreRenderedPayloadTest {

    @Test
    void operatorEndpointSelectsLocalHttpProtocol() throws Exception {
        String key = "dolphinscheduler.alert.endpoint.aliyunvoice";
        String old = System.getProperty(key);
        System.setProperty(key, "http://127.0.0.1:18080");
        try {
            renderedTextAndJsonBecomeTtsParameters();
        } finally {
            if (old == null) {
                System.clearProperty(key);
            } else {
                System.setProperty(key, old);
            }
        }
    }

    @Test
    void renderedTextAndJsonBecomeTtsParameters() throws Exception {
        AlertData text = AlertData.builder().preRendered(true).renderedTitle("title").renderedContent("message")
                .formatType(AlertFormatType.TEXT).build();
        Assertions.assertEquals("message", JSONUtils.toMap(send(text)).get("content"));
        text.setFormatType(AlertFormatType.JSON);
        text.setRenderedContent("{\"custom\":\"value\"}");
        Assertions.assertEquals(text.getRenderedContent(), send(text));
    }

    @Test
    void legacyVoiceDoesNotAddTemplateParameters() throws Exception {
        Assertions.assertNull(send(new AlertData(1, "title", "legacy", null, 0)));
    }

    private String send(AlertData data) throws Exception {
        AtomicReference<String> tts = new AtomicReference<>();
        try (MockedConstruction<Client> clients = Mockito.mockConstruction(Client.class, (client, context) -> {
            com.aliyun.teaopenapi.models.Config config =
                    (com.aliyun.teaopenapi.models.Config) context.arguments().get(0);
            Assertions.assertEquals(
                    System.getProperty("dolphinscheduler.alert.endpoint.aliyunvoice") == null ? "example.test"
                            : "127.0.0.1:18080",
                    config.endpoint);
            Assertions.assertEquals(
                    System.getProperty("dolphinscheduler.alert.endpoint.aliyunvoice") == null ? null : "http",
                    config.protocol);
            Mockito.when(client.singleCallByTtsWithOptions(Mockito.any(), Mockito.any())).thenAnswer(call -> {
                tts.set(((SingleCallByTtsRequest) call.getArgument(0)).getTtsParam());
                return new SingleCallByTtsResponse()
                        .setBody(new SingleCallByTtsResponseBody().setCode("OK").setCallId("call"));
            });
        })) {
            Map<String, String> params = new HashMap<>();
            params.put(VoiceAlertConstants.NAME_CALLED_NUMBER, "10000000000");
            params.put(VoiceAlertConstants.NAME_TTS_CODE, "tts");
            params.put(VoiceAlertConstants.NAME_ACCESS_KEY_ID, "id");
            params.put(VoiceAlertConstants.NAME_ACCESS_KEY_SECRET, "secret");
            params.put(VoiceAlertConstants.NAME_ADDRESS, "example.test");
            AlertInfo info = AlertInfo.builder().alertData(data).alertParams(params).build();
            AlertResult result = new VoiceAlertChannel().process(info);
            Assertions.assertTrue(result.isSuccess());
        }
        return tts.get();
    }
}
