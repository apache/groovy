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
package org.apache.groovy.contracts.tests.interfaces

import org.apache.groovy.contracts.PostconditionViolation
import org.apache.groovy.contracts.PreconditionViolation
import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

import javax.tools.ToolProvider

import static groovy.test.GroovyAssert.shouldFail

/**
 * Contracts on interface methods that have a body.
 */
class InterfaceDefaultMethodTests {

    private static final String DYNAMIC = ''
    private static final String STATIC = '@groovy.transform.CompileStatic'

    private static Class load(String mode, String source) {
        load(new GroovyClassLoader(), mode, source)
    }

    private static Class load(GroovyClassLoader loader, String mode, String source) {
        loader.parseClass("import groovy.contracts.*\n" + source.replace('@Mode', mode))
        loader.loadedClasses.find { it.simpleName == 'C' }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void preconditionInTermsOfAnotherMember(String mode) {
        def c = load(mode, """
            @Mode interface T {
                int getMax()
                @Requires({ x <= max }) default int m(int x) { x }
            }
            @Mode class C implements T { int getMax() { 5 } }
        """).newInstance()
        assert c.m(5) == 5
        shouldFail(PreconditionViolation) { c.m(6) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void postconditionInTermsOfAnotherMember(String mode) {
        def c = load(mode, """
            @Mode interface T {
                int getMax()
                @Ensures({ result <= getMax() }) default int m(int x) { x }
            }
            @Mode class C implements T { int getMax() { 5 } }
        """).newInstance()
        assert c.m(5) == 5
        shouldFail(PostconditionViolation) { c.m(6) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void severalContractsOnOneMethod(String mode) {
        def c = load(mode, """
            @Mode interface T {
                @Requires({ x > 0 }) @Requires({ x < 10 }) @Ensures({ result > x }) default int m(int x) { x == 5 ? 5 : x + 1 }
            }
            @Mode class C implements T { }
        """).newInstance()
        assert c.m(1) == 2
        shouldFail(PreconditionViolation) { c.m(0) }
        shouldFail(PreconditionViolation) { c.m(10) }
        shouldFail(PostconditionViolation) { c.m(5) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void oldReadsThePropertyWhateverTheImplementerStoresItIn(String mode) {
        def c = load(mode, """
            @Mode interface T {
                int getN()
                void setN(int n)
                @Ensures({ n == old.n + 1 }) default void inc(boolean twice) { setN(getN() + (twice ? 2 : 1)) }
            }
            @Mode class C implements T {
                private int v
                int getN() { v }
                void setN(int n) { v = n }
            }
        """).newInstance()
        c.inc(false)
        assert c.n == 1
        shouldFail(PostconditionViolation) { c.inc(true) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void oldOfACastABooleanPropertyASuperInterfacePropertyAndAParameter(String mode) {
        def c = load(mode, """
            @Mode interface S { int getN(); void setN(int n); boolean isOn(); void setOn(boolean on) }
            @Mode interface T extends S {
                @Ensures({ ((int) old.n) + old.x == n && on == !old.on })
                default void add(int x) { setN(getN() + x); setOn(!isOn()); x = -1 }
            }
            @Mode class C implements T { int n; boolean on }
        """).newInstance()
        c.add(3)
        assert c.n == 3 && c.on
    }

    @Test
    void oldOfAnUnknownNameIsRejected() {
        def err = shouldFail(MultipleCompilationErrorsException) {
            load(DYNAMIC, """
                interface T {
                    @Ensures({ result == old.nope }) default int m(int x) { x }
                }
            """)
        }
        assert err.message.contains('may only reference a method parameter or a property of the interface')
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void anImplementerThatOverridesIsCheckedToo(String mode) {
        def c = load(mode, """
            @Mode interface T {
                int getMax()
                @Requires({ x <= max }) @Ensures({ result >= x }) default int m(int x) { x }
            }
            @Mode class C implements T {
                int getMax() { 5 }
                int m(int x) { x == 3 ? 0 : T.super.m(x) * 2 }
            }
        """).newInstance()
        assert c.m(2) == 4
        shouldFail(PreconditionViolation) { c.m(6) }
        shouldFail(PostconditionViolation) { c.m(3) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void anInterfaceThatOverridesIsCheckedToo(String mode) {
        def c = load(mode, """
            @Mode interface S {
                int getN()
                void setN(int n)
                @Ensures({ n == old.n + 1 }) default void inc(boolean twice) { setN(getN() + 1) }
            }
            @Mode interface T extends S {
                default void inc(boolean twice) { setN(getN() + (twice ? 2 : 1)) }
            }
            @Mode class C implements T { int n }
        """).newInstance()
        c.inc(false)
        assert c.n == 1
        shouldFail(PostconditionViolation) { c.inc(true) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void twoInterfacesEachWithADefault(String mode) {
        def c = load(mode, """
            @Mode interface S { @Requires({ x > 0 }) default int s(int x) { x } }
            @Mode interface T { @Requires({ x < 0 }) default int t(int x) { x } }
            @Mode class C implements S, T { }
        """).newInstance()
        assert c.s(1) == 1 && c.t(-1) == -1
        shouldFail(PreconditionViolation) { c.s(-1) }
        shouldFail(PreconditionViolation) { c.t(1) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void staticMethod(String mode) {
        def c = load(mode, """
            @Mode interface T { @Requires({ x > 0 }) @Ensures({ result < 9 }) static int m(int x) { x } }
            @Mode class C { static int call(int x) { T.m(x) } }
        """)
        assert c.call(1) == 1
        shouldFail(PreconditionViolation) { c.call(-1) }
        shouldFail(PostconditionViolation) { c.call(9) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void lambdaImplementer(String mode) {
        def c = load(mode, """
            @Mode interface T {
                int getMax()
                @Requires({ x >= 0 }) @Ensures({ result <= max && old.max == max }) default int m(int x) { x }
            }
            @Mode class C { static int call(int x) { T t = () -> 5; t.m(x) } }
        """)
        assert c.call(1) == 1
        shouldFail(PreconditionViolation) { c.call(-1) }
        shouldFail(PostconditionViolation) { c.call(6) }
    }

    @Test
    void coercedMapImplementer() {
        def loader = new GroovyClassLoader()
        def t = loader.parseClass("""import groovy.contracts.*
            interface T {
                int getN()
                @Ensures({ old.n == n }) default int m(int x) { x }
            }
        """)
        int n = 0
        assert ([getN: { -> 1 }].asType(t)).m(1) == 1
        shouldFail(PostconditionViolation) { ([getN: { -> n++ }].asType(t)).m(1) }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void implementerCompiledSeparately(String mode) {
        def loader = new GroovyClassLoader()
        load(loader, mode, """
            @Mode interface T {
                int getMax()
                @Requires({ x >= 0 }) @Ensures({ result <= max && old.max == max }) default int m(int x) { x }
            }
        """)
        def c = load(loader, mode, '@Mode class C implements T { int getMax() { 5 } }').newInstance()
        assert c.m(1) == 1
        shouldFail(PreconditionViolation) { c.m(-1) }
        shouldFail(PostconditionViolation) { c.m(6) }
    }

    private static final String SEPARATE = '''
        @Mode interface S {
            int getN()
            void setN(int n)
            @Ensures({ n == old.n + 1 }) default void inc(boolean twice) { setN(getN() + 1) }
            @Requires({ x > 0 }) @Ensures({ result >= x }) default int m(int x) { x }
        }
    '''

    // the class loader sees only the class files of SEPARATE
    private static void withSeparatelyCompiled(String mode, Closure test) {
        File dir = File.createTempDir()
        try {
            def unit = new CompilationUnit(new CompilerConfiguration(targetDirectory: dir))
            unit.addSource('S.groovy', 'import groovy.contracts.*\n' + SEPARATE.replace('@Mode', mode))
            unit.compile()
            new GroovyClassLoader().withCloseable { loader ->
                loader.addURL(dir.toURI().toURL())
                test(loader, dir)
            }
        } finally {
            dir.deleteDir()
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void defaultOfASeparatelyCompiledInterface(String mode) {
        withSeparatelyCompiled(mode) { loader, dir ->
            def c = load(loader, mode, '@Mode class C implements S { int n }').newInstance()
            c.inc(false)
            assert c.n == 1
            shouldFail(PreconditionViolation) { c.m(0) }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void javaImplementer(String mode) {
        withSeparatelyCompiled(mode) { loader, dir ->
            def source = new File(dir, 'J.java')
            source.text = '''
                public class J implements S {
                    private int v;
                    private final boolean faulty;
                    public J(boolean faulty) { this.faulty = faulty; }
                    public int getN() { return v; }
                    public void setN(int n) { v = faulty ? n + 1 : n; }
                }
            '''
            def err = new ByteArrayOutputStream()
            def classpath = dir.path + File.pathSeparator + System.getProperty('java.class.path')
            int status = ToolProvider.systemJavaCompiler.run(null, null, err, '-proc:none', '-cp', classpath, '-d', dir.path, source.path)
            assert status == 0 : err
            def j = loader.loadClass('J')
            def c = j.newInstance(false)
            c.inc(false)
            assert c.n == 1 && c.m(1) == 1
            shouldFail(PreconditionViolation) { c.m(0) }
            shouldFail(PostconditionViolation) { j.newInstance(true).inc(false) }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void overrideOfASeparatelyCompiledInterfaceWithoutOld(String mode) {
        withSeparatelyCompiled(mode) { loader, dir ->
            def c = load(loader, mode, '''
                @Mode interface T extends S { default int m(int x) { x == 5 ? 0 : x } }
                @Mode class C implements T { int n }
            ''').newInstance()
            assert c.m(1) == 1
            shouldFail(PreconditionViolation) { c.m(0) }
            shouldFail(PostconditionViolation) { c.m(5) }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void overrideOfASeparatelyCompiledInterfaceWithOldIsAClearError(String mode) {
        withSeparatelyCompiled(mode) { loader, dir ->
            def c = load(loader, mode, '''
                @Mode interface T extends S { default void inc(boolean twice) { setN(getN() + 1) } }
                @Mode class C implements T { int n }
            ''').newInstance()
            2.times { // and contract checking recovers from it
                def err = shouldFail(IllegalStateException) { c.inc(false) }
                assert err.message.contains("'old.n' was not recorded for T.inc")
            }
            shouldFail(PreconditionViolation) { c.m(0) }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void overrideOfASeparatelyCompiledInterfaceThatUsesTheNameToo(String mode) {
        withSeparatelyCompiled(mode) { loader, dir ->
            def c = load(loader, mode, '''
                @Mode interface T extends S {
                    @Ensures({ n > old.n }) default void inc(boolean twice) { setN(getN() + (twice ? 2 : 1)) }
                }
                @Mode class C implements T { int n }
            ''').newInstance()
            c.inc(false)
            assert c.n == 1
            shouldFail(PostconditionViolation) { c.inc(true) }
        }
    }

    @Test
    void aComputedOldNameIsAClearError() {
        def c = load(DYNAMIC, '''
            interface T {
                int getN()
                @Ensures({ old['n'] == n }) default int m(int x) { x }
            }
            class C implements T { int n }
        ''').newInstance()
        def err = shouldFail(IllegalStateException) { c.m(1) }
        assert err.message.contains("'old.n' was not recorded for T.m")
    }

    @ParameterizedTest
    @ValueSource(strings = [DYNAMIC, STATIC])
    void implementerWithAClassInvariant(String mode) {
        def c = load(mode, """
            @Mode interface T { int getN(); @Requires({ x > 0 }) default int m(int x) { x } }
            @Mode @Invariant({ n >= 0 }) class C implements T { int n }
        """).newInstance()
        assert c.m(1) == 1
        shouldFail(PreconditionViolation) { c.m(-1) }
    }

    @Test
    void onlyAnInterfaceWithABodyGetsTheFlag() {
        def loader = new GroovyClassLoader()
        loader.parseClass("""import groovy.contracts.*
            interface A { @Requires({ x > 0 }) int m(int x) }
            interface D { @Requires({ x > 0 }) default int m(int x) { x } }
        """)
        def flag = { String n -> loader.loadClass(n).declaredFields.find { it.name == '$GCONTRACTS_ENABLED' } }
        assert flag('A') == null
        assert flag('D').synthetic
    }
}
