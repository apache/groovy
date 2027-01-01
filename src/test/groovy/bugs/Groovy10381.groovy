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
package bugs

import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

final class Groovy10381 {

    @Test
    void testDuplicateDefaultMethodsFromGroovyClasses_implements0() {
        assertScript '''
            interface A {
              default String m(String n) { n.toLowerCase() }
            }

            interface B {
              default String m(String n) { n.toUpperCase() }
            }

            class C1 implements A, B {
              @Override
              String m(String n) { A.super.m(n) }
            }
            assert new C1().m('Hi') == 'hi'

            class C2 implements A, B {
              @Override
              String m(String n) { B.super.m(n) }
            }
            assert new C2().m('Hi') == 'HI'

            class C3 implements A, B {
              @Override
              String m(String n) { 'overridden' }
            }
            assert new C3().m('Hi') == 'overridden'
        '''
    }

    @Test
    void testDuplicateDefaultMethods_superclassProvidesMethod() {
        assertScript '''
            interface A {
              default String m(String n) { n.toLowerCase() }
            }
            interface B {
              default String m(String n) { n.toUpperCase() }
            }
            class Super {
              String m(String n) { n }
            }
            class C extends Super implements A, B {
            }
            assert new C().m('Hi') == 'Hi'
        '''
    }

    @Test
    void testDuplicateDefaultMethods_interfaceProvidesOwnDefault() {
        assertScript '''
            interface A {
              default String m(String n) { n.toLowerCase() }
            }
            interface B {
              default String m(String n) { n.toUpperCase() }
            }
            interface C extends A, B {
              default String m(String n) { n }
            }
            class D implements C {
            }
            assert new D().m('Hi') == 'Hi'
        '''
    }

    @Test
    void testDuplicateDefaultMethods_moreSpecificDefaultWins() {
        assertScript '''
            interface Base {
              default String m(String n) { n }
            }
            interface A extends Base {
              default String m(String n) { n.toLowerCase() }
            }
            interface B extends Base {
            }
            class C implements A, B {
            }
            assert new C().m('Hi') == 'hi'
        '''
    }

    @Test
    void testDuplicateDefaultMethods_interfaceRedeclaresAbstract() {
        assertScript '''
            interface A {
              default String m(String n) { n.toLowerCase() }
            }
            interface B {
              default String m(String n) { n.toUpperCase() }
            }
            interface C extends A, B {
              String m(String n)
            }
            class D implements C {
              String m(String n) { n }
            }
            assert new D().m('Hi') == 'Hi'
        '''
    }

    @Test
    void testDuplicateDefaultMethodsFromGroovyClasses_implements1() {
        def err = shouldFail '''
            interface A {
              default void m(String n) {}
            }
            interface B {
              default void m(String n) {}
            }
            class C implements A, B {
              void test() {
                m('Hi')
              }
            }
        '''
        assert err.message =~ /class C inherits unrelated defaults for void m\(java.lang.String\) from types A and B/
    }

    @Test
    void testDuplicateDefaultMethodsFromGroovyClasses_implements2() {
        def err = shouldFail '''
            interface BaseA {
              default void m(String n) {}
            }
            interface A extends BaseA {
            }
            interface BaseB {
              default void m(String n) {}
            }
            interface B extends BaseB {
            }
            class C implements A, B {
              void test() {
                m('Hi')
              }
            }
        '''
        assert err.message =~ /class C inherits unrelated defaults for void m\(java.lang.String\) from types BaseA and BaseB/
    }

    @Test
    void testDuplicateDefaultMethodsFromGroovyClasses_override() {
        def err = shouldFail '''
            interface BaseA {
              default void m(String n) {}
            }
            interface A extends BaseA {
              @Override
              default void m(String n) {}
            }
            interface BaseB {
              default void m(String n) {}
            }
            interface B extends BaseB {
              @Override
              default void m(String n) {}
            }
            class C implements A, B {
              void test() {
                m('Hi')
              }
            }
        '''
        assert err.message =~ /class C inherits unrelated defaults for void m\(java.lang.String\) from types A and B/
    }

    @Test
    void testDuplicateDefaultMethodsFromGroovyClasses_extends() {
        def err = shouldFail '''
            public interface A extends List {
              default void m(String n) {}
            }
            public interface B {
              default void m(String n) {}
            }
            interface C extends A, B {
              default void test() {
                m('Hi')
              }
            }
        '''
        assert err.message =~ /interface C inherits unrelated defaults for void m\(java.lang.String\) from types A and B/
    }

    @Test
    void testDuplicateDefaultMethodsFromJavaClasses_implements() {
        def config = new CompilerConfiguration().tap {
            jointCompilationOptions = [memStub: true]
            targetDirectory = File.createTempDir()
        }
        File parentDir = File.createTempDir()
        try {
            def a = new File(parentDir, 'A.java')
            a.write '''
                public interface A {
                    default void m(String n) {}
                }
            '''

            def b = new File(parentDir, 'B.java')
            b.write '''
                public interface B {
                    default void m(String n) {}
                }
            '''

            def c = new File(parentDir, 'C.groovy')
            c.write '''
                class C implements A, B {
                    void test() {
                        m("test")
                    }
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b, c)
            cu.compile()
            assert false
        } catch (Exception e) {
            assert e =~ /class C inherits unrelated defaults for m\(String\) from types A and B/
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    @Test
    void testDuplicateDefaultMethodsFromJavaClasses_extends() {
        def config = new CompilerConfiguration().tap {
            jointCompilationOptions = [memStub: true]
            targetDirectory = File.createTempDir()
        }
        File parentDir = File.createTempDir()
        try {
            def a = new File(parentDir, 'A.java')
            a.write '''
                public interface A extends java.util.List {
                    default void m(String n) {}
                }
            '''

            def b = new File(parentDir, 'B.java')
            b.write '''
                public interface B {
                    default void m(String n) {}
                }
            '''

            def c = new File(parentDir, 'C.groovy')
            c.write '''
                interface C extends A, B {
                    default void test() {
                        m("test")
                    }
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b, c)
            cu.compile()
            assert false
        } catch (Exception e) {
            assert e =~ /interface C inherits unrelated defaults for m\(String\) from types A and B/
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-12909
    @Test
    void testCovariantAbstractInterfaceOverridesDoNotConflictAsUnrelatedDefaults() {
        assertScript '''
            interface BaseResult {}
            interface ResultA extends BaseResult {}
            interface ResultB extends BaseResult {}
            interface ResultAB extends ResultA, ResultB {}

            interface BaseRepo {
                BaseResult find(String a, String b)
                BaseResult find(String a, String b, String c)
            }
            interface RepoA extends BaseRepo {
                @Override ResultA find(String a, String b)
                @Override ResultA find(String a, String b, String c)
            }
            interface RepoB extends BaseRepo {
                @Override ResultB find(String a, String b)
                @Override ResultB find(String a, String b, String c)
            }
            class Impl implements RepoA, RepoB {
                ResultAB find(String a, String b, String c = '1.0') {
                    new ResultAB() {
                        String toString() { "$a:$b:$c" }
                    }
                }
            }

            assert new Impl().find('g', 'm').toString() == 'g:m:1.0'
            assert new Impl().find('g', 'm', '2.0').toString() == 'g:m:2.0'
        '''
    }

    // GROOVY-12909
    @Test
    void testCovariantAbstractInterfaceOverridesInheritedBySubInterface() {
        assertScript '''
            interface BaseResult {}
            interface ResultA extends BaseResult {}
            interface ResultAB extends ResultA {}

            interface BaseRepo {
                BaseResult find(String a)
            }
            interface RepoA extends BaseRepo {
                @Override ResultA find(String a)
            }
            interface RepoB extends BaseRepo {
                @Override ResultAB find(String a)
            }
            interface CombinedRepo extends RepoA, RepoB {}

            class Impl implements CombinedRepo {
                ResultAB find(String a) {
                    new ResultAB() {
                        String toString() { a }
                    }
                }
            }

            BaseRepo base = new Impl()
            assert base.find('x').toString() == 'x'
            RepoA repoA = new Impl()
            assert repoA.find('y').toString() == 'y'
        '''
    }

    // GROOVY-12909
    @Test
    void testCovariantAbstractInterfaceOverridesInheritedByTrait() {
        assertScript '''
            interface BaseResult {}
            interface ResultA extends BaseResult {}
            interface ResultAB extends ResultA {}
            class ResultImpl implements ResultAB {
                String value
                String toString() { value }
            }

            interface BaseRepo {
                BaseResult find(String a)
            }
            interface RepoA extends BaseRepo {
                @Override ResultA find(String a)
            }
            interface RepoB extends BaseRepo {
                @Override ResultAB find(String a)
            }
            trait CombinedRepo implements RepoA, RepoB {
                String describe() { 'combined' }
            }

            class Impl implements CombinedRepo {
                ResultAB find(String a) { new ResultImpl(value: a) }
            }

            assert new Impl().describe() == 'combined'
            BaseRepo base = new Impl()
            assert base.find('x').toString() == 'x'
            RepoA repoA = new Impl()
            assert repoA.find('y').toString() == 'y'
        '''
    }

    // GROOVY-12909
    @Test
    void testDefaultParameterMethodOverridesUnrelatedInterfaceDefaults() {
        assertScript '''
            interface A {
                default String m(String a) { 'A:' + a }
            }
            interface B {
                default String m(String a) { 'B:' + a }
            }
            class C implements A, B {
                String m(String a, String b = 'default') {
                    "C:$a:$b"
                }
            }

            assert new C().m('x') == 'C:x:default'
            assert new C().m('x', 'y') == 'C:x:y'
        '''
    }
}
