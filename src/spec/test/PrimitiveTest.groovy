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

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

final class PrimitiveTest {

    @Test
    void testPrimitiveReferences() {
        assertScript '''
            // tag::primitive_references[]
            class Foo {
                static int i
            }

            assert Foo.class.getDeclaredField('i').type == int.class           //<1>
            assert Foo.i.class != int.class && Foo.i.class == Integer.class    //<2>
            // end::primitive_references[]
        '''
    }

    @Test
    void testPrimitiveWideningVsBoxing() {
        assertScript '''
            // tag::widening_vs_boxing[]
            int i
            m(i)

            void m(long l) {           //<1>
                println "in m(long)"
            }

            void m(Integer i) {        //<2>
                println "in m(Integer)"
            }
            // end::widening_vs_boxing[]
        '''
    }

    @Test
    void testPrimitiveVsWrapperPosNegZero() {
        assertScript '''
            // tag::pos_neg_zero[]
            float f1 = 0.0f
            float f2 = -0.0f
            Float f3 = 0.0f
            Float f4 = -0.0f

            assert f1 == f2
            assert (Float) f1 != (Float) f2

            assert f3 != f4         //<1>
            assert (float) f3 == (float) f4

            assert !f1.equals(f2)
            assert !f3.equals(f4)

            assert f1.equalsIgnoreZeroSign(f2)
            assert f3.equalsIgnoreZeroSign(f4)
            // end::pos_neg_zero[]
        '''
    }

    @Test
    void testFloatArithmetic() {
        assertScript '''
            // tag::float_arithmetic[]
            float a = 0.1f, b = 1.6f, c = 0.3f

            float once = a * b + c                          //<1>
            float each = (float) ((float) (a * b) + c)      //<2>

            assert once == 0.46f
            assert each == 0.46000004f
            // end::float_arithmetic[]
        '''
    }
}
