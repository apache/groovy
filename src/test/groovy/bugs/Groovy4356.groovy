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

import org.codehaus.groovy.control.CompilationFailedException
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

final class Groovy4356 {

    @Test
    void testDeclareGenericPropertyInNestedClassWithGenericTypeAtNestedLevel() {
        assertScript '''
            class OuterS1<T1> {
                T1 ofoo
                static class InnerS1<T1> {
                    T1 ifoo
                }
            }

            new OuterS1().getOfoo()
            new OuterS1.InnerS1().getIfoo()
        '''
    }

    @Test
    void testDeclareGenericParameterInStaticMethodWithMethodLevelGenericType() {
        assertScript '''
            class TestS2 {
                static <T2> void foo(T2 param1) {
                }
            }

            TestS2.foo()
        '''
    }

    @Test
    void testDeclareGenericLocalVarInStaticMethodWithMethodLevelGenericType() {
        assertScript '''
            class TestS3 {
                static <T3> void foo() {
                    T3 localVar1
                }
            }

            TestS3.foo()
        '''
    }

    @Test
    void testDeclareGenericPropertyOfInnerClassWithGenericTypeAtOuterLevel() {
        assertScript '''
            class Outer<T4> {
                T4 ofoo
                class Inner {
                    T4 ifoo
                }
            }

            new Outer.Inner(new Outer())
        '''
    }

    @Test
    void testDeclareGenericPropertyOfNestedClassWithGenericTypeAtOuterLevel() {
        shouldFail CompilationFailedException, '''
            class Outer<T5> {
                T5 ofoo
                static class Inner {
                    T5 ifoo
                }
            }
        '''
    }

    @Test
    void testDeclareGenericStaticPropertyOfClassWithGenericType() {
        shouldFail CompilationFailedException, '''
            class Test1<T6> {
                static T6 f1
            }
        '''
    }

    @Test
    void testDeclareGenericParameterInStaticMethodOfClassWithGenericType() {
        shouldFail CompilationFailedException, '''
            class Test2<T7> {
                static foo(T7 param1) {}
            }
        '''
    }

    @Test
    void testDeclareGenericLocalVarInStaticMethodOfClassWithGenericType() {
        shouldFail CompilationFailedException, '''
            class Test3<T8> {
                static foo() {
                    T8 localVar1
                }
            }
        '''
    }
}
