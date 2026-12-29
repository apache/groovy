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
import org.codehaus.groovy.classgen.GeneratorContext
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.function.BinaryOperator

import static org.junit.jupiter.api.Assertions.assertArrayEquals
import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNotNull
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertSame
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * Tests generated-resource staging and output on {@link CompilationUnit}.
 */
final class CompilationUnitResourceOutputTest {

    // GROOVY-12850, GROOVY-12925
    @Test
    void resourceApiMethodsAreMarkedIncubating() {
        assertTrue(CompilationUnit.getMethod('addResource', CompilationResource).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getMethod('putResource', CompilationResource).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getMethod('mergeResource', CompilationResource, BinaryOperator).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getMethod('getResource', String).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getMethod('getResources').isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getMethod('readExistingResource', String).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getDeclaredMethod('readExistingResourceBytes', String).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getDeclaredMethod('isMergedResource', String).isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getDeclaredMethod('getStagedResourcePaths').isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getDeclaredMethod('validateResourcesBeforeOutput').isAnnotationPresent(Incubating))
        assertTrue(CompilationUnit.getDeclaredMethod('writeResource', CompilationResource).isAnnotationPresent(Incubating))
    }

    // GROOVY-12850
    @Test
    void stagedResourcesAreWrittenInOutputPhaseAfterClassFiles(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def events = []
        def unit = new CompilationUnit(config) {
            @Override
            protected void writeResource(CompilationResource resource) throws IOException {
                events << 'write:' + resource.path
                // Default writeClassFile runs before resource output
                assertTrue(Files.exists(tempDir.resolve('demo/Demo.class')))
                assertFalse(Files.exists(tempDir.resolve(resource.path)))
                super.writeResource(resource)
            }
        }
        unit.addSource('Demo.groovy', 'package demo\nclass Demo {}')

        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            events << 'transform'
            unit.addResource(CompilationResource.ofUtf8(
                    'META-INF/services/demo.Spi',
                    cn.name + '\n',
                    ResourceOrigin.ofClassNodes(cn)))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.SEMANTIC_ANALYSIS)

        unit.compile(Phases.CLASS_GENERATION)
        assertEquals(1, unit.resources.size())
        assertFalse(Files.exists(tempDir.resolve('demo/Demo.class')))
        assertFalse(Files.exists(tempDir.resolve('META-INF/services/demo.Spi')))

        unit.compile(Phases.OUTPUT)
        Path resourceFile = tempDir.resolve('META-INF/services/demo.Spi')
        assertTrue(Files.exists(resourceFile))
        assertEquals('demo.Demo\n', Files.readString(resourceFile, StandardCharsets.UTF_8))
        assertEquals(['transform', 'write:META-INF/services/demo.Spi'], events)
    }

    // GROOVY-12850
    @Test
    void resourcesStagedDuringOutputPhaseAreWritten(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('OutputStage.groovy', 'package demo\nclass OutputStage {}')

        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            unit.addResource(CompilationResource.ofUtf8(
                    'META-INF/from-class-output-op.txt',
                    cn.name,
                    ResourceOrigin.ofClassNodes(cn)))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.OUTPUT)

        unit.addPhaseOperation({ SourceUnit source ->
            unit.addResource(CompilationResource.ofUtf8(
                    'META-INF/from-source-output-op.txt',
                    source.name))
            unit.addNewPhaseOperation({ SourceUnit delayed ->
                unit.addResource(CompilationResource.ofUtf8(
                        'META-INF/from-new-output-op.txt',
                        'delayed'))
            } as CompilationUnit.ISourceUnitOperation, Phases.OUTPUT)
        } as CompilationUnit.ISourceUnitOperation, Phases.OUTPUT)

        unit.compile()

        assertEquals('demo.OutputStage', Files.readString(tempDir.resolve('META-INF/from-class-output-op.txt'), StandardCharsets.UTF_8))
        assertEquals('OutputStage.groovy', Files.readString(tempDir.resolve('META-INF/from-source-output-op.txt'), StandardCharsets.UTF_8))
        assertEquals('delayed', Files.readString(tempDir.resolve('META-INF/from-new-output-op.txt'), StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void addPhaseOperationForGroovyClassRemainsUnambiguous(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def dynamicUnit = new CompilationUnit(config)
        dynamicUnit.addSource('DynamicOp.groovy', 'package demo\nclass DynamicOp {}')
        def dynamicSeen = []
        dynamicUnit.addPhaseOperation { gc ->
            dynamicSeen << gc.name
        }
        dynamicUnit.compile()
        assertEquals(['demo.DynamicOp'], dynamicSeen)

        def staticSeen = registerUntypedGroovyClassOp(tempDir)
        assertEquals(['demo.StaticOp'], staticSeen)
    }

    @CompileStatic
    private static List<String> registerUntypedGroovyClassOp(Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('StaticOp.groovy', 'package demo\nclass StaticOp {}')
        List<String> seen = []
        unit.addPhaseOperation(gc -> seen.add(gc.name))
        unit.compile()
        return seen
    }

    // GROOVY-12850
    @Test
    void checkOnlyTargetPhaseWritesNothingToDisk(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        config.setTargetPhase(Phases.CLASS_GENERATION)

        def unit = new CompilationUnit(config)
        unit.addSource('Alpha.groovy', 'package demo\nclass Alpha {}')
        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            unit.addResource(CompilationResource.ofUtf8(
                    'META-INF/check-only.txt',
                    'should not hit disk',
                    ResourceOrigin.ofClassNodes(cn)))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

        unit.compile()

        assertEquals(1, unit.resources.size())
        try (def entries = Files.list(tempDir)) {
            assertEquals(0L, entries.count())
        }
    }

    // GROOVY-12850
    @Test
    void compilationFailureBeforeOutputWritesNothingToDisk(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())

        def unit = new CompilationUnit(config)
        unit.addSource('Broken.groovy', '''\
            package demo
            import groovy.transform.CompileStatic
            @CompileStatic
            class Broken {
                int fail() { 'not an int' }
            }
            '''.stripIndent())

        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            unit.addResource(CompilationResource.ofUtf8(
                    'META-INF/broken.txt',
                    'never written',
                    ResourceOrigin.ofClassNodes(cn)))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.SEMANTIC_ANALYSIS)

        assertThrows(CompilationFailedException) {
            unit.compile()
        }

        assertEquals(1, unit.resources.size())
        try (def entries = Files.list(tempDir)) {
            assertEquals(0L, entries.count())
        }
    }

    // GROOVY-12850
    @Test
    void duplicatePathFailsFastWithAddResourceAndReplacesWithPutResource() {
        def unit = new CompilationUnit()
        def r1 = CompilationResource.ofUtf8('META-INF/dup.txt', 'v1', ResourceOrigin.of('demo.A'))
        def r2 = CompilationResource.ofUtf8('META-INF/dup.txt', 'v2', ResourceOrigin.of('demo.B'))
        def r3 = CompilationResource.ofUtf8('META-INF/other.txt', 'v3')

        unit.addResource(r1)
        assertThrows(IllegalStateException) {
            unit.addResource(r2)
        }
        assertSame(r1, unit.getResource('META-INF/dup.txt'))

        def previous = unit.putResource(r2)
        assertSame(r1, previous)
        assertSame(r2, unit.getResource('META-INF/dup.txt'))

        unit.addResource(r3)
        assertEquals([r2, r3], unit.resources)
        assertThrows(UnsupportedOperationException) {
            unit.resources.clear()
        }
        assertNull(unit.getResource('META-INF/missing.txt'))
        assertThrows(NullPointerException) { unit.addResource(null) }
        assertThrows(NullPointerException) { unit.putResource(null) }
        assertThrows(NullPointerException) { unit.getResource(null) }
    }

    // GROOVY-12850
    @Test
    void writeResourceIsNoOpWhenTargetDirectoryIsNull() {
        def config = new CompilerConfiguration()
        config.setTargetDirectory((File) null)
        def unit = new CompilationUnit(config)
        unit.addResource(CompilationResource.ofUtf8(
                'META-INF/noop-resource-should-not-exist.txt',
                'noop'))

        unit.writeResource(unit.getResource('META-INF/noop-resource-should-not-exist.txt'))

        assertFalse(Files.exists(Path.of('META-INF/noop-resource-should-not-exist.txt')))
    }

    // GROOVY-12850
    @Test
    void writeResourceIoFailureBecomesCompilationError(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())

        def msgUnit = new CompilationUnit(config) {
            @Override
            protected void writeResource(CompilationResource resource) throws IOException {
                throw new IOException('simulated resource write failure')
            }
        }
        msgUnit.addSource('IoFailMsg.groovy', 'class IoFailMsg {}')
        msgUnit.addResource(CompilationResource.ofUtf8('META-INF/fail.txt', 'data'))

        def msgThrown = assertThrows(CompilationFailedException) {
            msgUnit.compile()
        }
        assertTrue(msgThrown.message.contains('META-INF/fail.txt'))
        assertTrue(msgThrown.message.contains('simulated resource write failure'))

        def nullMsgUnit = new CompilationUnit(config) {
            @Override
            protected void writeResource(CompilationResource resource) throws IOException {
                throw new IOException()
            }
        }
        nullMsgUnit.addSource('IoFailNullMsg.groovy', 'class IoFailNullMsg {}')
        nullMsgUnit.addResource(CompilationResource.ofUtf8('META-INF/null-msg.txt', 'data'))

        def nullMsgThrown = assertThrows(CompilationFailedException) {
            nullMsgUnit.compile()
        }
        assertTrue(nullMsgThrown.message.contains('META-INF/null-msg.txt'))
        assertTrue(nullMsgThrown.message.contains('IOException'))
    }

    // GROOVY-12850
    @Test
    void writeResourceReplacesExistingFileInTargetDirectory(@TempDir Path tempDir) {
        Path existing = tempDir.resolve('META-INF/services/demo.Spi')
        Files.createDirectories(existing.parent)
        Files.writeString(existing, 'demo.Previous\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('ReplaceDemo.groovy', 'package demo\nclass ReplaceDemo {}')
        unit.addResource(CompilationResource.ofUtf8('META-INF/services/demo.Spi', 'demo.ReplaceDemo\n'))

        unit.compile()

        assertEquals('demo.ReplaceDemo\n', Files.readString(existing, StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void reusedCompilationUnitRetiresStagedResourcesAfterOutput(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)

        // Compile 1: emit META-INF/reused.txt (v1)
        unit.addSource('First.groovy', 'package reuse\nclass First {}')
        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            if (cn.name == 'reuse.First') {
                unit.addResource(CompilationResource.ofUtf8('META-INF/reused.txt', 'v1', ResourceOrigin.ofClassNodes(cn)))
            } else if (cn.name == 'reuse.Second') {
                assertNull(unit.getResource('META-INF/reused.txt'))
                unit.addResource(CompilationResource.ofUtf8('META-INF/reused.txt', 'v2', ResourceOrigin.ofClassNodes(cn)))
            }
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

        unit.compile()
        assertEquals(1, unit.resources.size())
        assertEquals('v1', Files.readString(tempDir.resolve('META-INF/reused.txt'), StandardCharsets.UTF_8))

        // Compile 2: re-registering the same path succeeds without duplicate error and writes v2
        unit.addSource('Second.groovy', 'package reuse\nclass Second {}')
        unit.compile()
        assertEquals(1, unit.resources.size())
        assertEquals('v2', Files.readString(tempDir.resolve('META-INF/reused.txt'), StandardCharsets.UTF_8))

        // Compile 3: no new resources staged -> existing file is NOT rewritten and unit.resources is empty
        Files.writeString(tempDir.resolve('META-INF/reused.txt'), 'external-update', StandardCharsets.UTF_8)
        unit.addSource('Third.groovy', 'package reuse\nclass Third {}')
        unit.compile()
        assertTrue(unit.resources.isEmpty())
        assertEquals('external-update', Files.readString(tempDir.resolve('META-INF/reused.txt'), StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void lateResourceRegistrationAfterOutputStartIsRejectedWithoutClearingFlushedResources(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())

        // Late registration inside FINALIZATION phase fails and preserves flushed resources
        def finalizationUnit = new CompilationUnit(config)
        finalizationUnit.addSource('LateFin.groovy', 'class LateFin {}')
        finalizationUnit.addResource(CompilationResource.ofUtf8('META-INF/ok.txt', 'written'))
        finalizationUnit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            finalizationUnit.addResource(CompilationResource.ofUtf8('META-INF/late.txt', 'too-late'))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.FINALIZATION)

        def finThrown = assertThrows(CompilationFailedException) {
            finalizationUnit.compile()
        }
        assertTrue(finThrown.message.contains('OUTPUT'))
        assertEquals(['META-INF/ok.txt'], finalizationUnit.resources*.path)
        assertEquals('written', Files.readString(tempDir.resolve('META-INF/ok.txt'), StandardCharsets.UTF_8))
        assertFalse(Files.exists(tempDir.resolve('META-INF/late.txt')))

        // Late registration inside OUTPUT ProgressCallback fails and preserves flushed resources
        def callbackUnit = new CompilationUnit(config)
        callbackUnit.addSource('LateCb.groovy', 'class LateCb {}')
        callbackUnit.addResource(CompilationResource.ofUtf8('META-INF/ok-cb.txt', 'written'))
        callbackUnit.setProgressCallback({ ProcessingUnit ctx, int phase ->
            if (phase == Phases.OUTPUT) {
                callbackUnit.putResource(CompilationResource.ofUtf8('META-INF/late-cb.txt', 'too-late'))
            }
        } as CompilationUnit.ProgressCallback)

        def cbThrown = assertThrows(IllegalStateException) {
            callbackUnit.compile()
        }
        assertTrue(cbThrown.message.contains('OUTPUT'))
        assertEquals(['META-INF/ok-cb.txt'], callbackUnit.resources*.path)
        assertEquals('written', Files.readString(tempDir.resolve('META-INF/ok-cb.txt'), StandardCharsets.UTF_8))
        assertFalse(Files.exists(tempDir.resolve('META-INF/late-cb.txt')))
    }

    // GROOVY-12850
    @Test
    void lateQueuedSourceDuringFinalizationReopensResourceStagingWithoutRewritingFlushedResources(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def writes = []
        def unit = new CompilationUnit(config) {
            @Override
            protected void writeResource(CompilationResource resource) throws IOException {
                writes << resource.path
                super.writeResource(resource)
            }
        }
        unit.addSource('FirstPass.groovy', 'package lateq\nclass FirstPass {}')

        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            if (cn.name == 'lateq.FirstPass') {
                unit.addResource(CompilationResource.ofUtf8('META-INF/first.txt', 'from-first'))
            } else if (cn.name == 'lateq.SecondPass') {
                unit.addResource(CompilationResource.ofUtf8('META-INF/second.txt', 'from-second'))
            }
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

        boolean queuedSecond = false
        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            if (!queuedSecond && cn.name == 'lateq.FirstPass') {
                queuedSecond = true
                unit.addSource('SecondPass.groovy', 'package lateq\nclass SecondPass {}')
            }
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.FINALIZATION)

        unit.compile()

        assertEquals(['META-INF/first.txt', 'META-INF/second.txt'], writes)
        assertEquals('from-first', Files.readString(tempDir.resolve('META-INF/first.txt'), StandardCharsets.UTF_8))
        assertEquals('from-second', Files.readString(tempDir.resolve('META-INF/second.txt'), StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void writeResourceSupportsSymlinkedOutputLayouts(@TempDir Path tempDir) {
        Path realTarget = tempDir.resolve('real-classes')
        Path linkedTarget = tempDir.resolve('linked-classes')
        Path linkedMetaInf = tempDir.resolve('linked-meta-inf')
        Files.createDirectories(realTarget)
        Files.createDirectories(linkedMetaInf)

        try {
            Files.createSymbolicLink(linkedTarget, realTarget)
            Files.createSymbolicLink(realTarget.resolve('META-INF'), linkedMetaInf)
        } catch (UnsupportedOperationException | IOException ignored) {
            Assumptions.assumeTrue(false, 'Symbolic links are not supported in this environment')
        }

        def config = new CompilerConfiguration()
        config.setTargetDirectory(linkedTarget.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('SymlinkLayout.groovy', 'class SymlinkLayout {}')
        // Root-level resource directly inside a symlinked targetDirectory
        unit.addResource(CompilationResource.ofUtf8('plugin.properties', 'root-through-symlink'))
        // Direct child of a symlinked subdirectory (immediate parent is itself a symlink)
        unit.addResource(CompilationResource.ofUtf8('META-INF/direct.txt', 'direct-through-symlink'))
        // Nested child below a symlinked subdirectory
        unit.addResource(CompilationResource.ofUtf8('META-INF/services/demo.Spi', 'nested-through-symlink'))
        unit.compile()

        assertEquals('root-through-symlink', Files.readString(realTarget.resolve('plugin.properties'), StandardCharsets.UTF_8))
        assertEquals('direct-through-symlink', Files.readString(linkedMetaInf.resolve('direct.txt'), StandardCharsets.UTF_8))
        assertEquals('nested-through-symlink', Files.readString(linkedMetaInf.resolve('services/demo.Spi'), StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void writeResourcePreservesSymlinkedTargetDirectoryWithParentTraversal(@TempDir Path tempDir) {
        Path otherSubdir = tempDir.resolve('other/subdir')
        Path otherClasses = tempDir.resolve('other/classes')
        Path buildDir = tempDir.resolve('build')
        Files.createDirectories(otherSubdir)
        Files.createDirectories(otherClasses)
        Files.createDirectories(buildDir)

        Path link = buildDir.resolve('link')
        try {
            Files.createSymbolicLink(link, otherSubdir)
        } catch (UnsupportedOperationException | IOException ignored) {
            Assumptions.assumeTrue(false, 'Symbolic links are not supported in this environment')
        }

        Path configuredTarget = link.resolve('..').resolve('classes')
        boolean resolvesThroughLink = false
        try {
            resolvesThroughLink = Files.exists(configuredTarget) && Files.isSameFile(configuredTarget, otherClasses)
        } catch (IOException ignored) {
            resolvesThroughLink = false
        }
        Assumptions.assumeTrue(resolvesThroughLink, 'Filesystem normalizes .. lexically before resolving symbolic links')

        def config = new CompilerConfiguration()
        config.setTargetDirectory(configuredTarget.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('SymlinkParentTraversal.groovy', 'class SymlinkParentTraversal {}')
        unit.addResource(CompilationResource.ofUtf8('META-INF/real.txt', 'through-symlink-parent'))
        unit.compile()

        assertEquals('through-symlink-parent', Files.readString(otherClasses.resolve('META-INF/real.txt'), StandardCharsets.UTF_8))
        assertFalse(Files.exists(buildDir.resolve('classes/META-INF/real.txt')))
    }

    // GROOVY-12925
    @Test
    void readExistingResourceHandlesDiskFilesMissingNullTargetValidationAndDirectories(@TempDir Path tempDir) {
        def nullConfig = new CompilerConfiguration()
        nullConfig.setTargetDirectory((File) null)
        def nullUnit = new CompilationUnit(nullConfig)
        assertNull(nullUnit.readExistingResource('META-INF/missing.txt'))

        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        assertNull(unit.readExistingResource('META-INF/missing.txt'))

        Path file = tempDir.resolve('META-INF/existing.txt')
        Files.createDirectories(file.parent)
        Files.writeString(file, 'hello-disk', StandardCharsets.UTF_8)

        byte[] read1 = unit.readExistingResource('META-INF/existing.txt')
        assertNotNull(read1)
        assertEquals('hello-disk', new String(read1, StandardCharsets.UTF_8))
        read1[0] = (byte) 'X'
        assertEquals('hello-disk', new String(unit.readExistingResource('META-INF/existing.txt'), StandardCharsets.UTF_8))

        Path dir = tempDir.resolve('META-INF/as-dir')
        Files.createDirectories(dir)
        assertThrows(IOException) { unit.readExistingResource('META-INF/as-dir') }

        assertThrows(NullPointerException) { unit.readExistingResource(null) }
        assertThrows(IllegalArgumentException) { unit.readExistingResource('../escape.txt') }
        assertThrows(IllegalArgumentException) { unit.readExistingResource('demo/Foo.class') }
    }

    // GROOVY-12925
    @Test
    void separateStepGMavenPlusWorkflowMergesPreExistingServicesAndIsIdempotentAcrossRebuilds(@TempDir Path tempDir) {
        // Step 1 (simulated maven-compiler-plugin): javac/AP writes META-INF/services/demo.Spi to target/classes
        Path serviceFile = tempDir.resolve('META-INF/services/demo.Spi')
        Files.createDirectories(serviceFile.parent)
        Files.writeString(serviceFile, '# Generated by AP\ndemo.JavaImpl # from javac\n', StandardCharsets.UTF_8)

        def runGroovyCompile = { List<List<String>> sources ->
            def config = new CompilerConfiguration()
            config.setTargetDirectory(tempDir.toFile())
            def unit = new CompilationUnit(config)
            for (List<String> src : sources) {
                unit.addSource(src[0], src[1])
            }
            unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
                unit.mergeResource(
                        CompilationResource.ofUtf8(
                                'META-INF/services/demo.Spi',
                                '# Generated by AP\n' + cn.name + '\n',
                                ResourceOrigin.ofClassNodes(cn)),
                        CompilationResource.mergeServiceEntries())
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.compile()
            unit
        }

        // Build 1: plain CompilationUnit reads pre-existing javac output and merges two Groovy classes
        def unit1 = runGroovyCompile([
                ['GroovyOne.groovy', 'package demo\nclass GroovyOne {}'],
                ['GroovyTwo.groovy', 'package demo\nclass GroovyTwo {}']
        ])
        String expected = '# Generated by AP\ndemo.JavaImpl # from javac\ndemo.GroovyOne\ndemo.GroovyTwo\n'
        byte[] build1Bytes = Files.readAllBytes(serviceFile)
        assertEquals(expected, new String(build1Bytes, StandardCharsets.UTF_8))
        // Merging over external disk baseline conservatively yields ResourceOrigin.unknown()
        assertEquals(ResourceOrigin.unknown(), unit1.getResource('META-INF/services/demo.Spi').origin)

        // Build 2: non-clean rebuild produces byte-for-byte identical output (idempotent, no comment growth)
        runGroovyCompile([
                ['GroovyOne.groovy', 'package demo\nclass GroovyOne {}'],
                ['GroovyTwo.groovy', 'package demo\nclass GroovyTwo {}']
        ])
        assertArrayEquals(build1Bytes, Files.readAllBytes(serviceFile))

        // Build 3: non-clean rebuild after deleting GroovyTwo preserves prior entries (documented stale behavior)
        runGroovyCompile([
                ['GroovyOne.groovy', 'package demo\nclass GroovyOne {}']
        ])
        assertArrayEquals(build1Bytes, Files.readAllBytes(serviceFile))
    }

    // GROOVY-12925
    @Test
    void mergeResourceStagedOnlyUnionsOriginsAndFoldsPreviewWithoutReadingDisk(@TempDir Path tempDir) {
        Path preExisting = tempDir.resolve('META-INF/services/demo.StagedSpi')
        Files.createDirectories(preExisting.parent)
        Files.writeString(preExisting, 'demo.ExternalDisk\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('A.groovy', 'package demo\nclass A {}')
        unit.addSource('B.groovy', 'package demo\nclass B {}')

        // Staged-only merges on a brand-new path (no external file)
        unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.PureGroovy', 'demo.A\n', ResourceOrigin.of('demo.A')),
                CompilationResource.mergeServiceEntries())
        unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.PureGroovy', 'demo.B\n', ResourceOrigin.of('demo.B')),
                CompilationResource.mergeServiceEntries())

        // Staged merge on a path that ALSO exists on disk: getResource before OUTPUT must NOT read disk
        unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.StagedSpi', 'demo.A\n', ResourceOrigin.of('demo.A')),
                CompilationResource.mergeServiceEntries())
        unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.StagedSpi', 'demo.B\n', ResourceOrigin.of('demo.B')),
                CompilationResource.mergeServiceEntries())

        // Staged merge where one contributor has unknown origin -> stays unknown
        unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.MixedOrigin', 'demo.A\n', ResourceOrigin.of('demo.A')),
                CompilationResource.mergeServiceEntries())
        unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.MixedOrigin', 'demo.Anon\n', ResourceOrigin.unknown()),
                CompilationResource.mergeServiceEntries())

        // Preview before OUTPUT: staged contributions folded without external disk baseline
        def preFlushPure = unit.getResource('META-INF/services/demo.PureGroovy')
        assertEquals('demo.A\ndemo.B\n', new String(preFlushPure.bytes, StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.of('demo.A', 'demo.B'), preFlushPure.origin)

        def preFlushDisk = unit.getResource('META-INF/services/demo.StagedSpi')
        assertEquals('demo.A\ndemo.B\n', new String(preFlushDisk.bytes, StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.of('demo.A', 'demo.B'), preFlushDisk.origin)

        assertEquals(ResourceOrigin.unknown(), unit.getResource('META-INF/services/demo.MixedOrigin').origin)

        unit.compile()

        // After OUTPUT: PureGroovy kept unioned origin; StagedSpi merged disk baseline and became unknown()
        assertEquals('demo.A\ndemo.B\n', Files.readString(tempDir.resolve('META-INF/services/demo.PureGroovy'), StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.of('demo.A', 'demo.B'), unit.getResource('META-INF/services/demo.PureGroovy').origin)

        assertEquals('demo.ExternalDisk\ndemo.A\ndemo.B\n', Files.readString(preExisting, StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.unknown(), unit.getResource('META-INF/services/demo.StagedSpi').origin)
    }

    // GROOVY-12925
    @Test
    void mergeResourceInteractionsWithAddPutNullResultMalformedUtf8AndReentrancy(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())

        // addResource after mergeResource throws; putResource replaces and revokes merge opt-in
        def unit = new CompilationUnit(config)
        def m1 = CompilationResource.ofUtf8('META-INF/interact.txt', 'a\n', ResourceOrigin.of('demo.A'))
        def m2 = CompilationResource.ofUtf8('META-INF/interact.txt', 'b\n', ResourceOrigin.of('demo.B'))
        def rep = CompilationResource.ofUtf8('META-INF/interact.txt', 'replaced\n', ResourceOrigin.of('demo.C'))
        unit.mergeResource(m1, CompilationResource.mergeServiceEntries())
        assertTrue(unit.isMergedResource('META-INF/interact.txt'))
        assertThrows(IllegalStateException) { unit.addResource(m2) }
        unit.mergeResource(m2, CompilationResource.mergeServiceEntries())
        def prior = unit.putResource(rep)
        assertEquals('a\nb\n', new String(prior.bytes, StandardCharsets.UTF_8))
        assertFalse(unit.isMergedResource('META-INF/interact.txt'))
        assertSame(rep, unit.getResource('META-INF/interact.txt'))

        assertThrows(NullPointerException) { unit.mergeResource(null, CompilationResource.mergeServiceEntries()) }
        assertThrows(NullPointerException) { unit.mergeResource(m1, null) }

        // Merger returning null fails compilation without writing any resource
        def nullMergerUnit = new CompilationUnit(config)
        nullMergerUnit.addSource('NullMerge.groovy', 'class NullMerge {}')
        nullMergerUnit.addResource(CompilationResource.ofUtf8('META-INF/ok-not-written.txt', 'ok'))
        nullMergerUnit.mergeResource(CompilationResource.ofUtf8('META-INF/bad-merge.txt', 'a'), { a, b -> null } as BinaryOperator<byte[]>)
        nullMergerUnit.mergeResource(CompilationResource.ofUtf8('META-INF/bad-merge.txt', 'b'), { a, b -> null } as BinaryOperator<byte[]>)
        def nullThrown = assertThrows(CompilationFailedException) { nullMergerUnit.compile() }
        assertTrue(nullThrown.message.contains('META-INF/bad-merge.txt'))
        assertFalse(Files.exists(tempDir.resolve('META-INF/ok-not-written.txt')))

        // Malformed UTF-8 on disk fails mergeServiceEntries cleanly without writing other staged resources
        Path malformed = tempDir.resolve('META-INF/services/demo.Malformed')
        Files.createDirectories(malformed.parent)
        Files.write(malformed, [(byte) 0xFF, (byte) 0xFE] as byte[])
        def badUtf8Unit = new CompilationUnit(config)
        badUtf8Unit.addSource('BadUtf8.groovy', 'class BadUtf8 {}')
        badUtf8Unit.addResource(CompilationResource.ofUtf8('META-INF/other-not-written.txt', 'ok'))
        badUtf8Unit.mergeResource(
                CompilationResource.ofUtf8('META-INF/services/demo.Malformed', 'demo.Valid\n'),
                CompilationResource.mergeServiceEntries())
        def utf8Thrown = assertThrows(CompilationFailedException) { badUtf8Unit.compile() }
        assertTrue(utf8Thrown.message.contains('META-INF/services/demo.Malformed'))
        assertFalse(Files.exists(tempDir.resolve('META-INF/other-not-written.txt')))

        // Re-entrant staging mutation and recursive reads inside a merger callback are rejected cleanly
        def reentrantUnit = new CompilationUnit(config)
        reentrantUnit.mergeResource(CompilationResource.ofUtf8('META-INF/reent.txt', 'one'), { a, b -> a } as BinaryOperator<byte[]>)
        reentrantUnit.mergeResource(CompilationResource.ofUtf8('META-INF/reent.txt', 'two'), { a, b ->
            reentrantUnit.addResource(CompilationResource.ofUtf8('META-INF/illegal.txt', 'nope'))
            b
        } as BinaryOperator<byte[]>)
        assertThrows(IllegalStateException) { reentrantUnit.getResource('META-INF/reent.txt') }

        // Direct self-read and getResources() inside a merger fail with IllegalStateException, not StackOverflowError
        def recursiveReadUnit = new CompilationUnit(config)
        recursiveReadUnit.mergeResource(CompilationResource.ofUtf8('META-INF/self.txt', 'one'), { a, b -> a } as BinaryOperator<byte[]>)
        recursiveReadUnit.mergeResource(CompilationResource.ofUtf8('META-INF/self.txt', 'two'), { a, b ->
            recursiveReadUnit.getResource('META-INF/self.txt')
            b
        } as BinaryOperator<byte[]>)
        assertThrows(IllegalStateException) { recursiveReadUnit.getResource('META-INF/self.txt') }

        def recursiveListUnit = new CompilationUnit(config)
        recursiveListUnit.addSource('RecList.groovy', 'class RecList {}')
        recursiveListUnit.mergeResource(CompilationResource.ofUtf8('META-INF/list-self.txt', 'one'), { a, b -> a } as BinaryOperator<byte[]>)
        recursiveListUnit.mergeResource(CompilationResource.ofUtf8('META-INF/list-self.txt', 'two'), { a, b ->
            recursiveListUnit.getResources()
            b
        } as BinaryOperator<byte[]>)
        def recThrown = assertThrows(CompilationFailedException) { recursiveListUnit.compile() }
        assertTrue(recThrown.message.contains('META-INF/list-self.txt'))

        // putResource cleanly discards and replaces a broken pending merge without leaving bad state behind
        def brokenPendingUnit = new CompilationUnit(config)
        brokenPendingUnit.mergeResource(CompilationResource.ofUtf8('META-INF/broken.txt', 'a'), { a, b -> throw new IllegalStateException('boom') } as BinaryOperator<byte[]>)
        brokenPendingUnit.mergeResource(CompilationResource.ofUtf8('META-INF/broken.txt', 'b'), { a, b -> throw new IllegalStateException('boom') } as BinaryOperator<byte[]>)
        def cleanReplacement = CompilationResource.ofUtf8('META-INF/broken.txt', 'recovered')
        assertNull(brokenPendingUnit.putResource(cleanReplacement))
        assertSame(cleanReplacement, brokenPendingUnit.getResource('META-INF/broken.txt'))
        assertFalse(brokenPendingUnit.isMergedResource('META-INF/broken.txt'))

        // Failed writeResource must not publish externally merged bytes as flushed for unwritten resources
        Path existingOnDisk = tempDir.resolve('META-INF/write-fail-merge.txt')
        Files.createDirectories(existingOnDisk.parent)
        Files.writeString(existingOnDisk, 'from-disk\n', StandardCharsets.UTF_8)
        def writeFailUnit = new CompilationUnit(config) {
            @Override
            protected void writeResource(CompilationResource resource) throws IOException {
                throw new IOException('disk full')
            }
        }
        writeFailUnit.addSource('WriteFailMerge.groovy', 'class WriteFailMerge {}')
        writeFailUnit.mergeResource(
                CompilationResource.ofUtf8('META-INF/write-fail-merge.txt', 'from-groovy\n', ResourceOrigin.of('WriteFailMerge')),
                CompilationResource.mergeServiceEntries())
        assertThrows(CompilationFailedException) { writeFailUnit.compile() }
        assertEquals('from-groovy\n', new String(writeFailUnit.getResource('META-INF/write-fail-merge.txt').bytes, StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.of('WriteFailMerge'), writeFailUnit.getResource('META-INF/write-fail-merge.txt').origin)
    }

    // GROOVY-12925
    @Test
    void validateResourcesBeforeOutputRunsOnceUnlessResourcesChangeDuringOutput(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())

        // Case 1: staged before OUTPUT only -> validated once
        int preOnlyCount = 0
        def preOnlyUnit = new CompilationUnit(config) {
            @Override
            protected void validateResourcesBeforeOutput() throws CompilationFailedException {
                preOnlyCount++
                super.validateResourcesBeforeOutput()
            }
        }
        preOnlyUnit.addSource('PreOnly.groovy', 'class PreOnly {}')
        preOnlyUnit.addResource(CompilationResource.ofUtf8('META-INF/pre-only.txt', 'v1'))
        preOnlyUnit.compile()
        assertEquals(1, preOnlyCount)

        // Case 2: staged before OUTPUT and another resource added during OUTPUT -> validated twice
        int bothCount = 0
        def bothUnit = new CompilationUnit(config) {
            @Override
            protected void validateResourcesBeforeOutput() throws CompilationFailedException {
                bothCount++
                super.validateResourcesBeforeOutput()
            }
        }
        bothUnit.addSource('BothPhases.groovy', 'class BothPhases {}')
        bothUnit.addResource(CompilationResource.ofUtf8('META-INF/pre.txt', 'v1'))
        bothUnit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
            bothUnit.addResource(CompilationResource.ofUtf8('META-INF/in-output.txt', 'v2'))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.OUTPUT)
        bothUnit.compile()
        assertEquals(2, bothCount)

        // Case 3: staged only during OUTPUT -> validated once
        int outputOnlyCount = 0
        def outputOnlyUnit = new CompilationUnit(config) {
            @Override
            protected void validateResourcesBeforeOutput() throws CompilationFailedException {
                outputOnlyCount++
                super.validateResourcesBeforeOutput()
            }
        }
        outputOnlyUnit.addSource('OutputOnly.groovy', 'class OutputOnly {}')
        outputOnlyUnit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
            outputOnlyUnit.addResource(CompilationResource.ofUtf8('META-INF/out-only.txt', 'v1'))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.OUTPUT)
        outputOnlyUnit.compile()
        assertEquals(1, outputOnlyCount)
    }

    // GROOVY-12925
    @Test
    void mergeResourceAfterAddOrPutFoldsStagedBytesAndReplacesDiskOutput(@TempDir Path tempDir) {
        Path addDisk = tempDir.resolve('META-INF/services/demo.AddThenMerge')
        Path putDisk = tempDir.resolve('META-INF/services/demo.PutThenMerge')
        Files.createDirectories(addDisk.parent)
        Files.writeString(addDisk, 'demo.OnDisk\n', StandardCharsets.UTF_8)
        Files.writeString(putDisk, 'demo.OnDisk\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('PlainMergeReplace.groovy', 'package demo\nclass PlainMergeReplace {}')

        String addPath = 'META-INF/services/demo.AddThenMerge'
        unit.addResource(CompilationResource.ofUtf8(addPath, 'demo.First\n', ResourceOrigin.of('demo.First')))
        unit.mergeResource(
                CompilationResource.ofUtf8(addPath, 'demo.Second\n', ResourceOrigin.of('demo.Second')),
                CompilationResource.mergeServiceEntries())
        assertFalse(unit.isMergedResource(addPath))

        String putPath = 'META-INF/services/demo.PutThenMerge'
        unit.mergeResource(
                CompilationResource.ofUtf8(putPath, 'demo.Dropped\n', ResourceOrigin.of('demo.Dropped')),
                CompilationResource.mergeServiceEntries())
        unit.putResource(CompilationResource.ofUtf8(putPath, 'demo.Replaced\n', ResourceOrigin.of('demo.Replaced')))
        unit.mergeResource(
                CompilationResource.ofUtf8(putPath, 'demo.Appended\n', ResourceOrigin.of('demo.Appended')),
                CompilationResource.mergeServiceEntries())
        assertFalse(unit.isMergedResource(putPath))

        unit.compile()

        assertEquals('demo.First\ndemo.Second\n', Files.readString(addDisk, StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.of('demo.First', 'demo.Second'), unit.getResource(addPath).origin)

        assertEquals('demo.Replaced\ndemo.Appended\n', Files.readString(putDisk, StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.of('demo.Replaced', 'demo.Appended'), unit.getResource(putPath).origin)
    }
}
