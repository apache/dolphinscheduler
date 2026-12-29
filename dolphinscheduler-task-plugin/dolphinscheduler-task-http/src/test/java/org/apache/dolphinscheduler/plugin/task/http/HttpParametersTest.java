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

package org.apache.dolphinscheduler.plugin.task.http;

import org.apache.dolphinscheduler.common.utils.JSONUtils;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * http parameter
 */
public class HttpParametersTest {

    @Test
    public void testGenerator() {
        String paramData = "{\"localParams\":[],\"httpParams\":[],\"url\":\"https://www.baidu.com/\","
                + "\"httpMethod\":\"GET\",\"httpCheckCondition\":\"STATUS_CODE_DEFAULT\",\"condition\":\"\",\"connectTimeout\":\"10000\"}";
        HttpParameters httpParameters = JSONUtils.parseObject(paramData, HttpParameters.class);

        Assertions.assertEquals(10000, httpParameters.getConnectTimeout());
        Assertions.assertEquals("https://www.baidu.com/", httpParameters.getUrl());
        Assertions.assertEquals(HttpRequestMethod.GET, httpParameters.getHttpRequestMethod());
        Assertions.assertEquals(HttpCheckCondition.STATUS_CODE_DEFAULT, httpParameters.getHttpCheckCondition());
        Assertions.assertEquals("", httpParameters.getCondition());

    }

    @Test
    public void testCheckParameters() {
        String paramData = "{\"localParams\":[],\"httpParams\":[],\"url\":\"https://www.baidu.com/\","
                + "\"httpMethod\":\"GET\",\"httpCheckCondition\":\"STATUS_CODE_DEFAULT\",\"condition\":\"\",\"connectTimeout\":\"10000\"}";
        HttpParameters httpParameters = JSONUtils.parseObject(paramData, HttpParameters.class);

        Assertions.assertTrue(httpParameters.checkParameters());
        Assertions.assertEquals(10000, httpParameters.getConnectTimeout());
        Assertions.assertEquals("https://www.baidu.com/", httpParameters.getUrl());
        Assertions.assertEquals(HttpRequestMethod.GET, httpParameters.getHttpRequestMethod());
        Assertions.assertEquals(HttpCheckCondition.STATUS_CODE_DEFAULT, httpParameters.getHttpCheckCondition());
        Assertions.assertEquals("", httpParameters.getCondition());

    }

    @Test
    public void testCheckValues() {
        String paramData = "{\"localParams\":[],\"httpParams\":[],\"url\":\"https://www.baidu.com/\","
                + "\"httpMethod\":\"GET\",\"httpCheckCondition\":\"STATUS_CODE_DEFAULT\",\"condition\":\"\",\"connectTimeout\":\"10000\"}";
        HttpParameters httpParameters = JSONUtils.parseObject(paramData, HttpParameters.class);

        Assertions.assertTrue(httpParameters.checkParameters());
        Assertions.assertEquals(10000, httpParameters.getConnectTimeout());
        Assertions.assertEquals("https://www.baidu.com/", httpParameters.getUrl());
        Assertions.assertEquals(HttpRequestMethod.GET, httpParameters.getHttpRequestMethod());
        Assertions.assertEquals(HttpCheckCondition.STATUS_CODE_DEFAULT, httpParameters.getHttpCheckCondition());
        Assertions.assertEquals("", httpParameters.getCondition());
        Assertions.assertEquals(0, httpParameters.getResourceFilesList().size());
    }

    @Test
    public void testCheckParametersRejectsUntypedParam() {
        String paramData = "{\"httpParams\":[{\"prop\":\"untyped\",\"value\":\"value\"}],"
                + "\"url\":\"https://example.com/\",\"httpMethod\":\"GET\",\"connectTimeout\":\"10000\"}";
        HttpParameters httpParameters = JSONUtils.parseObject(paramData, HttpParameters.class);

        Assertions.assertFalse(httpParameters.checkParameters());
    }

    @Test
    public void testSocketKeepAliveDefaultFalse() {
        // historical task-params without the field must retain previous behaviour (disabled)
        String paramData = "{\"localParams\":[],\"httpParams\":[],\"url\":\"https://example.com/\","
                + "\"httpMethod\":\"GET\",\"httpCheckCondition\":\"STATUS_CODE_DEFAULT\",\"condition\":\"\",\"connectTimeout\":\"10000\"}";
        HttpParameters httpParameters = JSONUtils.parseObject(paramData, HttpParameters.class);

        Assertions.assertFalse(httpParameters.isSocketKeepAlive());
    }

    @Test
    public void testSocketKeepAliveRoundTrip() {
        HttpParameters httpParameters = new HttpParameters();
        httpParameters.setSocketKeepAlive(true);

        String serialized = JSONUtils.toJsonString(httpParameters);
        HttpParameters parsed = JSONUtils.parseObject(serialized, HttpParameters.class);

        Assertions.assertTrue(parsed.isSocketKeepAlive());
    }

}
