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
package org.codehaus.groovy.transform

import org.codehaus.groovy.classgen.asm.AbstractBytecodeTestCase
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

/**
 * Tests for the {@link groovy.transform.FloatMath} annotation.
 */
final class FloatMathTransformTest extends AbstractBytecodeTestCase {

    private static final List<String> DOUBLE_INSTRUCTIONS =
        ['F2D', 'I2D', 'L2D', 'D2F', 'DADD', 'DSUB', 'DMUL', 'DDIV', 'DREM', 'DCMPL', 'DCMPG']

    private String bytecodeOf(String signature, String body, String annotations = '@CompileStatic @FloatMath') {
        def text = compile(method: 'm', classNamePattern: 'C', """
            import groovy.transform.*
            class C {
                $annotations
                static $signature { $body }
            }
        """).toString()
        text.substring(text.indexOf('--BEGIN--'), text.indexOf('--END--'))
    }

    private static void assertFloatOnly(String bytecode, String... instructions) {
        instructions.each { assert bytecode.contains(it) }
        DOUBLE_INSTRUCTIONS.each { assert !bytecode.contains(it) : bytecode }
        ['NumberMath', 'invokeMethod', 'valueOf'].each { assert !bytecode.contains(it) : bytecode }
    }

    @ParameterizedTest
    @CsvSource(['+, FADD', '-, FSUB', '*, FMUL', '/, FDIV', '%, FREM'])
    void testArithmeticInstructions(String operator, String instruction) {
        assertFloatOnly(bytecodeOf('float m(float a, float b)', "a $operator b"), instruction)
        assertFloatOnly(bytecodeOf('float m(float a, int b)', "a $operator b"), 'I2F', instruction)
        assertFloatOnly(bytecodeOf('float m(long a, float b)', "a $operator b"), 'L2F', instruction)
        assertFloatOnly(bytecodeOf('float m(float a, float b)', "a $operator= b; a"), instruction)
        assertFloatOnly(bytecodeOf('void m(float[] a, float b)', "a[0] $operator= b"), instruction)
        assertFloatOnly(bytecodeOf('void m(float[] a, int b)', "a[0] $operator= b"), 'I2F', instruction)
    }

    @ParameterizedTest
    @ValueSource(strings = ['<', '<=', '>', '>=', '==', '!='])
    void testComparisonInstructions(String operator) {
        assertFloatOnly(bytecodeOf('boolean m(float a, float b)', "a $operator b"), 'FCMP')
        assertFloatOnly(bytecodeOf('int m(float a, int b)', "if (a $operator b) return 1; return 2"), 'I2F', 'FCMP')
    }

    @Test
    void testTypeOfStaticMethodCallIsKnown() {
        assertFloatOnly(bytecodeOf('float m(float x, float y)', 'Math.max(0f, 1 - Math.abs(x - y) / 2)'), 'FSUB', 'FDIV')
    }

    @Test
    void testWithoutAnnotation() {
        def bytecode = bytecodeOf('float m(float a, float b)', 'a + b', '@CompileStatic')
        assert bytecode.contains('DADD')
        assert !bytecode.contains('FADD')
    }

    @Test
    void testTypesAndValues() {
        assertScript '''
            import groovy.transform.*

            @CompileStatic @FloatMath
            class C {
                static String s(float f) { 'float' }
                static String s(double d) { 'double' }
                String i(float f) { 'float' }
                String i(double d) { 'double' }

                void test() {
                    float a = 0.1f, b = 1.6f, c = 0.3f
                    double d = 2
                    def sum = a + b, quotient = a / b, remainder = b % c, chain = a * b + c
                    for (x in [sum, quotient, remainder, chain, a + b, a * 2, 2L - a]) {
                        assert x instanceof Float
                    }
                    assert chain == 0.46000004f
                    assert s(a + b) == 'float' && i(a + b) == 'float'
                    assert s(a / b) == 'float' && i(a / b) == 'float'

                    for (x in [a + d, d / a, a * 2.5d]) {
                        assert x instanceof Double
                    }
                    assert s(a + d) == 'double'

                    float[] array = [1.5f]
                    def value = (array[0] += 2)
                    assert value.getClass() == Float && value == 3.5f && array[0] == 3.5f
                    array[0] /= 2
                    assert array[0] == 1.75f

                    float n = Float.NaN, zero = 0f
                    assert !(n < a) && !(n > a) && !(n == n) && n != n
                    assert zero == -0.0f
                    assert 16777217 == 16777216f // as in Java
                }
            }
            new C().test()
        '''
    }

    @ParameterizedTest
    @ValueSource(strings = ['field', 'this.field', 'property', 'this.property', 'new C().property', 'C.sfield'])
    void testCompoundAssignmentOfMembers(String target) {
        assertScript """
            import groovy.transform.*

            @CompileStatic @FloatMath
            class C {
                private float field = 0.1f
                static float sfield = 0.1f
                float property = 0.1f

                void test() {
                    def value = ($target += 1.6f * 0.3f)
                    assert value.getClass() == Float
                    assert value == (float) (0.1f + (float) (1.6f * 0.3f))
                    $target /= 2
                }
            }
            new C().test()
        """
    }

    // closures, lambdas, initializers and inner classes are part of the annotated code
    @ParameterizedTest
    @CsvSource(['@FloatMath,', ', @FloatMath'])
    void testScope(String onClass, String onMethod) {
        assertScript """
            import groovy.transform.*
            import java.util.function.*

            @CompileStatic ${onClass ?: ''}
            class C {
                static final float EXPECTED = 0.46000004f

                ${onMethod ?: ''}
                static void test(float a, float b, float c) {
                    def closure = { a * b + c }
                    def nested = { -> { -> a * b + c }.call() }
                    Supplier<Float> lambda = () -> a * b + c
                    def inner = new Object() {
                        float m() { a * b + c }
                    }
                    assert closure() == EXPECTED
                    assert nested() == EXPECTED
                    assert lambda.get() == EXPECTED
                    assert inner.m() == EXPECTED
                }
            }
            C.test(0.1f, 1.6f, 0.3f)
        """
    }

    @Test
    void testInitializersOfAnnotatedClass() {
        assertScript '''
            import groovy.transform.*

            @CompileStatic @FloatMath
            class C {
                static float a = 0.1f, b = 1.6f, c = 0.3f
                def field = a * b + c
                static sfield = a * b + c
                def block
                { block = a * b + c }
                def constructor
                C() { constructor = a * b + c }
                static class Nested { def field = a * b + c }
            }
            new C().with {
                assert [field, sfield, block, constructor, new C.Nested().field].every { it == 0.46000004f }
            }
        '''
    }

    @Test
    void testOtherMethodsAreUnaffected() {
        assertScript '''
            import groovy.transform.*

            @CompileStatic
            class C {
                @FloatMath
                static float java(float a, float b, float c) { a * b + c }
                static float groovy(float a, float b, float c) { a * b + c }
            }
            assert C.java(0.1f, 1.6f, 0.3f) == 0.46000004f
            assert C.groovy(0.1f, 1.6f, 0.3f) == 0.46f

            @FloatMath
            class D {
                @CompileStatic
                static float java(float a, float b, float c) { a * b + c }
                static float groovy(float a, float b, float c) { a * b + c }
                @TypeChecked
                static checked(float a, float b) { a / b }
            }
            assert D.java(0.1f, 1.6f, 0.3f) == 0.46000004f
            assert D.groovy(0.1f, 1.6f, 0.3f) == 0.46f
            assert D.checked(1f, 2f) instanceof Double
        '''
    }

    @ParameterizedTest
    @ValueSource(strings = ['', '@TypeChecked', '@CompileDynamic'])
    void testRequiresStaticCompilation(String mode) {
        def err = shouldFail """
            import groovy.transform.*
            class C {
                $mode @FloatMath
                static float m(float a, float b) { (float) (a + b) }
            }
        """
        assert err.message.contains('@FloatMath requires static compilation')
        err = shouldFail """
            import groovy.transform.*
            $mode @FloatMath
            class C {
                static float m(float a, float b) { (float) (a + b) }
            }
        """
        assert err.message.contains('@FloatMath requires static compilation')
    }

    @Test
    void testSameResultsAsJava() {
        assertScript '''
            import groovy.transform.*
            import org.apache.groovy.util.JavaShell

            @CompileStatic @FloatMath
            class C {
                static float m(float a, float b, float c, int i) {
                    float r = (a * b + c) / (a - i) - b % c
                    r += a * i
                    r *= 1.1f
                    if (r > a && i <= b) r -= c / 3
                    r
                }
            }
            def j = new JavaShell().compile('J', """
                public class J {
                    public static float m(float a, float b, float c, int i) {
                        float r = (a * b + c) / (a - i) - b % c;
                        r += a * i;
                        r *= 1.1f;
                        if (r > a && i <= b) r -= c / 3;
                        return r;
                    }
                }
            """)
            def random = new Random(42)
            1000.times {
                float a = random.nextFloat() * 100, b = random.nextFloat() * 1000, c = random.nextFloat()
                int i = random.nextInt()
                assert Float.floatToIntBits(C.m(a, b, c, i)) == Float.floatToIntBits(j.m(a, b, c, i))
            }
        '''
    }
}
