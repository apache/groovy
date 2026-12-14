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

    @Test
    void renameFindsEveryFormTheNameIsWrittenIn() {
        def order = 'package demo\nclass Order { static class Line { } }\n'
        def outer = 'package demo\nclass Order { }\nclass Outer<T> { class Inner<S> { } }\n'
        def mark = 'package demo\nimport java.lang.annotation.*\nclass Order { }\n@Target(ElementType.TYPE_USE) @interface Mark { }\n'
        def forms = [
            // patterns
            ['Order', order, 'package demo\nclass U { def m(x) { if (x instanceof Order o) { o } } }\n'],
            ['Order', order, 'package demo\nclass U { def m(x) { switch (x) { case Order o -> 1\n default -> 2 } } }\n'],
            ['Order', 'package demo\nrecord Order(int id) { }\nrecord Box(Object o) { }\n',
             'package demo\nclass U { def m(x) { switch (x) { case Box(Order(int i)) -> i\n default -> 2 } } }\n'],
            // compact constructors
            ['Order', 'package demo\nrecord Order(int id) {\n  def s() { "${id}" }\n  @Deprecated Order { assert id > 0 }\n}\n', '\n'],
            ['Order', 'package demo\nrecord Order(int id) {\n  public Order { new Order(1) }\n}\n', '\n'],
            // default arguments
            ['Order', order, 'package demo\nclass U { U(Object o = new Order()) { }\n def m(o = new Order()) { o } }\n'],
            // type arguments and bounds of constructors
            ['Order', order, 'package demo\nclass U { def <T> U(T t) { }\n static u = new <Order>U(null) }\n'],
            ['Order', 'package demo\nclass Order { Order() { }\n <T extends Order> Order(T t) { } }\n', '\n'],
            // imports
            ['Order', order, 'package other\nimport demo.Order.*\nclass U { Line l }\n'],
            ['Line', 'package demo\nclass Order { static class Line { static class Part { } } }\n',
             'package other\nimport demo.Order.Line.*\nclass U { Part p }\n'],
            ['Line', order, 'package other\nimport static demo.Order.Line\nclass U { Line l }\n'],
            ['Mark', mark, 'package other\n@demo.Mark import java.util.concurrent.Callable\nclass U { Callable c }\n'],
            // declarations
            ['Order', 'package demo\nsealed class Order permits Child { }\nfinal class Child extends Order { }\n', '\n'],
            ['Order', 'package demo\nclass /* Order */ Order { } // Order\n', 'package demo\nclass U { Order o }\n'],
            // type-use annotations
            ['Order', mark, 'package demo\nclass U { List<@Mark Order> l }\n'],
            ['Mark', mark, 'package demo\nclass U { List<@Mark Order> l }\n'],
            // qualified names
            ['Order', order, 'package other\nimport demo . Order\nclass U { Order . /* Order */ Line l }\n'],
            ['Order', outer, 'package demo\nclass U { Outer<Order>.Inner<Integer> i }\n'],
            ['Inner', outer, 'package demo\nclass U { Outer<Order>.Inner<Integer> i }\n'],
            // expressions
            ['Order', order, 'package demo\nclass U { def s = "$Order" }\n'],
            ['Order', order, 'package demo\nclass U { def a = Order[]::new\n def b = demo.Order[][]::new }\n'],
        ]
        for (form in forms) {
            def (String name, String model, String use) = form
            openBuffers(model, use)
            def caret = at(MODEL, model, declaration(model, name), 0)
            def rename = engine.rename(caret.uri, caret.line, caret.character, 'Purchase')
            def renamed = [(MODEL): model, (USE): use].collectEntries { uri, text ->
                [uri, apply(text, rename.changes().findAll { it.uri() == uri })]
            }
            assert renamed[MODEL] == replaceInCode(model, name)
            assert renamed[USE] == replaceInCode(use, name)
            openBuffers(renamed[MODEL], renamed[USE])
        }
    }

    @Test
    void aClassWhoseNameHasAnotherUseIsNotRenamed() {
        def model = 'package demo\nclass Order { }\n'
        for (use in ['package demo\nclass U { def m() { def Order = 1\n Order } }\n',
                     'package demo\nclass U { def m = [Order: 1] }\n',
                     'package other\nimport java.util.List as Order\nclass U { Order o }\n']) {
            openBuffers(model, use)
            assert engine.rename(MODEL, 1, 6, 'Purchase').changeCount() == 0, use
        }
        // a comment, a string and another package's class of that name do not matter
        openBuffers(model, 'package other\nclass Order { Order next } // Order\nclass U { def s = "Order" }\n')
        assert engine.rename(MODEL, 1, 6, 'Purchase').changeCount() == 1
    }

    @Test
    void aClassNamedWhereItDoesNotResolveIsNotRenamed() {
        engine = new GroovyLanguageEngine()
        engine.openBuffer(MODEL, 'groovy', 'package demo\nclass Order { }\n')
        engine.openBuffer(USE, 'groovy', 'package other\nclass U { Order o }\n')
        assert errors(USE)
        assert engine.rename(MODEL, 1, 6, 'Purchase').changeCount() == 0
    }

    private void open() {
        openBuffers(MODEL_SOURCE, USE_SOURCE)
    }

    /** Opens both buffers in a new engine and checks that they compile. */
    private void openBuffers(String model, String use) {
        engine?.close()
        engine = new GroovyLanguageEngine()
        engine.openBuffer(MODEL, 'groovy', model)
        engine.openBuffer(USE, 'groovy', use)
        assert errors(MODEL).isEmpty() && errors(USE).isEmpty()
    }

    private List errors(URI uri) {
        engine.diagnostics(uri).findAll { it.severity() == 'Error' }
    }

    /** The text from the name in {@code class Order}, {@code record Order} and so on, to the end of its line. */
    private static String declaration(String text, String name) {
        def found = text =~ /\b(?:class|interface|record)\s+(?:\/\*.*?\*\/\s*)?(\b$name\b.*)/
        assert found.find()
        found.group(1)
    }

    private static String replaceInCode(String text, String name) {
        text.replaceAll(/\/\*.*?\*\/|\/\/.*|\b$name\b/) { it == name ? 'Purchase' : it }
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
