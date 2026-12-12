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
package org.codehaus.groovy.runtime.callsite

import groovy.transform.CompileStatic
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.runtime.PackedClosure
import org.codehaus.groovy.runtime.wrappers.Wrapper
import org.junit.jupiter.api.Test

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * A classic call site passes an argument cast at the call site to a packed closure as the closure
 * class compiled from the same literal takes it: by its cast type.
 */
final class PackedClosureCastArgumentTest {

    private static final Map<String, String> CLOSURES = [
        'one String'  : "{ String s -> 'S:' + s }",
        'one int'     : "{ int i -> 'i:' + i }",
        'one List'    : "{ List l -> 'L:' + l }",
        'one Object'  : "{ Object o -> 'O:' + o }",
        'String...'   : "{ String... a -> 'SV:' + (a == null ? null : a.toList()) }",
        'Object...'   : "{ Object... a -> 'OV:' + (a == null ? null : a.toList()) }",
        'two String'  : "{ String a, String b -> 'SS:' + a + '|' + b }",
    ]

    private static List compile(boolean packed) {
        def config = new CompilerConfiguration()
        config.optimizationOptions[CompilerConfiguration.INVOKEDYNAMIC] = false
        int k = 0
        String literals = CLOSURES.collect { name, literal -> "Closure k${++k} = $literal; all.put('$name', k$k)" }.join('\n')
        (List) new GroovyShell(config).evaluate("""
            ${packed ? '@groovy.transform.PackedClosures' : ''}
            class Literals {
                Map<String, Closure> make() {
                    Map<String, Closure> all = [:]
                    $literals
                    all
                }
            }
            class Calls {
                static doCallAsObject(Closure c, a) { c.doCall((Object) a) }
                static callAsObject(Closure c, a) { c.call((Object) a) }
                static parenthesesAsObject(Closure c, a) { c((Object) a) }
                static parenthesesAsGStrings(Closure c, a) { c((GString[]) a) }
                static doCallAsList(Closure c, a) { c.doCall((List) a) }
            }
            [new Literals().make(), Calls]
        """)
    }

    // A MissingMethodException of a closure class reports a cast argument as the call site's
    // Wrapper of it, where a packed closure reports the value; the value is compared. (Statically
    // compiled: a Wrapper has no metaclass for dynamic code to call it through.)
    @CompileStatic
    private static String outcome(Closure call) {
        try {
            String.valueOf(call.call())
        } catch (MissingMethodException e) {
            e.getClass().name + e.arguments.toList().collect { Object argument ->
                Object value = argument instanceof Wrapper ? ((Wrapper) argument).unwrap() : argument
                value == null ? 'null' : value.getClass().simpleName + ':' + value
            }
        } catch (Throwable t) {
            t.getClass().name
        }
    }

    private static Map<String, String> outcomes(List compiled) {
        def (Map<String, Closure> closures, Class calls) = compiled
        assertTrue(calls.declaredMethods.any { it.name == '$getCallSiteArray' }, 'compiled for classic call sites')
        Map<String, String> outcomes = [:]
        closures.each { name, closure ->
            [['doCallAsObject', 'x'], ['callAsObject', 'x'], ['parenthesesAsObject', 'x'], ['doCallAsObject', null],
             ['parenthesesAsObject', null], ['doCallAsObject', ['x']], ['parenthesesAsGStrings', null],
             ['doCallAsList', null]].each { String route, Object argument ->
                outcomes["$name <- $argument via $route".toString()] = outcome { -> calls."$route"(closure, argument) }
            }
        }
        outcomes
    }

    @Test
    void testCastArgumentAtAClassicCallSite() {
        List unpacked = compile(false), packed = compile(true)
        unpacked[0].each { name, closure -> assertFalse(closure instanceof PackedClosure, name) }
        packed[0].each { name, closure -> assertTrue(closure instanceof PackedClosure, name) }
        Map<String, String> expected = outcomes(unpacked), actual = outcomes(packed)
        assertEquals([], expected.findResults { key, value ->
            actual[key] == value ? null : "$key: closure class gives $value, packed closure gives ${actual[key]}".toString()
        })
        assertEquals("${MissingMethodException.name}[String:x]".toString(), actual['one String <- x via doCallAsObject'])
        assertEquals('SV:null', actual['String... <- null via parenthesesAsGStrings'])
        assertEquals('OV:[null]', actual['Object... <- null via parenthesesAsObject'])
    }
}
