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
package org.codehaus.groovy.tools.javac

import groovy.lang.GroovyClassLoader
import org.apache.groovy.lang.annotation.Incubating
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.classgen.GeneratorContext
import org.codehaus.groovy.control.CompilationFailedException
import org.codehaus.groovy.control.CompilationResource
import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.Phases
import org.codehaus.groovy.control.ResourceOrigin
import org.codehaus.groovy.control.SourceUnit
import org.codehaus.groovy.control.messages.SimpleMessage
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

import static org.junit.jupiter.api.Assertions.assertEquals
import static org.junit.jupiter.api.Assertions.assertFalse
import static org.junit.jupiter.api.Assertions.assertNotNull
import static org.junit.jupiter.api.Assertions.assertNull
import static org.junit.jupiter.api.Assertions.assertThrows
import static org.junit.jupiter.api.Assertions.assertTrue

/**
 * Tests generated-resource output and {@code MEM_CLASS_OUTPUT} support on {@link JavaAwareCompilationUnit}.
 */
final class JavaAwareCompilationUnitResourceTest {

    // GROOVY-12850
    @Test
    void writeResourceOverrideIsMarkedIncubating() {
        assertTrue(JavaAwareCompilationUnit.getDeclaredMethod('writeResource', CompilationResource).isAnnotationPresent(Incubating))
    }

    // GROOVY-12850
    @Test
    void javaAwareCompilationUnitWritesResourcesToTargetDirectoryWhenNotInMemory(@TempDir Path tempDir) {
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('out')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        Path groovyFile = srcDir.resolve('DiskService.groovy')
        Path javaFile = srcDir.resolve('JavaHelper.java')
        Files.writeString(groovyFile, 'package diskres\nclass DiskService { String ok() { JavaHelper.value() } }\n', StandardCharsets.UTF_8)
        Files.writeString(javaFile, 'package diskres;\npublic class JavaHelper { public static String value() { return "ok"; } }\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(outDir.toFile())
        config.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([groovyFile.toFile(), javaFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
                if (cn.name == 'diskres.DiskService') {
                    unit.addResource(CompilationResource.ofUtf8(
                            'META-INF/services/diskres.Service',
                            'diskres.DiskService\n',
                            ResourceOrigin.ofClassNodes(cn)))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            unit.compile()

            assertEquals('diskres.DiskService\n',
                    Files.readString(outDir.resolve('META-INF/services/diskres.Service'), StandardCharsets.UTF_8))
        }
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
            unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
                if (cn.name == 'memres.GroovyService') {
                    unit.addResource(CompilationResource.ofUtf8(
                            'META-INF/services/memres.Service',
                            'memres.GroovyService\n',
                            ResourceOrigin.ofClassNodes(cn)))
                    unit.addResource(CompilationResource.ofUtf8(
                            'a/foo..bar.txt',
                            'double-dot-filename'))
                    unit.addResource(CompilationResource.ofUtf8(
                            'a/x#y.txt',
                            'hash-filename'))
                    unit.addResource(CompilationResource.ofUtf8(
                            'a/x?y.txt',
                            'query-filename'))
                    unit.addResource(CompilationResource.ofUtf8(
                            'a/x%20y.txt',
                            'percent-filename'))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            unit.compile()

            def resourceUrl = loader.getResource('META-INF/services/memres.Service')
            assertNotNull(resourceUrl)
            assertTrue(resourceUrl.protocol != 'file')
            assertEquals('memres.GroovyService\n',
                    loader.getResourceAsStream('META-INF/services/memres.Service').getText('UTF-8'))
            assertEquals('double-dot-filename',
                    loader.getResourceAsStream('a/foo..bar.txt').getText('UTF-8'))
            assertEquals('hash-filename',
                    loader.getResourceAsStream('a/x#y.txt').getText('UTF-8'))
            assertEquals('query-filename',
                    loader.getResourceAsStream('a/x?y.txt').getText('UTF-8'))
            assertEquals('percent-filename',
                    loader.getResourceAsStream('a/x%20y.txt').getText('UTF-8'))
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
            def unit = new JavaAwareCompilationUnit(config, loader) {
                @Override
                protected void writeResource(CompilationResource resource) throws IOException {
                    if (resource.path == 'META-INF/second.txt') {
                        errorCollector.addFatalError(new SimpleMessage('simulated output failure', this))
                    }
                    super.writeResource(resource)
                }
            }
            unit.addSources([groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
                unit.addResource(CompilationResource.ofUtf8(
                        'META-INF/first.txt',
                        'staged-before-failure',
                        ResourceOrigin.ofClassNodes(cn)))
                unit.addResource(CompilationResource.ofUtf8(
                        'META-INF/second.txt',
                        'triggers-failure',
                        ResourceOrigin.ofClassNodes(cn)))
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            assertThrows(CompilationFailedException) {
                unit.compile()
            }

            assertNull(loader.getResource('META-INF/first.txt'))
            assertNull(loader.getResource('META-INF/second.txt'))
        }
    }

    // GROOVY-12850
    @Test
    void memClassOutputDoesNotWarnWhenResourceAlsoExistsOnClasspath(@TempDir Path tempDir) {
        Path depDir = tempDir.resolve('dep')
        Path depService = depDir.resolve('META-INF/services/demo.Spi')
        Files.createDirectories(depService.parent)
        Files.writeString(depService, 'dep.DepImpl\n', StandardCharsets.UTF_8)

        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Path javaFile = srcDir.resolve('JavaHelper.java')
        Files.writeString(groovyFile, 'package demo\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(javaFile, 'package demo;\npublic class JavaHelper {}\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory((File) null)
        config.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true, (CompilerConfiguration.MEM_CLASS_OUTPUT): true]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            loader.addClasspath(depDir.toAbsolutePath().toString())
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([groovyFile.toFile(), javaFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
                if (cn.name == 'demo.GroovyImpl') {
                    unit.addResource(CompilationResource.ofUtf8(
                            'META-INF/services/demo.Spi',
                            'demo.GroovyImpl\n',
                            ResourceOrigin.ofClassNodes(cn)))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            unit.compile()

            def warnings = unit.errorCollector.warnings ?: []
            assertTrue(warnings.isEmpty(), "Expected no shadowing warning for non-class resource, got: ${warnings*.message}")
            def contents = loader.getResources('META-INF/services/demo.Spi').toList().collect {
                it.openStream().getText('UTF-8')
            }
            assertEquals(['dep.DepImpl\n', 'demo.GroovyImpl\n'], contents)
        }
    }

    // GROOVY-12850
    @Test
    void memClassOutputPublicationPublishesNonClassResourcesAcrossUnits(@TempDir Path tempDir) {
        Path src1 = tempDir.resolve('src1')
        Path src2 = tempDir.resolve('src2')
        Files.createDirectories(src1)
        Files.createDirectories(src2)

        Path firstGroovy = src1.resolve('Provider.groovy')
        Path secondJava = src2.resolve('Consumer.java')
        Path secondGroovy = src2.resolve('Main.groovy')
        Files.writeString(firstGroovy, 'package pub\nclass Provider { static String id() { "p1" } }\n', StandardCharsets.UTF_8)
        Files.writeString(secondJava, 'package pub;\npublic class Consumer { public static String call() { return Provider.id(); } }\n', StandardCharsets.UTF_8)
        Files.writeString(secondGroovy, 'package pub\nclass Main { static String run() { Consumer.call() } }\n', StandardCharsets.UTF_8)

        def makeConfig = { ->
            def cfg = new CompilerConfiguration()
            cfg.setTargetDirectory((File) null)
            cfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true, (CompilerConfiguration.MEM_CLASS_OUTPUT): true]
            cfg
        }

        def publication = new MemClassOutputPublication(this.class.classLoader)
        try (def loader1 = publication.newCompilationLoader()) {
            def unit1 = new JavaAwareCompilationUnit(makeConfig(), loader1)
            unit1.addSources([firstGroovy.toFile()] as File[])
            unit1.addResource(CompilationResource.ofUtf8('META-INF/services/pub.Spi', 'pub.Provider\n'))
            unit1.compile()
            publication.publish(loader1)
        }

        try (def loader2 = publication.newCompilationLoader()) {
            def unit2 = new JavaAwareCompilationUnit(makeConfig(), loader2)
            unit2.addSources([secondJava.toFile(), secondGroovy.toFile()] as File[])
            unit2.compile()

            assertEquals('p1', loader2.loadClass('pub.Main').getDeclaredMethod('run').invoke(null))
            assertEquals('pub.Provider\n', loader2.getResourceAsStream('META-INF/services/pub.Spi').getText('UTF-8'))
        }
    }

    // GROOVY-12850
    @Test
    void memClassOutputReplacesExistingInMemoryResourceAtSamePath(@TempDir Path srcDir) {
        Path first = srcDir.resolve('First.groovy')
        Path second = srcDir.resolve('Second.groovy')
        Files.writeString(first, 'package memrep\nclass First {}\n', StandardCharsets.UTF_8)
        Files.writeString(second, 'package memrep\nclass Second {}\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory((File) null)
        config.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true, (CompilerConfiguration.MEM_CLASS_OUTPUT): true]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([first.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/services/memrep.Spi', 'memrep.First\n'))
            unit.compile()
            assertEquals('memrep.First\n', loader.getResourceAsStream('META-INF/services/memrep.Spi').getText('UTF-8'))

            unit.addSources([second.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/services/memrep.Spi', 'memrep.Second\n'))
            unit.compile()
            assertEquals('memrep.Second\n', loader.getResourceAsStream('META-INF/services/memrep.Spi').getText('UTF-8'))
        }
    }
}
