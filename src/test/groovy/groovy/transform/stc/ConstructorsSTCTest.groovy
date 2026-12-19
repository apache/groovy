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

import org.codehaus.groovy.runtime.typehandling.GroovyCastException
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

/**
 * Unit tests for static type checking : constructors.
 */
class ConstructorsSTCTest extends StaticTypeCheckingTestCase {

    @Test
    void testConstructFromList() {
        assertScript '''
            import java.awt.Dimension
            Dimension d = [100,200]
            Set set = []
            List list = []
        '''
    }

    @Test
    void testWrongNumberOfArguments() {
        // test that wrong number of arguments will fail
        shouldFailWithMessages '''
            import java.awt.Dimension
            Dimension d = [100]
        ''',
        'Cannot find matching constructor java.awt.Dimension(int)'
    }

    @Test
    void testWrongNumberOfArgumentsWithDefaultConstructor() {
        shouldFailWithMessages '''
            class X {}
            def foo() {
              new X("f")
            }
            println foo()
        ''',
        'Cannot find matching constructor X(java.lang.String)'
    }

    @Test
    void testCreateArrayWithDefaultConstructor() {
        assertScript '''
            String[] strings = ['a','b','c']
            int[] ints = new int[2]
        '''
    }

    @Test
    void testIncorrectArgumentTypes() {
        // test that wrong number of arguments will fail
        shouldFailWithMessages '''
            import java.awt.Dimension
            Dimension d = ['100','200']
        ''',
        'Cannot find matching constructor java.awt.Dimension(java.lang.String, java.lang.String)'
    }

    @Test
    void testConstructFromListAndVariables() {
        assertScript '''
            import java.awt.Dimension
            int x = 100
            int y = 200
            Dimension d = [x,y]
            assert d.width == 100
            assert d.height == 200
        '''
    }

    @Test
    void testConstructFromListAndVariables2() {
        assertScript '''
            import java.awt.Dimension
            int x = 100
            Dimension d = [x, '200'.toInteger()]
            assert d.width == 100
            assert d.height == 200
        '''
    }

    @Test
    void testConstructFromVariable() {
        shouldFailWithMessages '''
            import java.awt.Dimension
import static groovy.test.GroovyAssert.shouldFail
            List args = [100,200]
            Dimension d = args // not supported
        ''',
        'Cannot assign value of type java.util.ArrayList<java.lang.Integer> to variable of type java.awt.Dimension'
    }

    @Test
    void testConstructFromMap() {
        assertScript '''
            class A {
                int x
                int y
            }
            A a = [:]
            assert a != null
        '''
        assertScript '''
            class A {
                int x
                int y
            }
            def a = [:] as A
            assert a != null
        '''
        assertScript '''
            class A {
                int x
                int y
            }
            def a = A[:]
            assert a != null
        '''
    }

    @Test
    void testConstructFromValuedMap1() {
        assertScript '''
            class A {
                int x
                int y
            }
            A a = [x:100, y:200]
            assert a.x == 100
            assert a.y == 200
        '''
    }

    @Test
    void testConstructFromValuedMap2() {
        assertScript '''
            class A<B,C> {
                int x
                int y
            }
            A<Number,String> a = [x:100, y:200]
            assert a.x == 100
            assert a.y == 200
        '''
    }

    @Test
    void testMapLiteral() {
        assertScript '''
            def m = [:]
            assert m instanceof Map
        '''
        assertScript '''
            Map m = [:]
            assert m instanceof Map
        '''
        assertScript '''
            Object m = [:]
            assert m instanceof Map
        '''
        assertScript '''
            HashMap m = [:]
            assert m instanceof HashMap
        '''
        assertScript '''
            LinkedHashMap m = [:]
            assert m instanceof LinkedHashMap
        '''

        shouldFail GroovyCastException, '''
            EnumMap m = [:] // constructor fails on empty map
        '''
        // GROOVY-12643
        assertScript '''
            SortedMap m = [:]
            assert m instanceof TreeMap
        '''
    }

    // GROOVY-9603
    @Test
    void testDoNotConstructFromValuedMap() {
        assertScript '''
            void test(Map<String, Object> map) {
                // assign to local variable to establish standard behavior
                def foobar = [foo: 'bar']
                map.proper = foobar
                assert map.proper['foo'] == 'bar'

                // put map literal into "map" parameter in various forms:

                map.put('proper', [key: 'abc'])
                assert map.proper['key'] == 'abc'

                map['proper'] = [key: 'def']
                assert map.proper['key'] == 'def'

                map.proper = [key: 'ghi']
                assert map.proper['key'] == 'ghi'
            }
            test([:])
        '''
    }

    @Test
    void testConstructFromCoercedMap() {
        assertScript '''
            class A {
                int x
                int y
            }
            def a = [x:100, y:200] as A
            assert a.x == 100
            assert a.y == 200
        '''
        assertScript '''
            class A {
                int x
                int y
            }
            def a = A[x:100, y:200]
            assert a.x == 100
            assert a.y == 200
        '''
    }

    @Test
    void testConstructWithNamedParams() {
        assertScript '''
            class A {
                int x
                int y
            }
            A a = new A(x:100, y:200)
            assert a.x == 100
            assert a.y == 200
        '''
    }

    @Test
    void testConstructFromValuedMapAndMissingProperty() {
        shouldFailWithMessages '''
            class A {
                int x
                int y
            }
            A a = [x:100, y:200, z: 300]
        ''',
        'No such property: z for class: A'
    }

    @Test
    void testConstructWithNamedParamsAndMissingProperty() {
        shouldFailWithMessages '''
            class A {
                int x
                int y
            }
            A a = new A(x:100, y:200, z: 300)
        ''',
        'No such property: z for class: A'
    }

    @Test
    void testConstructFromValuedMapAndIncorrectTypes() {
        shouldFailWithMessages '''
            class A {
                int x
                int y
            }
            A a = [x:'100', y:200]
        ''',
        'Cannot assign value of type java.lang.String to variable of type int'
    }

    @Test
    void testConstructFromValuedMapAndDynamicKey() {
        shouldFailWithMessages '''
            class A {
                int x
                int y
            }
            A a = ["${'x'}":'100']
        ''',
        'Dynamic keys in map-style constructors are unsupported'
    }

    // GROOVY-12717
    @Test
    void testProtectedConstructorOfAnotherPackage() {
        assertScript '''package p
            class A {
                final String value
                protected A(String value) { this.value = value }
            }
            true
        '''
        assertScript '''package q
            class C extends p.A {
                C() { super('c') }
                static p.A make() {
                    new p.A('x') // only super(...) or an anonymous inner class can call it in Java
                }
            }
            assert C.make().value == 'x'
        '''
    }

    // GROOVY-12717
    @Test
    void testProtectedConstructorOfAnotherPackageThroughSuperOrAnonymousInnerClass() {
        assertScript '''
            class C extends ObjectInputStream {
                C() { super() }
                C(int i) { this() }
                static ObjectInputStream make() {
                    new ObjectInputStream() {}
                }
            }
            assert new C() instanceof ObjectInputStream
            assert new C(1) instanceof ObjectInputStream
            assert C.make() instanceof ObjectInputStream
        '''
    }

    @Test
    void testConstructWithMapAndInheritance() {
        assertScript '''
            class A {
                int x
            }
            class B extends A {
                int y
            }
            B b = [x:1, y:2]
            assert b.x == 1
            assert b.y == 2
        '''
    }

    // GROOVY-5231
    @Test
    void testConstructorWithTupleConstructorAnnotation() {
        assertScript '''
        @groovy.transform.TupleConstructor
        class Person {
            String name, city
            static Person create() {
                new Person("Guillaume")
            }
        }

        Person.create()
        '''
    }

    // GROOVY-5531
    @Test
    void testAccessToClosureVariableFromNamedParamConstructor() {
        // test using "str" as name
        assertScript '''
            class Person { String name }
            def cl = { String str ->
                new Person(name: str)
            }
            assert cl('Cédric').name == 'Cédric'
        '''

        // test using "it" as name
        assertScript '''
            class Person { String name }
            def cl = { String it ->
                new Person(name: it)
            }
            assert cl('Cédric').name == 'Cédric'
        '''

    }

    // GROOVY-5530
    @Test
    void testUseGStringInNamedParameter() {
        assertScript '''class User {
            String login
            String username
            String domain
            String firstName
            String lastName
        }

        class UserBase {
            List<User> getUsers() {
                [1, 2, 3].collect { Number num ->
                     new User(
                            login:      "login$num",
                            username:   "username$num",
                            domain:     "domain$num",
                            firstName:  "first$num",
                            lastName:   "last$num"
                    )
                }
            }
        }

        def users = new UserBase().getUsers()
        assert users.get(0).login == "login1"
        '''
    }

    // GROOVY-9885
    @Test
    void testUseGStringTernaryInNamedParameter() {
        assertScript '''
            @groovy.transform.ToString
            class Pogo {
                String value
            }
            def make(String string, whatever) {
                new Pogo(value: string.trim() ?: "$whatever")
            }
            assert make('x','y').toString() == 'Pogo(x)'
            assert make(' ','y').toString() == 'Pogo(y)'
            assert make(' ',123).toString() == 'Pogo(123)'
        '''
    }

    // GROOVY-5578
    @Test
    void testConstructJavaBeanFromMap() {
        assertScript '''import groovy.transform.stc.MyBean

        MyBean bean = new MyBean<String>(value:'Cedric')
        assert bean.value == 'Cedric'
        '''
    }
    @Test
    void testConstructJavaBeanFromMapAndSubclass() {
        assertScript '''import groovy.transform.stc.MyBean
        class MyBean2 extends MyBean<String> {
            int age
        }
        MyBean2 bean = new MyBean2(value:'Cedric', age:33)
        assert bean.value == 'Cedric'
        assert bean.age == 33
        '''
    }

    // GROOVY-5698
    @Test
    void testMapConstructorWithInterface() {
        assertScript '''class CustomServletOutputStream extends OutputStream {
                OutputStream out

                void write(int i) {
                    out.write(i)
                }

                void write(byte[] bytes) {
                    out.write(bytes)
                }

                void write(byte[] bytes, int offset, int length) {
                    out.write(bytes, offset, length)
                }

                void flush() {
                    out.flush()
                }

                void close() {
                    out.close()
                }
            }

            class Test {
                static void test() {
                    def csos = new CustomServletOutputStream(out: new ByteArrayOutputStream())
                }
            }
            Test.test()
        '''
    }

    @Test
    void testMapConstructorIncompatibleType() {
        shouldFailWithMessages '''
            class Foo {
                ByteArrayOutputStream out
            }
            void m(OutputStream o) { new Foo(out:o) }
        ''',
        'Cannot assign value of type java.io.OutputStream to variable of type java.io.ByteArrayOutputStream'
    }

    @Test
    void testTypeCheckingInfoShouldNotBeAddedToConstructor() {
        try (def loader = new GroovyClassLoader(this.class.classLoader, config)) {
            Class fooClass = loader.parseClass '''
                class Foo {
                    @groovy.transform.TypeChecked
                    Foo() {
                    }
                }
            '''

            def constructor = fooClass.getDeclaredConstructor()
            assert constructor.declaredAnnotations.length == 0
        }
    }

    // GROOVY-6616
    @Test
    void testConstructorsWithVarargsAndArrayParameters() {
        assertScript '''
            class MultipleConstructors {
                MultipleConstructors(String s, short[] arr) {}
                MultipleConstructors(String s, int...  arr) {}
                MultipleConstructors(          short[] arr) {}
            }

            new MultipleConstructors('d', 1)
        '''
    }

    // GROOVY-6929
    @Test
    void testShouldNotThrowNPEDuringConstructorCallCheck() {
        assertScript '''
            class MyBean {
                private String var
                void setFoo(String foo) {
                    var = foo
                }
                String toString() { var }
            }

            def b = new MyBean(foo: 'Test')
            assert b.toString() == 'Test'
        '''
    }

    @Test
    void testMapStyleConstructorShouldNotCarrySetterInfoToOuterBinExp() {
        assertScript '''
            class Blah {
                void setA(String a) {}
            }

            void blah(Map attrs) {
               Closure c = {
                  def blah = new Blah(a:attrs.a as String)
               }
            }
            blah(a:'foo')
        '''
    }

    // GROOVY-7164
    @Test
    void testMapStyleConstructorWhenSetterParamAndFieldHaveDifferentTypes() {
        assertScript '''
            class C {
                private long timestamp

                Date getTimestamp() {
                    return timestamp ? new Date(timestamp) : null
                }

                void setTimestamp(Date timestamp) {
                    this.timestamp = timestamp.time
                }
            }
            new C(timestamp: new Date())
        '''
    }

    // GROOVY-11956
    @Test
    void testMapStyleConstructorWithReadOnlyProperty() {
        shouldFailWithMessages ''' // line 1
            class C {
                String getFoo() {}
            }
            new C(foo: 'bar')
        ''',
        'Cannot set read-only property: foo','@ line 5, column 19'
    }

    // GROOVY-11956, GROOVY-12290: the protected setter is out of scope and the
    // private field is in a foreign nest, so the property is read-only in both
    // type-checked and statically-compiled code
    @Test
    void testMapStyleConstructorWithInaccessibleSetter() {
        shouldFailWithMessages """import ${Pojo11956.canonicalName}
            new Pojo11956(foo: 'bar')
        """,
        'Cannot set read-only property: foo'
    }

    // GROOVY-10787
    @Test
    void testMapStyleConstructorWithParameterizedProperty() {
        assertScript '''
            abstract class A<X extends Serializable> {
                X x
            }
            class C<Y extends Serializable> extends A<Y> {
            }

            def <Z extends Number> C<Z> fn(List<Z> list_of_z) {
                new C(x: list_of_z.first())
            }

            def c = fn([42])
            assert c.x == 42
        '''
    }

    // GROOVY-11119
    @Test
    void testMapStyleConstructorWithOverloadedSetterName() {
        assertScript '''import java.util.regex.Pattern
            class C {
                void setP(Pattern p) {
                    which = 'Pattern'
                }
                void setP(String re) {
                    which = 'String'
                }
                def which
            }

            assert new C(p:"xx").which == 'String'
            assert new C(p:~/x/).which == 'Pattern'
        '''
    }

    // GROOVY-11451
    @Test
    void testMapStyleConstructorWithOverloadedSetterName2() {
        assertScript """import ${Pojo11451.canonicalName}
            new Pojo11451(id:'xyz')
        """
    }

    // GROOVY-11122
    @Test
    void testMapStyleInnerClassConstructorWithinClosure() {
        assertScript '''
            class A {
                class B {
                    def p
                }
                B test() {
                    { ->
                        new B(p:"x")
                    }.call()
                }
            }

            assert new A().test().getP() == "x"
        '''
    }

    // GROOVY-12454
    @Test
    void testMapStyleConstructorWithNonLiteralMap() {
        assertScript '''
            class C {
                String name
                int age
            }
            def <T> T id(T value) { value }
            Map map(Map value) { value }

            def c = new C(id([name: 'fred', age: 25]))
            assert c.name == 'fred' && c.age == 25

            c = new C(map([name: 'barney', age: 30]))
            assert c.name == 'barney' && c.age == 30

            Map m = [name: 'wilma']
            c = new C(m)
            assert c.name == 'wilma' && c.age == 0

            LinkedHashMap lhm = [age: 35]
            c = new C(lhm)
            assert c.name == null && c.age == 35

            int count = 0
            c = new C(map([name: 'betty']).tap { count += 1 })
            assert c.name == 'betty' && count == 1
        '''
    }

    // GROOVY-12454
    @Test
    void testMapStyleConstructorWithNonLiteralMapAndBadKey() {
        assertScript '''
            class C {
                String name
                final int age = 1
            }

            Map m = [name: 'fred', nope: 1]
            try {
                new C(m)
                assert false
            } catch (MissingPropertyException e) {
                assert e.property == 'nope'
            }

            m = [age: 25]
            try {
                new C(m)
                assert false
            } catch (ReadOnlyPropertyException e) {
                assert e.message.contains('age')
            }

            m = null
            try {
                new C(m)
                assert false
            } catch (GroovyRuntimeException e) {
                assert e.message == 'Could not find matching constructor for: C(null)'
            }
        '''
    }

    // GROOVY-12454
    @Test
    void testMapStyleInnerClassConstructorWithNonLiteralMap() {
        assertScript '''
            class A {
                class B {
                    def p
                }
                B test(Map m) {
                    new B(m)
                }
            }

            assert new A().test(p: 'x').getP() == 'x'
            try {
                new A().test(null)
                assert false
            } catch (GroovyRuntimeException e) {
                assert e.message == 'Could not find matching constructor for: A$B(A, null)'
            }
        '''
    }

    // GROOVY-12846: a non-literal map selects a constructor generated for default arguments
    @Test
    void testNonLiteralMapWithDefaultArgumentConstructor() {
        assertScript '''
            class C {
                final boolean enabled
                final String env
                C() { env = 'none' }
                C(Map opts, String env = 'default') {
                    this.enabled = opts.enabled as boolean
                    this.env = env
                }
            }
            Map map(Map value) { value }

            Map m = [enabled: true]
            def c = new C(m)
            assert c.enabled && c.env == 'default'

            c = new C((Map) [enabled: true])
            assert c.enabled && c.env == 'default'

            c = new C(map([enabled: true]))
            assert c.enabled && c.env == 'default'

            Map config = [:]
            c = new C((Map) config.opts ?: Collections.emptyMap())
            assert !c.enabled && c.env == 'default'

            c = new C(m, 'other')
            assert c.enabled && c.env == 'other'
        '''
    }

    // GROOVY-12846: no no-arg constructor is required to pass a map subtype
    @Test
    void testNonLiteralMapSubtypeWithDefaultArgumentConstructor() {
        assertScript '''
            class Config extends LinkedHashMap<String,Object> {
            }
            class C {
                final Config config
                final String kind
                C(Config config, String kind = 'process') {
                    this.config = config
                    this.kind = kind
                }
            }

            def config = new Config()
            config.put('cpus', 2)
            def c = new C(config)
            assert c.config.cpus == 2 && c.kind == 'process'
        '''
    }

    // GROOVY-12846: a map-style call still applies when only a no-arg constructor exists
    @Test
    void testNonLiteralMapWithDefaultArgumentConstructorOfOtherType() {
        assertScript '''
            class C {
                String name
                C() {}
                C(String name, int age = 0) { this.name = name }
            }

            Map m = [name: 'fred']
            def c = new C(m)
            assert c.name == 'fred'

            c = new C(name: 'fred')
            assert c.name == 'fred'

            c = new C([name: 'fred'])
            assert c.name == 'fred'
        '''
    }

    // GROOVY-12846: named arguments and a map literal select a constructor generated for default arguments
    @Test
    void testNamedArgumentsWithDefaultArgumentConstructor() {
        assertScript '''
            class C {
                def name
                String how = 'no-arg'
                C() {}
                C(Map opts, String env = 'default') { how = "map $opts $env" }
            }

            assert new C(name: 'fred').how == 'map [name:fred] default'
            assert new C([name: 'fred']).how == 'map [name:fred] default'
            assert new C([:]).how == 'map [:] default'
            assert new C('other', name: 'fred').how == 'map [name:fred] other'
            assert new C(other: 'x').how == 'map [other:x] default' // no such property
            assert new C().how == 'no-arg'

            C c = [name: 'fred']
            assert c.how == 'map [name:fred] default'
        '''
    }

    // GROOVY-12846
    @Test
    void testNamedArgumentsWithDefaultArgumentConstructorWithoutNoArgConstructor() {
        assertScript '''
            class C {
                final String name
                C(Map opts, String env = 'default') { name = "$opts.name $env" }
            }

            assert new C(name: 'fred').name == 'fred default'
            assert new C([name: 'fred']).name == 'fred default'
        '''
    }

    // GROOVY-12846
    @Test
    void testNamedArgumentsWithDefaultForEachConstructorArgument() {
        assertScript '''
            class C {
                def name
                String how
                C(Map opts = null, int i = 1) { how = "$opts $i" }
            }

            assert new C().how == 'null 1'
            assert new C(name: 'fred').how == '[name:fred] 1'
        '''
    }

    // GROOVY-12846: the constructor is only selected if its parameter accepts the literal
    @Test
    void testNamedArgumentsWithDefaultArgumentConstructorForMapSubtype() {
        assertScript '''
            class C {
                def name
                String how = 'no-arg'
                C() {}
                C(HashMap opts, String env = 'default') { how = 'map' }
            }
            class D {
                def name
                String how = 'no-arg'
                D() {}
                D(TreeMap opts, String env = 'default') { how = 'map' }
            }

            def c = new C(name: 'fred')
            assert c.how == 'map' && c.name == null
            def d = new D(name: 'fred')
            assert d.how == 'no-arg' && d.name == 'fred'
        '''
    }

    // GROOVY-12846
    @Test
    void testMapWithDefaultArgumentConstructorThroughSuperOrThis() {
        assertScript '''
            class C {
                def name
                String how = 'no-arg'
                C() {}
                C(Map opts, String env = 'default') { how = 'map' }
                C(int i) { this(name: i) }
            }
            class D extends C {
                D(Map opts) { super(opts) }
                D(int i) { super([name: i]) }
            }

            Map m = [name: 'fred']
            assert new C(1).how == 'map'
            assert new D(m).how == 'map'
            assert new D(1).how == 'map'
        '''
    }

    // GROOVY-12846: two arguments are not taken for an outer instance and a map
    @Test
    void testMapAsSecondArgumentOfDefaultArgumentConstructor() {
        assertScript '''
            class C {
                String how = 'no-arg'
                C() {}
                C(String name, Map opts, int i = 1) { how = "$name $opts $i" }
            }

            Map m = [x: 1]
            assert new C('fred', m).how == 'fred [x:1] 1'
            assert new C('fred', [x: 1]).how == 'fred [x:1] 1'
        '''
    }

    // GROOVY-12846
    @Test
    void testMapWithDefaultArgumentConstructorOfInnerClass() {
        assertScript '''
            class Outer {
                class C {
                    def name
                    String how = 'no-arg'
                    C() {}
                    C(Map opts, String env = 'default') { how = 'map' }
                }
                class D {
                    def name
                }
                void test(Map m) {
                    assert new C(m).how == 'map'
                    assert new C(name: 'fred').how == 'map'
                    assert new D(name: 'fred').name == 'fred'
                }
            }

            new Outer().test(name: 'fred')
        '''
    }

    // GROOVY-9422
    @Test
    void testInnerClassConstructorCallWithinClosure() {
        assertScript '''
            class A {
              class B {
                B(param) {}
                String x = 'value'
              }
              def test() {
                ['s'].collect { String s ->
                  new B(s).x // expect outer class, not closure as implicit first param to inner class constructor
                }
              }
            }

            assert new A().test() == ['value']
        '''
    }

    // GROOVY-11600
    @Test
    void testInnerRecordConstructorCall() {
        assertScript '''
            class C {
                record R(int i, Number n) {
                }
                void test() {
                    def r = new C.R(1,2)
                    assert r.i() == 1
                    assert r.n() == 2
                }
            }
            new C().test()
        '''
    }

    // GROOVY-11274
    @Test
    void testPrivateDefaultConstructor() {
        shouldFailWithMessages '''
            class C {
                private C() {
                }
                C(String s) {
                }
            }
            class D extends C {
                D() {
                    //super()
                }
            }
        ''',
        'Cannot find matching constructor C()'
    }

    // GROOVY-12509
    @Test
    void testPrivateConstructorOfSiblingClass() {
        assertScript '''
            import java.util.function.Supplier

            class Outer {
                static class Box {
                    final String v
                    private Box(String a, String b) { v = a + b }
                }
                static class Other {
                    static String test() { new Box('a', 'b').v }
                    static String viaClosure() {
                        def c = { -> new Box('c', 'd').v }
                        c()
                    }
                    static String viaLambda() {
                        Supplier<String> s = () -> new Box('e', 'f').v
                        s.get()
                    }
                    static String viaAnonymousClass() {
                        new Object() {
                            String get() { new Box('g', 'h').v }
                        }.get()
                    }
                }
            }
            assert Outer.Other.test() == 'ab'
            assert Outer.Other.viaClosure() == 'cd'
            assert Outer.Other.viaLambda() == 'ef'
            assert Outer.Other.viaAnonymousClass() == 'gh'
        '''
    }

    // GROOVY-12509
    @Test
    void testPrivateConstructorOfSiblingClassWithDefaultArgument() {
        assertScript '''
            class Outer {
                static class Box {
                    final String v
                    private Box(String a, String b = 'b') { v = a + b }
                }
                static class Other {
                    static String test() { new Box('a').v + new Box('c', 'd').v }
                }
            }
            assert Outer.Other.test() == 'abcd'
        '''
    }

    // GROOVY-12509
    @Test
    void testPrivateConstructorOfNestMateSuperclass() {
        assertScript '''
            class Outer {
                static class Box {
                    final String v
                    private Box() { v = 'implicit' }
                    private Box(String s) { v = s }
                }
                static class Sub1 extends Box {
                    Sub1() { }
                }
                static class Sub2 extends Box {
                    Sub2() { super('explicit') }
                }
            }
            assert new Outer.Sub1().v == 'implicit'
            assert new Outer.Sub2().v == 'explicit'
        '''
    }

    // GROOVY-12509
    @Test
    void testPrivateConstructorOfSiblingClassIsPreferredOverload() {
        assertScript '''
            class Outer {
                static class Box {
                    final String v
                    private Box(String s) { v = 'Box(String)' }
                    Box(Object o) { v = 'Box(Object)' }
                }
                static class Other {
                    static String test() { new Box('x').v }
                }
            }
            assert Outer.Other.test() == 'Box(String)'
        '''
    }

    // GROOVY-12509
    @Test
    void testPrivateConstructorOfClassInAnotherNest() {
        shouldFailWithMessages '''
            class Outer1 {
                static class Box {
                    private Box(String s) { }
                }
            }
            class Outer2 {
                static test() { new Outer1.Box('x') }
            }
        ''',
        'Cannot find matching constructor Outer1$Box(java.lang.String)'
    }
}
