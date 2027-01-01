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

import static org.apache.dolphinscheduler.common.constants.DateConstants.PARAMETER_FORMAT_DATE;
import static org.apache.dolphinscheduler.common.constants.DateConstants.PARAMETER_FORMAT_TIME;
import static org.apache.dolphinscheduler.common.utils.DateUtils.format;

import org.apache.dolphinscheduler.common.constants.DateConstants;
import org.apache.dolphinscheduler.common.enums.CommandType;
import org.apache.dolphinscheduler.common.utils.DateUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class BusinessTimeUtils {

    private BusinessTimeUtils() {
        throw new IllegalStateException("BusinessTimeUtils class");
    }

    /**
     * get business time in parameters by different command types
     *
     * @param commandType command type
     * @param runTime     run time or schedule time
     * @return business time
     */
    public static Map<String, String> getBusinessTime(CommandType commandType, Date runTime, String timezone) {
        Map<String, String> result = new HashMap<>();
        if (commandType == CommandType.COMPLEMENT_DATA && runTime == null) {
            return result;
        }

        ZoneId zone = ZoneId.of(timezone == null || timezone.isEmpty() ? DateUtils.getTimezone() : timezone);
        Instant instant = runTime == null ? Instant.now() : Instant.ofEpochMilli(runTime.getTime());
        LocalDateTime current = LocalDateTime.ofInstant(instant, zone);
        // Subtract a calendar day in the workflow timezone without shifting the scheduled time.
        result.put(DateConstants.PARAMETER_CURRENT_DATE, format(current, PARAMETER_FORMAT_DATE));
        result.put(DateConstants.PARAMETER_BUSINESS_DATE, format(current.minusDays(1), PARAMETER_FORMAT_DATE));
        result.put(DateConstants.PARAMETER_DATETIME, format(current, PARAMETER_FORMAT_TIME));
        return result;
    }
}
