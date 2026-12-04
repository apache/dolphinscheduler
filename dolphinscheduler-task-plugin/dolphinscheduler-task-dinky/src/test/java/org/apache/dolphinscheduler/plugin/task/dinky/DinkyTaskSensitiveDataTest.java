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

package org.apache.dolphinscheduler.plugin.task.dinky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DinkyTaskSensitiveDataTest {

    @Test
    void testMaskSensitiveLocalParamsInCopiedDinkyParameters() {
        DinkyParameters parameters = new DinkyParameters();
        parameters.setAddress("http://localhost:8888");
        parameters.setTaskId("1");
        parameters.setLocalParams(Arrays.asList(
                Property.builder()
                        .prop("access-key")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("access-secret!with,punctuation")
                        .build(),
                Property.builder()
                        .prop("secret-key")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("secret/value:with;punctuation")
                        .build(),
                Property.builder()
                        .prop("ordinary-param")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("ordinary-value")
                        .build()));

        DinkyParameters logParameters = DinkyTask.copyAndMaskSensitiveParameters(parameters);
        String maskedLog = JSONUtils.toPrettyJsonString(logParameters);

        assertNotSame(parameters, logParameters);
        assertTrue(maskedLog.contains("\"prop\" : \"access-key\""));
        assertTrue(maskedLog.contains("\"prop\" : \"secret-key\""));
        assertTrue(maskedLog.contains("\"value\" : \"******\""));
        assertTrue(maskedLog.contains("\"ordinary-value\""));
        assertEquals("access-secret!with,punctuation", parameters.getLocalParams().get(0).getValue());
        assertEquals("secret/value:with;punctuation", parameters.getLocalParams().get(1).getValue());
        assertEquals("ordinary-value", parameters.getLocalParams().get(2).getValue());
        assertEquals("******", logParameters.getLocalParams().get(0).getValue());
        assertEquals("******", logParameters.getLocalParams().get(1).getValue());
    }

    @Test
    void testMaskSensitiveVariablesInCopyAndPreserveValuesForDinky() {
        Map<String, String> variables = new HashMap<>();
        variables.put("accessKeyId", "AKIA:secret,with!punctuation");
        variables.put("secret.access.key", "another/secret:value;with,punctuation");
        variables.put("username", "ordinary-value");

        Map<String, String> logVariables = DinkyTask.copyAndMaskSensitiveVariables(variables);

        assertNotSame(variables, logVariables);
        assertEquals("******", logVariables.get("accessKeyId"));
        assertEquals("******", logVariables.get("secret.access.key"));
        assertEquals("ordinary-value", logVariables.get("username"));
        assertEquals("AKIA:secret,with!punctuation", variables.get("accessKeyId"));
        assertEquals("another/secret:value;with,punctuation", variables.get("secret.access.key"));
        assertEquals("ordinary-value", variables.get("username"));
    }
}
