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
package gls.ch08.s08

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 8.8 Constructor Declarations, with 6.6.1: a private constructor can be used
 * anywhere in the top level class that encloses it: by {@code new}, by an explicit
 * {@code this(...)} or {@code super(...)} call (8.8.7.1) and by an anonymous subclass (15.9.5).
 * <p>
 * Each script is a valid Java program (class declarations) followed by Groovy asserts
 * holding the result that the Java program gives. Run dynamically, without
 * {@code @CompileStatic} or {@code @TypeChecked}.
 */
final class PrivateConstructorsTest {

    /** {@code this(...)} to a private constructor, and {@code new} from a static factory. */
    @Test
    void privateConstructorInItsOwnClass() {
        assertScript '''
            class A {
                private String how;
                private A(String how) { this.how = how; }
                private A() { this("this()"); }
                static A viaThis() { return new A(); }
                static A direct() { return new A("direct"); }
                String how() { return how; }
            }

            assert A.viaThis().how() == "this()"
            assert A.direct().how() == "direct"
        '''
    }

    /** A nested subclass calls the private constructor of its nest-mate superclass with {@code super(...)}. */
    @Test
    void nestedSubclassCallsPrivateSuperConstructor() {
        assertScript '''
            class Outer {
                static class Base {
                    private String how;
                    private Base(String how) { this.how = how; }
                    String how() { return how; }
                }
                static class Sub extends Base {
                    Sub() { super("Sub"); }
                }
                class Inner extends Base {
                    Inner() { super("Inner"); }
                }
                Inner inner() { return new Inner(); }
            }

            assert new Outer.Sub().how() == "Sub"
            assert new Outer().inner().how() == "Inner"
        '''
    }

    /** An anonymous subclass created inside the class uses its private constructor. */
    @Test
    void anonymousSubclassUsesPrivateConstructor() {
        assertScript '''
            class A {
                private String how;
                private A(String how) { this.how = how; }
                String how() { return how; }
                static A anonymous() {
                    return new A("anonymous") {
                        String how() { return "sub:" + super.how(); }
                    };
                }
            }

            assert A.anonymous().how() == "sub:anonymous"
        '''
    }

    /** The private constructor of a nested class, used by the outer class and by a sibling. */
    @Test
    void privateConstructorOfNestedClass() {
        assertScript '''
            class Outer {
                static class Nested {
                    private String how;
                    private Nested(String how) { this.how = how; }
                    String how() { return how; }
                }
                static class Sibling {
                    Nested make() { return new Nested("sibling"); }
                }
                Nested make() { return new Nested("outer"); }
            }

            assert new Outer().make().how() == "outer"
            assert new Outer.Sibling().make().how() == "sibling"
        '''
    }

    /** A private constructor of an inner class, used from the outer class. */
    @Test
    void privateConstructorOfInnerClass() {
        assertScript '''
            class Outer {
                private String name = "outer";
                class Inner {
                    private String how;
                    private Inner(String how) { this.how = how; }
                    String how() { return how + "@" + name; }
                }
                Inner make() { return new Inner("inner"); }
            }

            assert new Outer().make().how() == "inner@outer"
        '''
    }
}
