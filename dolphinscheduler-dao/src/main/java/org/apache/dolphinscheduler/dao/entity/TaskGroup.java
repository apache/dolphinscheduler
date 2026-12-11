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

import org.apache.dolphinscheduler.common.enums.Flag;

import java.io.Serializable;
import java.util.Date;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@TableName("t_ds_task_group")
public class TaskGroup implements Serializable {

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;
    private String name;

    private long projectCode;
    private String description;
    private int groupSize;

    /**
     * Only {@code acquireTaskGroupSlot}, {@code releaseTaskGroupSlot} and
     * {@code amendTaskGroupUseSize} write this column, and each of them bumps {@link #version}. Keeping
     * it out of plain {@code updateById} stops a caller that read the row earlier from writing a stale
     * count back without the version moving.
     */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private int useSize;
    /**
     * Optimistic lock counter, incremented by every slot acquire, release and useSize amendment.
     *
     * <p>Never written by a plain {@code updateById}: that would put a version read earlier back and
     * could let a stale reconciliation match again.
     */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private int version;
    private int userId;
    private Flag status;
    private Date createTime;
    private Date updateTime;

}
