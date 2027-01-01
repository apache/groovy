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
import org.apache.groovy.lsp.internal.util.Uris
import org.apache.groovy.mcp.internal.JsonValues
import org.apache.groovy.mcp.internal.ProtocolException
import org.apache.groovy.mcp.internal.ToolFailure
import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.CompilerConfiguration
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import java.math.BigDecimal
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission

final class GroovyMcpServerTest {

    private static final String SAMPLE = '''\
        class Sample {
            def ping() { ping() }
        }
        '''.stripIndent()

    private GroovyMcpServer server

    @AfterEach
    void tearDown() {
        server?.close()
    }

    @Test
    void lifecycleRejectsWorkUntilInitializedAndThenListsTools() {
        server = new GroovyMcpServer()
        assert server.exchange(null) == null
        assert server.exchange('') == null
        assert server.exchange('   ') == null
        assert server.exchange('\uFEFF') == null
        def bom = server.exchange('\uFEFF{"jsonrpc":"2.0","id":1,"method":"ping"}')
        assert json(bom).result != null

        def early = json(server.exchange('{"jsonrpc":"2.0","id":2,"method":"tools/list"}'))
        assert early.error.code == -32600
        assert early.error.message == 'Server not initialized'

        def pingNote = server.exchange('{"jsonrpc":"2.0","method":"ping"}')
        assert pingNote == null

        def init = json(server.exchange('{"jsonrpc":"2.0","id":"s","method":"initialize","params":{"protocolVersion":"2025-03-26","capabilities":{},"clientInfo":{"name":"test","version":"0"}}}'))
        assert init.id == 's'
        assert init.result.protocolVersion == '2025-03-26'
        assert init.result.serverInfo.name == 'groovy-mcp'
        assert init.result.serverInfo.version == GroovyMcpServer.implementationVersion()
        assert init.result.serverInfo.version != 'null'
        assert init.result.capabilities.tools.listChanged == false
        assert init.result.instructions.contains('does not run scripts')

        def tooSoon = json(server.exchange('{"jsonrpc":"2.0","id":3,"method":"tools/list"}'))
        assert tooSoon.error.code == -32600
        assert tooSoon.error.message.contains('initialized')

        assert server.exchange('{"jsonrpc":"2.0","method":"notifications/initialized"}') == null
        def tools = json(server.exchange('{"jsonrpc":"2.0","id":4,"method":"tools/list","params":{}}'))
        def names = tools.result.tools.collect { it.name }
        assert names.contains('groovy_diagnostics')
        assert names.contains('groovy_outline')
        assert names.contains('groovy_rename')
        assert names.contains('groovy_close')
        assert tools.result.tools.every { it.annotations.readOnlyHint == true && it.annotations.destructiveHint == false }
        assert tools.result.tools.every { !JsonOutput.toJson(it).contains('\n') }

        def again = json(server.exchange('{"jsonrpc":"2.0","id":5,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}'))
        assert again.error.code == -32600
    }

    @Test
    void protocolEdgesCoverParseIdsCursorsAndNotifications() {
        server = new GroovyMcpServer(null, new StringBuilder())
        assert json(server.exchange('not json')).error.code == -32700
        assert json(server.exchange('[1,2]')).error.message.contains('batches')
        assert json(server.exchange('1')).error.code == -32600
        assert json(server.exchange('true')).error.code == -32600
        assert json(server.exchange('"x"')).error.code == -32600
        assert json(server.exchange('{"id":1,"method":"ping"}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"1.0","id":1,"method":"ping"}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":1}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":1,"method":""}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":1,"method":1}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":1.5,"method":"ping"}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":true,"method":"ping"}')).error.code == -32600
        def longId = 'a' * 1025
        def longIdResponse = server.exchange('{"jsonrpc":"2.0","id":"' + longId + '","method":"ping"}')
        assert json(longIdResponse).error.message.contains('too long')
        assert !longIdResponse.contains(longId)
        assert json(server.exchange('{"jsonrpc":"2.0","id":1,"method":"nope"}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":null,"method":"ping"}')).error.code == -32600
        def echoed = json(server.exchange('{"jsonrpc":"2.0","id":42,"method":""}'))
        assert echoed.id == 42
        assert echoed.error.code == -32600
        assert json(server.exchange('{"jsonrpc":"1.0","id":true,"method":"ping"}')).id == null

        ready(server)
        assert json(server.exchange('{"jsonrpc":"2.0","id":9,"method":"nope"}')).error.code == -32601
        assert server.exchange('{"jsonrpc":"2.0","method":"notifications/cancelled","params":{"requestId":9}}') == null
        assert server.exchange('{"jsonrpc":"2.0","method":"notifications/progress","params":"nope"}') == null
        assert server.exchange('{"jsonrpc":"2.0","method":"notifications/initialized"}') == null
        assert json(server.exchange('{"jsonrpc":"2.0","id":10,"method":"ping"}')).result != null

        def nested = '[' * 40 + ']' * 40
        assert json(server.exchange('{"jsonrpc":"2.0","id":11,"method":"ping","params":' + nested + '}')).error.code == -32700

        assert json(server.exchange('{"jsonrpc":"2.0","id":12,"method":"tools/list","params":[]}')).error.code == -32602
        assert json(server.exchange('{"jsonrpc":"2.0","id":13,"method":"tools/list","params":{"cursor":"page-2"}}')).error.message.contains('cursor')
        assert json(server.exchange('{"jsonrpc":"2.0","id":14,"method":"resources/list","params":{"cursor":""}}')).result.resources.size() == 3
        assert json(server.exchange('{"jsonrpc":"2.0","id":15,"method":"resources/templates/list"}')).result.resourceTemplates.isEmpty()
        assert json(server.exchange('{"jsonrpc":"2.0","id":16,"method":"prompts/list","params":{"cursor":null}}')).result.prompts.size() == 2

        def badInit = new GroovyMcpServer()
        try {
            assert badInit.exchange('{"jsonrpc":"2.0","method":"initialize","params":{"protocolVersion":"2025-03-26"}}') == null
            assert json(badInit.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":[]}')).error.code == -32602
            assert json(badInit.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}')).error.code == -32602
            assert json(badInit.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":""}}')).error.code == -32602
            def other = json(badInit.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"1999-01-01"}}'))
            assert other.result.protocolVersion == GroovyMcpServer.PROTOCOL_VERSION
            assert badInit.exchange('{"jsonrpc":"2.0","method":"initialize","params":[]}') == null
        } finally {
            badInit.close()
        }
        def negotiated = new GroovyMcpServer()
        try {
            def modern = json(negotiated.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{}}}'))
            assert modern.result.protocolVersion == '2025-06-18'
            assert modern.result.serverInfo.title == 'Groovy MCP'
            assert modern.result.serverInfo.description.contains('Does not run scripts')
            assert modern.result.serverInfo.websiteUrl == 'https://groovy.apache.org/'
            // a notification has no id; with one it is an unknown method, and the session does not start
            assert json(negotiated.exchange('{"jsonrpc":"2.0","id":2,"method":"notifications/initialized"}')).error.code == -32601
            assert json(negotiated.exchange('{"jsonrpc":"2.0","id":3,"method":"tools/list"}')).error.message.contains('initialized')
            assert negotiated.exchange('{"jsonrpc":"2.0","method":"notifications/initialized"}') == null
            assert json(negotiated.exchange('{"jsonrpc":"2.0","id":4,"method":"tools/list"}')).result.tools
            assert json(negotiated.exchange('{"jsonrpc":"2.0","id":5,"method":"notifications/cancelled"}')).error.code == -32601
        } finally {
            negotiated.close()
        }
        def latest = new GroovyMcpServer()
        try {
            def current = json(latest.exchange('{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{}}}'))
            assert current.result.protocolVersion == '2025-11-25'
            assert current.result.protocolVersion == GroovyMcpServer.PROTOCOL_VERSION
        } finally {
            latest.close()
        }
    }

    @Test
    void toolsAnswerFromTheCompilerAndDoNotRunTheSource(@TempDir Path root) {
        def classpath = [root.resolve('libs').toString()]
        server = new GroovyMcpServer(new McpServerConfig(root, classpath))
        ready(server)

        def limits = read('groovy://server/limits')
        def limitsJson = new JsonSlurper().parseText(limits.contents[0].text) as Map
        assert limitsJson.runsSource == false
        assert limitsJson.grapeEnabled == false
        assert limitsJson.astTestEnabled == false
        assert limitsJson.classpathEntries == 1
        assert limitsJson.root == root.toAbsolutePath().normalize().toString()
        assert limitsJson.snippetUri == 'groovy-buffer:snippet'
        assert limitsJson.maxOpenBuffers == McpServerConfig.DEFAULT_MAX_OPEN_BUFFERS
        assert limitsJson.maxOpenChars == McpServerConfig.DEFAULT_MAX_OPEN_CHARS
        assert limitsJson.openBuffers == 0
        assert limitsJson.openChars == 0

        def keywords = new JsonSlurper().parseText(read('groovy://language/keywords').contents[0].text) as List
        assert keywords.contains('class')
        assert keywords.contains('def')
        def imports = new JsonSlurper().parseText(read('groovy://language/default-imports').contents[0].text) as List
        assert imports.contains('java.lang.')
        assert imports.contains('groovy.lang.')
        assert json(server.exchange('{"jsonrpc":"2.0","id":20,"method":"resources/read","params":{"uri":"groovy://nope"}}')).error.code == -32602
        assert json(server.exchange('{"jsonrpc":"2.0","id":21,"method":"resources/read","params":{}}')).error.code == -32602

        def broken = tool('groovy_diagnostics', [text: 'class A { def a = }'])
        assert broken.isError == false
        assert broken.structuredContent.diagnostics.any { it.message }

        def described = tool('groovy_describe', [text: SAMPLE, line: 1, character: 7])
        assert described.isError == false
        assert described.structuredContent.markdown.contains('Sample')
        def defined = tool('groovy_definition', [uri: 'groovy-buffer:snippet', line: 2, character: 9])
        assert defined.structuredContent.definitions.any { it.snippet.contains('ping') }
        def implemented = tool('groovy_implementations', [uri: 'groovy-buffer:snippet', line: 1, character: 7])
        assert implemented.structuredContent.implementations != null
        def refs = tool('groovy_references', [uri: 'groovy-buffer:snippet', line: 2, character: 9, maxResults: 10])
        assert refs.structuredContent.total >= 1
        def completed = tool('groovy_complete', [uri: 'groovy-buffer:snippet', line: 2, character: 17])
        assert completed.structuredContent.completions != null
        def signatures = tool('groovy_signatures', [uri: 'groovy-buffer:snippet', line: 2, character: 17])
        assert signatures.structuredContent.signatures != null
        def tokens = tool('groovy_tokens', [uri: 'groovy-buffer:snippet'])
        assert tokens.structuredContent.total > 0
        assert tokens.structuredContent.truncated == false
        def formatted = tool('groovy_format', [uri: 'groovy-buffer:snippet', tabSize: 2, insertSpaces: false])
        assert formatted.structuredContent.changes != null
        def organized = tool('groovy_organize_imports', [text: 'import java.util.List\nclass Sample {}\n', uri: 'groovy-buffer:other'])
        assert organized.isError == false
        def symbols = tool('groovy_symbols', [query: 'Sam', maxResults: 10])
        assert symbols.structuredContent.symbols.any { it.name == 'Sample' }
        def renamed = tool('groovy_rename', [uri: 'groovy-buffer:other', line: 2, character: 7, newName: 'Renamed'])
        assert renamed.structuredContent.newName == 'Renamed'

        def closed = tool('groovy_close', [uri: 'groovy-buffer:other'])
        assert closed.structuredContent.closed == true
        def missing = tool('groovy_close', [uri: 'groovy-buffer:other'])
        assert missing.structuredContent.closed == false

        def file = root.resolve('Sample.groovy')
        Files.writeString(file, SAMPLE)
        def original = Files.readString(file)
        def fromPath = tool('groovy_diagnostics', [path: 'Sample.groovy'])
        assert fromPath.isError == false
        def fromAbsolute = tool('groovy_describe', [path: file.toString(), line: 1, character: 7])
        assert fromAbsolute.structuredContent.markdown.contains('Sample')
        tool('groovy_rename', [path: 'Sample.groovy', line: 1, character: 7, newName: 'Renamed'])
        assert Files.readString(file) == original
        def fileUri = file.toUri().toString()
        def fromUri = tool('groovy_diagnostics', [uri: fileUri])
        assert fromUri.isError == false
        def closedFile = tool('groovy_close', [uri: fileUri])
        assert closedFile.structuredContent.closed == true
        assert Files.exists(file)

        assert tool('groovy_diagnostics', [text: 'class A {}', path: 'Sample.groovy']).isError == true
        assert tool('groovy_diagnostics', [path: 'Sample.groovy', uri: fileUri]).structuredContent.error.contains('not both')
        assert tool('groovy_diagnostics', [path: '   ']).structuredContent.error.contains('empty')
        assert tool('groovy_diagnostics', [path: file.toString() + '-missing-dir/A.groovy']).isError == true
        assert tool('groovy_diagnostics', [:]).structuredContent.error.contains('required')
        assert tool('groovy_diagnostics', [path: '../Sample.groovy']).structuredContent.error.contains('outside')
        assert tool('groovy_diagnostics', [path: root.toString()]).structuredContent.error.contains('not a file')
        assert tool('groovy_diagnostics', [path: 'missing.groovy']).structuredContent.error.contains('not a file')
        def missingUri = root.resolve('missing.groovy').toUri().toString()
        assert tool('groovy_diagnostics', [uri: missingUri]).structuredContent.error.contains('not readable')
        def outsideFile = Files.createTempFile('groovy-mcp-outside', '.groovy')
        try {
            Files.writeString(outsideFile, 'class Outside {}')
            assert tool('groovy_diagnostics', [uri: outsideFile.toUri().toString()]).structuredContent.error.contains('outside')
        } finally {
            Files.deleteIfExists(outsideFile)
        }
        def queried = root.resolve('Queried.groovy').toUri().toString()
        assert tool('groovy_diagnostics', [uri: queried + '?raw=1']).structuredContent.error.contains('not valid')
        assert tool('groovy_diagnostics', [path: "bad\u0000name.groovy"]).structuredContent.error.contains('not valid')
        assert tool('groovy_describe', [text: 'class A {}']).structuredContent.error.contains('required')
        assert tool('groovy_describe', [text: 'class A {}', line: 0, character: 1]).structuredContent.error.contains('between')
        assert tool('groovy_describe', [text: 'class A {}', line: 1.5, character: 1]).structuredContent.error.contains('integer')
        assert tool('groovy_describe', [text: 'class A {}', line: '1', character: 1]).structuredContent.error.contains('integer')
        assert tool('groovy_format', [text: 'class A {}', tabSize: 0]).isError == true
        assert tool('groovy_format', [text: 'class A {}', insertSpaces: 'yes']).structuredContent.error.contains('boolean')
        assert tool('groovy_rename', [text: 'class A {}', line: 1, character: 7, newName: '1bad']).isError == true
        assert tool('groovy_rename', [text: 'class A {}', line: 1, character: 7, newName: 'a-b']).isError == true
        assert tool('groovy_symbols', [maxResults: 0]).isError == true
        assert tool('groovy_diagnostics', [text: 'class A {}', extra: true]).structuredContent.error.contains('unknown argument')
        assert tool('groovy_describe', [text: 'class A {}', line: 1, character: 100001]).structuredContent.error.contains('between')
        assert tool('groovy_describe', [text: 'class A {}', line: 1000001, character: 1]).structuredContent.error.contains('between')
        assert tool('groovy_format', [text: 'class A {}', tabSize: 17]).isError == true
        assert tool('groovy_format', [text: 'class A {}']).isError == false
        assert tool('groovy_format', [text: 'class A {}', insertSpaces: null]).structuredContent.error.contains('boolean')
        assert tool('groovy_references', [text: 'class A {}', line: 1, character: 7, maxResults: null]).isError == true
        assert tool('groovy_references', [text: 'class A {}', line: 1, character: 7, maxResults: 201]).isError == true
        assert tool('groovy_rename', [text: 'class A {}', line: 1, character: 7]).structuredContent.error.contains('required')
        assert tool('groovy_symbols', [query: 1]).isError == true
        assert tool('groovy_diagnostics', [text: null]).structuredContent.error.contains('required')
        assert tool('groovy_diagnostics', [text: 1]).structuredContent.error.contains('string')
        assert tool('groovy_diagnostics', [uri: 'groovy-buffer:']).isError == true
        assert tool('groovy_diagnostics', [uri: 'groovy-buffer:' + ('n' * 201)]).structuredContent.error.contains('not valid')
        assert tool('groovy_diagnostics', [uri: '']).isError == true
        // Path.toUri() is a legal file URI on every OS. Prefixing FILE:// onto a
        // raw path is not: a Windows path contains backslashes.
        def upperScheme = file.toUri().toString().replaceFirst('(?i)^file:', 'FILE:')
        assert tool('groovy_close', [uri: upperScheme]).structuredContent.closed == false

        def scheme = tool('groovy_diagnostics', [text: 'class A {}', uri: 'http://example.com/A.groovy'])
        assert scheme.structuredContent.error.contains('groovy-buffer')
        def badUri = tool('groovy_diagnostics', [text: 'class A {}', uri: 'not a uri'])
        assert badUri.isError == true
        assert tool('groovy_diagnostics', [uri: 'groovy-buffer:missing']).structuredContent.error.contains('not open')
        assert tool('groovy_close', [uri: 'http://example.com/A']).isError == true

        def attack = '''\
            import groovy.transform.ASTTest
            import org.codehaus.groovy.control.CompilePhase
            @ASTTest(phase = CompilePhase.SEMANTIC_ANALYSIS, value = { assert false : "executed" })
            class Boom {}
            '''.stripIndent()
        def safe = tool('groovy_diagnostics', [text: attack, uri: 'groovy-buffer:attack'])
        assert safe.isError == false
        assert !safe.content[0].text.contains('executed')
    }

    @Test
    void smallLimitsRejectOversizedPayloadsAndAServerWithoutRootRejectsPaths(@TempDir Path root) {
        server = new GroovyMcpServer(McpServerConfig.builder()
                .maxMessageBytes(130).maxSourceChars(16).maxResultChars(32).build())
        ready(server)
        def hugeLine = '{"jsonrpc":"2.0","id":1,"method":"ping","params":{"pad":"' + ('x' * 80) + '"}}'
        assert json(server.exchange(hugeLine)).error.message.contains('exceeds')
        assert server.tooLarge().contains('exceeds')
        assert server.malformed().contains('Parse error')
        def oversized = tool('groovy_diagnostics', [text: 'class BigEnough {}'])
        assert oversized.isError == true
        assert oversized.structuredContent.error == 'too large'
        def sourceCapped = new GroovyMcpServer(McpServerConfig.builder().maxSourceChars(16).build())
        try {
            ready(sourceCapped)
            def limited = call(sourceCapped, 'groovy_diagnostics', [text: 'class BigEnough {}'])
            assert limited.structuredContent.error == 'text exceeds the source limit'
        } finally {
            sourceCapped.close()
        }
        def rootedSmall = new GroovyMcpServer(McpServerConfig.builder().root(root).maxSourceChars(16).build())
        try {
            ready(rootedSmall)
            Files.writeString(root.resolve('Big.groovy'), 'class BigEnough {}')
            def big = call(rootedSmall, 'groovy_diagnostics', [path: 'Big.groovy'])
            assert big.structuredContent.error == 'file exceeds the source limit'
        } finally {
            rootedSmall.close()
        }

        def rooted = new GroovyMcpServer(McpServerConfig.builder().maxResultChars(32).build())
        try {
            ready(rooted)
            def fat = call(rooted, 'groovy_tokens', [text: SAMPLE])
            assert fat.isError == true
            assert fat.structuredContent.error == 'too large'
            assert fat.content[0].text.length() <= 32
        } finally {
            rooted.close()
        }
        // the limit counts the payload twice: in content and in structuredContent
        def payload = JsonOutput.toJson([closed: false]).length()
        def twice = new GroovyMcpServer(McpServerConfig.builder().maxResultChars(payload + 10).build())
        try {
            ready(twice)
            assert call(twice, 'groovy_close', [uri: 'groovy-buffer:none']).isError == true
        } finally {
            twice.close()
        }
        def wide = new GroovyMcpServer(McpServerConfig.builder().maxResultChars(200).build())
        try {
            ready(wide)
            def limited = call(wide, 'groovy_tokens', [text: SAMPLE])
            assert limited.structuredContent.error.contains('size limit')
            assert json(wide.exchange('{"jsonrpc":"2.0","id":40,"method":"resources/read","params":{"uri":"groovy://language/keywords"}}')).error.message.contains('resource exceeds')
        } finally {
            wide.close()
        }

        def memory = new GroovyMcpServer()
        try {
            ready(memory)
            def rejected = call(memory, 'groovy_diagnostics', [path: root.resolve('A.groovy').toString()])
            assert rejected.structuredContent.error.contains('--root')
            def prompt = json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 30, method: 'prompts/get',
                    params: [name: 'explain-groovy', arguments: [code: 'class A {}', question: 'Why?']]])))
            assert prompt.result.messages[0].content.text.contains('class A {}')
            assert prompt.result.messages[0].content.text.contains('Do not run')
            def review = json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 31, method: 'prompts/get',
                    params: [name: 'review-groovy', arguments: [code: 'class A {}']]])))
            assert review.result.messages[0].content.text.contains('groovy_diagnostics')
            def plain = json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 41, method: 'prompts/get',
                    params: [name: 'explain-groovy', arguments: [code: 'class A {}']]])))
            assert plain.result.messages[0].content.text.contains('Explain what this Groovy source does.')
            def blankQuestion = json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 49, method: 'prompts/get',
                    params: [name: 'explain-groovy', arguments: [code: 'class A {}', question: '   ']]])))
            assert blankQuestion.result.messages[0].content.text.startsWith('Explain what this Groovy source does.')
            def noRootLimits = new JsonSlurper().parseText(json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 50,
                    method: 'resources/read', params: [uri: 'groovy://server/limits']]))).result.contents[0].text) as Map
            assert noRootLimits.root == ''
            assert json(memory.exchange('{"jsonrpc":"2.0","id":32,"method":"prompts/get","params":{"name":"missing"}}')).error.code == -32602
            assert json(memory.exchange('{"jsonrpc":"2.0","id":33,"method":"prompts/get","params":{"name":"explain-groovy"}}')).error.code == -32602
            assert json(memory.exchange('{"jsonrpc":"2.0","id":34,"method":"prompts/get","params":{"name":"explain-groovy","arguments":[]}}')).error.code == -32602
            assert json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 35, method: 'prompts/get',
                    params: [name: 'explain-groovy', arguments: [code: 'class A {}', extra: 1]]]))).error.code == -32602
            assert json(memory.exchange('{"jsonrpc":"2.0","id":36,"method":"tools/call","params":{"name":"groovy_diagnostics","arguments":[]}}')).error.code == -32602
            assert json(memory.exchange('{"jsonrpc":"2.0","id":37,"method":"tools/call","params":{}}')).error.code == -32602
            def unknownTool = json(memory.exchange('{"jsonrpc":"2.0","id":38,"method":"tools/call","params":{"name":"nope"}}'))
            assert unknownTool.result.isError == true
            assert unknownTool.result.structuredContent.error == 'unknown tool'
            assert !unknownTool.result.content[0].text.contains('nope')
            def newlineName = json(memory.exchange('{"jsonrpc":"2.0","id":39,"method":"tools/call","params":{"name":"groovy_diagnostics","arguments":{"unknown\\nname":1}}}'))
            assert newlineName.result.isError == true
            assert !newlineName.result.content[0].text.contains('\n')
            def brokenTool = json(memory.exchange('{"jsonrpc":"2.0","id":42,"method":"tools/call","params":{"name":"no-such\\ntool"}}'))
            assert brokenTool.result.isError == true
            assert brokenTool.result.structuredContent.error == 'unknown tool'
            assert !brokenTool.result.content[0].text.contains('no-such')
            assert json(memory.exchange('{"jsonrpc":"2.0","id":51,"method":"tools/call","params":{"name":1}}')).error.code == -32602
            def nullArgs = json(memory.exchange('{"jsonrpc":"2.0","id":52,"method":"tools/call","params":{"name":"groovy_diagnostics","arguments":null}}'))
            assert nullArgs.result.isError == true
            assert json(memory.exchange('{"jsonrpc":"2.0","id":53,"method":"prompts/get","params":{"name":1}}')).error.code == -32602
            def nullPromptArgs = json(memory.exchange('{"jsonrpc":"2.0","id":54,"method":"prompts/get","params":{"name":"explain-groovy","arguments":null}}'))
            assert nullPromptArgs.error.code == -32602
            assert json(memory.exchange('{"method":"ping"}')).error.code == -32600
            assert json(memory.exchange('{"jsonrpc":"2.0","id":43,"method":"tools/list","params":{"cursor":1}}')).error.message.contains('cursor')
            assert json(memory.exchange('{"jsonrpc":"2.0","id":44,"method":"prompts/get","params":[]}')).error.code == -32602
            assert json(memory.exchange('{"jsonrpc":"2.0","id":45,"method":"prompts/get","params":{"name":""}}')).error.code == -32602
            assert json(memory.exchange('{"jsonrpc":"2.0","id":46,"method":"resources/read","params":{"uri":""}}')).error.code == -32602
            def bigCode = json(memory.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 47, method: 'prompts/get',
                    params: [name: 'review-groovy', arguments: [code: 'c' * (McpServerConfig.DEFAULT_MAX_SOURCE_CHARS + 1)]]])))
            assert bigCode.error.message.contains('source limit')
        } finally {
            memory.close()
        }
        assert json(server.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 48, method: 'prompts/get',
                params: [name: 'explain-groovy', arguments: [code: 'c' * 17]]]))).error.message.contains('source limit')
    }

    @Test
    void anIntegerBeyond64BitsIsNotTruncated() {
        server = new GroovyMcpServer()
        ready(server)
        // 2^64 + 1, whose low 64 bits are 1
        def wide = json(server.exchange('{"jsonrpc":"2.0","id":18446744073709551617,"method":"ping"}'))
        assert wide.id == null
        assert wide.error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":9223372036854775807,"method":"ping"}')).id == Long.MAX_VALUE

        def described = tool('groovy_describe', [text: 'class A {}', line: 18446744073709551617G, character: 7])
        assert described.isError == true
        assert described.structuredContent.error == 'line must be an integer'
    }

    @Test
    void textAfterTheMessageIsAParseError() {
        server = new GroovyMcpServer()
        String ping = '{"jsonrpc":"2.0","id":"s","method":"ping"}'
        [' trailing', '}', ']', ',', ' {}', ping].each {
            def rejected = json(server.exchange(ping + it))
            assert rejected.error.code == -32700
            assert rejected.id == null
        }
        assert json(server.exchange('[1] 2')).error.code == -32700
        assert json(server.exchange(' \t' + ping + ' \t\r\n')).result == [:]
        // brackets and escaped quotes inside a string do not end the message
        ['}', ']} x', '{[', '"} x', '\\', '\\"}'].each {
            assert json(server.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: it, method: 'ping']))).id == it
        }
    }

    @Test
    void aResponseFromTheClientIsNotAnswered() {
        server = new GroovyMcpServer()
        assert server.exchange('{"jsonrpc":"2.0","id":10,"result":{}}') == null
        assert server.exchange('{"jsonrpc":"2.0","id":10,"error":{"code":1,"message":"x"}}') == null
        assert server.exchange('{"jsonrpc":"2.0","id":null,"error":{"code":1,"message":"x"}}') == null
        // without result or error it is a bad request, and with a method it is a request
        assert json(server.exchange('{"jsonrpc":"2.0","id":10}')).error.code == -32600
        assert json(server.exchange('{"jsonrpc":"2.0","id":10,"method":"ping","result":{}}')).result == [:]
    }

    @Test
    void unreadableFileIsReportedAsAToolError(@TempDir Path root) {
        Assumptions.assumeTrue(FileSystems.default.supportedFileAttributeViews().contains('posix'),
                'posix permissions are not available')
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        def file = root.resolve('Secret.groovy')
        Files.writeString(file, 'class Secret {}')
        def previous = Files.getPosixFilePermissions(file)
        Files.setPosixFilePermissions(file, EnumSet.noneOf(PosixFilePermission))
        try {
            def rejected = tool('groovy_diagnostics', [path: 'Secret.groovy'])
            assert rejected.isError == true
            def error = rejected.structuredContent.error as String
            assert error.contains('unreadable') || error.contains('not a file') || error.contains('not readable')
        } finally {
            Files.setPosixFilePermissions(file, previous)
        }
    }

    @Test
    void symlinkOutsideTheRootIsRejected(@TempDir Path root) {
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        def outsideDir = Files.createTempDirectory('groovy-mcp-outside')
        try {
            def outside = outsideDir.resolve('Secret.groovy')
            Files.writeString(outside, 'class Secret {}')
            def link = root.resolve('Secret.groovy')
            try {
                Files.createSymbolicLink(link, outside)
            } catch (UnsupportedOperationException | IOException ex) {
                Assumptions.assumeTrue(false, 'symlinks are not available')
            }
            def rejected = tool('groovy_diagnostics', [path: 'Secret.groovy'])
            assert rejected.isError == true
            assert rejected.structuredContent.error.contains('outside')
        } finally {
            outsideDir.toFile().deleteDir()
        }
    }

    @Test
    void aRootReachedThroughASymlinkTakesBackTheUrisTheServerReports(@TempDir Path folder) {
        def real = Files.createDirectories(folder.resolve('real'))
        def root = folder.resolve('link')
        try {
            Files.createSymbolicLink(root, real)
        } catch (UnsupportedOperationException | IOException ex) {
            Assumptions.assumeTrue(false, 'symlinks are not available')
        }
        Files.writeString(real.resolve('A.groovy'), 'class A { }')
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)

        def opened = tool('groovy_outline', [path: 'A.groovy'])
        assert opened.isError == false
        def reported = opened.structuredContent.uri as String
        // normalized as the server does it: a Windows drive letter is lower case
        assert reported == Uris.normalize(real.toRealPath().resolve('A.groovy').toUri()).toString()
        for (uri in [reported, root.resolve('A.groovy').toUri().toString()]) {
            def again = tool('groovy_outline', [uri: uri])
            assert again.isError == false, uri
            assert again.structuredContent.uri == reported
        }
        for (path in [real.toRealPath().resolve('A.groovy').toString(), root.resolve('A.groovy').toString()]) {
            assert tool('groovy_diagnostics', [path: path]).isError == false, path
        }

        def outside = Files.createDirectories(folder.resolve('outside'))
        Files.writeString(outside.resolve('Secret.groovy'), 'class Secret { }')
        Files.createSymbolicLink(real.resolve('Secret.groovy'), outside.resolve('Secret.groovy'))
        def escaped = tool('groovy_diagnostics', [path: 'Secret.groovy'])
        assert escaped.isError == true
        assert escaped.structuredContent.error == 'path is outside the workspace root'
        assert tool('groovy_diagnostics', [path: outside.resolve('Secret.groovy').toString()]).isError == true
    }

    @Test
    void anOpenFileFollowsTheFileOnDisk(@TempDir Path root) {
        server = new GroovyMcpServer(McpServerConfig.builder().root(root)
                .maxMessageBytes(1 << 20).maxSourceChars(200).maxResultChars(1 << 20).build())
        ready(server)
        def dep = root.resolve('Dep.groovy')
        Files.writeString(dep, 'class Dep { }')
        Files.writeString(root.resolve('Use.groovy'), 'class Use { Dep d }')
        def depUri = tool('groovy_outline', [path: 'Dep.groovy']).structuredContent.uri as String
        def useUri = tool('groovy_outline', [path: 'Use.groovy']).structuredContent.uri as String
        assert messages([uri: useUri]) == []

        // edited: seen by a query that passes the other file, its own URI, or no source
        Files.writeString(dep, 'class Edited { }')
        assert messages([path: 'Use.groovy']) == ['unable to resolve class Dep']
        assert tool('groovy_outline', [uri: depUri]).structuredContent.outline*.name == ['Edited']
        Files.writeString(dep, 'class Again { }')
        assert tool('groovy_symbols', [query: '']).structuredContent.symbols*.name.toSet() == ['Again', 'Use', 'd'] as Set
        Files.writeString(dep, 'class Dep { }')
        assert tool('groovy_definition', [symbol: 'Dep']).structuredContent.definitions*.uri == [depUri]
        assert messages([uri: useUri]) == []

        // moved to another file: not a duplicate
        Files.move(dep, root.resolve('Moved.groovy'))
        assert messages([path: 'Moved.groovy']) == []
        assert messages([uri: useUri]) == []

        // no longer readable under the rules for a path
        Files.writeString(root.resolve('Moved.groovy'), 'class Dep { }' + ' ' * 200)
        assert messages([uri: useUri]) == ['unable to resolve class Dep']
    }

    @Test
    void anOpenFileThatIsGoneFromDiskCanBeClosed(@TempDir Path root) {
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        def file = Files.writeString(root.resolve('A.groovy'), 'class A { }')
        def uri = tool('groovy_outline', [path: 'A.groovy']).structuredContent.uri as String
        Files.delete(file)
        assert tool('groovy_close', [uri: uri]).structuredContent.closed == true
        assert tool('groovy_close', [uri: uri]).isError == true
    }

    @Test
    void theCapsOnOpenBuffersRefuseANewBufferUntilOneIsClosed(@TempDir Path root) {
        server = new GroovyMcpServer(McpServerConfig.builder().root(root).maxOpenBuffers(2).maxOpenChars(40).build())
        ready(server)
        assert tool('groovy_diagnostics', [text: 'class A {}', uri: 'groovy-buffer:a']).isError == false
        assert tool('groovy_diagnostics', [text: 'class B {}', uri: 'groovy-buffer:b']).isError == false
        def third = tool('groovy_diagnostics', [text: 'class C {}', uri: 'groovy-buffer:c'])
        assert third.isError == true
        assert third.structuredContent.error == 'too many open buffers (limit 2); close some with groovy_close'
        // a new text for an open buffer replaces it
        assert tool('groovy_diagnostics', [text: 'class B { int b }', uri: 'groovy-buffer:b']).isError == false
        def longer = tool('groovy_diagnostics', [text: 'class B { int b; int c; int d; int e }', uri: 'groovy-buffer:b'])
        assert longer.isError == true
        assert longer.structuredContent.error == 'open buffers would pass 40 characters; close some with groovy_close'
        // nothing was evicted, and the refused text did not replace the open one
        assert tool('groovy_symbols', [query: '']).structuredContent.symbols*.name.toSet() == ['A', 'B', 'b'] as Set
        assert limits().subMap('maxOpenBuffers', 'maxOpenChars', 'openBuffers', 'openChars') ==
                [maxOpenBuffers: 2, maxOpenChars: 40, openBuffers: 2, openChars: 27]

        // a file that is already open is read again, even past the total
        assert tool('groovy_close', [uri: 'groovy-buffer:b']).structuredContent.closed == true
        def file = Files.writeString(root.resolve('F.groovy'), 'class F {}')
        assert tool('groovy_diagnostics', [path: 'F.groovy']).isError == false
        Files.writeString(file, 'class F { int f; int g; int h; int i }')
        assert tool('groovy_diagnostics', [path: 'F.groovy']).isError == false
        assert limits().openChars == 48
        assert tool('groovy_diagnostics', [text: 'class B {}', uri: 'groovy-buffer:b']).isError == true

        assert tool('groovy_close', [uri: 'groovy-buffer:a', all: true]).structuredContent.error == 'pass uri or all, not both'
        assert tool('groovy_close', [:]).structuredContent.error == 'uri or all is required'
        assert tool('groovy_close', [all: false]).structuredContent.error == 'uri or all is required'
        assert tool('groovy_close', [all: true]).structuredContent.closed == true
        assert limits().subMap('openBuffers', 'openChars') == [openBuffers: 0, openChars: 0]
        assert tool('groovy_symbols', [query: '']).structuredContent.symbols == []
        assert tool('groovy_close', [all: true]).structuredContent.closed == false
        assert tool('groovy_diagnostics', [text: 'class C {}', uri: 'groovy-buffer:c']).isError == false
    }

    @Test
    void aFileReplacedByALinkIsDropped(@TempDir Path folder) {
        def root = Files.createDirectories(folder.resolve('root'))
        def secret = Files.writeString(folder.resolve('Secret.groovy'), 'class Secret { }')
        def file = Files.writeString(root.resolve('A.groovy'), 'class A { }')
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        tool('groovy_outline', [path: 'A.groovy'])
        Files.delete(file)
        try {
            Files.createSymbolicLink(file, secret)
        } catch (UnsupportedOperationException | IOException ex) {
            Assumptions.assumeTrue(false, 'symlinks are not available')
        }
        assert tool('groovy_symbols', [query: '']).structuredContent.symbols == []
    }

    @Test
    void anUnnamedSnippetClosesWhenAnotherSourceIsUsed(@TempDir Path root) {
        Files.writeString(root.resolve('Foo.groovy'), 'class Foo { }')
        Files.writeString(root.resolve('Bar.groovy'), 'class Bar { }')
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        def snippet = 'groovy-buffer:snippet'
        def barUri = tool('groovy_outline', [path: 'Bar.groovy']).structuredContent.uri

        // a draft, then the file it was a draft of
        assert messages([text: 'class Foo { int x }']) == []
        assert tool('groovy_symbols', [query: 'Foo']).structuredContent.symbols*.location*.uri == [snippet]
        assert messages([uri: snippet]) == []
        assert messages([path: 'Foo.groovy']) == []
        assert tool('groovy_diagnostics', [uri: snippet]).structuredContent.error == 'uri is not open'

        // the same for an open buffer and for a named one
        for (next in [[uri: barUri], [text: 'class Named { }', uri: 'groovy-buffer:named']]) {
            tool('groovy_diagnostics', [text: 'class Draft { }'])
            assert messages(next) == []
            assert tool('groovy_symbols', [query: 'Draft']).structuredContent.symbols == []
        }
        // a call that is refused leaves it
        tool('groovy_diagnostics', [text: 'class Draft { }'])
        assert tool('groovy_diagnostics', [uri: 'groovy-buffer:none']).isError == true
        assert messages([uri: snippet]) == []

        // named, it stays
        assert messages([text: 'class Kept { }', uri: snippet]) == []
        assert messages([path: 'Bar.groovy']) == []
        assert messages([uri: snippet]) == []
        assert messages([text: 'class User { Kept k }', uri: 'groovy-buffer:user']) == []
    }

    private List<String> messages(Map arguments) {
        def result = tool('groovy_diagnostics', arguments)
        assert result.isError == false
        result.structuredContent.diagnostics*.message*.trim()
    }

    @Test
    void deeplyNestedSourceIsNotReportedAsClean() {
        server = new GroovyMcpServer()
        ready(server)
        def deep = 'def x = ' + ('(' * 2000) + '1' + (')' * 2000) + '\ndef y = = 2\n'
        def result = tool('groovy_diagnostics', [text: deep])
        assert result.isError == false
        assert result.structuredContent.total == 1
        assert result.structuredContent.diagnostics[0].message == 'source is nested too deeply to compile'
        assert result.structuredContent.diagnostics[0].severity == 'Error'
    }

    @Test
    void internalFailureIsLoggedWithoutBreakingTheStream() {
        def log = new StringBuilder()
        def throwing = new Appendable() {
            @Override
            Appendable append(CharSequence csq) throws IOException {
                throw new IOException('disk')
            }

            @Override
            Appendable append(CharSequence csq, int start, int end) throws IOException {
                throw new IOException('disk')
            }

            @Override
            Appendable append(char c) throws IOException {
                throw new IOException('disk')
            }
        }
        server = new GroovyMcpServer(McpServerConfig.defaults(), throwing)
        def failed = json(server.respond(7, { throw new IllegalStateException('boom\nsecret') }))
        assert failed.error.code == -32603
        assert !failed.error.message.contains('secret')
        server.close()
        server = new GroovyMcpServer(McpServerConfig.defaults(), log)
        def blank = json(server.respond(8, { throw new RuntimeException('  ') }))
        assert blank.error.code == -32603
        def unnamed = json(server.respond(11, { throw new RuntimeException((String) null) }))
        assert unnamed.error.code == -32603
        assert log.toString().contains('RuntimeException')
        assert !log.toString().contains('\n\n')
        def protocol = json(server.respond(9, { throw new ProtocolException(-32601, 'missing') }))
        assert protocol.error.code == -32601
        server.close()
        server.close()
        def closed = false
        try {
            server.respond(10, { 'open' })
        } catch (IllegalStateException ex) {
            closed = ex.message == 'closed'
        }
        assert closed
        try {
            server.tooLarge()
        } catch (IllegalStateException ex) {
            assert ex.message == 'closed'
        }
        server = null
        assert new ProtocolException(1, null).message == ''
        assert new ToolFailure(null).message == ''
        assert GroovyMcpServer.failureText(null) == 'invalid request'
        assert GroovyMcpServer.failureText(new IllegalStateException('  ')) == 'invalid request'
        assert GroovyMcpServer.failureText(new IllegalArgumentException('unreadable')) == 'unreadable'

        assert JsonValues.asInt(1.0d) == 1
        assert JsonValues.asInt(1.5d) == null
        assert JsonValues.asInt(Float.NaN) == null
        assert JsonValues.asInt(Float.POSITIVE_INFINITY) == null
        assert JsonValues.asInt(1.0f) == 1
        assert JsonValues.asInt(1) == 1
        assert JsonValues.asInt(Long.MAX_VALUE) == null
        assert JsonValues.asInt(Long.MIN_VALUE) == null
        assert JsonValues.asInt(new BigDecimal('1.0')) == 1
        assert JsonValues.asInt(new BigDecimal('1.5')) == null
        assert JsonValues.asInt(new BigDecimal('99999999999999999999')) == null
        assert JsonValues.asInt('1') == null
        assert JsonValues.asInt(BigInteger.ONE) == 1
        assert JsonValues.asInt(BigInteger.TWO.pow(64).add(BigInteger.ONE)) == null
        assert JsonValues.asInt(BigInteger.TWO.pow(64).negate()) == null
        assert JsonValues.canonicalId(1) == 1
        assert JsonValues.canonicalId(1.0d) == 1
        assert JsonValues.canonicalId(5000000000L) == 5000000000L
        assert JsonValues.canonicalId(new BigDecimal('5000000000')) == 5000000000L
        def threw = false
        try {
            JsonValues.canonicalId(new BigDecimal('1.5'))
        } catch (ProtocolException ex) {
            threw = ex.code() == -32600
        }
        assert threw
        assert JsonValues.brief(null) == ''
        assert JsonValues.brief('') == ''
        assert JsonValues.brief('ok') == 'ok'
        assert JsonValues.brief('a\nb') == 'a?b'
        assert JsonValues.brief('a\u007fb') == 'a?b'
        assert JsonValues.brief('x' * 80).length() == 64
        assert JsonValues.brief('\uD83D\uDE00' * 80).codePointCount(0, JsonValues.brief('\uD83D\uDE00' * 80).length()) == 64
        assert McpServerConfig.defaults().maxMessageBytes == McpServerConfig.DEFAULT_MAX_MESSAGE_BYTES
        def copied = ['a']
        def config = new McpServerConfig(Path.of('relative-root'), copied)
        copied.clear()
        assert config.classpath() == ['a']
        assert config.root().isAbsolute()
        assert new McpServerConfig(null, null).classpath().isEmpty()
        for (List<Integer> bad : [[0, 1, 1, 1, 1], [1, 0, 1, 1, 1], [1, 1, 0, 1, 1], [1, 1, 1, 0, 1], [1, 1, 1, 1, 0]]) {
            def rejected = false
            try {
                McpServerConfig.builder().maxMessageBytes(bad[0]).maxSourceChars(bad[1])
                        .maxResultChars(bad[2]).maxOpenBuffers(bad[3]).maxOpenChars(bad[4]).build()
            } catch (IllegalArgumentException ignored) {
                rejected = true
            }
            assert rejected
        }
        def hugeId = false
        try {
            JsonValues.canonicalId(new BigDecimal('1E+10000'))
        } catch (ProtocolException ex) {
            hugeId = ex.code() == -32600
        } catch (NumberFormatException ignored) {
            hugeId = true
        }
        assert hugeId
    }

    @Test
    void positionsAreOneBasedInArgumentsAndResults() {
        server = new GroovyMcpServer()
        ready(server)

        def tokens = tool('groovy_tokens', [text: SAMPLE]).structuredContent.tokens
        def sample = tokens.find { it.line == 1 && it.character == 7 }
        assert sample && sample.length == 'Sample'.length()
        assert tokens.every { it.line >= 1 && it.character >= 1 }

        int callColumn = SAMPLE.readLines()[1].lastIndexOf('ping') + 1
        def definitions = tool('groovy_definition', [uri: 'groovy-buffer:snippet', line: 2, character: callColumn])
                .structuredContent.definitions
        assert definitions && definitions.every { it.startLine == 2 && it.startCharacter >= 1 }
        def site = definitions[0]
        def again = tool('groovy_definition', [uri: 'groovy-buffer:snippet', line: site.startLine,
                character: SAMPLE.readLines()[1].indexOf('ping') + 1]).structuredContent.definitions
        assert again*.startLine == definitions*.startLine
        assert again*.startCharacter == definitions*.startCharacter

        def broken = tool('groovy_diagnostics', [text: 'class A { def a = }']).structuredContent.diagnostics
        assert broken && broken.every { it.startLine >= 1 && it.startCharacter >= 1 }

        assert tool('groovy_describe', [text: SAMPLE, line: 0, character: 7]).structuredContent.error.contains('between')
        assert tool('groovy_describe', [text: SAMPLE, line: 1, character: 0]).structuredContent.error.contains('between')
        assert tool('groovy_describe', [text: SAMPLE, line: 1, character: 7]).structuredContent.markdown.contains('Sample')
    }

    @Test
    void emptyQuerySymbolsAndBlankMessagesStayWellFormed(@TempDir Path root) {
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        def listed = tool('groovy_symbols', [text: 'class Alpha {}', query: ''])
        assert listed.structuredContent.symbols.any { it.name == 'Alpha' }
        def queryOnly = tool('groovy_symbols', [query: 'Alpha', maxResults: 1])
        assert queryOnly.structuredContent.symbols.size() <= 1
        def many = tool('groovy_symbols', [text: 'class Alpha {}\nclass Beta {}\n', uri: 'groovy-buffer:many', maxResults: 1])
        assert many.structuredContent.symbols.size() == 1
        assert many.structuredContent.truncated == true
        def unfiltered = tool('groovy_symbols', [maxResults: 5])
        assert unfiltered.structuredContent.symbols.size() >= 1
        def sigSrc = 'class Box {\n    static void ping(String name) {}\n    static void ping(String name, int count) {}\n    void use() { Box.ping(1) }\n}\n'
        def sigLines = sigSrc.readLines()
        int sigLine = sigLines.findIndexOf { it.contains('Box.ping(') }
        int sigChar = sigLines[sigLine].indexOf('Box.ping(') + 'Box.ping('.length()
        def alone = new GroovyMcpServer()
        try {
            ready(alone)
            def helped = call(alone, 'groovy_signatures', [text: sigSrc, line: sigLine + 1, character: sigChar + 1])
            assert helped.structuredContent.signatures.size() >= 1
            assert helped.structuredContent.signatures.any { it.label }
        } finally {
            alone.close()
        }
        def member = 'class A { void m() { "hi". } }\n'
        def completed = tool('groovy_complete', [text: member, line: 1, character: member.indexOf('.') + 2])
        assert completed.structuredContent.completions.size() <= 200
        if (completed.structuredContent.total > 200) {
            assert completed.structuredContent.truncated == true
        }
        def capped = tool('groovy_references', [text: 'class Alpha {}', line: 1, character: 7, maxResults: 1])
        assert capped.structuredContent.locations.size() <= 1
        def blankName = tool('groovy_rename', [text: 'class Alpha {}', line: 1, character: 7, newName: ''])
        assert blankName.isError == true
        def longName = tool('groovy_rename', [text: 'class Alpha {}', line: 1, character: 7, newName: 'N' * 201])
        assert longName.isError == true
        def unicode = tool('groovy_rename', [text: 'class Alpha {}', line: 1, character: 7, newName: 'nämn'])
        assert unicode.structuredContent.newName == 'nämn' || unicode.isError == true
    }

    private static final String ORDERS = '''\
        package demo

        class Order {
            BigDecimal total
            static Order of(String name) { null }
            static Order of(String name, int count) { of(name) }
        }

        interface Shape { double area() }
        class Square implements Shape { double area() { 1 } }
        '''.stripIndent()

    @Test
    void aSymbolNamesADeclarationForEveryToolThatTakesOne() {
        server = new GroovyMcpServer()
        ready(server)
        def lines = ORDERS.readLines()
        int ofLine = lines.findIndexOf { it.contains('of(String name) {') } + 1
        int ofColumn = lines[ofLine - 1].indexOf('of(') + 1

        // the source arrives with the symbol, and is opened before the lookup
        def described = tool('groovy_describe', [text: ORDERS, uri: 'groovy-buffer:orders', symbol: 'demo.Order#of(String)'])
        assert described.isError == false
        assert described.structuredContent.markdown.contains('Order Order.of(String name)')

        // from here on no source argument: the lookup spans the open buffers
        def definitions = tool('groovy_definition', [symbol: 'Order#of(String)']).structuredContent
        assert definitions.definitions.size() == 1
        assert definitions.definitions[0].uri == 'groovy-buffer:orders'
        assert definitions.definitions[0].startLine == ofLine
        assert definitions.definitions[0].startCharacter == ofColumn

        def references = tool('groovy_references', [symbol: 'Order#of(String)', maxResults: 10]).structuredContent
        assert references.total >= 1
        assert references.locations.every { it.uri == 'groovy-buffer:orders' }
        assert references == tool('groovy_references', [uri: 'groovy-buffer:orders', line: ofLine, character: ofColumn,
                maxResults: 10]).structuredContent

        def implementations = tool('groovy_implementations', [symbol: 'demo.Shape#area']).structuredContent
        assert implementations.implementations.any { it.snippet.contains('class Square') }
        assert implementations == tool('groovy_implementations', [uri: 'groovy-buffer:orders',
                line: lines.findIndexOf { it.contains('interface Shape') } + 1,
                character: lines.find { it.contains('interface Shape') }.indexOf('area') + 1]).structuredContent

        def signatures = tool('groovy_signatures', [symbol: 'Order#of']).structuredContent
        assert signatures.signatures*.label == ['of(String name)', 'of(String name, int count)']
        assert signatures.signatures[1].parameters == ['String name', 'int count']
        assert signatures.activeSignature == 0 && signatures.activeParameter == 0

        def rename = tool('groovy_rename', [symbol: 'demo.Order#total', newName: 'amount']).structuredContent
        assert rename.newName == 'amount'
        assert rename.changeCount >= 1
        assert rename.changes.every { it.uri == 'groovy-buffer:orders' && it.newText == 'amount' }
        assert rename == tool('groovy_rename', [uri: 'groovy-buffer:orders',
                line: lines.findIndexOf { it.contains('BigDecimal total') } + 1,
                character: lines.find { it.contains('BigDecimal total') }.indexOf('total') + 1,
                newName: 'amount']).structuredContent

        // a symbol can come with a source that replaces a buffer first
        def updated = tool('groovy_describe', [text: 'class Later {}', uri: 'groovy-buffer:later', symbol: 'Later'])
        assert updated.structuredContent.markdown.contains('class Later')
        assert tool('groovy_describe', [uri: 'groovy-buffer:later', symbol: 'demo.Order']).structuredContent.markdown
                .contains('class demo.Order')
    }

    @Test
    void referencesAndRenameRefuseAConstructor() {
        server = new GroovyMcpServer()
        ready(server)
        def source = '''\
            package demo
            class Order {
                Order(String name) {}
                Order(String name, int count) {}
            }
            '''.stripIndent()
        assert tool('groovy_diagnostics', [text: source, uri: 'groovy-buffer:ctor']).isError == false
        for (refused in [tool('groovy_references', [symbol: 'Order#Order(String)']),
                         tool('groovy_references', [symbol: 'Order#Order']),
                         tool('groovy_rename', [symbol: 'Order#Order(String)', newName: 'Purchase'])]) {
            assert refused.isError == true
            assert refused.structuredContent.error == 'references and rename do not accept a constructor'
        }
        // the read tools still answer for a constructor
        assert tool('groovy_definition', [symbol: 'Order#Order(String)']).isError == false
        assert tool('groovy_signatures', [symbol: 'Order#Order']).structuredContent.signatures.size() == 2
    }

    @Test
    void aSymbolWithSeveralMatchesIsMergedOrRefused() {
        server = new GroovyMcpServer()
        ready(server)
        assert tool('groovy_diagnostics', [text: ORDERS, uri: 'groovy-buffer:orders']).isError == false

        def described = tool('groovy_describe', [symbol: 'Order#of']).structuredContent.markdown
        assert described.contains('Order Order.of(String name)')
        assert described.contains('Order Order.of(String name, int count)')
        assert described.contains('\n\n---\n\n')
        assert tool('groovy_definition', [symbol: 'Order#of']).structuredContent.definitions.size() == 2
        assert tool('groovy_implementations', [symbol: 'Order#of']).isError == false
        assert tool('groovy_signatures', [symbol: 'Order#of']).structuredContent.signatures.size() == 2

        for (refused in [tool('groovy_references', [symbol: 'Order#of']),
                         tool('groovy_rename', [symbol: 'Order#of', newName: 'from'])]) {
            assert refused.isError == true
            String error = refused.structuredContent.error
            assert error.startsWith('symbol names 2 declarations')
            assert error.contains('demo.Order#of(String)')
            assert error.contains('demo.Order#of(String, int)')
        }
        // a candidate from the error is a name that works
        assert tool('groovy_references', [symbol: 'demo.Order#of(String, int)']).isError == false

        // the candidate list is capped
        def many = (1..25).collect { count -> "    void run(${(1..count).collect { "int a$it" }.join(', ')}) {}" }.join('\n')
        assert tool('groovy_diagnostics', [text: "class Many {\n$many\n}\n".toString(), uri: 'groovy-buffer:many']).isError == false
        String capped = tool('groovy_references', [symbol: 'Many#run']).structuredContent.error
        assert capped.startsWith('symbol names 25 declarations')
        assert capped.count('Many#run(') == 20
        assert capped.endsWith('; and 5 more')
    }

    @Test
    void symbolArgumentsAreCheckedAndErrorsDoNotRepeatTheName() {
        server = new GroovyMcpServer()
        ready(server)
        assert tool('groovy_diagnostics', [text: ORDERS, uri: 'groovy-buffer:orders']).isError == false

        def positionTools = ['groovy_describe', 'groovy_definition', 'groovy_implementations', 'groovy_references',
                             'groovy_signatures', 'groovy_rename']
        for (name in positionTools) {
            Map extra = name == 'groovy_rename' ? [newName: 'renamed'] : [:]
            for (both in [[symbol: 'Order', line: 1, character: 1], [symbol: 'Order', line: 1], [symbol: 'Order', character: 1]]) {
                def refused = tool(name, [uri: 'groovy-buffer:orders'] + both + extra)
                assert refused.isError == true
                assert refused.structuredContent.error == 'pass symbol or line and character, not both'
            }
            def neither = tool(name, [uri: 'groovy-buffer:orders'] + extra)
            assert neither.isError == true
            assert neither.structuredContent.error == 'symbol, or line and character, is required'

            def unknown = tool(name, [symbol: 'zzUnknownOwner#zzUnknownMember'] + extra)
            assert unknown.isError == true
            assert unknown.structuredContent.error == 'symbol not found'
            def malformed = tool(name, [symbol: 'zzBroken name(('] + extra)
            assert malformed.isError == true
            assert malformed.structuredContent.error == 'malformed symbol'
            def tooLong = tool(name, [symbol: 'z' * 1001] + extra)
            assert tooLong.structuredContent.error == 'malformed symbol'
            for (failed in [unknown, malformed, tooLong]) {
                assert !JsonOutput.toJson(failed).contains('zz')
            }
            assert tool(name, [symbol: 7] + extra).structuredContent.error == 'symbol must be a string'
            assert tool(name, [symbol: null] + extra).structuredContent.error == 'symbol is required'
            // a source given with a symbol is still checked
            assert tool(name, [symbol: 'Order', uri: 'groovy-buffer:missing'] + extra).structuredContent.error == 'uri is not open'
            assert tool(name, [symbol: 'Order', text: 'class A {}', path: 'A.groovy'] + extra).structuredContent.error
                    .contains('not both')
        }

        // completion at a declaration name means nothing, so the tool has no symbol
        def complete = tool('groovy_complete', [symbol: 'Order'])
        assert complete.isError == true
        assert complete.structuredContent.error == 'unknown argument: symbol'
        for (name in ['groovy_diagnostics', 'groovy_symbols', 'groovy_outline', 'groovy_tokens', 'groovy_format',
                      'groovy_organize_imports', 'groovy_close']) {
            assert tool(name, [symbol: 'Order']).structuredContent.error == 'unknown argument: symbol'
        }
    }

    @Test
    void classpathSymbolsAreDescribedButHaveNoPosition(@TempDir Path root) {
        String mark = 'groovy.mcp.test.Greeter.initialized'
        def libs = Files.createDirectories(root.resolve('libs'))
        def compiler = new CompilationUnit(new CompilerConfiguration(targetDirectory: libs.toFile()))
        compiler.addSource('Greeter.groovy', """\
            package lib
            class Greeter {
                static { System.setProperty('$mark', 'true') }
                String hello(String who, int times) { who * times }
            }
            """.stripIndent())
        compiler.compile()
        assert Files.isRegularFile(libs.resolve('lib/Greeter.class'))

        server = new GroovyMcpServer(new McpServerConfig(root, [libs.toString()]))
        ready(server)

        // a class on the launch classpath: read, and not initialized
        assert System.getProperty(mark) == null
        assert tool('groovy_describe', [symbol: 'lib.Greeter']).structuredContent.markdown.contains('class lib.Greeter')
        assert tool('groovy_describe', [symbol: 'lib.Greeter#hello']).structuredContent.markdown
                .contains('String Greeter.hello(String who, int times)')
        assert tool('groovy_signatures', [symbol: 'lib.Greeter#hello(String,int)']).structuredContent.signatures*.label ==
                ['hello(String who, int times)']
        assert System.getProperty(mark) == null

        // the JDK and the GDK
        assert tool('groovy_describe', [symbol: 'java.util.List']).structuredContent.markdown.contains('interface java.util.List')
        assert tool('groovy_describe', [symbol: 'String#substring(int)']).structuredContent.markdown
                .contains('String String.substring(int beginIndex)')
        assert tool('groovy_describe', [symbol: 'java.util.List#collectEntries(Closure)']).structuredContent.markdown
                .contains('Map Iterable.collectEntries(Closure transform)')
        def overloads = tool('groovy_signatures', [symbol: 'java.util.List#collectEntries']).structuredContent.signatures
        assert overloads.size() > 1
        assert overloads*.label.contains('collectEntries(Closure transform)')
        assert tool('groovy_signatures', [symbol: 'java.util.ArrayList']).structuredContent.signatures*.label
                .contains('ArrayList(int initialCapacity)')

        // nothing on the classpath has a position
        for (symbol in ['lib.Greeter', 'lib.Greeter#hello', 'java.util.List', 'java.util.List#collectEntries', 'String#substring(int)']) {
            for (refused in [tool('groovy_definition', [symbol: symbol]),
                             tool('groovy_implementations', [symbol: symbol]),
                             tool('groovy_references', [symbol: symbol]),
                             tool('groovy_rename', [symbol: symbol, newName: 'renamed'])]) {
                assert refused.isError == true
                assert refused.structuredContent.error == 'only groovy_describe and groovy_signatures accept classpath symbols'
            }
        }
        // the class of a script is in a buffer, but the source does not name it
        assert tool('groovy_describe', [text: 'def twice(int x) { x * 2 }\n', symbol: 'snippet']).structuredContent.markdown
                .contains('class snippet')
        assert tool('groovy_definition', [symbol: 'snippet#twice']).structuredContent.definitions.size() == 1
        assert tool('groovy_definition', [symbol: 'snippet']).structuredContent.error == 'symbol is not named in an open buffer'
    }

    private static final String SHOP = '''\
        package demo

        import groovy.transform.CompileStatic
        import groovy.transform.ToString

        @ToString(includeNames = true)
        @CompileStatic
        class Order {
            String name
            private int count

            Order(String name) { this.name = name }

            BigDecimal total() { 1.0 }
            static Order of(String name) { new Order(name) }

            static class Line { int qty }
        }

        enum Kind { A, B }
        '''.stripIndent()

    @Test
    void anOutlineIsATreeOfDeclarationsWithOneBasedRanges() {
        server = new GroovyMcpServer()
        ready(server)
        def lines = SHOP.readLines()
        def result = tool('groovy_outline', [text: SHOP, uri: 'groovy-buffer:Shop.groovy'])
        assert result.isError == false
        def outline = result.structuredContent
        assert outline.keySet() as List == ['uri', 'package', 'outline', 'truncated', 'diagnosticCount']
        assert outline.uri == 'groovy-buffer:Shop.groovy'
        assert outline.package == 'demo'
        assert outline.truncated == false
        assert outline.diagnosticCount == 0
        assert outline.outline*.name == ['Order', 'Kind']

        def order = outline.outline[0]
        assert order.keySet() as List == ['name', 'kind', 'annotations', 'symbol', 'range', 'selection', 'children']
        assert order.kind == 'class'
        assert order.annotations == ['ToString', 'CompileStatic']
        assert order.symbol == 'demo.Order'
        int classLine = lines.findIndexOf { it.startsWith('class Order') } + 1
        assert order.range == [startLine: classLine - 2, startCharacter: 1, endLine: lines.findIndexOf { it == '}' } + 1,
                               endCharacter: 2]
        assert order.selection == [startLine: classLine, startCharacter: 7, endLine: classLine, endCharacter: 12]
        assert order.children.collect { [it.name, it.kind] } == [
                ['name', 'property'], ['count', 'field'], ['Order', 'constructor'], ['total', 'method'],
                ['of', 'method'], ['Line', 'class'], ['toString', 'method']]

        def total = order.children.find { it.name == 'total' }
        int totalLine = lines.findIndexOf { it.contains('BigDecimal total') } + 1
        assert total == [name: 'total', kind: 'method', detail: 'BigDecimal total()', symbol: 'demo.Order#total()',
                         range: [startLine: totalLine, startCharacter: 5, endLine: totalLine, endCharacter: 31],
                         selection: [startLine: totalLine, startCharacter: 16, endLine: totalLine, endCharacter: 21]]
        assert order.children.find { it.name == 'count' } == [name: 'count', kind: 'field', detail: 'int',
                modifiers: ['private'], symbol: 'demo.Order#count',
                range: [startLine: classLine + 2, startCharacter: 5, endLine: classLine + 2, endCharacter: 22],
                selection: [startLine: classLine + 2, startCharacter: 17, endLine: classLine + 2, endCharacter: 22]]
        assert order.children.find { it.name == 'of' }.modifiers == ['static']
        assert order.children.find { it.name == 'Line' }.children == [[name: 'qty', kind: 'property', detail: 'int',
                symbol: 'demo.Order$Line#qty',
                range: [startLine: totalLine + 3, startCharacter: 25, endLine: totalLine + 3, endCharacter: 32],
                selection: [startLine: totalLine + 3, startCharacter: 29, endLine: totalLine + 3, endCharacter: 32]]]

        // a generated member is at the annotation that produced it, and has no name to select
        assert order.children.last() == [name: 'toString', kind: 'method', detail: 'String toString()', generated: true,
                generatedBy: 'ToString',
                range: [startLine: classLine - 2, startCharacter: 1, endLine: classLine - 2, endCharacter: 31]]

        def kind = outline.outline[1]
        assert kind.kind == 'enum'
        assert kind.children.collect { [it.name, it.kind, it.detail] } == [['A', 'field', 'Kind'], ['B', 'field', 'Kind']]

        // selection is a position the other tools take, and symbol is a name they take
        def here = tool('groovy_describe', [uri: 'groovy-buffer:Shop.groovy', line: total.selection.startLine,
                character: total.selection.startCharacter]).structuredContent.markdown
        assert here.contains('BigDecimal Order.total()')
        assert tool('groovy_describe', [symbol: total.symbol]).structuredContent.markdown == here
        def definitions = tool('groovy_definition', [symbol: total.symbol]).structuredContent.definitions
        assert definitions.collect { it.subMap('startLine', 'startCharacter', 'endLine', 'endCharacter') } == [total.selection]
        for (node in order.children.findAll { it.symbol }) {
            assert tool('groovy_describe', [symbol: node.symbol]).isError == false
        }

        // without generated members, and by depth
        def written = tool('groovy_outline', [uri: 'groovy-buffer:Shop.groovy', includeGenerated: false]).structuredContent
        assert written.outline[0].children*.name == order.children*.name - 'toString'
        assert !JsonOutput.toJson(written).contains('generated')
        def types = tool('groovy_outline', [uri: 'groovy-buffer:Shop.groovy', maxDepth: 1]).structuredContent
        assert types.outline == [order.findAll { it.key != 'children' }, kind.findAll { it.key != 'children' }]
        assert types.truncated == false
        def members = tool('groovy_outline', [uri: 'groovy-buffer:Shop.groovy', maxDepth: 2]).structuredContent
        assert members.outline[0].children*.name == order.children*.name
        assert members.outline[0].children.every { !it.containsKey('children') }
    }

    @Test
    void anOutlineCoversScriptsFilesAndBuffersWithErrors(@TempDir Path root) {
        server = new GroovyMcpServer(new McpServerConfig(root, List.of()))
        ready(server)
        Files.writeString(root.resolve('build.groovy'), 'def version = 1\nString label(int n) { "v$n" }\nprintln label(version)\n')
        def script = tool('groovy_outline', [path: 'build.groovy']).structuredContent
        assert script.uri.endsWith('/build.groovy')
        assert !script.containsKey('package')
        assert script.outline.size() == 1
        def node = script.outline[0]
        assert node.name == 'build.groovy' && node.kind == 'script'
        assert !node.containsKey('symbol') && !node.containsKey('selection')
        assert node.children == [
                [name: 'version', kind: 'variable', detail: 'def',
                 range: [startLine: 1, startCharacter: 1, endLine: 1, endCharacter: 16],
                 selection: [startLine: 1, startCharacter: 5, endLine: 1, endCharacter: 12]],
                [name: 'label', kind: 'method', detail: 'String label(int n)', symbol: 'build#label(int)',
                 range: [startLine: 2, startCharacter: 1, endLine: 2, endCharacter: 30],
                 selection: [startLine: 2, startCharacter: 8, endLine: 2, endCharacter: 13]]]
        assert tool('groovy_describe', [symbol: 'build#label(int)']).structuredContent.markdown.contains('label(int n)')
        // the file is open now, so its URI names it
        assert tool('groovy_outline', [uri: root.resolve('build.groovy').toUri().toString()]).structuredContent == script

        // an error the parser survives leaves the declarations, and the count says they may be incomplete
        def unresolved = tool('groovy_outline', [text: 'class Broken {\n    Missing field\n    void run() {}\n}\n']).structuredContent
        assert unresolved.uri == 'groovy-buffer:snippet'
        assert unresolved.diagnosticCount == 1
        assert unresolved.outline[0].children*.name == ['field', 'run']
        // generated members are read from the same snapshot, so an error does not hide them,
        // and the members of an alias are named after the alias
        def aliased = tool('groovy_outline',
                [text: '@groovy.transform.Canonical\nclass Pair {\n    Missing left\n}\n']).structuredContent
        assert aliased.diagnosticCount == 1
        def made = aliased.outline[0].children.findAll { it.generated }
        assert made*.name.containsAll(['Pair', 'toString', 'equals', 'hashCode'])
        assert made.every { it.generatedBy == 'Canonical' }
        assert made*.range.unique() == [[startLine: 1, startCharacter: 1, endLine: 1, endCharacter: 28]]
        // a syntax error leaves no tree
        def unparsed = tool('groovy_outline', [text: 'class A { def a = }']).structuredContent
        assert unparsed.outline == [] && unparsed.truncated == false
        assert unparsed.diagnosticCount >= 1
        assert unparsed.diagnosticCount == tool('groovy_diagnostics', [uri: 'groovy-buffer:snippet']).structuredContent.total
        def empty = tool('groovy_outline', [text: '']).structuredContent
        assert empty.outline == [] && empty.diagnosticCount == 0

        // arguments
        assert tool('groovy_outline', [:]).structuredContent.error == 'text, path, or uri is required'
        assert tool('groovy_outline', [uri: 'groovy-buffer:none']).structuredContent.error == 'uri is not open'
        assert tool('groovy_outline', [text: 'class A {}', path: 'build.groovy']).structuredContent.error.contains('not both')
        assert tool('groovy_outline', [path: '../outside.groovy']).isError == true
        assert tool('groovy_outline', [text: 'class A {}', maxDepth: 0]).structuredContent.error == 'maxDepth must be between 1 and 64'
        assert tool('groovy_outline', [text: 'class A {}', maxDepth: 'deep']).structuredContent.error == 'maxDepth must be an integer'
        assert tool('groovy_outline', [text: 'class A {}', includeGenerated: 'no']).structuredContent.error == 'includeGenerated must be a boolean'
        assert tool('groovy_outline', [text: 'class A {}', symbol: 'A']).structuredContent.error == 'unknown argument: symbol'
    }

    @Test
    void aLargeOutlineIsTruncatedToTheNodeCapAndToTheResultSize() {
        def large = (1..300).collect { "class C$it {\n    int a$it\n    void m$it() {}\n}" }.join('\n')
        server = new GroovyMcpServer()
        ready(server)
        def capped = tool('groovy_outline', [text: large])
        assert capped.isError == false
        assert capped.structuredContent.truncated == true
        assert count(capped.structuredContent.outline) == 500
        // parents first, in document order
        assert capped.structuredContent.outline*.name == (1..167).collect { "C$it" }
        assert capped.structuredContent.outline[165].children*.name == ['a166', 'm166']
        assert capped.structuredContent.outline[166].children*.name == ['a167']
        def types = tool('groovy_outline', [uri: 'groovy-buffer:snippet', maxDepth: 1]).structuredContent
        assert types.truncated == false
        assert types.outline.size() == 300

        // a result limit below the node cap drops more nodes instead of failing
        def small = new GroovyMcpServer(McpServerConfig.builder().maxResultChars(8000).build())
        try {
            ready(small)
            def fitted = call(small, 'groovy_outline', [text: large])
            assert fitted.isError == false
            // the limit counts the payload in both content and structuredContent
            assert JsonOutput.toJson([content: fitted.content, isError: fitted.isError,
                    structuredContent: fitted.structuredContent]).length() <= 8000
            assert fitted.structuredContent.truncated == true
            int kept = count(fitted.structuredContent.outline)
            assert kept >= 10 && kept < 500
            assert fitted.structuredContent.outline[0].name == 'C1'
            assert fitted.structuredContent.outline[0].children*.name == ['a1', 'm1']
            // what fits whole is not truncated
            def whole = call(small, 'groovy_outline', [text: 'class A { int a }'])
            assert whole.structuredContent.truncated == false
            assert count(whole.structuredContent.outline) == 2
        } finally {
            small.close()
        }
        def tiny = new GroovyMcpServer(McpServerConfig.builder().maxResultChars(200).build())
        try {
            // not even the empty tree fits
            ready(tiny)
            def refused = call(tiny, 'groovy_outline', [text: 'class A { int a }'])
            assert refused.isError == true
            assert refused.structuredContent.error == 'result exceeds the size limit'
        } finally {
            tiny.close()
        }
    }

    private static int count(List nodes) {
        nodes.sum(0) { 1 + count(it.children ?: []) } as int
    }

    @Test
    void aGlobalTransformationOnTheClasspathRunsWhenTheServerCompiles(@TempDir Path root) {
        String mark = 'groovy.mcp.test.Recorder.ran'
        def libs = Files.createDirectories(root.resolve('libs'))
        def compiler = new CompilationUnit(new CompilerConfiguration(targetDirectory: libs.toFile()))
        compiler.addSource('Recorder.groovy', """\
            package lib
            import org.codehaus.groovy.ast.ASTNode
            import org.codehaus.groovy.control.CompilePhase
            import org.codehaus.groovy.control.SourceUnit
            import org.codehaus.groovy.transform.ASTTransformation
            import org.codehaus.groovy.transform.GroovyASTTransformation

            @GroovyASTTransformation(phase = CompilePhase.CONVERSION)
            class Recorder implements ASTTransformation {
                void visit(ASTNode[] nodes, SourceUnit source) { System.setProperty('$mark', source.name) }
            }
            """.stripIndent())
        compiler.compile()
        def services = Files.createDirectories(libs.resolve('META-INF/services'))
        Files.writeString(services.resolve('org.codehaus.groovy.transform.ASTTransformation'), 'lib.Recorder\n')

        server = new GroovyMcpServer(new McpServerConfig(root, [libs.toString()]))
        ready(server)
        try {
            // runsSource is about the source; the classpath's transformations run when it compiles
            def limits = new JsonSlurper().parseText(read('groovy://server/limits').contents[0].text) as Map
            assert limits.runsSource == false
            assert System.getProperty(mark) == null
            def result = tool('groovy_diagnostics', [text: 'class Plain { }\n'])
            assert result.isError == false
            assert System.getProperty(mark) == 'groovy-buffer:snippet'
        } finally {
            System.clearProperty(mark)
        }
    }

    private Map tool(String name, Map arguments) {
        call(server, name, arguments)
    }

    private static Map call(GroovyMcpServer target, String name, Map arguments) {
        def response = target.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 2, method: 'tools/call',
                params: [name: name, arguments: arguments]]))
        assert response
        assert !response.contains('\n')
        def parsed = json(response)
        assert parsed.result
        parsed.result as Map
    }

    private Map limits() {
        new JsonSlurper().parseText(read('groovy://server/limits').contents[0].text) as Map
    }

    private Map read(String uri) {
        def response = json(server.exchange(JsonOutput.toJson([jsonrpc: '2.0', id: 3, method: 'resources/read',
                params: [uri: uri]])))
        assert response.result
        response.result as Map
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
}
