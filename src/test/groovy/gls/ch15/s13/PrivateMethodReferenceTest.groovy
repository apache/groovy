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
package gls.ch15.s13

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 15.13 Method Reference Expressions: the method is chosen at compile time as for a
 * method invocation (15.13.1), and evaluating the reference behaves like invoking that method
 * (15.13.3). For a private method that means: the declaring class's method, invoked in
 * nonvirtual mode, on the receiver given by the reference.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateMethodReferenceTest {

    /** {@code this::m} in A, on an instance of B that declares its own {@code m()}. */
    @Test
    void boundReferenceToPrivateMethodOnSubclassInstance() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String m() { return "A.m"; }
                String ref() { Supplier<String> s = this::m; return s.get(); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new B().ref() == "A.m"
        '''
    }

    /** {@code other::m} with {@code other} declared A, holding a B. */
    @Test
    void boundReferenceThroughReceiverOfDeclaringType() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String m() { return "A.m"; }
                String ref(A other) { Supplier<String> s = other::m; return s.get(); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new A().ref(new B()) == "A.m"
        '''
    }

    /** {@code A::m} unbound, applied to a B. */
    @Test
    void unboundReferenceToPrivateMethod() {
        assertScript '''
            import java.util.function.Function;

            class A {
                private String m() { return "A.m"; }
                String ref(A other) { Function<A, String> f = A::m; return f.apply(other); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new A().ref(new B()) == "A.m"
        '''
    }

    /** {@code A::sm} for a private static method, when B declares a static {@code sm()} too. */
    @Test
    void referenceToPrivateStaticMethod() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private static String sm() { return "A.sm"; }
                String ref() { Supplier<String> s = A::sm; return s.get(); }
            }
            class B extends A {
                public static String sm() { return "B.sm"; }
            }

            assert new B().ref() == "A.sm"
        '''
    }

    /** {@code Outer.this::m} from an inner class whose enclosing instance is a subclass of Outer. */
    @Test
    void referenceThroughQualifiedThis() {
        assertScript '''
            import java.util.function.Supplier;

            class Outer {
                private String m() { return "Outer.m"; }
                class Inner {
                    String ref() { Supplier<String> s = Outer.this::m; return s.get(); }
                }
                String run() { return new Inner().ref(); }
            }
            class SubOuter extends Outer {
                public String m() { return "SubOuter.m"; }
            }

            assert new Outer().run() == "Outer.m"
            assert new SubOuter().run() == "Outer.m"
        '''
    }

    /**
     * {@code super::m} in a nested subclass refers to the private method of its nest-mate superclass.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer.Sub().ref()  Java: "Base.m Sub.m"  Groovy: "Sub.m Sub.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void superReferenceToPrivateMethodOfNestmateSuperclass() {
        assertScript '''
            import java.util.function.Supplier;

            class Outer {
                static class Base {
                    private String m() { return "Base.m"; }
                }
                static class Sub extends Base {
                    private String m() { return "Sub.m"; }
                    String ref() { Supplier<String> s = super::m; return s.get() + " " + m(); }
                }
            }

            assert new Outer.Sub().ref() == "Base.m Sub.m"
        '''
    }
}
