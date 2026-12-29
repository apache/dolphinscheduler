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

package org.apache.dolphinscheduler.service.alert;

import org.apache.dolphinscheduler.common.alert.AlertContext;
import org.apache.dolphinscheduler.common.enums.AlertType;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import lombok.Getter;

/** Immutable scalar snapshot; changing the live workflow or task cannot change an emitted event. */
@Getter
public final class AlertTriggerEvent {

    private final AlertType alertType;
    private final Map<String, Object> context;

    public AlertTriggerEvent(AlertContext context) {
        this.alertType = Objects.requireNonNull(context.getAlertType(), "alertType");
        this.context = Collections.unmodifiableMap(new LinkedHashMap<>(context.toTemplateMap()));
    }
}
