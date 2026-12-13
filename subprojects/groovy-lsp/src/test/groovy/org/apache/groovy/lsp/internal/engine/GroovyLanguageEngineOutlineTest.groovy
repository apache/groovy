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

final class GroovyLanguageEngineOutlineTest {

    private static final URI SHOP = URI.create('groovy-buffer:Shop.groovy')
    private static final int ALL = Integer.MAX_VALUE

    private static final String SHOP_SOURCE = '''\
        package demo

        import groovy.transform.CompileStatic
        import groovy.transform.EqualsAndHashCode
        import groovy.transform.ToString

        /** An order. */
        @ToString(includeNames = true)
        @EqualsAndHashCode
        @CompileStatic
        class Order {
            String name
            private int count = 0
            static final int MAX = 3

            Order(String name) { this.name = name }

            BigDecimal total() { 1.0 }
            String getName() { name }
            @Deprecated
            static Order of(String name, int count) { null }
            protected abstract static class Base { abstract void run() }

            static class Line { int qty }
            class Inner { def x }
            enum Kind { A, B }
        }
        '''.stripIndent()

    private GroovyLanguageEngine engine

    @BeforeEach
    void setUp() {
        engine = new GroovyLanguageEngine()
    }

    @AfterEach
    void tearDown() {
        engine?.close()
    }

    @Test
    void aClassListsItsMembersInSourceOrderWithNestedTypesBelowIt() {
        def outline = outline(SHOP, SHOP_SOURCE, ALL, false)
        assert outline.uri() == SHOP
        assert outline.packageName() == 'demo'
        assert !outline.truncated()
        assert outline.nodes()*.name() == ['Order']

        def order = outline.nodes()[0]
        assert order.kind() == 'class'
        assert order.symbol() == 'demo.Order'
        assert order.annotations() == ['ToString', 'EqualsAndHashCode', 'CompileStatic']
        assert order.modifiers() == []
        assert !order.generated() && order.generatedBy() == null
        // the range starts at the first annotation, and the selection is the name
        assert text(SHOP_SOURCE, order.range()).startsWith('@ToString(includeNames = true)')
        assert text(SHOP_SOURCE, order.range()).endsWith('}')
        assert text(SHOP_SOURCE, order.selection()) == 'Order'
        assert order.selection().startLine() == SHOP_SOURCE.readLines().findIndexOf { it.startsWith('class Order') }

        assert order.children().collect { [it.name(), it.kind()] } == [
                ['name', 'property'], ['count', 'field'], ['MAX', 'property'], ['Order', 'constructor'],
                ['total', 'method'], ['getName', 'method'], ['of', 'method'], ['Base', 'class'], ['Line', 'class'],
                ['Inner', 'class'], ['Kind', 'enum']]
        def byName = order.children().collectEntries { [(it.kind() + ' ' + it.name()): it] }

        def name = byName['property name']
        assert name.detail() == 'String'
        assert name.symbol() == 'demo.Order#name'
        assert text(SHOP_SOURCE, name.range()) == 'String name'
        assert text(SHOP_SOURCE, name.selection()) == 'name'

        def count = byName['field count']
        assert count.detail() == 'int'
        assert count.modifiers() == ['private']
        assert byName['property MAX'].modifiers() == ['static', 'final']

        def constructor = byName['constructor Order']
        assert constructor.detail() == 'Order(String name)'
        assert constructor.symbol() == 'demo.Order#Order(String)'
        assert text(SHOP_SOURCE, constructor.selection()) == 'Order'
        assert constructor.selection().startLine() == constructor.range().startLine()

        def total = byName['method total']
        assert total.detail() == 'BigDecimal total()'
        assert total.symbol() == 'demo.Order#total()'
        assert text(SHOP_SOURCE, total.range()) == 'BigDecimal total() { 1.0 }'
        assert text(SHOP_SOURCE, total.selection()) == 'total'

        def of = byName['method of']
        assert of.detail() == 'Order of(String name, int count)'
        assert of.modifiers() == ['static']
        assert of.annotations() == ['Deprecated']
        assert text(SHOP_SOURCE, of.range()).startsWith('@Deprecated')

        def base = byName['class Base']
        assert base.modifiers() == ['protected', 'static', 'abstract']
        assert base.children()*.modifiers() == [['abstract']]

        def line = byName['class Line']
        assert line.symbol() == 'demo.Order$Line'
        assert line.modifiers() == ['static']
        assert text(SHOP_SOURCE, line.selection()) == 'Line'
        assert line.children().collect { [it.name(), it.kind(), it.detail(), it.symbol()] } ==
                [['qty', 'property', 'int', 'demo.Order$Line#qty']]
        assert byName['class Inner'].children()*.name() == ['x']

        def kind = byName['enum Kind']
        assert kind.modifiers() == []
        assert kind.children().collect { [it.name(), it.kind(), it.detail(), it.modifiers()] } ==
                [['A', 'field', 'Order.Kind', []], ['B', 'field', 'Order.Kind', []]]
    }

    @Test
    void everySymbolNamesItsOwnDeclaration() {
        def outline = outline(SHOP, SHOP_SOURCE, ALL, false)
        def nodes = flatten(outline.nodes())
        assert nodes.size() == 17
        for (node in nodes) {
            def found = engine.locate(node.symbol())
            assert found*.label() == [node.symbol()]
            // the site of the name is the selection
            def site = found[0].site()
            assert [site.startLine(), site.startCharacter(), site.endLine(), site.endCharacter()] ==
                    [node.selection().startLine(), node.selection().startCharacter(),
                     node.selection().endLine(), node.selection().endCharacter()]
        }
    }

    @Test
    void membersAddedByATransformAreMarkedAndCanBeHidden() {
        def shown = outline(SHOP, SHOP_SOURCE, ALL, true).nodes()[0]
        def generated = shown.children().findAll { it.generated() }
        assert generated.collect { [it.name(), it.detail(), it.generatedBy()] } == [
                ['toString', 'String toString()', 'ToString'],
                ['hashCode', 'int hashCode()', 'EqualsAndHashCode'],
                ['equals', 'boolean equals(Object other)', 'EqualsAndHashCode'],
                ['canEqual', 'boolean canEqual(Object other)', 'EqualsAndHashCode']]
        // a generated member is at the annotation that made it, and has no name to select
        assert text(SHOP_SOURCE, generated[0].range()) == '@ToString(includeNames = true)'
        assert generated[1..3].every { text(SHOP_SOURCE, it.range()) == '@EqualsAndHashCode' }
        assert generated.every { it.selection() == null && it.symbol() == null }
        // they follow the written members, which are the same with and without them
        def written = shown.children().findAll { !it.generated() }
        assert shown.children().takeWhile { !it.generated() } == written
        def hidden = outline(SHOP, SHOP_SOURCE, ALL, false).nodes()[0]
        assert hidden.children()*.name() == written*.name()
        // the accessors of a property are not listed, and neither is a default constructor
        assert !flatten([shown])*.name().any { it in ['setName', 'getQty', 'setQty', 'values', 'valueOf'] }
        assert flatten([shown]).findAll { it.kind() == 'constructor' }*.detail() == ['Order(String name)']
    }

    @Test
    void anAliasIsNamedAsWrittenAndConstructorsAreAttributed() {
        def source = '''\
            import groovy.transform.*

            @Canonical @Sortable
            class Point { int x; int y }

            @MapConstructor
            @TupleConstructor
            class Pair { String left; String right }
            '''.stripIndent()
        def nodes = outline(SHOP, source, ALL, true).nodes()
        def point = nodes[0]
        assert point.annotations() == ['Canonical', 'Sortable']
        def made = point.children().findAll { it.generated() }.collectEntries { [(it.detail()): it] }
        // one constructor for each number of arguments a caller can leave off
        def constructors = point.children().findAll { it.kind() == 'constructor' }
        assert constructors*.detail() == ['Point()', 'Point(int x)', 'Point(int x, int y)']
        assert constructors.every { it.generated() && it.generatedBy() == 'Canonical' }
        assert text(source, made['Point(int x, int y)'].range()) == '@Canonical'
        assert made['String toString()'].generatedBy() == 'Canonical'
        assert made['boolean equals(Object other)'].generatedBy() == 'Canonical'
        assert made['int compareTo(Point other)'].generatedBy() == 'Sortable'
        assert text(source, made['int compareTo(Point other)'].range()) == '@Sortable'
        // the snapshot stops before @Sortable adds its comparators, and its stubber does not announce them
        assert !made.values().any { it.name().startsWith('comparatorBy') }

        def pair = nodes[1]
        constructors = pair.children().findAll { it.kind() == 'constructor' }
        assert constructors.every { it.generated() }
        assert constructors.collect { [it.detail(), it.generatedBy()] } == [
                ['Pair(Map args)', 'MapConstructor'], ['Pair()', 'TupleConstructor'],
                ['Pair(String left)', 'TupleConstructor'], ['Pair(String left, String right)', 'TupleConstructor']]
    }

    @Test
    void aMemberIsAttributedToTheAnnotationThatProducedIt() {
        def source = '''\
            import groovy.beans.Bindable
            import groovy.transform.*

            class Holder implements Serializable {
                @Delegate List<String> items = []
                @Delegate(interfaces = false) Map<String, Integer> counts = [:]
                @IndexedProperty List<String> tags
                @Bindable String label
            }

            class Base { Base(String name) { } }

            @InheritConstructors
            class Derived extends Base { }

            @AutoImplement
            class Auto implements Runnable { }
            '''.stripIndent()
        def nodes = outline(SHOP, source, ALL, true).nodes()
        def holder = nodes[0]
        // the interface @Delegate makes the class implement is not one the source writes
        assert holder.detail() == 'implements Serializable'
        def made = holder.children().findAll { it.generated() }
        assert made.every { it.generatedBy() != null }
        def by = made.groupBy { it.generatedBy() }.collectEntries { [(it.key): it.value] }
        assert by.keySet() == ['Delegate', 'IndexedProperty', 'Bindable'] as Set
        // each of two @Delegate fields has its own members
        def delegated = by['Delegate'].groupBy { text(source, it.range()) }
        assert delegated.keySet() == ['@Delegate', '@Delegate(interfaces = false)'] as Set
        assert delegated['@Delegate']*.name().containsAll(['add', 'isEmpty', 'iterator'])
        assert delegated['@Delegate(interfaces = false)']*.name().containsAll(['put', 'containsKey', 'keySet'])
        assert by['IndexedProperty']*.detail() == ['String getTags(int index)', 'void setTags(int index, String value)']
        assert by['IndexedProperty'].every { text(source, it.range()) == '@IndexedProperty' }
        assert by['Bindable']*.name().unique() == ['addPropertyChangeListener', 'removePropertyChangeListener',
                                                   'firePropertyChange', 'getPropertyChangeListeners']

        assert nodes[2].children().collect { [it.detail(), it.generatedBy()] } ==
                [['Derived(String name)', 'InheritConstructors']]
        assert nodes[3].children().collect { [it.detail(), it.generatedBy()] } == [['void run()', 'AutoImplement']]
    }

    @Test
    void membersAreListedForAClassThatNeedsAnotherBuffer() {
        engine.openBuffer(URI.create('groovy-buffer:Money.groovy'), 'groovy', 'class Money { BigDecimal amount }\n')
        def source = '''\
            @groovy.transform.Canonical
            class Invoice { Money total }
            '''.stripIndent()
        def invoice = outline(SHOP, source, ALL, true).nodes()[0]
        assert engine.diagnostics(SHOP) == []
        def made = invoice.children().findAll { it.generated() }
        assert made*.detail().containsAll(['Invoice(Money total)', 'String toString()', 'int hashCode()'])
        assert made.every { it.generatedBy() == 'Canonical' }
    }

    @Test
    void traitsInterfacesEnumsAndRecordsHaveTheirOwnKinds() {
        def source = '''\
            package demo

            trait Named {
                String label
                abstract String id()
                String hello() { 'hi' }
            }

            interface Shape extends Serializable {
                double area()
                default int sides() { 0 }
            }

            enum Color implements Shape {
                RED, GREEN { double area() { 2 } }

                final int weight = 1
                double area() { 0 }
            }

            record Point(int x, int y) implements Shape {
                static final Point ORIGIN = new Point(0, 0)
                double area() { 0 }
            }

            @interface Marker { String value() }

            class Square extends Number implements Shape, Named {
                double area() { 1 }
            }
            '''.stripIndent()
        def nodes = outline(SHOP, source, ALL, false).nodes()
        assert nodes.collect { [it.name(), it.kind(), it.detail()] } == [
                ['Named', 'trait', null], ['Shape', 'interface', 'extends Serializable'],
                ['Color', 'enum', 'implements Shape'], ['Point', 'record', 'implements Shape'],
                ['Marker', 'interface', '@interface'], ['Square', 'class', 'extends Number implements Shape, Named']]
        assert nodes.every { it.modifiers() == [] }

        def named = nodes[0]
        assert named.children().collect { [it.name(), it.kind(), it.modifiers()] } ==
                [['id', 'method', ['abstract']], ['hello', 'method', []]]
        assert named.children()*.symbol() == ['demo.Named#id()', 'demo.Named#hello()']
        // the compiler replaces a trait property with accessors, which is all that is left to list
        def withGenerated = outline(SHOP, source, ALL, true).nodes()[0]
        assert withGenerated.children().findAll { it.generated() }*.detail() ==
                ['String getLabel()', 'void setLabel(String label)']

        assert nodes[1].children().collect { [it.name(), it.modifiers()] } == [['area', []], ['sides', []]]

        def color = nodes[2]
        assert color.children().collect { [it.name(), it.kind()] } ==
                [['RED', 'field'], ['GREEN', 'field'], ['weight', 'property'], ['area', 'method']]
        assert color.children()[0].symbol() == 'demo.Color#RED'
        // what the compiler adds to every enum is not listed, even with generated members
        def fullColor = outline(SHOP, source, ALL, true).nodes()[2]
        assert fullColor.children()*.name() == color.children()*.name()

        def point = nodes[3]
        assert point.children().collect { [it.name(), it.kind(), it.detail(), it.modifiers()] } == [
                ['x', 'recordComponent', 'int', []], ['y', 'recordComponent', 'int', []],
                ['ORIGIN', 'property', 'Point', ['static', 'final']], ['area', 'method', 'double area()', []]]
        assert text(source, point.children()[0].selection()) == 'x'
        assert point.children()[0].symbol() == 'demo.Point#x'
        def fullPoint = outline(SHOP, source, ALL, true).nodes()[3]
        def added = fullPoint.children().findAll { it.generated() }
        assert added*.name().containsAll(['toString', 'equals', 'hashCode', 'Point'])
        // no annotation written in the source produced them, so they have no range
        assert added.every { it.range() == null && it.selection() == null }
        // the constructors are placeholders, which name the annotation that 'record' stands for
        assert added.findAll { it.kind() == 'constructor' }.collect { [it.detail(), it.generatedBy()] } ==
                [['Point(int x, int y)', 'TupleConstructor'], ['Point(Map namedArgs)', 'TupleConstructor']]
        // the record transform has run by semantic analysis, and its members are not placeholders
        assert added.findAll { it.kind() != 'constructor' }.every { it.generatedBy() == null }
    }

    @Test
    void aScriptIsNamedAfterItsFileAndListsItsVariablesAndMethods() {
        def source = '''\
            import groovy.transform.Field

            @Field int counter = 0
            def x = 1
            String greeting = 'hi'
            y = 2
            def (first, second) = [1, 2]
            if (x) { def nested = 1 }

            def helper(int a) { a }

            class Tool { void use() {} }
            println greeting
            '''.stripIndent()
        def nodes = outline(SHOP, source, ALL, true).nodes()
        assert nodes.collect { [it.name(), it.kind()] } == [['Shop.groovy', 'script'], ['Tool', 'class']]
        def script = nodes[0]
        assert script.symbol() == null && script.selection() == null
        assert script.children().collect { [it.name(), it.kind(), it.detail()] } == [
                // the compiler declares the field of a primitive @Field variable with the wrapper type
                ['counter', 'field', 'Integer'], ['x', 'variable', 'def'], ['greeting', 'variable', 'String'],
                ['first', 'variable', 'def'], ['second', 'variable', 'def'], ['helper', 'method', 'Object helper(int a)']]
        def greeting = script.children()[2]
        assert text(source, greeting.range()) == "String greeting = 'hi'"
        assert text(source, greeting.selection()) == 'greeting'
        // a local variable has no name the lookup accepts
        assert greeting.symbol() == null
        def helper = script.children()[5]
        assert engine.locate(helper.symbol())*.label() == [helper.symbol()]
        assert text(source, helper.selection()) == 'helper'
        assert nodes[1].children()*.symbol() == ['Tool#use()']

        def file = URI.create('file:///work/demo/build.groovy')
        assert outline(file, 'def a = 1\n', ALL, true).nodes().collect { [it.name(), it.kind()] } == [['build.groovy', 'script']]
    }

    @Test
    void depthAndTheNodeCapBoundTheTree() {
        def typesOnly = outline(SHOP, SHOP_SOURCE, 1, true)
        assert typesOnly.nodes()*.name() == ['Order']
        assert typesOnly.nodes()[0].children() == []
        // a depth is a request, not a loss
        assert !typesOnly.truncated()

        def members = outline(SHOP, SHOP_SOURCE, 2, false).nodes()[0]
        assert members.children()*.name().containsAll(['total', 'Line', 'Kind'])
        assert members.children().every { it.children() == [] }

        def large = (1..300).collect { "class C$it { int a$it; void m$it() {} }" }.join('\n')
        def capped = engine.outline(engine.openBuffer(SHOP, 'groovy', large), ALL, true, 100)
        assert capped.truncated()
        assert flatten(capped.nodes()).size() == 100
        // nodes are kept in document order, parents first
        assert capped.nodes()*.name() == (1..34).collect { "C$it" }
        assert capped.nodes()[32].children()*.name() == ['a33', 'm33']
        assert capped.nodes()[33].children() == []
        def whole = engine.outline(SHOP, ALL, true, 900)
        assert !whole.truncated()
        assert flatten(whole.nodes()).size() == 900
    }

    @Test
    void aBufferWithErrorsListsWhatTheCompilerKept() {
        def unresolved = '''\
            @groovy.transform.ToString
            class Broken {
                Missing field
                void run() {}
            }
            '''.stripIndent()
        def kept = outline(SHOP, unresolved, ALL, true)
        assert engine.diagnostics(SHOP).size() == 1
        assert kept.nodes()*.name() == ['Broken']
        // the transform itself did not run, and the member its stubber announced is still listed
        assert kept.nodes()[0].children().collect { [it.name(), it.detail(), it.generatedBy()] } ==
                [['field', 'Missing', null], ['run', 'void run()', null], ['toString', 'String toString()', 'ToString']]

        def unparsed = outline(SHOP, 'class A { def a = }', ALL, true)
        assert unparsed.nodes() == []
        assert !unparsed.truncated()
        assert engine.diagnostics(SHOP).size() >= 1
    }

    @Test
    void namesTheLookupCannotParseHaveNoSymbol() {
        def source = '''\
            class Spec {
                def "adds two numbers"() {}
                void plain(String a) {}
                void plain(java.sql.Date a) {}
                void plain(java.util.Date a) {}
            }
            '''.stripIndent()
        def spec = outline(SHOP, source, ALL, false).nodes()[0]
        assert spec.children()[0].name() == 'adds two numbers'
        assert spec.children()[0].symbol() == null
        // overloads whose parameter types share a simple name keep the packages
        assert spec.children()*.symbol() == [null, 'Spec#plain(String)', 'Spec#plain(java.sql.Date)',
                                             'Spec#plain(java.util.Date)']
        for (node in spec.children().tail()) {
            def found = engine.locate(node.symbol())
            assert found.size() == 1
            assert found[0].site().startLine() == node.selection().startLine()
        }
    }

    @Test
    void anUnopenedBufferIsRejected() {
        try {
            engine.outline(URI.create('groovy-buffer:none'), ALL, true, 10)
            assert false
        } catch (IllegalStateException expected) {
            assert expected.message.startsWith('not compiled')
        }
    }

    private GroovyLanguageEngine.Outline outline(URI uri, String source, int maxDepth, boolean includeGenerated) {
        engine.outline(engine.openBuffer(uri, 'groovy', source), maxDepth, includeGenerated, 1000)
    }

    private static List<GroovyLanguageEngine.OutlineNode> flatten(List<GroovyLanguageEngine.OutlineNode> nodes) {
        nodes.collectMany { [it] + flatten(it.children()) }
    }

    private static String text(String source, GroovyLanguageEngine.Span span) {
        int[] offsets = GroovyLanguageEngine.spanOf(source, span.startLine(), span.startCharacter(),
                span.endLine(), span.endCharacter())
        source.substring(offsets[0], offsets[1])
    }
}
