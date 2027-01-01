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

/**
 * Tests for the {@link ThreadInterrupt} AST transform that interrupt the current thread
 * instead of stubbing {@link Thread}, so they run on every JDK: {@link ThreadInterruptTest}
 * is skipped from JDK 12.
 */
final class ThreadInterruptUnstubbedTest {

    private final GroovyShell shell = GroovyShell.withConfig {
        imports {
            star 'groovy.transform'
        }
    }

    // GROOVY-12904
    @Test
    void testCopyWithOfRecord() {
        for (mode in ['AUTO', 'EMULATE']) {
            assertScript shell, """
                import static groovy.test.GroovyAssert.shouldFail

                @ThreadInterrupt(applyToAllClasses=false)
                @RecordOptions(mode=RecordTypeMode.$mode, copyWith=true)
                record Point(int x, int y) {
                    String report() {
                        "\$x, \$y"
                    }
                }

                def p = new Point(1, 2)
                Thread.currentThread().interrupt()
                try {
                    def q = p.copyWith(x: 3)
                    assert q.x() == 3 && q.y() == 2
                    shouldFail(InterruptedException) {
                        q.report()
                    }
                } finally {
                    Thread.interrupted()
                }
            """
        }
    }

    // GROOVY-12905
    @Test
    void testEnabledFalseLeavesMembersOut() {
        assertScript shell, '''
            import static groovy.test.GroovyAssert.shouldFail

            @ThreadInterrupt(applyToAllClasses=false)
            class C {
                @ThreadInterrupt(enabled=false)
                def cleanup = { 'field' }

                def work() { 'work' }

                @ThreadInterrupt(enabled=false)
                def report() {
                    int n = 0
                    for (i in 1..3) n += i
                    "report $n"
                }

                def local() {
                    @ThreadInterrupt(enabled=false)
                    def c = { 'local' }
                    c
                }
            }

            def c = new C()
            def local = c.local()
            Thread.currentThread().interrupt()
            try {
                shouldFail(InterruptedException) {
                    c.work()
                }
                Thread.currentThread().interrupt()
                assert c.report() == 'report 6'
                assert c.cleanup() == 'field'
                assert local() == 'local'
            } finally {
                Thread.interrupted()
            }
        '''
    }

    // GROOVY-12905
    @Test
    void testEnabledFalseLeavesClassOut() {
        assertScript shell, '''
            import static groovy.test.GroovyAssert.shouldFail

            @ThreadInterrupt
            class A {
                def work() { 'a' }
            }

            @ThreadInterrupt(enabled=false)
            class B {
                def work() { 'b' }
            }

            def a = new A(), b = new B()
            Thread.currentThread().interrupt()
            try {
                def thrown = null
                try {
                    a.work()
                } catch (e) {
                    thrown = e
                }
                assert thrown instanceof InterruptedException
                Thread.currentThread().interrupt()
                assert b.work() == 'b'
            } finally {
                Thread.interrupted()
            }
        '''
    }

    // GROOVY-12905
    @Test
    void testEnabledFalseOnMethodOfEmulatedRecord() {
        assertScript shell, '''
            import static groovy.test.GroovyAssert.shouldFail

            @ThreadInterrupt(applyToAllClasses=false)
            @RecordOptions(mode=RecordTypeMode.EMULATE)
            record Point(int x, int y) {
                @ThreadInterrupt(enabled=false)
                String toString() {
                    "($x, $y)"
                }
            }

            def p = new Point(1, 2)
            Thread.currentThread().interrupt()
            try {
                assert p.toString() == '(1, 2)'
                shouldFail(InterruptedException) {
                    p.hashCode()
                }
            } finally {
                Thread.interrupted()
            }
        '''
    }
}
