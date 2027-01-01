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
package org.apache.groovy.mcp

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

final class GroovyMcpSchemaTest {

    private GroovyMcpServer server

    @AfterEach
    void tearDown() {
        server?.close()
    }

    @Test
    void toolSchemasAcceptTextWithUriAndRequireTheRenameName() {
        server = new GroovyMcpServer()
        ready(server)
        def tools = json(server.exchange('{"jsonrpc":"2.0","id":60,"method":"tools/list"}')).result.tools
        def byName = tools.collectEntries { [(it.name): it.inputSchema] }

        // plain properties: no composition keyword anywhere, so any model API accepts the schemas
        for (tool in tools) {
            def schema = tool.inputSchema as Map
            assert schema['type'] == 'object'
            assert schema['additionalProperties'] == false
            assert !composed(schema), tool.name
        }

        def diagnostics = byName.groovy_diagnostics
        assert accepts(diagnostics, [text: 'class A {}'])
        assert accepts(diagnostics, [text: 'class A {}', uri: 'groovy-buffer:other'])
        assert accepts(diagnostics, [path: 'A.groovy'])
        assert accepts(diagnostics, [uri: 'groovy-buffer:other'])
        assert !accepts(diagnostics, [text: 'class A {}', extra: 1])
        assert diagnostics['properties']['text']['description'].contains('Pass one of text, path and uri')

        def rename = byName.groovy_rename
        assert rename['required'] == ['newName']
        assert rename['properties']['line']['minimum'] == 1
        assert rename['properties']['character']['minimum'] == 1
        assert accepts(rename, [text: 'class A {}', line: 1, character: 7, newName: 'B'])
        assert accepts(rename, [text: 'class A {}', uri: 'groovy-buffer:other', line: 1, character: 7, newName: 'B'])
        assert accepts(rename, [path: 'A.groovy', line: 1, character: 7, newName: 'B'])
        assert accepts(rename, [symbol: 'A', newName: 'B'])
        assert !accepts(rename, [text: 'class A {}', line: 1, character: 7])
        assert !accepts(rename, [symbol: 'A'])

        // symbol stands in for line and character, and then the source is optional
        def named = ['groovy_describe', 'groovy_definition', 'groovy_implementations', 'groovy_references',
                     'groovy_signatures']
        for (name in named) {
            def schema = byName[name]
            assert schema['required'] == null
            assert schema['properties']['symbol']['type'] == 'string'
            assert schema['properties']['symbol']['maxLength'] == 1000
            assert schema['properties']['symbol']['description'].contains('classpath')
            assert schema['properties']['line']['description'].contains('or give symbol instead')
            assert schema['properties']['text']['description'].contains('Optional')
            assert accepts(schema, [symbol: 'demo.Order#of(String)'])
            assert accepts(schema, [symbol: 'Order', text: 'class Order {}', uri: 'groovy-buffer:other'])
            assert accepts(schema, [text: 'class A {}', line: 1, character: 7])
            assert accepts(schema, [path: 'A.groovy', line: 1, character: 7])
            assert !accepts(schema, [symbol: 'Order', extra: 1])
        }
        assert accepts(byName.groovy_references, [symbol: 'Order', maxResults: 5])
        assert tools.find { it.name == 'groovy_describe' }.description.contains('classpath')
        assert tools.find { it.name == 'groovy_signatures' }.description.contains('classpath')

        // completion takes a position only
        def complete = byName.groovy_complete
        assert !complete['properties'].containsKey('symbol')
        assert complete['required'] == ['line', 'character']
        assert accepts(complete, [text: 'class A {}', line: 1, character: 7])
        assert !accepts(complete, [symbol: 'A'])
        assert !accepts(complete, [text: 'class A {}'])
        assert tools.findAll { it.inputSchema['properties'].containsKey('symbol') }*.name as Set ==
                (named + 'groovy_rename') as Set

        def symbols = byName.groovy_symbols
        assert accepts(symbols, [:])
        assert accepts(symbols, [query: 'A', maxResults: 1])
        assert accepts(symbols, [text: 'class A {}', uri: 'groovy-buffer:many'])
        assert accepts(symbols, [path: 'A.groovy'])
        assert !accepts(symbols, [nope: 1])
        assert symbols['properties']['text']['description'].contains('Optional')

        def outline = byName.groovy_outline
        assert outline['required'] == null
        assert outline['properties']['maxDepth']['minimum'] == 1
        assert outline['properties']['includeGenerated']['type'] == 'boolean'
        assert accepts(outline, [text: 'class A {}'])
        assert accepts(outline, [text: 'class A {}', uri: 'groovy-buffer:other', maxDepth: 1, includeGenerated: false])
        assert accepts(outline, [path: 'A.groovy', maxDepth: 2])
        assert accepts(outline, [uri: 'groovy-buffer:other', includeGenerated: true])
        assert outline['properties']['text']['description'].contains('Pass one of text, path and uri')
        assert !accepts(outline, [text: 'class A {}', symbol: 'A'])
        assert !accepts(outline, [text: 'class A {}', query: 'A'])

        def format = byName.groovy_format
        assert accepts(format, [text: 'class A {}', tabSize: 4, insertSpaces: true])

        def closeSchema = byName.groovy_close
        assert closeSchema['required'] == null
        assert accepts(closeSchema, [uri: 'groovy-buffer:other'])
        assert accepts(closeSchema, [all: true])

        // the combinations the descriptions rule out are refused when the tool runs
        def refused = [
                ['groovy_diagnostics', [text: 'class A {}', path: 'A.groovy'], 'pass text or path, not both'],
                ['groovy_diagnostics', [path: 'A.groovy', uri: 'file:///A.groovy'], 'pass path or uri, not both'],
                ['groovy_diagnostics', [:], 'text, path, or uri is required'],
                ['groovy_symbols', [text: 'class A {}', path: 'A.groovy'], 'pass text or path, not both'],
                ['groovy_format', [text: 'class A {}', path: 'A.groovy', tabSize: 2], 'pass text or path, not both'],
                ['groovy_describe', [text: 'class A {}'], 'symbol, or line and character, is required'],
                ['groovy_describe', [line: 1, character: 7], 'text, path, or uri is required'],
                ['groovy_describe', [symbol: 'A', line: 1, character: 7], 'pass symbol or line and character, not both'],
                ['groovy_describe', [symbol: 'A', line: 1], 'pass symbol or line and character, not both'],
                ['groovy_describe', [symbol: 'A', text: 'class A {}', path: 'A.groovy'], 'pass text or path, not both'],
                ['groovy_complete', [text: 'class A {}'], 'line is required'],
                ['groovy_outline', [:], 'text, path, or uri is required'],
                ['groovy_outline', [maxDepth: 1], 'text, path, or uri is required'],
                ['groovy_outline', [text: 'class A {}', path: 'A.groovy'], 'pass text or path, not both'],
                ['groovy_outline', [path: 'A.groovy', uri: 'file:///A.groovy'], 'pass path or uri, not both'],
        ]
        for (entry in refused) {
            def (name, arguments, message) = entry
            def result = call(name as String, arguments as Map)
            assert result.isError == true
            assert result.structuredContent.error == message, "$name $arguments: ${result.structuredContent.error}"
        }
        for (arguments in [[text: 'class A {}', line: 1], [text: 'class A {}', character: 7]]) {
            assert call('groovy_definition', arguments).isError == true
            assert call('groovy_rename', arguments + [newName: 'B']).isError == true
        }
        assert call('groovy_rename', [text: 'class A {}', line: 1, character: 7]).isError == true

        def schemaUri = 'https://json-schema.org/draft/2020-12/schema'
        assert tools.every { it.title && it.inputSchema['$schema'] == schemaUri && it.outputSchema['$schema'] == schemaUri }
        assert tools.every { nameOk(it.name) }
        def outputs = tools.collectEntries { [(it.name): it.outputSchema] }
        assert accepts(outputs.groovy_diagnostics, [diagnostics: [], total: 0, truncated: false])
        assert accepts(outputs.groovy_diagnostics, [error: 'unknown tool'])
        assert !accepts(outputs.groovy_diagnostics, [error: 'x', total: 0])
        assert !accepts(outputs.groovy_diagnostics, [diagnostics: [], total: 0])
        assert accepts(outputs.groovy_references, [locations: [], total: 1, truncated: false])
        assert accepts(outputs.groovy_symbols, [symbols: [], truncated: false])
        assert accepts(outputs.groovy_outline, [uri: 'groovy-buffer:snippet', outline: [], truncated: false, diagnosticCount: 0])
        assert accepts(outputs.groovy_outline, [uri: 'groovy-buffer:snippet', package: 'demo', outline: [], truncated: true,
                                                diagnosticCount: 2])
        assert accepts(outputs.groovy_outline, [error: 'uri is not open'])
        assert !accepts(outputs.groovy_outline, [uri: 'groovy-buffer:snippet', outline: []])
        assert !accepts(outputs.groovy_outline, [uri: 'groovy-buffer:snippet', outline: [], truncated: false,
                                                 diagnosticCount: 0, total: 0])
        // a node refers to itself for its children
        def node = outputs.groovy_outline['$defs']['node']
        assert outputs.groovy_outline['properties']['outline']['items'] == ['$ref': '#/$defs/node']
        assert node['properties']['children']['items'] == ['$ref': '#/$defs/node']
        assert node['required'] == ['name', 'kind']
        assert node['properties']['kind']['enum'] == ['class', 'interface', 'trait', 'enum', 'record', 'script', 'property',
                                                      'field', 'method', 'constructor', 'recordComponent', 'variable']
        assert node['properties']['range'].findAll { it.key != 'description' } ==
                node['properties']['selection'].findAll { it.key != 'description' }
        assert node['properties']['range']['required'] == ['startLine', 'startCharacter', 'endLine', 'endCharacter']
        assert accepts(outputs.groovy_describe, [markdown: null])
        assert accepts(outputs.groovy_signatures, [activeSignature: 0, activeParameter: 0, signatures: []])
        assert accepts(outputs.groovy_rename, [newName: 'B', changeCount: 0, changes: [], truncated: false])
        assert accepts(outputs.groovy_close, [closed: true])
        assert accepts(outputs.groovy_format, [changes: [], total: 0, truncated: false])
        def prompts = json(server.exchange('{"jsonrpc":"2.0","id":61,"method":"prompts/list"}')).result.prompts
        assert prompts.every { it.title }
        def resources = json(server.exchange('{"jsonrpc":"2.0","id":62,"method":"resources/list"}')).result.resources
        assert resources.every { it.title }

        def live = call('groovy_diagnostics', [text: 'class A {}'])
        assert accepts(outputs.groovy_diagnostics, live.structuredContent as Map)
        def unknown = call('missing', [:])
        assert unknown.isError == true
        assert accepts(outputs.groovy_diagnostics, unknown.structuredContent as Map)
        def outlined = call('groovy_outline', [text: '@groovy.transform.ToString class A { int a; class B {} }\ndef x = 1\n'])
        assert outlined.isError == false
        assert accepts(outputs.groovy_outline, outlined.structuredContent as Map)
        def nodes = []
        def collect
        collect = { List level -> level.each { nodes << it; collect(it.children ?: []) } }
        collect(outlined.structuredContent.outline as List)
        assert nodes*.kind as Set == ['class', 'property', 'method', 'script', 'variable'] as Set
        for (item in nodes) {
            assert accepts(node as Map, item as Map)
            assert node['properties']['kind']['enum'].contains(item.kind)
            assert [item.range, item.selection].findAll().every { accepts(node['properties']['range'] as Map, it as Map) }
        }
        def closed = call('groovy_close', [uri: 'groovy-buffer:snippet'])
        assert accepts(outputs.groovy_close, closed.structuredContent as Map)
    }

    private Map call(String name, Map arguments) {
        def response = server.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 2, method: 'tools/call',
                params: [name: name, arguments: arguments]]))
        assert response
        def parsed = json(response)
        assert parsed.result
        parsed.result as Map
    }

    private static void ready(GroovyMcpServer target) {
        def init = json(target.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05","capabilities":{}}}'))
        assert init.result.protocolVersion == '2024-11-05'
        assert target.exchange('{"jsonrpc":"2.0","method":"notifications/initialized"}') == null
    }

    private static Map json(String line) {
        assert line
        new JsonSlurper().parseText(line) as Map
    }

    private static boolean nameOk(String name) {
        name ==~ /[A-Za-z0-9._-]{1,128}/ && !name.startsWith('-') && !name.startsWith('.') && !name.endsWith('-') && !name.endsWith('.')
    }

    /** Whether a schema uses {@code oneOf}, {@code anyOf}, {@code allOf} or {@code not} at any depth. */
    private static boolean composed(Object node) {
        if (node instanceof Map) {
            return node.keySet().any { it in ['oneOf', 'anyOf', 'allOf', 'not'] } || node.values().any { composed(it) }
        }
        node instanceof List ? node.any { composed(it) } : false
    }

    /**
     * Enough of JSON Schema to check which argument names go together:
     * {@code additionalProperties: false}, {@code required}, {@code not},
     * {@code allOf}, {@code anyOf} and {@code oneOf}. Value types are not checked.
     */
    private static boolean accepts(Map schema, Map args) {
        if (schema['additionalProperties'] == false && !args.keySet().every { schema['properties'].containsKey(it) }) {
            return false
        }
        def required = schema['required'] ?: []
        if (!required.every { args.containsKey(it) }) {
            return false
        }
        if (schema['not'] != null && accepts(schema['not'] as Map, args)) {
            return false
        }
        if (schema['allOf'] != null && !schema['allOf'].every { accepts(it as Map, args) }) {
            return false
        }
        if (schema['anyOf'] != null && !schema['anyOf'].any { accepts(it as Map, args) }) {
            return false
        }
        return schema['oneOf'] == null || schema['oneOf'].count { accepts(it as Map, args) } == 1
    }
}
