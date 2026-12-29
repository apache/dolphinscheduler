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

package org.apache.dolphinscheduler.plugin.alert.script;

import org.apache.dolphinscheduler.alert.api.AlertData;
import org.apache.dolphinscheduler.alert.api.AlertInfo;
import org.apache.dolphinscheduler.alert.api.AlertResult;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;

import java.util.Collections;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.Mockito;

class PreRenderedPayloadTest {

    @Test
    void passesRenderedArgumentsDirectlyToTheScriptSender() {
        verifyArguments(AlertData.builder().preRendered(true).title("old").content("old")
                .renderedTitle("rendered title").renderedContent("rendered content").formatType(AlertFormatType.TEXT)
                .build(),
                "rendered title", "rendered content");
    }

    @Test
    void legacyScriptKeepsItsOriginalArguments() {
        verifyArguments(new AlertData(1, "legacy title", "legacy content", null, 0), "legacy title", "legacy content");
    }

    private void verifyArguments(AlertData data, String title, String content) {
        try (
                MockedConstruction<ScriptSender> senders =
                        Mockito.mockConstruction(ScriptSender.class, (sender, context) -> Mockito
                                .when(sender.sendScriptAlert(title, content)).thenReturn(AlertResult.success()))) {
            Assertions.assertTrue(new ScriptAlertChannel().process(AlertInfo.builder().alertData(data)
                    .alertParams(Collections.singletonMap("param", "value")).build()).isSuccess());
            Mockito.verify(senders.constructed().get(0)).sendScriptAlert(title, content);
        }
    }
}
