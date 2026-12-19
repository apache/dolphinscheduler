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
import org.apache.dolphinscheduler.server.master.config.MasterConfig;
import org.apache.dolphinscheduler.server.master.engine.executor.plugin.switchtask.SwitchExpressionEvaluator;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.script.ScriptException;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

public class SwitchTaskUtilsTest {

    private static final SwitchExpressionEvaluator evaluator = new SwitchExpressionEvaluator(new MasterConfig());

    @AfterAll
    static void closeEvaluator() {
        evaluator.close();
    }

    static Stream<Arguments> stringVariableValues() {
        return Stream.of(
                Arguments.of("ACME \"Books\"", "${value} === 'ACME \"Books\"'"),
                Arguments.of("C:\\data\\books", "${value} === 'C:\\\\data\\\\books'"),
                Arguments.of("first\nsecond", "${value} === 'first\\nsecond'"),
                Arguments.of("\"Books\" in C:\\data", "${value} === '\"Books\" in C:\\\\data'"));
    }

    @ParameterizedTest
    @MethodSource("stringVariableValues")
    public void testPreservesStringVariableValue(String value, String condition) throws ScriptException {
        Map<String, Property> varParams = new HashMap<>();
        varParams.put("value", new Property("value", Direct.IN, DataType.VARCHAR, value));

        String expression = SwitchTaskUtils.generateContentWithTaskParams(condition, new HashMap<>(), varParams);
        Assertions.assertTrue(evaluator.evaluate(expression));
    }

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
    public void testApostropheAfterRegexWithDoubleQuote() throws ScriptException {
        Map<String, Property> globalParams = new HashMap<>();
        globalParams.put("publisher", new Property("publisher", Direct.IN, DataType.VARCHAR, "O'Reilly"));
        String condition = "/\"/.test(${publisher}) || ${publisher} == \"O'Reilly\"";

        String expression = SwitchTaskUtils.generateContentWithTaskParams(condition, globalParams, new HashMap<>());
        Assertions.assertTrue(evaluator.evaluate(expression));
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
            evaluator.evaluate(script);
        });

        String contentWithUnicode =
                "\\\\u006a\\\\u0061\\\\u0076\\\\u0061\\\\u002e\\\\u006c\\\\u0061\\\\u006e\\\\u0067\\\\u002e\\\\u0052\\\\u0075\\\\u006e\\\\u0074\\\\u0069\\\\u006d\\\\u0065.getRuntime().exec(${cmd})";
        Assertions.assertThrowsExactly(ScriptException.class, () -> {
            String script = SwitchTaskUtils.generateContentWithTaskParams(contentWithUnicode, globalParams, varParams);
            evaluator.evaluate(script);
        });

    }

    @Test
    public void testConcurrentEvaluations() throws Exception {
        ExecutorService callers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> match = callers.submit(() -> {
                start.await();
                return evaluator.evaluate("[1, 2].includes(1)");
            });
            Future<Boolean> mismatch = callers.submit(() -> {
                start.await();
                return evaluator.evaluate("[1, 2].includes(3)");
            });
            start.countDown();
            Assertions.assertTrue(match.get(10, TimeUnit.SECONDS));
            Assertions.assertFalse(mismatch.get(10, TimeUnit.SECONDS));
        } finally {
            callers.shutdownNow();
        }
    }

    @Test
    public void testIncludes() throws ScriptException {
        String content = "['abc','def'].includes('abc')";
        boolean result = evaluator.evaluate(content);
        Assertions.assertTrue(result);

        evaluator.evaluate(SwitchTaskUtils.NASHORN_POLYFILL_ARRAY_PROTOTYPE_INCLUDES);
        result = evaluator.evaluate(content);
        Assertions.assertTrue(result);
    }

}
