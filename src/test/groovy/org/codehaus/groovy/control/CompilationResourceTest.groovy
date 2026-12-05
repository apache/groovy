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
package org.codehaus.groovy.control

import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.InnerClassNode
import org.junit.jupiter.api.Test

import java.nio.charset.StandardCharsets

import static org.junit.jupiter.api.Assertions.assertArrayEquals
import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNotEquals
import static org.junit.jupiter.api.Assertions.assertSame
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * Unit tests for {@link ResourceOrigin} and {@link CompilationResource}.
 */
final class CompilationResourceTest {

    // GROOVY-12850
    @Test
    void isolatingOriginFromBinaryNames() {
        def input = new ArrayList<String>(['com.example.Alpha', 'com.example.Beta', 'com.example.Alpha'])
        def origin = ResourceOrigin.isolating(input)
        input.add('com.example.Mutated')

        assertEquals(ResourceOrigin.Kind.ISOLATING, origin.kind)
        assertFalse(origin.allSources)
        assertEquals(['com.example.Alpha', 'com.example.Beta'] as Set, origin.originatingClasses)
        assertThrows(UnsupportedOperationException) {
            origin.originatingClasses.add('com.example.Other')
        }
    }

    // GROOVY-12850
    @Test
    void isolatingOriginNormalizesInnerClassNodesToOuterPrimaryClass() {
        def outer = new ClassNode('com.example.Outer', 1, null)
        def middle = new InnerClassNode(outer, 'com.example.Outer$Middle', 1, null)
        def inner = new InnerClassNode(middle, 'com.example.Outer$Middle$Inner', 1, null)
        def redirect = inner.getPlainNodeReference()

        def origin = ResourceOrigin.isolating(inner, middle, redirect)

        assertEquals(ResourceOrigin.Kind.ISOLATING, origin.kind)
        assertEquals(['com.example.Outer'] as Set, origin.originatingClasses)
    }

    // GROOVY-12850
    @Test
    void isolatingOriginRejectsEmptyNullOrInvalidNames() {
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating(new String[0]) }
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating(new ClassNode[0]) }
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating(Collections.emptyList()) }
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating('') }
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating('   ') }
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating('com/example/Foo') }
        assertThrows(IllegalArgumentException) { ResourceOrigin.isolating('com\\example\\Foo') }
        assertThrows(NullPointerException) { ResourceOrigin.isolating((String[]) null) }
        assertThrows(NullPointerException) { ResourceOrigin.isolating((ClassNode[]) null) }
        assertThrows(NullPointerException) { ResourceOrigin.isolating((Collection<String>) null) }
        assertThrows(NullPointerException) { ResourceOrigin.isolating((String) null) }
        assertThrows(NullPointerException) { ResourceOrigin.isolating((ClassNode) null) }
    }

    // GROOVY-12850
    @Test
    void aggregatingOriginsAndAggregatingAll() {
        def outer = new ClassNode('com.example.Plugin', 1, null)
        def inner = new InnerClassNode(outer, 'com.example.Plugin$Helper', 1, null)

        def fromNodes = ResourceOrigin.aggregating(inner)
        assertEquals(ResourceOrigin.Kind.AGGREGATING, fromNodes.kind)
        assertFalse(fromNodes.allSources)
        assertEquals(['com.example.Plugin'] as Set, fromNodes.originatingClasses)

        def fromStrings = ResourceOrigin.aggregating('com.example.A', 'com.example.B')
        assertEquals(ResourceOrigin.Kind.AGGREGATING, fromStrings.kind)
        assertFalse(fromStrings.allSources)
        assertEquals(['com.example.A', 'com.example.B'] as Set, fromStrings.originatingClasses)

        def emptyBounded = ResourceOrigin.aggregating(Collections.emptyList())
        assertEquals(ResourceOrigin.Kind.AGGREGATING, emptyBounded.kind)
        assertFalse(emptyBounded.allSources)
        assertTrue(emptyBounded.originatingClasses.isEmpty())

        def all = ResourceOrigin.aggregatingAll()
        assertSame(all, ResourceOrigin.aggregatingAll())
        assertEquals(ResourceOrigin.Kind.AGGREGATING, all.kind)
        assertTrue(all.allSources)
        assertTrue(all.originatingClasses.isEmpty())
    }

    // GROOVY-12850
    @Test
    void mergeOriginSemantics() {
        def isoA = ResourceOrigin.isolating('com.example.A')
        def isoA2 = ResourceOrigin.isolating('com.example.A')
        def isoB = ResourceOrigin.isolating('com.example.B')
        def aggB = ResourceOrigin.aggregating('com.example.B')
        def aggC = ResourceOrigin.aggregating('com.example.C')
        def all = ResourceOrigin.aggregatingAll()

        // Identical isolating origins remain isolating
        assertSame(isoA, isoA.merge(isoA2))
        assertEquals(ResourceOrigin.Kind.ISOLATING, isoA.merge(isoA2).kind)

        // Distinct isolating origins promote to bounded aggregating
        def isoMerged = isoA.merge(isoB)
        assertEquals(ResourceOrigin.Kind.AGGREGATING, isoMerged.kind)
        assertFalse(isoMerged.allSources)
        assertEquals(['com.example.A', 'com.example.B'] as Set, isoMerged.originatingClasses)

        // Isolating + bounded aggregating -> bounded aggregating union
        def mixed = isoA.merge(aggB)
        assertEquals(isoMerged, mixed)
        assertEquals(isoMerged, aggB.merge(isoA))

        // Bounded aggregating + bounded aggregating -> union
        def aggMerged = aggB.merge(aggC)
        assertEquals(ResourceOrigin.Kind.AGGREGATING, aggMerged.kind)
        assertFalse(aggMerged.allSources)
        assertEquals(['com.example.B', 'com.example.C'] as Set, aggMerged.originatingClasses)

        // Any merge with aggregatingAll() yields aggregatingAll()
        assertSame(all, isoA.merge(all))
        assertSame(all, all.merge(isoA))
        assertSame(all, aggB.merge(all))
        assertSame(all, all.merge(aggB))

        assertThrows(NullPointerException) { isoA.merge(null) }
    }

    // GROOVY-12850
    @Test
    void resourceOriginEqualityHashCodeAndToString() {
        def iso1 = ResourceOrigin.isolating('com.example.A', 'com.example.B')
        def iso2 = ResourceOrigin.isolating('com.example.B', 'com.example.A')
        def agg = ResourceOrigin.aggregating('com.example.A', 'com.example.B')
        def emptyAgg = ResourceOrigin.aggregating(Collections.emptyList())
        def all = ResourceOrigin.aggregatingAll()

        assertEquals(iso1, iso2)
        assertEquals(iso1.hashCode(), iso2.hashCode())
        assertNotEquals(iso1, agg)
        assertNotEquals(emptyAgg, all)
        assertTrue(iso1.toString().contains('ISOLATING'))
        assertTrue(iso1.toString().contains('com.example.A'))
        assertTrue(all.toString().contains('allSources=true'))
    }

    // GROOVY-12850
    @Test
    void compilationResourceFactoriesAndImmutability() {
        def origin = ResourceOrigin.isolating('com.example.Demo')
        byte[] raw = [1, 2, 3] as byte[]
        def res = new CompilationResource('META-INF/demo.bin', raw, origin)
        raw[0] = 99

        assertEquals('META-INF/demo.bin', res.path)
        assertEquals(origin, res.origin)
        assertArrayEquals([1, 2, 3] as byte[], res.bytes)

        byte[] copy = res.bytes
        copy[1] = 88
        assertArrayEquals([1, 2, 3] as byte[], res.bytes)

        def utf8 = CompilationResource.ofUtf8('META-INF/services/com.example.Spi', 'com.example.Impl\n', origin)
        assertEquals('com.example.Impl\n', new String(utf8.bytes, StandardCharsets.UTF_8))

        def text = CompilationResource.ofText('META-INF/greeting.txt', 'café', StandardCharsets.UTF_16BE, origin)
        assertEquals('café', new String(text.bytes, StandardCharsets.UTF_16BE))

        def empty = CompilationResource.ofUtf8('META-INF/empty.txt', '', origin)
        assertEquals(0, empty.bytes.length)
    }

    // GROOVY-12850
    @Test
    void compilationResourceAllowsValidRelativePaths() {
        def origin = ResourceOrigin.isolating('com.example.Demo')
        def validPaths = [
                'plugin.properties',
                'META-INF/services/com.example.Spi',
                'META-INF/grails/plugins/demo/plugin.yml',
                'a/.hidden/file.txt',
                'a/foo..bar.txt',
                'a/class.txt',
                'META-INF/foo.class.bak'
        ]
        for (String path : validPaths) {
            def res = CompilationResource.ofUtf8(path, 'ok', origin)
            assertEquals(path, res.path)
        }
    }

    // GROOVY-12850
    @Test
    void compilationResourceRejectsInvalidPathsAndNulls() {
        def origin = ResourceOrigin.isolating('com.example.Demo')
        def invalidPaths = [
                '',
                '/META-INF/foo',
                'META-INF/foo/',
                '/',
                'META-INF//foo',
                'META-INF\\foo',
                "META-INF/foo\0bar",
                '.',
                './foo',
                'META-INF/./foo',
                'META-INF/.',
                '..',
                '../foo',
                'META-INF/../foo',
                'META-INF/..',
                'com/example/Foo.class',
                'Foo.class',
                'Foo.CLASS',
                '.class'
        ]
        for (String badPath : invalidPaths) {
            assertThrows(IllegalArgumentException, { ->
                new CompilationResource(badPath, new byte[0], origin)
            }, "Expected invalid path to be rejected: ${badPath}")
        }

        assertThrows(NullPointerException) { new CompilationResource(null, new byte[0], origin) }
        assertThrows(NullPointerException) { new CompilationResource('a.txt', null, origin) }
        assertThrows(NullPointerException) { new CompilationResource('a.txt', new byte[0], null) }
        assertThrows(NullPointerException) { CompilationResource.ofUtf8('a.txt', null, origin) }
        assertThrows(NullPointerException) { CompilationResource.ofText('a.txt', 'hi', null, origin) }
    }

    // GROOVY-12850
    @Test
    void compilationResourceEqualityHashCodeAndToString() {
        def origin1 = ResourceOrigin.isolating('com.example.A')
        def origin2 = ResourceOrigin.isolating('com.example.B')

        def r1 = CompilationResource.ofUtf8('META-INF/a.txt', 'hello', origin1)
        def r2 = CompilationResource.ofUtf8('META-INF/a.txt', 'hello', origin1)
        def diffPath = CompilationResource.ofUtf8('META-INF/b.txt', 'hello', origin1)
        def diffBytes = CompilationResource.ofUtf8('META-INF/a.txt', 'world', origin1)
        def diffOrigin = CompilationResource.ofUtf8('META-INF/a.txt', 'hello', origin2)

        assertEquals(r1, r2)
        assertEquals(r1.hashCode(), r2.hashCode())
        assertNotEquals(r1, diffPath)
        assertNotEquals(r1, diffBytes)
        assertNotEquals(r1, diffOrigin)
        assertTrue(r1.toString().contains('META-INF/a.txt'))
        assertTrue(r1.toString().contains('size=5'))
    }
}
