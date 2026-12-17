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
import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.codehaus.groovy.control.Phases
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Handle
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * The GEP-27 capability analysis: under {@code @CompileStatic} a closure the type checker resolved
 * against the owner (no {@code DELEGATION_METADATA}) is provably delegate-independent, so it is
 * packed <em>automatically</em> — no {@code @PackedClosures} annotation — when the {@code
 * groovy.target.closure.pack} flag is set. Closures resolved against a delegate ({@code @DelegatesTo})
 * are proven delegate-dependent and kept as classes; dynamic closures (no static resolution) are
 * never auto-packed. The flag is read per compilation, so it is toggled per test.
 */
final class ClosurePackCapabilityTest {

    private static final String PROP = CompilerConfiguration.CLOSURE_PACKING

    private static <T> T withFlag(boolean on, Closure<T> work) {
        String previous = System.getProperty(PROP)
        if (on) System.setProperty(PROP, 'true') else System.clearProperty(PROP)
        try {
            work.call()
        } finally {
            if (previous != null) System.setProperty(PROP, previous) else System.clearProperty(PROP)
        }
    }

    private static List<String> classNames(String src, boolean flag) {
        withFlag(flag) {
            def cu = new CompilationUnit(new CompilerConfiguration())
            cu.addSource('Src.groovy', src)
            cu.compile(Phases.CLASS_GENERATION)
            cu.classes.collect { it.name }.sort()
        }
    }

    private static int closureClassCount(List<String> names) {
        names.count { it.contains('_closure') }
    }

    private static Object eval(String src, String tail, boolean flag) {
        withFlag(flag) { new GroovyShell().evaluate(src + '\n' + tail) }
    }

    private static final String STATIC_PLAIN = '''import groovy.transform.CompileStatic
        @CompileStatic
        class Plain {
            List<Integer> doubled(List<Integer> xs) { xs.collect { Integer it -> it * 2 } }
            int total(List<Integer> xs)            { int t = 0; xs.each { Integer it -> t += it }; t }
        }'''

    @Test
    void staticDelegateIndependentClosuresAutoPackWhenFlagOn() {
        // No @PackedClosures anywhere: the flag alone drives packing of the proven-safe closures.
        assertEquals(0, closureClassCount(classNames(STATIC_PLAIN, true)),
                'delegate-independent @CompileStatic closures should auto-pack')
        def p = eval(STATIC_PLAIN, 'new Plain()', true)
        assertEquals([2, 4, 6], p.doubled([1, 2, 3]))     // behaviour unchanged
        assertEquals(6, p.total([1, 2, 3]))               // captured write, Reference-threaded
    }

    @Test
    void nothingAutoPacksWhenFlagOff() {
        // Default: no automatic packing, so @CompileStatic code is byte-for-byte as today.
        assertTrue(closureClassCount(classNames(STATIC_PLAIN, false)) >= 2,
                'with the flag off no closure should be auto-packed')
        assertEquals([2, 4, 6], eval(STATIC_PLAIN, 'new Plain().doubled([1, 2, 3])', false))
    }

    @Test
    void delegateResolvedClosuresAreProvenDependentAndKeptAsClasses() {
        // The builder's closure resolves tag()/nest against the @DelegatesTo delegate, so STC marks it
        // with DELEGATION_METADATA. The capability analysis must NOT auto-pack it (that would rebind
        // the calls to the owner and break the DSL), and delegate resolution must still work.
        String src = '''import groovy.transform.CompileStatic
            class Builder {
                List<String> tags = []
                void tag(String t) { tags << t }
                List<String> run(@DelegatesTo(Builder) Closure c) {
                    c.delegate = this; c.resolveStrategy = Closure.DELEGATE_FIRST; c.call(); tags
                }
            }
            @CompileStatic
            class UsesDsl {
                List<String> make() { new Builder().run { tag('a'); tag('b') } }
            }'''
        def names = classNames(src, true)
        assertTrue(closureClassCount(names) >= 1, "delegate DSL closure must stay a class: $names")
        assertEquals(['a', 'b'], eval(src, 'new UsesDsl().make()', true))
    }

    @Test
    void autoPackedBodyIsStaticallyCompiled() {
        // The hoisted body reuses the expressions StaticCompilationVisitor already annotated, and the
        // read-only capture is passed as a typed leading parameter -- so the body compiles with static
        // dispatch (zero invokedynamic), unlike the Reference-boxed closure-class form.
        String src = '''import groovy.transform.CompileStatic
            @CompileStatic
            class T {
                List<String> tag(List<String> xs, String p) { xs.collect { String s -> p + s } }
            }'''
        byte[] bytes = withFlag(true) {
            def cu = new CompilationUnit(new CompilerConfiguration())
            cu.addSource('T.groovy', src)
            cu.compile(Phases.CLASS_GENERATION)
            cu.classes.find { it.name == 'T' }.bytes
        }
        def hoisted = [:]
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] exc) {
                if (!name.startsWith('$packed$')) return null
                hoisted[name] = [desc: desc, indy: 0]
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    void visitInvokeDynamicInsn(String n, String d, Handle bsm, Object... args) {
                        hoisted[name].indy++
                    }
                }
            }
        }, 0)
        assertEquals(1, hoisted.size(), "expected one hoisted method, got: ${hoisted.keySet()}")
        def name = hoisted.keySet().iterator().next()
        def info = hoisted[name]
        assertTrue(info.desc.startsWith('(Ljava/lang/String;Ljava/lang/String;'),
                "captured value should be a typed String parameter: ${info.desc}")
        assertEquals(0, info.indy, "hoisted body should be statically dispatched, got ${info.indy} indy in $name")
        assertEquals(['p-x'], eval(src, 'new T().tag(["x"], "p-")', true))
    }

    @Test
    void writtenCapturesPackViaSharedReferenceHolder() {
        // The shared Reference is passed straight into the hoisted method as a holder parameter, so
        // the untouched body compiles with the implicit get()/set() the ASM generator already emits
        // for closure classes. That supports every write form -- compound ops beyond +/-, and postfix
        // increments with correct value-in-expression semantics.
        String src = '''import groovy.transform.CompileStatic
            @CompileStatic
            class W {
                int total(List<Integer> xs)  { int t = 0; xs.each { t += it }; t }
                long lshift(List<Integer> xs){ long m = 1; xs.each { m <<= it }; m }     // beyond +/- compound
                List<Integer> olds(List<Integer> xs) {
                    int c = 10
                    List<Integer> seen = []
                    xs.each { seen << c++ }                                              // postfix VALUE used
                    seen << c
                    seen
                }
            }'''
        assertEquals(0, closureClassCount(classNames(src, true)), 'all write forms should pack')
        def w = eval(src, 'new W()', true)
        assertEquals(6, w.total([1, 2, 3]))
        assertEquals(32L, w.lshift([2, 3]))
        assertEquals([10, 11, 12], w.olds([0, 0]))   // c++ yields the OLD value each time, then final c
    }

    @Test
    void packedClosureDestructuresSingleListArgument() {
        // Real closures destructure a single List/Tuple argument across a multi-param signature;
        // the shared adapter must preserve that.
        String src = '''import groovy.transform.CompileStatic
            @CompileStatic
            class D {
                List<String> pairs(List<Tuple2<String, Integer>> ts) {
                    List<String> out = []
                    ts.each { String s, Integer n -> out << "$s=$n".toString() }
                    out
                }
            }'''
        assertEquals(0, closureClassCount(classNames(src, true)))
        assertEquals(['a=1', 'b=2'],
                eval(src, 'new D().pairs([Tuple.tuple("a", 1), Tuple.tuple("b", 2)])', true))
    }

    // GROOVY-12840: a parameter or local variable named owner, delegate, thisObject, directive,
    // resolveStrategy, metaClass, maximumNumberOfParameters or parameterTypes hides the Closure
    // property of that name in a closure class, so reading or writing it is no use of the property
    private static final String NAMES_PACKABLE = '''
        String param(String owner, String delegate) {
            Closure c = { String pet -> owner + ' and ' + delegate + ' own ' + pet }
            c.getClass().simpleName + ' ' + c.call('Rex')
        }
        String local() {
            String thisObject = 't', directive = 'd', resolveStrategy = 'r', metaClass = 'm'
            Closure c = { String x -> thisObject + directive + resolveStrategy + metaClass + x }
            c.getClass().simpleName + ' ' + c.call('!')
        }
        String own() {
            Closure c = { String owner -> String delegate = owner * 2; delegate }
            c.getClass().simpleName + ' ' + c.call('ab')
        }
        String nested(String owner) {
            Closure c = { String x -> [x].collect { String y -> owner + y }.join('') }
            c.getClass().simpleName + ' ' + c.call('!')
        }
        String writes(String owner, String delegate) {
            int resolveStrategy = 1
            Closure c = { String x -> owner = owner + x; owner++; delegate = delegate * 2; resolveStrategy += 1; owner + delegate + resolveStrategy }
            c.getClass().simpleName + ' ' + c.call('b') + ' ' + owner
        }
        String extra(int maximumNumberOfParameters) {
            Class[] parameterTypes = [String, Integer] as Class[]
            Closure c = { String x -> x + maximumNumberOfParameters + parameterTypes.length }
            c.getClass().simpleName + ' ' + c.call('n')
        }'''
    private static final String NAMES_PACKABLE_TAIL =
            'def n = new Names(); [n.param("Ann", "Bob"), n.local(), n.own(), n.nested("Ann"), n.writes("a", "d"), n.extra(7)]'
    private static final List<String> NAMES_PACKED =
            ['Fixed1 Ann and Bob own Rex', 'Fixed1 tdrm!', 'Fixed1 abab', 'Fixed1 Ann!', 'Fixed1 acdd2 ac', 'Fixed1 n72']

    // GROOVY-12840
    @Test
    void parameterOrLocalNamedLikeAClosurePropertyDoesNotDeclinePacking() {
        // the same name bound to nothing local still reads the property, and keeps the class
        ['', '@groovy.transform.CompileStatic'].each { String mode ->
            String src = """$mode
                class Names {
                    $NAMES_PACKABLE
                    String property() {
                        Closure c = { String x -> x + owner.getClass().simpleName }
                        c.getClass().simpleName + ' ' + c.call('owner ')
                    }
                }"""
            String tail = NAMES_PACKABLE_TAIL[0..-2] + ', n.property()]'
            assertEquals(['_param_closure1 Ann and Bob own Rex', '_local_closure2 tdrm!', '_own_closure3 abab',
                          '_nested_closure4 Ann!', '_writes_closure5 acdd2 ac', '_extra_closure6 n72',
                          '_property_closure7 owner Names'], eval(src, tail, false), mode ?: 'dynamic')
            assertEquals(NAMES_PACKED + ['_property_closure1 owner Names'], eval(src, tail, true), mode ?: 'dynamic')
        }
    }

    // GROOVY-12840
    @Test
    void parameterOrLocalNamedLikeAClosurePropertyPacksUnderDynamicPackedClosures() {
        // dynamic @PackedClosures takes the trust path, whose own check of the body goes by name too;
        // STRICT turns any decline into a compile error, so it shows that none of these declines
        ['@groovy.transform.PackedClosures',
         '@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)'].each { String mode ->
            String src = "$mode class Names { $NAMES_PACKABLE }"
            assertEquals(NAMES_PACKED, eval(src, NAMES_PACKABLE_TAIL, false), mode)
        }
    }

    // GROOVY-12840
    @Test
    void closureNestedInOneReadingAParameterNamedOwnerPacksToo() {
        String src = '''class N {
                String nested(String owner) {
                    Closure c = { String x -> [x].collect { String y -> owner + y }.join('') }
                    c.call('!')
                }
            }'''
        assertEquals(0, closureClassCount(classNames('@groovy.transform.PackedClosures ' + src, false)))
        assertEquals(0, closureClassCount(classNames('@groovy.transform.CompileStatic ' + src, true)))
    }

    // GROOVY-12840
    @Test
    void closureNestedInOneReadingItsOwnArityDoesNotKeepTheEnclosingOneClassed() {
        // a nested closure's maximumNumberOfParameters and parameterTypes describe its own literal
        // whoever owns it: the nested closure keeps its class, the enclosing one still packs
        String src = '''class D {
                @groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)
                def m() {
                    def c = { -> [1].collect { int x -> [maximumNumberOfParameters, parameterTypes.toList(), getParameterTypes().length] } }
                    [c.getClass().simpleName, c()]
                }
            }'''
        assertEquals(['Fixed0', [[1, [Integer.TYPE], 1]]], eval(src, 'new D().m()', false))
        assertEquals(['_m_closure1', [[1, [Integer.TYPE], 1]]],
                eval(src.replace('@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)', ''),
                        'new D().m()', false))
    }

    // GROOVY-12840
    @Test
    void plainWriteToAClosurePropertyWithoutSetterGoesToTheOwner() {
        // Closure has no setter for owner, thisObject, maximumNumberOfParameters or parameterTypes, so a
        // plain write to one of them is a write of that name like any other: a dynamic closure packs, and
        // a @CompileStatic one assigning the owner's field stays a class, since a closure class resolves
        // it at run time where a delegate can take it; a compound assignment reads the closure's property
        // first and keeps the class
        String strict = '@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)'
        ['owner', 'thisObject', 'maximumNumberOfParameters', 'parameterTypes'].each { String name ->
            ['', '@groovy.transform.CompileStatic'].each { String mode ->
                String src = """$mode class E {
                        public Object $name = 0
                        ANNOTATION def m() { Closure c = { int x -> $name = x }; c(5); [c.getClass().simpleName, this.@$name] }
                    }"""
                String label = "${mode ?: 'dynamic'}: $name"
                if (mode) {
                    assertStaysAClass(src, 'new E().m()', [5], label)
                    return
                }
                assertEquals(['_m_closure1', 5], eval(src.replace('ANNOTATION', ''), 'new E().m()', false), label)
                assertEquals(['Fixed1', 5], eval(src.replace('ANNOTATION', '@groovy.transform.PackedClosures'), 'new E().m()', false), label)
                assertEquals(['Fixed1', 5], eval(src.replace('ANNOTATION', strict), 'new E().m()', false), label)
            }
            String compound = """class E { def $name = 0
                    $strict def m() { def c = { int x -> $name += x }; c(5) } }"""
            def e = assertThrows(MultipleCompilationErrorsException) { classNames(compound, false) }
            assertTrue(e.message.contains('needs a real Closure'), e.message)
        }
    }

    // GROOVY-12840
    @Test
    void multipleAssignmentTakesEachTargetOnItsOwn() {
        // (a, b) = list writes each name as a plain assignment does: one Closure has no setter for is a
        // write of that name (packed when dynamic, a class under @CompileStatic as for any field of the
        // owner), a writable one (delegate) is the closure's and keeps the class
        String strict = '@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)'
        [['owner', 'other'], ['thisObject', 'maximumNumberOfParameters'], ['parameterTypes', 'other']].each { String a, String b ->
            ['', '@groovy.transform.CompileStatic'].each { String mode ->
                String src = """$mode class H {
                        public Object $a = 0, $b = 0
                        ANNOTATION def m() { Closure c = { -> ($a, $b) = [1, 2] }; c(); [c.getClass().simpleName, this.@$a, this.@$b] }
                    }"""
                String label = "${mode ?: 'dynamic'}: ($a, $b)"
                if (mode) {
                    assertStaysAClass(src, 'new H().m()', [1, 2], label)
                    return
                }
                assertEquals(['_m_closure1', 1, 2], eval(src.replace('ANNOTATION', ''), 'new H().m()', false), label)
                assertEquals(['Fixed0', 1, 2], eval(src.replace('ANNOTATION', strict), 'new H().m()', false), label)
            }
        }
        String writable = """class H { public Object owner = 0
                $strict def m() { Closure c = { -> (owner, delegate) = [1, 2] }; c() } }"""
        def e = assertThrows(MultipleCompilationErrorsException) { classNames(writable, false) }
        assertTrue(e.message.contains('needs a real Closure'), e.message)
    }

    // the result of the class form, of the flag and of @PackedClosures, whose STRICT mode turns a decline
    // into a compile error; the flag leaves a dynamic closure that uses a field a class
    private static void assertPacksLikeTheClassForm(String src, String tail, String packed, List<?> result, String label, boolean flagPacks = true) {
        String plain = src.replace('ANNOTATION', '')
        assertEquals(['_m_closure1', *result], eval(plain, tail, false), "$label: class form")
        assertEquals([flagPacks ? packed : '_m_closure1', *result], eval(plain, tail, true), "$label: flag")
        ['LENIENT', 'STRICT'].each { String packMode ->
            String annotated = src.replace('ANNOTATION',
                    "@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.$packMode)")
            assertEquals([packed, *result], eval(annotated, tail, false), "$label: $packMode")
        }
    }

    // a @CompileStatic closure that assigns a field of the owner by its bare name stays a class with the
    // flag and @PackedClosures, and STRICT mode reports why
    private static void assertStaysAClass(String src, String tail, List<?> result, String label) {
        String plain = src.replace('ANNOTATION', '')
        assertEquals(['_m_closure1', *result], eval(plain, tail, false), "$label: class form")
        assertEquals(['_m_closure1', *result], eval(plain, tail, true), "$label: flag")
        assertEquals(['_m_closure1', *result], eval(src.replace('ANNOTATION', '@groovy.transform.PackedClosures'), tail, false), "$label: LENIENT")
        String strict = src.replace('ANNOTATION', '@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)')
        def e = assertThrows(MultipleCompilationErrorsException) { classNames(strict, false) }
        assertTrue(e.message.contains('assigns a field or property of the owner'), "$label: STRICT: $e.message")
    }

    // Closure has no setter for the first four, and one for the last three
    private static final List<String> ASSIGNED_NAMES =
            ['owner', 'thisObject', 'maximumNumberOfParameters', 'parameterTypes', 'delegate', 'directive', 'resolveStrategy']

    // GROOVY-12840
    @Test
    void assignmentToALocalNamedLikeAClosurePropertyWritesTheLocal() {
        // the enclosing class has a field of the same name, so a write that went to the owner would show
        // there, and one that went to the closure would leave the local as it was
        ASSIGNED_NAMES.each { String name ->
            ['', '@groovy.transform.CompileStatic'].each { String mode ->
                String src = """$mode class L {
                        public Object $name = 'field'
                        ANNOTATION def m() {
                            def $name = 'before'
                            def c = {
                                $name = 'after'
                                $name
                            }
                            [c.getClass().simpleName, c(), $name, this.@$name]
                        }
                    }"""
                assertPacksLikeTheClassForm(src, 'new L().m()', 'FixedIt', ['after', 'after', 'field'], "${mode ?: 'dynamic'}: $name")
            }
        }
    }

    // GROOVY-12840
    @Test
    void assignmentToALocalNamedLikeAClosurePropertyIsSharedWithTheMethodAndOtherClosures() {
        // the closure reads what the method wrote after creating it, and the method and a second closure
        // read what the closure wrote, call after call
        ASSIGNED_NAMES.each { String name ->
            ['', '@groovy.transform.CompileStatic'].each { String mode ->
                String src = """$mode class S {
                        public Object $name = 'field'
                        ANNOTATION def m() {
                            String $name = 'a'
                            def c = { String x -> $name = $name + x; $name }
                            def read = { -> $name }
                            $name = 'b'
                            def results = [c('1'), read(), c('2'), $name]
                            $name = 'c'
                            [c.getClass().simpleName, results, c('3'), read(), $name, this.@$name]
                        }
                    }"""
                assertPacksLikeTheClassForm(src, 'new S().m()', 'Fixed1',
                        [['b1', 'b1', 'b12', 'b12'], 'c3', 'c3', 'c3', 'field'], "${mode ?: 'dynamic'}: $name")
            }
        }
    }

    // GROOVY-12840
    @Test
    void multipleAssignmentToLocalsNamedLikeAClosurePropertyWritesTheLocals() {
        // a local of any other name takes the same path once the closure packs
        [*ASSIGNED_NAMES, 'ordinary'].each { String name ->
            ['', '@groovy.transform.CompileStatic'].each { String mode ->
                String label = "${mode ?: 'dynamic'}: $name"
                String src = """$mode class T {
                        public Object $name = 'field', other = 'field'
                        ANNOTATION def m() {
                            def $name = 'before'
                            def other = 0
                            def c = {
                                ($name, other) = ['after', 1]
                            }
                            c()
                            [c.getClass().simpleName, $name, other, this.@$name, this.@other]
                        }
                    }"""
                assertPacksLikeTheClassForm(src, 'new T().m()', 'FixedIt', ['after', 1, 'field', 'field'], label)

                // the right side is evaluated before either target is written, so this swaps
                String swap = """$mode class T {
                        ANNOTATION def m() {
                            def $name = 1
                            def other = 2
                            def c = { -> ($name, other) = [other, $name] }
                            c()
                            [c.getClass().simpleName, $name, other]
                        }
                    }"""
                assertPacksLikeTheClassForm(swap, 'new T().m()', 'Fixed0', [2, 1], "$label swapped")

                // written by the method after the closure was created, and by a nested closure
                String shared = """$mode class T {
                        ANNOTATION def m() {
                            def $name = 'before'
                            def other = 0
                            def c = { -> [$name, other] }
                            ($name, other) = ['method', 1]
                            def seen = c()
                            def d = { -> [2].each { int x -> ($name, other) = ['nested', x] } }
                            d()
                            [c.getClass().simpleName, seen, c(), $name, other]
                        }
                    }"""
                assertPacksLikeTheClassForm(shared, 'new T().m()', 'Fixed0',
                        [['method', 1], ['nested', 2], 'nested', 2], "$label shared")

                // a local beside a name that is the owner's: each target is bound on its own; under
                // @CompileStatic the owner's field keeps the class, which resolves it at run time
                String mixed = """$mode class T {
                        public Object $name = 'field', other = 'field'
                        ANNOTATION def m() {
                            def $name = 'before'
                            def c = { -> ($name, other) = ['after', 1] }
                            c()
                            [c.getClass().simpleName, $name, this.@$name, this.@other]
                        }
                    }"""
                if (mode) {
                    assertStaysAClass(mixed, 'new T().m()', ['after', 'field', 1], "$label beside a field")
                } else {
                    assertPacksLikeTheClassForm(mixed, 'new T().m()', 'Fixed0', ['after', 'field', 1], "$label beside a field", false)
                }
            }

            // a target without a value is set to null and a value without a target is dropped (dynamic
            // only: @CompileStatic rejects a list with too few values)
            String uneven = """class T {
                    ANNOTATION def m(List values) {
                        def other = 'before', $name = 'before'
                        def c = { -> (other, $name) = values }
                        c()
                        [c.getClass().simpleName, other, $name]
                    }
                }"""
            assertPacksLikeTheClassForm(uneven, 'new T().m([1])', 'Fixed0', [1, null], "$name without a value")
            assertPacksLikeTheClassForm(uneven, 'new T().m([1, 2, 3])', 'Fixed0', [1, 2], "$name with a value too many")
        }
    }

    // GROOVY-12840
    @Test
    void multipleAssignmentToALocalAndAWritableClosurePropertyKeepsTheClass() {
        // the local named owner does not decline, the unbound delegate beside it does
        String src = """class W {
                ANNOTATION def m() {
                    def owner = 'before'
                    def c = { -> (owner, delegate) = ['after', 'd'] }
                    c()
                    [c.getClass().simpleName, owner, c.delegate]
                }
            }"""
        assertEquals(['_m_closure1', 'after', 'd'], eval(src.replace('ANNOTATION', ''), 'new W().m()', true))
        assertEquals(['_m_closure1', 'after', 'd'],
                eval(src.replace('ANNOTATION', '@groovy.transform.PackedClosures'), 'new W().m()', false))
        def e = assertThrows(MultipleCompilationErrorsException) {
            classNames(src.replace('ANNOTATION', '@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)'), false)
        }
        assertTrue(e.message.contains('needs a real Closure'), e.message)
    }

    // GROOVY-12840
    @Test
    void dynamicPackedClosuresKeepsACallWithARuntimeNameClassed() {
        // "$name"() may name a method of the closure itself, which a hoisted body cannot reach
        ['owner', 'name'].each { String param ->
            String src = """class A {
                    ANNOTATION def m(String $param) { def c = { -> "\$$param"() instanceof Closure }; [c.getClass().simpleName, c()] }
                }"""
            assertEquals(['_m_closure1', true], eval(src.replace('ANNOTATION', ''), 'new A().m("memoize")', false), param)
            assertEquals(['_m_closure1', true], eval(src.replace('ANNOTATION', '@groovy.transform.PackedClosures'), 'new A().m("memoize")', false), param)
            def e = assertThrows(MultipleCompilationErrorsException) {
                classNames(src.replace('ANNOTATION', '@groovy.transform.PackedClosures(mode = groovy.transform.PackedClosures.PackMode.STRICT)'), false)
            }
            assertTrue(e.message.contains('name is computed at run time'), e.message)
        }
    }

    // GROOVY-12840
    @Test
    void fieldNamedLikeAClosurePropertyStillDeclinesPacking() {
        // a field or property of the enclosing class does not hide the property: the bare name in a closure
        // class is read from the closure, so with the annotation the closure keeps its class and
        // reads what the class form reads (under @CompileStatic the name check of isPackable is
        // the only gate; dynamically the trust path checks names too)
        [
            "public String owner = 'field'"                                : ['x + owner.getClass().simpleName', 'a Fielded'],
            "String owner = 'property'"                                    : ['x + owner.getClass().simpleName', 'a Fielded'],
            'public int maximumNumberOfParameters = 99'                    : ['x + maximumNumberOfParameters', 'a 1'],
            'public Class[] parameterTypes = [Integer, Integer] as Class[]': ['x + parameterTypes.toList()', 'a [class java.lang.String]'],
        ].each { String field, List<String> bodyAndResult ->
            ['', '@groovy.transform.CompileStatic'].each { String mode ->
                String src = """$mode @groovy.transform.PackedClosures
                    class Fielded {
                        $field
                        String run() {
                            Closure c = { String x -> ${bodyAndResult[0]} }
                            c.getClass().simpleName + ' ' + c.call('a ')
                        }
                    }"""
                String label = "${mode ?: 'dynamic'}: $field"
                assertEquals('_run_closure1 ' + bodyAndResult[1], eval(src, 'new Fielded().run()', false), label)
                assertEquals('_run_closure1 ' + bodyAndResult[1], eval(src, 'new Fielded().run()', true), label)
                assertEquals(eval(src.replace('@groovy.transform.PackedClosures', ''), 'new Fielded().run()', false),
                        eval(src, 'new Fielded().run()', false), label)
            }
        }
    }

    @Test
    void dynamicFreeNameClosuresAreNotAutoPacked() {
        // No @CompileStatic AND a free name (the implicit-this call helper(), which the runtime
        // resolves through the owner/delegate chain): delegate-independence is unproven, so the
        // automatic path must not fire even with the flag on -- only @PackedClosures (trust +
        // runtime guard) could pack these.
        String src = '''class Dyn {
                def helper(x) { x }
                List<Integer> doubled(List<Integer> xs) { xs.collect { helper(it) * 2 } }
            }'''
        assertTrue(closureClassCount(classNames(src, true)) >= 1,
                'a dynamic closure with a free name must not be auto-packed')
        assertEquals([2, 4, 6], eval(src, 'new Dyn().doubled([1, 2, 3])', true))
    }

    @Test
    void fieldBoundNamesAreFreeNamesToo() {
        // a bare name bound to an owner FIELD by VariableScopeVisitor is not a DynamicVariable,
        // but it is still a free name at runtime: under DELEGATE_FIRST a delegate intercepts it
        // (the ClosureResolvingTest contract). The syntactic check must decline it, keeping the
        // closure a class so delegate resolution keeps working.
        String src = '''class Del {
                def foo = 'hello'
            }
            class Host {
                def foo = 'bar'
                def bar = 'foo'
                def run() {
                    def c = { foo + bar }
                    def before = c()
                    c.resolveStrategy = Closure.DELEGATE_FIRST
                    c.delegate = new Del()   // intercepts foo; bar falls back to the owner
                    [before, c()]
                }
            }'''
        assertTrue(closureClassCount(classNames(src, true)) >= 1,
                'a closure referencing owner fields must not be auto-packed')
        assertEquals(['barfoo', 'hellofoo'], eval(src, 'new Host().run()', true))
    }

    // GROOVY-12670
    @Test
    void explicitThisIsNotSyntacticallyIndependent() {
        // a dynamic closure class reads an explicit this from getThisObject(), which rehydrate
        // replaces; a hoisted body kept the instance it was created on. The syntactic check must
        // decline such a body, nested closures included, so the rehydrated copy answers for its new
        // this object as the closure class does; a no-free-name closure beside them still packs.
        String src = '''class D { String name = 'd'; String foo() { 'D.foo' }; String toString() { 'D' } }
            class O {
                String name
                String foo() { 'foo ' + name }
                String toString() { 'O:' + name }
                static List onto(Closure c, Object... targets) { targets.collect { t -> c.rehydrate(null, t, t)().toString() } }
                List run(O b, D d) {
                    Closure self = { -> this }
                    Closure call = { -> this.foo() }
                    Closure field = { -> this.@name }
                    Closure pointer = { -> (this.&foo)() }
                    Closure nested = { -> ({ -> this.foo() })() }
                    Closure free = { int x -> x + 1 }
                    [onto(self, b, d), onto(call, b, d), onto(field, b, d), onto(pointer, b, d), onto(nested, b, d),
                     free(1), free instanceof org.codehaus.groovy.runtime.PackedClosure]
                }
            }'''
        String tail = "new O(name: 'a').run(new O(name: 'b'), new D())"
        def rehydrated = [['O:b', 'D'], ['foo b', 'D.foo'], ['b', 'd'], ['foo b', 'D.foo'], ['foo b', 'D.foo'], 2]
        assertEquals(rehydrated + [false], eval(src, tail, false))
        assertEquals(rehydrated + [true], eval(src, tail, true))
    }

    // GROOVY-12670
    @Test
    void outerThisAndOuterSuperAreNotSyntacticallyIndependent() {
        // Outer.this and Outer.super in an inner class's closure also go through getThisObject()
        String src = '''class B0 { String hi() { 'B0.hi ' + this } }
            class P extends B0 {
                String n
                String hi() { 'P.hi' }
                String toString() { 'P:' + n }
                class I {
                    List run(I other) {
                        Closure outer = { -> P.this }
                        Closure sup = { -> P.super.hi() }
                        [outer.rehydrate(null, other, other)().toString(), sup.rehydrate(null, other, other)()]
                    }
                }
            }'''
        String tail = "new P.I(new P(n: 'p1')).run(new P.I(new P(n: 'p2')))"
        assertEquals(['P:p2', 'B0.hi P:p2'], eval(src, tail, false))
        assertEquals(['P:p2', 'B0.hi P:p2'], eval(src, tail, true))
    }

    @Test
    void dynamicDelegateIndependentClosuresAutoPackBySyntax() {
        // GROOVY-12151 dynamic syntactic path: a closure with NO free name -- only its parameter,
        // a constant, and a parameter receiver -- cannot be affected by any caller-set delegate, so
        // it is delegate-independent by syntax alone (no types needed) and the flag auto-packs it
        // even under dynamic compilation.
        String src = '''class Dyn {
                List<Integer> doubled(List<Integer> xs) { xs.collect { it * 2 } }
            }'''
        assertEquals(0, closureClassCount(classNames(src, true)),
                'a syntactically delegate-independent dynamic closure should auto-pack under the flag')
        assertEquals([2, 4, 6], eval(src, 'new Dyn().doubled([1, 2, 3])', true))
    }

    @Test
    void syntacticSubsetCoversTheCommonShapes() {
        // the everyday delegate-independent shapes: implicit it, captured local, explicit/param
        // receiver, multi-arg comparator -- all pack dynamically under the flag with no annotation
        String src = '''class Dyn {
                def implicitIt(xs)   { xs.collect { it * 2 } }
                def capture(xs, k)   { xs.collect { x -> x + k } }
                def paramReceiver(xs){ xs.collect { it.toString().length() } }
                def comparator(xs)   { xs.sort(false) { a, b -> a <=> b } }
            }'''
        assertEquals(0, closureClassCount(classNames(src, true)),
                'the common no-free-name shapes should all pack under the flag')
        def d = eval(src, 'new Dyn()', true)
        assertEquals([2, 4, 6], d.implicitIt([1, 2, 3]))
        assertEquals([11, 12], d.capture([1, 2], 10))
        assertEquals([2, 1], d.paramReceiver(['ab', 'c']))
        assertEquals([1, 2, 3], d.comparator([3, 1, 2]))
    }

    @Test
    void syntacticallyPackedClosureTreatsDelegateAsHarmlessNoOp() {
        // the non-strict guard: a syntactically-packed closure has no free name, so a caller-set
        // delegate must be IGNORED, not rejected -- exactly as a normal closure behaves. (The
        // annotation trust path, by contrast, throws for a body with a free name, since it cannot
        // prove independence.)
        Object result = eval('', '''
            Closure c = { x -> x + 1 }
            assert c.getClass().name.startsWith('org.codehaus.groovy.runtime.PackedClosure')
            c.delegate = new Object()
            c.resolveStrategy = Closure.DELEGATE_FIRST
            c(41)
        ''', true)
        assertEquals(42, result)
    }

    // GROOVY-12661
    @Test
    void syntacticallyPackedClosureCanBeRehydratedElsewhere() {
        // the rehydrate guard is the strict one only: a closure with no free name does not depend on
        // its owner, so rehydrating it onto another delegate, owner and this object (the DSL
        // builder idiom) keeps working
        Object result = eval('', '''
            Closure c = { x -> x + 1 }
            assert c.getClass().name.startsWith('org.codehaus.groovy.runtime.PackedClosure')
            def other = new Object()
            Closure r = c.rehydrate(other, other, other)
            [r.owner.is(other), r(41)]
        ''', true)
        assertEquals([true, 42], result)
    }

    @Test
    void dynamicLambdaOfTheSubsetIsPackedToo() {
        // a dynamically compiled lambda is compiled as a closure, so the same syntactic path
        // body-hoists the equivalent dynamic lambda subset (it just does not reach the
        // LambdaMetafactory singleton form, which stays @CompileStatic-only)
        String src = '''import java.util.function.Function
            class Dyn {
                def use() {
                    Function<Integer,Integer> f = (Integer x) -> x + 1
                    f.apply(41)
                }
            }'''
        assertEquals(0, closureClassCount(classNames(src, true)),
                'a syntactically-independent dynamic lambda should auto-pack under the flag')
        assertEquals(42, eval(src, 'new Dyn().use()', true))
    }

    @Test
    void fixedArityFamilyDisambiguatesSamOverloads() {
        // MetaClassHelper's SAM-overload disambiguation reflects the argument CLASS's declared
        // doCall to match closure arity against the SAM's method arity (GROOVY-9881) -- it cannot
        // consult the instance. The compiler therefore instantiates the fixed-arity family member
        // (PackedClosure$FixedN) matching the literal's parameter count, restoring class-level
        // arity introspection exactly as on a generated closure class (the ActorTest/DGM
        // "Ambiguous method overloading" family).
        String src = '''import java.util.function.*
            class Api {
                static String take(Function f)   { 'fn1:' + f.apply(21) }
                static String take(BiFunction f) { 'fn2:' + f.apply(20, 1) }
            }
            class Uses {
                def go() {
                    def c1 = { x -> x * 2 }
                    def c2 = { a, b -> a + b + 21 }
                    assert c1.getClass().simpleName == 'Fixed1'
                    assert c2.getClass().simpleName == 'Fixed2'
                    [Api.take(c1), Api.take(c2)]
                }
            }'''
        assertEquals(0, closureClassCount(classNames(src, true)),
                'both closures should pack (no free names)')
        assertEquals(['fn1:42', 'fn2:42'], eval(src, 'new Uses().go()', true))
    }

    @Test
    void intersectionTypedClosuresDecline() {
        // a closure cast to an intersection type needs its generated class to declare the marker
        // interfaces (StaticTypesClosureWriter#addIntersectionMarkers); the one shared adapter
        // cannot do that per-literal, so it stays a class even with the flag on
        String src = '''import groovy.transform.CompileStatic
            @CompileStatic
            class C { Runnable make() { (Runnable & java.io.Serializable) { -> } } }'''
        assertTrue(closureClassCount(classNames(src, true)) >= 1,
                'an intersection-typed closure must stay a class')
        def r = eval(src, 'new C().make()', true)
        assertTrue(r instanceof Runnable && r instanceof Serializable,
                'the closure class must still implement both intersection interfaces')
    }

    @Test
    void packedBodyReadsProtectedSuperFieldAcrossPackages() {
        // The GROOVY-9288 shape under packing: hoisting `{ it.superField }` into b.B makes the
        // protected cross-package field directly accessible (the closure class it replaces was
        // not a subclass of a.A, so it went through the MOP), but JVMS 4.10.1.8 then demands a
        // receiver whose type is assignable to B -- the emitted cast must target B, not the
        // declaring superclass a.A, or the hoisted body fails verification.
        withFlag(true) {
            def shell = new GroovyShell()
            shell.evaluate 'package a\nclass A { protected String superField = "works" }\nassert true'
            assertEquals('works', shell.evaluate('''
                package b
                class B extends a.A {
                    @groovy.transform.CompileStatic
                    def test() { with { it.superField } }
                }
                new B().test()
            '''))
        }
    }

    // GROOVY-12666
    @Test
    void autoPackedClosureRehydratedOntoAnotherOwnerUsesIt() {
        // the flag path: a @CompileStatic closure class reads foo() and name from the rehydrated this
        // object, and throws ClassCastException for an object that is not an O; the packed body
        // kept reading them from the receiver it was created with. A body that does not use its
        // receiver keeps running against it, so rehydrating onto an unrelated object (the DSL
        // builder idiom) keeps working.
        String src = '''import groovy.transform.CompileStatic
            class Builder {}
            @CompileStatic
            class O {
                String name
                String foo() { 'foo ' + name }
                static Object attempt(Closure c, Object t) {
                    try { c.rehydrate(t, t, t).call() } catch (ClassCastException e) { 'CCE' }
                }
                List run(O b) {
                    Closure f = { -> foo() }
                    Closure n = { -> name }
                    Closure free = { -> [1, 2].collect { Integer i -> i * 2 } }
                    Closure print = { -> sprintf('%s', 'x') }
                    assert [f, n, free, print].every { it instanceof org.codehaus.groovy.runtime.PackedClosure }
                    def builder = new Builder()
                    [attempt(f, b), attempt(n, b), attempt(f, builder), attempt(n, builder),
                     attempt(free, builder), attempt(print, builder), f(), n()]
                }
            }'''
        assertEquals(['foo b', 'b', 'CCE', 'CCE', [2, 4], 'x', 'foo a', 'a'],
                eval(src, "new O(name: 'a').run(new O(name: 'b'))", true))
    }

    // GROOVY-12666
    @Test
    void syntacticallyPackedClosureRehydratedOntoAnInstanceOfItsOwnerClassUsesIt() {
        // the dynamic syntactic path packs a body with no free name, which cannot name this
        // (GROOVY-12670) but can create a nested closure, whose this object is the enclosing
        // closure's this object: for the hoisted body, its receiver. Rehydrated onto
        // another instance of the owner class, the copy hands that instance on, as the closure
        // class does
        String src = '''
            class O {
                String name
                String foo() { name }
                List run(O b) {
                    Closure c = { -> Closure n = { -> 0 }; n.getThisObject().foo() }
                    [c.rehydrate(null, b, b)(), c(), c instanceof org.codehaus.groovy.runtime.PackedClosure]
                }
            }'''
        String tail = "new O(name: 'a').run(new O(name: 'b'))"
        assertEquals(['b', 'a', false], eval(src, tail, false))
        assertEquals(['b', 'a', true], eval(src, tail, true))
    }

    // GROOVY-12666
    @Test
    void syntacticallyPackedClosureCreatedOnASubclassInstanceRehydratesOntoAnInstanceOfItsOwnerClass() {
        // created by an inherited method of a subclass instance, the closure's receiver is that
        // instance; rehydrated onto an instance of the owner class that is not a subclass instance,
        // the closure class hands the new this object to the nested closure, so the copy must too
        String src = '''
            class O {
                String name
                String foo() { name }
                List run(O b) {
                    Closure c = { -> Closure n = { -> 0 }; n.getThisObject().foo() }
                    [c.rehydrate(null, b, b)(), c(), c instanceof org.codehaus.groovy.runtime.PackedClosure]
                }
            }
            class P extends O {}'''
        String tail = "new P(name: 'p').run(new O(name: 'b'))"
        assertEquals(['b', 'p', false], eval(src, tail, false))
        assertEquals(['b', 'p', true], eval(src, tail, true))
    }

    @Test
    void directCallsLetABodyThrownInvokerInvocationExceptionThrough() {
        // no reflective step lies between the call lanes and a hoisted body, so there is nothing to
        // unwrap: like Closure.call's cached-handle path on a generated class, an
        // InvokerInvocationException the body itself throws reaches a direct caller as-is, on both
        // the call(Object) lane and the call(Object...) lane
        String src = '''import groovy.transform.CompileStatic
            import org.codehaus.groovy.runtime.InvokerInvocationException
            @CompileStatic
            class Thrower {
                List<String> go() {
                    Closure one = { Object x -> throw new InvokerInvocationException(new IOException('one')) }
                    Closure two = { Object x, Object y -> throw new InvokerInvocationException(new IOException('two')) }
                    [one.getClass().simpleName, two.getClass().simpleName,
                     kind { one.call((Object) 1) }, kind { two.call(1, 2) }]
                }
                private static String kind(Closure work) {
                    try { work.call(); 'none' } catch (Throwable t) { t.getClass().simpleName }
                }
            }'''
        def thrown = ['InvokerInvocationException', 'InvokerInvocationException']
        assertEquals(['_go_closure1', '_go_closure2'] + thrown, eval(src, 'new Thrower().go()', false))
        assertEquals(['Fixed1', 'Fixed2'] + thrown, eval(src, 'new Thrower().go()', true))
    }
}
