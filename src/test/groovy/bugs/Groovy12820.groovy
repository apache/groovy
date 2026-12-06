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

import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

/**
 * An operator's receiver is its operand, never an implicit this, so static type checking does not
 * resolve an operator on an instance of an inner class against a method of an outer class, as it
 * does not resolve a property of an explicit receiver against an outer property (GROOVY-12820).
 */
final class Groovy12820 {

    private static final String BOX = '''
        MODE
        class Box {
            String id
            Box(String id) { this.id = id }
            String getAt(int i) { 'g' + id + i }
            void putAt(int i, String v) { id = 'put(' + v + ')' }
            String plus(String s) { 'p' + id + s }
            void plusAssign(String s) { id = 'pa(' + s + ')' }
            String leftShift(String s) { 'l' + id + s }
            String negative() { 'n' + id }
            String bitwiseNegate() { 'b' + id }
            String next() { 'x' + id }
            boolean isCase(Object o) { true }
            int compareTo(String s) { 0 }
            class In {
                MEMBER
            }
            In inner() { new In() }
        }
    '''

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testOperatorOnInstanceOfInnerClass(String mode) {
        [
            'def m(In other) { other[2] }'              : 'Box$In#getAt(int)',
            'def m(In other) { other?[2] }'             : 'Box$In#getAt(int)',
            'def m() { this[2] }'                       : 'Box$In#getAt(int)',
            'def m(In other) { other[2] += "w" }'       : 'Box$In#getAt(int)',
            'def m(In other) { other[2]++ }'            : 'Box$In#getAt(int)',
            'def m(In other) { other[2] ?= "e" }'       : 'Box$In#getAt(int)',
            'def m(In other) { other[2] = "v" }'        : 'Box$In#getAt(int)',
            'String getAt(int i) { "in" }; def m(In other) { other[2] = "v" }': 'Box$In#putAt(int, java.lang.String)',
            'class Deep { def m(Deep other) { other[2] } }'                  : 'Box$In$Deep#getAt(int)',
            'def m() { def c = { -> new Object() { def n() { this[2] } } } }': 'Box$In$1#getAt(int)',
            'def m(In other) { other + "s" }'           : 'Box$In#plus(java.lang.String)',
            'def m(In other) { other += "s" }'          : 'Box$In#plus(java.lang.String)',
            'def m(In other) { other << "s" }'          : 'Box$In#leftShift(java.lang.String)',
            'def m(In other) { other <=> "s" }'         : 'Box$In#compareTo(java.lang.String)',
            'def m(In other) { -other }'                : 'Box$In#negative()',
            'def m(In other) { ~other }'                : 'Box$In#bitwiseNegate()',
            'def m(In other) { def x = other; x++ }'    : 'Box$In#next()',
            'def m(In other) { def x = other; ++x }'    : 'Box$In#next()',
        ].each { member, method ->
            def err = shouldFail BOX.replace('MODE', mode).replace('MEMBER', member) + "new Box('A')"
            assert err.message.contains("Cannot find matching method $method")
        }

        def err = shouldFail """
            $mode
            class Box {
                static String getAt(int i) { 'g' + i }
                static class Nested {
                    def m(Nested other) { other[2] }
                }
            }
            new Box.Nested()
        """
        assert err.message.contains('Cannot find matching method Box$Nested#getAt(int)')

        err = shouldFail """
            class Box {
                static String plus(String s) { 'box' + s }
                $mode
                static class In {
                    def m() { def x = new In1(); def c = { -> x + 's' }; x = new In2(); c() }
                }
                static class In1 extends In { String plus(String s) { '1' + s } }
                static class In2 extends In { String plus(String s) { '2' + s } }
            }
            new Box.In()
        """
        assert err.message.contains('the method plus(java.lang.String) does not exist in the lowest upper bound of those types: Box$In')
    }

    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testOuterMethodThroughImplicitThisOrOuterReceiver(String mode) {
        assertScript BOX.replace('MODE', mode).replace('MEMBER', '''
            def implicitThis() { getAt(2) }
            def outerThis() { Box.this[2] }
            def contains(In other) { 's' in other }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().implicitThis() == 'gA2'
            assert a.inner().outerThis() == 'gA2'
            assert !a.inner().contains(b.inner()) // Object#isCase, not Box#isCase
        '''
    }

    @Test
    void testDynamicOperatorOnInstanceOfInnerClass() {
        assertScript BOX.replace('MODE', '').replace('MEMBER', '''
            def read(In other) { other[2] }
            def append(In other) { other + 's' }
            void compound(In other) { other[2] += 'w' }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().read(b.inner()) == 'gB2'
            assert a.inner().append(b.inner()) == 'pBs'
            a.inner().compound(b.inner())
            assert b.id == 'put(gB2w)'
            assert a.id == 'A'
        '''
    }
}
