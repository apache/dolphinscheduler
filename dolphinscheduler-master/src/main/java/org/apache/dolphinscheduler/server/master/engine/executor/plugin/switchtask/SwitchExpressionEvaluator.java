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

package org.apache.dolphinscheduler.server.master.engine.executor.plugin.switchtask;

import org.apache.dolphinscheduler.common.thread.ThreadUtils;
import org.apache.dolphinscheduler.server.master.config.LogicTaskConfig.SwitchSandboxConfig;
import org.apache.dolphinscheduler.server.master.config.MasterConfig;
import org.apache.dolphinscheduler.server.master.utils.SwitchTaskUtils;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import javax.annotation.PreDestroy;
import javax.script.ScriptException;

import lombok.extern.slf4j.Slf4j;

import org.springframework.stereotype.Component;

import delight.nashornsandbox.NashornSandbox;
import delight.nashornsandbox.NashornSandboxes;

@Slf4j
@Component
public class SwitchExpressionEvaluator {

    private final NashornSandbox sandbox = NashornSandboxes.create();
    private final ReentrantLock sandboxLock = new ReentrantLock(true);
    private final long lockTimeoutMillis;

    public SwitchExpressionEvaluator(MasterConfig masterConfig) {
        SwitchSandboxConfig config = masterConfig.getLogicTaskConfig().getSwitchSandbox();
        lockTimeoutMillis = config.getLockTimeout().toMillis();
        // Load the built-in polyfill before applying per-expression limits.
        try {
            sandbox.eval(SwitchTaskUtils.NASHORN_POLYFILL_ARRAY_PROTOTYPE_INCLUDES);
        } catch (ScriptException e) {
            log.error("failed to load Nashorn polyfill", e);
        }
        sandbox.setMaxCPUTime(config.getMaxCpuTime().toMillis());
        sandbox.setMaxMemory(config.getMaxMemory().toBytes());
        sandbox.setExecutor(new ThreadPoolExecutor(0, 1, 60, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(1), ThreadUtils.newDaemonThreadFactory("SwitchSandbox-%d")));
    }

    public boolean evaluate(String expression) throws ScriptException {
        // Nashorn prepares scripts on the caller thread before submitting them to the executor.
        try {
            if (!sandboxLock.tryLock(lockTimeoutMillis, TimeUnit.MILLISECONDS)) {
                throw new RejectedExecutionException("Timed out waiting for the Switch sandbox");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RejectedExecutionException("Interrupted while waiting for the Switch sandbox", e);
        }
        try {
            return Boolean.TRUE.equals(sandbox.eval(expression));
        } finally {
            sandboxLock.unlock();
        }
    }

    @PreDestroy
    public void close() {
        sandbox.getExecutor().shutdown();
    }
}
