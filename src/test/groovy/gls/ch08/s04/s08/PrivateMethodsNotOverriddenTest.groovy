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
package gls.ch08.s04.s08

import gls.CompilableTestSupport
import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

/**
 * JLS 25, 8.4.8 Inheritance, Overriding, and Hiding: a class does not inherit the private
 * methods of its superclass, and (8.4.8.1) a method of a subclass never overrides a private
 * method of a superclass; the two methods are unrelated. 15.12.3 gives a call of a private
 * method the invocation mode nonvirtual, so (15.12.4.4) no overriding method is looked up at
 * run time.
 * <p>
 * Consequence tested here: a call in A to A's private method {@code m()} runs A's
 * {@code m()}, even when the object is an instance of a subclass B that declares its own
 * {@code m()}, public or private, and whatever form the call takes: simple name,
 * {@code this.m()}, another instance, a lambda, an anonymous class or a method reference.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateMethodsNotOverriddenTest extends CompilableTestSupport {

    /** {@code m()} and {@code this.m()} in a method of A call A's private method. */
    @Test
    void superclassMethodCallsItsOwnPrivateMethod() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String simple() { return m(); }
                String qualified() { return this.m(); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new B().simple() == "A.m"
            assert new B().qualified() == "A.m"
        '''
    }

    /** The same when the method of B is private as well; B's own code calls B's method. */
    @Test
    void subclassPrivateMethodOfTheSameName() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String a() { return m(); }
            }
            class B extends A {
                private String m() { return "B.m"; }
                String b() { return m(); }
            }

            assert new B().a() == "A.m"
            assert new B().b() == "B.m"
        '''
    }

    /** A private method called on another instance of A runs A's method, even if that instance is a B. */
    @Test
    void privateMethodCalledOnAnotherInstance() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String call(A other) { return other.m(); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new A().call(new B()) == "A.m"
            assert new B().call(new B()) == "A.m"
        '''
    }

    /** Private static methods of A are not hidden by static methods of B. */
    @Test
    void privateStaticMethod() {
        assertScript '''
            class A {
                private static String sm() { return "A.sm"; }
                String simple() { return sm(); }
                static String fromStatic() { return sm(); }
            }
            class B extends A {
                public static String sm() { return "B.sm"; }
            }

            assert new B().simple() == "A.sm"
            assert B.fromStatic() == "A.sm"
        '''
    }

    /**
     * A lambda in A calls A's private method (15.27.2: same meaning as the surrounding code).
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().call()  Java: "A.m A.m A.sm"  Groovy: "B.m A.m B.sm"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void lambdaInSuperclassCallsItsOwnPrivateMethod() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String m() { return "A.m"; }
                private static String sm() { return "A.sm"; }
                String call() {
                    Supplier<String> s = () -> m() + " " + this.m() + " " + sm();
                    return s.get();
                }
            }
            class B extends A {
                public String m() { return "B.m"; }
                public static String sm() { return "B.sm"; }
            }

            assert new B().call() == "A.m A.m A.sm"
        '''
    }

    /**
     * An anonymous class in A calls A's private method by simple name and through {@code A.this}.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().call()  Java: "A.m A.m"  Groovy: "A.m B.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void anonymousClassInSuperclassCallsItsOwnPrivateMethod() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String call() {
                    Object o = new Object() {
                        public String toString() { return m() + " " + A.this.m(); }
                    };
                    return o.toString();
                }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new B().call() == "A.m A.m"
        '''
    }

    /** A method reference to a private method refers to that method; it is not looked up again on the receiver's class. */
    @Test
    void methodReferenceToPrivateMethod() {
        assertScript '''
            import java.util.function.Function;
            import java.util.function.Supplier;

            class A {
                private String m() { return "A.m"; }
                String bound() { Supplier<String> s = this::m; return s.get(); }
                String unbound(A other) { Function<A, String> f = A::m; return f.apply(other); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new B().bound() == "A.m"
            assert new A().unbound(new B()) == "A.m"
        '''
    }

    /** With three layers, each class calls its own private method. */
    @Test
    void threeLayers() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String a() { return m(); }
            }
            class B extends A {
                private String m() { return "B.m"; }
                String b() { return m(); }
            }
            class C extends B {
                public String m() { return "C.m"; }
            }

            assert new C().a() == "A.m"
            assert new C().b() == "B.m"
            assert new C().m() == "C.m"
        '''
    }

    /**
     * A private method and a public method of the same name with different parameters
     * in one class are ordinary overloads in Java (8.4.9). Java compiles the class and gives
     * {@code "A.m(String)"} for {@code callPrivate()} and {@code "A.m(Integer)"} for {@code m(1)}.
     * <p>
     * Groovy rejects the class. This is by design in Groovy and not according to the JLS:
     * mixing private and public/protected methods of the same name is forbidden because it
     * would disable multimethods.
     */
    @Test
    void privateAndPublicOverloadsInOneClass() {
        def err = shouldNotCompile '''
            class A {
                private String m(String s) { return "A.m(String)"; }
                public String m(Integer i) { return "A.m(Integer)"; }
                String callPrivate() { return m("s"); }
            }

            assert new A().callPrivate() == "A.m(String)"
            assert new A().m(1) == "A.m(Integer)"
        '''
        assert err.contains('Mixing private and public/protected methods of the same name')
    }

    /**
     * A private method of a superclass with the same signature as a public method of
     * the subclass: calls from outside see only the public one.
     */
    @Test
    void subclassMethodIsCalledFromOutside() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }
            class Other {
                String call(B b) { return b.m(); }
            }

            assert new Other().call(new B()) == "B.m"
        '''
    }
}
