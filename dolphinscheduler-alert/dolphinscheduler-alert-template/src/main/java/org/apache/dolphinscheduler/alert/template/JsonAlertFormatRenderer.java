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

package org.apache.dolphinscheduler.alert.template;

import org.apache.dolphinscheduler.common.enums.AlertFormatType;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.samskivert.mustache.Mustache;

/** JSON alert output configuration. */
public final class JsonAlertFormatRenderer extends AbstractMustacheAlertFormatRenderer {

    private static final ObjectMapper JSON_VALIDATOR =
            new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    @Override
    public AlertFormatType format() {
        return AlertFormatType.JSON;
    }

    @Override
    protected Mustache.Compiler configureEscaping(Mustache.Compiler compiler) {
        return compiler.withEscaper(JsonAlertFormatRenderer::escape);
    }

    @Override
    public void validateOutput(String content, boolean truncated) {
        if (truncated) {
            throw new IllegalArgumentException("Rendered JSON exceeds output limit; refusing invalid truncated JSON");
        }
        try {
            JSON_VALIDATOR.readValue(content, JsonNode.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Rendered JSON is invalid: " + exception.getOriginalMessage(),
                    exception);
        }
    }

    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"':
                    escaped.append("\\\"");
                    break;
                case '\\':
                    escaped.append("\\\\");
                    break;
                case '\b':
                    escaped.append("\\b");
                    break;
                case '\f':
                    escaped.append("\\f");
                    break;
                case '\n':
                    escaped.append("\\n");
                    break;
                case '\r':
                    escaped.append("\\r");
                    break;
                case '\t':
                    escaped.append("\\t");
                    break;
                default:
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
            }
        }
        return escaped.toString();
    }

}
