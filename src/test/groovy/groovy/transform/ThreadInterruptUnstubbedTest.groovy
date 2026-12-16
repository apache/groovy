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
}
