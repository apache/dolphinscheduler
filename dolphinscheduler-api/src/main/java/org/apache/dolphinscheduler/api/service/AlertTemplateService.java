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

import org.apache.dolphinscheduler.api.dto.alert.AlertPreviewRequest;
import org.apache.dolphinscheduler.api.utils.PageInfo;
import org.apache.dolphinscheduler.api.vo.AlertTemplatePreviewVO;
import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.entity.User;

import java.util.List;

import com.fasterxml.jackson.databind.node.ObjectNode;

public interface AlertTemplateService {

    PageInfo<AlertTemplate> page(int pageNo, int pageSize, String searchVal, AlertType alertType,
                                 AlertFormatType formatType, Boolean isBuiltIn);

    List<AlertTemplate> list(AlertType alertType, AlertFormatType formatType, Boolean isBuiltIn);

    AlertTemplate get(int id);

    AlertTemplate save(User user, Integer id, ObjectNode request);

    void delete(User user, int id);

    AlertTemplate cloneTemplate(User user, int id, String name);

    AlertTemplatePreviewVO preview(User user, AlertPreviewRequest request);

    AlertTemplatePreviewVO testSend(User user, AlertPreviewRequest request);
}
