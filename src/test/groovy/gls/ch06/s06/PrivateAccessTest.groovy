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
package gls.ch06.s06

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 6.6.1 Determining Accessibility: a private member or constructor is accessible
 * anywhere within the body of the top level class that encloses its declaration, and nowhere else.
 * <p>
 * The tests here only ask <em>whether</em> a private member can be used from the places
 * that Java allows. Every receiver is an instance of exactly the declaring class, so no
 * subclass can interfere; which member is selected when a subclass is involved is the
 * subject of the tests for 8.2, 8.4.8, 15.11 and 15.12.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateAccessTest {

    /** Inside the declaring class: simple names and names qualified by {@code this} or the class name. */
    @Test
    void privateMembersFromTheirOwnClass() {
        assertScript '''
            class A {
                private String f = "A.f";
                private static String sf = "A.sf";
                private String m() { return "A.m"; }
                private static String sm() { return "A.sm"; }

                String simpleNames() { return f + " " + m() + " " + sf + " " + sm(); }
                String qualifiedNames() { return this.f + " " + this.m() + " " + A.sf + " " + A.sm(); }
                static String fromStaticMethod() { return sf + " " + sm(); }
            }

            assert new A().simpleNames() == "A.f A.m A.sf A.sm"
            assert new A().qualifiedNames() == "A.f A.m A.sf A.sm"
            assert A.fromStaticMethod() == "A.sf A.sm"
        '''
    }

    /** Access is per class, not per object: code of A may use the private members of any other A. */
    @Test
    void privateMembersOfAnotherInstanceOfTheSameClass() {
        assertScript '''
            class A {
                private String f;
                private int i = 1;
                A(String f) { this.f = f; }
                private String m() { return "m:" + f; }

                String read(A other) { return other.f + " " + other.m(); }
                int write(A other) { other.f = "w"; other.i++; other.i += 10; return other.i; }
                String f() { return f; }
            }

            assert new A("a").read(new A("b")) == "b m:b"
            def other = new A("b")
            assert new A("a").write(other) == 12
            assert other.f() == "w"
        '''
    }

    /** A (non-static) inner class may use the private members of its enclosing class, also through {@code Outer.this}. */
    @Test
    void innerClassUsesPrivateMembersOfEnclosingClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private static String sf = "Outer.sf";
                private String m() { return "Outer.m"; }
                private static String sm() { return "Outer.sm"; }

                class Inner {
                    String simpleNames() { return f + " " + m() + " " + sf + " " + sm(); }
                    String qualifiedThis() { return Outer.this.f + " " + Outer.this.m(); }
                    String otherInstance(Outer o) { return o.f + " " + o.m(); }
                }
                String run() {
                    Inner i = new Inner();
                    return i.simpleNames() + " | " + i.qualifiedThis() + " | " + i.otherInstance(new Outer());
                }
            }

            assert new Outer().run() == "Outer.f Outer.m Outer.sf Outer.sm | Outer.f Outer.m | Outer.f Outer.m"
        '''
    }

    /** Writing, incrementing and compound assignment of private fields of the enclosing instance. */
    @Test
    void innerClassWritesPrivateFieldsOfEnclosingClass() {
        assertScript '''
            class Outer {
                private String f = "f";
                private int i = 0;

                class Inner {
                    void update() {
                        f = f + "1";
                        Outer.this.f += "2";
                        i++;
                        ++Outer.this.i;
                        i += 10;
                    }
                }
                String run() { new Inner().update(); return f + " " + i; }
            }

            assert new Outer().run() == "f12 12"
        '''
    }

    /** A static nested class may use the private static members by simple name and the instance members through an instance. */
    @Test
    void staticNestedClassUsesPrivateMembersOfEnclosingClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private static String sf = "Outer.sf";
                private String m() { return "Outer.m"; }
                private static String sm() { return "Outer.sm"; }

                static class Nested {
                    String statics() { return sf + " " + sm() + " " + Outer.sf + " " + Outer.sm(); }
                    String instance(Outer o) { o.f = o.f + "!"; return o.f + " " + o.m(); }
                }
            }

            assert new Outer.Nested().statics() == "Outer.sf Outer.sm Outer.sf Outer.sm"
            assert new Outer.Nested().instance(new Outer()) == "Outer.f! Outer.m"
        '''
    }

    /** The enclosing class may use the private members of its nested and inner classes. */
    @Test
    void enclosingClassUsesPrivateMembersOfNestedClasses() {
        assertScript '''
            class Outer {
                static class Nested {
                    private String f = "Nested.f";
                    private static String sf = "Nested.sf";
                    private String m() { return "Nested.m"; }
                    private Nested() { }
                }
                class Inner {
                    private String f = "Inner.f";
                    private String m() { return "Inner.m"; }
                }

                String run() {
                    Nested n = new Nested();
                    Inner i = new Inner();
                    n.f = n.f + "!";
                    return n.f + " " + n.m() + " " + Nested.sf + " " + i.f + " " + i.m();
                }
            }

            assert new Outer().run() == "Nested.f! Nested.m Nested.sf Inner.f Inner.m"
        '''
    }

    /** Two classes nested in the same top level class may use each other's private members. */
    @Test
    void siblingNestedClassesUseEachOthersPrivateMembers() {
        assertScript '''
            class Outer {
                static class First {
                    private String f = "First.f";
                    private String m() { return "First.m"; }
                    String read(Second s) { return s.f + " " + s.m(); }
                }
                static class Second {
                    private String f = "Second.f";
                    private String m() { return "Second.m"; }
                    String read(First s) { return s.f + " " + s.m(); }
                }
            }

            assert new Outer.First().read(new Outer.Second()) == "Second.f Second.m"
            assert new Outer.Second().read(new Outer.First()) == "First.f First.m"
        '''
    }

    /** Access extends to any depth of nesting, in both directions. */
    @Test
    void deeplyNestedClasses() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }

                class Mid {
                    private String g = "Mid.g";

                    class In {
                        private String h = "In.h";
                        String up() { return f + " " + m() + " " + g + " " + Outer.this.f + " " + Mid.this.g; }
                    }
                    In makeIn() { return new In(); }
                }
                String run() {
                    Mid.In inner = new Mid().makeIn();
                    return inner.up() + " | " + inner.h;
                }
            }

            assert new Outer().run() == "Outer.f Outer.m Mid.g Outer.f Mid.g | In.h"
        '''
    }

    /** An anonymous class is within the body of the top level class, so it may use its private members. */
    @Test
    void anonymousClassUsesPrivateMembersOfEnclosingClass() {
        assertScript '''
            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                private static String sm() { return "A.sm"; }

                String run() {
                    Object o = new Object() {
                        public String toString() { return f + " " + m() + " " + sm() + " " + A.this.f + " " + A.this.m(); }
                    };
                    return o.toString();
                }
            }

            assert new A().run() == "A.f A.m A.sm A.f A.m"
        '''
    }

    /** A lambda body is within the body of the top level class, so it may use its private members. */
    @Test
    void lambdaUsesPrivateMembersOfEnclosingClass() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                private int i = 0;
                private String m() { return "A.m"; }

                String run() {
                    Supplier<String> s = () -> f + " " + m() + " " + this.f + " " + this.m();
                    Runnable r = () -> { i++; f = f + "!"; };
                    r.run();
                    return s.get() + " " + i;
                }
            }

            assert new A().run() == "A.f! A.m A.f! A.m 1"
        '''
    }

    /** Method references may name private methods, bound and unbound, instance and static. */
    @Test
    void methodReferencesToPrivateMethods() {
        assertScript '''
            import java.util.function.Function;
            import java.util.function.Supplier;

            class A {
                private String name;
                A(String name) { this.name = name; }
                private String m() { return "m:" + name; }
                private static String sm() { return "sm"; }

                String run(A other) {
                    Supplier<String> bound = this::m;
                    Supplier<String> boundOther = other::m;
                    Function<A, String> unbound = A::m;
                    Supplier<String> st = A::sm;
                    return bound.get() + " " + boundOther.get() + " " + unbound.apply(other) + " " + st.get();
                }
            }

            assert new A("a").run(new A("b")) == "m:a m:b m:b sm"
        '''
    }

    /** Private constructors may be called from the declaring class and from its nested classes. */
    @Test
    void privateConstructors() {
        assertScript '''
            class Outer {
                private String how;
                private Outer(String how) { this.how = how; }
                private Outer() { this("this()"); }

                static Outer create() { return new Outer("factory"); }
                String how() { return how; }

                static class Nested {
                    Outer make() { return new Outer("nested"); }
                }
                class Inner {
                    private Inner() { }
                }
                Inner inner() { return new Inner(); }
            }

            assert Outer.create().how() == "factory"
            assert new Outer.Nested().make().how() == "nested"
            assert new Outer.Nested().make().inner() != null
        '''
    }

    /** A nested class of an interface may call a private static method of that interface. */
    @Test
    void nestedClassOfInterfaceCallsPrivateStaticInterfaceMethod() {
        assertScript '''
            interface I {
                private static String ps() { return "I.ps"; }

                class Helper {
                    String call() { return I.ps(); }
                }
            }

            assert new I.Helper().call() == "I.ps"
        '''
    }

    /** An enum constant body is a class body nested in the enum, so it may use the private static members of the enum. */
    @Test
    void enumConstantBodyUsesPrivateStaticMembersOfEnum() {
        assertScript '''
            enum E {
                ONE {
                    String describe() { return prefix() + name() + SUFFIX; }
                };

                private static final String SUFFIX = "!";
                private static String prefix() { return "E."; }

                abstract String describe();
            }

            assert E.ONE.describe() == "E.ONE!"
        '''
    }

    /** A record nested in a class may use the private members of the class, and the class may use the record's private fields. */
    @Test
    void nestedRecordAndEnclosingClass() {
        assertScript '''
            class Outer {
                private static String sm() { return "Outer.sm"; }

                record Point(int x, int y) {
                    String describe() { return sm() + " " + x + "," + y; }
                }

                static int sum(Point p) { return p.x + p.y; }
            }

            assert new Outer.Point(1, 2).describe() == "Outer.sm 1,2"
            assert Outer.sum(new Outer.Point(1, 2)) == 3
        '''
    }
}
