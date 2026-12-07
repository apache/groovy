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
package org.apache.groovy.lsp.internal.engine

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

final class GroovyLanguageEngineSymbolTest {

    private static final URI ORDER = URI.create('groovy-buffer:order')
    private static final URI TOOL = URI.create('groovy-buffer:tool')

    /** The system property the static initializer of {@code InitializationProbe} sets. */
    private static final String PROBE_MARK = 'groovy.lsp.test.InitializationProbe.initialized'

    private static final String ORDER_SOURCE = '''\
        package demo

        /** An order. */
        class Order {
            BigDecimal total
            private int count

            Order(String name) {}
            Order(String name, int count) {}

            /** Builds one. */
            static Order of(String name, Item[] items) { null }
            static Order of(String name) { null }
            def <T> T pick(List<T> all, T... rest) { null }

            static class Line { int qty }
        }

        class Item {}
        '''.stripIndent()

    private static final String TOOL_SOURCE = '''\
        def helper(int x) { x }
        helper(2)
        '''.stripIndent()

    private GroovyLanguageEngine engine

    @BeforeEach
    void setUp() {
        engine = new GroovyLanguageEngine()
        engine.openBuffer(ORDER, 'groovy', ORDER_SOURCE)
        engine.openBuffer(TOOL, 'groovy', TOOL_SOURCE)
    }

    @AfterEach
    void tearDown() {
        engine?.close()
    }

    @Test
    void aTypeIsFoundByQualifiedOrSimpleName() {
        for (name in ['demo.Order', 'Order', ' Order ']) {
            def found = engine.locate(name)
            assert found*.label == ['demo.Order']
            assert !found[0].classpath
            assertNamed(found[0].site, ORDER, ORDER_SOURCE, 'class Order', 'Order')
        }
        assert engine.describeSymbol('demo.Order').contains('class demo.Order')
        assert engine.describeSymbol('demo.Order').contains('An order.')
    }

    @Test
    void aNestedTypeIsWrittenWithADotOrADollar() {
        for (name in ['demo.Order.Line', 'demo.Order$Line', 'Order.Line', 'Order$Line']) {
            def found = engine.locate(name)
            assert found*.label == ['demo.Order$Line']
            assertNamed(found[0].site, ORDER, ORDER_SOURCE, 'class Line', 'Line')
        }
        // a nested class is not found without its outer class
        assert rejected { engine.locate('Line') } == 'symbol not found'
    }

    @Test
    void aMethodNameAloneMatchesEveryOverload() {
        def found = engine.locate('demo.Order#of')
        assert found*.label == ['demo.Order#of(String, Item[])', 'demo.Order#of(String)']
        assertNamed(found[0].site, ORDER, ORDER_SOURCE, 'of(String name, Item[] items)', 'of')
        assertNamed(found[1].site, ORDER, ORDER_SOURCE, 'of(String name) {', 'of')
        def described = engine.describeSymbol('Order#of')
        assert described.contains('Order Order.of(String name, Item[] items)')
        assert described.contains('Order Order.of(String name)')
        assert described.contains('Builds one.')
        assert described.contains('\n\n---\n\n')
    }

    @Test
    void aParameterListSelectsOneOverload() {
        for (name in ['Order#of(String,Item[])', 'Order#of( java.lang.String , demo.Item... )', 'Order#of(String, Item [])']) {
            assert engine.locate(name)*.label == ['demo.Order#of(String, Item[])']
        }
        assert engine.locate('Order#of(String)')*.label == ['demo.Order#of(String)']
        assert rejected { engine.locate('Order#of()') } == 'symbol not found'
        assert rejected { engine.locate('Order#of(int)') } == 'symbol not found'
        // parameter types are erased, and a type variable may keep its name
        for (name in ['Order#pick(List,Object[])', 'Order#pick(java.util.List, Object...)', 'Order#pick(List, T...)']) {
            assert engine.locate(name)*.label == ['demo.Order#pick(List, Object[])']
        }
        // a label is itself a name
        assert engine.locate('demo.Order#pick(List, Object[])').size() == 1
    }

    @Test
    void aFieldOrPropertyIsAMember() {
        def property = engine.locate('Order#total')
        assert property*.label == ['demo.Order#total']
        assertNamed(property[0].site, ORDER, ORDER_SOURCE, 'total', 'total')
        assert engine.describeSymbol('Order#total').contains('BigDecimal total')
        def field = engine.locate('Order#count')
        assert field*.label == ['demo.Order#count']
        assertNamed(field[0].site, ORDER, ORDER_SOURCE, 'count\n', 'count')
        assert engine.signaturesOf('Order#total').signatures.isEmpty()
        // a parameter list asks for a method
        assert rejected { engine.locate('Order#total()') } == 'symbol not found'
    }

    @Test
    void theSimpleNameOfTheTypeNamesItsConstructors() {
        def all = engine.locate('demo.Order#Order')
        assert all*.label == ['demo.Order#Order(String)', 'demo.Order#Order(String, int)']
        assertNamed(all[0].site, ORDER, ORDER_SOURCE, 'Order(String name) {}', 'Order')
        def one = engine.locate('Order#Order(String,int)')
        assert one*.label == ['demo.Order#Order(String, int)']
        assertNamed(one[0].site, ORDER, ORDER_SOURCE, 'Order(String name, int count)', 'Order')
        assert engine.signaturesOf('Order#Order').signatures*.label == ['Order(String name)', 'Order(String name, int count)']
        // a type lists its constructors
        assert engine.signaturesOf('Order').signatures*.label == ['Order(String name)', 'Order(String name, int count)']
    }

    @Test
    void aScriptClassIsNamedAfterTheScript() {
        def method = engine.locate('tool#helper')
        assert method*.label == ['tool#helper(int)']
        assertNamed(method[0].site, TOOL, TOOL_SOURCE, 'helper(int x)', 'helper')
        assert engine.describeSymbol('tool#helper').contains('helper(int x)')
        // the source does not write the class of a script
        def script = engine.locate('tool')
        assert script*.label == ['tool']
        assert script[0].site == null && !script[0].classpath
    }

    @Test
    void aSiteIsWhereThePositionQueriesAnswer() {
        def site = engine.locate('Order#of(String)')[0].site
        def references = engine.references(site.uri, site.startLine, site.startCharacter, 10)
        assert references.total >= 1
        def rename = engine.rename(site.uri, site.startLine, site.startCharacter, 'from')
        assert rename.changes.any { it.newText == 'from' && it.startLine == site.startLine }
    }

    @Test
    void aBufferTypeIsFoundBeforeTheClasspath() {
        engine.openBuffer(URI.create('groovy-buffer:list'), 'groovy', 'class List {}\n')
        def found = engine.locate('List')
        assert found*.label == ['List']
        assert !found[0].classpath
        assert engine.locate('java.util.List')[0].classpath
    }

    @Test
    void aMemberThatIsOnlyInheritedIsAClasspathDeclaration() {
        def found = engine.locate('Order#hashCode')
        assert found*.label == ['java.lang.Object#hashCode()']
        assert found[0].classpath && found[0].site == null
    }

    @Test
    void noMatchAndMalformedNamesAreRejectedWithoutTheName() {
        for (name in ['Nope', 'nope.Order', 'Order#nope', 'java.util.Nope', 'java.util']) {
            assert rejected { engine.locate(name) } == 'symbol not found'
            assert rejected { engine.describeSymbol(name) } == 'symbol not found'
            assert rejected { engine.signaturesOf(name) } == 'symbol not found'
        }
        for (name in [null, '', ' ', 'bad name', 'a..b', '.Order', 'Order.', 'Order#', '#of', 'Order#of(', 'Order#of)',
                      'Order#of(String', 'Order#of(String,)', 'Order#of(List<String>)', 'Order#of(String)x', 'Order#a#b',
                      'Order#o$f', '1Order', 'Order#of(String[)', 'Or\u0000der', 'Order;drop', '../Order',
                      'O' * (GroovyLanguageEngine.MAX_SYMBOL_LENGTH + 1)]) {
            assert rejected { engine.locate(name) } == 'malformed symbol'
            assert rejected { engine.describeSymbol(name) } == 'malformed symbol'
            assert rejected { engine.signaturesOf(name) } == 'malformed symbol'
        }
        assert rejected { engine.locate('O' * GroovyLanguageEngine.MAX_SYMBOL_LENGTH) } == 'symbol not found'
    }

    @Test
    void aClasspathClassIsDescribedFromItsNode() {
        def qualified = engine.locate('java.util.List')
        assert qualified*.label == ['java.util.List']
        assert qualified[0].classpath && qualified[0].site == null
        assert engine.describeSymbol('java.util.List').contains('interface java.util.List')
        // a simple name goes through the default imports
        assert engine.describeSymbol('List').contains('interface java.util.List')
        assert engine.describeSymbol('BigDecimal').contains('class java.math.BigDecimal')
        assert engine.locate('Map.Entry')*.label == ['java.util.Map$Entry']
        assert engine.locate('java.util.Map$Entry')*.label == ['java.util.Map$Entry']
    }

    @Test
    void aClasspathMethodIsDescribedWithItsParameterNames() {
        def found = engine.locate('java.lang.String#substring')
        assert found*.label == ['java.lang.String#substring(int)', 'java.lang.String#substring(int, int)']
        assert found.every { it.classpath && it.site == null }
        def described = engine.describeSymbol('String#substring(int,int)')
        assert described.contains('String String.substring(int beginIndex, int endIndex)')
        assert !described.contains('---')
        assert engine.signaturesOf('java.lang.String#substring').signatures*.label ==
                ['substring(int beginIndex)', 'substring(int beginIndex, int endIndex)']
        assert engine.signaturesOf('java.lang.String#substring').signatures[1].parameters == ['int beginIndex', 'int endIndex']
        // an inherited method is a member of the subtype
        assert engine.locate('java.util.ArrayList#stream')*.label == ['java.util.Collection#stream()']
        assert engine.signaturesOf('java.util.ArrayList#ArrayList').signatures*.label.contains('ArrayList(int initialCapacity)')
    }

    @Test
    void anExtensionMethodIsAMemberOfAClasspathType() {
        def found = engine.locate('java.util.List#collectEntries')
        assert found.size() > 1
        assert found.every { it.classpath && it.site == null && it.label.startsWith('java.lang.Iterable#collectEntries(') }
        assert engine.describeSymbol('java.util.List#collectEntries(Closure)').contains('Map Iterable.collectEntries(Closure transform)')
        assert engine.signaturesOf('java.util.List#collectEntries').signatures*.label.contains('collectEntries(Closure transform)')
        // extension methods are listed with the methods the class declares
        assert engine.locate('Thread#start')*.label.containsAll(['java.lang.Thread#start()', 'java.lang.Thread#start(Closure)'])
        // a JDK category that the runtime serves through generated proxies
        assert engine.describeSymbol('String#center(Number)').contains('String CharSequence.center(Number numberOfChars)')
    }

    @Test
    void aClassNamedBySymbolIsNotInitialized() {
        String probe = 'org.apache.groovy.lsp.internal.engine.InitializationProbe'
        assert System.getProperty(PROBE_MARK) == null
        assert engine.describeSymbol(probe).contains("class $probe")
        assert engine.signaturesOf(probe).signatures*.label == ['InitializationProbe(String name)']
        assert engine.describeSymbol("$probe#greet").contains('String InitializationProbe.greet(String greeting)')
        assert engine.signaturesOf("$probe#greet(String)").signatures*.label == ['greet(String greeting)']
        assert engine.describeSymbol("$probe#WITNESS").contains('WITNESS')
        // an extension method makes the lookup ask what the class extends
        assert engine.locate("$probe#dump")*.label == ['java.lang.Object#dump()']
        assert engine.locate("$probe#InitializationProbe").size() == 1
        assert System.getProperty(PROBE_MARK) == null

        // the mark is real: using the class sets it
        assert getClass().classLoader.loadClass(probe).getField('WITNESS').get(null) != null
        assert System.getProperty(PROBE_MARK) == 'true'
    }

    @Test
    void anInheritedMethodIsDeclaredInItsSuperclassDocument() {
        def baseUri = URI.create('groovy-buffer:base')
        def base = '''\
            package demo
            class Base {
                void shared() {}
                private void hidden() {}
            }
            '''.stripIndent()
        def childUri = URI.create('groovy-buffer:child')
        def child = '''\
            package demo
            class Child extends Base {}
            '''.stripIndent()
        engine.openBuffer(baseUri, 'groovy', base)
        engine.openBuffer(childUri, 'groovy', child)
        def found = engine.locate('demo.Child#shared')
        assert found*.label == ['demo.Base#shared()']
        assertNamed(found[0].site, baseUri, base, 'void shared()', 'shared')
        // a private method of a superclass is not a member of the subclass
        assert rejected { engine.locate('demo.Child#hidden') } == 'symbol not found'
    }

    @Test
    void candidatesWithTheSameSimpleParameterTypesAreQualified() {
        engine.openBuffer(URI.create('groovy-buffer:dates'), 'groovy', '''\
            package demo
            class UsesDates {
                void convert(java.util.Date d) {}
                void convert(java.sql.Date d) {}
                void convert(String s) {}
            }
            '''.stripIndent())
        def labels = engine.locate('UsesDates#convert')*.label
        assert labels == ['demo.UsesDates#convert(java.util.Date)', 'demo.UsesDates#convert(java.sql.Date)',
                          'demo.UsesDates#convert(String)']
        // each candidate names one declaration
        assert engine.locate(labels[0]).size() == 1
        assert engine.locate(labels[1]).size() == 1
        assert engine.locate(labels[0])[0].site != engine.locate(labels[1])[0].site
    }

    @Test
    void anArrayParameterIsShownAsWritten() {
        def labels = engine.signaturesOf('java.lang.String#getChars(int,int,char[],int)').signatures*.label
        assert labels == ['getChars(int srcBegin, int srcEnd, char[] dst, int dstBegin)']
        assert engine.signaturesOf('Order#of(String,Item[])').signatures*.label == ['of(String name, Item[] items)']
        assert engine.signaturesOf('java.lang.String#join(CharSequence,CharSequence[])').signatures*.label ==
                ['join(CharSequence delimiter, CharSequence[] elements)']
    }

    @Test
    void aConstructorIsMarked() {
        assert engine.locate('Order#Order')*.constructor == [true, true]
        assert !engine.locate('Order#of(String)')[0].constructor
        assert !engine.locate('Order')[0].constructor
    }

    private static void assertNamed(GroovyLanguageEngine.Site site, URI uri, String source, String anchor, String name) {
        assert site != null && site.uri == uri
        int offset = source.indexOf(anchor) + anchor.indexOf(name)
        def start = GroovyLanguageEngine.positionOf(source, offset)
        assert [site.startLine, site.startCharacter] == [start[0], start[1]]
        assert [site.endLine, site.endCharacter] == [start[0], start[1] + name.length()]
    }

    private static String rejected(Closure<?> query) {
        try {
            query()
        } catch (IllegalArgumentException expected) {
            return expected.message
        }
        return null
    }
}
