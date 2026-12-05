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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * Under static compilation, a closure stored in a slot declared with a type
 * parameter that is bound to a functional interface is stored as it is. Reading
 * it back and using it directly converts it to the interface, as reading it
 * through a variable of the interface type does.
 */
final class Groovy12862 {

    private static final String PRELUDE = '''
        import groovy.transform.CompileStatic
        import groovy.transform.TypeChecked
        import java.util.concurrent.Callable
        import java.util.concurrent.atomic.AtomicReference
        import java.util.function.Function
        import java.util.function.Supplier

        class Box<T> {
            T value
            public T content
        }
        @CompileStatic
        interface Named {
            String name()
            default String getLabel() { 'label of ' + name() }
        }
        abstract class Task {
            abstract String run()
            String twice() { run() * 2 }
        }
        @CompileStatic
        class Stores {
            static List<Supplier<String>> list() {
                List<Supplier<String>> list = []
                list.add { 'x' }
                list
            }
        }
    '''

    private static void assertScript(boolean indy, String script) {
        CompilerConfiguration config = new CompilerConfiguration()
        config.optimizationOptions.put('indy', indy)
        new GroovyShell(config).evaluate(PRELUDE + script)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadOfClosureStoredInList(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            List<String> test() {
                List<Supplier<String>> list = [null]
                list.add { 'add' }
                list.add(1) { 'insert' }
                list.set(0) { 'set' }
                list << { 'shift' }
                Collections.addAll(list, { 'vararg' }, { 'varargs' })
                list[6] = { 'subscript' }
                [list[0].get(), list[1].get(), list[2].get(), list[3].get(), list.get(4).get(), list.get(5).get(), list.last().get()]
            }

            assert test() == ['set', 'insert', 'add', 'shift', 'vararg', 'varargs', 'subscript']
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadOfClosureStoredInMap(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            List<String> test() {
                Map<String, Function<String, String>> map = [:]
                map.put('put') { String s -> s + '!' }
                map.putIfAbsent('absent') { String s -> s + '?' }
                map['subscript'] = { String s -> s.toUpperCase() }
                map?['safe'] = { String s -> s.reverse() }
                map.property = { String s -> s.trim() }
                [map.put.apply('ab'), map['absent'].apply('ab'), map.get('subscript').apply('ab'), map.safe.apply('ab'), map.property.apply(' ab ')]
            }

            assert test() == ['ab!', 'ab?', 'AB', 'ba', 'ab']
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadOfClosureStoredInGenericPropertyOrField(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            List<String> test() {
                def box = new Box<Supplier<String>>()
                box.value = { 'property' }
                box.content = { 'field' }
                def named = new Box<Supplier<String>>(value: { 'named' })
                def reference = new AtomicReference<Supplier<String>>({ 'constructor' })
                def nested = new Box<Box<Supplier<String>>>(value: box)
                List<String> result = [box.value.get(), box.@value.get(), box.content.get(), box.@content.get(), named.value.get(), reference.get().get(), nested.value.value.get()]
                reference.set { 'set' }
                result << reference.get().get()
                result
            }

            assert test() == ['property', 'property', 'field', 'field', 'named', 'constructor', 'property', 'set']
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadOfClosureReturnedThroughTypeParameter(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            class C {
                static <T> T pick(T a, T b) { b }
                static String test() {
                    C.<Supplier<String>>pick({ 'a' }, { 'b' }).get()
                }
            }

            assert C.test() == 'b'
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadAsMethodCallReceiver(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            List test() {
                List<Supplier<String>> list = Stores.list()
                List<Supplier<String>> nothing = [null]
                List<Function<String, String>> functions = []
                functions.add { String s -> s.trim() }
                List<Named> names = []
                names.add { 'n' }
                List<Task> tasks = []
                tasks.add { 't' }
                [list[0].get(), list[0]?.get(), nothing[0]?.get(), list.first().get(), (true ? list[0] : null).get(), (list[0] ?: null).get(),
                    functions[0].apply(' y '), functions[0].andThen(functions[0]).apply(' z '), names[0].label, tasks[0].twice()]
            }

            assert test() == ['x', 'x', null, 'x', 'x', 'x', 'y', 'z', 'label of n', 'tt']
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadThroughUntypedVariable(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            List<String> test() {
                List<Supplier<String>> list = Stores.list()
                List<String> result = []
                for (s in list) result << s.get()
                list.each { result << it.get() }
                result.addAll(list.collect { it.get() })
                def closure = { -> list[0].get() }
                result << closure()
                result << list[0].with { it.get() }
                result
            }

            assert test() == ['x'] * 5
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadAsCastOrMethodReferenceTarget(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            List<String> test() {
                List<Supplier<String>> list = Stores.list()
                def cast = (Supplier<String>) list[0]
                def coerced = list[0] as Supplier<String>
                Supplier<String> reference = list[0]::get
                [cast.get(), coerced.get(), reference.get(), ((Supplier<String>) list[0]).get(), (list[0] as Supplier<String>).get()]
            }

            assert test() == ['x'] * 5
        '''
    }

    // these forms convert the closure without the change too
    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testReadThroughTypedSlot(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            class C {
                static String take(Supplier<String> s) { s.get() }
                static String takeAll(Supplier<String>... s) { s*.get().join('') }
                static Supplier<String> give(List<Supplier<String>> list) { list[0] }
                static List<String> test() {
                    List<Supplier<String>> list = Stores.list()
                    List<String> result = []
                    Supplier<String> variable = list[0]
                    result << variable.get()
                    def inferred = list[0]
                    result << inferred.get()
                    result << take(list[0])
                    result << takeAll(list[0], list[0])
                    result << give(list).get()
                    for (Supplier<String> s : list) result << s.get()
                    list.each { Supplier<String> s -> result << s.get() }
                    result.addAll(list*.get())
                    result
                }
            }

            assert C.test() == ['x', 'x', 'x', 'xx', 'x', 'x', 'x', 'x']
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testStoredValueIsStillTheClosure(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            class C {
                static Closure<String> closure = { 'x' }
                static List<Supplier<String>> list() {
                    List<Supplier<String>> list = []
                    list.add(closure)
                    assert list[0].get() == 'x'
                    assert list.contains(closure)
                    list
                }
            }

            def list = C.list()
            assert list[0] instanceof Closure
            assert list[0].is(C.closure)
            assert list.contains(C.closure)
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testInstanceOfTheInterfaceIsReadAsItIs(boolean indy) {
        assertScript indy, '''
            @CompileStatic
            class C {
                static String name() { 'reference' }
                static void test() {
                    Supplier<String> lambda = () -> 'lambda'
                    Supplier<String> reference = C::name
                    List<Supplier<String>> list = [lambda, reference]
                    assert list[0].get() == 'lambda'
                    assert list[1].get() == 'reference'
                    assert ((Supplier<String>) list[0]).is(lambda)
                    assert ((Supplier<String>) list[1]).is(reference)
                    def box = new Box<Supplier<String>>(value: lambda)
                    assert box.value.get() == 'lambda'
                    assert ((Supplier<String>) box.value).is(lambda)

                    // a closure is a Runnable and a Callable
                    int count = 0
                    Closure<String> closure = { count += 1; 'closure' }
                    List<Runnable> runnables = []
                    runnables.add(closure)
                    runnables[0].run()
                    assert count == 1
                    assert ((Runnable) runnables[0]).is(closure)
                    List<Callable<String>> callables = []
                    callables.add(closure)
                    assert callables[0].call() == 'closure'
                    assert ((Callable<String>) callables[0]).is(closure)
                }
            }

            C.test()
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testDynamicAndTypeCheckedReadsAreNotConverted(boolean indy) {
        assertScript indy, '''
            import static groovy.test.GroovyAssert.shouldFail

            class C {
                static dynamicRead() {
                    List<Supplier<String>> list = []
                    list.add { 'x' }
                    list[0].get()
                }
                static dynamicVariable() {
                    List<Supplier<String>> list = []
                    list.add { 'x' }
                    Supplier<String> s = list[0]
                    s.get()
                }
                @TypeChecked
                static checkedRead() {
                    List<Supplier<String>> list = []
                    list.add { 'x' }
                    list[0].get()
                }
                @TypeChecked
                static checkedVariable() {
                    List<Supplier<String>> list = []
                    list.add { 'x' }
                    Supplier<String> s = list[0]
                    s.get()
                }
            }

            // the call is made on the closure, which has no get method
            shouldFail(MissingMethodException) { C.dynamicRead() }
            shouldFail(MissingMethodException) { C.checkedRead() }
            assert C.dynamicVariable() == 'x'
            assert C.checkedVariable() == 'x'
        '''
    }
}
