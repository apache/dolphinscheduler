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

package org.apache.dolphinscheduler.plugin.datasource.nebulagraph.param;

import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.constants.DataSourceConstants;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.AbstractDataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.DataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.JdbcDriverConnectionProvider;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.PasswordUtils;
import org.apache.dolphinscheduler.spi.datasource.ConnectionParam;
import org.apache.dolphinscheduler.spi.enums.DbType;

import org.apache.commons.collections4.MapUtils;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.auto.service.AutoService;

@AutoService(DataSourceProcessor.class)
public class NebulaGraphDataSourceProcessor extends AbstractDataSourceProcessor {

    @Override
    public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
        return JSONUtils.parseObject(paramJson, NebulaGraphDataSourceParamDTO.class);
    }

    @Override
    public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
        NebulaGraphConnectionParam connectionParams =
                (NebulaGraphConnectionParam) createConnectionParams(connectionJson);

        NebulaGraphDataSourceParamDTO nebulaGraphDatasourceParamDTO = new NebulaGraphDataSourceParamDTO();
        nebulaGraphDatasourceParamDTO.setDatabase(connectionParams.getDatabase());
        nebulaGraphDatasourceParamDTO.setUserName(connectionParams.getUser());
        nebulaGraphDatasourceParamDTO.setOther(connectionParams.getOther());

        String[] hostSeparation = connectionParams.getAddress().split(Constants.DOUBLE_SLASH);
        String[] hostPortArray = hostSeparation[hostSeparation.length - 1].split(Constants.COMMA);
        nebulaGraphDatasourceParamDTO.setPort(Integer.parseInt(hostPortArray[0].split(Constants.COLON)[1]));
        nebulaGraphDatasourceParamDTO.setHost(hostPortArray[0].split(Constants.COLON)[0]);

        return nebulaGraphDatasourceParamDTO;
    }

    @Override
    public ConnectionParam createConnectionParams(BaseDataSourceParamDTO datasourceParam) {
        NebulaGraphDataSourceParamDTO nebulaGraphParam = (NebulaGraphDataSourceParamDTO) datasourceParam;
        String address = String.format("%s%s:%s", DataSourceConstants.JDBC_NEBULA_GRAPH,
                nebulaGraphParam.getHost(), nebulaGraphParam.getPort());
        String jdbcUrl = address + "/" + nebulaGraphParam.getDatabase();

        NebulaGraphConnectionParam nebulaGraphConnectionParam = new NebulaGraphConnectionParam();
        nebulaGraphConnectionParam.setDatabase(nebulaGraphParam.getDatabase());
        nebulaGraphConnectionParam.setAddress(address);
        nebulaGraphConnectionParam.setJdbcUrl(jdbcUrl);
        nebulaGraphConnectionParam.setUser(nebulaGraphParam.getUserName());
        nebulaGraphConnectionParam.setPassword(PasswordUtils.encodePassword(nebulaGraphParam.getPassword()));
        nebulaGraphConnectionParam.setDriverClassName(getDatasourceDriver());
        nebulaGraphConnectionParam.setValidationQuery(getValidationQuery());
        nebulaGraphConnectionParam.setOther(nebulaGraphParam.getOther());
        return nebulaGraphConnectionParam;
    }

    @Override
    public ConnectionParam createConnectionParams(String connectionJson) {
        return JSONUtils.parseObject(connectionJson, NebulaGraphConnectionParam.class);
    }

    @Override
    public String getDatasourceDriver() {
        return DataSourceConstants.COM_NEBULA_GRAPH_JDBC_DRIVER;
    }

    @Override
    public String getValidationQuery() {
        return DataSourceConstants.NEBULA_GRAPH_VALIDATION_QUERY;
    }

    @Override
    public String getJdbcUrl(ConnectionParam connectionParam) {
        NebulaGraphConnectionParam nebulaGraphConnectionParam = (NebulaGraphConnectionParam) connectionParam;
        String jdbcUrl = nebulaGraphConnectionParam.getJdbcUrl();
        if (MapUtils.isNotEmpty(nebulaGraphConnectionParam.getOther())) {
            jdbcUrl = String.format("%s?%s", jdbcUrl, transformOther(nebulaGraphConnectionParam.getOther()));
        }
        return jdbcUrl;
    }

    @Override
    public Connection getConnection(ConnectionParam connectionParam) throws SQLException {
        NebulaGraphConnectionParam nebulaGraphConnectionParam = (NebulaGraphConnectionParam) connectionParam;
        return JdbcDriverConnectionProvider.builder()
                .jdbcDriverClassName(getDatasourceDriver())
                .jdbcUrl(getJdbcUrl(nebulaGraphConnectionParam))
                .username(nebulaGraphConnectionParam.getUser())
                .password(PasswordUtils.decodePassword(nebulaGraphConnectionParam.getPassword()))
                .build()
                .getConnection();
    }

    @Override
    public DbType getDbType() {
        return DbType.NEBULAGRAPH;
    }

    @Override
    public DataSourceProcessor create() {
        return new NebulaGraphDataSourceProcessor();
    }

    private String transformOther(Map<String, String> otherMap) {
        if (MapUtils.isEmpty(otherMap)) {
            return null;
        }
        List<String> otherList = new ArrayList<>();
        otherMap.forEach((key, value) -> otherList.add(String.format("%s=%s", key, value)));
        return String.join("&", otherList);
    }

}
