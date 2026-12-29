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
import org.codehaus.groovy.tools.GroovyClass
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import javax.tools.ToolProvider
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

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

    // GROOVY-12850, GROOVY-12925
    @Test
    void writeResourceOverrideIsMarkedIncubating() {
        assertTrue(JavaAwareCompilationUnit.getDeclaredMethod('writeResource', CompilationResource).isAnnotationPresent(Incubating))
        assertTrue(JavaAwareCompilationUnit.getDeclaredMethod('readExistingResourceBytes', String).isAnnotationPresent(Incubating))
        assertTrue(JavaAwareCompilationUnit.getDeclaredMethod('recordJavaGeneratedResource', String).isAnnotationPresent(Incubating))
        assertTrue(JavaAwareCompilationUnit.getDeclaredMethod('isDiskResourceOutput').isAnnotationPresent(Incubating))
        assertTrue(JavaAwareCompilationUnit.getDeclaredMethod('validateResourcesBeforeOutput').isAnnotationPresent(Incubating))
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

    // GROOVY-12925
    @Test
    void memClassOutputReadExistingResourceReadsActiveStageOnlyAndDoesNotLeakDiskOrPriorGenerations(@TempDir Path tempDir) {
        Path procClasses = compileServiceWritingProcessor(tempDir.resolve('proc'), 'META-INF/services/joint.MemReadSpi', 'joint.JavaImpl\n')
        Path diskDir = tempDir.resolve('disk-ignored')
        Path diskService = diskDir.resolve('META-INF/services/joint.MemReadSpi')
        Files.createDirectories(diskService.parent)
        Files.writeString(diskService, 'stale.FromDisk\n', StandardCharsets.UTF_8)

        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)
        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyOne = srcDir.resolve('GroovyOne.groovy')
        Path groovyTwo = srcDir.resolve('GroovyTwo.groovy')
        Files.writeString(javaFile, 'package joint;\n@Deprecated\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyOne, 'package joint\nclass GroovyOne {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyTwo, 'package joint\nclass GroovyTwo {}\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        // targetDirectory is set on disk, but MEM_CLASS_OUTPUT must read ONLY active in-memory stage
        config.setTargetDirectory(diskDir.toFile())
        config.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB)        : true,
                (CompilerConfiguration.MEM_CLASS_OUTPUT): true,
                namedValues                             : ['processorpath', procClasses.toAbsolutePath().toString(),
                                                           'processor', 'testproc.ServiceWritingProcessor'] as String[]
        ]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            byte[] seenInCanonicalization = null
            byte[] seenOnSecondCompile = null
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit source, GeneratorContext ctx, ClassNode cn ->
                if (cn.name == 'joint.GroovyOne') {
                    seenInCanonicalization = unit.readExistingResource('META-INF/services/joint.MemReadSpi')
                    // Mutating returned defensive copy must not corrupt in-memory store
                    seenInCanonicalization[0] = (byte) 'X'
                    assertEquals('joint.JavaImpl\n',
                            new String(unit.readExistingResource('META-INF/services/joint.MemReadSpi'), StandardCharsets.UTF_8))
                } else if (cn.name == 'joint.GroovyTwo') {
                    seenOnSecondCompile = unit.readExistingResource('META-INF/services/joint.MemReadSpi')
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            unit.compile()
            assertNotNull(seenInCanonicalization)
            // After commit, active stage is closed so readExistingResource does not leak stale bytes
            assertNull(unit.readExistingResource('META-INF/services/joint.MemReadSpi'))

            // Second compile without Java sources starts a fresh stage: must NOT resurrect committed bytes from compile 1
            unit.addSources([groovyTwo.toFile()] as File[])
            unit.compile()
            assertNull(seenOnSecondCompile)
        }

        // Failed compile must abort stage and never leak aborted bytes via readExistingResource
        Path brokenGroovy = srcDir.resolve('BrokenGroovy.groovy')
        Files.writeString(brokenGroovy, 'package joint\n@groovy.transform.CompileStatic\nclass BrokenGroovy { int bad() { "no" } }\n', StandardCharsets.UTF_8)
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([javaFile.toFile(), brokenGroovy.toFile()] as File[])
            assertThrows(CompilationFailedException) { unit.compile() }
            assertNull(unit.readExistingResource('META-INF/services/joint.MemReadSpi'))
        }
    }

    // GROOVY-12925
    @Test
    void jointCompilationFiveMergeAndClashSequencesOnDiskAndInMemory(@TempDir Path tempDir) {
        String spiPath = 'META-INF/services/joint.SeqSpi'
        Path procClasses = compileServiceWritingProcessor(tempDir.resolve('proc'), spiPath, 'joint.JavaB\n')
        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)
        Path javaFile = srcDir.resolve('JavaB.java')
        Path groovyFile = srcDir.resolve('GroovyG.groovy')
        Files.writeString(javaFile, 'package joint;\n@Deprecated\npublic class JavaB {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package joint\nclass GroovyG {}\n', StandardCharsets.UTF_8)

        for (boolean inMemory : [false, true]) {
            def makeUnit = { String caseName ->
                Path outDir = tempDir.resolve("${inMemory ? 'mem' : 'disk'}-${caseName}")
                Files.createDirectories(outDir)
                def cfg = new CompilerConfiguration()
                if (inMemory) {
                    cfg.setTargetDirectory((File) null)
                } else {
                    cfg.setTargetDirectory(outDir.toFile())
                }
                Map<String, Object> opts = [
                        (CompilerConfiguration.MEM_STUB): true,
                        namedValues                     : ['processorpath', procClasses.toAbsolutePath().toString(),
                                                           'processor', 'testproc.ServiceWritingProcessor'] as String[]
                ]
                if (inMemory) {
                    opts[CompilerConfiguration.MEM_CLASS_OUTPUT] = true
                }
                cfg.jointCompilationOptions = opts
                def loader = new GroovyClassLoader(this.class.classLoader)
                def writtenClasses = []
                def unit = new JavaAwareCompilationUnit(cfg, loader) {
                    @Override
                    protected void writeClassFile(GroovyClass groovyClass) throws IOException {
                        writtenClasses << groovyClass.name
                        super.writeClassFile(groovyClass)
                    }
                }
                unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
                [unit: unit, loader: loader, outDir: outDir, writtenClasses: writtenClasses]
            }

            // Sequence 1: CONVERSION add(G1) -> javac writes B -> CANONICALIZATION merge(G2) => CLASH (B not lost)
            def s1 = makeUnit('seq1')
            try (GroovyClassLoader loader = s1.loader) {
                JavaAwareCompilationUnit unit = s1.unit
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.addResource(CompilationResource.ofUtf8(spiPath, 'joint.G1\n'))
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CONVERSION)
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.mergeResource(CompilationResource.ofUtf8(spiPath, 'joint.G2\n'), CompilationResource.mergeServiceEntries())
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
                assertThrows(CompilationFailedException) { unit.compile() }
                assertTrue(s1.writtenClasses.isEmpty(), 'Preflight clash must fail before Groovy writeClassFile runs')
                if (inMemory) {
                    assertNull(loader.getResource(spiPath))
                } else {
                    assertEquals('joint.JavaB\n', Files.readString(s1.outDir.resolve(spiPath), StandardCharsets.UTF_8))
                }
            }

            // Sequence 2: CONVERSION merge(G1) -> javac writes B -> CANONICALIZATION merge(G2) => MERGED (B, G1, G2)
            def s2 = makeUnit('seq2')
            try (GroovyClassLoader loader = s2.loader) {
                JavaAwareCompilationUnit unit = s2.unit
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.mergeResource(CompilationResource.ofUtf8(spiPath, 'joint.G1\n', ResourceOrigin.ofClassNodes(cn)), CompilationResource.mergeServiceEntries())
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CONVERSION)
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.mergeResource(CompilationResource.ofUtf8(spiPath, 'joint.G2\n', ResourceOrigin.ofClassNodes(cn)), CompilationResource.mergeServiceEntries())
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
                unit.compile()
                String actual = inMemory
                        ? loader.getResourceAsStream(spiPath).getText('UTF-8')
                        : Files.readString(s2.outDir.resolve(spiPath), StandardCharsets.UTF_8)
                assertEquals('joint.JavaB\njoint.G1\njoint.G2\n', actual)
                assertEquals(ResourceOrigin.unknown(), unit.getResource(spiPath).origin)
            }

            // Sequence 3: javac writes B -> CANONICALIZATION add(G1) -> merge(G2) => CLASH (B not lost)
            def s3 = makeUnit('seq3')
            try (GroovyClassLoader loader = s3.loader) {
                JavaAwareCompilationUnit unit = s3.unit
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') {
                        unit.addResource(CompilationResource.ofUtf8(spiPath, 'joint.G1\n'))
                        unit.mergeResource(CompilationResource.ofUtf8(spiPath, 'joint.G2\n'), CompilationResource.mergeServiceEntries())
                    }
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
                assertThrows(CompilationFailedException) { unit.compile() }
                assertTrue(s3.writtenClasses.isEmpty(), 'Preflight clash must fail before Groovy writeClassFile runs')
                if (inMemory) {
                    assertNull(loader.getResource(spiPath))
                } else {
                    assertEquals('joint.JavaB\n', Files.readString(s3.outDir.resolve(spiPath), StandardCharsets.UTF_8))
                }
            }

            // Sequence 4: javac writes B -> CANONICALIZATION merge(G1) -> CLASS_GENERATION put(G2) => CLASH (B not lost)
            def s4 = makeUnit('seq4')
            try (GroovyClassLoader loader = s4.loader) {
                JavaAwareCompilationUnit unit = s4.unit
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.mergeResource(CompilationResource.ofUtf8(spiPath, 'joint.G1\n'), CompilationResource.mergeServiceEntries())
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.putResource(CompilationResource.ofUtf8(spiPath, 'joint.G2\n'))
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)
                assertThrows(CompilationFailedException) { unit.compile() }
                assertTrue(s4.writtenClasses.isEmpty(), 'Preflight clash must fail before Groovy writeClassFile runs')
                if (inMemory) {
                    assertNull(loader.getResource(spiPath))
                } else {
                    assertEquals('joint.JavaB\n', Files.readString(s4.outDir.resolve(spiPath), StandardCharsets.UTF_8))
                }
            }

            // Sequence 5: CONVERSION merge(G1) -> javac writes B (no further Groovy calls) => MERGED (B, G1)
            def s5 = makeUnit('seq5')
            try (GroovyClassLoader loader = s5.loader) {
                JavaAwareCompilationUnit unit = s5.unit
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyG') unit.mergeResource(CompilationResource.ofUtf8(spiPath, 'joint.G1\n'), CompilationResource.mergeServiceEntries())
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CONVERSION)
                unit.compile()
                String actual = inMemory
                        ? loader.getResourceAsStream(spiPath).getText('UTF-8')
                        : Files.readString(s5.outDir.resolve(spiPath), StandardCharsets.UTF_8)
                assertEquals('joint.JavaB\njoint.G1\n', actual)
                assertEquals(ResourceOrigin.unknown(), unit.getResource(spiPath).origin)
            }
        }
    }

    // GROOVY-12925
    @Test
    void jointCompilationWithMemStubDeduplicatesEntriesWhenProcessorAlsoSeesGroovyStubs(@TempDir Path tempDir) {
        String spiPath = 'META-INF/services/joint.StubSpi'
        Path procClasses = compileAnnotatedRootListingProcessor(tempDir.resolve('proc'), spiPath)
        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)

        Path javaSide = srcDir.resolve('JavaSide.java')
        Path groovyAnnotated = srcDir.resolve('GroovyAnnotated.groovy')
        Path groovyOnlyTransform = srcDir.resolve('GroovyTransformOnly.groovy')
        Files.writeString(javaSide, 'package joint;\n@Deprecated\npublic class JavaSide {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyAnnotated, 'package joint\n@Deprecated\nclass GroovyAnnotated {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyOnlyTransform, 'package joint\nclass GroovyTransformOnly {}\n', StandardCharsets.UTF_8)

        for (boolean inMemory : [false, true]) {
            Path outDir = tempDir.resolve(inMemory ? 'stub-mem' : 'stub-disk')
            Files.createDirectories(outDir)
            def cfg = new CompilerConfiguration()
            if (inMemory) {
                cfg.setTargetDirectory((File) null)
            } else {
                cfg.setTargetDirectory(outDir.toFile())
            }
            Map<String, Object> opts = [
                    (CompilerConfiguration.MEM_STUB): true,
                    namedValues                     : ['processorpath', procClasses.toAbsolutePath().toString(),
                                                       'processor', 'testproc.AnnotatedRootListingProcessor'] as String[]
            ]
            if (inMemory) {
                opts[CompilerConfiguration.MEM_CLASS_OUTPUT] = true
            }
            cfg.jointCompilationOptions = opts

            try (def loader = new GroovyClassLoader(this.class.classLoader)) {
                def unit = new JavaAwareCompilationUnit(cfg, loader)
                unit.addSources([javaSide.toFile(), groovyAnnotated.toFile(), groovyOnlyTransform.toFile()] as File[])
                // Groovy ASTT emits BOTH GroovyAnnotated (already written by javac via memStub!) and GroovyTransformOnly
                unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                    if (cn.name == 'joint.GroovyAnnotated' || cn.name == 'joint.GroovyTransformOnly') {
                        unit.mergeResource(
                                CompilationResource.ofUtf8(spiPath, cn.name + '\n', ResourceOrigin.ofClassNodes(cn)),
                                CompilationResource.mergeServiceEntries())
                    }
                } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

                unit.compile()

                String content = inMemory
                        ? loader.getResourceAsStream(spiPath).getText('UTF-8')
                        : Files.readString(outDir.resolve(spiPath), StandardCharsets.UTF_8)
                List<String> lines = content.readLines()
                assertEquals(['joint.GroovyAnnotated', 'joint.JavaSide', 'joint.GroovyTransformOnly'], lines)
                assertEquals(1, lines.count { it == 'joint.GroovyAnnotated' })
            }
        }
    }

    // GROOVY-12925
    @Test
    void jointCompilationReadExistingFollowedByPutResourceStillClashes(@TempDir Path tempDir) {
        String spiPath = 'META-INF/services/joint.ReadPutSpi'
        Path procClasses = compileServiceWritingProcessor(tempDir.resolve('proc'), spiPath, 'joint.JavaImpl\n')
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('out')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Files.writeString(javaFile, 'package joint;\n@Deprecated\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package joint\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(outDir.toFile())
        config.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', procClasses.toAbsolutePath().toString(),
                                                   'processor', 'testproc.ServiceWritingProcessor'] as String[]
        ]

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'joint.GroovyImpl') {
                    byte[] existing = unit.readExistingResource(spiPath)
                    assertEquals('joint.JavaImpl\n', new String(existing, StandardCharsets.UTF_8))
                    unit.putResource(CompilationResource.ofUtf8(spiPath, 'joint.JavaImpl\njoint.GroovyImpl\n'))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            def thrown = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(thrown.message.contains(spiPath))
            assertTrue(thrown.message.contains('mergeResource'))
            assertEquals('joint.JavaImpl\n', Files.readString(outDir.resolve(spiPath), StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void jointCompilationRejectsCaseInsensitiveAliasEvenWithMergeResource(@TempDir Path tempDir) {
        Path probeLower = tempDir.resolve('case-probe.txt')
        Files.writeString(probeLower, 'probe', StandardCharsets.UTF_8)
        Path probeUpper = tempDir.resolve('CASE-PROBE.TXT')
        boolean caseInsensitive = Files.exists(probeUpper) && Files.isSameFile(probeLower, probeUpper)
        Assumptions.assumeTrue(caseInsensitive, 'Filesystem is case-sensitive')

        Path procClasses = compileServiceWritingProcessor(tempDir.resolve('proc'), 'META-INF/config.txt', 'from-javac\n')
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('out')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Files.writeString(javaFile, 'package joint;\n@Deprecated\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package joint\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)

        def config = new CompilerConfiguration()
        config.setTargetDirectory(outDir.toFile())
        config.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', procClasses.toAbsolutePath().toString(),
                                                   'processor', 'testproc.ServiceWritingProcessor'] as String[]
        ]

        // Mismatched casing alias is rejected even when using mergeResource, naming both spellings
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'joint.GroovyImpl') {
                    unit.mergeResource(CompilationResource.ofUtf8('META-INF/Config.txt', 'from-groovy\n'), CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            def thrown = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(thrown.message.contains('META-INF/Config.txt'))
            assertTrue(thrown.message.contains('META-INF/config.txt'))
            assertEquals('from-javac\n', Files.readString(outDir.resolve('META-INF/config.txt'), StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void customJavaCompilerFallbackDetectsMetadataChangedResourceAndSupportsMerge(@TempDir Path tempDir) {
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('out')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path existing = outDir.resolve('META-INF/services/custom.Spi')
        Files.createDirectories(existing.parent)
        Files.writeString(existing, 'custom.OldA\n', StandardCharsets.UTF_8)
        FileTime originalMtime = Files.getLastModifiedTime(existing)
        FileTime updatedMtime = FileTime.fromMillis(originalMtime.toMillis() + 5000L)

        Path javaFile = srcDir.resolve('Dummy.java')
        Path groovyFile = srcDir.resolve('GroovyPeer.groovy')
        Files.writeString(javaFile, 'package custom;\npublic class Dummy {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package custom\nclass GroovyPeer {}\n', StandardCharsets.UTF_8)

        def makeConfig = { ->
            def cfg = new CompilerConfiguration()
            cfg.setTargetDirectory(outDir.toFile())
            cfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
            cfg
        }

        // Custom JavaCompiler rewrites existing resource with updated timestamp -> caught as clash
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(makeConfig(), loader)
            unit.compilerFactory = { CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    Files.writeString(existing, 'custom.NewB\n', StandardCharsets.UTF_8)
                    Files.setLastModifiedTime(existing, updatedMtime)
                } as JavaCompiler
            } as JavaCompilerFactory
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                unit.addResource(CompilationResource.ofUtf8('META-INF/services/custom.Spi', 'custom.GroovyPeer\n'))
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            def thrown = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(thrown.message.contains('META-INF/services/custom.Spi'))
            assertEquals('custom.NewB\n', Files.readString(existing, StandardCharsets.UTF_8))
        }

        // Custom JavaCompiler creates a brand-new resource -> caught as clash without mergeResource
        Path freshFile = outDir.resolve('META-INF/services/custom.FreshSpi')
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(makeConfig(), loader)
            unit.compilerFactory = { CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    Files.writeString(freshFile, 'custom.FreshJava\n', StandardCharsets.UTF_8)
                } as JavaCompiler
            } as JavaCompilerFactory
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                unit.addResource(CompilationResource.ofUtf8('META-INF/services/custom.FreshSpi', 'custom.GroovyPeer\n'))
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            def thrown = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(thrown.message.contains('META-INF/services/custom.FreshSpi'))
            assertEquals('custom.FreshJava\n', Files.readString(freshFile, StandardCharsets.UTF_8))
        }

        // With mergeResource, custom JavaCompiler rewrite merges cleanly
        Files.writeString(existing, 'custom.OldA\n', StandardCharsets.UTF_8)
        Files.setLastModifiedTime(existing, originalMtime)
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(makeConfig(), loader)
            unit.compilerFactory = { CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    Files.writeString(existing, 'custom.NewB\n', StandardCharsets.UTF_8)
                    Files.setLastModifiedTime(existing, updatedMtime)
                } as JavaCompiler
            } as JavaCompilerFactory
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                unit.mergeResource(
                        CompilationResource.ofUtf8('META-INF/services/custom.Spi', 'custom.GroovyPeer\n'),
                        CompilationResource.mergeServiceEntries())
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CLASS_GENERATION)

            unit.compile()
            assertEquals('custom.NewB\ncustom.GroovyPeer\n', Files.readString(existing, StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void jointCompilationSourceOutputReadOnlyProcessorPhasedCompileRewindAndUnitReuse(@TempDir Path tempDir) {
        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)
        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyOne = srcDir.resolve('GroovyOne.groovy')
        Path groovyTwo = srcDir.resolve('GroovyTwo.groovy')
        Files.writeString(javaFile, 'package joint;\n@Deprecated\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyOne, 'package joint\nclass GroovyOne {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyTwo, 'package joint\nclass GroovyTwo {}\n', StandardCharsets.UTF_8)

        // 1. SOURCE_OUTPUT resolving to CLASS_OUTPUT clashes; separate -s does not
        Path srcOutProc = compileSourceOutputProcessor(tempDir.resolve('srcout-proc'), 'META-INF/from-src-out.txt', 'from-javac')
        Path sharedOut = tempDir.resolve('shared-out')
        Files.createDirectories(sharedOut)
        def sharedCfg = new CompilerConfiguration()
        sharedCfg.setTargetDirectory(sharedOut.toFile())
        sharedCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', srcOutProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.SourceOutputProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(sharedCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/from-src-out.txt', 'from-groovy'))
            assertThrows(CompilationFailedException) { unit.compile() }
            assertEquals('from-javac', Files.readString(sharedOut.resolve('META-INF/from-src-out.txt'), StandardCharsets.UTF_8))
        }

        Path separateOut = tempDir.resolve('separate-out')
        Path genSrcOut = tempDir.resolve('gen-src')
        Files.createDirectories(separateOut)
        Files.createDirectories(genSrcOut)
        def separateCfg = new CompilerConfiguration()
        separateCfg.setTargetDirectory(separateOut.toFile())
        separateCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['s', genSrcOut.toAbsolutePath().toString(),
                                                   'processorpath', srcOutProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.SourceOutputProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(separateCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/from-src-out.txt', 'from-groovy'))
            unit.compile()
            assertEquals('from-javac', Files.readString(genSrcOut.resolve('META-INF/from-src-out.txt'), StandardCharsets.UTF_8))
            assertEquals('from-groovy', Files.readString(separateOut.resolve('META-INF/from-src-out.txt'), StandardCharsets.UTF_8))
        }

        // 2. Read-only AP (Filer.getResource) does not trigger false clash
        Path readOnlyProc = compileReadOnlyProcessor(tempDir.resolve('ro-proc'), 'META-INF/readonly.txt')
        Path roOut = tempDir.resolve('ro-out')
        Path existingRo = roOut.resolve('META-INF/readonly.txt')
        Files.createDirectories(existingRo.parent)
        Files.writeString(existingRo, 'prior-build\n', StandardCharsets.UTF_8)
        def roCfg = new CompilerConfiguration()
        roCfg.setTargetDirectory(roOut.toFile())
        roCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', readOnlyProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.ReadOnlyProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(roCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/readonly.txt', 'groovy-updated\n'))
            unit.compile()
            assertEquals('groovy-updated\n', Files.readString(existingRo, StandardCharsets.UTF_8))
        }

        // 3. Phased compile retains javac records; late-source rewind merges cleanly; unit reuse clears prior javac records
        String spiPath = 'META-INF/services/joint.LifecycleSpi'
        Path svcProc = compileServiceWritingProcessor(tempDir.resolve('svc-proc'), spiPath, 'joint.JavaImpl\n')
        Path lifeOut = tempDir.resolve('life-out')
        Files.createDirectories(lifeOut)
        def lifeCfg = new CompilerConfiguration()
        lifeCfg.setTargetDirectory(lifeOut.toFile())
        lifeCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', svcProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.ServiceWritingProcessor'] as String[]
        ]

        // Phased compile: CLASS_GENERATION then OUTPUT still catches unmerged clash
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(lifeCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'joint.GroovyOne') unit.addResource(CompilationResource.ofUtf8(spiPath, 'joint.GroovyOne\n'))
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.compile(Phases.CLASS_GENERATION)
            assertThrows(CompilationFailedException) { unit.compile(Phases.OUTPUT) }
            assertEquals('joint.JavaImpl\n', Files.readString(lifeOut.resolve(spiPath), StandardCharsets.UTF_8))
        }

        // Late-source rewind in FINALIZATION + unit reuse
        Path rewindOut = tempDir.resolve('rewind-out')
        Files.createDirectories(rewindOut)
        def rewindCfg = new CompilerConfiguration()
        rewindCfg.setTargetDirectory(rewindOut.toFile())
        rewindCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', svcProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.ServiceWritingProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(rewindCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            boolean queuedSecond = false
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'joint.GroovyOne' || cn.name == 'joint.GroovyTwo') {
                    unit.mergeResource(CompilationResource.ofUtf8(spiPath, cn.name + '\n'), CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (!queuedSecond && cn.name == 'joint.GroovyOne') {
                    queuedSecond = true
                    unit.addSource(groovyTwo.toFile())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.FINALIZATION)

            unit.compile()
            assertEquals('joint.JavaImpl\njoint.GroovyOne\njoint.GroovyTwo\n',
                    Files.readString(rewindOut.resolve(spiPath), StandardCharsets.UTF_8))

            // Unit reuse with no Java sources clears previous javac records so plain addResource succeeds
            Path groovyThree = srcDir.resolve('GroovyThree.groovy')
            Files.writeString(groovyThree, 'package joint\nclass GroovyThree {}\n', StandardCharsets.UTF_8)
            unit.addSources([groovyThree.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8(spiPath, 'joint.GroovyThree\n'))
            unit.compile()
            assertEquals('joint.GroovyThree\n', Files.readString(rewindOut.resolve(spiPath), StandardCharsets.UTF_8))
        }

        // 4. Generated Java source under shared SOURCE_OUTPUT clashes; separate -s does not
        Path genSrcProc = compileGeneratedJavaSourceProcessor(tempDir.resolve('gensrc-proc'), 'gen.GeneratedFromAp')
        Path sharedGenOut = tempDir.resolve('shared-gen-out')
        Files.createDirectories(sharedGenOut)
        def sharedGenCfg = new CompilerConfiguration()
        sharedGenCfg.setTargetDirectory(sharedGenOut.toFile())
        sharedGenCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['processorpath', genSrcProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.GeneratedJavaSourceProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(sharedGenCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('gen/GeneratedFromAp.java', '// overwrite'))
            def thrown = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(thrown.message.contains('gen/GeneratedFromAp.java'))
        }

        Path separateGenOut = tempDir.resolve('sep-gen-out')
        Path separateGenSrc = tempDir.resolve('sep-gen-src')
        Files.createDirectories(separateGenOut)
        Files.createDirectories(separateGenSrc)
        def sepGenCfg = new CompilerConfiguration()
        sepGenCfg.setTargetDirectory(separateGenOut.toFile())
        sepGenCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['s', separateGenSrc.toAbsolutePath().toString(),
                                                   'processorpath', genSrcProc.toAbsolutePath().toString(),
                                                   'processor', 'testproc.GeneratedJavaSourceProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(sepGenCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('gen/GeneratedFromAp.java', '// separate-ok'))
            unit.compile()
            assertEquals('// separate-ok', Files.readString(separateGenOut.resolve('gen/GeneratedFromAp.java'), StandardCharsets.UTF_8))
            assertTrue(Files.exists(separateGenSrc.resolve('gen/GeneratedFromAp.java')))
        }

        // 5. MEM_CLASS_OUTPUT late-source rewind during FINALIZATION and compile(OUTPUT) followed by compile()
        def memCfg = new CompilerConfiguration()
        memCfg.setTargetDirectory((File) null)
        memCfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB)        : true,
                (CompilerConfiguration.MEM_CLASS_OUTPUT): true,
                namedValues                             : ['processorpath', svcProc.toAbsolutePath().toString(),
                                                           'processor', 'testproc.ServiceWritingProcessor'] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(memCfg, loader)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            boolean queuedMemSecond = false
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'joint.GroovyOne' || cn.name == 'joint.GroovyTwo') {
                    unit.mergeResource(CompilationResource.ofUtf8(spiPath, cn.name + '\n'), CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (!queuedMemSecond && cn.name == 'joint.GroovyOne') {
                    queuedMemSecond = true
                    unit.addSource(groovyTwo.toFile())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.FINALIZATION)

            unit.compile()
            assertEquals('joint.JavaImpl\njoint.GroovyOne\njoint.GroovyTwo\n',
                    loader.getResourceAsStream(spiPath).getText('UTF-8'))
        }

        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(memCfg, loader)
            unit.addSources([groovyOne.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/phased-out.txt', 'v1'))
            unit.compile(Phases.OUTPUT)
            assertEquals('v1', loader.getResourceAsStream('META-INF/phased-out.txt').getText('UTF-8'))
            assertNull(unit.readExistingResource('META-INF/phased-out.txt'))

            unit.addSources([groovyTwo.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('META-INF/phased-out.txt', 'v2'))
            unit.compile()
            assertEquals('v2', loader.getResourceAsStream('META-INF/phased-out.txt').getText('UTF-8'))
        }
    }

    // GROOVY-12925
    @Test
    void separateJavacAnnotationProcessorThenPlainCompilationUnitMergesServiceFile(@TempDir Path tempDir) {
        String spiPath = 'META-INF/services/sep.Spi'
        Path procClasses = compileServiceWritingProcessor(tempDir.resolve('proc'), spiPath, 'sep.JavaImpl\n')
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyOne = srcDir.resolve('GroovyOne.groovy')
        Path groovyTwo = srcDir.resolve('GroovyTwo.groovy')
        Files.writeString(javaFile, 'package sep;\n@Deprecated\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyOne, 'package sep\nclass GroovyOne {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyTwo, 'package sep\nclass GroovyTwo {}\n', StandardCharsets.UTF_8)

        // Step 1 (separate javac / maven-compiler-plugin): run real javac + AP into target/classes
        def javac = ToolProvider.systemJavaCompiler
        assertNotNull(javac)
        int rc = javac.run(null, null, null,
                '-d', outDir.toAbsolutePath().toString(),
                '-processorpath', procClasses.toAbsolutePath().toString(),
                '-processor', 'testproc.ServiceWritingProcessor',
                javaFile.toAbsolutePath().toString())
        assertEquals(0, rc, 'Separate javac step failed')
        assertEquals('sep.JavaImpl\n', Files.readString(outDir.resolve(spiPath), StandardCharsets.UTF_8))

        // Step 2 (separate plain CompilationUnit / gmavenplus:compile): read back and merge into target/classes
        def runPlainGroovyCompile = { ->
            def cfg = new CompilerConfiguration()
            cfg.setTargetDirectory(outDir.toFile())
            cfg.setClasspathList([outDir.toAbsolutePath().toString()])
            def unit = new CompilationUnit(cfg)
            unit.addSources([groovyOne.toFile(), groovyTwo.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                assertNotNull(unit.readExistingResource(spiPath))
                unit.mergeResource(
                        CompilationResource.ofUtf8(spiPath, cn.name + '\n', ResourceOrigin.ofClassNodes(cn)),
                        CompilationResource.mergeServiceEntries())
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.compile()
            unit
        }

        def unit1 = runPlainGroovyCompile()
        assertEquals('sep.JavaImpl\nsep.GroovyOne\nsep.GroovyTwo\n',
                Files.readString(outDir.resolve(spiPath), StandardCharsets.UTF_8))
        assertEquals(ResourceOrigin.unknown(), unit1.getResource(spiPath).origin)

        // Step 3 (non-clean rebuild): second plain CompilationUnit run remains idempotent
        runPlainGroovyCompile()
        assertEquals('sep.JavaImpl\nsep.GroovyOne\nsep.GroovyTwo\n',
                Files.readString(outDir.resolve(spiPath), StandardCharsets.UTF_8))
    }

    // GROOVY-12925
    @Test
    void recordJavaGeneratedResourceValidatesPathAndPhase(@TempDir Path tempDir) {
        def freshCfg = new CompilerConfiguration()
        freshCfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        def freshUnit = new JavaAwareCompilationUnit(freshCfg)
        assertThrows(NullPointerException) { freshUnit.recordJavaGeneratedResource(null) }
        assertThrows(IllegalArgumentException) { freshUnit.recordJavaGeneratedResource('') }
        assertThrows(IllegalArgumentException) { freshUnit.recordJavaGeneratedResource('/META-INF/a.txt') }
        assertThrows(IllegalArgumentException) { freshUnit.recordJavaGeneratedResource('../escape.txt') }
        assertThrows(IllegalArgumentException) { freshUnit.recordJavaGeneratedResource('custom/JavaImpl.class') }
        assertThrows(IllegalStateException) { freshUnit.recordJavaGeneratedResource('META-INF/before-compile.txt') }

        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        Path groovyFile = srcDir.resolve('PhaseCheck.groovy')
        Files.writeString(groovyFile, 'package custom\nclass PhaseCheck {}\n', StandardCharsets.UTF_8)

        def cfg = new CompilerConfiguration()
        cfg.setTargetDirectory(outDir.toFile())
        cfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(cfg, loader)
            unit.addSources([groovyFile.toFile()] as File[])
            boolean rejectedDuringOutput = false
            unit.addPhaseOperation({ GroovyClass gc ->
                assertThrows(IllegalStateException) { unit.recordJavaGeneratedResource('META-INF/during-output.txt') }
                rejectedDuringOutput = true
            } as CompilationUnit.IGroovyClassOperation)
            unit.compile()
            assertTrue(rejectedDuringOutput)
            assertThrows(IllegalStateException) { unit.recordJavaGeneratedResource('META-INF/after-output.txt') }
        }
    }

    // GROOVY-12925
    @Test
    void customJavaCompilerRecordJavaGeneratedResourceDetectsIdenticalRewriteClash(@TempDir Path tempDir) {
        String spiPath = 'META-INF/services/custom.Spi'
        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)
        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Files.writeString(javaFile, 'package custom;\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package custom\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)

        // Control case: rewriting identical bytes with the same timestamp is invisible to best-effort diffing alone.
        Path controlOut = tempDir.resolve('control-classes')
        Path controlSpi = controlOut.resolve(spiPath)
        Files.createDirectories(controlSpi.parent)
        Files.writeString(controlSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
        def controlMtime = Files.getLastModifiedTime(controlSpi)
        def controlCfg = new CompilerConfiguration()
        controlCfg.setTargetDirectory(controlOut.toFile())
        controlCfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(controlCfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    Files.writeString(controlSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
                    Files.setLastModifiedTime(controlSpi, controlMtime)
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'custom.GroovyImpl') {
                    unit.addResource(CompilationResource.ofUtf8(spiPath, 'custom.GroovyImpl\n'))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.compile()
            assertEquals('custom.GroovyImpl\n', Files.readString(controlSpi, StandardCharsets.UTF_8))
        }

        // With recordJavaGeneratedResource(path), the same identical-rewrite clash is caught.
        Path recordedOut = tempDir.resolve('recorded-classes')
        Path recordedSpi = recordedOut.resolve(spiPath)
        Files.createDirectories(recordedSpi.parent)
        Files.writeString(recordedSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
        def recordedMtime = Files.getLastModifiedTime(recordedSpi)
        def recordedCfg = new CompilerConfiguration()
        recordedCfg.setTargetDirectory(recordedOut.toFile())
        recordedCfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(recordedCfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    Files.writeString(recordedSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
                    Files.setLastModifiedTime(recordedSpi, recordedMtime)
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource(spiPath)
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'custom.GroovyImpl') {
                    unit.addResource(CompilationResource.ofUtf8(spiPath, 'custom.GroovyImpl\n'))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            def ex = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(ex.message.contains("Generated resource '${spiPath}' conflicts with a resource already produced during joint compilation"),
                    "Unexpected error message: ${ex.message}")
            assertEquals('custom.JavaImpl\n', Files.readString(recordedSpi, StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void customJavaCompilerRecordJavaGeneratedResourceAllowsMergeAndClearsAcrossCompilations(@TempDir Path tempDir) {
        String spiPath = 'META-INF/services/custom.Spi'
        Path srcDir = tempDir.resolve('src')
        Files.createDirectories(srcDir)
        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyOne = srcDir.resolve('GroovyOne.groovy')
        Path groovyTwo = srcDir.resolve('GroovyTwo.groovy')
        Files.writeString(javaFile, 'package custom;\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyOne, 'package custom\nclass GroovyOne {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyTwo, 'package custom\nclass GroovyTwo {}\n', StandardCharsets.UTF_8)

        // 1. Opt-in mergeResource combines pre-existing baseline with Groovy entry even when recorded
        Path mergeOut = tempDir.resolve('merge-classes')
        Path mergeSpi = mergeOut.resolve(spiPath)
        Files.createDirectories(mergeSpi.parent)
        Files.writeString(mergeSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
        def mergeCfg = new CompilerConfiguration()
        mergeCfg.setTargetDirectory(mergeOut.toFile())
        mergeCfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(mergeCfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource(spiPath)
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'custom.GroovyOne') {
                    unit.mergeResource(
                            CompilationResource.ofUtf8(spiPath, 'custom.GroovyOne\n', ResourceOrigin.ofClassNodes(cn)),
                            CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.compile()
            assertEquals('custom.JavaImpl\ncustom.GroovyOne\n', Files.readString(mergeSpi, StandardCharsets.UTF_8))
        }

        // 2. Recorded paths clear across subsequent compilations on the same unit
        Path reuseOut = tempDir.resolve('reuse-classes')
        Path reuseSpi = reuseOut.resolve(spiPath)
        Files.createDirectories(reuseSpi.parent)
        Files.writeString(reuseSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
        def reuseCfg = new CompilerConfiguration()
        reuseCfg.setTargetDirectory(reuseOut.toFile())
        reuseCfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        int customCompileRuns = 0
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(reuseCfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    customCompileRuns++
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource(spiPath)
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.compile()
            assertEquals(1, customCompileRuns)

            unit.addSources([groovyTwo.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'custom.GroovyTwo') {
                    unit.addResource(CompilationResource.ofUtf8(spiPath, 'custom.GroovyTwo\n'))
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)
            unit.compile()
            assertEquals(1, customCompileRuns)
            assertEquals('custom.GroovyTwo\n', Files.readString(reuseSpi, StandardCharsets.UTF_8))
        }

        // 3. Recorded paths survive a paused compilation resumed through OUTPUT
        Path pausedOut = tempDir.resolve('paused-classes')
        Path pausedSpi = pausedOut.resolve(spiPath)
        Files.createDirectories(pausedSpi.parent)
        Files.writeString(pausedSpi, 'custom.JavaImpl\n', StandardCharsets.UTF_8)
        def pausedCfg = new CompilerConfiguration()
        pausedCfg.setTargetDirectory(pausedOut.toFile())
        pausedCfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        int pausedCompileRuns = 0
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(pausedCfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration cfg ->
                { List<String> files, CompilationUnit cu ->
                    pausedCompileRuns++
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource(spiPath)
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyOne.toFile()] as File[])
            unit.compile(Phases.CANONICALIZATION)
            assertEquals(1, pausedCompileRuns)

            unit.addResource(CompilationResource.ofUtf8(spiPath, 'custom.GroovyOne\n'))
            def ex = assertThrows(CompilationFailedException) { unit.compile() }
            assertEquals(1, pausedCompileRuns)
            assertTrue(ex.message.contains("Generated resource '${spiPath}' conflicts with a resource already produced during joint compilation"))
            assertEquals('custom.JavaImpl\n', Files.readString(pausedSpi, StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void nativeHeaderOutputUnderTargetDirectoryConflictsWithStagedResource(@TempDir Path tempDir) {
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path javaFile = srcDir.resolve('NativeSample.java')
        Path groovyFile = srcDir.resolve('GroovyCompanion.groovy')
        Files.writeString(javaFile, 'package hdr;\npublic class NativeSample { public native void ping(); }\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package hdr\nclass GroovyCompanion {}\n', StandardCharsets.UTF_8)

        def cfg = new CompilerConfiguration()
        cfg.setTargetDirectory(outDir.toFile())
        cfg.jointCompilationOptions = [
                (CompilerConfiguration.MEM_STUB): true,
                namedValues                     : ['h', outDir.toAbsolutePath().toString()] as String[]
        ]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(cfg, loader)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addResource(CompilationResource.ofUtf8('hdr_NativeSample.h', '// clashing header\n'))

            def ex = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(ex.message.contains("Generated resource 'hdr_NativeSample.h' conflicts with a resource already produced during joint compilation"),
                    "Unexpected error message: ${ex.message}")
            assertTrue(Files.readString(outDir.resolve('hdr_NativeSample.h'), StandardCharsets.UTF_8).contains('Java_hdr_NativeSample_ping'))
        }
    }

    // GROOVY-12925
    @Test
    void customJavaCompilerExactMergeStillDetectsMismatchedCaseAlias(@TempDir Path tempDir) {
        Path probeLower = tempDir.resolve('alias-probe.txt')
        Files.writeString(probeLower, 'probe', StandardCharsets.UTF_8)
        Path probeUpper = tempDir.resolve('ALIAS-PROBE.TXT')
        Assumptions.assumeTrue(Files.exists(probeUpper) && Files.isSameFile(probeLower, probeUpper),
                'Filesystem is case-sensitive')

        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Files.writeString(javaFile, 'package alias;\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package alias\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)

        Path existingFile = outDir.resolve('META-INF/Config.txt')
        Files.createDirectories(existingFile.parent)
        Files.writeString(existingFile, 'java-entry\n', StandardCharsets.UTF_8)

        def cfg = new CompilerConfiguration()
        cfg.setTargetDirectory(outDir.toFile())
        cfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(cfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration c ->
                { List<String> files, CompilationUnit cu ->
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource('META-INF/config.txt')
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource('META-INF/Config.txt')
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'alias.GroovyImpl') {
                    unit.mergeResource(
                            CompilationResource.ofUtf8('META-INF/config.txt', 'groovy-entry\n', ResourceOrigin.ofClassNodes(cn)),
                            CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            def ex = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(ex.message.contains("Generated resource 'META-INF/config.txt' conflicts with resource 'META-INF/Config.txt'"),
                    "Unexpected error message: ${ex.message}")
            assertEquals('java-entry\n', Files.readString(existingFile, StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void customJavaCompilerExactMergeStillDetectsHardLinkAlias(@TempDir Path tempDir) {
        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path primary = outDir.resolve('META-INF/primary.txt')
        Path aliasLink = outDir.resolve('META-INF/alias-link.txt')
        Files.createDirectories(primary.parent)
        Files.writeString(primary, 'java-entry\n', StandardCharsets.UTF_8)
        try {
            Files.createLink(aliasLink, primary)
        } catch (UnsupportedOperationException | IOException e) {
            Assumptions.assumeTrue(false, "Hard links unavailable: ${e.message}")
        }

        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Files.writeString(javaFile, 'package link;\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package link\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)

        def cfg = new CompilerConfiguration()
        cfg.setTargetDirectory(outDir.toFile())
        cfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(cfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration c ->
                { List<String> files, CompilationUnit cu ->
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource('META-INF/primary.txt')
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource('META-INF/alias-link.txt')
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'link.GroovyImpl') {
                    unit.mergeResource(
                            CompilationResource.ofUtf8('META-INF/primary.txt', 'groovy-entry\n', ResourceOrigin.ofClassNodes(cn)),
                            CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            def ex = assertThrows(CompilationFailedException) { unit.compile() }
            assertTrue(ex.message.contains("Generated resource 'META-INF/primary.txt' conflicts with resource 'META-INF/alias-link.txt'"),
                    "Unexpected error message: ${ex.message}")
            assertEquals('java-entry\n', Files.readString(primary, StandardCharsets.UTF_8))
        }
    }

    // GROOVY-12925
    @Test
    void customJavaCompilerExplicitRecordingDoesNotConflictWithPreexistingDifferentCaseOnDisk(@TempDir Path tempDir) {
        Path probeLower = tempDir.resolve('rename-probe.txt')
        Files.writeString(probeLower, 'probe', StandardCharsets.UTF_8)
        Path probeUpper = tempDir.resolve('RENAME-PROBE.TXT')
        Assumptions.assumeTrue(Files.exists(probeUpper) && Files.isSameFile(probeLower, probeUpper),
                'Filesystem is case-sensitive')

        Path srcDir = tempDir.resolve('src')
        Path outDir = tempDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)

        Path javaFile = srcDir.resolve('JavaImpl.java')
        Path groovyFile = srcDir.resolve('GroovyImpl.groovy')
        Files.writeString(javaFile, 'package rename;\npublic class JavaImpl {}\n', StandardCharsets.UTF_8)
        Files.writeString(groovyFile, 'package rename\nclass GroovyImpl {}\n', StandardCharsets.UTF_8)

        // Pre-existing file from a previous build with older casing on a case-insensitive filesystem
        Path existingFile = outDir.resolve('META-INF/Config.txt')
        Files.createDirectories(existingFile.parent)
        Files.writeString(existingFile, 'old-java-entry\n', StandardCharsets.UTF_8)

        def cfg = new CompilerConfiguration()
        cfg.setTargetDirectory(outDir.toFile())
        cfg.jointCompilationOptions = [(CompilerConfiguration.MEM_STUB): true]
        try (def loader = new GroovyClassLoader(this.class.classLoader)) {
            def unit = new JavaAwareCompilationUnit(cfg, loader)
            unit.setCompilerFactory({ CompilerConfiguration c ->
                { List<String> files, CompilationUnit cu ->
                    // Custom compiler writes logical lowercase spelling onto the existing uppercase disk entry
                    Files.writeString(outDir.resolve('META-INF/config.txt'), 'rename.JavaImpl\n', StandardCharsets.UTF_8)
                    if (cu instanceof JavaAwareCompilationUnit) {
                        ((JavaAwareCompilationUnit) cu).recordJavaGeneratedResource('META-INF/config.txt')
                    }
                } as JavaCompiler
            } as JavaCompilerFactory)
            unit.addSources([javaFile.toFile(), groovyFile.toFile()] as File[])
            unit.addPhaseOperation({ SourceUnit s, GeneratorContext c, ClassNode cn ->
                if (cn.name == 'rename.GroovyImpl') {
                    unit.mergeResource(
                            CompilationResource.ofUtf8('META-INF/config.txt', 'rename.GroovyImpl\n', ResourceOrigin.ofClassNodes(cn)),
                            CompilationResource.mergeServiceEntries())
                }
            } as CompilationUnit.IPrimaryClassNodeOperation, Phases.CANONICALIZATION)

            unit.compile()
            assertEquals('rename.JavaImpl\nrename.GroovyImpl\n', Files.readString(existingFile, StandardCharsets.UTF_8))
        }
    }

    private static Path compileGeneratedJavaSourceProcessor(Path workDir, String className) {
        Path srcDir = workDir.resolve('src/testproc')
        Path outDir = workDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        int dot = className.lastIndexOf('.')
        String pkg = dot > 0 ? className.substring(0, dot) : ''
        String simple = dot > 0 ? className.substring(dot + 1) : className
        String pkgDecl = pkg.isEmpty() ? '' : "package ${pkg}; "
        Path procSrc = srcDir.resolve('GeneratedJavaSourceProcessor.java')
        Files.writeString(procSrc, """\
            package testproc;

            import javax.annotation.processing.AbstractProcessor;
            import javax.annotation.processing.RoundEnvironment;
            import javax.annotation.processing.SupportedAnnotationTypes;
            import javax.lang.model.SourceVersion;
            import javax.lang.model.element.TypeElement;
            import javax.tools.JavaFileObject;
            import java.io.IOException;
            import java.io.Writer;
            import java.util.Set;

            @SupportedAnnotationTypes("*")
            public final class GeneratedJavaSourceProcessor extends AbstractProcessor {
                private boolean written;

                @Override
                public SourceVersion getSupportedSourceVersion() {
                    return SourceVersion.latestSupported();
                }

                @Override
                public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
                    if (!written && !roundEnv.processingOver()) {
                        written = true;
                        try {
                            JavaFileObject file = processingEnv.getFiler().createSourceFile("${className}");
                            try (Writer writer = file.openWriter()) {
                                writer.write("${pkgDecl}public class ${simple} {}");
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }
                    return false;
                }
            }
            """.stripIndent(), StandardCharsets.UTF_8)
        compileProcessor(procSrc, outDir)
        return outDir
    }

    private static Path compileServiceWritingProcessor(Path workDir, String resourcePath, String content) {
        Path srcDir = workDir.resolve('src/testproc')
        Path outDir = workDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        Path procSrc = srcDir.resolve('ServiceWritingProcessor.java')
        String escapedContent = content.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n')
        Files.writeString(procSrc, """\
            package testproc;

            import javax.annotation.processing.AbstractProcessor;
            import javax.annotation.processing.RoundEnvironment;
            import javax.annotation.processing.SupportedAnnotationTypes;
            import javax.lang.model.SourceVersion;
            import javax.lang.model.element.TypeElement;
            import javax.tools.FileObject;
            import javax.tools.StandardLocation;
            import java.io.IOException;
            import java.io.Writer;
            import java.util.Set;

            @SupportedAnnotationTypes("*")
            public final class ServiceWritingProcessor extends AbstractProcessor {
                private boolean written;

                @Override
                public SourceVersion getSupportedSourceVersion() {
                    return SourceVersion.latestSupported();
                }

                @Override
                public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
                    if (!written && !roundEnv.processingOver()) {
                        written = true;
                        try {
                            FileObject file = processingEnv.getFiler().createResource(
                                    StandardLocation.CLASS_OUTPUT, "", "${resourcePath}");
                            try (Writer writer = file.openWriter()) {
                                writer.write("${escapedContent}");
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }
                    return false;
                }
            }
            """.stripIndent(), StandardCharsets.UTF_8)
        compileProcessor(procSrc, outDir)
        return outDir
    }

    private static Path compileAnnotatedRootListingProcessor(Path workDir, String resourcePath) {
        Path srcDir = workDir.resolve('src/testproc')
        Path outDir = workDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        Path procSrc = srcDir.resolve('AnnotatedRootListingProcessor.java')
        Files.writeString(procSrc, """\
            package testproc;

            import javax.annotation.processing.AbstractProcessor;
            import javax.annotation.processing.RoundEnvironment;
            import javax.annotation.processing.SupportedAnnotationTypes;
            import javax.lang.model.SourceVersion;
            import javax.lang.model.element.Element;
            import javax.lang.model.element.TypeElement;
            import javax.tools.FileObject;
            import javax.tools.StandardLocation;
            import java.io.IOException;
            import java.io.Writer;
            import java.util.Set;
            import java.util.TreeSet;

            @SupportedAnnotationTypes("java.lang.Deprecated")
            public final class AnnotatedRootListingProcessor extends AbstractProcessor {
                private final Set<String> seen = new TreeSet<>();

                @Override
                public SourceVersion getSupportedSourceVersion() {
                    return SourceVersion.latestSupported();
                }

                @Override
                public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
                    for (Element e : roundEnv.getElementsAnnotatedWith(Deprecated.class)) {
                        if (e instanceof TypeElement te) {
                            seen.add(te.getQualifiedName().toString());
                        }
                    }
                    if (roundEnv.processingOver() && !seen.isEmpty()) {
                        try {
                            FileObject file = processingEnv.getFiler().createResource(
                                    StandardLocation.CLASS_OUTPUT, "", "${resourcePath}");
                            try (Writer writer = file.openWriter()) {
                                for (String name : seen) {
                                    writer.write(name + "\\n");
                                }
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }
                    return false;
                }
            }
            """.stripIndent(), StandardCharsets.UTF_8)
        compileProcessor(procSrc, outDir)
        return outDir
    }

    private static Path compileSourceOutputProcessor(Path workDir, String resourcePath, String content) {
        Path srcDir = workDir.resolve('src/testproc')
        Path outDir = workDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        Path procSrc = srcDir.resolve('SourceOutputProcessor.java')
        String escapedContent = content.replace('\\', '\\\\').replace('"', '\\"').replace('\n', '\\n')
        Files.writeString(procSrc, """\
            package testproc;

            import javax.annotation.processing.AbstractProcessor;
            import javax.annotation.processing.RoundEnvironment;
            import javax.annotation.processing.SupportedAnnotationTypes;
            import javax.lang.model.SourceVersion;
            import javax.lang.model.element.TypeElement;
            import javax.tools.FileObject;
            import javax.tools.StandardLocation;
            import java.io.IOException;
            import java.io.Writer;
            import java.util.Set;

            @SupportedAnnotationTypes("*")
            public final class SourceOutputProcessor extends AbstractProcessor {
                private boolean written;

                @Override
                public SourceVersion getSupportedSourceVersion() {
                    return SourceVersion.latestSupported();
                }

                @Override
                public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
                    if (!written && !roundEnv.processingOver()) {
                        written = true;
                        try {
                            FileObject file = processingEnv.getFiler().createResource(
                                    StandardLocation.SOURCE_OUTPUT, "", "${resourcePath}");
                            try (Writer writer = file.openWriter()) {
                                writer.write("${escapedContent}");
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }
                    return false;
                }
            }
            """.stripIndent(), StandardCharsets.UTF_8)
        compileProcessor(procSrc, outDir)
        return outDir
    }

    private static Path compileReadOnlyProcessor(Path workDir, String resourcePath) {
        Path srcDir = workDir.resolve('src/testproc')
        Path outDir = workDir.resolve('classes')
        Files.createDirectories(srcDir)
        Files.createDirectories(outDir)
        Path procSrc = srcDir.resolve('ReadOnlyProcessor.java')
        Files.writeString(procSrc, """\
            package testproc;

            import javax.annotation.processing.AbstractProcessor;
            import javax.annotation.processing.RoundEnvironment;
            import javax.annotation.processing.SupportedAnnotationTypes;
            import javax.lang.model.SourceVersion;
            import javax.lang.model.element.TypeElement;
            import javax.tools.FileObject;
            import javax.tools.StandardLocation;
            import java.io.IOException;
            import java.util.Set;

            @SupportedAnnotationTypes("*")
            public final class ReadOnlyProcessor extends AbstractProcessor {
                private boolean read;

                @Override
                public SourceVersion getSupportedSourceVersion() {
                    return SourceVersion.latestSupported();
                }

                @Override
                public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
                    if (!read && !roundEnv.processingOver()) {
                        read = true;
                        try {
                            FileObject file = processingEnv.getFiler().getResource(
                                    StandardLocation.CLASS_OUTPUT, "", "${resourcePath}");
                            CharSequence content = file.getCharContent(true);
                            if (content == null || content.length() == 0) {
                                throw new AssertionError("Expected non-empty existing resource");
                            }
                        } catch (IOException e) {
                            throw new RuntimeException(e);
                        }
                    }
                    return false;
                }
            }
            """.stripIndent(), StandardCharsets.UTF_8)
        compileProcessor(procSrc, outDir)
        return outDir
    }

    private static void compileProcessor(Path procSrc, Path outDir) {
        def javac = ToolProvider.systemJavaCompiler
        assertNotNull(javac)
        int rc = javac.run(null, null, null, '-d', outDir.toAbsolutePath().toString(), procSrc.toAbsolutePath().toString())
        assertEquals(0, rc, "Failed to compile test annotation processor: ${procSrc}")
    }
}
