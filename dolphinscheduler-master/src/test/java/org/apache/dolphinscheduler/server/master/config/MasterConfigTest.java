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

import static com.google.common.truth.Truth.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.server.master.cluster.loadbalancer.WorkerLoadBalancerConfigurationProperties;
import org.apache.dolphinscheduler.server.master.cluster.loadbalancer.WorkerLoadBalancerType;
import org.apache.dolphinscheduler.server.master.engine.executor.plugin.switchtask.SwitchSandboxConfig;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.BeanPropertyBindingResult;

@AutoConfigureMockMvc
@SpringBootTest(classes = MasterConfig.class, properties = {
        "master.logic-task-config.switch-sandbox.max-cpu-time=750ms",
        "master.logic-task-config.switch-sandbox.max-memory=16MB",
        "master.logic-task-config.switch-sandbox.lock-timeout=5s"
})
public class MasterConfigTest {

    @Autowired
    private MasterConfig masterConfig;

    @Test
    public void switchSandboxDefaults() {
        SwitchSandboxConfig sandbox = new LogicTaskConfig().getSwitchSandbox();
        assertEquals(Duration.ofMillis(500), sandbox.getMaxCpuTime());
        assertEquals(DataSize.ofMegabytes(32), sandbox.getMaxMemory());
        assertEquals(Duration.ofSeconds(30), sandbox.getLockTimeout());
    }

    @Test
    public void switchSandboxOverrides() {
        SwitchSandboxConfig sandbox = masterConfig.getLogicTaskConfig().getSwitchSandbox();
        assertEquals(Duration.ofMillis(750), sandbox.getMaxCpuTime());
        assertEquals(DataSize.ofMegabytes(16), sandbox.getMaxMemory());
        assertEquals(Duration.ofSeconds(5), sandbox.getLockTimeout());
    }

    @Test
    public void rejectInvalidSwitchSandboxLimits() {
        MasterConfig config = new MasterConfig();
        SwitchSandboxConfig sandbox = config.getLogicTaskConfig().getSwitchSandbox();
        sandbox.setMaxCpuTime(Duration.ofNanos(1));
        sandbox.setMaxMemory(DataSize.ofBytes(0));
        sandbox.setLockTimeout(Duration.ofSeconds(-1));
        BeanPropertyBindingResult errors = new BeanPropertyBindingResult(config, "master");
        config.validate(config, errors);
        assertTrue(errors.hasFieldErrors("logicTaskConfig.switchSandbox.maxCpuTime"));
        assertTrue(errors.hasFieldErrors("logicTaskConfig.switchSandbox.maxMemory"));
        assertTrue(errors.hasFieldErrors("logicTaskConfig.switchSandbox.lockTimeout"));
    }

    @Test
    public void getServerLoadProtection() {
        MasterServerLoadProtectionConfig serverLoadProtection = masterConfig.getServerLoadProtection();
        assertTrue(serverLoadProtection.isEnabled());
        assertEquals(0.9, serverLoadProtection.getMaxSystemCpuUsagePercentageThresholds());
        assertEquals(0.9, serverLoadProtection.getMaxJvmCpuUsagePercentageThresholds());
        assertEquals(0.9, serverLoadProtection.getMaxJvmCpuUsagePercentageThresholds());
        assertEquals(0.9, serverLoadProtection.getMaxSystemMemoryUsagePercentageThresholds());
        assertEquals(0.9, serverLoadProtection.getMaxDiskUsagePercentageThresholds());
    }

    @Test
    public void getCommandFetchStrategy() {
        CommandFetchStrategy commandFetchStrategy = masterConfig.getCommandFetchStrategy();
        assertThat(commandFetchStrategy.getType())
                .isEqualTo(CommandFetchStrategy.CommandFetchStrategyType.ID_SLOT_BASED);

        CommandFetchStrategy.IdSlotBasedFetchConfig idSlotBasedFetchConfig =
                (CommandFetchStrategy.IdSlotBasedFetchConfig) commandFetchStrategy.getConfig();
        assertThat(idSlotBasedFetchConfig.getIdStep()).isEqualTo(1);
        assertThat(idSlotBasedFetchConfig.getFetchSize()).isEqualTo(10);
    }

    @Test
    public void getWorkerLoadBalancerConfigurationProperties() {
        WorkerLoadBalancerConfigurationProperties workerLoadBalancerConfigurationProperties =
                masterConfig.getWorkerLoadBalancerConfigurationProperties();
        assertThat(workerLoadBalancerConfigurationProperties.getType())
                .isEqualTo(WorkerLoadBalancerType.DYNAMIC_WEIGHTED_ROUND_ROBIN);

        WorkerLoadBalancerConfigurationProperties.DynamicWeightConfigProperties dynamicWeightConfigProperties =
                workerLoadBalancerConfigurationProperties.getDynamicWeightConfigProperties();
        assertThat(dynamicWeightConfigProperties.getMemoryUsageWeight()).isEqualTo(40);
        assertThat(dynamicWeightConfigProperties.getCpuUsageWeight()).isEqualTo(30);
        assertThat(dynamicWeightConfigProperties.getTaskThreadPoolUsageWeight()).isEqualTo(30);
    }

    @Test
    public void getTaskDispatchPolicy() {
        TaskDispatchPolicy policy = masterConfig.getTaskDispatchPolicy();

        assertThat(policy).isNotNull();
        assertThat(policy.isDispatchTimeoutEnabled()).isFalse();
        assertThat(policy.getMaxTaskDispatchDuration()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    public void getKillApplicationWhenTaskFailover() {
        assertThat(masterConfig.isKillApplicationWhenTaskFailover()).isTrue();
    }
}
