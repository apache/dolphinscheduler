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

package org.apache.dolphinscheduler.common.utils;

import org.apache.dolphinscheduler.common.model.OkHttpRequestHeaderContentType;
import org.apache.dolphinscheduler.common.model.OkHttpRequestHeaders;
import org.apache.dolphinscheduler.common.model.OkHttpResponse;

import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import javax.annotation.Nullable;
import javax.net.SocketFactory;

import lombok.NonNull;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

import com.google.common.annotations.VisibleForTesting;

public class OkHttpUtils {

    private static OkHttpClient CLIENT = new OkHttpClient();

    /**
     * Socket factory that enables TCP keepalive (SO_KEEPALIVE) on the sockets OkHttp creates.
     */
    private static final SocketFactory KEEP_ALIVE_SOCKET_FACTORY = new SocketFactory() {

        @Override
        public Socket createSocket() throws IOException {
            return enableTcpKeepAlive(SocketFactory.getDefault().createSocket());
        }

        @Override
        public Socket createSocket(String host, int port) throws IOException {
            return enableTcpKeepAlive(SocketFactory.getDefault().createSocket(host, port));
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress localHost, int localPort) throws IOException {
            return enableTcpKeepAlive(SocketFactory.getDefault().createSocket(host, port, localHost, localPort));
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            return enableTcpKeepAlive(SocketFactory.getDefault().createSocket(host, port));
        }

        @Override
        public Socket createSocket(InetAddress address, int port, InetAddress localAddress,
                                   int localPort) throws IOException {
            return enableTcpKeepAlive(
                    SocketFactory.getDefault().createSocket(address, port, localAddress, localPort));
        }

        private Socket enableTcpKeepAlive(Socket socket) throws IOException {
            socket.setKeepAlive(true);
            return socket;
        }
    };

    /**
     * Base client for requests with TCP keepalive enabled. OkHttp ignores the socket factory when
     * deciding whether a pooled connection can be reused, so it must not share the connection pool
     * with {@link #CLIENT}, otherwise a connection created without keepalive could be reused by a
     * keepalive request and vice versa.
     */
    private static final OkHttpClient KEEP_ALIVE_CLIENT = new OkHttpClient().newBuilder()
            .socketFactory(KEEP_ALIVE_SOCKET_FACTORY)
            .build();

    /**
     * http get request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse get(@NonNull String url,
                                              @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                              @Nullable Map<String, Object> requestParams,
                                              int connectTimeout,
                                              int writeTimeout,
                                              int readTimeout) throws IOException {
        return get(url, okHttpRequestHeaders, requestParams,
                connectTimeout, writeTimeout, readTimeout, false);
    }

    /**
     * http get request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @param keepAlive whether to enable TCP keepalive (SO_KEEPALIVE) on the socket
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse get(@NonNull String url,
                                              @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                              @Nullable Map<String, Object> requestParams,
                                              int connectTimeout,
                                              int writeTimeout,
                                              int readTimeout,
                                              boolean keepAlive) throws IOException {
        OkHttpClient client = getHttpClient(connectTimeout, writeTimeout, readTimeout, keepAlive);
        String finalUrl = addUrlParams(requestParams, url);
        Request.Builder requestBuilder = new Request.Builder().url(finalUrl);
        addHeader(getHeaders(okHttpRequestHeaders), requestBuilder);
        Request request = requestBuilder.build();
        try (Response response = client.newCall(request).execute()) {
            return new OkHttpResponse(response.code(), getResponseBody(response));
        } catch (Exception e) {
            throw new RuntimeException(String.format("Get request execute failed, url: %s", url), e);
        }
    }

    /**
     * http post request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse post(@NonNull String url,
                                               @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                               @Nullable Map<String, Object> requestParamsMap,
                                               @Nullable Map<String, Object> requestBodyMap,
                                               int connectTimeout,
                                               int writeTimeout,
                                               int readTimeout) throws IOException {
        return post(url, okHttpRequestHeaders, requestParamsMap, requestBodyMap,
                connectTimeout, writeTimeout, readTimeout, false);
    }

    /**
     * http post request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @param keepAlive whether to enable TCP keepalive (SO_KEEPALIVE) on the socket
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse post(@NonNull String url,
                                               @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                               @Nullable Map<String, Object> requestParamsMap,
                                               @Nullable Map<String, Object> requestBodyMap,
                                               int connectTimeout,
                                               int writeTimeout,
                                               int readTimeout,
                                               boolean keepAlive) throws IOException {
        OkHttpClient client = getHttpClient(connectTimeout, writeTimeout, readTimeout, keepAlive);
        String finalUrl = addUrlParams(requestParamsMap, url);
        Request.Builder requestBuilder = new Request.Builder().url(finalUrl);
        addHeader(getHeaders(okHttpRequestHeaders), requestBuilder);
        requestBuilder = requestBuilder.post(createRequestBody(requestBodyMap, okHttpRequestHeaders));
        try (Response response = client.newCall(requestBuilder.build()).execute()) {
            return new OkHttpResponse(response.code(), getResponseBody(response));
        } catch (Exception e) {
            throw new RuntimeException(String.format("Post request execute failed, url: %s", url), e);
        }
    }

    /**
     * http put request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse put(@NonNull String url,
                                              @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                              @Nullable Map<String, Object> requestBodyMap,
                                              int connectTimeout,
                                              int writeTimeout,
                                              int readTimeout) throws IOException {
        return put(url, okHttpRequestHeaders, null, requestBodyMap,
                connectTimeout, writeTimeout, readTimeout, false);
    }

    /**
     * http put request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @param keepAlive whether to enable TCP keepalive (SO_KEEPALIVE) on the socket
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse put(@NonNull String url,
                                              @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                              @Nullable Map<String, Object> requestBodyMap,
                                              int connectTimeout,
                                              int writeTimeout,
                                              int readTimeout,
                                              boolean keepAlive) throws IOException {
        return put(url, okHttpRequestHeaders, null, requestBodyMap,
                connectTimeout, writeTimeout, readTimeout, keepAlive);
    }

    /**
     * http put request
     * @param requestParamsMap the request parameters appended to the url, same as the GET path
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse put(@NonNull String url,
                                              @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                              @Nullable Map<String, Object> requestParamsMap,
                                              @Nullable Map<String, Object> requestBodyMap,
                                              int connectTimeout,
                                              int writeTimeout,
                                              int readTimeout) throws IOException {
        return put(url, okHttpRequestHeaders, requestParamsMap, requestBodyMap,
                connectTimeout, writeTimeout, readTimeout, false);
    }

    /**
     * http put request
     * @param requestParamsMap the request parameters appended to the url, same as the GET path
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @param keepAlive whether to enable TCP keepalive (SO_KEEPALIVE) on the socket
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse put(@NonNull String url,
                                              @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                              @Nullable Map<String, Object> requestParamsMap,
                                              @Nullable Map<String, Object> requestBodyMap,
                                              int connectTimeout,
                                              int writeTimeout,
                                              int readTimeout,
                                              boolean keepAlive) throws IOException {
        OkHttpClient client = getHttpClient(connectTimeout, writeTimeout, readTimeout, keepAlive);
        String finalUrl = addUrlParams(requestParamsMap, url);
        Request.Builder requestBuilder = new Request.Builder().url(finalUrl);
        addHeader(getHeaders(okHttpRequestHeaders), requestBuilder);
        requestBuilder = requestBuilder.put(createRequestBody(requestBodyMap, okHttpRequestHeaders));
        try (Response response = client.newCall(requestBuilder.build()).execute()) {
            return new OkHttpResponse(response.code(), getResponseBody(response));
        } catch (Exception e) {
            throw new RuntimeException(String.format("Put request execute failed, url: %s", url), e);
        }
    }

    /**
     * http delete request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse delete(@NonNull String url,
                                                 @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                                 @Nullable Map<String, Object> requestParams,
                                                 int connectTimeout,
                                                 int writeTimeout,
                                                 int readTimeout) throws IOException {
        return delete(url, okHttpRequestHeaders, requestParams, connectTimeout, writeTimeout, readTimeout, false);
    }

    /**
     * http delete request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse delete(@NonNull String url,
                                                 @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                                 int connectTimeout,
                                                 int writeTimeout,
                                                 int readTimeout) throws IOException {
        return delete(url, okHttpRequestHeaders, null, connectTimeout, writeTimeout, readTimeout, false);
    }

    /**
     * http delete request
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @param keepAlive whether to enable TCP keepalive (SO_KEEPALIVE) on the socket
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse delete(@NonNull String url,
                                                 @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                                 int connectTimeout,
                                                 int writeTimeout,
                                                 int readTimeout,
                                                 boolean keepAlive) throws IOException {
        return delete(url, okHttpRequestHeaders, null, connectTimeout, writeTimeout, readTimeout, keepAlive);
    }

    /**
     * http delete request
     * @param requestParams the request parameters appended to the url, same as the GET path
     * @param connectTimeout connect timeout in milliseconds
     * @param writeTimeout write timeout in milliseconds
     * @param readTimeout read timeout in milliseconds
     * @param keepAlive whether to enable TCP keepalive (SO_KEEPALIVE) on the socket
     * @return OkHttpResponse
     * @throws RuntimeException
     */
    public static @NonNull OkHttpResponse delete(@NonNull String url,
                                                 @Nullable OkHttpRequestHeaders okHttpRequestHeaders,
                                                 @Nullable Map<String, Object> requestParams,
                                                 int connectTimeout,
                                                 int writeTimeout,
                                                 int readTimeout,
                                                 boolean keepAlive) throws IOException {
        OkHttpClient client = getHttpClient(connectTimeout, writeTimeout, readTimeout, keepAlive);
        String finalUrl = addUrlParams(requestParams, url);
        Request.Builder requestBuilder = new Request.Builder().url(finalUrl);
        addHeader(getHeaders(okHttpRequestHeaders), requestBuilder);
        requestBuilder = requestBuilder.delete();
        try (Response response = client.newCall(requestBuilder.build()).execute()) {
            return new OkHttpResponse(response.code(), getResponseBody(response));
        } catch (Exception e) {
            throw new RuntimeException(String.format("Delete request execute failed, url: %s", url), e);
        }
    }

    private static String addUrlParams(@Nullable Map<String, Object> requestParams, @NonNull String url) {
        if (requestParams == null) {
            return url;
        }

        HttpUrl httpUrl = HttpUrl.parse(url);
        if (httpUrl == null) {
            throw new IllegalArgumentException(String.format("url: %s is invalid", url));
        }
        HttpUrl.Builder urlBuilder = httpUrl.newBuilder();
        for (Map.Entry<String, Object> entry : requestParams.entrySet()) {
            urlBuilder.addQueryParameter(entry.getKey(), entry.getValue().toString());
        }
        return urlBuilder.toString();
    }

    /**
     * A request without a method is sent as GET, so POST and PUT need an empty body when there is nothing to send.
     */
    private static RequestBody createRequestBody(@Nullable Map<String, Object> requestBodyMap,
                                                 @Nullable OkHttpRequestHeaders okHttpRequestHeaders) {
        if (requestBodyMap == null) {
            return RequestBody.create("", null);
        }
        return RequestBody.create(
                JSONUtils.toJsonString(requestBodyMap),
                MediaType.parse(getContentType(okHttpRequestHeaders).getValue()));
    }

    private static @Nullable Map<String, String> getHeaders(@Nullable OkHttpRequestHeaders okHttpRequestHeaders) {
        return okHttpRequestHeaders == null ? null : okHttpRequestHeaders.getHeaders();
    }

    private static OkHttpRequestHeaderContentType getContentType(@Nullable OkHttpRequestHeaders okHttpRequestHeaders) {
        if (okHttpRequestHeaders == null || okHttpRequestHeaders.getOkHttpRequestHeaderContentType() == null) {
            return OkHttpRequestHeaderContentType.APPLICATION_JSON;
        }
        return okHttpRequestHeaders.getOkHttpRequestHeaderContentType();
    }

    private static void addHeader(@Nullable Map<String, String> headers, @NonNull Request.Builder requestBuilder) {
        if (headers == null) {
            return;
        }
        headers.forEach(requestBuilder::addHeader);
    }

    @VisibleForTesting
    static String getResponseBody(@NonNull Response response) throws IOException {
        if (response.body() == null) {
            return "";
        }
        return response.body().string();
    }

    @VisibleForTesting
    static OkHttpClient getHttpClient(int connectTimeout,
                                      int writeTimeout,
                                      int readTimeout,
                                      boolean keepAlive) {
        OkHttpClient baseClient = keepAlive ? KEEP_ALIVE_CLIENT : CLIENT;
        return baseClient.newBuilder()
                .connectTimeout(connectTimeout, TimeUnit.MILLISECONDS)
                .writeTimeout(writeTimeout, TimeUnit.MILLISECONDS)
                .readTimeout(readTimeout, TimeUnit.MILLISECONDS)
                .build();
    }
}
