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

import org.apache.dolphinscheduler.common.alert.AlertFieldSchemaRegistry;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;

import java.io.Writer;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import lombok.Value;
import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.samskivert.mustache.Mustache;
import com.samskivert.mustache.Template;

/** Logic-less rendering shared by the API and Alert Server; never exposes Java bean access. */
@Slf4j
public class AlertTemplateRenderer {

    public static final int MAX_TITLE_TEMPLATE_BYTES = 65535;
    public static final int MAX_TEMPLATE_BYTES = 256 * 1024;

    public static final int MAX_TEMPLATE_LENGTH = 64 * 1024;
    public static final int MAX_OUTPUT_LENGTH = 256 * 1024;

    private static final ObjectMapper JSON_VALIDATOR =
            new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final int maxTemplateLength;
    private final int maxOutputLength;

    public AlertTemplateRenderer() {
        this(MAX_TEMPLATE_LENGTH, MAX_OUTPUT_LENGTH);
    }

    public AlertTemplateRenderer(int maxTemplateLength, int maxOutputLength) {
        if (maxTemplateLength <= 0 || maxOutputLength <= 0) {
            throw new IllegalArgumentException("Template/output limits must be positive");
        }
        this.maxTemplateLength = maxTemplateLength;
        this.maxOutputLength = maxOutputLength;
    }

    @Value
    public static class CompiledAlertTemplate {

        Integer id;
        AlertFormatType formatType;
        Template title;
        Template content;
    }

    public CompiledAlertTemplate compile(AlertTemplate template) {
        Objects.requireNonNull(template, "template");
        AlertFormatType format = Objects.requireNonNull(template.getFormatType(), "formatType");
        Mustache.Compiler compiler = Mustache.compiler().withCollector(new MapOnlyCollector()).defaultValue("");
        if (format == AlertFormatType.JSON) {
            compiler = compiler.withEscaper(AlertTemplateRenderer::escapeJson);
        } else if (format == AlertFormatType.MARKDOWN) {
            compiler = compiler.withEscaper(AlertTemplateRenderer::escapeMarkdown);
        } else if (format != AlertFormatType.HTML) {
            compiler = compiler.escapeHTML(false);
        }
        return new CompiledAlertTemplate(template.getId(), format,
                compileSource(compiler, template.getTitleTemplate(), true),
                compileSource(compiler, template.getContentTemplate(), false));
    }

    private static String escapeMarkdown(String value) {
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

    private Template compileSource(Mustache.Compiler compiler, String source, boolean title) {
        Objects.requireNonNull(source, "template source");
        if (source.length() > maxTemplateLength) {
            throw new IllegalArgumentException("Template exceeds " + maxTemplateLength + " characters");
        }
        int maxBytes = title ? MAX_TITLE_TEMPLATE_BYTES : MAX_TEMPLATE_BYTES;
        if (source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > maxBytes) {
            throw new IllegalArgumentException("Template exceeds " + maxBytes + " UTF-8 bytes");
        }
        Template compiled = compiler.compile(source);
        compiled.visit(new Mustache.Visitor() {

            public void visitText(String text) {
            }

            public void visitVariable(String name) {
            }

            public boolean visitInclude(String name) {
                throw new IllegalArgumentException("Template partials are not supported: " + name);
            }

            public boolean visitSection(String name) {
                return true;
            }

            public boolean visitInvertedSection(String name) {
                return true;
            }
        });
        return compiled;
    }

    public TemplateValidationResult validate(String titleTemplate, String contentTemplate) {
        List<String> errors = new ArrayList<>();
        Mustache.Compiler compiler = Mustache.compiler().withCollector(new MapOnlyCollector()).defaultValue("");
        String[] sources = {titleTemplate, contentTemplate};
        String[] names = {"title", "content"};
        for (int index = 0; index < sources.length; index++) {
            try {
                compileSource(compiler, sources[index], index == 0);
            } catch (RuntimeException exception) {
                errors.add(names[index] + ": " + exception.getMessage());
            }
        }
        return new TemplateValidationResult(errors.isEmpty(), Collections.unmodifiableList(errors));
    }

    public RenderedAlert render(AlertTemplate template, Map<String, Object> context) {
        return render(compile(template), context);
    }

    public RenderedAlert preview(AlertTemplate template, AlertType alertType, Map<String, Object> sampleContext) {
        return render(template, sampleContext == null
                ? AlertFieldSchemaRegistry.sampleContext(alertType).toTemplateMap()
                : sampleContext);
    }

    /** Suppliers include compilation so invalid stored templates also take the observable fallback path. */
    public RenderedAlert renderWithFallback(Supplier<CompiledAlertTemplate> selected,
                                            Supplier<CompiledAlertTemplate> builtIn, Map<String, Object> context) {
        Map<String, Object> safeContext = sanitizeContext(context);
        try {
            return renderSafe(selected.get(), safeContext);
        } catch (RuntimeException exception) {
            log.error("Alert template rendering failed; using built-in template", exception);
            RenderedAlert fallback = renderSafe(builtIn.get(), safeContext);
            return new RenderedAlert(fallback.getTitle(), fallback.getContent(), fallback.getFormatType(),
                    fallback.isTruncated(), true, exception.getMessage(), safeContext);
        }
    }

    public RenderedAlert render(CompiledAlertTemplate template, Map<String, Object> safeContext) {
        return renderSafe(template, sanitizeContext(safeContext));
    }

    private RenderedAlert renderSafe(CompiledAlertTemplate template, Map<String, Object> values) {
        BoundedWriter title = execute(template.title, values);
        BoundedWriter content = execute(template.content, values);
        boolean truncated = title.truncated || content.truncated;
        if (truncated && template.formatType == AlertFormatType.JSON) {
            throw new IllegalArgumentException("Rendered JSON exceeds output limit; refusing invalid truncated JSON");
        }
        if (template.formatType == AlertFormatType.JSON) {
            try {
                JSON_VALIDATOR.readValue(content.text.toString(), JsonNode.class);
            } catch (JsonProcessingException exception) {
                throw new IllegalArgumentException("Rendered JSON is invalid: " + exception.getOriginalMessage(),
                        exception);
            }
        }
        if (truncated) {
            log.warn("Truncated rendered alert template {} at {} characters", template.id, maxOutputLength);
        }
        return new RenderedAlert(title.text.toString(), content.text.toString(), template.formatType,
                truncated, false, null, values);
    }

    private BoundedWriter execute(Template template, Map<String, Object> context) {
        BoundedWriter writer = new BoundedWriter(maxOutputLength);
        try {
            template.execute(context, writer);
        } catch (OutputLimitReached limit) {
            writer.truncated = true;
        }
        return writer;
    }

    public static Map<String, Object> sanitizeContext(Map<String, Object> context) {
        Objects.requireNonNull(context, "context");
        return (Map<String, Object>) copyValue(context, 0);
    }

    private static Object copyValue(Object value, int depth) {
        if (depth > 64) {
            throw new IllegalArgumentException("Alert context exceeds maximum nesting depth");
        }
        if (value == null || value instanceof String || value instanceof Boolean
                || value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                || value instanceof Float || value instanceof Double
                || value.getClass() == BigDecimal.class || value.getClass() == BigInteger.class) {
            return value;
        }
        if (value instanceof Map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String)) {
                    throw new IllegalArgumentException("Alert context keys must be strings");
                }
                copy.put((String) entry.getKey(), copyValue(entry.getValue(), depth + 1));
            }
            return Collections.unmodifiableMap(copy);
        }
        List<Object> copy = new ArrayList<>();
        if (value instanceof Iterable) {
            for (Object item : (Iterable<?>) value) {
                copy.add(copyValue(item, depth + 1));
            }
        } else if (value instanceof Object[]) {
            for (Object item : (Object[]) value) {
                copy.add(copyValue(item, depth + 1));
            }
        } else if (value instanceof int[]) {
            for (int item : (int[]) value) {
                copy.add(item);
            }
        } else if (value instanceof long[]) {
            for (long item : (long[]) value) {
                copy.add(item);
            }
        } else if (value instanceof double[]) {
            for (double item : (double[]) value) {
                copy.add(item);
            }
        } else if (value instanceof float[]) {
            for (float item : (float[]) value) {
                copy.add(item);
            }
        } else if (value instanceof short[]) {
            for (short item : (short[]) value) {
                copy.add(item);
            }
        } else if (value instanceof byte[]) {
            for (byte item : (byte[]) value) {
                copy.add(item);
            }
        } else if (value instanceof boolean[]) {
            for (boolean item : (boolean[]) value) {
                copy.add(item);
            }
        } else if (value instanceof char[]) {
            for (char item : (char[]) value) {
                copy.add(String.valueOf(item));
            }
        } else {
            throw new IllegalArgumentException("Unsupported alert context value type: " + value.getClass().getName());
        }
        return Collections.unmodifiableList(copy);
    }

    private static String escapeJson(String value) {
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

    private static final class MapOnlyCollector implements Mustache.Collector {

        public Iterator<?> toIterator(Object value) {
            return value instanceof List ? ((List<?>) value).iterator() : null;
        }

        public Mustache.VariableFetcher createFetcher(Object context, String name) {
            return context instanceof Map ? (object, key) -> ((Map<?, ?>) object).containsKey(key)
                    ? ((Map<?, ?>) object).get(key)
                    : Template.NO_FETCHER_FOUND : null;
        }

        public <K, V> Map<K, V> createFetcherCache() {
            return new ConcurrentHashMap<>();
        }
    }

    private static final class OutputLimitReached extends RuntimeException {
    }

    private static final class BoundedWriter extends Writer {

        private final int limit;
        private final StringBuilder text = new StringBuilder();
        private boolean truncated;

        private BoundedWriter(int limit) {
            this.limit = limit;
        }

        public void write(char[] characters, int offset, int length) {
            int remaining = limit - text.length();
            text.append(characters, offset, Math.min(remaining, length));
            if (length > remaining) {
                throw new OutputLimitReached();
            }
        }

        public void flush() {
        }

        public void close() {
        }
    }
}
