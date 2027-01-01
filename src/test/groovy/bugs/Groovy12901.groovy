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
package bugs

import org.codehaus.groovy.ast.MethodNode
import org.codehaus.groovy.transform.stc.GroovyTypeCheckingExtensionSupport
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

final class Groovy12901 {

    private static final ThreadLocal<List<String>> EVENTS = ThreadLocal.withInitial { [] }

    /** Records the events of a method and of the calls in its body. */
    static class Events extends GroovyTypeCheckingExtensionSupport.TypeCheckingDSL {
        @Override
        Object run() {
            beforeVisitMethod { MethodNode mn -> EVENTS.get() << ('before ' + mn.name); false }
            afterMethodCall { call -> EVENTS.get() << ('call ' + call.methodAsString) }
            afterVisitMethod { MethodNode mn -> EVENTS.get() << ('after ' + mn.name) }
        }
    }

    private static final String EXT = "extensions='" + Events.name + "'"

    private static List<String> compile(String source) {
        EVENTS.get().clear()
        new GroovyClassLoader(Groovy12901.classLoader).parseClass('import groovy.transform.*\n' + source)
        EVENTS.get().toList()
    }

    @ParameterizedTest
    @CsvSource([
        "'',             CompileStatic",
        "'',             TypeChecked",
        '@CompileStatic, CompileStatic',
        '@TypeChecked,   TypeChecked',
        '@CompileStatic, TypeChecked'
        // '@TypeChecked, CompileStatic' delivers no events at all: GROOVY-12808
    ])
    void testExtensionOfMethod(String onClass, String onMethod) {
        assert compile("""
            $onClass
            class C {
                int before(String s) { s.length() }
                @$onMethod($EXT)
                int m(String s) { s.length() }
                int after(String s) { s.length() }
            }
        """) == ['before m', 'call length', 'after m']
    }

    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'TypeChecked'])
    void testSameExtensionOfClassAndMethod(String type) {
        assert compile("""
            @$type($EXT)
            class C {
                @$type($EXT)
                int m(String s) { s.length() }
                int n(String s) { s.length() }
            }
        """) == ['before m', 'call length', 'after m', 'before n', 'call length', 'after n']
    }

    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'TypeChecked'])
    void testMethodVisitedEarlyToInferItsReturnType(String type) {
        def events = compile("""
            @$type
            class C {
                def caller() { m('x') }
                @$type($EXT)
                def m(String s) { s.length() }
            }
        """)
        assert events.count('before m') == 1
        assert events.count('call length') == 1
        assert events.count('after m') == 1
        assert events.size() == 3
    }
}
