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

import org.codehaus.groovy.control.CompilerConfiguration
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout

import javax.tools.FileObject
import javax.tools.ForwardingJavaFileManager
import javax.tools.JavaFileManager
import javax.tools.JavaFileObject
import javax.tools.SimpleJavaFileObject
import javax.tools.StandardLocation
import javax.tools.ToolProvider
import java.nio.charset.Charset
import java.nio.file.Path
import java.util.concurrent.TimeUnit

import static groovy.test.GroovyAssert.shouldFail

/**
 * Direct coverage of in-memory javac class output.
 * Joint compilation is covered by {@link MemClassOutputTest}.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
final class InMemoryJavaFileManagerTest {

    private static final byte[] MARKER = [0xCA, 0xFE, 0xBA, 0xBE] as byte[]

    // GROOVY-12711
    @Test
    void testResourceNameRejectsPathsThatEscapeTheMap() {
        assert InMemoryJavaFileManager.resourceName('pkg.Outer$Inner') == 'pkg/Outer$Inner.class'
        shouldFail(IllegalArgumentException) { InMemoryJavaFileManager.resourceName(null) }
        shouldFail(IllegalArgumentException) { InMemoryJavaFileManager.resourceName('') }
        shouldFail(IllegalArgumentException) { InMemoryJavaFileManager.resourceName('..') }
        shouldFail(IllegalArgumentException) { InMemoryJavaFileManager.resourceName('a\\b') }
    }

    // GROOVY-12711
    @Test
    void testClassOutputStaysInTheManager() {
        def compiler = ToolProvider.systemJavaCompiler
        assert compiler != null
        def standard = compiler.getStandardFileManager(null, Locale.ENGLISH, Charset.forName('UTF-8'))
        def sink = new LinkedHashMap<String, byte[]>()
        def manager = new InMemoryJavaFileManager(standard, sink)
        try {
            assert manager.hasLocation(StandardLocation.CLASS_OUTPUT)
            assert manager.getClassLoader(StandardLocation.CLASS_OUTPUT) == null
            shouldFail(NullPointerException) { manager.getClassBytes((String) null) }
            assert manager.getClassBytes('missing.Type') == null

            def options = ['ignored-dir', '-g'].iterator()
            assert manager.handleOption('-d', options)
            assert options.next() == '-g'
            assert manager.handleOption('-d', [].iterator())

            assert manager.list(StandardLocation.CLASS_OUTPUT, 'pkg', null, false).toList().empty
            assert manager.list(StandardLocation.CLASS_OUTPUT, 'pkg', EnumSet.of(JavaFileObject.Kind.SOURCE), true).toList().empty

            def unwritten = manager.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'pkg.Empty', JavaFileObject.Kind.CLASS, null)
            assert manager.getJavaFileForInput(StandardLocation.CLASS_OUTPUT, 'pkg.Empty', JavaFileObject.Kind.CLASS) == null
            assert manager.contains(StandardLocation.CLASS_OUTPUT, unwritten)
            assert !manager.contains(StandardLocation.SOURCE_PATH, unwritten)
            shouldFail(IOException) { unwritten.openInputStream() }

            write(manager, 'pkg.A')
            write(manager, 'pkg.A$Inner')
            write(manager, 'pkg.sub.B')
            write(manager, 'Top')
            assert manager.getClassBytes('pkg.A') == MARKER
            assert sink['pkg/A.class'] == MARKER
            assert sink['pkg/A$Inner.class'] == MARKER

            assert listed(manager, 'pkg', false) as Set == ['pkg.A', 'pkg.A$Inner'] as Set
            assert listed(manager, 'pkg', true) as Set == ['pkg.A', 'pkg.A$Inner', 'pkg.sub.B'] as Set
            assert listed(manager, '', false) as Set == ['Top'] as Set
            assert listed(manager, '', true) as Set == ['pkg.A', 'pkg.A$Inner', 'pkg.sub.B', 'Top'] as Set

            def snapshot = manager.getClassBytes()
            write(manager, 'pkg.Later')
            assert snapshot.keySet() == ['pkg.A', 'pkg.A$Inner', 'pkg.sub.B', 'Top'] as Set
            shouldFail(UnsupportedOperationException) { snapshot.put('x', MARKER) }
            assert 'pkg.Later' in listed(manager, 'pkg', false)

            def again = manager.getJavaFileForInput(StandardLocation.CLASS_OUTPUT, 'pkg.A', JavaFileObject.Kind.CLASS)
            assert manager.isSameFile(unwritten, again) == false
            assert manager.isSameFile(again, manager.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'pkg.A', JavaFileObject.Kind.CLASS, null))
            assert manager.inferBinaryName(StandardLocation.CLASS_OUTPUT, again) == 'pkg.A'

            def fromRelative = manager.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'pkg', 'C.class', null)
            fromRelative.openOutputStream().withCloseable { it.write(MARKER) }
            assert manager.inferBinaryName(StandardLocation.CLASS_OUTPUT, fromRelative) == 'pkg.C'
            def top = manager.getFileForOutput(StandardLocation.CLASS_OUTPUT, '', 'D.class', null)
            assert manager.inferBinaryName(StandardLocation.CLASS_OUTPUT, top) == 'D'
            def nested = manager.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'pkg', 'sub/C.class', null)
            nested.openOutputStream().withCloseable { it.write(MARKER) }
            assert manager.inferBinaryName(StandardLocation.CLASS_OUTPUT, nested) == 'pkg.sub.C'
            def notes = manager.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'pkg', 'notes.txt', null)
            notes.openOutputStream().withCloseable { it.write(MARKER) }
            assert sink['pkg/notes.txt'] == MARKER
            assert manager.getFileForInput(StandardLocation.CLASS_OUTPUT, 'pkg', 'notes.txt').openInputStream().bytes == MARKER

            def generated = manager.getJavaFileForOutput(StandardLocation.SOURCE_OUTPUT, 'gen.Generated', JavaFileObject.Kind.SOURCE, null)
            generated.openWriter().withCloseable { it.write('class Generated {}') }
            assert !new File('gen/Generated.java').exists()
            assert manager.getJavaFileForInput(StandardLocation.SOURCE_OUTPUT, 'gen.Generated', JavaFileObject.Kind.SOURCE)
                    .getCharContent(true).toString().contains('Generated')

            def stub = new MemClassFileObject('stub.Stub', null)
            def discarding = new InMemoryJavaFileManager(standard, sink, [stub] as Set)
            def hidden = discarding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'stub.Stub', JavaFileObject.Kind.CLASS, stub)
            hidden.openOutputStream().withCloseable { it.write(MARKER) }
            assert !sink.containsKey('stub/Stub.class')

            assert again.openInputStream().bytes == MARKER
            assert again.delete()
            assert manager.getClassBytes('pkg.A') == null
            assert !sink.containsKey('pkg/A.class')

            manager.flush()
            manager.close()
            assert manager.getClassBytes('Top') == MARKER
        } finally {
            standard.close()
        }
    }

    // GROOVY-12711
    @Test
    void testNonClassOutputIsForwarded() {
        def compiler = ToolProvider.systemJavaCompiler
        assert compiler != null
        def standard = compiler.getStandardFileManager(null, Locale.ENGLISH, Charset.forName('UTF-8'))
        def manager = new InMemoryJavaFileManager(standard)
        def source = File.createTempFile('mem-fwd', '.java')
        try {
            source.text = 'public class MemFwd {}\n'
            def javaFile = standard.getJavaFileObjects(source).iterator().next()
            assert manager.isSameFile(javaFile, javaFile)
            assert !manager.contains(StandardLocation.CLASS_OUTPUT, javaFile)
            assert manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'no.such.Type', JavaFileObject.Kind.CLASS) == null
            assert manager.hasLocation(StandardLocation.CLASS_PATH) == standard.hasLocation(StandardLocation.CLASS_PATH)
            def remaining = ['left'].iterator()
            assert !manager.handleOption('-not-a-javac-option', remaining)
            assert remaining.next() == 'left'

            def output = File.createTempDir('mem-fwd-out', '')
            try {
                standard.setLocation(StandardLocation.SOURCE_OUTPUT, List.of(output))
                def sourceOut = manager.getJavaFileForOutput(
                        StandardLocation.SOURCE_OUTPUT, 'pkg.Note', JavaFileObject.Kind.SOURCE, null)
                sourceOut.openOutputStream().withCloseable { it.write('// note'.bytes) }
                assert !new File(output, 'pkg/Note.java').exists()
                assert sourceOut.getCharContent(true).toString().contains('note')
                assert manager.getClassBytes().isEmpty()

                def text = manager.getFileForOutput(StandardLocation.SOURCE_OUTPUT, 'pkg', 'readme.txt', null)
                text.openOutputStream().withCloseable { it.write('hi'.bytes) }
                assert new File(output, 'pkg/readme.txt').isFile()
            } finally {
                output.deleteDir()
            }

            def unnamed = manager.getFileForOutput(StandardLocation.CLASS_OUTPUT, null, 'E.class', null)
            assert manager.inferBinaryName(StandardLocation.CLASS_OUTPUT, unnamed) == 'E'
            shouldFail(IOException) {
                manager.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'pkg', null, null)
            }
            assert !manager.isSameFile(javaFile, unnamed)
            assert !manager.contains(StandardLocation.CLASS_PATH, javaFile)
        } finally {
            source.delete()
            standard.close()
        }
    }

    // GROOVY-12711
    @Test
    void testFileObjectIdentityAndEmptyPublish() {
        def sink = new LinkedHashMap<String, byte[]>()
        def first = new MemClassFileObject('pkg.A', sink)
        def second = new MemClassFileObject('pkg.A', sink)
        def other = new MemClassFileObject('pkg.B', null)
        assert first == second
        assert first.hashCode() == second.hashCode()
        assert first != other
        assert first != 'pkg.A'
        assert first.toString().contains('pkg.A')
        assert first.binaryName == 'pkg.A'

        sink['pkg/A.class'] = MARKER
        first.openOutputStream().close()
        assert !sink.containsKey('pkg/A.class')
        assert other.delete()
    }

    // GROOVY-12711
    @Test
    void testManagerRequiresADelegate() {
        def thrown = shouldFail(NullPointerException) {
            new InMemoryJavaFileManager(null)
        }
        assert thrown.message.contains('fileManager')
    }

    @Test
    void testClasspathStoreStageLifecycleAndEmptyMerge() {
        def parent = new GroovyClassLoader(this.class.classLoader)
        try {
            def published = MemClassOutputClasspath.newPublishedOutput()
            published.merge([:])
            assert published.snapshot().isEmpty()
            assert published.get('p/A.class') == null

            def loader = MemClassOutputClasspath.newCompilationLoader(parent, new CompilerConfiguration(), published)
            try {
                assert loader.ownStore() == null
                def store = MemClassOutputClasspath.open(loader)
                assert loader.ownStore().is(store)

                // commit and abort with no open stage are no-ops
                store.commit()
                store.abort()
                assert store.visible().isEmpty()

                // repeated begin() returns the same open stage
                def stage = store.begin()
                assert store.begin().is(stage)
                stage.put('p/Staged.class', MARKER)
                assert store.visible()['p/Staged.class'] == MARKER

                // abort drops the stage
                store.abort()
                assert store.visible().isEmpty()

                // commit publishes staged entries to committed and clears the stage
                store.begin().put('p/Committed.class', MARKER)
                store.commit()
                assert store.visible()['p/Committed.class'] == MARKER

                store.copyCommittedInto(published)
                assert published.get('p/Committed.class') == MARKER
            } finally {
                loader.close()
            }
        } finally {
            parent.close()
        }
    }

    // GROOVY-12751
    @Test
    void testClasspathListsPublishedClassesAndPrefersAnEarlierEntry() {
        def compiler = ToolProvider.systemJavaCompiler
        assert compiler != null
        def standard = compiler.getStandardFileManager(null, Locale.ENGLISH, Charset.forName('UTF-8'))
        def root = File.createTempDir('mem-cp', '')
        def parent = new GroovyClassLoader(this.class.classLoader)
        try {
            def disk = new File(root, 'p/A.class')
            disk.parentFile.mkdirs()
            disk.bytes = [1, 2, 3, 4] as byte[]
            new File(root, 'p/readme.txt').text = 'note'
            standard.setLocation(StandardLocation.CLASS_PATH, List.of(root))

            def publication = new MemClassOutputPublication(parent)
            def first = publication.newCompilationLoader()
            try {
                def published = MemClassOutputClasspath.open(first)
                def stage = published.begin()
                stage.put('p/A.class', MARKER)
                stage.put('p/Only.class', MARKER)
                stage.put('p/A$Inner.class', MARKER)
                stage.put('p/sub/B.class', MARKER)
                stage.put('Top.class', MARKER)
                published.commit()
                publication.publish(first)

                def second = publication.newCompilationLoader()
                try {
                    def store = MemClassOutputClasspath.open(second)
                    store.begin().put('p/Only.class', [9] as byte[])
                    store.commit()
                    def committedOnly = new InMemoryJavaFileManager(standard, [:], null, store)
                    assert committedOnly.getJavaFileForInput(StandardLocation.CLASS_PATH, 'p.Only', JavaFileObject.Kind.CLASS)
                            .openInputStream().bytes == [9] as byte[]

                    def again = store.begin()
                    again.put('p/Only.class', MARKER)
                    again.put('p/Empty.class', new byte[0])
                    again.put('../Evil.class', MARKER)
                    again.put('a\\b.class', MARKER)
                    again.put('p//Odd.class', MARKER)
                    again.put('p/notes.txt', MARKER)
                    def sink = new LinkedHashMap<String, byte[]>()
                    def manager = new InMemoryJavaFileManager(standard, sink, null, store)

                    assert manager.hasLocation(StandardLocation.CLASS_PATH)
                    def listed = names(manager, 'p', false)
                    assert listed.containsAll(['p.A', 'p.Only', 'p.A$Inner'])
                    assert !listed.contains('p.sub.B')
                    assert !listed.contains('p.Empty')
                    assert listed.count { it == 'p.A' } == 1
                    assert names(manager, 'p', true).containsAll(['p.A', 'p.Only', 'p.A$Inner', 'p.sub.B'])
                    assert names(manager, '', false) == ['Top']
                    assert names(manager, null, false) == ['Top']
                    assert names(manager, 'other', false).empty
                    assert manager.list(StandardLocation.CLASS_PATH, 'p', EnumSet.allOf(JavaFileObject.Kind), false)
                            .any { it.kind == JavaFileObject.Kind.OTHER }
                    assert manager.list(StandardLocation.CLASS_PATH, 'p', EnumSet.of(JavaFileObject.Kind.SOURCE), false)
                            .every { it.kind != JavaFileObject.Kind.CLASS }

                    def fromDisk = manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'p.A', JavaFileObject.Kind.CLASS)
                    assert !(fromDisk instanceof MemClassFileObject)
                    assert fromDisk.openInputStream().bytes == [1, 2, 3, 4] as byte[]
                    def only = manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'p.Only', JavaFileObject.Kind.CLASS)
                    assert only instanceof MemClassFileObject
                    assert only.openInputStream().bytes == MARKER
                    assert manager.inferBinaryName(StandardLocation.CLASS_PATH, only) == 'p.Only'
                    assert manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'missing.Type', JavaFileObject.Kind.CLASS) == null
                    assert manager.getJavaFileForInput(StandardLocation.CLASS_PATH, '..', JavaFileObject.Kind.CLASS) == null
                    assert manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'a\\b', JavaFileObject.Kind.CLASS) == null
                    assert manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'p.Only', JavaFileObject.Kind.SOURCE) == null

                    assert manager.getFileForInput(StandardLocation.CLASS_PATH, 'p', 'Only.class').openInputStream().bytes == MARKER
                    assert !(manager.getFileForInput(StandardLocation.CLASS_PATH, 'p', 'A.class') instanceof MemClassFileObject)
                    assert manager.getFileForInput(StandardLocation.CLASS_PATH, 'p', 'notes.txt') == null
                    shouldFail(IllegalArgumentException) {
                        manager.getFileForInput(StandardLocation.CLASS_PATH, 'p', '../Evil.class')
                    }

                    assert manager.contains(StandardLocation.CLASS_PATH, only)
                    assert !manager.contains(StandardLocation.CLASS_PATH, new MemClassFileObject('p.Missing', null))
                    assert !manager.contains(StandardLocation.CLASS_PATH, new MemClassFileObject('p.A', null))
                    assert manager.contains(StandardLocation.CLASS_PATH, fromDisk)
                    assert manager.isSameFile(only, manager.getJavaFileForInput(StandardLocation.CLASS_PATH, 'p.Only', JavaFileObject.Kind.CLASS))

                    def hiding = new ForwardingJavaFileManager<JavaFileManager>(standard) {
                        @Override
                        boolean hasLocation(JavaFileManager.Location location) {
                            location == StandardLocation.CLASS_PATH ? false : super.hasLocation(location)
                        }
                    }
                    def hiddenClasspath = new InMemoryJavaFileManager(hiding, [:], null, store)
                    assert names(hiddenClasspath, 'p', false).contains('p.Only')

                    standard.setLocation(StandardLocation.CLASS_PATH, List.of())
                    def emptyClasspath = new InMemoryJavaFileManager(standard, sink, null, store)
                    assert emptyClasspath.hasLocation(StandardLocation.CLASS_PATH)
                    assert names(emptyClasspath, 'p', false).contains('p.Only')

                    def plain = new GroovyClassLoader(this.class.classLoader)
                    try {
                        def alone = MemClassOutputClasspath.open(plain)
                        alone.begin().put('q/Z.class', MARKER)
                        def plainManager = new InMemoryJavaFileManager(standard, [:], null, alone)
                        assert plainManager.getJavaFileForInput(
                                StandardLocation.CLASS_PATH, 'q.Z', JavaFileObject.Kind.CLASS)
                                .openInputStream().bytes == MARKER
                    } finally {
                        plain.close()
                    }

                    manager.close()
                    assert sink.isEmpty()
                } finally {
                    second.close()
                }
            } finally {
                first.close()
            }
        } finally {
            parent.close()
            root.deleteDir()
            standard.close()
        }
    }

    // GROOVY-9273, GROOVY-12925
    @Test
    void testRecordingJavaFileManager() {
        def compiler = ToolProvider.systemJavaCompiler
        assert compiler != null
        def standard = compiler.getStandardFileManager(null, Locale.ENGLISH, Charset.forName('UTF-8'))
        def root = File.createTempDir('rec-jfm', '')
        try {
            def stubDir = new File(root, 'stubs')
            stubDir.mkdirs()
            def stubFile = new File(stubDir, 'Stub.java')
            stubFile.text = 'public class Stub {}'
            def explicitInStubDir = new File(stubDir, 'Explicit.java')
            explicitInStubDir.text = 'public class Explicit {}'
            def nonExistent = new File(root, 'does-not-exist/Foo.java').toPath()
            assert JavacJavaCompiler.canonicalPath(nonExistent) == nonExistent.toAbsolutePath().normalize()

            def sink = new LinkedHashMap<String, byte[]>()
            def mem = new InMemoryJavaFileManager(standard, sink)
            // Seed a stale module-info.class, root class, and packaged class in CLASS_OUTPUT.
            write(mem, 'module-info')
            write(mem, 'RootClass')
            write(mem, 'demo.Other')

            def memStubSibling = new MemClassFileObject('demo.MemStub', null)
            def diskStubSibling = standard.getJavaFileObjects(stubFile).iterator().next()
            def explicitSibling = standard.getJavaFileObjects(explicitInStubDir).iterator().next()
            def nonFileSibling = new SimpleJavaFileObject(URI.create('mem:///virtual/Gen.java'), JavaFileObject.Kind.SOURCE) {}
            def nullUriSibling = new SimpleJavaFileObject(URI.create('mem:///x'), JavaFileObject.Kind.SOURCE) {
                @Override URI toUri() { null }
            }
            def badFileUriSibling = new SimpleJavaFileObject(URI.create('file://invalid-host/path/Foo.java'), JavaFileObject.Kind.SOURCE) {}

            def stubRoot = JavacJavaCompiler.canonicalPath(stubDir.toPath())
            def explicitPaths = [JavacJavaCompiler.canonicalPath(explicitInStubDir.toPath())] as Set<Path>

            // With hideStaleModuleInfo=true, CLASS_OUTPUT module-info.class is hidden from both getJavaFileForInput and list.
            def hiding = new JavacJavaCompiler.RecordingJavaFileManager(
                    mem, [memStubSibling] as Set<FileObject>, stubRoot, explicitPaths, true)
            assert hiding.getJavaFileForInput(StandardLocation.CLASS_OUTPUT, 'module-info', JavaFileObject.Kind.CLASS) == null
            assert hiding.getJavaFileForInput(StandardLocation.CLASS_OUTPUT, 'module-info', JavaFileObject.Kind.SOURCE) == null
            assert hiding.getJavaFileForInput(StandardLocation.CLASS_OUTPUT, 'demo.Other', JavaFileObject.Kind.CLASS) != null
            assert hiding.getJavaFileForInput(StandardLocation.CLASS_PATH, 'module-info', JavaFileObject.Kind.CLASS) ==
                    mem.getJavaFileForInput(StandardLocation.CLASS_PATH, 'module-info', JavaFileObject.Kind.CLASS)

            // In-memory CLASS_OUTPUT list() hides stale module-info.class while keeping RootClass and demo.Other.
            def listedMem = hiding.list(StandardLocation.CLASS_OUTPUT, '', EnumSet.of(JavaFileObject.Kind.CLASS), true).collect {
                hiding.inferBinaryName(StandardLocation.CLASS_OUTPUT, it)
            }
            assert !listedMem.contains('module-info')
            assert listedMem.contains('RootClass')
            assert listedMem.contains('demo.Other')
            assert hiding.list(StandardLocation.CLASS_OUTPUT, 'demo', EnumSet.of(JavaFileObject.Kind.CLASS), false).collect {
                hiding.inferBinaryName(StandardLocation.CLASS_OUTPUT, it)
            } == ['demo.Other']
            assert hiding.list(StandardLocation.CLASS_PATH, '', EnumSet.of(JavaFileObject.Kind.CLASS), false) != null

            // Disk StandardJavaFileManager CLASS_OUTPUT list() with mixed CLASS and SOURCE kinds.
            def classOutDir = new File(root, 'class-out')
            classOutDir.mkdirs()
            new File(classOutDir, 'module-info.class').bytes = MARKER
            new File(classOutDir, 'RootClass.class').bytes = MARKER
            new File(classOutDir, 'RootSrc.java').text = 'class RootSrc {}'
            standard.setLocation(StandardLocation.CLASS_OUTPUT, List.of(classOutDir))
            def diskHiding = new JavacJavaCompiler.RecordingJavaFileManager(
                    standard, Set.of(), null, Set.of(), true)
            def listedDisk = diskHiding.list(StandardLocation.CLASS_OUTPUT, '', EnumSet.of(JavaFileObject.Kind.CLASS, JavaFileObject.Kind.SOURCE), false).collect {
                diskHiding.inferBinaryName(StandardLocation.CLASS_OUTPUT, it)
            }
            assert !listedDisk.contains('module-info')
            assert listedDisk.contains('RootClass')
            assert listedDisk.contains('RootSrc')
            assert diskHiding.list(StandardLocation.CLASS_OUTPUT, '', EnumSet.of(JavaFileObject.Kind.SOURCE), false).collect {
                diskHiding.inferBinaryName(StandardLocation.CLASS_OUTPUT, it)
            } == ['RootSrc']

            // With hideStaleModuleInfo=false, CLASS_OUTPUT module-info.class is visible via both getJavaFileForInput and list.
            def showing = new JavacJavaCompiler.RecordingJavaFileManager(
                    mem, [memStubSibling] as Set<FileObject>, null, Set.of(), false)
            assert showing.getJavaFileForInput(StandardLocation.CLASS_OUTPUT, 'module-info', JavaFileObject.Kind.CLASS) != null
            assert showing.list(StandardLocation.CLASS_OUTPUT, '', EnumSet.of(JavaFileObject.Kind.CLASS), false).collect {
                showing.inferBinaryName(StandardLocation.CLASS_OUTPUT, it)
            }.contains('module-info')

            // getJavaFileForOutput recording & filtering across all sibling shapes and locations/kinds.
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.NullSibling', JavaFileObject.Kind.CLASS, null)
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.MemStub', JavaFileObject.Kind.CLASS, memStubSibling)
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.DiskStub', JavaFileObject.Kind.CLASS, diskStubSibling)
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.Explicit', JavaFileObject.Kind.CLASS, explicitSibling)
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.NonFile', JavaFileObject.Kind.CLASS, nonFileSibling)
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.NullUri', JavaFileObject.Kind.CLASS, nullUriSibling)
            hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.BadFileUri', JavaFileObject.Kind.CLASS, badFileUriSibling)
            hiding.getJavaFileForOutput(StandardLocation.SOURCE_OUTPUT, 'demo.SrcOut', JavaFileObject.Kind.SOURCE, null)
            shouldFail(IllegalArgumentException) {
                hiding.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.NotClass', JavaFileObject.Kind.OTHER, null)
            }

            // getFileForOutput recording & filtering across package/root/non-class/stub/location shapes.
            hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.gen', 'sub/Extra.class', null)
            hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, '', 'RootExtra.class', null)
            hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, null, 'NullPkgExtra.class', null)
            hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.gen', 'IgnoredStub.class', memStubSibling)
            def unopenedMeta = hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.gen', 'unopened.txt', null)
            assert unopenedMeta != null
            def writtenMeta = hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.gen', 'meta.txt', null)
            writtenMeta.openWriter().withCloseable { it.write('ok') }
            def deletedMeta = hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.gen', 'deleted.txt', null)
            deletedMeta.openOutputStream().withCloseable { it.write(MARKER) }
            assert deletedMeta.delete()
            shouldFail(IOException) {
                hiding.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.gen', null, null)
            }
            def srcOutDir = new File(root, 'src-out')
            srcOutDir.mkdirs()
            standard.setLocation(StandardLocation.SOURCE_OUTPUT, List.of(srcOutDir))
            hiding.getFileForOutput(StandardLocation.SOURCE_OUTPUT, 'demo.gen', 'NotClassOut.class', null)

            assert hiding.recordedClasses() == [
                'demo.NullSibling',
                'demo.Explicit',
                'demo.NonFile',
                'demo.NullUri',
                'demo.BadFileUri',
                'demo.gen.sub.Extra',
                'RootExtra',
                'NullPkgExtra'
            ] as Set
            assert hiding.recordedResources() == ['demo/gen/meta.txt'] as Set

            // Concurrent resource writes across distinct file objects must not drop recordings
            def concurrent = new JavacJavaCompiler.RecordingJavaFileManager(
                    mem, Set.of(), null, Set.of(), false)
            def threads = (0..<8).collect { idx ->
                Thread.start {
                    def fo = concurrent.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.conc', "item-${idx}.txt", null)
                    fo.openWriter().withCloseable { it.write("v${idx}") }
                }
            }
            threads*.join()
            assert concurrent.recordedResources() == (0..<8).collect { "demo/conc/item-${it}.txt" } as Set
        } finally {
            root.deleteDir()
            standard.close()
        }
    }

    // GROOVY-12925
    @Test
    void testNonClassResourceKeyNormalizationAndEmptyResource() {
        def compiler = ToolProvider.systemJavaCompiler
        assert compiler != null
        def standard = compiler.getStandardFileManager(null, Locale.ENGLISH, Charset.forName('UTF-8'))
        def sink = new LinkedHashMap<String, byte[]>()
        def mem = new InMemoryJavaFileManager(standard, sink)
        def recording = new JavacJavaCompiler.RecordingJavaFileManager(mem, Set.of(), null, Set.of(), false)
        try {
            def normalized = recording.getFileForOutput(StandardLocation.CLASS_OUTPUT, '', './META-INF//services/demo.Spi', null)
            normalized.openWriter().withCloseable { it.write('demo.JavaImpl\n') }
            assert recording.recordedResources().contains('META-INF/services/demo.Spi')
            assert sink['META-INF/services/demo.Spi'] == 'demo.JavaImpl\n'.bytes
            assert mem.getFileForInput(StandardLocation.CLASS_OUTPUT, '', 'META-INF/services/demo.Spi')
                    .openInputStream().bytes == 'demo.JavaImpl\n'.bytes

            def pkgNormalized = recording.getFileForOutput(StandardLocation.CLASS_OUTPUT, 'demo.pkg', './sub//note.txt', null)
            pkgNormalized.openWriter().withCloseable { it.write('ok') }
            assert recording.recordedResources().contains('demo/pkg/sub/note.txt')
            assert sink['demo/pkg/sub/note.txt'] == 'ok'.bytes

            def emptyMarker = recording.getFileForOutput(StandardLocation.CLASS_OUTPUT, '', 'META-INF/empty.marker', null)
            emptyMarker.openWriter().close()
            assert recording.recordedResources().contains('META-INF/empty.marker')
            assert sink.containsKey('META-INF/empty.marker')
            assert sink['META-INF/empty.marker'].length == 0
            assert mem.getFileForInput(StandardLocation.CLASS_OUTPUT, '', 'META-INF/empty.marker')
                    .openInputStream().bytes.length == 0
        } finally {
            standard.close()
        }
    }

    private static List<String> names(InMemoryJavaFileManager manager, String packageName, boolean recurse) {
        manager.list(StandardLocation.CLASS_PATH, packageName, EnumSet.of(JavaFileObject.Kind.CLASS), recurse)
                .collect { manager.inferBinaryName(StandardLocation.CLASS_PATH, it) }
    }

    private static JavaFileObject write(InMemoryJavaFileManager manager, String binaryName) {
        JavaFileObject file = manager.getJavaFileForOutput(StandardLocation.CLASS_OUTPUT, binaryName, JavaFileObject.Kind.CLASS, null)
        file.openOutputStream().withCloseable { it.write(MARKER) }
        file
    }

    private static List<String> listed(InMemoryJavaFileManager manager, String packageName, boolean recurse) {
        manager.list(StandardLocation.CLASS_OUTPUT, packageName, EnumSet.of(JavaFileObject.Kind.CLASS), recurse)
                .collect { manager.inferBinaryName(StandardLocation.CLASS_OUTPUT, it) }
    }
}
