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
package gls.ch08.s09

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript

/**
 * JLS 25, 8.9 Enum Classes. 8.9.1: the optional class body of an enum constant declares an
 * anonymous class (15.9.5) that extends the enum class. It is nested in the enum, so the
 * private members of the enum are accessible in it (6.6.1), but, being private, they are not
 * inherited by it (8.2). The constant body is not in the scope of an enclosing instance of
 * the enum, so the private instance members are reached through an expression of the enum
 * type, such as {@code ((E) this).f}, or through {@code super}.
 * <p>
 * Each script is a valid Java program (enum declarations) followed by Groovy asserts holding
 * the result that the Java program gives. Run dynamically, without {@code @CompileStatic} or
 * {@code @TypeChecked}.
 */
final class EnumPrivateMembersTest {

    /** The enum's own methods use its private members; the constants pass values through the private constructor. */
    @Test
    void privateConstructorAndFields() {
        assertScript '''
            enum Size {
                SMALL(1), LARGE(10);

                private final int factor;
                private Size(int factor) { this.factor = factor; }
                private int scale(int x) { return x * factor; }

                int apply(int x) { return scale(x); }
            }

            assert Size.SMALL.apply(3) == 3
            assert Size.LARGE.apply(3) == 30
        '''
    }

    /** A constant body uses the private static members of the enum. */
    @Test
    void constantBodyUsesPrivateStaticMembers() {
        assertScript '''
            enum E {
                ONE {
                    String describe() { return prefix() + name() + E.SUFFIX; }
                };

                private static final String SUFFIX = "!";
                private static String prefix() { return "E."; }

                abstract String describe();
            }

            assert E.ONE.describe() == "E.ONE!"
        '''
    }

    /** A constant body reaches the private instance members of the enum through {@code ((E) this)} and {@code super}. */
    @Test
    void constantBodyUsesPrivateInstanceMembersThroughEnumType() {
        assertScript '''
            enum E {
                ONE("one") {
                    String describe() { return ((E) this).label + " " + ((E) this).m() + " " + super.m(); }
                };

                private String label;
                private E(String label) { this.label = label; }
                private String m() { return "E.m:" + label; }

                abstract String describe();
            }

            assert E.ONE.describe() == "one E.m:one E.m:one"
        '''
    }

    /** A constant body declares its own member of the same name; the enum's code still uses its private member. */
    @Test
    void constantBodyMemberDoesNotReplaceEnumPrivateMember() {
        assertScript '''
            enum E {
                ONE {
                    public String m() { return "ONE.m"; }
                };

                private String m() { return "E.m"; }
                String call() { return m(); }
            }

            assert E.ONE.call() == "E.m"
        '''
    }
}
