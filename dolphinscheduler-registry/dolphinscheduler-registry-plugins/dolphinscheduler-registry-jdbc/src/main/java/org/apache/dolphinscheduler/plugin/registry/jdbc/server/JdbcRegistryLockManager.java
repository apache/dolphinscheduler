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

import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistryProperties;
import org.apache.dolphinscheduler.plugin.registry.jdbc.LockUtils;
import org.apache.dolphinscheduler.plugin.registry.jdbc.model.DTO.JdbcRegistryLockDTO;
import org.apache.dolphinscheduler.plugin.registry.jdbc.repository.JdbcRegistryLockRepository;

import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.dao.DuplicateKeyException;

@Slf4j
public class JdbcRegistryLockManager implements IJdbcRegistryLockManager {

    private final JdbcRegistryProperties jdbcRegistryProperties;
    private final JdbcRegistryLockRepository jdbcRegistryLockRepository;

    // lockKey -> LockEntry
    private final Map<String, LockEntry> jdbcRegistryLockHolderMap = new ConcurrentHashMap<>();

    public JdbcRegistryLockManager(JdbcRegistryProperties jdbcRegistryProperties,
                                   JdbcRegistryLockRepository jdbcRegistryLockRepository) {
        this.jdbcRegistryProperties = jdbcRegistryProperties;
        this.jdbcRegistryLockRepository = jdbcRegistryLockRepository;
    }

    /**
     * The timed acquisition retries at least this many times within its timeout, so a lock released shortly after a
     * failed attempt can still be taken before the deadline even when the timeout is shorter than the heartbeat.
     */
    private static final int MIN_RETRIES_WITHIN_TIMEOUT = 10;

    @Override
    public void acquireJdbcRegistryLock(Long clientId, String lockKey) throws InterruptedException {
        String lockOwner = LockUtils.getLockOwner();
        while (true) {
            if (tryReenterLock(lockKey, lockOwner)) {
                return;
            }
            JdbcRegistryLockDTO jdbcRegistryLock = JdbcRegistryLockDTO.builder()
                    .lockKey(lockKey)
                    .clientId(clientId)
                    .lockOwner(lockOwner)
                    .createTime(new Date())
                    .build();
            try {
                jdbcRegistryLockRepository.insert(jdbcRegistryLock);
                jdbcRegistryLockHolderMap.put(lockKey, LockEntry.builder()
                        .lockKey(lockKey)
                        .lockOwner(lockOwner)
                        .jdbcRegistryLock(jdbcRegistryLock)
                        .build());
                log.debug("{} acquire the lock {} success", lockOwner, lockKey);
                return;
            } catch (DuplicateKeyException duplicateKeyException) {
                // The lock is already exist, wait it release.
            }
            log.debug("{} acquire the lock {} failed try again", lockOwner, lockKey);
            // acquire failed, wait and try again; an interrupt ends the acquisition instead of retrying
            try {
                Thread.sleep(jdbcRegistryProperties.getHeartbeatRefreshInterval().toMillis());
            } catch (InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
                throw interruptedException;
            }
        }
    }

    private boolean tryReenterLock(String lockKey, String lockAcquirer) {
        LockEntry lockEntry = jdbcRegistryLockHolderMap.get(lockKey);
        if (lockEntry != null && lockAcquirer.equals(lockEntry.getLockOwner())) {
            lockEntry.lockCount.incrementAndGet();
            return true;
        }
        return false;
    }

    @Override
    public boolean acquireJdbcRegistryLock(Long clientId, String lockKey, long timeout) {
        String lockOwner = LockUtils.getLockOwner();
        long retryIntervalMillis = Math.max(1L, Math.min(
                jdbcRegistryProperties.getHeartbeatRefreshInterval().toMillis(), timeout / MIN_RETRIES_WITHIN_TIMEOUT));
        long start = System.currentTimeMillis();
        while (System.currentTimeMillis() - start <= timeout) {
            if (tryReenterLock(lockKey, lockOwner)) {
                return true;
            }
            JdbcRegistryLockDTO jdbcRegistryLock = JdbcRegistryLockDTO.builder()
                    .lockKey(lockKey)
                    .clientId(clientId)
                    .lockOwner(lockOwner)
                    .createTime(new Date())
                    .build();
            try {
                jdbcRegistryLockRepository.insert(jdbcRegistryLock);
                jdbcRegistryLockHolderMap.put(lockKey, LockEntry.builder()
                        .lockKey(lockKey)
                        .lockOwner(lockOwner)
                        .jdbcRegistryLock(jdbcRegistryLock)
                        .build());
                log.debug("{} acquire the lock {} success", lockOwner, lockKey);
                return true;
            } catch (DuplicateKeyException duplicateKeyException) {
                // The lock is already exist, wait it release.
            }
            log.debug("{} acquire the lock {} failed try again", lockOwner, lockKey);
            // acquire failed, wait (never beyond the timeout) and try again; an interrupt gives up
            long remainingMillis = timeout - (System.currentTimeMillis() - start);
            if (remainingMillis <= 0) {
                break;
            }
            try {
                Thread.sleep(Math.min(retryIntervalMillis, remainingMillis));
            } catch (InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
                log.debug("{} stop acquiring the lock {}: interrupted", lockOwner, lockKey);
                return false;
            }
        }
        return false;
    }

    @Override
    public void releaseJdbcRegistryLock(Long clientId, String lockKey) {
        String lockOwner = LockUtils.getLockOwner();
        LockEntry lockEntry = jdbcRegistryLockHolderMap.get(lockKey);
        if (lockEntry == null || !lockOwner.equals(lockEntry.getLockOwner())) {
            return;
        }
        if (!clientId.equals(lockEntry.getJdbcRegistryLock().getClientId())) {
            throw new UnsupportedOperationException(
                    "The client " + clientId + " is not the lock owner of the lock: " + lockKey);
        }
        int newLockCount = lockEntry.lockCount.decrementAndGet();
        if (newLockCount > 0) {
            return;
        }
        if (newLockCount < 0) {
            throw new IllegalMonitorStateException("Jdbc lock count has gone negative for lock: " + lockKey);
        }
        jdbcRegistryLockRepository.deleteById(lockEntry.getJdbcRegistryLock().getId());
        jdbcRegistryLockHolderMap.remove(lockKey);
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class LockEntry {

        private String lockKey;
        private String lockOwner;
        final AtomicInteger lockCount = new AtomicInteger(1);
        private JdbcRegistryLockDTO jdbcRegistryLock;
    }
}
