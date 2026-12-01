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

package org.apache.dolphinscheduler.plugin.task.api.log;

import org.apache.dolphinscheduler.plugin.task.api.TaskConstants;

import org.apache.commons.lang3.StringUtils;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * sensitive data log converter
 */
public class SensitiveDataConverter extends MessageConverter {

    private static Pattern multilinePattern;
    private static final Set<String> maskPatterns = new HashSet<>();

    /**
     * Pattern for credentials held in a {@code prop}/{@code value} pair (e.g. Dinky
     * {@code localParams}), where the credential name is the value of {@code "prop"} instead
     * of the field name before the secret. Group 1 is the prefix ending with the opening
     * quote of {@code "value"}, group 2 is the secret value and group 3 is its closing quote.
     */
    private static final Pattern PROP_VALUE_SENSITIVE_PATTERN =
            Pattern.compile(TaskConstants.STORAGE_ACCESS_KEY_PROP_VALUE_REGEX);

    static {
        addMaskPattern(TaskConstants.DATASOURCE_PASSWORD_REGEX);
        addMaskPattern(TaskConstants.STORAGE_ACCESS_KEY_REGEX);
    }

    @Override
    public String convert(ILoggingEvent event) {

        // get original log
        String requestLogMsg = event.getFormattedMessage();

        // desensitization log
        return maskSensitiveData(requestLogMsg);
    }

    public static synchronized void addMaskPattern(final String maskPattern) {
        if (maskPatterns.contains(maskPattern)) {
            return;
        }
        maskPatterns.add(maskPattern);
        multilinePattern = Pattern.compile(String.join("|", maskPatterns), Pattern.MULTILINE);
    }

    public static String maskSensitiveData(final String logMsg) {
        if (StringUtils.isEmpty(logMsg)) {
            return logMsg;
        }

        // Mask prop/value pairs first: their secret is the value of the "value" field, so the
        // lookbehind-based patterns in maskPatterns cannot reach it. This only rewrites the
        // log message; the parameters passed to the task itself are never touched.
        final String propValueMaskedLogMsg = maskPropValueSensitiveData(logMsg);

        final StringBuffer sb = new StringBuffer(propValueMaskedLogMsg.length());
        final Matcher matcher = multilinePattern.matcher(propValueMaskedLogMsg);

        while (matcher.find()) {
            matcher.appendReplacement(sb, TaskConstants.SENSITIVE_DATA_MASK);
        }
        matcher.appendTail(sb);

        return sb.toString();
    }

    /**
     * Mask the {@code "value"} of a {@code prop}/{@code value} pair whose {@code "prop"} is a
     * credential name, keeping the {@code "prop"} name and every other field unchanged.
     */
    private static String maskPropValueSensitiveData(final String logMsg) {
        final StringBuffer sb = new StringBuffer(logMsg.length());
        final Matcher matcher = PROP_VALUE_SENSITIVE_PATTERN.matcher(logMsg);

        while (matcher.find()) {
            matcher.appendReplacement(sb,
                    Matcher.quoteReplacement(
                            matcher.group(1) + TaskConstants.SENSITIVE_DATA_MASK + matcher.group(3)));
        }
        matcher.appendTail(sb);

        return sb.toString();
    }

}
