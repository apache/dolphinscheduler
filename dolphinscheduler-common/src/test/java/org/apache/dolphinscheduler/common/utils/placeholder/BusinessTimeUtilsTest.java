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

package org.apache.dolphinscheduler.common.utils.placeholder;

import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.thread.ThreadLocalContext;

import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.TimeZone;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class BusinessTimeUtilsTest {

    private final TimeZone originalZone = TimeZone.getDefault();

    @AfterEach
    public void restoreTimezones() {
        TimeZone.setDefault(originalZone);
        ThreadLocalContext.removeTimezone();
    }

    @Test
    public void testBusinessDateAfterShortDay() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Date runTime = Date.from(Instant.parse("2024-03-11T07:30:00Z"));
        Map<String, String> params =
                BusinessTimeUtils.getBusinessTime(CommandType.SCHEDULER, runTime, "America/Los_Angeles");

        Assertions.assertEquals("20240310", params.get("system.biz.date"));
        Assertions.assertEquals("20240311", params.get("system.biz.curdate"));
        Assertions.assertEquals("20240311003000", params.get("system.datetime"));
    }

    @Test
    public void testBusinessDateOnLongDayWithThreadTimezone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        ThreadLocalContext.setTimezone("America/Los_Angeles");
        Date runTime = Date.from(Instant.parse("2024-11-04T07:30:00Z"));
        Map<String, String> params = BusinessTimeUtils.getBusinessTime(CommandType.COMPLEMENT_DATA, runTime, null);

        Assertions.assertEquals("20241102", params.get("system.biz.date"));
        Assertions.assertEquals("20241103", params.get("system.biz.curdate"));
        Assertions.assertEquals("20241103233000", params.get("system.datetime"));
    }

    @Test
    public void testScheduledTimeWhenPreviousDayHasNoMatchingHour() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"));
        Date runTime = Date.from(Instant.parse("2024-03-11T09:30:00Z"));
        Map<String, String> params = BusinessTimeUtils.getBusinessTime(CommandType.SCHEDULER, runTime, null);

        Assertions.assertEquals("20240311023000", params.get("system.datetime"));
        Assertions.assertEquals("20240310", params.get("system.biz.date"));
    }

    @Test
    public void testComplementDataWithoutRunTime() {
        Assertions.assertTrue(BusinessTimeUtils.getBusinessTime(CommandType.COMPLEMENT_DATA, null, "UTC").isEmpty());
    }
}
