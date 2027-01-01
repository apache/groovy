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
package typing

import groovy.transform.CompileStatic
import groovy.transform.TypeChecked
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.customizers.ASTTransformationCustomizer
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

/**
 * Runs each example dynamically, type checked and statically compiled.
 */
final class CompilationModesTest {

    private static Object dynamic(String source) {
        new GroovyShell().evaluate(source)
    }

    private static Object typeChecked(String source) {
        evaluate(source, TypeChecked)
    }

    private static Object compiledStatically(String source) {
        evaluate(source, CompileStatic)
    }

    private static Object evaluate(String source, Class annotation) {
        def config = new CompilerConfiguration()
        config.addCompilationCustomizers(new ASTTransformationCustomizer(annotation))
        new GroovyShell(config).evaluate(source)
    }

    @Test
    void testMethodSelection() {
        def source = '''
            // tag::method_selection[]
            class Describer {
                String describe(Object o) { 'an object' }
                String describe(String s) { 'a string' }
                String of(Object o) { describe(o) }                     // <1>
            }
            new Describer().of('Groovy')                                // <2>
            // end::method_selection[]
        '''
        assert dynamic(source) == 'a string'
        assert typeChecked(source) == 'a string'
        assert compiledStatically(source) == 'an object'
    }

    @Test
    void testAmbiguousAtRuntime() {
        def source = '''
            // tag::ambiguous_at_runtime[]
            interface Named {}
            interface Aged {}
            class Person implements Named, Aged {}
            class Registry {
                String add(Named n) { 'named' }
                String add(Aged a) { 'aged' }
                String register(Named n) { add(n) }                     // <1>
            }
            new Registry().register(new Person())                       // <2>
            // end::ambiguous_at_runtime[]
        '''
        assert compiledStatically(source) == 'named'
        def e = shouldFail(GroovyRuntimeException) { typeChecked(source) }
        assert e.message.contains('Ambiguous method overloading')
        e = shouldFail(GroovyRuntimeException) { dynamic(source) }
        assert e.message.contains('Ambiguous method overloading')
    }

    @Test
    void testExtensionMethodOrMethodOfRuntimeClass() {
        def source = '''
            // tag::extension_method[]
            class Deck extends ArrayList<String> {
                String first() { 'the top card' }
            }
            class Viewer {
                String show(List<String> items) { items.first() }       // <1>
            }
            def deck = new Deck()
            deck.addAll(['ace', 'king'])
            new Viewer().show(deck)
            // end::extension_method[]
        '''
        assert dynamic(source) == 'the top card'
        assert typeChecked(source) == 'the top card'
        assert compiledStatically(source) == 'ace'
    }

    @Test
    void testNameInClosure() {
        def source = '''
            // tag::name_in_closure[]
            class Report {
                String title() { 'report' }
                String render(Object section) { section.with { title() } } // <1>
            }
            class Section {
                String title() { 'section' }
            }
            new Report().render(new Section())
            // end::name_in_closure[]
        '''
        assert dynamic(source) == 'section'
        assert typeChecked(source) == 'section'
        assert compiledStatically(source) == 'report'
    }

    @Test
    void testCast() {
        def source = '''
            // tag::cast[]
            class Account {
                private String label() { 'account' }                    // <1>
                static class Savings extends Account {
                    String label() { 'savings' }
                    String labelOf(Savings other) { ((Account) other).label() }     // <2>
                }
            }
            new Account.Savings().labelOf(new Account.Savings())
            // end::cast[]
        '''
        assert dynamic(source) == 'savings'
        assert typeChecked(source) == 'savings'
        assert compiledStatically(source) == 'account'
    }

    @Test
    void testNullReceiver() {
        def source = '''
            // tag::null_receiver[]
            class Labeller {
                String label(String s) { s.toString() }                 // <1>
            }
            new Labeller().label(null)
            // end::null_receiver[]
        '''
        assert dynamic(source) == 'null'
        assert typeChecked(source) == 'null'
        shouldFail(NullPointerException) { compiledStatically(source) }
    }
}
