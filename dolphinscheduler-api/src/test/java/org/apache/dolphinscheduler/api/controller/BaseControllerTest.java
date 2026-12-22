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

package org.apache.dolphinscheduler.api.controller;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.enums.TenantStatus;
import org.apache.dolphinscheduler.api.utils.Result;

import java.text.MessageFormat;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class BaseControllerTest {

    @Test
    void putMsgPreservesDataAndFormatsTenantErrors() {
        BaseController controller = new BaseController();
        Result<String> result = Result.success("data");
        controller.putMsg(result, TenantStatus.TENANT_NOT_EXIST);
        Assertions.assertEquals(10017, result.getCode().intValue());
        Assertions.assertEquals(TenantStatus.TENANT_NOT_EXIST.getMsg(), result.getMsg());

        controller.putMsg(result, TenantStatus.TENANT_NOT_EXIST, 42);
        Assertions.assertEquals(MessageFormat.format(TenantStatus.TENANT_NOT_EXIST.getMsg(), 42), result.getMsg());
        Assertions.assertEquals("data", result.getData());

        controller.putMsg(result, Status.SUCCESS);
        Assertions.assertTrue(result.isSuccess());
    }
}
