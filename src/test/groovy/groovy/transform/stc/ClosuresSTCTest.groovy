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

import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.codehaus.groovy.control.messages.WarningMessage
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

/**
 * Unit tests for static type checking : closures.
 */
class ClosuresSTCTest extends StaticTypeCheckingTestCase {

    @Test
    void testCallClosure1() {
        assertScript '''
            def c = { return 'foo' }
            assert c() == 'foo'
        '''
    }

    @Test
    void testCallClosure2() {
        assertScript '''
            def c = { -> return 'foo' }
            assert c() == 'foo'
        '''
    }

    // GROOVY-11394
    @Test
    void testCallClosure3() {
        shouldFailWithMessages '''
            def c = { -> }
            c("")
        ''',
        'Cannot call closure that accepts [] with [java.lang.String]'
    }

    @Test
    void testCallClosure4() {
        assertScript '''
            def c = { int a, int b -> a + b }
            assert c(5, 7) == 12
        '''
    }

    @Test
    void testCallClosure5() {
        shouldFailWithMessages '''
            def c = { int a, int b -> a + b }
            c('5', '7')
        ''',
        'Cannot call closure that accepts [int, int] with [java.lang.String, java.lang.String]'
    }

    @Test
    void testCallClosure6() {
        assertScript '''
            def result = { int a, int b -> a + b }(5, 7)
            assert result == 12
        '''
    }

    @Test
    void testCallClosure7() {
        shouldFailWithMessages '''
            { int a, int b -> a + b }('5', 7)
        ''',
        'Cannot call closure that accepts [int, int] with [java.lang.String, int]'
    }

    // GROOVY-6365
    @Test
    void testCallClosure8() {
        assertScript '''
            def c = { Object[] args -> args.length }
            assert c('one', 'two') == 2
        '''
    }

    // GROOVY-10071
    @Test
    void testCallClosure9() {
        assertScript '''
            def c = { ... zeroOrMore -> return 'foo' + zeroOrMore }
            assert c('bar', 'baz') == 'foo[bar, baz]'
            assert c('bar') == 'foo[bar]'
            assert c() == 'foo[]'
        '''
    }

    // GROOVY-10072
    @Test
    void testCallClosure10() {
        assertScript '''
            def c = { p = 'foo' -> return p }
            assert c('bar') == 'bar'
            assert c() == 'foo'
        '''
    }

    // GROOVY-10072
    @Test
    void testCallClosure11() {
        assertScript '''
            def c = { Number n, Number total = 41 -> total += n }
            assert c(1) == 42
        '''
    }

    // GROOVY-10072
    @Test
    void testCallClosure12() {
        shouldFailWithMessages '''
            def c = { Number n, Number total = new Date() -> total += n }
        ''',
        'Cannot assign value of type java.util.Date to variable of type java.lang.Number'
    }

    // GROOVY-10636
    @Test
    void testCallClosure13() {
        assertScript '''
            def f(Closure<Number>... closures) {
                closures*.call().sum()
            }
            Object result = f({->1},{->2})
            assert result == 3
        '''
    }

    // GROOVY-10636
    @Test
    void testCallClosure14() {
        shouldFailWithMessages '''
            def f(Closure<Number>... closures) {
            }
            f({->1},{->'x'})
        ''',
        'Cannot return value of type java.lang.String for closure expecting java.lang.Number'
    }

    // GROOVY-11023
    @Test
    void testCallClosure15() {
        assertScript '''
            def c = { p, q = p.toString() -> '' + p + q }
            assert c('foo', 'bar') == 'foobar'
            assert c('foo') == 'foofoo'
        '''
    }

    // GROOVY-11394
    @Test
    void testCallClosure16() {
        assertScript '''
            def c = { Object[] arr, opt = null -> Arrays.toString(arr) + opt }
            def x = c()
            assert x == '[]null'
            def y = c(1)
            assert y == '[1]null'
            def z = c(null)
            assert z == 'nullnull'
        '''
    }

    // GROOVY-11400
    @Test
    void testCallClosure17() {
        assertScript '''
            def c = { p -> p }
            assert c('foo') == 'foo'
            c = { p, q -> '' + p + q }
            assert c('foo', 'bar') == 'foobar'
            def cc; cc = c
            assert cc('foo', 'bar') == 'foobar'
        '''
        shouldFailWithMessages '''
            def c = { p -> p }
            c = { p, q -> '' + p + q }
            c('foo')
        ''',
        'Cannot call closure that accepts [java.lang.Object, java.lang.Object] with [java.lang.String]'
    }

    // GROOVY-11448
    @Test
    void testCallClosure18() {
        assertScript '''
            def c = { int x = 0, int[] y = new int[0] -> return x }
            assert c( ) == 0
            assert c(1) == 1
        '''
    }

    // GROOVY-5705
    @Test
    void testCallClosure19() {
        assertScript '''
            class Foo {
                Closure c = { it }
                def test() {
                    c("123")
                }
            }

            String result = new Foo().test()
            assert result == '123'
        '''
        shouldFailWithMessages '''
            class Foo {
                Closure c = { -> }
                static test() {
                    c()
                }
            }
        ''',
        'Cannot find matching method java.lang.Class#c() or static method Foo#c()'
    }

    // GROOVY-11366
    @Test
    void testCallClosure20() {
        assertScript '''
            class Bar {
                Closure c = { it }
            }
            class Foo extends Bar {
                def test() {
                    c("123")
                }
            }

            String result = new Foo().test()
            assert result == '123'
        '''
    }

    // GROOVY-5881
    @Test
    void testCallClosure21() {
        assertScript '''
            Map<Integer, Closure<Integer>> m = [1: { int i -> i }, 2: Closure.IDENTITY]
            int result = 0
            for (e in m) {
                def c = e.value
                def x = c(e.key)
                assert x == e.key
                result += e.value(e.key)
            }
            assert result == 3
        '''
    }

    // GROOVY-6324
    @Test
    void testCallClosure22() {
        assertScript '''
            class Car { Closure<String> model }
            def c = new Car(model: {->'Tesla'})
            assert c.model() == 'Tesla'
        '''
    }

    @Test
    void testClosureReturnTypeInference1() {
        assertScript '''
            def c = { int a, int b -> return a + b }
            int total = c(2, 3)
            assert total == 5
        '''
    }

    @Test
    void testClosureReturnTypeInference2() {
        assertScript '''
            int total = { int a, int b -> return a + b }(2, 3)
        '''
    }

    @Test
    void testClosureReturnTypeInference3() {
        shouldFailWithMessages '''
            def c = { int x ->
                if (x == 0) {
                    1L
                } else {
                    x
                }
            }
            byte res = c(0)
        ''',
        'Possible loss of precision from long to byte'
    }

    // GROOVY-9907
    @Test
    void testClosureReturnTypeInference4() {
        assertScript '''
            Integer foo(x) {
                if (x instanceof Integer) {
                    def bar = { -> return x }
                    return bar.call()
                }
                return 0
            }
            assert foo(1) == 1
        '''
    }

    // GROOVY-9971
    @Test
    void testClosureReturnTypeInference5() {
        assertScript '''
            def m(Closure<String> c) {
                c.call()
            }
            final x = 123
            Closure<String> c = { -> "x=$x" }
            String type = c.call().class.name
            assert type == 'java.lang.String'
            type = (m { -> "x=$x" }).class.name
            assert type == 'java.lang.String' // not GStringImpl
        '''
    }

    // GROOVY-10082, GROOVY-10277
    @Test
    void testClosureReturnTypeInference6() {
        assertScript '''
            class A {}
            class B extends A {}
            Closure<A> c = { -> new B() }

            def result = c()
            assert result instanceof A
            assert result instanceof B
        '''
        shouldFailWithMessages '''
            Closure<String> c = { -> 42 }
        ''',
        'Cannot return value of type int for closure expecting java.lang.String'
    }

    // GROOVY-10091, GROOVY-10277
    @Test
    void testClosureReturnTypeInference7() {
        shouldFailWithMessages '''
            class A<T> {}
            class B extends A<Number> {}
            class X extends A<String> {}
            class Y<Z> extends A<Number> {}

            Closure<A<Number>> c
            c = { -> return new B() }
            c = { -> return new X() }
            c = { -> return new Y<String>() }
        ''',
        'Cannot return value of type X for closure expecting A<java.lang.Number>'
    }

    // GROOVY-10792
    @Test
    void testClosureReturnTypeInference8() {
        shouldFailWithMessages '''
            void proc(Closure<Boolean> c) {
                boolean result = c().booleanValue()
                assert !result
            }
            def list = []
            proc {
                list
            }
        ''',
        'Cannot return value of type java.util.ArrayList<java.lang.Object> for closure expecting java.lang.Boolean'
    }

    // GROOVY-7713, GROOVY-8202
    @Test
    void testClosureReturnTypeInference9() {
        assertScript '''
            void proc() {
            }
            String test0(flag) {
                if (flag) {
                    'foo'
                } else {
                    proc()
                }
            }
            String test1(flag) {
                Closure<String> c = { ->
                    if (flag) {
                        'bar'
                    } else {
                        proc()
                        null
                    }
                }
                c.call()
            }
            String test2(flag) {
                Closure<String> c = { ->
                    if (flag) {
                        'baz'
                    } else {
                        proc()
                    }
                }
                c.call()
            }

            assert test0(true) == 'foo'
            assert test1(true) == 'bar'
            assert test2(true) == 'baz'
            assert test0(false) == null
            assert test1(false) == null
            assert test2(false) == null
        '''

        assertScript '''
            Closure<Void> c = { flag ->
                if (flag) {
                    print 'true'
                } else {
                    print 'false'
                }
            }
        '''
    }

    // GROOVY-5145
    @Test
    void testCollect1() {
        assertScript '''
            List<String> strings = [1,2,3].collect { it.toString() }
        '''
    }

    // GROOVY-5145
    @Test
    void testCollect2() {
        assertScript '''
            class StringClosure extends Closure<String> {
                StringClosure() { super(null,null) }
                void doCall(int x) { x }
            }
            List<String> strings = [1,2,3].collect(new StringClosure())
        '''
    }

    // GROOVY-11685
    @Test
    void testCollect3() {
        assertScript '''
            List<Number> test(List<String> strings) {
                List<Number> numbers = []
                if (true) {
                    numbers = strings.collect { string ->
                        if (!string.isNumber()) return
                        (Number) Integer.parseInt(string)
                    }
                }
                numbers
            }
            assert test(['1','2','3','x']) == [1,2,3,null]
        '''
    }

    @Test
    void testWithIntReturnType() {
        assertScript '''
            class Test {
               static int a(String s) {
                    s.toCharArray().with {
                        length
                    }
                }
            }
            assert Test.a( 'Daniel' ) == 6
        '''
    }

    @Test
    void testWithLongReturnType() {
        assertScript '''
            class Test {
               static long a() {
                    Long.with {
                        MAX_VALUE
                    }
                }
            }
            assert Test.a() == Long.MAX_VALUE
        '''
    }

    @Test
    void testWithStringReturnType() {
        assertScript '''
            class Test {
              static String a( String s ) {
                s.with { String it -> it.toLowerCase() }
              }
            }
            assert Test.a( 'TIM' ) == 'tim'
        '''
    }

    // GROOVY-5907
    @Test
    void testWithGenericReturnType() {
        assertScript '''
            class Test {
              static List<String> a( String s ) {
                s.with { String it -> [ "$it".toString() ] }
              }
            }
            assert Test.a( 'tim' ) == [ 'tim' ]
        '''
    }

    @Test
    void testWithNestedMemberAccess() {
        assertScript '''
            class Foo {
                String foo = 'foo'
                String foom() { 'foom' }
            }
            class Bar {
                String bar = 'bar'
                String barm() { 'barm' }
            }
            class Baz {
                String baz = 'baz'
                String bazm() { 'bazm' }
            }
            String other() { 'other' }
            new Foo().with {
                assert foo == 'foo'
                assert foom() == 'foom'
                assert other() == 'other'
                new Bar().with {
                    assert foo == 'foo'
                    assert bar == 'bar'
                    assert foom() == 'foom'
                    assert barm() == 'barm'
                    assert other() == 'other'
                    new Baz().with {
                        assert foo == 'foo'
                        assert bar == 'bar'
                        assert baz == 'baz'
                        assert foom() == 'foom'
                        assert barm() == 'barm'
                        assert bazm() == 'bazm'
                        assert other() == 'other'
                    }
                }
            }
        '''
    }

    @Test
    void testClosureSharedVariable1() {
        assertScript '''
            def x = '123';
            { -> x = new StringBuffer() }
            x.charAt(0) // available in (CharSequence & ...)
        '''
    }

    @Test
    void testClosureSharedVariable2() {
        shouldFailWithMessages '''
            def x = '123';
            { -> x = 123 }
            x.charAt(0) // not available in (Serializable & ...)
        ''',
        'Cannot find matching method (java.io.Serializable & ','#charAt(int)'
    }

    // GROOVY-5874
    @Test
    void testClosureSharedVariable3() {
        shouldFailWithMessages '''
            def sum = 0
            def cl1 = { sum = sum + 1 }
            def cl2 = { sum = new Date() }
        ''',
        'The closure shared variable "sum" has been assigned with various types'
    }

    // GROOVY-9516
    @Test
    void testClosureSharedVariable4() {
        shouldFailWithMessages '''
            class A {}
            class B extends A { def m() {} }
            class C extends A {}

            void test() {
              def x = new B();
              { -> x = new C() }();
              def c = x
              c.m()
            }
        ''',
        'Cannot find matching method A#m()'
    }

    // GROOVY-10356
    @Test
    void testClosureSharedVariable5() {
        assertScript '''
            interface A {
                void m()
            }
            def a = (A) null
            def x = { ->
                a = null
            }
            a?.m()
        '''
    }

    // GROOVY-11471
    @Test
    void testClosureSharedVariable6() {
        assertScript '''
            def x = 1
            Closure c = null
            if (true) {
              c = { x = "" }
            }
            x = 1
            c()
        '''
    }

    // GROOVY-10052
    @Test
    void testClosureSharedVariable7() {
        assertScript '''
            String x
            def f = { ->
                x = Optional.of('x').orElseThrow{ new Exception() }
            }
            assert f() == 'x'
            assert x == 'x'
        '''
    }

    // GROOVY-10052
    @Test
    void testClosureSharedVariable8() {
        assertScript '''
            def x
            def f = { ->
                x = Optional.of('x').orElseThrow{ new Exception() }
            }
            assert f() == 'x'
            assert x == 'x'
        '''
    }

    // GROOVY-12821: when the closure runs, the variable may hold a value of any type it is
    // assigned, so the closure uses it through their common type, as dynamic Groovy does
    @Test
    void testClosureSharedVariable9() {
        assertScript """
            class Box {
                String id = 'box'
                public String f = 'field'
                String pm() { 'pm:' + id }
                String over() { 'box' }
                static String take(Sub1 x) { 'take(Sub1)' }
                static String take(Box x) { 'take(Box)' }
                String cmp(Box x) { 'cmp(Box)' }
            }
            class Sub extends Box { }
            class Sub1 extends Sub { Sub1() { id = 'sub1'; f = 'f1' }; String over() { 'sub1' }; String cmp(Sub1 x) { 'cmp(Sub1)' } }
            class Sub2 extends Sub { Sub2() { id = 'sub2'; f = 'f2' } }
            interface I { String im() }
            class A1 implements I { String im() { 'a1' } }
            class A2 implements I { String im() { 'a2' } }

            Sub s = new Sub1(), t = new Sub1()
            def call = { -> s.pm() }
            java.util.function.Supplier<String> lambda = () -> s.pm()
            def property = { -> s.id }
            def write = { -> s.id = 'w' }
            def attribute = { -> s.@f }
            def override = { -> s.over() }
            def argument = { -> Box.take(s) }
            def both = { -> s.cmp(t) }
            assert call() == 'pm:sub1'
            s = new Sub2(); t = new Sub2()
            assert [call(), lambda.get(), property(), attribute(), override(), argument(), both()] == ['pm:sub2', 'pm:sub2', 'sub2', 'f2', 'box', 'take(Box)', 'cmp(Box)']
            write()
            assert s.id == 'w'

            def i = new A1()
            def interfaceCall = { -> i.im() }
            i = new A2()
            assert interfaceCall() == 'a2'
        """
    }

    // GROOVY-12821: no method accepts every value the variable may hold when the closure runs
    @Test
    void testClosureSharedVariable10() {
        shouldFailWithMessages """
            class Box { static String only1(Sub1 x) { 'only1' } }
            class Sub extends Box { }
            class Sub1 extends Sub { }
            class Sub2 extends Sub { }

            Sub s = new Sub1()
            def c = { -> Box.only1(s) }
            s = new Sub2()
        """,
        'The closure shared variable "s" has been assigned with various types and the method only1(Sub) does not accept the lowest upper bound of those types: Sub'
    }

    // GROOVY-12821: only the types assigned declare the method, not their common type
    @Test
    void testClosureSharedVariable11() {
        shouldFailWithMessages '''
            class Box { }
            class Sub extends Box { }
            class Sub1 extends Sub { String pm() { 'sub1' } }
            class Sub2 extends Sub { String pm() { 'sub2' } }

            Sub s = new Sub1()
            def c = { -> s.pm() }
            s = new Sub2()
        ''',
        'The closure shared variable "s" has been assigned with various types and the method pm() does not exist in the lowest upper bound of those types: Sub'
    }

    // GROOVY-12821: an operator in a closure uses the variable through the common type of its assignments
    @Test
    void testClosureSharedVariable12() {
        assertScript '''
            class Box {
                String id = 'box'
                String plus(String x) { 'plus:' + id + x }
                String getAt(int i) { 'getAt:' + id + i }
                boolean isCase(String x) { id == 'sub2' }
                String multiply(Sub1 x) { 'multiply(Sub1)' }
                String multiply(Box x) { 'multiply(Box)' }
            }
            class Sub extends Box { }
            class Sub1 extends Sub { Sub1() { id = 'sub1' } }
            class Sub2 extends Sub { Sub2() { id = 'sub2' } }

            Sub s = new Sub1()
            def plus = { -> s + '!' }
            def getAt = { -> s[0] }
            def isCase = { -> 'x' in s }
            def argument = { -> new Box() * s }
            s = new Sub2()
            assert [plus(), getAt(), isCase(), argument()] == ['plus:sub2!', 'getAt:sub20', true, 'multiply(Box)']

            List list = new ArrayList(['a'])
            def first = { -> list[0] }
            list = new LinkedList(['b'])
            assert first() == 'b'
        '''
    }

    // GROOVY-12821: no operator method takes every value the variable may hold when the closure runs
    @Test
    void testClosureSharedVariable13() {
        String types = '''
            class Box { String multiply(Sub1 x) { 'multiply(Sub1)' } }
            class Sub extends Box { }
            class Sub1 extends Sub { String getAt(int i) { 'getAt' }; boolean isCase(String x) { true } }
            class Sub2 extends Sub { }
        '''
        ['s[0]': 'getAt(int) does not exist in', 'new Box() * s': 'multiply(Sub) does not accept', 't * s': 'multiply(Sub) does not accept'].each { operation, error ->
            shouldFailWithMessages types + """
                Sub s = new Sub1(), t = new Sub1()
                def c = { -> $operation }
                s = new Sub2(); t = new Sub2()
            """,
            "The closure shared variable \"s\" has been assigned with various types and the method $error the lowest upper bound of those types: Sub"
        }

        assertScript types + '''
            Sub s = new Sub1()
            def c = { -> 'x' in s } // isCase(Object) of every object
            s = new Sub2()
            assert !c()
        '''
    }

    // GROOVY-12821: every use in a closure goes through the common type of the assignments, but
    // the type that an instanceof check in the closure gives the variable stays
    @Test
    void testClosureSharedVariable14() {
        assertScript '''
            interface HasV { String getV() }
            class Base {
                Object getValue() { 'base' }
                Base next() { new Sub2() }
            }
            class Sub1 extends Base implements HasV { String getValue() { 'sub1' }; String getV() { 'v1' }; Sub1 next() { this } }
            class Sub2 extends Base implements HasV { String getV() { 'v2' } }
            class Box {
                String r = ''
                Box() { }
                Box(Sub1 x) { r = 'Box(Sub1)' }
                Box(Base x) { r = 'Box(Base)' }
                String take(Sub1 x) { 'take(Sub1)' }
                String take(Base x) { 'take(Base)' }
                static String only1(Sub1 x) { 'only1' }
                Box multiply(Sub1 x) { r += '*Sub1'; this }
                Box multiply(Base x) { r += '*Base'; this }
            }
            class Acc {
                String r = ''
                void plusAssign(Sub1 x) { r += 'Sub1' }
                void plusAssign(Base x) { r += 'Base' }
            }

            def test(Base p) {
                def s = new Sub1()
                Base n = new Sub1()
                Box box = new Box()
                Acc acc = new Acc()
                p = new Sub1()
                def construct = { -> new Box(s).r }
                def spread = { -> [new Box()]*.take(s) }
                def parameter = { -> box.take(p) }
                def getter = { -> s.value }
                def interfaceGetter = { -> s.v }
                def multiply = { -> box *= s; box.r }
                def plusAssign = { -> acc += s; acc.r }
                def increment = { -> ++n; n.getClass().simpleName }
                def narrowed = { -> s instanceof Sub1 ? Box.only1(s) : 'not Sub1' }
                s = new Sub2(); p = new Sub2(); n = new Sub2()
                [construct(), spread(), parameter(), getter(), interfaceGetter(), multiply(), plusAssign(), increment(), narrowed()]
            }
            assert test(null) == ['Box(Base)', ['take(Base)'], 'take(Base)', 'base', 'v2', '*Base', 'Base', 'Sub2', 'not Sub1']
        '''
    }

    // GROOVY-12821: what no single method or property of the common type of the assignments takes
    @Test
    void testClosureSharedVariable15() {
        String types = '''
            interface I { }
            interface J { }
            class Base implements I, J { }
            class Sub1 extends Base { }
            class Sub2 extends Base { }
        '''
        [
            'class Box { static String take(Sub1 x) { }; static String take(I x) { }; static String take(J x) { } }; def c = { -> Box.take(s) }':
                'the method take(Base) is ambiguous for',
            'class Box { String multiply(Sub1 x) { }; String multiply(I x) { }; String multiply(J x) { } }; def c = { -> new Box() * s }':
                'the method multiply(Base) is ambiguous for',
            'class Sub3 extends Sub1 { String getValue() { } }; s = new Sub3(); def c = { -> s.value }':
                'the property value does not exist in',
            'class Sub3 extends Sub1 { int getAt(int i) { }; void putAt(int i, int v) { } }; s = new Sub3(); def c = { -> s[0] = 7 }':
                'the method getAt(int) does not exist in',
            'class Sub3 extends Sub1 { Sub3 next() { } }; s = new Sub3(); def c = { -> ++s }':
                'the method next() does not exist in',
        ].each { code, error ->
            shouldFailWithMessages types + """
                Base s = new Sub1()
                $code
                s = new Sub2()
            """,
            "The closure shared variable \"s\" has been assigned with various types and $error the lowest upper bound of those types: Base"
        }

        shouldFailWithMessages types + '''
            class Box { static String take(Sub1 x, List<Integer> l) { }; static String take(Base x, Collection<String> l) { } }
            Base s = new Sub1()
            List<Integer> integers = [1]
            def c = { -> Box.take(s, integers) }
            s = new Sub2()
        ''',
        'Cannot call Box#take(Base, java.util.Collection<java.lang.String>) with arguments [Base, java.util.ArrayList<java.lang.Integer>]'

        shouldFailWithMessages types + '''
            class Box { static String take(Sub1 x) { }; String take(Base x) { } }
            Base s = new Sub1()
            def c = { -> Box.take(s) }
            s = new Sub2()
        ''',
        'Non-static method Box#take cannot be called from static context'
    }

    // GROOVY-12821: a use is resolved for the common type of the assignments as the first pass resolves it:
    // a call through super, a setter for the receiver or the value, a lambda or method reference argument,
    // a method of a Class object, a statically imported method and the elements of a spread receiver
    @Test
    void testClosureSharedVariable16() {
        assertScript '''
            import static Box.take

            class Base { String value = 'b'; void setValue(Object v) { value = 'B:' + v }; String label() { 'Base' } }
            class Sub1 extends Base { void setValue(String v) { value = 'S1:' + v }; String label() { 'Sub1' } }
            class Sub2 extends Base { }
            interface F1 { String get() }
            interface F2 { Object get() }
            interface F3 { CharSequence get() }
            class Box {
                String item
                static String take(Sub1 x) { 'take(Sub1)' }
                static String take(Base x) { 'take(Base)' }
                static String fun(Sub1 x, F1 f) { 'fun(F1)' }
                static String fun(Base x, F2 f) { 'fun(F2):' + f.get() }
                static String ok() { 'ok' }
                static String other(Sub1 x, F1 f) { 'other(F1)' }
                static String other(Base x, F3 f) { 'other(F3)' }
                void setItem(Sub1 x) { item = 'setItem(Sub1)' }
                void setItem(Base x) { item = 'setItem(Base)' }
            }
            class Parent { String f(Sub1 x) { 'Parent.f(Sub1)' }; String f(Base x) { 'Parent.f(Base)' } }
            class Child extends Parent {
                String f(Sub1 x) { 'Child.f(Sub1)' }; String f(Base x) { 'Child.f(Base)' }
                String test() { Base s = new Sub1(); def c = { -> super.f(s) }; s = new Sub2(); c() }
            }

            Base s = new Sub1(), t = new Sub1()
            def box = new Box()
            def array = [new Sub1()] as Sub1[], list = [new Sub1()]
            def setter = { -> s.value = 'x'; null }
            def setterArgument = { -> box.item = t; null }
            def lambda = { -> Box.fun(s, () -> 'ok') }
            def reference = { -> Box.fun(s, Box::ok) }
            def closureArgument = { -> Box.other(s, { -> 'ok' }) } // a Closure, coerced to F3 by the call
            def classObject = { -> String.class.isInstance(s) }
            def imported = { -> take(s) }
            def spread = { -> array*.label() + list*.label() }
            s = new Sub2(); t = new Sub2()
            array = [new Sub2()] as Sub2[]; list = [new Sub2()]

            setter(); setterArgument()
            assert [s.value, box.item] == ['B:x', 'setItem(Base)']
            assert [lambda(), reference(), closureArgument(), classObject(), imported(), spread()] == ['fun(F2):ok', 'fun(F2):ok', 'other(F3)', false, 'take(Base)', ['Base', 'Base']]
            assert new Child().test() == 'Parent.f(Base)'
        '''
    }

    // GROOVY-12821: an instanceof check in the closure narrows the common type, an assignment in the closure
    // that the use follows in the same block gives the value, one in a branch does not; also for a variable
    // declared in a closure and a parameter; a subscript assigned the variable or null, "x op= y" where the
    // common type has no "*Assign" method, and an overload the type arguments of an argument tell apart
    @Test
    void testClosureSharedVariable17() {
        assertScript '''
            interface I { }
            interface J { }
            class Base implements I, J { String r = ''; Base plus(int i) { r += 'plus'; this } }
            class Sub1 extends Base { void plusAssign(int i) { r += 'plusAssign' } }
            class Sub2 extends Base { }
            class Box {
                String item
                static String take(Sub1 x) { 'take(Sub1)' }
                static String take(Base x) { 'take(Base)' }
                static String only1(Sub1 x) { 'only1' }
                static String pick(Sub1 x, List<Integer> l) { 'pick(Sub1)' }
                static String pick(I x, List<String> l) { 'pick(I)' }
                static String pick(J x, List<Integer> l) { 'pick(J)' }
                String getAt(int i) { item }
                void putAt(int i, Sub1 x) { item = 'putAt(Sub1)' }
                void putAt(int i, Base x) { item = 'putAt(Base)' }
            }
            class Grid { String item; String getAt(int i) { item }; void putAt(int i, String v) { item = 'put:' + v } }
            class Grid1 extends Grid { }
            class Grid2 extends Grid { }

            String test(Base p) {
                if (p instanceof Sub1) {
                    def c = { -> Box.take(p) }
                    p = new Sub2()
                    return c()
                }
            }

            Base s = new Sub1(), t = new Sub1(), u = new Sub1()
            def box = new Box(), grid = new Grid1()
            List<Integer> integers = [1]
            def guard = { -> s instanceof Base ? Box.take(s) : null }
            def branch = { boolean b -> if (b) { u = new Sub1() }; Box.take(u) }
            def block = { -> t = new Sub1(); Box.take(t) }
            def declared = { -> Base v = new Sub1(); def w = { -> v }; String r = Box.only1(v); v = new Sub2(); r }
            def subscript = { -> box[0] = s; null }
            def nullValue = { -> grid[0] = null; null }
            def compound = { -> s += 1; null }
            def generics = { -> Box.pick(s, integers) }
            s = new Sub2(); t = new Sub2(); u = new Sub2()
            grid = new Grid2()

            assert [guard(), branch(false), block(), declared(), test(new Sub1())] == ['take(Base)', 'take(Base)', 'take(Sub1)', 'only1', 'take(Base)']
            subscript(); nullValue(); compound()
            assert [box.item, grid.item, s.r] == ['putAt(Base)', 'put:null', 'plus']
            assert generics instanceof Closure // selects pick(J) statically; ambiguous for dynamic Groovy
        '''
    }

    // GROOVY-12821: what the first pass rejects for a variable of the common type of the assignments: an instance
    // method through a Class variable, a value no putAt or setter takes, a subscript read and written by "++"
    // whose getAt the common type lacks, and a lambda or closure argument for another functional signature
    @Test
    void testClosureSharedVariable18() {
        String types = '''
            class Base { }
            class Sub1 extends Base { }
            class Sub2 extends Base { }
            interface F1 { String get() }
            interface F2 { Integer get() }
            class Box {
                static String take(Sub1 x) { }; String take(Base x) { }
                Sub1 getAt(int i) { }; void putAt(int i, Sub1 x) { }
                void setItem(Sub1 x) { }
                static String fun(Sub1 x, F1 f) { }; static String fun(Base x, F2 f) { }
            }
            class Grid { int v; void putAt(int i, int x) { } }
            class Grid1 extends Grid { int getAt(int i) { } }
            class Grid2 extends Grid { }
        '''
        [
            'Class<Box> k = Box; def c = { -> k.take(s) }': 'Non-static method Box#take cannot be called from static context',
            'def box = new Box(); def c = { -> box[0] = s; null }': ['The closure shared variable "s" has been assigned with various types and the method putAt(int, Base) does not accept the lowest upper bound of those types: Base',
                                                                   'Cannot assign value of type Base to variable of type Sub1'],
            'def box = new Box(); def c = { -> box.item = s; null }': 'Cannot assign value of type Base to variable of type Sub1',
            'Grid g = new Grid1(); def c = { -> ++g[0] }; g = new Grid2()': 'The closure shared variable "g" has been assigned with various types and the method getAt(int) does not exist in the lowest upper bound of those types: Grid',
            'def c = { -> Box.fun(s, () -> \'ok\') }': 'Cannot return value of type java.lang.String for lambda expecting java.lang.Integer',
            'def c = { -> Box.fun(s, { -> \'ok\' }) }': 'Cannot return value of type java.lang.String for closure expecting java.lang.Integer',
        ].each { code, error ->
            shouldFailWithMessages types + """
                Base s = new Sub1()
                $code
                s = new Sub2()
            """,
            *(error instanceof List ? error : [error])
        }
    }

    // GROOVY-12821: a value the closure derives from the variable, the result of an assignment of it, an
    // operand of an expression and the elements of a list or map assigned lists or maps of other element
    // types have the common type of the assignments, not the type of the first one
    @Test
    void testClosureSharedVariable19() {
        [
            '''
                class Box { Box self() { this }; String pm() { 'pm:' + getClass().simpleName } }
                class Sub1 extends Box { Sub1 self() { this }; String s1() { 's1' } }
                class Sub2 extends Box { }
                def t() { Box s = new Sub1(); def c = { -> s.self().pm() }; s = new Sub2(); c() }
                assert t() == 'pm:Sub2'
            ''',
            '''
                class Box { String pm() { 'pm:' + getClass().simpleName } }
                class Sub1 extends Box { }
                class Sub2 extends Box { }
                def t() { Box s = new Sub1(); def c = { -> def y = s; y.pm() }; s = new Sub2(); c() }
                assert t() == 'pm:Sub2'
            ''',
            '''
                class Box { String pm() { 'pm:' + getClass().simpleName } }
                class Sub1 extends Box { }
                class Sub2 extends Box { }
                def t() { Box s = new Sub1(); def c = { -> [s].collect { it.pm() } }; s = new Sub2(); c() }
                assert t() == ['pm:Sub2']
            ''',
            '''
                class Box { String pm() { 'pm:' + getClass().simpleName } }
                class Sub1 extends Box { }
                class Sub2 extends Box { }
                def t() { Box s = new Sub1(); def c = { -> s }; s = new Sub2(); c().pm() }
                assert t() == 'pm:Sub2'
            ''',
            '''
                class Box { Box item }
                class Sub1 extends Box { }
                class Sub2 extends Box { }
                def t() { Box s = new Sub1(); def box = new Box(); def c = { -> box.item = s }; s = new Sub2(); c().getClass().simpleName }
                assert t() == 'Sub2'
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                class Box { String item; Base getAt(int i) { null }; void putAt(int i, Sub1 x) { item = 'putAt(Sub1)' }; void putAt(int i, Base x) { item = 'putAt(Base)' } }
                def t() { Base s = new Sub1(); def box = new Box(); def c = { -> box[0] = s }; s = new Sub2(); def r = c(); [box.item, r.getClass().simpleName] }
                assert t() == ['putAt(Base)', 'Sub2']
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                class Box { static String take(Sub1 x, Base y) { 'S1B' }; static String take(Base x, Base y) { 'BB' } }
                def t() { Base s = new Sub1(), t = new Sub1(); def c = { -> t = new Sub1(); Box.take(t, s) }; s = new Sub2(); t = new Sub2(); c() }
                assert t() == 'S1B'
            ''',
            '''
                def t() { Number n = 1; def c = { -> n + 1 }; n = 2.5d; c() }
                assert t() == 3.5
            ''',
            '''
                class Base { String label() { 'Base' } }; class Sub1 extends Base { String label() { 'Sub1' } }; class Sub2 extends Base { }
                def t() {
                    def list = [new Sub1()], map = [a: new Sub1()], nested = [[new Sub1()]]
                    def c = { -> [list*.label(), list[0].label(), list.collect { it.label() }, map.a.label(), nested[0][0].label()] }
                    list = [new Sub2()]; map = [a: new Sub2()]; nested = [[new Sub2()]]
                    c()
                }
                assert t() == [['Base'], 'Base', ['Base'], 'Base', 'Base']
            ''',
            '''
                package test // Labelled sorts after groovy.lang.GroovyObject in the intersection

                interface Labelled { String label() }
                class First implements Labelled { String label() { 'first' } }
                class Second implements Labelled { String label() { 'second' } }
                def t() {
                    def list = [new First()], map = [a: new First()], nested = [[new First()]]
                    def c = { -> [list[0].label(), map.a.label(), nested[0][0].label()] }
                    list = [new Second()]; map = [a: new Second()]; nested = [[new Second()]]
                    c()
                }
                assert t() == ['second', 'second', 'second']
            ''',
            '''
                def t() { def list = []; def c = { -> list << 1; list.size() }; list = [2]; c() }
                assert t() == 2
            ''',
        ].each { script ->
            assertScript script
        }
    }

    // GROOVY-12821: "++x[i]" and "x[i]++" whose next() or getAt the common type gives another type, an
    // assignment in a loop that may not run, a closure or lambda argument coerced for the method of the common
    // type, a property write whose setter the value is coerced for, "x.p += y", a call on a delegate in a
    // static method and a call of a Closure property
    @Test
    void testClosureSharedVariable20() {
        [
            '''
                class Cell { AdvancedCell next() { new AdvancedCell() } }
                class AdvancedCell extends Cell { }
                class Grid { String r = ''; Cell getAt(int i) { new Cell() }; void putAt(int i, AdvancedCell c) { r += 'adv' }; void putAt(int i, int c) { r += 'int' } }
                class Grid1 extends Grid { }
                class Grid2 extends Grid { }
                def t() { Grid g = new Grid1(); def c = { -> ++g[0]; g[0]++; g.r }; g = new Grid2(); c() }
                assert t() == 'advadv'
            ''',
            '''
                class Cell { Cell next() { new Cell() }; String toString() { 'Cell' } }
                class Cell1 extends Cell { Cell next() { new Cell() } }
                class Grid { String r = ''; Cell getAt(int i) { new Cell() }; void putAt(int i, Cell c) { r += 'put:' + c } }
                class Grid1 extends Grid { Cell1 getAt(int i) { new Cell1() } }
                class Grid2 extends Grid { }
                def t() { Grid g = new Grid1(); def c = { -> ++g[0]; g.r }; g = new Grid2(); c() }
                assert t() == 'put:Cell'
            ''',
            '''
                class Reader { int getAt(int i) { 1 } }
                class Grid extends Reader { int v; void putAt(int i, int x) { v = x } }
                class Grid1 extends Grid { }
                class Grid2 extends Grid { }
                def t() { Grid g = new Grid1(); def c = { -> ++g[0]; g.v }; g = new Grid2(); c() }
                assert t() == 2
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                class Box { static String take(Sub1 x) { 'S1' }; static String take(Base x) { 'B' } }
                def t() { Base s = new Sub1(); def c = { List xs -> for (ignored in xs) { s = new Sub1() }; Box.take(s) }; s = new Sub2(); c([]) }
                assert t() == 'B'
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                interface F1 { String get() }; interface F3 { String get() }
                class Box { static String other(Sub1 x, F1 f) { 'F1:' + f.get() }; static String other(Base x, F3 f) { 'F3:' + f.get() } }
                def t() { Base s = new Sub1(); def c = { -> Box.other(s, { -> 'ok' }) }; s = new Sub2(); c() }
                assert t() == 'F3:ok'
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                interface StrFn { String apply(String s) }
                interface Mapper<T> { T apply(T t) }
                class Box<T> { T v; String map(Sub1 x, StrFn f) { 'StrFn:' + f.apply('a') }; String map(Base x, Mapper<T> f) { 'Mapper:' + f.apply(v) } }
                def t() { Base s = new Sub1(); Box<String> box = new Box<>(v: 'v'); def c = { -> box.map(s, x -> x.toUpperCase()) }; s = new Sub2(); c() }
                assert t() == 'Mapper:V'
            ''',
            '''
                class Base { String value; void setValue(String v) { value = 'S:' + v } }
                class Sub1 extends Base { void setValue(Object v) { value = 'O:' + v } }
                class Sub2 extends Base { }
                def t() { Base s = new Sub1(); def c = { -> s.value = 42; s.value }; s = new Sub2(); c() }
                assert t() == 'S:42'
            ''',
            '''
                class Base { String value }
                class Sub1 extends Base { }
                class Sub2 extends Base { }
                def t() { Base s = new Sub1(); def c = { -> s.value = 42; s.value }; s = new Sub2(); c() }
                assert t() == '42'
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                class Acc { String r = ''; void plusAssign(Sub1 x) { r += 'pa' }; Acc plus(Base x) { new Acc(r: r + 'plus') } }
                class Holder { Acc acc = new Acc() }
                def t() { Base s = new Sub1(); def h = new Holder(); def c = { -> h.acc += s; h.acc.r }; s = new Sub2(); c() }
                assert t() == 'plus'
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                class Del { String take(Sub1 x) { 'S1' }; String take(Base x) { 'B' } }
                class T { static String run(@DelegatesTo(value=Del, strategy=Closure.DELEGATE_ONLY) Closure c) { c.delegate = new Del(); c.resolveStrategy = Closure.DELEGATE_ONLY; c() }
                  static t() { Base s = new Sub1(); def c = { -> run { take(s) } }; s = new Sub2(); c() } }
                assert T.t() == 'B'
            ''',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                class Box { Closure<String> action = { Base x -> 'ok' } }
                def t() { Base s = new Sub1(); def box = new Box(); def c = { -> box.action(s) }; s = new Sub2(); c() }
                assert t() == 'ok'
            ''',
        ].each { script ->
            assertScript script
        }
    }

    // GROOVY-12821: what the first pass rejects for the common type of the assignments, a "def" parameter
    // whose common type with what it is assigned is Object, the abstract method of the common type through
    // super, an element of a list assigned lists of unrelated element types, and a call that an assert after
    // it does not make valid when the method is checked again
    @Test
    void testClosureSharedVariable21() {
        [
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                interface F1 { String get() }; interface F3 { Integer get() }
                class Box { static String other(Sub1 x, F1 f) { 'F1:' + f.get() }; static String other(Base x, F3 f) { 'F3:' + f.get() } }
                def t() { Base s = new Sub1(); def c = { -> Box.other(s, { -> 'ok' }) }; s = new Sub2(); c() }
                t()
            ''': 'Cannot return value of type java.lang.String for closure expecting java.lang.Integer',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                interface Mapper<T> { T apply(T t) }
                class Box { static String map(Sub1 x, Mapper<String> f) { 'S:' + f.apply('a') }; static String map(Base x, Mapper<Integer> f) { 'I:' + f.apply(1) } }
                def t() { Base s = new Sub1(); def c = { -> Box.map(s, x -> x.toUpperCase()) }; s = new Sub2(); c() }
                t()
            ''': 'Cannot return value of type java.lang.String for lambda expecting java.lang.Integer',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                def t() { Base s = new Sub1(); def k = { Sub1 x -> 'ok' }; def c = { -> k(s) }; s = new Sub2(); c() }
                t()
            ''': 'Cannot call closure that accepts [Sub1] with [Base]',
            '''
                class Base { }; class Sub1 extends Base { Sub1 negative() { this } }; class Sub2 extends Base { }
                def t() { Base s = new Sub1(); def c = { -> -s }; s = new Sub2(); c() }
                t()
            ''': 'The closure shared variable "s" has been assigned with various types and the method negative() does not exist in the lowest upper bound of those types: Base',
            '''
                class Base { String m() { 'm' } }; class Sub1 extends Base { }; class Sub2 extends Base { String only2() { 'o2' } }
                def t(p) { if (p instanceof Sub2) { def c = { -> p.only2() }; p = new Sub1(); return c() } }
                t(new Sub2())
            ''': 'The closure shared variable "p" has been assigned with various types and the method only2() does not exist in the lowest upper bound of those types: java.lang.Object',
            '''
                class Base { String m() { 'm' } }; class Sub1 extends Base { String pm() { 'pm' } }
                def t(p) { p = new Sub1(); def c = { -> p.pm() }; c() }
                t(null)
            ''': 'The closure shared variable "p" has been assigned with various types and the method pm() does not exist in the lowest upper bound of those types: java.lang.Object',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                abstract class Parent { String f(Sub1 x) { 'P1' }; abstract String f(Base x) }
                class Child extends Parent { String f(Base x) { 'CB' }
                  def t() { Base s = new Sub1(); def c = { -> super.f(s) }; s = new Sub2(); c() } }
                new Child().t()
            ''': 'Abstract method f(Base) cannot be called directly',
            '''
                def t() { def list = ['a']; def c = { -> list[0].toUpperCase() }; list = [1]; c() }
                t()
            ''': ')#toUpperCase()',
            '''
                class Base { }; class Sub1 extends Base { }; class Sub2 extends Base { }
                def t(Object o) { Base s = new Sub1(); def c = { -> s }; s = new Sub2(); o.toUpperCase(); assert o instanceof String; c() }
                t('a')
            ''': 'Cannot find matching method java.lang.Object#toUpperCase()',
        ].each { code, error ->
            shouldFailWithMessages code, error
        }
    }

    // GROOVY-12821: "x.@f" for a private static field statically compiled is the field of the common type
    @Test
    void testClosureSharedVariable22() {
        assertScript '''
            @groovy.transform.CompileStatic
            class Base { private static String tag = 'base'; static class Sub1 extends Base { private static String tag = 'sub1' }; static class Sub2 extends Base { }
              static t() { Base s = new Sub1(); def c = { -> s.@tag }; s = new Sub2(); c() } }
            assert Base.t() == 'base'
        '''
    }

    // GROOVY-12821
    @Test
    void testClosureSharedVariable23() {
        assertScript '''
            def t(List<String> initial, List<? extends CharSequence> next) {
                def list = initial
                def c = { -> list[0].length() }
                list = next
                c()
            }
            assert t(['a'], [new StringBuilder('abc')]) == 3
        '''
    }

    // GROOVY-12821
    @Test
    void testClosureSharedVariable24() {
        for (type in ['List', 'List<?>', 'List<? super String>']) {
            shouldFailWithMessages """
                def t(List<String> initial, $type next) {
                    def list = initial
                    def c = { -> list[0].toUpperCase() }
                    list = next
                    c()
                }
            """, 'Cannot find matching method java.lang.Object#toUpperCase()'
        }
    }

    // GROOVY-12821
    @Test
    void testClosureSharedVariable25() {
        assertScript '''
            def t() {
                CharSequence text = 'a'
                int n = 1
                def c = { -> text.length() + n }
                (text, n) = [new StringBuilder('abc'), 2]
                c()
            }
            assert t() == 5
        '''
    }

    // GROOVY-12821
    @Test
    void testClosureSharedVariable26() {
        [
            "list << new StringBuilder('zz')": 'leftShift',
            "list.add(new StringBuilder('zz'))": '#add(',
            "list[0] = new StringBuilder('zz')": 'putAt',
            "list << 'ok'": 'leftShift',
        ].each { write, member ->
            shouldFailWithMessages """
                def t(List<String> initial, List<? extends CharSequence> next) {
                    def list = initial
                    def c = { -> $write; list }
                    def r = c()
                    list = next
                    r
                }
            """, "Cannot call ", member
        }

        shouldFailWithMessages '''
            def t(List<? extends CharSequence> initial, List<CharSequence> next) {
                def list = initial
                list = next
                def c = { -> list << new StringBuilder('zz'); list }
                list = initial
                c()
            }
        ''', 'Cannot call ', 'leftShift'

        for (type in ['List', 'List<?>', 'ArrayList', 'ArrayList<?>']) {
            [
                'list << 42': 'leftShift',
                'list.add(42)': '#add(',
                'list[0] = 42': 'putAt',
                "list << 'ok'": 'leftShift',
            ].each { write, member ->
                shouldFailWithMessages """
                    def t(List<String> initial, $type next) {
                        def list = initial
                        def c = { -> $write; list }
                        def r = c()
                        list = next
                        r
                    }
                """, 'Cannot call ', member
            }
        }

        shouldFailWithMessages '''
            def t(List initial, List<String> next) {
                def list = initial
                def c = { -> list << 42; list }
                list = next
                c()
            }
        ''', 'Cannot call ', 'leftShift'

        [
            'list << 42': 'leftShift',
            'list.add(42)': '#add(',
            'list[0] = 42': 'putAt',
            "list << new StringBuilder('zz')": 'leftShift',
        ].each { write, member ->
            shouldFailWithMessages """
                def t(List<String> initial, List<? super String> next) {
                    def list = initial
                    def c = { -> $write; list }
                    def r = c()
                    list = next
                    r
                }
            """, 'Cannot call ', member
        }

        for (write in ["list << 'ok'", 'list << 42']) {
            shouldFailWithMessages """
                def t(List<String> initial, List<? super Integer> next) {
                    def list = initial
                    def c = { -> $write; list }
                    def r = c()
                    list = next
                    r
                }
            """, 'Cannot call ', 'leftShift'
        }

        for (write in ["list << new StringBuilder('zz')", "list << 'ok'"]) {
            shouldFailWithMessages """
                def t(List<String> initial, List<StringBuilder> next) {
                    def list = initial
                    def c = { -> $write; list }
                    def r = c()
                    list = next
                    r
                }
            """, 'Cannot call ', 'leftShift'
        }

        for (type in ['Map<String, ? extends CharSequence>', 'Map<String, StringBuilder>', 'Map<String, Object>', 'Map']) {
            [
                "map['a'] = new StringBuilder('zz')": 'putAt',
                "map.put('a', new StringBuilder('zz'))": '#put(',
            ].each { write, member ->
                shouldFailWithMessages """
                    def t(Map<String, String> initial, $type next) {
                        def map = initial
                        def c = { -> $write; map }
                        def r = c()
                        map = next
                        r
                    }
                """, 'Cannot call ', member
            }
        }

        shouldFailWithMessages '''
            def t(List<List<String>> initial, List<List<? extends CharSequence>> next) {
                def nested = initial
                def c = { -> nested[0] << new StringBuilder('zz'); nested }
                def r = c()
                nested = next
                r
            }
        ''', 'Cannot call ', 'leftShift'

        shouldFailWithMessages '''
            def t(List<List<String>> initial, List<List> next) {
                def nested = initial
                def c = { -> nested[0] << 42; nested }
                def r = c()
                nested = next
                r
            }
        ''', 'Cannot call ', 'leftShift'

        shouldFailWithMessages '''
            def t() {
                def list = []
                def c = { -> list << 'bad'; list }
                def r = c()
                list = [2]
                r
            }
        ''', 'Cannot call ', 'leftShift'

        shouldFailWithMessages '''
            class Box<T> {
                T value
                void set(T v) { value = v }
            }
            def t(Box<String> initial, Box<? extends CharSequence> next) {
                def box = initial
                def c = { -> box.set(new StringBuilder('zz')); box }
                def r = c()
                box = next
                r
            }
        ''', 'Cannot call ', '#set('

        // wildcard property and field writes on maps and generic beans
        for (type in ['Map<String, ? extends CharSequence>', 'Map<String, StringBuilder>', 'Map<String, ? super String>', 'Map']) {
            shouldFailWithMessages """
                def t(Map<String, String> initial, $type next) {
                    def map = initial
                    def c = { -> map.foo = new StringBuilder('zz'); map }
                    def r = c()
                    map = next
                    r
                }
            """, 'Cannot assign value of type '
        }

        for (write in ["box.value = new StringBuilder('zz')", "box.@value = new StringBuilder('zz')"]) {
            shouldFailWithMessages """
                class Box<T> {
                    T value
                }
                def t(Box<String> initial, Box<? extends CharSequence> next) {
                    def box = initial
                    def c = { -> $write; box }
                    def r = c()
                    box = next
                    r
                }
            """, 'Cannot assign value of type '
        }

        shouldFailWithMessages '''
            class Box<T> {
                T value
                void setValue(T v) { value = v }
            }
            def t(Box<String> initial, Box<? extends CharSequence> next) {
                def box = initial
                def c = { -> box.value = new StringBuilder('zz'); box }
                def r = c()
                box = next
                r
            }
        ''', 'Cannot assign value of type '

        shouldFailWithMessages '''
            def t(Map<String, String> initial, Map<String, ? extends CharSequence> next) {
                def map = initial
                def c = { -> map.with { foo = new StringBuilder('zz') }; map }
                def r = c()
                map = next
                r
            }
        ''', 'Cannot assign value of type '

        shouldFailWithMessages '''
            class Box<T> {
                List<T> items
            }
            def t(Box<String> initial, Box<? extends CharSequence> next) {
                def box = initial
                def c = { -> box.items = [new StringBuilder('zz')]; box }
                def r = c()
                box = next
                r
            }
        ''', 'Cannot assign value of type '

        // chained closure-shared variables propagating across more than 3 passes
        shouldFailWithMessages '''
            class Base { }
            class A extends Base { String onlyA() { 'a' } }
            class B extends Base { }
            def t() {
                def a = new A(), b = new A(), d = new A()
                def ca = { -> a }
                def cb = { -> b }
                def cd = { -> d }
                a = new B()
                b = ca()
                d = cb()
                cd().onlyA()
            }
        ''', 'Cannot find matching method Base#onlyA()'

        // generic placeholder alongside differing concrete type argument
        shouldFailWithMessages '''
            class A { }
            class B { }
            static <K> void t(K key, Map<K, A> initial, Map<K, B> next) {
                def m = initial
                def c = { -> m.put(key, new A()); null }
                m = next
                c()
            }
        ''', 'Cannot call ', '#put('

        shouldFailWithMessages '''
            static <T> void t(List<T> initial, List<String> next) {
                def list = initial
                def c = { -> list << 'ok'; null }
                list = next
                c()
            }
        ''', 'Cannot call ', 'leftShift'

        // single variable widening across more than 3 passes via covariant returns
        shouldFailWithMessages '''
            class D { D advance() { this } }
            class C extends D {
                D advance() { new D() }
                int onlyC() { 1 }
            }
            class B extends C { C advance() { new C() } }
            class A extends B { B advance() { new B() } }
            def t() {
                def x = new A()
                def read = { -> x }
                x = read().advance()
                x = read().advance()
                x = read().advance()
                read().onlyC()
            }
        ''', 'Cannot find matching method D#onlyC()'

        // generic arrays and multidimensional generic arrays
        shouldFailWithMessages '''
            void t(List<String>[] initial, List<Integer>[] next) {
                def x = initial
                def write = { -> x[0].add('bad') }
                x = next
                write()
            }
        ''', 'Cannot call ', '#add('

        shouldFailWithMessages '''
            void t(List<String>[][] initial, List<Integer>[][] next) {
                def x = initial
                def write = { -> x[0][0].add('bad') }
                x = next
                write()
            }
        ''', 'Cannot call ', '#add('

        shouldFailWithMessages '''
            void t(List<String>[] initial, List[] next) {
                def x = initial
                def write = { -> x[0].add(42) }
                x = next
                write()
            }
        ''', 'Cannot call ', '#add('

        shouldFailWithMessages '''
            class Box<T> { List<? super T> items }
            void t(Box<? extends Number> box, List<Integer> items) {
                box.items = items
            }
        ''', 'Cannot assign value of type '

        // oscillating overload return types must converge monotonically and reject unsafe use
        shouldFailWithMessages '''
            class C { }
            class B extends C { int onlyB() { 1 } }
            class A extends B { }
            class Pick {
                static B step(A x) { new B() }
                static C step(B x) { new C() }
                static B step(C x) { new B() }
            }
            def t() {
                def x = new A()
                def read = { -> x }
                x = Pick.step(read())
                read().onlyB()
            }
        ''', 'Cannot find matching method C#onlyB()'

        // generic array components in lower-bounded wildcard writes and commonLowerBound
        shouldFailWithMessages '''
            void put(Map<String, Object> initial, Map<String, ? super List<String>[]> next, List<Integer>[] items) {
                def map = initial
                def c = { -> map.foo = items }
                map = next
                c()
            }
        ''', 'Cannot assign value of type '

        // wildcard dot-property writes on Map subclasses (value and key wildcards with distinct type parameter names)
        shouldFailWithMessages '''
            void put(LinkedHashMap<String, String> initial, LinkedHashMap<String, ? extends CharSequence> next) {
                def map = initial
                def c = { -> map.foo = new StringBuilder('zz') }
                map = next
                c()
            }
        ''', 'Cannot assign value of type '

        shouldFailWithMessages '''
            class Index<T> extends LinkedHashMap<T, Integer> {}
            void put(Index<String> initial, Index<Integer> next) {
                def map = initial
                def c = { -> map.foo = 1 }
                map = next
                c()
            }
        ''', 'Cannot assign value of type java.lang.String to variable of type capture-of ? extends '

        shouldFailWithMessages '''
            void t(List<List<String>[]> initial, List<? super List<Integer>[]> next, List<String>[] items) {
                def list = initial
                def c = { -> list << items; list }
                list = next
                c()
            }
        ''', 'Cannot call ', 'leftShift'

        shouldFailWithMessages '''
            class Box<T> { List<? extends T> items }
            void t(Box<? super Number> box, List<Object> items) {
                box.items = items
            }
        ''', 'Cannot assign value of type '

        // deeply nested covariant wildcard write rejects unsafe outer list
        shouldFailWithMessages '''
            class Box<T> { List<? extends List<? extends T>> items }
            void store(Box<? super Number> box, List<List<Object>> objs) {
                box.items = objs
            }
        ''', 'Cannot assign value of type '

        // implicit return of a closure-shared variable widened to Object does not keep pre-closure type
        shouldFailWithMessages '''
            class A { int onlyA() { 1 } }
            def t() {
                def x = new A()
                def read = { -> x }
                x = new Object()
                read().onlyA()
            }
        ''', 'Cannot find matching method java.lang.Object#onlyA()'

        // equal assignment types still mask enclosing instanceof guard when reassigned (including Object-typed variable)
        shouldFailWithMessages '''
            class Base { }
            class Sub extends Base { int onlySub() { 1 } }
            def t(Base first, Base next) {
                Base x = first
                if (x instanceof Sub) {
                    def read = { -> x }
                    x = next
                    return read().onlySub()
                }
            }
        ''', 'Cannot find matching method Base#onlySub()'

        shouldFailWithMessages '''
            class Sub { int onlySub() { 1 } }
            def t(Object first, Object next) {
                def x = first
                if (x instanceof Sub) {
                    def read = { -> x }
                    x = next
                    return read().onlySub()
                }
            }
        ''', 'Cannot find matching method java.lang.Object#onlySub()'

        // prefix and postfix mutations record the next()/previous() return type
        for (mutation in ['x++', '++x', 'x--', '--x']) {
            shouldFailWithMessages """
                class Base {
                    Base next() { new Base() }
                    Base previous() { new Base() }
                }
                class Sub extends Base { int onlySub() { 1 } }
                def t() {
                    Base x = new Sub()
                    def read = { -> x }
                    $mutation
                    read().onlySub()
                }
            """, 'Cannot find matching method Base#onlySub()'
        }

        // exhausting iteration budget falls back conservatively to declared type for a final check
        String classes = (16..0).collect { i ->
            i == 16 ? 'class A16 { A16 advance() { this } }'
                    : i == 15 ? "class A15 extends A16 { A16 advance() { new A16() }; int only15() { 1 } }"
                    : "class A${i} extends A${i + 1} { A${i + 1} advance() { new A${i + 1}() } }"
        }.join('\n')
        shouldFailWithMessages """
            $classes
            def t() {
                def x = new A0()
                def read = { -> x }
                16.times { x = read().advance() }
                read().only15()
            }
        """, 'Cannot find matching method java.lang.Object#advance()',
             'Cannot find matching method java.lang.Object#only15()'

        shouldFailWithMessages """
            $classes
            def t() {
                A16 x = new A0()
                def read = { -> x }
                16.times { x = read().advance() }
                read().only15()
            }
        """, 'Cannot find matching method A16#only15()'

        // dependent shared variable still stabilizes after budget exhaustion widens its source
        shouldFailWithMessages """
            $classes
            def t() {
                A16 x = new A0()
                def read = { -> x }
                A16 y = new A15()
                def readY = { -> y }
                16.times { x = read().advance() }
                y = read()
                readY().only15()
            }
        """, 'Cannot find matching method A16#only15()'

        // prefix/postfix mutations on wildcard-typed properties, fields, and map properties reject unsound writes
        for (mutation in ['b.value++', '++b.value', 'b.value--', '--b.value', 'b.@value++', 'b.with { value++ }']) {
            shouldFailWithMessages """
                class Base {
                    Base next() { new Base() }
                    Base previous() { new Base() }
                }
                class Sub extends Base { int onlySub() { 1 } }
                class Box<T> { T value }
                void mutate(Box<Base> initial, Box<Sub> next) {
                    def b = initial
                    def c = { -> $mutation }
                    b = next
                    c()
                }
            """, 'Cannot assign value of type Base to variable of type capture-of ? extends Base'
        }

        shouldFailWithMessages '''
            void mutate(Map<String, Integer> initial, Map<String, Double> next) {
                def map = initial
                def c = { -> map.foo++ }
                map = next
                c()
            }
        ''', 'Cannot assign value of type '

        // prefix/postfix mutation invalidates an existing instanceof narrowing
        for (mutation in ['x++', '++x', 'x--', '--x']) {
            shouldFailWithMessages """
                class Base {
                    Base next() { new Base() }
                    Base previous() { new Base() }
                }
                class Sub extends Base { int onlySub() { 1 } }
                def t(Base x) {
                    def c = { ->
                        if (x instanceof Sub) {
                            $mutation
                            x.onlySub()
                        }
                    }
                    c()
                }
            """, 'Cannot find matching method Base#onlySub()'
        }

        // generic arguments of enclosing classes (Outer<T>.Inner) are combined soundly
        shouldFailWithMessages '''
            class Outer<T> {
                T item
                class Inner {
                    T read() { item }
                }
            }
            def t(Outer<String>.Inner a, Outer<Integer>.Inner b) {
                def x = a
                def read = { -> x }
                x = b
                read().read().toUpperCase()
            }
        ''', 'Cannot find matching method '

        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {
                    T value
                }
            }
            def t(Outer<String>.Inner a, Outer<Integer>.Inner b) {
                def x = a
                def c = { -> x.value = 'bad' }
                x = b
                c()
            }
        ''', 'Cannot assign value of type java.lang.String to variable of type capture-of ? extends '

        // mixed collection implementations project onto their common generic supertype recursively
        shouldFailWithMessages '''
            class Base {}
            class A extends Base { int onlyA() { 1 } }
            class B extends Base {}
            def t(List<List<A>> a, ArrayList<List<B>> b) {
                def x = a
                def write = { -> x.add([new B()]) }
                write()
                x = b
                a[0][0].onlyA()
            }
        ''', 'Cannot call java.util.List#add('

        shouldFailWithMessages '''
            interface I1<T> { void put(T t) }
            interface I2<T> { T get() }
            class Impl1<T> implements I1<T>, I2<T> { T v; void put(T t) { v = t }; T get() { v } }
            class Impl2<T> implements I1<T>, I2<T> { T v; void put(T t) { v = t }; T get() { v } }
            class Base {}
            class A extends Base {}
            class B extends Base {}
            def t(Impl1<List<A>> a, Impl2<List<B>> b) {
                def x = a
                def write = { -> x.put([new B()]) }
                write()
                x = b
            }
        ''', 'Cannot call '

        // default parameter expressions participate in closure shared variable rechecking
        shouldFailWithMessages '''
            class Base {}
            class A extends Base { String onlyA() { 'a' } }
            class B extends Base {}
            def t(Closure f = { ->
                Base x = new A()
                def read = { -> x }
                x = new B()
                read().onlyA()
            }) { f() }
            t()
        ''', 'Cannot find matching method Base#onlyA()'

        // prefix/postfix mutation rejects incompatible next()/previous() return type against declared variable type
        for (mutation in ['x++', '++x', 'x--', '--x']) {
            shouldFailWithMessages """
                class Base {
                    Base next() { new Base() }
                    Base previous() { new Base() }
                }
                class Sub extends Base { int onlySub() { 1 } }
                def t() {
                    Sub x = new Sub()
                    def read = { -> x }
                    $mutation
                    read().onlySub()
                }
            """, 'Cannot assign value of type Base to variable of type Sub'
        }

        // prefix/postfix mutation also validates generic compatibility against declared variable type
        shouldFailWithMessages '''
            class Box<T> {
                T value
                Box<String> next() { new Box<String>(value: 'changed') }
            }
            def t() {
                Box<Integer> x = new Box<Integer>(value: 1)
                def c = { -> x.value }
                x++
                c()
            }
        ''', 'Incompatible generic argument types. Cannot assign Box<java.lang.String> to: Box<java.lang.Integer>'

        // closure parameter default expressions observe enclosing closure-shared variable common types
        shouldFailWithMessages '''
            class Base {}
            class A extends Base {}
            class B extends Base {}
            class Pick {
                static Integer value(A a) { 42 }
                static String value(Base b) { 'ok' }
            }
            def t() {
                Base x = new A()
                def c = { Integer s = Pick.value(x) -> s }
                x = new B()
                c()
            }
        ''', 'Cannot assign value of type java.lang.String to variable of type java.lang.Integer'

        // expanding recursive generic inheritance terminates and widens conservatively to View<?>
        shouldFailWithMessages '''
            class View<T> { T item }
            class A<T> extends View<A<List<T>>> {}
            class B<T> extends View<B<List<T>>> {}
            def t() {
                def x = new A<String>()
                def c = { -> x.item = new A<List<String>>() }
                x = new B<String>()
                c()
            }
        ''', 'Cannot assign value of type '

        // intersection LUB types with differing generic interface arguments combine component-wise
        shouldFailWithMessages '''
            class Base {}
            interface Supplier<T> { T get() }
            class One<T> extends Base implements Supplier<T> { T v; T get() { v } }
            class Two<T> extends Base implements Supplier<T> { T v; T get() { v } }
            def t(boolean flag) {
                def x = flag ? new One<String>(v: 'a') : new Two<String>(v: 'b')
                def read = { -> x.get().toUpperCase() }
                x = flag ? new One<Integer>(v: 1) : new Two<Integer>(v: 2)
                read()
            }
        ''', 'Cannot find matching method '

        shouldFailWithMessages '''
            class Base {}
            interface Supplier<T> { T get() }
            class One<T> extends Base implements Supplier<T> { T v; T get() { v } }
            class Two<T> extends Base implements Supplier<T> { T v; T get() { v } }
            def t(boolean flag) {
                def x = flag ? new One<String>(v: 'a') : new Two<String>(v: 'b')
                def read = { -> x.get().toUpperCase() }
                x = new One<Integer>(v: 1)
                read()
            }
        ''', 'Cannot find matching method '

        // equal-sized intersections (Queue & R vs Deque & R) still widen in both assignment orders
        for (order in [
            ['flag ? new Q1() : new Q2()', 'flag ? new D1() : new D2()'],
            ['flag ? new D1() : new D2()', 'flag ? new Q1() : new Q2()']
        ]) {
            shouldFailWithMessages """
                interface R { void run() }
                class Q1 implements Queue<String>, R { @Delegate Queue<String> q = new LinkedList<String>(); void run() {} }
                class Q2 implements Queue<String>, R { @Delegate Queue<String> q = new LinkedList<String>(); void run() {} }
                class D1 implements Deque<String>, R { @Delegate Deque<String> d = new ArrayDeque<String>(); void run() {} }
                class D2 implements Deque<String>, R { @Delegate Deque<String> d = new ArrayDeque<String>(); void run() {} }
                def t(boolean flag) {
                    def x = ${order[0]}
                    x = ${order[1]}
                    def read = { -> x }
                    x = ${order[0]}
                    read().peekLast()
                }
            """, 'Cannot find matching method '
        }
    }

    // GROOVY-12821
    @Test
    void testClosureSharedVariable27() {
        assertScript '''
            def t1(List<String> initial, List<? super String> next) {
                def list = initial
                def c = { -> list << 'a'; list.add('b'); list[0] = 'c'; list }
                def r1 = c()
                list = next
                def r2 = c()
                [r1, r2]
            }
            assert t1(['x'], new ArrayList<CharSequence>(['y'])) == [['c', 'a', 'b'], ['c', 'a', 'b']]

            def t2(List<CharSequence> initial, List<? super String> next) {
                def list = initial
                def c = { -> list << 'ok'; list }
                list = next
                c()
            }
            assert t2([new StringBuilder('a')], new ArrayList<Object>()) == ['ok']

            def t3(List<String> initial, List<? super CharSequence> next) {
                def list = initial
                def c = { -> list << 'ok'; list }
                list = next
                c()
            }
            assert t3(['a'], new ArrayList<Object>()) == ['ok']

            // lower-bound inference is independent of assignment order
            def t3b(List<? super CharSequence> a, List<? super Comparable<String>> b, List<String> d) {
                def list = a
                def c = { -> list << 'ok'; list }
                list = b
                list = d
                c()
            }
            assert t3b(new ArrayList<Object>(), new ArrayList<Object>(), ['x']) == ['x', 'ok']

            def t4(Map<String, String> initial, Map<String, ? super String> next) {
                def map = initial
                def c = { -> map['a'] = 'x'; map.put('b', 'y'); map.c = 'z'; map }
                map = next
                c()
            }
            assert t4([a: '1'], new LinkedHashMap<String, CharSequence>()) == [a: 'x', b: 'y', c: 'z']

            def t4b(Map<String, String> initial, Map<String, ? extends CharSequence> next) {
                def map = initial
                def c = { -> map.foo = null; map }
                map = next
                c()
            }
            assert t4b([a: '1'], [a: new StringBuilder('2')]) == [a: new StringBuilder('2'), foo: null]

            class Box<T> {
                T value
                List<? super T> items
            }
            def t4c(Box<String> initial, Box<? super String> next) {
                def box = initial
                def c = { -> box.value = 'ok'; box.value }
                box = next
                c()
            }
            assert t4c(new Box<String>(value: 'a'), new Box<CharSequence>(value: new StringBuilder('b'))) == 'ok'

            def t4d(Box<? extends Number> box, List<Object> items, List<Number> nums, Box<? extends CharSequence> cbox, List<CharSequence> cs) {
                box.items = items
                box.items = nums
                cbox.items = items
                cbox.items = cs
                [box.items, cbox.items]
            }
            assert t4d(new Box<Integer>(), ['a'], [1], new Box<String>(), ['b']) == [[1], ['b']]

            class CovBox<T> {
                List<? extends T> items
                List<? extends List<? extends T>> nested
            }
            def t4d2(CovBox<? super Number> box, List<Integer> ints, List<Number> nums, List<List<Integer>> nestedInts) {
                box.items = ints
                box.items = nums
                box.nested = nestedInts
                [box.items, box.nested]
            }
            assert t4d2(new CovBox<Object>(), [1], [2], [[3]]) == [[2], [[3]]]

            def <T extends Number> Map<String, ? super Number> t4e(Map<String, Number> initial, Map<String, ? super Number> next, T value) {
                def map = initial
                def c = { -> map.foo = value; map }
                map = next
                c()
            }
            assert t4e(new LinkedHashMap<String, Number>(), new LinkedHashMap<String, Object>(), 42) == [foo: 42]

            def t5(List<String> initial, List<? extends CharSequence> next) {
                def list = initial
                def c = { -> [list[0].length(), list.get(0).length(), list*.length(), list.collect { it.length() }] }
                list = next
                c()
            }
            assert t5(['a'], [new StringBuilder('abc')]) == [3, 3, [3], [3]]

            def t6(List<List<String>> initial, List<List<? extends CharSequence>> next) {
                def nested = initial
                def c = { -> nested[0][0].length() }
                nested = next
                c()
            }
            assert t6([['a']], [[new StringBuilder('abcd')]]) == 4
        '''

        assertScript '''
            package test

            interface Labelled { String label() }
            class First implements Labelled { String label() { 'first' } }
            class Second implements Labelled { String label() { 'second' } }
            def t() {
                def list = [new First()]
                def c = { -> [list.get(0).label(), list*.label(), list.collect { it.label() }] }
                list = [new Second()]
                c()
            }
            assert t() == ['second', ['second'], ['second']]
        '''

        // legitimate widening to Object continues past transient overload errors on intermediate passes
        assertScript '''
            class C {}
            class B extends C {}
            class A extends B {}
            class Pick {
                static B step(A x) { new B() }
                static C step(B x) { new C() }
                static Object step(Object x) { new Object() }
                static Integer use(B x) { 1 }
                static C use(C x) { x }
                static Integer use(Object x) { 2 }
            }
            def t() {
                def x = new A()
                def read = { -> x }
                3.times { x = Pick.step(read()) }
                Integer n = Pick.use(read())
                n
            }
            assert t() == 2
        '''

        // rare inner types with common outer type arguments remain readable through their upper bound
        assertScript '''
            class Outer<T> {
                T item
                class Inner {
                    T read() { item }
                }
                Inner inner() { new Inner() }
            }
            def t(Outer<String>.Inner a, Outer<StringBuilder>.Inner b) {
                def x = a
                def read = { -> x }
                x = b
                read().read().length()
            }
            assert t(new Outer<String>(item: 'hi').inner(), new Outer<StringBuilder>(item: new StringBuilder('abcd')).inner()) == 4
        '''

        // intersection LUB on one shared variable does not collapse to Object across multi-pass checks
        assertScript '''
            interface I1 { String a() }
            interface I2 { String b() }
            class Impl1 implements I1, I2 { String a() { '1a' }; String b() { '1b' } }
            class Impl2 implements I1, I2 { String a() { '2a' }; String b() { '2b' } }
            class S2 { S2 next() { this } }
            class S1 extends S2 { S2 next() { new S2() } }
            class S0 extends S1 { S1 next() { new S1() } }
            def t() {
                def x = new Impl1()
                def y = new S0()
                def readX = { -> x.a() + x.b() }
                def readY = { -> y }
                x = new Impl2()
                2.times { y = readY().next() }
                readX()
            }
            assert t() == '2a2b'
        '''

        // provisional overload results on an earlier pass do not contaminate later passes once dependencies stabilize
        assertScript '''
            class Base {}
            class A extends Base {}
            class B extends Base {}
            class Pick {
                static Integer value(A a) { 42 }
                static String value(Base b) { 'ok' }
            }
            def t() {
                Base x = new A()
                def y = 'initial'
                def readY = { -> y }
                def assign = { -> y = Pick.value(x) }
                x = new B()
                assign()
                readY().toUpperCase()
            }
            assert t() == 'OK'
        '''

        // mixed collection implementations preserve lower-bounded wildcard writability
        assertScript '''
            def t(List<String> initial, ArrayList<? super String> next) {
                def x = initial
                def write = { -> x.add('ok'); x }
                x = next
                write()
            }
            assert t(['a'], new ArrayList<CharSequence>(['b'])) == ['b', 'ok']
        '''

        // expanding recursive generic inheritance terminates cleanly for reads
        assertScript '''
            class View<T> { T item }
            class A<T> extends View<A<List<T>>> {}
            class B<T> extends View<B<List<T>>> {}
            def t() {
                def x = new A<String>()
                def c = { -> x.item }
                x = new B<String>()
                c()
            }
            assert t() == null
        '''

        // finite mixed generic projections where one raw-type depth decreases keep their common bound
        assertScript '''
            class View<T> {
                T value
                String label() { 'ok' }
            }
            class B<T> extends View<T> {}
            class A<T> extends View<B<T>> {}
            def t(A<List<String>> first, B<A<String>> second) {
                def x = first
                def c = { -> x.value.label() }
                x = second
                c()
            }
            assert t(new A<List<String>>(value: new B<List<String>>()), new B<A<String>>(value: new A<String>())) == 'ok'
        '''

        // distinct finite projections at equal per-raw-type depths preserve nested common bounds
        assertScript '''
            class Box<T> {
                T value
                T unwrap() { value }
            }
            class B<T> extends Box<T> {}
            class A extends Box<B<String>> {}
            Object test(A a, B<A> b) {
                def x = a
                def f = { -> x.unwrap().unwrap() }
                x = b
                return f()
            }
            def bStr = new B<String>(value: 'hi')
            def a = new A(value: bStr)
            def bA = new B<A>(value: a)
            assert test(a, bA) == bStr
        '''

        // expanding-but-finite nested generic projections also preserve their nested common bounds
        assertScript '''
            class Box<T> {
                T value
                T unwrap() { value }
            }
            class B<T> extends Box<T> {}
            class A extends Box<B<B<String>>> {}
            Object test(A a, B<A> b) {
                def x = a
                def read = { -> x.unwrap().unwrap() }
                x = b
                read()
            }
            def bStr = new B<String>(value: 'hi')
            def bbStr = new B<B<String>>(value: bStr)
            def a = new A(value: bbStr)
            def bA = new B<A>(value: a)
            assert test(a, bA) == bbStr
        '''

        // dependent closure parameter defaults stay linear during re-check cleanup
        assertScript '''
            def t() {
                def x = 'a'
                def c = { int a = 1, int b = a + a, int d = b + b, int e = d + d -> "$x:$e" }
                x = new StringBuilder('b')
                c()
            }
            assert t() == 'b:8'
        '''

        // intersection LUB types with common generic interface upper bound stay readable
        assertScript '''
            class Base {}
            interface Supplier<T> { T get() }
            class One<T> extends Base implements Supplier<T> { T v; T get() { v } }
            class Two<T> extends Base implements Supplier<T> { T v; T get() { v } }
            def t(boolean flag) {
                def x = flag ? new One<String>(v: 'hi') : new Two<String>(v: 'yo')
                def read = { -> x.get().length() }
                x = flag ? new One<StringBuilder>(v: new StringBuilder('abcd')) : new Two<StringBuilder>(v: new StringBuilder('efgh'))
                read()
            }
            assert t(true) == 4
        '''

        // intersection LUB types preserve shared super-interfaces (e.g. Deque<String> + Queue<String> -> Queue<String>)
        assertScript '''
            def t(boolean flag) {
                def x = flag ? new ArrayDeque<String>(['a']) : new LinkedList<String>(['b'])
                def read = { -> x.peek().toUpperCase() }
                x = new PriorityQueue<String>(['c'])
                read()
            }
            assert t(true) == 'C'
        '''

        // interfaces inherited through an intersection superclass stay visible in both assignment orders
        assertScript '''
            interface R { void run() }
            interface C { void mark() }
            class BaseQueue implements Queue<String> { @Delegate Queue<String> q = new LinkedList<String>(['hi']) }
            class B1 extends BaseQueue implements R { void run() {} }
            class B2 extends BaseQueue implements R { void run() {} }
            class C1 implements Queue<String>, C { @Delegate Queue<String> q = new LinkedList<String>(['ok']); void mark() {} }
            class C2 implements Queue<String>, C { @Delegate Queue<String> q = new LinkedList<String>(['up']); void mark() {} }
            def t1(boolean flag) {
                def x = flag ? new B1() : new B2()
                def read = { -> x.peek().toUpperCase() }
                x = flag ? new C1() : new C2()
                read()
            }
            def t2(boolean flag) {
                def x = flag ? new C1() : new C2()
                def read = { -> x.peek().toUpperCase() }
                x = flag ? new B1() : new B2()
                read()
            }
            assert t1(true) == 'OK'
            assert t2(true) == 'HI'
        '''
    }

    // GROOVY-10052
    @Test
    void testNotClosureSharedVariable() {
        assertScript '''
            String x = Optional.of('x').orElseThrow{ new Exception() }
            def f = { ->
                String y = Optional.of('y').orElseThrow{ new Exception() }
            }

            assert x == 'x'
            assert f() == 'y'
        '''
    }

    @Test
    void testRecurseClosureCallAsMethod() {
        assertScript '''
            Closure<Integer> cl
            cl = { int x -> x == 0 ? x : 1 + cl(x-1) }
        '''
    }

    @Test
    void testFibClosureCallAsMethod() {
        assertScript '''
            Closure<Integer> fib
            fib = { int x -> x<2 ? x : fib(x-1) + fib(x-2) }
            assert fib(2) == 1
        '''
    }

    @Test
    void testFibClosureCallAsMethodFromWithinClass() {
        assertScript '''
            class Fibonacci {
                private static final Closure<Integer> f
                static {
                    f = { int x -> x<2 ? x : f(x-1) + f(x-2) }
                }
                static int of(int n) { f(n) }
            }
            assert Fibonacci.of(2) == 1
        '''
    }

    @Test
    void testClosureRecursionWithoutClosureTypeArgument() {
        shouldFailWithMessages '''
            Closure fib
            fib = { int n -> n<2?n:fib(n-1)+fib(n-2) }
        ''',
        'Cannot find matching method java.lang.Object#plus(java.lang.Object)'
    }

    @Test
    void testClosureRecursionWithDef() {
        shouldFailWithMessages '''
            def fib
            fib = { int n -> n<2?n:fib(n-1)+fib(n-2) }
        ''',
        'Cannot find matching method java.lang.Object#plus(java.lang.Object)',
        'Cannot find matching method java.lang.Object#call(int)',
        'Cannot find matching method java.lang.Object#call(int)'
    }

    @Test
    void testClosureRecursionWithClosureTypeArgument() {
        assertScript '''
            Closure<Integer> fib
            fib = { int n -> n<2?n:fib(n-1)+fib(n-2) }
        '''
    }

    @Test
    void testClosureMemoizeWithClosureTypeArgument() {
        assertScript '''
            Closure<Integer> fib
            fib = { int n -> n<2?n:fib(n-1)+fib(n-2) }
            def memoized = fib.memoizeAtMost(2)
            assert fib(5) == memoized(5)
        '''
    }

    // GROOVY-5639
    @Test
    void testShouldNotThrowClosureSharedVariableError() {
        assertScript '''
            Closure<Void> c = {
                List<String> list = new ArrayList<String>()
                String s = "foo"
                10.times {
                    list.add(s)
                }
            }
        '''
    }

    // from Grails
    @Test
    void testShouldNotThrowClosureSharedVariableError2() {
        assertScript '''
            class AntPathMatcher {
                boolean match(String x, String y) { true }
            }
            private String relativePath() { '' }
            def foo() {
                AntPathMatcher pathMatcher = new AntPathMatcher()
                def relPath = relativePath()
                def cl = { String it ->
                    pathMatcher.match(it, relPath)
                }
                cl('foo')
            }

            foo()
        '''
    }

    // GROOVY-5693
    @Test
    void testClosureArgumentCheckWithFlowTyping() {
        assertScript '''
            Closure a = { int i ->
                println "First closure "+ i
            }
            Closure b = { String s ->
                println "Second closure "+ s
            }
            a(5)
            Closure c = a
            a=b
            a("Testing!")
            a = c
            a(5)
            a=a
            a(5)
            a = b
            a('Testing!')
        '''
    }

    // GROOVY-10221
    @Test
    void testClosureArgumentCheckWithFlowTyping2() {
        assertScript '''
            class C<T1, T2 extends T1> {
                void test() {
                    def one = { T2 x -> "" }
                    Closure<T2> two = { T2 x -> x }
                    one(two((T2) null))
                }
            }
            new C<Number,Integer>().test()
        '''
    }

    // GROOVY-6219, GROOVY-10277
    @Test
    void testClosureReturnDoesNotMatchTarget() {
        shouldFailWithMessages '''
            void printMessage(Closure<String> messageProvider) {
                println "Received message : ${messageProvider()}"
            }

            void testMessage() {
                printMessage { int x, int y -> x+y }
            }
        ''',
        'Cannot return value of type int for closure expecting java.lang.String'
    }

    @Test
    void testSAMsInMethodSelection1() {
        assertScript '''
            interface MySAM {
                def someMethod()
            }
            def foo(MySAM sam) {
                sam.someMethod()
            }
            assert foo { -> 1 } == 1
            assert foo(() -> 1) == 1
        '''
    }

    // GROOVY-6189, GROOVY-9852
    @Test
    void testSAMsInMethodSelection2() {
        // overloads with classes implemented by Closure
        [
            'groovy.lang.Closure'            : 'not',
            'groovy.lang.GroovyCallable'     : 'not',
            'groovy.lang.GroovyObject'       : 'not',
            'groovy.lang.GroovyObjectSupport': 'not',

            'java.lang.Object'               : 'sam',
            'java.lang.Runnable'             : 'not',
            'java.lang.Cloneable'            : 'not',
            'java.io.Serializable'           : 'not',
            'java.util.concurrent.Callable'  : 'not',
        ].each { type, which ->
            assertScript """
                interface MySAM {
                    def someMethod()
                }
                def foo($type ref) { 'not' }
                def foo(MySAM sam) { sam.someMethod() }
                assert foo { 'sam' } == '$which' : '$type'
                assert foo(() -> 'sam') == '$which' : '$type'
            """
        }
    }

    // GROOVY-9881
    @Test
    void testSAMsInMethodSelection3() {
        // Closure implements both and Runnable is "closer"
        assertScript '''
            import java.util.concurrent.Callable
            def foo(Callable c) { 'call' }
            def foo(Runnable r) { 'run'  }
            def which = foo {
                print 'bar'
            }
            assert which == 'run'
        '''
    }

    @Test
    void testSAMsInMethodSelection4() {
        shouldFailWithMessages '''
            interface One { void m() }
            interface Two { void m() }
            def foo(One one) { one.m() }
            def foo(Two two) { two.m() }
            foo {
                print 'bar'
            }
        ''',
        'Reference to method is ambiguous. Cannot choose between'
    }

    @Test
    void testSAMsInMethodSelection5() {
        for (spec in ['','x,y ->']) {
            shouldFailWithMessages """
                import java.util.function.Function
                import java.util.function.Supplier
                def foo(Function f) { f.apply(0) }
                def foo(Supplier s) { s.get() }
                foo { $spec
                    'bar'
                }
            """,
            'Reference to method is ambiguous. Cannot choose between'
        }
    }

    @Test
    void testSAMsInMethodSelection6() {
        for (spec in ['->','x ->']) {
            assertScript """
                import java.util.function.Function
                import java.util.function.Supplier
                def foo(Function f) { f.apply(0) }
                def foo(Supplier s) { s.get() }
                def ret = foo { $spec
                    'bar'
                }
                assert ret == 'bar'
            """
        }
    }

    // GROOVY-11258
    @Test
    void testSAMsInMethodSelection7() {
        assertScript '''import java.util.function.Function
        // org.assertj.core.api.iterable.ThrowingExtractor
            interface F<In,Out> extends Function<In,Out> {
                default Out apply(In it) { redir(it) }
                Out redir(In it) throws Exception
            }
            class C {
                Number m(Function<Number, Number> f) { f.apply(1) }
                Number m(F       <Number, Number> f) { f.redir(2) }
            }
            Number which = new C().m { it }
            assert which == 2
        '''
    }

    // GROOVY-11397
    @Test
    void testSAMsInMethodSelection8() {
        assertScript '''
            interface Action<T> { void run(T t) }
            interface Proc { void doSomething() }
            void trigger(Action<Proc> action) {
                action.run({->})
            }
            trigger { Proc it ->
                it.doSomething()
            }
        '''
    }

    // GROOVY-11681
    @Test
    void testSAMsInMethodSelection9() {
        assertScript '''
            def executor = java.util.concurrent.Executors.newSingleThreadExecutor()
            try {
                def future = executor.submit { ->
                    return 'works'
                }
                assert future.get() == 'works'
            } finally {
                executor.shutdown()
            }
        '''
    }

    // GROOVY-10714: a closure or lambda with declared parameters implements only an interface it can be called as
    @Test
    void testSAMsInMethodSelection10() {
        assertScript '''
            import java.util.function.Consumer
            class Try<T> {
                final T value
                Try(T value) { this.value = value }
                String andThenTry(Consumer<? super T> consumer) { consumer.accept(value); 'Consumer' }
                String andThenTry(Runnable runnable) { runnable.run(); 'Runnable' }
            }

            def attempt = new Try<String>('x')
            assert attempt.andThenTry { String s -> assert s == 'x' } == 'Consumer'
            assert attempt.andThenTry((String s) -> { assert s == 'x' }) == 'Consumer'
            assert attempt.andThenTry { -> } == 'Runnable'
            assert attempt.andThenTry { it } == 'Runnable'
        '''
    }

    // GROOVY-10714
    @Test
    void testSAMsInMethodSelection11() {
        assertScript '''
            import java.util.concurrent.Callable
            import java.util.function.Function

            String fc(Function<String, ?> f) { 'Function' }
            String fc(Callable<?> c) { 'Callable' }

            assert fc { String s -> s } == 'Function'
            assert fc { -> 1 } == 'Callable'
        '''
    }

    // GROOVY-6238
    @Test
    void testDirectMethodCallOnClosureExpression() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION,value={
                def dit = node.getNodeMetaData(INFERRED_TYPE)
                def irt = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert irt == CLOSURE_TYPE
                assert dit == CLOSURE_TYPE
            })
            def cl = { it }.curry(42)
            def val = cl.call()
            assert val == 42
        '''
    }

    // GROOVY-6343
    @Test
    void testAccessStaticFieldFromNestedClosure() {
        assertScript '''
            class C {
              public static final CONST = "a"

              static List doSomething() {
                return (0..1).collect { int x ->
                  (0..1).collect { int y ->
                    return CONST
                  }
                }
              }
            }
            def result = C.doSomething()
            assert result == [['a','a'],['a','a']]
        '''
    }

    // GROOVY-11840
    @Test
    void testAccessStaticFieldFromNestedClosure2() {
        assertScript '''
            class C {
                private static final boolean FLAG = false

                static main(args) {
                    (1..100).each {
                        if (FLAG) {
                            assert false : 'boolean conversion'
                        }
                        if (FLAG == true) {
                            assert false : 'boolean comparison'
                        }
                    }
                }
            }
        '''
    }

    // GROOVY-11360
    @Test
    void testLexicalScopeVersusGetDynamicProperty() {
        config.warningLevel = WarningMessage.POSSIBLE_ERRORS
        config.targetDirectory = File.createTempDir()
        def parentDir = File.createTempDir()
        try {
            def c = new File(parentDir, 'C.groovy')
            c.write '''
                class C {
                    private static final value = "C"

                    def m(D d) {
                        d.with {
                            return value
                        }
                    }
                }
            '''
            def d = new File(parentDir, 'D.groovy')
            d.write '''
                class D {
                    def get(String name) {
                        if (name == "value") "D"
                    }
                }
            '''
            def e = new File(parentDir, 'E.groovy')
            e.write '''
                String result = new C().m(new D())
                assert result == 'D'
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            new CompilationUnit(config, null, loader).with {
                addSources(c, d, e)
                compile()

                assert errorCollector.hasWarnings()
                assert errorCollector.warnings[0].message.startsWith(
                        'The field: value of class: C is hidden by a dynamic property.')
            }
            loader.addClasspath(config.targetDirectory.absolutePath)
            loader.loadClass('E', true).main()
        } finally {
            config.targetDirectory.deleteDir()
            parentDir.deleteDir()
        }
    }

    // GROOVY-12691
    @Test
    void testLexicalScopeVersusGetDynamicPropertyAfterError() {
        config.warningLevel = WarningMessage.POSSIBLE_ERRORS
        // the error is at line 5, column 47 and the field reference at line 7, column 47
        def err = shouldFail(MultipleCompilationErrorsException) {
            shell.parse """
                class C {
                    private static final value = "C"
                    def m(D d) {
${' ' * 46}missing()
                        d.with {
${' ' * 46}value
                        }
                    }
                }
                class D {
                    def get(String name) {
                        if (name == "value") "D"
                    }
                }
            """
        }
        assert err.errorCollector.errorCount == 1
        assert err.errorCollector.warnings*.message == [
                'The field: value of class: C is hidden by a dynamic property. A qualifier is required to reference it.']
    }

    // GROOVY-12691
    @Test
    void testLexicalScopeVersusGetDynamicPropertyWithErrorAtSamePosition() {
        config.warningLevel = WarningMessage.POSSIBLE_ERRORS
        // the error is at line 5, column 47 and the field reference at line 7, column 47;
        // the compound assignment checks a copy of its left-hand side first, which puts
        // the error for "prop" at line 7, column 47 before the field reference is checked,
        // so the warning is given once, for the copy, and not again for the field reference
        def err = shouldFail(MultipleCompilationErrorsException) {
            shell.parse """
                class C {
                    private static final value = "C"
                    def m(D d) {
${' ' * 46}missing()
                        d.with {
${' ' * 46}value.prop += 1
                        }
                    }
                }
                class D {
                    def get(String name) {
                        if (name == "value") "D"
                    }
                }
            """
        }
        assert err.errorCollector.errorCount == 2
        assert err.message.contains('#missing()') && err.message.contains('No such property: prop for class: ')
        assert err.errorCollector.warnings*.message == [
                'The field: value of class: C is hidden by a dynamic property. A qualifier is required to reference it.']
    }

    // GROOVY-7701
    @Test
    void testOwnerVersusDelegate() {
        assertScript '''
            class Foo {
                List type
            }

            class Bar {
                int type = 10

                @Lazy
                List<Foo> something = { ->
                    List<Foo> tmp = []
                    def foo = new Foo()
                    foo.with {
                        type = ['String']
                    //  ^^^^ should be Foo.type, not Bar.type
                    }
                    tmp.add(foo)
                    tmp
                }()
            }

            def bar = new Bar()
            assert bar.type == 10
            assert bar.something*.type == [['String']]
            assert bar.type == 10
        '''
    }

    // GROOVY-9089
    @Test
    void testOwnerVersusDelegateFromNestedClosure() {
        String declarations = '''
            class A {
                def p = 'outer delegate'
                def m() { return this.p }
            }
            class B {
                def p = 'inner delegate'
                def m() { return this.p }
            }
            void outer(@DelegatesTo(value=A, strategy=Closure.DELEGATE_FIRST) Closure block) {
                new A().with(block)
            }
            void inner(@DelegatesTo(value=B, strategy=Closure.DELEGATE_FIRST) Closure block) {
                new B().with(block)
            }
        '''
        assertScript declarations + '''
            outer {
                inner {
                    assert m() == 'inner delegate'
                    assert owner.m() == 'outer delegate'
                    assert delegate.m() == 'inner delegate'
                }
            }
        '''
        assertScript declarations + '''
            outer {
                inner {
                    assert p == 'inner delegate'
                    assert owner.p == 'outer delegate'
                    assert delegate.p == 'inner delegate'
                }
            }
        '''
    }

    // GROOVY-9558
    @Test
    void testPutAtClosureDelegateProperty() {
        assertScript '''
            def config = new org.codehaus.groovy.control.CompilerConfiguration()
            config.tap {
                optimizationOptions['indy'] = true
                optimizationOptions.indy = true
            }
        '''
    }

    // GROOVY-11393
    @Test
    void testClassClosureDelegateProperty() {
        String foo = '''
            class Foo {
                static getBar() { 'bar' }
                Object getBaz() { 'baz' }
            }
        '''
        assertScript foo + '''
            Foo.with {
                assert name == 'Foo'
                assert getName() == 'Foo'
            }
        '''
        assertScript foo + '''
            Foo.with {
                assert bar == 'bar'
                assert getBar() == 'bar'
            }
        '''
        shouldFailWithMessages foo + '''
            Foo.with {
                print baz
                print getBaz()
            }
        ''',
        'The variable [baz] is undeclared', // TODO: instance method error
        'Non-static method Foo#getBaz cannot be called from static context'
    }

    // GROOVY-5470, GROOVY-6091, GROOVY-9604, GROOVY-11399
    @Test
    void testClosureThisObjectDelegateOwnerAccessor() {
        for (meth in ['getThisObject()', 'getDelegate()', 'getOwner()']) {
            assertScript """
                class C {
                    void m() {
                        C that = this;
                        { ->
                            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                                def type = node.getNodeMetaData(INFERRED_TYPE)?.toString(false)
                                assert type/*of $meth*/ == 'C'
                            })
                            Object ref = $meth
                            assert ref == that
                        }()
                    }
                }
                new C().m()
            """
            assertScript """
                class C {
                    static m() {
                        { ->
                            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                                def type = node.getNodeMetaData(INFERRED_TYPE)?.toString(false)
                                assert type/*of $meth*/ == 'java.lang.Class<C>'
                            })
                            Object ref = $meth
                            assert ref == C
                        }()
                    }
                }
                C.m()
            """
        }
        for (meth in ['getDelegate()', 'getOwner()']) {
            assertScript """
                def that
                that = { ->
                    { ->
                        @ASTTest(phase=INSTRUCTION_SELECTION, value={
                            def type = node.getNodeMetaData(INFERRED_TYPE)
                            assert type/*of $meth*/ == CLOSURE_TYPE
                        })
                        Object ref = $meth
                        assert ref == that
                    }()
                }
                that.call()
            """
        }
        assertScript '''
            void test(Closure c) {
                { ->
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        def type = node.getNodeMetaData(INFERRED_TYPE)
                        assert type == OBJECT_TYPE
                    })
                    def x = c.getThisObject()
                }()
            }
            test({->})
        '''
    }

    // GROOVY-5470, GROOVY-6091, GROOVY-9604, GROOVY-11399
    @Test
    void testClosureThisObjectDelegateOwnerProperty() {
        for (prop in ['thisObject', 'delegate', 'owner']) {
            assertScript """
                class C {
                    void m() {
                        C that = this;
                        { ->
                            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                                def type = node.getNodeMetaData(INFERRED_TYPE)?.toString(false)
                                assert type/*of $prop*/ == 'C'
                            })
                            Object ref = $prop
                            assert ref == that
                        }()
                    }
                }
                new C().m()
            """
            assertScript """
                class C {
                    static m() {
                        { ->
                            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                                def type = node.getNodeMetaData(INFERRED_TYPE)?.toString(false)
                                assert type/*of $prop*/ == 'java.lang.Class<C>'
                            })
                            Object ref = $prop
                            assert ref == C
                        }()
                    }
                }
                C.m()
            """
        }
        assertScript '''
            def that
            that = { ->
                { ->
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        def type = node.getNodeMetaData(INFERRED_TYPE)
                        assert type == CLOSURE_TYPE
                    })
                    Object ref = owner
                    assert ref == that
                }()
            }
            that.call()
        '''
    }

    // GROOVY-12678: a type-checked lambda is a closure
    @Test
    void testNestedLambdaDelegateOwner() {
        for (prop in ['delegate', 'owner', 'getDelegate()', 'getOwner()']) {
            assertScript """
                import java.util.function.Supplier
                class C {
                    String name = 'n'
                    void m() {
                        def that
                        that = { ->
                            Supplier<Object> s = () -> {
                                name
                                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                                    def type = node.getNodeMetaData(INFERRED_TYPE)
                                    assert type/*of $prop*/ == CLOSURE_TYPE
                                })
                                Object ref = $prop
                                assert ref == that
                            }
                            s.get()
                        }
                        that.call()
                        Supplier<Object> t = () -> {
                            name
                            Supplier<Object> s = () -> {
                                name
                                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                                    def type = node.getNodeMetaData(INFERRED_TYPE)
                                    assert type/*of $prop*/ == CLOSURE_TYPE
                                })
                                Object ref = $prop
                                assert ref instanceof Closure
                            }
                            s.get()
                        }
                        t.get()
                    }
                }
                new C().m()
            """
        }
    }

    // GROOVY-9652
    @Test
    void testDelegatePropertyAndCharCompareOptimization() {
        ['String', 'Character', 'char'].each { type ->
            assertScript """
                class Node {
                    String name
                    ${type} text
                }
                class Root implements Iterable<Node> {
                    @Override
                    Iterator<Node> iterator() {
                        return [
                            new Node(name: 'term', text: (${type}) 'a'),
                            new Node(name: 'dash', text: (${type}) '-'),
                            new Node(name: 'term', text: (${type}) 'b')
                        ].iterator()
                    }
                }

                void test() {
                    Root root = new Root()
                    root[0].with {
                        assert name == 'term'
                        assert text == 'a' // GroovyCastException: Cannot cast object 'script@b91d8c4' with class 'script' to class 'bugs.Node'
                    }
                }

                test()
            """
        }
    }

    @Test
    void testTypeCheckingOfClosureInMapConstructorCalls() {
        shouldFailWithMessages '''
            class Foo {
                Number bar
                Object baz
            }

            new Foo(bar: 123, baz: { ->
                int i = Integer
            })
        ''',
        'Cannot assign value of type java.lang.Class<java.lang.Integer> to variable of type int'

        shouldFailWithMessages '''
            import groovy.transform.NamedParam

            class Foo {
                Foo(@NamedParam(value='bar',type=Number) Map<String,?> named, Object positional) {
                }
            }

            new Foo(bar: Number, { ->
                int i = Integer
            })
        ''',
        'Cannot assign value of type java.lang.Class<java.lang.Integer> to variable of type int',
        "named param 'bar' has type 'java.lang.Class<java.lang.Number>' but expected 'java.lang.Number'"
    }

    // GROOVY-10602
    @Test
    void testMethodAndClosureParametersDefaultArguments() {
        assertScript '''import java.util.function.*
            String test(Closure one = { p ->
                Closure two = { Supplier s = { -> p } ->
                    s.get()
                }
                two()
            }) {
                one('foo')
            }

            String result = test()
            assert result == 'foo'
        '''
    }

    // GROOVY-11386
    @Test
    void testClosurePropertyPrecedence() {
        assertScript '''
            String x = { -> metaClass }()
            assert x.contains('$_run_closure')
            String y = { -> getMetaClass() }()
            assert y.contains('$_run_closure')
            String z = { -> owner.metaClass }()
            assert !z.contains('$_run_closure')
        '''
        assertScript '''
            static foo() {
                String x = { -> metaClass }()
                assert x.contains('$_foo_closure')
                String y = { -> getMetaClass() }()
                assert y.contains('$_foo_closure')
            }
            foo()
        '''
    }

    // GROOVY-12581
    @Test
    void testClosureDelegateInInstanceInitializer() {
        assertScript '''
            class C {
                List<String> log = [];
                {
                    log << new StringBuilder('a').with { append('b') }.toString()
                    log << new ArrayList<String>().tap { add('c') }.toString()
                    log << new ArrayList<String>(['d']).with { get(0) }
                    log << new StringBuilder('e').with { length().toString() }
                }
            }

            assert new C().log == ['ab', '[c]', 'd', '1']
        '''
    }

    // GROOVY-12576
    @Test
    void testClosureObjectMethodPrecedence() {
        assertScript '''
            import java.util.function.Supplier

            class D {
                String toString() { 'D' }
            }
            class C {
                String toString() { 'C' }
                static String withD(@DelegatesTo(value=D, strategy=Closure.DELEGATE_FIRST) Closure<String> c) {
                    c.delegate = new D()
                    c.resolveStrategy = Closure.DELEGATE_FIRST
                    c()
                }
                List<String> log = []
                String f = new StringBuilder().with { append('f'); toString() }
                static String sf = new StringBuilder().with { append('sf'); toString() }
                C() {
                    log << new StringBuilder().with { append('ctor'); toString() }
                }
                List<Object> m() {
                    StringBuilder sb = new StringBuilder('sb')
                    Supplier<String> s = () -> toString()
                    [
                        sb.with { toString() },
                        sb.with { hashCode() == sb.hashCode() },
                        sb.with { equals(sb) },
                        sb.with { getClass() },
                        sb.identity { toString() },
                        new StringBuilder('t').tap { append(toString()) }.toString(),
                        withD { toString() },
                        { -> toString() }(),
                        { -> getClass() }(),
                        s.get()
                    ]
                }
                static List<Object> sm() {
                    [new StringBuilder('sm').with { toString() }, { -> toString() }(), { -> getClass() }()]
                }
            }

            def c = new C()
            assert c.log == ['ctor']
            assert c.f == 'f'
            assert C.sf == 'sf'
            assert c.m() == ['sb', true, true, StringBuilder, 'sb', 'tt', 'D', 'C', C, 'C']
            assert C.sm() == ['sm', 'class C', Class]
        '''
    }

    // GROOVY-12576
    @Test
    void testClosureObjectMethodResolveStrategy() {
        assertScript '''
            class C {
                String toString() { 'C' }
                static List<Object> self(@DelegatesTo(value=String, strategy=Closure.TO_SELF) Closure c) {
                    c.resolveStrategy = Closure.TO_SELF
                    c.delegate = 'd'
                    [c(), c.toString()]
                }
                static Object delegateOnly(@DelegatesTo(value=String, strategy=Closure.DELEGATE_ONLY) Closure c) {
                    c.resolveStrategy = Closure.DELEGATE_ONLY
                    c.delegate = 'd'
                    c()
                }
                static Object ownerOnly(@DelegatesTo(value=String, strategy=Closure.OWNER_ONLY) Closure c) {
                    c.resolveStrategy = Closure.OWNER_ONLY
                    c.delegate = 'd'
                    c()
                }
                List<Object> m() {
                    Closure<String> outer = { -> { -> toString() }() }
                    List<Object> tos = self { -> toString() }
                    List<Object> nested = self { -> { -> toString() }() }
                    [
                        tos[0] == tos[1],
                        nested[0] == nested[1],
                        outer(), // the enclosing closure passes the call on to its own owner
                        delegateOnly { -> toString() },
                        ownerOnly { -> toString() }
                    ]
                }
            }

            assert new C().m() == [true, true, 'C', 'd', 'C']
        '''
    }

    // GROOVY-12576
    @Test
    void testClosureObjectMethodWithoutThisObject() {
        assertScript '''
            class C {
                String toString() { 'C' }
                Closure<String> c() { { -> toString() } }
            }

            C c = new C()
            assert c.c().rehydrate(null, c, null)() == 'C'
            assert c.c().rehydrate(null, 'o', null)() == 'o'
        '''
    }

    // GROOVY-12576
    @Test
    void testClosureObjectMethodWithThisObjectOfAnotherType() {
        assertScript '''
            class C {
                String toString() { 'C' }
                List<Closure> closures() {
                    [{ -> toString() }, { -> hashCode() }, { -> equals('o') }, { -> getClass() }]
                }
            }

            List<Closure> closures = new C().closures()
            assert closures[0].rehydrate('o', 'o', 'o')() == 'o'
            assert closures[1].rehydrate('o', 'o', 'o')() == 'o'.hashCode()
            assert closures[2].rehydrate('o', 'o', 'o')() == true
            assert closures[3].rehydrate('o', 'o', 'o')() == String
        '''
    }

    // GROOVY-9604
    @Test
    void testClosureResolveStrategy() {
        assertScript '''
            class C {
                def m() {
                    return { ->
                        resolveStrategy + getResolveStrategy()
                    }();
                }
            }
            assert new C().m() == 0
        '''
    }

    // GROOVY-12564
    @Test
    void testCallOfClosureReturningIntersectionType() {
        assertScript '''
            interface A { String a() }
            interface B { String b() }
            class AB implements A, B { String a() { 'a' }; String b() { 'b' } }
            class Base { String base() { 'base' } }
            @groovy.transform.SelfType(Base)
            trait T {
                Closure field = { def inner = { this }; inner() }
                def nestedThis() { def outer = { def inner = { this }; inner() }; outer() }
            }
            class C extends Base implements T {
                def lub(boolean flag) { def outer = { def inner = { flag ? 1 : 'x' }; inner() }; outer() }
                static staticLub(boolean flag) { def outer = { def inner = { flag ? 1 : 'x' }; inner.call() }; outer() }
                def both(Object o) {
                    if (o instanceof A && o instanceof B) {
                        def outer = { def inner = { o }; inner() }
                        return outer().a() + outer().b()
                    }
                }
            }

            // the result of calling a closure whose return type is an intersection type has that type
            def c = new C()
            assert c.lub(true) == 1 && c.lub(false) == 'x'
            assert C.staticLub(true) == 1
            assert c.both(new AB()) == 'ab'
            assert c.nestedThis().is(c)
            assert c.field().is(c)
        '''
    }

    // GROOVY-12516: one super$ method per super method, however many closures call it
    @Test
    void testSuperCallsFromSeveralClosures() {
        assertScript '''
            import java.util.function.Function
            import java.util.function.Supplier

            class Base {
                String m() { 'm' }
                String m(String s) { 'm:' + s }
                String n() { 'n' }
            }
            class Sub extends Base {
                String m() { 'sub' }
                String m(String s) { 'sub:' + s }
                String n() { 'sub' }
                List<String> closures() {
                    def a = { -> super.m() }
                    def b = { -> super.m() }
                    [a(), b()]
                }
                List<String> lambdas() {
                    Supplier<String> a = () -> super.m()
                    Supplier<String> b = () -> super.m()
                    [a.get(), b.get()]
                }
                List<String> mixed() {
                    def a = { -> super.m() + super.n() }
                    Supplier<String> b = () -> super.m() + super.n()
                    Function<String, String> c = s -> super.m(s)
                    def d = { String s -> super.m(s) }
                    [a(), b.get(), c.apply('x'), d('y')]
                }
                List<String> nested() {
                    def a = { -> { -> super.m() }() + { -> super.m('z') }() }
                    [a(), { -> super.m() }()]
                }
            }
            def sub = new Sub()
            assert sub.closures() == ['m', 'm']
            assert sub.lambdas() == ['m', 'm']
            assert sub.mixed() == ['mn', 'mn', 'm:x', 'm:y']
            assert sub.nested() == ['mm:z', 'm']
        '''
    }

    // GROOVY-12662
    @Test
    void testClosureOverloadedMethods() {
        assertScript '''
            Closure<Object> c = { String a, String b -> b == null ? curry(a) : a + b }
            Closure<Object> cc = { String a, String b, String x -> x == null ? curry(a, b) : a + b + x }
            Closure<Object> r = { String a, String b -> a == null ? rcurry(b) : a + b }
            Closure<Object> rr = { String a, String b, String x -> a == null ? rcurry(b, x) : a + b + x }
            Closure<Object> n = { String a, String b, String x -> b == null ? ncurry(1, x) : a + b + x }
            Closure<Object> nn = { String a, String b, String x -> b == null ? ncurry(1, a, x) : a + b + x }
            Closure<Object> t = { int i -> i == 0 ? trampoline() : i }
            Closure<Object> tt = { int i -> i == 0 ? trampoline(5) : i }
            Closure<Object> s = { int i -> i == 0 ? andThenSelf() : i + 1 }
            Closure<Object> ss = { int i -> i == 0 ? composeSelf(2) : i + 1 }
            Closure<Object> l = { int i -> i == 0 ? leftShift({ int j -> j * 10 }) : i + 1 }
            Closure<Object> ll = { int i -> i == 0 ? leftShift(5) : i + 1 }
            Closure<Object> m = { int i -> i == 0 ? memoizeAtMost(2) : i + 1 }

            assert ((Closure) c('x', null))('y') == 'xy'
            assert ((Closure) cc('x', 'y', null))('z') == 'xyz'
            assert ((Closure) r(null, 'y'))('x') == 'xy'
            assert ((Closure) rr(null, 'y', 'z'))('x') == 'xyz'
            assert ((Closure) n('a', null, 'x'))('p', 'q') == 'pxq'
            assert ((Closure) nn('a', null, 'x'))('p') == 'pax'
            assert ((Closure) t(0))(1) == 1
            assert ((Closure) tt(0))() == 5
            assert ((Closure) s(0))(1) == 3
            assert ((Closure) ss(0))(1) == 4
            assert ((Closure) l(0))(1) == 11
            assert ll(0) == 6
            assert ((Closure) m(0))(1) == 2
        '''
    }

    // GROOVY-12662
    @Test
    void testClosureMethodWithoutMatchingArguments() {
        assertScript '''
            class D {
                String memoize(String s) { 'D' + s }
            }
            class C {
                String memoize(String s) { 'C' + s }
                String getDelegate(int i) { 'C' + i }
                static Object withD(@DelegatesTo(value=D, strategy=Closure.DELEGATE_FIRST) Closure c) {
                    c.resolveStrategy = Closure.DELEGATE_FIRST
                    c.delegate = new D()
                    c()
                }
                List<Object> m() {
                    [
                        { -> memoize('x') }(),
                        { -> getDelegate(1) }(),
                        { -> { -> memoize('y') }() }(),
                        withD { -> memoize('z') },
                        { -> memoize() }() instanceof Closure
                    ]
                }
            }

            assert new C().m() == ['Cx', 'C1', 'Cy', 'Dz', true]
        '''
    }

    // GROOVY-12662
    @Test
    void testClosureDelegateOnlyCurryAndShiftMethods() {
        assertScript '''
            class D {
                String curry(String s) { 'curry' + s }
                String rcurry(String s) { 'rcurry' + s }
                String ncurry(int i, String s) { 'ncurry' + i + s }
                String leftShift(String s) { 'leftShift' + s }
                String rightShift(String s) { 'rightShift' + s }
                String memoize() { 'memoize' }
            }
            class C {
                static Object delegateOnly(@DelegatesTo(value=D, strategy=Closure.DELEGATE_ONLY) Closure c) {
                    c.resolveStrategy = Closure.DELEGATE_ONLY
                    c.delegate = new D()
                    c()
                }
            }

            assert C.delegateOnly { -> curry('x') } == 'curryx'
            assert C.delegateOnly { -> rcurry('x') } == 'rcurryx'
            assert C.delegateOnly { -> ncurry(1, 'x') } == 'ncurry1x'
            assert C.delegateOnly { -> leftShift('x') } == 'leftShiftx'
            assert C.delegateOnly { -> rightShift('x') } == 'rightShiftx'
            assert C.delegateOnly { -> memoize() } instanceof Closure
        '''
    }
}
