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
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import com.samskivert.mustache.Mustache;

class AlertTemplateRendererTest {

    private final AlertTemplateRenderer renderer = new AlertTemplateRenderer();

    @Test
    void titlesArePlainTextForEveryBodyFormat() {
        String title = "Revenue \"A&B\" \\test | [value]";
        for (AlertFormatType format : AlertFormatType.values()) {
            AlertTemplate template = template(format, format == AlertFormatType.JSON ? "{}" : "{{value}}");
            template.setTitleTemplate("{{value}}");
            RenderedAlert rendered = renderer.render(template, Collections.singletonMap("value", title));
            Assertions.assertEquals(title, rendered.getTitle());
            if (format == AlertFormatType.HTML) {
                Assertions.assertEquals("Revenue &quot;A&amp;B&quot; \\test | [value]", rendered.getContent());
            }
        }
    }

    @Test
    void serviceLoadedFormatImplementationsCoverAllFormats() {
        java.util.Set<AlertFormatType> formats = java.util.EnumSet.noneOf(AlertFormatType.class);
        for (AlertFormatRenderer format : java.util.ServiceLoader.load(AlertFormatRenderer.class)) {
            Assertions.assertTrue(formats.add(format.format()));
            Assertions.assertTrue(format instanceof AbstractMustacheAlertFormatRenderer);
        }
        Assertions.assertEquals(java.util.EnumSet.allOf(AlertFormatType.class), formats);
    }

    @Test
    void titleUtf8BudgetIsEnforcedSeparatelyFromMediumtextContent() {
        String emoji = String.join("", Collections.nCopies(20000, "🚨"));
        Assertions.assertFalse(renderer.validate(emoji, "content").isValid());
        Assertions.assertTrue(renderer.validate("title", emoji).isValid());
    }

    @Test
    void markdownSubstitutionsCannotIntroduceTableRowsOrColumnsButRawSyntaxIsPreserved() {
        String value = "a|`[x]\\b\r\nsecond\nthird";
        AlertTemplate escaped = template(AlertFormatType.MARKDOWN, "| value |\n| {{value}} |");
        String result = renderer.render(escaped, Collections.singletonMap("value", value)).getContent();
        Assertions.assertEquals("| value |\n| a\\|\\`\\[x\\]\\\\b<br>second<br>third |", result);
        Assertions.assertEquals(value, renderer.render(template(AlertFormatType.MARKDOWN, "{{{value}}}"),
                Collections.singletonMap("value", value)).getContent());
        Assertions.assertEquals(value, renderer.render(template(AlertFormatType.TEXT, "{{value}}"),
                Collections.singletonMap("value", value)).getContent());
    }

    @Test
    void substitutesVariablesSectionsInvertedSectionsAndLists() {
        AlertTemplate template = template(AlertFormatType.TEXT,
                "{{#enabled}}{{#items}}[{{name}}]{{/items}}{{/enabled}}{{^absent}} empty{{/absent}}");
        Map<String, Object> context = new HashMap<>();
        context.put("enabled", true);
        context.put("items",
                Arrays.asList(Collections.singletonMap("name", "one"), Collections.singletonMap("name", "two")));
        Assertions.assertEquals("[one][two] empty", renderer.render(template, context).getContent());
    }

    @Test
    void missingAndNullVariablesAreEmpty() {
        Map<String, Object> context = new HashMap<>();
        context.put("nullable", null);
        Assertions.assertEquals("||", renderer
                .render(template(AlertFormatType.TEXT, "{{missing}}|{{nullable}}|{{x.y}}"), context).getContent());
    }

    @Test
    void htmlEscapesUntrustedValuesButAllowsExplicitTripleBraces() {
        String value = "<script>\"'&</script>";
        RenderedAlert result = renderer.render(template(AlertFormatType.HTML, "{{value}}|{{{value}}}"),
                Collections.singletonMap("value", value));
        Assertions.assertTrue(result.getContent().startsWith("&lt;script&gt;&quot;&#39;&amp;&lt;/script&gt;|"));
        Assertions.assertTrue(result.getContent().endsWith(value));
    }

    @Test
    void markdownAndTextDoNotEscapeHtmlCharacters() {
        for (AlertFormatType format : Arrays.asList(AlertFormatType.TEXT, AlertFormatType.MARKDOWN)) {
            Assertions.assertEquals(format == AlertFormatType.TEXT ? "<>&\"'" : "<\\>&\"'", renderer
                    .render(template(format, "{{value}}"), Collections.singletonMap("value", "<>&\"'")).getContent());
        }
    }

    @Test
    void jsonEscapesQuotesBackslashesWhitespaceAndAllControlCharacters() {
        StringBuilder text = new StringBuilder("quoted \" \\ stacktrace");
        for (char character = 0; character < 32; character++) {
            text.append(character);
        }
        RenderedAlert rendered = renderer.render(template(AlertFormatType.JSON, "{\"value\":\"{{value}}\"}"),
                Collections.singletonMap("value", text.toString()));
        Assertions.assertEquals(text.toString(), JSONUtils.toMap(rendered.getContent()).get("value"));
        Assertions.assertTrue(rendered.getContent().contains("\\b\\t\\n"));
    }

    @Test
    void supportsObjectAndPrimitiveArraysWithoutReflection() {
        Map<String, Object> context = new HashMap<>();
        context.put("values", new int[]{1, 2, 3});
        Assertions.assertEquals("123",
                renderer.render(template(AlertFormatType.TEXT, "{{#values}}{{.}}{{/values}}"), context).getContent());
        context.put("values", new String[]{"a", "b"});
        Assertions.assertEquals("ab",
                renderer.render(template(AlertFormatType.TEXT, "{{#values}}{{.}}{{/values}}"), context).getContent());
    }

    @Test
    void cannotResolveStringMethodsClassesOrBeanProperties() {
        AlertTemplate template = template(AlertFormatType.TEXT,
                "{{text.class}}|{{text.getClass}}|{{text.length}}|{{text.toString}}|{{class.classLoader}}");
        Assertions.assertEquals("||||",
                renderer.render(template, Collections.singletonMap("text", "secret")).getContent());
        AtomicInteger calls = new AtomicInteger();
        Object bean = new Object() {

            public String getSecret() {
                calls.incrementAndGet();
                return "secret";
            }

            public String toString() {
                calls.incrementAndGet();
                return "unsafe";
            }
        };
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> renderer.render(template, Collections.singletonMap("bean", bean)));
        Assertions.assertEquals(0, calls.get());
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> renderer.render(template, Collections.singletonMap("lambda",
                        (Mustache.Lambda) (fragment, writer) -> calls.incrementAndGet())));
        Assertions.assertEquals(0, calls.get());
    }

    @Test
    void nestedContextsAreCopiedAndFrozenAndCyclesAreRejected() {
        Map<String, Object> nested = new HashMap<>();
        nested.put("value", "before");
        Map<String, Object> context = new HashMap<>();
        context.put("nested", nested);
        Map<String, Object> copied = AlertTemplateRenderer.sanitizeContext(context);
        nested.put("value", "after");
        Assertions.assertEquals("before", ((Map<?, ?>) copied.get("nested")).get("value"));
        Assertions.assertThrows(UnsupportedOperationException.class, () -> copied.put("x", "y"));
        context.put("cycle", context);
        Assertions.assertThrows(IllegalArgumentException.class, () -> AlertTemplateRenderer.sanitizeContext(context));
    }

    @Test
    void validatesBothTemplatesAndRejectsPartialsAndOversizeInput() {
        Assertions.assertTrue(renderer.validate("hello", "{{#list}}{{.}}{{/list}}").isValid());
        TemplateValidationResult invalid = renderer.validate("{{#unclosed}}", "{{> /etc/passwd}}");
        Assertions.assertFalse(invalid.isValid());
        Assertions.assertEquals(2, invalid.getErrors().size());
        Assertions.assertFalse(new AlertTemplateRenderer(4, 10).validate("hello", "ok").isValid());
    }

    @Test
    void boundsRenderedOutputAndReportsTruncation() {
        AlertTemplateRenderer bounded = new AlertTemplateRenderer(1000, 8);
        RenderedAlert result = bounded.render(template(AlertFormatType.TEXT, "{{#items}}XX{{/items}}"),
                Collections.singletonMap("items", Collections.nCopies(1000, true)));
        Assertions.assertEquals("XXXXXXXX", result.getContent());
        Assertions.assertTrue(result.isTruncated());
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> bounded.render(template(AlertFormatType.JSON, "{\"key\":\"a long value\"}"),
                        Collections.emptyMap()));
    }

    @Test
    void compilationAndRenderErrorsUseObservableBuiltInFallback() {
        AlertTemplate invalid = template(AlertFormatType.TEXT, "{{#broken}}");
        AlertTemplate builtIn = template(AlertFormatType.TEXT, "Default {{value}}");
        RenderedAlert result =
                renderer.renderWithFallback(() -> renderer.compile(invalid), () -> renderer.compile(builtIn),
                        Collections.singletonMap("value", "message"));
        Assertions.assertEquals("Default message", result.getContent());
        Assertions.assertTrue(result.isFallbackUsed());
        Assertions.assertNotNull(result.getRenderingError());
        Assertions.assertThrows(RuntimeException.class,
                () -> renderer.renderWithFallback(() -> renderer.compile(invalid), () -> renderer.compile(invalid),
                        Collections.emptyMap()));
    }

    @Test
    void renderTimeLimitErrorsUseTheBuiltInFallback() {
        AlertTemplateRenderer bounded = new AlertTemplateRenderer(1000, 8);
        AlertTemplate largeJson = template(AlertFormatType.JSON, "{\"longValue\":\"larger than eight\"}");
        AlertTemplate builtIn = template(AlertFormatType.TEXT, "safe");
        RenderedAlert result = bounded.renderWithFallback(() -> bounded.compile(largeJson),
                () -> bounded.compile(builtIn), Collections.emptyMap());
        Assertions.assertEquals("safe", result.getContent());
        Assertions.assertTrue(result.isFallbackUsed());
        Assertions.assertTrue(result.getRenderingError().contains("output limit"));
    }

    @Test
    void malformedRenderedJsonUsesAnObservableFallback() {
        AlertTemplate invalid = template(AlertFormatType.JSON, "{\"value\":\"{{{value}}}\"}");
        AlertTemplate builtIn = template(AlertFormatType.JSON, "{\"message\":\"safe\"}");
        RenderedAlert result =
                renderer.renderWithFallback(() -> renderer.compile(invalid), () -> renderer.compile(builtIn),
                        Collections.singletonMap("value", "unescaped \" quote"));
        Assertions.assertTrue(result.isFallbackUsed());
        Assertions.assertTrue(result.getRenderingError().contains("JSON is invalid"));
        Assertions.assertEquals("safe", JSONUtils.toMap(result.getContent()).get("message"));
    }

    @Test
    void rendererIsAvailableAsASharedSpringBean() {
        try (
                AnnotationConfigApplicationContext context =
                        new AnnotationConfigApplicationContext(
                                AlertTemplateConfiguration.class)) {
            Assertions.assertNotNull(context.getBean(AlertTemplateRenderer.class));
        }
    }

    @Test
    void previewUsesRegistrySamplesAndAllowsExplicitSampleContext() {
        AlertTemplate template = template(AlertFormatType.TEXT, "{{taskName}}");
        Assertions.assertEquals("Example task", renderer.preview(template, AlertType.TASK_FAILURE, null).getContent());
        Assertions.assertEquals("custom",
                renderer.preview(template, AlertType.TASK_FAILURE, Collections.singletonMap("taskName", "custom"))
                        .getContent());
    }

    private AlertTemplate template(AlertFormatType format, String content) {
        AlertTemplate template = new AlertTemplate();
        template.setId(1);
        template.setFormatType(format);
        template.setTitleTemplate("Title");
        template.setContentTemplate(content);
        return template;
    }
}
