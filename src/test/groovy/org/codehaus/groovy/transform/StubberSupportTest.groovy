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
package org.codehaus.groovy.transform

import groovy.transform.Sortable
import groovy.transform.ToString
import org.codehaus.groovy.ast.ASTNode
import org.codehaus.groovy.ast.AnnotatedNode
import org.codehaus.groovy.ast.AnnotationNode
import org.codehaus.groovy.ast.ClassHelper
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.ConstructorNode
import org.codehaus.groovy.ast.MethodNode
import org.codehaus.groovy.ast.Parameter
import org.codehaus.groovy.ast.stmt.EmptyStatement
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.Phases
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import java.nio.file.Files
import java.nio.file.Path

import static org.codehaus.groovy.ast.ClassHelper.OBJECT_TYPE
import static org.codehaus.groovy.ast.ClassHelper.STRING_TYPE
import static org.codehaus.groovy.ast.ClassHelper.VOID_TYPE
import static org.objectweb.asm.Opcodes.ACC_PUBLIC

final class StubberSupportTest {

    @TempDir
    Path sources

    // GROOVY-12858
    @Test
    void testPlaceholderRecordsTheAnnotationThatProducedIt() {
        ClassNode type = new ClassNode('Box', ACC_PUBLIC, OBJECT_TYPE)
        AnnotationNode annotation = new AnnotationNode(ClassHelper.make(ToString))

        MethodNode method = StubberSupport.addStubMethod(annotation, type, 'toString', ACC_PUBLIC, STRING_TYPE,
                Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE)
        ConstructorNode constructor = StubberSupport.addStubConstructor(annotation, type, ACC_PUBLIC,
                Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE)
        MethodNode tagged = type.addMethod('helper', ACC_PUBLIC, VOID_TYPE, Parameter.EMPTY_ARRAY,
                ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE)
        assert StubberSupport.tagAsStub(annotation, tagged).is(tagged)
        assert StubberSupport.tagAsStub(annotation, (MethodNode) null) == null

        for (AnnotatedNode node : [method, constructor, tagged]) {
            assert StubberSupport.isStub(node)
            assert StubberSupport.stubSource(node).is(annotation)
        }
        assert type.getDeclaredMethod('toString', Parameter.EMPTY_ARRAY).is(method)
        assert type.declaredConstructors == [constructor]

        StubberSupport.clearStub(method)
        assert !StubberSupport.isStub(method)
        assert StubberSupport.stubSource(method) == null
    }

    // GROOVY-12858
    @Test
    void testPlaceholderTaggedWithoutAnAnnotationHasNoSource() {
        ClassNode type = new ClassNode('Box', ACC_PUBLIC, OBJECT_TYPE)
        MethodNode method = StubberSupport.addStubMethod(type, 'toString', ACC_PUBLIC, STRING_TYPE,
                Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE)
        ConstructorNode constructor = StubberSupport.addStubConstructor(type, ACC_PUBLIC,
                Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE)
        MethodNode plain = type.addMethod('helper', ACC_PUBLIC, VOID_TYPE, Parameter.EMPTY_ARRAY,
                ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE)

        assert StubberSupport.isStub(method)
        assert StubberSupport.isStub(constructor)
        assert StubberSupport.isStub(StubberSupport.tagAsStub(type))
        assert StubberSupport.stubSource(method) == null
        assert StubberSupport.stubSource(constructor) == null
        assert StubberSupport.stubSource(type) == null

        assert !StubberSupport.isStub(plain)
        assert StubberSupport.stubSource(plain) == null
        assert StubberSupport.stubSource(null) == null
    }

    // GROOVY-12858
    @Test
    void testStubbersRecordTheirOwnAnnotation() {
        ClassNode type = new ClassNode('Box', ACC_PUBLIC, OBJECT_TYPE)
        type.addProperty('name', ACC_PUBLIC, STRING_TYPE, null, null, null)

        AnnotationNode toString = new AnnotationNode(ClassHelper.make(ToString))
        new ToStringASTStubber().visit([toString, type] as ASTNode[], null)
        assert StubberSupport.stubSource(type.getDeclaredMethod('toString', Parameter.EMPTY_ARRAY)).is(toString)

        AnnotationNode sortable = new AnnotationNode(ClassHelper.make(Sortable))
        new SortableASTStubber().visit([sortable, type] as ASTNode[], null)
        assert StubberSupport.stubSource(type.getMethods('compareTo').first()).is(sortable)
    }

    // GROOVY-12858
    @Test
    void testJointCompilationPlaceholdersNameTheirAnnotation() {
        Map<String, List<String>> members = placeholders('''
            import groovy.beans.Bindable
            import groovy.transform.*

            @ToString @EqualsAndHashCode @TupleConstructor @Sortable
            class Plain { String name }

            @MapConstructor @AutoClone
            class Mapped { String name }

            class Holder {
                @Delegate List<String> items
                @IndexedProperty List<String> tags
                @Bindable String label
            }

            @Singleton
            class Only { }

            class Base { Base(String name) { } }

            @InheritConstructors
            class Derived extends Base { }
        ''')

        assert members['Plain'].containsAll(['toString=groovy.transform.ToString',
                'hashCode=groovy.transform.EqualsAndHashCode', 'equals=groovy.transform.EqualsAndHashCode',
                '<init>=groovy.transform.TupleConstructor', 'compareTo=groovy.transform.Sortable'])
        assert members['Mapped'].containsAll(['<init>=groovy.transform.MapConstructor',
                'clone=groovy.transform.AutoClone'])
        assert members['Holder'].containsAll(['size=groovy.lang.Delegate', 'getTags=groovy.transform.IndexedProperty',
                'addPropertyChangeListener=groovy.beans.Bindable'])
        assert members['Only'] == ['getInstance=groovy.lang.Singleton']
        assert members['Derived'] == ['<init>=groovy.transform.InheritConstructors']
    }

    // GROOVY-12858
    @Test
    void testAliasPlaceholdersNameTheAnnotationTheAliasExpandsTo() {
        Map<String, List<String>> members = placeholders('''
            import groovy.transform.*

            @Canonical
            class Aliased { String name }

            @Immutable
            class Fixed { String name }

            record Point(int x, int y) { }

            @RecordOptions(mode = RecordTypeMode.EMULATE)
            record Emulated(int x, int y) { }
        ''')

        assert members['Aliased'].toSet() == ['toString=groovy.transform.ToString',
                'hashCode=groovy.transform.EqualsAndHashCode', 'equals=groovy.transform.EqualsAndHashCode',
                'canEqual=groovy.transform.EqualsAndHashCode',
                '<init>=groovy.transform.TupleConstructor'].toSet()
        assert members['Fixed'].containsAll(['toString=groovy.transform.ToString',
                'hashCode=groovy.transform.EqualsAndHashCode', '<init>=groovy.transform.TupleConstructor',
                '<init>=groovy.transform.MapConstructor'])
        // a native record gets only its constructors; the stub generator supplies the rest
        assert members['Point'].toSet() == ['<init>=groovy.transform.TupleConstructor'].toSet()
        assert members['Emulated'].containsAll(['<init>=groovy.transform.TupleConstructor',
                'toList=groovy.transform.RecordBase', 'toMap=groovy.transform.RecordBase',
                'size=groovy.transform.RecordBase'])
        assert members.values().flatten().every { it.contains('=groovy.') && !it.endsWith('=null') }
    }

    /**
     * Compiles {@code text} beside a Java source through CONVERSION, the phase
     * in which joint compilation runs the stubbers, and lists each class's
     * placeholders as {@code name=annotation type}.
     */
    private Map<String, List<String>> placeholders(String text) {
        Path groovy = Files.writeString(sources.resolve('Subject.groovy'), text)
        Path java = Files.writeString(sources.resolve('JavaUser.java'), 'public class JavaUser { }')
        CompilerConfiguration config = new CompilerConfiguration(jointCompilationOptions: [memStub: true])
        Map<String, List<String>> found = [:]
        new GroovyClassLoader(getClass().classLoader, config).withCloseable { loader ->
            JavaAwareCompilationUnit unit = new JavaAwareCompilationUnit(config, loader)
            unit.addSources([groovy.toFile(), java.toFile()] as File[])
            unit.compile(Phases.CONVERSION)
            for (ClassNode type : unit.AST.classes) {
                List<MethodNode> candidates = type.methods + type.declaredConstructors
                found[type.name] = candidates.findAll { StubberSupport.isStub(it) }
                        .collect { it.name + '=' + StubberSupport.stubSource(it)?.classNode?.name }
            }
        }
        found
    }
}
