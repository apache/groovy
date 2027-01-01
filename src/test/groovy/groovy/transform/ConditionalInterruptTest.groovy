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
package groovy.transform

import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

/**
 * Tests for the {@link ConditionalInterrupt} AST transform.
 */
final class ConditionalInterruptTest {

    private final GroovyShell shell = GroovyShell.withConfig {
        imports {
            star 'groovy.transform'
            staticMember 'groovy.test.GroovyAssert', 'shouldFail'
        }
    }

    @Test
    void testMethodIsVisited_AndExceptionMessage() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, value={ visited = true })
            class C {
                protected boolean visited
                def m() { }
            }

            def obj = new C()
            def err = shouldFail(InterruptedException) {
                obj.m()
            }
            assert obj.visited
            assert err.message == 'Execution interrupted. The following condition failed: { visited = true }'
        '''
    }

    @Test
    void testMethodIsVisitedCompileStatic() {
        assertScript shell, '''
            @CompileStatic
            @ConditionalInterrupt(applyToAllClasses=false, value={ visited = true })
            class C {
                protected boolean visited
                def m() { }
            }

            def obj = new C()
            def err = shouldFail(InterruptedException) {
                obj.m()
            }
            assert obj.visited
            assert err.message == 'Execution interrupted. The following condition failed: { visited = true }'
        '''
    }

    @Test
    void testMethodIsVisited_AndCustomExceptionMessage() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, thrown=CustomException, value={ visited = true })
            class C {
                protected boolean visited
                def m() { }
            }

            def obj = new C()
            def err = shouldFail(CustomException) {
                obj.m()
            }
            assert obj.visited
            assert err.message == 'Execution interrupted. The following condition failed: { visited = true }'
        '''
    }

    @Test
    void testStaticMethodIsNotVisited() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, value={ visited = true })
            class C {
                protected boolean visited
                static m() { }
            }

            def obj = new C()
            obj.m()

            assert !obj.visited
        '''
    }

    @Test
    void testClosureFieldIsVisited() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, value={ visited = true })
            class C {
                protected boolean visited
                def m = { -> }
            }

            def obj = new C()
            shouldFail(InterruptedException) {
                obj.m()
            }
            assert obj.visited
        '''
    }

    @Test
    void testWhileLoopVisited() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, value={ count > 5 })
            class C {
                protected int count
                def m = { ->
                    while (count < 10) {
                        count += 1
                    }
                }
            }

            def obj = new C()
            shouldFail(InterruptedException) {
                obj.m()
            }
            assert obj.count == 6
        '''
    }

    @Test
    void testForLoopVisited() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, value={ count > 5 })
            class C {
                protected int count
                def m = {
                    for (int i = 0; i < 10; i += 1) {
                        count += 1
                    }
                }
            }

            def obj = new C()
            shouldFail(InterruptedException) {
                obj.m()
            }
            assert obj.count == 6
        '''
    }

    @Test
    void testStaticClosureFieldNotVisited() {
        assertScript shell, '''
            @ConditionalInterrupt(applyToAllClasses=false, value={ visited = true })
            class C {
                protected boolean visited
                static m = { -> }
            }

            def obj = new C()
            obj.m()

            assert !obj.visited
        '''
    }

    // GROOVY-12900
    @Test
    void testRecord() {
        assertScript shell, '''
            class Helper {
                static boolean interrupt
            }

            @ConditionalInterrupt(applyToAllClasses=false, value={ Helper.interrupt })
            record Point(int x, int y) {
                String report() {
                    "$x, $y"
                }
            }

            def p = new Point(1, 2)
            assert p.toString() == 'Point[x=1, y=2]'
            assert p == new Point(1, 2)
            assert p.report() == '1, 2'

            Helper.interrupt = true
            shouldFail(InterruptedException) {
                p.report()
            }
            assert p.toString() == 'Point[x=1, y=2]'
        '''
    }

    // GROOVY-12904
    @Test
    void testCopyWithOfRecord() {
        for (mode in ['AUTO', 'EMULATE']) {
            assertScript shell, """
                class Helper {
                    static boolean interrupt
                }

                @ConditionalInterrupt(applyToAllClasses=false, value={ Helper.interrupt })
                @RecordOptions(mode=RecordTypeMode.$mode, copyWith=true)
                record Point(int x, int y) {
                    String report() {
                        "\$x, \$y"
                    }
                }

                def p = new Point(1, 2)
                Helper.interrupt = true
                def q = p.copyWith(x: 3)
                assert q.x() == 3 && q.y() == 2
                shouldFail(InterruptedException) {
                    q.report()
                }
            """
        }
    }

    @Test
    void testSharedContext() {
        assertScript shell, '''
            class Helper {
                static int i
                static def shouldInterrupt() { ++i > 1 }
            }

            @ConditionalInterrupt(applyToAllClasses=false, value={ Helper.shouldInterrupt() })
            class C {
                def m = { -> }
            }

            @ConditionalInterrupt(applyToAllClasses=false, value={ Helper.shouldInterrupt() })
            class D {
                def m() {
                    new C().m()
                }
            }

            shouldFail(InterruptedException) {
                new D().m()
            }
        '''
    }

    // GROOVY-12905
    @Test
    void testEnabledFalseLeavesMembersOut() {
        assertScript shell, '''
            import static groovy.test.GroovyAssert.shouldFail

            class Helper {
                static boolean interrupt
            }

            @ConditionalInterrupt(applyToAllClasses=false, value={ Helper.interrupt })
            class C {
                @ConditionalInterrupt(enabled=false)
                def cleanup = { 'field' }

                def work() { 'work' }

                @ConditionalInterrupt(enabled=false)
                def report() {
                    int n = 0
                    for (i in 1..3) n += i
                    "report $n"
                }

                def local() {
                    @ConditionalInterrupt(enabled=false)
                    def c = { 'local' }
                    c
                }
            }

            def c = new C()
            def local = c.local()
            Helper.interrupt = true
            try {
                shouldFail(InterruptedException) {
                    c.work()
                }
                Helper.interrupt = true
                assert c.report() == 'report 6'
                assert c.cleanup() == 'field'
                assert local() == 'local'
            } finally {
                Helper.interrupt = false
            }
        '''
    }

    // GROOVY-12905
    @Test
    void testEnabledFalseLeavesClassOut() {
        assertScript shell, '''
            import static groovy.test.GroovyAssert.shouldFail

            class Helper {
                static boolean interrupt
            }

            @ConditionalInterrupt(value={ Helper.interrupt })
            class A {
                def work() { 'a' }
            }

            @ConditionalInterrupt(enabled=false)
            class B {
                def work() { 'b' }
            }

            def a = new A(), b = new B()
            Helper.interrupt = true
            try {
                def thrown = null
                try {
                    a.work()
                } catch (e) {
                    thrown = e
                }
                assert thrown instanceof InterruptedException
                Helper.interrupt = true
                assert b.work() == 'b'
            } finally {
                Helper.interrupt = false
            }
        '''
    }

    // GROOVY-12905
    @Test
    void testEnabledFalseOnMethodOfEmulatedRecord() {
        assertScript shell, '''
            import static groovy.test.GroovyAssert.shouldFail

            class Helper {
                static boolean interrupt
            }

            @ConditionalInterrupt(applyToAllClasses=false, value={ Helper.interrupt })
            @RecordOptions(mode=RecordTypeMode.EMULATE)
            record Point(int x, int y) {
                @ConditionalInterrupt(enabled=false)
                String toString() {
                    "($x, $y)"
                }
            }

            def p = new Point(1, 2)
            Helper.interrupt = true
            try {
                assert p.toString() == '(1, 2)'
                shouldFail(InterruptedException) {
                    p.hashCode()
                }
            } finally {
                Helper.interrupt = false
            }
        '''
    }

    // GROOVY-12905
    @Test
    void testValueIsRequiredUnlessDisabled() {
        def err = shouldFail shell, '''
            @ConditionalInterrupt
            class C {}
        '''
        assert err.message.contains('@ConditionalInterrupt needs a value unless enabled is false')
    }
}
