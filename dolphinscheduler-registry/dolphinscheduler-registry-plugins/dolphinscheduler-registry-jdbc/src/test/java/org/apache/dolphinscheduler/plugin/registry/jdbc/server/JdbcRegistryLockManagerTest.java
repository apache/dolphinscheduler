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

package org.apache.dolphinscheduler.plugin.registry.jdbc.server;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistryProperties;
import org.apache.dolphinscheduler.plugin.registry.jdbc.model.DTO.JdbcRegistryLockDTO;
import org.apache.dolphinscheduler.plugin.registry.jdbc.repository.JdbcRegistryLockRepository;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DuplicateKeyException;

class JdbcRegistryLockManagerTest {

    @Test
    void acquireWithTimeout_duplicateKey_sleepsBetweenRetriesAndHonorsTimeout() {
        JdbcRegistryProperties properties = new JdbcRegistryProperties();
        properties.setHeartbeatRefreshInterval(Duration.ofMillis(100));
        JdbcRegistryLockRepository repository = Mockito.mock(JdbcRegistryLockRepository.class);
        AtomicInteger insertAttempts = new AtomicInteger();
        Mockito.doAnswer(invocation -> {
            insertAttempts.incrementAndGet();
            throw new DuplicateKeyException("duplicate");
        }).when(repository).insert(Mockito.any(JdbcRegistryLockDTO.class));
        JdbcRegistryLockManager lockManager = new JdbcRegistryLockManager(properties, repository);

        long start = System.currentTimeMillis();
        boolean acquired = lockManager.acquireJdbcRegistryLock(1L, "/lock", 250);
        long elapsed = System.currentTimeMillis() - start;

        assertFalse(acquired);
        assertTrue(insertAttempts.get() <= 5, "insert attempts: " + insertAttempts.get());
        assertTrue(elapsed < 1000, "elapsed: " + elapsed);
    }

    @Test
    void acquireWithTimeout_longInterval_doesNotOvershootTimeout() {
        JdbcRegistryProperties properties = new JdbcRegistryProperties();
        properties.setHeartbeatRefreshInterval(Duration.ofSeconds(3));
        JdbcRegistryLockRepository repository = Mockito.mock(JdbcRegistryLockRepository.class);
        Mockito.doThrow(new DuplicateKeyException("duplicate")).when(repository)
                .insert(Mockito.any(JdbcRegistryLockDTO.class));
        JdbcRegistryLockManager lockManager = new JdbcRegistryLockManager(properties, repository);

        long start = System.currentTimeMillis();
        boolean acquired = lockManager.acquireJdbcRegistryLock(1L, "/lock", 200);
        long elapsed = System.currentTimeMillis() - start;

        assertFalse(acquired);
        assertTrue(elapsed < 1500, "elapsed: " + elapsed);
    }

    @Test
    void acquire_duplicateKey_retriesAfterInterval() {
        JdbcRegistryProperties properties = new JdbcRegistryProperties();
        properties.setHeartbeatRefreshInterval(Duration.ofMillis(100));
        JdbcRegistryLockRepository repository = Mockito.mock(JdbcRegistryLockRepository.class);
        AtomicInteger insertAttempts = new AtomicInteger();
        Mockito.doAnswer(invocation -> {
            if (insertAttempts.incrementAndGet() <= 2) {
                throw new DuplicateKeyException("duplicate");
            }
            return null;
        }).when(repository).insert(Mockito.any(JdbcRegistryLockDTO.class));
        JdbcRegistryLockManager lockManager = new JdbcRegistryLockManager(properties, repository);

        long start = System.currentTimeMillis();
        lockManager.acquireJdbcRegistryLock(1L, "/lock");
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(insertAttempts.get() == 3);
        assertTrue(elapsed >= 150, "elapsed: " + elapsed);
    }
}
