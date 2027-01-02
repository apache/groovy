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
package gls.ch15.s12

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 15.12 Method Invocation Expressions, for private methods.
 * <ul>
 * <li>15.12.1: for a simple method name, the class to search is the innermost lexically
 *     enclosing class of which the method is a <em>member</em>. Private methods of a superclass
 *     are not members of the subclass (8.4.8). For {@code Primary.m()} the class to search is the
 *     compile-time type of the primary; for {@code super.m()} it is the superclass.</li>
 * <li>15.12.2.1: only methods that are accessible at the call site are potentially applicable.</li>
 * <li>15.12.3 and 15.12.4.4: a private method is invoked in nonvirtual mode, so the method
 *     chosen at compile time runs; no overriding method is looked up in the class of the
 *     receiver.</li>
 * <li>15.12.4.1: for a simple method name that refers to a member of a lexically enclosing
 *     class, the target is the corresponding lexically enclosing instance.</li>
 * </ul>
 * Groovy selects among overloads by the run-time types of the arguments (multimethods). That
 * difference is deliberate. The scripts here are written so that the static and the run-time
 * argument types agree; they test which <em>methods</em> are candidates and which object is
 * the receiver, not how overloads are ranked.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateMethodInvocationTest {

    /** 15.12.4.4: {@code other.m()} where {@code other} is declared A and is a B with its own {@code m()}. */
    @Test
    void privateMethodOfStaticTypeNotOfRuntimeClass() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String call(A other) { return other.m(); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new A().call(new B()) == "A.m"
        '''
    }

    /** A cast fixes the compile-time type: {@code ((A) this).m()} in A's code is A's method. */
    @Test
    void castToDeclaringType() {
        assertScript '''
            class A {
                private String m() { return "A.m"; }
                String call() { return ((A) this).m(); }
            }
            class B extends A {
                public String m() { return "B.m"; }
            }

            assert new B().call() == "A.m"
        '''
    }

    /**
     * The example from the discussion of apache/groovy#3331, with private methods: code of
     * {@code Another} calls {@code foo()} on a receiver declared {@code In}, so it is
     * {@code In.foo()}, even when the object is an {@code Another}, whose own private
     * {@code foo()} is accessible at the call site.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Box().run()  Java: "In.foo Another.foo"  Groovy: "Another.foo Another.foo"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void privateMethodOfSuperclassCalledFromSubclassThroughSuperclassTypedReceiver() {
        assertScript '''
            class Box {
                class In {
                    private String foo() { return "In.foo"; }
                }
                class Another extends In {
                    private String foo() { return "Another.foo"; }
                    String t(In other) { return other.foo(); }
                    String own() { return foo(); }
                }
                String run() { Another a = new Another(); return a.t(new Another()) + " " + a.own(); }
            }

            assert new Box().run() == "In.foo Another.foo"
        '''
    }

    /**
     * 15.12.1: Inner extends Base, a class nested in the same top level class. Base's private
     * {@code m()} is accessible but not a member of Inner, so the class to search is Outer,
     * and the call is {@code Outer.this.m()}. {@code super.m()} names Base's method.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer().run()  Java: "Outer.m Outer.sm Base.m"  Groovy: "Base.m Base.sm Base.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void innerClassExtendingNestmateWithPrivateMethodOfTheSameName() {
        assertScript '''
            class Outer {
                private String m() { return "Outer.m"; }
                private static String sm() { return "Outer.sm"; }
                static class Base {
                    private String m() { return "Base.m"; }
                    private static String sm() { return "Base.sm"; }
                }
                class Inner extends Base {
                    String call() { return m() + " " + sm() + " " + super.m(); }
                }
                String run() { return new Inner().call(); }
            }

            assert new Outer().run() == "Outer.m Outer.sm Base.m"
        '''
    }

    /**
     * 15.12.1 with an inner class that extends its own outer class. The inner class does not
     * inherit Outer's private {@code m()}, so a simple {@code m()} is called on the enclosing
     * instance. {@code ((Outer) this).m()} and {@code super.m()} are called on this object.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * i.cast()  Java: "m:inner"  Groovy: "m:outer"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void innerClassExtendingItsOuterClass() {
        assertScript '''
            class Outer {
                private String id;
                Outer(String id) { this.id = id; }
                private String m() { return "m:" + id; }

                class In extends Outer {
                    In() { super("inner"); }
                    String simple() { return m(); }
                    String cast() { return ((Outer) this).m(); }
                    String viaSuper() { return super.m(); }
                }
                In makeIn() { return new In(); }
            }

            def i = new Outer("outer").makeIn()
            assert i.simple() == "m:outer"
            assert i.cast() == "m:inner"
            assert i.viaSuper() == "m:inner"
        '''
    }

    /**
     * 15.12.2.1: from a class that cannot access B's private {@code m(String)}, a call on a B
     * can only select the accessible {@code m(Object)} that B inherits from A.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Other().call(new B())  Java: "A.m(Object)"  Groovy: "B.m(String)"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void inaccessiblePrivateOverloadIsNotACandidate() {
        assertScript '''
            class A {
                public String m(Object o) { return "A.m(Object)"; }
            }
            class B extends A {
                private String m(String s) { return "B.m(String)"; }
                String own() { return m("s"); }
            }
            class Other {
                String call(B b) { return b.m("s"); }
            }

            assert new Other().call(new B()) == "A.m(Object)"
            assert new B().own() == "B.m(String)"
        '''
    }

    /**
     * 15.12.1 and 8.4.8: in A's code, the methods named m are A's own; B's public
     * {@code m(String)} neither overrides nor overloads A's private {@code m(Object)} there.
     */
    @Test
    void subclassOverloadDoesNotReplacePrivateMethodInSuperclassCode() {
        assertScript '''
            class A {
                private String m(Object o) { return "A.m(Object)"; }
                String call() { return m("s"); }
                String callOn(A other) { return other.m("s"); }
            }
            class B extends A {
                public String m(String s) { return "B.m(String)"; }
            }

            assert new B().call() == "A.m(Object)"
            assert new A().callOn(new B()) == "A.m(Object)"
        '''
    }

    /** 15.12.4.1: a simple name in a lambda in an inner class targets the enclosing instance, also when that is a subclass instance. */
    @Test
    void enclosingInstanceTargetFromLambdaInInnerClass() {
        assertScript '''
            import java.util.function.Supplier;

            class Outer {
                private String m() { return "Outer.m"; }
                class Inner {
                    String call() { Supplier<String> s = () -> m(); return s.get(); }
                }
                String run() { return new Inner().call(); }
            }
            class SubOuter extends Outer {
                public String m() { return "SubOuter.m"; }
            }

            assert new SubOuter().run() == "Outer.m"
        '''
    }

    /**
     * An inner class calls the private method of the outer class through a parameter of type Outer that holds a subclass instance.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer().run(new SubOuter())   Java: "Outer.m"  Groovy: MissingMethodException: no method m() for class SubOuter
     * new Outer().run(new SubOuter2())  Java: "Outer.m"  Groovy: "SubOuter2.m"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void innerClassCallsOuterMethodThroughParameter() {
        assertScript '''
            class Outer {
                private String m() { return "Outer.m"; }
                class Inner {
                    String call(Outer o) { return o.m(); }
                }
                String run(Outer o) { return new Inner().call(o); }
            }
            class SubOuter extends Outer { }
            class SubOuter2 extends Outer {
                public String m() { return "SubOuter2.m"; }
            }

            assert new Outer().run(new SubOuter()) == "Outer.m"
            assert new Outer().run(new SubOuter2()) == "Outer.m"
        '''
    }

    /** 15.12.1: {@code T.super.m()} from an inner class names the private method of the superclass of T, on {@code T.this}. */
    @Test
    void qualifiedSuperMethodOfNestmateSuperclass() {
        assertScript '''
            class Top {
                static class Base {
                    private String m() { return "Base.m"; }
                }
                static class Outer extends Base {
                    private String m() { return "Outer.m"; }
                    class Inner {
                        String call() { return Outer.super.m() + " " + m(); }
                    }
                    String run() { return new Inner().call(); }
                }
            }

            assert new Top.Outer().run() == "Base.m Outer.m"
        '''
    }
}
