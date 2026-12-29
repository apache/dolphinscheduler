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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.apache.http.HttpVersion;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.entity.StringEntity;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.message.BasicStatusLine;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import javax.net.ssl.SSLHandshakeException;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

public class HttpUtilsTest {

    @Test
    void testGetRequest() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        byte[] body = "local response".getBytes(StandardCharsets.UTF_8);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            assertEquals("local response", HttpUtils.get("http://127.0.0.1:" + server.getAddress().getPort() + "/"));
        } finally {
            server.stop(0);
        }
    }

    /**
     * Certificate validation errors from the HTTP transport return null.
     */
    @Test
    void testGetInvalidRequest() throws Exception {
        CloseableHttpClient client = mock(CloseableHttpClient.class);
        HttpGet request = new HttpGet("https://localhost/");
        when(client.execute(request)).thenThrow(new SSLHandshakeException("untrusted test certificate"));
        assertNull(HttpUtils.getResponseContentString(request, client),
                "Certificate validation failures must return null");
    }

    /**
     * Successful HTTPS response bodies are decoded without depending on a public server.
     */
    @Test
    void testGetValidRequest() throws Exception {
        CloseableHttpClient client = mock(CloseableHttpClient.class);
        CloseableHttpResponse response = mock(CloseableHttpResponse.class);
        HttpGet request = new HttpGet("https://localhost/");
        when(client.execute(request)).thenReturn(response);
        when(response.getStatusLine()).thenReturn(new BasicStatusLine(HttpVersion.HTTP_1_1, 200, "OK"));
        when(response.getEntity()).thenReturn(new StringEntity("secure response", StandardCharsets.UTF_8));
        assertEquals("secure response", HttpUtils.getResponseContentString(request, client));
    }

    /**
     * test wrong URL
     */
    @Test
    void testGetWrongRequest() {
        String response4 = HttpUtils.get("/abc/22");
        assertNull(response4, "Response should be null for a wrong url");
    }
}
