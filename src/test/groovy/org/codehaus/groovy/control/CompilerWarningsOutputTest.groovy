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
package org.codehaus.groovy.control

import org.codehaus.groovy.control.messages.WarningMessage
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

/**
 * {@code groovy.warnings.output} ({@link CompilerConfiguration#getWarningsOutput()}) prints the warnings
 * a compilation collects, for build tools that don't show them: each once, in the configured error
 * format, after each compile.
 */
final class CompilerWarningsOutputTest {

    @AfterEach
    void clearProperty() {
        System.clearProperty(CompilerConfiguration.WARNINGS_OUTPUT)
    }

    /**
     * Compiles a class with a warning added by a phase operation, and returns what the stream got.
     * The configuration is made after the property is set, as a build tool's would be.
     */
    private static String compile(Map options = [:], String stream) {
        if (options.property != null) System.setProperty(CompilerConfiguration.WARNINGS_OUTPUT, (String) options.property)
        def config = new CompilerConfiguration()
        if (options.configure) ((Closure) options.configure)(config)
        def captured = new ByteArrayOutputStream()
        def print = new PrintStream(captured, true)
        PrintStream err = System.err, out = System.out
        try {
            if (stream == 'stderr') System.err = print else System.out = print
            def unit = new CompilationUnit(config)
            // failing: a type error, found by static type checking after the warning's phase
            unit.addSource('W.groovy', options.fail ? '@groovy.transform.CompileStatic class W { def m() { int x = "a" } }' : 'class W { def m() { 1 } }')
            unit.addPhaseOperation({ SourceUnit source ->
                source.addWarning(WarningMessage.LIKELY_ERRORS, 'a suspicious thing', source.AST.classes[0])
            } as CompilationUnit.ISourceUnitOperation, Phases.SEMANTIC_ANALYSIS)
            try {
                ((List<Integer>) (options.phases ?: [Phases.CLASS_GENERATION])).each { unit.compile(it) }
            } catch (CompilationFailedException ignored) {
            }
        } finally {
            System.err = err
            System.out = out
        }
        captured.toString()
    }

    @Test
    void printsWarningsToStderr() {
        String printed = compile('stderr', property: 'stderr')
        assert printed.contains('a suspicious thing')
        assert printed.contains('1 warning')
    }

    @Test
    void printsWarningsToStdout() {
        assert compile('stdout', property: 'STDOUT').contains('a suspicious thing')
    }

    @Test
    void canBeSetOnTheConfiguration() {
        assert compile('stdout', configure: { CompilerConfiguration c -> c.warningsOutput = 'stdout' }).contains('a suspicious thing')
        assert compile('stderr', property: 'stderr', configure: { CompilerConfiguration c -> c.warningsOutput = 'false' }) == ''
    }

    @Test
    void usesTheConfiguredErrorFormat() {
        String printed = compile('stderr', property: 'stderr', configure: { CompilerConfiguration c -> c.errorFormat = ErrorFormat.SHORT })
        assert printed.readLines().any { it ==~ /W\.groovy:1:1: warning: a suspicious thing/ }
    }

    @Test
    void printsEachWarningOnceWhenCompiledAPhaseAtATime() {
        String printed = compile('stderr', property: 'stderr', phases: [Phases.CONVERSION, Phases.SEMANTIC_ANALYSIS, Phases.CLASS_GENERATION])
        assert printed.count('a suspicious thing') == 1
    }

    @Test
    void printsWarningsWhenCompilationFails() {
        assert compile('stderr', property: 'stderr', fail: true).contains('a suspicious thing')
    }

    @Test
    void printsNothingOtherwise() {
        assert compile('stderr') == ''
        assert compile('stderr', property: 'false') == ''
        assert compile('stdout', property: 'stdlog') == ''
    }

    @Test
    void keepsStderrStdoutAndFalseApartFromUnset() {
        def config = new CompilerConfiguration()
        assert config.warningsOutput == null
        config.warningsOutput = 'StdErr'
        assert config.warningsOutput == 'stderr'
        config.warningsOutput = 'off'
        assert config.warningsOutput == 'false'
        config.warningsOutput = null
        assert config.warningsOutput == null
        assert new CompilerConfiguration(new CompilerConfiguration(warningsOutput: 'stdout')).warningsOutput == 'stdout'
        def props = new Properties()
        props.setProperty(CompilerConfiguration.WARNINGS_OUTPUT, 'stdout')
        assert new CompilerConfiguration(props).warningsOutput == 'stdout'
        shouldFail(UnsupportedOperationException) { CompilerConfiguration.DEFAULT.warningsOutput = 'stderr' }
    }
}
