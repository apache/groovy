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

import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * The tool list the server advertises. Every tool is read-only on the
 * user's files: rename, format and organize-imports return edits.
 */
public final class ToolCatalog {

    private static final Set<String> SOURCE = Set.of("text", "path", "uri");
    private static final Set<String> POSITION = Set.of("text", "path", "uri", "line", "character");
    private static final Set<String> NAMED = Set.of("text", "path", "uri", "line", "character", "symbol");
    private static final Set<String> REFERENCES = Set.of("text", "path", "uri", "line", "character", "symbol",
            "maxResults");
    private static final Set<String> SYMBOLS = Set.of("text", "path", "uri", "query", "maxResults");
    private static final Set<String> OUTLINE = Set.of("text", "path", "uri", "maxDepth", "includeGenerated");
    private static final Set<String> RENAME = Set.of("text", "path", "uri", "line", "character", "symbol", "newName");
    private static final Set<String> FORMAT = Set.of("text", "path", "uri", "tabSize", "insertSpaces");
    private static final Set<String> CLOSE = Set.of("uri");

    private final List<Tool> tools;
    private final Map<String, Tool> byName;

    /**
     * @param bridge engine adapter
     */
    public ToolCatalog(final EngineBridge bridge) {
        List<Tool> listed = List.of(
                tool("groovy_diagnostics", "Compiler diagnostics for one Groovy buffer. Does not run the script.",
                        "Diagnostics", schema(SOURCE, false, true), SOURCE, bridge::diagnostics),
                tool("groovy_describe", "Hover markdown at a 1-based position, or for the declarations symbol names."
                                + " symbol may name a classpath class or member, such as a JDK or GDK method.",
                        "Describe", schema(NAMED, true, true), NAMED, bridge::describe),
                tool("groovy_definition", "Definition sites at a 1-based position, or of the open-buffer"
                                + " declarations symbol names.",
                        "Definition", schema(NAMED, true, true), NAMED, bridge::definition),
                tool("groovy_implementations", "Implementation sites at a 1-based position, or of the open-buffer"
                                + " declarations symbol names.",
                        "Implementations", schema(NAMED, true, true), NAMED, bridge::implementations),
                tool("groovy_references", "References at a 1-based position, or to the one open-buffer"
                                + " declaration symbol names. maxResults is 1 to 200.",
                        "References", schema(REFERENCES, true, true), REFERENCES, bridge::references),
                tool("groovy_symbols", "Symbols in open buffers. query is a substring or CamelHumps.",
                        "Symbols", schema(SYMBOLS, false, false), SYMBOLS, bridge::symbols),
                tool("groovy_outline", "Declarations of one buffer as a tree: types with their members and nested"
                                + " types, and a script with its methods and variables. Read it in place of the"
                                + " whole file. A node's selection is a position, and its symbol a name, that the"
                                + " other tools take. Members a transform adds are marked generated.",
                        "Outline", schema(OUTLINE, false, true), OUTLINE, bridge::outline),
                tool("groovy_complete", "Completion candidates at a 1-based position. Takes a position, not symbol.",
                        "Complete", schema(POSITION, true, true), POSITION, bridge::complete),
                tool("groovy_signatures", "Signature help at a 1-based position, or the signatures of the methods"
                                + " and constructors symbol names, which may be on the classpath.",
                        "Signatures", schema(NAMED, true, true), NAMED, bridge::signatures),
                tool("groovy_tokens", "Semantic tokens as absolute 1-based spans.",
                        "Tokens", schema(SOURCE, false, true), SOURCE, bridge::tokens),
                tool("groovy_format", "Indent edits for one buffer. Does not write the file.",
                        "Format", schema(FORMAT, false, true), FORMAT, bridge::format),
                tool("groovy_organize_imports", "Organize-imports edits. Does not write the file.",
                        "Organize imports", schema(SOURCE, false, true), SOURCE, bridge::organizeImports),
                tool("groovy_rename",
                        "Rename edits when the compiler can prove the binding. Empty when it cannot. Does not write."
                                + " symbol must name one open-buffer declaration.",
                        "Rename", schema(RENAME, true, true), RENAME, bridge::rename),
                tool("groovy_close", "Drops an open buffer. Does not delete a file.",
                        "Close buffer", schema(CLOSE, false, false), CLOSE, bridge::close)
        );
        this.tools = listed;
        Map<String, Tool> index = new LinkedHashMap<>();
        for (Tool tool : listed) {
            index.put(tool.name, tool);
        }
        this.byName = Map.copyOf(index);
    }

    /**
     * @return tool definitions in advertised order
     */
    public List<Map<String, Object>> definitions() {
        List<Map<String, Object>> listed = new ArrayList<>();
        for (Tool tool : tools) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", tool.name);
            item.put("title", tool.title);
            item.put("description", tool.description);
            item.put("inputSchema", tool.schema);
            item.put("outputSchema", tool.output);
            item.put("annotations", annotations(tool.title));
            listed.add(Collections.unmodifiableMap(item));
        }
        return List.copyOf(listed);
    }

    /**
     * @param name tool name
     * @param arguments argument object, or {@code null}
     * @return structured tool output
     */
    public Map<String, Object> call(final String name, final Object arguments) {
        Tool tool = byName.get(name);
        if (tool == null) {
            // A model can recover from a tool error. A protocol error looks like a broken client.
            throw new ToolFailure("unknown tool");
        }
        return tool.action.apply(ArgumentMap.of(arguments, tool.allowed));
    }

    private static Tool tool(final String name, final String description, final String title,
                             final Map<String, Object> schema, final Set<String> allowed,
                             final Function<ArgumentMap, Map<String, Object>> action) {
        checkToolName(name);
        return new Tool(name, description, title, schema, outputSchema(name), allowed, action);
    }

    private static Map<String, Object> schema(final Set<String> names, final boolean positioned,
                                              final boolean requireSource) {
        Map<String, Object> properties = new LinkedHashMap<>();
        if (names.contains("text")) {
            properties.put("text", stringProp("Groovy source. Optional uri names the buffer. Do not pass path."));
        }
        if (names.contains("path")) {
            properties.put("path", stringProp("Source file under the server --root."));
        }
        if (names.contains("uri")) {
            properties.put("uri", stringProp("groovy-buffer URI, or a file URI already opened under --root."));
        }
        if (names.contains("line")) {
            properties.put("line", intProp("1-based line.", 1));
        }
        if (names.contains("character")) {
            properties.put("character", intProp("1-based column, counted in UTF-16 code units.", 1));
        }
        if (names.contains("symbol")) {
            properties.put("symbol", symbolProp());
        }
        if (names.contains("maxResults")) {
            properties.put("maxResults", intProp("Maximum hits, from 1 to 200."));
        }
        if (names.contains("query")) {
            properties.put("query", stringProp("Substring or CamelHumps. Empty lists every open symbol."));
        }
        if (names.contains("newName")) {
            properties.put("newName", stringProp("Replacement identifier."));
        }
        if (names.contains("maxDepth")) {
            properties.put("maxDepth", intProp("Levels to list. 1 is top-level types only, 2 adds their members."
                    + " Default: every level.", 1));
        }
        if (names.contains("includeGenerated")) {
            properties.put("includeGenerated", Map.of("type", "boolean", "description",
                    "List members the source does not write, such as those an AST transform adds. Default true."));
        }
        if (names.contains("tabSize")) {
            properties.put("tabSize", intProp("Spaces per indent level, from 1 to 16. Default 4."));
        }
        if (names.contains("insertSpaces")) {
            properties.put("insertSpaces", Map.of("type", "boolean", "description", "Use spaces. Default true."));
        }
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("$schema", JSON_SCHEMA);
        schema.put("properties", Collections.unmodifiableMap(properties));
        schema.put("additionalProperties", Boolean.FALSE);
        List<String> required = new ArrayList<>();
        if (names.equals(CLOSE)) {
            required.add("uri");
        }
        boolean named = names.contains("symbol");
        if (positioned && !named) {
            required.add("line");
            required.add("character");
        }
        if (names.contains("newName")) {
            required.add("newName");
        }
        if (!required.isEmpty()) {
            schema.put("required", List.copyOf(required));
        }
        // text may name its groovy-buffer with uri; path and uri each stand alone
        if (named) {
            // symbol stands in for the position, and then the source is optional
            schema.put("allOf", List.of(
                    Map.of("oneOf", List.of(sourceBranch(List.of("symbol"), List.of("line", "character")),
                            positionBranch())),
                    Map.of("oneOf", sourceChoices(true))));
        } else if (requireSource) {
            schema.put("oneOf", sourceChoices(false));
        } else if (names.contains("text")) {
            schema.put("oneOf", sourceChoices(true));
        }
        return Collections.unmodifiableMap(schema);
    }

    private static List<Map<String, Object>> sourceChoices(final boolean allowNone) {
        List<Map<String, Object>> choices = new ArrayList<>();
        if (allowNone) {
            Map<String, Object> none = new LinkedHashMap<>();
            none.put("not", absentSchema(List.of("text", "path", "uri")));
            choices.add(Collections.unmodifiableMap(none));
        }
        choices.add(sourceBranch(List.of("text"), List.of("path")));
        choices.add(sourceBranch(List.of("path"), List.of("text", "uri")));
        choices.add(sourceBranch(List.of("uri"), List.of("text", "path")));
        return List.copyOf(choices);
    }

    private static Map<String, Object> positionBranch() {
        Map<String, Object> branch = new LinkedHashMap<>(sourceBranch(List.of("line", "character"), List.of("symbol")));
        branch.put("anyOf", List.of(Map.of("required", List.of("text")), Map.of("required", List.of("path")),
                Map.of("required", List.of("uri"))));
        return Collections.unmodifiableMap(branch);
    }

    private static Map<String, Object> sourceBranch(final List<String> required, final List<String> absent) {
        Map<String, Object> branch = new LinkedHashMap<>();
        branch.put("required", List.copyOf(required));
        branch.put("not", absentSchema(absent));
        return Collections.unmodifiableMap(branch);
    }

    private static Map<String, Object> absentSchema(final List<String> absent) {
        if (absent.size() == 1) {
            return Map.of("required", List.copyOf(absent));
        }
        List<Map<String, Object>> any = new ArrayList<>();
        for (String name : absent) {
            any.add(Map.of("required", List.of(name)));
        }
        return Map.of("anyOf", List.copyOf(any));
    }

    private static Map<String, Object> stringProp(final String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> symbolProp() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", "string");
        map.put("description", "Declaration name, in place of line and character:"
                + " [package.]Type[.Nested][#member][(ParamType, ...)], such as demo.Order#of(String,Item[])."
                + " A constructor is Type#Type. text, path and uri are then optional."
                + " Only groovy_describe and groovy_signatures accept a classpath name.");
        map.put("maxLength", GroovyLanguageEngine.MAX_SYMBOL_LENGTH);
        return Collections.unmodifiableMap(map);
    }

    private static Map<String, Object> intProp(final String description) {
        return Map.of("type", "integer", "description", description);
    }

    private static Map<String, Object> intProp(final String description, final int minimum) {
        return Map.of("type", "integer", "description", description, "minimum", minimum);
    }

    private static Map<String, Object> annotations(final String title) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", title);
        map.put("readOnlyHint", Boolean.TRUE);
        map.put("destructiveHint", Boolean.FALSE);
        map.put("idempotentHint", Boolean.TRUE);
        map.put("openWorldHint", Boolean.FALSE);
        return Collections.unmodifiableMap(map);
    }

    /**
     * SEP-986 name: ASCII letters, digits, and {@code _.-}, at most 128
     * characters, not opening or closing on {@code .} or {@code -}.
     * A bad built-in name is a programming error, so the message does not
     * repeat the name.
     *
     * @param name tool name
     */
    static void checkToolName(final String name) {
        if (name == null || name.isEmpty() || name.length() > 128 || badToolChar(name)
                || name.charAt(0) == '-' || name.charAt(0) == '.'
                || name.charAt(name.length() - 1) == '-' || name.charAt(name.length() - 1) == '.') {
            throw new IllegalStateException("invalid tool name");
        }
    }

    private static boolean badToolChar(final String name) {
        for (int i = 0; i < name.length(); ) {
            char c = name.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.';
            if (!allowed) {
                return true;
            }
            i++;
        }
        return false;
    }

    /**
     * @param name tool name
     * @return the output schema, including the error object a failed call returns
     */
    static Map<String, Object> outputSchema(final String name) {
        Map<String, Object> schema = OUTPUT.get(name);
        if (schema == null) {
            throw new IllegalStateException("invalid tool name");
        }
        return schema;
    }

    private static final String JSON_SCHEMA = "https://json-schema.org/draft/2020-12/schema";

    private static final Map<String, Map<String, Object>> OUTPUT = outputSchemas();

    private static Map<String, Map<String, Object>> outputSchemas() {
        Map<String, Map<String, Object>> map = new LinkedHashMap<>();
        map.put("groovy_diagnostics", resultSchema(pageShape("diagnostics", hitSchema())));
        map.put("groovy_describe", resultSchema(shape(Map.of("markdown", nullableString("Hover markdown.")), List.of("markdown"))));
        map.put("groovy_definition", resultSchema(pageShape("definitions", siteSchema())));
        map.put("groovy_implementations", resultSchema(pageShape("implementations", siteSchema())));
        map.put("groovy_references", resultSchema(pageShape("locations", siteSchema())));
        map.put("groovy_symbols", resultSchema(shape(symbolProperties(), List.of("symbols", "truncated"))));
        map.put("groovy_outline", resultSchema(shape(outlineProperties(),
                List.of("uri", "outline", "truncated", "diagnosticCount")), Map.of("node", outlineNodeSchema())));
        map.put("groovy_complete", resultSchema(pageShape("completions", candidateSchema())));
        map.put("groovy_signatures", resultSchema(shape(signatureProperties(), List.of("activeSignature", "activeParameter", "signatures"))));
        map.put("groovy_tokens", resultSchema(pageShape("tokens", tokenSchema())));
        Shape edits = pageShape("changes", changeSchema());
        map.put("groovy_format", resultSchema(edits));
        map.put("groovy_organize_imports", resultSchema(edits));
        map.put("groovy_rename", resultSchema(shape(renameProperties(), List.of("newName", "changeCount", "changes", "truncated"))));
        map.put("groovy_close", resultSchema(shape(Map.of("closed", boolProp("Whether a buffer was open.")), List.of("closed"))));
        return Map.copyOf(map);
    }

    private static Map<String, Object> resultSchema(final Shape success) {
        return resultSchema(success, Map.of());
    }

    /** {@code definitions} are the schemas a recursive result refers to, under {@code $defs}. */
    private static Map<String, Object> resultSchema(final Shape success, final Map<String, Object> definitions) {
        Map<String, Object> properties = new LinkedHashMap<>(success.properties);
        properties.put("error", stringProp("Why the call failed. Absent on success."));
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("$schema", JSON_SCHEMA);
        if (!definitions.isEmpty()) {
            schema.put("$defs", definitions);
        }
        schema.put("type", "object");
        schema.put("additionalProperties", Boolean.FALSE);
        schema.put("properties", Collections.unmodifiableMap(properties));
        schema.put("oneOf", List.of(
                sourceBranch(success.required, List.of("error")),
                sourceBranch(List.of("error"), success.required)));
        return Collections.unmodifiableMap(schema);
    }

    private static Shape pageShape(final String key, final Map<String, Object> item) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put(key, arrayProp(item));
        properties.put("total", intProp("Count before the cap."));
        properties.put("truncated", boolProp("True when a hit was dropped."));
        return new Shape(properties, List.of(key, "total", "truncated"));
    }

    private static Map<String, Object> symbolProperties() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("symbols", arrayProp(symbolSchema()));
        properties.put("truncated", boolProp("True when a hit was dropped."));
        return properties;
    }

    private static Map<String, Object> outlineProperties() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("uri", stringProp("Buffer URI."));
        properties.put("package", stringProp("Package. Absent for the default package."));
        properties.put("outline", arrayProp(nodeRef()));
        properties.put("truncated", boolProp("True when a node was dropped to stay under the node or size limit."));
        properties.put("diagnosticCount", intProp("Diagnostics of the buffer. With errors the tree may be incomplete."));
        return properties;
    }

    private static Map<String, Object> outlineNodeSchema() {
        Map<String, Object> kind = new LinkedHashMap<>();
        kind.put("type", "string");
        kind.put("enum", List.of("class", "interface", "trait", "enum", "record", "script", "property", "field",
                "method", "constructor", "recordComponent", "variable"));
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("name", stringProp("Name as written. A script is named after its file."));
        properties.put("kind", Collections.unmodifiableMap(kind));
        properties.put("detail", stringProp("Type of a variable, signature of a method, or supertypes of a type."));
        properties.put("modifiers", arrayProp(stringProp("private, protected, static, final or abstract.")));
        properties.put("annotations", arrayProp(stringProp("Annotation name as written.")));
        properties.put("symbol", stringProp("Name for the symbol argument of the other tools."
                + " Absent for a script, a variable and a generated member."));
        properties.put("generated", boolProp("True when the source does not write the declaration."));
        properties.put("generatedBy", stringProp("Annotation that produced a generated member, when known."));
        properties.put("range", rangeSchema("Whole declaration, annotations included. For a generated member the"
                + " annotation that produced it, absent when that is not known."));
        properties.put("selection", rangeSchema("The name, as a position for the other tools."
                + " Absent when the source does not write it."));
        properties.put("children", arrayProp(nodeRef()));
        return objectSchema(properties, List.of("name", "kind"));
    }

    /** A node lists nodes, so the schema names itself. */
    private static Map<String, Object> nodeRef() {
        return Map.of("$ref", "#/$defs/node");
    }

    private static Map<String, Object> rangeSchema(final String description) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("startLine", intProp("1-based start line."));
        properties.put("startCharacter", intProp("1-based UTF-16 start column."));
        properties.put("endLine", intProp("1-based end line."));
        properties.put("endCharacter", intProp("1-based UTF-16 end column, exclusive."));
        Map<String, Object> schema = new LinkedHashMap<>(objectSchema(properties,
                List.of("startLine", "startCharacter", "endLine", "endCharacter")));
        schema.put("description", description);
        return Collections.unmodifiableMap(schema);
    }

    private static Map<String, Object> signatureProperties() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("activeSignature", intProp("Index of the active signature."));
        properties.put("activeParameter", intProp("Index of the active parameter."));
        properties.put("signatures", arrayProp(signatureSchema()));
        return properties;
    }

    private static Map<String, Object> renameProperties() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("newName", nullableString("Replacement identifier."));
        properties.put("changeCount", intProp("Edits the compiler proved."));
        properties.put("changes", arrayProp(changeSchema()));
        properties.put("truncated", boolProp("True when an edit was dropped."));
        return properties;
    }

    private static Map<String, Object> hitSchema() {
        return withSpan(Map.of(
                "severity", nullableString("Diagnostic severity."),
                "message", nullableString("Diagnostic message.")),
                List.of("severity", "message"));
    }

    private static Map<String, Object> siteSchema() {
        return withSpan(Map.of("snippet", nullableString("Source around the site.")), List.of("snippet"));
    }

    private static Map<String, Object> changeSchema() {
        return withSpan(Map.of("newText", nullableString("Replacement text.")), List.of("newText"));
    }

    private static Map<String, Object> symbolSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("name", nullableString("Symbol name."));
        properties.put("kind", nullableString("Symbol kind."));
        properties.put("location", siteSchema());
        return objectSchema(properties, List.of("name", "kind", "location"));
    }

    private static Map<String, Object> candidateSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("label", nullableString("Completion label."));
        properties.put("kind", nullableString("Completion kind."));
        properties.put("detail", nullableString("Completion detail."));
        properties.put("insertText", nullableString("Text to insert."));
        properties.put("documentation", nullableString("Completion documentation."));
        return objectSchema(properties, List.of("label", "kind", "detail", "insertText", "documentation"));
    }

    private static Map<String, Object> signatureSchema() {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("type", List.of("array", "null"));
        parameters.put("items", nullableString("Parameter label."));
        parameters.put("description", "Parameter labels.");
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("label", nullableString("Signature label."));
        properties.put("documentation", nullableString("Signature documentation."));
        properties.put("parameters", Collections.unmodifiableMap(parameters));
        return objectSchema(properties, List.of("label", "documentation", "parameters"));
    }

    private static Map<String, Object> tokenSchema() {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("line", intProp("1-based line."));
        properties.put("character", intProp("1-based UTF-16 start column."));
        properties.put("length", intProp("UTF-16 length."));
        properties.put("type", nullableString("Token type."));
        properties.put("modifiers", intProp("Modifier bits."));
        return objectSchema(properties, List.of("line", "character", "length", "type", "modifiers"));
    }

    private static Map<String, Object> withSpan(final Map<String, Object> extra, final List<String> extraRequired) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("uri", stringProp("Buffer URI. Empty when the engine has none."));
        properties.put("startLine", intProp("1-based start line."));
        properties.put("startCharacter", intProp("1-based UTF-16 start column."));
        properties.put("endLine", intProp("1-based end line."));
        properties.put("endCharacter", intProp("1-based UTF-16 end column, exclusive."));
        properties.putAll(extra);
        List<String> required = new ArrayList<>();
        required.add("uri");
        required.add("startLine");
        required.add("startCharacter");
        required.add("endLine");
        required.add("endCharacter");
        required.addAll(extraRequired);
        return objectSchema(properties, required);
    }

    private static Shape shape(final Map<String, Object> properties, final List<String> required) {
        return new Shape(properties, required);
    }

    private static Map<String, Object> objectSchema(final Map<String, Object> properties, final List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", Collections.unmodifiableMap(new LinkedHashMap<>(properties)));
        schema.put("required", List.copyOf(required));
        schema.put("additionalProperties", Boolean.FALSE);
        return Collections.unmodifiableMap(schema);
    }

    private static Map<String, Object> arrayProp(final Map<String, Object> items) {
        return Map.of("type", "array", "items", items);
    }

    private static Map<String, Object> boolProp(final String description) {
        return Map.of("type", "boolean", "description", description);
    }

    private static Map<String, Object> nullableString(final String description) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("type", List.of("string", "null"));
        map.put("description", description);
        return Collections.unmodifiableMap(map);
    }

    private record Shape(Map<String, Object> properties, List<String> required) {
    }

    private record Tool(String name, String description, String title, Map<String, Object> schema,
                        Map<String, Object> output, Set<String> allowed,
                        Function<ArgumentMap, Map<String, Object>> action) {
    }
}
