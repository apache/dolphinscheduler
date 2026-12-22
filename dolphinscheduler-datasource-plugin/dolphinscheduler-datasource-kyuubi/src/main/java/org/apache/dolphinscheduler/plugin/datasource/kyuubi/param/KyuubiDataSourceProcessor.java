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

package org.apache.dolphinscheduler.plugin.datasource.kyuubi.param;

import org.apache.dolphinscheduler.common.constants.Constants;
import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.constants.DataSourceConstants;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.AbstractSqlDataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.DataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.JdbcDriverConnectionProvider;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.OperationLogSqlExecutor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.SqlExecutor;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.PasswordUtils;
import org.apache.dolphinscheduler.spi.datasource.BaseConnectionParam;
import org.apache.dolphinscheduler.spi.datasource.ConnectionParam;
import org.apache.dolphinscheduler.spi.enums.DbType;

import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.kyuubi.jdbc.hive.JdbcConnectionParams;
import org.apache.kyuubi.jdbc.hive.JdbcUriParseException;
import org.apache.kyuubi.jdbc.hive.KyuubiStatement;
import org.apache.kyuubi.jdbc.hive.Utils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import com.google.auto.service.AutoService;

@AutoService(DataSourceProcessor.class)
public class KyuubiDataSourceProcessor extends AbstractSqlDataSourceProcessor {

    @Override
    public void checkDatasourceParam(BaseDataSourceParamDTO datasourceParam) {
        KyuubiDataSourceParamDTO kyuubiParam = (KyuubiDataSourceParamDTO) datasourceParam;
        if (StringUtils.isNotBlank(kyuubiParam.getRawJdbcUrl())) {
            parseRawJdbcUrl(kyuubiParam.getRawJdbcUrl().trim());
        } else {
            super.checkDatasourceParam(datasourceParam);
        }
    }

    @Override
    public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
        return JSONUtils.parseObject(paramJson, KyuubiDataSourceParamDTO.class);
    }

    @Override
    public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
        KyuubiDataSourceParamDTO kyuubiDataSourceParamDTO = new KyuubiDataSourceParamDTO();
        KyuubiConnectionParam kyuubiConnectionParam = (KyuubiConnectionParam) createConnectionParams(connectionJson);
        kyuubiDataSourceParamDTO.setDatabase(kyuubiConnectionParam.getDatabase());
        kyuubiDataSourceParamDTO.setUserName(kyuubiConnectionParam.getUser());
        kyuubiDataSourceParamDTO.setOther(kyuubiConnectionParam.getOther());
        if (StringUtils.isNotBlank(kyuubiConnectionParam.getRawJdbcUrl())) {
            kyuubiDataSourceParamDTO.setRawJdbcUrl(kyuubiConnectionParam.getRawJdbcUrl());
            return kyuubiDataSourceParamDTO;
        }

        String[] tmpArray = kyuubiConnectionParam.getAddress().split(Constants.DOUBLE_SLASH);
        StringBuilder hosts = new StringBuilder();
        String[] hostPortArray = tmpArray[tmpArray.length - 1].split(Constants.COMMA);
        for (String hostPort : hostPortArray) {
            hosts.append(hostPort.split(Constants.COLON)[0]).append(Constants.COMMA);
        }
        hosts.deleteCharAt(hosts.length() - 1);
        kyuubiDataSourceParamDTO.setHost(hosts.toString());
        kyuubiDataSourceParamDTO.setPort(Integer.parseInt(hostPortArray[0].split(Constants.COLON)[1]));

        return kyuubiDataSourceParamDTO;
    }

    @Override
    public BaseConnectionParam createConnectionParams(BaseDataSourceParamDTO datasourceParam) {
        KyuubiDataSourceParamDTO kyuubiParam = (KyuubiDataSourceParamDTO) datasourceParam;
        if (StringUtils.isNotBlank(kyuubiParam.getRawJdbcUrl())) {
            String rawJdbcUrl = kyuubiParam.getRawJdbcUrl().trim();
            JdbcConnectionParams parsed = parseRawJdbcUrl(rawJdbcUrl);
            KyuubiConnectionParam connectionParam = new KyuubiConnectionParam();
            connectionParam.setRawJdbcUrl(rawJdbcUrl);
            connectionParam.setJdbcUrl(rawJdbcUrl);
            connectionParam.setAddress(rawJdbcUrl.substring(0, rawJdbcUrl.indexOf("://") + 3)
                    + parsed.getSuppliedURLAuthority());
            connectionParam.setDatabase(parsed.getDbName());
            connectionParam.setUser(kyuubiParam.getUserName());
            connectionParam.setPassword(PasswordUtils.encodePassword(kyuubiParam.getPassword()));
            connectionParam.setDriverClassName(getDatasourceDriver());
            connectionParam.setValidationQuery(getValidationQuery());
            return connectionParam;
        }
        StringBuilder address = new StringBuilder();
        address.append(DataSourceConstants.JDBC_KYUUBI);
        for (String zkHost : kyuubiParam.getHost().split(",")) {
            address.append(String.format("%s:%s,", zkHost, kyuubiParam.getPort()));
        }
        address.deleteCharAt(address.length() - 1);
        String jdbcUrl = address + "/" + kyuubiParam.getDatabase();
        KyuubiConnectionParam kyuubiConnectionParam = new KyuubiConnectionParam();
        kyuubiConnectionParam.setDatabase(kyuubiParam.getDatabase());
        kyuubiConnectionParam.setAddress(address.toString());
        kyuubiConnectionParam.setJdbcUrl(jdbcUrl);
        kyuubiConnectionParam.setUser(kyuubiParam.getUserName());
        kyuubiConnectionParam.setPassword(PasswordUtils.encodePassword(kyuubiParam.getPassword()));
        kyuubiConnectionParam.setDriverClassName(getDatasourceDriver());
        kyuubiConnectionParam.setValidationQuery(getValidationQuery());
        kyuubiConnectionParam.setOther(kyuubiParam.getOther());
        return kyuubiConnectionParam;
    }

    @Override
    public ConnectionParam createConnectionParams(String connectionJson) {
        KyuubiConnectionParam connectionParam = JSONUtils.parseObject(connectionJson, KyuubiConnectionParam.class);
        if (StringUtils.isNotBlank(connectionParam.getRawJdbcUrl())) {
            connectionParam.setRawJdbcUrl(connectionParam.getRawJdbcUrl().trim());
            connectionParam.setJdbcUrl(connectionParam.getRawJdbcUrl());
            connectionParam.setOther(null);
        }
        return connectionParam;
    }

    @Override
    public String getDatasourceDriver() {
        return DataSourceConstants.ORG_APACHE_KYUUBI_JDBC_DRIVER;
    }

    @Override
    public String getValidationQuery() {
        return DataSourceConstants.KYUUBI_VALIDATION_QUERY;
    }

    @Override
    public SqlExecutor createSqlExecutor() {
        return new OperationLogSqlExecutor() {

            @Override
            protected List<String> fetchLogs(PreparedStatement statement, int limit) throws SQLException {
                return ((KyuubiStatement) statement).getQueryLog(true, limit);
            }
        };
    }

    @Override
    public BaseConnectionParam createSqlConnectionParams(String connectionJson, String setting) {
        KyuubiConnectionParam params = (KyuubiConnectionParam) createConnectionParams(connectionJson);
        if (setting == null || setting.isEmpty()) {
            return params;
        }
        String url = getJdbcUrl(params);
        if (!setting.matches("spark[.]sql[.]shuffle[.]partitions=([1-9][0-9]{0,2}|1000)") || url.contains("?")
                || url.contains("#")
                || url.toLowerCase(java.util.Locale.ROOT).contains("spark.sql.shuffle.partitions=")) {
            throw new IllegalArgumentException("Invalid or conflicting SQL session setting");
        }
        // The effective URL already includes the datasource's session properties.
        params.setRawJdbcUrl(null);
        params.setOther(null);
        params.setJdbcUrl(url + "?" + setting);
        return params;
    }

    @Override
    public String getJdbcUrl(ConnectionParam connectionParam) {
        KyuubiConnectionParam kyuubiConnectionParam = (KyuubiConnectionParam) connectionParam;
        if (StringUtils.isNotBlank(kyuubiConnectionParam.getRawJdbcUrl())) {
            return kyuubiConnectionParam.getRawJdbcUrl().trim();
        }
        String jdbcUrl = kyuubiConnectionParam.getJdbcUrl();

        if (MapUtils.isNotEmpty(kyuubiConnectionParam.getOther())) {
            return jdbcUrl + ";" + transformOther(kyuubiConnectionParam.getOther());
        }
        return jdbcUrl;
    }

    @Override
    public Connection getConnection(ConnectionParam connectionParam) throws SQLException {
        KyuubiConnectionParam kyuubiConnectionParam = (KyuubiConnectionParam) connectionParam;
        return JdbcDriverConnectionProvider.builder()
                .jdbcDriverClassName(getDatasourceDriver())
                .jdbcUrl(getJdbcUrl(kyuubiConnectionParam))
                .username(kyuubiConnectionParam.getUser())
                .password(PasswordUtils.decodePassword(kyuubiConnectionParam.getPassword()))
                .build()
                .getConnection();
    }

    @Override
    public DbType getDbType() {
        return DbType.KYUUBI;
    }

    @Override
    public DataSourceProcessor create() {
        return new KyuubiDataSourceProcessor();
    }

    private JdbcConnectionParams parseRawJdbcUrl(String rawJdbcUrl) {
        try {
            // Extract components only: saving a datasource must not contact ZooKeeper or the server.
            JdbcConnectionParams parsed = Utils.extractURLComponents(rawJdbcUrl, new Properties());
            if (parsed.getSessionVars().containsKey(JdbcConnectionParams.AUTH_USER)
                    || parsed.getSessionVars().containsKey(JdbcConnectionParams.AUTH_PASSWD)) {
                throw new IllegalArgumentException(
                        "Use the datasource username and password fields instead of URL credentials");
            }
            return parsed;
        } catch (JdbcUriParseException | IllegalArgumentException e) {
            // Driver parse errors may contain the URL, so do not propagate the original message/cause.
            throw new IllegalArgumentException(
                    "Invalid Kyuubi JDBC URL; use a supported URL without user/password properties");
        }
    }

    private String transformOther(Map<String, String> otherMap) {
        if (MapUtils.isEmpty(otherMap)) {
            return null;
        }
        List<String> otherList = new ArrayList<>();
        otherMap.forEach((key, value) -> otherList.add(String.format("%s=%s", key, value)));
        return String.join(";", otherList);
    }

}
