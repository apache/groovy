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

import groovy.lang.GroovyClassLoader
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.classgen.GeneratorContext
import org.codehaus.groovy.control.messages.SimpleMessage
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNotNull
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertSame
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * Tests the generated-resource SPI, {@link CompilationUnit.ICompilationUnitOperation},
 * {@link ASTTransformationsContext} attributes, and {@link JavaAwareCompilationUnit}
 * in-memory resource output.
 */
final class CompilationUnitResourceOutputTest {

    // GROOVY-12850
    @Test
    void stagedResourcesAreWrittenInOutputPhaseAfterClassFiles(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('Demo.groovy', 'package demo\nclass Demo {}')

        def events = []
        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            events << 'transform'
            unit.addResource(CompilationResource.ofUtf8(
                    'META-INF/services/demo.Spi',
                    cn.name + '\n',
                    ResourceOrigin.isolating(cn)))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.SEMANTIC_ANALYSIS)

        unit.setResourceCallback({ CompilationResource resource ->
            events << 'callback:' + resource.path
            // Default writeClassFile runs before default resource output
            assertTrue(Files.exists(tempDir.resolve('demo/Demo.class')))
            // Resource itself has not been written yet
            assertFalse(Files.exists(tempDir.resolve(resource.path)))
        } as CompilationUnit.ResourceCallback)

        unit.compile(Phases.CLASS_GENERATION)
        assertEquals(1, unit.resources.size())
        assertFalse(Files.exists(tempDir.resolve('demo/Demo.class')))
        assertFalse(Files.exists(tempDir.resolve('META-INF/services/demo.Spi')))

        unit.compile(Phases.OUTPUT)
        Path resourceFile = tempDir.resolve('META-INF/services/demo.Spi')
        assertTrue(Files.exists(resourceFile))
        assertEquals('demo.Demo\n', Files.readString(resourceFile, StandardCharsets.UTF_8))
        assertEquals(['transform', 'callback:META-INF/services/demo.Spi'], events)
    }

    // GROOVY-12850
    @Test
    void checkOnlyTargetPhaseWritesNothingToDisk(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        config.setTargetPhase(Phases.CLASS_GENERATION)

        def unit = new CompilationUnit(config)
        unit.addSource('Alpha.groovy', 'package demo\nclass Alpha {}')
        unit.addCompilationUnitOperation({ CompilationUnit cu ->
            cu.addResource(CompilationResource.ofUtf8(
                    'META-INF/check-only.txt',
                    'should not hit disk',
                    ResourceOrigin.aggregating('demo.Alpha')))
        } as CompilationUnit.ICompilationUnitOperation, Phases.CLASS_GENERATION)

        def callbackCount = new AtomicInteger()
        unit.setResourceCallback({ CompilationResource r -> callbackCount.incrementAndGet() })

        unit.compile()

        assertEquals(1, unit.resources.size())
        assertEquals(0, callbackCount.get())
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
                    ResourceOrigin.isolating(cn)))
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.SEMANTIC_ANALYSIS)

        def callbackCount = new AtomicInteger()
        unit.setResourceCallback({ CompilationResource r -> callbackCount.incrementAndGet() })

        assertThrows(CompilationFailedException) {
            unit.compile()
        }

        assertEquals(1, unit.resources.size())
        assertEquals(0, callbackCount.get())
        try (def entries = Files.list(tempDir)) {
            assertEquals(0L, entries.count())
        }
    }

    // GROOVY-12850
    @Test
    void duplicatePathFailsFastWithAddResourceAndReplacesWithPutResource() {
        def unit = new CompilationUnit()
        def r1 = CompilationResource.ofUtf8('META-INF/dup.txt', 'v1', ResourceOrigin.isolating('demo.A'))
        def r2 = CompilationResource.ofUtf8('META-INF/dup.txt', 'v2', ResourceOrigin.isolating('demo.B'))
        def r3 = CompilationResource.ofUtf8('META-INF/other.txt', 'v3', ResourceOrigin.aggregatingAll())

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
    }

    // GROOVY-12850
    @Test
    void resourceCallbackRunsBeforeOverwriteAndGeneratedResourceOperationRunsBeforeWrite(@TempDir Path tempDir) {
        Path existingFile = tempDir.resolve('META-INF/existing.txt')
        Files.createDirectories(existingFile.parent)
        Files.writeString(existingFile, 'old-content', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('Simple.groovy', 'class Simple {}')

        def seenBeforeOverwrite = []
        def opOrder = []

        unit.addCompilationUnitOperation({ CompilationUnit cu ->
            cu.addResource(CompilationResource.ofUtf8(
                    'META-INF/existing.txt',
                    'new-content',
                    ResourceOrigin.isolating('Simple')))
        } as CompilationUnit.ICompilationUnitOperation, Phases.CLASS_GENERATION)

        unit.addPhaseOperation({ CompilationResource res ->
            opOrder << 'custom-op:' + res.path
        } as CompilationUnit.IGeneratedResourceOperation)

        def callback = { CompilationResource res ->
            opOrder << 'callback:' + res.path
            seenBeforeOverwrite << Files.readString(existingFile, StandardCharsets.UTF_8)
        } as CompilationUnit.ResourceCallback
        unit.setResourceCallback(callback)
        assertSame(callback, unit.resourceCallback)

        unit.compile()

        assertEquals(['old-content'], seenBeforeOverwrite)
        assertEquals(['custom-op:META-INF/existing.txt', 'callback:META-INF/existing.txt'], opOrder)
        assertEquals('new-content', Files.readString(existingFile, StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void compilationUnitOperationRunsExactlyOnceAcrossMultipleSourceUnits(@TempDir Path tempDir) {
        def config = new CompilerConfiguration()
        config.setTargetDirectory(tempDir.toFile())
        def unit = new CompilationUnit(config)
        unit.addSource('One.groovy', 'package demo\nclass One {}')
        unit.addSource('Two.groovy', 'package demo\nclass Two {}')
        unit.addSource('Three.groovy', 'package demo\nclass Three {}')

        def preRegisteredRuns = new AtomicInteger()
        def samePhaseDynamicRuns = new AtomicInteger()
        def laterPhaseDynamicRuns = new AtomicInteger()
        def collectedNames = []

        unit.addCompilationUnitOperation({ CompilationUnit cu ->
            preRegisteredRuns.incrementAndGet()
        } as CompilationUnit.ICompilationUnitOperation, Phases.SEMANTIC_ANALYSIS)

        // Simulate a local AST transform visiting each class and registering unit ops once via context attribute
        unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
            def attrs = unit.ASTTransformationsContext
            List<String> contributors = attrs.computeAttributeIfAbsent('contributors') { [] }
            contributors << cn.name

            if (attrs.putAttribute('scheduled', Boolean.TRUE) == null) {
                unit.addCompilationUnitOperation({ CompilationUnit cu ->
                    samePhaseDynamicRuns.incrementAndGet()
                    collectedNames.addAll((List<String>) cu.ASTTransformationsContext.getAttribute('contributors'))
                } as CompilationUnit.ICompilationUnitOperation, Phases.CANONICALIZATION)

                unit.addCompilationUnitOperation({ CompilationUnit cu ->
                    laterPhaseDynamicRuns.incrementAndGet()
                    List<String> all = (List<String>) cu.ASTTransformationsContext.getAttribute('contributors')
                    cu.addResource(CompilationResource.ofUtf8(
                            'META-INF/all-classes.txt',
                            all.sort().join('\n') + '\n',
                            ResourceOrigin.aggregating(all)))
                } as CompilationUnit.ICompilationUnitOperation, Phases.CLASS_GENERATION)
            }
        } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

        // Two-step compile to confirm completed operations do not re-run
        unit.compile(Phases.CANONICALIZATION)
        unit.compile(Phases.OUTPUT)

        assertEquals(1, preRegisteredRuns.get())
        assertEquals(1, samePhaseDynamicRuns.get())
        assertEquals(1, laterPhaseDynamicRuns.get())
        assertEquals(['demo.One', 'demo.Three', 'demo.Two'], collectedNames.sort())
        assertEquals('demo.One\ndemo.Three\ndemo.Two\n',
                Files.readString(tempDir.resolve('META-INF/all-classes.txt'), StandardCharsets.UTF_8))
    }

    // GROOVY-12850
    @Test
    void astTransformationsContextAttributesIsolatePerCompilationUnit() {
        def unit1 = new CompilationUnit()
        def unit2 = new CompilationUnit()
        def ctx1 = unit1.ASTTransformationsContext
        def ctx2 = unit2.ASTTransformationsContext

        assertNull(ctx1.getAttribute('key'))
        assertNull(ctx1.putAttribute('key', 'value-1'))
        assertEquals('value-1', ctx1.getAttribute('key'))
        assertNull(ctx2.getAttribute('key'))

        def computed = ctx2.computeAttributeIfAbsent('list') { ['from-unit-2'] }
        assertEquals(['from-unit-2'], computed)
        assertSame(computed, ctx2.computeAttributeIfAbsent('list') { ['ignored'] })
        assertNull(ctx1.getAttribute('list'))
        assertNull(ctx2.computeAttributeIfAbsent('absent') { null })
        assertNull(ctx2.getAttribute('absent'))

        assertEquals('value-1', ctx1.putAttribute('key', null))
        assertNull(ctx1.getAttribute('key'))

        assertThrows(NullPointerException) { ctx1.getAttribute(null) }
        assertThrows(NullPointerException) { ctx1.putAttribute(null, 'v') }
        assertThrows(NullPointerException) { ctx1.computeAttributeIfAbsent(null) { 'v' } }
        assertThrows(NullPointerException) { ctx1.computeAttributeIfAbsent('k', null) }
    }

    // GROOVY-12850
    @Test
    void writeResourceIsNoOpWhenTargetDirectoryIsNull() {
        def config = new CompilerConfiguration()
        config.setTargetDirectory((File) null)
        def unit = new CompilationUnit(config)
        unit.addResource(CompilationResource.ofUtf8(
                'META-INF/noop-resource-should-not-exist.txt',
                'noop',
                ResourceOrigin.aggregatingAll()))

        unit.writeResource(unit.getResource('META-INF/noop-resource-should-not-exist.txt'))

        assertFalse(Files.exists(Path.of('META-INF/noop-resource-should-not-exist.txt')))
    }

    // GROOVY-12850
    @Test
    void javaAwareCompilationUnitPublishesResourcesInMemoryWithMemClassOutput(@TempDir Path srcDir) {
        Path groovyFile = srcDir.resolve('GroovyService.groovy')
        Path javaFile = srcDir.resolve('JavaHelper.java')
        Files.writeString(groovyFile, 'package memres\nclass GroovyService { String ok() { JavaHelper.value() } }\n', StandardCharsets.UTF_8)
        Files.writeString(javaFile, 'package memres;\npublic class JavaHelper { public static String value() { return "ok"; } }\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory((File) null)
        config.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true, (CompilerConfiguration.MEM_CLASS_OUTPUT): true]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([groovyFile.toFile(), javaFile.toFile()] as File[])
            unit.addCompilationUnitOperation({ CompilationUnit cu ->
                cu.addResource(CompilationResource.ofUtf8(
                        'META-INF/services/memres.Service',
                        'memres.GroovyService\n',
                        ResourceOrigin.isolating('memres.GroovyService')))
            } as CompilationUnit.ICompilationUnitOperation, Phases.CLASS_GENERATION)

            unit.compile()

            def resourceUrl = loader.getResource('META-INF/services/memres.Service')
            assertNotNull(resourceUrl)
            assertTrue(resourceUrl.protocol != 'file')
            assertEquals('memres.GroovyService\n',
                    loader.getResourceAsStream('META-INF/services/memres.Service').getText('UTF-8'))
            assertFalse(Files.exists(srcDir.resolve('META-INF')))
        }
    }

    // GROOVY-12850
    @Test
    void javaAwareCompilationUnitRollsBackInMemoryResourcesOnFailure(@TempDir Path srcDir) {
        Path groovyFile = srcDir.resolve('RollbackTarget.groovy')
        Files.writeString(groovyFile, 'package memres\nclass RollbackTarget {}\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory((File) null)
        config.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true, (CompilerConfiguration.MEM_CLASS_OUTPUT): true]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([groovyFile.toFile()] as File[])
            unit.addCompilationUnitOperation({ CompilationUnit cu ->
                cu.addResource(CompilationResource.ofUtf8(
                        'META-INF/first.txt',
                        'staged-before-failure',
                        ResourceOrigin.isolating('memres.RollbackTarget')))
                cu.addResource(CompilationResource.ofUtf8(
                        'META-INF/second.txt',
                        'triggers-failure',
                        ResourceOrigin.isolating('memres.RollbackTarget')))
            } as CompilationUnit.ICompilationUnitOperation, Phases.CLASS_GENERATION)

            // Fail during OUTPUT after first resource is already written into memClassBytes
            unit.setResourceCallback({ CompilationResource resource ->
                if (resource.path == 'META-INF/second.txt') {
                    unit.errorCollector.addFatalError(new SimpleMessage('simulated output failure', unit))
                }
            } as CompilationUnit.ResourceCallback)

            assertThrows(CompilationFailedException) {
                unit.compile()
            }

            assertNull(loader.getResource('META-INF/first.txt'))
            assertNull(loader.getResource('META-INF/second.txt'))
        }
    }
}
