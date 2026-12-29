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

package org.apache.dolphinscheduler.alert.rpc;

import org.apache.dolphinscheduler.alert.service.AlertSender;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.extract.alert.request.AlertSendResponse;
import org.apache.dolphinscheduler.extract.alert.request.AlertTemplateTestSendRequest;

import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

class AlertOperatorImplTest {

    @Test
    void forwardsTemplateTestSendWithoutChangingRenderedPayload() {
        AlertSender sender = Mockito.mock(AlertSender.class);
        AlertOperatorImpl operator = new AlertOperatorImpl();
        ReflectionTestUtils.setField(operator, "alertSender", sender);
        AlertSendResponse expected = AlertSendResponse.success(Collections.emptyList());
        java.util.Map<String, Object> context = Collections.singletonMap("projectName", "Example project");
        Mockito.when(sender.syncTemplateTestSend(1, "{}", "Title", "<b>Content</b>", AlertFormatType.HTML, context))
                .thenReturn(expected);
        Assertions.assertSame(expected, operator.sendTemplateTestAlert(
                new AlertTemplateTestSendRequest(1, "{}", "Title", "<b>Content</b>", AlertFormatType.HTML, context)));
    }
}
