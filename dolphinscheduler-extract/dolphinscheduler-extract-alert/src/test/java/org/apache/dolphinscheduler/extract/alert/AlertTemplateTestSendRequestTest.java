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

package org.apache.dolphinscheduler.extract.alert;

import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.extract.alert.request.AlertTemplateTestSendRequest;
import org.apache.dolphinscheduler.extract.alert.request.AlertTestSendRequest;
import org.apache.dolphinscheduler.extract.base.RpcMethod;

import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class AlertTemplateTestSendRequestTest {

    @Test
    void templateRequestRoundTripsThroughRpcJson() throws Exception {
        AlertTemplateTestSendRequest request =
                new AlertTemplateTestSendRequest(1, "{}", "Title", "Body", AlertFormatType.MARKDOWN);
        Assertions.assertEquals(request,
                JSONUtils.parseObject(JSONUtils.toJsonString(request), AlertTemplateTestSendRequest.class));
        Assertions.assertNotNull(IAlertOperator.class
                .getMethod("sendTemplateTestAlert", AlertTemplateTestSendRequest.class).getAnnotation(RpcMethod.class));
    }

    @Test
    void optionalRawContextRoundTripsAndOldJsonKeepsItNull() {
        AlertTemplateTestSendRequest request = new AlertTemplateTestSendRequest(1, "{}", "Title", "Body",
                AlertFormatType.HTML, Collections.singletonMap("projectName", "Example project"));
        Assertions.assertEquals(request,
                JSONUtils.parseObject(JSONUtils.toJsonString(request), AlertTemplateTestSendRequest.class));
        AlertTemplateTestSendRequest old = JSONUtils.parseObject(
                "{\"pluginDefineId\":1,\"pluginInstanceParams\":\"{}\",\"renderedTitle\":\"Title\",\"renderedContent\":\"Body\",\"formatType\":\"HTML\"}",
                AlertTemplateTestSendRequest.class);
        Assertions.assertNull(old.getRawContext());
        Assertions.assertEquals(new AlertTemplateTestSendRequest(1, "{}", "Title", "Body", AlertFormatType.HTML), old);
        old.setRawContext(null);
        Assertions.assertEquals(old,
                JSONUtils.parseObject(JSONUtils.toJsonString(old), AlertTemplateTestSendRequest.class));
    }

    @Test
    void oldTestSendRequestRetainsItsOriginalJsonFieldsAndConstructor() {
        AlertTestSendRequest old = new AlertTestSendRequest(1, "[]");
        Assertions.assertEquals(2, JSONUtils.toMap(JSONUtils.toJsonString(old)).size());
        Assertions.assertEquals(old, JSONUtils.parseObject("{\"pluginDefineId\":1,\"pluginInstanceParams\":\"[]\"}",
                AlertTestSendRequest.class));
    }
}
