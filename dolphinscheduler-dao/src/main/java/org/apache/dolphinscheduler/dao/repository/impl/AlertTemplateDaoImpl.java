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

package org.apache.dolphinscheduler.dao.repository.impl;

import org.apache.dolphinscheduler.common.enums.AlertFormatType;
import org.apache.dolphinscheduler.common.enums.AlertType;
import org.apache.dolphinscheduler.dao.entity.AlertTemplate;
import org.apache.dolphinscheduler.dao.mapper.AlertTemplateMapper;
import org.apache.dolphinscheduler.dao.repository.AlertTemplateDao;
import org.apache.dolphinscheduler.dao.repository.BaseDao;

import org.springframework.stereotype.Repository;

@Repository
public class AlertTemplateDaoImpl extends BaseDao<AlertTemplate, AlertTemplateMapper> implements AlertTemplateDao {

    public AlertTemplateDaoImpl(AlertTemplateMapper mapper) {
        super(mapper);
    }

    @Override
    public AlertTemplate queryByName(String name) {
        return mybatisMapper.queryByName(name);
    }

    @Override
    public AlertTemplate queryBuiltIn(AlertType alertType, AlertFormatType formatType) {
        return mybatisMapper.queryBuiltIn(alertType, formatType);
    }
}
