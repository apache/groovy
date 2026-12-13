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
package org.codehaus.groovy.tools.stubgenerator

import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.Phases
import org.codehaus.groovy.syntax.RuntimeParserException
import org.codehaus.groovy.tools.javac.JavaStubGenerator
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

/**
 * Stub generation runs a Verifier over the live ClassNode; whatever it changes
 * there must be undone, whether the stub is written or the Verifier fails.
 */
final class Groovy12852pt2 {

    private static final String SOURCE = '''
        class C {
            { println 'init' }
            @groovy.transform.Generated
            C() {}
            C(int n = 1) {}
            def m() {}
        }
    '''

    @Test
    void testClassNodeRestoredAfterStub() {
        ClassNode cn = classNode(SOURCE)
        Map<String, List> before = snapshot(cn)

        String stub = new JavaStubGenerator(null).with {
            generateClass(cn); javaStubCompilationUnitSet[0].getCharContent(true)
        }

        assert stub.contains('groovy.lang.GroovyObject')
        assert stub.count('C() {') == 1
        assert snapshot(cn) == before
    }

    @Test
    void testClassNodeRestoredAfterFailedStub() {
        ClassNode cn = classNode(SOURCE.replace('def m() {}', 'def m() {}\ndef m() {}'))
        Map<String, List> before = snapshot(cn)

        def err = shouldFail(RuntimeParserException) {
            new JavaStubGenerator(null).generateClass(cn)
        }

        assert err.message.contains('duplicates another method of the same signature')
        assert snapshot(cn) == before
    }

    private static ClassNode classNode(String source) {
        def unit = new CompilationUnit()
        unit.addSource('C.groovy', source)
        unit.compile(Phases.CONVERSION)
        unit.AST.classes.find { it.name == 'C' }
    }

    private static Map<String, List> snapshot(ClassNode cn) {
        [
            interfaces  : cn.interfaces.toList(),
            fields      : cn.fields.toList(),
            methods     : cn.methods.toList(),
            constructors: cn.declaredConstructors.toList(),
            initializers: cn.objectInitializerStatements.toList()
        ]
    }
}
