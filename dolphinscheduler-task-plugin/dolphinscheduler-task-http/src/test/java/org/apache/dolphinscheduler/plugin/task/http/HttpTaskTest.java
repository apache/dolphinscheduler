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

import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.EXIT_CODE_FAILURE;
import static org.apache.dolphinscheduler.plugin.task.api.TaskConstants.EXIT_CODE_SUCCESS;

import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;

import org.apache.commons.io.IOUtils;
import org.apache.http.HttpStatus;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Test HttpTask
 */
@ExtendWith(MockitoExtension.class)
public class HttpTaskTest {

    private static final String CONTENT_TYPE = "Content-Type";

    private static final String APPLICATION_JSON_VALUE = "application/json";

    private static final String DEFAULT_MOCK_PATH = "/test";

    private final List<MockWebServer> mockWebServers = new ArrayList<>();

    @AfterEach
    public void after() {
        mockWebServers.forEach(IOUtils::closeQuietly);
        mockWebServers.clear();
    }

    @Test
    public void testHandleCheckCodeDefaultSuccess() throws Exception {
        HttpTask getHttpTask = generateHttpTask(HttpRequestMethod.GET, HttpStatus.SC_OK);
        HttpTask postHttpTask = generateHttpTask(HttpRequestMethod.POST, HttpStatus.SC_OK);
        HttpTask putHttpTask = generateHttpTask(HttpRequestMethod.PUT, HttpStatus.SC_OK);
        HttpTask deleteHttpTask = generateHttpTask(HttpRequestMethod.DELETE, HttpStatus.SC_OK);
        getHttpTask.handle(null);
        postHttpTask.handle(null);
        putHttpTask.handle(null);
        deleteHttpTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_SUCCESS, getHttpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, postHttpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, putHttpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, deleteHttpTask.getExitStatusCode());
    }

    @Test
    public void testHandleCheckCodeDefaultError() throws Exception {
        HttpTask getHttpTask = generateHttpTask(HttpRequestMethod.GET, HttpStatus.SC_BAD_REQUEST);
        getHttpTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_FAILURE, getHttpTask.getExitStatusCode());
    }

    @Test
    public void testHandleCheckCodeCustom() throws Exception {
        String condition = HttpStatus.SC_CREATED + "";
        HttpTask httpTask = generateHttpTask(HttpRequestMethod.GET, HttpCheckCondition.STATUS_CODE_CUSTOM,
                condition, HttpStatus.SC_CREATED, "{\"status\": 201}");
        HttpTask httpErrorTask = generateHttpTask(HttpRequestMethod.GET, HttpCheckCondition.STATUS_CODE_CUSTOM,
                condition, HttpStatus.SC_OK, "");
        httpTask.handle(null);
        httpErrorTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_FAILURE, httpErrorTask.getExitStatusCode());
    }

    @Test
    public void testRequestParamWithoutParametersType() throws Exception {
        List<HttpProperty> httpParams = new ArrayList<>();
        httpParams.add(HttpProperty.builder().prop("untyped").value("value").build());

        for (HttpRequestMethod method : HttpRequestMethod.values()) {
            HttpTask task = generateHttpTask(DEFAULT_MOCK_PATH, method, null, httpParams, null,
                    HttpCheckCondition.STATUS_CODE_DEFAULT, "", HttpStatus.SC_OK, "");

            task.handle(null);

            Assertions.assertEquals(EXIT_CODE_SUCCESS, task.getExitStatusCode());
        }
    }

    @Test
    public void testCreatedResponsePreservesOutputBody() throws Exception {
        String responseBody = "{\"id\":42,\"status\":\"created\"}";
        HttpTask task = generateHttpTask(DEFAULT_MOCK_PATH, HttpRequestMethod.POST, "{\"name\":\"report\"}",
                new ArrayList<>(), null, HttpCheckCondition.STATUS_CODE_CUSTOM, "201",
                HttpStatus.SC_CREATED, responseBody);

        task.handle(null);

        Assertions.assertEquals("POST", getLatestMockWebServer().takeRequest(1, TimeUnit.SECONDS).getMethod());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, task.getExitStatusCode());
        String output = task.getParameters().getVarPool().get(0).getValue();
        Assertions.assertEquals(responseBody, new ObjectMapper().readTree(output).get("body").asText());
    }

    @Test
    public void testAcceptedResponseChecksActualBody() throws Exception {
        HttpTask task = generateHttpTask(DEFAULT_MOCK_PATH, HttpRequestMethod.POST, "{\"name\":\"report\"}",
                new ArrayList<>(), null, HttpCheckCondition.BODY_CONTAINS, "queued",
                HttpStatus.SC_ACCEPTED, "{\"id\":42,\"status\":\"queued\"}");

        task.handle(null);

        Assertions.assertEquals(EXIT_CODE_SUCCESS, task.getExitStatusCode());
    }

    @Test
    public void testNonOkResponsePreservesBodyAndDefaultStatusCheck() throws Exception {
        for (int statusCode : new int[]{HttpStatus.SC_CREATED, HttpStatus.SC_BAD_REQUEST,
                HttpStatus.SC_INTERNAL_SERVER_ERROR}) {
            String responseBody = "{\"message\":\"details\"}";
            HttpTask task = generateHttpTask(DEFAULT_MOCK_PATH, HttpRequestMethod.GET, "",
                    new ArrayList<>(), null, HttpCheckCondition.STATUS_CODE_DEFAULT, "",
                    statusCode, responseBody);

            task.handle(null);

            Assertions.assertEquals(EXIT_CODE_FAILURE, task.getExitStatusCode());
            String output = task.getParameters().getVarPool().get(0).getValue();
            Assertions.assertEquals(responseBody, new ObjectMapper().readTree(output).get("body").asText());
        }
    }

    @Test
    public void testErrorResponseBodyChecksUseActualContent() throws Exception {
        for (int statusCode : new int[]{HttpStatus.SC_BAD_REQUEST, HttpStatus.SC_INTERNAL_SERVER_ERROR}) {
            for (HttpCheckCondition check : new HttpCheckCondition[]{HttpCheckCondition.BODY_CONTAINS,
                    HttpCheckCondition.BODY_NOT_CONTAINS}) {
                for (String body : new String[]{"{\"status\":\"success\"}", "{\"status\":\"error\"}", ""}) {
                    HttpTask task = generateHttpTask(HttpRequestMethod.GET, check, "success", statusCode, body);
                    task.handle(null);
                    boolean matches = check == HttpCheckCondition.BODY_CONTAINS
                            ? body.contains("success")
                            : !body.contains("success");
                    int expected = !body.isEmpty() && matches ? EXIT_CODE_SUCCESS : EXIT_CODE_FAILURE;
                    Assertions.assertEquals(expected, task.getExitStatusCode(),
                            "status=" + statusCode + ", check=" + check + ", body=" + body);
                    String output = task.getParameters().getVarPool().get(0).getValue();
                    Assertions.assertEquals(body, new ObjectMapper().readTree(output).get("body").asText());
                }
            }
        }
    }

    @Test
    public void testNoContentResponsePreservesEmptyBody() throws Exception {
        HttpTask task = generateHttpTask(HttpRequestMethod.DELETE, HttpCheckCondition.STATUS_CODE_CUSTOM,
                "204", HttpStatus.SC_NO_CONTENT, "");

        task.handle(null);

        Assertions.assertEquals(EXIT_CODE_SUCCESS, task.getExitStatusCode());
        String output = task.getParameters().getVarPool().get(0).getValue();
        Assertions.assertEquals("", new ObjectMapper().readTree(output).get("body").asText());
    }

    @Test
    public void testHandleCheckBodyContains() throws Exception {
        HttpTask httpTask = generateHttpTask(HttpRequestMethod.GET, HttpCheckCondition.BODY_CONTAINS,
                "success", HttpStatus.SC_OK, "{\"status\": \"success\"}");
        HttpTask httpErrorTask = generateHttpTask(HttpRequestMethod.GET, HttpCheckCondition.BODY_CONTAINS,
                "success", HttpStatus.SC_OK, "{\"status\": \"failed\"}");
        httpTask.handle(null);
        httpErrorTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_FAILURE, httpErrorTask.getExitStatusCode());
    }

    @Test
    public void testHandleCheckBodyNotContains() throws Exception {
        HttpTask httpTask = generateHttpTask(HttpRequestMethod.GET, HttpCheckCondition.BODY_NOT_CONTAINS,
                "failed", HttpStatus.SC_OK, "{\"status\": \"success\"}");
        HttpTask httpErrorTask = generateHttpTask(HttpRequestMethod.GET, HttpCheckCondition.BODY_NOT_CONTAINS,
                "failed", HttpStatus.SC_OK, "{\"status\": \"failed\"}");
        httpTask.handle(null);
        httpErrorTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_FAILURE, httpErrorTask.getExitStatusCode());
    }

    @Test
    public void testHandleWithHttpBody() throws Exception {
        String httpBody = "{\"day\": ${day}}";
        String httpResponse = "{\"day\": \"20220812\"}";

        Map<String, String> prepareParamsMap = new HashMap<>();
        prepareParamsMap.put("day", "20220812");

        HttpTask httpTask = generateHttpTask(DEFAULT_MOCK_PATH, HttpRequestMethod.POST, httpBody,
                null, prepareParamsMap, HttpCheckCondition.BODY_CONTAINS, "20220812",
                HttpStatus.SC_OK, httpResponse);
        httpTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
    }

    @Test
    public void testHandleWithPlaceholderInUrl() throws Exception {
        String httpResponse = "{\"status\": \"success\"}";
        withMockWebServer(DEFAULT_MOCK_PATH, HttpStatus.SC_OK, httpResponse);
        MockWebServer server = getLatestMockWebServer();
        String baseUrl = "http://" + server.getHostName() + ":" + server.getPort();

        Map<String, String> prepareParamsMap = new HashMap<>();
        prepareParamsMap.put("base_url", baseUrl);

        HttpTask httpTask = generateHttpTask("${base_url}" + DEFAULT_MOCK_PATH, HttpRequestMethod.GET, "",
                new ArrayList<>(), prepareParamsMap, HttpCheckCondition.STATUS_CODE_DEFAULT, "");
        httpTask.handle(null);

        RecordedRequest request = server.takeRequest(1, TimeUnit.SECONDS);
        Assertions.assertNotNull(request);
        Assertions.assertEquals(DEFAULT_MOCK_PATH, request.getPath());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
    }

    @Test
    public void testHandleWithComplexHttpBody() throws Exception {
        String httpBody = "{\"name\":\"tom\",\"scores\":[100,98],\"metadata\":{\"grade\":\"A\"}}";
        String httpResponse = "{\"status\": \"success\"}";
        String url = withMockWebServer(DEFAULT_MOCK_PATH, HttpStatus.SC_OK, httpResponse);
        HttpTask httpTask = generateHttpTask(url, HttpRequestMethod.POST, httpBody,
                new ArrayList<>(), null, HttpCheckCondition.STATUS_CODE_DEFAULT, "");

        httpTask.handle(null);

        MockWebServer server = getLatestMockWebServer();
        RecordedRequest recordedRequest = server.takeRequest(1, TimeUnit.SECONDS);
        Assertions.assertNotNull(recordedRequest);
        String actualRequestBody = recordedRequest.getBody().readUtf8();
        Assertions.assertTrue(actualRequestBody.contains("\"scores\":[100,98]"));
        Assertions.assertTrue(actualRequestBody.contains("\"metadata\":{\"grade\":\"A\"}"));
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
    }

    @Test
    public void testDeleteRequestSendsHttpParameterParamsAsQuery() throws Exception {
        // #18696: the DELETE path used to drop PARAMETER-typed HTTP Parameters
        // entirely; it must append them to the url like the GET path does
        List<HttpProperty> httpParams = new ArrayList<>();
        HttpProperty property = new HttpProperty();
        property.setProp("day");
        property.setValue("${day}");
        property.setHttpParametersType(HttpParametersType.PARAMETER);
        httpParams.add(property);

        Map<String, String> prepareParamsMap = new HashMap<>();
        prepareParamsMap.put("day", "20220812");

        HttpTask httpTask = generateHttpTask(DEFAULT_MOCK_PATH, HttpRequestMethod.DELETE, null,
                httpParams, prepareParamsMap, HttpCheckCondition.STATUS_CODE_DEFAULT, null,
                HttpStatus.SC_OK, "{}");
        httpTask.handle(null);

        RecordedRequest request = getLatestMockWebServer().takeRequest(1, TimeUnit.SECONDS);
        Assertions.assertEquals("DELETE", request.getMethod());
        Assertions.assertEquals("/test?day=20220812", request.getPath());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
    }

    @Test
    public void testHandleWithHttpParameterParams() throws Exception {
        List<HttpProperty> httpParams = new ArrayList<>();
        HttpProperty property = new HttpProperty();
        property.setProp("day");
        property.setValue("${day}");
        property.setHttpParametersType(HttpParametersType.PARAMETER);
        httpParams.add(property);

        Map<String, String> prepareParamsMap = new HashMap<>();
        prepareParamsMap.put("day", "20220812");
        String httpResponse = "{\"day\": \"20220812\"}";

        HttpTask httpTask = generateHttpTask(DEFAULT_MOCK_PATH, HttpRequestMethod.POST, null,
                httpParams, prepareParamsMap, HttpCheckCondition.BODY_CONTAINS, "20220812",
                HttpStatus.SC_OK, httpResponse);
        httpTask.handle(null);
        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
    }

    @Test
    public void testPostAndPutWithEmptyBodyKeepRequestMethod() throws Exception {
        for (HttpRequestMethod method : new HttpRequestMethod[]{HttpRequestMethod.POST, HttpRequestMethod.PUT}) {
            HttpTask httpTask = generateHttpTask(method, HttpStatus.SC_OK);
            httpTask.handle(null);

            RecordedRequest request = getLatestMockWebServer().takeRequest(1, TimeUnit.SECONDS);
            Assertions.assertEquals(method.name(), request.getMethod());
            Assertions.assertEquals(0, request.getBodySize());
        }
    }

    @Test
    public void testAddDefaultOutput() throws Exception {
        HttpTask httpTask = generateHttpTask(HttpRequestMethod.GET, HttpStatus.SC_OK);
        AbstractParameters httpParameters = httpTask.getParameters();
        String response = "{\"status\": \"success\"}";
        httpTask.addDefaultOutput(response);

        List<Property> varPool = httpParameters.getVarPool();
        Assertions.assertEquals(1, varPool.size());
        Property property = varPool.get(0);
        Assertions.assertEquals("null.response", property.getProp());
        Assertions.assertEquals(Direct.OUT, property.getDirect());
        Assertions.assertEquals(DataType.VARCHAR, property.getType());
        Assertions.assertEquals(response, property.getValue());
    }

    @Test
    public void testHandleSetsVarPoolToTaskExecutionContext() throws Exception {
        String responseBody = "{\"status\": \"success\", \"data\": \"test\"}";
        String taskName = "testHttpTask";

        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        Mockito.when(taskExecutionContext.getTaskName()).thenReturn(taskName);

        String url = withMockWebServer(DEFAULT_MOCK_PATH, HttpStatus.SC_OK, responseBody);
        String paramData = generateHttpParameters(url, HttpRequestMethod.GET, "",
                new ArrayList<>(), HttpCheckCondition.STATUS_CODE_DEFAULT, "");
        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(paramData);

        HttpTask httpTask = new HttpTask(taskExecutionContext);
        httpTask.init();
        httpTask.handle(null);

        Mockito.verify(taskExecutionContext, Mockito.times(1)).setVarPool(Mockito.anyList());

        Mockito.verify(taskExecutionContext).setVarPool(Mockito.argThat(varPool -> {
            if (varPool == null || varPool.isEmpty()) {
                return false;
            }
            Property property = varPool.get(0);
            return property.getProp().equals(taskName + ".response")
                    && property.getDirect() == Direct.OUT
                    && property.getType() == DataType.VARCHAR
                    && property.getValue().contains("status");
        }));

        Assertions.assertEquals(EXIT_CODE_SUCCESS, httpTask.getExitStatusCode());
    }

    @Test
    public void testHandleWithSocketKeepAliveEnabled() throws Exception {
        HttpTask getHttpTask = generateHttpTask(HttpRequestMethod.GET, HttpStatus.SC_OK, true);
        HttpTask postHttpTask = generateHttpTask(HttpRequestMethod.POST, HttpStatus.SC_OK, true);
        HttpTask deleteHttpTask = generateHttpTask(HttpRequestMethod.DELETE, HttpStatus.SC_OK, true);

        getHttpTask.handle(null);
        postHttpTask.handle(null);
        deleteHttpTask.handle(null);

        Assertions.assertEquals(EXIT_CODE_SUCCESS, getHttpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, postHttpTask.getExitStatusCode());
        Assertions.assertEquals(EXIT_CODE_SUCCESS, deleteHttpTask.getExitStatusCode());
    }

    private HttpTask generateHttpTask(HttpRequestMethod httpRequestMethod, int actualResponseCode,
                                      boolean socketKeepAlive) throws JsonProcessingException, IOException {
        String url = withMockWebServer(DEFAULT_MOCK_PATH, actualResponseCode, "");
        HttpParameters httpParameters = new HttpParameters();
        httpParameters.setUrl(url);
        httpParameters.setHttpRequestMethod(httpRequestMethod);
        httpParameters.setHttpRequestBody("");
        httpParameters.setHttpCheckCondition(HttpCheckCondition.STATUS_CODE_DEFAULT);
        httpParameters.setCondition("");
        httpParameters.setConnectTimeout(10000);
        httpParameters.setSocketKeepAlive(socketKeepAlive);
        ObjectMapper mapper = new ObjectMapper();
        String paramData = mapper.writeValueAsString(httpParameters);
        return generateHttpTaskFromParamData(paramData, null);
    }

    private String withMockWebServer(String path, int actualResponseCode,
                                     String actualResponseBody) throws IOException {
        MockWebServer server = new MockWebServer();
        mockWebServers.add(server);
        server.start();
        server.setDispatcher(generateMockDispatcher(path, actualResponseCode, actualResponseBody));
        return server.url(path).toString();
    }

    private HttpTask generateHttpTask(HttpRequestMethod httpRequestMethod, int actualResponseCode) throws IOException {
        return generateHttpTask(DEFAULT_MOCK_PATH, httpRequestMethod, "", new ArrayList<>(), null,
                HttpCheckCondition.STATUS_CODE_DEFAULT, "", actualResponseCode, "");
    }

    private HttpTask generateHttpTask(HttpRequestMethod httpRequestMethod, HttpCheckCondition httpCheckConditionType,
                                      String condition, int actualResponseCode,
                                      String actualResponseBody) throws IOException {
        return generateHttpTask(DEFAULT_MOCK_PATH, httpRequestMethod, "", new ArrayList<>(), null,
                httpCheckConditionType, condition, actualResponseCode, actualResponseBody);
    }

    private HttpTask generateHttpTask(String mockPath, HttpRequestMethod httpRequestMethod, String httpBody,
                                      List<HttpProperty> httpParams,
                                      Map<String, String> prepareParamsMap, HttpCheckCondition httpCheckConditionType,
                                      String condition, int actualResponseCode,
                                      String actualResponseBody) throws IOException {
        String url = withMockWebServer(mockPath, actualResponseCode, actualResponseBody);
        return generateHttpTask(url, httpRequestMethod, httpBody, httpParams, prepareParamsMap,
                httpCheckConditionType, condition);
    }

    private HttpTask generateHttpTask(String url, HttpRequestMethod httpRequestMethod, String httpBody,
                                      List<HttpProperty> httpParams,
                                      Map<String, String> prepareParamsMap, HttpCheckCondition httpCheckConditionType,
                                      String condition) throws JsonProcessingException {
        String paramData =
                generateHttpParameters(url, httpRequestMethod, httpBody, httpParams, httpCheckConditionType, condition);
        return generateHttpTaskFromParamData(paramData, prepareParamsMap);
    }

    private MockWebServer getLatestMockWebServer() {
        return mockWebServers.get(mockWebServers.size() - 1);
    }

    private HttpTask generateHttpTaskFromParamData(String paramData, Map<String, String> prepareParamsMap) {
        TaskExecutionContext taskExecutionContext = Mockito.mock(TaskExecutionContext.class);
        Mockito.when(taskExecutionContext.getTaskParams()).thenReturn(paramData);
        if (prepareParamsMap != null) {
            Map<String, Property> propertyParamsMap = new HashMap<>();
            prepareParamsMap.forEach((k, v) -> {
                Property property = new Property();
                property.setProp(k);
                property.setValue(v);
                propertyParamsMap.put(k, property);
            });
            Mockito.when(taskExecutionContext.getPrepareParamsMap()).thenReturn(propertyParamsMap);
        }
        HttpTask httpTask = new HttpTask(taskExecutionContext);
        httpTask.init();
        return httpTask;
    }

    private String generateHttpParameters(String url, HttpRequestMethod httpRequestMethod, String httpBody,
                                          List<HttpProperty> httpParams,
                                          HttpCheckCondition httpCheckConditionType,
                                          String condition) throws JsonProcessingException {
        ObjectMapper mapper = new ObjectMapper();
        HttpParameters httpParameters = new HttpParameters();
        httpParameters.setUrl(url);
        httpParameters.setHttpRequestMethod(httpRequestMethod);
        httpParameters.setHttpRequestBody(httpBody);
        httpParameters.setHttpCheckCondition(httpCheckConditionType);
        httpParameters.setCondition(condition);
        httpParameters.setConnectTimeout(10000);
        httpParameters.setHttpRequestParams(httpParams);
        return mapper.writeValueAsString(httpParameters);
    }

    private Dispatcher generateMockDispatcher(String path, int actualResponseCode, String actualResponseBody) {
        return new Dispatcher() {

            @Override
            public MockResponse dispatch(RecordedRequest request) {
                MockResponse mockResponse = new MockResponse()
                        .setResponseCode(actualResponseCode)
                        .setHeader(CONTENT_TYPE, APPLICATION_JSON_VALUE);

                mockResponse.setBody(actualResponseBody);
                return mockResponse;
            }
        };
    }
}
