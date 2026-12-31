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

package org.apache.dolphinscheduler.api.test.cases.alert;

import java.util.List;
import java.util.Map;

import lombok.Builder;
import lombok.Singular;
import lombok.Value;

/** Immutable delivery observed through a receiver container's public inspection API. */
@Value
@Builder
final class CapturedAlertDelivery {

    enum Protocol {
        HTTP,
        SMTP
    }

    Protocol protocol;
    String method;
    String path;
    String decodedUri;
    @Singular("header")
    Map<String, String> headers;
    String body;
    String subject;
    String htmlBody;
    String textBody;
    @Singular("recipient")
    List<String> recipients;

    String getHeader(String name) {
        return headers.entrySet().stream().filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    boolean hasHeader(String name) {
        return getHeader(name) != null;
    }

    String rawSummary() {
        return String.format("%s %s %s subject=%s recipients=%s headers=%s body=%s", protocol, method,
                decodedUri, subject, recipients, headers, body);
    }

    boolean contains(String marker) {
        return rawSummary().contains(marker);
    }
}
