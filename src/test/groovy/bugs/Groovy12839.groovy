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
import org.codehaus.groovy.runtime.GroovyCategorySupport
import org.codehaus.groovy.runtime.PackedClosure
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

import java.lang.reflect.Array
import java.util.concurrent.ConcurrentHashMap

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * A packed closure takes a single {@code List} argument as the closure class compiled from the
 * same literal does: the list itself where the signature accepts it, and otherwise its elements,
 * whatever the number of parameters. Each literal is compiled both ways and called with each
 * argument on each route; the two must give the same result or the same exception.
 */
@ResourceLock(Resources.SYSTEM_PROPERTIES)
final class Groovy12839 {

    /** Name to literal; the name starts with the kind of signature the cases below key on. */
    private static final Map<String, String> CLOSURES = [
        'one String'               : "{ String s -> 'S:' + s }",
        'one String, a capture'    : "{ String s -> cap + ':' + s }",
        'one String, two captures' : "{ String s -> cap + n + ':' + s }",
        'one String, written'      : "{ String s -> n += 1; cap + n + ':' + s }",
        'one Integer'              : "{ Integer i -> 'I:' + i }",
        'one Long'                 : "{ Long l -> 'L:' + l }",
        'one Float'                : "{ Float f -> 'F:' + f }",
        'one Double'               : "{ Double d -> 'D:' + d }",
        'one BigDecimal'           : "{ BigDecimal d -> 'BD:' + d }",
        'one Map'                  : "{ Map m -> 'M:' + m }",
        'one Runnable'             : "{ Runnable r -> 'R:' + (r != null) }",
        'one Sam'                  : "{ Sam s -> 'Sam:' + (s == null ? null : s.go()) }",
        'one LinkedList'           : "{ LinkedList l -> 'LL:' + l }",
        'one Request'              : "{ Request request -> 'Q:' + request?.path }",
        'primitive byte'           : "{ byte b -> 'b:' + b }",
        'primitive short'          : "{ short h -> 'h:' + h }",
        'primitive int'            : "{ int i -> 'i:' + i }",
        'primitive long'           : "{ long l -> 'l:' + l }",
        'primitive float'          : "{ float f -> 'f:' + f }",
        'primitive double'         : "{ double d -> 'd:' + d }",
        'primitive char'           : "{ char c -> 'c:' + c }",
        'primitive boolean'        : "{ boolean z -> 'z:' + z }",
        'one Object'               : "{ Object o -> 'O:' + o }",
        'one untyped'              : "{ o -> 'U:' + o }",
        'one implicit'             : "{ 'it:' + it }",
        'one List'                 : "{ List l -> 'L:' + l }",
        'one Collection'           : "{ Collection c -> 'C:' + c }",
        'one Iterable'             : "{ Iterable i -> 'It:' + i }",
        'one ArrayList'            : "{ ArrayList l -> 'AL:' + l }",
        'one Serializable'         : "{ Serializable s -> 'Ser:' + s }",
        'array String[]'           : "{ String[] a -> 'SA:' + (a == null ? null : a.toList()) }",
        'array String...'          : "{ String... a -> 'SV:' + (a == null ? null : a.toList()) }",
        'array Object[]'           : "{ Object[] a -> 'OA:' + (a == null ? null : a.toList()) }",
        'array Object...'          : "{ Object... a -> 'OV:' + (a == null ? null : a.toList()) }",
        'array int[]'              : "{ int[] a -> 'IA:' + (a == null ? null : a.toList()) }",
        'array List[]'             : "{ List[] a -> 'LA:' + (a == null ? null : a.toList()) }",
        'none'                     : "{ -> 'none' }",
        'two untyped'              : "{ a, b -> 'AB:' + a + '|' + b }",
        'two String'               : "{ String a, String b -> 'SS:' + a + '|' + b }",
        'two int'                  : "{ int a, int b -> 'ii:' + a + '|' + b }",
        'two BigDecimal, int'      : "{ BigDecimal d, int i -> 'BDi:' + d + '|' + i }",
        'three untyped'            : "{ a, b, c -> 'ABC:' + a + '|' + b + '|' + c }",
        'five untyped'             : "{ a, b, c, d, e -> 'U5:' + [a, b, c, d, e].join('|') }",
        'five String'              : "{ String a, String b, String c, String d, String e -> 'S5:' + [a, b, c, d, e].join('|') }",
        'rest untyped, Object...'  : "{ a, Object... b -> 'AV:' + a + '|' + (b == null ? null : b.toList()) }",
        'rest List, Object...'     : "{ List a, Object... b -> 'LV:' + a + '|' + (b == null ? null : b.toList()) }",
        'rest String, Object...'   : "{ String a, Object... b -> 'StV:' + a + '|' + (b == null ? null : b.toList()) }",
        'rest String, String...'   : "{ String a, String... b -> 'SSV:' + a + '|' + (b == null ? null : b.toList()) }",
    ]

    /** A single {@code List} argument, by name; made anew for each call (see {@link #outcomes}). */
    private static final Map<String, Closure<List>> LISTS = [
        "['four']"           : { -> ['four'] },
        '[]'                 : { -> [] },
        "['a', 'b']"         : { -> ['a', 'b'] },
        "['a', 'b', 'c']"    : { -> ['a', 'b', 'c'] },
        '[1]'                : { -> [1] },
        '[1, 2]'             : { -> [1, 2] },
        '[1L]'               : { -> [1L] },
        '[(byte) 1]'         : { -> [(byte) 1] },
        '[(short) 1]'        : { -> [(short) 1] },
        '[1.5f]'             : { -> [1.5f] },
        '[1G]'               : { -> [1G] },
        '[+infinity f]'      : { -> [Float.POSITIVE_INFINITY] },
        '[-infinity f]'      : { -> [Float.NEGATIVE_INFINITY] },
        'Float[] toArray'    : { -> new NarrowList(1.5f) },
        'Byte[] toArray'     : { -> new NarrowList((byte) 1) },
        'Character[] toArray': { -> new NarrowList((char) 'a') },
        '[1.5G]'             : { -> [1.5G] },
        '[1.5d]'             : { -> [1.5d] },
        "[(char) 'a']"       : { -> [(char) 'a'] },
        '[true]'             : { -> [true] },
        '[null]'             : { -> [null] },
        '[1, null]'          : { -> [1, null] },
        "[['a']]"            : { -> [['a']] },
        "[['a'], 'b']"       : { -> [['a'], 'b'] },
        '[[k: 1]]'           : { -> [[k: 1]] },
        '[GString]'          : { -> ["g${1}"] },
        "['a', GString]"     : { -> ['a', "g${1}"] },
        "[String[]]"         : { -> [['a'] as String[]] },
        'LinkedList'         : { -> new LinkedList(['a']) },
        'unmodifiable'       : { -> Collections.unmodifiableList(['a']) },
        'Tuple0'             : { -> new Tuple0() },
        'Tuple1'             : { -> new Tuple1('a') },
        'Tuple2'             : { -> new Tuple2('a', 'b') },
        "['a' .. 'e']"       : { -> ['a', 'b', 'c', 'd', 'e'] },
        "['a' .. 'd', GString]": { -> ['a', 'b', 'c', 'd', "g${1}"] },
        '[closure]'          : { -> [{ -> 'go' }] },
    ]

    /** A list whose {@code toArray()} is typed by its one element, as a {@code List} may type it. */
    static final class NarrowList extends AbstractList<Object> {
        private final Object element
        NarrowList(Object element) { this.element = element }
        @Override Object get(int index) { if (index != 0) throw new IndexOutOfBoundsException(); element }
        @Override int size() { 1 }
        @Override Object[] toArray() {
            Object[] array = (Object[]) Array.newInstance(element.getClass(), 1)
            array[0] = element
            array
        }
    }

    private static final List<String> ROUTES = ['callObject', 'callArray', 'dynamicCall', 'dynamicParentheses', 'dynamicDoCall']

    /** The same routes without an argument; each ignores the one it is given. */
    private static final List<String> NO_ARGUMENT_ROUTES = ['callNone', 'callArrayNone', 'dynamicCallNone', 'dynamicParenthesesNone', 'dynamicDoCallNone']

    /** The dynamic routes with the argument cast to {@code Object} at the call site. */
    private static final List<String> OBJECT_CAST_ROUTES = ['dynamicCallAsObject', 'dynamicParenthesesAsObject', 'dynamicDoCallAsObject']

    /** The dynamic routes with the argument cast to {@code String} at the call site, once or twice. */
    private static final List<String> STRING_CAST_ROUTES = ['dynamicCallAsString', 'dynamicParenthesesAsString', 'dynamicDoCallAsString',
                                                            'dynamicDoCallTwiceAsString']

    /** Routes that spread a list of arguments into the call. */
    private static final List<String> SPREAD_ROUTES = ['callSpread', 'dynamicSpread', 'dynamicDoCallSpread']

    /** Several arguments, by name; a lazy {@code GString} renders, or fails to, only when converted. */
    private static final Map<String, Closure<List>> SEVERAL = [
        "'a', 'b'"              : { -> ['a', 'b'] },
        "'a', 1"                : { -> ['a', 1] },
        "1, 'a'"                : { -> [1, 'a'] },
        "'a', 'b', 1"           : { -> ['a', 'b', 1] },
        "GString, 'b'"          : { -> ["g${1}", 'b'] },
        'GString, 1'            : { -> ["g${1}", 1] },
        "throwing GString, 'b'" : { -> ["${-> throw new IllegalStateException('render')}", 'b'] },
        'throwing GString, 1'   : { -> ["${-> throw new IllegalStateException('render')}", 1] },
        "failing GString, 'b'"  : { -> ["${-> throw new AssertionError('render')}", 'b'] },
        'failing GString, 1'    : { -> ["${-> throw new AssertionError('render')}", 1] },
    ]

    /** A single argument that is no {@code List}, by name. */
    private static final Map<String, Closure> SCALARS = [
        "'x'"     : { -> 'x' },
        '1'       : { -> 1 },
        'GString' : { -> "g${1}" },
        '[k: 1]'  : { -> [k: 1] },
        'closure' : { -> { -> 'go' } },
        '(byte) 1': { -> (byte) 1 },
        '(short) 3': { -> (short) 3 },
        '1L'      : { -> 1L },
        '1.5f'    : { -> 1.5f },
        '1.5d'    : { -> 1.5d },
        '1.5G'    : { -> 1.5G },
        '1G'      : { -> 1G },
        '2G ** 70': { -> 2G ** 70 },
        '+infinity f': { -> Float.POSITIVE_INFINITY },
        '-infinity f': { -> Float.NEGATIVE_INFINITY },
        "(char) 'a'": { -> (char) 'a' },
        'Request' : { Closure request -> request('/x') },
    ]

    /** Names of the closures whose signature takes a {@code List} argument as it stands. */
    private static final List<String> TAKE_A_LIST = ['one Object', 'one untyped', 'one implicit', 'one List', 'one Collection',
                                                     'one Iterable', 'rest untyped, Object...', 'rest List, Object...']

    /** The fixed-arity adapter family, whose metaclasses the registry keeps. */
    private static final List<Class> FAMILY = [PackedClosure.Fixed0, PackedClosure.Fixed1, PackedClosure.FixedIt, PackedClosure.Fixed2,
                                               PackedClosure.Fixed3, PackedClosure.Fixed4, PackedClosure.FixedN]

    /** Puts a category in scope; what it adds plays no part in the calls. */
    static final class PerturbingCategory {
        static String shout(String self) { self.toUpperCase() }
    }

    /** A category whose method answers a call of {@code doCall} without arguments on any closure. */
    static final class DoCallCategory {
        static Object doCall(Closure self) { 'category' }
    }

    /** A category whose methods answer calls of {@code doCall} with one or two {@code String} arguments on any closure. */
    static final class StringDoCallCategory {
        static Object doCall(Closure self, String s) { 'category:' + s }
        static Object doCall(Closure self, String a, String b) { 'category:' + a + '|' + b }
    }

    private static String source(String annotations) {
        int k = 0
        String literals = CLOSURES.collect { name, literal ->
            "Closure k${++k} = $literal; all.put('$name', k$k)"
        }.join('\n                    ')
        """
            class Request { String path }
            interface Sam { Object go() }
            $annotations
            class Literals {
                Map<String, Closure> make() {
                    String cap = 'cap'
                    int n = 0
                    Map<String, Closure> all = [:]
                    $literals
                    all
                }
            }
            @groovy.transform.CompileStatic
            class Static {
                private static final java.lang.reflect.Method CALL = Closure.getMethod('call', Object[].class)
                static Object callObject(Closure c, Object a) { c.call(a) }
                static Object callArray(Closure c, Object a) {
                    Object[] one = new Object[1]
                    one[0] = a
                    Object[] varargs = new Object[1]
                    varargs[0] = one
                    try {
                        CALL.invoke(c, varargs)
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.cause
                    }
                }
                static Object callSpread(Closure c, Object a) {
                    Object[] varargs = new Object[1]
                    varargs[0] = ((List) a).toArray()
                    try {
                        CALL.invoke(c, varargs)
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.cause
                    }
                }
                static Object callNone(Closure c, Object ignored) { c.call() }
                static Object callArrayNone(Closure c, Object ignored) {
                    Object[] varargs = new Object[1]
                    varargs[0] = new Object[0]
                    try {
                        CALL.invoke(c, varargs)
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.cause
                    }
                }
            }
            class Dynamic {
                static Object dynamicCall(Closure c, Object a) { c.call(a) }
                static Object dynamicParentheses(Closure c, Object a) { c(a) }
                static Object dynamicDoCall(Closure c, Object a) { c.doCall(a) }
                static Object dynamicCallNone(Closure c, Object ignored) { c.call() }
                static Object dynamicParenthesesNone(Closure c, Object ignored) { c() }
                static Object dynamicDoCallNone(Closure c, Object ignored) { c.doCall() }
                static Object dynamicCallAsObject(Closure c, Object a) { c.call((Object) a) }
                static Object dynamicParenthesesAsObject(Closure c, Object a) { c((Object) a) }
                static Object dynamicDoCallAsObject(Closure c, Object a) { c.doCall((Object) a) }
                static Object dynamicDoCallAsList(Closure c, Object a) { c.doCall((List) a) }
                static Object dynamicParenthesesAsGStrings(Closure c, Object a) { c((GString[]) a) }
                static Object dynamicCallAsString(Closure c, Object a) { c.call((String) a) }
                static Object dynamicParenthesesAsString(Closure c, Object a) { c((String) a) }
                static Object dynamicDoCallAsString(Closure c, Object a) { c.doCall((String) a) }
                static Object dynamicDoCallTwiceAsString(Closure c, Object a) { c.doCall((String) a, (String) a) }
                static Object dynamicSpread(Closure c, Object a) { c(*a) }
                static Object dynamicDoCallSpread(Closure c, Object a) { c.doCall(*a) }
            }
            [Literals, Static, Dynamic, { String path -> new Request(path: path) }]
        """
    }

    /** The compiled classes by mode and packing switch: each costs a compilation, so once each. */
    private static final Map<String, List> COMPILED = new ConcurrentHashMap<>()

    /** The literals, made anew from the compiled classes, and the classes that call them. */
    private static List evaluate(String annotations, boolean flag) {
        instantiate(COMPILED.computeIfAbsent("$annotations|$flag".toString()) { compile(annotations, flag) })
    }

    private static List instantiate(List compiled) {
        [((Class) compiled[0]).getDeclaredConstructor().newInstance().make(), compiled[1], compiled[2], compiled[3]]
    }

    private static List packed(String mode, String how) {
        how == 'annotation' ? evaluate("$mode @groovy.transform.PackedClosures", false) : evaluate(mode, true)
    }

    private static List compile(String annotations, boolean flag) {
        String name = CompilerConfiguration.CLOSURE_PACKING
        String previous = System.getProperty(name)
        if (flag) System.setProperty(name, 'true') else System.clearProperty(name)
        try {
            (List) new GroovyShell().evaluate(source(annotations))
        } finally {
            if (previous != null) System.setProperty(name, previous) else System.clearProperty(name)
        }
    }

    /**
     * The value returned, or the class of the exception thrown; for a {@code MissingMethodException}
     * also the arguments it reports. (Not the method: a closure class reports the name called,
     * {@code call} or {@code doCall}, and a packed closure {@code doCall}.)
     */
    private static String outcome(Closure call) {
        try {
            String.valueOf(call())
        } catch (Throwable t) {
            t instanceof MissingMethodException ? t.class.name + described(((MissingMethodException) t).arguments as List) : t.class.name
        }
    }

    /** A value as the outcomes compare it: a closure is any closure, whatever its class. */
    private static String described(Object value) {
        if (value instanceof Closure) return 'closure'
        if (value instanceof GString) return 'GString' // rendering it may be what fails
        if (value instanceof Object[]) return value.getClass().componentType.simpleName + '[]' + value.collect { described(it) }
        if (value instanceof List) return value.getClass().simpleName + value.collect { described(it) }
        value == null ? 'null' : "${value.getClass().simpleName}:${value}"
    }

    /** The outcome of every case. */
    private static Map<String, String> outcomes(List compiled, Map<String, Closure> arguments, Closure<Boolean> applies,
                                                List<String> routes, String perturbation) {
        def (Map<String, Closure> closures, Class statics, Class dynamics, Closure request) = compiled
        if (perturbation == 'instance') {
            closures.each { name, closure -> closure.metaClass = new DelegatingMetaClass(closure.metaClass) }
        }
        // in scope for the call alone: a category could answer the closures this method runs on
        Class category = [category: PerturbingCategory, 'doCall category': DoCallCategory,
                          'String doCall category': StringDoCallCategory][perturbation]
        Map<String, String> outcomes = [:]
        closures.each { name, closure ->
            arguments.each { label, make ->
                if (!applies(name, label)) return
                routes.each { route ->
                    String result = outcome { ->
                        Object argument = make.maximumNumberOfParameters == 1 ? make(request) : make()
                        Closure call = { -> (route.startsWith('call') ? statics : dynamics)."$route"(closure, argument) }
                        category == null ? call() : GroovyCategorySupport.use(category) { ->
                            assertTrue(GroovyCategorySupport.hasCategoryInCurrentThread())
                            call()
                        }
                    }
                    outcomes["$name <- $label via $route".toString()] = result.replaceAll(/@[0-9a-f]+/, '@')
                }
            }
        }
        outcomes
    }

    private static void assertSameOutcomes(String mode, String how, Map<String, Closure> arguments,
                                           Closure<Boolean> applies = { name, label -> true }, List<String> routes = ROUTES,
                                           String perturbation = null) {
        assertSameOutcomes(evaluate(mode, false), packed(mode, how), arguments, applies, routes, perturbation)
    }

    private static void assertSameOutcomes(List unpacked, List packed, Map<String, Closure> arguments, Closure<Boolean> applies,
                                           List<String> routes, String perturbation = null) {
        unpacked[0].each { name, closure -> assertFalse(closure instanceof PackedClosure, name) }
        packed[0].each { name, closure -> assertTrue(closure instanceof PackedClosure, name) }

        Map<String, String> expected = outcomes(unpacked, arguments, applies, routes, perturbation)
        Map<String, String> actual = outcomes(packed, arguments, applies, routes, perturbation)
        assertFalse(expected.isEmpty())
        List<String> differences = expected.findResults { key, value ->
            actual[key] == value ? null : "$key: closure class gives $value, packed closure gives ${actual[key]}".toString()
        }
        assertEquals([], differences)
    }

    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testSingleListArgument(String mode, String how) {
        assertSameOutcomes(mode, how, LISTS)
    }

    // what a mock framework does with a response closure: the invocation's arguments as one List
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testOneElementListForOneTypedParameter(String mode, String how) {
        def (Map<String, Closure> closures, Class statics, Class dynamics, Closure request) = packed(mode, how)
        Closure response = closures['one Request']
        assertTrue(response instanceof PackedClosure)
        assertEquals('Q:/orders', response.call([request('/orders')]))
        assertEquals('Q:/orders', response.call(request('/orders')))
        assertEquals('S:four', closures['one String'].call(['four']))
        assertEquals('cap:four', closures['one String, a capture'].call(['four']))
        assertEquals('i:4', closures['primitive int'].call([4]))
        assertEquals('L:[four]', closures['one List'].call(['four']))
        assertEquals('O:[four]', closures['one Object'].call(['four']))
        assertEquals('it:[four]', closures['one implicit'].call(['four']))
    }

    // arguments that are not a List still bind as they did
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testSingleArgumentThatIsNoList(String mode, String how) {
        // A single value that is not a list, for an array parameter, still differs between the two
        // forms in places ({ String[] a -> } called with 1 is a MissingMethodException as a class
        // and an IllegalArgumentException packed). That is not list destructuring and is left for
        // a separate issue, so array parameters are not compared here.
        assertSameOutcomes(mode, how, SCALARS) { String name, String label -> !name.startsWith('array') }
    }

    // A closure class converts a number by the route: through Closure#call by its CachedClass
    // (coerceArgument), and through a dynamic call site, which links to its doCall directly, by the
    // call site's own conversions. So a BigDecimal out of the range of a float or double is an
    // IllegalArgumentException through Closure#call and Infinity through a dynamic call site, and a
    // double for a BigDecimal is new BigDecimal('0.1') through one and new BigDecimal(0.1d) through
    // the other. A packed closure converts by the CachedClass on every route: it agrees with the
    // closure class through Closure#call, and gives that same answer from dynamic code.
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testNumberConversionIsTheSameOnEveryRoute(String mode, String how) {
        Map<String, Closure> numbers = ['1e400G': { -> 1e400G }, '0.1d': { -> 0.1d }, '1.5f': { -> 1.5f }, '2G ** 70': { -> 2G ** 70 }]
        Closure<Boolean> numeric = { String name, String label -> name.startsWith('primitive') || name in ['one Float', 'one Double', 'one BigDecimal'] }
        assertSameOutcomes(mode, how, numbers, numeric, ['callObject', 'callArray'])
        Map<String, String> packed = outcomes(packed(mode, how), numbers, numeric, ROUTES, null)
        List<String> differences = packed.findResults { key, value ->
            String viaCall = packed[key.replaceFirst(/ via \w+$/, ' via callObject')]
            value == viaCall ? null : "$key gives $value, through Closure#call $viaCall".toString()
        }
        assertEquals([], differences)
        assertEquals('BD:0.1', packed['one BigDecimal <- 0.1d via dynamicCall'])
    }

    // null binds to a parameter of a reference type and to a trailing array as the array; where
    // no signature accepts it, the two fail alike
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testSingleNullArgument(String mode, String how) {
        assertSameOutcomes(mode, how, [null: { null }])
    }

    // no argument at all: a one-parameter closure binds null where its parameter takes it, and the
    // two fail alike where it does not ({ int i -> }() is a MissingMethodException, not the
    // NullPointerException of an explicit null)
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testNoArgument(String mode, String how) {
        assertSameOutcomes(mode, how, [none: { -> null }], { name, label -> true }, NO_ARGUMENT_ROUTES)
    }

    // a perturbed meta-object protocol sends a packed closure's calls through its metaclass: a
    // category in scope, or a metaclass set on the instance, leaves every outcome as it was
    @ParameterizedTest
    @CsvSource(["'',category", "'',instance", '@groovy.transform.CompileStatic,category', '@groovy.transform.CompileStatic,instance'])
    void testPerturbedMetaObjectProtocol(String mode, String perturbation) {
        assertSameOutcomes(mode, 'annotation', LISTS + [null: { -> null }], { name, label -> true }, ROUTES, perturbation)
        assertSameOutcomes(mode, 'annotation', [none: { -> null }], { name, label -> true }, NO_ARGUMENT_ROUTES, perturbation)
    }

    // null among several arguments, where the lone-argument rules play no part
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testNullAmongSeveralArguments(String mode, String how) {
        List<Map<String, Closure>> both = [evaluate(mode, false)[0],
            (how == 'annotation' ? evaluate("$mode @groovy.transform.PackedClosures", false) : evaluate(mode, true))[0]]
        List<List<String>> outcomes = both.collect { Map<String, Closure> closures ->
            [{ closures['two int'].call(null, 1) }, { closures['two int'].call(1, null) }, { closures['two int'].call(1, 2) },
             { closures['two String'].call(null, null) }, { closures['two String'].call("g${1}", null) },
             { closures['rest String, Object...'].call(null, null) }, { closures['three untyped'].call(null, null, null) },
             // no doCall takes the null, so the call is refused before the infinity is converted
             // (which would be a NumberFormatException); the exception reports both arguments
             { closures['two BigDecimal, int'].call(Float.POSITIVE_INFINITY, null) },
             { closures['two BigDecimal, int'].call(Float.POSITIVE_INFINITY, 1) },
             { closures['five String'].call('a', 'b', 'c', 'd', 1) }].collect { Closure call -> outcome(call) }
        }
        String refused = "${MissingMethodException.name}ArrayList"
        assertEquals(["$refused[null, Integer:1]", "$refused[Integer:1, null]", 'ii:1|2', 'SS:null|null', 'SS:g1|null',
                      'StV:null|null', 'ABC:null|null|null', "$refused[Float:Infinity, null]", NumberFormatException.name,
                      "$refused[String:a, String:b, String:c, String:d, Integer:1]"]*.toString(), outcomes[0])
        assertEquals(outcomes[0], outcomes[1])
    }

    // a category method answers a call of doCall without arguments from dynamic code on a closure
    // class; it does on a packed closure too, and leaves every other call as it was
    @ParameterizedTest
    @CsvSource(["''", '@groovy.transform.CompileStatic'])
    void testCategoryDoCallMethod(String mode) {
        assertSameOutcomes(mode, 'annotation', [none: { -> null }], { name, label -> true }, NO_ARGUMENT_ROUTES, 'doCall category')
        assertSameOutcomes(mode, 'annotation', ["['four']": LISTS["['four']"], null: { -> null }], { name, label -> true }, ROUTES, 'doCall category')
        Map<String, String> packed = outcomes(packed(mode, 'annotation'), [none: { -> null }], { name, label -> name == 'primitive int' },
            ['dynamicDoCallNone'], 'doCall category')
        assertEquals(['primitive int <- none via dynamicDoCallNone': 'category'], packed)
    }

    // an argument cast at a dynamic call site is selected for by its cast type on a closure class:
    // (Object) 'x' is no String, and (Object) ['x'] is no List to destructure
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testArgumentCastAtTheCallSite(String mode, String how) {
        assertSameOutcomes(mode, how, LISTS + [null: { -> null }], { name, label -> true }, OBJECT_CAST_ROUTES)
        assertSameOutcomes(mode, how, SCALARS, { String name, String label -> !name.startsWith('array') }, OBJECT_CAST_ROUTES)
        // cast to List, a list is the argument where the signature takes a List
        assertSameOutcomes(mode, how, LISTS, { String name, String label -> name in TAKE_A_LIST }, ['dynamicDoCallAsList'])
        // and is destructured where it does not; a closure class throws a ClassCastException there,
        // casting the call site's wrapper of the argument, not the argument, to List
        def (Map<String, Closure> closures, Class statics, Class dynamics) = packed(mode, how)
        assertEquals('S:four', dynamics.dynamicDoCallAsList(closures['one String'], ['four']))
        assertEquals('AB:a|b', dynamics.dynamicDoCallAsList(closures['two untyped'], ['a', 'b']))
        assertEquals("${MissingMethodException.name}ArrayList[ArrayList[String:four]]".toString(),
            outcome { -> dynamics.dynamicDoCallAsObject(closures['one String'], ['four']) })
    }

    // with ExpandoMetaClass enabled globally every closure has one, in place of ClosureMetaClass or
    // PackedClosureMetaClass; its method selection sees a packed closure's erased doCall, and the
    // outcomes are still those of the closure class
    @ParameterizedTest
    @CsvSource(["''", '@groovy.transform.CompileStatic'])
    void testExpandoMetaClassEnabledGlobally(String mode) {
        ExpandoMetaClass.enableGlobally()
        try {
            FAMILY.each { GroovySystem.metaClassRegistry.removeMetaClass(it) }
            List unpacked = instantiate(compile(mode, false))
            List packed = instantiate(compile("$mode @groovy.transform.PackedClosures", false))
            assertTrue(GroovySystem.metaClassRegistry.getMetaClass(PackedClosure.Fixed1) instanceof ExpandoMetaClass)
            assertTrue(unpacked[0]['primitive int'].metaClass instanceof ExpandoMetaClass)
            Closure<Boolean> all = { name, label -> true }
            assertSameOutcomes(unpacked, packed, LISTS + [null: { -> null }], all, ROUTES)
            assertSameOutcomes(unpacked, packed, SCALARS, { String name, String label -> !name.startsWith('array') }, ROUTES)
            assertSameOutcomes(unpacked, packed, [none: { -> null }], all, NO_ARGUMENT_ROUTES)
            assertSameOutcomes(unpacked, packed, LISTS + [null: { -> null }], all, OBJECT_CAST_ROUTES)
            assertSameOutcomes(unpacked, packed, SCALARS, { String name, String label -> !name.startsWith('array') }, OBJECT_CAST_ROUTES)
        } finally {
            ExpandoMetaClass.disableGlobally()
            FAMILY.each { GroovySystem.metaClassRegistry.removeMetaClass(it) }
        }
    }

    // a call is taken or refused by all its arguments before any is converted, as on a closure
    // class: a later argument no doCall takes refuses the call without rendering an earlier lazy
    // GString, and a trailing array does not convert an element its component type refuses; once
    // the call is taken, what a conversion throws propagates
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testSeveralArguments(String mode, String how) {
        assertSameOutcomes(mode, how, SEVERAL, { name, label -> true }, SPREAD_ROUTES)

        int renders = 0
        GString lazy = "${-> renders += 1; 'g'}"
        Map<String, List> refused = ['two String': [lazy, 1], 'five String': ['a', 'b', 'c', lazy, 1],
                                     'rest String, String...': [lazy, 1], 'array String...': [lazy, 1]]
        [evaluate(mode, false), packed(mode, how)].each { List compiled ->
            def (Map<String, Closure> closures, Class statics, Class dynamics) = compiled
            refused.each { name, arguments ->
                SPREAD_ROUTES.each { route ->
                    String result = outcome { -> (route.startsWith('call') ? statics : dynamics)."$route"(closures[name], arguments) }
                    assertTrue(result.startsWith(MissingMethodException.name), "$name via $route: $result")
                }
            }
        }
        assertEquals(0, renders)
        def (Map<String, Closure> closures) = packed(mode, how)
        assertEquals(IllegalStateException.name, outcome { -> closures['two String'].call("${-> throw new IllegalStateException()}", 'b') })
        assertEquals(IllegalStateException.name, outcome { -> closures['one String'].call("${-> throw new IllegalStateException()}") })
        assertEquals("${MissingMethodException.name}ArrayList[String:a, Integer:1]".toString(), outcome { -> closures['array String...'].call('a', 1) })
    }

    // a category method that takes the cast argument answers the call on a closure class, and on a
    // packed closure. Left out: a closure class's own doCall(String) hides a category
    // doCall(Closure, String) of the same parameter types, which the packed adapter's erased
    // doCall(Object) does not; that difference predates closure argument adaptation
    @ParameterizedTest
    @CsvSource(["''", '@groovy.transform.CompileStatic'])
    void testCategoryDoCallMethodWithACastArgument(String mode) {
        Closure<Boolean> noTie = { String name, String label -> !(name.startsWith('one String') || name == 'two String') }
        Map<String, Closure> strings = ["'x'": { -> 'x' }, 'GString': { -> "g${1}" }]
        assertSameOutcomes(mode, 'annotation', strings, noTie, STRING_CAST_ROUTES + OBJECT_CAST_ROUTES, 'String doCall category')
        def (Map<String, Closure> closures, Class statics, Class dynamics) = packed(mode, 'annotation')
        GroovyCategorySupport.use(StringDoCallCategory) { ->
            assertEquals('category:x', dynamics.dynamicDoCallAsString(closures['one Object'], 'x'))
            assertEquals('category:x|x', dynamics.dynamicDoCallTwiceAsString(closures['two untyped'], 'x'))
        }
    }

    // a null cast to List is no list to destructure, and a list cast to List is selected for as a
    // List, which an ArrayList parameter does not take, so its elements are; a null cast to an
    // array type is that array. (Where an ArrayList parameter takes a list's elements, a closure
    // class throws the ClassCastException testArgumentCastAtTheCallSite describes.)
    @ParameterizedTest
    @CsvSource(["'',annotation", "'',property", '@groovy.transform.CompileStatic,annotation', '@groovy.transform.CompileStatic,property'])
    void testNullCastToAListOrArrayType(String mode, String how) {
        assertSameOutcomes(mode, how, [null: { -> null }], { name, label -> true }, ['dynamicDoCallAsList', 'dynamicParenthesesAsGStrings'])
        assertSameOutcomes(mode, how, LISTS, { String name, String label -> name == 'one ArrayList' && label == "['four']" }, ['dynamicDoCallAsList'])
        def (Map<String, Closure> closures, Class statics, Class dynamics) = packed(mode, how)
        assertEquals('SV:null', dynamics.dynamicParenthesesAsGStrings(closures['array String...'], null))
        assertEquals("${MissingMethodException.name}ArrayList[ArrayList[String:four]]".toString(),
            outcome { -> dynamics.dynamicDoCallAsList(closures['one ArrayList'], ['four']) })
    }

    // with ExpandoMetaClass, a methodMissing answers a call that no doCall of the literal takes by
    // its number of arguments, on a closure class and on a packed closure alike
    @ParameterizedTest
    @CsvSource(["''", '@groovy.transform.CompileStatic'])
    void testMethodMissingUnderExpandoMetaClass(String mode) {
        ExpandoMetaClass.enableGlobally()
        try {
            FAMILY.each { GroovySystem.metaClassRegistry.removeMetaClass(it) }
            List unpackedClasses = compile(mode, false), packedClasses = compile("$mode @groovy.transform.PackedClosures", false)
            Closure missing = { String name, args -> 'missing:' + name }
            instantiate(unpackedClasses)[0].each { name, Closure closure -> closure.getClass().metaClass.methodMissing = missing }
            FAMILY.each { it.metaClass.methodMissing = missing }
            List unpacked = instantiate(unpackedClasses), packed = instantiate(packedClasses)
            Closure<Boolean> one = { String name, String label -> name in ['none', 'two untyped', 'two String', 'three untyped'] }
            assertSameOutcomes(unpacked, packed, ["'x'": { -> 'x' }], one, ROUTES)
            Closure<Boolean> two = { String name, String label -> name in ['none', 'one String', 'one untyped', 'three untyped'] }
            assertSameOutcomes(unpacked, packed, ["'a', 'b'": { -> ['a', 'b'] }], two, ['dynamicSpread', 'dynamicDoCallSpread'])
            assertEquals('missing:doCall', packed[2].dynamicDoCall(packed[0]['two String'], 'x'))
        } finally {
            ExpandoMetaClass.disableGlobally()
            FAMILY.each { GroovySystem.metaClassRegistry.removeMetaClass(it) }
        }
    }
}
