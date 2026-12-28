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
import org.apache.dolphinscheduler.spi.enums.DbType;

/**
 * Appends the {@code $CONDITIONS} placeholder to the custom query of a source.
 */
final class QueryConditions {

    private static final String LINE_END = "\n";

    private final String query;
    private final boolean mySql;
    private final boolean oracle;
    private final boolean sqlServer;

    private boolean outerWhereClause;
    private boolean endsInLineComment;

    private QueryConditions(String query, DbType dbType) {
        this.query = query;
        this.mySql = dbType == DbType.MYSQL;
        this.oracle = dbType == DbType.ORACLE;
        this.sqlServer = dbType == DbType.SQLSERVER;
    }

    /**
     * Appends the condition with AND if the outer query already has a WHERE clause, with WHERE otherwise.
     *
     * @param query the custom query of the source
     * @param dbType the database whose comment and quoting syntax applies
     * @return the query followed by the condition
     */
    static String appendTo(String query, DbType dbType) {
        QueryConditions conditions = new QueryConditions(query, dbType);
        conditions.scan();
        return query
                + (conditions.endsInLineComment ? LINE_END : " ")
                + (conditions.outerWhereClause ? SqoopConstants.QUERY_CONDITION
                        : SqoopConstants.QUERY_WITHOUT_CONDITION);
    }

    /**
     * Looks for the WHERE keyword outside of parentheses, comments, string literals and quoted identifiers, and for a
     * line comment that is still open at the end of the query.
     */
    private void scan() {
        int depth = 0;
        int index = 0;
        boolean inExecutableComment = false;
        while (index < query.length()) {
            char current = query.charAt(index);
            if (current == '\'' || current == '"' || current == '`' || current == '[') {
                index = endOfQuoted(index);
            } else if (isLineComment(index)) {
                int lineEnd = query.indexOf(LINE_END, index);
                endsInLineComment = lineEnd < 0;
                index = endsInLineComment ? query.length() : lineEnd + 1;
            } else if (inExecutableComment && query.startsWith("*/", index)) {
                inExecutableComment = false;
                index += 2;
            } else if (mySql && query.startsWith("/*!", index)) {
                inExecutableComment = true;
                index = startOfExecutableComment(index + 3);
            } else if (query.startsWith("/*", index)) {
                index = endOfBlockComment(index);
            } else if (isWordCharacter(current)) {
                int end = index + 1;
                while (end < query.length() && isWordCharacter(query.charAt(end))) {
                    end++;
                }
                String word = query.substring(index, end);
                if (depth == 0 && SqoopConstants.QUERY_WHERE.equalsIgnoreCase(word)) {
                    outerWhereClause = true;
                }
                index = isAlternativeQuoting(word, end) ? endOfAlternativeQuoted(end + 1) : end;
            } else {
                if (current == '(') {
                    depth++;
                } else if (current == ')') {
                    depth--;
                }
                index++;
            }
        }
    }

    /**
     * MySQL also has {@code #} comments, and there {@code --} only starts a comment in front of whitespace or a control
     * character: {@code 1--1} is an expression.
     */
    private boolean isLineComment(int index) {
        if (mySql && query.charAt(index) == '#') {
            return true;
        }
        if (!query.startsWith("--", index)) {
            return false;
        }
        int next = index + 2;
        return !mySql || next == query.length()
                || Character.isWhitespace(query.charAt(next))
                || Character.isISOControl(query.charAt(next));
    }

    /**
     * MySQL executes the text of <code>/*! ... *&#47;</code>, which can start with a version number of five or six
     * digits: <code>/*!50110 ... *&#47;</code>.
     */
    private int startOfExecutableComment(int from) {
        int index = from;
        while (index < query.length() && index < from + 6 && Character.isDigit(query.charAt(index))) {
            index++;
        }
        return index - from < 5 ? from : index;
    }

    /**
     * SQL Server block comments can be nested, elsewhere the first end marker closes the comment.
     */
    private int endOfBlockComment(int start) {
        if (!sqlServer) {
            return endOf("*/", start + 2);
        }
        int level = 1;
        int index = start + 2;
        while (index < query.length() && level > 0) {
            if (query.startsWith("/*", index)) {
                level++;
                index += 2;
            } else if (query.startsWith("*/", index)) {
                level--;
                index += 2;
            } else {
                index++;
            }
        }
        return index;
    }

    /**
     * Oracle: {@code q'[it's]'} or {@code nq'[it's]'}.
     */
    private boolean isAlternativeQuoting(String word, int end) {
        return oracle && ("q".equalsIgnoreCase(word) || "nq".equalsIgnoreCase(word))
                && end + 1 < query.length() && query.charAt(end) == '\'';
    }

    private int endOfAlternativeQuoted(int delimiter) {
        char opening = query.charAt(delimiter);
        int bracket = "[{<(".indexOf(opening);
        char closing = bracket < 0 ? opening : "]}>)".charAt(bracket);
        return endOf(closing + "'", delimiter + 1);
    }

    private int endOfQuoted(int start) {
        char opening = query.charAt(start);
        char closing = opening == '[' ? ']' : opening;
        boolean backslashEscapes = mySql && opening == '\'';
        for (int index = start + 1; index < query.length(); index++) {
            char current = query.charAt(index);
            if (backslashEscapes && current == '\\') {
                index++;
            } else if (current == closing) {
                if (index + 1 == query.length() || query.charAt(index + 1) != closing) {
                    return index + 1;
                }
                // a doubled closing quote stands for the character itself
                index++;
            }
        }
        return query.length();
    }

    private int endOf(String terminator, int from) {
        int found = query.indexOf(terminator, from);
        return found < 0 ? query.length() : found + terminator.length();
    }

    private boolean isWordCharacter(char character) {
        return Character.isLetterOrDigit(character) || character == '_' || character == '$'
                || !mySql && character == '#';
    }
}
