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

package org.apache.dolphinscheduler.plugin.task.spark;

import org.apache.dolphinscheduler.plugin.task.api.model.ResourceInfo;
import org.apache.dolphinscheduler.plugin.task.api.parameters.AbstractParameters;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import lombok.Data;

@Data
public class SparkParameters extends AbstractParameters {

    private ResourceInfo mainJar;

    private String mainClass;

    /**
     * master url
     */
    private String master;

    /**
     * deploy mode  local / cluster / client
     */
    private String deployMode;

    /**
     * arguments
     */
    private String mainArgs;

    /**
     * driver-cores Number of cores used by the driver, only in cluster mode
     */
    private int driverCores;

    /**
     * driver-memory Memory for driver
     */

    private String driverMemory;

    /**
     * num-executors Number of executors to launch
     */
    private int numExecutors;

    /**
     * executor-cores Number of cores per executor
     */
    private int executorCores;

    /**
     * Memory per executor
     */
    private String executorMemory;

    private String appName;

    /**
     * The YARN queue to submit to
     */
    private String yarnQueue;

    /**
     * other arguments
     */
    private String others;

    /**
     * --py-files .py/.zip/.egg files added to PYTHONPATH for the driver and executors
     */
    private List<ResourceInfo> pyFiles;

    /**
     * --archives archives (.tar/.zip/.tgz) distributed to executors
     */
    private List<ResourceInfo> archives;

    /**
     * --principal Kerberos principal, e.g. user@REALM
     */
    private String principal;

    /**
     * --keytab Kerberos keytab file
     */
    private ResourceInfo keytab;

    /**
     * program type
     * 0 JAVA,1 SCALA,2 PYTHON,3 SQL
     */
    private ProgramType programType;

    /**
     * spark sql script
     */
    private String rawScript;

    /**
     * kubernetes cluster namespace
     */
    private String namespace;

    public String getNamespace() {
        return namespace;
    }

    private List<ResourceInfo> resourceList = new ArrayList<>();

    private String sqlExecutionType;

    @Override
    public boolean checkParameters() {
        /**
         * When saving a task, the parameters cannot be empty and mainJar or rawScript cannot be empty:
         * (1) When ProgramType is SQL, rawScript cannot be empty.
         * (2) When ProgramType is Java/Scala/Python, mainJar cannot be empty.
         */
        boolean baseValid = programType != null && (mainJar != null || rawScript != null);
        /**
         * Kerberos principal and keytab must be configured together: either both empty or both set.
         * A spaces-only principal is treated as absent to stay consistent with command generation,
         * otherwise the shell would drop the blank value and Spark would consume the next argument.
         * A keytab object without a resource name is an invalid reference, not an absent keytab.
         */
        boolean hasPrincipal = StringUtils.isNotBlank(principal);
        boolean hasKeytab = keytab != null && StringUtils.isNotBlank(keytab.getResourceName());
        /**
         * A '#' in the keytab name passes the Kerberos login, which reads the value as a raw
         * local path, but cuts the name short during YARN staging, which resolves it as a URI.
         * No single value satisfies both consumers, so such names are rejected at save time.
         */
        boolean keytabValid = keytab == null
                || (StringUtils.isNotBlank(keytab.getResourceName())
                        && !StringUtils.contains(keytab.getResourceName(), "#"));
        boolean kerberosValid = keytabValid && hasPrincipal == hasKeytab;
        /**
         * Spark splits --py-files/--archives on commas without an escape syntax, so resource
         * names containing commas cannot be preserved through the list parsing. Every supplied
         * entry must also carry a resource name: a null entry or an empty object would
         * otherwise fail later at download or command generation.
         */
        boolean pyFilesValid = pyFiles == null
                || pyFiles.stream().allMatch(pyFile -> pyFile != null
                        && StringUtils.isNotBlank(pyFile.getResourceName())
                        && !StringUtils.contains(pyFile.getResourceName(), ","));
        boolean archivesValid = archives == null
                || archives.stream().allMatch(archive -> archive != null
                        && StringUtils.isNotBlank(archive.getResourceName())
                        && !StringUtils.contains(archive.getResourceName(), ","));
        /**
         * Spark's YARN client stages --py-files/--archives entries under their file name, so a
         * duplicate basename across the two lists aborts the submission or silently skips one
         * of the entries. The check runs unconditionally: a save-time YARN detection would be
         * fragile, and the collision cannot be preserved in any deploy mode anyway.
         */
        boolean basenamesUnique = true;
        if (pyFiles != null || archives != null) {
            List<ResourceInfo> pyFilesAndArchives = new ArrayList<>();
            if (pyFiles != null) {
                pyFilesAndArchives.addAll(pyFiles);
            }
            if (archives != null) {
                pyFilesAndArchives.addAll(archives);
            }
            Set<String> basenames = new HashSet<>();
            for (ResourceInfo resource : pyFilesAndArchives) {
                if (resource == null || StringUtils.isBlank(resource.getResourceName())) {
                    continue;
                }
                basenamesUnique = basenames.add(StringUtils.substringAfterLast(resource.getResourceName(), "/"));
                if (!basenamesUnique) {
                    break;
                }
            }
        }
        return baseValid && kerberosValid && pyFilesValid && archivesValid && basenamesUnique;
    }

    @Override
    public List<ResourceInfo> getResourceFilesList() {
        if (mainJar != null && !resourceList.contains(mainJar)) {
            resourceList.add(mainJar);
        }
        if (pyFiles != null) {
            pyFiles.stream()
                    .filter(pyFile -> pyFile != null && !resourceList.contains(pyFile))
                    .forEach(resourceList::add);
        }
        if (archives != null) {
            archives.stream()
                    .filter(archive -> archive != null && !resourceList.contains(archive))
                    .forEach(resourceList::add);
        }
        if (keytab != null && !resourceList.contains(keytab)) {
            resourceList.add(keytab);
        }
        return resourceList;
    }

}
