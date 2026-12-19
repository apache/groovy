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

import groovy.transform.PackageScope
import org.codehaus.groovy.control.customizers.ImportCustomizer
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test

/**
 * Unit tests for static type checking : fields and properties.
 */
class FieldsAndPropertiesSTCTest extends StaticTypeCheckingTestCase {

    @Override
    protected void configure() {
        config.addCompilationCustomizers(
            new ImportCustomizer().addImports('groovy.transform.PackageScope')
        )
    }

    @Test
    void testAssignFieldValue() {
        assertScript '''
            class C { int x }
            C c = new C()
            c.x = 1
        '''
        shouldFailWithMessages '''
            class C { int x }
            C c = new C()
            c.x = '1'
        ''',
        'Cannot assign value of type java.lang.String to variable of type int'
    }

    @Test
    void testAssignFinalFieldValue() {
        assertScript '''
            class C {
                final x = null
            }
            new C().x
        '''
        assertScript '''
            class C {
                final x
                C() {
                    x = null
                }
            }
            new C().x
        '''
        assertScript '''
            class C {
                final x
                C(def x) {
                    this.x = x
                }
            }
            new C(null).x
        '''
        assertScript '''
            class C {
                final x;
                {
                    x = null
                }
            }
            new C().x
        '''
        assertScript '''
            class C {
                final x;
                {
                    this.x = x
                }
            }
            new C().x
        '''
        assertScript '''
            class C {
                static final x
                static {
                    this.x = null
                }
            }
            new C().x
        '''
    }

    @Test
    void testAssignFinalFieldValue2() {
        shouldFailWithMessages '''
            int[] array = []
            array.length = 1
        ''',
        'Cannot set read-only property: length'

        shouldFailWithMessages '''
            class C { final x }
            new C().x = null
        ''',
        'Cannot set read-only property: x'

        // GROOVY-5450
        shouldFailWithMessages '''
            class C { final x }
            new C().@x = null
        ''',
        'Cannot set read-only property: x'

        shouldFailWithMessages '''
            class C { final x }
            new C().with { x = null }
        ''',
        'Cannot set read-only property: x'

        shouldFailWithMessages '''
            class C { final x }
            new C().with { delegate.x = null }
        ''',
        'Cannot set read-only property: x'

        shouldFailWithMessages '''
            class C { final x }
            new C().setX(null)
        ''',
        'Cannot find matching method C#setX(<unknown parameter type>).'
    }

    @Test
    void testInferenceFromFieldType() {
        assertScript '''
            class C {
                String name = 'Cedric'
            }
            C c = new C()
            def x = c.name
            x.toUpperCase() // type of x should be inferred from field type
        '''
    }

    @Test
    void testAssignFieldValueWithAttributeNotation() {
        assertScript '''
            class C {
                int x
            }
            C c = new C()
            c.@x = 1
        '''
    }

    @Test
    void testAssignFieldValueWithWrongTypeAndAttributeNotation() {
         shouldFailWithMessages '''
             class C {
                 int x
             }
             C c = new C()
             c.@x = '1'
         ''',
         'Cannot assign value of type java.lang.String to variable of type int'
    }

    @Test
    void testInferenceFromAttributeType() {
        assertScript '''
            class C {
                String name = 'Cedric'
            }
            C c = new C()
            def x = c.@name
            x.toUpperCase() // type of x should be inferred from field type
        '''
    }

    @Test
    void testShouldComplainAboutMissingProperty() {
        shouldFailWithMessages '''
            Object o = new Object()
            o.x = 0
        ''',
        'No such property: x for class: java.lang.Object'
    }

    @Test
    void testShouldComplainAboutMissingProperty2() {
        shouldFailWithMessages '''
            class C {
            }
            C c = new C()
            c.x = 0
        ''',
        'No such property: x for class: C'
    }

    // GROOVY-11319
    @Test
    void testShouldComplainAboutMissingProperty3() {
        shouldFailWithMessages '''
            class C {
                private int getX() { 1 }
            }
            class D extends C {
                void test() {
                    super.x
                }
            }
            new D().test()
        ''',
        'No such property: x for class: C'
    }

    // GROOVY-11319
    @Test
    void testShouldComplainAboutMissingProperty4() {
        shouldFailWithMessages '''
            class C {
                private void setX(int i) {
                    assert false : 'cannot access'
                }
            }
            class D extends C {
                void test() {
                    super.x = 1
                }
            }
            new D().test()
        ''',
        'No such property: x for class: C'
    }

    @Test
    void testShouldComplainAboutMissingProperty5() {
        shouldFailWithMessages '''
            class C {
                private x
            }
            class D extends C {
                void test() {
                    this.x
                }
            }
            new D().test()
        ''',
        'No such property: x for class: D'
    }

    @Test
    void testShouldComplainAboutMissingAttribute() {
        shouldFailWithMessages '''
            Object o = new Object()
            o.@x = 0
        ''',
        'No such attribute: x for class: java.lang.Object'
    }

    @Test
    void testShouldComplainAboutMissingAttribute2() {
        shouldFailWithMessages '''
            class C {
            }
            C c = new C()
            c.@x = 0
        ''',
        'No such attribute: x for class: C'
    }

    @Test
    void testShouldComplainAboutMissingAttribute3() {
        shouldFailWithMessages '''
            class C {
                def getX() { }
            }
            C c = new C()
            println c.@x
        ''',
        'No such attribute: x for class: C'
    }

    @Test
    void testShouldComplainAboutMissingAttribute4() {
        shouldFailWithMessages '''
            class C {
                def setX(x) { }
            }
            C c = new C()
            c.@x = 0
        ''',
        'No such attribute: x for class: C'
    }

    @Test
    void testShouldComplainAboutMissingAttribute5() {
        shouldFailWithMessages '''
            class C {
                private x
            }
            class D extends C {
                void test() {
                    this.@x
                }
            }
            new D().test()
        ''',
        'Cannot access field: x of class: C'
    }

    @Test
    void testPropertyWithInheritance() {
        assertScript '''
            class C {
                int x
            }
            class D extends C {
            }
            D d = new D()
            assert d.x == 0
            d.x = 2
            assert d.x == 2
        '''
    }

    @Test
    void testPropertyTypeWithInheritance() {
        shouldFailWithMessages '''
            class C {
                int x
            }
            class D extends C {
            }
            D d = new D()
            d.x = '2'
        ''',
        'Cannot assign value of type java.lang.String to variable of type int'
    }

    @Test
    void testPropertyWithInheritanceFromAnotherSourceUnit() {
        assertScript '''
            class C extends groovy.transform.stc.FieldsAndPropertiesSTCTest.BaseClass {
            }
            C c = new C()
            c.x = 2
        '''
    }

    @Test
    void testPropertyWithInheritanceFromAnotherSourceUnit2() {
        shouldFailWithMessages '''
            class C extends groovy.transform.stc.FieldsAndPropertiesSTCTest.BaseClass {
            }
            C c = new C()
            c.x = '2'
        ''',
        'Cannot assign value of type java.lang.String to variable of type int'
    }

    @Test
    void testPropertyWithSuperInheritanceFromAnotherSourceUnit() {
        assertScript '''
            class C extends groovy.transform.stc.FieldsAndPropertiesSTCTest.BaseClass2 {
            }
            C c = new C()
            c.x = 2
        '''
    }

    // GROOVY-9955
    @Test
    void testStaticPropertyWithInheritanceFromAnotherSourceUnit() {
        assertScript """import ${Public.canonicalName}
            assert Public.answer == 42
            assert Public.CONST == 'XX'
            assert Public.VALUE == null
            Public.VALUE = 'YY'
            assert Public.VALUE == 'YY'
            Public.@VALUE = 'ZZ'
            assert Public.@VALUE == 'ZZ'
            Public.VALUE = null
        """
    }

    // GROOVY-10695
    @Test
    void testStaticPropertyOfSelfType() {
        for (qual in ['', 'this.', 'C.']) {
            assertScript """
                class C {
                    private static Object value
                    static Object getValue() {
                        ${qual}value
                    }
                    static void setValue(v) {
                        ${qual}value = v
                    }
                }
                C.setValue(null) // StackOverflowError
            """
        }
    }

    @Test
    void testDateProperties() {
        assertScript '''
            Date d = new Date()
            def time = d.time
            d.time = 0
        '''
    }

    @Test
    void testGetterForProperty() {
        assertScript '''
            class C {
                String p
            }
            def x = new C().getP()
            x = x?.toUpperCase()
        '''
    }

    // GROOVY-5232
    @Test
    void testSetterForProperty() {
        assertScript '''
            class Person {
                String name
                static Person create() {
                    def p = new Person()
                    p.setName("Guillaume")
                    return p
                }
            }
            Person.create()
        '''
    }

    // GROOVY-5443
    @Test
    void testFieldInitShouldPass() {
        assertScript '''
            class C {
                int bar = 1
            }
            new C()
        '''
    }

    // GROOVY-5443
    @Test
    void testFieldInitShouldNotPassBecauseOfIncompatibleTypes() {
        shouldFailWithMessages '''
            class C {
                int bar = new Date()
            }
            new C()
        ''',
        'Cannot assign value of type java.util.Date to variable of type int'
    }

    // GROOVY-5443, GROOVY-10277
    @Test
    void testFieldInitShouldNotPassBecauseOfIncompatibleTypesWithClosure() {
        shouldFailWithMessages '''
            class C {
                Closure<List> bar = { Date date -> date.getTime() }
            }
            new C()
        ''',
        'Cannot return value of type long for closure expecting java.util.List'

        shouldFailWithMessages '''
            class C {
                java.util.function.Supplier<String> bar = { -> 123 }
            }
            new C()
        ''',
        'Cannot return value of type int for closure expecting java.lang.String'
    }

    // GROOVY-9882
    @Test
    void testFieldInitShouldPassForCompatibleTypesWithClosure() {
        assertScript '''
            class C {
                java.util.function.Supplier<String> bar = { 'abc' }
            }
            assert new C().bar.get() == 'abc'
        '''
    }

    @Test
    void testClosureParameterMismatch() {
        shouldFailWithMessages '''
            class C {
                java.util.function.Supplier<String> bar = { baz -> '' }
            }
        ''',
        'Wrong number of parameters for method target: get()'

        shouldFailWithMessages '''
            class C {
                java.util.function.Consumer<String> bar = { -> null }
            }
        ''',
        'Wrong number of parameters for method target: accept(java.lang.String)'
    }

    // GROOVY-5585
    @Test
    void testClassPropertyOnInterface() {
        assertScript '''
            Class test(Serializable arg) {
                Class<?> clazz = arg.class
                clazz
            }
            assert test('foo') == String
        '''
        assertScript '''
            Class test(Serializable arg) {
                Class<?> clazz = arg.getClass()
                clazz
            }
            assert test('foo') == String
        '''
    }

    // GROOVY-10380
    @Test
    void testGetterUsingPropertyNotation() {
        assertScript '''
            class C {
                def getFoo(foo = 'foo') { foo }
            }
            def c = new C()
            def v = c.foo
            assert v == 'foo'
        '''
    }

    @Test
    void testSetterUsingPropertyNotation() {
        assertScript '''
            class C {
                boolean set
                void setFoo(foo) { set = (foo == 'foo') }
            }
            def c = new C()
            c.foo = 'foo'
            assert c.set
        '''
    }

    @Test
    void testSetterUsingPropertyNotation2() {
        assertScript '''
            interface FooAware { void setFoo(String arg) }
            class C implements FooAware {
                void setFoo(String foo) { }
            }
            void test(FooAware fa) {
                fa.foo = 'foo'
            }
            def c = new C()
            test(c)
        '''
    }

    // GROOVY-11372
    @Test
    void testSetterUsingPropertyNotation3() {
        assertScript '''
            def baos = new ByteArrayOutputStream()
            assert baos.size() == 0
            baos.bytes= new byte[1]
            assert baos.size() == 1
        '''
    }

    @Test
    void testListDotProperty1() {
        assertScript '''class Elem { int value }
            List<Elem> list = new LinkedList<Elem>()
            list.add(new Elem(value:123))
            list.add(new Elem(value:456))
            assert list.value == [ 123, 456 ]
            list.add(new Elem(value:789))
            assert list.value == [ 123, 456, 789 ]
        '''
        assertScript '''class Elem { String value }
            List<Elem> list = new LinkedList<Elem>()
            list.add(new Elem(value:'123'))
            list.add(new Elem(value:'456'))
            assert list.value == [ '123', '456' ]
            list.add(new Elem(value:'789'))
            assert list.value == [ '123', '456', '789' ]
        '''
    }

    @Test
    void testListDotProperty2() {
        assertScript '''
            class C { int x }
            def list = [new C(x:1), new C(x:2)]
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.Integer>'
            })
            def x = list.x
            assert x == [1,2]
        '''
        assertScript '''
            void test(List list) {
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def type = node.getNodeMetaData(INFERRED_TYPE)
                    assert type.toString(false) == 'java.lang.Class<? extends java.util.List>'
                })
                def c = list.class
            }
            test([])
        '''
    }

    // GROOVY-5700
    @Test
    void testMapPropertyAccess1() {
        assertScript '''
            def map = [key: 123]
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Integer_TYPE
            })
            def val = map.key
            assert val == 123
        '''
    }

    // GROOVY-8788
    @Test
    void testMapPropertyAccess2() {
        assertScript '''
            def map = [key: 123]
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Integer_TYPE
            })
            def val = map['key']
            assert val == 123
        '''
    }

    // GROOVY-5988
    @Test
    void testMapPropertyAccess3() {
        assertScript '''
            String key = 'name'
            Map<String, Integer> map = [:]
            map[key] = 123
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Integer_TYPE
            })
            def val = map[key]
            assert val == 123
        '''
    }

    // GROOVY-5797
    @Test
    void testMapPropertyAccess4() {
        assertScript '''
            def test(Map foo) {
                def map = [baz: 1]
                map[ foo.bar ]
            }
            assert test(bar:'baz') == 1
        '''
    }

    // GROOVY-11367, GROOVY-11369, GROOVY-11372, GROOVY-11384
    @Test
    void testMapPropertyAccess5() {
        assertScript '''
            def map = [:]
            assert map.entry      == null
            assert map.empty      == null
            assert map.class      == null
            assert map.metaClass  != null
            assert map.properties != null

            map.entry      = null
            map.empty      = null // not read-only property
            map.class      = null // not read-only property
            map.metaClass  = null // not read-only property

            assert  map.containsKey('entry')
            assert  map.containsKey('empty')
            assert  map.containsKey('class')
            assert !map.containsKey('metaClass')
        '''
        assertScript '''
            Map<String,Number> map = [:]

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Number_TYPE
            })
            def e = map.entry

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Number_TYPE
            })
            def a = map.empty

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Number_TYPE
            })
            def b = map.class

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == METACLASS_TYPE
            })
            def c = map.metaClass

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == MAP_TYPE
            })
            def d = map.properties
        '''
        assertScript '''
            void test(Map map) {
                def str = ''
                str += map.empty
                str += map.with{ empty }
                str += map.with{ delegate.empty }
                str += map.with{ {->owner.empty}() }
                assert str == 'entryentryentryentry'
            }
            test( [:].withDefault{ 'entry' } )
        '''
        assertScript '''
            def map = [:]
            def set = map.properties.keySet()
            assert set.intersect(['class','empty','metaClass','properties']).isEmpty()
        '''
        shouldFailWithMessages '''
            def map = [:]
            map.properties = null
        ''',
        'Cannot set read-only property: properties'
    }

    // GROOVY-8074, GROOVY-12024
    @Test
    void testMapPropertyAccess6() {
        assertScript '''
            class C extends HashMap {
                def foo = 1
            }
            def map = new C()
            map.put('foo', 11)
            assert map.foo == 1
            assert map['foo'] == 11
            assert map.get('foo') == 11
        '''
        assertScript """
            def map = new ${MapType.name}()
            map.put('foo', 11)
            assert map.foo == 1
            assert map['foo'] == 11
            assert map.get('foo') == 11
            map.put('bar', 22)
            assert map.bar == 22
            assert map['bar'] == 22
            assert map.get('bar') == 22
            map.put('baz', 33)
            assert map.baz == 33
            assert map['baz'] == 33
            assert map.get('baz') == 33
        """
    }

    // GROOVY-5001, GROOVY-5491, GROOVY-6144, GROOVY-12024
    @Test
    void testMapPropertyAccess7() {
        String types = '''
            class A { }
            class B { }
            class C extends HashMap<String,A> {
                B b = new B()
            }
        '''
        assertScript types + '''
            def map = new C()
            map.put('a', new A())
            assert map.a != null
            assert map.b != null
            assert map['a'] != null
            assert map['b'] == null
            assert map.get('a') != null
            assert map.get('b') == null
        '''
        assertScript types + '''
            def test(C map) {
                assert map.a != null
                assert map.b != null
                assert map['a'] != null
                assert map['b'] == null
                assert map.get('a') != null
                assert map.get('b') == null
            }
            test(new C().tap{ put('a', new A()) })
        '''
    }

    // GROOVY-5517
    @Test
    void testMapPropertyAccess8() {
        String type = '''
            @groovy.transform.stc.POJO
            @groovy.transform.CompileStatic
            class C extends HashMap {
                public static int version = 666
            }
        '''
        assertScript type + '''
            def map = new C()
            map.foo = 123
            def value = map.foo
            assert value == 123
            map['foo'] = 4.5
            value = map['foo']
            assert value == 4.5
            value = map.version
            assert value == 666
        '''
        assertScript type + '''
            def test(C map) {
                map.foo = 123
                def value = map.foo
                assert value == 123
                map['foo'] = 4.5
                value = map['foo']
                assert value == 4.5
                value = map.version
                assert value == 666
            }
            test(new C())
        '''
    }

    // GROOVY-11367
    @Test
    void testMapPropertyAccess9() {
        for (mode in ['','static']) {
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode v = 'field'
                    public        $mode w = 'field'
                    protected     $mode x = 'field'
                    @PackageScope $mode y = 'field'
                    private       $mode z = 'field'
                }
                def map = new M()
                assert map.m === map.@m
                assert map.v == 'field'
                assert map.w == 'field'
                assert map.x == 'entry'
                assert map.y == 'entry'
                assert map.z == 'entry'
                map.with {
                    assert v == 'field'
                    assert w == 'field'
                    assert x == 'entry'
                    assert y == 'entry'
                    assert z == 'entry'
                }
            """
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode getV() { 'getter' }
                    public        $mode getW() { 'getter' }
                    protected     $mode getX() { 'getter' }
                    @PackageScope $mode getY() { 'getter' }
                    private       $mode getZ() { 'getter' }
                }
                def map = new M()
                assert map.v == 'getter'
                assert map.w == 'getter'
                assert map.x == 'entry'
                assert map.y == 'entry'
                assert map.z == 'entry'
                map.with {
                    assert v == 'getter'
                    assert w == 'getter'
                    assert x == 'entry'
                    assert y == 'entry'
                    assert z == 'entry'
                }
            """
        }
    }

    // GROOVY-11403
    @Test
    void testMapPropertyAccess10() {
        for (mode in ['','static']) {
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode v = 'field'
                    public        $mode w = 'field'
                    protected     $mode x = 'field'
                    @PackageScope $mode y = 'field'
                    private       $mode z = 'field'
                    void test() {
                        assert m    === this.@m
                        assert v     == 'field'
                        assert w     == 'field'
                        assert x     == 'field'
                        assert y     == 'field'
                        assert z     == 'field';
                        {->
                            assert v == 'field'
                            assert w == 'field'
                            assert x == 'entry'
                            assert y == 'entry'
                            assert z == 'entry'
                        }()
                    }
                }
                new M().test()
            """
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode getV() { 'getter' }
                    public        $mode getW() { 'getter' }
                    protected     $mode getX() { 'getter' }
                    @PackageScope $mode getY() { 'getter' }
                    private       $mode getZ() { 'getter' }
                    void test() {
                        assert v     == 'getter'
                        assert w     == 'getter'
                        assert x     == 'entry'
                        assert y     == 'entry'
                        assert z     == 'entry';
                        {->
                            assert v == 'getter'
                            assert w == 'getter'
                            assert x == 'entry'
                            assert y == 'entry'
                            assert z == 'entry'
                        }()
                    }
                }
                new M().test()
            """
        }
    }

    // GROOVY-11402, GROOVY-11403
    @Test
    void testMapPropertyAccess11() {
        for (mode in ['','static']) {
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode v = 'field'
                    public        $mode w = 'field'
                    protected     $mode x = 'field'
                    @PackageScope $mode y = 'field'
                    private       $mode z = 'field'
                    void test() {
                        assert this.m    === this.@m
                        assert this.v     == 'field'
                        assert this.w     == 'field'
                        assert this.x     == 'field'
                        assert this.y     == 'field'
                        assert this.z     == 'field';
                        {->
                            assert this.v == 'field'
                            assert this.w == 'field'
                            assert this.x == 'entry'
                            assert this.y == 'entry'
                            assert this.z == 'entry'
                        }()
                    }
                }
                new M().test()
            """
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode getV() { 'getter' }
                    public        $mode getW() { 'getter' }
                    protected     $mode getX() { 'getter' }
                    @PackageScope $mode getY() { 'getter' }
                    private       $mode getZ() { 'getter' }
                    void test() {
                        assert this.v     == 'getter'
                        assert this.w     == 'getter'
                        assert this.x     == 'entry'
                        assert this.y     == 'entry'
                        assert this.z     == 'entry';
                        {->
                            assert this.v == 'getter'
                            assert this.w == 'getter'
                            assert this.x == 'entry'
                            assert this.y == 'entry'
                            assert this.z == 'entry'
                        }()
                    }
                }
                new M().test()
            """
        }
    }

    // GROOVY-11403
    @Test
    void testMapPropertyAccess12() {
        for (mode in ['','static']) {
            assertScript """
                class M {
                    @Delegate final Map m = [:].withDefault{ 'entry' }
                    def           $mode v = 'field'
                    public        $mode w = 'field'
                    protected     $mode x = 'field'
                    @PackageScope $mode y = 'field'
                    private       $mode z = 'field'
                    void test1() {
                        assert this.m    === this.@m
                        assert this.v     == 'field'
                        assert this.w     == 'field'
                        assert this.x     == 'field'
                        assert this.y     == 'field'
                        assert this.z     == 'field';
                        {->
                            assert this.v == 'field'
                            assert this.w == 'field'
                            assert this.x == 'entry'
                            assert this.y == 'entry'
                            assert this.z == 'entry'
                        }()
                    }
                }
                class MM extends M {
                    void test2() {
                        assert this.v     == 'field'
                        assert this.w     == 'field'
                        assert this.x     == 'entry'
                        assert this.y     == 'entry'
                        assert this.z     == 'entry';
                        {->
                            assert this.v == 'field'
                            assert this.w == 'field'
                            assert this.x == 'entry'
                            assert this.y == 'entry'
                            assert this.z == 'entry'
                        }()
                    }
                }
                new MM().with { test1(); test2() }
            """
        }
    }

    // GROOVY-11403
    @Test
    void testMapPropertyAccess13() {
        for (mode in ['','static']) {
            assertScript """
                class M {
                    @Delegate private final Map<String,String> m = [:]
                    def           $mode v
                    public        $mode w
                    protected     $mode x
                    @PackageScope $mode y
                    private       $mode z
                    void test1() {
                        this.v     = 'value'
                        this.w     = 'value'
                        this.x     = 'value'
                        this.y     = 'value'
                        this.z     = 'value'
                    }
                    void test2() {
                        {->
                            this.v = 'value'
                            this.w = 'value'
                            this.x = 'value'
                            this.y = 'value'
                            this.z = 'value'
                        }()
                    }
                }
                def map = new M()
                map.test1()
                assert map.isEmpty()
                map.test2()
                assert map.keySet().toSorted() == ['x','y','z']

                class MM extends M {
                    void test3() {
                        this.v     = 'value'
                        this.w     = 'value'
                        this.x     = 'value'
                        this.y     = 'value'
                        this.z     = 'value'
                    }
                    void test4() {
                        {->
                            this.v = 'value'
                            this.w = 'value'
                            this.x = 'value'
                            this.y = 'value'
                            this.z = 'value'
                        }()
                    }
                }
                def sub = new MM()
                sub.test1()
                assert sub.isEmpty()
                sub.test2()
                assert sub.keySet().toSorted() == ['x','y','z']
                sub.clear()
                sub.test3()
                assert sub.keySet().toSorted() == ['x','y','z']
                sub.clear()
                sub.test4()
                assert sub.keySet().toSorted() == ['x','y','z']
            """
            // unlike fields, only public setter before map put
            assertScript """
                class M {
                    @Delegate private final Map<String,String> m = [:]
                    def           $mode void setV(value) { print 'v' }
                    public        $mode void setW(value) { print 'w' }
                    protected     $mode void setX(value) { print 'x' }
                    @PackageScope $mode void setY(value) { print 'y' }
                    private       $mode void setZ(value) { print 'z' }
                    void test1() {
                        this.v     = 'value'
                        this.w     = 'value'
                        this.x     = 'value'
                        this.y     = 'value'
                        this.z     = 'value'
                    }
                    void test2() {
                        {->
                            this.v = 'value'
                            this.w = 'value'
                            this.x = 'value'
                            this.y = 'value'
                            this.z = 'value'
                        }()
                    }
                }
                def map = new M()
                map.test1()
                assert map.keySet().toSorted() == ['x','y','z']
                map.clear()
                map.test2()
                assert map.keySet().toSorted() == ['x','y','z']

                class MM extends M {
                    void test3() {
                        this.v     = 'value'
                        this.w     = 'value'
                        this.x     = 'value'
                        this.y     = 'value'
                        this.z     = 'value'
                    }
                    void test4() {
                        {->
                            this.v = 'value'
                            this.w = 'value'
                            this.x = 'value'
                            this.y = 'value'
                            this.z = 'value'
                        }()
                    }
                }
                def sub = new MM()
                sub.test1()
                assert sub.keySet().toSorted() == ['x','y','z']
                sub.clear()
                sub.test2()
                assert sub.keySet().toSorted() == ['x','y','z']
                sub.clear()
                sub.test3()
                assert sub.keySet().toSorted() == ['x','y','z']
                sub.clear()
                sub.test4()
                assert sub.keySet().toSorted() == ['x','y','z']
            """
        }
    }

    // GROOVY-11368
    @Test
    void testMapPropertyAccess14() {
        String type = '''
            class M implements Map<String,String> {
                @Delegate Map<String,String> impl = [:]
            }
        '''
        assertScript type + '''
            def map = new M()
            assert map.entry == null
            assert map.empty == null
            assert map.class == null
            assert map.metaClass != null
        '''
        assertScript type + '''
            def test(M map) { // no diff
                assert map.entry == null
                assert map.empty == null
                assert map.class == null
                assert map.metaClass != null
            }
            test(new M())
        '''
    }

    // GROOVY-11367
    @Test
    void testMapPropertyAccess15() {
        String map = "def map = new ${MapType.name}()"
        assertScript map + '''
            map.foo = 11 // public setter
            assert map.foo == 11
            assert map.getFoo() == 11
            assert map.get('foo') == null
        '''
        assertScript map + '''
            map.bar = 22 // (not) protected setter
            assert map.bar == 22
            assert map.@bar == 2
        '''
        assertScript map + '''
            map.baz = 33 // (not) package-private setter
            assert map.baz == 33
            assert map.@baz == 3
        '''
    }

    // GROOVY-11387
    @Test
    void testMapPropertyAccess16() {
        assertScript '''
            def map = new HashMap<String,String>()
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == STRING_TYPE
            })
            def xxx = map.table
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == STRING_TYPE
            })
            def yyy = map.with{
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.getNodeMetaData(INFERRED_TYPE) == STRING_TYPE
                })
                def zzz = table
            }
            assert xxx == null
            assert yyy == null
        '''
    }

    // GROOVY-11387
    @Test
    void testMapPropertyAccess17() {
        assertScript '''
            class HttpHeaders extends HashMap<String,List<String>> {
                protected static final String ACCEPT = 'Accept'
            }
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == STRING_TYPE
            })
            def accept = HttpHeaders.ACCEPT
            assert accept == 'Accept'
        '''
    }

    // GROOVY-11401
    @Test
    void testMapPropertyAccess18() {
        assertScript '''
            class C {
                private Object obj = 'field'
                def m() {
                    Map<String,String> map = [:].withDefault{'entry'}
                    map.with {
                        @ASTTest(phase=INSTRUCTION_SELECTION, value={
                            assert node.getNodeMetaData(INFERRED_TYPE) == STRING_TYPE
                        })
                        def xxx = obj
                    }
                }
            }
            assert new C().m() == 'entry'
        '''
    }

    // GROOVY-12305
    @Test
    void testMapPropertyAccess19() {
        assertScript '''
            def test(Map foo) {
                foo.a instanceof Map ? foo.a.b : foo.a
            }
            assert test(a: [b: 'c']) == 'c'
            assert test(a: 'x') == 'x'
        '''

        assertScript '''
            def test(Map foo) {
                if (foo.a instanceof Map) {
                    foo.a.b
                } else {
                    foo.a
                }
            }
            assert test(a: [b: 'c']) == 'c'
            assert test(a: 'x') == 'x'
        '''

        // generic receivers: declared, wildcard, bounded and type-variable
        assertScript '''
            def test1(Map<String,Object> foo) {
                foo.a instanceof Map ? foo.a.b : foo.a
            }
            def test2(Map<String,?> foo) {
                foo.a instanceof Map ? foo.a.b : foo.a
            }
            def test3(Map<String,Serializable> foo) {
                foo.a instanceof Map ? foo.a.b : foo.a
            }
            class Box<T> { T item }
            def test4(Box<Object> box) {
                box.item instanceof Map ? box.item.b : box.item
            }
            def <T> test5(Box<T> box) {
                box.item instanceof Map ? box.item.b : box.item
            }
            assert test1(a: [b: 'c']) == 'c' && test1(a: 'x') == 'x'
            assert test2(a: [b: 'c']) == 'c' && test2(a: 'x') == 'x'
            assert test3(a: [b: 'c']) == 'c' && test3(a: 'x') == 'x'
            assert test4(new Box<Object>(item: [b: 'c'])) == 'c' && test4(new Box<Object>(item: 'x')) == 'x'
            assert test5(new Box<Object>(item: [b: 'c'])) == 'c' && test5(new Box<Object>(item: 'x')) == 'x'
        '''

        // a redundant raw instanceof must not discard the declared generics
        assertScript '''
            def test(Map<String,List<String>> foo) {
                foo.a instanceof List ? foo.a.first().toUpperCase() : ''
            }
            assert test(a: ['q']) == 'Q'
        '''
    }

    @Test
    void testTypeCheckerDoesNotThinkPropertyIsReadOnly() {
        assertScript '''
            // a base class defining a read-only property
            class C {
                private String foo = 'foo'
                String getFoo() { foo }
                String getFooFromC() { foo }
            }

            // a subclass defining its own field
            class D extends C {
                D(String msg) {
                    this.foo = msg
                }
                private String foo
                public  String getFoo() { this.foo }
            }
            def d = new D('bar')
            assert d.foo == 'bar'
            assert d.fooFromC == 'foo'
        '''
    }

    // GROOVY-5779
    @Test
    void testShouldNotUseNonStaticProperty() {
        assertScript '''import java.awt.Color
            Color c = Color.red // should not be interpreted as Color.getRed()
        '''
    }

    // GROOVY-5725
    @Test
    void testAccessFieldDefinedInInterface() {
        assertScript '''
            class C implements groovy.transform.stc.FieldsAndPropertiesSTCTest.InterfaceWithField {
                void test() {
                    assert boo == "I don't fancy fields in interfaces"
                }
            }
            new C().test()
        '''
    }

    @Test
    void testClassPropertyAccess1() {
        assertScript '''
            assert Float.isNaN(Float.NaN)
        '''
    }

    @Test
    void testClassPropertyAccess2() {
        assertScript '''
            assert Float.isNaN(Float.@NaN)
        '''
    }

    @Test
    void testClassPropertyAccess3() {
        assertScript '''
            assert Float.isNaN(Float.class.NaN)
        '''
    }

    @Test
    void testClassPropertyAccess4() {
        assertScript '''
            assert Float.isNaN(Float.class.@NaN)
        '''
    }

    @Test
    void testClassPropertyAccess5() {
        assertScript '''
            Class<Float> float_class = Float
            assert Float.isNaN(float_class.NaN)
        '''
    }

    @Test
    void testClassPropertyAccess6() {
        assertScript '''
            Class<Float> float_class = Float
            assert Float.isNaN(float_class.@NaN)
        '''
    }

    // GROOVY-12473
    @Test
    void testClassPropertyAccess7() {
        assertScript '''
            assert Float.isNaN((Float as Class<Float>).NaN)
        '''
    }

    @Test
    void testOuterPropertyAccess1() {
        assertScript '''
            class Outer {
                class Inner {
                    def m() {
                        p
                    }
                }
                def p = 1
            }
            def i = new Outer.Inner(new Outer())
            def x = i.m()
            assert x == 1
        '''
    }

    @Test
    void testOuterPropertyAccess2() {
        assertScript '''
            class Outer {
                class Inner {
                    def m() {
                        getP()
                    }
                }
                def p = 1
            }
            def i = new Outer.Inner(new Outer())
            def x = i.m()
            assert x == 1
        '''
    }

    // GROOVY-10414
    @Test
    void testOuterPropertyAccess3() {
        assertScript '''
            class Outer {
                class Inner {
                    def m() {
                        setP(2)
                        getP()
                    }
                }
                def p = 1
            }
            def i = new Outer.Inner(new Outer())
            def x = i.m()
            assert x == 2
        '''
    }

    // GROOVY-8050
    @Test
    void testOuterPropertyAccess4() {
        shouldFailWithMessages '''
            class Outer {
                class Inner {
                }
                def p = 1
            }
            def i = new Outer.Inner(new Outer())
            def x = i.p
        ''',
        'No such property: p for class: Outer$Inner'
    }

    // GROOVY-8050
    @Test
    void testOuterPropertyAccess5() {
        shouldFailWithMessages '''
            class Outer {
                class Inner {
                }
                def p = 1
            }
            def i = new Outer.Inner(new Outer())
            def x = i.getP()
        ''',
        'Cannot find matching method Outer$Inner#getP()'
    }

    // GROOVY-9598
    @Test
    void testOuterPropertyAccess6() {
        shouldFailWithMessages '''
            class Outer {
                static class Inner {
                    def m() {
                        p
                    }
                }
                def p = 1
            }
            def i = new Outer.Inner()
            def x = i.m()
        ''',
        'The variable [p] is undeclared.'
    }

    @Test
    void testOuterPropertyAccess7() {
        shouldFailWithMessages '''
            class Outer {
                static class Inner {
                    def m() {
                        this.p
                    }
                }
                def p = 1
            }
            def i = new Outer.Inner()
            def x = i.m()
        ''',
        'No such property: p for class: Outer$Inner'
    }

    // GROOVY-7024
    @Test
    void testOuterPropertyAccess8() {
        assertScript '''
            class Outer {
                static Map props = [bar: 10, baz: 20]
                enum Inner {
                    FOO('foo');
                    Inner(String name) {
                        props[name] = 30
                    }
                }
            }
            def foo = Outer.Inner.FOO
            assert Outer.props == [bar: 10, baz: 20, foo: 30]
        '''
    }

    @Test
    void testOuterPropertyAccess9() {
        assertScript '''
            class Outer {
                static final int ONE = 1
                enum Inner {
                    CONST(1 + ONE)
                    final int value
                    Inner(int value) {
                        this.value = value
                    }
                }
            }
            assert Outer.Inner.CONST.value == 2
        '''
    }

    @Test
    void testOuterPropertyAccess10() {
        assertScript '''
            class Outer {
                class Inner {
                    def m() { p }
                }
                String p = 'field'
                String getP() { 'property' }
            }
            String which = new Outer.Inner(new Outer()).m()
            assert which == 'property'
        '''
    }

    // GROOVY-11199
    @Test
    void testOuterPropertyAccess11() {
        assertScript '''
            class Outer {
                class Inner {
                    def m() { p = 'method' }
                }
                String p = 'field'
                String getP() { 'property' }
            }
            String which = new Outer.Inner(new Outer()).m()
            assert which == 'method'
        '''
    }

    // GROOVY-10981, GROOVY-10985, GROOVY-11412
    @Test
    void testOuterPropertyAccess12() {
        for (propertySource in [
                'def get(String name){if(name=="VALUE")return 2}',
                'def getProperty(String name){if(name=="VALUE")return 2}',
                '@Delegate private Map<String,Object> map = [VALUE:2]']) {
            assertScript """
                class Outer {
                    static private int VALUE = 1
                    static class Inner {
                        $propertySource
                        def test(int i) {
                            if (i > Outer.VALUE) {
                                // do something
                            }
                            return VALUE
                        }
                    }
                    def test() {
                        new Inner().test(0)
                    }
                }
                Object value = new Outer().test()
                assert value == 2
            """
            assertScript """
                class Outer {
                    private static int VALUE = 1
                    /*non-static*/ class Inner {
                        $propertySource
                        def test(int i) {
                            if (i > Outer.VALUE) {
                                // do something
                            }
                            return VALUE
                        }
                    }
                    def test() {
                        new Inner().test(0)
                    }
                }
                Object value = new Outer().test()
                assert value == 2
            """
        }
    }

    // GROOVY-11029
    @Test
    void testSuperPropertyAccess1() {
        assertScript '''
            class C {
                Object thing
            }
            class D extends C {
                @Override
                Object getThing() {
                    super.thing
                }
                @Override
                void setThing(object) {
                    super.thing = object
                }
            }
            def d = new D()
            d.thing = 'value'
            assert d.thing == 'value'
        '''
    }

    @Test
    void testSuperPropertyAccess2() {
        assertScript '''
            abstract class A implements java.util.function.IntSupplier {
                final int prop = 1
            }
            class C {
                final int prop = 2
                A m() {
                    new A() {
                        int getAsInt() {
                            prop
                        }
                    }
                }
            }
            Number which = new C().m().getAsInt()
            assert which == 1 // super before outer
        '''
    }

    // GROOVY-9562
    @Test
    void testSuperPropertyAccess3() {
        assertScript '''
            abstract class A {
                final int prop = 1
            }
            abstract class B {
                final int prop = 2
                abstract int baz()
            }
            class C extends A {
                B bar() {
                    new B() {
                        int baz() {
                            prop
                        }
                    }
                }
            }
            Number which = new C().bar().baz()
            assert which == 2 // super before outer
        '''
    }

    // GROOVY-10981
    @Test
    void testSuperPropertyAccess4() {
        for (mode in ['', 'public', 'private', 'protected', '@PackageScope']) {
            assertScript """
                abstract class A {
                    $mode Object p = 'field'
                    CharSequence getP() { 'property' }
                }
                class C extends A {
                    def m() {
                        final int len = p.length()
                        if (p instanceof String) {
                            p.toLowerCase()
                            p.toUpperCase()
                        }
                    }
                }
                String which = new C().m()
                assert which == 'PROPERTY'
            """
        }
    }

    // GROOVY-11005
    @Test
    void testSuperPropertyAccess5() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Pogo.groovy')
            a.write '''
                class Pogo {
                    String value
                    String getValue() { value }
                }
            '''
            def b = new File(parentDir, 'Test.groovy')
            b.write '''
                class Test extends Pogo {
                    void test() {
                        value = 'string'
                    }
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            loader.loadClass('Test').newInstance().test()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-12518
    @Test
    void testSuperPropertyInClosure() {
        assertScript '''
            import java.util.function.Supplier

            class Base {
                String name = 'base'
                boolean flag = true
                String getP() { 'p:base' }
                String s = 's:base'
                void setS(String value) { s = 'set:' + value }
            }
            class Sub extends Base {
                String name = 'sub'
                boolean flag = false
                String getP() { 'p:sub' }
                void setS(String value) { }
                List read() {
                    Supplier<String> lambda = () -> super.name
                    [{ -> super.p }(), { -> super.name }(), { -> super.flag }(), lambda.get(), { -> { -> super.name }() }()]
                }
                List write() {
                    def c = { -> super.name = 'w' }
                    def d = { -> super.s = 'v' }
                    [c(), d(), super.name, super.s, name]
                }
            }
            def sub = new Sub()
            assert sub.read() == ['p:base', 'base', true, 'base', 'base']
            assert sub.write() == ['w', 'v', 'w', 'set:v', 'sub']
        '''
    }

    // GROOVY-12518
    @Test
    void testSuperPropertyIncrementAndCompoundAssignment() {
        assertScript '''
            import java.util.function.Supplier

            class Base {
                int n = 1
                String s = 'a'
                int m = 5
                int getM() { m }
                void setM(int value) { m = value * 10 }
                String q
            }
            class Sub extends Base {
                int n = 100
                String s = 'z'
                int m = 500
                int getM() { m }
                void setM(int value) { m = value }
                String q = 'sub'
                List inClass() {
                    [super.n++, ++super.n, super.n--, super.n += 5, super.s += 'b', super.m++, super.m += 1, super.q ?= 'q', super.n, super.s, super.m, super.q]
                }
                List inClosure() {
                    Supplier<Integer> lambda = () -> super.n++
                    [{ -> super.n++ }(), { -> ++super.n }(), lambda.get(), { -> super.n += 5 }(), { -> super.s += 'c' }(), { -> super.m++ }(), { -> super.m += 1 }(), super.n, super.s, super.m]
                }
                List own() { [n, s, m, q] }
            }
            def sub = new Sub()
            assert sub.inClass() == [1, 3, 3, 7, 'ab', 5, 61, 'q', 7, 'ab', 610, 'q']
            assert sub.own() == [100, 'z', 500, 'sub']
            sub = new Sub()
            assert sub.inClosure() == [1, 3, 3, 9, 'ac', 5, 61, 9, 'ac', 610]
            assert sub.own() == [100, 'z', 500, 'sub']
        '''
    }

    // GROOVY-12589: "super.name" calls the accessor of the superclass, as dynamic Groovy does
    @Test
    void testSuperPropertyInClassNestedInSuperclass() {
        assertScript '''
            import java.util.function.Supplier

            class Base {
                boolean f
                boolean isF() { true }
                boolean getF() { false }
                String name = 'base'
                String x = 'x'
                String getX() { x }
                void setX(String value) { x = value + '!' }

                static class Sub extends Base {
                    boolean isF() { false }
                    boolean getF() { true }
                    String getName() { 'sub' }
                    String getX() { 'sub' }
                    void setX(String value) { }
                    List read() {
                        Supplier<Boolean> lambda = () -> super.f
                        [super.f, { -> super.f }(), lambda.get(), { -> { -> super.f }() }(), super.name, { -> super.name }(), super.x, { -> super.x }()]
                    }
                    List write() {
                        def c = { -> super.x = 'c' }
                        def d = { -> super.x += 'd' }
                        [c(), super.x, d(), super.x, x]
                    }
                    List own() {
                        [f, this.f, { -> f }(), { -> this.f }(), name, x]
                    }
                }
                class Inner extends Base {
                    boolean isF() { false }
                    List read() {
                        [super.f, { -> super.f }(), f]
                    }
                }
            }
            def sub = new Base.Sub()
            assert sub.read() == [true, true, true, true, 'base', 'base', 'x', 'x']
            assert sub.write() == ['c', 'c!', 'c!d', 'c!d!', 'sub']
            assert sub.own() == [false, false, false, false, 'sub', 'sub']
            assert new Base.Inner(new Base()).read() == [true, true, false]
        '''
    }

    // GROOVY-12589: for a boolean property, "isName" is the accessor when "getName" is declared, too
    @Test
    void testSuperBooleanPropertyWithIsserAndGetter() {
        assertScript '''
            import java.util.function.Supplier

            class Base {
                boolean f
                boolean isF() { true }
                boolean getF() { false }

                static class Sub extends Base {
                    boolean isF() { false }
                    boolean getF() { true }
                    List read() {
                        Supplier<Boolean> lambda = () -> super.f
                        [super.f, { -> super.f }(), lambda.get(), f, this.f, { -> f }(), { -> this.f }(), new In().read()]
                    }
                    class In {
                        List read() {
                            [Sub.super.f, { -> Sub.super.f }()]
                        }
                    }
                }
            }
            assert new Base.Sub().read() == [true, true, true, false, false, false, false, [true, true]]
        '''
    }

    // GROOVY-12518, GROOVY-12522: extension methods as the accessors, which the class overrides
    @Test
    void testSuperPropertyIncrementAndCompoundAssignmentThroughExtensionMethods() {
        assertScript '''
            import java.util.function.Supplier

            class Text extends File {
                Text(File file) { super(file.path) }
                String getText() { 'own' }
                void setText(String s) { throw new UnsupportedOperationException(s) }
                String test() {
                    super.text = 'a'
                    super.text += 'b'
                    super.text++
                    def c = { -> super.text += 'c' }
                    c()
                    Supplier<String> lambda = () -> super.text += 'd'
                    lambda.get()
                    new File(path).getText('UTF-8')
                }
                class Inner {
                    String test() {
                        Text.super.text += 'e'
                        def c = { -> Text.super.text += 'f' }
                        c()
                        new File(Text.this.path).getText('UTF-8')
                    }
                }
            }
            def file = File.createTempFile('text', '.txt')
            try {
                def text = new Text(file)
                assert text.test() == 'accd'
                assert new Text.Inner(text).test() == 'accdef'
                assert text.text == 'own'
            } finally {
                file.delete()
            }
        '''
    }

    @Test
    void testPrivateFieldAccessInClosure1() {
        assertScript '''
            class C {
                private int x
                void test() {
                    {-> x = 666 }()
                    assert x == 666
                }
            }
            new C().test()
        '''
    }

    @Test
    void testPrivateFieldAccessInClosure2() {
        assertScript '''
            class C {
                private static int x
                static test() {
                    {-> x = 666 }()
                    assert x == 666
                }
            }
            C.test()
        '''
    }

    // GROOVY-9683
    @Test
    void testPrivateFieldAccessInClosure3() {
        assertScript '''
            class C {
                private static X = 'xxx'
                void test() {
                    {->
                        assert X == 'xxx'
                    }()
                }
            }
            new C().test()
        '''
    }

    // GROOVY-9695
    @Test
    void testPrivateFieldAccessInClosure4() {
        assertScript '''
            class C {
                private static final X = 'xxx'
                void test() {
                    Map m = [:];
                    {->
                        assert X == 'xxx'
                        m[X] = 123
                    }()
                    assert m == [xxx:123]
                }
            }
            new C().test()

            class D extends C {
            }
            new D().test()
        '''
    }

    // GROOVY-9768
    @Test
    void testPrivateFieldAccessInClosure5() {
        assertScript '''import groovy.transform.stc.FirstParam
            class C {
                private <T> void foo(
                        @DelegatesTo.Target T target,
                        @DelegatesTo(strategy=Closure.OWNER_FIRST)
                        @ClosureParams(FirstParam.class) Closure action) {
                    action.setResolveStrategy(Closure.OWNER_FIRST)
                    action.setDelegate(target)
                    action.call(target)
                }
                void test() {
                    def map = [V: 'val']
                    foo(map) {
                        assert V == 'val'
                        assert X == 'xxx'
                        assert it.X == null
                    }
                }
                private static final X = 'xxx'
            }
            new C().test()
        '''
    }

    // GROOVY-11144
    @Test
    void testPrivateFieldAccessInClosure6() {
        assertScript '''
            abstract class A {
                private static final String NAME = 'name'
                final String name
                A() {
                    name = { -> NAME }()
                }
            }
            class C extends A {
            }
            assert new C().name == 'name'
        '''
    }

    // GROOVY-11198
    @Test
    void testPrivateFieldAccessInEnumInit() {
        for (mode in ['public', 'private', 'protected', '@PackageScope']) {
            assertScript """
                class C {
                    $mode static int ONE = 1
                    enum E {
                        FOO(1 + ONE)
                        final number
                        E(int number) {
                            this.number = number
                        }
                    }
                }
                assert C.E.FOO.number == 2
            """
        }
    }

    // GROOVY-11358
    @Test
    void testPrivateFieldAccessOfAbstract() {
        shouldFailWithMessages '''
            abstract class A {
                private int f
            }
            void test(A a) {
                int i = a.@f // MissingFieldException
                int j = a.f  // MissingPropertyException
            }
            test(new A() {})
        ''',
        'Cannot access field: f of class: A', 'No such property: f for class: A'

        shouldFailWithMessages '''
            abstract class A {
                private int f
            }
            void test(A a) {
                a.@f = 1 // MissingFieldException
                a.f  = 2 // MissingPropertyException
            }
            test(new A() {})
        ''',
        'Cannot access field: f of class: A', 'No such property: f for class: A'
    }

    // GROOVY-12290
    @Test
    void testPrivateFieldOfForeignNestViaPropertySyntax() {
        shouldFailWithMessages '''
            class P { private static final Map M = [a: 1] }
            def m() { P.M }
        ''',
        'No such property: M for Class or static property for class: P'

        shouldFailWithMessages '''
            class P { private final Map f = [a: 1] }
            def m() { new P().f }
        ''',
        'No such property: f for class: P'

        shouldFailWithMessages '''
            class P { private static Map W = [:] }
            def m() { P.W = [b: 2] }
        ''',
        'No such property: W for Class or static property for class: P'
    }

    // GROOVY-12290: the deliberate escape hatches into dynamic private access
    // keep working: attribute syntax and delegate-resolved access in closures
    @Test
    void testPrivateFieldOfForeignNestViaAttributeOrDelegate() {
        assertScript '''
            class P { private final Map f = [a: 1] }
            assert new P().@f == [a: 1]
        '''
        assertScript '''
            class P { private final Map f = [a: 1] }
            assert new P().with { f } == [a: 1]
        '''
    }

    // GROOVY-12290: nest-mates go through access bridges, not the receiver-type leniency
    @Test
    void testPrivateFieldOfNestMateViaPropertySyntax() {
        assertScript '''
            class Outer {
                private static final Map M = [a: 1]
                static class Inner { def m() { M } }
            }
            assert new Outer.Inner().m() == [a: 1]
        '''
    }

    // GROOVY-12610: dynamic dispatch finds a private field of a superclass from a subclass
    // nested in that superclass, and not from another class of the nest
    @Test
    void testPrivateFieldOfSuperclassViaStaticNestedSubclass() {
        assertScript '''
            class Base {
                private String z = 'x'
                static class Sub extends Base {
                    def m1() { this.z }
                    def m2() { z }
                    def m3() { super.z }
                    def m4() { def c = { -> this.z }; c() }
                    def m5() { java.util.function.Supplier<String> s = () -> z; s.get() }
                    def m6() { this.z = 'y'; this.z }
                    def m7() { z += 'y'; z }
                    def m8() { super.z = 'z'; super.z }
                    def m9(Sub that) { that.z += '!'; that.z }
                }
            }
            def sub = new Base.Sub()
            assert [sub.m1(), sub.m2(), sub.m3(), sub.m4(), sub.m5()] == ['x', 'x', 'x', 'x', 'x']
            assert [sub.m6(), sub.m7(), sub.m8(), sub.m9(sub)] == ['y', 'yy', 'z', 'z!']
        '''

        shouldFailWithMessages '''
            class Base {
                private String z = 'x'
                static class Sub extends Base {
                }
                static class Other {
                    def m(Sub sub) { sub.z }
                }
            }
        ''',
        'No such property: z for class: Base$Sub'
    }

    // GROOVY-12511: in an inner subclass, this.name for a private accessor of the enclosing
    // class is the enclosing instance's property, as without "this" and in dynamic Groovy
    @Test
    void testPrivateAccessorOfEnclosingSuperclassViaThisInInnerSubclass() {
        assertScript '''
            class Outer {
                String id = 'O'
                String log = ''
                private String getP() { 'p' + id }
                private void setQ(String v) { log += id + v }
                class Sub extends Outer {
                    Sub() { id = 'S' }
                    List read() { [p, this.p, { -> this.p }()] }
                    List write() { q = '1'; this.q = '2'; { -> this.q = '3' }(); [Outer.this.log, log] }
                }
                List test() { def sub = new Sub(); [sub.read(), sub.write()] }
            }
            assert new Outer().test() == [['pO', 'pO', 'pO'], ['O1O2O3', '']]
        '''
    }

    protected static final String PRIVATE_ACCESSOR_OF_ENCLOSING_INSTANCE_OF_OTHER_RECEIVER = '''
        class Box {
            String id
            Box(String id) { this.id = id }
            private String getP() { 'p:' + id }
            private void setQ(String v) { id = 'q' + v }
            class Sub extends Box {
                Sub() { super('self') }
                String read(Sub other) { other.p }
                void write(Sub other) { other.q = '1' }
            }
            Sub make() { new Sub() }
        }
    '''

    // GROOVY-12511, GROOVY-12610: through a receiver other than "this", a private accessor of the
    // enclosing superclass is that receiver's own, not the property of its enclosing instance
    @Test
    void testPrivateAccessorOfEnclosingInstanceOfOtherReceiverInInnerSubclass() {
        assertScript PRIVATE_ACCESSOR_OF_ENCLOSING_INSTANCE_OF_OTHER_RECEIVER + '''
            def a = new Box('A'), b = new Box('B')
            def sa = a.make(), sb = b.make()
            assert sa.read(sb) == 'p:self'
            sa.write(sb)
            assert b.id == 'B' && sb.id == 'q1'
        '''
    }

    // GROOVY-12511: this.@name is a field of this class, not the enclosing instance's
    // property, so a private getter of the enclosing superclass does not stand in for it
    @Test
    void testPrivateGetterOfEnclosingSuperclassViaThisAttributeInInnerSubclass() {
        shouldFailWithMessages '''
            class Outer {
                private String getP() { 'p' }
                class Sub extends Outer {
                    def t() { this.@p }
                }
            }
        ''',
        'No such attribute: p for class: Outer$Sub'
    }

    /**
     * Reads f through a static nested subclass of Base, where the private field
     * f of Base hides the public field f of Parent, with {@code sub} in Sub and
     * {@code other} in another class nested in Base.
     */
    protected static String hiddenFieldOfSuperclass(String sub, String other) {
        """
            class Parent {
                public int f = 1
            }
            class Base extends Parent {
                private int f = 2
                static class Sub extends Base {
                    static read(Sub s) { $sub }
                }
                static class Other {
                    static read(Sub s) { $other }
                }
            }
        """
    }

    // GROOVY-12610: the meta-class of Sub offers neither the private field of Base nor
    // the field of Parent that it hides. Dynamic dispatch reaches the field of Base from
    // the subclass nested in Base, and finds no field f from another class of the nest
    @Test
    void testPrivateFieldOfSuperclassHidingFieldViaStaticNestedSubclass() {
        assertScript hiddenFieldOfSuperclass('s.f', '') + '''
            assert Base.Sub.read(new Base.Sub()) == 2
        '''
        shouldFailWithMessages hiddenFieldOfSuperclass('', 's.f'), 'No such property: f for class: Base$Sub'
    }

    // GROOVY-12610: past the private field of Base, dynamic dispatch still finds an
    // interface constant or a getter of a superclass, so type checking does too
    @Test
    void testInterfaceConstantOrGetterBeyondPrivateFieldOfSuperclass() {
        assertScript PRIVATE_FIELD_BEFORE_CONSTANT_OR_GETTER + '''
            assert Base.Sub.read(new Base.Sub()) == [1, 3]
        '''
    }

    protected static final String PRIVATE_FIELD_BEFORE_CONSTANT_OR_GETTER = '''
        interface I { int f = 1 }
        class Parent { int getG() { 3 } }
        class Base extends Parent implements I {
            private int f = 2
            private int g = 4
            static class Sub extends Base {
                static List read(Sub s) { [s.f, s.g] }
            }
        }
    '''

    // GROOVY-12610: an inner class reaches the field through its enclosing instance, except
    // through super, which names the field of this instance; the declaring class reaches it
    // on any subclass instance
    @Test
    void testPrivateFieldOfSuperclassViaInnerSubclassOrDeclaringClass() {
        assertScript '''
            class Base {
                private String z
                Base(String z) { this.z = z }
                class Sub extends Base {
                    Sub() { super('sub') }
                    def m1() { this.z }
                    def m2() { z }
                    def m3() { super.z }
                    def m4() { def c = { -> z }; c() }
                    def m5() { java.util.function.Supplier<String> s = () -> this.z; s.get() }
                    def m6() { z = 'y'; z }
                }
                static class Nested extends Base {
                    Nested() { super('nested') }
                }
                static List test(Nested nested) {
                    def c = { -> nested.z }
                    [nested.z, c()]
                }
                List test() {
                    def sub = new Sub()
                    [sub.m1(), sub.m2(), sub.m3(), sub.m4(), sub.m5(), sub.m6(), z]
                }
            }
            assert new Base('outer').test() == ['outer', 'outer', 'sub', 'outer', 'outer', 'y', 'y']
            assert Base.test(new Base.Nested()) == ['nested', 'nested']
        '''
    }

    // GROOVY-12621, GROOVY-12610: an enum constant body has no enclosing instance to fall back
    // to; dynamic dispatch reaches the private field of the enum from the body itself
    @Test
    void testPrivateFieldOfEnumViaConstantBody() {
        assertScript '''
            enum E {
                A {
                    def m1() { z }
                    def m2() { this.z }
                    def m3() { super.z }
                    def m4() { def c = { -> z }; c() }
                    def m5() { java.util.function.Supplier<String> s = () -> this.z; s.get() }
                    def m6() { z = 'y'; z }
                }
                private String z = 'x'
                def m1() { }
                def m2() { }
                def m3() { }
                def m4() { }
                def m5() { }
                def m6() { }
            }
            assert [E.A.m1(), E.A.m2(), E.A.m3(), E.A.m4(), E.A.m5()] == ['x'] * 5
            assert E.A.m6() == 'y'
        '''

        assertScript '''
            enum E {
                A {
                    List m() { [s, p(), z] }
                }
                abstract List m()
                private static String s = 's'
                private String p() { 'p' }
                String getZ() { 'z' }
            }
            assert E.A.m() == ['s', 'p', 'z']
        '''
    }

    // GROOVY-12621, GROOVY-12610: a write through super is to the field of this instance
    @Test
    void testPrivateFieldOfSuperclassWrittenThroughSuperInInnerSubclass() {
        assertScript '''
            class Base {
                private String z = 'x'
                class Sub extends Base {
                    def m1() { super.z = 'y'; super.z }
                    def m2() { super.z += 'y'; super.z }
                    def m3() { super.z = 'n'; super.z++; super.z }
                    def m4() { def c = { -> super.z = 'c' }; c(); super.z }
                }
                List test() {
                    def sub = new Sub()
                    [sub.m1(), sub.m2(), sub.m3(), sub.m4()]
                }
            }
            assert new Base().test() == ['y', 'yy', 'o', 'c']
        '''
    }

    // GROOVY-12621: the runtime falls back to the enclosing instance only for a receiver of the calling class
    @Test
    void testPrivateFieldOfSuperclassViaReceiverOfOtherClass() {
        shouldFailWithMessages '''
            class Base {
                private String z = 'x'
                static class Nested extends Base {
                }
                class Sub extends Base {
                    def m1(Nested that) { that.z }
                    def m2(Sub2 that) { that.z }
                    def m3() { new Object() { def get() { Sub.this.z } }.get() }
                    def m4(Sub that) { new Object() { def get() { that.z } }.get() }
                }
                class Sub2 extends Base {
                }
                class Inner {
                    def m1(Nested that) { that.z }
                    def m2(Sub that) { that.z }
                    def m3(Nested that) { def c = { -> that.z }; c() }
                    void m4(Sub that) { that.z = 'y' }
                }
            }
        ''',
        'No such property: z for class: Base$Nested', 'No such property: z for class: Base$Sub2',
        'No such property: z for class: Base$Sub', 'No such property: z for class: Base$Sub',
        'No such property: z for class: Base$Nested', 'No such property: z for class: Base$Sub',
        'No such property: z for class: Base$Nested', 'No such property: z for class: Base$Sub'
    }

    // GROOVY-12621, GROOVY-12610: an enclosing class through implicit "this" reaches the field
    // through its enclosing instance; the field of another receiver of the calling class, and
    // super.z, are that object's own
    @Test
    void testPrivateFieldOfSuperclassViaReceiverOfCallingClass() {
        assertScript '''
            class Base {
                private String z
                Base(String z) { this.z = z }
                static class Nested extends Base {
                    Nested() { super('nested') }
                }
                class Sub extends Base {
                    Sub(String z) { super(z) }
                    def m1(Sub that) { that.z }
                    def m2(SubSub that) { def c = { -> that.z }; c() }
                    def m3() { def c = { -> super.z }; c() }
                    def m4(Nested that) { that.with { z } }
                    def m5() { new Object() { def get() { z } }.get() }
                    def m6() { new Inner().get() }
                    class Inner {
                        def get() { z }
                    }
                }
                class SubSub extends Sub {
                    SubSub() { super('subsub') }
                }
                class Other {
                    def m1(Sub that) { that.with { z } }
                    def m2() { new Object() { def get() { z } }.get() }
                }
                Sub newSub(String z) { new Sub(z) }
                List test(Sub that) {
                    def sub = new Sub('sub'), other = new Other()
                    [sub.m1(that), sub.m2(new SubSub()), sub.m3(), sub.m4(new Nested()), sub.m5(), sub.m6(), other.m1(that), other.m2()]
                }
            }
            def that = new Base('far').newSub('that')
            assert new Base('outer').test(that) == ['that', 'subsub', 'sub', 'outer', 'outer', 'outer', 'far', 'outer']
        '''
    }

    // GROOVY-12509: a regression in 6.0.0, from GROOVY-12310
    @Test
    void testFieldOfPrivateNestedTypeOfNestMate() {
        assertScript '''
            class Outer {
                static class A {
                    private static class Hidden {
                        public static int x = 1
                        public int y = 2
                        private static int p = 3
                    }
                    private static class H1 {
                        private static class H2 {
                            public static int z = 4
                        }
                    }
                    private enum E { ONE }
                }
                static class B {
                    static List read() { [A.Hidden.x, new A.Hidden().y, A.Hidden.p, A.Hidden.@x, A.H1.H2.z, A.E.ONE.name()] }
                    static int write() { A.Hidden.x = 5; A.Hidden.x }
                    static List viaClosure() {
                        def c = { -> [A.Hidden.x, A.E.ONE.name()] }
                        c()
                    }
                }
                static List read() { [A.Hidden.x, new A.Hidden().y, A.H1.H2.z, A.E.ONE.name()] }
            }
            assert Outer.B.read() == [1, 2, 3, 1, 4, 'ONE']
            assert Outer.B.viaClosure() == [1, 'ONE']
            assert Outer.read() == [1, 2, 4, 'ONE']
            assert Outer.B.write() == 5
        '''
    }

    // GROOVY-12509
    @Test
    void testFieldOfPrivateNestedTypeOfAnotherNest() {
        shouldFailWithMessages '''
            class P {
                private static class Hidden {
                    public static int x = 1
                }
            }
            class Q {
                static test() { P.Hidden.x }
            }
        ''',
        'Cannot access field: x of class: P$Hidden from class: Q'
    }

    // GROOVY-12509
    @Test
    void testPrivateAccessorOfNestMateViaPropertySyntax() {
        assertScript '''
            import java.util.function.Supplier

            class Outer {
                static class Box {
                    List log = []
                    private String getX() { 'gx' }
                    private boolean isB() { true }
                    private void setY(String s) { log << 'sy' + s }
                    private static String getZ() { 'gz' }
                }
                static class Other {
                    static String read() { new Box().x + new Box().b + Box.z }
                    static List write() { def box = new Box(); box.y = '1'; box.log }
                    static List mapConstructor() { new Box(y: '2').log }
                    static String viaClosure() {
                        def c = { -> new Box().x + Box.z }
                        c()
                    }
                    static String viaLambda() {
                        Supplier<String> s = () -> new Box().x
                        s.get()
                    }
                    static String viaAnonymousClass() {
                        new Object() {
                            String get() { new Box().x }
                        }.get()
                    }
                    static String viaDelegate() {
                        new Box().with { x + b }
                    }
                }
                static String read() { new Box().x + Box.z }
                static List write() { def box = new Box(); box.y = '3'; box.log }
            }
            assert Outer.Other.read() == 'gxtruegz'
            assert Outer.Other.write() == ['sy1']
            assert Outer.Other.mapConstructor() == ['sy2']
            assert Outer.Other.viaClosure() == 'gxgz'
            assert Outer.Other.viaLambda() == 'gx'
            assert Outer.Other.viaAnonymousClass() == 'gx'
            assert Outer.Other.viaDelegate() == 'gxtrue'
            assert Outer.read() == 'gxgz'
            assert Outer.write() == ['sy3']
        '''
    }

    // GROOVY-12509: a private isX that is not a member of the receiver leaves the
    // public getX of the same class, as dynamic Groovy finds it
    @Test
    void testPrivateIsserAndPublicGetterOfSuperclass() {
        assertScript '''
            class Outer {
                static class Base {
                    private boolean isReady() { false }
                    boolean getReady() { true }
                }
                static class Sub extends Base {
                }
                static class Other {
                    static boolean test() { new Sub().ready }
                }
            }
            assert Outer.Other.test()
        '''
    }

    // GROOVY-12513: through a variable declared with a superclass that has a private
    // setter, b.p = v selects the setter as b.setP(v) does
    @Test
    void testPropertySetterOfNarrowedVariableWithPrivateSetterOfDeclaredType() {
        assertScript '''
            class Box {
                String log
                private void setP(Object o) { log = 'Box.setP(Object)' }
                static class Sub extends Box {
                    void setP(String s) { log = 'Sub.setP(String)' }
                }
                static class Other {
                    static List<String> test() {
                        Box b = new Sub()
                        b.p = 'x'
                        Box c = new Sub()
                        c.setP('x')
                        [b.log, c.log]
                    }
                }
            }
            assert Box.Other.test() == ['Sub.setP(String)', 'Sub.setP(String)']
        '''
    }

    // GROOVY-12509: dynamic Groovy also calls the accessors here, not the field
    @Test
    void testPrivateAccessorOfNestMateVersusPrivateField() {
        assertScript '''
            class Outer {
                static class Box {
                    private String w = 'field'
                    private String getW() { 'getter' }
                    private void setW(String s) { w = 'setter:' + s }
                }
                static class Other {
                    static String read() { new Box().w }
                    static String write() { def box = new Box(); box.w = 'v'; box.@w }
                }
                static String read() { new Box().w }
                static String write() { def box = new Box(); box.w = 'v'; box.@w }
            }
            assert Outer.Other.read() == 'getter'
            assert Outer.Other.write() == 'setter:v'
            assert Outer.read() == 'getter'
            assert Outer.write() == 'setter:v'
        '''
    }

    // GROOVY-12509: private members are not inherited (JLS 8.2)
    @Test
    void testPrivateAccessorOrFieldOfNestMateSuperclassViaSubclass() {
        for (expr in ['new Sub().x', 'new Sub().y = "1"', 'new Sub().f']) {
            def name = expr.substring(10, 11)
            for (sibling in [true, false]) { // one access per script, so that each one is rejected
                shouldFailWithMessages """
                    class Outer {
                        static class Box {
                            private String f = 'f'
                            private String getX() { 'gx' }
                            private void setY(String s) { }
                        }
                        static class Sub extends Box {
                        }
                        static class Other {
                            static test() { ${sibling ? expr : ''} }
                        }
                        static test() { ${sibling ? '' : expr} }
                    }
                """,
                "No such property: $name for class: Outer\$Sub"
            }
        }

        shouldFailWithMessages '''
            class Outer {
                static class Box {
                    private static String getZ() { 'gz' }
                }
                static class Sub extends Box {
                }
                static class Other {
                    static test() { Sub.z }
                }
            }
        ''',
        'No such property: z for Class or static property for class: Outer$Sub'

        shouldFailWithMessages '''
            class Outer {
                static class Box {
                    private String f = 'f'
                }
                static class Sub extends Box {
                    def test() { f }
                }
            }
        ''',
        'No such property: f for class: Outer$Sub'
    }

    // GROOVY-12511: a nested class that extends its outer class does not inherit the
    // outer class's private fields and accessors, so an unqualified name refers to the
    // enclosing instance, as in javac and dynamic Groovy; this.@name is its own field
    @Test
    void testPrivateFieldOfEnclosingClassFromNestedSubclass() {
        assertScript '''
            class Box {
                private String f = 'outer'
                private static String sf = 'static'
                private String getP() { 'p:' + f }
                class Sub extends Box {
                    Sub() { this.@f = 'own' }
                    String read() { f }
                    String viaClosure() { def c = { -> f }; c() }
                    String property() { p }
                    String statics() { sf + Box.sf }
                    String write() { f = 'w'; [this.@f, f].join(',') }
                }
                String anonymous() {
                    new Box() {
                        { this.@f = 'own' }
                        String toString() { f + ',' + this.@f }
                    }.toString()
                }
            }
            def box = new Box()
            def sub = new Box.Sub(box)
            assert sub.read() == 'outer'
            assert sub.viaClosure() == 'outer'
            assert sub.property() == 'p:outer'
            assert sub.statics() == 'staticstatic'
            assert box.anonymous() == 'outer,own'
            assert sub.write() == 'own,w'
            assert box.@f == 'w'
        '''
    }

    // GROOVY-12511: without an enclosing instance there is no private accessor to use;
    // dynamic Groovy throws MissingPropertyException. A private field of the outer
    // class is the field of this instance there (GROOVY-12533).
    @Test
    void testPrivateFieldOfSuperclassFromNestedSubclassWithoutEnclosingInstance() {
        // GROOVY-12610: dynamic dispatch reaches the private getter from a subclass nested in its class
        // and from an enum constant body
        assertScript '''
            class Shape {
                private String getP() { 'p' }
                static class Circle extends Shape {
                    def d() { p }
                }
            }
            enum E {
                A { def d() { p } }
                private String getP() { 'e' }
                def d() { null }
            }
            assert new Shape.Circle().d() == 'p'
            assert E.A.d() == 'e'
        '''

        assertScript '''
            class Shape {
                private String nm = 'shape'
                private static String sf = 'static'
                static class Circle extends Shape {
                    String d() { this.@nm + sf }
                }
            }
            enum E {
                A { String d() { sf } }
                private static String sf = 'enum'
                String d() { 'base' }
            }
            assert new Shape.Circle().d() == 'shapestatic'
            assert E.A.d() == 'enum'
        '''
    }

    // GROOVY-12511: a private static field of the superclass stays reachable through
    // the subclass, as in dynamic Groovy and like a private static method
    @Test
    void testPrivateStaticFieldOfSuperclassThroughNestedSubclass() {
        assertScript '''
            class Outer {
                private static String sf = 'static'
                static class Sub extends Outer {
                    String read() { Sub.sf + new Sub().sf }
                    static String write() { Sub.sf = 'w'; Outer.sf }
                }
                static class Other {
                    static String read() { Sub.sf }
                }
            }
            assert new Outer.Sub().read() == 'staticstatic'
            assert Outer.Other.read() == 'static'
            assert Outer.Sub.write() == 'w'
        '''
    }

    // GROOVY-12511: dynamic Groovy looks a static property that Sub lacks up on its outer
    // class, for Sub.name from any class of the nest, and otherwise only in Sub itself
    @Test
    void testPrivateStaticAccessorOfSuperclassThroughNestedSubclass() {
        assertScript '''
            class Outer {
                private static String value = 'v'
                private static String getZ() { value }
                private static void setW(String s) { value = s }
                static class Sub extends Outer {
                    static String read() { Sub.z + new Sub().z }
                    String write() { Sub.w = 'a'; new Sub().w = Outer.value + 'b'; Outer.value }
                    static class Deep {
                        static String read() { Sub.z }
                    }
                }
                static class Other {
                    static String read() { Sub.z }
                }
            }
            assert Outer.Sub.read() == 'vv'
            assert Outer.Sub.Deep.read() == 'v'
            assert Outer.Other.read() == 'v'
            assert new Outer.Sub().write() == 'ab'
            assert Outer.Other.read() == 'ab'
        '''

        for (expr in ['new Sub().z', 'new Sub().w = "x"', 'Sub.w = "x"']) {
            shouldFailWithMessages """
                class Outer {
                    private static String getZ() { 'z' }
                    private static void setW(String s) { }
                    static class Sub extends Outer {
                    }
                    static class Other {
                        static test() { $expr }
                    }
                }
            """,
            "No such property: ${expr.contains('.z') ? 'z' : 'w'} for ${expr.startsWith('new') ? '' : 'Class or static property for '}class: Outer\$Sub"
        }
    }

    /**
     * Uses a private field and a private getter through a variable declared with
     * their class, which flow typing narrows to a subclass. Run by the static
     * compilation test; @TypeChecked accesses these properties dynamically, and
     * the meta-class of a subclass offers no private member of its superclass,
     * so there each of them is rejected.
     */
    protected static final String PRIVATE_FIELD_THROUGH_DECLARED_TYPE = '''
        import java.util.function.Supplier

        class Outer {
            static class Box {
                private String f = 'f'
                private String getX() { 'x' }
            }
            static class Sub extends Box {
            }
            static class Other {
                static String read() { Box b = new Sub(); b.f + b.@f + b.x }
                static String write() { Box b = new Sub(); b.f = 'w'; b.f += '!'; b.@f }
                static String attribute() { Box b = new Sub(); b.@f = 'a'; b.@f }
                static String viaClosure() { Box b = new Sub(); def c = { -> b.f }; c() }
                static String viaLambda() { Box b = new Sub(); Supplier<String> s = () -> b.f; s.get() }
                static String narrowed(Box b) { if (b instanceof Sub) { return b.f + b.x }; null }
                static String cast() { Sub s = new Sub(); ((Box) s).@f }
            }
            static String read() { Box b = new Sub(); b.f + b.x }
        }
        def sub = new Outer.Sub()
    '''

    // GROOVY-12513, GROOVY-12610: under type checking a private member of Box is not
    // found through a variable that flow typing narrows to Sub, because dynamic dispatch
    // looks for it on the meta-class of Sub; one access per script, so that each is rejected
    @Test
    void testPrivateFieldThroughDeclaredTypeOfNarrowedVariable() {
        [
            'Box b = new Sub(); b.f'                                      : 'No such property: f for class: Outer$Sub',
            'Box b = new Sub(); b.f = "w"'                                : 'No such property: f for class: Outer$Sub',
            'Box b = new Sub(); b.f += "!"'                               : 'No such property: f for class: Outer$Sub',
            'Box b = new Sub(); b.@f'                                     : 'Cannot access field: f of class: Outer$Box',
            'Box b = new Sub(); b.@f = "a"'                               : 'Cannot access field: f of class: Outer$Box',
            'Box b = new Sub(); b.x'                                      : 'No such property: x for class: Outer$Sub',
            'Box b = new Sub(); def c = { -> b.f }; c()'                  : 'No such property: f for class: Outer$Sub',
            'Box b = new Sub(); def c = { -> b.@f }; c()'                 : 'Cannot access field: f of class: Outer$Box',
            'Box b = new Sub(); Supplier<String> s = () -> b.f; s.get()'  : 'No such property: f for class: Outer$Sub',
            'if (p instanceof Sub) { p.f }'                               : 'No such property: f for class: Outer$Sub',
            'if (p instanceof Sub) { p.@f }'                              : 'Cannot access field: f of class: Outer$Box',
            'if (p instanceof Sub) { p.x }'                               : 'No such property: x for class: Outer$Sub',
        ].each { code, message ->
            for (sibling in [true, false]) {
                shouldFailWithMessages """
                    import java.util.function.Supplier

                    class Outer {
                        static class Box {
                            private String f = 'f'
                            private String getX() { 'x' }
                        }
                        static class Sub extends Box {
                        }
                        static class Other {
                            static test(Box p) { ${sibling ? code : ''} }
                        }
                        static test(Box p) { ${sibling ? '' : code} }
                    }
                """, message
            }
        }

        // a variable that flow typing does not narrow is taken at its declared type
        assertScript '''
            class Outer {
                static class Box {
                    private String f = 'f'
                    private String getX() { 'x' }
                }
                static class Sub extends Box {
                }
                static class Other {
                    static String read(Box b) { b.f + b.@f + b.x }
                }
                static String read(Box b) { b.f + b.@f + b.x }
            }
            assert Outer.Other.read(new Outer.Box()) == 'ffx'
            assert Outer.read(new Outer.Box()) == 'ffx'
        '''
    }

    /**
     * Assigns a property through a variable declared as Box, which flow typing
     * narrows to Sub, where Box has a private setter, in the place of {@code code}.
     */
    protected static String privateSetterOfNarrowedVariable(String code) {
        """
            class Outer {
                static class Box {
                    String log = ''
                    private String getY() { 'y' }
                    private void setY(String s) { log += s }
                    private void setZ(String s) { log += 'z' + s }
                }
                static class Sub extends Box {
                }
                static class Other {
                    static String test() { Box b = new Sub(); $code; b.log }
                }
            }
        """
    }

    // GROOVY-12513: under type checking the setter is looked up on the meta-class of Sub
    @Test
    void testPrivateSetterThroughDeclaredTypeOfNarrowedVariable() {
        ['b.y = "p"': 'y', 'b.y += "e"': 'y', 'b.z = "z"': 'z'].each { code, name ->
            shouldFailWithMessages privateSetterOfNarrowedVariable(code), "No such property: $name for class: Outer\$Sub"
        }
    }

    // GROOVY-12513: a private field of a class of another nest is not reached through
    // a variable declared with that class, as through one of the subclass type
    @Test
    void testPrivateFieldOfOtherNestThroughDeclaredTypeOfNarrowedVariable() {
        for (code in ['Base b = new Base.Sub(); b.@f', 'Base b = new Base.Sub(); b.@f = "w"']) {
            shouldFailWithMessages """
                class Base {
                    private String f = 'f'
                    static class Sub extends Base {
                    }
                }
                class Other {
                    static test() { $code }
                }
            """,
            'Cannot access field: f of class: Base'
        }
    }

    // GROOVY-12513: a private field is not inherited, so a receiver whose type is
    // only the subclass still has no such property
    @Test
    void testPrivateFieldThroughSubclassTypedReceiver() {
        for (code in ['def b = new Sub(); b.f', 'new Sub().f', 'Object o = new Sub(); if (o instanceof Sub) o.f']) {
            shouldFailWithMessages """
                class Outer {
                    static class Box {
                        private String f = 'f'
                    }
                    static class Sub extends Box {
                    }
                    static test() { $code }
                }
            """,
            'No such property: f for class: Outer$Sub'
        }
    }

    // GROOVY-12523: a private field is not inherited, and the meta-class of a subclass
    // offers no private field of its superclass, so "sub.@f" is rejected, as javac does
    @Test
    void testPrivateFieldOfSuperclassThroughSubclassTypedReceiverViaAttribute() {
        for (code in [
            'class Outer { private String f; static class Sub extends Outer { }; static class Other { static t(Sub sub) { sub.@f } } }',
            'class Outer { private String f; static class Sub extends Outer { }; static class Other { static t(Sub sub) { sub.@f = "w" } } }',
        ]) {
            shouldFailWithMessages code, 'Cannot access field: f of class: Outer'
        }

        // GROOVY-12610: dynamic dispatch reaches the field from a subclass nested in its class,
        // on a receiver of that subclass
        assertScript '''
            class Outer {
                private String f = 'x'
                static class Sub extends Outer {
                    def t1(Sub sub) { sub.@f }
                    def t2(Sub sub) { def c = { -> sub.@f }; c() }
                    def t3(Sub sub) { java.util.function.Supplier<String> s = () -> sub.@f; s.get() }
                    def t4() { new Sub().@f }
                    def t5() { def d = new Sub(); d.@f }
                    def t6(Object o) { if (o instanceof Sub) o.@f }
                    def t7(Sub sub) { sub.with { it.@f } }
                    def t8(Sub2 s) { s.@f }
                    def t9() { Sub.this.@f }
                    def t10() { Sub.this.@f = 'v'; def c = { -> Sub.this.@f }; c() }
                    def t11(Sub sub) { sub.@f = 'w'; sub.@f }
                    def t12(Sub sub) { sub.@f += '!'; sub.@f }
                }
                static class Sub2 extends Sub { }
            }
            def sub = new Outer.Sub()
            assert [sub.t1(sub), sub.t2(sub), sub.t3(sub), sub.t4(), sub.t5(), sub.t6(sub), sub.t7(sub), sub.t8(new Outer.Sub2()), sub.t9()] == ['x'] * 9
            assert [sub.t10(), sub.t11(sub), sub.t12(sub)] == ['v', 'w', 'w!']
        '''

        // an attribute is never one of an enclosing instance, so an inner subclass reaches the field too;
        // GROOVY-12514: Sub.this is a receiver of type Sub, not "this"
        assertScript '''
            class Outer {
                private String f
                Outer(String f) { this.f = f }
                class Sub extends Outer {
                    Sub(String f) { super(f) }
                    def t1(Sub sub) { sub.@f }
                    def t2() { Sub.this.@f }
                }
                List test() {
                    def sub = new Sub('sub'), other = new Sub('other')
                    [sub.t1(other), sub.t2()]
                }
            }
            assert new Outer('outer').test() == ['other', 'sub']
        '''
    }

    // GROOVY-12523: "this.@f" and "super.@f" use the field directly, as dynamic Groovy
    // does, and so does the declaring class itself
    @Test
    void testPrivateFieldOfSuperclassViaThisOrSuperAttribute() {
        assertScript '''
            class Outer {
                private String f = 'outer'
                String read(Sub sub) { sub.@f }
                String write(Sub sub) { sub.@f = 'w'; sub.@f }
                static class Sub extends Outer {
                    String own() { this.@f = 'own'; this.@f }
                    String viaSuper() { super.@f }
                }
                static class Sub2 extends Sub {
                    String viaSuper2() { super.@f = 's2'; super.@f }
                }
            }
            enum E {
                A { String d() { this.@g } }
                private String g = 'g'
                abstract String d()
            }
            def sub = new Outer.Sub()
            assert new Outer().read(sub) == 'outer'
            assert new Outer().write(sub) == 'w'
            assert sub.own() == 'own'
            assert sub.viaSuper() == 'own'
            assert new Outer.Sub2().viaSuper2() == 's2'
            assert E.A.d() == 'g'
        '''
    }

    // GROOVY-12314: package-private and protected fields that Java access rules
    // reject are not admitted via property syntax either; resolution falls
    // through to accessors, extensions and map/list handling. When nothing else
    // resolves the property, a field declared by the receiver's own class is
    // reported as an access violation (as javac does), while an inaccessible
    // inherited field is not a member of the subclass (JLS 8.2) and stays missing
    @Test
    void testNonPublicForeignFieldViaPropertySyntax() {
        shouldFailWithMessages '''
            def m(ArrayList list) { list.modCount }   // protected, inherited from java.util.AbstractList
        ''',
        'No such property: modCount for class: java.util.ArrayList'

        shouldFailWithMessages '''
            def m(ArrayList list) { list.elementData } // package-private, declared by java.util.ArrayList
        ''',
        'Cannot access field: elementData of class: java.util.ArrayList from class: '

        shouldFailWithMessages '''
            def m(ArrayList list) { list.modCount = 1 }
        ''',
        'No such property: modCount for class: java.util.ArrayList'

        shouldFailWithMessages '''
            def m(ArrayList list) { list.elementData = null }
        ''',
        'Cannot access field: elementData of class: java.util.ArrayList from class: '
    }

    // GROOVY-12314: "size" and "length" are methods, not properties, of collections
    @Test
    void testCollectionSizeIsNotAProperty() {
        shouldFailWithMessages '''
            List list = [1, 2]
            list.size
        ''',
        'No such property: size for class: java.util.ArrayList'

        shouldFailWithMessages '''
            List list = [1, 2]
            list.length
        ''',
        'No such property: length for class: java.util.ArrayList'
    }

    // GROOVY-12314: a public field named "size" or "length" on a Java collection
    // type is honoured; it is not rewritten to Collection#size()
    @Test
    void testPublicSizeOrLengthFieldOfCollectionType() {
        assertScript '''
            def j = new bugs.Groovy12314Support()
            j.add(1)
            assert j.size == 42
            assert j.length == 99
        '''
        assertScript '''
            class SizedGroovy extends ArrayList<Object> {
                public int size = 42
            }
            def g = new SizedGroovy()
            g.add(1)
            assert g.size == 42
        '''
    }

    // GROOVY-12314: Java access rules still admit these
    @Test
    void testAccessibleNonPublicFieldViaPropertySyntax() {
        assertScript '''
            class A { protected int x = 1 }
            class B extends A { def m() { x + this.x } }
            assert new B().m() == 2
        '''
        assertScript '''
            class A { protected int x = 1 }
            class B { def m(A a) { a.x } } // same package
            assert new B().m(new A()) == 1
        '''
        assertScript '''
            class A { @groovy.transform.PackageScope int x = 1 }
            class B { def m(A a) { a.x } } // same package
            assert new B().m(new A()) == 1
        '''
    }

    // GROOVY-5737
    @Test
    void testGeneratedFieldAccessInClosure() {
        assertScript '''
            @groovy.util.logging.Log
            class GreetingActor {
                def receive = {
                    log.info "test"
                }
            }
            new GreetingActor()
        '''
    }

    // GROOVY-6277
    @Test
    void testPublicFieldVersusPrivateGetter() {
        assertScript '''
            class C {
                private String getWho() { 'C' }
            }
            class D extends C {
                public String who = 'D'
            }
            String result = new D().who
            assert result == 'D'
        '''
    }

    // GROOVY-9973
    @Test
    void testPrivateFieldVersusPublicGetter() {
        assertScript '''
            class C {
                private int f
                int getP() { f }
                Integer m() { 123456 - p }
                Integer m(int i) { i - p }
            }
            def c = new C()
            assert c.m() == 123456 // BUG! exception in phase 'class generation' ...
            assert c.m(123) == 123 // ClassCastException: class org.codehaus.groovy.ast.Parameter cannot be cast to ...
        '''
    }

    // GROOVY-11381
    @Test
    void testPrivateFieldVersusPublicGetterOnInterface() {
        assertScript '''
            interface I {
                default int getP() { 42 }
            }
            class C implements I {
                private String p
            }
            def c = new C()
            assert c.p == 42
            Number c_p = c.p // Cannot assign value of type String to variable of type Number
        '''
    }

    @Test
    void testPrivateFieldVersusPublicSetterOnInterface() {
        assertScript '''
            interface I {
                Object[] set = new Object[1]
                default void setP(int p) { set[0] = true }
            }
            class C implements I {
                private String p
            }
            class D extends C {
            }
            def d = new D()
            d.p = 42
            assert I.set[0]
        '''
        shouldFailWithMessages '''
            interface I {
                default void setP(int p) { }
            }
            class C implements I {
                private String p
            }
            def c = new C()
            c.p = 'xxx'
        ''',
        'Cannot assign value of type java.lang.String to variable of type int'
    }

    @Test
    void testProtectedAccessorFromSamePackage() {
        assertScript '''
            class C {
                protected String getWho() { 'C' }
            }
            class D {
                def m(C c) {
                    def x = c.who
                    x.toLowerCase()
                }
            }
            String result = new D().m(new C())
            assert result == 'c'
        '''
    }

    // GROOVY-6610, GROOVY-11483
    @Test
    void testUnqualifiedStaticFieldAccessBeforeThis() {
        for (mode in ['public', 'protected', '@PackageScope', 'private']) {
            assertScript """
                class Outer {
                    static class Inner {
                        public final String value
                        Inner(String string) {
                            value = string
                        }
                        Inner() {
                            this(VALUE.toString())
                        }
                    }
                    $mode static Integer VALUE = 42
                    static main(args) {
                        assert new Inner().value == '42'
                    }
                }
            """
        }
    }

    // GROOVY-7890
    @Test
    void testNonStaticPropertyAndStaticMethodClosure() {
        shouldFailWithMessages '''
            class C {
                List<String> replace
                static String m(String s) {
                    s.collectReplacements {
                        (it in replace) ? 'o' : null
                    }
                }
            }
        ''',
        'The variable [replace] is undeclared'

        assertScript '''
            class C {
              List<String> replace
              String m(String s) {
                s.collectReplacements {
                  (it in replace) ? 'o' : null
                }
              }
            }
            String result = new C(replace:['a','b','c']).m('foobar')
            assert result == 'foooor'
        '''
    }

    // GROOVY-5872
    @Test
    void testAssignNullToFieldWithGenericsShouldNotThrowError() {
        assertScript '''
            class C {
                List<String> list = null // should not throw an error
            }
            new C()
        '''
    }

    @Test
    void testSetterInWith() {
        assertScript '''
            class C {
                private int y
                void setFoo(int x) { y = x }
                int value() { y }
            }
            def c = new C()
            c.with {
                setFoo(5)
            }
            assert c.value() == 5
        '''
    }

    @Test
    void testSetterInWithUsingPropertyNotation() {
        assertScript '''
            class C {
                private int y
                void setFoo(int x) { y = x }
                int value() { y }
            }
            def c = new C()
            c.with {
                foo = 5
            }
            assert c.value() == 5
        '''
    }

    @Test
    void testSetterInWithUsingPropertyNotationAndClosureSharedVariable() {
        assertScript '''
            class C {
                private int y
                void setFoo(int x) { y = x }
                int value() { y }
            }
            def c = new C()
            def csv = 0
            c.with {
                foo = 5
                csv = 10
            }
            assert c.value() == 5
            assert csv == 10
        '''
    }

    // GROOVY-9653
    @Test
    void testSetterInWithUsingPropertyNotation_DelegateAndOwnerHaveSetter() {
        assertScript '''
            class C {
                final result = new D().with {
                    something = 'value' // ClassCastException: D cannot be cast to C
                    return object
                }
                void setSomething(value) { }
            }

            class D {
                void setSomething(value) { }
                Object getObject() { 'works' }
            }

            assert new C().result == 'works'
        '''
    }

    // GROOVY-6230
    @Test
    void testAttributeWithGetterOfDifferentType() {
        assertScript '''import java.awt.Dimension
            def d = new Dimension(800,600)

            @ASTTest(phase=INSTRUCTION_SELECTION,value={
                def rit = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert rit == int_TYPE
            })
            int width = d.@width
            assert width == 800
            assert (d.@width).getClass() == Integer
        '''
    }

    // GROOVY-6489
    @Test
    void testShouldNotThrowUnmatchedGenericsError() {
        assertScript '''
            public class Foo {
                private List<String> names;
                public List<String> getNames() {
                    return names;
                }
                public void setNames(List<String> names) {
                    this.names = names;
                }
            }
            class FooWorker {
                public void doSomething() {
                    new Foo().with {
                        names = new ArrayList()
                    }
                }
            }
            new FooWorker().doSomething()
        '''
    }

    @Test
    void testShouldFailWithIncompatibleGenericTypes() {
        shouldFailWithMessages '''
            public class Foo {
                private List<String> names;

                public List<String> getNames() {
                    return names;
                }

                public void setNames(List<String> names) {
                    this.names = names;
                }
            }

            class FooWorker {
                public void doSomething() {
                    new Foo().with {
                        names = new ArrayList<Integer>()
                    }
                }
            }

            new FooWorker().doSomething()
        ''',
        'Incompatible generic argument types. Cannot assign java.util.ArrayList<java.lang.Integer> to: java.util.List<java.lang.String>'
    }

    @Test
    void testAICAsStaticProperty() {
        assertScript '''
            class Foo {
                static x = new Object() {}
            }
            assert Foo.x instanceof Object
        '''
    }

    @Test
    void testPropertyWithMultipleSetters() {
        assertScript '''
            import org.codehaus.groovy.ast.expr.*
            import org.codehaus.groovy.ast.stmt.*

            class C {
                private field
                void setX(Integer a) {field=a}
                void setX(String b) {field=b}
                def getX(){field}
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                lookup('test1').each { stmt ->
                    def exp = stmt.expression
                    assert exp instanceof BinaryExpression
                    def left = exp.leftExpression
                    def md = left.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                    assert md
                    assert md.name == 'setX'
                    assert md.parameters[0].originType == Integer_TYPE
                }
                lookup('test2').each { stmt ->
                    def exp = stmt.expression
                    assert exp instanceof BinaryExpression
                    def left = exp.leftExpression
                    def md = left.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                    assert md
                    assert md.name == 'setX'
                    assert md.parameters[0].originType == STRING_TYPE
                }
            })
            void test() {
                def c = new C()
                test1:
                c.x = 1
                assert c.x==1
                test2:
                c.x = "3"
                assert c.x == "3"
            }
            test()
        '''
    }

    // GROOVY-9893
    @Test
    void testPropertyWithMultipleSetters2() {
        assertScript '''
            abstract class A { String which
                void setX(String s) { which = 'String' }
            }
            class C extends A {
                void setX(boolean b) { which = 'boolean' }
            }

            def c = new C()
            c.x = 'value'
            assert c.which == 'String'
        '''
    }

    // GROOVY-9893
    @Test
    void testPropertyWithMultipleSetters3() {
        assertScript '''
            interface I {
                void setX(String s)
            }
            abstract class A implements I { String which
                void setX(boolean b) { which = 'boolean' }
            }
            A a = new A() {
                void setX(String s) { which = 'String' }
            }
            a.x = 'value'
            assert a.which == 'String'
        '''
    }

    // GROOVY-9893
    @Test
    void testPropertyWithMultipleSetters4() {
        assertScript '''
            trait T { String which
                void setX(String s) { which = 'String' }
            }
            class C implements T {
                void setX(boolean b) { which = 'boolean' }
            }

            def c = new C()
            c.x = 'value'
            assert c.which == 'String'
        '''
    }

    @Test
    void testPropertyAssignmentAsExpression() {
        assertScript '''
            class C {
                int x = 2
            }
            def c = new C()
            def x = c.x = 3
            assert x == 3
        '''
    }

    @Test
    void testPropertyAssignmentInSubClassAndMultiSetter() {
        10.times {
            assertScript '''
                class C {
                    int which
                    C() {
                        contentView = 42L
                        assert which == 2
                    }
                    void setContentView(Date value) { which = 1 }
                    void setContentView(Long value) { which = 2 }
                }
                class D extends C {
                    void m() {
                        contentView = 42L
                        assert which == 2
                        contentView = new Date()
                        assert which == 1
                    }
                }
                new D().m()
            '''
        }
    }

    @Test
    void testPropertyAssignmentInSubClassAndMultiSetterThroughDelegation() {
        10.times {
            assertScript '''
                class C {
                    int which
                    void setContentView(Date value) { which = 1 }
                    void setContentView(Long value) { which = 2 }
                }
                class D extends C {
                }
                new D().with {
                    contentView = 42L
                    assert which == 2
                    contentView = new Date()
                    assert which == 1
                }
            '''
        }
    }

    @Test
    void testShouldAcceptPropertyAssignmentEvenIfSetterOnlyBecauseOfSpecialType() {
        assertScript '''
            class BooleanSetterOnly {
                void setFlag(boolean b) {}
            }
            def b = new BooleanSetterOnly()
            b.flag = 'foo'
        '''
        assertScript '''
            class StringSetterOnly {
                void setFlag(String b) {}
            }
            def b = new StringSetterOnly()
            b.flag = false
        '''
        assertScript '''
            class ClassSetterOnly {
                void setFlag(Class b) {}
            }
            def b = new ClassSetterOnly()
            b.flag = 'java.lang.String'
        '''
    }

    // GROOVY-6590
    @Test
    void testShouldFindStaticPropertyOnPrimitiveType() {
        assertScript '''
            int i=1
            i.MAX_VALUE
        '''
        assertScript '''
            def i="d"
            i=1
            i.MAX_VALUE
        '''
    }

    // GROOVY-9855
    @Test
    void testShouldInlineStringConcatInTypeAnnotation() {
        assertScript '''
            @SuppressWarnings(C.PREFIX + 'checked') // not 'un'.plus('checked')
            class C {
                public static final String PREFIX = 'un'
            }
            new C()
        '''
    }

    @Test
    void testImplicitPropertyOfDelegateShouldNotPreferField() {
        assertScript '''
            Calendar.instance.with {
                Date d1 = time // Date getTime() vs. long time
            }
        '''
    }

    @Test
    void testPropertyStyleSetterArgShouldBeCheckedAgainstParamType() {
        shouldFailWithMessages '''
            class Foo {
                Bar bar;

                void setBar(int x) {
                    this.bar = new Bar(x: x)
                }
            }

            class Bar {
                int x
            }

            Foo foo = new Foo()
            foo.bar = new Bar()
        ''',
        'Cannot assign value of type Bar to variable of type int'

        assertScript '''
            class Foo {
                Bar bar;

                void setBar(int x) {
                    this.bar = new Bar(x: x)
                }
            }

            class Bar {
                int x
            }

            Foo foo = new Foo()
            foo.bar = 1
            assert foo.bar.x == 1
        '''
    }

    @Test
    void testPropertyStyleGetterUsageShouldBeCheckedAgainstReturnType() {
        shouldFailWithMessages '''
            class Foo {
                Bar bar;

                int getBar() {
                    bar.x
                }
            }

            class Bar {
                int x
            }

            Foo foo = new Foo(bar: new Bar(x: 1))
            Bar bar = foo.bar
        ''',
        'Cannot assign value of type int to variable of type Bar'

        assertScript '''
            class Foo {
                Bar bar;

                int getBar() {
                    bar.x
                }
            }

            class Bar {
                int x
            }

            Foo foo = new Foo(bar: new Bar(x: 1))
            int x = foo.bar
            assert x == 1
        '''
    }

    // GROOVY-12229
    @Test
    void testGeneratedSetterCallWithGString() {
        assertScript '''
            class C {
                String p
            }
            def c = new C()
            c.setP("v${1}")
            assert c.p.class === String
            assert c.p == 'v1'
        '''
    }

    // GROOVY-12229
    @Test
    void testGeneratedSetterCallWithIncompatibleArgument() {
        shouldFailWithMessages '''
            class C {
                String p
            }
            new C().setP(new Object())
        ''',
        'Cannot find matching method C#setP(java.lang.Object)'
    }

    // GROOVY-12304
    @Test
    void testDynamicPropertyName() {
        for (expr in ['[a: 1]."a${\'\'}"', 'map."$key"', 'map?."$key"', '[map]*."$key"', 'date."$key"', 'this."$key"']) {
            shouldFailWithMessages """
                Map map = [a: 1]
                Date date = new Date()
                String key = 'a'
                $expr
            """,
            'Cannot resolve dynamic property name at compile time; consider using subscript notation, e.g. receiver[name], instead'
        }

        for (expr in ['map."$key" = 2', 'date."$key" = 0L']) {
            shouldFailWithMessages """
                Map map = [a: 1]
                Date date = new Date()
                String key = 'a'
                $expr
            """,
            'Cannot resolve dynamic property name at compile time; consider using subscript notation, e.g. receiver[name], instead'
        }
    }

    // GROOVY-12304
    @Test
    void testDynamicAttributeName() {
        shouldFailWithMessages '''
            class C { int x }
            String key = 'x'
            new C().@"$key"
        ''',
        'Cannot resolve dynamic attribute name at compile time'
    }

    // GROOVY-12304
    @Test
    void testDynamicPropertyNameViaSubscript() {
        assertScript '''
            Map map = [a: 1]
            Date date = new Date(0)
            String key = 'a'
            assert map[key] == 1
            map[key] = 2
            assert map == [a: 2]
            key = 'time'
            date[key] = 5L
            assert date[key] == 5L
        '''
    }

    //--------------------------------------------------------------------------

    static interface InterfaceWithField {
        String boo = "I don't fancy fields in interfaces"
    }

    static class MapType extends HashMap<String,Number> {
        def foo = 1
        protected bar = 2
        @PackageScope baz = 3
        protected void setBar(bar) {}
        @PackageScope void setBaz(baz) {}
    }

    static class BaseClass {
        int x
    }

    static class BaseClass2 extends BaseClass {
    }

    @PackageScope static class PackagePrivate {
        public static Number getAnswer() { 42 }
        public static final String CONST = 'XX'
        public static String VALUE
    }

    static class Public extends PackagePrivate {
    }

    // GROOVY-12479
    @Test
    void testStaticMemberThroughExpressionEvaluatesReceiver() {
        assertScript '''
            class K {
                static final String CONST = 'c'
                public static String sf = 'f'
                static String sp = 'p'
            }
            K newK(List log) { log << 'newK'; new K() }
            Class<Integer> pick(List log) { log << 'pick'; Integer }

            List log = []
            assert pick(log).MAX_VALUE == Integer.MAX_VALUE
            assert pick(log).simpleName == 'Integer'
            assert newK(log).CONST == 'c'
            assert newK(log).sf == 'f'
            newK(log).sf = 'g'
            assert K.sf == 'g'
            newK(log).sp = 'q'
            assert K.sp == 'q'
            assert log == ['pick', 'pick', 'newK', 'newK', 'newK', 'newK']
        '''
    }
}
