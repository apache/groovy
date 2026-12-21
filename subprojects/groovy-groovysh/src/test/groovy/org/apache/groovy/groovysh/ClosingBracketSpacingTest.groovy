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
package org.apache.groovy.groovysh

import org.jline.reader.LineReader
import org.jline.terminal.Size
import org.jline.terminal.Terminal
import org.jline.terminal.impl.DumbTerminal
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

import java.nio.charset.StandardCharsets
import java.nio.file.Path

/**
 * Types closing brackets into the line reader that {@link Main} configures. Spaces the user
 * typed must survive, while a bracket on an auto-indented line must still be outdented.
 */
class ClosingBracketSpacingTest {

    private static final String CTRL_A = '\u0001'

    @TempDir
    Path tempHome

    private String oldHome
    private Terminal terminal

    @BeforeEach
    void setUp() {
        oldHome = System.getProperty('user.home')
        System.setProperty('user.home', tempHome.toString())
    }

    @AfterEach
    void tearDown() {
        if (oldHome != null) {
            System.setProperty('user.home', oldHome)
        }
        terminal?.close()
    }

    // GROOVY-12915
    @ParameterizedTest
    @ValueSource(strings = ['{ it * 2 }', '{ it * 2   }', '{ it * 2}', 'foo( x )', '[1, 2 ]', '"a }"'])
    void spacesBeforeAClosingBracketAreKept(String line) {
        assert type(line) == line
        assert type(line, 0) == line // the Windows setting
    }

    // GROOVY-12915
    @Test
    void spacesAreKeptOnALaterLine() {
        assert type('foo {\rbar( x )\r}') == 'foo {\n  bar( x )\n}'
    }

    // GROOVY-12915
    @Test
    void closingBracketOnAnIndentedLineIsOutdented() {
        assert type('foo {\r}') == 'foo {\n}'
        assert type('foo {\r}', 0) == 'foo {\n}'
    }

    // GROOVY-12915
    @Test
    void cursorStaysAfterABracketTypedAtTheStart() {
        // the opening bracket is added last so that the line parses
        assert type("abc$CTRL_A)x$CTRL_A(", 0) == '()xabc'
    }

    // GROOVY-12915
    @Test
    void indentationSettingIsRestored() {
        def reader = null
        type('{ it * 2 }', null) { reader = it }
        assert reader.getVariable(LineReader.INDENTATION) == 2
    }

    /** Returns the line read when {@code keys}, then Enter, are typed at the prompt. */
    private String type(String keys, Integer blink = null, Closure onReady = {}) {
        terminal?.close()
        terminal = new DumbTerminal(
            'groovysh-test', 'ansi',
            new ByteArrayInputStream((keys + '\r').getBytes(StandardCharsets.UTF_8)),
            new ByteArrayOutputStream(),
            StandardCharsets.UTF_8)
        terminal.size = new Size(80, 24)
        String line = null
        def options = GroovyshOptions.builder()
            .terminal(terminal)
            .onReaderReady { LineReader reader ->
                if (blink != null) reader.setVariable(LineReader.BLINK_MATCHING_PAREN, blink)
                onReady(reader)
                line = reader.readLine('> ')
            }
            .resultHandler { p, r -> }
            .build()
        assert Main.start(options, '-e', '1') == 0
        line
    }
}
