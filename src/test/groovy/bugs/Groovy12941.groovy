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

import org.codehaus.groovy.classgen.asm.AbstractBytecodeTestCase
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

import static groovy.test.GroovyAssert.assertScript

/**
 * Checks that {@code %} and {@code %=} on primitives use the remainder instructions
 * in statically compiled code, and that their results agree with dynamic code.
 */
final class Groovy12941 extends AbstractBytecodeTestCase {

    private String bytecodeOf(String signature, String body) {
        def text = compile(method: 'm', classNamePattern: 'C', """
            @groovy.transform.CompileStatic
            class C {
                static $signature { $body }
            }
        """).toString()
        text.substring(text.indexOf('--BEGIN--'), text.indexOf('--END--'))
    }

    private static void assertPrimitive(String bytecode, String instruction) {
        assert bytecode.contains(instruction)
        assert !bytecode.contains('NumberMath')
        assert !bytecode.contains('invokeMethod')
        assert !bytecode.contains('valueOf')
    }

    @ParameterizedTest
    @CsvSource([
        'int,    int,    int,    IREM',
        'int,    short,  byte,   IREM',
        'long,   long,   long,   LREM',
        'long,   int,    long,   LREM',
        'double, double, double, DREM',
        'double, double, int,    DREM',
        'float,  float,  float,  DREM'
    ])
    void testRemainder(String result, String left, String right, String instruction) {
        assertPrimitive(bytecodeOf("$result m($left a, $right b)", "($result) (a % b)"), instruction)
    }

    @ParameterizedTest
    @CsvSource(['int, IREM', 'long, LREM', 'double, DREM', 'float, DREM'])
    void testRemainderAssignToVariable(String type, String instruction) {
        assertPrimitive(bytecodeOf("$type m($type a, $type b)", 'a %= b; a'), instruction)
    }

    @ParameterizedTest
    @CsvSource([
        'int,    int,    IREM',
        'byte,   int,    IREM',
        'short,  short,  IREM',
        'long,   int,    LREM',
        'double, int,    DREM',
        'double, double, DREM',
        'float,  float,  FREM'
    ])
    void testRemainderAssignToArrayElement(String element, String right, String instruction) {
        assertPrimitive(bytecodeOf("void m($element[] a, $right b)", 'a[0] %= b'), instruction)
    }

    @Test
    void testRemainderInCondition() {
        assertPrimitive(bytecodeOf('boolean m(int a)', 'a % 2 == 0'), 'IREM')
    }

    // the result takes the sign of the left operand, as for BigInteger#remainder
    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testSignsAndEdgeCases(String mode) {
        assertScript """
            @groovy.transform.$mode
            void test() {
                for (int a : [7, -7, 0, Integer.MIN_VALUE, Integer.MAX_VALUE]) {
                    for (int b : [4, -4, 1, -1, Integer.MIN_VALUE, Integer.MAX_VALUE]) {
                        int expect = BigInteger.valueOf(a).remainder(BigInteger.valueOf(b)).intValue()
                        long x = a, y = b
                        double d = a, e = b
                        int[] array = [a] as int[]
                        array[0] %= b
                        assert a % b == expect
                        assert x % y == expect
                        assert (d % e).intValue() == expect
                        assert array[0] == expect
                    }
                }
                int one = 1, zero = 0
                double dOne = 1, dZero = 0
                assert Long.MIN_VALUE % -1L == 0L
                assert Double.isNaN(dOne % dZero)
                try {
                    one % zero
                    assert false
                } catch (ArithmeticException expected) {
                }
            }
            test()
        """
    }

    // the right operand must not be narrowed to the element type before the operation
    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testArrayElementWithOtherTypes(String mode) {
        assertScript """
            @groovy.transform.$mode
            void test() {
                int[] i = [7, 7, 7, 7] as int[]
                i[0] %= 2.5d
                i[1] %= 5000000000L
                i[2] %= 2.5
                i[3] %= Integer.valueOf(4)
                assert i as List == [2, 7, 2, 3]

                long[] l = [7L, 7L] as long[]
                l[0] %= 2.5d
                l[1] %= 4
                assert l as List == [2L, 3L]

                byte[] b = [100, 100] as byte[]
                b[0] %= 300
                b[1] %= 7
                assert b as List == [100, 2]

                float[] f = [7f, 16777216f] as float[]
                f[0] %= 0.1d
                f[1] %= 16777217
                assert f[0] == (float) (7d % 0.1d)
                assert f[1] == 16777216f
            }
            test()
        """
    }

    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testValueOfArrayElementAssignment(String mode) {
        assertScript """
            @groovy.transform.$mode
            void test() {
                double[] d = [7.5d] as double[]
                def x = (d[0] %= 4)
                assert x == 3.5d
                long[] l = [7000000000L] as long[]
                def y = (l[0] %= 3)
                assert y == 1L
                assert d[0] == 3.5d && l[0] == 1L
            }
            test()
        """
    }

    @Test
    void testReplacedRemainderMethodIsStillUsedByDynamicCode() {
        assertScript '''
            def rem(int a, int b) { a % b }
            def remAssign(int[] a, int b) { a[0] %= b; a[0] }

            assert rem(7, 4) == 3
            Integer.metaClass.remainder = { Integer that -> 42 }
            try {
                assert rem(7, 4) == 42
                assert remAssign([7] as int[], 4) == 42
            } finally {
                GroovySystem.metaClassRegistry.removeMetaClass(Integer)
            }
            assert rem(7, 4) == 3
        '''
    }
}
