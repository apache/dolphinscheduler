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

package org.apache.dolphinscheduler.plugin.task.dinky;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.enums.DataType;
import org.apache.dolphinscheduler.plugin.task.api.enums.Direct;
import org.apache.dolphinscheduler.plugin.task.api.log.TaskLogMarkers;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class DinkyTaskSensitiveDataTest {

    @Test
    void testCredentialBearingLogsAreExcludedFromTaskInstanceLog() throws Exception {
        DinkyParameters parameters = new DinkyParameters();
        parameters.setAddress("http://localhost:8888");
        parameters.setTaskId("1");
        parameters.setLocalParams(Arrays.asList(
                Property.builder()
                        .prop("access-key")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("access-secret!with,punctuation")
                        .build(),
                Property.builder()
                        .prop("secret-key")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("secret/value:with;punctuation")
                        .build(),
                Property.builder()
                        .prop("ordinary-param")
                        .direct(Direct.IN)
                        .type(DataType.VARCHAR)
                        .value("ordinary-value")
                        .build()));

        TaskExecutionContext context = new TaskExecutionContext();
        context.setTaskParams(JSONUtils.toJsonString(parameters));
        context.setPrepareParamsMap(Collections.emptyMap());

        Logger logger = (Logger) LoggerFactory.getLogger(DinkyTask.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            DinkyTask task = new DinkyTask(context);
            task.init();

            Method generateVariables = DinkyTask.class.getDeclaredMethod("generateVariables");
            generateVariables.setAccessible(true);
            generateVariables.invoke(task);

            assertEquals(2, appender.list.size());
            for (ILoggingEvent event : appender.list) {
                assertTrue(event.getMarker().contains(TaskLogMarkers.excludeInTaskLog()));
            }
            assertTrue(appender.list.get(0).getFormattedMessage().contains("access-secret!with,punctuation"));
            assertTrue(appender.list.get(0).getFormattedMessage().contains("secret/value:with;punctuation"));
            assertTrue(appender.list.get(1).getFormattedMessage().contains("access-secret!with,punctuation"));
            assertTrue(appender.list.get(1).getFormattedMessage().contains("secret/value:with;punctuation"));
            assertTrue(appender.list.get(0).getFormattedMessage().contains("ordinary-value"));
            assertTrue(appender.list.get(1).getFormattedMessage().contains("ordinary-value"));
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }
}
