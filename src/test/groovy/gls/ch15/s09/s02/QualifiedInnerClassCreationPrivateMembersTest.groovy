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
package gls.ch15.s09.s02

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 15.9.2 Determining Enclosing Instances: in a qualified class instance creation
 * {@code o.new Inner()}, the value of {@code o} is the immediately enclosing instance of
 * the new object. 15.9.1 only requires that the static type of {@code o} is a class of
 * which {@code Inner} is an accessible inner member class; the creation may be written
 * anywhere {@code Inner} is accessible, also outside {@code Outer}, and {@code o} may be any
 * expression of that type, including a variable and an instance of a subclass.
 * <p>
 * Consequence tested here: the inner object uses the private members of {@code Outer}
 * through its enclosing instance (8.1.3, 6.6.1), whatever form {@code o} has and wherever
 * the creation is written; and private members of {@code Inner}, including its constructor,
 * are accessible to the creation wherever it is inside {@code Outer}.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class QualifiedInnerClassCreationPrivateMembersTest {

    /** The qualifier is a {@code new Outer()} expression, written outside Outer. */
    @Test
    void qualifierIsANewExpression() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String get() { return f + " " + m(); }
                }
            }

            assert new Outer().new Inner().get() == "Outer.f Outer.m"
        '''
    }

    /**
     * The qualifier is a variable of type Outer, written outside Outer.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * does not compile: "unable to resolve class Inner"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void qualifierIsAVariable() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String get() { return f + " " + m(); }
                }
            }

            Outer o = new Outer()
            assert o.new Inner().get() == "Outer.f Outer.m"
        '''
    }

    /**
     * The qualifier is a variable of type Outer holding an instance of a subclass that
     * declares public members of the same names. The inner object uses Outer's private
     * members all the same.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * does not compile: "unable to resolve class Inner"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void qualifierIsAVariableHoldingASubclassInstance() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String get() { return f + " " + m(); }
                }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public String m() { return "SubOuter.m"; }
            }

            Outer o = new SubOuter()
            assert o.new Inner().get() == "Outer.f Outer.m"
        '''
    }

    /**
     * The same with a {@code new SubOuter()} expression as qualifier.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * does not compile: "unable to resolve class Inner"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void qualifierIsANewSubclassExpression() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String get() { return f + " " + m(); }
                }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public String m() { return "SubOuter.m"; }
            }

            assert new SubOuter().new Inner().get() == "Outer.f Outer.m"
        '''
    }

    /**
     * The creation is written in another top-level class, with a parameter of type Outer as qualifier.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * does not compile: "unable to resolve class Inner"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void creationInAnotherClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String get() { return f + " " + m(); }
                }
            }
            class Other {
                String make(Outer o) { return o.new Inner().get(); }
            }

            assert new Other().make(new Outer()) == "Outer.f Outer.m"
        '''
    }

    /**
     * Inside Outer, a qualified creation on another instance gives the inner object that
     * instance as its enclosing instance, not {@code this}.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer("a").make(new Outer("b"))  Java: "b m:b"  Groovy: GroovyRuntimeException:
     *     Could not find matching constructor for: Outer$Inner(Outer, Outer)
     * (the static method makeStatic works)
     * </pre>
     */
    @NotYetImplemented
    @Test
    void creationInOuterOnAnotherInstance() {
        assertScript '''
            class Outer {
                private String name;
                Outer(String name) { this.name = name; }
                private String m() { return "m:" + name; }
                class Inner {
                    String get() { return name + " " + m(); }
                }
                String make(Outer other) { return other.new Inner().get(); }
                static String makeStatic(Outer other) { return other.new Inner().get(); }
            }

            assert new Outer("a").make(new Outer("b")) == "b m:b"
            assert Outer.makeStatic(new Outer("c")) == "c m:c"
        '''
    }

    /** A static nested class of Outer creates the inner object with a qualifier. */
    @Test
    void creationInStaticNestedClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String get() { return f + " " + m(); }
                }
                static class Factory {
                    String make(Outer o) { return o.new Inner().get(); }
                }
            }

            assert new Outer.Factory().make(new Outer()) == "Outer.f Outer.m"
        '''
    }

    /**
     * Inner has a private constructor and a private field. Code in Outer and in a static
     * nested class of Outer may use both (6.6.1), with a qualified creation.
     */
    @Test
    void privateConstructorAndFieldOfInner() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                class Inner {
                    private String p;
                    private Inner() { p = "Inner.p:" + f; }
                }
                static String make(Outer o) { return o.new Inner().p; }
                static class Factory {
                    String make(Outer o) { Inner i = o.new Inner(); return i.p; }
                }
            }

            assert Outer.make(new Outer()) == "Inner.p:Outer.f"
            assert new Outer.Factory().make(new Outer()) == "Inner.p:Outer.f"
        '''
    }
}
