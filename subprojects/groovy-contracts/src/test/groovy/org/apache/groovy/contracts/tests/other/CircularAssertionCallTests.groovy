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
package org.apache.groovy.contracts.tests.other

import org.apache.groovy.contracts.ClassInvariantViolation
import org.apache.groovy.contracts.PostconditionViolation
import org.apache.groovy.contracts.PreconditionViolation
import org.apache.groovy.contracts.tests.basic.BaseTestClass
import org.junit.jupiter.api.Test

import static groovy.test.GroovyAssert.shouldFail

class CircularAssertionCallTests extends BaseTestClass {

    @Test
    void detectCircularAssertionCalls() {

        def source = '''
@Contracted
package tests

import groovy.contracts.*

class A {

  @Requires({ isConditionB() })
  def isConditionA() { return false }

  @Requires({ isConditionA() })
  def isConditionB() { return true }
}
'''

        def a = create_instance_of(source)

        shouldFail PreconditionViolation, {
            a.isConditionB()
        }
    }

    @Test
    void detect_diamon_assertion_calls() {

        def source = '''
@Contracted
package tests

import groovy.contracts.*

class A {

  @Requires({ isConditionC() })
  def the_method_to_call() {}

  @Requires({ isConditionA() && isConditionB() })
  def isConditionC() {}

  @Requires({ isConditionC() })
  def isConditionA() {}

  @Requires({ isConditionC() })
  def isConditionB() {}
}
'''

        def a = create_instance_of(source)
        shouldFail PreconditionViolation, {
            a.isConditionB()
        }
    }

    // GROOVY-12844: a nested check that was refused also ended the tracking of the outer one,
    // so the next call made by the same condition was checked again, without end
    @Test
    void invariant_calls_two_checked_methods() {
        for (mode in ['', '@groovy.transform.CompileStatic']) {
            def a = new GroovyShell().evaluate '''
                import groovy.contracts.*

                %MODE
                @Invariant({ lo <= hi })
                class A {
                    private int low = 1
                    int getLo() { low }
                    int getHi() { 2 }
                    void up() { low += 1 }
                }
                new A()
            '''.replace('%MODE', mode)
            assert a.lo == 1
            a.up()
            2.times { // a violation doesn't leave the check disabled
                shouldFail(ClassInvariantViolation) { a.up() }
            }
        }
    }

    // GROOVY-12844
    @Test
    void invariant_calls_a_checked_method_twice() {
        def a = new GroovyShell().evaluate '''
            import groovy.contracts.*

            @Invariant({ m() > 0 && m() < 9 })
            class A {
                int v = 1
                int m() { v }
            }
            new A()
        '''
        assert a.m() == 1
        shouldFail(ClassInvariantViolation) { a.v = 9 }
    }

    // GROOVY-12844: both accessors generated for the trait property check the invariant
    @Test
    void invariant_reads_a_trait_property() {
        for (mode in ['', '@groovy.transform.CompileStatic']) {
            def c = new GroovyShell().evaluate '''
                import groovy.contracts.*

                trait T { Integer count }

                %MODE
                @Invariant({ count == null || count >= 0 })
                class C implements T { }
                new C()
            '''.replace('%MODE', mode)
            assert c.count == null
            c.count = 3
            assert c.count == 3
            shouldFail(ClassInvariantViolation) { c.count = -1 }
        }
    }

    // GROOVY-12844
    @Test
    void precondition_calls_its_own_method_twice() {
        def a = new GroovyShell().evaluate '''
            import groovy.contracts.*

            class A {
                @Requires({ x > 0 && m(1) == 1 && m(2) == 2 })
                int m(int x) { x }
            }
            new A()
        '''
        assert a.m(3) == 3
        2.times {
            shouldFail(PreconditionViolation) { a.m(0) }
        }
    }

    // GROOVY-12844
    @Test
    void postcondition_calls_its_own_method_twice() {
        for (modifier in ['', 'static']) {
            def a = new GroovyShell().evaluate '''
                import groovy.contracts.*

                class A {
                    @Ensures({ result > 0 && m(1) == 1 && m(2) == 2 })
                    %MODIFIER int m(int x) { x }
                }
                new A()
            '''.replace('%MODIFIER', modifier)
            assert a.m(3) == 3
            2.times {
                shouldFail(PostconditionViolation) { a.m(0) }
            }
        }
    }

    // GROOVY-12844: the new instance must not have its invariant checked, or that creates another one
    @Test
    void invariant_creates_instances_of_its_own_class() {
        for (mode in ['', '@groovy.transform.CompileStatic']) {
            def a = new GroovyShell().evaluate '''
                import groovy.contracts.*

                %MODE
                @Invariant({ v >= 0 && plus(1).v == v + 1 && plus(2).v == v + 2 })
                class A {
                    final int v
                    A(int v) { this.v = v }
                    A plus(int n) { new A(v + n) }
                }
                new A(1)
            '''.replace('%MODE', mode)
            assert a.plus(2).v == 3
            2.times {
                shouldFail(ClassInvariantViolation) { a.plus(-5) }
            }
        }
    }

    // GROOVY-12844
    @Test
    void postcondition_calls_its_method_on_another_instance() {
        for (mode in ['', '@groovy.transform.CompileStatic']) {
            def a = new GroovyShell().evaluate '''
                import groovy.contracts.*

                %MODE
                class A {
                    final int v
                    A(int v) { this.v = v }
                    @Ensures({ result.plus(-n).v == v && result.plus(n).v == v + n + n })
                    A plus(int n) { new A(n == 9 ? 0 : v + n) }
                }
                new A(1)
            '''.replace('%MODE', mode)
            assert a.plus(2).v == 3
            2.times {
                shouldFail(PostconditionViolation) { a.plus(9) }
            }
        }
    }
}
