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

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.apache.dolphinscheduler.plugin.registry.jdbc.JdbcRegistryProperties;
import org.apache.dolphinscheduler.plugin.registry.jdbc.model.DTO.DataType;
import org.apache.dolphinscheduler.plugin.registry.jdbc.model.DTO.JdbcRegistryDataChangeEventDTO;
import org.apache.dolphinscheduler.plugin.registry.jdbc.model.DTO.JdbcRegistryDataDTO;
import org.apache.dolphinscheduler.plugin.registry.jdbc.repository.JdbcRegistryDataChangeEventRepository;
import org.apache.dolphinscheduler.plugin.registry.jdbc.repository.JdbcRegistryDataRepository;

import java.util.Date;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.google.common.truth.Truth;

@ExtendWith(MockitoExtension.class)
class JdbcRegistryDataManagerTest {

    private static final long CLIENT_ID = 1L;
    private static final long OTHER_CLIENT_ID = 2L;
    private static final String KEY = "/nodes/api";

    @Mock
    private JdbcRegistryDataRepository jdbcRegistryDataRepository;

    @Mock
    private JdbcRegistryDataChangeEventRepository jdbcRegistryDataChangeEventRepository;

    @Mock
    private TransactionTemplate transactionTemplate;

    @Mock
    private ScheduledExecutorService scheduledExecutorService;

    private JdbcRegistryDataManager jdbcRegistryDataManager;

    @BeforeEach
    void setUp() {
        jdbcRegistryDataManager = new JdbcRegistryDataManager(
                new JdbcRegistryProperties(),
                jdbcRegistryDataRepository,
                jdbcRegistryDataChangeEventRepository,
                transactionTemplate,
                scheduledExecutorService);
        Mockito.when(transactionTemplate.execute(Mockito.any()))
                .thenAnswer(invocation -> invocation.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
    }

    @Test
    void putJdbcRegistryData_shouldUpdateInNewTransactionWhenKeyIsInsertedConcurrently() {
        mockKeyInsertedConcurrently(DataType.PERSISTENT);

        jdbcRegistryDataManager.putJdbcRegistryData(CLIENT_ID, KEY, "value", DataType.PERSISTENT);

        ArgumentCaptor<JdbcRegistryDataDTO> updated = ArgumentCaptor.forClass(JdbcRegistryDataDTO.class);
        Mockito.verify(jdbcRegistryDataRepository).updateById(updated.capture());
        Truth.assertThat(updated.getValue().getDataValue()).isEqualTo("value");

        ArgumentCaptor<JdbcRegistryDataChangeEventDTO> event =
                ArgumentCaptor.forClass(JdbcRegistryDataChangeEventDTO.class);
        Mockito.verify(jdbcRegistryDataChangeEventRepository).insert(event.capture());
        Truth.assertThat(event.getValue().getEventType()).isEqualTo(JdbcRegistryDataChangeEventDTO.EventType.UPDATE);

        Mockito.verify(transactionTemplate, Mockito.times(2)).execute(Mockito.any());
    }

    @Test
    void putJdbcRegistryData_shouldNotTakeOverEphemeralKeyInsertedConcurrentlyByAnotherClient() {
        mockKeyInsertedConcurrently(DataType.EPHEMERAL);

        assertThrows(UnsupportedOperationException.class,
                () -> jdbcRegistryDataManager.putJdbcRegistryData(CLIENT_ID, KEY, "value", DataType.EPHEMERAL));

        Mockito.verify(jdbcRegistryDataRepository, Mockito.never()).updateById(Mockito.any());
        Mockito.verifyNoInteractions(jdbcRegistryDataChangeEventRepository);
    }

    private void mockKeyInsertedConcurrently(DataType dataType) {
        JdbcRegistryDataDTO existing = JdbcRegistryDataDTO.builder()
                .id(1L)
                .clientId(OTHER_CLIENT_ID)
                .dataKey(KEY)
                .dataValue("")
                .dataType(dataType.name())
                .createTime(new Date())
                .lastUpdateTime(new Date())
                .build();
        Mockito.when(jdbcRegistryDataRepository.selectByKey(KEY))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        Mockito.doThrow(new DuplicateKeyException("duplicate data_key"))
                .when(jdbcRegistryDataRepository)
                .insert(Mockito.any());
    }
}
