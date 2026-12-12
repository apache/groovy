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
package org.codehaus.groovy.classgen.asm.sc

import org.codehaus.groovy.classgen.asm.AbstractBytecodeTestCase
import org.codehaus.groovy.runtime.typehandling.GroovyCastException
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

/**
 * Under static compilation, a Groovy cast tests for {@code null} and an instance of the target inline (a
 * {@code checkcast}), and only converts other values through the {@code cast} call site, with the same results.
 *
 * @see <a href="https://issues.apache.org/jira/browse/GROOVY-12876">GROOVY-12876</a>
 */
final class StaticCastInstanceCheckTest extends AbstractBytecodeTestCase {

    @Test
    void testCastToClassChecksTheInstanceFirst() {
        def bytecode = compile(method: 'm', '''
            @groovy.transform.CompileStatic
            int m(List<String> xs) {
                ((ArrayList<String>) xs).size()
            }
        ''')
        assert bytecode.hasSequence([
            'DUP',
            'IFNULL',
            'DUP',
            'INSTANCEOF java/util/ArrayList',
            'IFEQ',
            'CHECKCAST java/util/ArrayList',
            'GOTO',
            'INVOKEDYNAMIC cast(Ljava/util/List;)Ljava/util/ArrayList;'
        ])
    }

    @Test
    void testDynamicCodeKeepsTheCallSite() {
        def bytecode = compile(method: 'm', '''
            int m(List<String> xs) {
                ((ArrayList<String>) xs).size()
            }
        ''')
        assert bytecode.hasSequence(['INVOKEDYNAMIC cast(Ljava/util/List;)Ljava/util/ArrayList;'])
        assert !bytecode.hasSequence(['INSTANCEOF java/util/ArrayList'])
    }

    @Test
    void testBooleanTargetKeepsTheCallSite() {
        def bytecode = compile(method: 'm', '''
            @groovy.transform.CompileStatic
            Boolean m(Object o) {
                (Boolean) o
            }
        ''')
        assert !bytecode.hasSequence(['INSTANCEOF java/lang/Boolean'])
    }

    @Test
    void testInstancesAndNullPassThrough() {
        assertScript '''
            @groovy.transform.CompileStatic
            def test() {
                List<String> xs = new ArrayList<>(['a', 'b'])
                ArrayList<String> same = (ArrayList<String>) xs
                assert same.is(xs)
                List<String> none = null
                assert ((ArrayList<String>) none) == null
                Object array = new String[] {'x'}
                assert ((String[]) array).is(array)
                Number n = Integer.valueOf(7)
                assert ((Integer) n).is(n)
            }
            test()
        '''
    }

    @Test
    void testOtherValuesAreStillConverted() {
        assertScript '''
            interface Answer { int get() }

            @groovy.transform.CompileStatic
            class C {
                static Object hide(Object x) { x }   // hides the value's type from flow typing

                static void test() {
                    Number big = 5L
                    assert ((Integer) big) == 5                                   // a number converted
                    assert ((java.awt.Point) hide([3, 4])) == new java.awt.Point(3, 4)   // a constructor called
                    assert ((Answer) hide({ -> 42 })).get() == 42                  // a closure coerced to a SAM type
                    assert ((String) hide("a${1}")) == 'a1'                         // a GString to a String
                    assert ((Integer[]) hide([1, 2])) == [1, 2] as Integer[]        // a list to an array
                    assert ((Boolean) hide('x')) == true                           // Groovy truth
                    List<String> fixed = Collections.unmodifiableList(['a'])
                    ArrayList<String> copy = (ArrayList<String>) fixed            // a collection copied
                    assert copy == ['a'] && !copy.is(fixed)
                }
            }
            C.test()
        '''
    }

    @Test
    void testAValueThatCannotBeConvertedFailsAsBefore() {
        shouldFail GroovyCastException, '''
            @groovy.transform.CompileStatic
            class C {
                static Object hide(Object x) { x }

                static void test() {
                    ((Date) hide('not a date')).time
                }
            }
            C.test()
        '''
    }
}
