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

package org.apache.dolphinscheduler.api.enums;

import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;

public class StatusTest {

    @Test
    public void testGetCode() {
        Assertions.assertEquals(0, Status.SUCCESS.getCode());
        Assertions.assertNotEquals(0, Status.REQUEST_PARAMS_NOT_VALID_ERROR.getCode());
    }

    @Test
    public void testGetMsg() {
        LocaleContext original = LocaleContextHolder.getLocaleContext();
        try {
            LocaleContextHolder.setLocale(Locale.US);
            Assertions.assertEquals("success", Status.SUCCESS.getMsg());
            LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
            Assertions.assertEquals("成功", Status.SUCCESS.getMsg());
        } finally {
            LocaleContextHolder.setLocaleContext(original);
        }
    }

    @Test
    public void testGetStatusByCode() {
        // FAILURE
        Optional<ApiStatus> optional = Status.findStatusBy(1);
        Assertions.assertFalse(optional.isPresent());

        // SUCCESS
        optional = Status.findStatusBy(10018);
        Assertions.assertTrue(optional.isPresent());
        Assertions.assertEquals(Status.PROJECT_NOT_FOUND, optional.get());
    }

    @ParameterizedTest
    @CsvSource({
            "10057, QUERY_RESOURCES_LIST_PAGING",
            "10117, DELETE_WORKFLOW_INSTANCE_BY_ID_ERROR",
            "10139, QUERY_WORKFLOW_STATES_COUNT_ERROR",
            "10140, QUERY_ONE_WORKFLOW_STATE_COUNT_ERROR",
            "10141, QUERY_TASK_STATES_COUNT_ERROR",
            "10142, QUERY_ONE_TASK_STATES_COUNT_ERROR",
            "10200, LIST_TASK_TYPE_ERROR",
            "50004, WORKFLOW_DEFINITION_NOT_RELEASE",
            "50014, START_WORKFLOW_INSTANCE_ERROR",
            "50017, QUERY_RECIPIENTS_AND_COPYERS_BY_WORKFLOW_DEFINITION_ERROR",
            "50026, BATCH_DELETE_WORKFLOW_DEFINE_BY_CODES_ERROR",
            "50028, EXPORT_WORKFLOW_DEFINE_BY_ID_ERROR"
    })
    void preservesFirstMatchForSharedCodes(int code, Status expected) {
        Assertions.assertSame(expected, Status.findStatusBy(code).get());
    }
}
