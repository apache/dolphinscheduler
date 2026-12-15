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

package org.apache.dolphinscheduler.server.master.config;

import java.time.Duration;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import org.springframework.util.unit.DataSize;
import org.springframework.validation.Errors;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class LogicTaskConfig {

    @Builder.Default
    private int taskExecutorThreadCount = Runtime.getRuntime().availableProcessors() * 2 + 1;

    @Builder.Default
    private SwitchSandboxConfig switchSandbox = new SwitchSandboxConfig();

    @Data
    public static class SwitchSandboxConfig {

        private Duration maxCpuTime = Duration.ofMillis(500);
        private DataSize maxMemory = DataSize.ofMegabytes(32);
        private Duration lockTimeout = Duration.ofSeconds(30);

        public void validate(Errors errors) {
            if (maxCpuTime.toMillis() <= 0) {
                errors.rejectValue("logicTaskConfig.switchSandbox.maxCpuTime", null, "must be at least 1ms");
            }
            if (maxMemory.toBytes() <= 0) {
                errors.rejectValue("logicTaskConfig.switchSandbox.maxMemory", null, "must be positive");
            }
            if (lockTimeout.toMillis() <= 0) {
                errors.rejectValue("logicTaskConfig.switchSandbox.lockTimeout", null, "must be at least 1ms");
            }
        }
    }
}
