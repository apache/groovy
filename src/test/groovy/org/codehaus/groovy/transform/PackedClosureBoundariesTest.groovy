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
package org.codehaus.groovy.transform

import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.Phases
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals

/**
 * The packability boundary as one readable matrix — executable documentation of GEP-27's
 * "packability decision procedure". Each case is a method body containing one closure literal;
 * the assertion is whether that literal packs (no generated closure class) or declines (keeps
 * its class), under the flag with {@code @CompileStatic} or dynamic compilation as noted.
 * Individual gates have focused behavioural tests elsewhere; this class exists so the whole
 * boundary can be read top-to-bottom in one place.
 */
final class PackedClosureBoundariesTest {

    private static final String PROP = CompilerConfiguration.CLOSURE_PACKING

    /** [description, dynamic-packs?, cs-packs?, method body containing exactly one closure literal] */
    private static final List CASES = [
        // ---- the syntactic no-free-name subset: packs everywhere -------------------------------
        ['no free names',                true,  true,  'def m(List<Integer> xs) { xs.collect { x -> x + 1 } }'],
        ['implicit it',                  true,  true,  'def m(List<Integer> xs) { xs.collect { it * 2 } }'],
        ['explicit zero params',         true,  true,  'def m() { def c = { -> 42 }; c() }'],
        ['captured local (read-only)',   true,  true,  'def m(List<Integer> xs) { def k = 10; xs.collect { x -> x + k } }'],
        ['captured local (written)',     true,  true,  'def m(List<Integer> xs) { int t = 0; xs.each { t += it }; t }'],
        ['parameter receiver',           true,  true,  'def m(List<Integer> xs) { xs.collect { it.toString() } }'],
        // ---- free names: the types-or-trust boundary (dynamic declines, CS proof packs) --------
        ['implicit-this method call',    false, true,  'def helper(x) { x }\ndef m(List<Integer> xs) { xs.collect { helper(it) } }'],
        ['bare field-bound name',        false, true,  'int field = 1\ndef m(List<Integer> xs) { xs.collect { it + field } }'],
        ['explicit this-property',       false, true,  'int field = 1\ndef m(List<Integer> xs) { xs.collect { it + this.field } }'],
        // GROOVY-12670: an explicit this is the closure's this object, which rehydrate replaces
        ['explicit this',                false, true,  'def m() { def c = { -> this }; c() }'],
        ['explicit this-method call',    false, true,  'def foo() { 1 }\ndef m() { def c = { -> this.foo() }; c() }'],
        ['explicit this in nested',      false, true,  'def foo() { 1 }\ndef m() { def c = { -> ({ -> this.foo() })() }; c() }'],
        // ---- real-Closure semantics: declines everywhere ----------------------------------------
        ['uses delegate',                false, false, 'def m() { def c = { delegate.toString() }; c }'],
        ['uses owner',                   false, false, 'def m() { def c = { owner.toString() }; c }'],
        ['default parameter values',     false, false, 'def m() { def c = { int x = 1 -> x }; c(2) }'],
        // ---- escapes: declines everywhere (a policy gate, not a capability limit) ---------------
        // A visibly escaping literal reaches consumers unknown to this compilation, which may set
        // a delegate on it (fail-fast at runtime on the dynamic trust path), serialize it, or rely
        // on per-literal class identity -- so the gate conservatively keeps it a class. Explicit
        // parameters here so escape is provably the operative gate (implicit `it` itself packs:
        // see the 'implicit it' case above).
        ['returned',                     false, false, 'Closure m() { return { x -> x } }'],
        ['returned composed',            false, false, 'Closure m(Closure c) { return { x -> x } << c }'],  // GROOVY-12656
        ['composed in a list literal',   false, false, 'def m(Closure c) { [c >> { x -> x }] }'],           // GROOVY-12656
        ['composed and called locally',  true,  true,  'def m(Closure c) { (c >> { x -> x })(1) }'],        // GROOVY-12656
        ['stored to property',           false, false, 'def m(Map attrs) { attrs.handler = { x -> x } }'],
        ['returned from a ternary',      false, false, 'Closure m(boolean b) { return b ? { x -> x } : null }'],  // GROOVY-12659
        ['returned curried',             false, false, 'Closure m() { return { x, y -> x }.curry(1) }'],         // GROOVY-12659
        ['curried and called locally',   true,  true,  'def m() { { x, y -> x }.curry(1)(2) }'],                 // GROOVY-12659
        ['in a collection literal',      false, false, 'def m() { [{ x -> x }] }'],
        ['stored to property by ?=',     false, false, 'Closure handler\ndef m(C other) { other.handler ?= { x -> x } }'],  // GROOVY-12651
        ['stored to field by ?=',        false, false, 'Closure handler\ndef m() { handler ?= { x -> x } }'],              // GROOVY-12651
        // ---- serialization-bound: declines everywhere -------------------------------------------
        ['cast to Serializable',         false, false, 'def m() { ({ it } as Serializable) != null }'],
        ['local into writeObject',       false, false, '''def m() {
                def c = { it }
                new ObjectOutputStream(new ByteArrayOutputStream()).writeObject(c)
            }'''],
        // ---- contexts the adapter cannot inhabit: declines everywhere ---------------------------
        ['intersection cast',            false, false, 'def m() { (Runnable & java.io.Serializable) { -> } }'],
    ]

    @Test
    void boundaries() {
        CASES.each { desc, dynPacks, csPacks, body ->
            assertEquals(dynPacks, packs("class C {\n${body}\n}"),
                    "dynamic: '$desc' should ${dynPacks ? '' : 'NOT '}pack")
            assertEquals(csPacks, packs("@groovy.transform.CompileStatic\nclass C {\n${body}\n}"),
                    "@CompileStatic: '$desc' should ${csPacks ? '' : 'NOT '}pack")
        }
    }

    @Test
    void fieldInitializerDeclines() {
        // separate shape: the literal is a class-level field initialiser, not inside a method
        assert !packs('class C { def action = { 42 } }')
        assert !packs('@groovy.transform.CompileStatic\nclass C { def action = { 42 } }')
    }

    // GROOVY-12652
    @Test
    void constructorAndInitializerEscapesDecline() {
        // a constructor, and an instance initializer block (inlined into every
        // constructor), is a method to the escape and serialization gates; [description, class body]
        [
            ['field store in a constructor',        'Closure f\nC() { f = { x -> x } }'],
            ['property store in a constructor',     'C(Map m) { m.handler = { x -> x } }'],
            ['setter store in a constructor',       'C(H h) { h.handler = { x -> x } }'],
            ['appended in a constructor',           'C(List<Closure> s) { s << { x -> x } }'],
            ['Serializable cast in a constructor',  'C() { assert ({ x -> x } as Serializable) != null }'],
            ['field store in an initializer',       'Closure f; { f = { x -> x } }'],
            ['property store in an initializer',    'Map m = [:]; { m.handler = { x -> x } }'],
            ['setter store in an initializer',      'H h = new H(); { h.handler = { x -> x } }'],
            ['appended in an initializer',          'List<Closure> s = []; { s << { x -> x } }'],
        ].each { desc, body ->
            // under @CompileStatic the setter store and the append are rewritten to method calls
            // before class generation; the escape walk runs ahead of that rewrite (GROOVY-12650)
            ['', '@groovy.transform.TypeChecked\n', '@groovy.transform.CompileStatic\n'].each { annotation ->
                assert !packs("${annotation}class C {\n${body}\n}\nclass H { Closure handler }"),
                        "${annotation.trim() ?: 'dynamic'}: '$desc' should NOT pack"
            }
        }
    }

    // GROOVY-12652
    @Test
    void constructorAndInitializerLocalClosuresPack() {
        ['', '@groovy.transform.TypeChecked\n', '@groovy.transform.CompileStatic\n'].each { annotation ->
            assert packs("${annotation}class C { C(List<Integer> xs) { xs.each { x -> x } } }")
            assert packs("${annotation}class C { List<Integer> xs = [1]; { xs.each { x -> x } } }")
        }
    }

    @Test
    void traitBodyDeclines() {
        assert !packs('trait T { def m(List<Integer> xs) { xs.collect { it * 2 } } }\nclass C implements T {}')
    }

    @Test
    void constructorSpecialCallDeclines() {
        assert !packs('class C { C(Closure c) {}; C() { this({ 42 }) } }')
    }

    @Test
    void reportPropertySurfacesDeclineReasonsOnTheFlagPath() {
        // groovy.target.closure.pack.report=true: every decline on the un-annotated flag path is
        // reported as a warning with its reason -- the operational boundary explainer
        System.setProperty(CompilerConfiguration.CLOSURE_PACKING_REPORT, 'true')
        try {
            def cu = compile('class C { Closure m() { return { x -> x } } }')  // escapes: returned
            def warnings = cu.errorCollector.warnings
            assert warnings.any { it.message.contains('closure was not packed') && it.message.contains('escapes') },
                    "expected an escape decline warning, got: ${warnings*.message}"
        } finally {
            System.clearProperty(CompilerConfiguration.CLOSURE_PACKING_REPORT)
        }
    }

    @Test
    void reportNamesTheFreeNameThatKeepsDynamicCodeUnpacked() {
        // dynamic code packs only closures with no free names; the report says which name it was
        // rather than "not eligible", and how to pack the closure anyway
        [
            ['implicit-this call', 'def m(List<Integer> xs) { xs.each { println it } }',                  'the implicit-this call println(...)'],
            ['field-bound name',   'int field = 1\ndef m(List<Integer> xs) { xs.collect { it + field } }', 'the field or property field'],
            ['this-property',      'int field = 1\ndef m(List<Integer> xs) { xs.collect { it + this.field } }', 'the property this.field'],
            ['explicit this',      'def m() { def c = { -> this }; c() }',                                 'this'],
        ].each { desc, body, name ->
            def messages = reported("class C {\n${body}\n}")
            assert messages.any { it.contains("in dynamic code, $name could be answered by a caller-set delegate") && it.contains('@PackedClosures') },
                    "$desc: ${messages}"
            assert !messages.any { it.contains('not eligible') }, "$desc: ${messages}"
        }
    }

    @Test
    void reportCountsClosuresNestedInAnotherClosure() {
        // the outer closure isn't packed (println is a free name), and neither is the one inside it:
        // both are reported, so the report accounts for every closure class left
        def messages = reported('class C {\ndef m(List<List<Integer>> xss) { xss.each { xs -> println xs.collect { x -> x * 2 } } }\n}')
        assert messages.count { it.contains('closure was not packed') } == 2, "${messages}"
        assert messages.any { it.contains('it is nested in another closure') }, "${messages}"
    }

    @Test
    void annotatedWarnAndStrictStillIgnoreNestedClosures() {
        // no nested closure can be packed yet, so WARN and STRICT don't report one
        def cu = compile('@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)\n'
                + 'class C {\ndef m(List<List<Integer>> xss) { xss.collect { xs -> xs.collect { x -> x * 2 } } }\n}')
        assert !cu.errorCollector.hasErrors()
    }

    /** the closure packing report's warnings for a source, with the report property on */
    private static List<String> reported(String src) {
        System.setProperty(CompilerConfiguration.CLOSURE_PACKING_REPORT, 'true')
        try {
            (compile(src).errorCollector.warnings ?: [])*.message.findAll { it.contains('closure packing') }
        } finally {
            System.clearProperty(CompilerConfiguration.CLOSURE_PACKING_REPORT)
        }
    }

    private static boolean packs(String src) {
        compile(src).classes.every { !it.name.contains('_closure') }
    }

    private static CompilationUnit compile(String src) {
        String previous = System.getProperty(PROP)
        System.setProperty(PROP, 'true')
        try {
            def cu = new CompilationUnit(new CompilerConfiguration())
            cu.addSource('C.groovy', src)
            cu.compile(Phases.CLASS_GENERATION)
            cu
        } finally {
            if (previous != null) System.setProperty(PROP, previous) else System.clearProperty(PROP)
        }
    }
}
