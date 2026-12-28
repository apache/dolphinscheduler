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

package org.apache.dolphinscheduler.api.configuration;

import static org.apache.dolphinscheduler.api.configuration.AppConfiguration.LOGIN_INTERCEPTOR_EXCLUSIONS;
import static org.apache.dolphinscheduler.api.configuration.AppConfiguration.LOGIN_INTERCEPTOR_PATH_PATTERN;

import org.apache.dolphinscheduler.dao.entity.DsVersion;
import org.apache.dolphinscheduler.dao.repository.DsVersionDao;
import org.apache.dolphinscheduler.plugin.datasource.api.datasource.BaseDataSourceParamDTO;

import java.util.Collections;

import org.springdoc.core.GroupedOpenApi;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * Swagger configuration, only enabled when the configuration item api.swagger.enable is true.
 * The swagger ui is under <a href="http://${host}:${port}/dolphinscheduler/swagger-ui.html">http://${host}:${port}/dolphinscheduler/swagger-ui.html</a>
 */
@Configuration
@ConditionalOnWebApplication
@PropertySource("classpath:swagger.properties")
public class SwaggerConfiguration implements WebMvcConfigurer {

    private static final String ACCESS_TOKEN = "token";
    private static final String DATA_SOURCE_REQUEST_SCHEMA = "DataSourceRequest";
    public static final String DATA_SOURCE_REQUEST_SCHEMA_REF = "#/components/schemas/" + DATA_SOURCE_REQUEST_SCHEMA;

    @Autowired
    private DsVersionDao dsVersionDao;

    private volatile String dsVersion;

    @Bean
    public OpenAPI openAPI() {
        Info info = new Info()
                .title("Apache DolphinScheduler Api Docs")
                .description("Apache DolphinScheduler Api Docs")
                .version(getDsVersion());
        SecurityScheme token = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER)
                .name(ACCESS_TOKEN)
                .description("DolphinScheduler access token");
        Components components = new Components().addSecuritySchemes(ACCESS_TOKEN, token);
        ResolvedSchema dataSourceRequest = ModelConverters.getInstance()
                .resolveAsResolvedSchema(
                        new AnnotatedType(BaseDataSourceParamDTO.class).name(DATA_SOURCE_REQUEST_SCHEMA));
        dataSourceRequest.schema.addRequiredItem("type").additionalProperties(true);
        dataSourceRequest.referencedSchemas.forEach(components::addSchemas);
        return new OpenAPI()
                .info(info)
                .components(components)
                .addSecurityItem(new SecurityRequirement().addList(ACCESS_TOKEN));
    }

    @Bean
    public GlobalOpenApiCustomizer publicApiSecurity() {
        AntPathMatcher pathMatcher = new AntPathMatcher();
        return openApi -> openApi.getPaths().forEach((path, pathItem) -> {
            if (!pathMatcher.match(LOGIN_INTERCEPTOR_PATH_PATTERN, path)
                    || LOGIN_INTERCEPTOR_EXCLUSIONS.stream().anyMatch(pattern -> pathMatcher.match(pattern, path))) {
                pathItem.readOperations().forEach(operation -> operation.setSecurity(Collections.emptyList()));
            }
        });
    }

    @Bean
    public GroupedOpenApi publicApi1() {
        return GroupedOpenApi.builder()
                .group("v1")
                .pathsToExclude("/v2/**")
                .build();
    }

    @Bean
    public GroupedOpenApi publicApi2() {
        return GroupedOpenApi.builder()
                .group("v2")
                .pathsToMatch("/v2/**")
                .build();
    }

    private String getDsVersion() {
        if (dsVersion != null) {
            return dsVersion;
        }
        dsVersion = dsVersionDao.selectVersion().map(DsVersion::getVersion).orElse("unknown");
        return dsVersion;
    }
}
