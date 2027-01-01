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
package groovy.transform.stc

import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

import static groovy.test.GroovyAssert.shouldFail
import static org.codehaus.groovy.control.customizers.builder.CompilerCustomizationBuilder.withConfig

/**
 * Unit tests for static type checking : method calls.
 */
class MethodCallsSTCTest extends StaticTypeCheckingTestCase {

    @Override
    protected void configure() {
        withConfig(config) {
            imports {
                alias 'A', 'groovy.transform.stc.MethodCallsSTCTest.MyMethodCallTestClass'
                alias 'B', 'groovy.transform.stc.MethodCallsSTCTest.MyMethodCallTestClass2'
                alias 'C', 'groovy.transform.stc.MethodCallsSTCTest.MyMethodCallTestClass3'
            }
        }
    }

    @Test
    void testMethodCallOnInstance() {
        assertScript '''
            A a = new A()
            assert a.add(1,1)==2
        '''
    }

    @Test
    void testBestChoiceMethodCallOnInstance() {
        assertScript '''
            A a = new A()
            assert a.add(1d,1d)==3
        '''
    }

    @Test
    void testMissingInstanceMethod() {
        shouldFailWithMessages '''
            A a = new A()
            assert a.foo(1,1)==2
        ''',
        'Cannot find matching method'
    }

    @Test
    void testMethodCallOnInstanceWithVarArgs() {
        assertScript '''
            A a = new A()
            assert a.sum(1,1,2)==4
        '''
    }

    @Test
    void testMethodCallOnInstanceWithVarArgs2() {
        assertScript '''
            A a = new A()
            int[] arr = [1,1,2]
            assert a.sum(arr)==4
        '''
    }

    @Test
    void testStaticMethodCall() {
        assertScript '''
            String echo = A.echo 'echo'
            assert  echo == 'echo'
        '''
    }

    @Test
    void testMissingStaticMethod() {
        shouldFailWithMessages '''
            A.missing 'echo'
        ''',
        'Cannot find matching method'
    }

    @Test
    void testStaticMethodWithVarArgs() {
        assertScript '''
            int mul = A.mul([1,2,3] as int[])
            assert mul == 6
        '''
    }

    @Test
    void testStaticMethodWithVarArgs2() {
        assertScript '''
            int mul = A.mul(1,2,3)
            assert mul == 6
        '''
    }

    @Test
    void testStaticMethodCallThroughInstance() {
        assertScript '''
            A a = new A()
            String echo = a.echo 'echo'
            assert echo == 'echo'
        '''
    }

    @Test
    void testStaticMethodCallWithInheritance() {
        assertScript '''
            String echo = B.echo 'echo'
            assert echo == 'echo'
        '''
    }

    // GROOVY-11694
    @Test
    void testStaticMethodCallWithInheritance2() {
        assertScript '''
            class D extends C {
                def m() { protect() }
            }
            assert new D().m() != null
        '''
    }

    @Test
    void testStaticMethodCallOnJDK() {
        assertScript '''
            int[] arr = [3,2,1]
            Arrays.sort(arr)
            assert arr == [1,2,3] as int[]
        '''
    }

    @Test
    void testStaticMethodCallOnJDK2() {
        assertScript '''
            String[] arr = ['3','2','1']
            Arrays.sort(arr)
            assert arr == ['1','2','3'] as String[]
        '''
    }

    @Test
    void testStaticMethodCallOnJDK3() {
        assertScript '''
            List arr = ['3','2','1']
            Collections.sort(arr)
            assert arr == ['1','2','3']
        '''
    }

    @Test
    void testStaticMethodCallOnJDK4() {
        assertScript '''
            List<String> arr = ['3','2','1']
            Collections.sort(arr)
            assert arr == ['1','2','3']
        '''
    }

    @Test
    void testPlusStaticMethodCall() {
        assertScript '''
            static int foo() { 1 }
            assert 1 + foo() == 2
        '''
    }

    @Test
    void testExplicitTargetMethodWithCast() {
        assertScript '''
            String foo(String str) { 'STRING' }
            String foo(Object o) { 'OBJECT' }
            assert foo('call') == 'STRING'
            assert foo((Object)'call') == 'OBJECT'
        '''
    }

    @Test
    void testGenericMethodCall() {
        assertScript '''
            C c = new C()
            String[] args = ['a','b','c']
            assert c.identity(args) == args
        '''
    }

    @Test
    void testGenericMethodCallWithVarArg() {
        assertScript '''
            C c = new C()
            assert c.identity('a','b','c') == ['a','b','c']
        '''
    }

    @Test
    void testGenericMethodCallWithVarArgAndSingleArg() {
        assertScript '''
            C c = new C()
            assert c.identity('a') == ['a']
        '''
    }

    @Test
    void testGenericMethodCallWithVarArgAndNoArg() {
        assertScript '''
            C c = new C()
            assert c.identity() == []
        '''
    }

    @Test
    void testGenericMethodCall2() {
        assertScript '''
            B c = new B<String>()
            String[] args = ['a','b','c']
            assert c.identity(args) == args
        '''
    }

    @Test
    void testGenericMethodCall3() {
        shouldFailWithMessages '''
            B c = new B<Integer>()
            String[] args = ['a','b','c']
            assert c.identity(args) == args
        ''',
        'Cannot call groovy.transform.stc.MethodCallsSTCTest$MyMethodCallTestClass2#identity(java.lang.Integer[]) with arguments [java.lang.String[]]'
    }

    // GROOVY-8909
    @Test
    void testGenericMethodCall4() {
        assertScript '''
            void m(List<Object> list) {
                assert list.size() == 3
            }
            m([1,2,3])
        '''
        // no coercion like assignment
        shouldFailWithMessages '''
            void m(Set<Integer> set) {
            }
            m([1,2,3,3])
        ''',
        'Cannot find matching method','m(java.util.ArrayList<java.lang.Integer>). Please check if the declared type is correct and if the method exists.'
    }

    // GROOVY-7106, GROOVY-7274, GROOVY-9844
    @Test
    void testGenericMethodCall5() {
        assertScript '''
            void m(Map<CharSequence,Number> map) {
                assert map.size() == 3
                assert map['a'] == 1
                assert 'z' !in map
            }
            m([a:1,b:2,c:3])
        '''

        assertScript '''
            void m(Map<String,Object> map) {
            }
            m([d:new Date(), i:1, s:""])
        '''

        assertScript '''
            void m(Map<String,Object> map) {
            }
            ['x'].each {
                m([(it): it.toLowerCase()])
            }
        '''
    }

    @Test
    void testNullSafeCall() {
        assertScript '''
            String str = null
            assert str?.toString() == null
        '''
    }

    @Test
    void testCallToSuper() {
        assertScript '''
            class Foo {
                int foo() { 1 }
            }
            class Bar extends Foo {
                int foo() { super.foo() }
            }
            def bar = new Bar()
            assert bar.foo() == 1
        '''
    }

    // GROOVY-10897
    @Test
    void testCallToSuper2() {
        assertScript '''
            interface A10897 {
                def m()
            }
            interface B10897 extends A10897 {
                @Override def m()
            }
            class C10897 implements A10897 {
                @Override def m() { "C" }
            }
            class D10897 extends C10897 implements B10897 {
            }
            class E10897 extends D10897 {
                @Override
                def m() {
                    "E then " + super.m()
                }
            }
            assert new E10897().m() == 'E then C'
        '''
    }

    // GROOVY-10494
    @Test
    void testCallToSuperDefault() {
        assertScript '''
            interface I<T> {
                default m(T t) {
                    return t
                }
            }
            class C10494 implements I<String> {
                @Override m(String s) {
                    I.super.m(s)
                }
            }
            String result = new C10494().m('works')
            assert result == 'works'
        '''

        shouldFailWithMessages '''
            interface I<T> {
                default void m(T t) {
                }
            }
            class C10494 implements I<String> {
                @Override void m(String s) {
                    super.m(s)
                }
            }
        ''',
        'Default method m(T) requires qualified super'
    }

    // GROOVY-10922
    @Test
    void testCallToSuperGenerated() {
        assertScript '''
            interface Foo {
                String getString()
                void setString(String s)
            }
            class Bar implements Foo {
                String string
            }
            class Baz extends Bar {
                String object
                @Override
                void setString(String string) {
                    super.setString(string)
                    object = string
                }
            }

            def obj = new Baz()
            obj.setString('xx')
            assert obj.object == 'xx'
            assert obj.string == 'xx'
        '''
    }

    @Test
    void testMethodCallFromSuperOwner() {
        assertScript '''
            class Child extends groovy.transform.stc.MethodCallsSTCTest.GroovyPage {
                void foo() {
                    createTagBody(1) { ->
                        printHtmlPart(2)
                    }
                }
            }
            new Child()
        '''
    }

    @Test
    void testCallToPrivateInnerClassMethod() {
        assertScript '''
            class Outer {
                static class Inner {
                    private static void foo() {}
                }
                static main(args) { Inner.foo() }
            }
        '''
    }

    @Test
    void testCallToPrivateOuterClassMethod() {
        assertScript '''
            class Outer {
                private static void foo() {}
                static class Inner {
                    private static void bar() { Outer.foo() }
                }
            }
            new Outer.Inner()
        '''
    }

    // GROOVY-12510: a private method is not inherited (JLS 8.2), so javac rejects
    // these calls and dynamic Groovy throws MissingMethodException
    @Test
    void testCallToPrivateMethodOfSuperclassThroughSubclass() {
        def sub = 'Cannot find matching method Outer$Sub#im()'
        [
            outer: [
                'static test() { new Sub().im() }'                                       : sub,
                'static test() { def sub = new Sub(); sub.im() }'                        : sub,
                'static test(Object o) { if (o instanceof Sub) o.im() }'                 : sub,
                'static test() { def c = { -> new Sub().im() }; c() }'                   : sub,
                'static test() { Supplier<String> s = () -> new Sub().im(); s.get() }'   : sub,
                'static test() { new Object() { def get() { new Sub().im() } }.get() }'  : sub,
                'static class Sub2 extends Sub { }\n static test() { new Sub2().im() }'  : 'Cannot find matching method Outer$Sub2#im()',
                'static test() { new Sub().with { im() } }'                              : 'Cannot find matching method java.lang.Class#im() or static method Outer#im()',
            ],
            other: [ // a sibling of Box
                'static test() { new Sub().im() }'                                       : sub,
                'static test() { def sub = new Sub(); sub.im() }'                        : sub,
                'static test(Object o) { if (o instanceof Sub) o.im() }'                 : sub,
                'static test() { def c = { -> new Sub().im() }; c() }'                   : sub,
                'static test() { Supplier<String> s = () -> new Sub().im(); s.get() }'   : sub,
                'static test() { new Object() { def get() { new Sub().im() } }.get() }'  : sub,
                'static class Sub2 extends Sub { }\n static test() { new Sub2().im() }'  : 'Cannot find matching method Outer$Other$Sub2#im()',
                'static test() { new Sub().with { im() } }'                              : 'Cannot find matching method java.lang.Class#im() or static method Outer$Other#im()',
            ],
            sub: [ // Sub is a sibling of Box
                'static class In { def test() { new Sub().im() } }'                      : sub,
                'class In { def test() { im() } }'                                       : 'Cannot find matching method Outer$Sub$In#im()',
            ],
            box: [
                'static class In { def test() { new Sub().im() } }'                      : sub,
                'class In { def test() { new Sub().im() } }'                             : sub,
                'def test() { new Object() { def get() { new Sub().im() } }.get() }'     : sub,
            ],
        ].each { where, cases ->
            cases.each { code, message ->
                shouldFailWithMessages """
                    import java.util.function.Supplier

                    class Outer {
                        static class Box {
                            private String im(String s = '') { 'im' }
                            ${where == 'box' ? code : ''}
                        }
                        static class Sub extends Box {
                            ${where == 'sub' ? code : ''}
                        }
                        static class Other {
                            ${where == 'other' ? code : ''}
                        }
                        ${where == 'outer' ? code : ''}
                    }
                """, message
            }
        }

        // GROOVY-12610: dynamic dispatch reaches the method from a subclass in the nest
        // of its class, on a receiver of that subclass
        assertScript '''
            import java.util.function.Supplier

            class Outer {
                static class Box {
                    private String im(String s = '') { 'im' }
                    static class Nested extends Box {
                        def t1() { im() }
                        def t2() { this.im() }
                        def t3() { new Nested().im() }
                        def t4() { def c = { -> im() }; c() }
                    }
                }
                static class Sub extends Box {
                    def t1() { im() }
                    def t2() { this.im() }
                    def t3() { def c = { -> im() }; c() }
                    def t4() { Supplier<String> s = () -> im(); s.get() }
                }
            }
            def nested = new Outer.Box.Nested(), sub = new Outer.Sub()
            assert [nested.t1(), nested.t2(), nested.t3(), nested.t4()] == ['im'] * 4
            assert [sub.t1(), sub.t2(), sub.t3(), sub.t4()] == ['im'] * 4
        '''
        assertScript '''
            class Shape {
                private String helper() { 'helper' }
                static class Circle extends Shape {
                    String area() { helper() }
                }
            }
            assert new Shape.Circle().area() == 'helper'
        '''
    }

    // GROOVY-12510: as in dynamic Groovy, the declaring class may call it through
    // an instance of a subclass, and a private static method is found through a
    // subclass
    @Test
    void testCallToPrivateMethodOfSuperclassFromDeclaringClass() {
        assertScript '''
            import java.util.function.Supplier

            class Outer {
                static class Box {
                    String id = 'box'
                    private String im() { 'im:' + id }
                    private static String sm() { 'sm' }
                    static String test() {
                        def sub = new Sub()
                        def c = { -> sub.im() }
                        Supplier<String> s = () -> sub.im()
                        [sub.im(), c(), s.get(), sub.with { im() }, Sub.sm()].join(',')
                    }
                    static class Nested extends Box {
                        String test() { sm() + Nested.sm() }
                    }
                }
                static class Sub extends Box {
                    Sub() { id = 'sub' }
                    String test() { sm() + Sub.sm() }
                }
                static class Other {
                    static String test() { Sub.sm() }
                }
                static String test() { Sub.sm() }
            }
            assert Outer.Box.test() == 'im:sub,im:sub,im:sub,im:sub,sm'
            assert new Outer.Box.Nested().test() == 'smsm'
            assert new Outer.Sub().test() == 'smsm'
            assert Outer.Other.test() == 'sm'
            assert Outer.test() == 'sm'
        '''
    }

    // GROOVY-12510: through an instance of a subclass, dynamic Groovy finds a private
    // static method of the superclass only where the subclass is nested in it, as it
    // looks the method up in the outer class; elsewhere it throws MissingMethodException
    @Test
    void testCallToPrivateStaticMethodOfSuperclassThroughInstanceOfSubclass() {
        assertScript '''
            class Box {
                private static String sm() { 'sm' }
                static class Sub extends Box {
                    String test(Sub other) { other.sm() + new Sub().sm() }
                }
                static class Other {
                    static String test() { new Sub().sm() }
                }
            }
            assert new Box.Sub().test(new Box.Sub()) == 'smsm'
            assert Box.Other.test() == 'sm'
        '''

        for (code in ['static String test(Sub other) { other.sm() }', 'static String test(Sub other) { def c = { -> other.sm() }; c() }']) {
            for (where in ['sub', 'other']) {
                shouldFailWithMessages """
                    class Outer {
                        static class Box {
                            private static String sm() { 'sm' }
                        }
                        static class Sub extends Box {
                            ${where == 'sub' ? code : ''}
                        }
                        static class Other {
                            ${where == 'other' ? code : ''}
                        }
                    }
                """,
                'Cannot find matching method Outer$Sub#sm()'
            }
        }
    }

    /**
     * Calls a private method through a receiver whose static type declares it.
     * Run by the static compilation test; @TypeChecked dispatches these calls
     * dynamically, and the meta-class of a subclass offers no private method of
     * its superclass, so here they are only compiled.
     */
    protected static final String PRIVATE_METHOD_THROUGH_DECLARING_TYPE = '''
        class Outer {
            static class Box {
                String id = 'box'
                private String im() { 'im:' + id }
                static class Nested extends Box {
                    Nested() { id = 'nested' }
                    String viaSuper() { super.im() }
                    String viaCast() { ((Box) this).im() }
                }
            }
            static class Sub extends Box {
                Sub() { id = 'sub' }
                String viaSuper() { super.im() }
                String viaCast() { ((Box) this).im() }
            }
            static class Other {
                static String param(Box b) { b.im() }
            }
            static String param(Box b) { b.im() }
            static Box make() { new Sub() }
            static String result() { make().im() }
            static String coerced() { (new Sub() as Box).im() }
        }
        def sub = new Outer.Sub()
    '''

    /**
     * Calls a private method through a variable declared with its class, which
     * flow typing narrows to a subclass. Run by the static compilation test;
     * @TypeChecked calls the method dynamically, and the meta-class of a subclass
     * offers no private method of its superclass, so there each call is rejected.
     */
    protected static final String PRIVATE_METHOD_THROUGH_NARROWED_VARIABLE = '''
        class Outer {
            static class Box {
                String id = 'box'
                private String im() { 'im:' + id }
            }
            static class Sub extends Box {
                Sub() { id = 'sub' }
            }
            static class Other {
                static String local() { Box b = new Sub(); b.im() }
            }
            static String local() { Box b = new Sub(); b.im() }
            static String narrowed(Box b) { if (b instanceof Sub) { return b.im() }; null }
            static String closure() { Box b = new Sub(); def c = { -> b.im() }; c() }
        }
        def sub = new Outer.Sub()
    '''

    // GROOVY-12510
    @Test
    void testCallToPrivateMethodOfSuperclassThroughReceiverOfItsType() {
        assertScript PRIVATE_METHOD_THROUGH_DECLARING_TYPE
    }

    // GROOVY-12513: one call per script, so that each one is rejected
    @Test
    void testCallToPrivateMethodOfSuperclassThroughNarrowedVariable() {
        for (code in ['Box b = new Sub(); b.im()', 'if (p instanceof Sub) { p.im() }', 'Box b = new Sub(); def c = { -> b.im() }; c()']) {
            for (sibling in [true, false]) {
                shouldFailWithMessages """
                    class Outer {
                        static class Box {
                            private String im() { 'im' }
                        }
                        static class Sub extends Box {
                        }
                        static class Other {
                            static test(Box p) { ${sibling ? code : ''} }
                        }
                        static test(Box p) { ${sibling ? '' : code} }
                    }
                """,
                'Cannot find matching method Outer$Sub#im()'
            }
        }
    }

    /**
     * Uses a private method of Box through a variable declared as Box, which flow
     * typing narrows to Sub, in the place of {@code code}.
     */
    protected static String privateMethodOfNarrowedVariable(String code) {
        """
            import groovy.transform.stc.ClassTag

            class Outer {
                static class Box<T> {
                    String log = ''
                    private String plus(String s) { 'plus' + s }
                    private String negative() { 'negative' }
                    private String bitwiseNegate() { 'negate' }
                    private Box<T> next() { log += 'next'; this }
                    private String getAt(int i) { 'getAt' + i }
                    private void putAt(int i, String v) { log += 'putAt' + i + v }
                    private boolean isCase(Object o) { o == 'in' }
                    private void plusAssign(String s) { log += 'plusAssign' + s }
                    private Class<T> token(@ClassTag Class<T> type) { type }
                }
                static class Sub extends Box<String> {
                }
                static class Sub2 extends Sub {
                }
                static test() { Box<String> b = new Sub(); $code }
            }
        """
    }

    // GROOVY-12513: operators, a compiler-supplied @ClassTag token and a closure that
    // shares the variable with a later assignment; one use per script, so that each
    // one is rejected
    @Test
    void testPrivateOperatorMethodsThroughNarrowedVariable() {
        [
            'b + "x"'                                         : 'Cannot find matching method Outer$Sub#plus(java.lang.String)',
            'b++'                                             : 'Cannot find matching method Outer$Sub#next()',
            'b[1]'                                            : 'Cannot find matching method Outer$Sub#getAt(int)',
            'b += "y"'                                        : 'Cannot find matching method Outer$Sub#plus(java.lang.String)',
            'b.token()'                                       : 'Cannot find matching method Outer$Sub#token()',
            'def c = { -> b.plus("x") }; b = new Sub2(); c()' : 'The closure shared variable "b" has been assigned with various types and the method plus(java.lang.String) does not exist in the lowest upper bound of those types: Outer$Sub',
            'def c = { -> b + "y" }; b = new Sub2(); c()'     : 'The closure shared variable "b" has been assigned with various types and the method plus(java.lang.String) does not exist in the lowest upper bound of those types: Outer$Sub',
        ].each { code, message ->
            shouldFailWithMessages privateMethodOfNarrowedVariable(code), message
        }
    }

    // GROOVY-12513: static compilation also calls the method of -x and ~x dynamically
    @Test
    void testPrivateUnaryOperatorMethodsThroughNarrowedVariable() {
        shouldFailWithMessages privateMethodOfNarrowedVariable('-b'), 'Cannot find matching method Outer$Sub#negative()'
        shouldFailWithMessages privateMethodOfNarrowedVariable('~b'), 'Cannot find matching method Outer$Sub#bitwiseNegate()'
    }

    // GROOVY-12510: an enum constant body and an anonymous subclass are nested in
    // the declaring class, so they find the private method on their enclosing class
    @Test
    void testCallToPrivateMethodOfEnclosingClassFromNestedSubclass() {
        assertScript '''
            enum E {
                A {
                    String f() { helper() + this.helper() + [1].collect { helper() }.join() }
                }
                String f() { 'base' }
                private String helper() { 'h' }
            }
            assert E.A.f() == 'hhh'
        '''
        assertScript '''
            class Box {
                private String im() { 'im' }
                String test() {
                    new Box() {
                        String get() { im() + this.im() }
                    }.get()
                }
            }
            assert new Box().test() == 'imim'
        '''
    }

    // GROOVY-12510: javac and dynamic Groovy select the subclass method, because
    // the private method of the superclass is not a member of the subclass
    @Test
    void testPrivateMethodOfSuperclassIsNoOverloadThroughSubclass() {
        assertScript '''
            class Outer {
                static class Box {
                    private String m(String s) { 'Box.m(String)' }
                }
                static class Sub extends Box {
                    String m(Object o) { 'Sub.m(Object)' }
                }
                static String test() { new Sub().m('x') }
            }
            assert Outer.test() == 'Sub.m(Object)'
        '''
    }

    // GROOVY-12511: a nested class that extends its outer class does not inherit the
    // outer class's private method, so an unqualified call refers to the enclosing
    // instance, as in javac and dynamic Groovy
    @Test
    void testCallToPrivateMethodOfEnclosingClassUsesEnclosingInstance() {
        assertScript '''
            import java.util.function.Supplier

            class Box {
                String id = 'outer'
                private String im() { 'im:' + id }
                class Sub extends Box {
                    Sub() { id = 'sub' }
                    String implicit() { im() }
                    String explicit() { this.im() }
                    String viaClosure() { def c = { -> im() }; c() }
                    String viaLambda() { Supplier<String> s = () -> im(); s.get() }
                    String explicitInClosure() { def c = { -> this.im() }; c() }
                    class In {
                        String deeper() { im() }
                    }
                }
                List<String> anonymous() {
                    new Box() {
                        { id = 'anon' }
                        List<String> test() { [im(), this.im(), { -> im() }()] }
                    }.test()
                }
                String anonymousInClosure() {
                    def c = { -> new Box() { { id = 'anon' }; String test() { im() } }.test() }
                    c()
                }
            }
            def box = new Box()
            def sub = new Box.Sub(box)
            assert [sub.implicit(), sub.explicit(), sub.viaClosure(), sub.viaLambda(), sub.explicitInClosure()] == ['im:outer'] * 5
            assert new Box.Sub.In(sub).deeper() == 'im:outer'
            assert box.anonymous() == ['im:outer'] * 3
            assert box.anonymousInClosure() == 'im:outer'
        '''
    }

    /**
     * Calls a private method of Box, and an operator of Box, in code of Box
     * through a closure shared variable that is assigned two subclasses.
     */
    protected static final String PRIVATE_METHOD_OF_SHARED_VARIABLE_IN_DECLARING_CLASS = '''
        @groovy.transform.TypeChecked
        class Outer {
            static class Box {
                String id = 'box'
                private String im() { 'im:' + id }
                private String plus(String x) { 'plus:' + id + x }
                static String call() { Sub s = new Sub1(); def c = { -> s.im() }; s = new Sub2(); c() }
                static String operator() { Sub s = new Sub1(); def c = { -> s + 'x' }; s = new Sub2(); c() }
            }
            static class Sub extends Box { }
            static class Sub1 extends Sub { Sub1() { id = 'sub1' } }
            static class Sub2 extends Sub { Sub2() { id = 'sub2' } }
        }
    '''

    // GROOVY-12510: the second pass for a closure shared variable checks the call in
    // the class that makes it, here the declaring class of the private method
    @Test
    void testPrivateMethodOfClosureSharedVariableInDeclaringClass() {
        assertScript PRIVATE_METHOD_OF_SHARED_VARIABLE_IN_DECLARING_CLASS + '''
            assert Outer.Box.call() == 'im:sub2'
            assert Outer.Box.operator() == 'plus:sub2x'
        '''
    }

    // GROOVY-12510: a property's explicit private accessor is not inherited, and Verifier
    // generates no public one beside it; a generated accessor is still found
    @Test
    void testPrivateAccessorOfPropertyOfSuperclassThroughSubclass() {
        for (code in ['def s = new Sub(); s.setP("x")', 'new Sub().getQ()']) {
            def name = code.contains('setP') ? 'setP(java.lang.String)' : 'getQ()'
            shouldFailWithMessages """
                class Outer {
                    static class Box {
                        String p, q
                        private void setP(String v) { p = v }
                        private String getQ() { q }
                    }
                    static class Sub extends Box {
                    }
                    static class Other {
                        static test() { $code }
                    }
                }
            """,
            "Cannot find matching method Outer\$Sub#$name"
        }

        assertScript '''
            class Outer {
                static class Box {
                    String r = 'r'
                }
                static class Sub extends Box {
                }
                static class Other {
                    static test() { def s = new Sub(); s.setR('w'); s.getR() }
                }
            }
            assert Outer.Other.test() == 'w'
        '''
    }

    // GROOVY-12511: through a receiver other than "this", the private method of the
    // enclosing class is the method of that receiver's enclosing instance, as in dynamic
    // Groovy; in the declaring class itself it is the method of the receiver
    @Test
    void testCallToPrivateMethodOfEnclosingClassThroughOtherReceiverInInnerSubclass() {
        assertScript '''
            import java.util.function.Supplier

            class Box {
                String id
                Box(String id) { this.id = id }
                private String im() { 'im:' + id }
                class Sub extends Box {
                    Sub() { super('self') }
                    String implicit() { im() }
                    String explicit() { this.im() }
                    String qualified() { Sub.this.im() }
                    String onNew() { new Sub().im() }
                    String onOther(Sub other) { other.im() }
                    String inClosure(Sub other) { def c = { -> other.im() }; c() }
                    String inLambda(Sub other) { Supplier<String> s = () -> other.im(); s.get() }
                    String safe(Sub other) { other?.im() }
                    List<String> spread(List<Sub> others) { others*.im() }
                    class In {
                        String deeper(Sub other) { other.im() }
                    }
                }
                Sub make() { new Sub() }
                String inBox(Sub sub) { sub.im() + ',' + new Sub().im() }
            }
            def a = new Box('A'), b = new Box('B')
            def sa = a.make(), sb = b.make()
            assert [sa.implicit(), sa.explicit(), sa.qualified(), sa.onNew()] == ['im:A'] * 4
            assert [sa.onOther(sb), sb.onOther(sa)] == ['im:B', 'im:A']
            assert [sa.inClosure(sb), sa.inLambda(sb), sa.safe(sb)] == ['im:B'] * 3
            assert sa.safe(null) == null
            assert sa.spread([sb, sa]) == ['im:B', 'im:A']
            assert new Box.Sub.In(sa).deeper(sb) == 'im:B'
            assert a.inBox(sb) == 'im:self,im:self'
        '''
    }

    // GROOVY-12511: an extension method of the receiver is one it has, so a more specific
    // method of an outer class does not take its place, as in dynamic Groovy
    @Test
    void testExtensionMethodOfInnerSubclassBeforeMethodOfEnclosingInstance() {
        assertScript '''
            class Outer {
                boolean is(String s) { true }
                class Child extends Base {
                }
                Child make() { new Child() }
            }
            class Base {
                boolean test(Outer.Child c) { c.is('x') }
            }
            assert !new Base().test(new Outer().make())
        '''
    }

    // GROOVY-12511: a method that the receiver lacks but an outer class has is the method
    // of the receiver's enclosing instance, as in dynamic Groovy: also for a plain inner
    // class, a public method, "this" in a safe call, a closure delegate, a subclass of
    // the inner class and an operator; a method of the receiver itself comes first
    @Test
    void testCallToMethodOfEnclosingInstanceOfReceiver() {
        assertScript '''
            class Box {
                String id
                Box(String id) { this.id = id }
                private String im() { 'im:' + id }
                String om() { 'om:' + id }
                private String m(String s) { 'box:' + id }
                private String plus(String s) { 'plus:' + id + s }
                private String getAt(int i) { 'getAt:' + id + i }
                private boolean isCase(Object o) { id == 'B' }
                class Sub extends Box {
                    Sub(String id) { super(id) }
                    String m(Object o) { 'sub:' + id }
                    String safe(Object other) { if (other instanceof Sub) { return other?.im() }; null }
                    String safeThis() { this?.im() }
                    String delegate(Sub other) { other.with { im() } }
                    String own(Sub other) { other.m('x') }
                    String sub2(Sub2 other) { other.im() }
                    List<String> spread(Bag bag) { bag*.im() }
                    List operators(Sub other) { [other + 'x', other[2], 'q' in other] }
                }
                class Sub2 extends Sub {
                    Sub2() { super('sub2') }
                }
                class In {
                    List<String> other(In other) { [other.im(), other.om()] }
                }
                class Bag {
                    List<Sub> items
                    Iterator<Sub> iterator() { items.iterator() }
                }
                Sub sub() { new Sub('self') }
                Sub2 sub2() { new Sub2() }
                In in() { new In() }
                Bag bag(List<Sub> items) { new Bag(items: items) }
                String anonymous() {
                    def c = { -> new Box('anon') { String test() { def other = this; other.im() } }.test() }
                    c()
                }
            }
            def a = new Box('A'), b = new Box('B')
            def sa = a.sub(), sb = b.sub()
            assert sa.safe(sb) == 'im:B'
            assert sa.safeThis() == 'im:A'
            assert sa.delegate(sb) == 'im:B'
            assert sa.own(sb) == 'sub:self'
            assert sa.sub2(b.sub2()) == 'im:B'
            assert sa.spread(a.bag([sb, sa])) == ['im:B', 'im:A']
            assert sa.operators(sb) == ['plus:Bx', 'getAt:B2', true]
            assert a.in().other(b.in()) == ['im:B', 'om:B']
            assert a.anonymous() == 'im:A'
        '''
    }

    // GROOVY-12511: ++ and -- call next() or previous() of an enclosing instance of the
    // operand, as dynamic Groovy does; a compound assignment uses a *Assign method only of
    // the receiver itself, as dynamic Groovy does, and else the operator, here of the
    // enclosing instance
    @Test
    void testOperatorOfEnclosingInstanceOfReceiver() {
        assertScript '''
            class Box {
                String id
                Box(String id) { this.id = id }
                private Sub next() { new Sub('next:' + id) }
                private Sub previous() { new Sub('previous:' + id) }
                private Sub plus(String s) { new Sub('plus:' + id + s) }
                private void plusAssign(String s) { id = 'plusAssign:' + id + s }
                class Sub extends Box {
                    Sub(String id) { super(id) }
                    List<String> increments(Sub other) {
                        Sub a = other, b = other, c = other, d = other, self = this
                        Sub before = a++
                        ++b; c--; --d; self++
                        [before.id, a.id, b.id, c.id, d.id, self.id]
                    }
                    List<String> operands(Sub other) {
                        Sub[] array = [other, other]
                        array[0]++
                        Holder holder = new Holder()
                        holder.sub = other
                        holder.sub++
                        [array[0].id, holder.sub.id]
                    }
                    List<String> compound(Sub other) {
                        Sub a = other
                        a += 'x'
                        Sub[] array = [other]
                        array[0] += 'y'
                        [a.id, array[0].id, other.id]
                    }
                }
                class Holder {
                    Sub sub
                }
                Sub sub() { new Sub('self') }
            }
            def a = new Box('A'), b = new Box('B')
            def sa = a.sub(), sb = b.sub()
            assert sa.increments(sb) == ['self', 'next:B', 'next:B', 'previous:B', 'previous:B', 'next:A']
            assert sa.operands(sb) == ['next:B', 'next:B']
            assert sa.compound(sb) == ['plus:Bx', 'plus:By', 'self']
            assert a.id == 'A' && b.id == 'B'
        '''
    }

    // GROOVY-12511: a compound assignment uses a *Assign method only of the receiver
    // itself, as dynamic Groovy does, not a static one of an outer class
    @Test
    void testCompoundAssignmentWithAssignMethodOfOuterClass() {
        assertScript '''
            class Box {
                static String log = ''
                static void plusAssign(String s) { log += 'Box.plusAssign' }
                class Item {
                    String id
                    Item(String id) { this.id = id }
                    Item plus(String s) { new Item(id + s) }
                    List<String> test() {
                        Item item = new Item('i'), same = item
                        item += 'x'
                        [item.id, same.id, log]
                    }
                }
                List<String> test() { new Item('o').test() }
            }
            assert new Box().test() == ['ix', 'i', '']
        '''
    }

    // GROOVY-12511: x[i]++ and x[i] += v read x[i] with the getAt of an enclosing
    // instance of x, as dynamic Groovy does, and write it with the putAt of x
    @Test
    void testSubscriptUpdateWithGetAtOfEnclosingInstance() {
        assertScript '''
            class Box {
                int n
                Box(int n) { this.n = n }
                private int getAt(int i) { n + i }
                private String getAt(String s) { 'getAt:' + n + s }
                class Sub extends Box {
                    List stored = []
                    Sub(int n) { super(n) }
                    void putAt(int i, int v) { stored << v }
                    void putAt(String s, String v) { stored << v }
                    List test(Sub other) {
                        def read = other[0]
                        other[0]++
                        ++other[1]
                        other[1]--
                        other['s'] += 'x'
                        [read, other.stored]
                    }
                }
                Sub sub(int n) { new Sub(n) }
            }
            def a = new Box(1), b = new Box(10)
            assert a.sub(100).test(b.sub(1000)) == [10, [11, 12, 10, 'getAt:10sx']]
        '''
    }

    // GROOVY-12511: in a class created in a closure in an anonymous class created in a
    // closure, this.m() is called on the this object of the outer closure
    @Test
    void testCallToMethodOfEnclosingInstanceThroughClosureInAnonymousClass() {
        assertScript '''
            class Box {
                String id
                Box(String id) { this.id = id }
                private String im() { 'im:' + id }
                String test() {
                    def outer = { -> new Box('anon') { String test() { def inner = { -> this.im() }; inner() } }.test() }
                    outer()
                }
            }
            assert new Box('A').test() == 'im:A'
        '''
    }

    // GROOVY-12511: in a static method, an instance method of the class does not
    // stop the call from using an applicable static method of an outer class
    @Test
    void testCallToStaticMethodOfOuterClassFromStaticMethod() {
        assertScript '''
            class Outer {
                static String m(String s) { 'Outer.m(String)' }
                static String n(String s) { 'Outer.n(String)' }
                static class Inner {
                    String m(Object o) { 'Inner.m(Object)' }
                    static String n(Object o) { 'Inner.n(Object)' }
                    static List<String> test() { [m('x'), new Inner().m('x'), n('x')] }
                }
            }
            assert Outer.Inner.test() == ['Outer.m(String)', 'Inner.m(Object)', 'Inner.n(Object)']
        '''
    }

    // GROOVY-12511: the nearest enclosing instance with an applicable method is used,
    // as dynamic Groovy tries them from the nearest one out
    @Test
    void testCallToMethodOfNearestEnclosingInstance() {
        assertScript '''
            class Outer {
                String m(String s) { 'Outer.m(String)' }
                String n(String s) { 'Outer.n(String)' }
                class Middle {
                    String m(Object o) { 'Middle.m(Object)' }
                    String n(Integer i) { 'Middle.n(Integer)' }
                    class Inner {
                        List<String> test() { [this.m('x'), m('x'), n('x'), n(1)] }
                    }
                    List<String> test() { new Inner().test() }
                }
                List<String> test() { new Middle().test() }
            }
            assert new Outer().test() == ['Middle.m(Object)', 'Middle.m(Object)', 'Outer.n(String)', 'Middle.n(Integer)']
        '''
    }

    // GROOVY-12511: this.m() in an inner class may name a method of the enclosing
    // class, as in dynamic Groovy
    @Test
    void testCallToMethodOfEnclosingClassThroughThis() {
        assertScript '''
            class Box {
                String id = 'outer'
                String om() { 'om:' + id }
                private String im() { 'im:' + id }
                class In {
                    String test() { this.om() + ',' + this.im() }
                    String viaClosure() { def c = { -> this.om() + ',' + this.im() }; c() }
                }
            }
            def inner = new Box.In(new Box())
            assert inner.test() == 'om:outer,im:outer'
            assert inner.viaClosure() == 'om:outer,im:outer'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfSiblingClass() {
        assertScript '''
            class Outer {
                static class Box {
                    private static String sm() { 'sm' }
                    private String im() { 'im' }
                }
                static class Other {
                    static String test() { Box.sm() + new Box().im() }
                }
                class Inner {
                    String test() { Box.sm() + new Box().im() }
                }
                static String inner() { new Inner(new Outer()).test() }
            }
            assert Outer.Other.test() == 'smim'
            assert Outer.inner() == 'smim'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfInnerSiblingClass() {
        assertScript '''
            class Outer {
                class Box {
                    private String im() { 'im' }
                }
                class Other {
                    String test() { new Box().im() }
                }
                static String test() { new Other(new Outer()).test() }
            }
            assert Outer.test() == 'im'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfCousinAndNephewClass() {
        assertScript '''
            class Outer {
                static class P {
                    static class Deep {
                        static String test() { Q.p() + new Q().q() }
                    }
                    static String test() { Q.Deep.p() + new Q.Deep().q() }
                }
                static class Q {
                    private static String p() { 'Q.p' }
                    private String q() { 'Q.q' }
                    static class Deep {
                        private static String p() { 'Deep.p' }
                        private String q() { 'Deep.q' }
                    }
                }
            }
            assert Outer.P.Deep.test() == 'Q.pQ.q'
            assert Outer.P.test() == 'Deep.pDeep.q'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfSiblingEnumAndRecord() {
        assertScript '''
            class Outer {
                enum E {
                    ONE
                    private static String p() { 'E.p' }
                    private String q() { 'E.q' }
                }
                record R(String a) {
                    private static String p() { 'R.p' }
                    private String q() { 'R.q' + a }
                }
                static class Other {
                    static String test() { E.p() + E.ONE.q() + R.p() + new R('!').q() }
                }
            }
            assert Outer.Other.test() == 'E.pE.qR.pR.q!'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfSiblingClassFromClosureLambdaOrAnonymousClass() {
        assertScript '''
            import java.util.function.Supplier

            class Outer {
                static class Box {
                    private static String sm() { 'sm' }
                    private String im() { 'im' }
                }
                static class Other {
                    static String viaClosure() {
                        def c = { -> Box.sm() + new Box().im() }
                        c()
                    }
                    static String viaLambda() {
                        Supplier<String> s = () -> Box.sm() + new Box().im()
                        s.get()
                    }
                    static String viaAnonymousClass() {
                        new Object() {
                            String get() { Box.sm() + new Box().im() }
                        }.get()
                    }
                    static String viaDelegate() {
                        new Box().with { im() }
                    }
                }
            }
            assert Outer.Other.viaClosure() == 'smim'
            assert Outer.Other.viaLambda() == 'smim'
            assert Outer.Other.viaAnonymousClass() == 'smim'
            assert Outer.Other.viaDelegate() == 'im'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfSiblingClassWithDefaultArgument() {
        assertScript '''
            class Outer {
                static class Box {
                    private static String sm(String a, String b = 'b') { a + b }
                }
                static class Other {
                    static String test() { Box.sm('a') + Box.sm('c', 'd') }
                }
            }
            assert Outer.Other.test() == 'abcd'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfSiblingClassFromTrait() {
        assertScript '''
            class Outer {
                static class Box {
                    private static String sm() { 'sm' }
                }
                trait T {
                    String test() { Box.sm() }
                }
                static class U implements T {
                }
            }
            assert new Outer.U().test() == 'sm'
        '''
    }

    // GROOVY-12509
    @Test
    void testCallToPrivateMethodOfClassInAnotherNest() {
        shouldFailWithMessages '''
            class Box {
                private static String sm() { 'sm' }
            }
            class Other {
                static test() { Box.sm() }
            }
        ''',
        'Cannot find matching method java.lang.Class#sm() or static method Box#sm()'

        shouldFailWithMessages '''
            class Outer1 {
                static class Box {
                    private String im() { 'im' }
                }
            }
            class Outer2 {
                static test() { new Outer1.Box().im() }
            }
        ''',
        'Cannot find matching method Outer1$Box#im()'
    }

    // GROOVY-12509
    @Test
    void testPrivateMethodOfSiblingClassIsPreferredOverload() {
        assertScript '''
            class Outer {
                static class Base {
                    String m(Object o) { 'Base.m(Object)' }
                }
                static class Box extends Base {
                    private String m(String s) { 'Box.m(String)' }
                }
                static class Other {
                    static String test() { new Box().m('x') }
                }
            }
            assert Outer.Other.test() == 'Box.m(String)'
        '''
    }

    // GROOVY-12509
    @Test
    void testPrivateMethodOfSiblingDelegateIsPreferredOverOwnerMethod() {
        assertScript '''
            class Outer {
                static class Box {
                    private String n(String s) { 'Box.n' }
                }
                static class Other {
                    static String n(Object o) { 'Other.n' }
                    static String test() { new Box().with { n('x') } }
                }
            }
            assert Outer.Other.test() == 'Box.n'
        '''
    }

    @Test
    void testCallToPrivateInnerClassConstant() {
        assertScript '''
            class Outer {
                static class Inner {
                    private static int foo = 42
                }
                static main(args) { Inner.foo }
            }
        '''
    }

    @Test
    void testCallToPrivateOuterClassConstant() {
        assertScript '''
            class Outer {
                private static int foo = 42
                static class Inner {
                    private static void bar() { Outer.foo }
                }
            }
            new Outer.Inner()
        '''
    }

    @Test
    void testReferenceToInaccessiblePrivateMethod() {
        shouldFail shell, MultipleCompilationErrorsException, '''
            class Main {
                static main(args) { Peer.foo() }
            }
            class Peer {
                private static void foo() {}
            }
        '''
    }

    // GROOVY-6647
    @Test
    void testReferenceToInaccessiblePrivateConstructor() {
        shouldFailWithMessages '''
            class Main {
                private Main() {}
            }

            class Peer {
                def foo() { new Main() }
            }
        ''',
        'Cannot find matching constructor Main()'
    }

    // GROOVY-8509
    @Test
    void testCallProtectedFromClassInSamePackage() {
        assertScript '''
            class Foo {
                protected Foo() {}
                protected int m() { 123 }
            }
            class Bar {
                int test() {
                    new Foo().m()
                }
            }
            assert new Bar().test() == 123
        '''
    }

    // GROOVY-7862
    @Test
    void testCallProtectedMethodFromInnerClassInSeparatePackage() {
        assertScript '''
            import groovy.transform.stc.MethodCallsSTCTest.BaseWithProtected as Foo

            class Bar extends Foo {
                class Baz {
                    int test() {
                        m()
                    }
                }
                int test() {
                    new Baz().test()
                }
            }
            assert new Bar().test() == 1
        '''
    }

    // GROOVY-7063
    @Test
    void testCallProtectedMethodFromSubclassClosureInDifferentPackage() {
        assertScript '''
            import groovy.transform.stc.MethodCallsSTCTest.BaseWithProtected as Foo

            class Bar extends Foo {
                int baz() {
                    def c = {
                        m()
                    }
                    c.call()
                }
            }
            def bar = new Bar()
            assert bar.baz() == 1
        '''
    }

    // GROOVY-7264
    @Test
    void testCallProtectedMethodWithGenericTypes() {
        assertScript '''
            class Foo<T> {
                protected boolean m(T t) {
                    true
                }
            }
            class Bar extends Foo<Integer> {
                int baz() {
                    def c = {
                        m(123)
                    }
                    c.call() ? 1 : 0
                }
            }
            def bar = new Bar()
            assert bar.baz() == 1
        '''
    }

    // GROOVY-5175
    @Test
    void testCallMethodAcceptingArrayWithNull() {
        assertScript '''
            class Main {
                def bar(String[] s) {
                }
                def foo() {
                    bar(null)
                }
            }

            new Main()
        '''
    }

    // GROOVY-5175
    @Test
    void testCallMethodWithNull() {
        assertScript '''
            class Main {
                def bar(Date date) {
                }
                def foo() {
                    bar(null)
                }
            }

            new Main()
        '''
    }

    // GROOVY-5175
    @Test
    void testCallMethodWithNullAndAnotherParameter() {
        assertScript '''
            class Main {
                def bar(Date date1, Date date2) {
                }
                def foo() {
                    bar(null, new Date())
                }
            }

            new Main()
        '''
    }

    // GROOVY-5175
    @Test
    void testAmbiguousCallMethodWithNullAndAnotherParameter() {
        shouldFailWithMessages '''
            class Main {
                def bar(Date date1, Date date2) {
                }
                def bar(String str, Date date) {
                }
                def foo() {
                    bar(null, new Date())
                }
            }
        ''',
        'Reference to method is ambiguous'
    }

    // GROOVY-5175
    @Test
    void testDisambiguateCallMethodWithNullAndAnotherParameter() {
        assertScript '''
            class Main {
                def bar(Date date1, Date date2) {
                }
                def bar(String str, Date date) {
                }
                def foo() {
                    bar((Date)null, new Date())
                }
            }

            new Main()
        '''
    }

    @Test
    void testMethodCallWithDefaultParams() {
        assertScript '''
            class Support {
                Support(String name, String val, List arg=null, Set set = null, Date suffix = new Date()) {
                    "$name$val$suffix"
                }
            }
            new Support(null, null, null, null)
        '''
    }

    // GROOVY-5226
    @Test
    void testMethodCallArgumentUsingInstanceOf() {
        assertScript '''
            void foo(String str) { }
            def o
            if (o instanceof String) {
                foo(o)
            }
        '''
    }

    @Test
    void testShouldFindStaticMethod() {
        assertScript '''
            static String foo(String s) {
                'String'
            }
            foo('String')
        '''
    }

    @Test
    void testShouldFailWithNoMatchingMethod() {
        shouldFailWithMessages '''
            static String foo(String s) {
                'String'
            }
            static String foo(Integer s) {
                'Integer'
            }
            static String foo(Boolean s) {
                'Boolean'
            }
            ['foo',123,true].each { foo(it) }
        ''',
        'Cannot find matching method'
    }

    // GROOVY-5226
    @Test
    void testShouldNotFailWithExplicitCasts() {
        assertScript '''
            static String foo(String s) {
                'String'
            }
            static String foo(Integer s) {
                'Integer'
            }
            static String foo(Boolean s) {
                'Boolean'
            }
            ['foo',123,true].each {
                if (it instanceof String) {
                    foo((String) it)
                } else if (it instanceof Integer) {
                    foo((Integer) it)
                } else if (it instanceof Boolean) {
                    foo((Boolean) it)
                }
            }
        '''
    }

    // GROOVY-5226
    @Test
    void testShouldNotFailWithInstanceOfChecks() {
        assertScript '''
            static String foo(String s) {
                'String'
            }
            static String foo(Integer s) {
                'Integer'
            }
            static String foo(Boolean s) {
                'Boolean'
            }
            ['foo',123,true].each {
                if (it instanceof String) {
                    foo(it)
                } else if (it instanceof Integer) {
                    foo(it)
                } else if (it instanceof Boolean) {
                    foo(it)
                }
            }
        '''
    }

    // GROOVY-5226
    @Test
    void testShouldNotFailWithInstanceOfChecks2() {
        assertScript '''
            static String foo(String s) {
                'String'
            }
            static String foo(Integer s) {
                'Integer'
            }
            static String foo(Boolean s) {
                'Boolean'
            }
            ['foo',123,true].each { argument ->
                if (argument instanceof String) {
                    foo(argument)
                } else if (argument instanceof Integer) {
                    foo(argument)
                } else if (argument instanceof Boolean) {
                    foo(argument)
                }
            }
        '''
    }

    // GROOVY-5226
    @Test
    void testShouldFailWithMultiplePossibleMethods() {
        shouldFailWithMessages '''
            static String foo(String s) {
                'String'
            }
            static String foo(Integer s) {
                'Integer'
            }
            static String foo(Boolean s) {
                'Boolean'
            }
            ['foo',123,true].each {
                if (it instanceof String || it instanceof Integer || it instanceof Boolean) {
                    foo(it)
                }
            }
        ''',
        'foo'
    }

    // GROOVY-5226
    @Test
    void testShouldFailWithMultiplePossibleMethods2() {
        shouldFailWithMessages '''
            static String foo(String s) {
                'String'
            }
            static String foo(Integer s) {
                'Integer'
            }
            static String foo(Boolean s) {
                'Boolean'
            }
            ['foo',123,true].each { argument ->
                if (argument instanceof String || argument instanceof Integer || argument instanceof Boolean) {
                    foo(argument)
                }
            }
        ''',
        'foo'
    }

    // GROOVY-5703
    @Test
    void testShouldNotConvertStringToStringArray() {
        assertScript '''
            int printMsgs(String ... msgs) {
                int i = 0
                for(String s : msgs) { i++ }

                i
            }
            assert printMsgs('foo') == 1
            assert printMsgs('foo','bar') == 2
        '''
    }

    // GROOVY-5780
    @Test
    void testShouldNotConvertGStringToStringArray() {
        assertScript '''
            int printMsgs(String ... msgs) {
                int i = 0
                for(String s : msgs) { i++ }

                i
            }
            assert printMsgs("f${'o'}o") == 1
            assert printMsgs("${'foo'}","${'bar'}") == 2
        '''
    }

    // GROOVY-11371
    @Test
    void testShouldNotConvertIntegerArrayToIntArray() {
        shouldFailWithMessages '''
            def test(int[] ints) {
                Arrays.toString(ints)
            }
            test(new Integer[1]) // cannot convert null
        ''',
        'Cannot find matching method','test(java.lang.Integer[])'
    }

    @Test
    void testSAMWithExplicitParameter1() {
        assertScript '''
            public interface SAM {
                boolean run(String var1, Thread th);
            }

            static boolean foo(SAM sam) {
               sam.run("foo",  new Thread())
            }

            static def callSAM() {
                foo { str, th ->
                    str.toUpperCase().equals(th.getName())
                }
            }
        '''
    }

    // GROOVY-8241
    @Test
    void testSAMWithExplicitParameter2() {
        assertScript '''
            static boolean foo(java.util.function.Predicate<? super String> p) {
                p.test('bar')
            }

            foo { it -> it.toUpperCase(); return true }
        '''
    }

    // GROOVY-7061
    @Test
    void testSAMWithExplicitParameter3() {
        assertScript '''
            List<Integer> nums = [1, 2, 3, -2, -5, 6]
            Collections.sort(nums, { a, b -> a.abs() <=> b.abs() })
        '''
    }

    // GROOVY-7061
    @Test
    void testSAMWithExplicitParameter4() {
        assertScript '''
            def foo(List<String> strings) {
                strings.stream().filter { s -> s.length() < 10 }.toArray()
            }
            def words = ["orange", "sit", "test", "flabbergasted", "honorific"]
            foo(words)
        '''
    }

    // GROOVY-5226, GROOVY-11290
    @Test
    void testShouldFailBecauseVariableIsReassigned() {
        String foo = 'def foo(CharSequence cs) { }'

        shouldFailWithMessages foo + '''
            def it
            if (it instanceof String) {
                it = new Date()
                foo(it)
            }
        ''',
        'Cannot find matching method','#foo(java.util.Date)'

        shouldFailWithMessages foo + '''
            def bar(CharSequence cs) { }
            def it
            if (it instanceof CharSequence) {
                if (it instanceof String) {
                    it = new Date()
                    foo(it)
                }
                bar(it) // it is CharSequence or Date
            }
        ''',
        'Cannot find matching method','#foo(java.util.Date)',
        'Cannot find matching method','#bar(java.util.Date)'

        shouldFailWithMessages foo + '''
            def it = ~/regexp/
            if (it !instanceof String) {
                it = 123
                Integer.toHextString(it)
            } else { // cannot be String
                foo(it)
            }
        ''',
        'Cannot find matching method','#foo(java.util.regex.Pattern)'
    }

    // GROOVY-5226, GROOVY-11290
    @Test
    void testShouldNotFailEvenIfVariableIsReassigned() {
        String foobar = 'def foo(int i) { }\ndef bar(CharSequence cs) { }'

        assertScript foobar + '''
            def it = ""
            if (it instanceof String) {
                bar(it)
                it = 12
                foo(it)
            }
        '''

        assertScript foobar + '''
            def it = ""
            if (it instanceof CharSequence) {
                bar(it)
                if (it instanceof String) {
                    bar(it)
                    it = 12
                    foo(it)
                } else {
                    bar(it)
                }
            }
        '''
    }

    // GROOVY-5226, GROOVY-11290
    @Test
    void testShouldNotFailEvenIfVariableIsReassignedAndMultipleInstanceOf() {
        assertScript '''
            def foo(int i) { 'int' }
            def foo(Date d) { 'Date' }
            def it = ""
            if (it instanceof String) {
                it = 12
                foo(it)
                if (it !instanceof Date) {
                    foo(it)
                }
            }
        '''
    }

    @Test
    void testOneDefaultParam() {
        assertScript '''
            String m(String val = 'hello') {
                return val.toUpperCase()
            }
            assert m() == 'HELLO'
            assert m('bye') == 'BYE'
        '''
    }

    @Test
    void testOneDefaultParamWithWrongArgType() {
        shouldFailWithMessages '''
            String m(String val = 'hello') {
                return val.toUpperCase()
            }
            assert m(123) == 'HELLO'
        ''',
        '#m(int)'
    }

    @Test
    void testOneDefaultParamAndOneWithout() {
        assertScript '''
            String m(String val = 'hello', int append) {
                return val.toUpperCase() + append
            }
            assert m(1) == 'HELLO1'
            assert m('bye',2) == 'BYE2'
        '''
    }

    @Test
    void testOneDefaultParamAndOneWithoutWithWrongArgType() {
        shouldFailWithMessages '''
            String m(String val = 'hello', int append) {
                return val.toUpperCase() + append
            }
            m('test', new Object())
        ''',
        'm(java.lang.String, java.lang.Object)'
    }

    @Test
    void testMultipleDefaultArgs() {
        assertScript '''
            String m(String first = 'first', String second, String third = 'third') {
                return first.toUpperCase() + ' ' + second.toUpperCase() + ' ' + third.toUpperCase()
            }
            assert m('hello') == 'FIRST HELLO THIRD'
        '''
    }

    @Test
    void testMultipleDefaultArgsWithMixedTypes() {
        assertScript '''
            String m(String first = 'first', int second, String third = 'third') {
                return first.toUpperCase() + ' ' + second + ' ' + third.toUpperCase()
            }
            assert m(123) == 'FIRST 123 THIRD'
            assert m('f',123) == 'F 123 THIRD'
            assert m('f',123,'s') == 'F 123 S'
        '''
    }

    @Test
    void testMultipleDefaultArgsWithMixedTypesAndTooManyArgs() {
        shouldFailWithMessages '''
            String m(String first = 'first', int second, String third = 'third') {
                return first.toUpperCase() + ' ' + second + ' ' + third.toUpperCase()
            }
            m('f',123,'s', 'too many args')
        ''',
        '#m(java.lang.String, int, java.lang.String, java.lang.String)'
    }

    @Test
    void testMultipleDefaultArgsWithMixedTypesAndWrongType() {
        shouldFailWithMessages '''
            String m(String first = 'first', int second, String third = 'third') {
                return first.toUpperCase() + ' ' + second + ' ' + third.toUpperCase()
            }
            m('hello') // no value set for "second"
        ''',
        '#m(java.lang.String)'
    }

    @Test
    void testShouldNotFailWithAmbiguousMethodSelection() {
        assertScript '''
            StringBuffer sb = new StringBuffer()
            sb.append('foo')
        '''
    }

    // GROOVY-10362
    @Test
    void testShouldNotFailWithAmbiguousMethodSelection2() {
        assertScript '''
            interface I1<T, U, V extends T> {
                U m(U u, V v)
            }
            interface I2<W extends Boolean, X> extends I1<W, W, W   > {
            }
            interface I3<Y                   > extends I2<Boolean, Y> {
            }
            interface I4<Z extends Number    > extends I3<Z         > {
            }
            class C10362 implements I4<Integer> {
                Boolean m(Boolean x, Boolean y) { x == y }
            }
            abstract class D10362<T1 extends Integer, T2 extends T1> extends C10362 {
            }

            C10362 x = new D10362<Integer,Integer>() {}
            x.m(true, false) // Cannot choose between [Boolean C#m(Boolean,Boolean), U I1#m(U,V)]
        '''
    }

    @Test
    void testShouldBeAbleToCallMethodUsingDoubleWithDoubleFloatLongIntShortOrByte() {
        assertScript '''
            double square(double x) { x*x }
            assert square(2.0d) == 4.0d
            assert square(2.0f) == 4.0d
            assert square(2L) == 4.0d
            assert square(2) == 4.0d
            assert square((short)2) == 4.0d
            assert square((byte)2) == 4.0d
        '''
    }

    @Test
    void testShouldNotBeAbleToCallMethodUsingFloatWithDouble() {
        shouldFailWithMessages '''
            float square(float x) { x*x }
            assert square(2.0d) == 4.0d
        ''',
        '#square(double)'
    }

    @Test
    void testShouldNotBeAbleToCallMethodUsingLongWithFloatOrDouble() {
        shouldFailWithMessages '''
            float square(long x) { x*x }
            assert square(2.0d) == 4.0d
            assert square(2.0f) == 4.0d
        ''',
        '#square(double)', '#square(float)'
    }

    @Test
    void testShouldNotAllowMethodCallFromStaticInitializer() {
        shouldFailWithMessages '''
            class Foo {
                void instanceMethod() {}
                static {
                    instanceMethod()
                }
            }
            new Foo()
        ''',
        'Non-static method Foo#instanceMethod cannot be called from static context'
    }

    @Test
    void testShouldNotAllowMethodCallFromStaticMethod() {
        shouldFailWithMessages '''
            class Foo {
                void instanceMethod() {}
                static void staticMethod() {
                    instanceMethod()
                }
            }
            Foo.staticMethod()
        ''',
        'Non-static method Foo#instanceMethod cannot be called from static context'
    }

    @Test
    void testShouldNotAllowMethodCallFromStaticField() {
        shouldFailWithMessages '''
            class Foo {
                boolean instanceMethod() {}
                static FOO = instanceMethod()
            }
            new Foo()
        ''',
        'Non-static method Foo#instanceMethod cannot be called from static context'
    }

    // GROOVY-5495
    @Test
    void testShouldFindMethodFromSuperInterface() {
        assertScript '''
            class ClassUnderTest {
                void methodFromString(SecondInterface si) {
                    si.methodFromSecondInterface()
                    si.methodFromFirstInterface()
                }
            }

            interface FirstInterface {
                void methodFromFirstInterface()
            }

            interface SecondInterface extends FirstInterface {
                void methodFromSecondInterface()
            }

            new ClassUnderTest()
        '''
    }

    @Test
    void testShouldNotBeAmbiguousCall() {
        assertScript '''
            (0..10).find { int x -> x < 5 }
        '''
    }

    @Test
    void testEqualsCalledOnInterface() {
        assertScript '''
            Serializable ser = (Serializable) new Integer(1)
            if (ser !=null) { // ser.equals(null)
                println 'ok'
                int hash = ser.hashCode()
                String str = ser.toString()
                try {
                    ser.notify()
                } catch (e) {}
                try {
                    ser.notifyAll()
                } catch (e) {}

                try {
                    ser.wait()
                } catch (e) {}
            }
        '''
    }

    // GROOVY-5534
    @Test
    void testSafeDereference() {
        assertScript '''
            def foo() {
               File bar
               bar?.name
            }
            assert foo() == null
        '''
    }

    // GROOVY-5540
    @Test
    void testChoosePublicMethodInHierarchy() {
        assertScript '''import groovy.transform.stc.MethodCallsSTCTest.Child2
            class Foo {
                int delegate() {
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        def md = node.rightExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                        assert md.declaringClass.nameWithoutPackage == 'MethodCallsSTCTest$ChildWithPublic'
                    })
                    int res = new Child2().m()
                    res
                }
            }
            assert new Foo().delegate() == 2
        '''
    }

    // GROOVY-5580
    @Test
    void testGetNameAsPropertyFromSuperInterface() {
        assertScript '''
            interface Upper { String getName() }
            interface Lower extends Upper {}
            String foo(Lower impl) {
                impl.name // getName() called with the property notation
            }
            assert foo({ 'bar' } as Lower) == 'bar'
        '''
    }

    @Test
    void testGetNameAsPropertyFromSuperInterfaceUsingConcreteImpl() {
        assertScript '''
            interface Upper { String getName() }
            interface Lower extends Upper {}
            class Foo implements Lower { String getName() { 'bar' } }
            String foo(Foo impl) {
                impl.name // getName() called with the property notation
            }
            assert foo(new Foo()) == 'bar'
        '''
    }

    @Test
    void testGetNameAsPropertyFromSuperInterfaceUsingConcreteImplSubclass() {
        assertScript '''
            interface Upper { String getName() }
            interface Lower extends Upper {}
            class Foo implements Lower { String getName() { 'bar' } }
            class Bar extends Foo {}
            String foo(Bar impl) {
                impl.name // getName() called with the property notation
            }
            assert foo(new Bar()) == 'bar'
        '''
    }

    @Test
    void testIsGetterAsPropertyFromSuperInterface() {
        assertScript '''
            interface Upper { boolean isBar() }
            interface Lower extends Upper {}
            boolean foo(Lower impl) {
                impl.bar // isBar() called with the property notation
            }
            assert foo({ true } as Lower)
        '''
    }

    @Test
    void testIsGetterAsPropertyFromSuperInterfaceUsingConcreteImpl() {
        assertScript '''
            interface Upper { boolean isBar() }
            interface Lower extends Upper {}
            class Foo implements Lower { boolean isBar() { true } }
            boolean foo(Foo impl) {
                impl.bar // isBar() called with the property notation
            }
            assert foo(new Foo())
        '''
    }

    @Test
    void testIsGetterAsPropertyFromSuperInterfaceUsingConcreteImplSubclass() {
        assertScript '''
            interface Upper { boolean isBar() }
            interface Lower extends Upper {}
            class Foo implements Lower { boolean isBar() { true } }
            class Bar extends Foo {}
            boolean foo(Bar impl) {
                impl.bar // isBar() called with the property notation
            }
            assert foo(new Bar())
        '''
    }

    // GROOVY-5580: getName variant
    @Test
    void testGetNameFromSuperInterface() {
        assertScript '''
            interface Upper { String getName() }
            interface Lower extends Upper {}
            String foo(Lower impl) {
                impl.getName()
            }
            assert foo({ 'bar' } as Lower) == 'bar'
        '''
    }

    @Test
    void testGetNameFromSuperInterfaceViaConcreteType1() {
        assertScript '''
            interface Upper { String getName() }
            interface Lower extends Upper {}
            class Foo implements Lower { String getName() { 'bar' } }
            String foo(Foo impl) {
                impl.getName()
            }
            assert foo(new Foo()) == 'bar'
        '''
    }

    @Test
    void testGetNameFromSuperInterfaceViaConcreteType2() {
        assertScript '''
            interface Upper { String getName() }
            interface Lower extends Upper {}
            class Foo implements Lower { String getName() { 'bar' } }
            class Bar extends Foo {}
            String foo(Bar impl) {
                impl.getName()
            }
            assert foo(new Bar()) == 'bar'
        '''
    }

    @Test
    void testSpreadArgsRestrictedInNonStaticMethodCall() {
        // GROOVY-10597
        assertScript '''
            def m(int i, String... strings) {
                '' + i + strings.join('')
            }
            List<String> strings() {['3','4']}
            assert m(1, '2', *strings(), '5') == '12345'
        '''

        // GROOVY-11572
        def err = shouldFail '''
            def m(String... strings) {
                strings?.join('')
            }
            def str = m(*1)
        '''
        assert err =~ 'Cannot spread the type java.lang.Integer with value 1'

        shouldFailWithMessages '''
            def foo(String one, String... zeroOrMore) {
            }
            def bar(String[] strings) {
                foo(*strings)
            }
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time'

        shouldFailWithMessages '''
            def foo(String a, String b, int c, double d, double e) {
            }
            def bar(String[] strings, int i, double[] numbers) {
                foo(*strings, i, *numbers)
            }
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time',
        'Cannot find matching method '
    }

    @Test
    void testSpreadArgsRestrictedInStaticMethodCall() {
        // GROOVY-10597
        assertScript '''
            static m(int i, String... strings) {
                return '' + i + strings.join('')
            }
            List<String> strings = ['3','4']
            assert m(1,'2',*strings,'5') == '12345'
        '''

        shouldFailWithMessages '''
            static foo(String one, String... zeroOrMore) {
            }
            static bar(String[] strings) {
                foo(*strings)
            }
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time'

        shouldFailWithMessages '''
            static foo(String a, String b, int c, double d, double e) {
            }
            static bar(String[] strings, int i, double[] numbers) {
                foo(*strings, i, *numbers)
            }
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time',
        'Cannot find matching method '
    }

    @Test
    void testSpreadArgsRestrictedInConstructorCall() {
        // GROOVY-10597
        assertScript '''
            class Foo {
                Foo(String one, String... zeroOrMore) {
                    String result = one + zeroOrMore.join('')
                    assert result == 'ABC'
                }
            }
            new Foo('A', *['B'], 'C')
        '''

        shouldFailWithMessages '''
            class Foo {
                Foo(String one, String... zeroOrMore) {
                }
            }
            new Foo(*['A','B'])
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time'

        shouldFailWithMessages '''
            class Foo {
                Foo(String a, String b) {
                }
            }
            new Foo(*['A','B'])
        ''',
        'Cannot find matching constructor Foo(',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time'
    }

    @Test
    void testSpreadArgsRestrictedInClosureCall() {
        // GROOVY-10597
        assertScript '''
            def closure = { String one, String... zeroOrMore ->
                return one + zeroOrMore.join('')
            }
            String result = closure('A', *['B','C'])
            assert result == 'ABC'
        '''

        shouldFailWithMessages '''
            def closure = { String one, String... zeroOrMore -> }
            def strings = ['A','B','C']
            closure(*strings)
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time'

        shouldFailWithMessages '''
            def closure = { String a, String b, String c -> }
            def strings = ['A','B','C']
            closure(*strings)
        ''',
        'The spread operator cannot be used as argument of method or closure calls with static type checking because the number of arguments cannot be determined at compile time',
        'Cannot call closure that accepts [java.lang.String, java.lang.String, java.lang.String] with '
    }

    // GROOVY-8488
    @Test
    void testBigDecimalLiteralArgument() {
        assertScript '''
            def m1(double d) { Double.valueOf(d) }
            def m2(float f) { Float.valueOf(f) }
            assert m1(1.0) == 1.0d
            assert m2(1.0) == 1.0f
        '''

        shouldFailWithMessages '''
            class Foo {
                def m1(long l) { Long.valueOf(l) }
                def m2(int i) { new Integer(i) }
                void test() {
                    m1(1.0)
                    m2(1.0)
                }
            }
        ''',
        'Cannot find matching method Foo#m1(java.math.BigDecimal)',
        'Cannot find matching method Foo#m2(java.math.BigDecimal)'

        shouldFailWithMessages '''
            class Foo {
                def m1(long l) { Long.valueOf(l) }
                def m2(int i) { new Integer(i) }
                void test() {
                    m1(1g)
                    m2(1g)
                }
            }
        ''',
        'Cannot find matching method Foo#m1(java.math.BigInteger)',
        'Cannot find matching method Foo#m2(java.math.BigInteger)'
    }

    @Test
    void testBoxingShouldCostMore() {
        assertScript '''
            int foo(int x) { 1 }
            int foo(Integer x) { 2 }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                lookup('mce').each {
                    def call = it.expression
                    def target = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                    assert target.parameters[0].type == int_TYPE
                }
            })
            int bar() {
                mce: foo(1)
            }
            bar()
            // commented out the next line because this is something
            // the dynamic runtime cannot ensure
            //assert bar() == 1
        '''
    }

    // GROOVY-5645
    @Test
    void testSuperCallWithVargs() {
        assertScript '''
            class Base {
                int foo(int x, Object... args) { 1 }
                int foo(Object... args) { 2 }
            }
            class Child extends Base {
                void bar() {
                    assert foo(1, 'a') == 1
                    super.foo(1, 'a') == 1
                }
            }
            new Child().bar()
        '''
    }

    @Test
    void testVargsSelection1() {
        assertScript '''
            int foo(int x, Object... args) { 1 }
            int foo(Object... args) { 2 }
            assert foo(1) == 1
            assert foo() == 2
            assert foo(1,2) == 1
        '''
    }

    @Test
    void testVargsSelection2() {
        assertScript '''
            int sum(int x) { 1 }
            int sum(int... args) {
                0
            }
            assert sum(1) == 1
        '''
    }

    @Test
    void testVargsSelection3() {
        assertScript '''
            int sum(int x) { 1 }
            int sum(int y, int... args) {
                0
            }
            assert sum(1) == 1
        '''
    }

    // GROOVY-6147
    @Test
    void testVargsSelection4() {
        assertScript '''
            int select(Object a, String s) { 1 }
            int select(Object a, String s, Object[] args) { 2 }
            def o = new Date()
            def s = 'String'
            @ASTTest(phase=INSTRUCTION_SELECTION,value={
                def method = node.rightExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                assert method.name == 'select'
                assert method.parameters.length==2
            })
            def result = select(o,s)
            assert result == 1
        '''
    }

    // GROOVY-6195
    @Test
    void testVargsSelection5() {
        assertScript '''
            def list = ['a', 'b', 'c']
            Object[] arr = list.toArray()
            println arr
        '''
    }

    // GROOVY-6235
    @Test
    void testVargsSelection6() {
        assertScript '''import org.codehaus.groovy.classgen.asm.sc.support.Groovy6235SupportSub as Support
            def b = new Support()
            assert b.overload() == 1
            assert b.overload('a') == 1
            assert b.overload('a','b') == 2
        '''
    }

    // GROOVY-6646
    @Test
    void testVargsSelection7() {
        assertScript '''
            def foo(Class... cs) { "Classes" }
            def foo(String... ss) { "Strings" }

            assert foo(List, Map) == "Classes"
            assert foo("2","1") == "Strings"
        '''
        assertScript '''
            def foo(Class<?>... cs) { "Classes" }
            def foo(String... ss) { "Strings" }

            assert foo(List, Map) == "Classes"
            assert foo("2","1") == "Strings"
        '''
    }

    // GROOVY-8737
    @Test
    void testVargsSelection8() {
        String methods = '''
            String m(String key, Object[] args) {
                "key=$key, args=$args"
            }
            String m(String key, Object[] args, Object[] parts) {
                "key=$key, args=$args, parts=$parts"
            }
            String m(String key, Object[] args, String[] names) {
                "key=$key, args=$args, names=$names"
            }
        '''
        assertScript methods + '''
            String result = m( 'hello', new Object[]{'world'} ) // exact match for m(String,Object[])
            assert result == 'key=hello, args=[world]'
        '''
        assertScript methods + '''
            String result = m( 'hello', new String[]{'world'} )
            assert result == 'key=hello, args=[world]'
        '''
        assertScript methods + '''
            String result = m( "${'hello'}", 'world' )
            assert result == 'key=hello, args=[world]'
        '''
        assertScript methods + '''
            String result = m( 'hello', 'world' )
            assert result == 'key=hello, args=[world]'
        '''

        assertScript methods + '''
            String result = m( 'hello', new String[]{'there'}, 'Steve' )
            assert result == 'key=hello, args=[there], names=[Steve]'
        '''
    }

    // GROOVY-11053
    @Test
    void testVargsSelection9() {
        assertScript '''
            @Grab('org.apache.commons:commons-lang3:3.11')
            import org.apache.commons.lang3.ArrayUtils
import static groovy.test.GroovyAssert.shouldFail

            byte[] one = new byte[1]
            byte[] oneAlso = ArrayUtils.removeAll(one)
            byte[] none = ArrayUtils.removeAll(one, 0)

            assert none.length == 0
            assert oneAlso.length == 1
        '''
    }

    // GROOVY-5525
    @Test
    void testShouldFindArraysCopyOf() {
        assertScript '''
            class CopyOf {
                public static void main(String[] args) {
                    def copy = Arrays.copyOf(args, 1)
                    assert copy.length == 1
                }
            }
        '''
    }

    // GROOVY-5702
    @Test
    void testShouldFindInterfaceMethod() {
        assertScript '''
            interface OtherCloseable {
                void close()
            }

            abstract class MyCloseableChannel implements OtherCloseable {  }

            class Test {
                static void test(MyCloseableChannel mc) {
                    mc?.close()
                }
            }

            Test.test(null)
        '''
    }

    @Test
    void testShouldFindInheritedInterfaceMethod() {
        assertScript '''
            interface Top { void foo() }
            interface Middle extends Top {}
            interface Bottom extends Middle {}

            void test(Bottom b) {
               b.foo()
            }
        '''
    }

    @Test
    void testShouldFindInheritedInterfaceMethod2() {
        assertScript '''
            interface Top { int foo(int i) }
            interface Middle extends Top { int foo(String s) }
            interface Bottom extends Middle {}

            void test(Bottom b) {
                b.foo(123)
            }
        '''
    }

    @Test
    void testShouldFindInheritedInterfaceMethod3() {
        assertScript '''
            interface Top { int foo(int i) }
            interface Middle extends Top { }
            interface Bottom extends Middle { int foo(String s) }

            void test(Bottom b) {
                b.foo(123)
            }
        '''
    }

    @Test
    void testShouldFindInheritedInterfaceMethod4() {
        assertScript '''
            interface Top { int foo(int i) }
            interface Middle extends Top { int foo(String s) }
            abstract class Bottom implements Middle {}

            int test(Bottom b) {
                b.foo(123)
            }
            def bot = new Bottom() {
                int foo(int i) { 1 }
                int foo(String s) { 2 }
            }
            assert test(bot) == 1
        '''
    }

    @Test
    void testShouldFindInheritedInterfaceMethod5() {
        assertScript '''
            interface Top { int foo(int i) }
            interface Middle extends Top { }
            abstract class Bottom implements Middle { abstract int foo(String s) }

            int test(Bottom b) {
                b.foo(123)
            }
            def bot = new Bottom() {
                int foo(int i) { 1 }
                int foo(String s) { 2 }
            }
            assert test(bot) == 1
        '''
    }

    // GROOVY-9890
    @Test
    void testShouldFindInheritedInterfaceDefaultMethod() {
        assertScript '''
            class Impl implements bugs.groovy9890.Face {
                @Override def foo(String s) {
                    return s
                }
                // abstract def foo(long n)
            }
            void test() {
                def result = new Impl().foo(42L)
                assert result.class == Long.class
            }
            test()
        '''
    }

    // GROOVY-9890
    @Test
    void testShouldFindInheritedInterfaceDefaultMethodJava() {
        assertScript '''
            void test() {
                def result = new bugs.groovy9890.ImplJ().foo(42L)
                assert result.class == Long.class
            }
            test()
        '''
    }

    // GROOVY-5743
    @Test
    void testClosureAsParameter() {
        assertScript '''
            Integer a( String s, Closure<Integer> b ) {
                b( s )
            }

            assert a( 'tim' ) { 0 } == 0
        '''
    }

    // GROOVY-5743
    @Test
    void testClosureAsParameterWithDefaultValue() {
        assertScript '''
            Integer a( String s, Closure<Integer> b = {String it -> it.length()}) {
                b( s )
            }

            assert a( 'tim' ) == 3
        '''
    }

    // GROOVY-5712
    @Test
    void testClassForNameVsCharsetForName() {
        assertScript '''import java.nio.charset.Charset
            Charset charset = Charset.forName('UTF-8')
            assert charset instanceof Charset
        '''
    }

    // GROOVY-10939
    @Test
    void testClassHashCodeVsObjectHashCode() {
        assertScript '''
            int h = this.getClass().hashCode()
        '''
    }

    // GROOVY-12577
    @Test
    void testCallClassMethodFromStaticContext() {
        assertScript '''
            class E {
                static class N {
                    static String n() { getSimpleName() + ':' + toString() }
                }
                static String sf = toString()
                static String sb
                static {
                    sb = getSimpleName() + ':' + getName()
                }
                static String sm() {
                    toString() + ':' + getSimpleName() + ':' + isInstance(new E())
                }
            }

            assert E.N.n() == 'N:class E$N'
            assert E.sf == 'class E'
            assert E.sb == 'E:E'
            assert E.sm() == 'class E:E:true'
        '''
    }

    // GROOVY-12577
    @Test
    void testCallClassMethodFromClosureInStaticContext() {
        assertScript '''
            import java.util.function.Supplier

            class E {
                static String sf = { -> getSimpleName() }()
                static String sc() {
                    def c = { -> getSimpleName() + ':' + { -> getName() }() }
                    c()
                }
                static String sl() {
                    Supplier<String> s = () -> getSimpleName()
                    s.get()
                }
            }

            assert E.sf == 'E'
            assert E.sc() == 'E:E'
            assert E.sl() == 'E'
        '''
    }

    // GROOVY-10341
    @Test
    void testCallAbstractSuperMethod() {
        shouldFailWithMessages '''
            abstract class Foo {
                abstract def m()
            }
            class Bar extends Foo {
                @Override
                def m() {
                    super.m()
                }
            }
        ''',
        'Abstract method m() cannot be called directly'
    }

    // GROOVY-5810
    @Test
    void testCallStaticSuperMethod() {
        assertScript '''
            class Top {
                static boolean called = false
                public static foo() {
                    called = true
                }
            }

            class Bottom extends Top {
                public static foo() {
                    super.foo()
                }
            }
            Bottom.foo()
            assert Top.called
        '''
    }

    @Test
    void testShouldFindSetProperty() {
        assertScript '''
            class Foo {
                int p
                void m() {
                    this.setProperty('p', 1)
                }
            }
            def o = new Foo()
            o.m()
            assert o.p == 1
        '''
    }

    // GROOVY-5888
    @Test
    void testStaticContext1() {
        assertScript '''
            class Foo {
                static List p = 'a,b,c'.split(/,/)*.trim()
            }
            assert Foo.p == ['a','b','c']
        '''
    }

    // GROOVY-11195
    @Test
    void testStaticContext2() {
        assertScript '''
            class Foo {
                static String p = this.getName() // instance method of Class
            }
            assert Foo.p == 'Foo'
        '''
    }

    // GROOVY-12654
    @Test
    void testStaticContext3() {
        assertScript '''
            class Foo {
                static String p = getName() // instance method of Class
                static String m() { getSimpleName() }
                static String s() { toString() }
                static boolean b(Object o) { isInstance(o) }
                static String c(Class type) { getName() }
                static class Bar {
                    static String m() { getName() }
                }
            }
            assert Foo.p == 'Foo'
            assert Foo.m() == 'Foo'
            assert Foo.s() == 'class Foo'
            assert Foo.b(new Foo()) && !Foo.b('x')
            assert Foo.c(String) == 'Foo'
            assert Foo.Bar.m() == 'Foo$Bar'
        '''
    }

    // GROOVY-10720
    @Test
    void testOverloadedMethodWithArray() {
        assertScript '''
            Double[] array = new Double[1]
            def stream = Arrays.stream(array) //stream(T[])
            assert stream.map(d -> 'string')[0] == 'string'
        '''
    }

    // GROOVY-5883, GROOVY-6270
    @Test
    void testClosureUpperBound() {
        assertScript '''
            class Test<T> {
                def map(Closure<T> mapper) { 1 }
                def m1(Closure<Boolean> predicate) {
                    map { T it -> return predicate(it) ? it : null }
                }
                def m2(Closure<Boolean> predicate) {
                    map { T it -> return predicate(it) ? it : (T) null }
                }
                def m3(Closure<Boolean> predicate) {
                    Closure<T> c = { T it -> return predicate(it) ? it : null }
                    map(c)
                }
            }
            def t = new Test<String>()
            assert t.m1{true} == 1
            assert t.m2{true} == 1
            assert t.m3{true} == 1
        '''
    }

    // GROOVY-6569, GROOVY-6528
    @Test
    void testMoreExplicitErrorMessageOnStaticMethodNotFound() {
        shouldFailWithMessages '''
            Double.isFiniteMissing(2.0d)
        ''',
        'Cannot find ',' static method java.lang.Double#isFiniteMissing(double)'

        shouldFailWithMessages '''
            String.doSomething()
        ''',
        'Cannot find ',' static method java.lang.String#doSomething()'
    }

    // GROOVY-6776
    @Test
    void testPrimtiveParameterAndNullArgument() {
        shouldFailWithMessages '''
            def foo(int i){}
            def bar() {
                foo null
            }
            bar()
        ''',
        '#foo(int) with arguments [<unknown parameter type>]'
    }

    // GROOVY-6751
    @Test
    void testMethodInBothInterfaceAndSuperclass1() {
        assertScript '''
            interface Face {
              Object getProperty(String s)
            }
            class Impl implements Face { // implemented in groovy.lang.GroovyObject
            }

            try {
                Impl impl = new Impl()
                impl.getProperty('xx')
            }
            catch(MissingPropertyException expected) {
            }
        '''
    }

    // GROOVY-11341
    @Test
    void testMethodInBothInterfaceAndSuperclass2() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            new File(parentDir, 'p').mkdir()

            def a = new File(parentDir, 'p/A.java')
            a.write '''package p;
                public interface A {
                    Object getValue();
                }
            '''
            def b = new File(parentDir, 'p/B.java')
            b.write '''package p;
                public class B {
                    public Long getValue() { return 21L; }
                }
            '''
            def c = new File(parentDir, 'p/C.java')
            c.write '''package p;
                public class C extends B implements A {
                    // public bridge Object getValue() { ... }
                }
            '''
            def d = new File(parentDir, 'D.groovy')
            d.write '''
                def pojo = new p.C()
                Long value = pojo.getValue() // Cannot assign value of type Object to variable of type Long
                value += pojo.value
                assert value == 42L
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b, c, d)
            cu.compile()

            loader.loadClass('D').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-12301
    @Test
    void testInheritedGenericMethodShadowedByErasedBridgeMethod() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'AbstractInit.java')
            a.write '''
                public abstract class AbstractInit {
                    public static abstract class AbstractBuilder<I extends AbstractInit, T extends AbstractBuilder<I, T>> {
                        protected abstract T self();
                        public T inject(Object instance) { return self(); }
                    }
                }
            '''
            def b = new File(parentDir, 'Init.java')
            b.write '''
                public class Init extends AbstractInit {
                    public static final class Builder extends AbstractInit.AbstractBuilder<Init, Builder> {
                        protected Builder self() { return this; }
                    }
                    public static Builder from(Object source) { return new Builder(); }
                }
            '''
            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            // some compilers (ECJ for one) redeclare inherited generic methods as erased
            // bridge methods in the subclass; javac does not, so retrofit one with ASM
            def builderClass = new File(config.targetDirectory, 'Init$Builder.class')
            def cr = new ClassReader(builderClass.bytes)
            def cw = new ClassWriter(cr, 0)
            cr.accept(cw, 0)
            def mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_BRIDGE | Opcodes.ACC_SYNTHETIC,
                    'inject', '(Ljava/lang/Object;)LAbstractInit$AbstractBuilder;', null, null)
            mv.visitCode()
            mv.visitVarInsn(Opcodes.ALOAD, 0)
            mv.visitVarInsn(Opcodes.ALOAD, 1)
            mv.visitMethodInsn(Opcodes.INVOKESPECIAL, 'AbstractInit$AbstractBuilder',
                    'inject', '(Ljava/lang/Object;)LAbstractInit$AbstractBuilder;', false)
            mv.visitInsn(Opcodes.ARETURN)
            mv.visitMaxs(2, 2)
            mv.visitEnd()
            builderClass.bytes = cw.toByteArray()

            def loader2 = new GroovyClassLoader(this.class.classLoader)
            loader2.addClasspath(config.targetDirectory.absolutePath)
            new GroovyShell(loader2, config).evaluate '''
                Init.Builder builder = Init.from(null).inject(this) // Cannot assign value of type AbstractInit$AbstractBuilder to variable of type Init$Builder
                assert builder.getClass().simpleName == 'Builder'
            '''
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-11341, GROOVY-11746
    @Test
    void testInterfaceExtensionMethodIsCovariant() {
        assertScript '''
            class Thing extends Tuple {
                Thing() {
                    super(new Object[0])
                }
                def getAt(String name) {
                    name
                }
                void test() {
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        def md = node.rightExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                        assert md.declaringClass.nameWithoutPackage == 'Thing' // not Collection
                    })
                    def foo = getAt('foo')
                }
            }
            def thing = new Thing()
            thing[''] == ''
        '''
    }

    // GROOVY-7987
    @Test
    void testNonStaticMethodViaStaticReceiver() {
        shouldFailWithMessages '''
            class Foo {
                def m() {}
            }
            Foo.m()
        ''',
        'Non-static method Foo#m cannot be called from static context'
    }

    // GROOVY-7813
    @Test
    void testNonStaticOuterMethodCannotBeCalledFromStaticClass() {
        shouldFailWithMessages '''
            class Foo {
                def m() {}
                static class Bar {
                    void test() { m() }
                }
            }
        ''',
        'Cannot find matching method Foo$Bar#m()'
    }

    @Test
    void testStaticOuterMethodCanBeCalledFromStaticClass() {
        assertScript '''
            class Foo {
                static def sm() { 2 }
                static class Bar {
                    void test() {
                        assert sm() == 2
                    }
                }
            }
            new Foo.Bar().test()
        '''
    }

    @Test
    void testInheritedMethodCanBeCalledFromStaticClass() {
        assertScript '''
            class Foo {
                def m() { 1 }
            }

            class Bar {
                static class Baz extends Foo {
                    void test() {
                        assert m() == 1
                    }
                }
            }
            new Bar.Baz().test()
        '''
    }

    // GROOVY-8445
    @Test
    void testClosureToFunctionalInterface() {
        assertScript '''
            class Main {
                static main(args) {
                    assert 13 == [1, 2, 3].stream().reduce(7, {Integer r, Integer e -> r + e})
                }
            }
        '''
    }

    // GROOVY-12230
    @Test
    void testStringOrGStringArgumentForStringParameter() {
        assertScript '''
            Class m(String s) { s.class }

            boolean flag = true
            assert m(flag ? "a${1}" : 'b') === String
            assert m(flag ? 'b' : "a${1}") === String
            assert m(flag ? "a${1}" : null) === String
        '''
    }

    // GROOVY-12230
    @Test
    void testStringOrGStringArgumentForStringParameter2() {
        assertScript '''
            class StringHolder {
                String p
                StringHolder(String s) { p = s }
            }

            boolean flag = false
            assert new StringHolder(flag ? "a${1}" : 'b').p.class === String
        '''
    }

    //--------------------------------------------------------------------------

    static class MyMethodCallTestClass {
        static String echo(String msg) {
            msg
        }
        static int mul(int... ints) {
            ints.toList().inject(1) { x,y -> x*y }
        }

        int add(int x, int y) { x+y }
        int add(double x, double y) { 2*x+y }
        int sum(int... args) { args.toList().sum() }
    }

    static class MyMethodCallTestClass2<T> extends MyMethodCallTestClass {
        @SafeVarargs final T[] identity(T[] args) { args }
    }

    static class MyMethodCallTestClass3 extends MyMethodCallTestClass2<String> {
        protected static String protect() { '' }
    }

    static class GroovyPage {
        final void printHtmlPart(int partNumber) {}
        final void createTagBody(int bodyClosureIndex, Closure<?> bodyClosure) {}
    }

    static class BaseWithProtected {
        protected int m() { 1 }
    }

    static class ChildWithPublic extends BaseWithProtected {
        int m() { 2 }
    }

    static class Child2 extends ChildWithPublic {
    }

    // GROOVY-12479
    @Test
    void testStaticMethodThroughExpressionEvaluatesReceiver() {
        assertScript '''
            class K { static String stat() { 's' } }
            K make(List log) { log << 'make'; new K() }
            Class<Integer> pick(List log) { log << 'pick'; Integer }
            Class<System> sys(List log) { log << 'sys'; System }

            List log = []
            assert make(log).stat() == 's'
            assert pick(log).valueOf(1) == 1
            assert sys(log).currentTimeSeconds() > 0
            assert log == ['make', 'pick', 'sys']
        '''
    }

    // GROOVY-12761
    @Test
    void testInstanceInitializerSelectsLikeConstructor() {
        assertScript '''
            class Kind {
                String kind
                Kind(Object o) { kind = 'Object' }
                Kind(String s) { kind = 'String' }
                static Object obj() { 'x' }
                static String m(Object o) { 'Object' }
                static String m(String s) { 'String' }
            }
            class Defaulted {
                String s
                Defaulted(String a, String b = 'b') { s = a + b }
            }
            interface Greeter { String greet() }

            class Holder {
                List<String> fromBlock = [], fromCtor = [];
                {
                    fromBlock << Kind.m(Kind.obj())
                    fromBlock << new Kind(Kind.obj()).kind
                    fromBlock << new Greeter() { String greet() { new Kind(Kind.obj()).kind + Kind.m(Kind.obj()) } }.greet()
                    fromBlock << new Defaulted('a').s
                    fromBlock << { -> new Kind(Kind.obj()).kind + Kind.m(Kind.obj()) }()
                }
                Holder() {
                    fromCtor << Kind.m(Kind.obj())
                    fromCtor << new Kind(Kind.obj()).kind
                    fromCtor << new Greeter() { String greet() { new Kind(Kind.obj()).kind + Kind.m(Kind.obj()) } }.greet()
                    fromCtor << new Defaulted('a').s
                    fromCtor << { -> new Kind(Kind.obj()).kind + Kind.m(Kind.obj()) }()
                }
            }

            def h = new Holder()
            assert h.fromBlock == h.fromCtor
        '''
    }
}
