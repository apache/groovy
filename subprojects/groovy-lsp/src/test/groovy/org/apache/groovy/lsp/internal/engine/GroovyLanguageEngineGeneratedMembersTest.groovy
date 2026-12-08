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
package org.apache.groovy.lsp.internal.engine

import org.apache.groovy.lsp.internal.feature.LanguageFeatures
import org.apache.groovy.lsp.internal.position.PositionEncoding
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.transform.StubberSupport
import org.eclipse.lsp4j.DocumentSymbol
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.Range
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assumptions
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import javax.tools.ToolProvider
import java.nio.file.Files
import java.nio.file.Path

/**
 * Members that a transform generates after semantic analysis are in the
 * snapshot as the placeholders of the transform's stubber, with or without
 * Java sources in the compile.
 */
final class GroovyLanguageEngineGeneratedMembersTest {

    private static final URI MODEL = URI.create('groovy-buffer:Model.groovy')
    private static final URI USE = URI.create('groovy-buffer:Use.groovy')

    private static final String MODEL_SOURCE = '''\
        import groovy.beans.Bindable
        import groovy.transform.*
        import groovy.transform.builder.Builder

        @Canonical @Sortable
        class Person { String name; int age }

        @MapConstructor @AutoClone @Builder
        class Mapped { String name }

        class Holder {
            @Delegate List<String> items = []
            @IndexedProperty List<String> tags
            @Bindable String label
        }

        @Singleton
        class Only { }

        class Base { Base(String name) { } }

        @InheritConstructors
        class Derived extends Base { }

        @AutoImplement
        class Auto implements Runnable, Comparable<Auto> { }

        @Immutable
        class Fixed { String name }

        record Point(int x, int y) { }

        @RecordOptions(mode = RecordTypeMode.EMULATE)
        record Emulated(int x, int y) { }

        class Named {
            @NamedVariant
            void go(@NamedParam String a, @NamedParam int b) { }
        }
        '''.stripIndent()

    private static final String USE_SOURCE = '''\
        class Use {
            void run(Person person, Holder holder) {
                new Person('a', 1)
                person.compareTo(person)
                holder.isEmpty()
                holder.getTags(0)
                new Derived('x')
                new Named().go(a: 'x', b: 1)
            }
        }
        '''.stripIndent()

    @TempDir
    Path folder

    private GroovyLanguageEngine engine

    @BeforeEach
    void setUp() {
        engine = new GroovyLanguageEngine()
    }

    @AfterEach
    void tearDown() {
        engine?.close()
    }

    @Test
    void signatureHelpOffersTheConstructorsATransformGenerates() {
        openBoth()
        def (line, column) = after(USE_SOURCE, 'new Person(')
        assert engine.signatures(USE, line, column).signatures()*.parameters() ==
                [[], ['String name'], ['String name', 'int age']]
        (line, column) = after(USE_SOURCE, 'new Derived(')
        assert engine.signatures(USE, line, column).signatures()*.parameters() == [['String name']]
    }

    @Test
    void completionAndHoverSeeTheMethodsATransformGenerates() {
        openBoth()
        def (line, column) = after(USE_SOURCE, 'person.')
        def offered = engine.complete(USE, line, column)*.label()
        assert offered.containsAll(['compareTo', 'canEqual', 'toString', 'equals', 'hashCode'])
        assert offered.count('compareTo') == 1

        (line, column) = after(USE_SOURCE, 'holder.')
        offered = engine.complete(USE, line, column)*.label()
        assert offered.containsAll(['isEmpty', 'size', 'getTags', 'addPropertyChangeListener'])

        (line, column) = after(USE_SOURCE, 'holder.is')
        assert engine.describe(USE, line, column).contains('boolean Holder.isEmpty()')
        (line, column) = after(USE_SOURCE, 'holder.get')
        assert engine.describe(USE, line, column).contains('String Holder.getTags(int index)')
        (line, column) = after(USE_SOURCE, 'new Named().g')
        assert engine.describe(USE, line, column).contains('void Named.go(Map namedArgs)')
    }

    @Test
    void completionInABufferBeingTypedSeesThemToo() {
        // the caret follows a dot, so the member is completed in a repaired copy of this buffer alone
        def source = '''\
            import groovy.transform.*

            @Canonical @Sortable
            class Person { String name; int age }

            class Use {
                void run(Person person) {
                    person.
                }
            }
            '''.stripIndent()
        engine.openBuffer(USE, 'groovy', source)
        def (line, column) = after(source, 'person.')
        assert engine.complete(USE, line, column)*.label().containsAll(['compareTo', 'canEqual'])
    }

    @Test
    void transformsThatGenerateMembersBringNoDiagnostics() {
        openBoth()
        assert engine.diagnostics(MODEL) == []
        assert engine.diagnostics(USE) == []
    }

    @Test
    void anUnresolvedImportOrSupertypeIsStillReportedOnce() {
        def source = '''\
            import groovy.transform.ToString
            import nowhere.Missing

            @ToString
            class Broken extends Absent { Gone field }
            '''.stripIndent()
        engine.openBuffer(MODEL, 'groovy', source)
        // the stubbers resolve the outline of each class first, and that pass reports nothing itself
        assert engine.diagnostics(MODEL)*.message()*.trim() ==
                ['unable to resolve class nowhere.Missing', 'unable to resolve class Absent', 'Unused import']
    }

    @Test
    void anErrorThatAPlaceholderRepeatsIsReportedOnceWhereItIsWritten() {
        // the constructor and accessor placeholders copy the types of the properties
        def source = '''\
            import groovy.transform.*

            @Canonical
            class Pair { Missing left }

            class Holder {
                @IndexedProperty List<Gone> tags
            }
            '''.stripIndent()
        engine.openBuffer(MODEL, 'groovy', source)
        def found = engine.diagnostics(MODEL).collect { [it.message().trim(), it.startLine(), it.startCharacter()] }
        assert found == [['unable to resolve class Missing', 3, 13], ['unable to resolve class Gone', 6, 26]]

        // a constructor copied from a class of another buffer repeats nothing in this one
        engine.openBuffer(MODEL, 'groovy', 'class Base { Base(Missing left) { } }\n')
        engine.openBuffer(USE, 'groovy', '@groovy.transform.InheritConstructors\nclass Derived extends Base { }\n')
        assert engine.diagnostics(MODEL)*.message()*.trim() == ['unable to resolve class Missing']
        assert engine.diagnostics(USE) == []
    }

    @Test
    void aPlaceholderLeadsToItsAnnotation() {
        openBoth()
        // the definition of a placeholder is the annotation that produced it; a generated
        // member that is not a placeholder goes to its class. Neither is renamed
        def expected = [
                'person.'     : [4, 11, 4, 20],   // @Sortable
                'holder.'     : [11, 4, 11, 13],  // @Delegate
                'holder.get'  : [12, 4, 12, 20],  // @IndexedProperty
                'new Named().': [35, 6, 35, 11],  // Named: @NamedVariant's transform has already replaced its placeholder
        ]
        expected.each { needle, range ->
            def (line, column) = after(USE_SOURCE, needle)
            def found = engine.definition(USE, line, column)
            assert found.collect { [it.uri(), it.startLine(), it.startCharacter(), it.endLine(), it.endCharacter()] } == [[MODEL] + range]
            assert engine.implementations(USE, line, column) == []
            assert engine.rename(USE, line, column, 'renamed').changes() == []
        }
        // the references of one are its call sites
        def (line, column) = after(USE_SOURCE, 'holder.')
        def references = engine.references(USE, line, column, 100).locations()
        assert references.collect { [it.uri(), it.startLine(), it.startCharacter()] } == [[USE, line, column]]

        // the workspace symbols are the written declarations
        def symbols = engine.symbols('', 1000)
        assert symbols.every { it.location().startLine() >= 0 && it.location().startCharacter() >= 0 }
        def generated = ['toString', 'equals', 'hashCode', 'canEqual', 'compareTo', 'isEmpty', 'getTags', 'setTags',
                         'getInstance', 'clone', 'builder', 'addPropertyChangeListener', 'toList', 'MappedBuilder']
        assert !symbols*.name().any { it in generated }
        assert symbols.findAll { it.name() == 'go' }.size() == 1
        assert !symbols.any { it.kind() == 'Constructor' && it.name() != 'Base' }

        for (uri in [MODEL, USE]) {
            assert engine.tokens(uri).every { it.line() >= 0 && it.character() >= 0 && it.length() > 0 }
        }
        // renaming a property leaves the constructor placeholders alone
        (line, column) = after(MODEL_SOURCE, 'class Person { String ')
        def rename = engine.rename(MODEL, line, column, 'title')
        assert rename.changes().collect { [it.uri(), it.startLine(), it.startCharacter()] } == [[MODEL, line, column]]
    }

    @Test
    void documentFeaturesListOnlyWhatIsWritten() {
        openBoth()
        def features = new LanguageFeatures()
        def snapshot = engine.context().snapshot
        def generated = ['toString', 'equals', 'hashCode', 'canEqual', 'compareTo', 'isEmpty', 'getTags', 'setTags',
                         'getInstance', 'clone', 'builder', 'addPropertyChangeListener', 'toList', 'MappedBuilder']
        for (uri in [MODEL, USE]) {
            def document = snapshot.get(uri)
            int lines = document.text.readLines().size()
            def inside = { Range range ->
                range.start.line >= 0 && range.start.character >= 0 && range.end.line <= lines &&
                        (range.start.line < range.end.line || range.start.character <= range.end.character)
            }
            def symbols = flatten(features.symbols().documentSymbols(document, PositionEncoding.UTF16))
            assert symbols.every { inside(it.range) && inside(it.selectionRange) }
            assert !symbols*.name.any { it in generated }
            assert features.codeLenses().codeLenses(document, snapshot, PositionEncoding.UTF16).every { inside(it.range) }
            assert features.folding().folding(document).every { it.startLine >= 0 && it.endLine < lines }
            def whole = new Range(new Position(0, 0), new Position(lines, 0))
            assert features.inlays().inlayHints(document, whole, PositionEncoding.UTF16).every {
                it.position.line >= 0 && it.position.line < lines && it.position.character >= 0
            }
        }
        def person = features.symbols().documentSymbols(snapshot.get(MODEL), PositionEncoding.UTF16)[0]
        assert person.name == 'Person' && person.children*.name == ['name', 'age']
    }

    @Test
    void placeholdersAreAddedOnceWithOrWithoutJavaSources() {
        Assumptions.assumeTrue(ToolProvider.systemJavaCompiler != null, 'JDK compiler required')
        def source = '''\
            import groovy.transform.*

            @ToString @Sortable @TupleConstructor
            class Person { String name }
            '''.stripIndent()
        def groovy = engine.open(Files.writeString(folder.resolve('Person.groovy'), source))
        assert placeholders(groovy) == ['<init>', '<init>', 'compareTo', 'toString']

        engine.open(Files.writeString(folder.resolve('Widget.java'), 'public class Widget { Person owner; }'))
        assert placeholders(groovy) == ['<init>', '<init>', 'compareTo', 'toString']
        assert engine.diagnostics(groovy) == []
    }

    private List<String> placeholders(URI uri) {
        ClassNode type = engine.context().snapshot.get(uri).module.classes[0]
        (type.methods + type.declaredConstructors).findAll { StubberSupport.isStub(it) }*.name.sort()
    }

    private void openBoth() {
        engine.openBuffer(MODEL, 'groovy', MODEL_SOURCE)
        engine.openBuffer(USE, 'groovy', USE_SOURCE)
    }

    private static List<DocumentSymbol> flatten(List<DocumentSymbol> symbols) {
        symbols.collectMany { [it] + flatten(it.children ?: []) }
    }

    /** The 0-based position just after the first {@code needle}. */
    private static List<Integer> after(String source, String needle) {
        def lines = source.readLines()
        int line = lines.findIndexOf { it.contains(needle) }
        [line, lines[line].indexOf(needle) + needle.length()]
    }
}
