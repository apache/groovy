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
 * Checks that the type checker infers {@code double} for arithmetic on {@code float}
 * operands, which is what statically and dynamically compiled code produce.
 */
final class Groovy12939 {

    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testTypeAndValue(String mode) {
        assertScript """
            @groovy.transform.$mode
            void test() {
                float a = 1.1f, b = 2.2f, c = 3.3f
                int i = 2
                def sum = a + b, difference = a - b, product = a * b, quotient = a / b
                def chain = a * b + c, mixed = a * i
                var inferred = a + b
                for (x in [sum, difference, product, quotient, chain, mixed, inferred, a + b]) {
                    assert x instanceof Double
                }
                assert sum == 1.1f.doubleValue() + 2.2f.doubleValue()
                assert chain == 1.1f.doubleValue() * 2.2f.doubleValue() + 3.3f.doubleValue()
            }
            test()
        """
    }

    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testWrapperOperands(String mode) {
        assertScript """
            @groovy.transform.$mode
            void test() {
                Float a = 1.1f
                float b = 2.2f
                def one = a + a, two = a + b, three = b * a
                for (x in [one, two, three]) {
                    assert x instanceof Double
                }
                assert two == 1.1f.doubleValue() + 2.2f.doubleValue()
            }
            test()
        """
    }

    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testOverloadSelection(String mode) {
        assertScript """
            @groovy.transform.$mode
            class C {
                static String s(float f) { 'float' }
                static String s(double d) { 'double' }
                String i(float f) { 'float' }
                String i(double d) { 'double' }
                String n
                C() {}
                C(float f) { n = 'float' }
                C(double d) { n = 'double' }

                void test() {
                    float a = 1.1f, b = 2.2f
                    assert s(a) == 'float' && i(a) == 'float' && new C(a).n == 'float'
                    assert s(a + b) == 'double' && i(a + b) == 'double' && new C(a + b).n == 'double'
                    assert s(a * 2) == 'double' && i(a * 2) == 'double'
                    assert s(a / b) == 'double' && i(a / b) == 'double'
                }
            }
            new C().test()
        """
    }

    // the result of float arithmetic is narrowed for a float, like any value in dynamic code
    @ParameterizedTest
    @ValueSource(strings = ['CompileStatic', 'CompileDynamic'])
    void testAssignToFloat(String mode) {
        assertScript """
            @groovy.transform.$mode
            class C {
                float field
                float property
                float initialized = 1.5f + 2.5f
                static float ret(float a, float b) { a * b + a }
                static float div(float a, float b) { return a / b }
                static float cond(boolean f, float a, float b) { f ? a + b : a }

                void test() {
                    float a = 1.5f, b = 2.5f
                    int i = 2
                    long l = 3L
                    float sum = a + b
                    float quotient = a / b
                    float chain = (a - b) * i / l + 1
                    float negated = -(a + b)
                    Float wrapper = a + b
                    float[] array = [a + b, a]
                    array[1] = a * b
                    field = a + b
                    this.property = a * 2
                    assert sum == 4f && quotient == 0.6f && negated == -4f && wrapper == 4f
                    assert chain == (float) ((1.5d - 2.5d) * 2 / 3 + 1)
                    assert array[0] == 4f && array[1] == 3.75f
                    assert field == 4f && property == 3f && initialized == 4f
                    assert ret(a, b) == 5.25f && div(a, b) == 0.6f
                    assert cond(true, a, b) == 4f && cond(false, a, b) == 1.5f
                    a += b
                    assert a == 4f
                    a -= 1
                    a *= b
                    assert a == 7.5f
                    a /= b
                    assert a == 3f
                }
            }
            new C().test()
        """
    }

    @Test
    void testMethodWithFloatParameterOnly() {
        assertScript '''
            @groovy.transform.CompileStatic
            class C {
                float v
                C(float v) { this.v = v }
                static float s(float f, int i) { f }
                float i(float f) { f }

                static void test() {
                    float a = 1.1f, b = 2.2f
                    float sum = a + b
                    assert s(a + b, 1) == sum
                    assert new C(a + b).v == sum
                    assert new C(a).i(a + b) == sum
                    assert new C(a).with { i(a + b) } == sum
                }
            }
            C.test()
        '''
    }

    @Test
    void testVariadicFloatParameter() {
        assertScript '''
            @groovy.transform.CompileStatic
            class C {
                static float s(float... values) { values[0] }
                float i(int n, float... values) { values[n] }

                static void test() {
                    float a = 1.1f, b = 2.2f
                    float sum = a + b
                    assert s(a + b) == sum
                    assert s(a + b, a) == sum
                    assert new C().i(0, a + b) == sum
                    assert new C().i(1, a, a + b) == sum
                    assert new C().i(2, a, b, a + b) == sum
                }
            }
            C.test()
        '''
    }

    @Test
    void testClosureReturnForFloat() {
        assertScript '''
            interface FloatOp { float apply(float x) }

            @groovy.transform.CompileStatic
            void test() {
                FloatOp one = { float x -> x * 2f + 1f }
                FloatOp two = (float x) -> x / 2
                assert one.apply(1.5f) == 4f
                assert two.apply(1.5f) == 0.75f
            }
            test()
        '''
    }

    @ParameterizedTest
    @ValueSource(strings = ['d', 'a + d', 'a * d + b', 'd / a', '(a + b) * d'])
    void testDoubleOperandIsStillAnError(String expression) {
        def err = shouldFail """
            @groovy.transform.TypeChecked
            void test(float a, float b, double d) {
                float f = $expression
            }
        """
        assert err.message.contains('Possible loss of precision from double to float')
    }
}
