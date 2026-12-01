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

package org.apache.dolphinscheduler.plugin.task.api;

import org.apache.dolphinscheduler.common.constants.DateConstants;

import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;

import com.google.common.collect.Sets;

public class TaskConstants {

    private TaskConstants() {
        throw new IllegalStateException("Utility class");
    }

    public static final String YARN_APPLICATION_REGEX = "application_\\d+_\\d+";

    public static final String FLINK_APPLICATION_REGEX = "JobID \\w+";

    public static final String DATASOURCE_PASSWORD_REGEX =
            "(?<=((?i)password((\" : \")|(\":\")|(\\\\\":\\\\\")|(=')))).*?(?=((\")|(\\\\\")|(')))";

    /**
     * Regex to mask S3/OSS/COS access keys and secret keys in task instance logs, see issue #17398.
     * Covers the key names used in the codebase: "access-key", "secret-key", "accessKey",
     * "secretKey", "accessKeyId", "accessKeySecret", "access.key.id", "access.key.secret"
     * and "secret.access.key". The value is masked no matter whether the log line is JSON-like
     * ({@code "access-key":"..."}, {@code "access-key" : "..."} or escaped nested JSON),
     * Java {@code toString()} style ({@code accessKey='...'}) or key=value / properties-like
     * output ({@code access.key.id=...}).
     * <p>
     * The bare {@code =} separator is guarded by {@code (?!['"])} so that a quoted value such as
     * {@code accessKeyId='...'} is masked as {@code accessKeyId='******'} instead of matching
     * an empty value right after {@code =} and leaking the value.
     */
    public static final String STORAGE_ACCESS_KEY_REGEX =
            "(?<=((?i)(access-key|secret-key|accessKeyId|accessKeySecret|accessKey|secretKey|access\\.key\\.id|access\\.key\\.secret|secret\\.access\\.key)((\" : \")|(\":\")|(\": \")|(\\\\\":\\\\\")|(='|=(?!['\"]))))).*?(?=((\")|(\\\\\")|(')|(,)|(\\))|(})|($)))";

    /**
     * Regex to mask credential values stored in a {@code prop}/{@code value} pair, see issue #17398.
     * Some parameters do not use the credential name as the JSON field name: in
     * {@code AbstractParameters.localParams} (a list of {@code Property}) the parameter name is
     * the value of {@code "prop"} and the parameter value is the value of {@code "value"}, e.g.
     * {@code { "prop" : "access-key", "direct" : "IN", "type" : "VARCHAR", "value" : "..." }}
     * as logged by {@code DinkyTask.init()} via {@code JSONUtils.toPrettyJsonString(dinkyParameters)}.
     * {@link #STORAGE_ACCESS_KEY_REGEX} cannot mask that form, because the credential name never
     * appears directly before the secret value.
     * <p>
     * Group 1 is everything up to and including the opening quote of the {@code "value"} field,
     * group 2 is the secret value itself and group 3 is its closing quote, so the caller can
     * rebuild the match with only group 2 replaced by the mask. The credential names are the
     * same set as in {@link #STORAGE_ACCESS_KEY_REGEX}, matched case-insensitively and as the
     * whole {@code "prop"} value. The {@code [^}]*} between {@code "prop"} and {@code "value"}
     * keeps the match inside a single {@code Property} object, so a credential {@code prop}
     * without a {@code value} never masks a following parameter, and ordinary parameter names
     * are never matched. Plain and escaped ({@code \"}) quotes are both supported.
     */
    public static final String STORAGE_ACCESS_KEY_PROP_VALUE_REGEX =
            "((?:\\\\?\")prop(?:\\\\?\")\\s*:\\s*(?:\\\\?\")(?i:accessKeyId|accessKeySecret|access\\.key\\.id|access\\.key\\.secret|secret\\.access\\.key|access-key|secret-key|accessKey|secretKey)(?:\\\\?\")[^}]*?(?:\\\\?\")value(?:\\\\?\")\\s*:\\s*(?:\\\\?\"))([^\"]*)((?:\\\\?\"))";

    public static final int EXIT_CODE_KILL = 137;
    public static final int EXIT_CODE_HARD_KILL = 143;
    public static final int EXIT_CODE_SIGINT_KILL = 130;
    public static final String PID = "pid";

    public static final String QUESTION = "?";

    public static final String COMMA = ",";

    public static final String HYPHEN = "-";

    public static final String SLASH = "/";

    public static final String COLON = ":";

    public static final String SPACE = " ";

    public static final String SINGLE_SLASH = "/";

    public static final String DOUBLE_SLASH = "//";

    public static final String SINGLE_QUOTES = "'";
    public static final String DOUBLE_QUOTES = "\"";

    public static final String SEMICOLON = ";";

    public static final String EQUAL_SIGN = "=";

    public static final String UNDERLINE = "_";

    /**
     * sleep time
     */
    public static final int SLEEP_TIME_MILLIS = 1000;

    public static final int EXIT_CODE_FAILURE = -1;

    public static final int EXIT_CODE_SUCCESS = 0;
    public static final int RUNNING_CODE = 1;

    public static final String SH = "sh";

    /**
     * log flush interval?output when reach the interval
     */
    public static final int DEFAULT_LOG_FLUSH_INTERVAL = 1000;

    /**
     * pstree, get pud and sub pid
     */
    public static final String PSTREE = "pstree";

    public static final String RWXR_XR_X = "rwxr-xr-x";

    /**
     * date format of yyyyMMddHHmmss
     */
    public static final String PARAMETER_FORMAT_TIME = "yyyyMMddHHmmss";

    /**
     * new
     * schedule time
     */
    public static final String PARAMETER_SHECDULE_TIME = "schedule.time";

    /**
     * system date(yyyyMMddHHmmss)
     */
    public static final String PARAMETER_DATETIME = DateConstants.PARAMETER_DATETIME;

    /**
     * system date(yyyymmdd) today
     */
    public static final String PARAMETER_CURRENT_DATE = DateConstants.PARAMETER_CURRENT_DATE;

    /**
     * system date(yyyymmdd) yesterday
     */
    public static final String PARAMETER_BUSINESS_DATE = DateConstants.PARAMETER_BUSINESS_DATE;

    /**
     * the absolute path of current executing task
     */
    public static final String PARAMETER_TASK_EXECUTE_PATH = "system.task.execute.path";

    /**
     * the instance id of current task
     */
    public static final String PARAMETER_TASK_INSTANCE_ID = "system.task.instance.id";

    /**
     * the definition code of current task
     */
    public static final String PARAMETER_TASK_DEFINITION_CODE = "system.task.definition.code";

    /**
     * the definition name of current task
     */
    public static final String PARAMETER_TASK_DEFINITION_NAME = "system.task.definition.name";

    /**
     * the instance id of the workflow to which current task belongs
     */
    public static final String PARAMETER_WORKFLOW_INSTANCE_ID = "system.workflow.instance.id";

    /**
     * the definition code of the workflow to which current task belongs
     */
    public static final String PARAMETER_WORKFLOW_DEFINITION_CODE = "system.workflow.definition.code";

    /**
     * the definition name of the workflow to which current task belongs
     */
    public static final String PARAMETER_WORKFLOW_DEFINITION_NAME = "system.workflow.definition.name";

    /**
     * the code of the project to which current task belongs
     */
    public static final String PARAMETER_PROJECT_CODE = "system.project.code";

    /**
     * the name of the project to which current task belongs
     */
    public static final String PARAMETER_PROJECT_NAME = "system.project.name";
    public static final String MONTH_BEGIN = "month_begin";
    public static final String ADD_MONTHS = "add_months";
    public static final String MONTH_END = "month_end";
    public static final String WEEK_BEGIN = "week_begin";
    public static final String WEEK_END = "week_end";
    public static final String THIS_DAY = "this_day";
    public static final String LAST_DAY = "last_day";

    public static final String MONTH_FIRST_DAY = "month_first_day";

    public static final String MONTH_LAST_DAY = "month_last_day";

    public static final String WEEK_FIRST_DAY = "week_first_day";

    public static final String WEEK_LAST_DAY = "week_last_day";

    public static final String YEAR_WEEK = "year_week";
    public static final String TIMESTAMP = "timestamp";
    public static final char SUBTRACT_CHAR = '-';
    public static final char ADD_CHAR = '+';
    public static final char MULTIPLY_CHAR = '*';
    public static final char DIVISION_CHAR = '/';
    public static final char LEFT_BRACE_CHAR = '(';
    public static final char RIGHT_BRACE_CHAR = ')';
    public static final String ADD_STRING = "+";
    public static final String MULTIPLY_STRING = "*";
    public static final String DIVISION_STRING = "/";
    public static final String LEFT_BRACE_STRING = "(";
    public static final char P = 'P';
    public static final char N = 'N';
    public static final String SUBTRACT_STRING = "-";
    public static final String LOCAL_PARAMS_LIST = "localParamsList";
    public static final String TASK_TYPE = "taskType";
    public static final String QUEUE = "queue";
    public static final int DEFAULT_DISPLAY_ROWS = 10;

    public static final String JAR = "jar";

    public static final String HADOOP = "hadoop";

    /**
     * -D <property>=<value>
     */
    public static final String D = "-D";

    public static final String JAVA_SECURITY_KRB5_CONF = "java.security.krb5.conf";

    public static final String JAVA_SECURITY_KRB5_CONF_PATH = "java.security.krb5.conf.path";

    /**
     * hadoop.security.authentication
     */
    public static final String HADOOP_SECURITY_AUTHENTICATION_STARTUP_STATE =
            "hadoop.security.authentication.startup.state";

    public static final String TASK_TYPE_DATA_QUALITY = "DATA_QUALITY";

    public static final Set<String> TASK_TYPE_SET_K8S = Sets.newHashSet("K8S", "KUBEFLOW");

    /**
     * azure config
     */
    public static final String AZURE_CLIENT_ID = "resource.azure.client.id";
    public static final String AZURE_CLIENT_SECRET = "resource.azure.client.secret";
    public static final String AZURE_ACCESS_SUB_ID = "resource.azure.subId";
    public static final String AZURE_SECRET_TENANT_ID = "resource.azure.tenant.id";
    public static final String QUERY_INTERVAL = "resource.query.interval";

    /**
     * use for k8s task
     */
    public static final String API_VERSION = "batch/v1";
    public static final String RESTART_POLICY = "Never";
    public static final String MEMORY = "memory";
    public static final String CPU = "cpu";
    public static final String LAYER_LABEL = "k8s.cn/layer";
    public static final String LAYER_LABEL_VALUE = "batch";
    public static final String NAME_LABEL = "k8s.cn/name";
    public static final String TASK_INSTANCE_ID = "taskInstanceId";
    public static final String MI = "Mi";
    public static final int JOB_TTL_SECONDS = 300;
    public static final int LOG_LINES = 500;
    public static final String NAMESPACE_NAME = "name";
    public static final String CLUSTER = "cluster";

    /**
     * spark / flink on k8s label name
     */
    public static final String UNIQUE_LABEL_NAME = "dolphinscheduler-label";

    /**
     * conda config used by jupyter task plugin
     */
    public static final String CONDA_PATH = "conda.path";

    // Loop task constants
    public static final Duration DEFAULT_LOOP_STATUS_INTERVAL = Duration.ofSeconds(5L);

    /**
     * sql params regex
     */
    public static final String GROUP_NAME1 = "paramName1";
    public static final String GROUP_NAME2 = "paramName2";
    public static final String SQL_PARAMS_REGEX =
            String.format("['\"]\\$\\{(?<%s>.*?)}['\"]|\\$\\{(?<%s>.*?)}", GROUP_NAME1, GROUP_NAME2);
    public static final Pattern SQL_PARAMS_PATTERN = Pattern.compile(SQL_PARAMS_REGEX);

    public static final String LOGIN_USER_KEY_TAB_USERNAME = "login.user.keytab.username";

    public static final String LOGIN_USER_KEY_TAB_PATH = "login.user.keytab.path";

    /**
     * fetch applicationId way
     */
    public static final String APPID_COLLECT = "appId.collect";
    public static final String DEFAULT_COLLECT_WAY = "log";

    public static final String WORKFLOW_INSTANCE_ID_MDC_KEY = "workflowInstanceId";
    public static final String TASK_INSTANCE_ID_MDC_KEY = "taskInstanceId";

    public static final String STAR = "*";
    public static final String SENSITIVE_DATA_MASK = "******";
}
