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
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

/**
 * A closure called with a single null argument that none of its signatures accepts throws
 * {@code MissingMethodException}, as it does for any other argument it does not accept.
 */
final class Groovy12868 {

    private static GroovyShell shell(boolean indy) {
        CompilerConfiguration config = new CompilerConfiguration()
        config.optimizationOptions.put('indy', indy)
        new GroovyShell(config)
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testLoneNullNotAccepted(boolean indy) {
        shell(indy).evaluate '''
            import static groovy.test.GroovyAssert.shouldFail

            def primitive = { int i -> 'i:' + i }
            def two = { a, b -> 'ab' }
            def none = { -> 'none' }

            shouldFail(MissingMethodException) { primitive(null) }
            shouldFail(MissingMethodException) { primitive.call(null) }
            shouldFail(MissingMethodException) { primitive.doCall(null) }
            shouldFail(MissingMethodException) { two(null) }
            shouldFail(MissingMethodException) { two.call(null) }
            shouldFail(MissingMethodException) { none(null) }
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testLoneNullAccepted(boolean indy) {
        shell(indy).evaluate '''
            def reference = { String s -> 'S:' + s }
            def untyped = { x -> 'U:' + x }
            def implicit = { 'it:' + it }

            assert reference(null) == 'S:null'
            assert untyped(null) == 'U:null'
            assert implicit(null) == 'it:null'
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testSingleListStillDestructured(boolean indy) {
        shell(indy).evaluate '''
            def two = { a, b -> "$a|$b" }
            def typed = { String s -> 'S:' + s }

            assert two([1, 2]) == '1|2'
            assert two.call([1, 2]) == '1|2'
            assert typed(['x']) == 'S:x'
        '''
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    void testNullForTrailingArray(boolean indy) {
        shell(indy).evaluate '''
            def rest = { String... x -> x == null ? 'null' : 'size ' + x.length }

            assert rest() == 'size 0'
            assert rest(null) == 'null'
            assert rest((String) null) == 'size 1'
            assert rest((String[]) null) == 'null'
        '''
    }
}
