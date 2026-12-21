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

package org.apache.dolphinscheduler.dao.mapper;

import org.apache.dolphinscheduler.common.enums.ProjectResourceType;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface ResourceAdminMapper {

    @Select("SELECT id FROM t_ds_datasource WHERE id = #{id} FOR UPDATE")
    Integer lockDataSource(@Param("id") int id);

    @Select("SELECT id FROM t_ds_alertgroup WHERE id = #{id} FOR UPDATE")
    Integer lockAlertGroup(@Param("id") int id);

    @Select("SELECT id FROM t_ds_task_group WHERE id = #{id} FOR UPDATE")
    Integer lockTaskGroup(@Param("id") int id);

    @Select("SELECT id FROM t_ds_user WHERE id = #{id} FOR UPDATE")
    Integer lockUser(@Param("id") int id);

    @Select("SELECT user_id FROM t_ds_resource_admin WHERE resource_type = #{type} AND resource_id = #{id} ORDER BY user_id")
    List<Integer> listUserIds(@Param("type") ProjectResourceType type, @Param("id") int id);

    @Select("SELECT COUNT(*) FROM t_ds_resource_admin WHERE resource_type = #{type} AND resource_id = #{id} AND user_id = #{userId}")
    int countGrant(@Param("type") ProjectResourceType type, @Param("id") int id, @Param("userId") int userId);

    @Insert("INSERT INTO t_ds_resource_admin (resource_type, resource_id, user_id) VALUES (#{type}, #{id}, #{userId})")
    void grant(@Param("type") ProjectResourceType type, @Param("id") int id, @Param("userId") int userId);

    @Delete("DELETE FROM t_ds_resource_admin WHERE resource_type = #{type} AND resource_id = #{id} AND user_id = #{userId}")
    int revoke(@Param("type") ProjectResourceType type, @Param("id") int id, @Param("userId") int userId);

    @Delete("DELETE FROM t_ds_resource_admin WHERE resource_type = #{type} AND resource_id = #{id}")
    void revokeByResource(@Param("type") ProjectResourceType type, @Param("id") int id);

    @Delete("DELETE FROM t_ds_resource_admin WHERE user_id = #{userId}")
    void revokeByUser(@Param("userId") int userId);
}
