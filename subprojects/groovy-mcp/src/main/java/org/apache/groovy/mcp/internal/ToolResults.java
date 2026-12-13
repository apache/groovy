/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements.  See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership.  The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License.  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package org.apache.groovy.mcp.internal;

import groovy.json.JsonOutput;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@code tools/call} result around a tool's structured payload. The
 * payload is sent twice, as the JSON text of a content item and as
 * {@code structuredContent}, so the result limit measures the whole result.
 */
public final class ToolResults {

    private ToolResults() {
    }

    /**
     * @param structured the tool's payload
     * @param error whether the call failed
     * @return {@code content}, {@code isError} and {@code structuredContent}
     */
    public static Map<String, Object> of(final Map<String, Object> structured, final boolean error) {
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("type", "text");
        content.put("text", JsonOutput.toJson(structured));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", List.of(content));
        result.put("isError", error);
        result.put("structuredContent", structured);
        return result;
    }

    /**
     * @param structured the tool's payload
     * @return the JSON length of a successful result that carries it
     */
    public static int length(final Map<String, Object> structured) {
        return JsonOutput.toJson(of(structured, false)).length();
    }
}
