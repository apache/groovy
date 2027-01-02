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
package gls.ch15.s27.s02

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 15.27.2 Lambda Body: a lambda body is not a new scope level for names. A name in it,
 * and {@code this}, mean what they mean in the code around the lambda.
 * <p>
 * Consequence tested here: whatever a name means in a method of A, it means the same inside
 * a lambda in that method, however deeply the lambdas are nested and whatever the class of the
 * object running the method. The simpler cases (a single lambda in a superclass method) are
 * part of the tests for 8.2 and 8.4.8.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class LambdaBodyPrivateMembersTest {

    /**
     * The same expression gives the same result directly and in a lambda.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().lambda()  Java: "A.f A.m A.f A.m"  Groovy: "B.f B.m A.f A.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void sameMeaningInsideAndOutsideTheLambda() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                String direct() { return f + " " + m() + " " + this.f + " " + this.m(); }
                String lambda() {
                    Supplier<String> s = () -> f + " " + m() + " " + this.f + " " + this.m();
                    return s.get();
                }
            }
            class B extends A {
                public String f = "B.f";
                public String m() { return "B.m"; }
            }

            assert new B().direct() == "A.f A.m A.f A.m"
            assert new B().lambda() == "A.f A.m A.f A.m"
        '''
    }

    /**
     * A lambda declared inside another lambda. (The inner lambda is assigned to a typed local
     * variable on purpose: a lambda returned directly from a lambda is not converted to the
     * functional interface in dynamic Groovy, a separate problem listed in GROOVY-12912.)
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().run()  Java: "A.f A.m"  Groovy: "B.f B.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void nestedLambdas() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                String run() {
                    Supplier<String> outer = () -> {
                        Supplier<String> inner = () -> f + " " + m();
                        return inner.get();
                    };
                    return outer.get();
                }
            }
            class B extends A {
                public String f = "B.f";
                public String m() { return "B.m"; }
            }

            assert new B().run() == "A.f A.m"
        '''
    }

    /** {@code this} in a lambda is the object running the enclosing method; it is not a function object. */
    @Test
    void thisInLambda() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                Object self() { Supplier<Object> s = () -> this; return s.get(); }
                String field() { Supplier<String> s = () -> this.f; return s.get(); }
            }
            class B extends A {
                public String f = "B.f";
            }

            def b = new B()
            assert b.self() == b
            assert b.field() == "A.f"
        '''
    }

    /** A lambda inside an anonymous class inside A. */
    @Test
    void lambdaInAnonymousClass() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                String run() {
                    Object o = new Object() {
                        public String toString() {
                            Supplier<String> s = () -> f + " " + m();
                            return s.get();
                        }
                    };
                    return o.toString();
                }
            }
            class B extends A {
                public String f = "B.f";
                public String m() { return "B.m"; }
            }

            assert new B().run() == "A.f A.m"
        '''
    }

    /** A lambda in a static method uses the private static members of its class. */
    @Test
    void lambdaInStaticMethod() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private static String sf = "A.sf";
                private static String sm() { return "A.sm"; }
                static String run() { Supplier<String> s = () -> sf + " " + sm(); return s.get(); }
            }
            class B extends A {
                public static String sf = "B.sf";
                public static String sm() { return "B.sm"; }
            }

            assert A.run() == "A.sf A.sm"
            assert B.run() == "A.sf A.sm"
        '''
    }

    /**
     * A lambda passed to and called by a method of the subclass still has the meaning of A's code.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().run()  Java: "B.call:A.f"  Groovy: "B.call:B.f"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void lambdaCalledBySubclassMethod() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                String run() { return call(() -> f); }
                String call(Supplier<String> s) { return s.get(); }
            }
            class B extends A {
                public String f = "B.f";
                String call(Supplier<String> s) { return "B.call:" + s.get(); }
            }

            assert new B().run() == "B.call:A.f"
        '''
    }

    /** 6.4.1: a lambda parameter shadows a private field of the same name; {@code this.f} is still the field. */
    @Test
    void lambdaParameterShadowsPrivateField() {
        assertScript '''
            import java.util.function.Function;

            class A {
                private String f = "A.f";
                String run() { Function<String, String> fn = f -> f + " " + this.f; return fn.apply("param"); }
            }
            class B extends A {
                public String f = "B.f";
            }

            assert new A().run() == "param A.f"
            assert new B().run() == "param A.f"
        '''
    }
}
