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

import org.codehaus.groovy.control.CompilationFailedException
import org.codehaus.groovy.control.CompilerConfiguration
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir

import java.util.concurrent.TimeUnit

import static groovy.test.GroovyAssert.shouldFail

/**
 * Java annotation processors in joint compilation. javac runs the processor
 * over the Java sources and, when the stubs are among the sources it is asked
 * to compile, over the stubs of the Groovy classes too.
 * The processor is always named: whether javac looks for one on the classpath
 * depends on the JDK.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
final class JointAnnotationProcessingTest {

    private static final String JAVA_SIDE = '''\
        import org.codehaus.groovy.tools.javac.MarkProcessor.Mark;

        @Mark public class JavaSide {
            int count;
        }
        '''.stripIndent()

    private static final String GROOVY_SIDE = '''\
        import org.codehaus.groovy.tools.javac.MarkProcessor.Mark

        @Mark class GroovySide {
            String name
            JavaSide other
            int size() { name.size() }
        }
        '''.stripIndent()

    @TempDir File sources
    @TempDir File output
    @TempDir File stubs

    private GroovyClassLoader loader

    @AfterEach
    void closeLoader() {
        loader?.close()
    }

    // GROOVY-12916
    @Test
    void processorSeesJavaAndGroovyClassesWhenStubsAreInMemory() {
        compile([memStub: true], 'JavaSide.java': JAVA_SIDE, 'GroovySide.groovy': GROOVY_SIDE)

        assert seen().keySet() == ['GroovySide', 'JavaSide'] as Set
        assert seen().JavaSide.contains('count')
        assert seen().GroovySide.containsAll(['getName', 'setName', 'getOther', 'setOther', 'size'])
        assert loader.loadClass('gen.JavaSideGen').origin() == 'JavaSide'
        assert loader.loadClass('gen.GroovySideGen').origin() == 'GroovySide'
    }

    // GROOVY-12916
    @Test
    void processorSeesOnlyJavaClassesWhenStubsAreOnDisk() {
        compile([stubDir: stubs], 'JavaSide.java': JAVA_SIDE, 'GroovySide.groovy': GROOVY_SIDE)

        assert seen().keySet() == ['JavaSide'] as Set
        assert new File(output, 'GroovySide.class').exists()
        assert !new File(output, 'gen/GroovySideGen.class').exists()
    }

    // GROOVY-12916
    @Test
    void processorOutputStaysInMemoryWithMemClassOutput() {
        compile([memStub: true, memClassOutput: true], 'JavaSide.java': JAVA_SIDE, 'GroovySide.groovy': GROOVY_SIDE)

        assert seen().keySet() == ['GroovySide', 'JavaSide'] as Set
        assert loader.loadClass('gen.GroovySideGen').origin() == 'GroovySide'
        assert output.list().length == 0
    }

    // GROOVY-12916
    @Test
    void groovySourceCanUseClassGeneratedFromGroovyClass() {
        compile([memStub: true], 'JavaSide.java': JAVA_SIDE, 'GroovySide.groovy': GROOVY_SIDE, 'User.groovy': '''\
            import gen.GroovySideGen
            import groovy.transform.CompileStatic

            @CompileStatic
            class User {
                GroovySideGen generated
                static String origins() { GroovySideGen.origin() + ',' + gen.JavaSideGen.origin() }
            }
            '''.stripIndent())

        assert loader.loadClass('User').origins() == 'GroovySide,JavaSide'
    }

    // GROOVY-12916
    @Test
    void stubBytecodeDoesNotReplaceTheGroovyClass() {
        compile([memStub: true], 'JavaSide.java': JAVA_SIDE, 'GroovySide.groovy': GROOVY_SIDE)

        def groovySide = loader.loadClass('GroovySide').getDeclaredConstructor().newInstance()
        groovySide.name = 'four'
        assert groovySide.size() == 4 // the stub's method returns 0
    }

    // GROOVY-12916
    @Test
    void processorSeesMembersAddedByTransforms() {
        compile([memStub: true], 'JavaSide.java': JAVA_SIDE, 'Transformed.groovy': '''\
            import groovy.transform.*
            import groovy.transform.builder.Builder
            import org.codehaus.groovy.tools.javac.MarkProcessor.Mark

            @Mark @Canonical class Canon { String a }
            @Mark @Builder class Built { String a }
            @Mark @Sortable class Ordered { String a }
            @Mark @AutoClone class Cloned { String a }
            @Mark @Singleton class Single { }
            @Mark class Delegating { @Delegate Runnable task }
            trait Named { String label; String shout() { label.toUpperCase() } }
            @Mark class WithTrait implements Named { }
            '''.stripIndent())

        def seen = seen()
        assert seen.Canon.containsAll(['equals', 'hashCode', 'toString'])
        assert seen.Built.containsAll(['builder', 'BuiltBuilder'])
        assert seen.Ordered.contains('compareTo')
        assert seen.Cloned.contains('clone')
        assert seen.Single.contains('getInstance')
        assert seen.Delegating.contains('run')
        assert seen.WithTrait.containsAll(['getLabel', 'setLabel', 'shout'])
    }

    // GROOVY-12916
    @Test
    void errorReportedOnGroovyClassFailsTheCompile() {
        def failure = shouldFail(CompilationFailedException) {
            compile([memStub: true], 'JavaSide.java': JAVA_SIDE, 'Rejected.groovy': '''\
                @org.codehaus.groovy.tools.javac.MarkProcessor.Mark(reject = 'not on my watch')
                class Rejected { }
                '''.stripIndent())
        }

        assert failure.message.contains('not on my watch')
        assert !new File(output, 'Rejected.class').exists()
    }

    //--------------------------------------------------------------------------

    private void compile(Map<String, String> files, Map<String, Object> options) {
        String processorPath = new File(MarkProcessor.protectionDomain.codeSource.location.toURI()).path

        def config = new CompilerConfiguration()
        config.targetDirectory = output
        config.classpathList = [processorPath] // for the annotation
        config.jointCompilationOptions = options + [
                namedValues: ['processor', MarkProcessor.name, 'processorpath', processorPath] as String[]]

        loader = new GroovyClassLoader(this.class.classLoader, config)
        def unit = new JavaAwareCompilationUnit(config, loader)
        unit.addSources(files.collect { name, text ->
            new File(sources, name).tap { write(text, 'UTF-8') }
        } as File[])
        unit.compile()
    }

    /** The members the processor was shown, by type. */
    private Map<String, List<String>> seen() {
        loader.getResource(MarkProcessor.SEEN).readLines('UTF-8').collectEntries { line ->
            def (type, members) = line.split('=', 2)
            [type, members.tokenize(',')]
        }
    }
}
