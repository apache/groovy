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
package gls.ch08.s02

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 8.2 Class Members: members of a class that are declared private are not inherited
 * by subclasses of that class. See also 8.3 (a field declared in a subclass does not hide a
 * private field of the superclass, because that field was never inherited).
 * <p>
 * Consequence tested here: in the code of the class A that declares a private field, the
 * name of that field always means A's field. A subclass B that declares a field of the same
 * name, public or private, instance or static, does not change that, even when the object
 * running A's code is a B. The code may be a method body, a lambda or an anonymous class
 * inside A.
 * <p>
 * Private methods are covered by the tests for 8.4.8.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateMembersNotInheritedTest {

    /** Simple name and {@code this.f} in a method of A read A's field, also for an instance of B. */
    @Test
    void superclassMethodReadsItsOwnPrivateField() {
        assertScript '''
            class A {
                private String f = "A.f";
                String simple() { return f; }
                String qualified() { return this.f; }
            }
            class B extends A {
                public String f = "B.f";
            }

            assert new B().simple() == "A.f"
            assert new B().qualified() == "A.f"
        '''
    }

    /** The same when the field of B is private as well. */
    @Test
    void superclassMethodReadsItsOwnPrivateFieldWhenSubclassFieldIsPrivate() {
        assertScript '''
            class A {
                private String f = "A.f";
                String simple() { return f; }
            }
            class B extends A {
                private String f = "B.f";
                String own() { return f; }
            }

            assert new B().simple() == "A.f"
            assert new B().own() == "B.f"
        '''
    }

    /** Writes in A go to A's field and leave B's field alone, and the other way round. */
    @Test
    void writesGoToTheFieldOfTheDeclaringClass() {
        assertScript '''
            class A {
                private String f = "A.f";
                private int i = 0;
                void update() { f = "A.f2"; this.i++; i += 10; }
                String a() { return f + " " + i; }
            }
            class B extends A {
                public String f = "B.f";
                public int i = 100;
                String b() { return f + " " + i; }
            }

            def b = new B()
            b.update()
            assert b.a() == "A.f2 11"
            assert b.b() == "B.f 100"
        '''
    }

    /** Private static fields of A are not hidden by static fields of B. */
    @Test
    void superclassMethodReadsItsOwnPrivateStaticField() {
        assertScript '''
            class A {
                private static String sf = "A.sf";
                String simple() { return sf; }
                String qualified() { return A.sf; }
                static String fromStatic() { return sf; }
            }
            class B extends A {
                public static String sf = "B.sf";
            }

            assert new B().simple() == "A.sf"
            assert new B().qualified() == "A.sf"
            assert B.fromStatic() == "A.sf"
        '''
    }

    /**
     * A lambda in A has the meaning of the surrounding code (15.27.2): A's field, for reads and writes.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().read()       Java: "A.f A.f A.sf"  Groovy: "B.f A.f B.sf"
     * new B().increment()  Java: 1               Groovy: 0
     * </pre>
     */
    @NotYetImplemented
    @Test
    void lambdaInSuperclassUsesItsOwnPrivateField() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                private static String sf = "A.sf";
                private int i = 0;
                String read() {
                    Supplier<String> s = () -> f + " " + this.f + " " + sf;
                    return s.get();
                }
                int increment() {
                    Runnable r = () -> i++;
                    r.run();
                    return i;
                }
            }
            class B extends A {
                public String f = "B.f";
                public static String sf = "B.sf";
                public int i = 100;
            }

            assert new B().read() == "A.f A.f A.sf"
            assert new B().increment() == 1
        '''
    }

    /**
     * An anonymous class in A sees A's field by simple name and through {@code A.this}.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().read()  Java: "A.f A.f"  Groovy: "A.f B.f"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void anonymousClassInSuperclassUsesItsOwnPrivateField() {
        assertScript '''
            class A {
                private String f = "A.f";
                String read() {
                    Object o = new Object() {
                        public String toString() { return f + " " + A.this.f; }
                    };
                    return o.toString();
                }
            }
            class B extends A {
                public String f = "B.f";
            }

            assert new B().read() == "A.f A.f"
        '''
    }

    /**
     * With three layers, the class in the middle sees its own private field, whatever the classes above and below declare.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new C().bLambda()  Java: "B.f"  Groovy: "C.f"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void middleClassOfThreeLayersUsesItsOwnPrivateField() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                String a() { return f; }
            }
            class B extends A {
                private String f = "B.f";
                String b() { return f; }
                String bLambda() { Supplier<String> s = () -> f; return s.get(); }
            }
            class C extends B {
                public String f = "C.f";
            }

            assert new C().a() == "A.f"
            assert new C().b() == "B.f"
            assert new C().bLambda() == "B.f"
        '''
    }

    /** When B declares no field of that name, A's private field is still the one A's code uses, even from a lambda. */
    @Test
    void subclassWithoutFieldOfThatName() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                String read() { Supplier<String> s = () -> f; return s.get(); }
            }
            class B extends A { }
            class C extends B { }

            assert new C().read() == "A.f"
        '''
    }
}
