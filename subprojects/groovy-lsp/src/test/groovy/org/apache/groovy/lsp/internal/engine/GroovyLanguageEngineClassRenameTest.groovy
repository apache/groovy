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
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import javax.tools.ToolProvider
import java.nio.file.Files
import java.nio.file.Path

/**
 * References and rename of a class find every place an open buffer writes
 * its name, so the renamed source still compiles.
 */
final class GroovyLanguageEngineClassRenameTest {

    private static final URI MODEL = URI.create('groovy-buffer:Order.groovy')
    private static final URI USE = URI.create('groovy-buffer:Shop.groovy')

    private static final String MODEL_SOURCE = '''\
        package demo

        import java.lang.annotation.*

        @Retention(RetentionPolicy.RUNTIME) @interface Mark { Class value() }

        @Mark(Order) class Order implements Comparable<Order> {
            Order next
            Order[] many
            List<Order> list = []
            Order() { }
            @Deprecated Order(Order other) throws OrderException { next = other }
            static Order of(Order o) { new Order(o) }
            int compareTo(Order o) { 0 }
            static class Line { Order owner }
        }

        class OrderException extends Exception { }
        '''.stripIndent()

    private static final String USE_SOURCE = '''\
        package demo

        import static demo.Order.of
        import demo.Order as Alias

        class Shop<T extends Order> extends Order {
            Shop() { super() }
            def <U extends Order> U pick(List<? super Order> xs, Object x) throws OrderException {
                Order a = (Order) x
                def b = x as Order
                if (x instanceof Order) { }
                try { } catch (OrderException e) { }
                for (Order o : xs) { }
                Order.of(null)
                def c = Order
                def d = demo.Order.of(null)
                Map<String, List<Order>> m = [:]
                Closure<Order> cl = { Order p -> p }
                def arr = new Order[3]
                def ref = Order::new
                def lit = Order.class
                def anon = new Order() { }
                def gen = Collections.<Order>emptyList()
                Order.Line line = new Order.Line()
                @Mark(Order) def g = 1
                Alias z = null
                def s = 'Order'
                null
            }
        }
        '''.stripIndent()

    @TempDir
    Path folder

    private GroovyLanguageEngine engine

    @AfterEach
    void tearDown() {
        engine?.close()
    }

    @Test
    void referencesOfAClassListEveryWrittenName() {
        open()
        int written = words(MODEL_SOURCE) + words(USE_SOURCE) - 1 // the string 'Order'
        for (caret in [at(MODEL, MODEL_SOURCE, 'class Order', 6), at(USE, USE_SOURCE, '(Order)', 1),
                       at(USE, USE_SOURCE, 'Order.Line line', 0), at(MODEL, MODEL_SOURCE, 'new Order(o)', 4)]) {
            def refs = engine.references(caret.uri, caret.line, caret.character, 200)
            assert refs.total() == written, "from $caret"
            assert refs.locations().every { it.endCharacter() - it.startCharacter() == 'Order'.length() }
        }
        // a nested class is found through its qualifier
        def line = engine.references(USE, 23, USE_SOURCE.readLines()[23].indexOf('Line'), 200)
        assert line.total() == 3
    }

    @Test
    void renameOfAClassCompilesFromEveryPlaceItsNameIsWritten() {
        def expectedModel = MODEL_SOURCE.replaceAll(/\bOrder\b/, 'Purchase')
        def expectedUse = USE_SOURCE.replaceAll(/\bOrder\b/, 'Purchase').replace("'Purchase'", "'Order'")
        for (caret in [at(MODEL, MODEL_SOURCE, 'class Order', 6), at(MODEL, MODEL_SOURCE, 'Order(Order other)', 0),
                       at(USE, USE_SOURCE, 'extends Order {', 8), at(USE, USE_SOURCE, 'demo.Order.of', 5),
                       at(USE, USE_SOURCE, '<Order>emptyList', 1)]) {
            open()
            def rename = engine.rename(caret.uri, caret.line, caret.character, 'Purchase')
            assert rename.changes().every { it.newText() == 'Purchase' }
            def model = apply(MODEL_SOURCE, rename.changes().findAll { it.uri() == MODEL })
            def use = apply(USE_SOURCE, rename.changes().findAll { it.uri() == USE })
            assert model == expectedModel, "from $caret"
            assert use == expectedUse, "from $caret"
            engine.openBuffer(MODEL, 'groovy', model)
            engine.openBuffer(USE, 'groovy', use)
            assert errors(MODEL).isEmpty() && errors(USE).isEmpty()
        }
    }

    @Test
    void renameOfANestedClassRewritesItsQualifiedUses() {
        open()
        def rename = engine.rename(MODEL, 14, MODEL_SOURCE.readLines()[14].indexOf('Line'), 'Row')
        assert apply(USE_SOURCE, rename.changes().findAll { it.uri() == USE })
                .contains('Order.Row line = new Order.Row()')
        assert rename.changeCount() == 3
    }

    @Test
    void aClassNamedInAJavaSourceIsNotRenamed() {
        Assumptions.assumeTrue(ToolProvider.systemJavaCompiler != null, 'JDK compiler required')
        open()
        engine.open(Files.writeString(folder.resolve('Client.java'), 'public class Client { demo.Order order; }'))
        def caret = at(MODEL, MODEL_SOURCE, 'class Order', 6)
        assert engine.rename(caret.uri, caret.line, caret.character, 'Purchase').changeCount() == 0
        assert engine.references(caret.uri, caret.line, caret.character, 200).total() > 0
    }

    @Test
    void aClassOnTheClasspathIsNotRenamed() {
        open()
        def caret = at(USE, USE_SOURCE, 'Map<String', 0)
        assert engine.rename(caret.uri, caret.line, caret.character, 'Dictionary').changeCount() == 0
        assert engine.references(caret.uri, caret.line, caret.character, 200).total() == 1
    }

    private void open() {
        engine?.close()
        engine = new GroovyLanguageEngine()
        engine.openBuffer(MODEL, 'groovy', MODEL_SOURCE)
        engine.openBuffer(USE, 'groovy', USE_SOURCE)
        assert errors(MODEL).isEmpty() && errors(USE).isEmpty()
    }

    private List errors(URI uri) {
        engine.diagnostics(uri).findAll { it.severity() == 'error' }
    }

    private static int words(String text) {
        (text =~ /\bOrder\b/).size()
    }

    /** The 0-based position {@code offset} characters into the first line containing {@code marker}. */
    private static Map at(URI uri, String text, String marker, int offset) {
        def lines = text.readLines()
        int line = lines.findIndexOf { it.contains(marker) }
        assert line >= 0, marker
        [uri: uri, line: line, character: lines[line].indexOf(marker) + offset]
    }

    private static String apply(String text, List changes) {
        def lines = text.readLines()
        for (change in changes.sort { a, b -> b.startLine() <=> a.startLine() ?: b.startCharacter() <=> a.startCharacter() }) {
            assert change.startLine() == change.endLine()
            def row = lines[change.startLine()]
            lines[change.startLine()] = row.substring(0, change.startCharacter()) + change.newText() + row.substring(change.endCharacter())
        }
        lines.join('\n') + '\n'
    }
}
