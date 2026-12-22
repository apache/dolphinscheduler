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

package org.apache.dolphinscheduler.plugin.task.sqoop.generator.sources;

import org.apache.dolphinscheduler.plugin.task.sqoop.SqoopConstants;

/**
 * Chooses how the {@code $CONDITIONS} placeholder is appended to the custom query of a source.
 */
final class QueryConditions {

    private QueryConditions() {
    }

    /**
     * @param query the custom query of the source
     * @param mySql whether MySQL syntax applies: {@code #} comments and backslash escapes in single quoted strings
     * @return the condition to append, starting with AND if the outer query already has a WHERE clause
     */
    static String conditionFor(String query, boolean mySql) {
        return hasOuterWhereClause(query, mySql) ? SqoopConstants.QUERY_CONDITION
                : SqoopConstants.QUERY_WITHOUT_CONDITION;
    }

    /**
     * Looks for the WHERE keyword outside of parentheses, comments, string literals and quoted identifiers.
     */
    private static boolean hasOuterWhereClause(String query, boolean mySql) {
        int depth = 0;
        int index = 0;
        while (index < query.length()) {
            char current = query.charAt(index);
            if (current == '\'' || current == '"' || current == '`' || current == '[') {
                index = endOfQuoted(query, index, mySql && current == '\'');
            } else if (query.startsWith("--", index) || mySql && current == '#') {
                index = endOf(query, "\n", index + 1);
            } else if (query.startsWith("/*", index)) {
                index = endOf(query, "*/", index + 2);
            } else if (isWordCharacter(current)) {
                int end = index + 1;
                while (end < query.length() && isWordCharacter(query.charAt(end))) {
                    end++;
                }
                if (depth == 0 && SqoopConstants.QUERY_WHERE.equalsIgnoreCase(query.substring(index, end))) {
                    return true;
                }
                index = end;
            } else {
                if (current == '(') {
                    depth++;
                } else if (current == ')') {
                    depth--;
                }
                index++;
            }
        }
        return false;
    }

    private static int endOfQuoted(String query, int start, boolean backslashEscapes) {
        char closing = query.charAt(start) == '[' ? ']' : query.charAt(start);
        for (int index = start + 1; index < query.length(); index++) {
            if (backslashEscapes && query.charAt(index) == '\\') {
                index++;
            } else if (query.charAt(index) == closing) {
                return index + 1;
            }
        }
        return query.length();
    }

    private static int endOf(String query, String terminator, int from) {
        int found = query.indexOf(terminator, from);
        return found < 0 ? query.length() : found + terminator.length();
    }

    private static boolean isWordCharacter(char character) {
        return Character.isLetterOrDigit(character) || character == '_' || character == '$' || character == '#';
    }
}
