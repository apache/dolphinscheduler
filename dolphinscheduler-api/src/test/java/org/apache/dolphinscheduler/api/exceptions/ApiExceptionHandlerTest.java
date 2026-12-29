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

package org.apache.dolphinscheduler.api.exceptions;

import org.apache.dolphinscheduler.api.controller.AccessTokenController;
import org.apache.dolphinscheduler.api.controller.WorkflowDefinitionController;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.dao.entity.User;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.HandlerMethod;

public class ApiExceptionHandlerTest {

    @Test
    public void exceptionHandler() throws NoSuchMethodException {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        AccessTokenController controller = new AccessTokenController();
        Method method =
                controller.getClass().getMethod("createToken", User.class, int.class, String.class, String.class);
        HandlerMethod hm = new HandlerMethod(controller, method);
        ResponseEntity<Result<Object>> response = handler.exceptionHandler(new RuntimeException("test exception"), hm);
        Assertions.assertEquals(Status.CREATE_ACCESS_TOKEN_ERROR.getCode(), response.getBody().getCode());
    }

    @Test
    public void preserveStringServiceExceptionCode() throws NoSuchMethodException {
        AccessTokenController controller = new AccessTokenController();
        Method method =
                controller.getClass().getMethod("createToken", User.class, int.class, String.class, String.class);
        ServiceException exception = new ServiceException("Tenant-001", "tenant already exists");
        Result<Object> body =
                new ApiExceptionHandler().exceptionHandler(exception, new HandlerMethod(controller, method))
                        .getBody();
        Assertions.assertEquals("Tenant-001", body.getCode());
        Assertions.assertEquals(exception.getMessage(), body.getMsg());
        Assertions.assertTrue(body.isFailed());
    }

    @Test
    public void exceptionHandlerRuntime() throws NoSuchMethodException {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        WorkflowDefinitionController controller = new WorkflowDefinitionController();
        Method method =
                controller.getClass().getMethod("queryAllWorkflowDefinitionByProjectCode", User.class, long.class);
        HandlerMethod hm = new HandlerMethod(controller, method);
        ResponseEntity<Result<Object>> response = handler.exceptionHandler(new RuntimeException("test exception"), hm);
        Assertions.assertEquals(Status.QUERY_WORKFLOW_DEFINITION_LIST.getCode(),
                response.getBody().getCode());
    }
}
