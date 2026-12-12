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

package org.apache.dolphinscheduler.server.master.utils;

import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.script.ScriptException;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class SwitchTaskUtilsTest {

    @Test
    public void testGenerateContentWithTaskParams() {
        String content = "${test}==1";
        Map<String, Property> globalParams = new HashMap<>();
        Map<String, Property> varParams = new HashMap<>();
        Assertions.assertDoesNotThrow(
                () -> SwitchTaskUtils.generateContentWithTaskParams(content, globalParams, varParams));

        globalParams.put("test", new Property("test", Direct.IN, DataType.INTEGER, "1"));
        String result = SwitchTaskUtils.generateContentWithTaskParams(content, globalParams, varParams);
        Assertions.assertEquals("1==1", result);
    }

    @Test
    public void testIllegalCondition() {
        String content = "java.lang.Runtime.getRuntime().exec(\"bash /tmp/shell\")";
        Map<String, Property> globalParams = new HashMap<>();
        Map<String, Property> varParams = new HashMap<>();
        globalParams.put("test", new Property("test", Direct.IN, DataType.INTEGER, "1"));
        Assertions.assertDoesNotThrow(() -> {
            SwitchTaskUtils.generateContentWithTaskParams(content, globalParams, varParams);
        });

        String cmd = "bash /tmp/shell";
        String cmdContent = "java.lang.Runtime.getRuntime().exec(${cmd})";
        globalParams.put("cmd", new Property("cmd", Direct.IN, DataType.VARCHAR, cmd));

        Assertions.assertThrowsExactly(RuntimeException.class, () -> {
            String script = SwitchTaskUtils.generateContentWithTaskParams(cmdContent, globalParams, varParams);
            SwitchTaskUtils.evaluate(script);
        });

        String contentWithUnicode =
                "\\\\u006a\\\\u0061\\\\u0076\\\\u0061\\\\u002e\\\\u006c\\\\u0061\\\\u006e\\\\u0067\\\\u002e\\\\u0052\\\\u0075\\\\u006e\\\\u0074\\\\u0069\\\\u006d\\\\u0065.getRuntime().exec(${cmd})";
        Assertions.assertThrowsExactly(ScriptException.class, () -> {
            String script = SwitchTaskUtils.generateContentWithTaskParams(contentWithUnicode, globalParams, varParams);
            SwitchTaskUtils.evaluate(script);
        });

    }

    @Test
    public void testIncludes() throws ScriptException {
        String content = "['abc','def'].includes('abc')";
        boolean result = SwitchTaskUtils.evaluate(content);
        Assertions.assertTrue(result);

        SwitchTaskUtils.evaluate(SwitchTaskUtils.NASHORN_POLYFILL_ARRAY_PROTOTYPE_INCLUDES);
        result = SwitchTaskUtils.evaluate(content);
        Assertions.assertTrue(result);
    }

    @Test
    public void testApostropheInDoubleQuotedLiteral() throws ScriptException {
        String expected = "\"O'Reilly\" == \"O'Reilly\"";
        Assertions.assertTrue(SwitchTaskUtils.evaluate(expected));

        Map<String, Property> globalParams = new HashMap<>();
        globalParams.put("publisher", new Property("publisher", Direct.IN, DataType.VARCHAR, "O'Reilly"));
        String actual = SwitchTaskUtils.generateContentWithTaskParams(
                "${publisher} == \"O'Reilly\"", globalParams, new HashMap<>());
        Assertions.assertEquals(expected, actual);
        Assertions.assertTrue(SwitchTaskUtils.evaluate(actual));
    }

    @Test
    public void testSingleQuotedLiteralStillNormalized() throws ScriptException {
        Map<String, Property> globalParams = new HashMap<>();
        globalParams.put("publisher", new Property("publisher", Direct.IN, DataType.VARCHAR, "O'Reilly"));
        String actual = SwitchTaskUtils.generateContentWithTaskParams(
                "${publisher} == 'O\\'Reilly'", globalParams, new HashMap<>());
        Assertions.assertEquals("\"O'Reilly\" == \"O'Reilly\"", actual);
        Assertions.assertTrue(SwitchTaskUtils.evaluate(actual));
    }

    /**
     * Integration-style coverage of the full switch branch selection flow:
     * conditions are generated from task params and evaluated in order, the
     * first matching branch wins, and no match falls through to default.
     */
    @Test
    public void testSwitchBranchSelectionWithApostropheLiteral() throws ScriptException {
        List<String> conditions = Arrays.asList(
                "${publisher} == \"Penguin\"",
                "${publisher} == \"O'Reilly\"",
                "${publisher} == 'O\\'Reilly'");

        Map<String, Property> globalParams = new HashMap<>();
        globalParams.put("publisher", new Property("publisher", Direct.IN, DataType.VARCHAR, "O'Reilly"));
        Assertions.assertEquals(1, selectBranch(conditions, globalParams));

        globalParams.put("publisher", new Property("publisher", Direct.IN, DataType.VARCHAR, "Penguin"));
        Assertions.assertEquals(0, selectBranch(conditions, globalParams));

        globalParams.put("publisher", new Property("publisher", Direct.IN, DataType.VARCHAR, "Other"));
        Assertions.assertEquals(-1, selectBranch(conditions, globalParams));
    }

    private int selectBranch(List<String> conditions, Map<String, Property> globalParams) throws ScriptException {
        for (int i = 0; i < conditions.size(); i++) {
            String script = SwitchTaskUtils.generateContentWithTaskParams(
                    conditions.get(i), globalParams, new HashMap<>());
            if (SwitchTaskUtils.evaluate(script)) {
                return i;
            }
        }
        return -1;
    }

}
