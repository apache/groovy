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
package gls.ch15.s08.s04

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 15.8.4 Qualified this: the value of {@code Outer.this} is the n'th lexically
 * enclosing instance of {@code this}, and the type of the expression is {@code Outer}.
 * Together with 15.11.1 and 15.12 this fixes the member: {@code Outer.this.f} and
 * {@code Outer.this.m()} are the private members of {@code Outer}.
 * <p>
 * Consequence tested here: when the enclosing instance is an instance of a subclass
 * {@code SubOuter}, {@code Outer.this.f} and {@code Outer.this.m()} still read, write and
 * call the private members of {@code Outer}. {@code SubOuter} does not inherit them, and its
 * own members of the same name are unrelated.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class QualifiedThisPrivateMemberTest {

    /** Base case: the enclosing instance is an {@code Outer}. */
    @Test
    void enclosingInstanceOfTheDeclaringClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return Outer.this.f + " " + Outer.this.m(); }
                }
                String run() { return new Inner().read(); }
            }

            assert new Outer().run() == "Outer.f Outer.m"
        '''
    }

    /**
     * The enclosing instance is a subclass of {@code Outer} that declares nothing.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new SubOuter().run()  Java: "Outer.f Outer.m"  Groovy: MissingPropertyException: no property f for class SubOuter
     * </pre>
     */
    @NotYetImplemented
    @Test
    void enclosingInstanceOfASubclass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return Outer.this.f + " " + Outer.this.m(); }
                }
                String run() { return new Inner().read(); }
            }
            class SubOuter extends Outer { }

            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }

    /**
     * The enclosing instance is a subclass of {@code Outer} that declares public members of the same names.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new SubOuter().run()  Java: "Outer.f Outer.m"  Groovy: "SubOuter.f SubOuter.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void enclosingInstanceOfASubclassWithMembersOfTheSameName() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return Outer.this.f + " " + Outer.this.m(); }
                }
                String run() { return new Inner().read(); }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public String m() { return "SubOuter.m"; }
            }

            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }

    /**
     * Assignment, compound assignment and increment through {@code Outer.this} with a subclass instance.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new SubOuter().run()  Java: "gh 11"  Groovy: MissingPropertyException: no property f for class SubOuter
     * </pre>
     */
    @NotYetImplemented
    @Test
    void writesThroughQualifiedThis() {
        assertScript '''
            class Outer {
                private String f = "f";
                private int i = 0;
                class Inner {
                    void update() {
                        Outer.this.f = "g";
                        Outer.this.f += "h";
                        Outer.this.i++;
                        Outer.this.i += 10;
                    }
                }
                String run() { new Inner().update(); return f + " " + i; }
            }
            class SubOuter extends Outer { }

            assert new Outer().run() == "gh 11"
            assert new SubOuter().run() == "gh 11"
        '''
    }

    /**
     * {@code Outer.this} inside a lambda in the inner class.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new SubOuter().run()  Java: "Outer.f Outer.m"  Groovy: MissingPropertyException: no property f for class SubOuter
     * </pre>
     */
    @NotYetImplemented
    @Test
    void qualifiedThisInLambda() {
        assertScript '''
            import java.util.function.Supplier;

            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() {
                        Supplier<String> s = () -> Outer.this.f + " " + Outer.this.m();
                        return s.get();
                    }
                }
                String run() { return new Inner().read(); }
            }
            class SubOuter extends Outer {
                public String m() { return "SubOuter.m"; }
            }

            assert new Outer().run() == "Outer.f Outer.m"
            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }

    /**
     * {@code A.this} in an anonymous class created by a method of A that runs on a subclass instance.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new B().read()  Java: "A.f A.m"  Groovy: MissingPropertyException: no property f for class B
     * new C().read()  Java: "A.f A.m"  Groovy: MissingPropertyException: no property f for class C
     * </pre>
     */
    @NotYetImplemented
    @Test
    void qualifiedThisInAnonymousClass() {
        assertScript '''
            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                String read() {
                    Object o = new Object() {
                        public String toString() { return A.this.f + " " + A.this.m(); }
                    };
                    return o.toString();
                }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }
            class C extends A { }

            assert new B().read() == "A.f A.m"
            assert new C().read() == "A.f A.m"
        '''
    }

    /**
     * Two levels: {@code Outer.this} from a class nested in an inner class.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new SubOuter().run()  Java: "Outer.f Outer.m"  Groovy: MissingPropertyException: no property f for class SubOuter
     * </pre>
     */
    @NotYetImplemented
    @Test
    void qualifiedThisTwoLevelsOut() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Mid {
                    class In {
                        String read() { return Outer.this.f + " " + Outer.this.m(); }
                    }
                    In makeIn() { return new In(); }
                }
                String run() { return new Mid().makeIn().read(); }
            }
            class SubOuter extends Outer { }

            assert new Outer().run() == "Outer.f Outer.m"
            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }
}
