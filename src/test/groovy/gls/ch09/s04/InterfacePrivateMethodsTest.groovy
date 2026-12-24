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
package gls.ch09.s04

import groovy.test.NotYetImplemented
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 9.4 Method Declarations (interfaces): an interface may declare private instance and
 * private static methods with a body. Like private methods of classes they are not inherited
 * (9.4.1) and not overridden: a method of an implementing class with the same signature is an
 * unrelated method. A call of a private interface method is a nonvirtual invocation (15.12.3).
 * <p>
 * Each script is a valid Java program (class and interface declarations) followed by Groovy
 * asserts holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class InterfacePrivateMethodsTest {

    /** Base case: a default method calls a private method of its interface. */
    @Test
    void defaultMethodCallsPrivateMethod() {
        assertScript '''
            interface I {
                private String h() { return "I.h"; }
                default String d() { return h() + " " + this.h(); }
            }
            class C implements I { }

            assert new C().d() == "I.h I.h"
        '''
    }

    /**
     * The implementing class has a public {@code h()} of its own; the default method still calls {@code I.h()}.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new C().d()  Java: "I.h I.h"  Groovy: "C.h C.h"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void implementingClassMethodDoesNotOverridePrivateInterfaceMethod() {
        assertScript '''
            interface I {
                private String h() { return "I.h"; }
                default String d() { return h() + " " + this.h(); }
            }
            class C implements I {
                public String h() { return "C.h"; }
            }

            assert new C().d() == "I.h I.h"
            assert new C().h() == "C.h"
        '''
    }

    /** Private static interface methods, from a default method and from a static method. */
    @Test
    void privateStaticInterfaceMethod() {
        assertScript '''
            interface I {
                private static String ps() { return "I.ps"; }
                default String d() { return ps() + " " + I.ps(); }
                static String s() { return ps(); }
            }
            class C implements I {
                public static String ps() { return "C.ps"; }
            }

            assert new C().d() == "I.ps I.ps"
            assert I.s() == "I.ps"
        '''
    }

    /**
     * A lambda in a default method calls the private interface method.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new C().d()  Java: "I.h"  Groovy: "C.h"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void lambdaInDefaultMethod() {
        assertScript '''
            import java.util.function.Supplier;

            interface I {
                private String h() { return "I.h"; }
                default String d() { Supplier<String> s = () -> h(); return s.get(); }
            }
            class C implements I {
                public String h() { return "C.h"; }
            }

            assert new C().d() == "I.h"
        '''
    }

    /**
     * An anonymous class in a default method calls the private interface method through {@code I.this}.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new C().d()  Java: "I.h"  Groovy: MissingMethodException: no method h() for class I$1
     * </pre>
     */
    @NotYetImplemented
    @Test
    void anonymousClassInDefaultMethod() {
        assertScript '''
            interface I {
                private String h() { return "I.h"; }
                default String d() {
                    Object o = new Object() {
                        public String toString() { return I.this.h(); }
                    };
                    return o.toString();
                }
            }
            class C implements I { }

            assert new C().d() == "I.h"
        '''
    }

    /**
     * A private interface method called on another instance of the interface type.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new D().d(new C())  Java: "I.h:C"  Groovy: "C.h"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void privateMethodOnAnotherInstance() {
        assertScript '''
            interface I {
                private String h() { return "I.h:" + getClass().getSimpleName(); }
                default String d(I other) { return other.h(); }
            }
            class C implements I {
                public String h() { return "C.h"; }
            }
            class D implements I { }

            assert new D().d(new C()) == "I.h:C"
        '''
    }

    /**
     * A class nested in the interface calls a private instance method of the interface on an instance.
     * <p>
     * Not yet implemented in dynamic Groovy. Java gives the asserted values; Groovy currently:
     * <pre>
     * new I.Helper().call(new D())  Java: "I.h"  Groovy: MissingMethodException: no method h() for class D
     * new I.Helper().call(new C())  Java: "I.h"  Groovy: "C.h"
     * </pre>
     */
    @NotYetImplemented
    @Test
    void nestedClassOfInterfaceCallsPrivateInstanceMethod() {
        assertScript '''
            interface I {
                private String h() { return "I.h"; }

                class Helper {
                    String call(I i) { return i.h(); }
                }
            }
            class C implements I {
                public String h() { return "C.h"; }
            }
            class D implements I { }

            assert new I.Helper().call(new D()) == "I.h"
            assert new I.Helper().call(new C()) == "I.h"
        '''
    }
}
