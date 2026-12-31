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

import org.apache.dolphinscheduler.dao.entity.AlertRule;
import org.apache.dolphinscheduler.dao.mapper.AlertRuleMapper;
import org.apache.dolphinscheduler.dao.repository.AlertRuleDao;
import org.apache.dolphinscheduler.dao.repository.BaseDao;

import java.util.List;

import org.springframework.stereotype.Repository;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;

@Repository
public class AlertRuleDaoImpl extends BaseDao<AlertRule, AlertRuleMapper> implements AlertRuleDao {

    public AlertRuleDaoImpl(AlertRuleMapper mapper) {
        super(mapper);
    }

    @Override
    public void deleteByProjectCode(long projectCode) {
        mybatisMapper.delete(new QueryWrapper<AlertRule>()
                .eq("project_code", projectCode).in("scope_type", "PROJECT", "WORKFLOW"));
    }

    @Override
    public AlertRule queryByName(String name) {
        return mybatisMapper.queryByName(name);
    }

    @Override
    public List<AlertRule> queryEnabled() {
        return mybatisMapper.queryEnabled();
    }
}
