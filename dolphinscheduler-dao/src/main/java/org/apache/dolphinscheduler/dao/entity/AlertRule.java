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

package org.apache.dolphinscheduler.dao.entity;

import org.apache.dolphinscheduler.common.enums.AlertRuleScopeType;
import org.apache.dolphinscheduler.common.enums.AlertSeverity;
import org.apache.dolphinscheduler.dao.typehandler.NumericBooleanTypeHandler;

import java.util.Date;

import lombok.Data;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@Data
@TableName(value = "t_ds_alert_rule", autoResultMap = true)
public class AlertRule {

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private String ruleName;

    private AlertRuleScopeType scopeType;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Long projectCode;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String workflowCodes;

    private String eventTypes;

    private String conditionConfig;

    private AlertSeverity severity;

    private Integer alertGroupId;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Integer templateId;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String channelTemplateOverrides;

    @TableField(typeHandler = NumericBooleanTypeHandler.class)
    private Boolean enabled;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String description;

    private Integer createUserId;

    private Date createTime;

    private Date updateTime;

}
