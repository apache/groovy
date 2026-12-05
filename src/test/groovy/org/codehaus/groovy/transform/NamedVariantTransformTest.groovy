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

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

/**
 * Tests for the {@code @NamedVariant} transformation.
 */
final class NamedVariantTransformTest {

    private final GroovyShell shell = GroovyShell.withConfig {
        imports { star 'groovy.transform', 'org.codehaus.groovy.ast' }
    }

    @Test
    void testMethod() {
        assertScript shell, '''
            @ASTTest(phase=CANONICALIZATION, value={
                def method = node.getMethod('m', new Parameter(ClassHelper.MAP_TYPE, 'map'))
                use(org.apache.groovy.ast.tools.AnnotatedNodeUtils) {
                    assert method.isPublic()
                    assert method.isGenerated()
                    assert method.returnType == ClassHelper.int_TYPE
                }
            })
            class C {
                @NamedVariant
                int m(int n) {
                    return n
                }
            }
            assert new C().m(n:42) == 42
        '''
    }

    @Test
    void testNamedParam() {
        assertScript shell, '''
            class Animal {
                String type
                String name
            }

            @ToString(includeNames=true, includeFields=true)
            class Color {
                Integer r, g
                private Integer b
                Integer setB(Integer b) { this.b = b }
            }

            @NamedVariant
            String foo(a, @NamedParam String b2, @NamedDelegate Color shade, int c, @NamedParam(required=true) d, @NamedDelegate Animal pet) {
                "$a $b2 $c $d ${pet.type?.toUpperCase()}:$pet.name $shade"
            }

            def result = foo(b2: 'b param', g: 12, b: 42, r: 12, 'foo', 42, d:true, type: 'Dog', name: 'Rover')
            assert result == 'foo b param 42 true DOG:Rover Color(r:12, g:12, b:42)'
        '''
    }

    @Test
    void testNamedParamWithRename() {
        assertScript shell, '''
            @ToString(includeNames=true)
            class Color {
                Integer r, g, b
            }

            @NamedVariant
            String m(@NamedDelegate Color color, @NamedParam('a') int alpha) {
                return [color, alpha].join(' ')
            }

            assert m(r:1, g:2, b:3, a: 0) == 'Color(r:1, g:2, b:3) 0'
        '''
    }

    @Test
    void testNamedParamConstructor() {
        assertScript shell, '''
            @ToString(includeNames=true, includeFields=true)
            class Color {
                @NamedVariant
                Color(@NamedParam int r, @NamedParam int g, @NamedParam int b) {
                    this.r = r
                    this.g = g
                    this.b = b
                }
                private int r, g, b
            }

            assert new Color(r: 10, g: 20, b: 30).toString() == 'Color(r:10, g:20, b:30)'
        '''
    }

    @Test
    void testConstructorVisibility() {
        assertScript shell, '''
            import static groovy.transform.options.Visibility.*

            class Color {
                private int r, g, b

                @NamedVariant @VisibilityOptions(PUBLIC)
                private Color(@NamedParam int r, @NamedParam int g, @NamedParam int b) {
                    this.r = r
                    this.g = g
                    this.b = b
                }
            }

            def pubCons = Color.constructors
            assert pubCons.size() == 1
            assert pubCons[0].parameterTypes[0] == Map
        '''
    }

    @Test
    void testNamedParamInnerClass() {
        assertScript shell, '''
            class Foo {
                int adjust
                @ToString(includeNames = true)
                class Bar {
                    @NamedVariant
                    Bar(@NamedParam int x, @NamedParam int y) {
                        this.x = x + adjust
                        this.y = y + adjust
                    }
                    int x, y
                    @NamedVariant
                    def update(@NamedParam int x, @NamedParam int y) {
                        this.x = x + adjust
                        this.y = y + adjust
                    }
                }
                def makeBar() {
                    new Bar(x: 0, y: 0)
                }
            }

            def b = new Foo(adjust: 1).makeBar()
            assert b.toString() == 'Foo$Bar(x:1, y:1)'
            b.update(10, 10)
            assert b.toString() == 'Foo$Bar(x:11, y:11)'
            b.update(x:15, y:25)
            assert b.toString() == 'Foo$Bar(x:16, y:26)'
        '''
    }

    @Test
    void testGeneratedMethodsSkipped() {
        assertScript shell, '''
            class Storm { String front }
            class Switch { String back }

            @NamedVariant
            def foo(@NamedDelegate Storm storm_, @NamedDelegate Switch switch_) { storm_.front + switch_.back }
            assert foo(front: 'Hello', back: 'World') == 'HelloWorld'
        '''
    }

    @Test // GROOVY-9158, GROOVY-10497
    void testNamedParamWithDefaultArgument() {
        assertScript shell, '''import static groovy.test.GroovyAssert.shouldFail

            @NamedVariant(coerce=true)
            Map m(@NamedParam(required=true) String one, @NamedParam String two = 'X') {
                [one: one, two: two]
            }

            def map = m('1')
            assert map.one == '1'
            assert map.two == 'X'

            map = m('1', '2')
            assert map.one == '1'
            assert map.two == '2'

            map = m(one: '1')
            assert map.one == '1'
            assert map.two == 'X'

            map = m(one: '1', two: 2)
            assert map.one == '1'
            assert map.two == '2'

            shouldFail(AssertionError) {
                m([:])
            }
            shouldFail {
                m()
            }
        '''

        assertScript shell, '''import static groovy.test.GroovyAssert.shouldFail

            @NamedVariant
            def m(int one, int two = 42) {
                "$one $two"
            }

            String result = m(one:0, two:0)
            assert result == '0 0'

            shouldFail(MissingMethodException) { m(one:null) }
            shouldFail(MissingMethodException) { m(one:0, two:null) }
        '''
    }

    @Test // GROOVY-10176
    void testNamedParamWithPrimitiveValues() {
        assertScript shell, '''
            @ToString(includeNames=true)
            class Color {
                int r, g, b
            }

            @NamedVariant
            String m(Color color, int alpha = 0) {
                return [color, alpha].join(' ')
            }

            @TypeChecked
            def test() {
                m(color: new Color(r:1,g:2,b:3))
            }
            test()

            String result = m(color: new Color(r:1,g:2,b:3))
            assert result == 'Color(r:1, g:2, b:3) 0'
        '''
    }

    @Test
    void testNamedParamRequiredVersusOptional() {
        // check dynamic case
        def err = shouldFail shell, '''
            class Color {
                int r, g, b
            }

            @NamedVariant
            String m(Color color, int alpha = 0) {
                return [color, alpha].join(' ')
            }

            m(alpha: 123)
        '''
        assert err.message =~ /Missing required named argument 'color'/

        // also check static error (GROOVY-10484)
        err = shouldFail shell, '''
            class Color {
                int r, g, b
            }
            @NamedVariant
            String m(Color color, int alpha = 0) {
                return [color, alpha].join(' ')
            }
            @TypeChecked
            void test() {
                m(alpha: 123)
            }
        '''
        assert err.message =~ /required named param 'color' not found/
    }

    @Test // GROOVY-9183
    void testNamedDelegateWithPrimitiveValues() {
        assertScript shell, '''
            class Color {
                int r, g, b
            }

            @NamedVariant
            Color makeColor(@NamedDelegate Color color) {
                color
            }

            def color = makeColor(r: 128, g: 128)
            assert color.r == 128
            assert color.g == 128
            assert color.b == 0
        '''
    }

    @Test // GROOVY-10261
    void testNamedVariantWithDefaultArguments() {
        assertScript shell, '''
            @TupleConstructor(defaults=false)
            @ToString(includeNames=true)
            class Color {
                int r, g, b
            }

            @NamedVariant
            Color makeColor(int r=10, int g=20, int b=30) {
                new Color(r, g, b)
            }

            assert makeColor(r: 128, g: 128, b: 5).toString() == 'Color(r:128, g:128, b:5)'
            assert makeColor(r: 128, g: 128).toString() == 'Color(r:128, g:128, b:30)'
            assert makeColor(r: 128).toString() == 'Color(r:128, g:20, b:30)'
            assert makeColor().toString() == 'Color(r:10, g:20, b:30)'
        '''
    }

    @Test // GROOVY-10498
    void testFalsyPositionalArgumentOverridesDefaultValue() {
        assertScript shell, '''
            @ToString(includeNames=true)
            class Color {
                int r, g, b
            }

            @NamedVariant
            String m(@NamedDelegate Color color, Number alpha = 4.5) {
                return "$color $alpha"
            }

            assert m(r:1, g:2, b:3, 0.0) == 'Color(r:1, g:2, b:3) 0.0'
            assert m(r:1, g:2, b:3, 9) == 'Color(r:1, g:2, b:3) 9'
        '''
    }

    @Test // GROOVY-9183, GROOVY-10500
    void testNamedDelegateWithPropertyDefault() {
        assertScript shell, '''
            class RowMapper {
                final Settings settings

                @NamedVariant
                RowMapper(Settings settings) {
                    this.settings = settings
                }

                @NamedVariant
                static RowMapper parse(@NamedDelegate Settings settings, Reader reader) {
                    // settings missing the initializer values from properties not passed as named arguments
                    new RowMapper(settings).parseImpl(reader)
                }

                private RowMapper parseImpl(Reader source) {
                    // do work here
                    return this
                }

                @Immutable
                static class Settings {
                    String separator = ','
                    Boolean headers = true
                    Integer headersRow = 0
                    Integer firstDataRow = FIRST_DATA_ROW
                    private static final int FIRST_DATA_ROW = 1
                }
            }

            def mapper = RowMapper.parse(separator: '\t', new StringReader(''))

            assert mapper.settings.headers == true
            assert mapper.settings.headersRow == 0
            assert mapper.settings.firstDataRow == 1
        '''
    }

    @Test // GROOVY-10561
    void testDefaultArgumentReferenceToParam1() {
        assertScript shell, '''
            @NamedVariant
            String fileInSourceSet(String language = 'java', String extension = language) {
                return "$language -> .$extension"
            }

            assert fileInSourceSet() == 'java -> .java'
            assert fileInSourceSet('groovy') == 'groovy -> .groovy'
            assert fileInSourceSet(language: 'groovy') == 'groovy -> .groovy'
            assert fileInSourceSet(language: 'kotlin', extension: 'kt') == 'kotlin -> .kt'
        '''
    }

    @Test // GROOVY-10561
    void testDefaultArgumentReferenceToParam2() {
        assertScript shell, '''
            @NamedVariant
            String foo(String a = 'a', String b = a, String c = (String) a) {
                return "$a $b $c"
            }

            assert foo() == 'a a a'
            assert foo('c') == 'c c c'
            assert foo('c', 'd') == 'c d c'
            assert foo('c', 'd', 'e') == 'c d e'
        '''
    }

    @Test // GROOVY-11325
    void testDefaultArgumentReferenceToParam3() {
        assertScript shell, '''
            @NamedVariant
            String foo(String a = 'a', String b = a + 'b', String c = a + b) {
                return "$a $b $c"
            }

            assert foo() == 'a ab aab'
            assert foo('c') == 'c cb ccb'
            assert foo('c', 'd') == 'c d cd'
            assert foo('c', 'd', 'e') == 'c d e'

            assert foo(c: 'c') == 'a ab c'
            assert foo(a: 'c') == 'c cb ccb'
            assert foo(a: 'c', b: 'd') == 'c d cd'
            assert foo(a: 'c', b: 'd', c: 'e') == 'c d e'
        '''
    }

    @Test // GROOVY-10889
    void testDefaultArgumentCoerceIsPreserved() {
        assertScript shell, '''
            @NamedVariant
            Tuple2<Integer,Set<String>> createSampleData(Integer integer = 0, Set<String> strings = [] as Set) {
                Tuple.tuple(integer, strings)
            }

            def pair = createSampleData(integer: 1)
            assert pair[0] == 1
            assert pair[1] == Collections.emptySet()
        '''
    }

    @Test // GROOVY-12762
    void testDefaultArgumentVariantsOfNamedArgVariant() {
        assertScript shell, '''
            @ToString(includeNames=true)
            class Color {
                int r, g, b
            }

            @NamedVariant
            String m(@NamedDelegate Color color, Number alpha = 4.5) {
                "$color $alpha"
            }

            assert m(r:1, g:2, b:3) == 'Color(r:1, g:2, b:3) 4.5'
            assert m(r:1, g:2, b:3, 0.0) == 'Color(r:1, g:2, b:3) 0.0'
            assert m(r:1, g:2, b:3, null) == 'Color(r:1, g:2, b:3) null'

            @NamedVariant
            String q(@NamedParam String name, String suffix = 'X') {
                "$name $suffix"
            }

            assert q(name:'a') == 'a X'
            assert q(name:'a', '') == 'a '

            class K {
                String s
                @NamedVariant
                K(@NamedParam String n, int x = 3) {
                    s = "$n $x"
                }
            }

            assert new K(n:'a').s == 'a 3'
            assert new K([n:'a'], 0).s == 'a 0'
        '''
    }

    @Test // GROOVY-12762
    void testDefaultArgumentVariantClashesWithDeclaredMember() {
        def err = shouldFail shell, '''
            class W {
                String m(Map m) { 'user' }
                @NamedVariant
                String m(@NamedParam String n, int x = 3) { "$n $x" }
            }
        '''
        assert err.message.contains('Class W already has method m(java.util.Map) which duplicates a default-argument variant of the named-arg method')

        err = shouldFail shell, '''
            class K {
                K(Map m) { }
                @NamedVariant
                K(@NamedParam String n, int x = 3) { }
            }
        '''
        assert err.message.contains('Class K already has constructor K(java.util.Map) which duplicates a default-argument variant of the named-arg constructor')
    }

    @Test // GROOVY-12762
    void testDefaultArgumentReferenceToNamedDelegate() {
        for (mode in ['', '@CompileStatic']) {
            assertScript shell, """
                @ToString(includeNames=true)
                class Color {
                    int r, g, b
                }

                $mode
                class C {
                    @NamedVariant
                    String s(@NamedDelegate Color c, @NamedParam int x, @NamedParam String z = c.toString()) {
                        "\$c \$x \$z"
                    }
                    @NamedVariant
                    boolean same(@NamedDelegate Color c, @NamedParam Color d = c) {
                        c.is(d)
                    }
                }

                assert new C().s(r:1, g:2, b:3, x:5) == 'Color(r:1, g:2, b:3) 5 Color(r:1, g:2, b:3)'
                assert new C().s(r:1, g:2, b:3, x:5, z:'q') == 'Color(r:1, g:2, b:3) 5 q'
                assert new C().same(r:1, g:2, b:3)

                $mode
                class K {
                    String z
                    boolean same
                    @NamedVariant
                    K(@NamedDelegate Color c, @NamedParam String z = c.toString(), @NamedParam Color d = c, int p = 7) {
                        this.z = "\$z \$p"
                        same = c.is(d)
                    }
                }

                assert new K(r:1, g:2, b:3).z == 'Color(r:1, g:2, b:3) 7'
                assert new K([r:1, g:2, b:3], 9).z == 'Color(r:1, g:2, b:3) 9'
                assert new K(r:1, g:2, b:3).same
            """
        }
    }

    @Test // GROOVY-12762
    void testDefaultArgumentReferenceToNamedDelegateNeedsHelperConstructor() {
        def err = shouldFail shell, '''
            class Color {
                int r, g, b
            }
            class K {
                private K(Map m, Color c) { }
                @NamedVariant
                K(@NamedDelegate Color c, @NamedParam String z = c.toString()) { }
            }
        '''
        assert err.message.contains('Class K already has constructor K(java.util.Map,Color) which is needed because a default value references a @NamedDelegate parameter')
    }

    @Test // GROOVY-12762
    void testPositionalDefaultArgumentReferenceToNamedDelegate() {
        def err = shouldFail shell, '''
            class Color {
                int r, g, b
            }
            @NamedVariant
            boolean p(@NamedDelegate Color c, Color d = c) {
                c.is(d)
            }
        '''
        assert err.message.contains("The default value of positional parameter 'd' can't reference @NamedDelegate parameter 'c'.")
    }

    @Test // GROOVY-12762
    void testNestedDefaultArgumentReferenceToParam() {
        assertScript shell, '''
            @NamedVariant
            String n(@NamedParam int x, @NamedParam int y = x * 2 + 1) {
                "$x $y"
            }

            assert n(x: 5) == '5 11'
            assert n(x: 5, y: 0) == '5 0'
        '''
    }

    @Test // GROOVY-12762
    void testDefaultArgumentClosureReferenceToParam() {
        def err = shouldFail shell, '''
            @NamedVariant
            String s(@NamedParam int x, @NamedParam Closure z = { "v$x" }) {
                z()
            }
        '''
        assert err.message.contains("The default value of parameter 'z' can't reference parameter 'x' from within a closure.")

        err = shouldFail shell, '''
            @NamedVariant
            String s(@NamedParam int x, @NamedParam String z = { "v$x" }()) {
                z
            }
        '''
        assert err.message.contains("The default value of parameter 'z' can't reference parameter 'x' from within a closure.")

        assertScript shell, '''
            @NamedVariant
            String s(@NamedParam int x, @NamedParam Closure z = { 'v' }) {
                "$x ${z()}"
            }

            assert s(x: 1) == '1 v'
        '''
    }

    @Test // GROOVY-12762
    void testNamedDelegateConstructor() {
        assertScript shell, '''
            @ToString
            class Color {
                int r, g, b
            }
            class K {
                String s
                @NamedVariant
                K(@NamedDelegate Color c, @NamedParam String z = 'q') {
                    s = "$c $z"
                }
            }

            assert new K(r:1, g:2, b:3).s == 'Color(1, 2, 3) q'
        '''
    }

    @Test // GROOVY-12865
    void testRequiredAndUnknownNamedArgumentMessages() {
        for (mode in ['', '@CompileStatic']) {
            def err = shouldFail shell, AssertionError, """
                $mode
                class C {
                    @NamedVariant
                    static String m(String a, int b = 2) { a + b }
                }
                C.m([([1, 2] as int[]): 1, x: 2])
            """
            assert err.message == "Missing required named argument 'a'. Keys found: [[1, 2], x]. Expression: namedArgs.containsKey(a)"

            err = shouldFail shell, AssertionError, """
                $mode
                class C {
                    @NamedVariant
                    static String m(String a, int b = 2) { a + b }
                }
                C.m([a: 'q', ([k: 1]): 1])
            """
            assert err.message == 'Unrecognized namedArgKey: [k:1]. Expression: [a, b].contains(namedArgKey)'
        }
    }

    @Test // GROOVY-12865
    void testRequiredAndUnknownNamedArgumentMessagesWithPOJO() {
        def err = shouldFail shell, AssertionError, '''
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            class C {
                @NamedVariant
                static String m(String a, int b = 2) { a + b }
            }
            C.m([([1, 2] as int[]): 1, x: 2])
        '''
        assert err.message ==~ /Missing required named argument 'a'\. Keys found: \[\[I@\p{XDigit}+, x\]\. Expression: namedArgs\.containsKey\(a\)/

        err = shouldFail shell, AssertionError, '''
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            class C {
                @NamedVariant
                static String m(String a, int b = 2) { a + b }
            }
            C.m([a: 'q', ([k: 1]): 1])
        '''
        assert err.message == 'Unrecognized namedArgKey: {k=1}. Expression: [a, b].contains(namedArgKey)'

        assertScript shell, '''
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            class C {
                @NamedVariant
                static String m(String a, int b = 2) { a + b }
            }
            // accepted, as the String form of each key names a parameter
            C.m([a: 'q', ("${'b'}"): 3])
            C.m([a: 'q', ('b' as Character): 3])
        '''
    }
}
