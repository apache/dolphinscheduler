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

package org.apache.dolphinscheduler.api.test.utils;

import org.apache.dolphinscheduler.api.test.core.Constants;
import org.apache.dolphinscheduler.api.test.entity.HttpResponse;
import org.apache.dolphinscheduler.api.test.entity.HttpResponseBody;
import org.apache.dolphinscheduler.common.utils.JSONUtils;

import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.mime.MultipartEntityBuilder;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.message.BasicHeader;

import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

@Slf4j
public class RequestClient {

    private final OkHttpClient httpClient = new OkHttpClient();

    public static String getParams(Map<String, Object> params) {
        HttpUrl.Builder query = HttpUrl.parse("http://localhost/").newBuilder();
        if (params != null) {
            params.forEach((k, v) -> {
                if (v != null) {
                    query.addQueryParameter(k, v.toString());
                }
            });
        }
        String encoded = query.build().encodedQuery();
        return encoded == null ? "" : "?" + encoded;
    }

    public HttpResponse get(String url, Map<String, String> headers, Map<String, Object> params) {
        return execute("GET", url + getParams(params), headers, null);
    }

    public HttpResponse delete(String url, Map<String, String> headers, Map<String, Object> params) {
        return execute("DELETE", url + getParams(params), headers, null);
    }

    public HttpResponse post(String url, Map<String, String> headers, Map<String, Object> params) {
        return execute("POST", url, headers, form(params));
    }

    public HttpResponse put(String url, Map<String, String> headers, Map<String, Object> params) {
        return execute("PUT", url, headers, form(params));
    }

    private RequestBody form(Map<String, Object> params) {
        FormBody.Builder b = new FormBody.Builder();
        if (params != null) {
            params.forEach((k, v) -> {
                if (v != null) {
                    b.add(k, v.toString());
                }
            });
        }
        return b.build();
    }

    public HttpResponse postJson(String url, Map<String, String> headers, Object body) {
        return execute("POST", url, headers, json(body));
    }

    public HttpResponse putJson(String url, Map<String, String> headers, Object body) {
        return execute("PUT", url, headers, json(body));
    }

    public HttpResponse patchJson(String url, Map<String, String> headers, Object body) {
        return execute("PATCH", url, headers, json(body));
    }

    private RequestBody json(Object body) {
        return RequestBody.create(JSONUtils.toJsonString(body), MediaType.parse("application/json"));
    }

    @SneakyThrows
    private HttpResponse execute(String method, String url, Map<String, String> headers, RequestBody body) {
        log.info("{} request to {}", method, url);
        Request.Builder request =
                new Request.Builder().url(Constants.DOLPHINSCHEDULER_API_URL + url).method(method, body);
        if (headers != null) {
            request.headers(Headers.of(headers));
        }
        try (Response response = httpClient.newCall(request.build()).execute()) {
            Map<String, String> resultHeaders = new HashMap<>();
            for (String name : response.headers().names()) {
                resultHeaders.put(name, response.header(name));
            }
            String raw = response.body() == null ? "" : response.body().string();
            HttpResponseBody result = raw.isEmpty() ? null : JSONUtils.parseObject(raw, HttpResponseBody.class);
            if (!raw.isEmpty() && result == null) {
                throw new IllegalStateException(method + " " + url + " returned invalid JSON: " + raw);
            }
            return new HttpResponse(response.code(), result, resultHeaders);
        }
    }

    @SneakyThrows
    public CloseableHttpResponse postWithFile(String url, Map<String, String> headers, Map<String, Object> params,
                                              File file) {
        Headers headersBuilder = Headers.of(headers);
        MultipartEntityBuilder builder = MultipartEntityBuilder.create();
        builder.addTextBody("json", getParams(params), ContentType.MULTIPART_FORM_DATA);
        builder.addBinaryBody(
                "file",
                Files.newInputStream(file.toPath()),
                ContentType.APPLICATION_OCTET_STREAM,
                file.getName());
        HttpEntity multipart = builder.build();
        String requestUrl = String.format("%s%s", Constants.DOLPHINSCHEDULER_API_URL, url);
        log.info("POST request to {}, Headers: {}, Params: {}", requestUrl, headersBuilder, params);
        HttpPost httpPost = new HttpPost(requestUrl);
        for (Map.Entry<String, String> header : headers.entrySet()) {
            httpPost.setHeader(new BasicHeader(header.getKey(), header.getValue()));
        }
        httpPost.setEntity(multipart);
        CloseableHttpClient client = HttpClients.createDefault();
        return client.execute(httpPost);

    }

}
