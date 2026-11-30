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
package gls.innerClass

import groovy.test.NotYetImplemented
import groovy.transform.AnnotationCollector
import org.codehaus.groovy.control.CompilationFailedException
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

final class InnerClassTest {

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.CompileDynamic','@groovy.transform.TypeChecked','@groovy.transform.CompileStatic'])
    @AnnotationCollector
    @interface CompileModesTest { }

    //--------------------------------------------------------------------------

    @Test
    void testAIC() {
        assertScript '''
            class C {
            }

            def c = new C() {
                def m() { 1 }
            }
            assert c.m() == 1
        '''
    }

    // GROOVY-8254
    @Test
    void testAliasAIC() {
        assertScript '''import Foo as Bar
            class Foo {}

            def obj = new Bar()
            def aic = new Bar() {}
            assert obj.class.name == 'Foo'
            assert aic.class.superclass.name == 'Foo'
        '''

        assertScript '''import static Baz.Foo as Bar
            class Baz {
                static class Foo {}
            }

            def obj = new Bar()
            def aic = new Bar() {}
            assert obj.class.name == 'Baz$Foo'
            assert aic.class.superclass.name == 'Baz$Foo'
        '''
    }

    // GROOVY-11846
    @Test
    void testInnerAIC() {
        assertScript '''
            class C {
                def m() {
                    return { ->
                        new Object() {
                        }
                    }
                }
            }

            def obj = new C().m() ()
            def aic = obj.getClass()
            assert aic.getName() == 'C$1'
            assert aic.getEnclosingClass().getName() == 'C$_m_closure1'
            assert aic.getEnclosingMethod().getName() == 'doCall' : 'not m()'
        '''
    }

    // GROOVY-11877
    @Test
    void testInnerAIC2() {
        assertScript '''import java.lang.reflect.Modifier
            interface I {
                def bar = new Object[1]
                def foo = new Runnable() {
                    @Override
                    void run() {
                        bar[0] = true
                    }
                }
            }

            def obj = I.foo
            assert !I.bar[0]
            obj.run()
            assert  I.bar[0]

            def aic = obj.getClass()
            assert aic.getName() == 'I$1'
            assert aic.getEnclosingClass().getName() == 'I'
            assert !Modifier.isFinal   (aic.getModifiers())
            assert !Modifier.isStatic  (aic.getModifiers())
            assert !Modifier.isAbstract(aic.getModifiers())
        '''
    }

    // GROOVY-11854
    @Test
    void testScriptAIC() {
        assertScript '''
            def obj = new Object(){}
            def aic = obj.getClass()
            assert aic.getName().endsWith('$1')
            assert aic.getEnclosingClass().getName().startsWith('TestScript')
            assert aic.getEnclosingMethod()?.getName() == 'run'
        '''
    }

    // GROOVY-7370, GROOVY-10722
    @Test
    void testVargsAIC() {
        String pogo = '''
            class C {
                C(String... args) {
                    strings = args
                }
                public String[] strings
            }
        '''

        assertScript pogo + '''
            def c = new C() { }
            assert c.strings.length == 0
        '''

        assertScript pogo + '''
            def c = new C('x') { }
            assert c.strings.length == 1
        '''

        assertScript pogo + '''
            def c = new C('x','y') { }
            assert c.strings.length == 2
        '''

        assertScript pogo + '''
            def c = new C(null) { }
            assert c.strings == null
        '''

        assertScript pogo + '''
            def a = new String[0]
            def c = new C( a ) { }
            assert c.strings.length == 0
        '''
    }

    @Test
    void testTimerAIC() {
        assertScript '''
            import java.util.concurrent.CountDownLatch
            import java.util.concurrent.TimeUnit

            CountDownLatch called = new CountDownLatch(1)

            Timer timer = new Timer()
            timer.schedule(new TimerTask() {
                @Override
                void run() {
                    called.countDown()
                }
            }, 0)

            assert called.await(10, TimeUnit.SECONDS)
        '''
    }

    @Test
    void testAccessLocalVariableInAIC() {
        assertScript '''
            final String objName = 'My name is Guillaume'

            assert new Object() {
                String toString() { objName }
            }.toString() == objName
        '''
    }

    // GROOVY-5041
    @Test
    void testAccessLocalVariableInAIC2() {
        assertScript '''
            abstract class A {
                abstract call()
            }

            def x = 1
            def a = new A() {
                def call() { x }
            }
            assert a.call() == 1
            x = 2
            assert a.call() == 2
        '''
    }

    // GROOVY-8448
    @Test
    void testAccessLocalVariableVsGetterInAIC() {
        assertScript '''
            def x = 'local' // shared variable written as field in AIC
            def c = new java.util.concurrent.Callable<String>() {
                def getX() { 'getter' }
                @Override String call() {
                    x + ' then ' + this.x
                }
            }
            String result = c()
            assert result == 'local then getter'
        '''
    }

    @Test
    void testAccessLocalVariableFromClosureInAIC() {
        assertScript '''
            def x = [true]
            def o = new Object() {
                def m() {
                    def c = { ->
                        assert x[0]
                    }
                    c()
                }
            }
            o.m()
        '''

        shouldFail '''
            def x = [false]
            def o = new Object() {
                def m() {
                    def c = { ->
                        assert x[0]
                    }
                    c()
                }
            }
            o.m()
        '''
    }

    // GROOVY-9825
    @Test
    void testAccessSuperInterfaceConstantWithInnerClass() {
        assertScript '''
            class Baz {
                static void main(args) {
                    assert new Inner().inner() == 1
                }
                static class Inner implements Bar {
                    def inner() {
                        FOO
                    }
                }
            }

            interface Foo {
                int FOO = 1
            }

            interface Bar extends Foo {
                int BAR = 3
            }
        '''
    }

    // GROOVY-9499
    @Test
    void testAccessStaticMethodFromAICInSuperCtorCall() {
        assertScript '''
            class One {
                One(ref) {
                    HASH_CODE = ref.hashCode()
                }
                public static int HASH_CODE
            }

            class Two extends One {
                Two() {
                    super(new Object() { // AIC before special ctor call completes
                        int hashCode() {
                            hash() // should be able to call static method safely
                        }
                    })
                }
                static int hash() { 42 }
            }

            def obj = new Two()
            assert One.HASH_CODE == 42
        '''
    }

    @Test
    void testAccessMethodParameterFromGStringInAICMethod() {
        assertScript '''
            Object makeObj0(String name) {
                new Object() {
                    String toString() { "My name is \${name}" }
                }
            }

            assert makeObj0("Guillaume").toString() == "My name is Guillaume"
        '''
    }

    @Test
    void testAccessMethodParameterFromGStringInAICProperty() {
        assertScript '''
            Object makeObj1(String name) {
                 new Object() {
                    String objName = "My name is \${name}"

                    String toString() { objName }
                 }
            }

            assert makeObj1("Guillaume").toString() == "My name is Guillaume"
        '''
    }

    @Test
    void testUsageOfInitializerBlockWithinAnAIC() {
        assertScript '''
            Object makeObj2(String name) {
                 new Object() {
                    String objName
                    // initializer block
                    {
                        objName = "My name is " + name
                    }

                    String toString() {
                        objName
                    }
                 }
            }

            assert makeObj2("Guillaume").toString() == "My name is Guillaume"
        '''
    }

    // GROOVY-8423
    @Test
    void testPrivateInnerClassHasPrivateModifier() {
        assertScript '''
            import static java.lang.reflect.Modifier.*

            class A {
                private class B {}
            }

            int modifiers = A.B.modifiers
            assert isPrivate(modifiers)
        '''
    }

    // GROOVY-8423
    @Test
    void testProtectedInnerClassHasProtectedModifier() {
        assertScript '''
            import static java.lang.reflect.Modifier.*

            class A {
                protected class B {}
            }

            int modifiers = A.B.modifiers
            assert isProtected(modifiers)
        '''
    }

    // GROOVY-8423
    @Test
    void testPackagePrivateInnerClassHasProtectedModifier() {
        assertScript '''
            import static java.lang.reflect.Modifier.*

            class A {
                @groovy.transform.PackageScope class B {}
            }

            int modifiers = A.B.modifiers
            assert !isPrivate(modifiers) && !isProtected(modifiers) && !isPublic(modifiers)
        '''
    }

    // GROOVY-11600
    @Test
    void testInnerEnumOrRecordOrInterfaceHasStaticModifier() {
        assertScript '''
            import static java.lang.reflect.Modifier.*

            class C {
                enum E {}
                class C {}
                trait T {}
                record R() {}
                interface I {}
                @interface A {}
            }

            assert  isStatic(C.E.modifiers)
            assert !isStatic(C.C.modifiers)
            assert  isStatic(C.T.modifiers)
            assert  isStatic(C.R.modifiers)
            assert  isFinal (C.R.modifiers)
            assert  isStatic(C.I.modifiers)
            assert  isStatic(C.A.modifiers)
        '''
    }

    @Test
    void testStaticInnerClass() {
        assertScript '''
            import static java.lang.reflect.Modifier.*

            class A {
                static class B {}
            }
            def b = new A.B()
            assert b != null

            int modifiers = A.B.modifiers
            assert isPublic(modifiers)
        '''
    }

    @Test
    void testStaticInnerClass2() {
        assertScript '''
            class A {
                static class B {
                }
            }

            assert A.declaredClasses.length == 1
            assert A.declaredClasses[0] == A.B
        '''
    }

    @Test
    void testStaticInnerClass3() {
        assertScript '''
            class A {
                static class B {
                    String p
                    String getQ() { WHY }
                }
                B m() {
                    return [p:'x'] // calls ScriptBytecodeAdapter.castToType([p:'x'], A$B.class)
                }
                private static final String WHY = 'y'
            }

            o = new A().m()
            assert o.p == 'x'
            assert o.q == 'y'
        '''
    }

    // GROOVY-12045
    @Test
    void testStaticInnerClass4() {
        shouldFail MissingMethodException, '''
            class A {
                static class B {
                }
                def f() {
                }
                def g() {
                    new B().f()
                }
            }

            new A().g()
        '''
    }

    // GROOVY-12045
    @Test
    void testStaticInnerClass5() {
        assertScript '''
            class A {
                static class B {
                }
                def f() {
                    this.class.simpleName
                }
                def g() {
                    new B().with { f() }
                }
            }

            assert new A().g() == 'A'
        '''
    }

    @Test
    void testNonStaticInnerClass() {
        assertScript '''
            class A {
                class B {
                    final String foo = 'foo'
                }
            }

            def b = new A.B(new A())
            assert b.foo == 'foo'
        '''
    }

    // GROOVY-7944
    @Test
    void testNonStaticInnerClass2() {
        assertScript '''
            class A {
                class B {
                }
                static main(args) {
                    new B(new A())
                    new A().with {
                        new B(it)
                        new B(delegate)
                    }
                }
            }
        '''

        def err = shouldFail '''
            class A {
                class B {
                }
                static main(args) {
                    new A().with {
                        new B(this)
                        new B(owner)
                    }
                }
            }
        '''
        assert err.message =~ 'Could not find matching constructor for: A\\$B\\(Class\\)'
    }

    @NotYetImplemented @Test
    void testNonStaticInnerClass3() {
        shouldFail CompilationFailedException, '''
            class A {
                class B {}
            }

            def x = new A.B() // requires reference to A
        '''
    }

    // GROOVY-9781
    @NotYetImplemented @Test
    void testNonStaticInnerClass4() {
        assertScript '''
            class A {
                class B {
                    String p
                    String getQ() { WHY }
                }
                B m() {
                    return [p:'x'] // calls ScriptBytecodeAdapter.castToType([p:'x'], A$B.class)
                    // Cannot cast object '{p=x}' with class 'java.util.LinkedHashMap' to class 'A$B' due to:
                    // GroovyRuntimeException: Could not find named-arg compatible constructor. Expecting one of: A$B(Map), A$B()
                }
                final String q = 'y'
                private static final String WHY = 'y'
            }

            o = new A().m()
            assert o.p == 'x'
            assert o.q == 'y'
        '''
    }

    // GROOVY-8104
    @Test
    void testNonStaticInnerClass5() {
        assertScript '''
            class A {
                void foo() {
                    C c = new C()
                    ['1','2','3'].each { obj ->
                        c.baz(obj, new I() {
                            @Override
                            void bar(Object o) {
                                B b = new B() // Could not find matching constructor for: A$B(A$_foo_closure1)
                            }
                        })
                    }
                }

                class B {
                }
            }

            class C {
                void baz(Object o, I i) {
                    i.bar(o)
                }
            }

            interface I {
                void bar(Object o)
            }

            A a = new A()
            a.foo()
        '''
    }

    // GROOVY-11485
    @Test
    void testNonStaticInnerClass6() {
        def err = shouldFail '''
            abstract class A {
                A(x) {
                }
            }
            class B {
                class C extends A {
                    // default ctor
                }
                static m() {
                    def b = new B()
                    def c = new C(b)
                }
            }
            B.m()
        '''
        assert err.message =~ /An explicit constructor is required because the implicit super constructor A\(\) is undefined/
    }

    @Test
    void testLocalVariable() {
        assertScript '''
            class Foo {}
            final val = 2
            def x = new Foo() {
              def bar() { val }
            }
            assert x.bar() == val
            assert x.bar() == 2
        '''
    }

    @Test
    void testConstructor() {
        shouldFail CompilationFailedException, '''
            class Foo {}
            def x = new Foo() {
                Foo() {}
            }
        '''
    }

    @Test
    void testUsageOfOuterField() {
        assertScript '''
            interface A {
                def run()
            }
            class C {
                private x = 1

                def foo() {
                    def runner = new A() {
                        def run() { return x }
                    }
                    runner.run()
                }

                void x(y) { x = y }
            }

            def c = new C()
            assert c.foo() == 1
            c.x(2)
            assert c.foo() == 2
        '''
    }

    @Test
    void testUsageOfOuterField2() {
        assertScript '''
            interface A {
                def run()
            }
            class C {
                private static x = 1

                static foo() {
                    def runner = new A() {
                        def run() { return x }
                    }
                    runner.run()
                }

                static x(y) { x = y }
            }

            assert C.foo() == 1
            C.x(2)
            assert C.foo() == 2
        '''
    }

    // GROOVY-6141
    @Test
    void testUsageOfOuterField3() {
        assertScript '''
            class A {
                def x = 1
                def b = new B()
                class B {
                    def y = 2
                    def c = new C()
                    def f () {
                        assert y==2
                        assert x==1
                    }
                    class C {
                        def z = 3
                        def f() {
                            assert z==3
                            assert y==2
                            assert x==1
                        }
                    }
                }
            }

            def a = new A()
            a.b.f()
            a.b.c.f()
        '''
    }

    // GROOVY-9189
    @Test
    void testUsageOfOuterField4() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private static x = 1

                static foo(def runner = new Run() {
                    def run() { return x }
                }) {
                    runner.run()
                }

                static x(y) { x = y }
            }

            assert Foo.foo() == 1
            Foo.x(2)
            assert Foo.foo() == 2
        '''
    }

    // GROOVY-9168
    @Test
    void testUsageOfOuterField5() {
        assertScript '''
            class A {
                //                  AIC in this position can use static properties:
                A(Runnable action = new Runnable() { void run() { answer = 42 }}) {
                    this.action = action
                }
                Runnable   action
                static int answer
            }

            def a = new A()
            a.action.run();
            assert a.answer == 42
        '''
    }

    // GROOVY-9501
    @Test
    void testUsageOfOuterField6() {
        assertScript '''
            class Main extends Outer {
                static main(args) {
                    newInstance().newThread()
                    assert Outer.Inner.error == null
                }
            }

            abstract class Outer {
                private static volatile boolean flag

                void newThread() {
                    Thread thread = new Inner()
                    thread.start()
                    thread.join()
                }

                private final class Inner extends Thread {
                    @Override
                    void run() {
                        try {
                            if (!flag) {
                                // do work
                            }
                        } catch (e) {
                            error = e
                        }
                    }
                    public static error
                }
            }
        '''
    }

    @Test // inner class is static instead of final
    void testUsageOfOuterField7() {
        assertScript '''
            class Main extends Outer {
                static main(args) {
                    newInstance().newThread()
                    assert Outer.Inner.error == null
                }
            }

            abstract class Outer {
                private static volatile boolean flag

                void newThread() {
                    Thread thread = new Inner()
                    thread.start()
                    thread.join()
                }

                private static class Inner extends Thread {
                    @Override
                    void run() {
                        try {
                            if (!flag) {
                                // do work
                            }
                        } catch (e) {
                            error = e
                        }
                    }
                    public static error
                }
            }
        '''
    }

    // GROOVY-9569
    @Test
    void testUsageOfOuterField8() {
        assertScript '''
            class Main extends Outer {
                static main(args) {
                    newInstance().newThread()
                    assert Outer.Inner.error == null
                }
            }

            @groovy.transform.CompileStatic
            abstract class Outer {
                private static volatile boolean flag

                void newThread() {
                    Thread thread = new Inner()
                    thread.start()
                    thread.join()
                }

                private static class Inner extends Thread {
                    @Override
                    void run() {
                        try {
                            if (flag) {
                                assert false : 'boolean conversion'
                            }
                        } catch (e) {
                            error = e
                        }
                    }
                    public static error
                }
            }
        '''
    }

    @Test
    void testUsageOfOuterField9() {
        assertScript '''
            class Outer {
                static final String OUTER_CONSTANT = 'Constant Value'

                class Inner {
                    String access() {
                        return OUTER_CONSTANT
                    }
                }

                void testInnerClassAccessOuterConst() {
                    def inner = new Inner()
                    assert inner.access() == OUTER_CONSTANT
                }
            }

            def outer = new Outer()
            outer.testInnerClassAccessOuterConst()
        '''
    }

    // GROOVY-5259
    @Test
    void testUsageOfOuterField10() {
        assertScript '''
            class Base {
                Base(String string) {
                }
            }

            class Outer {
                static final String OUTER_CONSTANT = 'Constant Value'

                class Inner extends Base {
                    Inner() {
                        super(OUTER_CONSTANT) // "this" is not initialized yet
                    }

                    String access() {
                        return OUTER_CONSTANT
                    }
                }

                void testInnerClassAccessOuterConst() {
                    def inner = new Inner()
                    assert inner.access() == OUTER_CONSTANT
                }
            }

            def outer = new Outer()
            outer.testInnerClassAccessOuterConst()
        '''
    }

    @Test
    void testUsageOfOuterField11() {
        def err = shouldFail '''
            class C {
                int count
                static def m() {
                    new LinkedList() {
                        def get(int i) {
                            count += 1
                            super.get(i)
                        }
                    }
                }
            }
            C.m()
        '''

        assert err.message =~ /Apparent variable 'count' was found in a static scope but doesn't refer to a local variable, static field or class./
    }

    // GROOVY-8050
    @Test
    void testUsageOfOuterField12() {
        def err = shouldFail '''
            class Outer {
                class Inner {
                }
                def p = 1
            }

            new Outer.Inner(new Outer()).p
        '''
        assert err.message =~ /No such property: p for class: Outer.Inner/
    }

    // GROOVY-11855
    @CompileModesTest
    void testUsageOfOuterField13(String mode) {
        assertScript """
            class Outer {
                $mode
                interface Inner {
                    default i() {
                        'i' + o
                    }
                }
                private static o = 'o'
            }

            assert (new Outer.Inner() {}).i() == 'io'
        """

        assertScript """
            class Outer {
                $mode
                interface Inner {
                    default i() {
                        o = 'o'
                        'i' + o
                    }
                }
                private static o
            }

            assert (new Outer.Inner() {}).i() == 'io'
        """
    }

    @Test
    void testUsageOfOuterSuperField() {
        assertScript '''
            class InnerBase {
                InnerBase(String string) {
                }
            }

            class OuterBase {
                protected static final String OUTER_CONSTANT = 'Constant Value'
            }

            class Outer extends OuterBase {

                class Inner extends InnerBase {
                    Inner() {
                        super(OUTER_CONSTANT)
                    }

                    String access() {
                        return OUTER_CONSTANT
                    }
                }

                void testInnerClassAccessOuterConst() {
                    def inner = new Inner()
                    assert inner.access() == OUTER_CONSTANT
                }
            }

            def outer = new Outer()
            outer.testInnerClassAccessOuterConst()
        '''
    }

    @Test
    void testUsageOfOuterSuperField2() {
        assertScript '''
            interface I {
                String CONST = 'value'
            }
            class A implements I {
                static class B {
                    def test() {
                        CONST
                    }
                }
            }
            def x = new A.B().test()
            assert x == 'value'
        '''
    }

    // GROOVY-9905
    @Test
    void testUsageOfOuterSuperField3() {
        assertScript '''
            abstract class A {
                protected final f = 'foo'
                abstract static class B {}
            }

            class C extends A {
                private class D extends A.B { // B is static inner
                    String toString() {
                        f + 'bar' // No such property: f for class: A
                    }
                }
                def m() {
                    new D().toString()
                }
            }

            assert new C().m() == 'foobar'
        '''
    }

    @Test
    void testUsageOfOuterField_WrongCallToSuper() {
        shouldFail '''
            class Outer {
                protected static final String OUTER_CONSTANT = 'Constant Value'

                class Inner {
                    Inner() {
                        // there is no Object#<init>(String) method, but it throws a VerifyError for uninitialized this
                        super(OUTER_CONSTANT)
                    }

                    String access() {
                        return OUTER_CONSTANT
                    }
                }

                void testInnerClassAccessOuterConst() {
                    def inner = new Inner()
                    inner.access()
                }
            }

            def outer = new Outer()
            outer.testInnerClassAccessOuterConst()
        '''
    }

    @Test
    void testUsageOfOuterFieldOverridden() {
        assertScript '''
            interface A {
                def run()
            }
            class B {
                def test() {
                    def runner = new A() {
                        def run() { return x } // <-- dynamic variable
                    }
                    runner.run()
                }
                private x = 1
                void setX(val) { x = val }
            }
            class C extends B {
                def x = 'string' // hides 'B.@x' and overrides 'B.setX(val)'
            }

            def c = new C()
            assert c.test() == 1
            c.x = 'new string'
            assert c.test() == 1
        '''
    }

    @Test
    void testUsageOfOuterMethod() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private x() { return 1 }

                def foo() {
                    def runner = new Run(){
                        def run() { return x() }
                    }
                    runner.run()
                }
            }

            def foo = new Foo()
            assert foo.foo() == 1
        '''
    }

    @Test
    void testUsageOfOuterMethod2() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private static x() { return 1 }

                def foo() {
                    def runner = new Run() {
                        def run() { return x() }
                    }
                    runner.run()
                }
            }

            def foo = new Foo()
            assert foo.foo() == 1
        '''
    }

    @Test
    void testUsageOfOuterMethod3() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private static x() { return 1 }

                def foo(def runner = new Run() {
                    def run() { return x() }
                }) {
                    runner.run()
                }
            }

            def foo = new Foo()
            assert foo.foo() == 1
        '''
    }

    // GROOVY-9189
    @Test
    void testUsageOfOuterMethod4() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private static x() { return 1 }

                static def foo(def runner = new Run() {
                    def run() { return x() }
                }) {
                    runner.run()
                }
            }

            def foo = new Foo()
            assert foo.foo() == 1
        '''
    }

    // GROOVY-9168
    @Test
    void testUsageOfOuterMethod5() {
        assertScript '''
            class A {
                //                  AIC in this position can use static methods:
                A(Runnable action = new Runnable() { void run() { setAnswer(42) }}) {
                    this.action = action
                }
                Runnable action
                static int answer
            }

            def a = new A()
            a.action.run();
            assert a.answer == 42
        '''
    }

    // GROOVY-10558
    @Test
    void testUsageOfOuterMethod6() {
        assertScript '''
            class Outer {
                static byte[] hash(byte[] bytes) {
                    bytes
                }
                static class Inner {
                    def test(byte[] bytes) {
                        hash(bytes)
                    }
                }
            }

            Object result = new Outer.Inner().test(new byte[1])
            assert result instanceof byte[]
            assert result.length == 1
            assert result[0] == 0
        '''
    }

    // GROOVY-11352
    @Test
    void testUsageOfOuterMethod7() {
        assertScript '''
            class Super {
                protected final String s
                Super(String s) { this.s = s }
            }
            class Outer {
                static String initValue() { 'ok' }
                static class Inner extends Super {
                    Inner() {
                        super(initValue()) // here
                    }
                }
                String test() { new Inner().s }
            }

            assert new Outer().test() == 'ok'
        '''
    }

    // GROOVY-11581
    @Test
    void testUsageOfOuterMethod8() {
        assertScript '''
            class Outer {
                void foo() {
                    def byteArr = "FOO".bytes
                    new Inner().checkClass(byteArr)
                }
                static bar(xxx, yyy) {
                    assert xxx instanceof byte[]
                    assert yyy instanceof String
                }
                static baz(zzz) {
                    assert zzz instanceof byte[]
                }
                static class Inner {
                    def checkClass(val) {
                        assert val instanceof byte[]
                        bar(val, "")
                        baz(val)
                    }
                }
            }

            new Outer().foo()
        '''
    }

    // GROOVY-7938
    @Test
    void testUsageOfOuterMethod9() {
        assertScript '''
            class Outer {
                Integer barCount = 0
                static Integer fooCount = 0
                void incBar() { barCount++ }
                static void incFoo() { fooCount++ }
                Inner innerFactory() { new Inner() }

                static class Nested {
                    static void nestedIncFoo() { incFoo() }
                    static class NestedNested {
                        static void nestedNestedIncFoo() { incFoo() }
                    }
                }
                class Inner {
                    void innerIncFoo() { incFoo() }
                    static void staticInnerIncFoo() { incFoo() }
                    InnerInner innerInnerFactory() { new InnerInner() }

                    class InnerInner {
                        void innerInnerIncFoo() { incFoo() }
                        static void staticInnerInnerIncFoo() { incFoo() }
                    }
                }
            }

            Outer.incFoo()
            Outer.Nested.nestedIncFoo()
            Outer.Nested.NestedNested.nestedNestedIncFoo()
            assert Outer.fooCount == 3

            new Outer().with {
                incBar()
                incFoo()
                innerFactory().with {
                    incBar()
                    innerIncFoo()
                    staticInnerIncFoo()
                    innerInnerFactory().with {
                        incBar()
                        innerInnerIncFoo()
                        staticInnerInnerIncFoo()
                    }
                }
                assert barCount == 3
                assert fooCount == 8
            }
        '''
    }

    // GROOVY-11855
    @CompileModesTest
    void testUsageOfOuterMethod10(String mode) {
        assertScript """
            class Outer {
                $mode
                interface Inner {
                    default i() {
                        'i' + o()
                    }
                }
                private static o() { 'o' }
            }

            assert (new Outer.Inner() {}).i() == 'io'
        """
    }

    // GROOVY-12574
    @Test
    void testUsageOfOuterMethod11() {
        assertScript '''
            import groovy.transform.*
            import java.util.function.Supplier

            interface Greets { default String greet() { 'greet' } }
            trait Tr { String tr() { 'tr' } }

            @CompileStatic
            class Outer implements Greets, Tr {
                String pub() { 'pub' }
                private String priv() { 'priv' }
                class Mid {
                    String mid() { 'mid' }
                    class Inner {
                        String c = { -> pub() + priv() + mid() }()
                        String n = { -> { -> pub() + mid() }() }()
                        Supplier<String> s = () -> pub() + priv() + mid()
                        String l = s.get()
                        List<String> e = [1, 2].collect { Integer i -> pub() + i }
                        String t = { -> greet() + tr() }()
                        Inner() {}
                        @CompileDynamic Inner(String x) {}
                        List<Object> values() { [c, n, l, e, t] }
                    }
                }
                List<Object> test() {
                    def m = new Mid()
                    new Mid.Inner(m).values() + new Mid.Inner(m, 'x').values()
                }
            }

            def expected = ['pubprivmid', 'pubmid', 'pubprivmid', ['pub1', 'pub2'], 'greettr']
            assert new Outer().test() == expected + expected
        '''

        assertScript '''
            import groovy.transform.*

            class Outer {
                String pub() { 'pub' }
                @CompileStatic
                class Inner {
                    String c = { -> pub() }()
                    Inner() {}
                    @CompileDynamic Inner(String x) {}
                }
                List<String> test() { [new Inner().c, new Inner('x').c] }
            }

            assert new Outer().test() == ['pub', 'pub']
        '''
    }

    // GROOVY-12574
    @CompileModesTest
    void testUsageOfOuterMethod12(String mode) {
        assertScript """
            class Base {
                String base() { 'base:' + getClass().simpleName }
                String getProp() { 'prop:' + getClass().simpleName }
            }
            $mode
            class Outer {
                class Mid extends Base {
                    class Inner {
                        String direct() { base() + ',' + prop }
                        String closure() { { -> base() + ',' + prop }() }
                        String d = base() + ',' + prop
                        String c = { -> base() + ',' + prop }()
                        Inner() {}
                        @groovy.transform.CompileDynamic Inner(String x) {}
                        List<String> values() { [direct(), closure(), d, c] }
                    }
                }
                List<String> test() {
                    def m = new Mid()
                    new Mid.Inner(m).values() + new Mid.Inner(m, 'x').values()
                }
            }

            assert new Outer().test() == ['base:Mid,prop:Mid'] * 8
        """

        assertScript """
            class Base {
                String base() { 'base:' + getClass().simpleName }
            }
            $mode
            class Outer extends Base {
                class Mid extends Base {
                    class Inner {
                        String direct() { base() }
                        String closure() { { -> base() }() }
                    }
                }
                List<String> test() {
                    def i = new Mid.Inner(new Mid())
                    [i.direct(), i.closure()]
                }
            }

            assert new Outer().test() == ['base:Mid', 'base:Mid']
        """
    }

    @Test
    void testUsageOfOuterMethodOverridden() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private x() { return 1 }

                def foo() {
                    def runner = new Run() {
                        def run() { return x() }
                    }
                    runner.run()
                }
            }
            class Bar extends Foo {
                def x() { return 2 }
            }
            def bar = new Bar()
            assert bar.foo() == 1
        '''
    }

    @Test
    void testUsageOfOuterMethodOverridden2() {
        assertScript '''
            interface Run {
                def run()
            }
            class Foo {
                private static x() { return 1 }

                static foo() {
                    def runner = new Run() {
                        def run() { return x() }
                    }
                    runner.run()
                }
            }
            class Bar extends Foo {
                static x() { return 2 }
            }
            def bar = new Bar()
            assert bar.foo() == 1
        '''
    }

    // GROOVY-11611
    @Test
    void testUsageOfOuterMethodOverridden3() {
        assertScript '''
            class C {
                String value() { 'C' }
                static class D extends C {
                    @Override
                    String value() {
                        super.value() + 'D'
                    }
                    final class B {
                        def m() {
                            'B' + D.super.value()
                        }
                    }
                }
            }
            def d = new C.D()
            def b = new C.D.B(d)
            assert b.m() == 'BC'
        '''
    }

    // GROOVY-12592: Outer neither overrides toString nor calls super.toString itself
    @Test
    void testUsageOfOuterSuperMethodInherited1() {
        assertScript '''
            class Root {
                String toString() { 'root' }
            }
            class Outer extends Root {
                class Inner {
                    String test() { Outer.super.toString() }
                }
            }
            def outer = new Outer()
            assert new Outer.Inner(outer).test() == 'root'
            assert outer.toString() == 'root'
        '''
    }

    // GROOVY-12592: method declared by Base and overridden by Root, with and without arguments
    @Test
    void testUsageOfOuterSuperMethodInherited2() {
        assertScript '''
            class Base {
                String m() { 'base' }
                String m(x) { 'base:' + x }
            }
            class Root extends Base {
                String m() { 'root' }
                String m(x) { 'root:' + x }
            }
            class Outer extends Root {
                class Inner {
                    String test() { Outer.super.m() }
                    String test(x) { Outer.super.m(x) }
                }
            }
            def inner = new Outer.Inner(new Outer())
            assert inner.test() == 'root'
            assert inner.test(1) == 'root:1'
        '''
    }

    // GROOVY-12592: anonymous inner class
    @Test
    void testUsageOfOuterSuperMethodInherited3() {
        assertScript '''
            class Root {
                String toString() { 'root' }
                String m(x) { 'root:' + x }
            }
            class Outer extends Root {
                def test() {
                    new Object() {
                        @Override
                        String toString() { Outer.super.toString() + ',' + Outer.super.m(2) }
                    }.toString()
                }
            }
            assert new Outer().test() == 'root,root:2'
        '''
    }

    // GROOVY-12592: closure in an inner class
    @Test
    void testUsageOfOuterSuperMethodInherited4() {
        assertScript '''
            class Root {
                String toString() { 'root' }
            }
            class Outer extends Root {
                class Inner {
                    String test() {
                        def c = { -> Outer.super.toString() }
                        c()
                    }
                }
            }
            assert new Outer.Inner(new Outer()).test() == 'root'
        '''
    }

    // GROOVY-12592: method declared further up, called from an inner class of an inner class
    @Test
    void testUsageOfOuterSuperMethodInherited5() {
        assertScript '''
            class Root {
                String toString() { 'root' }
            }
            class Middle extends Root {
            }
            class Outer extends Middle {
                class Inner {
                    class Nested {
                        String test() { Outer.super.toString() }
                    }
                }
            }
            def inner = new Outer.Inner(new Outer())
            assert new Outer.Inner.Nested(inner).test() == 'root'
        '''
    }

    // GROOVY-12592: the override of a subclass of Outer is not called either
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.CompileStatic'])
    void testUsageOfOuterSuperMethodInherited6(String mode) {
        assertScript """
            class Root {
                String toString() { 'root' }
            }
            class Outer extends Root {
                class Inner {
                    String test() { Outer.super.toString() }
                }
            }
            $mode
            class Sub extends Outer {
                String toString() { 'sub' }
            }
            assert new Outer.Inner(new Sub()).test() == 'root'
        """
    }

    @Test
    void testUsageOfOuterType() {
        assertScript '''
            class Foo {
                class Bar {
                    def test() {
                        new Baz()
                    }
                }
                class Baz {
                }
            }
            def baz = new Foo().new Foo.Bar().test()
            assert baz instanceof Foo.Baz
        '''
    }

    @Test
    void testUsageOfOuterType2() {
        assertScript '''
            class Foo {
                static class Bar {
                    static test() {
                        new Baz()
                    }
                }
                static class Baz {
                }
            }
            def baz = Foo.Bar.test()
            assert baz instanceof Foo.Baz
        '''
    }

    @Test
    void testUsageOfOuterType3() {
        def err = shouldFail '''
            class Foo {
                static class Bar {
                    static test() {
                        new Baz()
                    }
                }
                class Baz {
                }
            }
        '''
        assert err.message =~ /No enclosing instance passed in constructor call of a non-static inner class/
    }

    // GROOVY-10289
    @Test
    void testUsageOfOuterType4() {
        def err = shouldFail '''
            class Foo {
                static class Bar {
                    def test() {
                        new Baz()
                    }
                }
                class Baz {
                }
            }
        '''
        assert err.message =~ /No enclosing instance passed in constructor call of a non-static inner class/
    }

    @Test
    void testUsageOfOuterType5() {
        def err = shouldFail '''
            class Foo {
                static class Bar {
                    class Baz {
                        def test() {
                            new Foo.Baz()
                        }
                    }
                }
                class Baz {
                }
            }
        '''
        assert err.message =~ /No enclosing instance passed in constructor call of a non-static inner class/
    }

    // GROOVY-11711
    @Test
    void testUsageOfOuterType6() {
        assertScript '''
            class Foo<T> {
                static class Bar {
                }
                /*non-static*/ class Baz
                    implements java.util.concurrent.Callable<T> {
                    T call() {
                    }
                }
            }
            def foo = new Foo<Short>()
            def baz = new Foo.Baz(foo)
            assert baz.call() == null
        '''
    }

    @Test
    void testClassOutputOrdering() {
        // this does actually not do much, but before this
        // change the inner class was tried to be executed
        // because a class ordering bug. The main method
        // makes the Foo class executable, but Foo$Bar is
        // not. So if Foo$Bar is returned, asserScript will
        // fail. If Foo is returned, asserScript will not
        // fail.
        assertScript '''
            class Foo {
                static class Bar{}
                static main(args){}
            }
        '''
    }

    @Test
    void testInnerClassDotThisUsage() {
        assertScript '''
            class A{
                int x = 0;
                class B{
                    int y = 2;
                    class C {
                        void foo() {
                          A.this.x  = 1
                          A.B.this.y = 2*B.this.y;
                        }
                    }
                }
            }
            def a = new A()
            def b = new A.B(a)
            def c = new A.B.C(b)
            c.foo()
            assert a.x == 1
            assert b.y == 4
        '''
    }

    @Test
    void testInnerClassDotThisUsage2() {
        assertScript '''
            interface A {
                def m()
            }
            class B {
                def foo() {
                    def x = { ->
                        return new A() {
                            @Override
                            def m() {
                                B.this
                            }
                        }
                    }
                    return x().m()
                }
            }
            class C extends B {
            }

            def c = new C()
            assert c.foo() instanceof C
        '''
    }

    // GROOVY-4028
    @Test
    void testImplicitThisPassingWithNamedArguments() {
        assertScript '''
            class Outer {
                def inner() {
                    new Inner(fName: 'Roshan', lName: 'Dawrani')
                }
                class Inner {
                    Map props
                    Inner(Map props) {
                        this.props = props
                    }
                }
            }
            def outer = new Outer()
            def inner = outer.inner()
            assert inner.props.size() == 2
        '''
    }

    @Test
    void testThis0() {
        assertScript '''
            class A {
                static field = 10

                static main(args) {
                    new A().test()
                }

                void test() {
                    assert new C().m() == [10,12,14,16]
                }

                class C {
                    def m() {
                        def x = []
                        4.times { n ->
                            x << new D(n).f(n)
                        }
                        x
                    }
                }

                class D {
                    def p
                    D(p) { this.p = p }
                    def f(i) { i + p + field }
                }
            }
        '''
    }

    @Test
    void testReferencedVariableInAIC() {
        assertScript '''
            interface X {}

            final double delta = 0.1
            (0 ..< 1).collect { n ->
                new X () {
                    Double foo () {
                        delta
                    }
                }
            }
        '''
    }

    @Test
    void testReferencedVariableInAIC2() {
        assertScript '''
            interface X {}

            final double delta1 = 0.1
            final double delta2 = 0.1
            (0 ..< 1).collect { n ->
                new X () {
                    Double foo () {
                        delta1 + delta2
                    }
                }
            }
        '''
    }

    // GROOVY-7686
    @Test
    void testReferencedVariableInAIC3() {
        assertScript '''
            abstract class A {
                abstract void m()
            }
            void test() {
                def v = false
                def a = new A() {
                    @Override void m() {
                        assert v == true
                    }
                }
                v = true
                a.m()
            }
            test()
        '''
    }

    // GROOVY-5754
    @Test
    void testResolveInnerOfSuperType() {
        assertScript '''
            interface I { class C { } }

            class Outer implements I {
                static class Inner extends C {}
            }

            new Outer.Inner()
        '''
    }

    // GROOVY-5989
    @Test
    void testResolveInnerOfSuperType2() {
        assertScript '''
            interface I { class C { } }

            class Outer implements I {
                static class Inner extends C { }
            }

            new Outer()
            new Outer.Inner()
        '''
    }

    // GROOVY-8364
    @Test
    void testResolveInnerOfSuperType3() {
        assertScript '''
            abstract class A { static class C { } }

            class B extends A {
                static m() {
                    C
                }
            }

            assert B.m() == A.C
        '''
    }

    // GROOVY-8364
    @Test
    void testResolveInnerOfSuperType4() {
        assertScript '''
            abstract class A { interface I { } }

            class B extends A {
                static m() {
                    I
                }
            }

            assert B.m() == A.I
        '''
    }

    // GROOVY-8364
    @Test
    void testResolveInnerOfSuperType5() {
        def config = new CompilerConfiguration(
            targetDirectory: File.createTempDir(),
            jointCompilationOptions: [memStub: true]
        )
        def parentDir = File.createTempDir()
        try {
            new File(parentDir, 'p').mkdir()
            new File(parentDir, 'q').mkdir()

            def a = new File(parentDir, 'p/A.java')
            a.write '''
                package p;
                public abstract class A {
                    public interface I { }
                }
            '''
            def b = new File(parentDir, 'q/B.groovy')
            b.write '''
                package q
                import p.A
                class B extends A {
                    static m() {
                        I
                    }
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            assert loader.loadClass('q.B').m() instanceof Class
        } finally {
            config.targetDirectory.deleteDir()
            parentDir.deleteDir()
        }
    }

    // GROOVY-8359
    @Test
    void testResolveInnerOfSuperType6() {
        def config = new CompilerConfiguration(
            targetDirectory: File.createTempDir(),
            jointCompilationOptions: [memStub: true]
        )
        def parentDir = File.createTempDir()
        try {
            new File(parentDir, 'p').mkdir()
            new File(parentDir, 'q').mkdir()

            def a = new File(parentDir, 'p/A.java')
            a.write '''
                package p;
                public abstract class A {
                    public interface I { }
                }
            '''
            def b = new File(parentDir, 'q/B.groovy')
            b.write '''
                package q
                import p.A
                class B extends A {
                    static m() {
                        I
                    }
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a)
            cu.compile()

            loader = new GroovyClassLoader(this.class.classLoader)
            cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(b)
            cu.compile()

            assert loader.loadClass('q.B').m() instanceof Class
        } finally {
            config.targetDirectory.deleteDir()
            parentDir.deleteDir()
        }
    }

    // GROOVY-8358
    @Test
    void testResolveInnerOfSuperType7() {
        assertScript '''
            class Outer implements I {
                static class Inner extends C {
                    static usage() {
                        new T() // whoami?
                    }
                }
            }

            class C implements H { }

            interface H {
                static class T {}
            }

            interface I {
                static class T {}
            }

            assert Outer.Inner.usage() instanceof H.T
        '''
    }

    // GROOVY-8358
    @Test
    void testResolveInnerOfSuperType8() {
        assertScript '''
            class C implements H { } // moved ahead of Outer

            class Outer implements I {
                static class Inner extends C {
                    static usage() {
                        new T() // whoami?
                    }
                }
            }

            interface H {
                static class T {}
            }

            interface I {
                static class T {}
            }

            assert Outer.Inner.usage() instanceof H.T
        '''
    }

    // GROOVY-9642
    @Test
    void testResolveInnerOfSuperType9() {
        assertScript '''
            class C {
                interface I {}
                static class T {}
            }
            class D extends C {
                static I one() {
                    new I() {}
                }
                static T two() {
                    new T() {}
                }
            }
            assert D.one() instanceof C.I
            assert D.two() instanceof C.T
        '''
    }

    @Test
    void testResolveInnerOfSuperType10() {
        assertScript '''
            abstract class A {
                static class B {}
            }

            def test(A.B[] bees) {
                assert bees != null
            }

            test(new A.B[0])
        '''
    }

    @Test
    void testResolveInnerOfSuperType10a() {
        assertScript '''
            abstract class A {
                static class B {}
            }

            def test(A.B... bees) {
                assert bees != null
            }

            test()
        '''
    }

    // GROOVY-8715
    @Test
    void testResolveInnerOfSuperType10b() {
        def config = new CompilerConfiguration(
            targetDirectory: File.createTempDir(),
            jointCompilationOptions: [memStub: true]
        )
        def parentDir = File.createTempDir()
        try {
            new File(parentDir, 'p').mkdir()

            def a = new File(parentDir, 'p/A.java')
            a.write '''
                package p;
                public abstract class A {
                    public interface I {}
                }
            '''
            def b = new File(parentDir, 'p/B.groovy')
            b.write '''
                package p
                def test(A.I... eyes) {
                    assert eyes != null
                }
                test()
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            loader.loadClass('p.B').main()
        } finally {
            config.targetDirectory.deleteDir()
            parentDir.deleteDir()
        }
    }

    // GROOVY-7762
    @Test
    void testResolveInnerOfSuperType12() {
        assertScript """
            class C extends ${Parent8914.canonicalName} {
                C() {
                    def innerOfSuper = new Nested()
                }
            }
            new C()
        """
    }

    // GROOVY-9866
    @Test
    void testResolveInnerOfSuperType13() {
        assertScript '''
            class X {                   // System
                interface Y {           // Logger
                    enum Z { ONE, TWO } // Level
                }
            }

            interface I extends X.Y { }

            class C implements I {
                def m(Z z) {
                    z.name()
                }
            }

            assert new C().m(X.Y.Z.ONE) == 'ONE'
        '''
    }

    // GROOVY-5679, GROOVY-5681
    @Test
    void testEnclosingMethodIsSet() {
        assertScript '''
            import groovy.transform.ASTTest
            import org.codehaus.groovy.ast.expr.*
            import static org.codehaus.groovy.classgen.Verifier.*

            class A {
                @ASTTest(phase=CLASS_GENERATION, value={
                    def initialExpression = node.parameters[0].getNodeMetaData(INITIAL_EXPRESSION)
                    assert initialExpression instanceof ConstructorCallExpression
                    def icn = initialExpression.type
                    assert icn instanceof org.codehaus.groovy.ast.InnerClassNode
                    assert icn.enclosingMethod != null
                    assert icn.enclosingMethod.name == 'bar'
                    assert icn.enclosingMethod.parameters.length == 0 // ensure the enclosing method is bar(), not bar(Object)
                })
                void bar(action = new Runnable() { void run() { x = 123 }}) {
                    action.run()
                }
                int x
            }
            def a = new A()
            a.bar()
            assert a.x == 123
        '''
    }

    // GROOVY-5681, GROOVY-9151
    @Test
    void testEnclosingMethodIsSet2() {
        assertScript '''
            import groovy.transform.*
            import org.codehaus.groovy.ast.expr.*
            import static org.codehaus.groovy.classgen.Verifier.*

            @Field Object result

            @ASTTest(phase=CLASS_GENERATION, value={
                def init = node.parameters[0].getNodeMetaData(INITIAL_EXPRESSION)
                assert init instanceof MapExpression
                assert init.mapEntryExpressions[0].valueExpression instanceof ConstructorCallExpression
                def type = init.mapEntryExpressions[0].valueExpression.type

                assert type.enclosingMethod != null
                assert type.enclosingMethod.name == 'bar'
                assert type.enclosingMethod.parameters.length == 0 // ensure the enclosing method is bar(), not bar(Map)
            })
            void bar(Map args = [action: new Runnable() { void run() { result = 123 }}]) {
                args.action.run()
            }

            bar()
        '''
    }

    // GROOVY-5681, GROOVY-9151
    @Test
    void testEnclosingMethodIsSet3() {
        assertScript '''
            import groovy.transform.ASTTest
            import org.codehaus.groovy.ast.expr.*
            import org.codehaus.groovy.ast.stmt.*
            import static org.codehaus.groovy.classgen.Verifier.*

            @ASTTest(phase=CLASS_GENERATION, value={
                def init = node.parameters[0].getNodeMetaData(INITIAL_EXPRESSION)
                assert init instanceof ConstructorCallExpression
                assert init.type.enclosingMethod != null
                assert init.type.enclosingMethod.name == 'bar'
                assert init.type.enclosingMethod.parameters.length == 0 // ensure the enclosing method is bar(), not bar(Runnable)

                assert init.type.getMethods('run')[0].code instanceof BlockStatement
                assert init.type.getMethods('run')[0].code.statements[0] instanceof ExpressionStatement
                assert init.type.getMethods('run')[0].code.statements[0].expression instanceof DeclarationExpression

                init = init.type.getMethods('run')[0].code.statements[0].expression.rightExpression
                assert init instanceof ConstructorCallExpression
                assert init.isUsingAnonymousInnerClass()
                assert init.type.enclosingMethod != null
                assert init.type.enclosingMethod.name == 'run'
                assert init.type.enclosingMethod.parameters.length == 0
            })
            void bar(Runnable runner = new Runnable() {
                @Override void run() {
                    def comparator = new Comparator<Integer>() {
                        int compare(Integer one, Integer two) {
                        }
                    }
                }
            }) {
                args.action.run()
            }
        '''
    }

    // GROOVY-6810
    @Test
    void testThisReferenceForAICInOpenBlock() {
        assertScript '''
            static void injectVariables(final def instance, def variables) {
                instance.class.declaredFields.each { field ->
                    if (variables[field.name]) {
                        boolean wasAccessible = field.isAccessible()
                        try {
                            field.accessible = true
                            field.set(instance, variables[field.name])
                        } catch (IllegalArgumentException | IllegalAccessException ex) {
                            throw new IllegalStateException("Cannot set field: " + field, ex)
                        } finally {
                            field.accessible = wasAccessible
                        }
                    }
                }
            }

            class Test {def p}
            def t = new Test()
            injectVariables(t, ['p': 'q'])
        '''
    }

    // GROOVY-4896
    @Test
    void testThisReferenceForAICInOpenBlock2() {
        assertScript '''
            def doSomethingUsingLocal(){
                logExceptions {
                    String s1 = "Ok"
                    Runnable ifA = new Runnable(){
                        void run(){
                            s1.toString()
                        }
                    }
                    ifA.run()
                }
            }

            def doSomethingUsingParamWorkaround(final String s2){
                logExceptions {
                    String s1=s2
                    Runnable ifA = new Runnable(){
                        void run(){
                            s1.toString()
                        }
                    }
                    ifA.run()
                }
            }

            def doSomethingUsingParam(final String s1){ // This always fails
                logExceptions {
                    Runnable ifA = new Runnable(){
                        void run(){
                            s1.toString()
                        }
                    }
                    ifA.run()
                }
            }

            def doSomethingEmptyRunnable(final String s1){
                logExceptions {
                    Runnable ifA = new Runnable(){
                        void run(){
                        }
                    }
                    ifA.run()
                }
            }


            def logExceptions(Closure c){
                try{
                    c.call()
                } catch (Throwable e){
                    return false
                }
                return true
            }

            assert doSomethingUsingLocal()
            assert doSomethingEmptyRunnable("")
            assert doSomethingUsingParamWorkaround("Workaround")
            assert doSomethingUsingParam("anyString")
        '''
    }

    // GROOVY-5582
    @Test
    void testAICExtendingAbstractInnerClass() {
        assertScript '''
            class Outer {
                int outer() { 1 }
                abstract class Inner {
                    abstract int inner()
                }
                int test() {
                    Inner inner = new Inner() {
                        int inner() { outer() }
                    }
                    inner.inner()
                }
            }

            assert new Outer().test() == 1
        '''
    }

    // GROOVY-10141
    @Test
    void testInnerClassIn2xAIC() {
        assertScript '''
            class Outer {
                class Inner {
                }
                def obj = new Object() {
                    String toString() {
                        new Object() {
                            String toString() {
                                new Inner()
                            }
                        }
                    }
                }
            }

            new Outer().obj.toString()
        '''
    }

    // GROOVY-8274
    @Test
    void testMethodMissing1() {
        assertScript '''
            class Outer {
                class Inner {
                    def methodMissing(String name, Object args) {
                        return name
                    }
                }

                def test(Closure c) {
                    c.resolveStrategy = Closure.DELEGATE_ONLY
                    c.delegate = new Inner()
                    c.call()
                }
            }

            def x = new Outer().test { ->
                hello() // missing
            }
            assert x == 'hello'
        '''
    }

    @Test
    void testMethodMissing2() {
        assertScript '''
            class Outer {
                class Inner {
                    def methodMissing(String name, Object args) {
                        return 42
                    }
                    def propertyMissing(String name) {
                        return 42
                    }
                }
            }

            def i = new Outer.Inner(new Outer())
            assert i.foo()  == 42
            assert i.foobar == 42
        '''
    }

    @Test
    void testMethodMissing3() {
        assertScript '''
            class Outer {
                static class Inner {
                    def methodMissing(String name, Object args) {
                        return 42
                    }
                    def propertyMissing(String name) {
                        return 42
                    }
                }
            }

            def i = new Outer.Inner()
            assert i.foo()  == 42
            assert i.foobar == 42
        '''
    }

    @Test
    void testMethodMissing4() {
        assertScript '''
            class Outer {
                static class Inner {
                    def methodMissing(String name, Object args) {
                        return 42
                    }
                    def propertyMissing(String name) {
                        return 42
                    }
                }
                static class Other extends Inner {
                }
            }

            def o = new Outer.Other()
            assert o.foo()  == 42
            assert o.foobar == 42
        '''
    }

    // GROOVY-6831
    @Test
    void testNestedPropertyHandling() {
        assertScript '''
            class Outer {
                private static List items = []
                void add() { items.add('Outer') }
                static class Inner {
                    void add() { items.add('Inner') }
                    static class InnerInner {
                        void add() { items.add('InnerInner') }
                        void set() { items = ['Overwritten'] }
                    }
                }
            }
            new Outer().add()
            new Outer.Inner().add()
            new Outer.Inner.InnerInner().add()
            assert Outer.items == ['Outer', 'Inner', 'InnerInner']
            new Outer.Inner.InnerInner().set()
            assert Outer.items == ['Overwritten']
        '''
    }

    // GROOVY-10935
    @Test
    void testNestedPropertyHandling2() {
        def err = shouldFail '''
            class Outer {
                static class Inner {}
            }
            new Outer.Inner().missing
        '''
        assert err.message =~ /No such property: missing for class: Outer.Inner/
    }

    // GROOVY-11612
    @Test
    void testNestedPropertyHandling3() {
        assertScript '''
            @groovy.transform.CompileStatic
            class Outer {
                private final String description
                Outer(Inner inner) {
                    this.description = inner.description
                }
                static class Inner {
                    public final String description = 'test'
                }
            }
            assert new Outer(new Outer.Inner()).description == 'test'
        '''
    }

    // GROOVY-11822
    @ParameterizedTest
    @ValueSource(strings=['void','Void','def','Object'])
    void testNestedPropertyHandling4(String returnType) {
        def err = shouldFail """
            class Upper {
                $returnType propertyMissing(String name, Object value) {
                    throw new MissingPropertyException(name, getClass())
                }
            }
            class Outer {
                static class Inner extends Upper {
                }
            }
            new Outer.Inner().missing = 42
        """
        assert err.message =~ /No such property: missing for class: Outer.Inner/
    }

    // GROOVY-11823
    @Test
    void testNestedPropertyHandling5() {
        assertScript '''
            class Upper {
                Object propertyMissing(String name) {
                    if (name == 'fizz') return 'buzz'
                    throw new MissingPropertyException(name, getClass())
                }
            }
            class Outer {
                static class Inner extends Upper {
                }
            }
            def inner = new Outer.Inner()
            assert inner.fizz == 'buzz'
        '''
    }

    // GROOVY-11875
    @Test
    void testNestedPropertyHandling6() {
        assertScript '''import java.util.concurrent.atomic.AtomicBoolean
            class Outer {
                private AtomicBoolean foo = [true]
                boolean isFoo() {
                    foo.get()
                }
                Boolean bar() {
                    def i = new Inner()
                    i.baz()
                }
                class Inner {
                    def baz() {
                        foo
                    }
                }
            }

            assert new Outer().bar()
        '''
    }

    // GROOVY-9618
    @Test
    void testNestedPropertyHandling7() {
        assertScript '''
            class Super {
                public static X = 1
                static getX() { 2 }
            }
            class Outer extends Super {
                static class Inner {
                    def m() { X }
                }
            }

            assert new Outer.Inner().m() == 2
        '''

        def err = shouldFail '''
            class Outer {
                public static X = 1
                static getX() { 2 }
                static class Inner {
                }
            }
            class Other extends Outer.Inner {
                def m() {
                    X // can't read super outer this way
                }
            }

            new Other().m()
        '''
        assert err.message =~ /No such property: X for class: Other/
    }

    // GROOVY-12627
    @Test
    void testNestedPropertyHandling8() {
        assertScript '''
            class Base {
                private String z = 'outer'
                private int n = 1
                class Sub extends Base {
                    def write() { { -> Sub.this.z = 'w' }(); Base.this.z }
                    def plusEq() { { -> Sub.this.z += 'w' }(); Base.this.z }
                    def increment() { { -> Sub.this.n++ }(); Base.this.n }
                    def nested() { { -> { -> Sub.this.z = 'w' }() }(); Base.this.z }
                    def lambda() { (() -> Sub.this.z = 'w')(); Base.this.z }
                    def spread() { { -> [Sub.this]*.z = 'w' }(); { -> [Sub.this]*.z }() }
                    def read() { Base.this.z = 'enclosing'; { -> Sub.this.z }() }
                }
                class Inner {
                    def write() { { -> Inner.this.z = 'w' }(); Base.this.z }
                    def spread() { { -> [Inner.this]*.z }() }
                    def local() { def i = this; { -> i.z = 'w' }(); Base.this.z }
                }
                def sub() { new Sub() }
                def inner() { new Inner() }
            }
            assert new Base().sub().read() == 'enclosing'
            assert new Base().sub().write() == 'w'
            assert new Base().sub().plusEq() == 'outerw'
            assert new Base().sub().increment() == 2
            assert new Base().sub().nested() == 'w'
            assert new Base().sub().lambda() == 'w'
            assert new Base().sub().spread() == ['w']
            assert new Base().inner().write() == 'w'
            assert new Base().inner().spread() == ['outer']
            assert new Base().inner().local() == 'w'
        '''
    }

    // GROOVY-12627
    @ParameterizedTest
    @ValueSource(strings=['CompileDynamic','TypeChecked'])
    void testNestedPropertyHandling9(String mode) {
        assertScript """
            import groovy.transform.*

            class Base {
                private String z = 'outer'
                @$mode
                class Sub extends Base {
                    def write() { def s = this; { -> s.z = 'w' }(); Base.this.z }
                    def read() { Base.this.z = 'enclosing'; def s = this; { -> s.z }() }
                }
                def sub() { new Sub() }
            }
            assert new Base().sub().read() == 'enclosing'
            assert new Base().sub().write() == 'w'
        """
    }

    // GROOVY-7312
    @Test
    void testInnerClassOfInterfaceIsStatic() {
        assertScript '''
            import static java.lang.reflect.Modifier.*

            interface Baz {
                class Pls {}
            }

            assert isStatic(Baz.Pls.modifiers)
        '''
    }

    // GROOVY-7312
    @Test
    void testInnerClassOfInterfaceIsStatic2() {
        assertScript '''
            import groovy.transform.ASTTest
            import org.objectweb.asm.Opcodes

            @ASTTest(phase = CLASS_GENERATION, value = {
                assert node.innerClasses.every { it.modifiers & Opcodes.ACC_STATIC }
            })
            interface Baz {
                def foo = { "bar" }
            }
            null
        '''
    }

    // GROOVY-8914
    @Test
    void testNestedClassInheritingFromNestedClass() {
        assert new Outer8914.Nested() // control

        assertScript """
            class OuterReferencingPrecompiled {
                static class Nested extends ${Parent8914.Nested.canonicalName} {}
            }
            assert new OuterReferencingPrecompiled.Nested()
        """
    }

    // GROOVY-6809
    @Test
    void testReferenceToUninitializedThis() {
        def err = shouldFail '''
            class Test {
                static main(args) {
                    def a = new A()
                }

                static class A {
                    A() {
                        def b = new B()
                    }

                    class B extends A {
                        B() {
                            super(A.this)
                        }
                    }
                }
            }
        '''

        assert err.message =~ /Could not find matching constructor for: Test.A\(Test.A\)/
    }

    // GROOVY-6809
    @Test
    void testReferenceToUninitializedThis2() {
        assertScript '''
            class A {
                A() {
                    this(new Runnable() {
                        @Override
                        void run() {
                        }
                    })
                }

                private A(Runnable action) {
                }
            }

            new A()
        '''
    }

    // GROOVY-6809
    @Test
    void testReferenceToUninitializedThis3() {
        assertScript '''
            class A {
                A(x) {
                }
            }
            class B extends A {
              B() {
                super(new Object() {})
              }
            }

            new B()
        '''
    }

    // GROOVY-9168
    @Test
    void testReferenceToUninitializedThis4() {
        def err = shouldFail '''
            class Outer {
              class Inner {
              }
              Outer(Inner inner) {
              }
              Outer() {
                  this(new Inner())
              }
            }
            new Outer()
        '''

        assert err.message =~ / Cannot reference 'this' before supertype constructor has been called. /
    }

    // GROOVY-9168
    @Test
    void testReferenceToUninitializedThis5() {
        def err = shouldFail '''
            class Outer {
              class Inner {
              }
              Outer(Inner inner = new Inner()) {
              }
            }
            new Outer()
        '''

        assert err.message =~ / Cannot reference 'this' before supertype constructor has been called. /
    }

    // GROOVY-9168
    @Test
    void testReferenceToUninitializedThis6() {
        assertScript '''
            import groovy.transform.ASTTest
            import java.util.concurrent.Callable
            import org.codehaus.groovy.ast.expr.*
            import static org.codehaus.groovy.classgen.Verifier.*

            class A {
                @ASTTest(phase=CLASS_GENERATION, value={
                    def init = node.parameters[0].getNodeMetaData(INITIAL_EXPRESSION)
                    assert init instanceof ConstructorCallExpression
                    assert init.isUsingAnonymousInnerClass()
                    assert init.type.enclosingMethod != null
                    assert init.type.enclosingMethod.name == '<init>'
                    assert init.type.enclosingMethod.parameters.length == 0 // ensure the enclosing method is A(), not A(Runnable)
                })
                A(Callable action = new Callable() { def call() { return 42 }}) {
                    this.action = action
                }
                Callable action
            }

            def a = new A()
            assert a.action.call() == 42
        '''
    }

    // GROOVY-12514: 'Type.this' within a nested class Type is 'this'
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedThisOfCurrentNestedClass(String mode) {
        assertScript """
            import java.util.function.Supplier

            $mode
            class Top {
                String id = 't'
                static class N {
                    String id = 'n'
                    String pm() { 'pm' }
                    String test() {
                        Supplier<String> s = () -> N.this.id
                        N.this.id + N.this.pm() + { -> N.this.id }() + s.get()
                    }
                    String write() { N.this.id = 'w'; id }
                }
                class I {
                    String id = 'i'
                    String test() { I.this.id + { -> I.this.id }() + Top.this.id }
                }
                enum E {
                    A
                    String test() { E.this.name() }
                }
            }
            def top = new Top()
            assert new Top.N().test() == 'npmnn'
            assert new Top.N().write() == 'w'
            assert new Top.I(top).test() == 'iit'
            assert Top.E.A.test() == 'A'
        """
    }

    // GROOVY-12514: 'Type.this.name' within an inner subclass reads what 'this.name' reads
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedThisOfCurrentInnerSubclass(String mode) {
        assertScript """
            $mode
            class Base {
                private String z
                public String pub
                String prop
                Base(String v) { z = v; pub = v; prop = v }
                String getZ0() { z }
                class Sub extends Base {
                    Sub(String v) { super(v) }
                    List read() {
                        [Sub.this.z, this.z, { -> Sub.this.z }(), (() -> Sub.this.z)(),
                         Sub.this.pub, Sub.this.prop, { -> Sub.this.prop }(), Sub.this.toString()]
                    }
                    List write() { Sub.this.z = 'w'; [z0, Base.this.z0] }
                    String toString() { 's' }
                }
                List test() { [new Sub('inner').read(), new Sub('inner').write()] }
            }
            assert new Base('outer').test() == [
                ['outer', 'outer', 'outer', 'outer', 'inner', 'inner', 'inner', 's'],
                ['inner', 'w']
            ]
        """
    }

    // GROOVY-12514
    @Test
    void testQualifiedThisOfCurrentNestedClassInStaticContext() {
        def err = shouldFail CompilationFailedException, '''
            class Top {
                static class N {
                    static m() { N.this }
                }
            }
        '''
        assert err.message.contains("within static nested class 'Top" + '$' + "N' is not allowed in a static context.")
    }

    // GROOVY-12514: 'Type.super' within a nested class Type is 'super'
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedSuperOfCurrentNestedClass(String mode) {
        assertScript """
            import java.util.function.Supplier

            class Base {
                String q = 'q:base'
                String m() { 'm:base' }
                String getP() { 'p:base' }
            }
            $mode
            class Top {
                static class N extends Base {
                    String q = 'q:n'
                    String m() { 'm:n' }
                    String getP() { 'p:n' }
                    List<String> test() {
                        Supplier<String> s = () -> N.super.m()
                        [N.super.m(), N.super.p, N.super.q, { -> N.super.m() }(), s.get()]
                    }
                }
                class I extends Base {
                    String m() { 'm:i' }
                    List<String> test() { [I.super.m(), { -> I.super.m() }()] }
                }
                enum E {
                    A
                    String toString() { 'e' }
                    String test() { E.super.toString() }
                }
            }
            assert new Top.N().test() == ['m:base', 'p:base', 'q:base', 'm:base', 'm:base']
            assert new Top.I(new Top()).test() == ['m:base', 'm:base']
            assert Top.E.A.test() == 'A'
        """
    }

    // GROOVY-12514
    @Test
    void testQualifiedSuperOfCurrentNestedClassInStaticContext() {
        def err = shouldFail CompilationFailedException, '''
            class Top {
                static class N {
                    static m() { N.super.toString() }
                }
            }
        '''
        assert err.message.contains("within static nested class 'Top" + '$' + "N' is not allowed in a static context.")
    }

    // GROOVY-12517: 'Outer.super' within a class nested in Outer is the superclass of the enclosing instance
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedSuperOfOuterClass(String mode) {
        assertScript """
            import java.util.function.Supplier

            class Base {
                String q = 'q:base'
                boolean f = true
                int n = 1
                String m() { 'm:base' }
                String m(String s) { 'm:base:' + s }
                String getP() { 'p:base' }
                String s = 's:base'
                void setS(String value) { s = 'set:' + value }
            }
            $mode
            class Outer extends Base {
                String q = 'q:outer'
                boolean f = false
                int n = 100
                String m() { 'm:outer' }
                String m(String s) { 'm:outer:' + s }
                String getP() { 'p:outer' }
                void setS(String value) { }
                class In {
                    List read() {
                        Supplier<String> lambda = () -> Outer.super.m()
                        [Outer.super.m(), Outer.super.m('x'), Outer.super.p, Outer.super.q, Outer.super.f,
                         { -> Outer.super.m() + Outer.super.q }(), lambda.get()]
                    }
                    List write() {
                        Outer.super.q = 'w'
                        Outer.super.s = 'v'
                        def c = { -> Outer.super.n += 5 }
                        [Outer.super.n++, c(), Outer.super.q, Outer.super.s, Outer.super.n]
                    }
                    class Deep {
                        String read() { Outer.super.m() + Outer.super.q }
                    }
                }
                List anonymous() {
                    new Object() {
                        List read() { [Outer.super.m(), Outer.super.p, { -> Outer.super.q }()] }
                    }.read()
                }
            }
            def outer = new Outer()
            def inner = new Outer.In(outer)
            assert inner.read() == ['m:base', 'm:base:x', 'p:base', 'q:base', true, 'm:baseq:base', 'm:base']
            assert new Outer.In.Deep(inner).read() == 'm:baseq:base'
            assert outer.anonymous() == ['m:base', 'p:base', 'q:base']
            assert inner.write() == [1, 7, 'w', 'set:v', 7]
            assert [outer.q, outer.f, outer.n] == ['q:outer', false, 100]
        """
    }

    // GROOVY-12517, GROOVY-12521: 'Outer.super.x = v' chooses among the setters of the superclass
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedSuperOfOuterClassWithOverloadedSetters(String mode) {
        assertScript """
            class Base {
                List log = []
                String x = 'x'
                int n = 1
                void setX(int i) { log << 'x:int:' + i }
                void setX(String s) { log << 'x:string:' + s; this.@x = s }
                void setN(String s) { log << 'n:string:' + s }
                void setN(int i) { log << 'n:int:' + i; this.@n = i }
            }
            $mode
            class Outer extends Base {
                String x = 'outer'
                int n = 100
                class In {
                    List test() {
                        Outer.super.x = 'a'
                        Outer.super.x = 1
                        Outer.super.x += 'b'
                        Outer.super.n++
                        def c = { -> Outer.super.n += 10 }
                        c()
                        log + [Outer.super.x, Outer.super.n, x, n]
                    }
                }
            }
            assert new Outer.In(new Outer()).test() == ['x:string:a', 'x:int:1', 'x:string:ab', 'n:int:2', 'n:int:12', 'ab', 12, 'outer', 100]
        """
    }

    // GROOVY-12517: 'Outer.super.@name' and 'N.super.@name' are fields of the superclass
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedSuperField(String mode) {
        assertScript """
            import java.util.function.Supplier

            class Base {
                protected String x = 'x:base'
                protected int n = 1
                String base() { x + n }
            }
            $mode
            class Top {
                static class N extends Base {
                    protected String x = 'x:n'
                    protected int n = 10
                    List test() {
                        Supplier<String> lambda = () -> N.super.@x
                        List read = [N.super.@x, { -> N.super.@x }(), lambda.get()]
                        N.super.@x = 'w'
                        N.super.@n++
                        def c = { -> N.super.@n += 5 }
                        c()
                        read + [base(), x + n]
                    }
                }
            }
            $mode
            class Outer extends Base {
                protected String x = 'x:outer'
                protected int n = 100
                class In {
                    List test() {
                        Supplier<String> lambda = () -> Outer.super.@x
                        List read = [Outer.super.@x, { -> Outer.super.@x }(), lambda.get()]
                        Outer.super.@x = 'w'
                        Outer.super.@n++
                        def c = { -> Outer.super.@n += 5 }
                        c()
                        read + [Outer.this.base(), Outer.this.@x + Outer.this.@n]
                    }
                }
            }
            assert new Top.N().test() == ['x:base', 'x:base', 'x:base', 'w7', 'x:n10']
            assert new Outer.In(new Outer()).test() == ['x:base', 'x:base', 'x:base', 'w7', 'x:outer100']
        """
    }

    // GROOVY-12517: 'Outer.super' is the superclass of Outer, also for an instance of a subclass of Outer
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedSuperOfOuterClassWithInstanceOfSubclass(String mode) {
        assertScript """
            class Base {
                String q = 'q:base'
                protected String x = 'x:base'
                String m() { 'm:base' }
                String getP() { 'p:base' }
                String base() { q + ',' + x }
            }
            $mode
            class Outer extends Base {
                String q = 'q:outer'
                protected String x = 'x:outer'
                String m() { 'm:outer' }
                String getP() { 'p:outer' }
                class In {
                    List test() {
                        List read = [Outer.super.q, Outer.super.@x, Outer.super.m(), Outer.super.p, { -> Outer.super.q + Outer.super.m() }()]
                        Outer.super.q = 'q:w'
                        Outer.super.@x = 'x:w'
                        read + [Outer.this.base()]
                    }
                }
            }
            class Sub extends Outer {
                String q = 'q:sub'
                protected String x = 'x:sub'
                String m() { 'm:sub' }
                String getP() { 'p:sub' }
            }
            def sub = new Sub()
            assert new Outer.In(sub).test() == ['q:base', 'x:base', 'm:base', 'p:base', 'q:basem:base', 'q:w,x:w']
            assert [sub.q, sub.@x] == ['q:sub', 'x:sub']
        """
    }

    // GROOVY-12517: Outer inherits the members, and the statically compiled subclass has no super$ methods for them
    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testQualifiedSuperOfOuterClassWithInstanceOfStaticallyCompiledSubclass(String mode) {
        assertScript """
            class Base {
                String p = 'p:base'
                String m() { 'm:base' }
            }
            $mode
            class Outer extends Base {
                class In {
                    List test() {
                        List read = [Outer.super.m(), Outer.super.p, { -> Outer.super.m() + ',' + Outer.super.p }()]
                        read << new Object() { String toString() { Outer.super.m() } }.toString()
                        Outer.super.p = 'p:w'
                        read + [Outer.super.p]
                    }
                }
            }
            @groovy.transform.CompileStatic
            class Sub extends Outer {
                String m() { 'm:sub' }
                String getP() { 'p:sub' }
                void setP(String p) { super.setP('p:sub') }
            }
            assert new Outer.In(new Sub()).test() == ['m:base', 'p:base', 'm:base,p:base', 'm:base', 'p:w']
        """
    }

    // GROOVY-12517: a dynamic Outer has the super$ methods that a statically compiled inner class calls
    @Test
    void testQualifiedSuperOfDynamicOuterClassFromStaticallyCompiledInnerClass() {
        assertScript '''
            class Base {
                String p = 'p:base'
                String m(String x) { 'm:base:' + x }
            }
            class Outer extends Base {
                @groovy.transform.CompileStatic
                class In {
                    List test() {
                        List read = [Outer.super.p, Outer.super.m('a'), { -> Outer.super.m('b') }()]
                        Outer.super.p = 'p:w'
                        read + [Outer.super.p]
                    }
                }
            }
            @groovy.transform.CompileStatic
            class Sub extends Outer {
                String m(String x) { 'm:sub' }
                String getP() { 'p:sub' }
                void setP(String p) { super.setP('p:sub') }
            }
            assert new Outer.In(new Outer()).test() == ['p:base', 'm:base:a', 'm:base:b', 'p:w']
            assert new Outer.In(new Sub()).test() == ['p:base', 'm:base:a', 'm:base:b', 'p:w']
        '''
    }

    // GROOVY-12517: a static method of Outer's superclass needs no super$ helper of Outer
    @CompileModesTest
    void testQualifiedSuperOfOuterClassForStaticMethod(String mode) {
        assertScript """
            import java.util.function.Supplier

            class Base {
                static String sm() { 'base' }
                static String sn() { 'base-n' }
            }
            $mode
            class Outer extends Base {
                static String sm() { 'outer' }
                class In {
                    String plain() { Outer.super.sm() + Outer.super.sn() }
                    String closure() { def c = { -> Outer.super.sm() + Outer.super.sn() }; c() }
                    String lambda() { Supplier<String> s = () -> Outer.super.sm() + Outer.super.sn(); s.get() }
                    String nested() { { -> { -> Outer.super.sm() }() }() }
                }
            }
            def i = new Outer.In(new Outer())
            assert i.plain() == 'basebase-n'
            assert i.closure() == 'basebase-n'
            assert i.lambda() == 'basebase-n'
            assert i.nested() == 'base'
        """
    }

    // GROOVY-12517: an extension method is a static method, too
    @CompileModesTest
    void testQualifiedSuperOfOuterClassForExtensionMethod(String mode) {
        assertScript """
            $mode
            class Outer extends ArrayList<String> {
                String first() { 'outer' }
                class In {
                    String plain() { Outer.super.first() }
                    String closure() { def c = { -> Outer.super.first() }; c() }
                }
            }
            def o = new Outer(); o << 'a' << 'b'
            def i = new Outer.In(o)
            assert i.plain() == 'a'
            assert i.closure() == 'a'
        """
    }

    // GROOVY-12517
    @Test
    void testQualifiedSuperOfOuterClassWithoutEnclosingInstance() {
        [
            'static class N { def m() { Outer.super.m() } }'                         : 'Outer$N',
            'static m() { new Object() { String toString() { Outer.super.m() } } }' : 'Outer$1',
        ].each { code, where ->
            for (mode in ['', '@groovy.transform.CompileStatic']) {
                def err = shouldFail CompilationFailedException, """
                    class Base { String m() { 'm' } }
                    $mode
                    class Outer extends Base {
                        $code
                    }
                """
                assert err.message.contains("The usage of 'Class.this' and 'Class.super' is not allowed in '$where', which has no enclosing instance of 'Outer'.")
            }
        }
    }

    // GROOVY-12512: 'Outer.this' needs an enclosing instance at every level
    @ParameterizedTest
    @CsvSource([
        'static m() { new Runnable() { void run() { Box.this.pm() } }.run() }               ,Box$1',
        'static m() { def c = { -> new Runnable() { void run() { Box.this.pm() } } }; c() } ,Box$1',
        'static Runnable r = new Runnable() { void run() { Box.this.pm() } }                ,Box$1',
        'static class N { def m() { Box.this.pm() } }                                       ,Box$N',
        'static class N { class In { def m() { Box.this.pm() } } }                          ,Box$N',
        'Box(Runnable r) {}; Box() { this(new Runnable() { void run() { Box.this.pm() } }) },Box$1'
    ])
    void testOuterThisWithoutEnclosingInstance(String code, String where) {
        def err = shouldFail CompilationFailedException, '''
            class Box {
                String pm() { 'pm' }
                CODE
            }
        '''.replace('CODE', code.trim())
        assert err.message.contains("The usage of 'Class.this' and 'Class.super' is not allowed in '$where', which has no enclosing instance of 'Box'.")
    }

    // GROOVY-12621: an enum constant body has no enclosing instance
    @Test
    void testOuterThisInEnumConstantBody() {
        def err = shouldFail CompilationFailedException, '''
            enum E {
                A { def m() { E.this } }
            }
        '''
        assert err.message.contains("The usage of 'Class.this' and 'Class.super' is not allowed in 'E\$1', which has no enclosing instance of 'E'.")
    }

    // GROOVY-12512: an argument of this(...) or super(...) is in a static context
    @Test
    void testOuterFieldFromAnonymousClassInSpecialConstructorCall() {
        def err = shouldFail CompilationFailedException, '''
            class Box {
                String id = 'box'
                Box(Runnable r) {}
                Box() { this(new Runnable() { void run() { id } }) }
            }
        '''
        assert err.message.contains("Apparent variable 'id' was found in a static scope")
    }

    // GROOVY-12512
    @Test
    void testOuterThisWithEnclosingInstance() {
        assertScript '''
            class Box {
                String pm() { 'pm' }
                class In {
                    String m() { Box.this.pm() }
                }
                static class N {
                    String pn() { 'pn' }
                    class In {
                        String m() { N.this.pn() }
                    }
                }
                String m() {
                    new Object() {
                        String toString() { Box.this.pm() + new Object() { String toString() { Box.this.pm() } }.toString() }
                    }.toString()
                }
            }
            def box = new Box()
            assert new Box.In(box).m() == 'pm'
            assert new Box.N.In(new Box.N()).m() == 'pn'
            assert box.m() == 'pmpm'
        '''
    }

    // GROOVY-12771
    @Test
    void testInheritedMemberClassResolvedInNestedClass() {
        // direct superclass, static and non-static nested classes
        assertScript '''
            class Outer {
                class Inner {}
                static class StaticInner {}
            }
            class Sub extends Outer {
                Inner a
                static class Nested {
                    StaticInner b
                    Inner c
                }
                class NonStaticNested {
                    StaticInner d
                    Inner e
                }
            }
            assert Sub.Nested.getDeclaredField('b').type == Outer.StaticInner
            assert Sub.Nested.getDeclaredField('c').type == Outer.Inner
            assert Sub.NonStaticNested.getDeclaredField('d').type == Outer.StaticInner
            assert Sub.NonStaticNested.getDeclaredField('e').type == Outer.Inner
        '''

        // multi-level inheritance and deeply nested class + interface member class
        assertScript '''
            interface HasMember {
                class InterfaceMember {}
            }
            class Grand implements HasMember {
                static class GrandInner {}
            }
            class Parent extends Grand {
                static class ParentInner {}
            }
            class Child extends Parent {
                static class Mid {
                    static class Deep {
                        GrandInner g
                        ParentInner p
                        InterfaceMember i
                    }
                }
            }
            assert Child.Mid.Deep.getDeclaredField('g').type == Grand.GrandInner
            assert Child.Mid.Deep.getDeclaredField('p').type == Parent.ParentInner
            assert Child.Mid.Deep.getDeclaredField('i').type == HasMember.InterfaceMember
        '''

        // JLS 6.5.5.1: innermost enclosing scope shadows outer enclosing scope
        assertScript '''
            class Outer {
                static class Shared { String id = 'outer' }
                static class Mid {
                    static class Shared { String id = 'mid' }
                    static class Deep {
                        Shared s = new Shared()
                    }
                }
            }
            assert new Outer.Mid.Deep().s.id == 'mid'
        '''

        // subclass member shadows superclass member in nested class
        assertScript '''
            class Base {
                static class Item { String from = 'base' }
            }
            class Derived extends Base {
                static class Item { String from = 'derived' }
                static class Nested {
                    Item item = new Item()
                }
            }
            assert new Derived.Nested().item.from == 'derived'
        '''

        // private member class of superclass is not inherited into subclass's nested class,
        // while protected member class is visible
        assertScript '''
            class Base {
                protected static class ProtInner {}
            }
            class Sub extends Base {
                private static class OwnPriv {}
                static class Nested {
                    ProtInner p
                    OwnPriv o
                }
            }
            assert Sub.Nested.getDeclaredField('p').type == Base.ProtInner
            assert Sub.Nested.getDeclaredField('o').type == Sub.OwnPriv
        '''

        def err = shouldFail '''
            class Base {
                private static class Secret {}
            }
            class Sub extends Base {
                static class Nested {
                    Secret s
                }
            }
        '''
        assert err.message.contains('unable to resolve class Secret')
    }
}

//------------------------------------------------------------------------------

class Parent8914 {
    static class Nested {}
}

class Outer8914 {
    static class Nested extends Parent8914.Nested {}
}
