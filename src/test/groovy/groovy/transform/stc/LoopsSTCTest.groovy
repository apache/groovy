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

import org.junit.jupiter.api.Test

/**
 * Unit tests for static type checking : loops.
 */
class LoopsSTCTest extends StaticTypeCheckingTestCase {

    @Test
    void testMethodCallInLoop() {
        for (type in ['int', 'def', 'var']) {
            assertScript """
                int foo(int x) { x+1 }
                $type x = 0
                for (int i=0;i<10;i++) {
                    x = foo(x)
                }
            """
        }
    }

    // GROOVY-5258
    @Test
    void testMethodCallInLoopAndDefAndTwoFooMethods() {
        shouldFailWithMessages '''
            Date    foo(Integer x) { new Date() }
            Integer foo(Date    x) { 1 }
            def x = 0
            2.times {
                // there are two possible target methods; this is not a problem for STC, but it is for static compilation
                x = foo(x)
            }
        ''',
        'The closure shared variable "x" has been assigned with various types and the method foo((java.io.Serializable & java.lang.Comparable)) does not accept'
    }

    // GROOVY-5258
    @Test
    void testMethodCallInLoopAndDefAndTwoFooMethods2() {
        shouldFailWithMessages '''
            Date    foo(Integer x) { new Date() }
            Integer foo(Date    x) { 1 }
            def x = 0
            for (int i=0;i<10;i++) {
                // there are two possible target methods; this is not a problem for STC, but it is for static compilation
                x = foo(x)
            }
        ''',
        'Cannot find matching method'
    }

    // GROOVY-5258
    @Test
    void testMethodCallInLoopAndDefAndTwoFooMethodsAndOneWithBadType() {
        shouldFailWithMessages '''
            Double foo(Integer x) { x+1 }
            Date   foo(Double  x) { new Date(x.longValue()) }
            def x = 0
            for (int i=0;i<10;i++) {
                // there are two possible target methods and one returns a type which is assigned to 'x'
                // then called in turn as a parameter of foo() -- there's no foo(Date)
                x = foo(x)
            }
        ''',
        'Cannot find matching method'
    }

    // GROOVY-5258
    @Test
    void testMethodCallInLoopAndDefAndTwoFooMethodsAndOneWithBadTypeAndIndirection() {
        shouldFailWithMessages '''
            Double foo(Integer x) { x+1 }
            Date   foo(Double  x) { new Date(x.longValue()) }
            def x = 0
            for (int i=0;i<10;i++) {
                def y = foo(x)
                // there are two possible target methods and one returns a type which is assigned to 'x'
                // then called in turn as a parameter of foo() -- there's no foo(Date)
                x = y
            }
        ''',
        'Cannot find matching method'
    }

    // GROOVY-5258
    @Test
    void testMethodCallInLoopAndDefAndTwoFooMethodsAndOneWithBadTypeAndIndirection2() {
        shouldFailWithMessages '''
            Double foo(Integer x) { x+1 }
            Date   foo(Double  x) { new Date(x.longValue()) }
            def x = 0
            2.times {
                def y = foo(x)
                // there are two possible target methods and one returns a type which is assigned to 'x'
                // then called in turn as a parameter of foo() -- there's no foo(Date)
                x = y
            }
        ''',
        'The closure shared variable "x" has been assigned with various types and the method foo((java.io.Serializable & java.lang.Comparable)) does not accept'
    }

    // GROOVY-5587
    @Test
    void testForInLoopOnMap1() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def loop = lookup('loop')[0]
                assert loop instanceof org.codehaus.groovy.ast.stmt.ForStatement
                def collectionType = loop.collectionExpression.getNodeMetaData(INFERRED_TYPE)
                assert collectionType == SET_TYPE
                def elementType = collectionType.genericsTypes[0].type
                assert elementType == make(Map.Entry)
                assert elementType.genericsTypes[0].type == STRING_TYPE
                assert elementType.genericsTypes[1].type == Integer_TYPE
            })
            void test() {
                def result = ""
                def sum = 0
                loop:
                for ( Map.Entry<String, Integer> it in [a:1, b:3].entrySet() ) {
                   result += it.getKey()
                   sum += it.getValue()
                }
                assert result == "ab"
                assert sum == 4
            }
            test()
        '''
    }

    // GROOVY-6240
    @Test
    void testForInLoopOnMap2() {
        assertScript '''
            Map<String, Integer> map = [foo: 123, bar: 456]
            for (entry in map) {
                assert entry.key.reverse() in ['oof','rab']
                assert entry.value * 2 in [246, 912]
            }
        '''
    }

    @Test
    void testForInLoopOnMap3() {
        assertScript '''
            class MyMap extends LinkedHashMap<String,Integer> {
            }
            def map = new MyMap([foo: 123, bar: 456])
            for (entry in map) {
                assert entry.key.reverse() in ['oof','rab']
                assert entry.value * 2 in [246, 912]
            }
        '''
    }

    // GROOVY-10179
    @Test
    void testForInLoopOnMap4() {
        assertScript '''
            void test(args) {
                if (args instanceof Map) {
                    for (e in args) {
                        print "$e.key $e.value"
                    }
                }
            }
            test(a:1,b:2,c:3.14)
        '''
    }

    // GROOVY-8643
    @Test
    void testForInLoopOnList() {
        assertScript '''
            List<String> list = null
            for (item in list) {
                item.toUpperCase()
            }
        '''
    }

    // GROOVY-8169
    @Test
    void testForInLoopOnList2() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def loop = lookup('loop')[0]
                assert loop.variable.type == OBJECT_TYPE
                assert loop.variable.originType == OBJECT_TYPE
            })
            void test() {
                List strings = ['one', 'two']
                loop:
                for (Object s in strings) { }
            }
            test()
        '''
    }

    // GROOVY-8643
    @Test
    void testForInLoopOnArray() {
        assertScript '''
            String[] strings = null
            for (string in strings) {
                string.toUpperCase()
            }
        '''
    }

    @Test
    void testForInLoopOnArray2() {
        assertScript '''
            String[] strings = ['a','b','c']
            for (string in strings) {
                string.toUpperCase()
            }
        '''
    }

    // GROOVY-10579
    @Test
    void testForInLoopOnArray3() {
        assertScript '''
            int[] numbers = [1,2,3,4,5]
            int sum = 0
            for (i in numbers) {
                sum += i
            }
            assert sum == 15
        '''
    }

    // GROOVY-10476
    @Test
    void testForInLoopOnStream() {
        assertScript '''
            def list = []
            for (item in ['a','b','c'].stream()) {
                list.add(item.toUpperCase())
            }
            assert list == ['A','B','C']
        '''
    }

    // GROOVY-8882
    @Test
    void testForInLoopOnString() {
        assertScript '''
            for (s in 'abc') assert s instanceof String
            for (String s in 'abc') assert s instanceof String
        '''
        assertScript '''
            for (char c in 'abc') assert c !instanceof String
            for (Character c in 'abc') assert c instanceof Character
        '''
    }

    // GROOVY-8487, GROOVY-10712
    @Test
    void testForInLoopOnIterator() {
        assertScript '''
            def list = []
            for (item in ['a','b','c'].iterator()) {
                list.add(item.toUpperCase())
            }
            assert list == ['A','B','C']
        '''
    }

    // GROOVY-11335
    @Test
    void testForInLoopOnCollection() {
        assertScript '''
            def whatever(Collection<String> coll) {
                if (coll instanceof Serializable) {
                    for (item in coll) {
                        return item.toLowerCase()
                    }
                }
            }
            assert whatever(['Works']) == 'works'
        '''
    }

    // GROOVY-6123
    @Test
    void testForInLoopOnEnumeration() {
        assertScript '''
            Vector<String> v = new Vector<>()
            v.add('ooo')
            Enumeration<String> en = v.elements()
            for (e in en) {
                assert e.toUpperCase() == 'OOO'
            }
            v.add('groovy')
            en = v.elements()
            for (e in en) {
                assert e.toUpperCase() == 'OOO'
                break
            }

            en = v.elements()
            for (e in en) {
                assert e.toUpperCase() in ['OOO','GROOVY']
                if (e=='ooo') continue
            }

            en = null
            for (e in en) {
                e.toUpperCase()
            }
        '''
    }

    // GROOVY-11597
    @Test
    void testForInLoopOnAnEnumClass() {
        assertScript '''
            for (i, s in Thread.State) {
                assert i === s.ordinal()
            }
        '''
    }

    // GROOVY-11305
    @Test
    void testForInLoopOnNearlyIterable() {
        assertScript '''
            class C {
                Iterator<String> iterator() {
                    ['a','b','c'].iterator()
                }
            }
            def list = []
            def c = new C()
            for (item in c) {
                list.add(item.toUpperCase())
            }
            assert list == ['A','B','C']
        '''
    }

    // GROOVY-10651
    @Test
    void testForInLoopOnRawTypeIterable() {
        assertScript '''
            void test(groovy.transform.stc.TreeNode node) {
                for (child in node) {
                    test(child) // Cannot find matching method #test(java.lang.Object)
                }
            }
        '''
    }

    // GROOVY-10651
    @Test
    void testForInLoopOnUnboundedIterable() {
        assertScript '''
            void test(groovy.transform.stc.TreeNode<?> node) {
                for (child in node) {
                    test(child) // Cannot find matching method #test(java.lang.Object)
                }
            }
        '''
    }

    @Test
    void testShouldNotInferSoftReferenceAsElementType() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def loop = lookup('loop')[0]
                assert loop instanceof org.codehaus.groovy.ast.stmt.ForStatement
                def collectionType = loop.collectionExpression.getNodeMetaData(INFERRED_TYPE)
                assert collectionType == make(java.lang.reflect.Field).makeArray()
            })
            void test() {
                int i = 0
                loop:
                for (def field : String.class.declaredFields) {
                    i++
                }
                assert i > 0
            }
        '''
    }

    // GROOVY-5640
    @Test
    void testShouldInferNodeElementTypeForIterableOfNodes() {
        assertScript '''
            class Node {
            }
            interface Traverser {
                Iterable<Node> nodes()
            }
            class MyTraverser implements Traverser {
                Iterable<Node> nodes() {
                    []
                }
            }

            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def loop = lookup('loop')[0]
                assert loop instanceof org.codehaus.groovy.ast.stmt.ForStatement
                def collectionType = loop.collectionExpression.getNodeMetaData(INFERRED_TYPE)
                assert collectionType == make(Iterable)
                assert collectionType.isUsingGenerics()
                assert collectionType.genericsTypes.length == 1
                assert collectionType.genericsTypes[0].type.name == 'Node'
            })
            void test() {
                loop:
                for (def node : new MyTraverser().nodes()) {
                    println node.class.name
                }
            }
        '''
    }

    // GROOVY-5641
    @Test
    void testShouldInferLoopElementTypeWithUndeclaredType() {
        assertScript '''
            @ASTTest(phase=INSTRUCTION_SELECTION, value={
                def loop = lookup('loop')[0]
                assert loop instanceof org.codehaus.groovy.ast.stmt.ForStatement
                def collectionType = loop.collectionExpression.getNodeMetaData(INFERRED_TYPE)
                assert collectionType == make(IntRange)
            })
            void test() {
                int[] ints = new int[10]
                loop:
                for (i in 0..<10) {
                  assert ints[i-0] == 0
                }
            }
        '''
    }

    // GROOVY-12767
    @Test
    void testForAwaitLoopElementType() {
        assertScript '''
            import java.util.concurrent.Flow

            int fromList(List<Integer> source) {
                int sum = 0
                for await (Integer x in source) { sum += x }
                for await (x in source) { sum += x.intValue() }
                sum
            }
            int fromIterator(Iterator<Integer> source) {
                int sum = 0
                for await (x in source) { sum += x.intValue() }
                sum
            }
            int fromArray(Integer[] source) {
                int sum = 0
                for await (int x in source) { sum += x }
                for await (x in source) { sum += x.intValue() }
                sum
            }
            int fromPublisher(Flow.Publisher<Integer> source) {
                int sum = 0
                for await (Integer x in source) { sum += x }
                for await (x in source) { sum += x.intValue() }
                sum
            }
            <T extends Number> int fromBounded(Iterable<T> source) {
                int sum = 0
                for await (x in source) { sum += x.intValue() }
                sum
            }

            assert fromList([1, 2]) == 6
            assert fromIterator([1, 2].iterator()) == 3
            assert fromArray(new Integer[]{1, 2}) == 6
            assert fromBounded([1L, 2L]) == 3

            class Numbers implements Flow.Publisher<Integer> {
                List<Integer> items
                void subscribe(Flow.Subscriber<? super Integer> subscriber) {
                    Iterator<Integer> iterator = items.iterator()
                    subscriber.onSubscribe(new Flow.Subscription() {
                        boolean done
                        void request(long n) {
                            for (long i = 0; i < n && iterator.hasNext(); i++) subscriber.onNext(iterator.next())
                            if (!iterator.hasNext() && !done) { done = true; subscriber.onComplete() }
                        }
                        void cancel() { done = true }
                    })
                }
            }
            assert fromPublisher(new Numbers(items: [1, 2])) == 6
        '''
    }

    // GROOVY-12767
    @Test
    void testForAwaitLoopElementTypeMismatch() {
        shouldFailWithMessages '''
            void test(List<Integer> source) {
                for await (Date d in source) { }
            }
        ''',
        'Cannot loop with element of type java.util.Date with collection of type java.lang.Iterable<java.lang.Integer>'
    }

    // GROOVY-12767: the conversion accepts neither a primitive array nor a Stream
    @Test
    void testForAwaitLoopElementTypeOfUnsupportedSource() {
        shouldFailWithMessages '''
            void test(int[] source) {
                for await (x in source) { x.intValue() }
            }
        ''',
        'Cannot find matching method java.lang.Object#intValue()'
        shouldFailWithMessages '''
            import java.util.stream.Stream

            void test(Stream<Integer> source) {
                for await (x in source) { x.intValue() }
            }
        ''',
        'Cannot find matching method java.lang.Object#intValue()'
    }

    // GROOVY-12767
    @Test
    void testForAwaitLoopElementTypeUnknown() {
        assertScript '''
            def test(source) {
                def types = []
                for await (x in source) { types << x.class.simpleName }
                types
            }
            assert test([1, 'a']) == ['Integer', 'String']
        '''
        shouldFailWithMessages '''
            void test(source) {
                for await (x in source) { x.intValue() }
            }
        ''',
        'Cannot find matching method java.lang.Object#intValue()'
    }
}
