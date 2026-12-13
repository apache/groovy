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
package org.codehaus.groovy.classgen.asm

import org.junit.jupiter.api.Test

/**
 * Checks that members generated for records, {@code @Immutable}, {@code @EqualsAndHashCode}
 * and {@code @NamedVariant} use plain JVM operations, rather than calls into the Groovy
 * runtime, where those give the same result.
 */
final class GeneratedMembersBytecodeTest extends AbstractBytecodeTestCase {

    /**
     * Returns the instructions of every method of the compiled class that has the name selected
     * by {@code compile}, overloads included.
     */
    private List<String> selected() {
        List<String> instructions = []
        boolean inside = false
        for (String insn in sequence.instructions) {
            if (insn == '--BEGIN--') inside = true
            else if (insn == '--END--') inside = false
            else if (inside) instructions << insn
        }
        assert !instructions.isEmpty()
        instructions
    }

    // GROOVY-12865
    @Test
    void testCachedHashCodeComparesThePrimitiveField() {
        compile method: 'hashCode', classNamePattern: 'C', '''
            import groovy.transform.CompileStatic
            import groovy.transform.Immutable

            @CompileStatic @Immutable
            class C { String a; int b }
        '''
        assert !selected().any { it.contains('compareEqual') }
        assert new InstructionSequence(instructions: selected()).hasStrictSequence(['GETFIELD C.$hash$code : I', 'IFNE'])
    }

    // GROOVY-12865
    @Test
    void testRecordGetAtMessageNeedsNoRuntime() {
        compile method: 'getAt', classNamePattern: 'R', '''
            import groovy.transform.CompileStatic

            @CompileStatic
            record R(String a, int b) { }
        '''
        assert !selected().any { it.contains('org/codehaus/groovy/') }
    }

    // GROOVY-12865
    @Test
    void testRecordToMapNeedsNoRuntime() {
        compile method: 'toMap', classNamePattern: 'R', '''
            import groovy.transform.CompileStatic

            @CompileStatic
            record R(String a, int b) { }
        '''
        assert !selected().any { it.contains('org/codehaus/groovy/') }
    }

    // GROOVY-12865
    @Test
    void testNamedArgumentChecksThrowWithoutTheRuntime() {
        compile method: 'm', classNamePattern: 'C', '''
            import groovy.transform.CompileStatic
            import groovy.transform.NamedVariant

            @CompileStatic
            class C {
                @NamedVariant
                static String m(String a, int b = 2) { a }
            }
        '''
        assert !selected().any { it.contains('createAssertError') }
        assert selected().any { it.contains('NEW java/lang/AssertionError') }
        // the keys in the message are formatted the Groovy way
        assert selected().any { it.contains('StringGroovyMethods.plus') }
    }

    // GROOVY-12865
    @Test
    void testNamedArgumentChecksWithPOJO() {
        compile method: 'm', classNamePattern: 'C', '''
            import groovy.transform.CompileStatic
            import groovy.transform.NamedVariant
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            class C {
                @NamedVariant
                static String m(String a, int b = 2) { a }
            }
        '''
        assert !selected().any { it.contains('createAssertError') || it.contains('StringGroovyMethods') }
    }
}
