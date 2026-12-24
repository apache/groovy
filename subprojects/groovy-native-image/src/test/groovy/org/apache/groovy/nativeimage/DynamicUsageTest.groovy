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
package org.apache.groovy.nativeimage

import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.Phases
import org.junit.jupiter.api.Test

import java.util.function.Function

/**
 * What {@link GroovyApplicationFeature} reads from bytecode. The feature as a
 * whole is exercised by the {@code nativeRunFeature} task of tests-native.
 */
final class DynamicUsageTest {

    private static Map<String, byte[]> compile(String source, boolean indy = true) {
        def config = new CompilerConfiguration()
        config.optimizationOptions = [indy: indy]
        def unit = new CompilationUnit(config)
        unit.addSource('Probe.groovy', source)
        unit.compile(Phases.CLASS_GENERATION)
        unit.classes.collectEntries { [it.name, it.bytes] }
    }

    private static DynamicUsage scan(String source, boolean indy = true) {
        DynamicUsage.scan(compile(source, indy).Probe)
    }

    @Test
    void methodNamesOfCallSites() {
        def usage = scan '''
            def s = 'x'
            s.trim()
            s?.concat('y')
            ['a']*.length()
            def pointer = s.&indexOf
            def reference = Integer::sum
        '''
        assert usage.methodNames.containsAll(['trim', 'concat', 'length', 'indexOf', 'sum'])
        assert !('x' in usage.methodNames)
    }

    @Test
    void propertyNamesOfReadsAndWrites() {
        def usage = scan '''
            def d = new Date()
            d.time = 1
            d?.hours = 2
            [d]*.day
            println d.year
        '''
        assert usage.propertyNames.containsAll(['time', 'hours', 'day', 'year'])
    }

    @Test
    void namedArgumentsAreProperties() {
        assert 'time' in scan("new Date(time: 1)").propertyNames
    }

    @Test
    void classesConstructedAndCoercedTo() {
        def usage = scan '''
            def d = new java.awt.Point(1, 2)
            Comparator c = { a, b -> 0 }
            def f = { it } as java.util.function.Function
        '''
        assert 'java.awt.Point' in usage.classConstants
        assert usage.coercionTargets.containsAll(['java.util.Comparator', 'java.util.function.Function'])
    }

    @Test
    void namesComputedAtRunTimeAreNotFound() {
        def usage = scan '''
            def name = args[0]
            'x'."$name"()
        '''
        assert !usage.methodNames.any { it.contains('$') }
    }

    @Test
    void classicCallSites() {
        def usage = scan('''
            def s = 'x'
            s.trim()
            s.bytes
        ''', false)
        assert 'trim' in usage.methodNames
        assert 'bytes' in usage.propertyNames
    }

    @Test
    void recognisesWhatGroovyCompiled() {
        def classes = compile '''
            record Point(int x, int y) { }
            interface Shape { }
            enum Colour { RED }
            trait Named { String name }
            [1].each { println it }
        '''
        assert classes.keySet().containsAll(['Probe', 'Point', 'Shape', 'Colour', 'Named'])
        classes.each { name, bytes -> assert DynamicUsage.isCompiledByGroovy(bytes) : name }

        def javaClass = Function.getResourceAsStream('Function.class').bytes
        assert !DynamicUsage.isCompiledByGroovy(javaClass)
    }

    @Test
    void accessorsOfAProperty() {
        assert GroovyApplicationFeature.isAccessorOfAny('getTime', ['time'] as Set)
        assert GroovyApplicationFeature.isAccessorOfAny('setTime', ['time'] as Set)
        assert GroovyApplicationFeature.isAccessorOfAny('isEmpty', ['empty'] as Set)
        assert GroovyApplicationFeature.isAccessorOfAny('getURL', ['URL'] as Set)
        assert !GroovyApplicationFeature.isAccessorOfAny('time', ['time'] as Set)
        assert !GroovyApplicationFeature.isAccessorOfAny('get', ['get'] as Set)
        assert !GroovyApplicationFeature.isAccessorOfAny('getTimeZone', ['time'] as Set)
    }

    @Test
    void interfacesAClosureIsCoercedTo() {
        assert GroovyApplicationFeature.hasSingleAbstractMethod(Function)
        assert GroovyApplicationFeature.hasSingleAbstractMethod(Comparator) // equals is Object's
        assert !GroovyApplicationFeature.hasSingleAbstractMethod(List)
        assert !GroovyApplicationFeature.hasSingleAbstractMethod(Cloneable)
    }
}
