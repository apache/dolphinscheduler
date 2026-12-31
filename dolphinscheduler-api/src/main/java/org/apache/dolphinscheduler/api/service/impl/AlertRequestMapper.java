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

package org.apache.dolphinscheduler.api.service.impl;

import org.apache.dolphinscheduler.api.enums.Status;
import org.apache.dolphinscheduler.api.exceptions.ServiceException;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

final class AlertRequestMapper {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private AlertRequestMapper() {
    }

    static <T> T merge(ObjectNode request, T entity, String allowedFields, String jsonFields) {
        Set<String> allowed = new HashSet<>(Arrays.asList(allowedFields.split(",")));
        Set<String> json = new HashSet<>(Arrays.asList(jsonFields.split(",")));
        ObjectNode merged = MAPPER.valueToTree(entity);
        request.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            if (!allowed.contains(key)) {
                throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, key);
            }
            if (json.contains(key) && !entry.getValue().isNull()) {
                if (!(entry.getValue().isArray() || entry.getValue().isObject())) {
                    throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR,
                            key + " must be JSON array/object");
                }
                merged.put(key, entry.getValue().toString());
            } else {
                merged.set(key, entry.getValue());
            }
        });
        try {
            return (T) MAPPER.convertValue(merged, entity.getClass());
        } catch (IllegalArgumentException ex) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, ex.getMessage());
        }
    }

    static void page(int number, int size) {
        if (number < 1 || size < 1 || size > 1000) {
            throw new ServiceException(Status.REQUEST_PARAMS_NOT_VALID_ERROR, "pageNo/pageSize (1..1000)");
        }
    }
}
