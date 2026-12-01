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

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

final class Groovy7204 {

    private final GroovyShell shell = GroovyShell.withConfig {
        imports { star 'groovy.transform' }
    }

    @Test
    void testTypeChecked1() {
        assertScript shell, '''
            @TypeChecked
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @TypeChecked
            interface CrudRepository<T, S extends Serializable> {
                void delete(T arg)
                void delete(S arg)
            }

            @TypeChecked
            interface MyRepository extends CrudRepository<String, Long> {
            }

            @TypeChecked
            class MyRepositoryImpl implements MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testTypeChecked2() {
        assertScript shell, '''
            @TypeChecked
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @TypeChecked
            abstract class CrudRepository<T, S extends Serializable> {
                abstract void delete(T arg)
                abstract void delete(S arg)
            }

            @TypeChecked
            abstract class MyRepository extends CrudRepository<String, Long> {
            }

            @TypeChecked
            class MyRepositoryImpl extends MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testTypeChecked3() {
        assertScript shell, '''
            @TypeChecked
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @TypeChecked
            interface CrudRepository<T, S extends Serializable> {
                void delete(T arg)
                void delete(S arg)
            }

            @TypeChecked
            interface MyRepository2 extends CrudRepository<String, Long> {
            }

            @TypeChecked
            interface MyRepository extends MyRepository2 {
            }

            @TypeChecked
            class MyRepositoryImpl implements MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testTypeChecked4() {
        assertScript shell, '''
            @TypeChecked
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @TypeChecked
            abstract class CrudRepository<T, S extends Serializable> {
                abstract void delete(T arg)
                abstract void delete(S arg)
            }

            @TypeChecked
            abstract class MyRepository2 extends CrudRepository<String, Long> {
            }

            @TypeChecked
            abstract class MyRepository extends MyRepository2 {
            }

            @TypeChecked
            class MyRepositoryImpl extends MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testTypeChecked5() {
        assertScript shell, '''
            @TypeChecked
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @TypeChecked
            interface CrudRepository<T, S extends Serializable> {
                void delete(T arg)
                void delete(S arg)
            }

            @TypeChecked
            abstract class MyRepository2 implements CrudRepository<String, Long> {
            }

            @TypeChecked
            abstract class MyRepository extends MyRepository2 {
            }

            @TypeChecked
            class MyRepositoryImpl extends MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testTypeChecked6() {
        assertScript shell, '''
            class Repository<T, S extends Serializable> {
                T delete(T arg) { arg }
                S delete(S arg) { arg }
            }

            @TypeChecked
            def test() {
                Repository<String, Long> r = new Repository<String, Long>()
                String deleted = r.delete('foo')
                assert deleted == 'foo'
            }

            test()
        '''
    }

    //

    @Test
    void testCompileStatic1() {
        assertScript shell, '''
            @CompileStatic
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @CompileStatic
            interface CrudRepository<T, S extends Serializable> {
                void delete(T arg)
                void delete(S arg)
            }

            @CompileStatic
            interface MyRepository extends CrudRepository<String, Long> {
            }

            @CompileStatic
            class MyRepositoryImpl implements MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testCompileStatic2() {
        assertScript shell, '''
            @CompileStatic
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @CompileStatic
            abstract class CrudRepository<T, S extends Serializable> {
                abstract void delete(T arg)
                abstract void delete(S arg)
            }

            @CompileStatic
            abstract class MyRepository extends CrudRepository<String, Long> {
            }

            @CompileStatic
            class MyRepositoryImpl extends MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testCompileStatic3() {
        assertScript shell, '''
            @CompileStatic
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @CompileStatic
            interface CrudRepository<T, S extends Serializable> {
                void delete(T arg)
                void delete(S arg)
            }

            @CompileStatic
            interface MyRepository2 extends CrudRepository<String, Long> {
            }

            @CompileStatic
            interface MyRepository extends MyRepository2 {
            }

            @CompileStatic
            class MyRepositoryImpl implements MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testCompileStatic4() {
        assertScript shell, '''
            @CompileStatic
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @CompileStatic
            abstract class CrudRepository<T, S extends Serializable> {
                abstract void delete(T arg)
                abstract void delete(S arg)
            }

            @CompileStatic
            abstract class MyRepository2 extends CrudRepository<String, Long> {
            }

            @CompileStatic
            abstract class MyRepository extends MyRepository2 {
            }

            @CompileStatic
            class MyRepositoryImpl extends MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testCompileStatic5() {
        assertScript shell, '''
            @CompileStatic
            public class MyClass {
                static MyRepository factory() {
                    return new MyRepositoryImpl()
                }

                static void main(String[] args) {
                    MyRepository r = factory()
                    r.delete('foo')
                }
            }

            @CompileStatic
            interface CrudRepository<T, S extends Serializable> {
                void delete(T arg)
                void delete(S arg)
            }

            @CompileStatic
            abstract class MyRepository2 implements CrudRepository<String, Long> {
            }

            @CompileStatic
            abstract class MyRepository extends MyRepository2 {
            }

            @CompileStatic
            class MyRepositoryImpl extends MyRepository {
                @Override
                public void delete(String arg) {
                    assert true
                }

                @Override
                public void delete(Long arg) {
                    assert false: 'wrong method invoked'
                }
            }
        '''
    }

    @Test
    void testCompileStatic6() {
        assertScript shell, '''
            class Repository<T, S extends Serializable> {
                void delete(T arg) { assert true }
                void delete(S arg) { assert false: 'wrong method invoked' }
            }

            @CompileStatic
            def test() {
                Repository<String, Long> r = new Repository<String, Long>()
                r.delete('foo')
            }

            test()
        '''
    }

    @Test // GROOVY-8059
    void testCompileStatic7() {
        assertScript shell, '''
            abstract class A<K extends Serializable, V> {
                void delete(K key) {}
                void delete(V val) {}
            }
            class C extends A<String, Integer> {
            }

            @CompileStatic
            class Test {
                Test() {
                    def obj = new C()
                    obj.delete(Integer.valueOf(1))
                }
            }

            new Test()
        '''
    }

    @Test
    void testCompileStatic8() {
        def err = shouldFail shell, '''
            class Trie<T> {
            }

            @CompileStatic
            class Base<T> {
                protected List<Trie<T>> list = []
                Base() {
                    list.add(new Trie<String>()) // should fail!!
                }
            }

            @CompileStatic
            class Test extends Base<String> {
                Trie<String> getFirstElement() {
                    list.get(0)
                }
            }

            assert new Test().firstElement instanceof Trie
        '''
        assert err.message.contains('Cannot call java.util.List#add(Trie<T>) with arguments [Trie<java.lang.String>]')
    }

    @Test
    void testCompileStatic9() {
        assertScript shell, '''
            class Trie<T> {
            }

            class Base<T> extends ArrayList<Trie<T>> {
            }

            @CompileStatic
            class Test extends Base<String> {
                Test() {
                    add(new Trie<String>())
                }
                Trie<String> getFirstElement() {
                    get(0)
                }
            }

            assert new Test().firstElement instanceof Trie
        '''
    }

    @Test
    void testCompileStatic10() {
        assertScript shell, '''
            class Repository<T, S extends Serializable> {
                String delete(T arg) { 'T:' + arg }
                String delete(S arg) { 'S:' + arg }
                <T extends CharSequence> String shadowed(T arg) { 'M:' + arg }
                String shadowed(S arg) { 'C:' + arg }
            }

            @CompileStatic
            void test() {
                Repository<? super String, Long> r1 = new Repository<CharSequence, Long>()
                assert r1.delete('foo') == 'T:foo'
                assert r1.delete(42L) == 'S:42'

                Repository<Integer, Long> r2 = new Repository<Integer, Long>()
                assert r2.shadowed('bar') == 'M:bar'
                assert r2.shadowed(99L) == 'C:99'
            }

            test()
        '''
    }

    @Test
    void testCompileStatic11() {
        def err = shouldFail shell, '''
            class Box<T> {
                String accept(T arg) { 'T' }
                String accept(List<T> arg) { 'L' }
            }

            @CompileStatic
            void test() {
                Box<String> box = new Box<String>()
                box.accept(1)
            }

            test()
        '''
        assert err.message.contains('Cannot call Box#accept(java.lang.String) with arguments [int]')
    }

    @Test
    void testCompileStatic12() {
        def err = shouldFail shell, '''
            class Box<A extends CharSequence, B extends Serializable> {
                void accept(A arg) {}
                void accept(B arg) {}
            }

            @CompileStatic
            void test() {
                Box<StringBuilder, Long> box = new Box<StringBuilder, Long>()
                box.accept('x')
            }

            test()
        '''
        assert err.message.contains('Reference to method is ambiguous')
        assert err.message.contains('accept(A)')
        assert err.message.contains('accept(B)')
    }

    @Test
    void testCompileStatic13() {
        assertScript shell, '''
            class Outer<T> {
                class Inner {
                    String pick(T arg) { 'T:' + arg }
                    String pick(CharSequence arg) { 'C:' + arg }
                }
            }

            @CompileStatic
            void test() {
                Outer<String>.Inner inner = new Outer<String>().new Inner()
                assert inner.pick('foo') == 'T:foo'
            }

            test()
        '''
    }

    @Test // GROOVY-7204
    void testCompileStatic14() {
        assertScript shell, '''
            class Outer<T> {
                class Mid {
                    class Inner {
                        String pick(T arg) { 'T:' + arg }
                        String pick(CharSequence arg) { 'C:' + arg }
                    }
                }
            }

            @CompileStatic
            void test() {
                Outer<String>.Mid.Inner inner = new Outer<String>().new Mid().new Inner()
                assert inner.pick('foo') == 'T:foo'
            }

            test()
        '''
    }

    @Test // GROOVY-7204
    void testCompileStatic15() {
        assertScript shell, '''
            class Box<T extends CharSequence> {
                String pick(T[] arg) { 'T:' + arg[0] }
                String pick(Serializable[] arg) { 'S:' + arg[0] }
            }

            @CompileStatic
            void test() {
                Box<String> box = new Box<String>()
                assert box.pick(new String[]{'foo'}) == 'T:foo'
            }

            test()
        '''
    }

    @Test // GROOVY-7204
    void testCompileStatic16() {
        assertScript shell, '''
            class Box<T> {
                String pick(T arg) { 'T:' + arg }
                String pick(Serializable arg) { 'S:' + arg }
            }

            @CompileStatic
            void test() {
                Box<? extends String> box = new Box<String>()
                assert box.pick('foo') == 'T:foo'
            }

            test()
        '''
    }

    @Test // GROOVY-7204
    void testCompileStatic17() {
        assertScript shell, '''
            class Box<T extends CharSequence> {
                final String which
                Box(T arg) { which = 'T' }
                Box(Serializable arg) { which = 'S' }
            }

            @CompileStatic
            void test() {
                assert new Box<String>('x').which == 'T'
            }

            test()
        '''
    }

    @Test // GROOVY-7204
    void testCompileStatic18() {
        assertScript shell, '''
            class Box<T> {
                String pick(T... arg) { 'T:' + arg.length }
                String pick(CharSequence... arg) { 'C:' + arg.length }
            }

            @CompileStatic
            void test() {
                Box<String> box = new Box<String>()
                assert box.pick('a', 'b') == 'T:2'
            }

            test()
        '''
    }
}
