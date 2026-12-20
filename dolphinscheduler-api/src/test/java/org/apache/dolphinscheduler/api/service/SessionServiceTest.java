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

package org.apache.dolphinscheduler.api.service;

import org.apache.dolphinscheduler.api.configuration.ApiConfig;
import org.apache.dolphinscheduler.api.service.impl.SessionServiceImpl;
import org.apache.dolphinscheduler.common.enums.UserType;
import org.apache.dolphinscheduler.common.utils.DateUtils;
import org.apache.dolphinscheduler.dao.entity.Session;
import org.apache.dolphinscheduler.dao.entity.User;
import org.apache.dolphinscheduler.dao.repository.SessionDao;
import org.apache.dolphinscheduler.dao.repository.UserDao;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
public class SessionServiceTest {

    @InjectMocks
    private SessionServiceImpl sessionService;

    @Mock
    private SessionDao sessionDao;

    @Mock
    private UserDao userDao;

    @Spy
    private ApiConfig apiConfig = new ApiConfig();

    private String sessionId = "aaaaaaaaaaaaaaaaaa";

    @BeforeEach
    public void setUp() {
        apiConfig.setSessionTimeout(Duration.ofHours(2));
    }

    @AfterEach
    public void after() {
    }

    @Test
    public void testGetSession() {

        Mockito.when(sessionDao.queryById(sessionId)).thenReturn(getSession());
        // query
        Session session = sessionService.getSession(sessionId);
        Assertions.assertNotNull(session);

    }

    /**
     * create session
     */
    @Test
    public void testCreateSession() {
        String ip = "127.0.0.1";
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setId(1);
        Mockito.when(sessionDao.queryByUserId(1)).thenReturn(getSessions());
        Session session = sessionService.createSessionIfAbsent(user);
        Assertions.assertNotNull(session);
        Assertions.assertNotNull(session.getId());
    }

    /**
     * sign out
     * remove ip restrictions
     */
    @Test
    public void testExpireSession() {
        int userId = 88888888;
        String ip = "127.0.0.1";
        User user = new User();
        user.setId(userId);

        Mockito.doNothing().when(sessionDao).deleteByUserId(userId);

        sessionService.expireSession(userId);

    }

    @Test
    public void testIsSessionExpireUsesConfiguredTimeout() {
        apiConfig.setSessionTimeout(Duration.ofHours(1));

        Session stillAlive = getSession();
        stillAlive.setLastLoginTime(new Date(System.currentTimeMillis() - Duration.ofMinutes(30).toMillis()));
        Assertions.assertFalse(sessionService.isSessionExpire(stillAlive));

        Session expired = getSession();
        expired.setLastLoginTime(new Date(System.currentTimeMillis() - Duration.ofMinutes(90).toMillis()));
        Assertions.assertTrue(sessionService.isSessionExpire(expired));
    }

    @Test
    public void testCreateSessionIfAbsentReusesUnexpiredSession() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setId(1);
        // fixture session's lastLoginTime is 40 days in the future -> unexpired
        Mockito.when(sessionDao.queryByUserId(1)).thenReturn(getSessions());

        Session session = sessionService.createSessionIfAbsent(user);

        Assertions.assertNotNull(session);
        Assertions.assertEquals(sessionId, session.getId());
        Mockito.verify(sessionDao).updateById(session);
        Mockito.verify(sessionDao, Mockito.never()).deleteById(Mockito.anyString());
        Mockito.verify(sessionDao, Mockito.never()).insert(Mockito.any(Session.class));
    }

    @Test
    public void testCreateSessionIfAbsentLocksUserBeforeQueryingSessions() {
        User user = new User();
        user.setId(1);
        Mockito.when(sessionDao.queryByUserId(1)).thenReturn(new ArrayList<>());

        sessionService.createSessionIfAbsent(user);

        InOrder inOrder = Mockito.inOrder(userDao, sessionDao);
        inOrder.verify(userDao).selectByIdForUpdate(1);
        inOrder.verify(sessionDao).queryByUserId(1);
    }

    @Test
    public void testCreateSessionIfAbsentReplacesExpiredSession() {
        User user = new User();
        user.setUserType(UserType.GENERAL_USER);
        user.setId(1);
        Session expired = getSession();
        expired.setLastLoginTime(DateUtils.add(new Date(), Calendar.DAY_OF_MONTH, -40));
        List<Session> sessions = new ArrayList<>();
        sessions.add(expired);
        Mockito.when(sessionDao.queryByUserId(1)).thenReturn(sessions);

        Session session = sessionService.createSessionIfAbsent(user);

        Assertions.assertNotNull(session);
        Assertions.assertNotEquals(sessionId, session.getId());
        Mockito.verify(sessionDao).deleteById(sessionId);
        Mockito.verify(sessionDao).insert(Mockito.any(Session.class));
    }

    private Session getSession() {
        Session session = new Session();
        session.setId(sessionId);
        session.setIp("127.0.0.1");
        session.setLastLoginTime(DateUtils.add(new Date(), Calendar.DAY_OF_MONTH, 40));
        session.setUserId(1);
        return session;
    }

    private List<Session> getSessions() {
        List<Session> sessionList = new ArrayList<>();
        sessionList.add(getSession());
        return sessionList;
    }
}
