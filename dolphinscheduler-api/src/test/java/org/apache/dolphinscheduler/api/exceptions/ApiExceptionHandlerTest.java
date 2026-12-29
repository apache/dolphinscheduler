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
import org.apache.dolphinscheduler.api.controller.BaseController;
import org.apache.dolphinscheduler.api.controller.TenantController;
import org.apache.dolphinscheduler.api.controller.WorkflowDefinitionController;
import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.enums.TenantStatus;
import org.apache.dolphinscheduler.api.utils.Result;
import org.apache.dolphinscheduler.dao.entity.User;

import java.lang.reflect.Method;
import java.text.MessageFormat;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @Test
    void createTenantKeepsCreatedStatusForBothExceptionPaths() throws NoSuchMethodException {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        HandlerMethod create = new HandlerMethod(new TenantController(), "createTenant",
                User.class, String.class, String.class);
        ServiceException duplicate = new ServiceException(TenantStatus.OS_TENANT_CODE_EXIST, "alice");
        ResponseEntity<Result<Object>> business = handler.exceptionHandler(duplicate, create);
        Assertions.assertEquals(HttpStatus.CREATED, business.getStatusCode());
        Assertions.assertEquals("Tenant-001", business.getBody().getCode());
        Assertions.assertEquals(duplicate.getMessage(), business.getBody().getMsg());

        ResponseEntity<Result<Object>> unknown = handler.exceptionHandler(new RuntimeException("failed"), create);
        Assertions.assertEquals(HttpStatus.CREATED, unknown.getStatusCode());
        Assertions.assertEquals("10084", unknown.getBody().getCode());
        Assertions.assertEquals(Status.CREATE_TENANT_ERROR.getMsg() + ":failed", unknown.getBody().getMsg());
    }

    @Test
    void deleteTenantKeepsOkStatusForBothExceptionPaths() throws NoSuchMethodException {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        HandlerMethod delete = new HandlerMethod(new TenantController(), "deleteTenantById", User.class, int.class);
        ResponseEntity<Result<Object>> response = handler.exceptionHandler(
                new ServiceException(TenantStatus.DELETE_TENANT_BY_ID_FAIL, 2), delete);
        Assertions.assertEquals(HttpStatus.OK, response.getStatusCode());
        Assertions.assertEquals("Tenant-004", response.getBody().getCode());
        Assertions.assertEquals(MessageFormat.format(TenantStatus.DELETE_TENANT_BY_ID_FAIL.getMsg(), 2),
                response.getBody().getMsg());

        ResponseEntity<Result<Object>> unknown = handler.exceptionHandler(new RuntimeException("failed"), delete);
        Assertions.assertEquals(HttpStatus.OK, unknown.getStatusCode());
        Assertions.assertEquals("10088", unknown.getBody().getCode());
    }

    @Test
    void fallsBackToClassStatusOrOkWithoutAnnotations() throws NoSuchMethodException {
        ApiExceptionHandler handler = new ApiExceptionHandler();
        HandlerMethod method = new HandlerMethod(new AcceptedController(), "handle");
        ResponseEntity<Result<Object>> response = handler.exceptionHandler(new RuntimeException("failed"), method);
        Assertions.assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        Assertions.assertEquals("10000", response.getBody().getCode());
        Assertions.assertEquals(MessageFormat.format(Status.INTERNAL_SERVER_ERROR_ARGS.getMsg(), "failed"),
                response.getBody().getMsg());

        HandlerMethod unannotated = new HandlerMethod(new BaseController(), "success");
        Assertions.assertEquals(HttpStatus.OK, handler.exceptionHandler(new RuntimeException(), unannotated)
                .getStatusCode());
    }

    @ResponseStatus(HttpStatus.ACCEPTED)
    private static class AcceptedController {

        public void handle() {
        }
    }
}
