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

package org.apache.dolphinscheduler.alert;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import org.apache.dolphinscheduler.alert.config.AlertConfig;
import org.apache.dolphinscheduler.alert.plugin.AlertPluginManager;
import org.apache.dolphinscheduler.alert.registry.AlertRegistryClient;
import org.apache.dolphinscheduler.alert.rpc.AlertRpcServer;
import org.apache.dolphinscheduler.alert.service.AlertBootstrapService;
import org.apache.dolphinscheduler.alert.service.AlertHAServer;
import org.apache.dolphinscheduler.common.lifecycle.ServerLifeCycleManager;
import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistry;
import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistryAutoConfiguration;
import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistryProperties;
import org.apache.dolphinscheduler.plugin.registry.jdbc.server.IJdbcRegistryServer;
import org.apache.dolphinscheduler.registry.api.enums.RegistryNodeType;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.util.ReflectionTestUtils;

import com.zaxxer.hikari.HikariDataSource;

class AlertJdbcHATest {

    private static final String SELECTOR_PATH = RegistryNodeType.ALERT_HA_LEADER.getRegistryPath();
    private static final String ELECTION_LOCK = SELECTOR_PATH + "-lock";

    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final CountDownLatch acquiring = new CountDownLatch(1);
    private final CountDownLatch timedOut = new CountDownLatch(1);
    private final AlertServer server = new AlertServer();
    private final AlertRpcServer rpcServer = mock(AlertRpcServer.class);
    private AlertHAServer haServer;
    private JdbcRegistry peer;

    @BeforeEach
    void setUp() {
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "registry.type=jdbc", "registry.heartbeat-refresh-interval=1s");
        context.registerBean(DataSource.class, () -> {
            HikariDataSource dataSource = new HikariDataSource();
            dataSource.setJdbcUrl("jdbc:h2:mem:alert-ha-" + UUID.randomUUID()
                    + ";MODE=MySQL;DATABASE_TO_LOWER=true");
            new ResourceDatabasePopulator(new ClassPathResource("sql/dolphinscheduler_h2.sql"))
                    .execute(dataSource);
            return dataSource;
        });
        context.register(ConfigurationPropertiesAutoConfiguration.class, JdbcRegistryAutoConfiguration.class);
        context.refresh();
        JdbcRegistry registry = spy(context.getBean(JdbcRegistry.class));
        Answer<Boolean> acquireLock = invocation -> {
            acquiring.countDown();
            boolean acquired = (Boolean) invocation.callRealMethod();
            if (!acquired) {
                timedOut.countDown();
            }
            return acquired;
        };
        doAnswer(acquireLock).when(registry).acquireLock(ELECTION_LOCK);
        doAnswer(acquireLock).when(registry).acquireLock(eq(ELECTION_LOCK), anyLong());
        peer = new JdbcRegistryAutoConfiguration().jdbcRegistry(context.getBean(JdbcRegistryProperties.class),
                context.getBean(IJdbcRegistryServer.class));
        peer.put(SELECTOR_PATH, "peer", true);
        assertTrue(peer.acquireLock(ELECTION_LOCK));

        AlertConfig config = new AlertConfig();
        config.setAlertServerAddress("localhost:50052");
        haServer = new AlertHAServer(registry, config);
        ReflectionTestUtils.setField(server, "alertHAServer", haServer);
        ReflectionTestUtils.setField(server, "alertPluginManager", mock(AlertPluginManager.class));
        ReflectionTestUtils.setField(server, "alertRpcServer", rpcServer);
        ReflectionTestUtils.setField(server, "alertRegistryClient", mock(AlertRegistryClient.class));
        ReflectionTestUtils.setField(server, "alertBootstrapService", mock(AlertBootstrapService.class));
        server.run();
        assertFalse(haServer.isActive());
    }

    @AfterEach
    void tearDown() {
        if (peer != null) {
            peer.releaseLock(ELECTION_LOCK);
        }
        if (haServer != null) {
            server.close();
            haServer.close();
        }
        executor.shutdownNow();
        if (peer != null) {
            peer.close();
        }
        context.close();
        ServerLifeCycleManager.toRunning();
    }

    @Test
    void shutdownCompletesWhilePeerStillHoldsElectionLock() throws Exception {
        peer.delete(SELECTOR_PATH);
        assertTrue(acquiring.await(3, TimeUnit.SECONDS));

        executor.submit(server::close).get(6, TimeUnit.SECONDS);

        assertFalse(haServer.isActive());
        verify(rpcServer).close();
        JdbcTemplate jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM t_ds_jdbc_registry_lock WHERE lock_key = ?",
                Integer.class, ELECTION_LOCK));
    }

    @Test
    void lockTimeoutRetriesElectionAfterPeerReleasesLock() throws Exception {
        peer.delete(SELECTOR_PATH);
        assertTrue(timedOut.await(4, TimeUnit.SECONDS));
        assertFalse(haServer.isActive());

        peer.releaseLock(ELECTION_LOCK);

        // Lock removal does not notify the selector subscription; the delayed HA event must retry.
        await().atMost(Duration.ofSeconds(8)).until(haServer::isActive);
    }
}
