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

package org.apache.dolphinscheduler.plugin.task.k8s;

import org.apache.dolphinscheduler.common.utils.JSONUtils;
import org.apache.dolphinscheduler.plugin.datasource.api.utils.DataSourceUtils;
import org.apache.dolphinscheduler.plugin.datasource.k8s.param.K8sConnectionParam;
import org.apache.dolphinscheduler.plugin.task.api.K8sTaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.TaskException;
import org.apache.dolphinscheduler.plugin.task.api.TaskExecutionContext;
import org.apache.dolphinscheduler.plugin.task.api.k8s.AbstractK8sTask;
import org.apache.dolphinscheduler.plugin.task.api.k8s.K8sTaskMainParameters;
import org.apache.dolphinscheduler.plugin.task.api.model.Label;
import org.apache.dolphinscheduler.plugin.task.api.model.NodeSelectorExpression;
import org.apache.dolphinscheduler.plugin.task.api.model.Property;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;
import org.apache.dolphinscheduler.plugin.task.api.parameters.K8sTaskParameters;
import org.apache.dolphinscheduler.plugin.task.api.utils.ParameterUtils;
import org.apache.dolphinscheduler.spi.enums.DbType;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.fabric8.kubernetes.api.model.NodeSelectorRequirement;

@Slf4j
public class K8sTask extends AbstractK8sTask {

    private final TaskExecutionContext taskExecutionContext;

    private K8sTaskParameters k8sTaskParameters;

    private K8sTaskExecutionContext k8sTaskExecutionContext;

    private K8sConnectionParam k8sConnectionParam;
    public K8sTask(TaskExecutionContext taskRequest) {
        super(taskRequest);
        this.taskExecutionContext = taskRequest;
    }

    @Override
    public void init() {
        String taskParams = taskExecutionContext.getTaskParams();
        k8sTaskParameters = JSONUtils.parseObject(taskParams, K8sTaskParameters.class);
        if (k8sTaskParameters == null || !k8sTaskParameters.checkParameters()) {
            throw new TaskException("K8S task params is not valid");
        }

        Map<String, String> selectedNamespace = parseSelectedNamespace(k8sTaskParameters.getNamespace());
        if (selectedNamespace == null) {
            throw new TaskException("K8S task namespace is not valid");
        }
        initWithSelectedNamespace(selectedNamespace);
        log.info("Initialize k8s task params:{}", toLoggableTaskParams(k8sTaskParameters));
    }

    private String toLoggableTaskParams(K8sTaskParameters parameters) {
        ObjectNode logParameters = (ObjectNode) JSONUtils.toJsonNode(parameters);
        logParameters.remove("kubeConfig");
        return logParameters.toPrettyString();
    }

    private void initWithSelectedNamespace(Map<String, String> selectedNamespace) {
        K8sTaskExecutionContext selectedContext = taskExecutionContext.getK8sTaskExecutionContext();
        if (selectedContext == null || StringUtils.isBlank(selectedContext.getConfigYaml())) {
            throw new TaskException("K8S task kubernetes context is not valid");
        }
        String namespaceName = selectedNamespace.get("name");
        rejectConflictingDatasourceNamespace(namespaceName);
        k8sTaskParameters.setNamespace(namespaceName);
        k8sTaskParameters.setKubeConfig(selectedContext.getConfigYaml());
        selectedContext.setNamespace(namespaceName);
        k8sTaskExecutionContext = selectedContext;
        taskExecutionContext.setK8sTaskExecutionContext(k8sTaskExecutionContext);
    }

    private void rejectConflictingDatasourceNamespace(String selectedNamespace) {
        if (k8sTaskParameters.getDatasource() <= 0) {
            return;
        }
        K8sTaskExecutionContext datasourceContext =
                k8sTaskParameters.generateK8sTaskExecutionContext(taskExecutionContext.getResourceParametersHelper(),
                        k8sTaskParameters.getDatasource());
        if (datasourceContext == null || StringUtils.isBlank(datasourceContext.getConnectionParams())) {
            throw new TaskException("K8S datasource connection params are not valid");
        }
        k8sConnectionParam =
                (K8sConnectionParam) DataSourceUtils.buildConnectionParams(DbType.valueOf(k8sTaskParameters.getType()),
                        datasourceContext.getConnectionParams());
        if (k8sConnectionParam != null && StringUtils.isNotBlank(k8sConnectionParam.getNamespace())
                && !selectedNamespace.equals(k8sConnectionParam.getNamespace())) {
            throw new TaskException("K8S datasource namespace conflicts with the authorized namespace");
        }
    }

    private Map<String, String> parseSelectedNamespace(String namespace) {
        if (StringUtils.isBlank(namespace) || !JSONUtils.checkJsonValid(namespace, false)) {
            return null;
        }
        try {
            Map<String, String> selection = JSONUtils.toMap(namespace);
            if (selection == null || StringUtils.isBlank(selection.get("name"))
                    || StringUtils.isBlank(selection.get("cluster"))) {
                return null;
            }
            return selection;
        } catch (RuntimeException ex) {
            return null;
        }
    }

    @Override
    public List<String> getApplicationIds() throws TaskException {
        return Collections.emptyList();
    }

    @Override
    public AbstractParameters getParameters() {
        return k8sTaskParameters;
    }

    @Override
    protected String buildCommand() {
        K8sTaskMainParameters k8sTaskMainParameters = new K8sTaskMainParameters();
        Map<String, Property> paramsMap = taskExecutionContext.getPrepareParamsMap();
        String namespaceName = k8sTaskParameters.getNamespace();
        k8sTaskMainParameters.setImage(k8sTaskParameters.getImage());
        k8sTaskMainParameters.setPullSecret(k8sTaskParameters.getPullSecret());
        k8sTaskMainParameters.setNamespaceName(namespaceName);
        k8sTaskMainParameters.setMinCpuCores(k8sTaskParameters.getMinCpuCores());
        k8sTaskMainParameters.setMinMemorySpace(k8sTaskParameters.getMinMemorySpace());
        k8sTaskMainParameters.setParamsMap(ParameterUtils.convert(paramsMap));
        k8sTaskMainParameters.setLabelMap(convertToLabelMap(k8sTaskParameters.getCustomizedLabels()));
        k8sTaskMainParameters
                .setNodeSelectorRequirements(convertToNodeSelectorRequirements(k8sTaskParameters.getNodeSelectors()));
        k8sTaskMainParameters.setCommand(k8sTaskParameters.getCommand());
        k8sTaskMainParameters.setArgs(k8sTaskParameters.getArgs());
        k8sTaskMainParameters.setImagePullPolicy(k8sTaskParameters.getImagePullPolicy());
        return JSONUtils.toJsonString(k8sTaskMainParameters);
    }

    @Override
    protected void dealOutParam(Map<String, String> taskOutputParams) {
        this.k8sTaskParameters.dealOutParam(taskOutputParams);
    }

    public List<NodeSelectorRequirement> convertToNodeSelectorRequirements(List<NodeSelectorExpression> expressions) {
        if (CollectionUtils.isEmpty(expressions)) {
            return Collections.emptyList();
        }

        return expressions.stream().map(expression -> new NodeSelectorRequirement(
                expression.getKey(),
                expression.getOperator(),
                StringUtils.isEmpty(expression.getValues()) ? Collections.emptyList()
                        : Arrays.asList(expression.getValues().trim().split("\\s*,\\s*"))))
                .collect(Collectors.toList());
    }

    public Map<String, String> convertToLabelMap(List<Label> labels) {
        if (CollectionUtils.isEmpty(labels)) {
            return Collections.emptyMap();
        }

        HashMap<String, String> labelMap = new HashMap<>();
        labels.forEach(label -> {
            labelMap.put(label.getLabel(), label.getValue());
        });
        return labelMap;
    }

}
