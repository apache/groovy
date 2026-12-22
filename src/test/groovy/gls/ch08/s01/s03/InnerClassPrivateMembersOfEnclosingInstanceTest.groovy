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
package gls.ch08.s01.s03

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 8.1.3 Inner Classes and Enclosing Instances, together with 6.5.6.1 (simple
 * expression names) and 15.12.4.1 (target reference of a simple method name): when a simple
 * name in an inner class refers to a member of a lexically enclosing class, it is the member
 * of the corresponding lexically enclosing instance.
 * <p>
 * Consequence tested here: a simple name {@code f} or {@code m()} in {@code Outer.Inner}
 * that refers to a private member of {@code Outer} means that member of {@code Outer.this}.
 * The enclosing instance may be an instance of a subclass of {@code Outer}; the subclass
 * does not inherit the private members, and a member of the same name in the subclass is
 * unrelated. Qualified forms ({@code Outer.this.f}, {@code o.f}) are tested for 15.8.4
 * and 15.11.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class InnerClassPrivateMembersOfEnclosingInstanceTest {

    /** Base case: the enclosing instance is an {@code Outer}. */
    @Test
    void enclosingInstanceOfTheDeclaringClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return f + " " + m(); }
                }
                String run() { return new Inner().read(); }
            }

            assert new Outer().run() == "Outer.f Outer.m"
        '''
    }

    /** The enclosing instance is a subclass of {@code Outer} that declares nothing: reads, writes, increments. */
    @Test
    void enclosingInstanceOfASubclass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private int i = 0;
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return f + " " + m(); }
                    void update() { f = f + "!"; i++; i += 10; }
                }
                String run() { Inner inner = new Inner(); inner.update(); return inner.read() + " " + i; }
            }
            class SubOuter extends Outer { }

            assert new SubOuter().run() == "Outer.f! Outer.m 11"
        '''
    }

    /** The enclosing instance is a subclass of {@code Outer} that declares a public field and method of the same names. */
    @Test
    void enclosingInstanceOfASubclassWithMembersOfTheSameName() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private int i = 0;
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return f + " " + m(); }
                    void update() { f = f + "!"; i++; }
                }
                String run() { Inner inner = new Inner(); inner.update(); return inner.read() + " " + i; }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public int i = 100;
                public String m() { return "SubOuter.m"; }
                String sub() { return f + " " + i; }
            }

            def s = new SubOuter()
            assert s.run() == "Outer.f! Outer.m 1"
            assert s.sub() == "SubOuter.f 100"
        '''
    }

    /** The same, with the subclass declaring private members of the same names. */
    @Test
    void enclosingInstanceOfASubclassWithPrivateMembersOfTheSameName() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() { return f + " " + m(); }
                }
                String run() { return new Inner().read(); }
            }
            class SubOuter extends Outer {
                private String f = "SubOuter.f";
                private String m() { return "SubOuter.m"; }
            }

            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }

    /** A lambda in the inner class has the same meaning as the inner class's code. */
    @Test
    void lambdaInInnerClass() {
        assertScript '''
            import java.util.function.Supplier;

            class Outer {
                private String f = "Outer.f";
                private int i = 0;
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() {
                        Runnable r = () -> i++;
                        r.run();
                        Supplier<String> s = () -> f + " " + m() + " " + i;
                        return s.get();
                    }
                }
                String run() { return new Inner().read(); }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public String m() { return "SubOuter.m"; }
            }

            assert new Outer().run() == "Outer.f Outer.m 1"
            assert new SubOuter().run() == "Outer.f Outer.m 1"
        '''
    }

    /** An anonymous class created in an inner class: two lexically enclosing instances away. */
    @Test
    void anonymousClassInInnerClass() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    String read() {
                        Object o = new Object() {
                            public String toString() { return f + " " + m(); }
                        };
                        return o.toString();
                    }
                }
                String run() { return new Inner().read(); }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public String m() { return "SubOuter.m"; }
            }

            assert new Outer().run() == "Outer.f Outer.m"
            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }

    /** Two levels of inner classes: the simple names refer to the outermost enclosing instance. */
    @Test
    void twoLevelsOfInnerClasses() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Mid {
                    class In {
                        String read() { return f + " " + m(); }
                    }
                    In makeIn() { return new In(); }
                }
                String run() { return new Mid().makeIn().read(); }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
                public String m() { return "SubOuter.m"; }
            }

            assert new Outer().run() == "Outer.f Outer.m"
            assert new SubOuter().run() == "Outer.f Outer.m"
        '''
    }

    /** 6.4.1: a member of the inner class shadows the member of the enclosing class; {@code Outer.this} still names the outer one. */
    @Test
    void innerClassMemberShadowsEnclosingPrivateMember() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner {
                    private String f = "Inner.f";
                    private String m() { return "Inner.m"; }
                    String read() { return f + " " + m() + " " + Outer.this.f + " " + Outer.this.m(); }
                }
                String run() { return new Inner().read(); }
            }

            assert new Outer().run() == "Inner.f Inner.m Outer.f Outer.m"
        '''
    }

    /**
     * 15.12.1: the class to search is the innermost class that has a member of that name. A public
     * method that the inner class inherits from its superclass therefore comes before the private
     * method of the enclosing class.
     */
    @Test
    void inheritedMemberOfInnerClassComesBeforeEnclosingPrivateMember() {
        assertScript '''
            class Base {
                public String f = "Base.f";
                public String m() { return "Base.m"; }
            }
            class Outer {
                private String f = "Outer.f";
                private String m() { return "Outer.m"; }
                class Inner extends Base {
                    String read() { return f + " " + m() + " " + Outer.this.f + " " + Outer.this.m(); }
                }
                String run() { return new Inner().read(); }
            }

            assert new Outer().run() == "Base.f Base.m Outer.f Outer.m"
        '''
    }
}
