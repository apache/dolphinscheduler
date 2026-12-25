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

package org.apache.dolphinscheduler.plugin.datasource.maxcompute.param;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.constants.DataSourceConstants;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.AbstractDataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.BaseDataSourceParamDTO;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.DataSourceProcessor;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.JdbcDriverConnectionProvider;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.PasswordUtils;
import org.apache.dolphinscheduler.spi.datasource.BaseConnectionParam;
import org.apache.dolphinscheduler.spi.datasource.ConnectionParam;
import org.apache.dolphinscheduler.spi.enums.DbType;

import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import lombok.extern.slf4j.Slf4j;

import com.google.auto.service.AutoService;

@AutoService(DataSourceProcessor.class)
@Slf4j
public class MaxComputeDataSourceProcessor extends AbstractDataSourceProcessor {

    private static final int DEFAULT_HTTPS_PORT = 443;

    @Override
    public void checkDatasourceParam(BaseDataSourceParamDTO baseDataSourceParamDTO) {
        MaxComputeDataSourceParamDTO param = (MaxComputeDataSourceParamDTO) baseDataSourceParamDTO;
        String host = StringUtils.trimToEmpty(param.getHost());
        if (StringUtils.isBlank(host)) {
            throw new IllegalArgumentException("datasource host illegal");
        }
        // accept either a bare host name (e.g. service.cn-hangzhou.maxcompute.aliyun.com) or a full endpoint URL
        if (!host.startsWith("http://") && !host.startsWith("https://")) {
            checkHost(host);
        }
        if (StringUtils.isBlank(param.getDatabase())) {
            throw new IllegalArgumentException("database name illegal");
        }
        checkDatabasePatter(param.getDatabase());
        checkOther(param.getOther());
    }

    @Override
    public BaseDataSourceParamDTO castDatasourceParamDTO(String paramJson) {
        return JSONUtils.parseObject(paramJson, MaxComputeDataSourceParamDTO.class);
    }

    @Override
    public BaseDataSourceParamDTO createDatasourceParamDTO(String connectionJson) {
        MaxComputeConnectionParam connectionParams = (MaxComputeConnectionParam) createConnectionParams(connectionJson);
        MaxComputeDataSourceParamDTO paramDTO = new MaxComputeDataSourceParamDTO();

        paramDTO.setUserName(connectionParams.getUser());
        paramDTO.setDatabase(connectionParams.getDatabase());
        paramDTO.setOther(connectionParams.getOther());
        paramDTO.setHost(connectionParams.getAddress());
        paramDTO.setPort(DEFAULT_HTTPS_PORT);

        return paramDTO;
    }

    @Override
    public BaseConnectionParam createConnectionParams(BaseDataSourceParamDTO dataSourceParam) {
        MaxComputeDataSourceParamDTO param = (MaxComputeDataSourceParamDTO) dataSourceParam;
        String host = StringUtils.trimToEmpty(param.getHost());
        String endpoint = buildEndpoint(host, param.getPort());
        String jdbcUrl = String.format("%s%s?project=%s", DataSourceConstants.JDBC_ODPS, endpoint,
                param.getDatabase());

        MaxComputeConnectionParam connectionParam = new MaxComputeConnectionParam();
        connectionParam.setJdbcUrl(jdbcUrl);
        connectionParam.setAddress(host);
        connectionParam.setDatabase(param.getDatabase());
        connectionParam.setUser(param.getUserName());
        connectionParam.setPassword(PasswordUtils.encodePassword(param.getPassword()));
        connectionParam.setDriverClassName(getDatasourceDriver());
        connectionParam.setValidationQuery(getValidationQuery());
        connectionParam.setOther(param.getOther());

        return connectionParam;
    }

    @Override
    public ConnectionParam createConnectionParams(String connectionJson) {
        return JSONUtils.parseObject(connectionJson, MaxComputeConnectionParam.class);
    }

    @Override
    public String getDatasourceDriver() {
        return DataSourceConstants.COM_ODPS_JDBC_DRIVER;
    }

    @Override
    public String getValidationQuery() {
        return DataSourceConstants.ODPS_VALIDATION_QUERY;
    }

    @Override
    public String getJdbcUrl(ConnectionParam connectionParam) {
        MaxComputeConnectionParam param = (MaxComputeConnectionParam) connectionParam;
        String jdbcUrl = param.getJdbcUrl();
        if (MapUtils.isNotEmpty(param.getOther())) {
            String other = transformOther(param.getOther());
            if (StringUtils.isNotBlank(other)) {
                jdbcUrl = jdbcUrl + (jdbcUrl.contains("?") ? "&" : "?") + other;
            }
        }
        return jdbcUrl;
    }

    @Override
    public Connection getConnection(ConnectionParam connectionParam) throws SQLException {
        MaxComputeConnectionParam param = (MaxComputeConnectionParam) connectionParam;
        Properties connectionProperties = new Properties();
        if (MapUtils.isNotEmpty(param.getOther())) {
            param.getOther().forEach((key, value) -> {
                if (key != null && value != null) {
                    connectionProperties.put(key, value);
                }
            });
        }
        return JdbcDriverConnectionProvider.builder()
                .jdbcDriverClassName(getDatasourceDriver())
                .jdbcUrl(getJdbcUrl(param))
                .username(param.getUser())
                .password(PasswordUtils.decodePassword(param.getPassword()))
                .properties(connectionProperties)
                .build()
                .getConnection();
    }

    @Override
    public DbType getDbType() {
        return DbType.MAXCOMPUTE;
    }

    @Override
    public DataSourceProcessor create() {
        return new MaxComputeDataSourceProcessor();
    }

    @Override
    public List<String> splitAndRemoveComment(String sql) {
        List<String> statements = new ArrayList<>();
        if (StringUtils.isBlank(sql)) {
            return statements;
        }
        StringBuilder current = new StringBuilder();
        int length = sql.length();
        for (int i = 0; i < length; i++) {
            char c = sql.charAt(i);
            // line comment
            if (c == '-' && i + 1 < length && sql.charAt(i + 1) == '-') {
                while (i < length && sql.charAt(i) != '\n') {
                    i++;
                }
                current.append('\n');
                continue;
            }
            // block comment
            if (c == '/' && i + 1 < length && sql.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < length && !(sql.charAt(i) == '*' && sql.charAt(i + 1) == '/')) {
                    i++;
                }
                i++;
                current.append(' ');
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                char quote = c;
                current.append(c);
                i++;
                while (i < length) {
                    char qc = sql.charAt(i);
                    current.append(qc);
                    if (qc == '\\' && i + 1 < length) {
                        i++;
                        current.append(sql.charAt(i));
                    } else if (qc == quote) {
                        if (i + 1 < length && sql.charAt(i + 1) == quote) {
                            i++;
                            current.append(sql.charAt(i));
                        } else {
                            break;
                        }
                    }
                    i++;
                }
                continue;
            }
            if (c == ';') {
                addStatement(statements, current);
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        addStatement(statements, current);
        return statements;
    }

    private static void addStatement(List<String> statements, StringBuilder current) {
        String statement = current.toString().trim();
        if (StringUtils.isNotBlank(statement)) {
            statements.add(statement);
        }
    }

    private String buildEndpoint(String host, Integer port) {
        String trimmed = StringUtils.removeEnd(host, "/");
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            return trimmed;
        }
        String scheme = "https://";
        if (trimmed.contains("/")) {
            return scheme + trimmed;
        }
        StringBuilder endpoint = new StringBuilder(scheme).append(trimmed);
        if (port != null && port > 0 && port != DEFAULT_HTTPS_PORT && !trimmed.contains(":")) {
            endpoint.append(':').append(port);
        }
        return endpoint.append("/api").toString();
    }

    private String transformOther(Map<String, String> otherMap) {
        List<String> list = new ArrayList<>(otherMap.size());
        otherMap.forEach((key, value) -> list.add(encode(key) + "=" + (value == null ? "" : encode(value))));
        return String.join("&", list);
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 is not supported", e);
        }
    }
}
