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

import com.samskivert.mustache.Mustache;

/** MARKDOWN alert output configuration. */
public final class MarkdownAlertFormatRenderer extends AbstractMustacheAlertFormatRenderer {

    @Override
    public AlertFormatType format() {
        return AlertFormatType.MARKDOWN;
    }

    @Override
    protected Mustache.Compiler configureEscaping(Mustache.Compiler compiler) {
        return compiler.withEscaper(MarkdownAlertFormatRenderer::escape);
    }

    private static String escape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character == '\r' || character == '\n') {
                if (character == '\r' && index + 1 < value.length() && value.charAt(index + 1) == '\n') {
                    index++;
                }
                escaped.append("<br>");
            } else {
                if ("\\`*_{}[]()#+-.!|>~".indexOf(character) >= 0) {
                    escaped.append('\\');
                }
                escaped.append(character);
            }
        }
        return escaped.toString();
    }

}
