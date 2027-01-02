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

import groovy.transform.CompileStatic
import org.apache.groovy.lang.annotation.Incubating
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.InnerClassNode
import org.junit.jupiter.api.Test

import java.io.UncheckedIOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.StandardCharsets

import static org.junit.jupiter.api.Assertions.assertArrayEquals
import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertInstanceOf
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
    void typesAreMarkedIncubating() {
        assertTrue(ResourceOrigin.isAnnotationPresent(Incubating))
        assertTrue(CompilationResource.isAnnotationPresent(Incubating))
    }

    // GROOVY-12850
    @Test
    void unknownOriginIsEmptySingleton() {
        def unknown = ResourceOrigin.unknown()
        assertTrue(unknown.originatingClasses.isEmpty())
        assertSame(unknown, ResourceOrigin.unknown())
        assertSame(unknown, ResourceOrigin.of())
        assertSame(unknown, ResourceOrigin.of(new String[0]))
        assertSame(unknown, ResourceOrigin.of(Collections.emptyList()))
        assertSame(unknown, ResourceOrigin.ofClassNodes())
        assertSame(unknown, ResourceOrigin.ofClassNodes(new ClassNode[0]))
        assertSame(unknown, ResourceOrigin.ofClassNodes(Collections.emptyList()))
        assertSame(unknown, verifyStaticZeroArgFactories())
        assertThrows(UnsupportedOperationException) {
            unknown.originatingClasses.add('com.example.Other')
        }
        assertTrue(unknown.toString().contains('unknown'))
    }

    @CompileStatic
    private static ResourceOrigin verifyStaticZeroArgFactories() {
        def fromNames = ResourceOrigin.of()
        def fromNodes = ResourceOrigin.ofClassNodes()
        assertSame(fromNames, fromNodes)
        return fromNames
    }

    // GROOVY-12850
    @Test
    void originFromBinaryNamesCopiesAndDeduplicates() {
        def input = new ArrayList<String>(['com.example.Alpha', 'com.example.Beta', 'com.example.Alpha'])
        def origin = ResourceOrigin.of(input)
        input.add('com.example.Mutated')

        assertEquals(['com.example.Alpha', 'com.example.Beta'] as Set, origin.originatingClasses)
        assertEquals(origin, ResourceOrigin.of('com.example.Alpha', 'com.example.Beta'))
        assertThrows(UnsupportedOperationException) {
            origin.originatingClasses.add('com.example.Other')
        }
    }

    // GROOVY-12850
    @Test
    void originNormalizesInnerClassNodesToOuterPrimaryClass() {
        def outer = new ClassNode('com.example.Outer', 1, null)
        def middle = new InnerClassNode(outer, 'com.example.Outer$Middle', 1, null)
        def inner = new InnerClassNode(middle, 'com.example.Outer$Middle$Inner', 1, null)
        def redirect = inner.getPlainNodeReference()

        def origin = ResourceOrigin.ofClassNodes(inner, middle, redirect)
        def fromCollection = ResourceOrigin.ofClassNodes([inner, middle, redirect])

        assertEquals(['com.example.Outer'] as Set, origin.originatingClasses)
        assertEquals(origin, fromCollection)
    }

    // GROOVY-12850
    @Test
    void originRejectsNullOrInvalidNames() {
        assertThrows(IllegalArgumentException) { ResourceOrigin.of('') }
        assertThrows(IllegalArgumentException) { ResourceOrigin.of('   ') }
        assertThrows(IllegalArgumentException) { ResourceOrigin.of('com/example/Foo') }
        assertThrows(IllegalArgumentException) { ResourceOrigin.of('com\\example\\Foo') }
        assertThrows(NullPointerException) { ResourceOrigin.of((String[]) null) }
        assertThrows(NullPointerException) { ResourceOrigin.of((Collection<String>) null) }
        assertThrows(NullPointerException) { ResourceOrigin.of((String) null) }
        assertThrows(NullPointerException) { ResourceOrigin.ofClassNodes((ClassNode[]) null) }
        assertThrows(NullPointerException) { ResourceOrigin.ofClassNodes((Collection<ClassNode>) null) }
        assertThrows(NullPointerException) { ResourceOrigin.ofClassNodes((ClassNode) null) }
    }

    // GROOVY-12850
    @Test
    void resourceOriginEqualityHashCodeAndToString() {
        def o1 = ResourceOrigin.of('com.example.A', 'com.example.B')
        def o2 = ResourceOrigin.of('com.example.B', 'com.example.A')
        def o3 = ResourceOrigin.of('com.example.A')
        def unknown = ResourceOrigin.unknown()

        assertEquals(o1, o2)
        assertEquals(o1.hashCode(), o2.hashCode())
        assertNotEquals(o1, o3)
        assertNotEquals(o1, unknown)
        assertTrue(o1.toString().contains('com.example.A'))
    }

    // GROOVY-12850
    @Test
    void compilationResourceFactoriesOptionalOriginAndImmutability() {
        def origin = ResourceOrigin.of('com.example.Demo')
        byte[] raw = [1, 2, 3] as byte[]
        def res = new CompilationResource('META-INF/demo.bin', raw, origin)
        raw[0] = 99

        assertEquals('META-INF/demo.bin', res.path)
        assertEquals(origin, res.origin)
        assertArrayEquals([1, 2, 3] as byte[], res.bytes)

        byte[] copy = res.bytes
        copy[1] = 88
        assertArrayEquals([1, 2, 3] as byte[], res.bytes)

        def defaultRaw = new CompilationResource('META-INF/default.bin', [4, 5] as byte[])
        assertSame(ResourceOrigin.unknown(), defaultRaw.origin)
        assertArrayEquals([4, 5] as byte[], defaultRaw.bytes)

        def utf8Default = CompilationResource.ofUtf8('META-INF/services/com.example.Spi', 'com.example.Impl\n')
        assertSame(ResourceOrigin.unknown(), utf8Default.origin)
        assertEquals('com.example.Impl\n', new String(utf8Default.bytes, StandardCharsets.UTF_8))

        def utf8 = CompilationResource.ofUtf8('META-INF/services/com.example.Spi', 'com.example.Impl\n', origin)
        assertEquals(origin, utf8.origin)
        assertEquals('com.example.Impl\n', new String(utf8.bytes, StandardCharsets.UTF_8))

        def textDefault = CompilationResource.ofText('META-INF/greeting.txt', 'café', StandardCharsets.UTF_16BE)
        assertSame(ResourceOrigin.unknown(), textDefault.origin)
        assertEquals('café', new String(textDefault.bytes, StandardCharsets.UTF_16BE))

        def text = CompilationResource.ofText('META-INF/greeting.txt', 'café', StandardCharsets.UTF_16BE, origin)
        assertEquals('café', new String(text.bytes, StandardCharsets.UTF_16BE))

        def empty = CompilationResource.ofUtf8('META-INF/empty.txt', '')
        assertEquals(0, empty.bytes.length)
    }

    // GROOVY-12850
    @Test
    void compilationResourceAllowsValidRelativePaths() {
        def origin = ResourceOrigin.of('com.example.Demo')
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
        def origin = ResourceOrigin.of('com.example.Demo')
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
                'C:/Windows/evil.txt',
                'C:evil.txt',
                'c:relative.txt',
                'demo/Demo.class.',
                'demo/Demo.class ',
                'demo/Demo.class..',
                'demo/Demo.class:stream',
                'META-INF/foo.',
                'META-INF/foo ',
                'META-INF./foo',
                'META-INF /foo',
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

        assertThrows(NullPointerException) { new CompilationResource(null, new byte[0]) }
        assertThrows(NullPointerException) { new CompilationResource('a.txt', null) }
        assertThrows(NullPointerException) { new CompilationResource(null, new byte[0], origin) }
        assertThrows(NullPointerException) { new CompilationResource('a.txt', null, origin) }
        assertThrows(NullPointerException) { new CompilationResource('a.txt', new byte[0], null) }
        assertThrows(NullPointerException) { CompilationResource.ofUtf8('a.txt', null) }
        assertThrows(NullPointerException) { CompilationResource.ofUtf8('a.txt', null, origin) }
        assertThrows(NullPointerException) { CompilationResource.ofText('a.txt', 'hi', null) }
        assertThrows(NullPointerException) { CompilationResource.ofText('a.txt', 'hi', null, origin) }
    }

    // GROOVY-12850
    @Test
    void compilationResourceEqualityHashCodeAndToString() {
        def origin1 = ResourceOrigin.of('com.example.A')
        def origin2 = ResourceOrigin.of('com.example.B')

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

    // GROOVY-12925
    @Test
    void mergeServiceEntriesMethodIsMarkedIncubating() {
        assertTrue(CompilationResource.getMethod('mergeServiceEntries').isAnnotationPresent(Incubating))
    }

    // GROOVY-12925
    @Test
    void mergeServiceEntriesDeduplicatesProvidersCommentsAndLineEndingsIdempotently() {
        def merger = CompilationResource.mergeServiceEntries()
        byte[] existing = ('\uFEFF# Generated header\r\n'
                + '  com.example.JavaImpl # from javac\r\n'
                + '\r\n'
                + 'com.example.SharedImpl\r').getBytes(StandardCharsets.UTF_8)
        byte[] incoming = ('# Generated header\n'
                + 'com.example.JavaImpl\n'
                + 'com.example.SharedImpl # from groovy\n'
                + 'com.example.GroovyImpl\n'
                + '   \n').getBytes(StandardCharsets.UTF_8)

        byte[] firstMerge = merger.apply(existing, incoming)
        String expected = '# Generated header\n' +
                'com.example.JavaImpl # from javac\n' +
                'com.example.SharedImpl\n' +
                'com.example.GroovyImpl\n'
        assertEquals(expected, new String(firstMerge, StandardCharsets.UTF_8))

        // Repeated merges remain byte-for-byte idempotent (including comments)
        byte[] secondMerge = merger.apply(firstMerge, incoming)
        assertArrayEquals(firstMerge, secondMerge)
        byte[] selfMerge = merger.apply(firstMerge, firstMerge)
        assertArrayEquals(firstMerge, selfMerge)

        // Empty / blank-only inputs produce empty byte array
        byte[] blankOnly = merger.apply('  \r\n\n'.getBytes(StandardCharsets.UTF_8), '\t\r'.getBytes(StandardCharsets.UTF_8))
        assertEquals(0, blankOnly.length)

        // Multi-line license headers with repeated bare '#' lines are preserved intact and remain idempotent
        byte[] withHeader = ('#\n# Licensed under Apache 2.0\n#\ncom.example.First\n').getBytes(StandardCharsets.UTF_8)
        byte[] withSameHeader = ('#\n# Licensed under Apache 2.0\n#\ncom.example.Second\n').getBytes(StandardCharsets.UTF_8)
        byte[] mergedHeader = merger.apply(withHeader, withSameHeader)
        assertEquals('#\n# Licensed under Apache 2.0\n#\ncom.example.First\ncom.example.Second\n',
                new String(mergedHeader, StandardCharsets.UTF_8))
        assertArrayEquals(mergedHeader, merger.apply(mergedHeader, withSameHeader))
    }

    // GROOVY-12925
    @Test
    void mergeServiceEntriesRejectsNullsAndMalformedUtf8() {
        def merger = CompilationResource.mergeServiceEntries()
        byte[] valid = 'com.example.Valid\n'.getBytes(StandardCharsets.UTF_8)
        byte[] malformed = [(byte) 0xFF, (byte) 0xFE] as byte[]

        assertThrows(NullPointerException) { merger.apply(null, valid) }
        assertThrows(NullPointerException) { merger.apply(valid, null) }

        def badExisting = assertThrows(UncheckedIOException) { merger.apply(malformed, valid) }
        assertInstanceOf(CharacterCodingException, badExisting.cause)

        def badIncoming = assertThrows(UncheckedIOException) { merger.apply(valid, malformed) }
        assertInstanceOf(CharacterCodingException, badIncoming.cause)
    }
}
