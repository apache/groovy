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

import groovy.test.NotYetImplemented
import org.codehaus.groovy.ast.ClassHelper
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.GenericsType
import org.codehaus.groovy.ast.tools.GenericsUtils
import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport
import org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

import java.util.stream.Stream

import static org.junit.jupiter.api.Assertions.assertThrows

/**
 * Unit tests for static type checking : generics.
 */
class GenericsSTCTest extends StaticTypeCheckingTestCase {

    @Test
    void testDeclaration1() {
        assertScript '''
            List test = new LinkedList<String>()
        '''
    }

    @Test
    void testDeclaration2() {
        assertScript '''
            Map<String,Integer> obj = new HashMap<String,Integer>()
        '''
    }

    @Test
    void testDeclaration3() {
        shouldFailWithMessages '''
            Map<String,String> obj = new HashMap<String,Integer>()
        ''',
            'Incompatible generic argument types. Cannot assign java.util.HashMap<java.lang.String, java.lang.Integer> to: java.util.Map<java.lang.String, java.lang.String>'
    }

    @Test
    void testDeclaration4() {
        // no generics checked after first wildcard
        shouldFailWithMessages '''
            Map<? extends CharSequence,String> obj = new HashMap<String,Integer>()
        ''',
            'Incompatible generic argument types. Cannot assign java.util.HashMap<java.lang.String, java.lang.Integer> to: java.util.Map<? extends java.lang.CharSequence, java.lang.String>'
    }

    @Test
    void testAddOnList1() {
        assertScript '''
            List<String> list = []
            list.add('string')
        '''

        assertScript '''
            List<Number> list = []
            list.add(1)
        '''
    }

    @Test
    void testAddOnList2() {
        assertScript '''
            List<String> list = new LinkedList<>()
            list.add('string')
        '''
    }

    @Test
    void testAddOnList3() {
        shouldFailWithMessages '''
            List<String> list = []
            list.add(1)
        ''',
            'Cannot call java.util.ArrayList#add(java.lang.String) with arguments [int]'
    }

    // GROOVY-9074
    @Test
    void testAddOnList4() {
        shouldFailWithMessages '''
            List<?> list = []
            list.add(1)
        ''',
            'Cannot call java.util.ArrayList#add(capture-of ?) with arguments [int]'

        shouldFailWithMessages '''
            List<? extends Number> list = []
            list.add(1)
        ''',
            'Cannot call java.util.ArrayList#add(capture-of ? extends java.lang.Number) with arguments [int]'
    }

    @Test
    void testAddOnListUsingLeftShift1() {
        assertScript '''
            List<String> list = []
            list << 'string'
        '''

        assertScript '''
            List<Integer> list = []
            list << 1
        '''
    }

    @Test
    void testAddOnListUsingLeftShift2() {
        shouldFailWithMessages '''
            List<String> list = []
            list << 1
        ''',
            'Cannot call <T> org.codehaus.groovy.runtime.DefaultGroovyMethods#leftShift(java.util.List<T>, T) with arguments [java.util.ArrayList<java.lang.String>, int]'
    }

    @Test
    void testAddOnListUsingLeftShift3() {
        shouldFailWithMessages '''
            List<? extends Number> list = []
            list << 1
        ''',
            'Cannot call <T> org.codehaus.groovy.runtime.DefaultGroovyMethods#leftShift(java.util.List<T>, T) with arguments [java.util.ArrayList<? extends java.lang.Number>, int]'
    }

    @Test
    void testAddOnListWithDiamondUsingLeftShift() {
        assertScript '''
            List<String> list = new LinkedList<>()
            list << 'Hello'
        '''
    }

    @Test
    void testAddOnListWithParameterizedTypeLeftShift() {
        assertScript '''
            class Trie<T> {}
            List<Trie<String>> list = []
            list << new Trie<String>()
        '''
    }

    @Test
    void testListInferenceWithNullElems() {
        assertScript '''
            List<String> strings = ['a', null]
            assert strings == ['a',null]
        '''
    }

    @Test
    void testListInferenceWithAllNullElems() {
        assertScript '''
            List<String> strings = [null, null]
            assert strings == [null,null]
        '''
    }

    @Test
    void testAddOnListWithDiamondAndWrongType() {
        shouldFailWithMessages '''
            List<Integer> list = new LinkedList<>()
            list.add 'Hello'
        ''',
            'Cannot call java.util.LinkedList#add(java.lang.Integer) with arguments [java.lang.String]'
    }

    @Test
    void testAddOnListWithDiamondAndWrongTypeUsingLeftShift() {
        shouldFailWithMessages '''
            List<Integer> list = new LinkedList<>()
            list << 'Hello'
        ''',
            'Cannot call <T> org.codehaus.groovy.runtime.DefaultGroovyMethods#leftShift(java.util.List<T>, T) with arguments [java.util.LinkedList<java.lang.Integer>, java.lang.String]'
    }

    @Test
    void testAddOnListWithDiamondAndNullUsingLeftShift() {
        assertScript '''
            List<Integer> list = new LinkedList<>()
            list << null
        '''
    }

    @Test
    void testCompareToOnPrimitive() {
        assertScript '''
            int a = 1
            assert (a < 2)
            assert !(a < 1)
            assert (a <= 1)
        '''
        // GROOVY-11383
        shouldFailWithMessages '''
            int a = 42
            def b = (a < new Object())
        ''',
            'Cannot call java.lang.Integer#compareTo(java.lang.Integer) with arguments [java.lang.Object]'
    }

    @Test
    void testReturnTypeInference1() {
        assertScript '''
            class Foo<U> {
                U method() { }
            }
            Foo<Integer> foo = new Foo<Integer>()
            Integer result = foo.method()
        '''
    }

    @Test
    void testReturnTypeInference2() {
        assertScript '''
        Object m() {
          def s = '1234'
          println 'Hello'
        }
        '''
    }

    @Test
    void testReturnTypeInferenceWithMethodGenerics1() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.Long>'
            })
            def list = Arrays.asList(new Long[]{1L,0L})
            assert list.size() == 2
            assert list.get(0) == 1
            assert list.get(1) == 0
        '''

        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.Long>'
            })
            def list = Arrays.asList(1L,0L)
            assert list.size() == 2
            assert list.get(0) == 1
            assert list.get(1) == 0
        '''

        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.Long>'
            })
            def list = Arrays.asList(0L)
            assert list.size() == 1
            assert list.get(0) == 0
        '''

        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.Object>'
            })
            def list = Arrays.asList()
            assert list.size() == 0
        '''

        // GROOVY-11616:
        assertScript '''
            class A {}
            class B extends A {}
            class C extends B {}
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<A>'
            })
            def list = Arrays.asList(new A(), new B(), new C())
            assert list.size() == 3
        '''

        // GROOVY-11664:
        assertScript '''
            class A {}
            class B extends A {}
            class C extends B {}
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.Class<? extends A>>'
            })
            def list = Arrays.asList(A.class, B.class, C.class)
            assert list.size() == 3
        '''
    }

    // GROOVY-10062
    @Test
    void testReturnTypeInferenceWithMethodGenerics2() {
        assertScript '''
            def <T> T m(T t, ... zeroOrMore) {
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == Integer_TYPE
            })
            def obj = m(42)
        '''
    }

    @Test
    void testReturnTypeInferenceWithMethodGenerics3() {
        assertScript '''
            Number number = Optional.of(42).get()
            assert number.intValue() == 42
        '''
    }

    // GROOVY-9796
    @Test
    void testReturnTypeInferenceWithMethodGenerics4() {
        shouldFailWithMessages '''
            Number number = Optional.of(42).orElse(Double.NaN)
            assert number.intValue() == 42
        ''',
            'Cannot call java.util.Optional#orElse(java.lang.Integer) with arguments [double]'
    }

    @Test
    void testReturnTypeInferenceWithMethodGenerics5() {
        assertScript '''
            Number number = Optional.of((Number) 42).orElse(Double.NaN)
            assert number.intValue() == 42
        '''
    }

    // GROOVY-9796
    @Test
    void testReturnTypeInferenceWithMethodGenerics6() {
        shouldFailWithMessages '''
            Number number = Optional.ofNullable((Integer) null).orElse(42d)
            assert number.intValue() == 42
        ''',
            'Cannot call java.util.Optional#orElse(java.lang.Integer) with arguments [double]'
    }

    @Test
    void testReturnTypeInferenceWithMethodGenerics7() {
        assertScript '''
            Number number = Optional.<Number>ofNullable((Integer) null).orElse(42d)
            assert number.intValue() == 42
        '''
    }

    // GROOVY-9033
    @Test
    void testReturnTypeInferenceWithMethodGenerics8() {
        shouldFailWithMessages '''
            List<String> test() {
              def x = [].each { }
              x.add(new Object())
              return x // List<E>
            }
        ''',
            'Incompatible generic argument types.'
        // Cannot assign java.util.ArrayList<java.lang.Object> to: java.util.List<java.lang.String>

        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.genericsTypes[0].toString() == 'java.lang.String'
                assert type.genericsTypes[1].toString() == 'java.util.ArrayList<java.lang.Object>' // not <E>
            })
            def map = [ key: [] ]
        '''
    }

    // GROOVY-10049, GROOVY-10053
    @Test
    void testReturnTypeInferenceWithMethodGenerics9() {
        assertScript '''
            def <X> Set<X> f(Class<X> x) {
                Collections.singleton(x.newInstance(42))
            }
            def <T extends Number> List<T> g(Class<T> t) {
                f(t).stream().filter(n -> n.intValue() > 0).toList()
            }

            def result = g(Integer)
            assert result == [ 42 ]
        '''

        for (cast in ['t::cast', 'n -> t.cast(n)', 'n -> (N) n', '{ n -> (N) n }']) {
            assertScript """
                Set<Number> f() {
                    Collections.<Number>singleton(42)
                }
                def <N extends Number> Set<N> g(Class<N> t) {
                    Set<N> result = new HashSet<>()
                    f().stream().filter(t::isInstance)
                        .map($cast).forEach(n -> result.add(n))
                    return result
                }

                def result = g(Integer)
                assert result == [42] as Set
            """
        }

        assertScript '''
            def <T> String test(Iterable<T> iterable) {
                Iterator<T> it = iterable.iterator()
                if (it.hasNext()) {
                    List<String[]> table = []
                    it.forEachRemaining(r -> {
                        if (r instanceof List) {
                            String[] cells = ((List) r).stream().map(c -> c?.toString())
                            table.add(cells)
                        }
                    })
                    return table
                }
            }

            String result = test([ ['x'], ['y'], [null] ])
            assert result == '[[x], [y], [null]]'
        '''
    }

    // GROOVY-10051
    @Test
    void testReturnTypeInferenceWithMethodGenerics10() {
        assertScript '''
            interface Handle {
                Result getResult()
            }
            class HandleContainer<H extends Handle> {
                H handle
            }
            abstract class State<H extends Handle> {
                // Why not return HandleContainer<H>? I can't really say.
                def <T extends Handle> HandleContainer<T> getHandleContainer(key) {
                }
            }
            class Result {
                int itemCount
                String[] items
            }

            List<String> getStrings(State state, List keys) {
                keys.collectMany { key ->
                    List<String> strings = Collections.emptyList()
                    def container = state.getHandleContainer(key) // returns HandleContainer<Object> not HandleContainer<SearchHandle>
                    if (container != null) {
                        def result = container.handle.result
                        if (result != null && result.itemCount > 0) {
                            strings = Arrays.asList(result.items)
                        }
                    }
                    strings
                }
            }

            assert getStrings(null,[]).isEmpty()
        '''
    }

    // GROOVY-10978
    @Test
    void testReturnTypeInferenceWithMethodGenerics1x() {
        assertScript '''
            interface Handle {
                int getCount()
            }
            class HandleContainer<H extends Handle> {
                H handle
            }
            interface Input {
                HandleContainer<? extends Handle> getResult(key)
            }
            interface State {
                def <X extends Handle> HandleContainer<X> getResult(key)
            }

            void test(Input input, State state) {
                def container = state.getResult('k') ?: input.getResult('k')
                Handle handle = container.handle
                Integer count = handle.count
                assert count == 1
            }

            Handle h = {->1}
            def c = new HandleContainer(handle: h)
            test({k->c} as Input, {k->c} as State)
        '''
    }

    // GROOVY-10978
    @Test
    void testReturnTypeInferenceWithMethodGenerics1y() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Handle.java')
            a.write '''
                interface Handle {
                    int getCount();
                }
            '''
            def b = new File(parentDir, 'HandleContainer.java')
            b.write '''
                class HandleContainer<H extends Handle> {
                    H handle;
                }
            '''
            def c = new File(parentDir, 'Input.java')
            c.write '''
                interface Input {
                    HandleContainer<? extends Handle> getResult(Object key);
                }
            '''
            def d = new File(parentDir, 'State.java')
            d.write '''
                interface State {
                    <X extends Handle> HandleContainer<X> getResult(Object key);
                }
            '''
            def e = new File(parentDir, 'Tester.groovy')
            e.write '''
                void test(Input input, State state) {
                    def container = state.getResult('k') ?: input.getResult('k')
                    Handle handle = container.handle
                    Integer count = handle.count
                    assert count == 1
                }

                Handle h = {->1}
                def c = new HandleContainer(handle: h)
                test({k->c} as Input, {k->c} as State)
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b, c, d, e)
            cu.compile()

            loader.loadClass('Tester').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-10067
    @Test
    void testReturnTypeInferenceWithMethodGenerics11() {
        assertScript '''
            def <N extends Number> N getNumber() {
                return (N) 42
            }
            def f(Integer i) {
            }
            def g(int i) {
            }

            Integer i = this.<Integer>getNumber()
            f(this.<Integer>getNumber())
            g(this.<Integer>getNumber())

            i = (Integer) getNumber()
            f((Integer) getNumber())
            g((Integer) getNumber())

            i = getNumber()
            f(getNumber())
            g(getNumber())

            i = number
            f(number)
            g(number)
        '''
    }

    // GROOVY-8974
    @Test
    void testReturnTypeInferenceWithMethodGenerics12() {
        assertScript '''
            def <T> T identity(T t) { t }
            List<String> list = identity(new ArrayList<>())
            list.add('foo')
            def foo = list[0]
            assert foo.toUpperCase() == 'FOO'
        '''
    }

    // GROOVY-9064
    @Test
    void testReturnTypeInferenceWithMethodGenerics13() {
        assertScript '''
            List getSomeRows() { [new String[]{'x'}] }
            List<String[]> rows = getSomeRows()
            rows.each { row ->
                def col = row[0].toUpperCase()
                assert col == 'X'
            }
        '''
    }

    // GROOVY-8409
    @Test
    void testReturnTypeInferenceWithMethodGenerics14() {
        for (t in ['R', 'S', 'T', 'U']) { // BiFunction uses R, T and U
            assertScript """
                def <$t> $t applyFunction(java.util.function.BiFunction<Date, URL, $t> action) {
                    $t result = action.apply(new Date(), new URL('https://www.example.com'))
                    return result
                }

                // GroovyCastException: Cannot cast object 'foo' with class 'java.lang.String' to class 'java.util.Date'
                java.util.function.BiFunction<Date, URL, String> func = { Date d, URL u -> 'foo' }
                def result = applyFunction(func)
                assert result == 'foo'
            """
        }
    }

    // GROOVY-8409, GROOVY-10067, GROOVY-10074, etc.
    @Test
    void testReturnTypeInferenceWithMethodGenerics15() {
        shouldFailWithMessages '''
            List<CharSequence> list = ['x'].collect()
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.CharSequence>'

        shouldFailWithMessages '''
            List<CharSequence> list = ['x'].stream().toList()
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.CharSequence>'

        shouldFailWithMessages '''
            import static java.util.stream.Collectors.toList
            List<Integer> list = ['x'].stream().collect(toList())
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.Integer>'

        shouldFailWithMessages '''
            import static java.util.stream.Collectors.toList
            List<CharSequence> src = ['x']
            List<String> list = src.stream().collect(toList())
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.CharSequence> to: java.util.List<java.lang.String>'

        assertScript '''
            import static java.util.stream.Collectors.toList
            List<CharSequence> list = ['x'].stream().collect(toList())
            list.add(new StringBuilder('y'))
            assert list*.toString() == ['x', 'y']
        '''

        assertScript '''
            import static java.util.stream.Collectors.toList
            List<? extends CharSequence> list = ['x'].stream().collect(toList())
        '''

        assertScript '''
            import static java.util.stream.Collectors.toList
            List<String> list = ['x'].stream().collect(toList())
        '''
    }

    // GROOVY-7316, GROOVY-10256
    @Test
    void testReturnTypeInferenceWithMethodGenerics16() {
        shouldFailWithMessages '''
            def <T extends CharSequence> T chars() {
            }
            List test() {
                chars()
            }
        ''',
            'Cannot return value of type java.lang.CharSequence for method returning java.util.List'
    }

    // GROOVY-10098
    @Test
    void testReturnTypeInferenceWithMethodGenerics17() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T extends Number> {
              T p
              T m() {
                Closure<T> x = { -> p }
                x() // Cannot return value of type Object for method returning T
              }
            }
            assert new C<>(42).m() == 42
        '''
    }

    @Test
    void testReturnTypeInferenceWithMethodGenerics18() {
        assertScript '''
            @Grab('com.google.guava:guava:31.1-jre')
            import com.google.common.collect.*

            ListMultimap<String, Integer> mmap = ArrayListMultimap.create()

            Map<String, Collection<Integer>> map = mmap.asMap()
            Set<Map.Entry<String, Collection<Integer>>> set = map.entrySet()
            Iterator<Map.Entry<String, Collection<Integer>>> it = set.iterator()
            while (it.hasNext()) { Map.Entry<String, Collection<Integer>> entry = it.next()
                Collection<Integer> values = entry.value
            }
        '''
    }

    // GROOVY-8638
    @Test
    void testReturnTypeInferenceWithMethodGenerics18a() {
        shouldFailWithMessages '''
            @Grab('com.google.guava:guava:31.1-jre')
            import com.google.common.collect.*

            def mmap = (ListMultimap<String, Integer>) ArrayListMultimap.create()
            Map<String, Set<Integer>> map = mmap.asMap()
        ''',
            'Cannot assign java.util.Map<java.lang.String, java.util.Collection<java.lang.Integer>> to: java.util.Map<java.lang.String, java.util.Set<java.lang.Integer>>'
    }

    // GROOVY-10120
    @Test
    void testReturnTypeInferenceWithMethodGenerics18b() {
        shouldFailWithMessages '''
            @Grab('com.google.guava:guava:31.1-jre')
            import com.google.common.collect.*

            ListMultimap<String, Integer> mmap = ArrayListMultimap.create()
            Map<String, Set<Integer>> map = mmap.asMap() // ArrayListMultimap#asMap() is bridge and lacks generics
        ''',
            'Cannot assign java.util.Map<java.lang.String, java.util.Collection<java.lang.Integer>> to: java.util.Map<java.lang.String, java.util.Set<java.lang.Integer>>'
    }

    // GROOVY-10222
    @Test
    void testReturnTypeInferenceWithMethodGenerics19() {
        assertScript '''
            class Task {
                def <T> T exec(args) {
                    (T) args
                }
            }
            class Test {
                Task task
                def <T> T exec(args) {
                    task.exec(args) // Cannot return value of type #T for method returning T
                }
            }
            String result = new Test(task: new Task()).exec('works')
            assert result == 'works'
        '''
    }

    // GROOVY-9500
    @Test
    void testReturnTypeInferenceWithMethodGenerics20() {
        assertScript '''
            trait Entity<D> {
            }

            abstract class Path<F extends Entity, T extends Entity> implements Iterable<Path.Segment<F,T>> {
                interface Segment<F, T> {
                    F start()
                    T end()
                }

                abstract F start()
                T end() {
                  end // Cannot return value of type Path$Segment<F,T> for method returning T
                }
                T end

                @Override
                void forEach(java.util.function.Consumer<? super Segment<F, T>> action) {
                }
                @Override
                Spliterator<Segment<F, T>> spliterator() {
                }
                @Override
                Iterator<Segment<F, T>> iterator() {
                }
            }

            null
        '''
    }

    // GROOVY-10339
    @Test
    void testReturnTypeInferenceWithMethodGenerics21() {
        for (type in ['Character', 'Integer']) {
            shouldFailWithMessages """
                Character foo() {
                }
                def <T> T bar(T x, T y) {
                }
                $type z = bar(foo(), 1)
            """,
                'Cannot assign value of type (java.io.Serializable & java.lang.Comparable', ') to variable of type java.lang.' + type
        }
    }

    // GROOVY-10339
    @Test
    void testReturnTypeInferenceWithMethodGenerics22() {
        for (type in ['Comparable', 'Serializable']) {
            assertScript """
                String foo() {
                }
                def <T> T bar(T x, T y) {
                }
                $type z = bar(foo(), 1)
            """
        }
    }

    // GROOVY-10347
    @Test
    void testReturnTypeInferenceWithMethodGenerics23() {
        assertScript '''
            String[] one = ['foo','bar'], two = ['baz']
            Map<String,Integer> map = one.collectEntries{[it,1]} + two.collectEntries{[it,2]}
            assert map == [foo:1, bar:1, baz:2]
        '''
    }

    // GROOVY-10347
    @Test
    void testReturnTypeInferenceWithMethodGenerics24() {
        assertScript '''
            class Pogo {
                String s
            }
            class Sorter implements Comparator<Pogo>, Serializable {
                int compare(Pogo p1, Pogo p2) { p1.s <=> p2.s }
            }

            Pogo[] pogos = [new Pogo(s:'foo'), new Pogo(s:'bar')]
            List<String> strings = pogos.sort(true, new Sorter())*.s // sort(T[],boolean,Comparator<? super T>)
            assert strings == ['bar', 'foo']
        '''
    }

    // GROOVY-10589
    @Test
    void testReturnTypeInferenceWithMethodGenerics25() {
        String pogo = '''
            @groovy.transform.TupleConstructor
            class Pogo {
                final java.time.Instant timestamp
            }
            List<Pogo> pogos = []
        '''
        assertScript pogo + '''
            Comparator<Pogo> cmp = { Pogo a, Pogo b -> a.timestamp <=> b.timestamp }
            pogos = pogos.sort(false, cmp)
        '''
        assertScript pogo + '''
            pogos = pogos.sort(false) { Pogo a, Pogo b ->
                a.timestamp <=> b.timestamp
            }
        '''
        assertScript pogo + '''
            pogos = pogos.sort(false) { it.timestamp }
        '''
    }

    // GROOVY-7992
    @Test
    void testReturnTypeInferenceWithMethodGenerics26() {
        assertScript '''
            List<String> strings = ['foo','bar','baz']
            Comparator<Object> cmp = { o1, o2 -> o1.toString() <=> o2.toString() }

            @groovy.transform.ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.List<java.lang.String>'
            })
            def result = strings.sort(false, cmp) // List<T> sort(Iterable<T>,boolean,Comparator<? super T>)
            assert result == ['bar', 'baz', 'foo']
        '''
    }

    // GROOVY-10622
    @Test
    void testReturnTypeInferenceWithMethodGenerics27() {
        String types = '''
            @groovy.transform.TupleConstructor(defaults=false)
            class A<X> {
                X x
            }
            @groovy.transform.TupleConstructor(defaults=false)
            class B<Y> {
                Y y
            }
            class C {
                C(byte b) { }
            }
        '''
        assertScript types + '''
            def <T extends A<Byte>> void test(B<T> b_of_t) {
                def t = b_of_t.getY()
                def x = t.getX()
                new C(x)
            }
            test(new B<>(new A<>((byte)1)))
        '''
        assertScript types + '''
            def <T extends A<Byte>> void test(B<T> b_of_t) {
                def t = b_of_t.y
                def x = t.x
                new C(x)
            }
            test(new B<>(new A<>((byte)1)))
        '''
    }

    // GROOVY-10637
    @Test
    void testReturnTypeInferenceWithMethodGenerics28() {
        assertScript '''
            class Outer extends groovy.transform.stc.MyBean<Inner> {
                static class Inner {
                    String string
                }
                def bar() {
                    { -> value.string }.call()
                }
            }

            def foo = new Outer(value: new Outer.Inner(string:'hello world'))
            assert foo.bar() == 'hello world'
        '''
    }

    // GROOVY-10646
    @Test
    void testReturnTypeInferenceWithMethodGenerics29() {
        String types = '''
            class Model {
            }
            interface Output<T> {
                T getT()
            }
            abstract class WhereDSL<Type> {
                abstract Type where()
            }
            abstract class Input<T> extends WhereDSL<ReferencesOuterClassTP> {
                class ReferencesOuterClassTP implements Output<T> {
                    @Override T getT() { return null }
                }
            }
        '''
        assertScript types + '''
            void m(Input<Model> input) {
                def output = input.where()
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'Model'
                })
                def result = output.getT()
            }
        '''
        assertScript types + '''
            @FunctionalInterface
            interface Xform extends java.util.function.Function<Input<Model>, Output<Model>> {
            }

            void select(Xform xform) {
            }

            select { input ->
                def result = input.where()
                return result // Cannot return value of type Input$ReferencesOuterClassTP for closure expecting Output<Model>
            }
        '''
    }

    // GROOVY-10749
    @Test
    void testReturnTypeInferenceWithMethodGenerics30() {
        String named = 'class Named { String name }'

        for (expr in ['Named.&getName', 'Named::getName', '{Named named -> named.getName()}', '(Named named) -> named.getName()']) {
            assertScript named + """
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def type = node.getNodeMetaData(INFERRED_TYPE)
                    assert type.toString(false) == 'java.util.stream.Collector<Named, ?, java.util.Map<java.lang.String, java.util.List<Named>>>'
                })
                def collector = java.util.stream.Collectors.groupingBy($expr)
            """
        }

        // explicit type args
        assertScript named + '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.stream.Collector<Named, ?, java.util.Map<java.lang.String, java.util.List<Named>>>'
            })
            def c1 = java.util.stream.Collectors.<Named,String>groupingBy(named -> named.getName())
            //                                   ^^^^^^^^^^^^^^

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.stream.Collector<Named, ?, java.util.Map<java.lang.String, Named>>'
            })
            def c2 = java.util.stream.Collectors.<Named,String,Named>toMap(named -> named.getName(), named -> named)
            //                                   ^^^^^^^^^^^^^^^^^^^^
        '''
    }

    // GROOVY-11257
    @Test
    void testReturnTypeInferenceWithMethodGenerics31() {
        assertScript '''
            interface A<T> {
                default Optional<T> getThing() {
                    Optional.empty()
                }
            }
            interface B<U> extends A<U> {
            }
            class C {
                def <V> B<V> forge(V v) {
                    return new B(){}
                }
                void test() {
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        def type = node.getNodeMetaData(INFERRED_TYPE)
                        assert type.toString(false) == 'java.util.Optional<java.math.BigInteger>'
                    })
                    def opt = forge(1G).thing
                    def num = opt.orElse(42G).intValue()
                }
            }

            new C().test()
        '''
    }

    @Test
    void testDiamondInferenceFromConstructor1() {
        assertScript '''
            class Foo<U> {
                U method() { }
            }
            Foo<Integer> foo = new Foo<>()
            Integer result = foo.method()
        '''
    }

    @Test
    void testDiamondInferenceFromConstructor2() {
        assertScript '''
            Set<Long> set = new HashSet<>()
        '''
    }

    @Test
    void testDiamondInferenceFromConstructor3() {
        assertScript '''
            new HashSet<>(Arrays.asList(0L))
        '''

        assertScript '''
            Set<Number> set = new HashSet<>(Arrays.asList(0L))
        '''

        // not diamond inference, but tests compatible assignment
        assertScript '''
            Set<Number> set = new HashSet<Number>(Arrays.asList(0L))
        '''

        assertScript '''
            Set<? super Number> set = new HashSet<>(Arrays.asList(0L))
        '''

        assertScript '''
            Set<? extends Number> set = new HashSet<>(Arrays.asList(0L))
        '''
    }

    // GROOVY-7419
    @Test
    void testDiamondInferenceFromConstructor4() {
        assertScript '''
            Map<Thread.State, Object> map = new EnumMap<>(Thread.State)
            assert map.size() == 0
            assert map.isEmpty()
        '''
    }

    // GROOVY-6232
    @Test
    void testDiamondInferenceFromConstructor5() {
        for (args in ['"a",new Object()', 'new Object(),"b"', '"a","b"']) {
            assertScript """
                class C<T> {
                    C(T x, T y) {
                    }
                }
                C<Object> c = new C<>($args)
            """
        }
    }

    // GROOVY-9948
    @Test
    void testDiamondInferenceFromConstructor6() {
        assertScript '''
            class C<T> {
                T p
                C(T p) {
                    this.p = p
                }
            }

            C<Integer> c = new C<>(1)
            assert c.p < 10
        '''
    }

    // GROOVY-9948
    @Test
    void testDiamondInferenceFromConstructor7() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }

            C<Integer> c = new C<>(1)
            assert c.p < 10
        '''
    }

    // GROOVY-9984
    @Test
    void testDiamondInferenceFromConstructor7a() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }

            C<Integer> c = new C<>(null)
            assert c.p === null
        '''
    }

    // GROOVY-9956
    @Test
    void testDiamondInferenceFromConstructor8() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            interface I { }
            class D implements I { }

            C<I> ci = new C<I>(new D())
            ci = new C<>(new D()) // infers C<D> on RHS
        '''
    }

    // GROOVY-9996
    @Test
    void testDiamondInferenceFromConstructor8a() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            interface I { }
            class D implements I { }
            void test(C<I> c) { assert c.p instanceof D }

            I i = new D() // infers D for "i"
            def ci = new C<>(i) // infers C<D> for "ci"
            test(ci)
        '''
    }

    // GROOVY-10011
    @Test
    void testDiamondInferenceFromConstructor8b() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            interface I { }
            class D implements I { }

            void test(I i) {
                if (i instanceof D) {
                    C<D> cd = new C<>(i)
                }
            }
            test(new D())
        '''
    }

    @Test
    void testDiamondInferenceFromConstructor9() {
        assertScript '''
            abstract class A<X> { }
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> extends A<T> {
                T p
            }
            interface I { }
            class D implements I { }

            A<I> ai = new C<>(new D())
        '''

        shouldFailWithMessages '''
            abstract class A<X> { }
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> extends A<T> {
                T p
            }
            interface I { }
            class D implements I { }

            A<String> ax = new C<>(new D())
        ''',
            'Incompatible generic argument types. Cannot assign C<D> to: A<java.lang.String>'

        shouldFailWithMessages '''
            Set<List<String>> strings = new HashSet<>([new ArrayList<Number>()])
        ''',
            'Incompatible generic argument types. Cannot assign java.util.HashSet<java.util.ArrayList<java.lang.Number>> to: java.util.Set<java.util.List<java.lang.String>>'
    }

    // GROOVY-9972
    @Test
    void testDiamondInferenceFromConstructor9a() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
                public String f = 'D#f'
            }
            C<D> cd = true ? new C<>(new D()) : new C<>(new D())
            assert cd.p.f.toLowerCase() == 'd#f'
        '''

        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
                public String f = 'D#f'
            }
            boolean b = false
            C<D> cd = b ? new C<>(new D()) : (b ? new C<>((D) null) : new C<>(new D()))
            assert cd.p.f.toLowerCase() == 'd#f'
        '''

        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
                public String f = 'D#f'
            }
            def cd
            if (true) {
                cd = new C<>(new D())
            } else {
                cd = new C<>((D) null)
            }
            assert cd.p.f.toLowerCase() == 'd#f'
        '''

        assertScript '''
            @groovy.transform.TupleConstructor
            class C {
                List<D> list
            }
            class D {
            }
            List test(C... array) {
                // old code used "List<D> many" as target for guts of closure
                List<D> many = array.collectMany { it.list ?: [] }
            }
            def result = test(new C(), new C(list:[new D()]))
            assert result.size() == 1
        '''
    }

    @Test
    void testDiamondInferenceFromConstructor9b() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
                public String f = 'D#f'
            }
            def foo = { flag, C<D> cd = (flag ? new C<>(new D()) : new C<>(new D())) ->
                cd.p.f.toLowerCase()
            }
            assert foo.call(true) == 'd#f'
        '''

        shouldFailWithMessages '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
                public String f = 'D#f'
            }
            def foo = { flag, C<D> cd = (flag ? new C<>(new D()) : new C<>(new Object())) ->
                cd.p.f.toLowerCase()
            }
        ''',
            'Incompatible generic argument types. Cannot assign C<java.lang.Object> to: C<D>'
    }

    // GROOVY-9963
    @Test
    void testDiamondInferenceFromConstructor10() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            static void m(String s) {
                assert s.isEmpty()
            }
            m(new C<>("").p)
        '''
    }

    // GROOVY-10080
    @Test
    void testDiamondInferenceFromConstructor11() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
                int m(Object[] objects) {
                    42
                }
            }
            def closure = { ->
                new C<>(new D())
            }
            def result = closure().p.m(new BigDecimal[0]) // Cannot find matching method Object#m(...)
            assert result == 42
        '''
    }

    // GROOVY-10086
    @Test
    void testDiamondInferenceFromConstructor12() {
        shouldFailWithMessages '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            class D {
            }
            void m(int i, C<D>... zeroOrMore) {
                D d = zeroOrMore[0].p
            }
            m(0, new C<>(1))
        ''',
            'Cannot call', 'm(int, C<D>[]) with arguments [int, C<java.lang.Integer>]'
    }

    // GROOVY-9970
    @Test
    void testDiamondInferenceFromConstructor13() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class A<T extends B> {
                T p
            }
            class B {
            }
            class C<T extends Number> {
                void test(T n) {
                    A<B> x = new A<>(new B())
                    def closure = { ->
                        A<B> y = new A<>(new B())
                    }
                    closure.call()
                }
            }
            new C<Long>().test(42L)
        '''
    }

    // GROOVY-9983
    @Test
    void testDiamondInferenceFromConstructor14() {
        String types = '''
            @groovy.transform.TupleConstructor(defaults=false)
            class A<T> {
                T p
            }
            class B {
            }
            class C {
                static m(A<B> a_of_b) {
                }
            }
        '''

        assertScript types + '''
            class E extends B {
            }
            boolean flag = true

            A<B> v = new A<>(null)
            A<B> w = new A<>(new B())
            A<B> x = new A<>(new E())
            A<B> y = flag ? new A<>(new B()) : new A<>(new B())
            A<B> z = flag ? new A<>(new B()) : new A<>(new E())

            C.m(new A<>(null))
            C.m(new A<>(new B()))
            C.m(new A<>(new E()))
            C.m(flag ? new A<>(new B()) : new A<>(new B()))
            C.m(flag ? new A<>(new B()) : new A<>((B)null))
            C.m(flag ? new A<>(new B()) : new A<>((B)new E())) // Cannot call m(A<B>) with arguments [A<? extends B>]
        '''

        shouldFailWithMessages types + '''
            A<B> x = new A<>(new Object())
            A<B> y = true ? new A<>(new B()) : new A<>(new Object())

            C.m(new A<>(new Object()))
            C.m(true ? new A<>(new B()) : new A<>(new Object()))
        ''',
            'Cannot assign A<java.lang.Object> to: A<B>',
            'Cannot assign A<java.lang.Object> to: A<B>',
            'Cannot call C#m(A<B>) with arguments [A<java.lang.Object>]',
            'Cannot call C#m(A<B>) with arguments [A<?>]'
    }

    // GROOVY-10114
    @Test
    void testDiamondInferenceFromConstructor14a() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class A<T> {
              T p
            }
            class B {
                Character m() {
                    (Character) '!'
                }
            }
            (false ? new A<B>(new B()) : new A<>(new B())).p.m()
            (false ? new A< >(new B()) : new A<>(new B())).p.m()
            def a = (true ? new A<>(new B()) : new A<>(new B()))
            assert a.p.m() == (char)'!'
        '''
    }

    // GROOVY-9995
    @Test
    void testDiamondInferenceFromConstructor15() {
        [
            ['Closure<A<Long>>', 'java.util.concurrent.Callable<A<Long>>'],
            ['new A<>(42L)', 'return new A<>(42L)']
        ].combinations { functionalType, returnStmt ->
            assertScript """
                @groovy.transform.TupleConstructor(defaults=false)
                class A<T extends Number> {
                    T p
                }
                $functionalType callable = { ->
                    $returnStmt
                }
                Long n = callable.call().p
                assert n == 42L
            """
        }
    }

    // GROOVY-10283
    @Test
    void testDiamondInferenceFromConstructor16() {
        assertScript '''
            class A<T1, T2> {
            }
            class B<T1 extends Number, T2 extends A<C, ? extends T1>> {
                T2 t
                B(T2 t) {
                    this.t  = t // Cannot assign value of type A<C,? extends T1> to variable of type T2
                }
            }
            class C {
            }

            new B<Integer,A<C,Integer>>(new A<>())
        '''
    }

    // GROOVY-10291
    @Test
    void testDiamondInferenceFromConstructor17() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class A<X> {
                X x
            }
            class B<Y> {
                def m(Y y) { null }
                def test() {
                    def c = { Y yy -> null }

                    Y y = null
                    m(new A<>(y).x) // works
                    c(new A<>(y).x) // fails
                }
            }
            new B().test()
        '''
    }

    // GROOVY-10228
    @Test
    void testDiamondInferenceFromConstructor18() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<T> {
                T p
            }
            def m(Number n) {
                'works'
            }
            def x = 12345
            x = m(new C<>(x).getP()) // Cannot find matching method
            assert x == 'works'
        '''
    }

    // GROOVY-10323
    @Test
    void testDiamondInferenceFromConstructor19() {
        assertScript '''
            class C<T> {
            }
            def <T> T m(C<T> c) {
            }
            Number n = m(new C<>())
        '''
    }

    // GROOVY-10324
    @Test
    void testDiamondInferenceFromConstructor20() {
        assertScript '''
            class C<T> {
            }
            def <X> X m(C<X> c) {
            }
            List<String> x = m(new C<>())
        '''
    }

    // GROOVY-10310
    @Test
    void testDiamondInferenceFromConstructor21() {
        assertScript '''
            @groovy.transform.TupleConstructor
            class A<T> {
                T f
            }
            class B<T> {
            }
            def <T> A<T> m(T t, B<? extends T> b_of_t) {
                new A<>(t)
            }
            def x = 'x'
            m(x, new B<>()) // Cannot call m(T,B<? extends T>) with arguments...
        '''
    }

    // GROOVY-10344
    @Test
    void testDiamondInferenceFromConstructor22() {
        assertScript '''
            class C<X,Y> {
            }
            def <T extends C<? extends Number, ? extends Number>> T m(T t) {
                return t
            }
            def x = m(new C<>())
            assert x instanceof C
        '''
    }

    // GROOVY-10230
    @Test
    void testDiamondInferenceFromConstructor23() {
        assertScript '''
            class A {
                def <T extends C<Number,Number>> T m(T t) {
                    return t
                }
            }
            class B extends A {
                @Override
                def <T extends C<Number,Number>> T m(T t) {
                    T x = null; super.m(true ? t : x)
                }
            }
            class C<X,Y> {
            }
            def x = new B().m(new C<>())
            assert x instanceof C
        '''
    }

    // GROOVY-10351
    @Test
    void testDiamondInferenceFromConstructor24() {
        assertScript '''
            class C<T> {
                C(T one, D<T,? extends T> two) {
                }
            }
            class D<U,V> {
            }
            D<Integer,? extends Integer> d_of_i_and_i = null
            C<Integer> c_of_i = new C<>(1,d_of_i_and_i) // 3 witnesses for T
        '''
    }

    // GROOVY-10368
    @Test
    void testDiamondInferenceFromConstructor25() {
        for (t in ['T', 'T extends Number', 'T extends Object']) {
            assertScript """
                class C<$t> {
                    C(p) {
                    }
                }
                void m(C<Integer> c) {
                }
                m(new C<>(null)) // Cannot call m(C<Integer>) with arguments [C<# extends Number>]
            """
        }
    }

    // GROOVY-10367
    @Test
    void testDiamondInferenceFromConstructor26() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class C<X, Y extends X> { // works without Y
              X x
            }
            def <Z extends Number> void test(Z z) {
              z = new C<>(z).x // Cannot assign value of type Object to variable of type Z
            }
            test(null)
        '''
    }

    // GROOVY-10343
    @Test
    void testDiamondInferenceFromConstructor27() {
        assertScript '''
            class C<T1, T2 extends T1> {
                T1 p
                C(T1 p) { this.p = p }
                T2 m() { return null }
            }
            void test(Integer x) {
                def c = new C<>(x) // type witness for T1 can also help bound T2
                def y = c.m()
                Integer z = y // Cannot assign value of type Object to variable of type Integer
            }
            test(1234)
        '''
    }

    // GROOVY-10316
    @Test
    void testDiamondInferenceFromConstructor28() {
        assertScript '''
            class A<T> {
                A(T t) {
                }
            }
            @groovy.transform.TupleConstructor(defaults=false)
            class B<T> {
                A<T> p
            }
            def b = new B<>(new A<>(1L))
            A<Long> x = b.p // Cannot assign A<Object> to A<Long>
        '''
    }

    // GROOVY-10624
    @Test
    void testDiamondInferenceFromConstructor29() {
        assertScript '''
            class A<T> {
            }
            class B<T> {
                B(A<T> a) { }
            }
            B<Float> x = new B<>(new A<>()) // Cannot assign B<Object> to B<Float>
        '''
    }

    // GROOVY-10266
    @Test
    void testDiamondInferenceFromConstructor30() {
        assertScript '''
            @groovy.transform.TupleConstructor(defaults=false)
            class A<T> {
                T t
            }
            class B<U> {
                def m() {
                    U v = null
                    U w = new A<>(v).t

                    String x = ""
                    String y = new A<>(x).t
                }
            }
            new B<String>().m()
        '''
    }

    // GROOVY-10662
    @Test
    void testDiamondInferenceFromConstructor31() {
        assertScript '''
            class A<X, T> {
                A(T t, X x) {}
                void m(X x) {}
            }
            class B<T extends Number> {
                void test() {
                    T t = (T) null
                    Character c = 'c'
                    def a = new A<>(c, t)
                    a.m((T) null) // Cannot find matching method A#m(T)
                }
            }
            new B<Integer>().test()
        '''
    }

    // GROOVY-10633
    @Test
    void testDiamondInferenceFromConstructor32() {
        assertScript '''
            class A<T, Y> {
                public B<Y> f
                A(B<Y> b_of_y, T t) {
                    this.f = b_of_y
                }
            }
            class B<T> {
                void m(T t) {
                }
            }
            <T extends Number> void test() {
                def x = new B<T>()
                new A<>(x, '').f.m((T) null)
            }
            test()
        '''
    }

    // GROOVY-10699
    @Test
    void testDiamondInferenceFromConstructor33() {
        assertScript '''
            class A<T> {
                A(B<T> b_of_t) {
                }
            }
            class B<T> {
                B(T t) {
                }
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'A<java.lang.String>'
            })
            def x = new A<>(new B<>('str'))
        '''

        assertScript '''import java.util.function.Consumer
            class C<T> {
                C(Consumer<T> consumer_of_t) {
                    consumer_of_t.accept(null)
                }
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'C<java.lang.String>'
            })
            def y = new C<>((String s) -> { print(s) }) // error: Expected type Object for lambda parameter: s
        '''

        assertScript '''import java.util.function.Supplier
            class D<T> {
                D(Supplier<T> supplier_of_t) {
                    T t = supplier_of_t.get()
                }
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'D<java.lang.String>'
            })
            def z = new D<>(() -> 'str')
        '''
    }

    // GROOVY-10698
    @Test
    void testDiamondInferenceFromConstructor34() {
        assertScript '''
            class A<T> {
                A(T t, B<T> b_of_t) {
                }
            }
            class B<U> {
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'A<java.lang.String>'
            })
            def x = new A<>('witness', new B<>()) // Cannot call A#<init>(Object,B<Object>) with arguments [String, B<T>]
        '''
    }

    // GROOVY-10847
    @Test
    void testDiamondInferenceFromConstructor35() {
        assertScript '''
            class A<T, U> {
            }
            class B {
              def <X extends A<Character, Boolean>, Y extends X> Object m(X x, Y y) {
              }
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.arguments[1].getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'A<java.lang.Character, java.lang.Boolean>'
            })
            def c = new B().m(null, new A<>())
        '''
    }

    // GROOVY-10674
    @Test
    void testDiamondInferenceFromConstructor36() {
        assertScript '''
            class Foo<BB extends Bar<Byte>, X extends BB> {
                X x
                Foo(X x) {
                    this.x = x
                }
            }
            class Bar<T extends Number> {
            }

            class Baz {
                static Foo<Bar<Byte>, ? super Bar<Byte>> foo = new Foo<>(new Bar<>())
            }
            new Baz()
        '''

        assertScript '''
            class Foo<BBQ extends Bar<Byte, ? extends Byte>, X extends BBQ> {
                X x
                Foo(X x) {
                    this.x = x
                }
            }
            class Bar<T extends Number, S extends T> {
            }

            class Baz {
                Foo<Bar<Byte,Byte>, ? super Bar<Byte,Byte>> foo = new Foo<>(new Bar<>())
            }
            new Baz()
        '''
    }

    // GROOVY-10890
    @Test
    void testDiamondInferenceFromConstructor37() {
        assertScript '''
            enum A { X }
            enum B { Y }
            void m(Map<A,B> map) {}
            void test(Map<A,B> map) {
                m(new EnumMap<>(map))
            }
            test([(A.X): B.Y])
        '''
    }

    // GROOVY-11192
    @Test
    void testDiamondInferenceFromConstructor38() {
        assertScript '''
            interface I<X,Y> {}
            class C<Z> implements I<Number,Z> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<java.lang.String>'
            })
            I<Number,String> i = new C<>()
        '''

        assertScript '''
            interface I<X,Y> {}
            class C<Z> implements I<Z,String> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<java.lang.Number>'
            })
            I<Number,String> i = new C<>()
        '''

        assertScript '''
            interface I<X,Y> {}
            class C<Z> implements I<Z,Z> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<java.lang.String>'
            })
            I<String,String> i = new C<>()
        '''

        assertScript '''
            interface I<X,Y> {}
            class C<V,K> implements I<K,V> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<java.lang.String, java.lang.Number>'
            })
            I<Number,String> i = new C<>()
        '''

        assertScript '''
            interface I<X,Y,Z> {}
            abstract class A<K,V>
                implements I<K,V,Short> {}
            class C<T,U> extends A<U,T> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<java.lang.Long, java.lang.Integer>'
            })
            I<Integer,Long,Short> i = new C<>()
        '''
    }

    @Test
    void testDiamondInferenceFromConstructor39() {
        // no relation between C's and I's type vars

        assertScript '''
            interface I<X,Y> {}
            class C<Z> implements I<Number,String> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<Z>' // TODO: <> or <?>
            })
            I<Number,String> i = new C<>() // TODO: Should this be an error?
        '''

        assertScript '''
            interface I<X,Y,Z> {}
            abstract class A<K,V>
                implements I<K,V,Short> {}
            class C<T> extends A<Integer,Long> {}

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.type
                assert type.toString(false) == 'C<T>' // TODO: <> or <?>
            })
            I<Integer,Long,Short> i = new C<>() // TODO: Should this be an error?
        '''
    }

    // GROOVY-10280
    @Test
    void testTypeArgumentPropagation() {
        assertScript '''
            class Test<T> {
                T test() {
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        def type = node.getNodeMetaData(INFERRED_TYPE)
                        assert type.toString(false) == 'T'
                    })
                    def t = new Foo<T>().x.y.z
                }
            }
            class Foo<X> {
                Bar<X> x = new Bar<>()
            }
            class Bar<T> {
                Baz<T> y = new Baz<>()
            }
            class Baz<Z> {
                Z z
            }

            new Test<String>().test()
        '''
    }

    @Test
    void testLinkedListWithListArgument() {
        assertScript '''
            List<String> list = new LinkedList<String>(['1','2','3'])
        '''
    }

    @Test
    void testLinkedListWithListArgumentAndWrongElementTypes() {
        shouldFailWithMessages '''
            List<String> list = new LinkedList<String>([1,2,3])
        ''',
            'Cannot call java.util.LinkedList#<init>(java.util.Collection<? extends java.lang.String>) with arguments [java.util.ArrayList<java.lang.Integer>]'
    }

    @Test
    void testGenericAssignmentWithSubClass() {
        assertScript '''
            List<String> list = new groovy.transform.stc.GenericsSTCTest.MyList()
        '''
    }

    @Test
    void testGenericAssignmentWithSubClassAndWrongGenericType() {
        shouldFailWithMessages '''
            List<Integer> list = new groovy.transform.stc.GenericsSTCTest.MyList()
        ''',
            'Incompatible generic argument types'
    }

    @Test
    void testAddShouldBeAllowedOnUncheckedGenerics() {
        assertScript '''
            List list = []
            list.add 'Hello'
            list.add 2
            list.add 'the'
            list.add 'world'
        '''
    }

    @Test
    void testAssignmentShouldFailBecauseOfLowerBound() {
        shouldFailWithMessages '''
            List<? super Number> list = ['string']
        ''',
            'Cannot assign java.util.ArrayList<java.lang.String> to: java.util.List<? super java.lang.Number>'
    }

    // GROOVY-10371
    @Test
    void testAssignmentShouldFailBecauseOfUpperBound() {
        shouldFailWithMessages '''
            class A<X> {
            }
            class B<Y> extends A<Y> {
            }

            B<? extends Number> x = new B<Double>()
            A<Number> y = x
        ''',
            'Incompatible generic argument types. Cannot assign B<java.lang.Double> to: A<java.lang.Number>'
    }

    // GROOVY-9914, GROOVY-10036
    @Test
    void testAssignmentShouldWorkForParameterizedMap() {
        assertScript '''
            Map test(Map<String,String> one) {
                Map<String,Integer> two = one.collectEntries { k,v ->
                    [(k): v.hashCode()]
                }
            }
            assert test(foo:'bar').containsKey('foo')
        '''

        assertScript '''
            def list = ['foo','bar','baz']
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type.toString(false) == 'java.util.Map<java.lang.String, java.lang.Object>'
            })
            def map = list.<String,Object,String>collectEntries {
                [(it): it.hashCode()]
            }
        '''
    }

    // GROOVY-10765
    @Test
    void testAssignmentShouldWorkForParameterizedMap2() {
        assertScript '''import java.util.function.BiFunction

            def <X, Y, Z> Map<X, Z> transform(Map<X, Y> map, BiFunction<? super X, ? super Y, Z> transformer) {
                map.collectEntries { k, v -> [k, transformer.apply(k, v)] }
            }

            Map<String, ? extends File> one = [:]
            Map<String, Integer> two = transform(one) { k, v -> v.hashCode() }
        '''
    }

    // GROOVY-10222
    @Test
    void testAssignmentShouldWorkForParameterizedType() {
        assertScript '''
            class C<T> {
                def <X> X m() {
                }
                void test() {
                    T x = m() // Cannot assign value of type #X to variable of type T
                }
            }
            new C().test()
        '''
    }

    // GROOVY-10342
    @Test
    void testAssignmentShouldWorkForParameterizedType2() {
        assertScript '''
            class C<T> {
                T t
            }
            def <X> X m() {
                (X) 123
            }
            def <N extends Number> void test() {
                int x = m()
                Integer y = m()
                C<Integer> z = new C<>(); z.t = m()

                C<N> c_of_n = new C<N>(); c_of_n.t = m() // Cannot assign value of type #X to variable of type N
            }
            test()
        '''

        shouldFailWithMessages '''
            def <X extends CharSequence> X m() {
            }
            def <N extends Number> void test() {
                N n = m()
            }
        ''',
            'Cannot assign value of type java.lang.CharSequence to variable of type N'
    }

    // GROOVY-10754
    @Test
    void testAssignmentShouldWorkForParameterizedType3() {
        assertScript '''
            class A<T> { }
            class B extends A<Number> { }
            class C<T extends A<Number>, U extends T> {
                C(T t, U u) { }
            }

            void test(B x, B y) {
                C<? extends B, ? extends B> z = new C<>(x, y) // Cannot assign C<A<Number>,B> to C<? extends B, ? extends B>
            }
            test(null,null)
        '''
    }

    // GROOVY-9555
    @Test
    void testAssignmentShouldWorkForProperUpperBound() {
        assertScript '''
            interface I<T> {
            }
            class C implements I<Object> {
            }
            interface Factory {
                def <T extends I> T getInstance(Class<T> clazz)
            }

            void test(Factory f) {
                C c = f.getInstance(C)
                assert c instanceof C
                assert c instanceof I
            }
            test { Class clazz -> clazz.newInstance() }
        '''
    }

    // GROOVY-9555
    @Test
    void testAssignmentShouldWorkForProperUpperBound2() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Face.java')
            a.write '''
                public interface Face<T> {
                }
            '''
            def b = new File(parentDir, 'Impl.java')
            b.write '''
                public class Impl implements Face<Object> {
                }
            '''
            def c = new File(parentDir, 'Supplier.java')
            c.write '''
                public interface Supplier {
                    public <T extends Face> T getInstance(Class<T> clazz);
                }
            '''
            def d = new File(parentDir, 'Tester.groovy')
            d.write '''
                void test(Supplier s) {
                    def x = s.getInstance(Impl)
                    assert x instanceof Impl
                    assert x instanceof Face
                }
                test { Class clazz -> clazz.newInstance() }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b, c, d)
            cu.compile()

            loader.loadClass('Tester').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-10911
    @Test
    void testMethodCallShouldWorkForProperUpperBound() {
        assertScript '''
            abstract class A {
                String name
            }
            class B extends A {
                int count
            }
            class C extends A {
                double avg
            }
            void proc(List<? extends Object> list) {
            }
            void test(A a) {
                def list
                if (a instanceof B) {
                    list = [a.name, a.count, ""]
                } else {
                    def c = a as C
                    list = [c.name, "  ", c.avg]
                }
                proc(list) // STC OOB exception!
            }
            test(new B())
            test(new C())
        '''
    }

    @Test
    void testGroovy5154() {
        assertScript '''
            class Foo {
                def say() {
                    FooWithGenerics f
                    FooBound fb
                    f.say(fb)
                }
            }

            class FooWithGenerics {
                def <T extends FooBound> void say(T p) {
                }
            }
            class FooBound {
            }
            new Foo()
        '''
    }

    @Test
    void testGroovy5154WithSubclass() {
        assertScript '''
            class Foo {
                def say() {
                    FooWithGenerics f
                    FooBound2 fb
                    f.say(fb)
                }
            }

            class FooWithGenerics {
                def <T extends FooBound> void say(T p) {
                }
            }
            class FooBound {
            }
            class FooBound2 extends FooBound {}
            new Foo()
        '''
    }

    @Test
    void testGroovy5154WithIncorrectType() {
        shouldFailWithMessages '''
            class Foo {
                def say() {
                    FooWithGenerics f
                    Object fb
                    f.say(fb)
                }
            }

            class FooWithGenerics {
                def <T extends FooBound> void say(T p) {
                }
            }
            class FooBound {
            }
            new Foo()
        ''',
            'Cannot find matching method FooWithGenerics#say(java.lang.Object)'
    }

    // GROOVY-5237
    @Test
    void testGenericTypeArgumentAsField() {
        assertScript '''
            class Container<T> {
                private T initialValue
                Container(T initialValue) { this.initialValue = initialValue }
                T get() { initialValue }
            }
            Container<Date> c = new Container<Date>(new Date())
            long time = c.get().time
        '''
    }

    // GROOVY-9860
    @Test
    void testGenericTypeArgumentInCtorCall() {
        assertScript '''
            def <T> void test() {
                def bind = { T a, T b ->
                    new Tuple2<T, T>(a, b)
                }
                assert bind('foo', 'bar').toString() == '[foo, bar]'
            }
            test()
        '''
    }

    @Test
    void testReturnAnntationClass() {
        assertScript '''
            import java.lang.annotation.Documented
            Documented annotation = Deprecated.getAnnotation(Documented)
        '''
    }

    @Test
    void testReturnListOfParameterizedType() {
        assertScript '''
            class A {}
            class B extends A { void bar() {} }
            public <T extends A> List<T> foo() { [] }

            List<B> list = foo()
            list.add(new B())
        '''
    }

    // GROOVY-6126
    @Test
    void testChoosesCorrectMethodOfParameterizedReturnType() {
        assertScript '''
            class Loader {
                public <T> T load(Class<T> entityClass, Serializable id) {entityClass.newInstance()}
                public void load(final Object entity, final Serializable id) {}
            }

            class MyClass<D> {
                Class<D> persistentClass
                Loader hibernateTemplate = new Loader()
                MyClass(Class<D> c) {
                    this.persistentClass = c
                }

                D load(Serializable id) {
                    id = convertIdentifier(id)
                    if (id != null) {
                        return hibernateTemplate.load(persistentClass, id)
                    }
                }

                Serializable convertIdentifier(Serializable s) {"1"}
            }
            class Foo{}

            MyClass<Foo> mc = new MyClass(Foo)
            Foo foo = mc.load("2")'''
    }

    @Test
    void testMethodCallWithClassParameterUsingClassLiteralArg() {
        assertScript '''
            class A {}
            class B extends A {}
            class Foo {
                void m(Class<? extends A> clazz) {}
            }
            new Foo().m(B)
        '''
    }

    @Test
    void testMethodCallWithClassParameterUsingClassLiteralArgWithoutWrappingClass() {
        assertScript '''
            class A {}
            class B extends A {}
            void m(Class<? extends A> clazz) {}
            m(B)
        '''
    }

    // GROOVY-7945
    @Test
    void testSpecialCtorCallWithClassLiteral() {
        shouldFailWithMessages '''
            abstract class A<X, Y> {
                private final Class<X> x
                private final Class<Y> y

                A(Class<X> x, Class<Y> y) {
                    this.x = x
                    this.y = y
                }

                void test() {
                    println("{$x} and {$y}")
                }
            }

            class B extends A<String, Integer> {
                B() {
                    super(Integer, String)
                }
            }

            A<String, Integer> a = new B()
            a.test()
        ''',
            'Cannot call A#<init>(java.lang.Class<java.lang.String>, java.lang.Class<java.lang.Integer>) with arguments [java.lang.Class<java.lang.Integer>, java.lang.Class<java.lang.String>]'
    }

    @Test
    void testConstructorCallWithClassParameterUsingClassLiteralArg() {
        assertScript '''
            class A {}
            class B extends A {}
            class C extends B {}
            class Foo {
                Foo(Class<? extends A> clazz) {}
            }
            new Foo(B)
            new Foo(C)
        '''
    }

    @Test
    void testConstructorCallWithClassParameterUsingClassLiteralArgAndInterface() {
        assertScript '''
            interface A {}
            class B implements A {}
            class C extends B {}
            class Foo {
                Foo(Class<? extends A> clazz) {}
            }
            new Foo(B)
            new Foo(C)
        '''
    }

    @Test
    void testPutWithPrimitiveValue() {
        assertScript '''
            def map = new HashMap<String, Integer>()
            map.put('hello', 1)
        '''
    }

    @Test
    void testPutAtWithPrimitiveValue() {
        assertScript '''
            def map = new HashMap<String, Integer>()
            map['hello'] = 1
        '''
    }

    @Test
    void testPutWithWrongValueType() {
        shouldFailWithMessages '''
            def map = new HashMap<String, Integer>()
            map.put('hello', new Object())
        ''',
            'Cannot call java.util.HashMap#put(java.lang.String, java.lang.Integer) with arguments [java.lang.String, java.lang.Object]'
    }

    @Test
    void testPutAtWithWrongValueType() {
        shouldFailWithMessages '''
            def map = new HashMap<Integer, Integer>()
            map[123] = new Object()
        ''',
            'Cannot call <K,V> org.codehaus.groovy.runtime.DefaultGroovyMethods#putAt(java.util.Map<K, V>, K, V) with arguments [java.util.HashMap<java.lang.Integer, java.lang.Integer>, int, java.lang.Object]'
    }

    // GROOVY-8788
    @Test
    void testPutAtWithWrongValueType2() {
        shouldFailWithMessages '''
            def map = new HashMap<String, Integer>()
            map['x'] = new Object()
        ''',
        'Cannot call','putAt','with arguments [java.util.HashMap<java.lang.String, java.lang.Integer>, java.lang.String, java.lang.Object]'
    }

    // GROOVY-9069
    @Test
    void testPutAtWithWrongValueType3() {
        shouldFailWithMessages '''
            class ConfigAttribute { }
            void test(Map<String, Map<String, List<String>>> maps) {
                maps.each { String key, Map<String, List<String>> map ->
                    Map<String, List<ConfigAttribute>> value = [:]
                    maps.put(key, value)
                    maps[key] = value
                }
            }
        ''',
        'Cannot call java.util.Map#put(java.lang.String, java.util.Map<java.lang.String, java.util.List<java.lang.String>>) with arguments [java.lang.String, java.util.LinkedHashMap<java.lang.String, java.util.List<ConfigAttribute>>]',
        'Cannot call <V> org.codehaus.groovy.runtime.DefaultGroovyMethods#putAt(java.util.Map<? super java.lang.String, V>, java.lang.String, V) with arguments [java.util.Map<java.lang.String, java.util.Map<java.lang.String, java.util.List<java.lang.String>>>, java.lang.String, java.util.LinkedHashMap<java.lang.String, java.util.List<ConfigAttribute>>]'

        assertScript '''
            void test(Map<String, Map<String, List<String>>> maps) {
                maps.each { String key, Map<String, List<String>> map ->
                    Map<String, List<String>> value = [:]
                    maps.put(key, value)
                    maps[key] = value
                }
            }
        '''
    }

    // GROOVY-10576
    @Test
    void testPutAllWithMapParameterUnbounded() {
        assertScript '''
            class C {
                Map<String,Object> map
                void test(Map<String,?> m) {
                    map.putAll(m) // Cannot call Map#putAll(Map<? extends String, ? extends Object>) with arguments [Map<String, ?>]
                }
            }
            def obj = new C(map:[:])
            obj.test(foo:'bar')
            def map = obj.map

            assert map == [foo:'bar']
        '''
    }

    @Test
    void testMethodCallWithMapParameterUnbounded() {
        assertScript """
            import static ${this.class.name}.isEmpty
            class C {
                Map<String,?> map = new HashMap()
            }
            assert isEmpty(new C().map)
        """
    }

    // GROOVY-9460
    @Test
    void testMethodCallWithClassParameterUnbounded() {
        assertScript '''
            class Bar {
                static void baz(Class<?> target) {
                }
            }
            class Foo<X> { // cannot be "T" because that matches type parameter in Class
                void test(Class<X> c) {
                    Bar.baz(c) // Cannot call Bar#baz(Class<?>) with arguments [Class<X>]
                }
            }
            new Foo<String>().test(String.class)
        '''
    }

    // GROOVY-10525
    @Test
    void testMethodCallWithClassParameterUnbounded2() {
        assertScript '''
            @Grab('javax.validation:validation-api:1.1.0.Final')
            import javax.validation.Validator

            void test(Object bean, List<Class<?>> types, Validator validator) {
                validator.validate(bean, types as Class<?>[])
            }
        '''
    }

    @Test
    void testShouldComplainAboutToInteger() {
        shouldFailWithMessages '''
            class Test {
                static test2() {
                    if (new Random().nextBoolean()) {
                        def list = new ArrayList<String>()
                        list << "a" << "b" << "c"
                        return list
                    } else {
                        def list = new LinkedList<Integer>()
                        list << 1 << 2 << 3
                        return list
                    }
                }

                static test() {
                    def result = test2()
                    result[0].toInteger()
                }
            }
            new Test()
        ''',
            'Cannot find matching method java.lang.Object#getAt(int)',
            'Cannot find matching method java.lang.Object#toInteger()'
    }

    @Test
    void testAssignmentOfNewInstance() {
        assertScript '''
            class Foo {
                static Class clazz = Date
                public static void main(String... args) {
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        assert node.getNodeMetaData(INFERRED_TYPE) == OBJECT_TYPE
                    })
                    def obj = clazz.newInstance()
                }
            }
        '''
    }

    // GROOVY-5415
    @Test
    void testShouldUseMethodGenericType1() {
        assertScript '''import groovy.transform.stc.GenericsSTCTest.ClassA
        class ClassB {
            void bar() {
                def ClassA<Long> a = new ClassA<Long>();
                a.foo(this.getClass());
            }
        }
        new ClassB()
        '''
    }

    // GROOVY-5415
    @Test
    void testShouldUseMethodGenericType2() {
        shouldFailWithMessages '''import groovy.transform.stc.GenericsSTCTest.ClassA
        class ClassB {
            void bar() {
                def ClassA<Long> a = new ClassA<Long>();
                a.bar(this.getClass());
            }
        }
        new ClassB()
        ''',
            'Cannot call <X> groovy.transform.stc.GenericsSTCTest$ClassA#bar(java.lang.Class<java.lang.Long>) with arguments [java.lang.Class<? extends ClassB>]'
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure1() {
        assertScript '''
            interface Store {}
            class Impl implements Store {}
            class Adapter {
                final String name
                Adapter(Class<? extends Store> type) { name = type.simpleName }
            }
            String named(Class<? extends Store> type) { type.simpleName }
            Class<? extends Store> typeOf(Store store) { store.class }

            Store store = new Impl()
            assert named(store.getClass()) == 'Impl'
            assert named(store.class) == 'Impl'
            assert new Adapter(store.getClass()).name == 'Impl'
            assert typeOf(store) == Impl
            Class<? extends Store> local = store.getClass()
            assert local == Impl

            Impl made = new Impl().getClass().getDeclaredConstructor().newInstance()
            assert made instanceof Impl
        '''
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure2() {
        assertScript '''
            class C {
                Class<? extends C> implicitThis() { getClass() }
                Class<? extends C> thisProperty() { this.class }
                Class<? extends C> inClosure() { Class<? extends C> result = null; [1].each { result = getClass() }; result }
                static Class<? extends Class> staticThis() { this.getClass() }
            }
            def c = new C()
            assert c.implicitThis() == C
            assert c.thisProperty() == C
            assert c.inClosure() == C
            assert C.staticThis() == Class

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.lang.Class<? extends java.lang.Integer>'
            })
            def boxed = 1.getClass()
            assert boxed == Integer

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.lang.Class<? extends java.lang.Class>'
            })
            def ofClass = String.getClass()
            assert ofClass == Class

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.lang.Class<? extends java.util.List>'
            })
            def ofList = (['x'] as List<String>).getClass()
            assert ofList == ArrayList

            Class<? extends int[]> ofPrimitiveArray = new int[0].getClass()
            Class<? extends String[]> ofArray = new String[0].class
            assert ofPrimitiveArray == int[] && ofArray == String[]

            static <N extends Number> Class<? extends Number> numberType(N value) { value.getClass() }
            assert numberType(1L) == Long
        '''
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure3() {
        shouldFailWithMessages '''
            interface Store {}
            void test(Object value, Store store) {
                Class<? extends Store> a = value.getClass()
                Class<? extends String> b = store.class
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends Store>',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Store> to: java.lang.Class<? extends java.lang.String>'
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure4() {
        assertScript '''
            class Outer<T> {
                class Inner {
                    Class<? extends Outer.Inner> self() { getClass() }
                }
                Inner inner() { new Inner() }
            }
            Class<? extends Outer.Inner> typeOf(Outer<String>.Inner inner) {
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def bound = node.getNodeMetaData(INFERRED_TYPE).genericsTypes[0].upperBounds[0]
                    assert bound.name == 'Outer$Inner' && bound.outerClassType == null
                })
                def type = inner.getClass()
                type
            }

            def inner = new Outer<String>().inner()
            assert typeOf(inner) == Outer.Inner
            assert inner.self() == Outer.Inner
        '''

        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {}
            }
            Class<? extends Outer<String>.Inner> typeOf(Outer<String>.Inner inner) { inner.getClass() }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Outer.Inner> to: java.lang.Class<? extends Outer<java.lang.String>.Inner>'
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure5() {
        assertScript '''
            abstract class Task extends Number implements Runnable {}

            Class<? extends Number> typeOf(Object value) {
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.lang.Class<? extends java.lang.Number>'
                })
                def type = ((Number & Runnable) value).getClass()
                type
            }

            Task task = new Task() {
                void run() {}
                int intValue() { 1 }
                long longValue() { 1L }
                float floatValue() { 1f }
                double doubleValue() { 1d }
            }
            assert Task.isAssignableFrom(typeOf(task))
        '''

        shouldFailWithMessages '''
            Class<? extends Runnable> typeOf(Object value) { ((Number & Runnable) value).getClass() }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.lang.Number> to: java.lang.Class<? extends java.lang.Runnable>'
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure6() {
        assertScript '''
            List<String> strings = ['x']

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.util.List<java.lang.Class<? extends java.lang.String>>'
            })
            def viaMethod = strings*.getClass()

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.util.List<java.lang.Class<? extends java.lang.String>>'
            })
            def viaProperty = strings*.class

            List<Class<? extends String>> declared = strings*.class
            assert viaMethod == [String] && viaProperty == [String] && declared == [String]
        '''
    }

    // GROOVY-12755
    @Test
    void testGetClassIsClassOfReceiverErasure7() {
        assertScript '''
            Class<? extends String> typeOf(Object value) {
                if (value instanceof String) {
                    assert value.substring(1) == 'y' // the receiver is a String here
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.lang.Class<? extends java.lang.String>'
                    })
                    def type = value.getClass()
                    return type
                }
                String
            }
            assert typeOf('xy') == String
        '''

        shouldFailWithMessages '''
            Class<? extends String> typeOf(Object value) {
                if (value instanceof String) {
                }
                value.getClass()
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.String>'
    }

    // GROOVY-12755
    @Test
    void testGetClassIsNotClassOfInnerClassSimpleName() {
        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {
                    Class<? extends Inner> self() { getClass() }
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Outer.Inner> to: java.lang.Class<? extends Outer<T>.Inner>'

        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {
                    void test(Class<? extends Outer.Inner> raw) {
                        Class<? extends Inner> type = raw
                    }
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Outer.Inner> to: java.lang.Class<? extends Outer<T>.Inner>'

        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {}
            }
            class Sub extends Outer<String> {
                void test(Inner inner, Class<? extends Outer.Inner> raw) {
                    Class<? extends Inner> one = inner.getClass()
                    Class<? extends Inner> two = raw
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Outer.Inner> to: java.lang.Class<? extends Outer<java.lang.String>.Inner>',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Outer.Inner> to: java.lang.Class<? extends Outer<java.lang.String>.Inner>'

        assertScript '''
            class Outer<T> {
                class Inner {
                    Class<? extends Outer.Inner> raw() { getClass() }
                    Class<? extends Inner> cast() { (Class<? extends Inner>) getClass() }
                    Class<? extends Outer<T>.Inner> same(Class<? extends Inner> type) { type }
                    Class<? extends Outer.Inner> erased(Class<? extends Inner> type) { type }
                }

                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.returnType.outerClassType.toString(false) == 'Outer<T>'
                    assert node.parameters[0].type.genericsTypes[0].type.outerClassType.toString(false) == 'Outer<T>'
                })
                Inner first(List<Inner> inners) { inners[0] }

                // the type variable is out of scope in a static method, so the name is the raw type
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.returnType.genericsTypes[0].upperBounds[0].outerClassType == null
                })
                static Class<? extends Inner> ofStatic(Class<? extends Outer.Inner> raw) { raw }

                // a nested record is static, so its name has no enclosing type
                record Point(int x) {}
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.returnType.outerClassType == null
                })
                Point point() { new Point(1) }

                Inner inner() { new Inner() }
                Inner[] array() { new Inner[1] }
                Class literal() { Inner }
                boolean isInner(Object value) { value instanceof Inner }
            }
            class Sub extends Outer<String> {
                Class<? extends Outer<String>.Inner> same(Class<? extends Inner> type) { type }
            }

            def outer = new Outer<String>()
            Outer<String>.Inner inner = outer.inner()
            assert inner.raw() == Outer.Inner
            assert inner.same(inner.cast()) == Outer.Inner
            assert inner.erased(inner.cast()) == Outer.Inner
            assert outer.first([inner]).is(inner)
            assert Outer.ofStatic(Outer.Inner) == Outer.Inner
            assert outer.array().length == 1
            assert outer.literal() == Outer.Inner
            assert outer.isInner(inner)
            assert outer.point().x() == 1
            assert new Sub().same(inner.cast()) == Outer.Inner
        '''
    }

    // GROOVY-12755
    @Test
    void testGetClassIsNotClassOfParameterizedReceiverType() {
        shouldFailWithMessages '''
            Class<? extends List<String>> test(List<String> strings) {
                Class<? extends List<String>> type = strings.getClass()
                return strings.getClass()
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.util.List> to: java.lang.Class<? extends java.util.List<java.lang.String>>',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.util.List> to: java.lang.Class<? extends java.util.List<java.lang.String>>'

        shouldFailWithMessages '''
            <T extends Comparable<T>> Class<? extends Comparable<T>> test(T value) { value.getClass() }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.lang.Comparable> to: java.lang.Class<? extends java.lang.Comparable<T>>'

        shouldFailWithMessages '''
            class Outer<T> {
                Class<? extends Outer<T>> test() { getClass() }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends Outer> to: java.lang.Class<? extends Outer<T>>'

        shouldFailWithMessages '''
            <T extends Number> Class<? extends T> test(T value) { value.getClass() }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.lang.Number> to: java.lang.Class<? extends T>'

        shouldFailWithMessages '''
            void accept(Class<? extends List<String>> type) {}
            void test(List<String> strings) { accept(strings.getClass()) }
        ''',
            '#accept(java.lang.Class<? extends java.util.List<java.lang.String>>) with arguments [java.lang.Class<? extends java.util.List>]'

        assertScript '''
            Class<? extends List> raw(List<String> strings) { strings.getClass() }
            <T extends Comparable<T>> Class<? extends Comparable> bound(T value) { value.getClass() }
            <T extends Number> Class<? extends T> cast(T value) { (Class<? extends T>) value.getClass() }

            assert raw(['x']) == ArrayList
            assert bound('x') == String
            assert cast(1) == Integer
        '''
    }

    // GROOVY-12755
    @Test
    void testUpperBoundedWildcardIsNotWithinNarrowerBound() {
        shouldFailWithMessages '''
            Class<? extends List<String>> test(Class<? extends List> type) { type }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.util.List> to: java.lang.Class<? extends java.util.List<java.lang.String>>'

        shouldFailWithMessages '''
            Collection<? extends List<String>> test(List<? extends ArrayList> lists) { lists }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<? extends java.util.ArrayList> to: java.util.Collection<? extends java.util.List<java.lang.String>>'

        shouldFailWithMessages '''
            <T extends Number> Class<? extends T> test(Class<? extends Number> type) { type }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.lang.Number> to: java.lang.Class<? extends T>'

        shouldFailWithMessages '''
            Class<? extends List<List<String>>> test(Class<? extends List<List>> type) { type }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.util.List<java.util.List>> to: java.lang.Class<? extends java.util.List<java.util.List<java.lang.String>>>'

        shouldFailWithMessages '''
            <T extends List> Class<? extends List<String>> test(Class<? extends T> type) { type }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends T> to: java.lang.Class<? extends java.util.List<java.lang.String>>'

        assertScript '''
            class Strings extends ArrayList<String> {}
            class Holder<T> { Class<? extends T> type }

            Class<? extends List> raw(Class<? extends List<String>> type) { type }
            Class<? extends List<String>> same(Class<? extends ArrayList<String>> type) { type }
            Class<? extends List<String>> sub(Class<? extends Strings> type) { type }
            <T extends Number> Class<? extends T> bound(Class<? extends T> type) { type }
            <T extends Number, U extends T> Class<? extends T> chain(Class<? extends U> type) { type }
            <T extends List<String>> Class<? extends List<String>> ofBound(Class<? extends T> type) { type }
            <T extends ArrayList> Class<? extends List> ofRawBound(Class<? extends T> type) { type }
            Class<? extends List<List<String>>> nested(Class<? extends ArrayList<List<String>>> type) { type }
            void set(Holder holder, Class<? extends Integer> type) { holder.type = type }
            List<String> unchecked(List list) { list }
            List<? extends List<String>> literal() { [new ArrayList()] }

            assert raw(ArrayList) == ArrayList
            assert same(ArrayList) == ArrayList
            assert sub(Strings) == Strings
            assert bound(Integer) == Integer
            assert chain(Integer) == Integer
            assert ofBound(ArrayList) == ArrayList
            assert ofRawBound(ArrayList) == ArrayList
            assert nested(ArrayList) == ArrayList
            assert literal() == [[]]
            def holder = new Holder<Number>()
            set(holder, Integer)
            assert holder.type == Integer
            assert unchecked(['x']) == ['x']
        '''
    }

    // GROOVY-12755
    @Test
    void testGenericCallTakesTypeArgumentsFromTargetType() {
        assertScript '''
            List<Class<?>> single(String x) { Collections.singletonList(x.getClass()) }
            Optional<Class<?>> optional(String x) { Optional.of(x.getClass()) }
            Map<String, Class<?>> keyed(String x) { Collections.singletonMap('k', x.getClass()) }
            List<Class<?>> collected(List<String> strings) { strings.collect { it.getClass() } }
            List<Number> numbers() { Arrays.asList(1, 2) }

            List<Class<?>> list = Arrays.asList('a'.getClass(), 1.getClass())
            assert list == [String, Integer]
            assert single('x') == [String]
            assert optional('x').get() == String
            assert keyed('x') == [k: String]
            assert collected(['a', 'b']) == [String, String]
            assert numbers() == [1, 2]
        '''

        shouldFailWithMessages '''
            List<Class<? extends Number>> test(String x) { Collections.singletonList(x.getClass()) }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Class<? extends java.lang.String>> to: java.util.List<java.lang.Class<? extends java.lang.Number>>'

        shouldFailWithMessages '''
            List<Integer> test(List<String> strings) { strings.collect { it.toUpperCase() } }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.Integer>'

        shouldFailWithMessages '''
            <T extends Number> List<T> numbers(T t) { [t] }
            List<Object> test() { numbers(1) }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Integer> to: java.util.List<java.lang.Object>'
    }

    // GROOVY-12755
    @Test
    void testValueOfGenericTypeDoesNotTakeTypeArgumentsFromTargetType() {
        // a value that already has a type is not inferred from its target
        shouldFailWithMessages '''
            List<Class<?>> test(List<Class<? extends String>> classes) { classes }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Class<? extends java.lang.String>> to: java.util.List<java.lang.Class<?>>'
    }

    // GROOVY-12755
    @Test
    void testMemberOfRawTypeIsErasedForRawBound() {
        assertScript '''
            class Holder<T extends List> {
                Class<? extends T> type
                List<T> items = []
                Holder(Class<? extends T> type) { this.type = type }
                Class<? extends T> get() { type }
            }
            Class<? extends List<String>> field(Holder holder) { holder.type }
            Class<? extends List<String>> method(Holder holder) { holder.get() }
            List<String> items(Holder holder) { holder.items }

            def holder = new Holder(ArrayList)
            assert field(holder) == ArrayList
            assert method(holder) == ArrayList
            assert items(holder) == []
        '''

        shouldFailWithMessages '''
            class Holder<T extends List> {
                Class<? extends T> type
            }
            Class<? extends List<String>> test(Holder<ArrayList> holder) { holder.type }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.util.ArrayList> to: java.lang.Class<? extends java.util.List<java.lang.String>>'

        // concrete Class<ArrayList> is not assignable to Class<? extends T> for arbitrary T extends List
        shouldFailWithMessages '''
            class Holder<T extends List> {
                Class<? extends T> type = ArrayList
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.lang.Class<java.util.ArrayList> to: java.lang.Class<? extends T>'
    }

    // GROOVY-12755
    @Test
    void testSimpleNameOfInnerClassIsNotRawAsTypeArgument() {
        for (assignment in ['List<Inner> a = raw', 'List<? extends Inner> b = raw', 'Map<String, Inner> c = rawMap']) {
            shouldFailWithMessages """
                class Outer<T> {
                    class Inner {
                    }
                    void test(List<Outer.Inner> raw, Map<String, Outer.Inner> rawMap) {
                        $assignment
                    }
                }
            """,
                'Incompatible generic argument types. Cannot assign java.util.'
        }

        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {
                }
                void test(List<Inner> inner) {
                    List<Outer.Inner> raw = inner
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<Outer<T>.Inner> to: java.util.List<Outer.Inner>'

        // a simple name may contain a '$', and an annotation is not a record for its name
        shouldFailWithMessages '''
            class Outer<T> {
                class In$ner {
                }
                void test(List<In$ner> inner) {
                    List<Outer.In$ner> raw = inner
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<Outer<T>.In$ner> to: java.util.List<Outer.In$ner>'

        shouldFailWithMessages '''
            @interface NotARecordType {
            }
            class Outer<T> {
                @NotARecordType class Inner {
                }
                void test(List<Inner> inner) {
                    List<Outer.Inner> raw = inner
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<Outer<T>.Inner> to: java.util.List<Outer.Inner>'

        // Outer$Inner names the raw type, as Outer.Inner does, and a record is static
        assertScript '''
            class Outer<T> {
                class Inner {
                }
                record Point(int x) {
                }
                void test(List<Outer$Inner> inner, List<Point> points) {
                    List<Outer.Inner> raw = inner
                    List<Outer.Point> rawPoints = points
                }
            }
            new Outer<String>().test([], [])
        '''

        assertScript '''
            class Outer<T> {
                class Inner {
                    T value
                }
                List<Inner> list = []
                List<Inner> copy() {
                    List<Inner> copy = new ArrayList<>(list)
                    copy.addAll(list.findAll { true })
                    copy
                }
            }
            class Sub extends Outer<String> {
                List<Outer<String>.Inner> spelled() { list }
            }
            List<Outer<String>.Inner> viaReceiver(Outer<String> outer) { outer.list }

            def sub = new Sub()
            assert sub.copy() == []
            assert sub.spelled() == []
            assert viaReceiver(sub) == []
        '''
    }

    // GROOVY-12755
    @Test
    void testClassOfValueOfTypeVariableIsNotClassOfTypeVariable() {
        for (decl in ['<T> Class<T> typeOf(T t) { t.getClass() }', '<T> void typeOf(T t) { Class<T> c = t.getClass() }']) {
            shouldFailWithMessages decl,
                'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<T>'
        }

        shouldFailWithMessages '''
            class Box<T> {
                void accept(Class<? extends T> type) { }
                void test(T t) {
                    accept(t.getClass())
                }
            }
        ''',
            'Cannot call Box#accept(java.lang.Class<?>) with arguments [java.lang.Class<?>]'

        shouldFailWithMessages '''
            class Box<T> {
                Map<Class<? extends T>, T> byType = [:]
                void test(T t) {
                    byType.put(t.getClass(), t)
                }
            }
        ''',
            'Cannot call java.util.Map#put(java.lang.Class<? extends T>, T) with arguments [java.lang.Class<?>, T]'

        assertScript '''
            class Box<T extends Number> {
                Map<Class<? extends T>, T> byType = [:]
                Class<? extends Number> typeOf(T t) { t.getClass() }
                void accept(Class<? extends T> type) { }
                void test(T t, Class<? extends T> type) {
                    accept(type)
                    byType.put(type, t)
                }
            }
            def box = new Box<Integer>()
            box.test(1, Integer)
            assert box.typeOf(1) == Integer
            assert box.byType == [(Integer): 1]
        '''
    }

    // GROOVY-12755
    @Test
    void testClassOfReceiverSelectsOverloadForItsType() {
        // a value made from x.getClass() has the type of x, so the most specific overload is selected
        assertScript '''
            String f(Object o) { 'object' }
            String f(CharSequence o) { 'char sequence' }
            String f(StringBuilder o) { 'string builder' }
            def <T> T create(Class<T> type) { type.getDeclaredConstructor().newInstance() }

            List<String> test(StringBuilder x, Object o) {
                def y = create(x.getClass())
                [f(x.getClass().cast(o)), f(x.getClass().getDeclaredConstructor().newInstance()), f(y)]
            }
            assert test(new StringBuilder(), new StringBuilder()) == ['string builder'] * 3
        '''
    }

    // GROOVY-8961, GROOVY-9915
    @Test
    void testShouldUseMethodGenericType3() {
        for (mods in ['', 'static']) {
            assertScript """
                $mods void setX(List<String> strings) {
                }
                x = Collections.emptyList()
            """
            assertScript """
                $mods void setX(Collection<String> strings) {
                }
                x = Collections.emptyList()
            """
            assertScript """
                $mods void setX(Iterable<String> strings) {
                }
                x = Collections.emptyList()
            """

            shouldFailWithMessages """
                $mods void setX(List<String> strings) {
                }
                x = Collections.<Integer>emptyList()
            """,
                'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Integer> to: java.util.List<java.lang.String>'
        }
    }

    // GROOVY-9734, GROOVY-9915, GROOVY-11057
    @Test
    void testShouldUseMethodGenericType4() {
        for (mods in ['', 'static']) {
            assertScript """
                $mods void m(List<String> strings) {
                }
                m(Collections.emptyList())
                m([])
            """
            assertScript """
                $mods void m(Collection<String> strings) {
                }
                m(Collections.emptyList())
                m([])
            """
            assertScript """
                $mods void m(Iterable<String> strings) {
                }
                m(Collections.emptyList())
                m([])
            """
            assertScript """
                $mods void m(Map<String,Long> mapping) {
                }
                m(Collections.emptyMap())
                m([:])
            """
        }
    }

    // GROOVY-11276
    @Test
    void testShouldUseMethodGenericType4a() {
        assertScript '''
            def map = new HashMap<String,List<String>>()
            map.put('foo', Collections.emptyList())
            map.put('bar', [])
        '''
    }

    // GROOVY-9751
    @Test
    void testShouldUseMethodGenericType5() {
        assertScript '''
            interface Service {
                Number transform(String s)
            }
            void test(Service service) {
                Set<Number> numbers = []
                List<String> strings = ['1','2','3']
                numbers.addAll(strings.collect(service.&transform))
            }
            test({ String s -> Integer.valueOf(s) } as Service)
        '''
    }

    @Test
    void testShouldUseMethodGenericType6() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type.equals(CLOSURE_TYPE)
                assert type.getGenericsTypes()[0].getType().equals(STRING_TYPE)
            })
            def ptr = "".&toString
        '''
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type.equals(CLOSURE_TYPE)
                assert type.getGenericsTypes()[0].getType().equals(Double_TYPE)
            })
            def ptr = Math.&abs
        '''
    }

    // GROOVY-9762
    @Test
    void testShouldUseMethodGenericType7() {
        for (toList in ['{ list(it) }', 'o -> list(o)', 'this.&list', 'this::list']) {
            assertScript """
                def <T> List<T> list(T item) {
                    return [item]
                }
                def test() {
                    Optional<Integer> opt = Optional.ofNullable(1)
                    List<Integer> ret = opt.map($toList).get()
                    return ret
                }
                assert test() == [1]
            """
        }
    }

    // GROOVY-9803
    @Test
    void testShouldUseMethodGenericType8() {
        assertScript '''
            def opt = Optional.of(42)
                .map(Collections::singleton)
                .map(x -> x.first().intValue()) // Cannot find matching method java.lang.Object#intValue()
            assert opt.get() == 42
        '''
        // same as above but with separate type parameter name for each location
        for (toSet in ['D.&wrap', 'Collections.&singleton', '{x -> [x].toSet()}', '{Collections.singleton(it)}']) {
            assertScript """
                abstract class A<I,O> {
                    abstract O apply(I input)
                }
                class C<T> {
                    static <U> C<U> of(U item) {
                        new C<U>()
                    }
                    def <V> C<V> map(A<? super T, ? super V> func) {
                        new C<V>()
                    }
                }
                class D {
                    static <W> Set<W> wrap(W o) {
                    }
                }

                def c = C.of(42)
                def d = c.map($toSet)
                def e = d.map(x -> x.first().intValue())
            """
        }
    }

    // GROOVY-9945
    @Test
    void testShouldUseMethodGenericType9() {
        assertScript '''
            interface I<T> {
            }
            class A<T> implements I<String> {
                def m(T t) { 'works' }
            }
            class B<T> extends A<T> {
            }

            def bee = new B<Float>()
            def obj = bee.m(3.14f)
            assert obj == 'works'
        '''
    }

    // GROOVY-8409, GROOVY-9915
    @Test
    void testShouldUseMethodGenericType10() {
        assertScript '''
            interface OngoingStubbing<T> /*extends IOngoingStubbing*/ {
                // type parameter from enclosing type in signature:
                OngoingStubbing<T> thenReturn(T value)
            }
            static <T> OngoingStubbing<T> when(T methodCall) {
                [thenReturn: { T value -> null }] as OngoingStubbing<T>
            }
            Optional<String> foo() {
            }

            when(foo()).thenReturn(Optional.empty())
        '''
    }

    // GROOVY-8409, GROOVY-9902
    @Test
    void testShouldUseMethodGenericType11() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Main.groovy')
            a.write '''
                def obj = new Pojo()
                Foo raw = obj.getFoo('')
                raw.bar = raw.baz // Cannot assign value of type Object to variable of type R
            '''
            def b = new File(parentDir, 'Pojo.java')
            b.write '''
                public class Pojo {
                    public <R extends I> Foo<R> getFoo(String key) {
                        return new Foo<>();
                    }
                }
            '''
            def c = new File(parentDir, 'Types.groovy')
            c.write '''
                interface I {
                }
                class Foo<T extends I> {
                    T bar
                    T baz
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b, c)
            cu.compile()

            loader.loadClass('Main').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-10088
    @Test
    void testShouldUseMethodGenericType12() {
        shouldFailWithMessages '''
            class C<T> {
                void setP(T t) { }
            }
            class D<X> extends C<X> {
            }

            new D<Number>().p = 'x'
        ''',
            'Cannot assign value of type java.lang.String to variable of type java.lang.Number'
    }

    // GROOVY-10225
    @Test
    void testShouldUseMethodGenericType13() {
        assertScript '''
            def <T> T m(T t) {
                assert t == null
            }
            def <N extends Number, X extends N> void test() {
                X x = (X) null
                m(false ? x : (X) null) // was NPE
            }
            test()
        '''
    }

    // GROOVY-10315
    @Test
    void testShouldUseMethodGenericType14() {
        for (args in ['m2(), c.m()', 'c.m(), m2()']) {
            assertScript """
                class C<T> {
                    def T m() {
                    }
                }
                def <X> X m2() {
                }
                def <Y> void m3(Y y1, Y y2) {
                }
                def <Z> void test(C<Z> c) {
                    m3($args)
                }
                test(new C<String>())
            """
        }
    }

    // GROOVY-10364
    @Test
    void testShouldUseMethodGenericType15() {
        assertScript '''
            class A<T> {
            }
            class B<T> {
                void m(A<T> a_of_t, T t) {
                }
            }
            class C<X, Y extends X> {
                void test() {
                    B<Y> b_of_y = new B<Y>()
                    b_of_y.m(new A<Y>(), (Y) null) // Cannot call B#m(A<Y extends X>, Y) with arguments [A<Y>, Y]
                }
            }
            new C<Number,Integer>().test()
        '''
    }

    // GROOVY-10648
    @Test
    void testShouldUseMethodGenericType16() {
        assertScript '''
            def <T extends Number> Set<T> test(Iterable<T> iterable) {
                final Set<T> result = new HashSet<>()
                iterable.forEach { result.add(it) }
                return result
            }
            def set = test([1,2.3])
            assert set.size() == 2
            assert 1 in set
        '''
    }

    // GROOVY-10725
    @Test
    void testShouldUseMethodGenericType17() {
        assertScript '''
            List<String> list = ['foo','bar']
            Set<Map<String,String>> set_of_maps = []
            set_of_maps.addAll(list.collectEntries { [it, it.toUpperCase()] })
            assert set_of_maps.first() == [foo: 'FOO', bar: 'BAR']
        '''
    }

    // GROOVY-5516
    @Test
    void testAddAllWithCollectionShouldBeAllowed() {
        assertScript '''import org.codehaus.groovy.transform.stc.ExtensionMethodNode
            List<String> list = ['a','b','c']
            Collection<String> strings = list.findAll { it }
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def dmt = node.rightExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                assert dmt.declaringClass.implementsInterface(LIST_TYPE)
                assert dmt instanceof ExtensionMethodNode == false
                assert dmt.name == 'addAll'
            })
            boolean r = list.addAll(strings)
        '''
    }

    @Test
    void testAddAllWithCollectionShouldNotBeAllowed() {
        shouldFailWithMessages '''
            List<String> list = ['a','b','c']
            Collection<Integer> numbers = (Collection<Integer>) [1,2,3]
            boolean r = list.addAll(numbers)
        ''',
            'Cannot call java.util.ArrayList#addAll(java.util.Collection<? extends java.lang.String>) with arguments [java.util.Collection<java.lang.Integer>]'
    }

    // GROOVY-5528
    @Test
    void testAssignmentToInterfaceFromUserClassWithGenerics() {
        assertScript '''
            class UserList<T> extends LinkedList<T> {}
            List<String> list = new UserList<String>()
        '''
    }

    // GROOVY-5559, GROOVY-10010
    @Test
    void testGStringInListShouldNotBeConsideredAsAString() {
        String base = '''import org.codehaus.groovy.ast.tools.WideningCategories.LowestUpperBoundClassNode as LUB
            def bar = 1
        '''

        assertScript base + '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).implementsInterface(LIST_TYPE)
                assert node.getNodeMetaData(INFERRED_TYPE).genericsTypes[0].type instanceof LUB
            })
            def list = ["foo", "$bar"]
        '''

        shouldFailWithMessages base + '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).implementsInterface(LIST_TYPE)
                assert node.getNodeMetaData(INFERRED_TYPE).genericsTypes[0].type instanceof LUB
            })
            List<String> list = ["foo", "$bar"]
        ''',
            'You are trying to use a GString in place of a String'

        shouldFailWithMessages base + '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE).implementsInterface(LIST_TYPE)
                assert node.getNodeMetaData(INFERRED_TYPE).genericsTypes[0].type == GSTRING_TYPE // single element means no LUB
            })
            List<String> list = ["$bar"]
        ''',
            'You are trying to use a GString in place of a String'

        shouldFailWithMessages base + '''
            void m(List<String> list) {}
            m(["foo", "$bar"])
        ''',
            'You are trying to use a GString in place of a String'
    }

    // GROOVY-5559, GROOVY-10010
    @Test
    void testGStringInMapShouldNotBeConsideredAsAString() {
        String base = 'def bar = 123'

        shouldFailWithMessages base + '''
            Map<String,String> map = [x:"foo", y:"$bar"]
        ''',
            'You are trying to use a GString in place of a String'

        shouldFailWithMessages base + '''
            void m(Map<?,String> map) {}
            m([x:"foo", y:"$bar"])
        ''',
            'You are trying to use a GString in place of a String'

        shouldFailWithMessages base + '''
            void m(Map<?,String> map) {}
            m(x:"foo", y:"$bar")
        ''',
            'You are trying to use a GString in place of a String'
    }

    // GROOVY-5559: related behaviour
    @Test
    void testGStringVsString() {
        assertScript '''
            int i = 1
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == GSTRING_TYPE
            })
            def s = "i=$i"
            assert s == 'i=1'
        '''
    }

    // GROOVY-5594
    @Test
    void testMapEntryUsingPropertyNotation() {
        assertScript '''
            Map.Entry<Date, Integer> entry = null

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == make(Date)
            })
            def k = entry?.key

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                assert node.getNodeMetaData(INFERRED_TYPE) == Integer_TYPE
            })
            def v = entry?.value
        '''
    }

    @Test
    void testInferenceFromMap() {
        assertScript '''
            Map<Date, Integer> map = [:]

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                Object type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == SET_TYPE
                       type = type.genericsTypes[0].type
                assert type == make(Map.Entry)
                assert type.genericsTypes[0].type == make(Date)
                assert type.genericsTypes[1].type == Integer_TYPE
            })
            def entries = map?.entrySet()
        '''
    }

    @Test
    void testInferenceFromListOfMaps() {
        assertScript '''
            List<Map<Date, Integer>> maps = []

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                Object type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == Iterator_TYPE
                       type = type.genericsTypes[0].type
                assert type == MAP_TYPE
                assert type.genericsTypes[0].type == make(Date)
                assert type.genericsTypes[1].type == Integer_TYPE
            })
            def iter = maps?.iterator()
        '''
    }

    @Test
    void testAssignNullMapWithGenerics() {
        assertScript '''
            Map<String, Integer> foo = null
            Integer result = foo?.get('a')
            assert result == null
        '''
    }

    @Test
    void testAssignNullListWithGenerics() {
        assertScript '''
            List<Integer> foo = null
            Integer result = foo?.get(0)
            assert result == null
        '''
    }

    @Test
    void testAssignNullListWithGenericsWithSequence() {
        assertScript '''
            List<Integer> foo = [1]
            foo = null
            Integer result = foo?.get(0)
            assert result == null
        '''
    }

    // GROOVY-10107
    @Test
    void testAssignNullTypeParameterWithUpperBounds() {
        assertScript '''
            class C<T extends Number> {
                void m() {
                    T n = null
                }
            }
            new C<Long>().m()
        '''
    }

    // GROOVY-10373
    @Test
    void testAssignNullTypeParameterWithUpperBounds2() {
        assertScript '''
            class A<I, E extends I>  {
                void bar(E y) { }
            }
            class B<T> {
            }
            class C<S extends B<Character>> {
                A<S, ? extends S> foo() {
                    (A<S, ? extends S>) null
                }
            }
            class D<I extends B<Character>> {
                void test() {
                    C<I> x = (C<I>) null
                    x?.foo()?.bar(null)
                }
            }
            new D<B<Character>>().test()
        '''
    }

    @Test
    void testMethodCallWithArgumentUsingNestedGenerics() {
        assertScript '''
           ThreadLocal<Map<Integer, String>> cachedConfigs = new ThreadLocal<Map<Integer, String>>()
           def configs = new HashMap<Integer, String>()
           cachedConfigs.set configs
        '''
    }

    // GROOVY-12319
    @Test
    void testInferDiamondUsingAIC() {
        assertScript '''
            Map<String,Date> map = new HashMap<>() {}
            assert map instanceof Map
        '''
    }

    // GROOVY-5614
    @Test
    void testInferDiamondForFields() {
        assertScript '''
            class Rules {
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def type = node.initialExpression.getNodeMetaData(INFERRED_TYPE)
                    assert type == make(HashMap)
                    assert type.genericsTypes.length == 2
                    assert type.genericsTypes[0].type == Integer_TYPE
                    assert type.genericsTypes[1].type == make(Date)
                })

                final Map<Integer, Date> bindings1  = new HashMap<>();
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def type = node.initialExpression.getNodeMetaData(INFERRED_TYPE)
                    assert type == make(HashMap)
                    assert type.genericsTypes.length == 2
                    assert type.genericsTypes[0].type == STRING_TYPE
                    assert type.genericsTypes[1].type == STRING_TYPE
                })
                final Map<String, String> bindings2 = new HashMap<>();
            }
            def r = new Rules()

            r.bindings1[3] = new Date()
            assert r.bindings1.containsKey(3)

            r.bindings2['a'] = 'A'
            r.bindings2.put('b', 'B')
        '''
    }

    @Test
    void testInferDiamondForAssignment() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == STRING_TYPE
                assert type.genericsTypes[1].type == STRING_TYPE
                type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == STRING_TYPE
                assert type.genericsTypes[1].type == STRING_TYPE
            })
            Map<String, String> map = new HashMap<>()
        '''
    }

    @Test
    void testInferDiamondForAssignmentWithDates() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def DATE = make(Date)
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
                type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
            })
            Map<Date, Date> map = new HashMap<>()
        '''
    }

    @Test
    void testInferDiamondForAssignmentWithDatesAndIllegalKeyUsingPut() {
        shouldFailWithMessages '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def DATE = make(Date)
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
                type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
            })
            Map<Date, Date> map = new HashMap<>()
            map.put(123, new Date())
        ''',
            'Cannot call java.util.HashMap#put(java.util.Date, java.util.Date) with arguments [int, java.util.Date]'
    }

    @Test
    void testInferDiamondForAssignmentWithDatesAndIllegalKeyUsingSquareBracket() {
        shouldFailWithMessages '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def DATE = make(Date)
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
                type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
            })
            Map<Date, Date> map = new HashMap<>()
            map[123] = new Date()
        ''',
            'Cannot call <K,V> org.codehaus.groovy.runtime.DefaultGroovyMethods#putAt(java.util.Map<K, V>, K, V) with arguments [java.util.HashMap<java.util.Date, java.util.Date>, int, java.util.Date]'
    }

    @Test
    void testInferDiamondForAssignmentWithDatesAndIllegalValueUsingPut() {
        shouldFailWithMessages '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def DATE = make(Date)
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
                type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
            })
            Map<Date, Date> map = new HashMap<>()
            map.put(new Date(), 'foo')
        ''',
            'Cannot call java.util.HashMap#put(java.util.Date, java.util.Date) with arguments [java.util.Date, java.lang.String]'
    }

    @Test
    void testInferDiamondForAssignmentWithDatesAndIllegalValueUsingSquareBracket() {
        shouldFailWithMessages '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def DATE = make(Date)
                def type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
                type = node.rightExpression.getNodeMetaData(INFERRED_TYPE)
                assert type == make(HashMap)
                assert type.genericsTypes.length == 2
                assert type.genericsTypes[0].type == DATE
                assert type.genericsTypes[1].type == DATE
            })
            Map<Date, Date> map = new HashMap<>()
            map[new Date()] = 'foo'
        ''',
            'Cannot call <K,V> org.codehaus.groovy.runtime.DefaultGroovyMethods#putAt(java.util.Map<K, V>, K, V) with arguments [java.util.HashMap<java.util.Date, java.util.Date>, java.util.Date, java.lang.String]'
    }

    @Test
    void testCallMethodWithParameterizedArrayList() {
        assertScript '''
            class MyUtility {
                def methodOne() {
                    def someFiles = new ArrayList<File>()
                    def someString = ''
                    methodTwo someString, someFiles
                }

                def methodTwo(String s, List<File> files) {}
            }
            new MyUtility()
        '''
    }

    @Test
    void testGenericTypeArrayOfDGMMethod() {
        assertScript '''
            int[] arr = [0,1,2,3]
            assert arr.findAll() == [1,2,3]
        '''
    }

    // GROOVY-5617
    @Test
    void testIntermediateListAssignmentOfGStrings() {
        assertScript '''
            def test() {
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def type = node.getNodeMetaData(INFERRED_TYPE)
                    assert type.implementsInterface(LIST_TYPE)
                    assert type.genericsTypes.length == 1
                    assert type.genericsTypes[0].type == GSTRING_TYPE
                })
                List<GString> dates = ["${new Date()-1}", "${new Date()}", "${new Date()+1}"]
                dates*.toUpperCase()
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    def type = node.getNodeMetaData(INFERRED_TYPE)
                    assert type.implementsInterface(LIST_TYPE)
                    assert type.genericsTypes.length == 1
                    assert type.genericsTypes[0].type == GSTRING_TYPE
                })
                List<GString> copied = []
                copied.addAll(dates)
                List<String> upper = copied*.toUpperCase()
            }
            test()
        '''
    }

    // GROOVY-5650
    @Test
    void testRegressionInGenericsTypeInference() {
        assertScript '''import groovy.transform.stc.GenericsSTCTest.JavaClassSupport as JavaClass
            List<JavaClass.StringContainer> containers = new ArrayList<>();
            containers.add(new JavaClass.StringContainer());
            List<String> strings = JavaClass.unwrap(containers);
        '''
    }

    // GROOVY-7549, GROOVY-9847
    @Test
    void testRegressionInGenericsTypeInference2() {
        assertScript '''
            class Test {
                @groovy.transform.ToString(excludes='children')
                private static class TreeAttr {
                    String name
                    Integer val = 0
                    List<TreeAttr> children = []
                }

                static main(args) {
                    new Test().test(1)
                }

                void test(Integer count) {
                    TreeAttr root = new TreeAttr(name:'foo')
                    List<TreeAttr> collector = root.children

                    for (name in ['bar','baz']) { // tokens in a path
                        def item = collector.find { it.name == name }
                        if (!item) {
                            item = new TreeAttr(name: name)
                            collector.add(item)
                        }
                        collector = item.children
                        if (count) item.val += count
                    }
                }
            }
        '''
    }

    // In Groovy, we do not throw warnings (in general) and in that situation, not for unchecked
    // assignments like in Java
    // In the following test, the LHS of the assignment uses generics, while the RHS does not.
    // As we have the concept of flow typing too, we are facing a problem: what inferred type is the RHS?
    @Test
    void testUncheckedAssignment() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                Object type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == LIST_TYPE
                assert type.isUsingGenerics()
                Object args = type.genericsTypes
                assert args.length == 1
                assert args[0].type == STRING_TYPE
            })
            List<String> list = (List) null
        '''
    }

    @Test
    void testUncheckedAssignmentWithSuperInterface() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                Object type = node.getNodeMetaData(INFERRED_TYPE)
                assert type == LIST_TYPE
                Object args = type.genericsTypes
                assert args != null
                assert args.length == 1
                assert args[0].type == STRING_TYPE
            })
            Iterable<String> list = (List) null
        '''
    }

    // GROOVY-5692, GROOVY-10006
    @Test
    void testCompatibleArgumentsForPlaceholders1() {
        assertScript '''
            def <T> T test(T one, T two) { }
            def result = test(1,"II")
        '''
        assertScript '''
            def <T> T test(T one, T two, T three) { }
            def result = test(1,"II",Class)
        '''
        assertScript '''
            def <T extends Number> T test(T one, T two) { }
            def result = test(1L,2G)
        '''
    }

    // GROOVY-5692
    @Test
    void testCompatibleArgumentsForPlaceholders2() {
        assertScript '''
            def <T> void test(T one, List<T> many) { }
            test(1,[2,3])
        '''
        assertScript '''
            def <T> void test(T one, List<? extends T> many) { }
            test(1,["II","III"])
        '''
    }

    // GROOVY-10220
    @Test
    void testCompatibleArgumentsForPlaceholders3() {
        assertScript '''
            class C<S, T extends Number> {
            }
            class D<T> {
                C<? extends T, Integer> f
                D(C<? extends T, Integer> p) {
                    f = p
                }
            }

            assert new D<String>(null).f == null
        '''
    }

    // GROOVY-10235
    @Test
    void testCompatibleArgumentsForPlaceholders4() {
        assertScript '''
            import static java.util.concurrent.ConcurrentHashMap.newKeySet

            void accept(Collection<Integer> integers) {
                assert integers
            }

            Set<Integer> integers = newKeySet()
            integers.add(42)
            accept(integers)
        '''
    }

    @Test
    void testCompatibleArgumentsForPlaceholders5() {
        assertScript '''
            def <X> X foo(X x) {
            }
            def <Y> Y bar() {
            }
            def <Z> void baz() {
                this.<Z>foo(bar())
            }
            this.<String>baz()
        '''
    }

    // GROOVY-10482
    @Test
    void testCompatibleArgumentsForPlaceholders6() {
        for (it in ['', 'def', 'public', 'static', '@Deprecated']) {
            assertScript """
                class Foo<X> {
                    Foo(X x) {
                    }
                }
                $it <Y> Y bar() {
                }
                $it <Z> void baz() {
                    new Foo<Z>(bar()) // Cannot call Foo#<init>(Z) with arguments [#Y]
                }
                this.<String>baz()
            """
        }
    }

    // GROOVY-10499
    @Test
    void testCompatibleArgumentsForPlaceholders7() {
        for (it in ['?', 'Y', '? extends Y']) {
            assertScript """
                class Foo<X> {
                    Foo(X x) {
                    }
                }
                class Bar<Y> {
                    Bar(Foo<${it}> foo, Y y) {
                    }
                    Y baz(Y y) {
                    }
                }
                def <Z> void test(Z z = null) {
                    new Bar<>(new Foo<Z>(z), z).baz(z) // Cannot find matching method Bar#baz(Z)
                }
                test()
            """
        }
    }

    // GROOVY-10100
    @Test
    void testCompatibleArgumentsForPlaceholders8() {
        assertScript '''
            import java.util.function.Function

            class C<T> {
                T m(Object... args) {
                }
            }
            def <T extends Number> void test() {
                C<T> c = new C<>()
                Function<String[], T> f = c::m
                T t = f.apply(new String[]{"string"}) // Cannot assign value of type java.lang.String[] to variable of type T
            }
            test()
        '''
    }

    // GROOVY-10115
    @Test
    void testCompatibleArgumentsForPlaceholders9() {
        assertScript '''
            class C<X, T extends X> {
                T t
                C(T t) {
                    this.t = t
                }
            }
            new C(null)
        '''
    }

    // GROOVY-10116
    @Test
    void testCompatibleArgumentsForPlaceholders10() {
        assertScript '''
            class Foo<X,T> {
                Foo(Bar<X,T> bar) {
                }
            }
            class Bar<X,T> {
            }
            class Baz<T> {
                void test() {
                    Foo<T,Long> x = new Foo<T,Long>(new Bar<T,Long>()) // Cannot call Foo#<init>(Bar<T,Long>) with arguments [Bar<T,Long>]
                }
            }
            new Baz().test()
        '''
    }

    // GROOVY-10153
    @Test
    void testCompatibleArgumentsForPlaceholders11() {
        for (t in ['A', 'B', 'C']) {
            assertScript """
                class A {}
                class B extends A {}
                class C extends B {}
                class Foo<T extends A> {}

                Foo<? super C> foo = new Foo<$t>()
                //  ^ lower bound is C (explicit); upper bound is A (implicit)
            """
        }
    }

    // GROOVY-10270
    @Test
    void testCompatibleArgumentsForPlaceholders12() {
        assertScript '''import java.util.function.*
            void a(Function<Number,Byte> fn) { }
            class B {
                B(Function<Number,Byte> fn) { }
            }
            class C<T> {
                C(T t) { }
            }

            a({ Number x -> x.byteValue() })
            new B({ Number x -> x.byteValue() })
            new C<Function<Number,Byte>>({ Number x -> x.byteValue() } as Function<Number,Byte>)
            new C<Function<Number,Byte>>({ Number x -> x.byteValue() }                         )
        '''
    }

    // GROOVY-11003
    @Test
    void testCompatibleArgumentsForPlaceholders13() {
        assertScript '''
            def <T> void m(Integer x, java.util.List<T>... lists) {
            }
            void test(java.util.List<Integer> p) {
                m(1, p)
                m(2)
            }

            test([1,2,3])
        '''
    }

    @Test
    void testIncompatibleArgumentsForPlaceholders1() {
        shouldFailWithMessages '''
            def <T extends Number> T test(T one, T two) { }
            test(1,"II")
        ''',
            '#test(int, java.lang.String). Please check if the declared type is correct and if the method exists.'
    }

    // GROOVY-7720
    @NotYetImplemented
    @Test
    void testIncompatibleArgumentsForPlaceholders2() {
        shouldFailWithMessages '''
            class Consumer<T> {
                <U> void accept(U param) {
                    T local = param
                }
            }
        ''',
            'Cannot assign value of type U to variable of type T'

        shouldFailWithMessages '''
            class Converter<T, U> {
                U convert(T param) {
                    return param
                }
            }
        ''',
            'Cannot return value of type T for method returning U'

        shouldFailWithMessages '''
            class C<X, Y> {
            }
            def <X extends C<Number, String>> X[] m() {
                new X[]{new C<Object, String>()}
            }
        ''',
            'Cannot convert from C<java.lang.Object, java.lang.String> to X'
    }

    // GROOVY-9902: incomplete generics should not stop type checking
    @Test
    void testIncompatibleArgumentsForPlaceholders3() {
        shouldFailWithMessages '''
            class Holder<Unknown> {
                TypedProperty<Number, Unknown> numberProperty = prop(Number)
                TypedProperty<String, Unknown> stringProperty = prop(String)

                def <T> TypedProperty<T, Unknown> prop(Class<T> clazz) {
                    return new TypedProperty<T, Unknown>(clazz: clazz)
                }

                // Note: type argument of Holder cannot be supplied to value attribute of @DelegatesTo
                def <T> T of(@DelegatesTo(value=Holder, strategy=Closure.DELEGATE_FIRST) Closure<T> c) {
                    this.with(c)
                }
            }

            class TypedProperty<X, Y> {
                Class<X> clazz

                void eq(X x) {
                    assert x.class == clazz : "x.class is ${x.class} not ${clazz}"
                }
            }

            void test(Holder<Object> h) {
                h.stringProperty.eq("${0}") // STC error
                h.of { // <-- 2nd type parameter discarded
                    stringProperty.eq(1234) // expect STC error
                    numberProperty.eq("xx") // expect STC error
                }
            }

            test(new Holder<Object>())
        ''',
            'Cannot call TypedProperty#eq(java.lang.String) with arguments [groovy.lang.GString]',
            'Cannot call TypedProperty#eq(java.lang.String) with arguments [int]',
            'Cannot call TypedProperty#eq(java.lang.Number) with arguments [java.lang.String]'
    }

    // GROOVY-5748
    @Test
    void testPlaceholdersAndWildcards() {
        assertScript '''
            interface IStack<T> {
                INonEmptyStack<T, ? extends IStack<T>> push(T x)
            }

            interface IEmptyStack<T> extends IStack<T> {
                INonEmptyStack<T, IEmptyStack<T>> push(T x)
            }

            interface INonEmptyStack<T, TStackBeneath extends IStack<T>> extends IStack<T> {
                T getTop()

                TStackBeneath pop()

                INonEmptyStack<T, INonEmptyStack<T, TStackBeneath>> push(T x)
            }

            class EmptyStack<T> implements IEmptyStack<T> {
                INonEmptyStack<T, IEmptyStack<T>> push(T x) {
                    new NonEmptyStack<T, IEmptyStack<T>>(x, this)
                }
            }

            class NonEmptyStack<T, TStackBeneath extends IStack<T>>
                    implements INonEmptyStack<T, TStackBeneath> {
                private final TStackBeneath stackBeneathTop;
                private final T top

                NonEmptyStack(T top, TStackBeneath stackBeneathTop) {
                    this.top = top
                    this.stackBeneathTop = stackBeneathTop
                }

                T getTop() {
                    top
                }

                TStackBeneath pop() {
                    stackBeneathTop
                }

                INonEmptyStack<T, INonEmptyStack<T, TStackBeneath>> push(T x) {
                    new NonEmptyStack<T, INonEmptyStack<T, TStackBeneath>>(x, this)
                }
            }

            final IStack<Integer> stack = new EmptyStack<Integer>()

            def oneInteger = stack.push(1)
            assert oneInteger.getTop() == 1

            def twoIntegers = stack.push(1).push(2)
            assert twoIntegers.getTop() == 2

            def oneIntegerAgain = stack.push(1).push(2).pop()
            assert oneIntegerAgain.getTop() == 1 // Cannot find matching method IStack#getTop()
        '''
    }

    // GROOVY-5758
    @Test
    void testShouldNotForbidAssignmentToString() {
        assertScript '''
            class A {
                public String foo
            }
            new A().foo = new ArrayList()
        '''
    }

    // GROOVY-5735
    @Test
    void testCorrespondingParameterType() {
        assertScript '''
            public <T> void someMethod (java.lang.Class<T> clazz, T object) {}

            void method() {
                List<String> list = null
                someMethod(java.util.List.class, list)
            }

            method()
        '''
    }

    @Test
    void testCorrectlyBoundedByWildcardGenericParameterType() {
        assertScript '''
            class Foo {
                static <T extends List<?>> void bar(T a) {}
            }
            Foo.bar(['abc'])
        '''
    }

    @Test
    void testCorrectlyBoundedByExtendsGenericParameterType1() {
        assertScript '''
            class Foo {
                static <T extends List<? extends CharSequence>> void bar(T a) {}
            }
            Foo.bar(['abc'])
        '''
    }

    // GROOVY-8960
    @Test
    void testCorrectlyBoundedByExtendsGenericParameterType2() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'aJavaClass.java')
            a.write '''
                import java.io.Serializable;
                public class aJavaClass<A extends Serializable>  {
                    public static <A extends Serializable> aJavaClass<A> create(A a) {
                        return new aJavaClass<>(a);
                    }
                    private aJavaClass(A a) {
                    }
                    public enum anEnum {
                        entry1;
                    }
                }
            '''
            def b = new File(parentDir, 'aGroovyClass.groovy')
            b.write '''
                import aJavaClass
                class aGroovyClass {
                    static main(args) {
                        def out = aJavaClass.create(aJavaClass.anEnum.entry1)
                        assert out != null
                    }
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            loader.loadClass('aGroovyClass').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    @Test
    void testCorrectlyBoundedBySuperGenericParameterType1() {
        assertScript '''
            class Foo {
                static <T extends List<? super CharSequence>> void bar(T a) {}
            }
            Foo.bar([new Object()])
        '''
    }

    // GROOVY-8034
    @Test
    void testCorrectlyBoundedBySuperGenericParameterType2() {
        assertScript '''
            class A<I, O> {
                def <IO extends A<? super O, ?>> IO andThen(IO next) { next }
            }

            def a1 = new A<String , Integer>()
            def a2 = new A<Integer, Double >()
            def a3 = new A<Double , String >()
            def a4 = new A<String , Double >()
            def a5 = new A<Number , Object >()

            a1.andThen(a2)
            a2.andThen(a3)
            a3.andThen(a4)
            a4.andThen(a5)

            a1.andThen(a2)
                .andThen(a3)
                .andThen(a4)
                .andThen(a5)
        '''
    }

    @Test
    void testCorrectlyBoundedByExtendsPlaceholderParameterType() {
        assertScript '''
            class Foo {
                static <T extends List<? extends CharSequence>> void bar(T a) {}
            }
            class Baz {
                static <T extends List<? extends String>> void qux(T a) {
                    Foo.bar(a)
                }
            }
            Baz.qux(['abc'])
        '''
    }

    @Test
    void testCorrectlyBoundedBySuperPlaceholderParameterType() {
        assertScript '''
            class Foo {
                static <T extends List<? super CharSequence>> void bar(T a) {}
            }
            class Baz {
                static <T extends List<? super Object>> void qux(T a) {
                    Foo.bar(a)
                }
            }
            Baz.qux([new Object()])
        '''
    }

    @Test
    void testCorrectlyBoundedSubtypeGenericParameterType() {
        assertScript '''
            class Foo {
                static <T extends Collection<? extends CharSequence>> void bar(T a) {}
            }
            Foo.bar(['abc'])
        '''
    }

    // GROOVY-10365
    @Test
    void testCorrectlyBoundedTypeParameterTypeArgument() {
        assertScript '''
            interface I {
            }
            class A<T extends Number, Y> implements I {
                double m(Integer i) {
                    i.doubleValue()
                }
            }
            class B<T extends I> {
                public int f
                double test(A<Float, ? extends T> a) { // "T" is re-purposed
                    a.m(f) // Cannot call A#m(java.lang.Integer) with arguments [int]
                }
            }
            double result = new B<I>(f:2).test(new A<>())
            assert result == 2.0d
        '''
    }

    // GROOVY-10588
    @Test
    void testOutOfBoundsByUnboundedGenericParameterType() {
        shouldFailWithMessages '''
            Map<String,?> one = [:]
            Map<String,?> getTwo() { [:] }
            def one_plus_two = one + two // <K,V> Map<K,V> plus(Map<K,V> left, Map<K,V> right)
        ''',
            'Cannot call <K,V> org.codehaus.groovy.runtime.DefaultGroovyMethods#plus(java.util.Map<K, V>, java.util.Map<K, V>)' +
                ' with arguments [java.util.LinkedHashMap<java.lang.String, ?>, java.util.Map<java.lang.String, ?>]'
    }

    @Test
    void testOutOfBoundsByExtendsGenericParameterType1() {
        shouldFailWithMessages '''
            class Foo {
                static <T extends List<? extends CharSequence>> void bar(T a) {}
            }
            Foo.bar([new Object()])
        ''',
            'Cannot call <T extends java.util.List<? extends java.lang.CharSequence>> Foo#bar(T) with arguments [java.util.ArrayList<java.lang.Object>]'
    }

    @Test
    void testOutOfBoundsByExtendsGenericParameterType2() {
        shouldFailWithMessages '''
            class Foo {
                static <T extends List<? extends CharSequence>> void bar(T list) {}
            }
            def <U extends List<Object>> void baz(U list) {
                Foo.bar(list)
            }
        ''',
            'Cannot call <T extends java.util.List<? extends java.lang.CharSequence>> Foo#bar(T) with arguments [U]'
    }

    // GROOVY-8084
    @Test
    void testOutOfBoundsByExtendsGenericParameterType3() {
        shouldFailWithMessages '''
            class Foo {
                static m(List<? extends Serializable> list) {
                    list.add('string')
                }
            }
            Foo.bar(new ArrayList<Integer>())
        ''',
            'Cannot call java.util.List#add(capture-of ? extends java.io.Serializable) with arguments [java.lang.String]',
            'Cannot find matching method java.lang.Class#bar(java.util.ArrayList<java.lang.Integer>) or static method Foo#bar(java.util.ArrayList<java.lang.Integer>)'
    }

    // GROOVY-9074
    @Test
    void testOutOfBoundsByExtendsGenericParameterType4() {
        shouldFailWithMessages '''
            import java.awt.Canvas
            abstract class Shape {
                abstract void draw(Canvas c)
            }
            class Circle extends Shape {
                private int x, y, radius
                @Override void draw(Canvas c) {}
            }
            class Rectangle extends Shape {
                private int x, y, width, height
                @Override void draw(Canvas c) {}
            }

            void addRectangle(List<? extends Shape> shapes) {
                shapes.add(0, new Rectangle())
            }
        ''',
            'Cannot call java.util.List#add(int, capture-of ? extends Shape) with arguments [int, Rectangle]'
    }

    @Test
    void testNotOutOfBoundsBySuperGenericParameterType() {
        assertScript '''
            import java.awt.Canvas
            abstract class Shape {
                abstract void draw(Canvas c)
            }
            class Circle extends Shape {
                private int x, y, radius
                @Override void draw(Canvas c) {}
            }
            class Rectangle extends Shape {
                private int x, y, width, height
                @Override void draw(Canvas c) {}
            }

            void addRectangle(List<? super Shape> shapes) {
                shapes.add(0, new Rectangle())
            }

            List<Shape> list = []
            addRectangle(list)

            assert list.size() == 1
            assert list.get(0) instanceof Rectangle
        '''
    }

    @Test
    void testOutOfBoundsBySuperGenericParameterType1() {
        shouldFailWithMessages '''
            class Foo {
                static <T extends List<? super CharSequence>> void bar(T a) {}
            }
            Foo.bar(['abc'])
        ''',
            'Cannot call <T extends java.util.List<? super java.lang.CharSequence>> Foo#bar(T) with arguments [java.util.ArrayList<java.lang.String>]'
    }

    @Test
    void testOutOfBoundsBySuperGenericParameterType2() {
        shouldFailWithMessages '''
            class Foo {
                static <T extends List<? super CharSequence>> void bar(T list) {}
            }
            def <U extends List<String>> void baz(U list) {
                Foo.bar(list)
            }
        ''',
            'Cannot call <T extends java.util.List<? super java.lang.CharSequence>> Foo#bar(T) with arguments [U]'
    }

    // GROOVY-5721
    @Test
    void testExtractComponentTypeFromSubclass() {
        assertScript '''
            class MyList extends ArrayList<Double> {}

            List<Double> list1 = new ArrayList<Double>()
            list1 << 0.0d

            // OK
            Double d1 = list1.get(0)

            //---------------------------

            List<Double> list2 = new MyList()
            list2 << 0.0d

            //Groovyc: [Static type checking] - Cannot assign value of type java.lang.Object to variable of type java.lang.Double
            Double d2 = list2.get(0)

            //---------------------------

            MyList list3 = new MyList()
            list3 << 0.0d

            //Groovyc: [Static type checking] - Cannot assign value of type java.lang.Object to variable of type java.lang.Double
            Double d3 = list3.get(0)
        '''
    }

    // GROOVY-5724
    @Test
    void testJUnitHamcrest() {
        assertScript '''
            public class Matcher<T> {}
            public <T> void assertThat(T obj, Matcher<T> matcher) {}
            public <T> Matcher<T> notNullValue() {}
            String result = '12345'.substring(2)
            // assert
            assertThat(result, notNullValue())
        '''
    }

    // GROOVY-8103
    @Test
    void testJUnitFestAssert() {
        assertScript '''
            import static Fluent.*
            import Util.Ours

            class Fluent {
                static FluentAPI  fluent(String s) { return new FluentAPI() }
                static <T extends FluentExtension> T fluent(T t) { return t }
            }

            class FluentAPI {
                FluentAPI isEqualTo(String s) { return this }
            }

            interface FluentExtension {
            }

            class Util {
                static class Ours implements FluentExtension {
                    Ours isSimilarTo(String json) { return this }
                }
                static Ours factory(String json) { new Ours() }
            }

            void test() {
                fluent('string').isEqualTo('x') // fine
                fluent(new Ours()).isSimilarTo('') // fine
                fluent(Util.factory('{}')).isSimilarTo('{"key":"val"}') // STC error
            }

            test()
        '''
    }

    // GROOVY-5836
    @Test
    void testShouldFindMethodEvenIfUsingGenerics() {
        assertScript '''
            class Test<T> {
                void transform(boolean passThroughNulls, Closure<T> mapper) {}
                void transformAll(boolean passThroughNulls, Closure<T>... mappers) {
                    for (m in mappers) {
                        transform passThroughNulls, m
                    }
                }
            }
            new Test()
        '''
    }

    // GROOVY-10166
    @Test
    void testShouldFindMethodEvenWithRepeatNames1() {
        assertScript '''
            abstract class A<T extends C> {
                T getC() {
                }
                Map toMap() {
                    c.getMap(this)
                }
            }

            class C<T extends A> {
                Map getMap(T a) {
                }
            }

            new C()
        '''
    }

    // GROOVY-10049, GROOVY-10166
    @Test
    void testShouldFindMethodEvenWithRepeatNames2() {
        assertScript '''
            abstract class A<T extends C> {
                T getC() {
                }
            }

            class C<T extends A> {
                T get() {
                    A a = null
                    (T) a.c.get(1)
                }
                T get(int i) {
                }
            }

            new C()
        '''
    }

    // GROOVY-10196
    @Test
    void testShouldFindMethodEvenWithRepeatNames3() {
        assertScript '''
            interface M<K,V> {
            }
            interface MM<K,V> extends M<K,List<V>> {
                void add(K key, V val)
            }
            class MMA<K,V> implements MM<K,V> {
                @Override
                void add(K key, V val) {
                }
            }
            class LMM<K,V> extends MMA<K,V> {
            }

            MM<String,String> map = new LMM<>()
            map.add('foo','bar')
        '''
    }

    // GROOVY-10322
    @Test
    void testShouldFindMethodEvenWithRepeatNames4() {
        assertScript '''
            class C<T> {
                def <T> T m(T t) { // this T hides T from C<T>
                    return t
                }
            }
            int x = new C<String>().m(1) // no error, param and return types are `int` not `String`
            assert x == 1
        '''
    }

    // GROOVY-10337
    @Test
    void testShouldFindMethodEvenWithRepeatNames5() {
        assertScript '''
            class C<X,Y> {
                C(C<Y,? extends Y> that) {
                }
            }
            def <T> void test() {
                new C<Number,T>((C<T,T>)null) // cannot call ctor with argument C<T,T>
            }
        '''
    }

    // GROOVY-5893
    @Test
    void testPlusInClosure1() {
        for (type in ['def', 'var', 'Object', 'Number', 'Integer', 'Comparable']) {
            assertScript """
                List<Integer> list = [1, 2, 3]

                int sum = 0
                list.each { int i -> sum = sum + i }
                assert sum == 6

                sum = 0
                list.each { int i -> sum += i }
                assert sum == 6

                $type  sumViaInject = list.inject(0, { int x, int y -> x + y })
                //     ^^^^^^^^^^^^ T ^^^^ E[]    ^ U      ^ T    ^ E  ^^^^^ V
                assert sumViaInject == 6
            """
        }
    }

    // GROOVY-5893, GROOVY-7934
    @Test
    void testPlusInClosure2() {
        for (type in ['def', 'var', 'Object', 'String', 'Serializable']) {
            assertScript """
                String[] array = ['1', '2', '3']
                $type  joinViaInject = array.inject(0, { x,y -> (x + ',' + y) })
                //                     integer or string ^ ^ string
                assert joinViaInject == '0,1,2,3'
            """
        }
    }

    // GROOVY-10320
    @Test
    void testPlusOverride() {
        assertScript '''
            interface I<T extends I> {
              T plus(T t_aka_i)
            }
            @groovy.transform.TupleConstructor(defaults=false)
            class C implements I<C> {
                final BigDecimal n
                @Override
                C plus(C c) {
                    if (!c) return this
                    new C((n ?: 0.0) + (c.n ?: 0.0))
                }
            }

            def <X extends I<X>> X test(List<X> items) {
                X total = null
                for (it in items) {
                    if (!total)
                        total = it
                    else
                        total += it // Cannot call X#plus(T) with arguments [X]
                }
                total
            }

            def total = test([new C(1.1), new C(2.2)])
            assert total.n == 3.3
        '''
    }

    @Test
    void testNoStackOverflow() {
        assertScript '''
            class Element {
              Iterator<List<Element>> multi() {
                [ [ ] ].iterator()
              }
            }
            new Element()
        '''
    }

    // GROOVY-9822
    @Test
    void testNoStackOverflow2() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Types.java')
            a.write '''
                import java.io.*;
                import java.util.*;

                // from org.apache.tinkerpop:gremlin-core:3.4.8

                interface TraversalStrategy<S extends TraversalStrategy> extends Serializable, Comparable<Class<? extends TraversalStrategy>> {
                    interface VerificationStrategy extends TraversalStrategy<VerificationStrategy> {
                    }
                }
                abstract class AbstractTraversalStrategy<S extends TraversalStrategy> implements TraversalStrategy<S> {
                }
                abstract // don't want to implement Comparable
                class ReadOnlyStrategy extends AbstractTraversalStrategy<TraversalStrategy.VerificationStrategy>
                        implements TraversalStrategy.VerificationStrategy {
                    static ReadOnlyStrategy instance() { return null; }
                }

                interface TraversalSource extends Cloneable, AutoCloseable {
                    default TraversalSource withStrategies(TraversalStrategy... strategies) {
                        return null;
                    }
                }
                abstract // don't want to implement AutoCloseable
                class GraphTraversalSource implements TraversalSource {
                    @Override
                    public GraphTraversalSource withStrategies(TraversalStrategy... strategies) {
                        return (GraphTraversalSource) TraversalSource.super.withStrategies(strategies);
                    }
                }
                class Graph {
                    public <C extends TraversalSource> C traversal(Class<C> c) {
                        return null;
                    }
                    public GraphTraversalSource traversal() {
                        return null;
                    }
                }
            '''
            def b = new File(parentDir, 'Script.groovy')
            b.write '''
                GraphTraversalSource test(Graph graph) {
                    def strategy = ReadOnlyStrategy.instance()
                    graph.traversal().withStrategies(strategy)
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-11770
    @Test
    void testNoStackOverflow3() {
        // Cycle through a wrapper type: LUB(B, D) needs LUB(W<B>, W<D>),
        // which needs LUB(B, D) again. Caught by the in-flight LUB pair guard.
        assertScript '''
            class A<T> {}
            class W<T> {}
            class B extends A<W<B>> {}
            class D extends A<W<D>> {}

            @groovy.transform.TypeChecked
            def test(boolean f) {
                def x = f ? new B() : new D()
                x.class.name
            }
            assert test(true) == 'B'
        '''
    }

    // GROOVY-11022
    @Test
    void testNoStackOverflow4() {
        // F-bounded type parameter with self-reference inside a `? super` wildcard
        assertScript '''
            class C<K, V> {
                public static <K extends Comparable<? super K>, V> C<K, V> m(K k, V v) {
                    new C<K, V>()
                }
            }
            class Main {
                @groovy.transform.TypeChecked
                static test() {
                    C.<Integer, Integer>m(null, 1)
                }
            }
            Main.test()
        '''

        // self-reference inside a `? extends` wildcard
        assertScript '''
            class Self implements Iterable<Self> {
                Iterator<Self> iterator() { Collections.emptyIterator() }
            }
            class C<K> {
                public static <K extends Iterable<? extends K>> C<K> m(K k) {
                    new C<K>()
                }
            }
            @groovy.transform.TypeChecked
            void test() {
                C.<Self>m(null)
            }
            test()
        '''
    }

    @Test
    void testRegressionInConstructorCheck() {
        assertScript '''
            new ArrayList(['a','b','c'].collect { String it -> it.toUpperCase()})
        '''
    }

    @Test
    void testReturnTypeInferenceWithMethodUsingWildcard() {
        assertScript '''
            public Object createInstance(Class<?> projectComponentClass, String foo) { projectComponentClass.newInstance() }
            createInstance(LinkedList, 'a')
        '''
    }

    // GROOVY-6051
    @Test
    void testGenericsReturnTypeInferenceShouldNotThrowNPE() {
        assertScript '''
            class Bar {
              public static List<Date> bar(List<Date> dummy) {}
            }
            class Foo extends Bar {
                static public Date genericItem() {
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        Object type = node.getNodeMetaData(INFERRED_TYPE)
                        assert type == LIST_TYPE
                        assert type.genericsTypes[0].type == make(Date)
                    })
                    def res = bar(null)

                    res[0]
                }
            }
            new Foo()
        '''
    }

    // GROOVY-6035
    @Test
    void testReturnTypeInferenceWithClosure() {
        assertScript '''import org.codehaus.groovy.ast.expr.ClosureExpression
            class CTypeTest {
                static test(String[] args) {
                    // Cannot assign value of type Object to variable of type CTypeTest
                    @ASTTest(phase=INSTRUCTION_SELECTION,value={
                        def cl = node.rightExpression.arguments[0]
                        assert cl instanceof ClosureExpression
                        def type = cl.getNodeMetaData(INFERRED_TYPE)
                        assert type == CLOSURE_TYPE
                        assert type.isUsingGenerics()
                        assert type.genericsTypes
                        assert type.genericsTypes[0].type.name == 'CTypeTest'

                        type = node.getNodeMetaData(INFERRED_TYPE)
                        assert type.name == 'CTypeTest'
                    })
                    def s1 = cache {
                        new CTypeTest()
                    }
                    CTypeTest s2 = cache {
                        new CTypeTest()
                    }
                }
                static <T> T cache(Closure<T> closure) {
                    return closure.call();
                }
            }
            1
        '''
    }

    // GROOVY-10557
    @Test
    void testReturnTypeInferenceWithClosure2() {
        assertScript '''
            import java.util.function.Function
            class C {
                def <T> T m(Function<Reader,T> function)  {
                    new StringReader("").withCloseable { reader ->
                        function.apply(reader)
                    }
                }
            }
            Object result = new C().m { it.text.empty }
            //                          ^^ StringReader
            assert result == Boolean.TRUE
        '''
    }

    // GROOVY-10436
    @Test
    void testReturnTypeInferenceWithClosure3() {
        String method = '''import java.util.function.BiConsumer

            def <T> BiConsumer<String, List<T>> m(BiConsumer<String, ? super T> consumer) {
                return (String text, List<T> list) -> {
                    for (T item : list) consumer.accept(text, item)
                }
            }
        '''
        assertScript method + '''
            this.<Number>m { string, number -> number.toBigDecimal() }
        '''
        assertScript method + '''
            // the only type witness for T is the closure parameter
            m { string, Number number -> number.toBigDecimal() }
        '''
    }

    // GROOVY-10699
    @Test
    void testReturnTypeInferenceWithClosure4() {
        for (type in ['Function<T,T>', 'UnaryOperator<T>']) {
            assertScript """import java.util.function.*

                <T> T m($type x) {
                    x.apply(null)
                }

                void test() {
                    // the only type witness for T is the lambda parameter
                    @ASTTest(phase=INSTRUCTION_SELECTION, value={
                        assert node.getNodeMetaData(INFERRED_TYPE) == Double_TYPE
                    })
                    def x = m( (Double d) -> d ) // Expected type Object for lambda parameter: d
                }
                test()
            """
        }
    }

    // GROOVY-12727: the only type witness for T is the target type of the call
    @Test
    void testReturnTypeInferenceWithClosure5() {
        String types = '''import java.util.function.Function

            class Ctx<T> {}
            class Beh<T> {}
            class Behaviors {
                static <T> Beh<T> setup(Function<Ctx<T>, Beh<T>> factory) { factory.apply(new Ctx<T>()) }
            }
            class Bot extends Beh<String> {
                Bot(Ctx<String> c, int max) {}
            }
        '''
        for (factory in ['(c -> new Bot(c, max))', '{ c -> new Bot(c, max) }']) {
            assertScript types + """
                Beh<String> implicitReturn(int max) { Behaviors.setup $factory }
                Beh<String> explicitReturn(int max) { return Behaviors.setup $factory }

                assert implicitReturn(1) instanceof Bot
                assert explicitReturn(1) instanceof Bot
            """
            assertScript types + """
                int max = 1
                Beh<String> declared = Behaviors.setup $factory
                assert declared instanceof Bot

                Beh<String> assigned
                assigned = Behaviors.setup $factory
                assert assigned instanceof Bot
            """
            assertScript types + """
                class Holder {
                    static int max = 1
                    Beh<String> field = Behaviors.setup $factory
                }
                assert new Holder().field instanceof Bot
            """
        }
    }

    // GROOVY-12727: a target type that is a supertype of the return type, or determines the return type itself
    @Test
    void testReturnTypeInferenceWithClosure6() {
        assertScript '''import java.util.function.Function

            class Ctx<T> {}
            String name(Ctx<String> c) { 'x' }
            def <T> ArrayList<T> many(Function<Ctx<T>, T> f) { [f.apply(new Ctx<T>())] as ArrayList<T> }
            def <T> T one(Function<Ctx<T>, T> f) { f.apply(new Ctx<T>()) }

            List<String> list = many(c -> name(c))
            assert list == ['x']
            String string = one(c -> name(c))
            assert string == 'x'
        '''
    }

    // GROOVY-12727: a wildcard target type argument is not a witness for T
    @Test
    void testReturnTypeInferenceWithClosure7() {
        shouldFailWithMessages '''import java.util.function.Function

            class Ctx<T> {}
            class Beh<T> {}
            class Behaviors {
                static <T> Beh<T> setup(Function<Ctx<T>, Beh<T>> factory) { factory.apply(new Ctx<T>()) }
            }
            class Bot extends Beh<String> {
                Bot(Ctx<String> c) {}
            }

            Beh<? extends Object> b = Behaviors.setup(c -> new Bot(c))
        ''',
        'Cannot call Bot#<init>(Ctx<java.lang.String>) with arguments [Ctx<?>]'
    }

    // GROOVY-12727: a call to a static method of the same class
    @Test
    void testReturnTypeInferenceWithClosure8() {
        for (factory in ['(c -> new Bot(c, max))', '{ c -> new Bot(c, max) }']) {
            assertScript """import java.util.function.Function

                class Ctx<T> {}
                class Beh<T> {}
                class Behaviors {
                    static <T> Beh<T> setup(Function<Ctx<T>, Beh<T>> factory) { factory.apply(new Ctx<T>()) }
                    static Beh<String> implicitReturn(int max) { setup $factory }
                    static Beh<String> explicitReturn(int max) { return setup $factory }
                    static Beh<String> declared(int max) {
                        Beh<String> b = setup $factory
                        b
                    }
                }
                class Bot extends Beh<String> {
                    Bot(Ctx<String> c, int max) {}
                }

                assert Behaviors.implicitReturn(1) instanceof Bot
                assert Behaviors.explicitReturn(1) instanceof Bot
                assert Behaviors.declared(1) instanceof Bot
            """
        }
    }

    // GROOVY-12727: a call to a statically imported method
    @Test
    void testReturnTypeInferenceWithClosure9() {
        for (keyExtractor in ['(s -> s.length())', '{ s -> s.length() }']) {
            assertScript """import static java.util.Comparator.comparing

                Comparator<String> c = comparing $keyExtractor
                assert c.compare('a', 'bb') < 0

                Comparator<String> m() { comparing $keyExtractor }
                assert m().compare('bb', 'a') > 0
            """
        }
    }

    // GROOVY-12727: the bound of a wildcard target type argument is a witness for T
    @Test
    void testReturnTypeInferenceWithClosure10() {
        for (bound in ['? super String', '? extends String']) {
            assertScript """import java.util.function.Function

                class Ctx<T> {}
                class Beh<T> {}
                class Behaviors {
                    static <T> Beh<T> setup(Function<Ctx<T>, Beh<T>> factory) { factory.apply(new Ctx<T>()) }
                }
                class Bot extends Beh<String> {
                    Bot(Ctx<String> c) {}
                }

                Beh<$bound> b = Behaviors.setup(c -> new Bot(c))
                assert b instanceof Bot
            """
        }
    }

    // GROOVY-12727: the target type is a witness for T only within the bounds of T
    @Test
    void testReturnTypeInferenceWithClosure11() {
        assertScript '''import java.util.function.Function

            def <T extends CharSequence> List<T> ids(Function<T,T> f) { [f.apply((T) 'xy')] }

            List<String> list = ids(s -> s.substring(1))
            assert list == ['y']
        '''

        shouldFailWithMessages '''import java.util.function.Function

            def <T extends Number> List<T> ids(Function<T,T> f) { [] }

            List<String> list = ids(n -> n.toUpperCase())
        ''',
        'Cannot find matching method java.lang.Number#toUpperCase()',
        'Cannot assign java.util.List<T extends java.lang.Number> to: java.util.List<java.lang.String>'
    }

    // GROOVY-12727: target type arguments that disagree about T
    @Test
    void testReturnTypeInferenceWithClosure12() {
        shouldFailWithMessages '''import java.util.function.Function

            def <T> Map<T,T> same(Function<T,T> f) { [:] }

            Map<String,Integer> map = same(x -> x)
        ''',
        'Cannot assign java.util.Map<java.lang.Integer, java.lang.Integer> to: java.util.Map<java.lang.String, java.lang.Integer>'
    }

    // GROOVY-12727: the target type of a conditional expression is the target type of its branches
    @Test
    void testReturnTypeInferenceWithClosure13() {
        String types = '''import java.util.function.Function

            class Ctx<T> {}
            class Beh<T> {}
            class Behaviors {
                static <T> Beh<T> setup(Function<Ctx<T>, Beh<T>> factory) { factory.apply(new Ctx<T>()) }
            }
            class Bot extends Beh<String> {
                Bot(Ctx<String> c, int max) {}
            }
        '''
        for (factory in ['(c -> new Bot(c, max))', '{ c -> new Bot(c, max) }']) {
            assertScript types + """
                Beh<String> implicitReturn(int max) { max > 0 ? Behaviors.setup $factory : Behaviors.setup $factory }
                Beh<String> explicitReturn(int max) { return max > 0 ? Behaviors.setup $factory : null }
                Beh<String> nested(int max) { max > 0 ? (max > 1 ? null : Behaviors.setup $factory) : null }
                Beh<String> elvis(Beh<String> b, int max) { b ?: Behaviors.setup $factory }

                assert implicitReturn(1) instanceof Bot
                assert implicitReturn(0) instanceof Bot
                assert explicitReturn(1) instanceof Bot
                assert nested(1) instanceof Bot
                assert elvis(null, 1) instanceof Bot
            """
            assertScript types + """
                int max = 1
                Beh<String> declared = max > 0 ? Behaviors.setup $factory : Behaviors.setup $factory
                assert declared instanceof Bot

                Beh<String> assigned
                assigned = max > 0 ? null : Behaviors.setup $factory
                assert assigned == null
            """
        }

        shouldFailWithMessages types + '''
            int max = 1
            Beh<? extends Object> b = max > 0 ? Behaviors.setup(c -> new Bot(c, 1)) : null
        ''',
        'Cannot call Bot#<init>(Ctx<java.lang.String>, int) with arguments [Ctx<?>, int]'
    }

    // GROOVY-12727: a type parameter of the enclosing method or class as the target type
    @Test
    void testReturnTypeInferenceWithClosure14() {
        String types = '''import java.util.function.Function

            class Ctx<T> { T value }
            class Beh<T> { T payload }
            class Behaviors {
                static <T> T conv(Function<Ctx<T>, T> f) { f.apply(new Ctx<T>()) }
                static <N extends Number> N num(Function<Ctx<N>, N> f) { f.apply(new Ctx<N>()) }
                static <T> Beh<T> setup(Function<Ctx<T>, Beh<T>> factory) { factory.apply(new Ctx<T>()) }
            }
        '''
        for (form in ['(c -> { %s })', '{ c -> %s }']) {
            String value = String.format(form, 'c.value = x; assert c.value.length() == 1; c.value')
            String number = String.format(form, 'c.value = x; assert c.value.intValue() == 1; c.value')
            String wrapper = String.format(form, 'c.value = x; assert c.value.length() == 1; new Beh<T>(payload: c.value)')
            assertScript types + """
                class C<E extends CharSequence> {
                    E x
                    E classParameter() { Behaviors.conv $value }
                    static <T extends CharSequence> T implicitReturn(T x) { Behaviors.conv $value }
                    static <T extends CharSequence> T explicitReturn(T x) { return Behaviors.conv $value }
                    static <U extends CharSequence> U anotherName(U x) { Behaviors.conv $value }
                    static <T extends CharSequence> T conditional(T x) { x ? Behaviors.conv $value : null }
                    static <T extends Integer> T withinBounds(T x) { Behaviors.num $number }
                    def <T extends CharSequence> Beh<T> parameterized(T x) { Behaviors.setup $wrapper }
                }

                String s = new C<String>(x: 'a').classParameter()
                assert s == 'a'
                s = C.implicitReturn('b')
                assert s == 'b'
                s = C.explicitReturn('c')
                assert s == 'c'
                s = C.anotherName('d')
                assert s == 'd'
                s = C.conditional('e')
                assert s == 'e'
                Integer i = C.withinBounds(1)
                assert i == 1
                Beh<String> b = new C<String>().parameterized('f')
                assert b.payload == 'f'
            """
        }

        shouldFailWithMessages types + '''
            def <T extends CharSequence> T outOfBounds(T x) { Behaviors.num(c -> { c.value = x; c.value }) }
        ''',
        'Cannot assign value of type T to variable of type java.lang.Number',
        'Cannot return value of type java.lang.Number for method returning T'
    }

    // GROOVY-6129
    @Test
    void testShouldNotThrowNPE() {
        assertScript '''
            def map = new HashMap<>()
            map.put(1, 'foo')
            map.put('bar', new Date())
        '''
    }

    // GROOVY-6233
    @Test
    void testConstructorArgumentsAgainstGenerics() {
        shouldFailWithMessages '''
            class C<T> {
                C(T a, T b) {
                }
            }
            def c_of_map = new C<Map>("a", 1)
        ''',
        'Cannot call C#<init>(java.util.Map, java.util.Map) with arguments [java.lang.String, int]'
    }

    // GROOVY-5742
    @Test
    void testNestedGenerics() {
        assertScript '''
            import static Next.*

            abstract class Base<A extends Base<A>> {}
            class Done extends Base<Done> { }
            class Next<H, T extends Base<T>> extends Base<Next<H, T>> {
                H head; T tail
                static <H, T extends Base<T>> Next<H, T> next(H h, T t) { new Next<H, T>(head:h, tail:t) }
                String toString() { "Next($head, ${tail.toString()})" }
            }

            Next<Integer, Next<String, Done>> x = next(3, next("foo", new Done()))
        '''
    }

    // GROOVY-7848
    @Test
    void testNestedGenerics2() {
        assertScript '''
            List<Integer> test() {
              def listOfLists = [[1,2], [3,4]]
              listOfLists.collect { pair -> pair[0] + pair[1] }
            }
            def result = test()
            assert result == [3,7]
        '''
    }

    @Test
    void testMethodLevelGenericsFromInterface() {
        assertScript '''
            interface A {
                public <T> T getBean(Class<T> c)
            }
            interface B extends A {}
            interface C extends B {}

            void foo(C c) {
                String s = c?.getBean("".class)
            }
            foo(null)
            true
        '''
    }

    // GROOVY-5610
    @Test
    void testMethodWithDefaultArgument() {
        assertScript '''
            class A{}
            class B extends A{}
            def foo(List<? extends A> arg, String value='default'){1}

            List<B> b = new ArrayList<>()
            assert foo(b) == 1
            List<A> a = new ArrayList<>()
            assert foo(a) == 1
        '''

        shouldFailWithMessages '''
            class A{}
            class B extends A{}
            def foo(List<? extends A> arg, String value='default'){1}

            List<Object> l = new ArrayList<>()
            assert foo(l) == 1
        ''',
        '#foo(java.util.List<? extends A>) with arguments [java.util.ArrayList<java.lang.Object>]'
    }

    // GROOVY-5891
    @Test
    void testMethodLevelGenericsForMethodCall() {
        assertScript '''
            public <T extends List<Integer>> T foo(Class<T> type, def x) {
                return type.cast(x)
            }
            def l = [1,2,3]
            assert foo(l.class, l) == l
        '''
        assertScript '''
            public <T extends Runnable> T foo(Class<T> type, def x) {
                return type.cast(x)
            }
            def cl = {1}
            assert foo(cl.class, cl) == cl
        '''
        assertScript '''
            public <T extends Runnable> T foo(Class<T> type, def x) {
                return type.cast(x) as T
            }
            def cl = {1}
            assert foo(cl.class, cl) == cl
        '''
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentForBoundedTypeParameter() {
        assertScript '''
            public <T extends Number> T first(List<T> list) { list.get(0) }
            public <T extends CharSequence> String named(Class<T> type) { type.simpleName }
            public <T extends List<Integer>> T cast(Class<T> type, def value) { type.cast(value) }

            void test(List<? extends Integer> ints, Class<? extends String> type, Class<? extends ArrayList> listType) {
                Integer i = first(ints)
                Number n = first(ints)
                assert i == 4 && n == 4
                assert named(type) == 'String'
                def list = [1, 2]
                assert cast(listType, list).is(list)
            }
            test([4, 2], String, ArrayList)
        '''
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentOutsideTypeParameterBound() {
        shouldFailWithMessages '''
            public <T extends Integer> T narrow(List<T> list) { list.get(0) }
            void test(List<? extends Number> numbers) {
                narrow(numbers)
            }
        ''',
            '#narrow(java.util.List<T>) with arguments [java.util.List<? extends java.lang.Number>]'
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentForTypeParameterInItsOwnBound() {
        assertScript '''
            public <T extends Comparable<? super T>> T first(List<T> list) { list.get(0) }
            public <T extends Number & Comparable<? super T>> T second(List<T> list) { list.get(1) }
            public <T extends CharSequence & Comparable<String>> T third(Collection<T> items) { items[2] }
            public <T extends List<? extends Number>> T head(List<T> lists) { lists.get(0) }
            public <T extends Map<String, ? extends Number>> String named(Class<T> type) { type.simpleName }

            void test(List<? extends Integer> ints, List<? extends String> strings, List<? extends ArrayList<Integer>> lists,
                    Class<? extends HashMap<String, Integer>> type) {
                Integer i = first(ints)
                assert i == 4
                assert second(ints) == 2
                assert third(strings) == 'c'
                ArrayList<Integer> list = head(lists)
                assert list == [1]
                assert named(type) == 'HashMap'
                Collections.sort(ints)
            }
            test([4, 2], ['a', 'b', 'c'], [[1] as ArrayList<Integer>], HashMap)
        '''
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentBoundedByTypeVariable() {
        assertScript '''
            public <T extends Number> T first(List<T> list) { list.get(0) }
            public <E extends Integer> Number test(List<? extends E> list) {
                first(list)
            }
            assert test([4, 2]) == 4
        '''

        shouldFailWithMessages '''
            public <T extends Integer> T narrow(List<T> list) { list.get(0) }
            public <E extends Number> void test(List<? extends E> list) {
                narrow(list)
            }
        ''',
            '#narrow(java.util.List<T>) with arguments [java.util.List<? extends E>]'

        shouldFailWithMessages '''
            public <T extends Number> T first(List<T> list) { list.get(0) }
            public <E> void test(List<? extends E> list) {
                first(list)
            }
        ''',
            '#first(java.util.List<T>) with arguments [java.util.List<? extends E>]'
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentOutsideBoundThatNamesTypeParameter() {
        for (bound in ['Comparable<T>', 'Number & Comparable<T>']) {
            shouldFailWithMessages """
                public <T extends $bound> T id(List<T> list) { list.get(0) }
                void test(List<? extends Integer> list) {
                    id(list)
                }
            """,
                '#id(java.util.List<T>) with arguments [java.util.List<? extends java.lang.Integer>]'
        }

        shouldFailWithMessages '''
            public <T extends Comparable<T>> int cmp(List<T> list) { list.get(0).compareTo(list.get(1)) }
            void test(List<? extends Integer> list) {
                cmp(list)
            }
        ''',
            '#cmp(java.util.List<T>) with arguments [java.util.List<? extends java.lang.Integer>]'

        shouldFailWithMessages '''
            public <T extends Enum<T>> T id(List<T> list) { list.get(0) }
            void test(List<? extends Thread.State> list) {
                id(list)
            }
        ''',
            '#id(java.util.List<T>) with arguments [java.util.List<? extends java.lang.Thread$State>]'

        shouldFailWithMessages '''
            class Base implements Comparable<Base> {
                int compareTo(Base that) { 0 }
            }
            class Sub extends Base {
            }
            public <T extends Comparable<T>> T id(List<T> list) { list.get(0) }
            void test(List<? extends Sub> list) {
                id(list)
            }
        ''',
            '#id(java.util.List<T>) with arguments [java.util.List<? extends Sub>]'

        shouldFailWithMessages '''
            void test(Class<? extends Thread.State> type) {
                EnumSet.allOf(type)
            }
        ''',
            '#allOf(java.lang.Class<E>) with arguments [java.lang.Class<? extends java.lang.Thread$State>]'

        shouldFailWithMessages '''
            void test(Class<? extends Enum<?>> type) {
                Enum.valueOf(type, 'NEW')
            }
        ''',
            '#valueOf(java.lang.Class<T>, java.lang.String) with arguments [java.lang.Class<? extends java.lang.Enum<?>>, java.lang.String]'

        shouldFailWithMessages '''
            void test(List<? extends Comparable<?>> list) {
                Collections.sort(list)
            }
        ''',
            '#sort(java.util.List<T>) with arguments [java.util.List<? extends java.lang.Comparable<?>>]'
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentOutsideIntersectionBound() {
        shouldFailWithMessages '''
            public <T extends CharSequence & Appendable> T id(List<T> list) { list.get(0).append('x'); list.get(0) }
            void test(List<? extends String> list) {
                id(list)
            }
        ''',
            '#id(java.util.List<T>) with arguments [java.util.List<? extends java.lang.String>]'
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentOutsideParameterizedBound() {
        for (type in ['ArrayList<String>', 'List<String>']) {
            shouldFailWithMessages """
                public <T extends List<Integer>> Integer head(Class<T> type, value) { type.cast(value).get(0) }
                void test(Class<? extends $type> type) {
                    head(type, ['x'])
                }
            """,
                '#head(java.lang.Class<T>, java.lang.Object) with arguments [java.lang.Class<? extends java.util.'
        }

        for (bound in ['List<Integer>', 'List<? extends Integer>']) {
            shouldFailWithMessages """
                public <T extends $bound> T id(List<T> lists) { lists.get(0) }
                void test(List<? extends ArrayList<String>> lists) {
                    id(lists)
                }
            """,
                '#id(java.util.List<T>) with arguments [java.util.List<? extends java.util.ArrayList<java.lang.String>>]'
        }

        shouldFailWithMessages '''
            class ListBox<E extends List<Integer>> {
            }
            public <T extends List<Integer>> T id(ListBox<T> box) { null }
            void test(ListBox<? extends ArrayList<String>> box) {
                id(box)
            }
        ''',
            '#id(ListBox<T>) with arguments [ListBox<? extends java.util.ArrayList<java.lang.String>>]'
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentForBoundThatNamesAnotherTypeParameter() {
        assertScript '''
            public <T extends Number, U extends T> U first(List<U> list) { list.get(0) }
            public <T extends Number, U extends List<T>> String named(Class<U> type) { type.simpleName }
            public <K extends Number, V, U extends Map<K, V>> String keyed(Class<U> type) { type.simpleName }

            void test(List<? extends Integer> ints, Class<? extends ArrayList<Integer>> lists, Class<? extends HashMap<Integer, String>> maps) {
                Number n = first(ints)
                assert n == 4
                assert named(lists) == 'ArrayList'
                assert keyed(maps) == 'HashMap'
            }
            test([4, 2], ArrayList, HashMap)
        '''

        shouldFailWithMessages '''
            public <T extends Number, U extends T> U first(List<U> list) { list.get(0) }
            void test(List<? extends String> list) {
                Number n = first(list)
            }
        ''',
            '#first(java.util.List<U>) with arguments [java.util.List<? extends java.lang.String>]'

        shouldFailWithMessages '''
            public <T extends Integer, U extends T> U first(List<U> list) { list.get(0) }
            void test(List<? extends Number> list) {
                first(list)
            }
        ''',
            '#first(java.util.List<U>) with arguments [java.util.List<? extends java.lang.Number>]'

        shouldFailWithMessages '''
            public <T extends Number, U extends List<T>> int count(Class<U> type) { 1 }
            void test(Class<? extends ArrayList<String>> type) {
                count(type)
            }
        ''',
            '#count(java.lang.Class<U>) with arguments [java.lang.Class<? extends java.util.ArrayList<java.lang.String>>]'

        shouldFailWithMessages '''
            public <K extends Number, V, U extends Map<K, V>> int count(Class<U> type) { 1 }
            void test(Class<? extends HashMap<String, Integer>> type) {
                count(type)
            }
        ''',
            '#count(java.lang.Class<U>) with arguments [java.lang.Class<? extends java.util.HashMap<java.lang.String, java.lang.Integer>>]'
    }

    // GROOVY-12754
    @Test
    void testUpperBoundedWildcardArgumentIsCapturedOnceAndNotWhenNested() {
        shouldFailWithMessages '''
            public <T extends Number> void take(Map<T, T> map) { }
            void test(Map<? extends Integer, ? extends Integer> map) {
                take(map)
            }
        ''',
            '#take(java.util.Map<T, T>) with arguments [java.util.Map<? extends java.lang.Integer, ? extends java.lang.Integer>]'

        shouldFailWithMessages '''
            public <T extends Number> void take(List<List<T>> lists) { }
            void test(List<List<? extends Integer>> lists) {
                take(lists)
            }
        ''',
            '#take(java.util.List<java.util.List<T>>) with arguments [java.util.List<java.util.List<? extends java.lang.Integer>>]'

        assertScript '''
            public <K extends Number, V extends Number> int take(Map<K, V> map) { map.size() }
            int test(Map<? extends Integer, ? extends Integer> map) {
                take(map)
            }
            assert test([(1): 2]) == 1
        '''
    }

    // GROOVY-12754
    @Test
    void testWildcardArgumentWithoutUpperBoundForBoundedTypeParameter() {
        for (type in ['List<?>', 'List<? extends Object>', 'List<? super Integer>', 'List<? super Number>']) {
            shouldFailWithMessages """
                public <T extends Number> T first(List<T> list) { list.get(0) }
                void test($type list) {
                    first(list)
                }
            """,
                '#first(java.util.List<T>) with arguments [java.util.List<?'
        }

        for (type in ['Class<?>', 'Class<? extends Object>']) {
            shouldFailWithMessages """
                public <T extends List<Integer>> T cast(Class<T> type, value) { type.cast(value) }
                void test($type type) {
                    cast(type, [1])
                }
            """,
                '#cast(java.lang.Class<T>, java.lang.Object) with arguments [java.lang.Class<?>, '
        }

        assertScript '''
            class NumBox<N extends Number> {
                N value
            }
            public <T extends Number> T valueOf(NumBox<T> box) { box.value }
            public <T extends Enum<T>> int sizeOf(EnumSet<T> set) { set.size() }
            public <T> T first(List<T> list) { list.get(0) }

            void test(NumBox<?> one, NumBox<? super Integer> two, EnumSet<?> set, List<?> list) {
                Number n = valueOf(one)
                assert n == 1
                assert valueOf(two) == 2
                assert sizeOf(set) == 1
                assert first(list) == 'x'
            }
            test(new NumBox<Integer>(value: 1), new NumBox<Number>(value: 2), EnumSet.of(Thread.State.NEW), ['x'])
        '''
    }

    // GROOVY-12755
    @Test
    void testVariableDeclaredWithTargetTypedCallHasDeclaredType() {
        assertScript '''
            List<Class<?>> classes(String x) {
                List<Class<?>> list = Collections.singletonList(x.getClass())
                list
            }
            List<Number> numbers() {
                List<Number> list = Arrays.asList(1, 2)
                list.set(0, 1.5d)
                list
            }
            assert classes('x') == [String]
            assert numbers() == [1.5d, 2]
        '''
    }

    // GROOVY-12755
    @Test
    void testClosureCallHasDeclaredReturnTypeOfClosure() {
        assertScript '''
            List<Class<?>> call(String x) {
                Closure<List<Class<?>>> c = { String s -> Collections.singletonList(s.getClass()) }
                c.call(x)
            }
            List<Class<?>> implicitCall(String x) {
                Closure<List<Class<?>>> c = { String s -> Collections.singletonList(s.getClass()) }
                c(x)
            }
            List<Class<?>> spread(List<String> list) {
                Closure<List<Class<?>>> c = { List<String> l -> l*.getClass() }
                List<Class<?>> classes = c.call(list)
                classes
            }
            List<Number> numbers() {
                Closure<List<Number>> c = { -> Arrays.asList(1, 2) }
                List<Number> list = c.call()
                list.set(0, 1.5d)
                list
            }
            assert call('x') == [String]
            assert implicitCall('x') == [String]
            assert spread(['x']) == [String]
            assert numbers() == [1.5d, 2]
        '''
    }

    // GROOVY-12755
    @Test
    void testGenericCallArgumentTakesTypeArgumentsFromParameter() {
        assertScript '''
            class Box {
                List<Class<?>> types
                Box(List<Class<?>> types) { this.types = types }
            }
            def <T> List<T> same(List<T> list) { list }
            List<Class<?>> takes(List<Class<?>> list) { list }
            String f(Object o) { 'Object' }
            String f(List<Class<?>> list) { 'List' }
            int count(List<Number> numbers) { numbers.size() }
            List<Class<?>> nested(String x) { same(Collections.singletonList(x.getClass())) }

            String x = 'x'
            assert takes(Collections.singletonList(x.getClass())) == [String]
            assert takes(['a']*.getClass()) == [String]
            assert takes(['a'].collect { it.getClass() }) == [String]
            assert new Box(Collections.singletonList(x.getClass())).types == [String]
            assert f(Collections.singletonList(x.getClass())) == 'List'
            assert takes(same(Collections.singletonList(x.getClass()))) == [String]
            assert nested('x') == [String]
            assert count(Collections.singletonList(1)) == 1
        '''
    }

    // GROOVY-12755
    @Test
    void testGenericCallArgumentIsCheckedAgainstParameter() {
        shouldFailWithMessages '''
            void takes(List<Integer> list) { }
            takes(Collections.singletonList('a'))
        ''',
            '#takes(java.util.List<java.lang.Integer>) with arguments [java.util.List<java.lang.String>]'

        shouldFailWithMessages '''
            void takes(List<Integer> list) { }
            takes(['a']*.toUpperCase())
        ''',
            '#takes(java.util.List<java.lang.Integer>) with arguments [java.util.List<java.lang.String>]'

        shouldFailWithMessages '''
            def <T extends Number> List<T> same(List<T> list) { list }
            void takes(List<Number> list) { }
            void test(List<? extends Number> list) { takes(same(list)) }
        ''',
            '#takes(java.util.List<java.lang.Number>) with arguments [java.util.List<? extends java.lang.Number>]'

        shouldFailWithMessages '''
            def <T> List<T> same(List<T> list) { list }
            List<Integer> test() { same(Collections.singletonList('a')) }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.Integer>'
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentIsNotConverted() {
        // a value given a type argument by the target is stored as it is: an Integer is not a Long
        for (code in [
                'List<Long> list = Collections.singletonList(1)',
                'int i = 1; List<Long> list = Collections.singletonList(i)',
                'List<Long> list = [1].collect { it + 1 }',
                'List<Long> list = [1, 2]*.intValue()',
                'List<Long> list = same(Collections.singletonList(1))'
        ]) {
            shouldFailWithMessages """
                def <T> List<T> same(List<T> list) { list }
                $code
            """,
                'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Integer> to: java.util.List<java.lang.Long>'
        }

        shouldFailWithMessages '''
            Closure<List<Long>> c = { -> Collections.singletonList(1) }
        ''',
            'Cannot return value of type java.util.List<java.lang.Integer> for closure expecting java.util.List<java.lang.Long>'

        shouldFailWithMessages '''
            List<Double> doubles() { Collections.singletonList(1) }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Integer> to: java.util.List<java.lang.Double>'

        shouldFailWithMessages '''
            Optional<Long> o = Optional.of(1)
        ''',
            'Incompatible generic argument types. Cannot assign java.util.Optional<java.lang.Integer> to: java.util.Optional<java.lang.Long>'

        for (arg in ['Collections.singletonList(1)', '[1].collect { it + 1 }']) {
            shouldFailWithMessages """
                void takes(List<Long> list) { }
                takes($arg)
            """,
                '#takes(java.util.List<java.lang.Long>) with arguments [java.util.List<java.lang.Integer>]'
        }

        // nor is a GString a String
        shouldFailWithMessages '''
            List<String> strings(int x) { Collections.singletonList("a$x") }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<groovy.lang.GString> to: java.util.List<java.lang.String>'

        for (code in [
                'takes(Collections.singletonList("a$x"))',
                'takes([1].collect { "a$it" })'
        ]) {
            shouldFailWithMessages """
                void takes(List<String> list) { }
                int x = 1
                $code
            """,
                'You are trying to use a GString in place of a String'
        }

        shouldFailWithMessages '''
            int x = 1
            Closure<List<String>> c = { -> Collections.singletonList("a$x") }
        ''',
            'Cannot return value of type java.util.List<groovy.lang.GString> for closure expecting java.util.List<java.lang.String>'

        shouldFailWithMessages '''
            int x = 1
            List<String> list = Arrays.asList("a$x", 'b')
        ''',
            'Cannot assign java.util.List<? extends java.io.Serializable & java.lang.CharSequence & java.lang.Comparable> to: java.util.List<java.lang.String>'
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentAcceptsSubtype() {
        assertScript '''
            int count(List<Number> numbers) { numbers.size() }
            int x = 1
            List<Number> numbers = Collections.singletonList(1)
            List<Object> objects = Collections.singletonList(1)
            List<CharSequence> chars = Collections.singletonList("a$x")
            List<Number> collected = [1].collect { it + 1 }
            Closure<List<Number>> c = { -> Collections.singletonList(1) }
            List<Number> called = c.call()
            assert numbers.get(0) instanceof Integer
            assert objects == [1]
            assert chars.get(0) instanceof GString
            assert collected == [2]
            assert called == [1]
            assert count(Collections.singletonList(1)) == 1
            assert count([1, 2].collect { it * 2 }) == 2
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentNestedInInvariantType() {
        // T is ? super Integer only within List<? super Integer>: List<List<Integer>> is not a List<List<? super Integer>>
        shouldFailWithMessages '''
            def <T> List<List<T>> same(List<List<T>> x) { x }
            void test(List<List<Integer>> ints) {
                List<List<? super Integer>> widened = same(ints)
            }
        ''',
            'Cannot assign java.util.List<java.util.List<java.lang.Integer>> to: java.util.List<java.util.List<? super java.lang.Integer>>'

        assertScript '''
            def <T> List<List<T>> same(List<List<T>> x) { x }
            void test(List<List<Integer>> ints) {
                List<List<Integer>> exact = same(ints)
                List<? extends List<Integer>> covariant = same(ints)
                List<? super Integer> lower = Collections.singletonList(1)
                assert exact == [[42]] && covariant == [[42]] && lower == [1]
            }
            test([[42]])
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentIsCheckedAgainstMethodReference() {
        shouldFailWithMessages '''
            List<Integer> ints = ['a'].collect(String::toUpperCase)
        ''',
            'Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.Integer>'

        assertScript '''
            List<String> strings = ['a'].collect(String::toUpperCase)
            List<Class<?>> classes = ['a'].collect(Object::getClass)
            List<Number> lengths = ['ab'].collect(String::length)
            assert strings == ['A'] && classes == [String] && lengths == [2]
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentIsCheckedAgainstLambdaParameters() {
        // a Consumer<Object> passes any object to the lambda, which accepts only a String
        shouldFailWithMessages '''
            import java.util.function.*
            def <T> Consumer<T> toConsumer(Function<T, Object> fn) { (T t) -> { fn.apply(t); return } }
            Consumer<Object> c = toConsumer((String s) -> s.length())
        ''',
            'Cannot assign java.util.function.Consumer<java.lang.String> to: java.util.function.Consumer<java.lang.Object>'

        assertScript '''
            import java.util.function.*
            def <T> Consumer<T> toConsumer(Function<T, Object> fn) { (T t) -> { fn.apply(t); return } }
            Consumer<String> same = toConsumer((String s) -> s.length())
            Consumer<String> wider = toConsumer((Object o) -> o.hashCode())
            Consumer<String> implicit = toConsumer(s -> s)
            same.accept('x'); wider.accept('x'); implicit.accept('x')
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentIsCheckedAgainstMethodReferenceParameters() {
        // the target passes any object to a method that accepts only a String, as its receiver or argument
        for (code in [
                'Consumer<Object> c = toConsumer(String::length)',
                'Consumer<Object> c = toConsumer(String.&length)',
                'Function<Object, Integer> f = toFunction(String::length)',
                'Predicate<Object> p = toPredicate(String::isEmpty)',
                'Comparator<Object> c = toComparator(String::compareTo)',
                'UnaryOperator<Object> u = toUnaryOperator(String::trim)',
                'ToIntFunction<Object> f = toIntFunction(String::length)',
                'Function<Object, String> f = toFunction(String::reverse)'
        ]) {
            shouldFailWithMessages """
                import java.util.function.*
                def <T> Consumer<T> toConsumer(Function<T, Object> fn) { (T t) -> { fn.apply(t); return } }
                def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
                def <T> Predicate<T> toPredicate(Predicate<T> p) { p }
                def <T> Comparator<T> toComparator(Comparator<T> c) { c }
                def <T> UnaryOperator<T> toUnaryOperator(UnaryOperator<T> u) { u }
                def <T> ToIntFunction<T> toIntFunction(ToIntFunction<T> f) { f }
                $code
            """,
                'Incompatible generic argument types'
        }

        assertScript '''
            import java.util.function.*
            def <T> Consumer<T> toConsumer(Function<T, Object> fn) { (T t) -> { fn.apply(t); return } }
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            def <T> Supplier<T> toSupplier(Supplier<T> s) { s }
            def <T> UnaryOperator<T> toUnaryOperator(UnaryOperator<T> u) { u }
            Consumer<String> length = toConsumer(String::length)
            Function<Object, String> valueOf = toFunction(String::valueOf)
            Function<String, Integer> charSequenceLength = toFunction(CharSequence::length)
            Function<String, Integer> hashCode = toFunction(Object::hashCode)
            Function<String, StringBuilder> builder = toFunction(StringBuilder::new)
            Function<Object[], List<Object>> asList = toFunction(Arrays::asList)
            Supplier<List<String>> list = toSupplier(ArrayList::new)
            UnaryOperator<String> trim = toUnaryOperator(String::trim)
            length.accept('x')
            assert valueOf.apply(1) == '1' && charSequenceLength.apply('abc') == 3 && hashCode.apply('a') == 'a'.hashCode()
            assert builder.apply('x').toString() == 'x' && asList.apply([1, 2] as Object[]) == [1, 2]
            assert list.get() == [] && trim.apply(' a ') == 'a'
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentIsCheckedAgainstBoundsOfMethodReference() {
        // the target passes a String to a method whose type parameter accepts only a Number
        for (code in [
                'Consumer<String> c = toConsumer(C::takeNumber)',
                'Consumer<String> c = toConsumer(C.&takeNumber)',
                'Consumer<String> c = toConsumer(new C()::takeNumberInstance)',
                'Consumer<List<String>> c = toConsumer(C::takeNumbers)',
                'UnaryOperator<String> u = toUnaryOperator(C::sameNumber)'
        ]) {
            shouldFailWithMessages """
                import java.util.function.*
                class C {
                    static <T extends Number> void takeNumber(T t) { }
                    static <T extends Number> void takeNumbers(List<T> list) { }
                    static <T extends Number> T sameNumber(T t) { t }
                    def <T extends Number> void takeNumberInstance(T t) { }
                }
                def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
                def <T> UnaryOperator<T> toUnaryOperator(UnaryOperator<T> u) { u }
                $code
            """,
                'Incompatible generic argument types'
        }

        assertScript '''
            import java.util.function.*
            class C {
                static <T extends Number> void takeNumber(T t) { }
                static <T extends Number> void takeNumbers(List<T> list) { }
                static <T extends Number> T sameNumber(T t) { t }
                static <T extends Comparable<T>> T max(T a, T b) { a.compareTo(b) >= 0 ? a : b }
                def <T extends Number> void takeNumberInstance(T t) { }
            }
            def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
            def <T> UnaryOperator<T> toUnaryOperator(UnaryOperator<T> u) { u }
            def <T> BinaryOperator<T> toBinaryOperator(BinaryOperator<T> b) { b }
            Consumer<Integer> number = toConsumer(C::takeNumber)
            Consumer<Integer> instance = toConsumer(new C()::takeNumberInstance)
            Consumer<List<Integer>> numbers = toConsumer(C::takeNumbers)
            UnaryOperator<Integer> same = toUnaryOperator(C::sameNumber)
            UnaryOperator<Integer> samePointer = toUnaryOperator(C.&sameNumber)
            BinaryOperator<String> max = toBinaryOperator(C::max)
            BinaryOperator<String> maxPointer = toBinaryOperator(C.&max)
            number.accept(1)
            instance.accept(1)
            numbers.accept([1])
            assert same.apply(1) == 1 && max.apply('a', 'b') == 'b'
            assert samePointer.apply(1) == 1 && maxPointer.apply('a', 'b') == 'b'
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeResultIsCheckedAgainstBoundsOfMethodReference() {
        // the target expects a String where the type parameter of the method returns only a Number
        for (code in [
                'Supplier<List<String>> s = toSupplier(C::numbers)',
                'Supplier<List<String>> s = toSupplier(C.&numbers)',
                'Supplier<Collection<String>> s = toSupplier(C::numbers)',
                'Supplier<Map<String, String>> s = toSupplier(C::numbersByName)',
                'Function<Object, List<String>> f = toFunction(C::numbersOf)'
        ]) {
            shouldFailWithMessages """
                import java.util.function.*
                class C {
                    static <T extends Number> List<T> numbers() { new ArrayList<T>() }
                    static <T extends Number> List<T> numbersOf(Object o) { new ArrayList<T>() }
                    static <T extends Number> Map<String, T> numbersByName() { new HashMap<String, T>() }
                }
                def <T> Supplier<T> toSupplier(Supplier<T> s) { s }
                def <T, R> Function<T, R> toFunction(Function<T, R> f) { f }
                $code
            """,
                'Incompatible generic argument types'
        }

        assertScript '''
            import java.util.function.*
            class C {
                static <T extends Number> List<T> numbers() { new ArrayList<T>() }
                static <T extends Number> List<T> numbersOf(Object o) { new ArrayList<T>() }
                static <T> List<T> things() { new ArrayList<T>() }
            }
            def <T> Supplier<T> toSupplier(Supplier<T> s) { s }
            def <T, R> Function<T, R> toFunction(Function<T, R> f) { f }
            Supplier<List<Integer>> numbers = toSupplier(C::numbers)
            Supplier<Collection<Integer>> collection = toSupplier(C::numbers)
            Supplier<List<? extends Number>> bounded = toSupplier(C::numbers)
            Function<Object, List<Integer>> numbersOf = toFunction(C::numbersOf)
            Supplier<List<String>> things = toSupplier(C::things)
            numbers.get().add(1)
            things.get().add('x')
            assert collection.get().isEmpty() && bounded.get().isEmpty() && numbersOf.apply('x').isEmpty()
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeIsPassedToNestedGenericCallOfMethodReference() {
        // the target reaches the method reference through each generic call
        for (code in [
                'Consumer<String> c = toConsumer(sameConsumer(C::takeNumber))',
                'Consumer<String> c = sameConsumer(toConsumer(C::takeNumber))',
                'Supplier<List<String>> s = toSupplier(toSupplier(C::numbers))',
                'Function<String, String> f = toFunction(toFunction(C::sameNumber))'
        ]) {
            shouldFailWithMessages """
                import java.util.function.*
                class C {
                    static <T extends Number> void takeNumber(T t) { }
                    static <T extends Number> T sameNumber(T t) { t }
                    static <T extends Number> List<T> numbers() { new ArrayList<T>() }
                }
                def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
                def <T> Consumer<T> sameConsumer(Consumer<T> c) { c }
                def <T> Supplier<T> toSupplier(Supplier<T> s) { s }
                def <T, R> Function<T, R> toFunction(Function<T, R> f) { f }
                $code
            """,
                'Incompatible generic argument types'
        }

        assertScript '''
            import java.util.function.*
            class C {
                static <T extends Number> void takeNumber(T t) { }
                static <T extends Number> T sameNumber(T t) { t }
                static <T extends Number> List<T> numbers() { new ArrayList<T>() }
            }
            def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
            def <T> Consumer<T> sameConsumer(Consumer<T> c) { c }
            def <T> Supplier<T> toSupplier(Supplier<T> s) { s }
            def <T, R> Function<T, R> toFunction(Function<T, R> f) { f }
            Consumer<Integer> number = toConsumer(sameConsumer(C::takeNumber))
            Supplier<List<Integer>> numbers = toSupplier(toSupplier(C::numbers))
            Function<Integer, Integer> same = toFunction(toFunction(C::sameNumber))
            Function<String, List<String>> list = toFunction(toFunction(Arrays::asList))
            Supplier<List<String>> empty = toSupplier(toSupplier(Collections::emptyList))
            List<List<String>> lists = Collections.singletonList(Collections.emptyList())
            number.accept(1)
            numbers.get().add(1)
            assert same.apply(1) == 1 && list.apply('x') == ['x'] && empty.get().isEmpty() && lists == [[]]
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeSelectsMethodOfMethodReference() {
        // the method is selected, and its variadic parameter filled, as for a direct assignment
        assertScript '''
            import java.util.function.*
            class C {
                static String pick(Object o) { 'Object' }
                static String pick(String s) { 'String' }
                static int count(String... strings) { strings.length }
            }
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            String call(Function<String, String> fn) { fn.apply('x') }
            Function<String, String> pick = toFunction(C::pick)
            Function<char[], String> valueOf = toFunction(String::valueOf)
            Function<String, List<String>> asList = toFunction(Arrays::asList)
            Function<String, Integer> count = toFunction(C::count)
            Function<String[], Integer> countAll = toFunction(C::count)
            assert pick.apply('x') == 'String' && call(toFunction(C::pick)) == 'String'
            assert valueOf.apply(['a', 'b'] as char[]) == 'ab'
            assert asList.apply('x') == ['x']
            assert count.apply('x') == 1 && countAll.apply(['x', 'y'] as String[]) == 2
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeGivesReceiverOfMethodReferenceItsTypeArguments() {
        // Optional::get is a method of Optional<String> when the target passes an Optional<String>
        assertScript '''
            import java.util.function.*
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            def <T, U, R> BiFunction<T, U, R> toBiFunction(BiFunction<T, U, R> fn) { fn }
            Function<Optional<String>, String> get = toFunction(Optional::get)
            BiFunction<List<String>, Integer, String> getAt = toBiFunction(List::get)
            BiFunction<List<String>, String, Boolean> add = toBiFunction(List::add)
            Function<Map.Entry<String, Integer>, String> key = toFunction(Map.Entry::getKey)
            assert get.apply(Optional.of('a')) == 'a' && getAt.apply(['a', 'b'], 1) == 'b'
            assert add.apply([], 'a') && key.apply(Map.entry('a', 1)) == 'a'
            // extension methods
            Function<List<String>, String> first = toFunction(List::first)
            Function<ArrayList<String>, String> firstOfArrayList = toFunction(List::first)
            Function<List<String>, List<String>> reverse = toFunction(List::reverse)
            Function<String, Integer> size = toFunction(String::size)
            assert first.apply(['a', 'b']) == 'a' && firstOfArrayList.apply(new ArrayList<String>(['a'])) == 'a'
            assert reverse.apply(['a', 'b']) == ['b', 'a'] && size.apply('ab') == 2
        '''

        for (code in [
                'Function<Optional<Integer>, String> f = toFunction(Optional::get)',
                'Function<List<Integer>, String> f = toFunction(List::first)',
                'BiFunction<List<String>, Integer, Boolean> f = toBiFunction(List::add)'
        ]) {
            shouldFailWithMessages """
                import java.util.function.*
                def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
                def <T, U, R> BiFunction<T, U, R> toBiFunction(BiFunction<T, U, R> fn) { fn }
                $code
            """,
                'Incompatible generic argument types'
        }
    }

    // GROOVY-12755
    @Test
    void testTypeParameterOfCallWithNoArgumentsIsTakenFromTarget() {
        // K and V of Map.Entry.comparingByKey() are known only from the target
        assertScript '''
            Comparator<Map.Entry<String, Integer>> byKey = Map.Entry.comparingByKey()
            Comparator<Map.Entry<String, Integer>> byValue = Map.Entry.comparingByValue()
            def entries = new ArrayList<Map.Entry<String, Integer>>([b: 1, a: 2].entrySet())
            assert entries.sort(false, byKey)*.key == ['a', 'b']
            assert entries.sort(false, byValue)*.key == ['b', 'a']
        '''

        // the variable has the declared type
        shouldFailWithMessages '''
            Comparator<Map.Entry<Integer, Integer>> byKey = Map.Entry.comparingByKey()
            Comparator<Map.Entry<String, Integer>> other = byKey
        ''',
            'Cannot assign java.util.Comparator<java.util.Map$Entry<java.lang.Integer, java.lang.Integer>> to: java.util.Comparator<java.util.Map$Entry<java.lang.String, java.lang.Integer>>'
    }

    // GROOVY-12755
    @Test
    void testVariadicMethodReferenceTakesElementTypeFromFunctionalInterface() {
        assertScript '''
            List<List<String>> lists = ['x', 'y'].stream().map(Arrays::asList).toList()
            assert lists == [['x'], ['y']]
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeArgumentOfArrayType() {
        for (code in [
                'List<Long[]> list = Collections.singletonList(new Integer[]{1, 2})',
                'Optional<Long[]> o = Optional.of(new Integer[]{1})',
                'List<long[]> list = Collections.singletonList(new int[]{1})'
        ]) {
            shouldFailWithMessages code, 'Incompatible generic argument types'
        }

        assertScript '''
            List<Number[]> numbers = Collections.singletonList(new Integer[]{1})
            List<int[]> ints = Collections.singletonList(new int[]{1})
            List<Object> objects = Collections.singletonList(new Integer[]{1})
            assert numbers[0][0] == 1 && ints[0][0] == 1 && objects.size() == 1
        '''
    }

    // GROOVY-12755
    @Test
    void testSpreadAndCollectAreCheckedAgainstBoundsOfTarget() {
        for (items in ['List<Object>', 'List<T>']) { // getClass() is typed by the erasure of T
            shouldFailWithMessages """
                def <T> void classes($items items) {
                    List<Class<? extends T>> list = items*.getClass()
                }
            """,
                'Cannot assign java.util.List<java.lang.Class<?>> to: java.util.List<java.lang.Class<? extends T>>'
        }

        for (code in [
                'void test(List<List> raw) { List<Class<? extends List<String>>> list = raw*.getClass() }',
                'void test(List<Class<? extends List>> raw) { List<Class<? extends List<String>>> list = raw.collect { it } }',
                'List<Class<? extends List<String>>> test(ArrayList<Class<? extends List>> raw) { raw }'
        ]) {
            shouldFailWithMessages code,
                'Class<? extends java.util.List>> to: java.util.List<java.lang.Class<? extends java.util.List<java.lang.String>>>'
        }

        assertScript '''
            void test(List<String> strings, List<Object> objects, List<Class<? extends List>> lists) {
                List<Class<? extends CharSequence>> a = strings*.getClass()
                List<Class<?>> b = objects*.getClass()
                List<Class<? extends List>> c = lists.collect { it }
                assert a == [String] && b == [String] && c == [ArrayList]
            }
            test(['a'], ['b'], [ArrayList])
        '''
    }

    // GROOVY-12755
    @Test
    void testTypeArgumentOfCallNamedLikeTypeParameterOfReceiver() {
        assertScript '''
            def <T> List<Class<? extends T>> classes(List<T> items, Class<T> type) {
                Class<?> c = items[0].getClass()
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.lang.Class<? extends T>'
                })
                def one = c.asSubclass(type)
                List<Class<? extends T>> list = items*.getClass()*.asSubclass(type)
                list
            }
            assert classes(['a'], CharSequence) == [String]
        '''
    }

    // GROOVY-12775
    @Test
    void testCollectOfClassIsCheckedAgainstEnclosingTypeParameter() {
        shouldFailWithMessages '''
            def <T> void classes(List<Object> items) {
                List<Class<? extends T>> list = items.collect { it.getClass() }
            }
        ''',
            'Cannot assign'
    }

    // GROOVY-12772
    @Test
    void testClosureResultIsCheckedAgainstEnclosingTypeParameter() {
        shouldFailWithMessages '''
            def <T> List<T> cast(List<String> strings) {
                List<T> list = strings.collect { String s -> s }
                list
            }
        ''',
            'Cannot assign'
    }

    // GROOVY-12773
    @Test
    void testArgumentIsCheckedAgainstBoundOfEnclosingTypeParameter() {
        shouldFailWithMessages '''
            def <U extends Number> List<Class<? extends U>> classes(Class<? extends Number> c) {
                List<Class<? extends U>> list = Collections.singletonList(c)
                list
            }
        ''',
            'Cannot assign'
    }

    // GROOVY-12769
    @Test
    void testClassOfTypeVariableIsNotTypeArgumentOfGenericCall() {
        shouldFailWithMessages '''
            def <U> Class<? extends U> classOf(U u) {
                List<Class<? extends U>> list = Collections.singletonList(u.getClass())
                list[0]
            }
        ''',
            'Cannot assign'
    }

    // GROOVY-12774
    @Test
    void testRawBoundArgumentOfParameterizedReceiver() {
        shouldFailWithMessages '''
            void test(Map<String, Class<? extends List<String>>> map, Class<? extends List> raw) {
                map.put('k', raw)
            }
        ''',
            'Cannot call'
    }

    // GROOVY-12775
    @Test
    void testClassArgumentOfCollectIsCheckedAgainstTarget() {
        shouldFailWithMessages '''
            class IntList extends ArrayList<Integer> { }
            List<Class<? extends List<String>>> list = [IntList].collect { it }
        ''',
            'Cannot assign'
    }

    // GROOVY-12770
    @Test
    void testClassAfterInstanceofIsCheckedAsClass() {
        shouldFailWithMessages '''
            void test(Serializable s) {
                if (s instanceof Class) {
                    Class<? extends Number> c = s
                }
            }
        ''',
            'Cannot assign'
    }

    // GROOVY-12776
    @Test
    void testConstructorReferenceIsCheckedAgainstParametersOfGenericCall() {
        shouldFailWithMessages '''
            import java.util.function.Function
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            Function<Object, Object> f = toFunction(StringBuilder::new)
        ''',
            'Cannot assign'
    }

    // GROOVY-12777
    @Test
    void testMethodReferenceIsCheckedAgainstBoundsForGenericCallAsArgument() {
        shouldFailWithMessages '''
            import java.util.function.Consumer
            class C {
                static <T extends Number> void takeNumber(T t) { }
            }
            def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
            void use(Consumer<String> c) { c.accept('x') }
            use(toConsumer(C::takeNumber))
        ''',
            'Cannot call'
    }

    // GROOVY-12778
    @Test
    void testMethodReferenceIsCheckedAgainstBoundNamingItsTypeParameter() {
        shouldFailWithMessages '''
            import java.util.function.BinaryOperator
            class C {
                static <T extends Comparable<T>> T max(T a, T b) { a.compareTo(b) >= 0 ? a : b }
            }
            def <T> BinaryOperator<T> toBinaryOperator(BinaryOperator<T> b) { b }
            BinaryOperator<Object> max = toBinaryOperator(C::max)
        ''',
            'Cannot assign'
    }

    // GROOVY-12779
    @Test
    void testExtensionMethodReferenceWithParametersForGenericCall() {
        assertScript '''
            import java.util.function.BiFunction
            def <T, U, R> BiFunction<T, U, R> toBiFunction(BiFunction<T, U, R> fn) { fn }
            BiFunction<List<String>, String, String> join = toBiFunction(List::join)
            assert join.apply(['a', 'b'], '-') == 'a-b'
        '''

        def err = assertThrows(MultipleCompilationErrorsException) {
            shell.evaluate '''
                import java.util.function.BiFunction
                def <T, U, R> BiFunction<T, U, R> toBiFunction(BiFunction<T, U, R> fn) { fn }
                BiFunction<List<String>, Integer, String> badParam = toBiFunction(List::join)
            '''
        }
        assert err.message.contains('Incompatible generic argument types')

        shouldFailWithMessages '''
            import java.util.function.BiFunction
            def <T, U, R> BiFunction<T, U, R> toBiFunction(BiFunction<T, U, R> fn) { fn }
            BiFunction<List<String>, String, Integer> badReturn = toBiFunction(List::join)
        ''',
            'Incompatible generic argument types'
    }

    // GROOVY-12780
    @Test
    void testMethodReferenceReturningTypeParameterOfReceiverForBoundedTypeParameter() {
        assertScript '''
            Comparator<Map.Entry<String, Integer>> byKey = Comparator.comparing(Map.Entry::getKey)
            def entries = new ArrayList<Map.Entry<String, Integer>>([b: 1, a: 2].entrySet())
            assert entries.sort(false, byKey)*.key == ['a', 'b']
        '''
    }

    // GROOVY-12755
    @Test
    void testVariableWithTypeOfItsValueIsNotTypedByParameter() {
        shouldFailWithMessages '''
            void takes(List<Class<?>> list) { }
            def classes = Collections.singletonList('x'.getClass())
            takes(classes)
        ''',
            '#takes(java.util.List<java.lang.Class<?>>) with arguments [java.util.List<java.lang.Class<? extends java.lang.String>>]. Declare variable classes as java.util.List<java.lang.Class<?>> to pass it'

        shouldFailWithMessages '''
            void takes(List<Class<?>> list) { }
            var classes = ['x']*.getClass()
            takes(classes)
        ''',
            '. Declare variable classes as java.util.List<java.lang.Class<?>> to pass it'

        // no hint where declaring the variable with the parameter type would not compile
        def err = assertThrows(MultipleCompilationErrorsException) {
            shell.evaluate '''
                void takes(List<Class<?>> list) { }
                List<Class<? extends String>> typed = Collections.singletonList('x'.getClass())
                def classes = typed
                takes(classes)
            '''
        }
        assert err.message.contains('with arguments [java.util.List<java.lang.Class<? extends java.lang.String>>]')
        assert !err.message.contains('Declare variable')

        // nor where the declaration would need a conversion of the elements
        err = assertThrows(MultipleCompilationErrorsException) {
            shell.evaluate '''
                void takes(List<Long> list) { }
                def numbers = Collections.singletonList(1)
                takes(numbers)
            '''
        }
        assert err.message.contains('with arguments [java.util.List<java.lang.Integer>]')
        assert !err.message.contains('Declare variable')

        assertScript '''
            void takes(List<Class<?>> list) { assert list == [String] }
            List<Class<?>> classes = Collections.singletonList('x'.getClass())
            takes(classes)
        '''
    }

    // GROOVY-12755
    @Test
    void testTargetTypeDoesNotAdmitWildcardArgumentForItsTypeArgument() {
        shouldFailWithMessages '''
            public <T extends Number> List<T> same(List<T> list) { list }
            List<Number> test(List<? extends Number> list) { same(list) }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<? extends java.lang.Number> to: java.util.List<java.lang.Number>'
    }

    // GROOVY-12755
    @Test
    void testSpreadTakesElementTypeFromTarget() {
        assertScript '''
            class Person { String name; Integer age }
            List<Class<?>> classes(List<String> list) { list*.getClass() }
            Collection<Class<?>> types(List<String> list) { list*.class }
            List<CharSequence> names(List<Person> people) { people*.name }
            Iterable<Number> ages(List<Person> people) {
                List<Number> ages = people*.age
                ages.add(1.5d)
                ages
            }
            assert classes(['x']) == [String]
            assert types(['x']) == [String]
            assert names([new Person(name: 'n')]) == ['n']
            assert ages([new Person(age: 3)]) == [3, 1.5d]
        '''

        shouldFailWithMessages '''
            List<Class<? extends Number>> classes(List<String> list) { list*.getClass() }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Class<? extends java.lang.String>> to: java.util.List<java.lang.Class<? extends java.lang.Number>>'

        shouldFailWithMessages '''
            List<Class<?>> classes(List<String> list) {
                def classes = list*.getClass()
                classes
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Class<? extends java.lang.String>> to: java.util.List<java.lang.Class<?>>'
    }

    // GROOVY-12754
    @Test
    void testWildcardNestedInCaptureBoundForTypeParameterOfBound() {
        for (type in ['String', 'Integer']) {
            shouldFailWithMessages """
                public <T extends Number, U extends List<T>> int count(Class<U> type) { 1 }
                void test(Class<? extends ArrayList<? extends $type>> type) {
                    count(type)
                }
            """,
                '#count(java.lang.Class<U>) with arguments [java.lang.Class<? extends java.util.ArrayList<? extends '
        }
    }

    // GROOVY-12755
    @Test
    void testWildcardArgumentForDiamondConstructor() {
        assertScript '''
            class Holder<T extends Number> {
                T value
                Holder(List<T> list) { value = list.get(0) }
            }
            class Any<T> {
                T value
                Any(List<T> list) { value = list.get(0) }
            }
            def test(List<? extends Integer> list) {
                Number n = new Holder<>(list).value
                assert n == 4
                assert new Any<>(list).value == 4
            }
            test([4])
        '''

        shouldFailWithMessages '''
            class Holder<T extends Number> {
                T value
                Holder(List<T> list) { value = list.get(0) }
            }
            def test(List<? extends String> list) {
                new Holder<>(list).value
            }
        ''',
            'Holder#<init>(java.util.List<'
    }

    // GROOVY-12754
    @Test
    void testWildcardArgumentWithoutUpperBoundForJdkMethods() {
        shouldFailWithMessages '''
            import java.lang.reflect.Method
            def test(Method method, Class<?> type) {
                method.getAnnotation(type)
            }
        ''',
            '#getAnnotation(java.lang.Class<T>) with arguments [java.lang.Class<?>]'

        for (type in ['List<?>', 'List<? super Integer>']) {
            shouldFailWithMessages """
                void test($type list) {
                    Collections.sort(list)
                }
            """,
                '#sort(java.util.List<T>) with arguments [java.util.List<?'
        }

        assertScript '''
            import java.lang.annotation.Annotation
            import java.lang.reflect.Method
            Annotation annotationOf(Method method, Class<? extends Annotation> type) {
                method.getAnnotation(type)
            }
            def sorted(List<?> list) {
                Collections.sort((List) list)
                list
            }
            assert annotationOf(Object.getMethod('toString'), Deprecated) == null
            assert sorted([3, 1, 2]) == [1, 2, 3]
        '''
    }

    // GROOVY-12765
    @Test
    void testDiamondTypeArgumentsAreCheckedAgainstTarget() {
        shouldFailWithMessages '''
            class Holder<T> {
                List<T> items
                Holder(List<T> items) { this.items = items }
            }
            void test(List<Integer> integers, List<? extends Integer> wildcard) {
                Holder<Number> one = new Holder<>(integers)
                Holder<Number> two = new Holder<>(wildcard)
            }
        ''',
            'java.util.List<java.lang.Integer>',
            'java.util.List<? extends java.lang.Integer>'
    }

    // GROOVY-12754, GROOVY-12766
    @Test
    void testExplicitTypeArgumentForWildcardArgument() {
        // capture conversion allows inferring E from List<? extends Integer>
        assertScript '''
            def <E> E first(List<E> list) { list.get(0) }
            void test(List<? extends Integer> list) {
                Integer i = first(list)
                assert i == 4
                Double d = first(list)                  // numeric conversion of the Integer
                assert d == 4.0d
            }
            test([4])
        '''

        // JLS 4.5.1 / 15.12.2: List<? extends Integer> is not a List<Integer> for explicit <Integer>
        shouldFailWithMessages '''
            def <E> E first(List<E> list) { list.get(0) }
            void test(List<? extends Integer> list) {
                Integer i = this.<Integer>first(list)
            }
        ''',
            '#first(java.util.List<E>) with arguments [java.util.List<? extends java.lang.Integer>]'

        shouldFailWithMessages '''
            def <T> void add(List<T> list, T value) { list.add(value) }
            void test(List<? extends CharSequence> list) {
                this.<CharSequence>add(list, 'hello')
            }
        ''',
            '#add(java.util.List<T>, T) with arguments [java.util.List<? extends java.lang.CharSequence>, java.lang.String]'
    }

    // GROOVY-12766
    @Test
    void testExplicitTypeArgumentIsCheckedAgainstArguments() {
        shouldFailWithMessages '''
            def <E> E first(List<E> list) { list.get(0) }
            def <T> void add(List<T> list, T value) { list.add(value) }
            void test(List<? extends CharSequence> chars, List<StringBuilder> builders) {
                String s = this.<String>first(chars)
                this.<CharSequence>add(builders, 'hello')
                List<? extends CharSequence> local = new ArrayList<StringBuilder>()
                this.<CharSequence>add(local, 'hello')
            }
        ''',
            '#first(java.util.List<E>) with arguments [java.util.List<? extends java.lang.CharSequence>]',
            '#add(java.util.List<T>, T) with arguments [java.util.List<java.lang.StringBuilder>, java.lang.String]',
            '#add(java.util.List<T>, T) with arguments [java.util.ArrayList<java.lang.StringBuilder>, java.lang.String]'
    }

    // GROOVY-12766
    @Test
    void testInferredTypeArgumentIsCheckedAgainstArguments() {
        shouldFailWithMessages '''
            def <T> void add(List<T> list, T value) { list.add(value) }
            void test(List<StringBuilder> builders, List<CharSequence> chars) {
                add(builders, 'hello')
                add(chars, 42)
            }
        ''',
            '#add(java.util.List<T>, T) with arguments [java.util.List<java.lang.StringBuilder>, java.lang.String]',
            '#add(java.util.List<T>, T) with arguments [java.util.List<java.lang.CharSequence>, int]'
    }

    // GROOVY-12765
    @Test
    void testDiamondTargetCheckingEdgeCases() {
        // valid target types (exact, covariant wildcard, contravariant wildcard, nested diamond in call)
        assertScript '''
            class Holder<T> {
                List<T> items
                Holder(List<T> items) { this.items = items }
            }
            class Box<T> {
                T value
                Box() {}
                Box(T value) { this.value = value }
            }
            class Pair<A, B> {
                A first
                B second
                String tag
                Pair(String tag) { this.tag = tag }
                Pair(A first, B second) { this.first = first; this.second = second }
            }
            def <X> Box<X> id(Box<X> b) { b }
            def <X> List<X> wrap(X x) { [x] }
            def <X, Y> Pair<X, Y> idPair(Pair<X, Y> p) { p }
            void test(List<Number> numbers, List<Integer> integers) {
                Holder<Number> exact = new Holder<>(numbers)
                Holder<? extends Number> cov = new Holder<>(integers)
                Holder<? super Number> contra = new Holder<>(numbers)
                Pair<String, ? super Number> mixed = new Pair<>('a', 1)
                Box<String> nested = id(new Box<>())
                Pair<String, Number> tagged = idPair(new Pair<>('ok'))
                List<List<String>> wrappedDiamond = wrap(new ArrayList<>())
                assert exact.items == numbers && cov.items == integers && contra.items == numbers && mixed.first == 'a' && nested.value == null && tagged.tag == 'ok' && wrappedDiamond.size() == 1
            }
            test([1, 2.5d], [1, 2])
        '''

        // diamond passed as argument to method expecting Holder<Number>
        shouldFailWithMessages '''
            class Holder<T> {
                List<T> items
                Holder(List<T> items) { this.items = items }
            }
            void takes(Holder<Number> h) {}
            void test(List<Integer> integers) {
                takes(new Holder<>(integers))
            }
        ''',
            'java.util.List<java.lang.Integer>'

        // diamond wrapped in generic calls (invariant, wildcard-rejecting, unrelated, fixed-supertype subclass, and non-empty enclosing-placeholder targets)
        shouldFailWithMessages '''
            class Holder<T> {
                List<T> items
                Holder(List<T> items) { this.items = items }
            }
            class StrList<X> extends ArrayList<String> {}
            class ListPair<A, B> {
                ListPair(List<B> items) {}
            }
            def <X> X id(X x) { x }
            def <X> List<X> wrap(X x) { [x] }
            def <X, Y> ListPair<X, Y> idPair(ListPair<X, Y> p) { p }
            void test(List<Integer> integers) {
                Holder<Number> h = id(new Holder<>(integers))
                Holder<? super Number> h2 = id(new Holder<>(integers))
                Map<String, Integer> m = id(new ArrayList<>())
                List<Set<String>> badWrapped = wrap(new ArrayList<>())
                List<Integer> badSub = id(new StrList<>())
                ListPair<String, Number> badPair = idPair(new ListPair<>(integers))
            }
        ''',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Cannot assign value of type java.util.ArrayList',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Cannot call ListPair#<init>(java.util.List<Y>)',
            'Incompatible generic argument types'

        // diamond with supertype target
        shouldFailWithMessages '''
            class Base<A> {
                Base(List<A> items) {}
            }
            class Sub<B> extends Base<B> {
                Sub(List<B> items) { super(items) }
            }
            void test(List<Integer> integers) {
                Base<Number> b = new Sub<>(integers)
            }
        ''',
            'java.util.List<java.lang.Integer>'

        // diamond with wildcard target whose concrete bound rejects argument
        shouldFailWithMessages '''
            class Holder<T> {
                Holder(List<T> items) {}
            }
            void test(List<Integer> integers) {
                Holder<? super Number> h = new Holder<>(integers)
            }
        ''',
            'java.util.List<java.lang.Integer>'
    }

    // GROOVY-12766
    @Test
    void testExplicitAndInferredTypeArgumentsEdgeCases() {
        // valid explicit type arguments, variance, bounds, poly list/map literals, and 0-varargs
        assertScript '''
            def <T> T id(T x) { x }
            def <T extends Number> T num(T x) { x }
            def <T> T read(List<? extends T> list) { list.get(0) }
            def <T> void write(List<? super T> list, T value) { list.add(value) }
            def <T> void acceptList(List<T> list, T... more) { list.addAll(Arrays.asList(more)) }
            def <T> List<T> takeWithClass(List<T> list, Class<T> type) { list }
            def <T> Map<String, T> takeMapWithClass(Map<String, T> map, Class<T> type) { map }
            def <T extends Number> List<T> bounded() { Collections.emptyList() }
            def <U extends Number> List<U> forwardBounded() { this.<U>bounded() }
            def <T extends Number & Comparable<T>> List<T> multiBounded() { Collections.emptyList() }
            def <U extends Number & Comparable<U>> List<U> forwardMultiBound() { this.<U>multiBounded() }
            class GenericCtor<X> {
                List<X> items
                <T> GenericCtor(List<T> empty, X item) { items = [item] }
            }

            assert this.<Number>id(1) == 1
            assert this.<Integer>num(2) == 2
            assert this.<CharSequence>read(['a']) == 'a'
            List<CharSequence> cs = []
            this.<String>write(cs, 'ok')
            assert cs == ['ok']
            this.<String>acceptList(['a'])
            assert takeWithClass(['a'], CharSequence) == ['a']
            assert takeWithClass([], CharSequence) == []
            assert takeMapWithClass([k: 'a'], CharSequence) == [k: 'a']
            assert takeMapWithClass([:], CharSequence) == [:]
            assert this.<Integer>forwardBounded() == []
            assert this.<Integer>forwardMultiBound() == []
            assert new <String>GenericCtor<Integer>(Collections.emptyList(), 7).items == [7]
        '''

        // narrowed local variable with inferred T (no explicit type arg) must fail under both STC and SC
        shouldFailWithMessages '''
            def <T> void add(List<T> list, T value) { list.add(value) }
            void test() {
                List<? extends CharSequence> local = new ArrayList<StringBuilder>()
                add(local, 'hello')
            }
        ''',
            '#add(java.util.List<T>, T) with arguments [java.util.ArrayList<java.lang.StringBuilder>, java.lang.String]'

        // explicit type argument violating upper bound on 0-arg method
        shouldFailWithMessages '''
            def <T extends Number> List<T> numbers() { Collections.emptyList() }
            void test() {
                this.<String>numbers()
            }
        ''',
            '#numbers() with arguments []'

        // explicit rigid type variable violating upper bound
        shouldFailWithMessages '''
            def <T extends Number> List<T> numbers() { Collections.emptyList() }
            def <U> List<U> bad() {
                this.<U>numbers()
            }
        ''',
            '#numbers() with arguments []'

        // explicit type argument checked on varargs call with zero trailing arguments
        shouldFailWithMessages '''
            def <T> void append(List<T> list, T... more) {}
            void test(List<StringBuilder> builders) {
                this.<CharSequence>append(builders)
            }
        ''',
            '#append(java.util.List<T>, T[]) with arguments [java.util.List<java.lang.StringBuilder>]'

        // 3-arg multi-step widening re-checks middle argument
        shouldFailWithMessages '''
            def <T> void triple(T a, List<T> b, T c) {}
            void test(List<Number> numbers) {
                triple(1, numbers, new Object())
            }
        ''',
            '#triple(T, java.util.List<T>, T) with arguments [int, java.util.List<java.lang.Number>, java.lang.Object]'

        // widening that breaks upper bound
        shouldFailWithMessages '''
            def <T extends Comparable<T>> void pair(T a, T b) {}
            void test() {
                pair('a', 1)
            }
        ''',
            '#pair(T, T) with arguments [java.lang.String, int]'

        // incompatible list and map literals with Class<T>
        shouldFailWithMessages '''
            def <T> void takeList(List<T> list, Class<T> type) {}
            def <T> void takeMap(Map<String, T> map, Class<T> type) {}
            void test() {
                takeList([1], CharSequence)
                takeMap([k: 1], CharSequence)
            }
        ''',
            '#takeList(java.util.List<T>, java.lang.Class<T>)',
            '#takeMap(java.util.Map<java.lang.String, T>, java.lang.Class<T>)'

        // explicit constructor type argument checked against constructor parameter
        shouldFailWithMessages '''
            class Box<X> {
                <T extends Number> Box(List<T> items) {}
            }
            void test(List<String> strings) {
                new <String>Box<Object>(strings)
            }
        ''',
            'Box#<init>(java.util.List<T>) with arguments [java.util.List<java.lang.String>]'

        // multi-bound rejection (U extends Number only, missing Comparable<U>)
        shouldFailWithMessages '''
            def <T extends Number & Comparable<T>> List<T> multiBounded() { Collections.emptyList() }
            def <U extends Number> List<U> badMulti() { this.<U>multiBounded() }
        ''',
            '#multiBounded() with arguments []'

        // inner class calling outer generic method with explicit type argument
        assertScript '''
            class Outer {
                <T extends Number> T idNum(T x) { x }
                class Inner {
                    Number ok() { idNum(1) }
                    Number explicitOk() { Outer.this.<Integer>idNum(2) }
                }
            }
            def inner = new Outer().new Inner()
            assert inner.ok() == 1 && inner.explicitOk() == 2
        '''

        shouldFailWithMessages '''
            class Outer {
                <T extends Number> List<T> nums() { Collections.emptyList() }
                class Inner {
                    List<String> bad() { this.<String>nums() }
                }
            }
        ''',
            '#nums() with arguments []'

        // method type parameter bounded by enclosing rigid type variable & parameterized bound & open bound & poly literal with rigid var
        assertScript '''
            class C<E> {
                <U extends E> U take(U u) { u }
                <L extends List<E>> L takeList(L list) { list }
                <T> List<T> takeWithClass(List<T> list, Class<T> type) { list }
                List<E> usePoly(E e, Class<E> cls) { takeWithClass([e], cls) }
            }
            def <A, B extends Collection<A>> B openBound(B b1, B b2) { b1 }
            def c = new C<String>()
            assert c.<String>take('ok') == 'ok'
            assert c.<List<String>>takeList(['ok']) == ['ok']
            assert c.usePoly('ok', String) == ['ok']
            Set<String> s = new HashSet<String>(['y'])
            assert openBound(['x'], s) == ['x']
        '''

        shouldFailWithMessages '''
            class C<E> {
                <U extends E> U take(U u) { u }
                <L extends List<E>> L takeList(L list) { list }
                void bad(List<String> strings) {
                    this.<String>take('a')
                    this.<List<String>>takeList(strings)
                }
            }
        ''',
            '#take(U) with arguments [java.lang.String]',
            '#takeList(L) with arguments [java.util.List<java.lang.String>]'

        // pass-2 incompatible invariant wildcard argument after second argument widens T
        shouldFailWithMessages '''
            def <T> void pairClass(List<Class<? extends T>> a, T b) {}
            void test(List<Class<? extends Integer>> a, Number b) {
                pairClass(a, b)
            }
        ''',
            '#pairClass(java.util.List<java.lang.Class<? extends T>>, T) with arguments [java.util.List<java.lang.Class<? extends java.lang.Integer>>, java.lang.Number]'
    }

    // GROOVY-12769, GROOVY-12772, GROOVY-12773, GROOVY-12775
    @Test
    void testTargetTypingWithEnclosingTypeVariablesAndSubtypes() {
        // legal cases: same type var, bounded subtype var, null closure result, subtype of parameterized class,
        // non-static generic method on parameterized/raw receiver, wildcard target with bounded type parameter, array return
        assertScript '''
            class StrList extends ArrayList<String> {}
            class Box<X> {
                <Y> Map<X, Y> makeMap() { Collections.emptyMap() }
                <Y> List<Y> single(Y y) { [y] }
            }
            static <T extends Number> List<T> numbers() { Collections.emptyList() }
            static <T> T[] emptyArray() { null }

            def <T> List<T> identity(List<T> items) {
                List<T> list = items.collect { it }
                list
            }
            def <T, U extends T> List<T> widen(List<U> items) {
                List<T> list = items.collect { it }
                list
            }
            def <T, U extends T> List<Class<? extends T>> widenClass(Class<? extends U> c) {
                List<Class<? extends T>> list = Collections.singletonList(c)
                list
            }
            def <T> List<T> nulls(List<String> items) {
                List<T> list = items.collect { null }
                list
            }
            def <U extends Number> List<U> boundedOk() {
                List<U> list = numbers()
                list
            }
            List<Class<? extends List<String>>> strListClasses() {
                [StrList].collect { it }
            }
            void checks(Box<String> box, Box rawBox) {
                Map<String, Integer> m = box.makeMap()
                Map<String, Integer> rawM = rawBox.makeMap()
                List<Number> rawNums = rawBox.single(1)
                List<?> w1 = numbers()
                List<? extends Serializable> w2 = numbers()
                List<String>[] arr = emptyArray()
                assert m.isEmpty() && rawM.isEmpty() && rawNums == [1] && w1.isEmpty() && w2.isEmpty() && arr == null
            }

            assert identity(['a']) == ['a']
            assert widen(['a']) == ['a']
            assert widenClass(Integer) == [Integer]
            assert nulls(['a']) == [null]
            assert this.<Integer>boundedOk() == []
            assert strListClasses() == [StrList]
            checks(new Box<String>(), new Box())
        '''

        // enclosing type variable named E colliding with collect's own E
        shouldFailWithMessages '''
            def <E> List<E> cast(List<String> strings) {
                List<E> list = strings.collect { String s -> s }
                list
            }
        ''',
            'Cannot assign'

        // distinct unrelated enclosing type variables U vs T and unreachable bound chain V extends U
        shouldFailWithMessages '''
            def <T, U> List<T> wrong(List<U> items) {
                List<T> list = items.collect { it }
                list
            }
            def <T, U, V extends U> List<T> wrongChain(List<V> items) {
                List<T> list = items.collect { it }
                list
            }
        ''',
            'Cannot assign',
            'Cannot assign'

        // invariant List<T> target receiving List<String> and List<U>
        shouldFailWithMessages '''
            def <T> List<List<T>> wrapStr(List<String> s) {
                List<List<T>> list = Collections.singletonList(s)
                list
            }
            def <T, U> List<List<T>> wrapOther(List<U> u) {
                List<List<T>> list = Collections.singletonList(u)
                list
            }
        ''',
            'Cannot assign',
            'Cannot assign'

        // direct Class<? extends List<String>> assigned non-generic IntList
        shouldFailWithMessages '''
            class IntList extends ArrayList<Integer> {}
            Class<? extends List<String>> c = IntList
        ''',
            'Cannot assign'

        // enclosing unbounded U does not satisfy <T extends Number>
        shouldFailWithMessages '''
            static <T extends Number> List<T> numbers() { Collections.emptyList() }
            def <U> List<U> bad() {
                List<U> list = numbers()
                list
            }
        ''',
            'Cannot assign'

        // non-static generic method on parameterized receiver with mismatched receiver type arg
        shouldFailWithMessages '''
            class Box<X> {
                <Y> Map<X, Y> makeMap() { Collections.emptyMap() }
            }
            void test(Box<String> box) {
                Map<Integer, Integer> m = box.makeMap()
            }
        ''',
            'Cannot assign'

        // wildcard target incompatible with method upper bound, unrelated nested generic call, and multi-statement closure
        shouldFailWithMessages '''
            import java.util.function.Supplier
            static <T extends Number> List<T> numbers() { Collections.emptyList() }
            static <T> Supplier<T> toSupplier(Supplier<T> s) { s }
            static <T> List<T> wrap(T x) { [x] }
            List<? extends String> bad = numbers()
            List<Set<String>> unrelated = wrap(Collections.singletonList('a'))
            Supplier<List<String>> multi = toSupplier { def x = 1; Collections.emptyList() }
        ''',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign'
    }

    // GROOVY-12774
    @Test
    void testRawBoundArgumentOfParameterizedReceiverVariants() {
        assertScript '''
            class StrList extends ArrayList<String> {}
            class Box<T> {
                T value
                void set(T v) { value = v }
            }
            void test(Map<String, Class<? extends List<String>>> map, Box<Class<? extends List<String>>> box,
                      Class<? extends List<String>> exact, Map rawMap, Class<? extends List> raw) {
                map.put('a', exact)
                map['b'] = StrList
                box.set(StrList)
                rawMap.put('c', raw)
                assert map['b'] == StrList && box.value == StrList && rawMap['c'] == raw
            }
            test([:], new Box<>(), StrList, [:], ArrayList)
        '''

        shouldFailWithMessages '''
            class Box<T> {
                T value
                void set(T v) { value = v }
            }
            void test(Map<String, Class<? extends List<String>>> map,
                      Box<Class<? extends List<String>>> box,
                      List<Class<? extends List<String>>> list,
                      Class<? extends List> raw) {
                map['k'] = raw
                box.set(raw)
                box.value = raw
                list.add(raw)
            }
        ''',
            'Cannot call',
            'Cannot call',
            'Cannot assign',
            'Cannot call'
    }

    // GROOVY-12776, GROOVY-12777
    @Test
    void testOpenGenericCallContexts() {
        // valid constructor/method references in assignment, argument, return, lambda/closure return, ternary, and void SAM
        assertScript '''
            import java.util.function.*
            class C {
                static <T extends Number> void takeNumber(T t) {}
            }
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
            String useFn(Function<String, StringBuilder> fn) { fn.apply('hi').toString() }
            void useConsumer(Consumer<Integer> c) { c.accept(1) }
            Function<CharSequence, StringBuilder> makeFn() { toFunction(StringBuilder::new) }

            Function<String, StringBuilder> f1 = toFunction(StringBuilder::new)
            Function<Integer, StringBuilder> f2 = toFunction(StringBuilder::new)
            Supplier<Function<String, StringBuilder>> s1 = () -> toFunction(StringBuilder::new)
            Supplier<Function<String, StringBuilder>> s2 = { toFunction(StringBuilder::new) }
            boolean flag = true
            Function<String, StringBuilder> f3 = flag ? toFunction(StringBuilder::new) : { String x -> new StringBuilder(x) }
            Consumer<String> c1 = toConsumer(StringBuilder::new)
            Map<String, Integer> m = Collections.singletonMap('k', null)

            assert f1.apply('a').toString() == 'a'
            assert f2.apply(16).capacity() == 16
            assert useFn(toFunction(StringBuilder::new)) == 'hi'
            assert makeFn().apply('ok').toString() == 'ok'
            assert s1.get().apply('lam').toString() == 'lam'
            assert s2.get().apply('clo').toString() == 'clo'
            assert f3.apply('ter').toString() == 'ter'
            c1.accept('ignored')
            useConsumer(toConsumer(C::takeNumber))
            assert m == [k: null]
        '''

        // open generic call in argument position, method return, lambda return, closure return, nested call, and ternary
        shouldFailWithMessages '''
            import java.util.function.*
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            void use(Function<Object, Object> fn) {}
            Function<Object, Object> ret() { toFunction(StringBuilder::new) }
            void test(boolean flag) {
                use(toFunction(StringBuilder::new))
                Supplier<Function<Object, Object>> s1 = () -> toFunction(StringBuilder::new)
                Supplier<Function<Object, Object>> s2 = { toFunction(StringBuilder::new) }
                List<Function<Object, Object>> nested = Collections.singletonList(toFunction(StringBuilder::new))
                Function<Object, Object> ter = flag ? toFunction(StringBuilder::new) : Function.identity()
                Map<Integer, String> badMap = Collections.singletonMap('k', null)
            }
        ''',
            'Cannot assign',
            'Cannot call',
            'Cannot return',
            'Cannot return',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign'
    }

    // GROOVY-12766, GROOVY-12776
    @Test
    void testOpenOuterTypeParameterAndPolyLiteralEdgeCases() {
        // bounded outer type variable inner class construction and bounded/F-bounded open outer type parameters
        assertScript '''
            class Outer<T> {
                class Inner {
                    T value
                    Inner(T value) { this.value = value }
                }
            }
            class Box<A, R> {
                A first
                R second
                Box(A first, R second) { this.first = first; this.second = second }
            }
            def <O extends Outer<String>> String makeInner(O o) { new Outer.Inner(o, 'ok').value }
            def <A, K> Box<A, List<K>> makeBox(A a) { new Box<A, List<K>>(a, Collections.<K>emptyList()) }
            def <R, A extends Comparable<A>> R unwrapComp(Box<A, R> b) { b.second }
            def <R, A extends Number> R unwrapNum(Box<A, R> b) { b.second }

            assert makeInner(new Outer<String>()) == 'ok'
            List<String> l1 = unwrapComp(makeBox('tag'))
            List<String> l2 = unwrapNum(makeBox(1))
            assert l1.isEmpty() && l2.isEmpty()
        '''

        // invalid poly-literal widening to bounded rigid type variable,
        // bare bounded placeholder failure, and out-of-bound open outer type parameter argument
        shouldFailWithMessages '''
            class Box<A, R> {}
            def <T> List<T> combine(List<T> xs, T extra) { xs }
            def <U extends Number> List<U> badWiden(U u) { combine([1], u) }
            def <R, A extends List<Number>> List<R> bareOpen(A a) { Collections.emptyList() }
            def <R, A extends Number> R unwrapNum(Box<A, R> b) { null }
            def <A, K> Box<A, List<K>> makeBox(A a) { new Box<>() }

            List<String> s = bareOpen(['x'])
            List<String> m = unwrapNum(makeBox('not-a-number'))
        ''',
            'Cannot call',
            'Cannot call',
            'Cannot call'
    }

    // GROOVY-12766
    @Test
    void testMethodExplicitTypeArgumentCountMismatch() {
        assertScript '''
            def <T> T id(T x) { x }
            def <A, B> String pair(A a, B b) { "$a:$b" }
            String nonGeneric(Object o) { o.toString() }

            assert this.<String>id('ok') == 'ok'
            assert this.<String, Integer>pair('a', 1) == 'a:1'
            assert this.<String>nonGeneric(42) == '42'
            assert ['a', 'b'].<String, String>collect { it.toUpperCase() } == ['A', 'B']
        '''

        shouldFailWithMessages '''
            def <T> T id(T x) { x }
            def <A, B> String pair(A a, B b) { "$a:$b" }
            def r1 = this.<String, Integer>id('a')
            def r2 = this.<String>pair('a', 1)
            def r3 = ['a'].<String>collect { it }
        ''',
            'Incorrect number of method type arguments; required 1',
            'Incorrect number of method type arguments; required 2',
            'Incorrect number of method type arguments; required 2'
    }

    // GROOVY-12776, GROOVY-12777
    @Test
    void testTargetTypingConditionalAndClosureReturnSoundness() {
        assertScript '''
            import java.util.function.*
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            void test(boolean flag) {
                Function<String, StringBuilder> f1 = flag ? toFunction(StringBuilder::new) : null
                Function<String, StringBuilder> f2 = flag ? null : toFunction(StringBuilder::new)
                List<Number> l1 = flag ? Collections.emptyList() : [1]
                Map<String, Number> m1 = flag ? Collections.emptyMap() : [a: 1]
                Iterable rawIt = { ['a', 'b'].iterator() }
                assert f1.apply('hi').toString() == 'hi'
                assert f2 == null
                assert l1.isEmpty() && m1.isEmpty()
                assert rawIt.iterator().next() == 'a'
            }
            test(true)
        '''

        shouldFailWithMessages '''
            import java.util.function.*
            class C {
                static <T extends Number> void takeNumber(T t) {}
            }
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            def <T> Consumer<T> toConsumer(Consumer<T> c) { c }
            void test(boolean flag) {
                Function<Object, Object> f1 = flag ? toFunction(StringBuilder::new) : null
                Function<Object, Object> f2 = flag ? null : toFunction(StringBuilder::new)
                Consumer<String> c1 = flag ? toConsumer(C::takeNumber) : { String s -> }
                Function<Object, Object> f3 = toFunction(StringBuilder::new) ?: Function.identity()
                List<Integer> ints = [1]
                Supplier<List<Number>> s1 = { ints }
                Supplier<List<Number>> s2 = () -> ints
                Closure<List<Number>> cl = { -> ints }
                Iterable<Object> badIt = { ['a', 'b'].iterator() }
                List<?> wild = flag ? [] : null
                wild.add(1)
            }
        ''',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Cannot return value of type java.util.ArrayList<java.lang.Integer> for closure expecting java.util.List<java.lang.Number>',
            'Cannot return value of type java.util.ArrayList<java.lang.Integer> for lambda expecting java.util.List<java.lang.Number>',
            'Cannot return value of type java.util.ArrayList<java.lang.Integer> for closure expecting java.util.List<java.lang.Number>',
            'Cannot return value of type java.util.Iterator<java.lang.String> for closure expecting java.util.Iterator<java.lang.Object>',
            'Cannot call java.util.ArrayList#add(capture-of ?) with arguments [int]'
    }

    // GROOVY-12778
    @Test
    void testSelfBoundedMethodReferenceInferenceVariants() {
        for (ann in ['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic']) {
            assertScript """
                import java.util.function.*
                $ann
                class C {
                    static <T extends Comparable<? super T>> T max(T a, T b) { a.compareTo(b) >= 0 ? a : b }
                    static <T extends Comparable<? super T>> T same(T t) { t }
                    static <T> BinaryOperator<T> toBinaryOperator(BinaryOperator<T> b) { b }
                    static <A, R> Function<A, R> toFunction(Function<A, R> f) { f }
                    static <A, R> R apply(A a, Function<A, R> f) { f.apply(a) }
                    static <U extends Comparable<U>> BinaryOperator<U> lift() { toBinaryOperator(C::max) }
                    static void run() {
                        BinaryOperator<String> op = toBinaryOperator(C::max)
                        Function<String, String> f = toFunction(C::same)
                        BinaryOperator<Integer> lifted = C.<Integer>lift()
                        assert op.apply('a', 'b') == 'b'
                        assert f.apply('ok') == 'ok'
                        assert apply('hi', C::same) == 'hi'
                        assert lifted.apply(1, 2) == 2
                    }
                }
                C.run()
            """
        }

        shouldFailWithMessages '''
            import java.util.function.*
            class C {
                static <T extends Comparable<? super T>> T max(T a, T b) { a.compareTo(b) >= 0 ? a : b }
                static <T extends Comparable<? super T>> T same(T t) { t }
            }
            def <T> BinaryOperator<T> toBinaryOperator(BinaryOperator<T> b) { b }
            def <A, R> Function<A, R> toFunction(Function<A, R> f) { f }
            def op1 = toBinaryOperator(C::max)
            BinaryOperator<Object> op2 = toBinaryOperator(C::max)
            Function<Object, Object> f1 = toFunction(C::same)
            def f2 = toFunction(C::same)
        ''',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign'
    }

    // GROOVY-12780
    @Test
    void testComparatorComparingWithGenericReceiverMethodReference() {
        for (ann in ['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic']) {
            assertScript """
                $ann
                class Box<T> {
                    T value
                    Box(T value) { this.value = value }
                    T getValue() { value }
                }
                $ann
                class Runner {
                    static void run() {
                        def entries = new ArrayList<Map.Entry<String, Integer>>([b: 2, a: 1].entrySet())
                        Comparator<Map.Entry<String, Integer>> byKey = Comparator.comparing(Map.Entry::getKey)
                        Comparator<Map.Entry<String, Integer>> byVal = Comparator.comparing(Map.Entry::getValue)
                        Comparator<Map.Entry<? extends String, Integer>> byWildKey = Comparator.comparing(Map.Entry::getKey)
                        Comparator<Map.Entry<String, Integer>> byKeyCI = Comparator.comparing(Map.Entry::getKey, String.CASE_INSENSITIVE_ORDER)
                        Comparator<Map.Entry<String, Integer>> byKeyRev = Comparator.comparing(Map.Entry::getKey, Comparator.reverseOrder())
                        Comparator<Optional<String>> byOpt = Comparator.comparing(Optional::get)
                        Comparator<Box<String>> byBox = Comparator.comparing(Box::getValue)

                        assert entries.sort(false, byKey)*.key == ['a', 'b']
                        assert entries.stream().sorted(Comparator.comparing(Map.Entry::getKey)).toList()*.key == ['a', 'b']
                        assert entries.sort(false, byVal)*.value == [1, 2]
                        assert byWildKey.compare(Map.entry('a', 1), Map.entry('b', 2)) < 0
                        assert byKeyCI.compare(Map.entry('a', 1), Map.entry('A', 2)) == 0
                        assert entries.sort(false, byKeyRev)*.key == ['b', 'a']
                        assert byOpt.compare(Optional.of('a'), Optional.of('b')) < 0
                        assert byBox.compare(new Box<String>('a'), new Box<String>('b')) < 0
                    }
                }
                Runner.run()
            """
        }

        shouldFailWithMessages '''
            import java.util.function.Function
            void test() {
                Comparator<Map.Entry<Object, Integer>> bad1 = Comparator.comparing(Map.Entry::getKey)
                Comparator<Map.Entry> bad2 = Comparator.comparing(Map.Entry::getKey)
                Comparator<Map.Entry<?, Integer>> bad3 = Comparator.comparing(Map.Entry::getKey)
                Comparator<?> bad4 = Comparator.comparing(Map.Entry::getKey)
                def bad5 = Comparator.comparing(Map.Entry::getKey)
                Function<Map.Entry, Comparable> bad6 = Map.Entry::getKey
                Comparator<Optional<Object>> bad7 = Comparator.comparing(Optional::get)
                Comparator<Map.Entry<String, Integer>> bad8 = Comparator.comparing(Map.Entry::getKey, Comparator.<Integer>naturalOrder())
                Comparator<Map.Entry<Object, Integer>> bad9 = Comparator.comparing(Map.Entry::getKey, Comparator.reverseOrder())
            }
        ''',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign',
            'Invalid return type',
            'Cannot assign',
            'Cannot assign',
            'Cannot assign'
    }

    // GROOVY-12765, GROOVY-12766, GROOVY-12776
    @Test
    void testGenericsCornerCasesForTargetTypingAndLiterals() {
        assertScript '''
            import java.util.function.Function
            def <T, U extends T> List<T> wrap(U u) { [u] }
            def <T> List<T> join(List<T> a, List<T> b) { a }
            def <T> void acceptPair(T a, T b) {}

            assert wrap('ok') == ['ok']
            List<List<String>> ll = [[]]
            List<Map<String, Integer>> lm = [[:]]
            assert join([[]], [['a']]) == [[]]
            assert join([[:]], [[a: 1]]) == [[:]]
            Function<String, Integer> fn = { String s -> s.length() }
            acceptPair(fn, { String s -> 1 })
            assert ll == [[]] && lm == [[:]]
        '''

        shouldFailWithMessages '''
            import java.util.function.Function
            class IntBox<T> extends ArrayList<Integer> {}
            def <T> T id(T x) { x }
            def <T> List<T> badWrap() { ['x'] }
            def <T, R> Function<T, R> toFunction(Function<T, R> fn) { fn }
            void test() {
                Set<String> s1 = id(new ArrayList<>())
                List<String> s2 = id(new IntBox<>())
                Function<String, Integer> f = toFunction({ String s -> throw new RuntimeException() })
            }
        ''',
            'Incompatible generic argument types',
            'Cannot assign',
            'Incompatible generic argument types',
            'Incompatible generic argument types'
    }

    // GROOVY-12757
    @Test
    void testLambdaResultNamingCallerTypeParameterOfReceiverName() {
        assertScript '''
            import java.util.concurrent.CompletableFuture
            import java.util.function.Function

            static <T> Optional<List<T>> wrap(Optional<String> value, T item) {
                @ASTTest(phase=INSTRUCTION_SELECTION, value={
                    assert node.getNodeMetaData(INFERRED_TYPE).toString(false) == 'java.util.Optional<java.util.List<T>>'
                })
                def result = value.map((String s) -> [item] as List<T>)
                result
            }
            static <T> CompletableFuture<List<T>> each(CompletableFuture<List<Object>> future, Function<Object, T> fn) {
                CompletableFuture<List<T>> result = future.thenApply((List<Object> values) -> values.collect { fn.apply(it) } as List<T>)
                result
            }

            assert wrap(Optional.of('x'), 3).get() == [3]
            assert each(CompletableFuture.completedFuture([1, 2] as List<Object>), { Object o -> o.toString() } as Function<Object, String>).get() == ['1', '2']
        '''
    }

    // GROOVY-5885
    @Test
    void testMethodLevelGenericsForMethodCall2() {
        assertScript '''
            class Test {
                public <T extends Test> T castToMe(Class<T> type, Object o) {
                    return type.cast(o);
                }
            }
            def t = new Test()
            assert t == t.castToMe(Test, t)
        '''
    }

    // GROOVY-6919
    @Test
    void testMethodLevelGenericsForMethodCall3() {
        assertScript '''
            interface I1 {
                String getFoo()
            }
            interface I2 {
                String getBar()
            }
            def <T extends I1 & I2> void test(T obj) {
                obj?.getFoo()
                obj?.getBar()
            }
            test(null)
        '''
    }

    // GROOVY-10846
    @Test
    void testClassLevelGenericsForPropertyRead() {
        for (vis in ['','public','protected','@groovy.transform.PackageScope']) {
            assertScript """
                class A {
                    $vis String b
                }
                class C<X extends A, Y extends List<X>> {
                    void test(X x) {
                        x.b = 'blah'
                    }
                }
                A a = []
                new C<A, List<A>>().test(a)
                assert a.b == 'blah'
            """
        }
    }

    // GROOVY-6919
    @Test
    void testMethodLevelGenericsForPropertyRead() {
        assertScript '''
            interface I1 {
                String getFoo()
            }
            interface I2 {
                String getBar()
            }
            def <T extends I1 & I2> void test(T obj) {
                obj?.foo
                obj?.bar
            }
            test(null)
        '''
    }

    @NotYetImplemented
    @Test
    void testMethodLevelGenericsForPropertyRead2() {
        assertScript '''
            interface I1 {
                static String getFoo() { 'foo' }
            }
            interface I2 {
                String bar = 'bar'
            }
            def <T extends I1 & I2> void test(Class<T> cls) {
                cls?.foo
                cls?.bar
            }
            test(null)
        '''
    }

    @Test
    void testMethodLevelGenericsForPropertyRead3() {
        assertScript '''
            interface I1 {
                String getFoo()
            }
            interface I2 {
                String getBar()
            }
            class C<T extends I1 & I2> {
                def <U extends T> void test(U obj) {
                    obj?.foo
                    obj?.bar
                }
            }
            new C().test(null)
        '''
    }

    @Test
    void testMethodLevelGenericsForPropertyRead4() {
        assertScript '''
            interface I1 {
                String getFoo()
            }
            interface I2 {
                String getBar()
            }
            @groovy.transform.SelfType(I2) trait T2 {
                abstract String getBaz()
            }
            def <T extends I1 & T2> void test(T obj) {
                obj?.foo
                obj?.bar
                obj?.baz
            }
            test(null)
        '''
    }

    // GROOVY-5839
    @Test
    void testMethodShadowGenerics() {
        assertScript '''
            class C<T> {
                Collection<C<T>> attached = []
                def <T> void attach(C<T> toAttach) {
                    attached.add(toAttach) // TODO: GROOVY-7719
                }
            }
            def c1 = new C<Short>()
            def c2 = new C<Long>()
            c1.attach(c2)
        '''
    }

    @Test
    void testSuperClassGenerics() {
        // GROOVY-6237
        assertScript '''
            class MyList extends LinkedList<Object> {
            }
            List<Object> o = new MyList()
        '''

        shouldFailWithMessages '''
            class MyList extends LinkedList<Object> {
            }
            List<String> o = new MyList()
        ''',
        'Incompatible generic argument types. Cannot assign MyList to: java.util.List<java.lang.String>'

        // GROOVY-5873
        assertScript '''
            abstract class A<T> {
                public T value
            }
            class C extends A<Integer> {
            }
            C c = new C()
            Integer i = c.value
        '''

        // GROOVY-5920
        assertScript '''
            class Data<T> {
                T value
            }
            class StringDataIterator implements Iterator<Data<String>> {
                boolean hasNext() { true }
                Data<String> next() { new Data<String>(value: 'tim') }
            }
            Data<String> elem = new StringDataIterator().next()
            assert elem.value.length() == 3
        '''
    }

    @Test
    void testReturnTypeInferenceRemovalWithGenerics() {
        assertScript '''
            class SynchronousPromise<T> {
                Closure<T> callable
                Object value

                SynchronousPromise(Closure<T> callable) {
                    this.callable = callable
                }

                T get() throws Throwable {
                    @ASTTest(phase=INSTRUCTION_SELECTION,value={
                        assert node.getNodeMetaData(INFERRED_TYPE) == OBJECT_TYPE
                    })
                    value=callable.call()
                    return value
                }
            }

            def promise = new SynchronousPromise({ "Hello" })
            promise.get()
        '''
    }

    // GROOVY-6455
    @Test
    void testDelegateWithGenerics() {
        assertScript '''
            class IntList {
                @Delegate List<Integer> delegate = new ArrayList<Integer>()
            }
            def l = new IntList()
            assert l == []
        '''
    }

    // GROOVY-6504
    @Test
    void testInjectMethodWithInitialValueChoosesTheIterableVersion() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def method = node.rightExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                assert method.name == 'inject'
                method = method.extensionMethodNode
                assert method.parameters[0].type == ITERABLE_TYPE
            })
            def result = ['a','bb','ccc'].inject(0) { int acc, String str -> acc += str.length(); acc }
            assert result == 6
        '''
    }

    // GROOVY-6504
    @Test
    void testInjectMethodWithInitialValueChoosesTheCollectionVersion() {
        assertScript '''import org.codehaus.groovy.runtime.DefaultGroovyMethods
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def method = node.rightExpression.getNodeMetaData(DIRECT_METHOD_CALL_TARGET)
                assert method.name == 'inject'
                assert method.parameters[0].type == COLLECTION_TYPE
            })
            def result = DefaultGroovyMethods.inject(['a','bb','ccc'], 0, { int acc, String str -> acc += str.length(); acc })
            assert result == 6
        '''
    }

    // GROOVY-6760
    @Test
    void testGenericsAtMethodLevelWithGenericsInTypeOfGenericType() {
        assertScript '''
            @Grab('com.netflix.rxjava:rxjava-core:0.18.1')
            import rx.Observable
            import java.util.concurrent.Callable

            static <T> Observable<T> observe(Callable<Iterable<T>> callable) {
                Observable.from(callable.call())
            }
            observe({ ["foo"] }) map {
                it.toUpperCase() // <- compiler doesn't know 'it' is a string
            } subscribe {
                assert it == "FOO"
            }
        '''
    }

    // GROOVY-6135
    @Test
    void testGenericField() {
        assertScript '''
            class MyClass {
                static void main(args) {
                    Holder<Integer> holder = new Holder<Integer>()
                    holder.value = 5
                    assert holder.value > 4
                }
                private static class Holder<T> {
                    T value
                }
            }
        '''
    }

    // GROOVY-6723, GROOVY-6415
    @Test
    void testIndirectMethodLevelGenerics() {
        assertScript '''
            class C1<A> {
                def void m1(A a) {C1.m2(a)}
                static <B> void m2(B b) {}
            }
            new C1().m1(null) // the call does not really matter
        '''

        assertScript '''
            class Test1 {
                static <A, B> void pair1(A a, B b) {}
                static <A, B> void pair2(A a, B b) {pair1(a, a)}
                static <A> List<A> list1(A a) {[a]}
                static <B> List<B> list2(B b) {list1(b)}
                static <A> List<A> list3(A a) {list1(a)}
            }
            Test1.pair2(1,2) // the call does not really matter
        '''

        assertScript '''
            class Foo {
                String method() {
                    return callT('abc')
                }

                private <T> T callT(T t) {
                    return callV(t)
                }

                private <V> V callV(V v) {
                    return v
                }
            }

            println new Foo().method()
        '''
    }

    // GROOVY-6358
    @Test
    void testGenericsReturnedFromStaticMethodWithInnerClosureAndAsType() {
        assertScript '''
            import java.lang.reflect.Method

            interface Ifc {
               void method()
            }
            class Generator {
                static <T> T create (Class<T> clazz ){
                    return clazz.methods.collectEntries { Method method ->
                            [ (method.name) : { println "${method.name} called"} ]
                        }.asType(clazz)
                }
            }
            class User {
                static void main() {
                    Ifc ifc = Generator.create(Ifc)
                    ifc.method()
                }
            }

            User.main()
        '''
    }

    @Test
    void testConcreteTypeInsteadOfGenerifiedInterface() {
        assertScript '''
            interface Converter<F, T> {
            T convertC(F from)
            }
            class Holder<T> {
               T thing
               Holder(T thing) {
                this.thing = thing
               }
               def <R> Holder<R> convertH(Converter<? super T, ? extends R> func1) {
                  new Holder(func1.convertC(thing))
               }
            }
            class IntToFloatConverter implements Converter<Integer,Float> {
                public Float convertC(Integer from) { from.floatValue() }
            }
            void foo() {
                @ASTTest(phase=INSTRUCTION_SELECTION,value={
                    def holderType = node.getNodeMetaData(INFERRED_TYPE)
                    assert holderType.genericsTypes[0].type == Float_TYPE
                })
                def h1 = new Holder<Integer>(2).convertH(new IntToFloatConverter())
            }
            foo()
        '''
    }

    // GROOVY-6748
    @Test
    void testCleanGenerics() {
        assertScript '''
            class Class1 {
                static <A, B> void method1(A a, B b) {
                    method2(a, b)
                }
                static <A, B> void method2(A a, B b) {}
                static <A, B> void method3(List<A> list1, List<B> list2) {
                    method1(list1.get(0), list2.get(0))
                }
            }
            new Class1().method3(["a"],["b"])
        '''
    }

    // GROOVY-6761
    @Test
    void testInVariantAndContraVariantGenerics() {
        assertScript '''
            class Thing {
              public <O> void contravariant(Class<? super O> type, O object) {}
              public <O> void invariant(Class<O> type, O object) {}
              void m() {
                invariant(String, "foo")
                contravariant(String, "foo") // fails, can't find method
              }
            }
            new Thing().m()
        '''
    }

    // GROOVY-6731
    @Test
    void testContravariantMethodResolution() {
        assertScript '''
            interface Function<T, R> {
                R apply(T t)
            }

            public <I, O> void transform(Function<? super I, ? extends O> function) {
                function.apply('')
            }

            def result = new String[1]
            transform(new Function<String, String>() {
                String apply(String input) {
                    result[0] = 'ok'
                }
            })

            assert result[0] == 'ok'
        '''
    }

    // GROOVY-9998
    @Test
    void testContravariantMethodResolution2() {
        assertScript '''
            import groovy.transform.*
            @TupleConstructor(defaults=false)
            class A {
              final int order
            }
            @InheritConstructors @ToString(includeSuperProperties=true)
            class B extends A {
            }

            Comparator<A> comparator = { a1, a2 -> Integer.compare(a1.order, a2.order) }

            def input = [new B(2), new B(3), new B(1), new B(0)]
            // sorted(Comparator<? super B>) using Comparator<A>
            def result = input.stream().sorted(comparator).toList()
            assert result.toString().equals("[B(0), B(1), B(2), B(3)]")
        '''
    }

    @Test
    void testContravariantMethodResolutionWithImplicitCoercion1() {
        assertScript '''
            // static <T,E> List<T> collectMany(Iterable<E> it, Closure<? extends Collection<? extends T>> fn)
            List<String> strings = [1,2,3].collectMany {
                Collections.emptyList()
            }
            assert strings.isEmpty()
        '''
    }

    @Test
    void testContravariantMethodResolutionWithImplicitCoercion2() {
        for (modifier in ['public', 'static']) {
            assertScript """
                $modifier <I, O> void transform(java.util.function.Function<? super I, ? extends O> function) {
                    function.apply('')
                }

                boolean called = false
                transform {
                    called = true
                }
                assert called
            """
        }
    }

    @Test
    void testContravariantMethodResolutionWithImplicitCoercion3() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Bean.java')
            a.write '''
                class Bean {
                    static Class<? extends CharSequence> getType() { return String.class; }
                }
            '''
            def b = new File(parentDir, 'Main.groovy')
            b.write '''
                def <T> T create(Class<T> c) { null }
                CharSequence cs = create(Bean.type)
                assert cs == null
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            loader.loadClass('Main').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-5981
    @Test
    void testCovariantAssignment() {
        assertScript '''
            import javax.swing.*
            import java.awt.*

            class ComponentFixture<T extends Component> {}
            class JButtonFixture extends ComponentFixture<JButton> {}
            class ContainerFixture<T extends Container> extends ComponentFixture<T> {}
            abstract class ComponentAdapter<Fixture extends ComponentFixture> { Fixture getFixture() {} }
            abstract class ContainerAdapter<Fixture extends ContainerFixture> extends ComponentAdapter<Fixture> {}

            class ButtonComponent extends ComponentAdapter<JButtonFixture> {
                void setFixtureResolver(ContainerAdapter<? extends ContainerFixture> containerAdapter) {
                    ContainerFixture containerFixture = containerAdapter.getFixture() // Cannot assign value of type ComponentFixture to variable of type ContainerFixture
                }
            }

            new ButtonComponent()
        '''
    }

    // GROOVY-6856
    @Test
    void testReturnTypeFitsInferredTypeWithBound() {
        assertScript '''
            class Wrapper {}

            class Foo<W extends Wrapper> {
                W doIt (List<W> l) {
                    l.iterator().next()
                }
            }
            Wrapper w = new Wrapper()
            assert new Foo<Wrapper>().doIt([w]) == w
        '''
    }

    // GROOVY-7691
    @Test
    void testCovariantReturnTypeInferredFromField() {
        assertScript '''
            import groovy.transform.*

            @TupleConstructor(includeFields=true)
            abstract class A<N extends Number> {
                protected final N number
            }

            class C<L extends Long> extends A<L> { // further restriction of type parameter
                C(L longNumber) {
                    super(longNumber)
                }

                L getValue() {
                    return number
                }
            }

            assert new C<Long>(42L).value == 42L
        '''
    }

    // GROOVY-7691
    @Test
    void testCovariantReturnTypeInferredFromProperty() {
        assertScript '''
            import groovy.transform.*

            @TupleConstructor
            abstract class A<N extends Number> {
                final N number
            }

            class C<L extends Long> extends A<L> {
                C(L longNumber) {
                    super(longNumber)
                }

                L getValue() {
                    return number
                }
            }

            assert new C<Long>(42L).value == 42L
        '''
    }

    @Test
    void testCovariantReturnTypeInferredFromMethod1() {
        assertScript '''
            import groovy.transform.*

            @TupleConstructor(includeFields=true)
            abstract class A<N extends Number> {
                protected final N number

                protected N getNumber() {
                    return number
                }
            }

            class C<L extends Long> extends A<L> {
                C(L longNumber) {
                    super(longNumber)
                }

                L getValue() {
                    return getNumber()
                }
            }

            assert new C<Long>(42L).value == 42L
        '''
    }

    // GROOVY-9580
    @Test
    void testCovariantReturnTypeInferredFromMethod2() {
        assertScript '''
            import groovy.transform.*

            @TupleConstructor(includeFields=true)
            abstract class A<N extends Number> {
                final N number
            }

            class C<L extends Long> extends A<L> {
                C(L longNumber) {
                    super(longNumber)
                }

                L getValue() {
                    return getNumber() // property method stubbed by StaticTypeCheckingVisitor
                }
            }

            assert new C<Long>(42L).value == 42L
        '''
    }

    // GROOVY-9635
    @Test
    void testCovariantReturnTypeInferredFromMethod3() {
        assertScript '''
            import java.util.function.Function

            class C<R extends Number> {
                def <V> V m(Function<C, V> f) { // R from C is confused with R->V from Function
                    V result = f.apply(this)
                    return result
                }
            }

            def ret = new C().m(new Function<C, String>() {
                @Override
                String apply(C that) {
                    return 'foo'
                }
            })

            assert ret == 'foo'
        '''
    }

    @Test
    void testReturnTypeChecking() {
        shouldFailWithMessages '''
            List<String> test() {
                return [1,2,3]
            }
        ''',
        'Cannot assign java.util.ArrayList<java.lang.Integer> to: java.util.List<java.lang.String>'

        shouldFailWithMessages '''
            List<CharSequence> test() {
                return [1,2,3]
            }
        ''',
        'Cannot assign java.util.ArrayList<java.lang.Integer> to: java.util.List<java.lang.CharSequence>'
    }

    // GROOVY-10295
    @Test
    void testReturnTypeChecking2() {
        assertScript '''
            List<CharSequence> test() {
                return ['foo','bar','baz']
            }
        '''
        assertScript '''
            Map<String,Object> test() {
                return [date: new Date(), string: new String()]
            }
        '''
    }

    @Test
    void testBoundedReturnTypeChecking() {
        assertScript '''
            class Foo {
                List<? extends Serializable> run() {
                    [1, 'a']
                }
            }
            null
        '''
    }

    // GROOVY-9821
    @ParameterizedTest
    @ValueSource(strings=['.', '?.', '*.'])
    void testBoundedReturnTypeChecking2(String op) {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Types.java')
            a.write '''
                interface A {
                    java.util.List<? extends B> getBees();
                }
                interface B {
                    Object getC();
                }
            '''
            def b = new File(parentDir, 'Script.groovy')
            b.write """
                def test(A a) {
                    a.bees${op}c
                }
            """

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-9934
    @Test
    void testBoundedReturnTypeChecking3() {
        assertScript '''
            class Bar {
            }
            class Foo<T extends Bar> {
                T method(T t) {
                    def c = { -> t }
                    return c() // Cannot return value of type Object for method returning T
                }
            }
            def bar = new Bar()
            assert bar.is(new Foo<Bar>().method(bar))
        '''
    }

    // GROOVY-9891
    @Test
    void testBoundedReturnTypeChecking4() {
        assertScript '''
            class Pogo {
                Map<String, ? extends Number> map
            }
            def test(Pogo p) {
                Collection<? extends Number> c = p.map.values()
                Iterable<? extends Number> i = p.map.values()
                i.iterator().next()
            }
            def n = test(new Pogo(map:[x:1,y:2.3]))
            assert n == 1
        '''
    }

    // GROOVY-9891
    @Test
    void testBoundedReturnTypeChecking5() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Pojo.java')
            a.write '''
                import java.util.Map;
                class Pojo {
                    Map<String, ? extends Number> getMap() {
                        return map;
                    }
                    void setMap(Map<String, ? extends Number> map) {
                        this.map = map;
                    }
                    private Map<String, ? extends Number> map = null;
                }
            '''
            def b = new File(parentDir, 'Script.groovy')
            b.write '''
                void test(Pojo p) {
                    Collection<? extends Number> c = p.map.values()
                    Iterable<? extends Number> i = p.map.values()
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-10234
    @Test
    void testSelfReferentialTypeParameter() {
        File parentDir = File.createTempDir()
        config.with {
            targetDirectory = File.createTempDir()
            jointCompilationOptions = [memStub: true]
        }
        try {
            def a = new File(parentDir, 'Main.groovy')
            a.write '''
                def <T> T getBean(Class<T> beanType) {
                    (T) ({ obj, Class target -> Optional.of(obj.toString()) } as Service)
                }

                def result = getBean(Service).convert(new ArrayList(), String)
                assert result.get() == '[]'
            '''
            def b = new File(parentDir, 'Service.java')
            b.write '''
                import java.util.Optional;
                import java.util.function.Function;

                public interface Service<Impl extends Service> {
                    <T> Optional<T> convert(Object object, Class<T> targetType);
                    <S, T> Impl addConverter(Class<S> sourceType, Class<T> targetType, Function<S, T> typeConverter);
                }
            '''

            def loader = new GroovyClassLoader(this.class.classLoader)
            def cu = new JavaAwareCompilationUnit(config, loader)
            cu.addSources(a, b)
            cu.compile()

            loader.loadClass('Main').main()
        } finally {
            parentDir.deleteDir()
            config.targetDirectory.deleteDir()
        }
    }

    // GROOVY-10055
    @Test
    void testSelfReferentialTypeParameter2() {
        assertScript '''
            abstract class A<Self extends A<Self>> {
                Self foo(inputs) {
                    // ...
                    (Self) this
                }
            }
            abstract class B<Self extends B<Self>> extends A<Self> {
                Self bar(inputs) {
                    // ...
                    (Self) this
                }
            }
            class C<Self extends C<Self>> extends B<Self> { // see org.testcontainers.containers.PostgreSQLContainer
                Self baz(inputs) {
                    // ...
                    (Self) this
                }
            }

            new C<>()
            .foo('x')
            .bar('y') // error
            .baz('z') // error
        '''
    }

    // GROOVY-10556
    @Test
    void testSelfReferentialTypeParameter3() {
        for (self in ['(B) this', 'this as B']) {
            assertScript """
                abstract class A<B extends A<B,X>,X> {
                    B m() {
                       $self
                    }
                }
                (new A(){}).m()
            """
        }
    }

    // GROOVY-9968
    @Test
    void testSelfReferentialTypeParameter4() {
        assertScript '''
            abstract class A<B extends A<?>> implements Iterable<B> {
            }
            void m(A iterable) {
                iterable?.each {
                    m(it)
                }
            }
            m(null)
        '''
    }

    // GROOVY-10619
    @Test
    void testSelfReferentialTypeParameter5() {
        assertScript '''
            @Grab('org.springframework.boot:spring-boot-starter-webflux:2.6.7')
            import static org.springframework.http.MediaType.APPLICATION_JSON
            import org.springframework.core.ParameterizedTypeReference

            List<BigDecimal> test(org.springframework.web.reactive.function.client.WebClient web) {
                def response = web.get()
                    .uri('/something?id={id}', 'id').accept(APPLICATION_JSON).retrieve()
                    .toEntity(new ParameterizedTypeReference<List<BigDecimal>>() {})
                    .block(java.time.Duration.ofSeconds(2))
                return response.getBody() ?: []
            }
        '''
    }

    // GROOVY-10887
    @Test
    void testSelfReferentialTypeParameter6() {
        assertScript '''
            @Grab('org.springframework.integration:spring-integration-groovy:5.5.15')
            import org.springframework.integration.channel.AbstractMessageChannel
            import org.springframework.integration.dsl.MessageChannelSpec
            import org.springframework.integration.dsl.MessageChannels
            @Grab('org.springframework:spring-messaging:5.3.24')
            import org.springframework.messaging.MessageChannel

            def <AMC extends AbstractMessageChannel, MCS extends MessageChannelSpec<MCS,AMC>> MCS mark(MCS self) {
                self.interceptor(null) // returns self
            }
            MessageChannel make() {
                mark(MessageChannels.publishSubscribe(true).minSubscribers(2)).get()
            }
        '''
    }

    // GROOVY-7804
    @Test
    void testParameterlessClosureToGenericSAMTypeArgumentCoercion() {
        assertScript '''
            interface Supplier<T> { public T get() }

            def <T> T doGet(Supplier<T> supplier) { supplier.get() }

            assert doGet { -> 'foo' } == 'foo'
        '''
    }

    // GROOVY-10528
    @Test
    void testRawTypeGuard() {
        assertScript '''
            void test(... args) {
                args.each { object ->
                    if (object instanceof Iterable) {
                        object.each { test(it) }
                    }
                }
            }
            test(1,[2,3])
        '''
    }

    // GROOVY-10671
    @Test
    void testAssertJ() {
        assertScript '''
            @Grab('org.assertj:assertj-core:3.23.1')
            import static org.assertj.core.api.Assertions.assertThat

            def strings = (Collection<String>) ['a','b']
            assertThat(strings).as('assertion description')
                .containsExactlyInAnyOrderElementsOf(['a','b'])
        '''
    }

    // GROOVY-10673, GROOVY-11057
    @Test
    void testMockito() {
        assertScript '''
            @Grab('org.mockito:mockito-core:4.11.0')
            import static org.mockito.Mockito.*

            class C {
                String string
            }
            interface I {
                C f(String s)
            }

            def i = mock(I)
            when(i.f(anyString())).thenAnswer { /*InvocationOnMock*/ iom ->
                new C(string: iom.arguments[0])
                new C().tap {
                    string = iom.arguments[0]
                }
            }
            assert i.f('x') instanceof C
        '''

        for (map in ['Collections.emptyMap()', '[:]']) {
            assertScript """
                @Grab('org.mockito:mockito-core:4.11.0')
                import static org.mockito.Mockito.*

                interface Configuration {
                    Map<String,Object> getSettings()
                }

                def configuration = mock(Configuration).tap {
                    when(it.getSettings()).thenReturn($map)
                }
                assert configuration.settings.isEmpty()
            """
        }
    }

    @Test
    void testPecsSoundnessAndRuntimeHazardPrevention() {
        // Producer (? extends) cannot be passed as Consumer (? super T):
        // passing List<Double> as List<? extends Number> into Collections.copy/fill/addAll
        // would insert Integer values into a List<Double> and fail with ClassCastException on read.
        shouldFailWithMessages '''
            void test(List<? extends Number> producer, List<Integer> src) {
                Collections.copy(producer, src)
            }
        ''',
            'Cannot call <T> java.util.Collections#copy(java.util.List<? super T>, java.util.List<? extends T>)'

        shouldFailWithMessages '''
            void test(List<? extends Number> producer) {
                Collections.fill(producer, 1)
            }
        ''',
            'Cannot call <T> java.util.Collections#fill(java.util.List<? super T>, T)'

        shouldFailWithMessages '''
            void test(Collection<? extends Number> producer) {
                Collections.addAll(producer, 1, 2)
            }
        ''',
            'Cannot call <T> java.util.Collections#addAll(java.util.Collection<? super T>, T[])'

        shouldFailWithMessages '''
            def <T> List<? super T> bad(List<? extends Number> producer) { producer }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<? extends java.lang.Number> to: java.util.List<? super T>'

        shouldFailWithMessages '''
            def <T> List<? super T> bad(List<?> unknown) { unknown }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<?> to: java.util.List<? super T>'

        // Unbounded wildcard List<?> / Set<?> must not be erased to Object for writes:
        // passing List<String> as List<?> and writing an Integer corrupts heap safety.
        for (write in ['u[0] = 1', 'u << 1', 'u.push(1)']) {
            shouldFailWithMessages """
                void test(List<?> u) {
                    $write
                }
            """,
                'Cannot'
        }
        shouldFailWithMessages '''
            void test(Set<?> s) {
                s << 1
            }
        ''',
            'Cannot'
        shouldFailWithMessages '''
            def <T> void put(List<T> dst, T value) { dst.add(value) }
            void test(List<?> u) {
                put(u, 1)
            }
        ''',
            'Cannot call <T> '

        // Two distinct wildcards represent distinct captures (JLS 5.1.10) and must not unify
        // for invariant parameters; unifying List<? super Integer> with another List<? super Integer>
        // could copy an Object from List<Object> into List<Number>.
        for (paramType in ['List<?>', 'List<? extends Number>', 'List<? super Integer>']) {
            shouldFailWithMessages """
                def <T> void same(List<T> a, List<T> b) { a.add(b.get(0)) }
                void test($paramType a, $paramType b) {
                    same(a, b)
                }
            """,
                'Cannot call <T> '
        }
        shouldFailWithMessages '''
            def <T> void put(List<T> dst, T value) { dst.add(value) }
            void test(List<? super Integer> dst, Number n) {
                put(dst, n)
            }
        ''',
            'Cannot call <T> '

        // Direct field, property, attribute (.@), setter, .with, and bounded type-var receiver writes on wildcard receivers
        for (code in [
            'void f(Box<? extends Number> b) { b.value = 1 }',
            'void f(Box<? extends Number> b) { b.@value = 1 }',
            'void f(Box<? extends Number> b, List<Integer> l) { b.items = l }',
            'void f(Box<? extends Number> b, List<Integer> l) { b.@items = l }',
            'void f(Box<? extends Number> b) { b.with { value = 1 } }',
            'void f(Box<? extends Number> b) { b.with { pub = 1 } }',
            'def <B extends Box<? extends Number>> void f(B b) { b.pub = 1 }',
            'void f(Box<? super Integer> b, Number n) { b.value = n }',
            'void f(Box<? super Integer> b, Number n) { b.@value = n }',
            'void f(Box<? super Integer> b, List<Number> l) { b.items = l }',
            'void f(Box<? super Integer> b, List<Number> l) { b.@items = l }',
            'void f(Box<?> b) { b.value = 1 }',
            'void f(Box<?> b) { b.@value = 1 }',
            'void f(Box<?> b, List<Integer> l) { b.items = l }',
            'void f(Outer<? extends Number>.Inner i) { i.x = 1 }',
            'void f(Box<? extends Number> b) { b.pub = 1 }',
            'void f(Box<? super Integer> b, Number n) { b.pub = n }',
            'void f(Box<?> b) { b.pub = 1 }',
        ]) {
            shouldFailWithMessages """
                class Box<T> {
                    T value
                    public T pub
                    List<T> items
                }
                class Outer<T> {
                    class Inner {
                        public T x
                    }
                }
                $code
            """,
                'Cannot'
        }

        // Wildcard containment with type variables (JLS 4.5.1)
        for (code in [
            'def <T extends String> List<? super T> bad(List<? super Number> l) { l }',
            'def <T> List<? super T> bad(List<? super Number> l) { l }',
            'def <E extends String> List<? super E> bad(List<Number> l) { l }',
            'def <T> List<? extends T> bad(List<? super Number> l) { l }',
            'def <T extends Number> List<? extends T> bad(List<? extends Integer> l) { l }',
            'def <T extends Number, U extends Number> List<? extends U> bad(List<? extends T> l) { l }',
        ]) {
            shouldFailWithMessages code, 'Incompatible generic argument types'
        }

        // Lower-bound nested generics direction: ? super List<Integer> admits supertypes of List<Integer> only
        for (code in [
            'List<? super List<Integer>> bad(List<Collection<Number>> x) { x }',
            'List<? super List<Integer>> bad(List<ArrayList<Integer>> x) { x }',
            'List<? super List<? extends Number>> bad(List<List<Integer>> x) { x }',
        ]) {
            shouldFailWithMessages code, 'Incompatible generic argument types'
        }

        // F-bounded self-type parameter must reject a class implementing Comparable of an unrelated type
        shouldFailWithMessages '''
            class Bad implements Comparable<String> {
                int compareTo(String o) { 0 }
            }
            static <T extends Comparable<? super T>> T maxVal(T a, T b) { a }
            void test(Bad a, Bad b) {
                maxVal(a, b)
            }
        ''',
            'Cannot call <T extends java.lang.Comparable<? super T>> '

        // Bounded diamond must not widen ? super Integer past <T extends Number>
        shouldFailWithMessages '''
            class NumBox<T extends Number> {
                T value
                NumBox(T value) { this.value = value }
            }
            void test() {
                NumBox<? super Integer> b = new NumBox<>('bad')
            }
        ''',
            'Cannot find matching constructor NumBox(java.lang.String)'

        // Positive PECS cases: all valid covariant, contravariant, capture, F-bound, and diamond uses
        assertScript '''
            class Box<T> {
                T value
                public T pub
                Box(T value) { this.value = value; this.pub = value }
            }
            class NumBox<T extends Number> {
                T value
                NumBox(T value) { this.value = value }
            }
            class Par implements Comparable<Par> {
                final int v
                Par(int v) { this.v = v }
                int compareTo(Par o) { Integer.compare(v, o.v) }
            }
            class Sub extends Par {
                Sub(int v) { super(v) }
            }
            class Pair<K, V> {
                public K first
                public V second
            }
            class Scope<X> {
                <T, U extends T> List<? super U> contraScoped(X ignored, List<? super T>... srcs) { srcs[0] }
            }

            def <T, U extends T> List<? super U> contra(List<? super T> src) { src }
            def <A, B extends A, C extends B> List<? super C> contraChain(List<? super A> src) { src }
            def <A, B extends A, C extends B, L extends List<? super C>> L chainBound(L l) { l }
            def <A, B extends A, C extends B> List<? super C> useChain(List<? super A> src) { this.<A, B, C, List<? super A>>chainBound(src) }
            def <T, U extends List<T>> List<? super U> nestedLower(List<? super List<T>> src) { src }
            def <T> List<? super T> contraObj(List<? super Object> src) { src }
            def <T extends Number> List<? super T> contraBound(List<? super Number> src) { src }
            def <T, U extends T> List<? extends T> cov(List<? extends U> src) { src }
            def <T> int readBoth(List<? extends T> a, List<? extends T> b) { a.size() + b.size() }
            def <T> void writeBoth(List<? super T> a, List<? super T> b, T v) { a.add(v); b.add(v) }
            def <T> void put(List<T> dst, T v) { dst.add(v) }
            def void writeConcrete(Pair<?, String> p) { p.second = 'ok' }
            static <X extends Comparable<? super X>> X maxX(X a, X b) { a.compareTo(b) >= 0 ? a : b }

            List<Number> nums = [1, 2]
            List<? super Integer> sup = contra(nums)
            sup.add(3)
            put(sup, 4)
            List<? super Integer> chained = this.<Number, Number, Integer>contraChain(nums)
            List<? super Integer> boundedChain = this.<Number, Number, Integer>useChain(nums)
            List<List<Integer>> listOfLists = []
            List<? super ArrayList<Integer>> nestedRes = this.<Integer, ArrayList<Integer>>nestedLower(listOfLists)
            List<? super Integer> scoped = new Scope<String>().contraScoped(null, nums)
            List<Object> objs = [new Object()]
            List<? super Integer> fromObj = contraObj(objs)
            Pair<Integer, String> pair = new Pair<>()
            writeConcrete(pair)
            assert contraBound(nums).size() == 4
            assert chained.size() == 4 && boundedChain.size() == 4 && nestedRes.isEmpty()
            assert scoped.size() == 4 && fromObj.size() == 1 && pair.second == 'ok'
            assert cov([1, 2]).size() == 2
            assert readBoth([1], [2.5d]) == 2

            List<? super Integer> a = new ArrayList<Number>()
            List<? super Integer> b = new ArrayList<Object>()
            writeBoth(a, b, 9)
            assert a == [9] && b == [9]

            Box<? super Integer> box = new Box<>(1.5d)
            box.value = 7
            box.@value = 8
            box.pub = 9
            assert box.value == 8 && box.pub == 9

            Box<? extends Number> prodBox = new Box<>(1)
            prodBox.value = null
            prodBox.pub = null
            assert prodBox.value == null && prodBox.pub == null

            List<String> strings = ['a', 'b']
            List<? super Integer> widenedList = new ArrayList<>(strings)
            assert widenedList == ['a', 'b']

            NumBox<? super Integer> numBox = new NumBox<>(2.5d)
            assert numBox.value == 2.5d

            List<? super List<Integer>> nestedSuper1 = new ArrayList<Collection<Integer>>()
            List<? super List<Integer>> nestedSuper2 = new ArrayList<List<? extends Number>>()
            assert nestedSuper1.isEmpty() && nestedSuper2.isEmpty()

            assert maxX(1, 5) == 5
            assert maxX(new Sub(2), new Sub(4)).v == 4
        '''
    }

    @Test
    void testRigidBareTypeVariableTargetsAndUnifiedTargetTyping() {
        // Rigid bare type-variable target rejected across assignment, return, closure, ternary, and list literal
        for (code in [
            'def <T extends CharSequence> void m() { T x = "abc" }',
            'def <T extends CharSequence> T m() { return "abc" }',
            'def <T> T m() { return 1 }',
            'def <T extends Number> void m(Number n) { T x = n }',
            'def <T extends CharSequence> void m(boolean c, T t) { T x = c ? t : "abc" }',
            'def <T extends CharSequence> void m() { java.util.function.Supplier<T> s = () -> "abc" }',
            'def <T extends Number> void m() { List<T> xs = [1] }',
        ]) {
            shouldFailWithMessages code, 'Cannot'
        }

        // Inherited generic field uses concrete superclass argument
        shouldFailWithMessages '''
            class Base {}
            class Derived extends Base {}
            class OtherDerived extends Base {}
            class GBase<T extends Base> {
                T field
            }
            class GDerived extends GBase<Derived> {
                void test(OtherDerived o) {
                    field = o
                }
            }
        ''',
            'Cannot assign value of type OtherDerived to variable of type Derived'

        // Inner-class field with enclosing type parameter (both explicit declaration and inferred from make())
        shouldFailWithMessages '''
            class Outer<T> {
                class Inner {
                    public T x
                }
                Inner make() { new Inner() }
                static void test() {
                    Outer<Integer> outer = new Outer<>()
                    def inner = outer.make()
                    inner.x = 'bad'
                }
            }
        ''',
            'Cannot assign value of type java.lang.String to variable of type java.lang.Integer'

        assertScript '''
            class Outer<T> {
                class Inner {
                    public T x
                }
                Inner make() { new Inner() }
                static String test() {
                    Outer<String> outer = new Outer<>()
                    def inner = outer.make()
                    inner.x = 'ok'
                    inner.x
                }
            }
            assert Outer.test() == 'ok'
        '''

        // Loops and inferLoopElementType preserve rigid type variable element type across Iterable/Iterator/Stream/Enumeration
        assertScript '''
            import java.util.stream.Stream
            def <X extends Number> List<X> copyAll(List<X> xs, Iterator<X> it, Stream<X> st) {
                List<X> out = []
                for (x in xs) { X v = x; out.add(v) }
                it.each { X v = it; out.add(v) }
                st.forEach { X v = it; out.add(v) }
                out
            }
            def list = [1, 2]
            assert copyAll(list, [3].iterator(), Stream.of(4)) == [1, 2, 3, 4]
        '''
        def xPlaceholder = ClassHelper.makeWithoutCaching('X').tap {
            genericsPlaceHolder = true
            genericsTypes = [new GenericsType(it, [ClassHelper.Number_TYPE] as ClassNode[], null).tap { placeholder = true }] as GenericsType[]
        }
        def xGt = xPlaceholder.genericsTypes[0]
        for (raw in [Stream, Iterator, Enumeration]) {
            def container = GenericsUtils.makeClassSafe0(ClassHelper.make(raw), xGt)
            assert StaticTypeCheckingVisitor.inferLoopElementType(container).is(xPlaceholder)
        }

        // Unified resolveAgainstTargetType & inferDiamondType0 propagation in return, closure/lambda, ternary
        shouldFailWithMessages '''
            void test(boolean c, List<String> a, List<Integer> b) {
                List<String> x = c ? a : b
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Integer> to: java.util.List<java.lang.String>'

        shouldFailWithMessages '''
            List<String> m(List<Integer> ints) {
                return new ArrayList<>(ints)
            }
        ''',
            'Incompatible generic argument types. Cannot assign java.util.ArrayList<java.lang.Integer> to: java.util.List<java.lang.String>'

        shouldFailWithMessages '''
            class Holder<T> { Holder(List<T> items) {} }
            Holder<Number> m(List<Integer> ints) {
                return new Holder<>(ints)
            }
        ''',
            'Cannot call Holder#<init>(java.util.List<java.lang.Number>) with arguments [java.util.List<java.lang.Integer>]'

        shouldFailWithMessages '''
            import java.util.function.Supplier
            class Holder<T> { Holder(List<T> items) {} }
            Supplier<Holder<Number>> m(List<Integer> ints) {
                return () -> new Holder<>(ints)
            }
        ''',
            'Cannot call Holder#<init>(java.util.List<java.lang.Number>) with arguments [java.util.List<java.lang.Integer>]'

        shouldFailWithMessages '''
            class Holder<T> { Holder(List<T> items) {} }
            Holder<Number> m(boolean c, List<Integer> ints) {
                c ? new Holder<>(ints) : new Holder<Number>([])
            }
        ''',
            'Cannot call Holder#<init>(java.util.List<java.lang.Number>) with arguments [java.util.List<java.lang.Integer>]'

        // Direct wildcard literal checks (without Class<?> probe)
        for (code in [
            'def <T extends Number> void m() { List<? extends T> l = [1] }',
            'void m(List<Integer> ints) { List<? extends List<Number>> l = [ints] }',
            'class Outer<T> { class Inner {}; void m(Outer.Inner raw) { List<? extends Inner> l = [raw] } }',
            'void m(Collection<Number> c) { List<? super List<Integer>> l = [c] }',
            'void m(List<Integer> c) { List<? super List<? extends Number>> l = [c] }',
            'void m() { Map<String, ? extends Number> mp = [a: "bad"] }',
        ]) {
            shouldFailWithMessages code, 'Incompatible generic argument types'
        }

        assertScript '''
            def <T extends Number> List<? extends T> okVar(T t) { [t] }
            def List<? super List<Integer>> okSuper(Collection<Integer> ci) { [ci] }
            List<? extends List<Number>> nestedEmpty = [[]]
            Map<String, ? super Number> superMap = [a: new Object()]
            assert okVar(42) == [42]
            assert nestedEmpty == [[]]
            assert okSuper([1, 2]).size() == 1
            assert superMap.size() == 1
        '''
    }

    @Test
    void testInheritedGenericTraitPropertyAssignment() {
        assertScript '''
            trait Configurable<Type> {
                Type configObject
            }
            class ModuleConfig { String name }
            class Module implements Configurable<ModuleConfig> {
                Module() {
                    configObject = new ModuleConfig(name: 'init')
                }
                class Helper {
                    void rename(String n) {
                        configObject = new ModuleConfig(name: n)
                    }
                }
            }
            def m = new Module()
            assert m.configObject.name == 'init'
            new Module.Helper(m).rename('updated')
            assert m.configObject.name == 'updated'
        '''

        shouldFailWithMessages '''
            trait Configurable<Type> {
                Type configObject
            }
            class ModuleConfig { String name }
            class Module implements Configurable<ModuleConfig> {
                Module() {
                    configObject = 123
                }
            }
        ''', 'Cannot assign value of type int to variable of type ModuleConfig'

        shouldFailWithMessages '''
            trait Configurable<Type> {
                Type configObject
                void reset() {
                    configObject = 123
                }
            }
        ''', 'Configurable__configObject$set'

        shouldFailWithMessages '''
            class Box<T> {
                T item
                void reset() {
                    item = 123
                }
            }
        ''', 'Cannot assign value of type java.lang.Integer to variable of type T'
    }

    // GROOVY-9952
    @Test
    void testTypeVariableAssignmentCompatibility() {
        // Original GROOVY-9952 reproducer: assigning concrete type Y to field of type T
        shouldFailWithMessages '''
            class Y {}
            class X<T> {
                T x
                X() {
                    this.x = new Y()
                }
                T foo() { return this.x }
            }
        ''',
            'Cannot assign value of type Y to variable of type T'

        // Direct field, attribute, initializer, local, setter, return, closure, lambda, and anonymous class targets
        for (code in [
            'class Y {}; class X<T> { private T x; X() { this.x = new Y() } }',
            'class Y {}; class X<T> { T x; X() { x = new Y() } }',
            'class Y {}; class X<T> { T x; X() { this.@x = new Y() } }',
            'class Y {}; class X<T> { T x = new Y() }',
            'class Y {}; class X<T> { void m() { T x = new Y() } }',
            'class X<T> { void m() { T x = new Object() } }',
            'class Y {}; class X<T> { void setX(T v) {}; void m() { this.x = new Y() } }',
            'class Y {}; class X<T> { T m() { return new Y() } }',
            'class X<T> { void m() { T x = { -> 1 } } }',
            'class X<T> { void m() { T x = new Object() {} } }',
            'class X<T> { T m() { return { -> 1 } } }',
            'class X<T> { T m() { return new Object() {} } }',
            'class X<T, U> { void m(U u) { T x = u } }',
            'class X<T> { def <U extends Number> U makeNum() { null }; void m() { T x = makeNum() } }',
            'class Y {}; class X<T> { T x; void m() { new X<T>(x: new Y()) } }',
            'class Y {}; class X<T> { T x; void m() { X<T> o = [x: new Y()] } }',
            'class Y {}; class X<T> { void setX(T v) {}; void m() { new X<T>(x: new Y()) } }',
            'class Y {}; record Rec<T>(T x) { void m() { new Rec<T>(new Y()) } }',
            'class Y {}; record Rec<T>(T x) { void m() { Rec<T> r = [x: new Y()] } }',
        ]) {
            shouldFailWithMessages code, 'Cannot'
        }

        // Loops and array/collection/stream conversions into T / T[]
        shouldFailWithMessages '''
            import java.util.stream.Stream
            class Y {}
            class X<T> {
                void loops(List<Object> objs, Y[] ys) {
                    for (T a in objs) {}
                    for (T b : ys) {}
                }
                void arrays(Object[] objs, Y[] ys, List<Y> yList, Stream<Y> yStream, List<? super T> superList, List rawList) {
                    T[] a1 = objs
                    T[] a2 = ys
                    T[] a3 = [new Y()]
                    T[] a4 = yList
                    T[] a5 = yStream
                    T[] a6 = superList
                    T[] a7 = rawList
                }
            }
        ''',
            'Cannot loop with element of type T with collection of type java.util.List<java.lang.Object>',
            'Cannot loop with element of type T with collection of type Y[]',
            'Cannot assign value of type java.lang.Object[] to variable of type T[]',
            'Cannot assign value of type Y[] to variable of type T[]',
            'Cannot assign value of type Y into array of type T[]',
            'Cannot assign value of type java.util.List<Y> to variable of type T[]',
            'Cannot assign value of type java.util.stream.Stream<Y> to variable of type T[]',
            'Cannot assign value of type java.util.List<? super T> to variable of type T[]',
            'Cannot assign value of type java.util.List to variable of type T[]'

        // Multiple / destructuring assignments (positional, rest literal & declared, map-style literal & declared)
        shouldFailWithMessages '''
            class Y {}
            class Bean { Y v }
            class X<T> {
                void m(List<Object> objs, Map<String, Object> map, Bean bean) {
                    def (T a, T b) = [new Y(), new Y()]
                    def (T[] arr) = [new Y[0]]
                    def (T h, *r1) = [new Y(), new Y()]
                    def (*r2, T tail) = [new Y(), new Y()]
                    def (first, T *r3) = [1, 2]
                    def (T fromList, *r4) = objs
                    def (k: T m1) = [k: new Y()]
                    def (k: T m2) = map
                    def (v: T m3) = bean
                }
            }
        ''',
            'Cannot assign value of type Y to variable of type T',
            'Cannot assign value of type Y[] to variable of type T[]',
            'Cannot assign value of type Y to variable of type T',
            'Cannot assign value of type Y to variable of type T',
            'Cannot assign rest value of type java.util.List<java.lang.Integer> to variable of type T',
            'Cannot assign value of type java.lang.Object to variable of type T',
            'Cannot assign value of type Y to variable of type T',
            'Cannot assign value of type java.lang.Object to variable of type T',
            'Cannot assign value of type Y to variable of type T'

        // Closure<T> and Supplier<T> method/constructor reference and pointer return types
        shouldFailWithMessages '''
            import java.util.function.*
            class Y {}
            class X<T, U> {
                static Y mkY() { new Y() }
                U getU() { null }
                void m() {
                    Closure<T> c = { -> new Y() }
                    Supplier<T> s1 = Y::new
                    Supplier<T> s2 = X.&mkY
                    Supplier<T> s3 = this::getU
                    Supplier<String> s4 = Object::new
                    IntSupplier s5 = String::new
                }
            }
        ''',
            'Cannot return value of type Y for closure expecting T',
            'Invalid return type: Y is not convertible to T',
            'Invalid return type: Y is not convertible to T',
            'Invalid return type: U is not convertible to T',
            'Invalid return type: java.lang.Object is not convertible to java.lang.String',
            'Invalid return type: java.lang.String is not convertible to int'

        // Valid programs: raw types, null, explicit cast, same/subtype type variables, generic calls, void/compatible ::new
        assertScript '''
            import java.util.function.*
            import java.util.stream.Stream
            class Y {}
            class Bean<E> { E v }
            class X<T, S extends T> {
                T x
                X() {}
                X(T x) { this.x = x }
                def <R> R make() { null }
                S getS() { null }
                T check(T t, S s, List<T> tList, List<S> sList, List<? extends T> extList, Stream<T> tStream,
                        Map<String, T> tMap, Map<String, S> sMap, Bean<T> bean, List rawList) {
                    this.x = t
                    this.x = s
                    this.x = null
                    this.x = (T) new Y()
                    T fromGeneric = make()
                    T fromMap = tMap.k
                    T fromSubMap = sMap.k
                    for (T e in tList) { T v = e }
                    for (T e in sList) { T v = e }
                    for (T e in extList) { T v = e }
                    T[] a1 = tList
                    T[] a2 = sList
                    T[] a3 = extList
                    T[] a4 = tStream
                    T[] a5 = [t, s, null]
                    Object[] objs = [new Y()]
                    Object[] objsFromList = tList
                    Object[] objsFromRaw = rawList
                    def (T p1, T p2) = [t, null]
                    T fromNullPos = p2
                    def (T p3, List<T> *r1, T p4) = [null, t, null]
                    def (T p5, Object *r2) = tList
                    def (k: T p6) = [k: t]
                    def (k: T p6n) = [k: null]
                    def (k: T p7) = [:]
                    def (k: T p8) = tMap
                    def (k: T p9) = sMap
                    def (v: T p10) = bean
                    Closure<T> c1 = { -> t }
                    Closure<T> c2 = { -> s }
                    Supplier<T> sup1 = this::getS
                    Supplier<T> sup2 = this::make
                    def unassignedRef = StringBuilder::new
                    Consumer<String> voidCtor = StringBuilder::new
                    Supplier<List<String>> listCtor = ArrayList::new
                    IntFunction<List<String>[]> arrCtor = List[]::new
                    voidCtor.accept('ok')
                    assert unassignedRef != null && listCtor.get().isEmpty()
                    assert arrCtor.apply(1).length == 1
                    assert c1.call().is(t) && c2.call().is(s)
                    assert sup1.get() == null && sup2.get() == null
                    assert fromGeneric == null && fromMap == null && fromSubMap == null && fromNullPos == null
                    assert a1.length == 1 && a2.length == 1 && a3.length == 1 && a4.length == 1 && a5.length == 3
                    assert objs.length == 1 && objsFromList.length == 1 && objsFromRaw.length == 0
                    assert p1.is(t) && p2 == null && p3 == null && p4 == null && p5.is(t) && p6.is(t) && p6n == null && p7 == null && p8 == null && p9 == null && p10 == null
                    assert r1.size() == 1 && r2 instanceof List
                    t
                }
                <U extends T, V extends U> T transitive(Map<String, V> vMap, V v) {
                    T a = v
                    T b = vMap.k
                    a
                }
            }
            Map rawMap = [:]
            rawMap['k'] = 'v'
            rawMap.m = 'w'
            HashMap rawHashMap = [:]
            rawHashMap.foo = 1
            TreeMap rawTreeMap = [a: 1]
            TreeMap<String, Integer> typedTreeMap = [b: 2, a: 1]
            def (foo: Object rawVal) = rawHashMap
            ArrayList rawArrayList = ['x']
            for (Object e in rawArrayList) { assert e == 'x' }
            for (Map.Entry e in rawHashMap) { assert e.key == 'foo' && e.value == 1 }
            List rawList = []
            rawList[0] = 'x'
            X rawBox = new X()
            rawBox.x = new Y()
            trait Holder<T> {
                T hold
                T getHoldValue() { hold }
                T copyHold() { getHoldValue() }
            }
            class StringHolder implements Holder<String> {}
            def holder = new StringHolder()
            holder.hold = 'ok'
            def box = new X<String, String>('init')
            assert box.check('a', 'b', ['a'], ['b'], ['a'], Stream.of('a'), [:], [:], new Bean<String>(), []) == 'a'
            assert box.transitive([:], 'v') == 'v'
            assert rawMap == [k: 'v', m: 'w'] && rawHashMap == [foo: 1] && rawTreeMap == [a: 1] && typedTreeMap.firstKey() == 'a'
            assert rawVal == 1 && rawList == ['x'] && rawBox.x instanceof Y && holder.copyHold() == 'ok'
        '''

        shouldFailWithMessages '''
            TreeMap<String, Integer> m = [a: 'bad']
            trait BadHolder<T> {
                T bad() { 'not-T' }
            }
        ''',
            'Cannot assign value of type java.lang.String to variable of type java.lang.Integer',
            'Cannot return value of type java.lang.String for method returning T'

        // Direct API check for adaptable inference-placeholder target (#T)
        def numInference = ClassHelper.makeWithoutCaching('#T').tap {
            genericsPlaceHolder = true
            genericsTypes = [new GenericsType(it, [ClassHelper.Number_TYPE] as ClassNode[], null).tap { placeholder = true }] as GenericsType[]
        }
        assert StaticTypeCheckingSupport.checkCompatibleAssignmentTypes(numInference, ClassHelper.Integer_TYPE)
        assert !StaticTypeCheckingSupport.checkCompatibleAssignmentTypes(numInference, ClassHelper.STRING_TYPE)
    }

    // GROOVY-10127
    @Test
    void testBoundedTypeParameterAssignmentAndCoercion() {
        // Exact GROOVY-10127 reproducer and direct bounded type-parameter targets
        shouldFailWithMessages '''
            class A {}
            class B extends A { void m() {} }
            class Foo<T extends A> {
                T f = new A()
                T foo(T x) {
                    x = new A()
                }
                void members(T x, T[] arr, List<A> as, A[] aArr) {
                    this.f = new A()
                    x ?= new A()
                    arr[0] = new A()
                    T[] ts = aArr
                    for (T item in as) {}
                    def (T m1) = [new A()]
                    List<T> xs = [new A()]
                }
            }
        ''',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type A to variable of type T',
            'Incompatible generic argument types. Cannot assign A to: T',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type A[] to variable of type T[]',
            'Cannot loop with element of type T with collection of type java.util.List<A>',
            'Cannot assign value of type A to variable of type T',
            'Incompatible generic argument types. Cannot assign java.util.ArrayList<A> to: java.util.List<T>'

        // Calls, constructors, default parameters, returns, and inner classes
        shouldFailWithMessages '''
            class A {}
            class Foo<T extends A> {
                T f
                Foo(T x) {}
                void calls(T d = new A()) {
                    Map<String, T> mp = [k: new A()]
                    take(new A())
                    takeVarargs(new A())
                    new Foo<T>(new A())
                    new Foo<T>(f: new A())
                }
                void take(T x) {}
                void takeVarargs(T... xs) {}
                T ret() { new A() }
                class Inner {
                    T innerAssign(T x) { x = new A() }
                }
            }
        ''',
            'Cannot assign value of type A to variable of type T',
            'Incompatible generic argument types. Cannot assign java.util.LinkedHashMap<java.lang.String, A> to: java.util.Map<java.lang.String, T>',
            'Cannot call Foo#take(A) with arguments [A]',
            'Cannot call Foo#takeVarargs(A[]) with arguments [A]',
            'Cannot call Foo#<init>(T) with arguments [A]',
            'Cannot assign value of type A to variable of type T',
            'Cannot return value of type A for method returning T',
            'Cannot assign value of type A to variable of type T'

        // Method type parameters, type-variable upper bounds, and intersection bounds
        shouldFailWithMessages '''
            class A {}
            interface I {}
            class Both extends A implements I {}
            class MethodAndBounds {
                <T extends A> T methodTp(T x) { x = new A() }
                <X extends A, Y extends X> void boundTp(X x, Y y) { y = x }
                <T extends A & I> void inter() { T x = new Both() }
            }
        ''',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type X to variable of type Y',
            'Cannot assign value of type Both to variable of type T'

        // Bounded wildcard-LHS coercion shortcuts: String
        shouldFailWithMessages '''
            class StrBox<T extends String> {
                T f = 'hi'
                void m(T x, T[] a, T d = 'hi') {
                    T v1 = 'hi'
                    T v2 = 123
                    T v3 = "${1}"
                    this.f = 'hi'
                    a[0] = 'hi'
                }
                T ret() { "${1}" }
            }
        ''',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type int to variable of type T',
            'Cannot assign value of type groovy.lang.GString to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot return value of type groovy.lang.GString for method returning T'

        // Bounded wildcard-LHS coercion shortcuts: Boolean and Class
        shouldFailWithMessages '''
            class BoolBox<T extends Boolean> {
                T f = true
                void m() {
                    T v1 = true
                    T v2 = 'str'
                    this.f = true
                }
            }
            class ClsBox<T extends Class<String>> {
                T f = 'not-a-class'
                void m(T[] a) {
                    T v = 'not-a-class'
                    this.f = 'not-a-class'
                    a[0] = 'not-a-class'
                }
            }
            class RawClsBox<T extends Class> {
                void m() { T v = 'not-a-class' }
            }
        ''',
            'Cannot assign value of type boolean to variable of type T',
            'Cannot assign value of type boolean to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type boolean to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T',
            'Cannot assign value of type java.lang.String to variable of type T'

        // Bounded SAM coercion shortcuts: direct assignments, field/property/array/default-param
        shouldFailWithMessages '''
            class C { static void runIt() {} }
            class SamBox<T extends Runnable> {
                T f = { -> }
                void runInst() {}
                void m(T[] a, T d = { -> }) {
                    T v1 = { -> }
                    T v2 = () -> {}
                    T v3 = C::runIt
                    T v4 = this::runInst
                    T v5 = this.&runInst
                    T v6 = [run: { -> }]
                    this.f = { -> }
                    a[0] = { -> }
                }
            }
        ''',
            'Cannot assign value of type groovy.lang.Closure to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<V> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<V> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<java.lang.Void> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<java.lang.Void> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<java.lang.Void> to variable of type T',
            'Cannot assign value of type java.util.LinkedHashMap<java.lang.String, groovy.lang.Closure> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<V> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure<V> to variable of type T',
            'Cannot assign value of type groovy.lang.Closure to variable of type T'

        // Bounded SAM ternary/elvis/map-ctor/return and Closure/collection literal coercion shortcuts
        shouldFailWithMessages '''
            class SamBox2<T extends Runnable> {
                T f
                void m(boolean c, T t) {
                    t ?= { -> }
                    T v1 = c ? t : { -> }
                    T v2 = c ? t : () -> {}
                    new SamBox2<T>(f: { -> })
                }
                T retElvis(T t) { t ?: { -> } }
                T retClosure() { { -> } }
            }
            class ClosureBox<T extends Closure<String>> {
                void m() { T c = { -> 'hi' } }
            }
        ''',
            'Cannot assign value of type java.lang.Runnable to variable of type T',
            'Cannot assign value of type java.lang.Runnable to variable of type T',
            'Cannot assign value of type java.lang.Runnable to variable of type T',
            'Cannot assign value of type groovy.lang.Closure to variable of type T',
            'Cannot return value of type java.lang.Runnable for method returning T',
            'Cannot return value of type groovy.lang.Closure for method returning T',
            'Cannot assign value of type groovy.lang.Closure<java.lang.String> to variable of type T'

        // Bounded collection and map literal coercion shortcuts (direct and empty-collection ternary)
        shouldFailWithMessages '''
            class CollBox<T extends List<String>, S extends Set<String>, M extends Map<String, String>> {
                void m(boolean c, T t, M mp) {
                    T l1 = ['a']
                    S s1 = ['a']
                    M m1 = [a: 'b']
                    T l2 = c ? t : []
                    T l3 = c ? [] : t
                    M m2 = c ? mp : [:]
                }
            }
        ''',
            'Cannot assign value of type java.util.ArrayList<java.lang.String> to variable of type T',
            'Cannot assign value of type java.util.ArrayList<java.lang.String> to variable of type S',
            'Cannot assign value of type java.util.LinkedHashMap<java.lang.String, java.lang.String> to variable of type M',
            'Incompatible generic argument types. Cannot assign java.util.ArrayList<#E> to: T',
            'Incompatible generic argument types. Cannot assign java.util.ArrayList<#E> to: T',
            'Incompatible generic argument types. Cannot assign java.util.LinkedHashMap<#K, #V> to: M'

        // Closure/lambda return checking targeting rigid bounded type variables
        shouldFailWithMessages '''
            import java.util.function.Supplier
            class A {}
            class Y {}
            class Foo<T extends A> {
                def <U extends Y> U makeBad() { null }
                void m(boolean c, T t) {
                    Supplier<T> s1 = { new A() }
                    Supplier<T> s2 = { new Y() }
                    Supplier<T> s3 = () -> new Y()
                    Closure<T> c1 = { -> new Y() }
                    Supplier<T> s4 = { makeBad() }
                    T badTern = c ? t : makeBad()
                }
            }
            class SamSupplier<T extends Runnable, S extends String, L extends List<String>> {
                void m(Closure cl) {
                    Supplier<T> s1 = { cl }
                    Supplier<T> s2 = { { -> } }
                    Supplier<S> s3 = { "${1}" }
                    Supplier<L> s4 = { [] }
                }
            }
        ''',
            'Cannot return value of type A for closure expecting T',
            'Cannot return value of type Y for closure expecting T',
            'Cannot return value of type Y for lambda expecting T',
            'Cannot return value of type Y for closure expecting T',
            'Cannot return value of type Y for closure expecting T',
            'Incompatible generic argument types. Cannot assign Y to: T',
            'Cannot return value of type groovy.lang.Closure for closure expecting T',
            'Cannot return value of type groovy.lang.Closure for closure expecting T',
            'Cannot return value of type groovy.lang.GString for closure expecting S',
            'Cannot return value of type java.util.ArrayList<#E> for closure expecting L'

        // Closure<T> and Supplier<T> method argument return checking
        shouldFailWithMessages '''
            import java.util.function.Supplier
            class A {}
            class Y {}
            class Foo<T extends A> {
                void runClosure(Closure<T> c) {}
                void runSupplier(Supplier<T> s) {}
                def <R> void genRun(Closure<R> c) {}
                void m() {
                    runClosure { -> new A() }
                    runClosure { -> new Y() }
                    runSupplier { new A() }
                    runSupplier { new Y() }
                    runSupplier(() -> new Y())
                    this.<T>genRun { -> new A() }
                }
            }
            class Unbounded<T> {
                void runClosure(Closure<T> c) {}
                void m() { runClosure { -> new Y() } }
            }
        ''',
            'Cannot return value of type A for closure expecting T',
            'Cannot return value of type Y for closure expecting T',
            'Cannot return value of type A for closure expecting T',
            'Cannot return value of type Y for closure expecting T',
            'Cannot return value of type Y for lambda expecting T',
            'Cannot return value of type A for closure expecting T',
            'Cannot return value of type Y for closure expecting T'

        // Bounded type-variable LUB soundness (targeted ternary/elvis, list literal, arrays, intersections)
        shouldFailWithMessages '''
            class A {}
            class B extends A {}
            class Y {}
            interface I {}
            class JustA extends A {}
            class Both extends A implements I {}
            class MyRun implements Runnable { void run() {} }
            class LubBad<T extends A, U extends A, R extends Runnable, BI extends A & I> {
                void m(boolean c, T t, U u, T[] tArr, B[] bArr, R r, BI bi) {
                    T x1 = c ? t : new B()
                    T x2 = t ?: new B()
                    List<T> x3 = [t, new B()]
                    T[] x4 = c ? tArr : bArr
                    T x5 = c ? t : u
                    R x6 = c ? r : new MyRun()
                    BI x7 = c ? bi : new Both()
                    I x8 = c ? bi : new JustA()
                    T x9 = c ? t : new Y()
                }
            }
        ''',
            'Incompatible generic argument types. Cannot assign B to: T',
            'Incompatible generic argument types. Cannot assign B to: T',
            'Incompatible generic argument types. Cannot assign java.util.ArrayList<A> to: java.util.List<T>',
            'Cannot assign value of type A[] to variable of type T[]',
            'Incompatible generic argument types. Cannot assign U to: T',
            'Incompatible generic argument types. Cannot assign MyRun to: R',
            'Incompatible generic argument types. Cannot assign Both to: BI',
            'Cannot assign value of type A to variable of type I',
            'Cannot assign value of type groovy.lang.GroovyObject to variable of type T'

        // Untargeted bounded type-variable LUB widens to upper bound (never collapses back to T/R/BI)
        shouldFailWithMessages '''
            class A {}
            class B extends A {}
            interface I {}
            class Both extends A implements I {}
            class MyRun implements Runnable { void run() {} }
            class LubUntargeted<T extends A, U extends A, R extends Runnable, BI extends A & I> {
                void m(boolean c, T t, U u, R r, BI bi) {
                    def v1 = c ? t : new B()
                    def v2 = t ?: new B()
                    def v3 = c ? t : u
                    def v4 = c ? r : new MyRun()
                    def v5 = c ? bi : new Both()
                    T x1 = v1
                    T x2 = v2
                    T x3 = v3
                    R x4 = v4
                    BI x5 = v5
                }
            }
        ''',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type A to variable of type T',
            'Cannot assign value of type java.lang.Runnable to variable of type R',
            'Cannot assign value of type (A & I) to variable of type BI'

        // Valid bounded type-parameter programs (compile and run under both @TypeChecked and @CompileStatic)
        assertScript '''
            import java.util.function.Supplier
            class A { String tag = 'a' }
            class B extends A {}
            interface I { int code() }
            class JustA extends A {}
            class JustI implements I { int code() { 2 } }
            class Both extends A implements I { int code() { 1 } }
            class Foo<T extends A, S1 extends T, S2 extends T> {
                T f
                Foo() {}
                Foo(T f) { this.f = f }
                def <U> U make() { null }
                def <U extends A> U makeA() { null }
                T runClosure(Closure<T> c) { c.call() }
                T runSupplier(Supplier<T> s) { s.get() }
                def <T> T shadowed(Closure<T> c) { c.call() }
                def <R> R genRun(Closure<R> c) { c.call() }
                T check(boolean c, T t, S1 s1, S2 s2, T[] tArr, S1[] sArr) {
                    this.f = t
                    this.f = s1
                    this.f = null
                    this.f = (T) new A()
                    this.f = new A() as T
                    T fromMake = make()
                    T fromMakeA = makeA()
                    T ternNull1 = c ? t : null
                    T ternNull2 = c ? null : t
                    T ternMake = c ? t : make()
                    T ternSub = c ? t : s1
                    T ternSibSub = c ? s1 : s2
                    T[] arrSub = c ? tArr : sArr
                    A widened = c ? t : new B()
                    List<A> widenedList = [t, new B()]
                    Supplier<T> sup1 = { make() }
                    Supplier<T> sup2 = { makeA() }
                    Supplier<T> sup3 = { null }
                    Closure<T> clNull = { -> null }
                    T r1 = runClosure { -> t }
                    T r2 = runClosure { -> s1 }
                    T r3 = runSupplier { make() }
                    T r4 = this.<T>genRun { -> t }
                    String sh = shadowed { -> 'ok' }
                    B other = new Foo<B, B, B>().runClosure { -> new B() }
                    Foo raw = new Foo()
                    raw.runClosure { -> new A() }
                    assert fromMake == null && fromMakeA == null && sup1.get() == null && sup2.get() == null && sup3.get() == null && clNull.call() == null
                    assert ternNull1.is(t) && ternNull2 == null && ternMake.is(t) && ternSub.is(t) && ternSibSub.is(s1) && arrSub.length == 1
                    assert widened.is(t) && widenedList.size() == 2 && r1.is(t) && r2.is(s1) && r3 == null && r4.is(t) && sh == 'ok' && other instanceof B
                    t
                }
            }
            class ExtraBounds<R extends Runnable, L extends List<String>, BI extends A & I, F extends Comparable<F>> {
                void check(boolean c, R r, L l, BI bi, F f) {
                    Runnable runUp = c ? r : { -> }
                    List<String> listUp = c ? l : []
                    List<String> listUp2 = c ? [] : l
                    def closureChoice = c ? { -> 1 } : { -> 2 }
                    A interA = c ? bi : new Both()
                    I interI = c ? bi : new Both()
                    A interJustA = c ? bi : new JustA()
                    I interJustI = c ? bi : new JustI()
                    Comparable<?> fLub = c ? f : 'str'
                    assert runUp != null && listUp != null && listUp2 != null && closureChoice.call() == 1
                    assert interA != null && interI.code() == 1 && interJustA != null && interJustI.code() >= 1 && fLub != null
                }
            }
            class OpenMethodGeneric {
                static <T extends Runnable> void runIt(T r) { r.run() }
                static <T extends List<String>> T listIt(T xs) { xs }
            }
            def b1 = new B(), b2 = new B()
            def foo = new Foo<B, B, B>(b1)
            assert foo.check(true, b1, b2, b2, [b1] as B[], [b2] as B[]).is(b1)
            new ExtraBounds<Runnable, ArrayList<String>, Both, String>().check(true, { -> } as Runnable, ['x'] as ArrayList<String>, new Both(), 'a')
            boolean ran = false
            OpenMethodGeneric.runIt { ran = true }
            assert ran && OpenMethodGeneric.listIt([]).isEmpty()
        '''
    }

    @Test
    void testTargetTypingPurenessAndAicDiamonds() {
        // AIC diamond with overloaded super constructors, varargs super constructor,
        // instance-method synthetic outer receiver, and captured local variable
        assertScript '''
            class AicBox<T> {
                final String kind
                final T value
                AicBox(String tag) { this.kind = "tag:$tag"; this.value = null }
                AicBox(T value) { this.kind = 'val'; this.value = value }
            }
            class VarBox<T> {
                final List<T> items
                VarBox(String ignored) { this.items = Collections.emptyList() }
                VarBox(T... items) { this.items = Arrays.asList(items) }
            }
            class Outer<T> {
                final T value
                Outer(T value) { this.value = value }
            }
            class Inner<T> {
                final T value
                Inner() { this.value = null }
                Inner(T value) { this.value = value }
            }
            class Runner {
                String prefix = 'p'
                void verify() {
                    int captured = 7
                    AicBox<Integer> byVal = new AicBox<>(42) {
                        int read() { value + captured }
                    }
                    AicBox<Integer> byTag = new AicBox<>('init') {
                        String describe() { "$prefix:$kind" }
                    }
                    VarBox<Integer> varBox = new VarBox<>(1, 2, 3) {
                        int total() { items.sum() as int }
                    }
                    Outer<Inner<String>> nestedDiamond = new Outer<>(new Inner<>())
                    assert byVal.value == 42 && byVal.kind == 'val'
                    assert byTag.value == null && byTag.kind == 'tag:init'
                    assert varBox.items == [1, 2, 3]
                    assert nestedDiamond.value instanceof Inner && nestedDiamond.value.value == null
                }
            }
            new Runner().verify()
        '''

        // Invalid AIC diamond must be rejected just like a normal diamond (no unsound silent cast)
        shouldFailWithMessages '''
            class Holder<T> {
                List<T> items
                Holder(List<T> items) { this.items = items }
            }
            class Runner {
                void bad(List<Integer> ints) {
                    int captured = 1
                    Holder<Number> h = new Holder<>(ints) {
                        int sizePlus() { items.size() + captured }
                    }
                }
            }
        ''',
            'Cannot call Holder#<init>(java.util.List<java.lang.Number>) with arguments [java.util.List<java.lang.Integer>]'

        // Closure passed to non-SAM target-typed parameter must be rejected,
        // and invalid nested diamond inside diamond must be rejected
        shouldFailWithMessages '''
            class Outer<T> { Outer(T value) {} }
            class Inner<T> { Inner(T value) {} }
            void bad() {
                List<String> xs = Collections.singletonList({ 1 })
                Outer<Inner<String>> nestedBad = new Outer<>(new Inner<>(1))
            }
        ''',
            'Incompatible generic argument types',
            'Incompatible generic argument types. Cannot assign Outer<Inner<java.lang.Integer>> to: Outer<Inner<java.lang.String>>'
    }

    @Test
    void testTargetTypingDiamondAndOpenBoundEdgeCases() {
        // Additional TargetTypeResolver / FunctorSignatureResolver / AIC refinement edge cases
        assertScript '''
            import java.util.function.BinaryOperator
            import java.util.function.Consumer
            import java.util.function.Function
            import java.util.function.Supplier

            class Box<T> {
                final T value
                Box() { this.value = null }
                Box(T value) { this.value = value }
            }
            class VarHolder<T> {
                final List<T> items
                VarHolder(T... items) { this.items = Arrays.asList(items) }
            }
            class NumBox<T extends Number> {
                final T value
                NumBox() { this.value = null }
                NumBox(T value) { this.value = value }
            }
            class Pair<A, B> {
                final A first
                final B second
                Pair(A a, B b) { this.first = a; this.second = b }
            }
            class ListBox<T extends List<String>> {
                final T value
                ListBox(T value) { this.value = value }
            }
            class Outer<E> {
                def <T> List<T> fromOuter(E e) { Collections.emptyList() }
                def <U> List<U> withOuterAndExplicit(E e, U u) { Collections.singletonList(u) }
                def List<String> callOwnExplicit(E e) { this.<String>withOuterAndExplicit(e, 'self') }
            }
            class Helpers {
                static <A, B> Pair<A, B> pair(A a, B b) { new Pair<A, B>(a, b) }
                static <T, U> List<T> makeList() { Collections.emptyList() }
                static <T> T[] emptyArr() { null }
                static <T> List<T>[] emptyListArr() { null }
                static <T> T runSup(Supplier<T> s) { s.get() }
                static <T> Supplier<T> toSupplier(Supplier<T> s) { s }
                static <T, R> R applyFn(Function<T, R> f, T x) { f.apply(x) }
                static <T, U extends T> List<T> depOpen(List<U> xs) { new ArrayList<T>(xs) }
                static <T, U> List<T> bareOpen(U x) { Collections.emptyList() }
                static <T, U extends List<String>> List<T> boundedListOpen(U x) { Collections.emptyList() }
                static <T, V extends List<String>, U extends V> List<T> chainedListOpen(U x) { Collections.emptyList() }
                static <T, U extends Collection<String> & List<String>> List<T> multiBoundListOpen(U x) { Collections.emptyList() }
                static <T, U extends List<T>> List<T> depListOpen(U x) { x }
                static <T, U extends Comparable<U>> List<T> openBoundedWildcard(List<? extends U> xs) { Collections.emptyList() }
                static <T, U, V> List<T> openMethodRef(java.util.function.BiFunction<V, T, U> fn) { Collections.emptyList() }
                static <T> Iterable<T> withConcreteConsumer(Consumer<Object> body) { body.accept('ok'); Collections.emptyList() }
                static <T> T combine(Collection<T> xs, BinaryOperator<T> op) { xs.iterator().next() }
                static String joinTwo(Object a, Object b) { "$a$b" }
                static int addInts(int a, int b) { a + b }
            }

            Box<List<String>> listDiamond = new Box<>([])
            Box<Map<String, Integer>> mapDiamond = new Box<>([:])
            Box<List<String>> nestedCallDiamond = new Box<>(Collections.emptyList())
            ListBox<?> boundedWildcardPolyDiamond = new ListBox<>([])
            VarHolder<List<String>> varDiamond = new VarHolder<>(['a'], ['b'])
            @groovy.transform.ASTTest(phase=INSTRUCTION_SELECTION, value={
                def innerType = node.rightExpression.arguments[0].getNodeMetaData(INFERRED_TYPE)
                assert innerType.toString(false) == 'Box<java.lang.String>'
            })
            Box<Box<String>> nestedDiamond = new Box<>(new Box<>())
            Pair<Box<String>, Integer> diamondInGenericCall = Helpers.pair(new Box<>(), 1)
            @groovy.transform.ASTTest(phase=INSTRUCTION_SELECTION, value={
                def innerBox = node.rightExpression.arguments[0].arguments[0].getNodeMetaData(INFERRED_TYPE)
                assert innerBox.toString(false) == 'Box<java.lang.String>'
            })
            Pair<Box<Box<String>>, Integer> nestedDiamondInGenericCall = Helpers.pair(new Box<>(new Box<>()), 2)
            Pair<Box<List<String>>, Integer> nestedCallInGenericDiamond = Helpers.pair(new Box<>(Collections.emptyList()), 3)
            Pair<NumBox<?>, Integer> wildcardBoundedDiamondInCall = Helpers.pair(new NumBox<>(), 4)
            Supplier<List<String>> openClosureSup = Helpers.toSupplier { Collections.emptyList() }
            NumBox<?> unboundedBoundedDiamond = new NumBox<>()
            NumBox<?> unboundedBoundedDiamondWithArg = new NumBox<>(1)
            List<String> extraUnusedTp = Helpers.makeList()
            String[] targetTypedArr = Helpers.emptyArr()
            List<String>[] targetTypedListArr = Helpers.emptyListArr()
            List<String[]> targetTypedArrInCall = Collections.singletonList(Helpers.emptyArr())
            Object emptyClosureOpenSam = Helpers.runSup { -> }
            List<Number> depOpenRes = Helpers.depOpen([1, 2])
            List<String> bareOpenRes = Helpers.bareOpen(123)
            List<String> bareOpenUnboundRes = Helpers.bareOpen([])
            List<String> bareOpenCallRes = Helpers.bareOpen(Collections.emptyList())
            List<String> boundedListOpenRes = Helpers.boundedListOpen(Collections.emptyList())
            List<String> chainedListOpenRes = Helpers.chainedListOpen(Collections.emptyList())
            List<String> multiBoundListOpenRes = Helpers.multiBoundListOpen(Collections.emptyList())
            List<String> depListOpenRes = Helpers.depListOpen(Collections.emptyList())
            List<String> openWildRes = Helpers.openBoundedWildcard(['a'])
            List<String> openWildUnboundRes = Helpers.openBoundedWildcard([])
            List<String> openRefRes = Helpers.openMethodRef(Helpers::joinTwo)
            def concreteSamOpenRes = Helpers.withConcreteConsumer { Object x -> x.toString() }
            assert Helpers.combine([1, 2, 3], Helpers.&addInts) == 1
            Outer rawOuter = new Outer()
            List<String> rawOuterRes = rawOuter.fromOuter('any')
            Outer<Integer> typedOuter = new Outer<>()
            List<String> explicitWithOuter = typedOuter.<String>withOuterAndExplicit(1, 'ok')
            List<String> selfExplicitWithOuter = typedOuter.callOwnExplicit(1)
            Pair<CharSequence, Integer> nestedMethodRef = Helpers.pair(Helpers.applyFn(StringBuilder::new, 'ok'), 2)

            // AIC constructor refinement guards: null, Object, LUB ternary, and cast-null overload disambiguation
            Object objArg = 'x'
            boolean flag = true
            Box<Object> aicNull = new Box<>(null) {}
            Box<Object> aicObj = new Box<>(objArg) {}
            Box<Object> aicLub = new Box<>(flag ? 'a' : 1) {}
            class OverloadedSuper {
                final String picked
                OverloadedSuper(String s, int n) { this.picked = 'String:' + s + ':' + n }
                OverloadedSuper(CharSequence cs, int n) { this.picked = 'CharSequence:' + cs + ':' + n }
            }
            OverloadedSuper aicCastNull = new OverloadedSuper((String) null, 7) {}

            assert listDiamond.value == [] && mapDiamond.value == [:] && nestedCallDiamond.value == []
            assert boundedWildcardPolyDiamond.value == []
            assert varDiamond.items == [['a'], ['b']] && nestedDiamond.value instanceof Box
            assert diamondInGenericCall.first instanceof Box && diamondInGenericCall.second == 1
            assert nestedDiamondInGenericCall.first instanceof Box && nestedDiamondInGenericCall.second == 2
            assert nestedCallInGenericDiamond.first.value == [] && nestedCallInGenericDiamond.second == 3
            assert wildcardBoundedDiamondInCall.first.value == null && wildcardBoundedDiamondInCall.second == 4
            assert openClosureSup.get() == []
            assert unboundedBoundedDiamond.value == null && unboundedBoundedDiamondWithArg.value == 1
            assert extraUnusedTp == [] && targetTypedArr == null && targetTypedListArr == null && targetTypedArrInCall == [null]
            assert emptyClosureOpenSam == null && depOpenRes == [1, 2] && bareOpenRes == [] && bareOpenUnboundRes == [] && bareOpenCallRes == []
            assert boundedListOpenRes == [] && chainedListOpenRes == [] && multiBoundListOpenRes == [] && depListOpenRes == []
            assert openWildRes == [] && openWildUnboundRes == [] && openRefRes == [] && concreteSamOpenRes == []
            assert rawOuterRes == [] && explicitWithOuter == ['ok'] && selfExplicitWithOuter == ['self']
            assert nestedMethodRef.first.toString() == 'ok' && nestedMethodRef.second == 2
            assert aicNull.value == null && aicObj.value == 'x' && aicLub.value == 'a'
            assert aicCastNull.picked == 'String:null:7'
        '''

        // Invalid nested diamond inside generic call, incompatible parameterized diamond targets,
        // and open type-parameter upper-bound violations must fail cleanly
        shouldFailWithMessages '''
            class Box<T> {
                Box() {}
                Box(T v) {}
            }
            class Pair<A, B> { Pair(A a, B b) {} }
            class BadDiamonds<E extends List<String>> {
                static <A, B> Pair<A, B> pair(A a, B b) { new Pair<A, B>(a, b) }
                static <T, U extends Number> List<T> boundedNumOpen(U x) { Collections.emptyList() }
                static <T, U extends Collection<Integer> & List<String>> List<T> conflictingBoundsOpen(U x) { Collections.emptyList() }
                static <T, V extends List<String>, U extends V> List<T> chainedListOpen(U x) { Collections.emptyList() }
                def <T, U extends E> List<T> rigidBoundOpen(U x) { Collections.emptyList() }
                def <T, V extends E, U extends V> List<T> chainedRigidOpen(U x) { Collections.emptyList() }
                void bad() {
                    Pair<Set<String>, Integer> p1 = pair(new ArrayList<>(), 1)
                    Pair<Box<String>, Integer> p2 = pair(new Box<>() {}, 1)
                    Pair<Box<String>, Integer> p3 = pair(new Box<>(1), 1)
                    Set<String> s1 = new ArrayList<>()
                    Set<String> s2 = new ArrayList<>(Collections.emptyList())
                    List<String> o1 = boundedNumOpen(Collections.emptyList())
                    List<String> o2 = conflictingBoundsOpen(Collections.emptyList())
                    List<String> o3 = rigidBoundOpen(Collections.emptyList())
                    List<String> o4 = chainedListOpen(new ArrayList<Integer>())
                    List<String> o5 = chainedRigidOpen(new ArrayList<String>())
                }
            }
        ''',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Cannot assign value of type java.util.ArrayList<java.lang.Object> to variable of type java.util.Set<java.lang.String>',
            'Cannot assign value of type java.util.ArrayList',
            'Cannot call',
            'Cannot call',
            'Cannot call',
            'Cannot call',
            'Cannot call'
    }

    @Test
    void testIntersectionBoundsAndWildcardMemberWrites() {
        // Intersection bounds (T extends Number & Runnable) preserved across wildcards,
        // containment, Class<? extends T>, capture conversion, and wildcard member writes
        assertScript '''
            import java.util.function.Consumer
            import java.util.function.Function
            import java.util.function.Supplier

            class TaskNum extends Number implements Runnable {
                int intValue() { 1 }
                long longValue() { 1L }
                float floatValue() { 1f }
                double doubleValue() { 1d }
                void run() {}
            }
            class Box<T> {
                T value
                T[] arr
                List<T> items
                Supplier<? extends T> producer
                Consumer<? super T> consumer
                List<Box<? extends T>> nested
            }
            class NumBox<T extends Number> {
                Consumer<? super T> consumer
            }
            class Check {
                static <U extends Runnable> int runAll(List<U> xs) { xs.size() }
                static <T, R> R applyTo(Function<T, R> f, T x) { f.apply(x) }
                static <T, U, R> R pipe(T x, Function<T, U> f, Function<U, R> g) { g.apply(f.apply(x)) }
                static <T extends Number & Runnable> void verifyIntersection(
                        T item, List<T> listT, List<? extends T> extT, List<? super Runnable> supRun, Class<? extends T> clsT,
                        Box<? super Runnable> boxSupRun, Box<? super Integer> boxSupInt, Box<? extends Number> boxExtNum,
                        NumBox<?> numBoxAny, List rawList) {
                    List<? extends Runnable> r1 = listT
                    List<? extends Runnable> r2 = extT
                    List<? super T> r3 = supRun
                    Class<? extends Runnable> r4 = clsT
                    assert runAll(extT) == 1
                    boxSupRun.value = item
                    boxSupInt.value = 1
                    boxSupInt.arr = [1] as Integer[]
                    boxSupInt.items = rawList
                    boxSupInt.producer = ({ -> 1 } as Supplier<Integer>)
                    boxExtNum.consumer = ({ Number n -> } as Consumer<Number>)
                    numBoxAny.consumer = ({ Number n -> } as Consumer<Number>)
                    CharSequence cs1 = applyTo(StringBuilder::new, 'hi')
                    CharSequence cs2 = pipe('hi', String::length, Object::toString)
                    assert r1.size() == 1 && r2.size() == 1 && r3 != null && r4 == TaskNum
                    assert cs1.toString() == 'hi' && cs2.toString() == '2'
                }
            }
            def tn = new TaskNum()
            Check.verifyIntersection(tn, [tn], [tn], [], TaskNum,
                    new Box<Runnable>(), new Box<Number>(), new Box<Integer>(), new NumBox<Integer>(), [])
        '''

        // Negative intersection-bound and wildcard-member-write soundness checks
        shouldFailWithMessages '''
            import java.util.function.Consumer
            import java.util.function.Supplier

            class Box<T> {
                T value
                T[] arr
                List<T> items
                Consumer<? super T> consumer
                List<Box<? extends T>> nested
            }
            class NumBox<T extends Number> {
                Consumer<? super T> consumer
            }
            class BadChecks {
                static <T extends Number & Runnable> void badIntersection(List<? extends T> extT) {
                    List<? extends CharSequence> bad = extT
                }
                static <T extends Object & List<String>> void badSecondaryBound(List<? extends T> extT) {
                    List<? extends Integer> bad = extT
                }
                static void badWildcardWrites(Box<? extends Number> bExt, Box<? super Integer> bSup,
                        Box<? super String> bSupStr, NumBox<?> nAny, Number num) {
                    bExt.value = 1
                    bSup.value = num
                    bSupStr.value = "${1}"
                    bSup.arr = [1] as Number[]
                    bSup.items = [1]
                    bExt.consumer = ({ Integer i -> } as Consumer<Integer>)
                    nAny.consumer = ({ Integer i -> } as Consumer<Integer>)
                    bSup.nested = new ArrayList<Box<Integer>>()
                }
            }
        ''',
            'Incompatible generic argument types',
            'Incompatible generic argument types',
            'Cannot assign value of type int to variable of type capture-of ? extends java.lang.Number',
            'Cannot assign value of type java.lang.Number to variable of type capture-of ? super java.lang.Integer',
            'Cannot assign value of type groovy.lang.GString to variable of type capture-of ? super java.lang.String',
            'Cannot assign value of type java.lang.Number[] to variable of type java.lang.Object[]',
            'Cannot assign value of type java.util.ArrayList<java.lang.Integer> to variable of type java.util.List<? super java.lang.Integer>',
            'Cannot assign value of type java.util.function.Consumer<java.lang.Integer> to variable of type java.util.function.Consumer<? super java.lang.Number>',
            'Cannot assign value of type java.util.function.Consumer<java.lang.Integer> to variable of type java.util.function.Consumer<? super java.lang.Number>',
            'Cannot assign value of type java.util.ArrayList<Box<java.lang.Integer>> to variable of type java.util.List<Box<?>>'
    }

    @Test
    void testTypeVariableCastSoundnessNoCoercionsAndMultiBounds() {
        // Groovy type transformations must not bypass type-variable bounds via explicit (T) casts
        shouldFailWithMessages '''
            import java.util.function.Supplier

            class CoercionBlocked<B extends BigDecimal, D extends Double, C extends Character,
                    S extends String, ST extends Set, CS extends CharSequence, R extends Runnable,
                    SP extends Supplier<String>> {
                B badBigDec() { (B) 42 }
                D badDouble() { (D) 42 }
                C badChar() { (C) 'a' }
                S badGString() { (S) "${1}" }
                ST badSetLit() { (ST) [] }
                CS badCharSeqLit() { (CS) [] }
                R badMapLit() { (R) [:] }
                SP badClosure() { (SP) { -> 'hi' } }
                SP badLambda() { (SP) (() -> 'hi') }
                SP badMethodRef() { (SP) String::new }
            }
        ''',
            'Inconvertible types: cannot cast int to B',
            'Inconvertible types: cannot cast int to D',
            'Inconvertible types: cannot cast java.lang.String to C',
            'Inconvertible types: cannot cast groovy.lang.GString to S',
            'Inconvertible types: cannot cast java.util.ArrayList<#E> to ST',
            'Inconvertible types: cannot cast java.util.ArrayList<#E> to CS',
            'Inconvertible types: cannot cast java.util.LinkedHashMap<#K, #V> to R',
            'Inconvertible types: cannot cast groovy.lang.Closure<java.lang.String> to SP',
            'Inconvertible types: cannot cast groovy.lang.Closure<java.lang.String> to SP',
            'Inconvertible types: cannot cast groovy.lang.Closure<java.lang.String> to SP'

        // Multi-bound type variables (JLS 5.5.1)
        shouldFailWithMessages '''
            final class OnlyRun implements Runnable { void run() {} }

            class MultiBoundCasts<
                    NR extends Number & Runnable,
                    OR extends Object & Runnable,
                    RS extends Runnable & Serializable,
                    U extends Integer> {
                NR badIntToNumRun() { (NR) 1 }
                OR badStrToObjRun() { (OR) 'hi' }
                NR badVarToNumRun(U u) { (NR) u }
                OnlyRun badFromMultiBound(RS rs) { (OnlyRun) rs }
                int badPrimFromMultiBound(NR nr) { (int) nr }
            }
        ''',
            'Inconvertible types: cannot cast int to NR',
            'Inconvertible types: cannot cast java.lang.String to OR',
            'Inconvertible types: cannot cast U to NR',
            'Inconvertible types: cannot cast RS to OnlyRun',
            'Inconvertible types: cannot cast NR to int'

        // Provably distinct parameterized bounds involving type variables (JLS 5.5.1)
        shouldFailWithMessages '''
            class GenericBoundCasts<
                    LS extends List<String>,
                    LI extends List<Integer>,
                    MI extends Map<String, Integer>> {
                LS badListIntToListStr(List<Integer> xs) { (LS) xs }
                LS badArrayListIntToListStr(ArrayList<Integer> xs) { (LS) xs }
                LS badListLitToListStr() { (LS) [1, 2] }
                List<Integer> badFromListStr(LS ls) { (List<Integer>) ls }
                LS badVarListIntToListStr(LI li) { (LS) li }
                LS badWildExtToListStr(List<? extends Number> xs) { (LS) xs }
                LS badWildSupToListStr(List<? super Integer> xs) { (LS) xs }
                MI badMapLitToMapInt() { (MI) [k: 'bad'] }
            }
        ''',
            'Inconvertible types: cannot cast java.util.List<java.lang.Integer> to LS',
            'Inconvertible types: cannot cast java.util.ArrayList<java.lang.Integer> to LS',
            'Inconvertible types: cannot cast java.util.ArrayList<java.lang.Integer> to LS',
            'Inconvertible types: cannot cast LS to java.util.List<java.lang.Integer>',
            'Inconvertible types: cannot cast LI to LS',
            'Inconvertible types: cannot cast java.util.List<? extends java.lang.Number> to LS',
            'Inconvertible types: cannot cast java.util.List<? super java.lang.Integer> to LS',
            'Inconvertible types: cannot cast java.util.LinkedHashMap<java.lang.String, java.lang.String> to MI'

        // Valid reference casts to/from type variables AND strict runtime CHECKCAST under @CompileStatic
        assertScript '''
            import groovy.transform.CompileStatic
            import java.util.stream.Stream

            class TaskNum extends Number implements Runnable, Comparable<TaskNum> {
                final int v
                TaskNum(int v) { this.v = v }
                int intValue() { v }
                long longValue() { v }
                float floatValue() { v }
                double doubleValue() { v }
                void run() {}
                int compareTo(TaskNum o) { Integer.compare(v, o.v) }
            }

            @CompileStatic
            class StrictTypeVarCasts<
                    N extends Number,
                    L extends List<String>,
                    LC extends List<CharSequence>,
                    M extends Map<String, Object>,
                    NR extends Number & Runnable,
                    NC extends Number & Comparable<NC>,
                    R extends Runnable,
                    S extends Set,
                    STR extends String,
                    BD extends BigDecimal,
                    LL extends List> {
                N boxInt() { (N) 42 }
                L fromEmptyList() { (L) [] }
                L fromMatchingList() { (L) ['a'] }
                L fromWildcardList(List<?> xs) { (L) xs }
                L fromRawList(List xs) { (L) xs }
                LC fromWidenListLit() { (LC) ['a'] }
                M fromWidenMapLit() { (M) [a: 'hi'] }
                M fromEmptyMapLit() { (M) [:] }
                NR toMultiBound(Object o) { (NR) o }
                int primFromValidMulti(NC nc) { (int) nc }
                R closureToRunnable() { (R) { -> } }
                S castToSet(Object o) { (S) o }
                STR castToStr(Object o) { (STR) o }
                BD castToBigDec(Object o) { (BD) o }
                LL castToList(Object o) { (LL) o }
            }

            def sc = new StrictTypeVarCasts<Integer, ArrayList<String>, ArrayList<CharSequence>, Map<String, Object>,
                    TaskNum, TaskNum, Runnable, TreeSet, String, BigDecimal, LinkedList>()
            assert sc.boxInt() == 42
            assert sc.fromEmptyList() == []
            assert sc.fromMatchingList() == ['a']
            assert sc.fromWildcardList(['b']) == ['b']
            assert sc.fromRawList(['c']) == ['c']
            assert sc.fromWidenListLit() == ['a']
            assert sc.fromWidenMapLit() == [a: 'hi']
            assert sc.fromEmptyMapLit() == [:]
            def tn = new TaskNum(9)
            assert sc.toMultiBound(tn).is(tn)
            assert sc.primFromValidMulti(tn) == 9
            assert sc.closureToRunnable() instanceof Runnable

            // Runtime: @CompileStatic (T) casts emit strict CHECKCAST, never Groovy type transformations
            for (Closure bad : [
                { sc.castToSet([1, 2]) },
                { sc.castToStr(42) },
                { sc.castToBigDec(42) },
                { sc.castToList(Stream.of(1, 2)) }
            ]) {
                boolean threw = false
                try {
                    bad.call()
                } catch (ClassCastException expected) {
                    threw = true
                }
                assert threw
            }
        '''

        // Array casts from type variables (Serializable/Object allowed; disjoint Number rejected)
        assertScript '''
            class ArrFromVar<S extends Serializable> {
                String[] toArr(S s) { (String[]) s }
            }
            assert new ArrFromVar<String[]>().toArr(['a'] as String[]) == ['a'] as String[]
        '''
        shouldFailWithMessages '''
            class BadArrFromVar<N extends Number> {
                String[] toArr(N n) { (String[]) n }
            }
        ''',
            'Inconvertible types: cannot cast N to java.lang.String[]'
    }

    //--------------------------------------------------------------------------

    static class MyList
        extends LinkedList<String> {
    }

    static class ClassA<T> {
        def <X> Class<X> foo(Class<X> classType) {
            return classType;
        }
        def <X> Class<X> bar(Class<T> classType) {
            return null;
        }
    }

    static class JavaClassSupport {
        static class Container<T> {
        }
        static class StringContainer extends Container<String> {
        }
        static <T> List<T> unwrap(Collection<? extends Container<T>> list) {
        }
    }

    static boolean isEmpty(Map<?,?> map) {
        map == null || map.isEmpty()
    }
}
