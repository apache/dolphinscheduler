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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistryProperties;
import org.apache.dolphinscheduler.plugin.registry.jdbc.model.DTO.JdbcRegistryLockDTO;
import org.apache.dolphinscheduler.plugin.registry.jdbc.repository.JdbcRegistryLockRepository;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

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
        // Retries are spaced out (a tight loop would make thousands of attempts in 250 ms).
        assertTrue(insertAttempts.get() >= 2 && insertAttempts.get() <= 15, "insert attempts: " + insertAttempts.get());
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
    void acquire_duplicateKey_retriesAfterInterval() throws InterruptedException {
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
    @Test
    void acquireWithTimeout_lockReleasedBeforeTimeout_retriesAndAcquires() {
        JdbcRegistryProperties properties = new JdbcRegistryProperties();
        properties.setHeartbeatRefreshInterval(Duration.ofSeconds(3));
        JdbcRegistryLockRepository repository = Mockito.mock(JdbcRegistryLockRepository.class);
        AtomicInteger insertAttempts = new AtomicInteger();
        Mockito.doAnswer(invocation -> {
            if (insertAttempts.incrementAndGet() == 1) {
                throw new DuplicateKeyException("duplicate");
            }
            return null;
        }).when(repository).insert(Mockito.any(JdbcRegistryLockDTO.class));
        JdbcRegistryLockManager lockManager = new JdbcRegistryLockManager(properties, repository);

        long start = System.currentTimeMillis();
        boolean acquired = lockManager.acquireJdbcRegistryLock(1L, "/lock", 1000);
        long elapsed = System.currentTimeMillis() - start;

        assertTrue(acquired);
        assertEquals(2, insertAttempts.get());
        assertTrue(elapsed < 1000, "elapsed: " + elapsed);
    }

    @Test
    void acquire_interrupted_stopsRetrying() throws Exception {
        JdbcRegistryProperties properties = new JdbcRegistryProperties();
        properties.setHeartbeatRefreshInterval(Duration.ofMillis(50));
        JdbcRegistryLockRepository repository = Mockito.mock(JdbcRegistryLockRepository.class);
        AtomicInteger insertAttempts = new AtomicInteger();
        CountDownLatch firstAttempt = new CountDownLatch(1);
        Mockito.doAnswer(invocation -> {
            insertAttempts.incrementAndGet();
            firstAttempt.countDown();
            throw new DuplicateKeyException("duplicate");
        }).when(repository).insert(Mockito.any(JdbcRegistryLockDTO.class));
        JdbcRegistryLockManager lockManager = new JdbcRegistryLockManager(properties, repository);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean interruptFlag = new AtomicBoolean();

        Thread waiter = new Thread(() -> {
            try {
                lockManager.acquireJdbcRegistryLock(1L, "/lock");
            } catch (Throwable t) {
                thrown.set(t);
                interruptFlag.set(Thread.currentThread().isInterrupted());
            }
        });
        waiter.start();
        assertTrue(firstAttempt.await(5, TimeUnit.SECONDS));
        waiter.interrupt();
        waiter.join(5000);
        int attemptsAfterInterrupt = insertAttempts.get();
        Thread.sleep(300);

        assertFalse(waiter.isAlive());
        assertTrue(thrown.get() instanceof InterruptedException, "thrown: " + thrown.get());
        assertTrue(interruptFlag.get());
        assertEquals(attemptsAfterInterrupt, insertAttempts.get());
    }

    @Test
    void acquireWithTimeout_interrupted_returnsFalseAndStopsRetrying() throws Exception {
        JdbcRegistryProperties properties = new JdbcRegistryProperties();
        properties.setHeartbeatRefreshInterval(Duration.ofMillis(50));
        JdbcRegistryLockRepository repository = Mockito.mock(JdbcRegistryLockRepository.class);
        AtomicInteger insertAttempts = new AtomicInteger();
        CountDownLatch firstAttempt = new CountDownLatch(1);
        Mockito.doAnswer(invocation -> {
            insertAttempts.incrementAndGet();
            firstAttempt.countDown();
            throw new DuplicateKeyException("duplicate");
        }).when(repository).insert(Mockito.any(JdbcRegistryLockDTO.class));
        JdbcRegistryLockManager lockManager = new JdbcRegistryLockManager(properties, repository);
        AtomicReference<Boolean> result = new AtomicReference<>();
        AtomicBoolean interruptFlag = new AtomicBoolean();

        Thread waiter = new Thread(() -> {
            result.set(lockManager.acquireJdbcRegistryLock(1L, "/lock", 10_000));
            interruptFlag.set(Thread.currentThread().isInterrupted());
        });
        waiter.start();
        assertTrue(firstAttempt.await(5, TimeUnit.SECONDS));
        waiter.interrupt();
        waiter.join(5000);
        int attemptsAfterInterrupt = insertAttempts.get();
        Thread.sleep(300);

        assertFalse(waiter.isAlive());
        assertEquals(Boolean.FALSE, result.get());
        assertTrue(interruptFlag.get());
        assertEquals(attemptsAfterInterrupt, insertAttempts.get());
    }
}
