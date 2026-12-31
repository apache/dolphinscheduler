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

package org.apache.dolphinscheduler.alert.api;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class AlertDataCompatibilityTest {

    @Test
    void legacyConstructorsAndBuildersDefaultToLegacyFormatting() {
        AlertData constructor = new AlertData(1, "title", "content", "log", 2);
        AlertData builder = AlertData.builder().id(1).title("title").content("content").log("log").alertType(2).build();
        Assertions.assertEquals(constructor, builder);
        Assertions.assertFalse(constructor.isPreRendered());
        Assertions.assertFalse(constructor.isExplicitTemplate());
        AlertData previous = new AlertData(1, "title", "content", "log", 2, null, null, null, false, null);
        Assertions.assertEquals(constructor, previous);
        Assertions.assertNull(constructor.getFormatType());
        Assertions.assertNull(constructor.getRawContext());
    }
}
