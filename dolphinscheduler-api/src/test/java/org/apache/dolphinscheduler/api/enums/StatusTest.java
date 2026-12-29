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
import org.springframework.context.i18n.LocaleContextHolder;

public class StatusTest {

    @Test
    public void testGetCode() {
        Assertions.assertEquals("0", Status.SUCCESS.getCode());
        Assertions.assertEquals("10009", Status.OS_TENANT_CODE_EXIST.getCode());
    }

    @Test
    public void testGetMsg() {
        LocaleContextHolder.setLocale(Locale.US);
        Assertions.assertEquals("success", Status.SUCCESS.getMsg());

        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
        Assertions.assertEquals("成功", Status.SUCCESS.getMsg());

        LocaleContextHolder.setLocale(Locale.US);
    }

    @Test
    public void testGetStatusByCode() {
        // FAILURE
        Optional<Status> optional = Status.findStatusBy("1");
        Assertions.assertFalse(optional.isPresent());
        Assertions.assertFalse(Status.findStatusBy(null).isPresent());
        Assertions.assertFalse(Status.findStatusBy("Tenant-001").isPresent());

        // Legacy codes can refer to more than one status.
        Assertions.assertEquals(Optional.of(Status.QUERY_RESOURCES_LIST_PAGING), Status.findStatusBy("10057"));
        Assertions.assertEquals(Optional.of(Status.LIST_TASK_TYPE_ERROR), Status.findStatusBy("10200"));

        // SUCCESS
        optional = Status.findStatusBy(new String("10018"));
        Assertions.assertTrue(optional.isPresent());
        Assertions.assertEquals(Status.PROJECT_NOT_FOUND, optional.get());
    }
}
