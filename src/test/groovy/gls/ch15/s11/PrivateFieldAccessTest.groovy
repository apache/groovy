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
package gls.ch15.s11

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 15.11 Field Access Expressions.
 * <ul>
 * <li>15.11.1: for {@code Primary.f}, the field is chosen by the compile-time type of the
 *     primary expression, not by the class of the object at run time. If that type is A and
 *     f is A's private field, the expression is A's field, whatever subclass the object is.</li>
 * <li>15.11.2: {@code super.f} is the field f of the superclass, and {@code T.super.f} the
 *     field f of the superclass of the lexically enclosing class T, on {@code T.this}. A private
 *     field of the superclass can be named this way where it is accessible (6.6.1), that is
 *     when the superclass is in the same top level class.</li>
 * </ul>
 * In Groovy, {@code x.f} with a field and no accessor is a field access; the scripts here
 * declare no getters or setters, so Groovy's property rules play no part.
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateFieldAccessTest {

    /** {@code other.f} where {@code other} is declared A and is a B that declares a public field f. */
    @Test
    void fieldOfStaticTypeNotOfRuntimeClass() {
        assertScript '''
            class A {
                private String f = "A.f";
                String read(A other) { return other.f; }
            }
            class B extends A {
                public String f = "B.f";
            }

            assert new A().read(new A()) == "A.f"
            assert new A().read(new B()) == "A.f"
        '''
    }

    /** The same when B declares no field f: the object still has A's field. */
    @Test
    void fieldOfStaticTypeWhenSubclassHasNoSuchField() {
        assertScript '''
            class A {
                private String f = "A.f";
                String read(A other) { return other.f; }
            }
            class B extends A { }

            assert new A().read(new B()) == "A.f"
        '''
    }

    /** The same when B's field f is private too. */
    @Test
    void fieldOfStaticTypeWhenSubclassFieldIsPrivate() {
        assertScript '''
            class A {
                private String f = "A.f";
                String read(A other) { return other.f; }
            }
            class B extends A {
                private String f = "B.f";
            }

            assert new A().read(new B()) == "A.f"
        '''
    }

    /**
     * Assignment, compound assignment and increment of {@code other.f} write A's field.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * b.a()  Java: "w! 11"    Groovy: "A.f 0"
     * b.b()  Java: "B.f 100"  Groovy: "A.f! 10"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void writesThroughAReceiverOfTheDeclaringType() {
        assertScript '''
            class A {
                private String f = "A.f";
                private int i = 0;
                void update(A other) { other.f = "w"; other.f += "!"; other.i++; other.i += 10; }
                String a() { return f + " " + i; }
            }
            class B extends A {
                public String f = "B.f";
                public int i = 100;
                String b() { return f + " " + i; }
            }

            def b = new B()
            new A().update(b)
            assert b.a() == "w! 11"
            assert b.b() == "B.f 100"
        '''
    }

    /**
     * {@code other.f} where B also declares a public {@code getF()}. For Java the expression is
     * still A's field. (In Groovy, {@code x.f} for an object with a getter is property access
     * that calls the getter; the question is whether B's getter, which A's code cannot even
     * know about, may take the place of A's field.)
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new A().read(new B())  Java: "A.f"  Groovy: "B.getF"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void fieldOfStaticTypeWhenSubclassHasGetter() {
        assertScript '''
            class A {
                private String f = "A.f";
                String read(A other) { return other.f; }
            }
            class B extends A {
                public String getF() { return "B.getF"; }
            }

            assert new A().read(new B()) == "A.f"
        '''
    }

    /** A cast fixes the compile-time type: {@code ((A) this).f} in A's code is A's field. */
    @Test
    void castToDeclaringType() {
        assertScript '''
            class A {
                private String f = "A.f";
                String read() { return ((A) this).f; }
            }
            class B extends A {
                public String f = "B.f";
            }

            assert new B().read() == "A.f"
        '''
    }

    /** {@code other.f} inside a lambda in A. */
    @Test
    void receiverOfDeclaringTypeInLambda() {
        assertScript '''
            import java.util.function.Supplier;

            class A {
                private String f = "A.f";
                String read(A other) { Supplier<String> s = () -> other.f; return s.get(); }
            }
            class B extends A {
                public String f = "B.f";
            }

            assert new A().read(new B()) == "A.f"
        '''
    }

    /**
     * An inner class reads the private field of the outer class through a parameter of type Outer that holds a SubOuter.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer().run(new SubOuter())   Java: "Outer.f 1"  Groovy: MissingPropertyException: no property i for class SubOuter
     * new Outer().run(new SubOuter2())  Java: "Outer.f 1"  Groovy: "SubOuter2.f 101"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void innerClassReadsOuterFieldThroughParameter() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                private int i = 0;
                class Inner {
                    String read(Outer o) { o.i++; return o.f + " " + o.i; }
                }
                String run(Outer o) { return new Inner().read(o); }
            }
            class SubOuter extends Outer { }
            class SubOuter2 extends Outer {
                public String f = "SubOuter2.f";
                public int i = 100;
            }

            assert new Outer().run(new Outer()) == "Outer.f 1"
            assert new Outer().run(new SubOuter()) == "Outer.f 1"
            assert new Outer().run(new SubOuter2()) == "Outer.f 1"
        '''
    }

    /**
     * A static nested class reads the private field of the outer class through a parameter that holds a subclass instance.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer.Nested().read(new SubOuter())  Java: "Outer.f"  Groovy: "SubOuter.f"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void staticNestedClassReadsOuterFieldThroughParameter() {
        assertScript '''
            class Outer {
                private String f = "Outer.f";
                static class Nested {
                    String read(Outer o) { return o.f; }
                }
            }
            class SubOuter extends Outer {
                public String f = "SubOuter.f";
            }

            assert new Outer.Nested().read(new SubOuter()) == "Outer.f"
        '''
    }

    /** Private static field through the class name: {@code A.sf} in A is A's field even if B has its own. */
    @Test
    void privateStaticFieldThroughClassName() {
        assertScript '''
            class A {
                private static String sf = "A.sf";
                String read() { return A.sf; }
            }
            class B extends A {
                public static String sf = "B.sf";
            }

            assert new B().read() == "A.sf"
            assert B.sf == "B.sf"
        '''
    }

    /** 15.11.2: {@code super.f} in a nested subclass names the private field of its nest-mate superclass, for reads and writes. */
    @Test
    void superFieldOfNestmateSuperclass() {
        assertScript '''
            class Outer {
                static class Base {
                    private String f = "Base.f";
                }
                static class Sub extends Base {
                    private String f = "Sub.f";
                    String read() { return super.f + " " + f; }
                    void write() { super.f = "w"; super.f += "!"; }
                }
            }

            def s = new Outer.Sub()
            assert s.read() == "Base.f Sub.f"
            s.write()
            assert s.read() == "w! Sub.f"
        '''
    }

    /**
     * 15.11.1: in a nested subclass with a private field of its own, {@code ((Base) this).f}
     * is the private field of the nest-mate superclass, because the cast gives the type Base.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new Outer.Sub().read()  Java: "Base.f Sub.f"  Groovy: "Sub.f Sub.f"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void castToNestmateSuperclassInSubclassWithFieldOfTheSameName() {
        assertScript '''
            class Outer {
                static class Base {
                    private String f = "Base.f";
                }
                static class Sub extends Base {
                    private String f = "Sub.f";
                    String read() { return ((Base) this).f + " " + f; }
                }
            }

            assert new Outer.Sub().read() == "Base.f Sub.f"
        '''
    }

    /** 15.11.2: {@code T.super.f} from an inner class names the private field of the superclass of T, on {@code T.this}. */
    @Test
    void qualifiedSuperFieldOfNestmateSuperclass() {
        assertScript '''
            class Top {
                static class Base {
                    private String f = "Base.f";
                }
                static class Outer extends Base {
                    private String f = "Outer.f";
                    class Inner {
                        String read() { return Outer.super.f + " " + f; }
                    }
                    String run() { return new Inner().read(); }
                }
            }

            assert new Top.Outer().run() == "Base.f Outer.f"
        '''
    }
}
