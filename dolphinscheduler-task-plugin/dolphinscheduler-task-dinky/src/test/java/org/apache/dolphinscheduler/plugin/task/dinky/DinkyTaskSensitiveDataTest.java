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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.log.SensitiveDataConverter;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;

import java.util.Arrays;

import org.junit.jupiter.api.Test;

class DinkyTaskSensitiveDataTest {

    @Test
    void testMaskSensitiveLocalParamsInSerializedDinkyParameters() {
        DinkyParameters parameters = new DinkyParameters();
        parameters.setAddress("http://localhost:8888");
        parameters.setTaskId("1");
        parameters.setLocalParams(Arrays.asList(
                Property.builder()
                        .prop("access-key")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("access-secret-value")
                        .build(),
                Property.builder()
                        .prop("secret-key")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("secret-value")
                        .build(),
                Property.builder()
                        .prop("ordinary-param")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("ordinary-value")
                        .build()));

        String serializedParams = JSONUtils.toPrettyJsonString(parameters);
        String maskedLog = SensitiveDataConverter.maskSensitiveData(serializedParams);

        assertTrue(maskedLog.contains("\"prop\" : \"access-key\""));
        assertTrue(maskedLog.contains("\"prop\" : \"secret-key\""));
        assertTrue(maskedLog.contains("\"value\" : \"******\""));
        assertTrue(maskedLog.contains("\"prop\" : \"ordinary-param\""));
        assertTrue(maskedLog.contains("\"value\" : \"ordinary-value\""));
        assertFalse(maskedLog.contains("access-secret-value"));
        assertFalse(maskedLog.contains("secret-value"));

        // Masking is for the log representation only; the task parameters remain unchanged.
        assertEquals("access-secret-value", parameters.getLocalParams().get(0).getValue());
        assertEquals("secret-value", parameters.getLocalParams().get(1).getValue());
        assertEquals("ordinary-value", parameters.getLocalParams().get(2).getValue());
    }
}
