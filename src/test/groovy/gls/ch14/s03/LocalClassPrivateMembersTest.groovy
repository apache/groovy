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
package gls.ch14.s03

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 14.3 Local Class and Interface Declarations: a class declared in a block is a
 * local class. A local class declared in a non-static context is an inner class (8.1.3)
 * whose immediately enclosing instance is the {@code this} of the enclosing method; local
 * records, enums and interfaces are implicitly static. Because it is declared within the
 * body of the top-level class, a local class may access the private members of the
 * enclosing class, and the enclosing class may access its private members (6.6.1). Simple names are resolved by the rules of 6.5 and 15.12.1, that is
 * lexically: a member of the local class first, then the enclosing class.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 * <p>
 * Not yet implemented in dynamic Groovy: none of these programs compiles, because Groovy
 * does not accept a class, record, enum or interface declaration inside a method body
 * ("Unexpected input: 'class'"). The expected results below are the ones Java gives.
 */
final class LocalClassPrivateMembersTest {

    /**
     * A local class in an instance method reads the private fields and calls the private
     * methods of the enclosing class, instance and static, by simple name.
     * <p>
     * Java: {@code "A.f A.m A.sf A.sm"}.
     */
    @NotYetImplemented
    @Test
    void localClassUsesPrivateMembersOfEnclosingClass() {
        assertScript '''
            class A {
                private String f = "A.f";
                private static String sf = "A.sf";
                private String m() { return "A.m"; }
                private static String sm() { return "A.sm"; }
                String run() {
                    class L {
                        String get() { return f + " " + m() + " " + sf + " " + sm(); }
                    }
                    return new L().get();
                }
            }

            assert new A().run() == "A.f A.m A.sf A.sm"
        '''
    }

    /**
     * A local class reads, writes and increments private fields of the enclosing instance,
     * by simple name and through {@code A.this}.
     * <p>
     * Java: {@code "A.f A.m 11"}.
     */
    @NotYetImplemented
    @Test
    void localClassUsesQualifiedThis() {
        assertScript '''
            class A {
                private String f = "A.f";
                private int i = 0;
                private String m() { return "A.m"; }
                String run() {
                    class L {
                        String get() {
                            A.this.i++;
                            i += 10;
                            return A.this.f + " " + A.this.m() + " " + i;
                        }
                    }
                    return new L().get();
                }
            }

            assert new A().run() == "A.f A.m 11"
        '''
    }

    /**
     * The enclosing instance is a B that declares public members of the same names. The local
     * class is declared in A, so it uses A's private members, by simple name and through
     * {@code A.this} (15.8.4, 15.12.4.4).
     * <p>
     * Java: {@code "A.f A.m A.f A.m"}.
     */
    @NotYetImplemented
    @Test
    void localClassInSuperclassWithSubclassMembersOfTheSameName() {
        assertScript '''
            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                String run() {
                    class L {
                        String get() { return f + " " + m() + " " + A.this.f + " " + A.this.m(); }
                    }
                    return new L().get();
                }
            }
            class B extends A {
                public String f = "B.f";
                public String m() { return "B.m"; }
            }

            assert new B().run() == "A.f A.m A.f A.m"
        '''
    }

    /**
     * A local class in a static method has no enclosing instance. It uses the private static
     * members of the enclosing class and the private instance members of an A it was given,
     * even when that A is a B with members of the same names (15.11.1, 15.12.4.4).
     * <p>
     * Java: {@code "A.sf A.sm A.f A.m"}.
     */
    @NotYetImplemented
    @Test
    void localClassInStaticMethod() {
        assertScript '''
            class A {
                private static String sf = "A.sf";
                private static String sm() { return "A.sm"; }
                private String f = "A.f";
                private String m() { return "A.m"; }
                static String run(A a) {
                    class L {
                        String get() { return sf + " " + sm() + " " + a.f + " " + a.m(); }
                    }
                    return new L().get();
                }
            }
            class B extends A {
                public String f = "B.f";
                public String m() { return "B.m"; }
            }

            assert A.run(new B()) == "A.sf A.sm A.f A.m"
        '''
    }

    /**
     * The enclosing method uses the private field, method and constructor of its local class.
     * <p>
     * Java: {@code "L.p L.q"}.
     */
    @NotYetImplemented
    @Test
    void enclosingClassUsesPrivateMembersOfLocalClass() {
        assertScript '''
            class A {
                String run() {
                    class L {
                        private String p = "L.p";
                        private L() { }
                        private String q() { return "L.q"; }
                    }
                    L l = new L();
                    return l.p + " " + l.q();
                }
            }

            assert new A().run() == "L.p L.q"
        '''
    }

    /**
     * A private field of the local class with the same name as a private field of the
     * enclosing class shadows it (6.4.1); {@code A.this.f} still reaches the enclosing one.
     * <p>
     * Java: {@code "L.f L.f A.f"}.
     */
    @NotYetImplemented
    @Test
    void localClassFieldShadowsEnclosingField() {
        assertScript '''
            class A {
                private String f = "A.f";
                String run() {
                    class L {
                        private String f = "L.f";
                        String get() { return f + " " + this.f + " " + A.this.f; }
                    }
                    return new L().get();
                }
            }

            assert new A().run() == "L.f L.f A.f"
        '''
    }

    /**
     * A local class uses an effectively final local variable of the enclosing method together
     * with a private field of the enclosing class.
     * <p>
     * Java: {@code "local A.f"}.
     */
    @NotYetImplemented
    @Test
    void localClassUsesLocalVariableAndPrivateField() {
        assertScript '''
            class A {
                private String f = "A.f";
                String run() {
                    String local = "local";
                    class L {
                        String get() { return local + " " + f; }
                    }
                    return new L().get();
                }
            }

            assert new A().run() == "local A.f"
        '''
    }

    /**
     * A local class that extends the enclosing class does not inherit its private method
     * (8.2), so a call {@code m()} finds the method in the enclosing class and runs it on the
     * enclosing instance (15.12.1, 15.12.4.1). {@code ((A) this).m()} runs it on the local
     * object itself.
     * <p>
     * Java: {@code "A.m:outer A.m:local"}.
     */
    @NotYetImplemented
    @Test
    void localClassExtendingTheEnclosingClass() {
        assertScript '''
            class A {
                private String name;
                A(String name) { this.name = name; }
                private String m() { return "A.m:" + name; }
                String run() {
                    class L extends A {
                        L() { super("local"); }
                        String get() { return m() + " " + ((A) this).m(); }
                    }
                    return new L().get();
                }
            }

            assert new A("outer").run() == "A.m:outer A.m:local"
        '''
    }

    /**
     * Local records, enums and interfaces are implicitly static (14.3). They use the private
     * static members of the enclosing class.
     * <p>
     * Java: {@code "A.sf 1"}, {@code "A.sm"} and {@code "A.sf A.sm"}.
     */
    @NotYetImplemented
    @Test
    void localRecordEnumAndInterfaceUsePrivateStaticMembers() {
        assertScript '''
            class A {
                private static String sf = "A.sf";
                private static String sm() { return "A.sm"; }
                static String record() {
                    record R(int x) {
                        String get() { return sf + " " + x; }
                    }
                    return new R(1).get();
                }
                static String enumeration() {
                    enum E {
                        X;
                        String get() { return sm(); }
                    }
                    return E.X.get();
                }
                static String iface() {
                    interface I {
                        default String get() { return sf + " " + sm(); }
                    }
                    return new I() { }.get();
                }
            }

            assert A.record() == "A.sf 1"
            assert A.enumeration() == "A.sm"
            assert A.iface() == "A.sf A.sm"
        '''
    }

    /**
     * A local class declared in a lambda body (15.27.2: the body has the same meaning as the
     * surrounding code) uses the private members of A, also when the object is a B with
     * members of the same names.
     * <p>
     * Java: {@code "A.f A.m"}.
     */
    @NotYetImplemented
    @Test
    void localClassInLambdaBody() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                private String m() { return "A.m"; }
                String run() {
                    Supplier<String> s = () -> {
                        class L {
                            String get() { return f + " " + m(); }
                        }
                        return new L().get();
                    };
                    return s.get();
                }
            }
            class B extends A {
                public String f = "B.f";
                public String m() { return "B.m"; }
            }

            assert new B().run() == "A.f A.m"
        '''
    }

    /**
     * Local classes declared in a constructor and in an instance initializer use the private
     * members of the object being created.
     * <p>
     * Java: {@code "init:A.f ctor:A.m"}.
     */
    @NotYetImplemented
    @Test
    void localClassInConstructorAndInitializer() {
        assertScript '''
            class A {
                private String f = "A.f";
                private String fromInit;
                private String fromCtor;
                private String m() { return "A.m"; }
                {
                    class L1 {
                        String get() { return "init:" + f; }
                    }
                    fromInit = new L1().get();
                }
                A() {
                    class L2 {
                        String get() { return "ctor:" + m(); }
                    }
                    fromCtor = new L2().get();
                }
                String result() { return fromInit + " " + fromCtor; }
            }

            assert new A().result() == "init:A.f ctor:A.m"
        '''
    }

    /**
     * Two local classes of the same method use each other's private members.
     * <p>
     * Java: {@code "L1.p L1.q"}.
     */
    @NotYetImplemented
    @Test
    void localClassesUseEachOthersPrivateMembers() {
        assertScript '''
            class A {
                String run() {
                    class L1 {
                        private String p = "L1.p";
                        private String q() { return "L1.q"; }
                    }
                    class L2 {
                        String get() { L1 l = new L1(); return l.p + " " + l.q(); }
                    }
                    return new L2().get();
                }
            }

            assert new A().run() == "L1.p L1.q"
        '''
    }
}
