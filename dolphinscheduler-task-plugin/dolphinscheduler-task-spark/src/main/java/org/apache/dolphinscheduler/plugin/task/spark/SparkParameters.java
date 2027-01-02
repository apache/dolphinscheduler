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
         * names containing commas cannot be preserved through the list parsing. Spark also
         * hands each entry to Hadoop's glob resolution, where the characters *?[]{}\ of a
         * decoded path are read as glob syntax: a bracketed name can resolve to a different
         * file or be dropped from the list. Every supplied entry must also carry a resource
         * name: a null entry or an empty object would otherwise fail later at download or
         * command generation.
         */
        boolean pyFilesValid = pyFiles == null
                || pyFiles.stream().allMatch(pyFile -> isAcceptableResourceName(pyFile));
        boolean archivesValid = archives == null
                || archives.stream().allMatch(archive -> isAcceptableResourceName(archive));
        /**
         * Spark's YARN client stages --py-files/--archives entries under their file name, so a
         * duplicate basename across the two lists aborts the submission or silently skips one
         * of the entries. The check runs unconditionally: a save-time YARN detection would be
         * fragile, and the collision cannot be preserved in any deploy mode anyway. A PYTHON
         * main script joins the check as well: it keeps its file name during staging, while a
         * Java/Scala application jar is renamed to __app__.jar and never collides. The --files
         * entries of Option Parameters are staged by the same machinery, under their link name
         * after a '#' when given, and join the check too.
         */
        boolean basenamesUnique = true;
        Set<String> basenames = new HashSet<>();
        if (programType == ProgramType.PYTHON && mainJar != null
                && StringUtils.isNotBlank(mainJar.getResourceName())) {
            basenamesUnique = isBasenameUnique(mainJar.getResourceName(), basenames);
        }
        for (String stagingName : parseFilesStagingNames(others)) {
            if (!isBasenameUnique(stagingName, basenames)) {
                basenamesUnique = false;
                break;
            }
        }
        if (basenamesUnique && (pyFiles != null || archives != null)) {
            List<ResourceInfo> pyFilesAndArchives = new ArrayList<>();
            if (pyFiles != null) {
                pyFilesAndArchives.addAll(pyFiles);
            }
            if (archives != null) {
                pyFilesAndArchives.addAll(archives);
            }
            for (ResourceInfo resource : pyFilesAndArchives) {
                if (resource == null || StringUtils.isBlank(resource.getResourceName())) {
                    continue;
                }
                basenamesUnique = isBasenameUnique(resource.getResourceName(), basenames);
                if (!basenamesUnique) {
                    break;
                }
            }
        }
        /**
         * Option Parameters are appended to the command before the dedicated fields, and
         * Spark keeps the last occurrence of a repeated flag. A flag both in Option
         * Parameters and in a dedicated field would therefore silently drop the Option
         * Parameters value, so overlapping flags are rejected when the dedicated field is set.
         */
        boolean othersFlagsValid =
                !containsOverridingFlag(others, SparkConstants.PY_FILES, pyFiles != null && !pyFiles.isEmpty())
                        && !containsOverridingFlag(others, SparkConstants.ARCHIVES,
                                archives != null && !archives.isEmpty())
                        && !containsOverridingFlag(others, SparkConstants.PRINCIPAL, StringUtils.isNotBlank(principal))
                        && !containsOverridingFlag(others, SparkConstants.KEYTAB,
                                keytab != null && StringUtils.isNotBlank(keytab.getResourceName()));
        return baseValid && kerberosValid && pyFilesValid && archivesValid && basenamesUnique && othersFlagsValid;
    }

    /**
     * A resource name must be present, must not contain a comma (Spark splits the
     * --py-files/--archives lists on commas with no escape syntax) and must not contain
     * glob syntax characters (Hadoop resolves the decoded path as a glob pattern).
     */
    private boolean isAcceptableResourceName(ResourceInfo resource) {
        if (resource == null || StringUtils.isBlank(resource.getResourceName())) {
            return false;
        }
        String name = resource.getResourceName();
        return !StringUtils.containsAny(name, ",", "*", "?", "[", "]", "{", "}", "\\");
    }

    /**
     * A name without a '/' is already a file name and must stay itself: the staging
     * names of the --files entries come in extracted, and collapsing them to an
     * empty string would make every slash-less name collide with each other.
     */
    private boolean isBasenameUnique(String resourceName, Set<String> basenames) {
        return basenames.add(StringUtils.contains(resourceName, "/")
                ? StringUtils.substringAfterLast(resourceName, "/")
                : resourceName);
    }

    /**
     * Scans the shell-split tokens of Option Parameters for the given flag. A token matches
     * when it is the flag itself or uses the --flag=value form; a flag whose dedicated field
     * is unset stays allowed for legacy tasks.
     */
    private boolean containsOverridingFlag(String others, String flag, boolean fieldSet) {
        if (!fieldSet || StringUtils.isBlank(others)) {
            return false;
        }
        for (String token : shellSplit(others)) {
            if (token.equals(flag) || token.startsWith(flag + "=")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Collects the staging names of the --files entries of Option Parameters: an entry with a
     * '#link' stages under its link name, otherwise under its file name. Shell-aware
     * tokenization keeps a quoted value from being mistaken for a flag.
     */
    private List<String> parseFilesStagingNames(String others) {
        List<String> stagingNames = new ArrayList<>();
        List<String> tokens = shellSplit(others);
        for (int index = 0; index < tokens.size(); index++) {
            String token = tokens.get(index);
            String value = null;
            if (token.equals(SparkConstants.FILES) && index + 1 < tokens.size()) {
                value = tokens.get(index + 1);
            } else if (token.startsWith(SparkConstants.FILES + "=")) {
                value = token.substring(SparkConstants.FILES.length() + 1);
            }
            if (value == null) {
                continue;
            }
            for (String entry : value.split(",")) {
                if (StringUtils.isBlank(entry)) {
                    continue;
                }
                stagingNames.add(StringUtils.contains(entry, "#")
                        ? StringUtils.substringAfter(entry, "#")
                        : StringUtils.substringAfterLast(entry, "/"));
            }
        }
        return stagingNames;
    }

    /**
     * Splits Option Parameters the way the shell would: single quotes keep their content
     * literal, double quotes only group their content, and a backslash outside single quotes
     * escapes the next character. The quote characters are dropped, so a quoted flag becomes
     * a plain flag token while a quoted value stays a single token.
     */
    private List<String> shellSplit(String others) {
        List<String> tokens = new ArrayList<>();
        if (StringUtils.isBlank(others)) {
            return tokens;
        }
        StringBuilder token = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean tokenStarted = false;
        for (int index = 0; index < others.length(); index++) {
            char character = others.charAt(index);
            if (!inSingleQuotes && !inDoubleQuotes && Character.isWhitespace(character)) {
                if (tokenStarted) {
                    tokens.add(token.toString());
                    token.setLength(0);
                    tokenStarted = false;
                }
            } else if (!inSingleQuotes && character == '\\') {
                if (index + 1 < others.length()) {
                    token.append(others.charAt(++index));
                    tokenStarted = true;
                }
            } else if (!inSingleQuotes && character == '"') {
                inDoubleQuotes = !inDoubleQuotes;
                tokenStarted = true;
            } else if (!inDoubleQuotes && character == '\'') {
                inSingleQuotes = !inSingleQuotes;
                tokenStarted = true;
            } else {
                token.append(character);
                tokenStarted = true;
            }
        }
        if (tokenStarted) {
            tokens.add(token.toString());
        }
        return tokens;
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
