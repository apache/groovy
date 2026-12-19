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
package gls.innerClass

import groovy.transform.CompileStatic
import groovy.transform.TypeChecked
import org.codehaus.groovy.control.CompilerConfiguration
import org.codehaus.groovy.control.MultipleCompilationErrorsException
import org.codehaus.groovy.control.customizers.ASTTransformationCustomizer
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

/**
 * Runs one member access three ways, with {@code @CompileStatic}, with {@code @TypeChecked} and
 * dynamically, and compares the three results with the results the rules below give. The accesses
 * are to private members between classes nested in one top-level class (a nest), and to members
 * that only an enclosing class declares.
 * <ol>
 * <li>A private member is used from the nest of its declaring class only. The type checker rejects
 *     any other use; dynamic Groovy has never enforced this for a receiver of the declaring class.</li>
 * <li>Code of the declaring class, or of a subclass of it in the nest, reaches the member through
 *     {@code this}, {@code super} or another instance of the calling class. Java accepts only
 *     {@code super} and a receiver declared with the declaring class; a receiver's declared type
 *     does not select a member in Groovy, so the other forms are accepted as well.</li>
 * <li>Any other class of the nest reaches the member through an instance of the declaring class,
 *     and not through an instance of a subclass: a private member is not inherited.</li>
 * <li>A class with an enclosing instance looks up a method that it lacks on that instance, for an
 *     unqualified call, for {@code this.} and for any other receiver of that class, operators
 *     included. A method of the receiver itself comes first. For a property this holds for an
 *     unqualified name, {@code this.} and a qualified {@code this}; dynamic Groovy also applies it
 *     to another receiver, except for a private field or accessor of a superclass in the nest,
 *     which is that object's own in each mode.</li>
 * <li>{@code super.} names the member of the superclass on this instance, never one of an
 *     enclosing instance.</li>
 * <li>A static member is reached through the declaring class, a subclass or an instance.</li>
 * <li>A private method of an interface is called from the interface itself only: from its default
 *     and static methods and the closures in them. So is a static method without a qualifier.</li>
 * </ol>
 * A row with a marker gives a result that Groovy does not produce yet. Such a row passes while
 * some mode differs from it and fails once all three modes agree with it, so that the marker
 * gets removed with the change that fixes it. Rows without a marker hold today.
 */
final class NestedMemberAccessMatrixTest {

    private static final String CE = '<compile error>'
    private static final String MPE = '<MissingPropertyException>'
    private static final String MME = '<MissingMethodException>'
    private static final String MFE = '<MissingFieldException>'

    // no change covers these yet
    private static final String OPEN_METHOD_OF_SUBCLASS =
        'static compilation calls the method of the enclosing instance, and dynamic dispatch the method of a subclass of the receiver that declares it'
    private static final String OPEN_DECLARED_TYPE =
        'dynamic dispatch cannot see the declared type of the receiver'
    private static final String OPEN_FIELD_NOT_INHERITED =
        'static compilation reads a private field through a subclass receiver outside the hierarchy'

    @ParameterizedTest(name = '{0}')
    @MethodSource('rows')
    void givesTheExpectedResultInEachMode(Row row) {
        List<String> actual = [CompileStatic, TypeChecked, null].collect { run(row.source(), it) }
        if (row.marker == null) {
            assert actual == row.expected
        } else {
            assert actual != row.expected : "all three modes now give the expected result, so remove the marker: $row.marker"
        }
    }

    private static String run(String source, Class annotation) {
        def config = new CompilerConfiguration()
        if (annotation != null) config.addCompilationCustomizers(new ASTTransformationCustomizer(annotation))
        Script script
        try {
            script = new GroovyShell(new GroovyClassLoader(), config).parse(source)
        } catch (MultipleCompilationErrorsException e) {
            return e.message.contains('BUG!') ? '<GroovyBugError>' : CE
        } catch (Throwable t) {
            return '<' + t.class.simpleName + '>'
        }
        try {
            String.valueOf(script.run())
        } catch (Throwable t) {
            '<' + t.class.simpleName + '>'
        }
    }

    //--------------------------------------------------------------------------

    static final class Fixture {
        String name, text
        Map<String, String> calls
    }

    static final class Row {
        Fixture fixture
        String site, expression, inSub, inBase, marker
        List<String> expected

        String source() {
            String text = fixture.text.replace('#IN_SUB#', inSub).replace('#IN_BASE#', inBase)
            for (String s : fixture.calls.keySet()) {
                text = text.replace('#' + s + '#', s == site ? expression : 'null')
            }
            text + fixture.calls[site]
        }

        @Override
        String toString() {
            "$fixture.name, in $site: $expression" + (inSub ? " [$inSub]" : '')
        }
    }

    private static final List<Row> ROWS = []

    static List<Row> rows() {
        if (ROWS.isEmpty()) {
            nestedSubclass()
            subclassOfNestedSubclass()
            nestMateOutsideTheHierarchy()
            declaringClass()
            classOutsideTheNest()
            subclassOutsideTheNest()
            innerSubclass()
            innerClass()
            staticNestedClass()
            enumConstantBody()
            anonymousSubclassInInstanceMethod()
            anonymousSubclassInStaticMethod()
            privateMethodOfInterface()
        }
        ROWS
    }

    private static void row(Fixture fixture, String site, String expression, List<String> expected, String marker = null) {
        row([:], fixture, site, expression, expected, marker)
    }

    private static void row(Map<String, String> members, Fixture fixture, String site, String expression, List<String> expected, String marker = null) {
        ROWS << new Row(fixture: fixture, site: site, expression: expression, expected: expected, marker: marker,
            inSub: members.with ?: '', inBase: members.inBase ?: '')
    }

    private static List<String> all(String result) {
        [result, result, result]
    }

    private static List<String> modes(String compileStatic, String typeChecked, String dynamic) {
        [compileStatic, typeChecked, dynamic]
    }

    //--------------------------------------------------------------------------

    // Base declares the private members; Sub and SubSub extend it inside its nest, Peer and Other
    // are in the nest but not subclasses, Outside and Stranger are outside the nest
    private static final Fixture NEST = new Fixture(name: 'nest', text: '''
        class Base {
            private String z = 'bz'
            private static String sz = 'bsz'
            private String pm() { 'bpm' }
            private static String spm() { 'bspm' }
            private String getPg() { 'bpg' }
            String peek() { z }
            #IN_BASE#
            def t(Base b) { #Base# }
            static class Peer {
                private String pz = 'pz'
                private String ppm() { 'ppm' }
                private static String pspm() { 'pspm' }
                private String getPpg() { 'ppg' }
                private Peer(String s) { pz = s }
                Peer() { }
            }
            static class Sub extends Base {
                #IN_SUB#
                def t(Sub that) { #Sub# }
            }
            static class SubSub extends Sub {
                def t(SubSub that) { #SubSub# }
            }
            static class Other {
                def t(Sub sub) { #Other# }
            }
        }
        class Outside {
            def t(Base.Sub sub) { #Outside# }
        }
        class Stranger extends Base {
            def t(Stranger that) { #Stranger# }
        }
        ''', calls: [
            Base    : 'new Base().t(new Base.Sub())',
            Sub     : 'new Base.Sub().t(new Base.Sub())',
            SubSub  : 'new Base.SubSub().t(new Base.SubSub())',
            Other   : 'new Base.Other().t(new Base.Sub())',
            Outside : 'new Outside().t(new Base.Sub())',
            Stranger: 'new Stranger().t(new Stranger())'])

    // a public method of the subclass and a more specific private one of the superclass
    private static final Map<String, String> OVERLOADS =
        [with: "String m(Object o) { 'sub-object' }", inBase: "private String m(String s) { 'base-string' }"]

    // this is 'own', its enclosing instance is 'outer'; that is 'own' too, its enclosing instance is 'outer2'
    private static final Fixture INNER_SUBCLASS = new Fixture(name: 'inner subclass', text: '''
        class Base {
            private String z
            private String pm() { 'pm:' + z }
            Base(String z) { this.z = z }
            Sub mk() { new Sub() }
            class Sub extends Base {
                Sub() { super('own') }
                def t(Sub that) { #Sub# }
            }
        }
        ''', calls: [Sub: "new Base('outer').mk().t(new Base('outer2').mk())"])

    // this belongs to Box A, other to Box B
    private static final Fixture INNER = new Fixture(name: 'inner class', text: '''
        class Box {
            String id
            Box(String id) { this.id = id }
            String foo() { 'foo' + id }
            static String sfoo() { 'sfoo' }
            private String pfoo() { 'pfoo' + id }
            private String pf = 'pf'
            String getAt(int i) { 'getAt' + id + i }
            void putAt(int i, String v) { id = id + '[' + i + '=' + v + ']' }
            String plus(String s) { 'plus' + id + s }
            String negative() { 'neg' + id }
            String call(int i) { 'call' + id + i }
            String both() { 'box' }
            String toString() { 'Box:' + id }
            In inner() { new In() }
            In another() { new Another() }
            class In {
                String both() { 'in' }
                def viaThis() { this.getAt(2) }
                def unqualified() { getAt(2) }
                def t(In other) { #In# }
            }
            class Another extends In {
                String getAt(int i) { 'another' + i }
            }
        }
        ''', calls: [In: "new Box('A').inner().t(new Box('B').inner())"])

    private static final Fixture STATIC_NESTED = new Fixture(name: 'static nested class', text: '''
        class Box {
            static String sfoo() { 'sfoo' }
            static String sid = 'sid'
            String foo() { 'foo' }
            static class Nested {
                def t(Nested other) { #Nested# }
            }
        }
        ''', calls: [Nested: 'new Box.Nested().t(new Box.Nested())'])

    private static final Fixture ENUM_BODY = new Fixture(name: 'enum constant body', text: '''
        enum E {
            A { def t() { #A# } },
            B
            private String z = 'ez'
            private static String sz = 'esz'
            private String pm() { 'epm' }
            private static String spm() { 'espm' }
            private String getPg() { 'epg' }
            def t() { null }
        }
        ''', calls: [A: 'E.A.t()'])

    // the anonymous object is 'own'; the one made in an instance method has the enclosing instance 'outer'
    private static final Fixture ANONYMOUS = new Fixture(name: 'anonymous subclass', text: '''
        class Base {
            private String z
            private String pm() { 'pm:' + z }
            Base(String z) { this.z = z }
            def t() { null }
            Base inst() { new Base('own') { def t() { #inst# } } }
            static Base stat() { new Base('own') { def t() { #stat# } } }
            Base instClosure() { def c = { -> new Base('own') { def t() { #instClosure# } } }; c() }
            static Base statClosure() { def c = { -> { -> new Base('own') { def t() { #statClosure# } } }() }; c() }
        }
        ''', calls: [inst: "new Base('outer').inst().t()", stat: 'Base.stat().t()',
                     instClosure: "new Base('outer').instClosure().t()", statClosure: 'Base.statClosure().t()'])

    // Greeter declares the private methods; Polite extends it, C implements Polite
    private static final Fixture INTERFACE = new Fixture(name: 'interface', text: '''
        interface Greeter {
            private String p() { 'p' }
            private String q(String s) { 'q' + s }
            private static String sp() { 'sp' }
            static String ps() { 'ps' }
            default t() { #default# }
            static st() { #static# }
        }
        interface Polite extends Greeter {
            default u() { #subinterface# }
        }
        class C implements Polite {
            def v() { #implementer# }
        }
        class Other {
            def w(C c) { #other# }
        }
        ''', calls: ['default': 'new C().t()', 'static': 'Greeter.st()', subinterface: 'new C().u()',
                     implementer: 'new C().v()', other: 'new Other().w(new C())'])

    //--------------------------------------------------------------------------

    // a static nested subclass of the declaring class
    private static void nestedSubclass() {
        row(NEST, 'Sub', 'this.z', all('bz'))
        row(NEST, 'Sub', 'z', all('bz'))
        row(NEST, 'Sub', 'super.z', all('bz'))
        row(NEST, 'Sub', '((Base) this).z', all('bz'))
        row(NEST, 'Sub', 'that.z', all('bz'))
        row(NEST, 'Sub', '((Base) that).z', all('bz'))
        row(NEST, 'Sub', 'this.@z', all('bz'))
        row(NEST, 'Sub', 'super.@z', all('bz'))
        row(NEST, 'Sub', 'that.@z', all('bz'))
        row(NEST, 'Sub', '{ -> this.z }()', all('bz'))
        row(NEST, 'Sub', '{ -> z }()', all('bz'))
        row(NEST, 'Sub', '{ -> super.z }()', all('bz'))
        row(NEST, 'Sub', '{ -> that.z }()', all('bz'))
        row(NEST, 'Sub', 'java.util.function.Supplier<String> s = () -> this.z; s.get()', all('bz'))
        row(NEST, 'Sub', "this.z = 'w'; peek()", all('w'))
        row(NEST, 'Sub', "z = 'w'; peek()", all('w'))
        row(NEST, 'Sub', "super.z = 'w'; peek()", all('w'))
        row(NEST, 'Sub', "that.z = 'w'; that.peek()", all('w'))
        row(NEST, 'Sub', "this.z += 'w'; peek()", all('bzw'))
        row(NEST, 'Sub', "this.@z = 'w'; peek()", all('w'))
        row(NEST, 'Sub', 'this.pm()', all('bpm'))
        row(NEST, 'Sub', 'pm()', all('bpm'))
        row(NEST, 'Sub', 'super.pm()', all('bpm'))
        row(NEST, 'Sub', '((Base) this).pm()', all('bpm'))
        row(NEST, 'Sub', 'that.pm()', all('bpm'))
        row(NEST, 'Sub', '((Base) that).pm()', all('bpm'))
        row(NEST, 'Sub', '{ -> this.pm() }()', all('bpm'))
        row(NEST, 'Sub', '{ -> pm() }()', all('bpm'))
        row(NEST, 'Sub', '{ -> super.pm() }()', all('bpm'))
        row(NEST, 'Sub', '(this.&pm)()', all('bpm'))
        row(NEST, 'Sub', 'this.with { pm() }', all('bpm'))
        row(NEST, 'Sub', 'that.with { z }', all('bz'))
        row(NEST, 'Sub', "that.with { z = 'w' }; that.peek()", all('w'))
        row(NEST, 'Sub', 'that.with { pm() }', all('bpm'))
        row(NEST, 'Sub', 'this.pg', all('bpg'))
        row(NEST, 'Sub', 'pg', all('bpg'))
        row(NEST, 'Sub', 'super.pg', all('bpg'))
        row(NEST, 'Sub', 'that.pg', all('bpg'))
        row(NEST, 'Sub', '((Base) that).pg', all('bpg'))
        row(NEST, 'Sub', 'sz', all('bsz'))
        row(NEST, 'Sub', 'Base.sz', all('bsz'))
        row(NEST, 'Sub', 'Sub.sz', all('bsz'))
        row(NEST, 'Sub', 'this.sz', all('bsz'))
        row(NEST, 'Sub', 'spm()', all('bspm'))
        row(NEST, 'Sub', 'Base.spm()', all('bspm'))
        row(NEST, 'Sub', 'Sub.spm()', all('bspm'))
        row(NEST, 'Sub', 'this.spm()', all('bspm'))
        row(NEST, 'Sub', '{ -> sz }()', all('bsz'))
        row(NEST, 'Sub', '{ -> spm() }()', all('bspm'))
        row(with: "String getZ() { 'getter' }", NEST, 'Sub', 'this.z', all('getter'))
        row(with: "def propertyMissing(String n) { 'missing ' + n }", NEST, 'Sub', 'this.z', all('bz'))
        row(with: "private String z = 'own'", NEST, 'Sub', 'this.z', all('own'))
        row(with: "def methodMissing(String n, args) { 'missing ' + n }", NEST, 'Sub', 'this.pm()', all('bpm'))
        row(with: "String pm() { 'own' }", NEST, 'Sub', 'this.pm()', all('own'))
        row(with: "String pm() { 'own' }", NEST, 'Sub', 'super.pm()', all('bpm'))
        row(with: "String pm() { 'own' }", NEST, 'Sub', 'that.pm()', all('own'))
        row(NEST, 'Sub', 'new Peer().pz', all('pz'))
        row(NEST, 'Sub', 'new Peer().ppm()', all('ppm'))
        row(NEST, 'Sub', 'Peer.pspm()', all('pspm'))
        row(NEST, 'Sub', 'new Peer().ppg', all('ppg'))
        row(NEST, 'Sub', "new Peer('q').pz", all('q'))
        row(NEST, 'Sub', 'new Peer().@pz', all('pz'))
        row(NEST, 'Sub', '{ -> new Peer().ppm() }()', all('ppm'))
        row(OVERLOADS, NEST, 'Sub', "this.m('x')", all('sub-object'))
        row(OVERLOADS, NEST, 'Sub', "super.m('x')", all('base-string'))
        row(OVERLOADS, NEST, 'Sub', "that.m('x')", all('sub-object'))
        // by design: where the subclass declares the member too, only statically compiled code goes by the cast
        row(OVERLOADS, NEST, 'Sub', "((Base) that).m('x')", modes('base-string', 'sub-object', 'sub-object'))
        row(with: "String pm() { 'own' }", NEST, 'Sub', '((Base) that).pm()', modes('bpm', 'own', 'own'))
        row(with: "private String z = 'own'", NEST, 'Sub', '((Base) that).z', modes('bz', 'own', 'own'))
        // attribute access
        row(NEST, 'Sub', '((Base) that).@z', all('bz'))
        row(NEST, 'Sub', "that.@z = 'w'; that.peek()", all('w'))
        row(NEST, 'Sub', "super.@z = 'w'; peek()", all('w'))
        row(NEST, 'Sub', '{ -> that.@z }()', all('bz'))
        row(NEST, 'Sub', 'Base.@sz', all('bsz'))
        row(NEST, 'Sub', 'this.@sz', all('bsz'))
        // method pointers and method references
        row(NEST, 'Sub', '(super.&pm)()', all('bpm'))
        row(NEST, 'Sub', '(that.&pm)()', all('bpm'))
        row(NEST, 'Sub', 'def c = this.&pm; c()', all('bpm'))
        row(NEST, 'Sub', 'java.util.function.Supplier<String> s = this::pm; s.get()', all('bpm'))
        row(NEST, 'Sub', '(this.&spm)()', all('bspm'))
        row(NEST, 'Sub', '(Base.&spm)()', all('bspm'))
    }

    // a subclass of that subclass
    private static void subclassOfNestedSubclass() {
        row(NEST, 'SubSub', 'this.z', all('bz'))
        row(NEST, 'SubSub', 'super.z', all('bz'))
        row(NEST, 'SubSub', '((Base) this).z', all('bz'))
        row(NEST, 'SubSub', 'that.z', all('bz'))
        row(NEST, 'SubSub', 'this.@z', all('bz'))
        row(NEST, 'SubSub', 'this.pm()', all('bpm'))
        row(NEST, 'SubSub', 'super.pm()', all('bpm'))
        row(NEST, 'SubSub', '((Base) this).pm()', all('bpm'))
        row(NEST, 'SubSub', 'pm()', all('bpm'))
        row(NEST, 'SubSub', 'sz', all('bsz'))
        row(NEST, 'SubSub', 'spm()', all('bspm'))
        // attribute access
        row(NEST, 'SubSub', 'super.@z', all('bz'))
        row(NEST, 'SubSub', 'that.@z', all('bz'))
        row(NEST, 'SubSub', '((Base) this).@z', all('bz'))
    }

    // a class of the nest that is not a subclass of the declaring class
    private static void nestMateOutsideTheHierarchy() {
        row(NEST, 'Other', 'sub.z', modes(CE, CE, MPE), OPEN_FIELD_NOT_INHERITED)
        row(NEST, 'Other', '((Base) sub).z', all('bz'), OPEN_DECLARED_TYPE)
        row(NEST, 'Other', 'sub.@z', modes(CE, CE, MFE))
        row(NEST, 'Other', '((Base) sub).@z', all('bz'), OPEN_DECLARED_TYPE)
        row(NEST, 'Other', 'sub.pm()', modes(CE, CE, MME))
        row(NEST, 'Other', '((Base) sub).pm()', all('bpm'), OPEN_DECLARED_TYPE)
        row(NEST, 'Other', 'sub.pg', modes(CE, CE, MPE))
        row(NEST, 'Other', "sub.z = 'w'; sub.peek()", modes(CE, CE, MPE), OPEN_FIELD_NOT_INHERITED)
        row(NEST, 'Other', 'new Base().z', all('bz'))
        row(NEST, 'Other', 'new Base().pm()', all('bpm'))
        row(NEST, 'Other', 'new Base().@z', all('bz'))
        row(NEST, 'Other', 'new Base().pg', all('bpg'))
        row(NEST, 'Other', 'Base.sz', all('bsz'))
        row(NEST, 'Other', 'Base.spm()', all('bspm'))
        row(NEST, 'Other', 'Sub.sz', all('bsz'))
        row(NEST, 'Other', 'Sub.spm()', all('bspm'))
        row(NEST, 'Other', '{ -> sub.z }()', modes(CE, CE, MPE), OPEN_FIELD_NOT_INHERITED)
        row(NEST, 'Other', 'Base b = sub; b.z', all('bz'), OPEN_DECLARED_TYPE)
        row(NEST, 'Other', 'Base b = sub; b.pm()', all('bpm'), OPEN_DECLARED_TYPE)
        row(NEST, 'Other', 'new Peer().pz', all('pz'))
        row(NEST, 'Other', 'new Peer().ppm()', all('ppm'))
        row(NEST, 'Other', 'Peer.pspm()', all('pspm'))
        row(NEST, 'Other', 'new Peer().ppg', all('ppg'))
        row(NEST, 'Other', "new Peer('q').pz", all('q'))
        row(NEST, 'Other', 'new Peer().@pz', all('pz'))
        row(NEST, 'Other', '{ -> new Peer().ppm() }()', all('ppm'))
        row(OVERLOADS, NEST, 'Other', "sub.m('x')", all('sub-object'))
        // by design: the subclass declares the method too, and only statically compiled code goes by the cast
        row(OVERLOADS, NEST, 'Other', "((Base) sub).m('x')", modes('base-string', 'sub-object', 'sub-object'))
        // attribute access
        row(NEST, 'Other', "sub.@z = 'w'; sub.peek()", modes(CE, CE, MFE))
        row(NEST, 'Other', '{ -> sub.@z }()', modes(CE, CE, MFE))
        row(NEST, 'Other', 'Base b = sub; b.@z', all('bz'), OPEN_DECLARED_TYPE)
        row(NEST, 'Other', "def b = new Base(); b.@z = 'w'; b.peek()", all('w'))
        row(NEST, 'Other', 'Base.@sz', all('bsz'))
        // method pointers and method references
        row(NEST, 'Other', '(sub.&pm)()', modes(CE, CE, MME))
        row(NEST, 'Other', '(new Base().&pm)()', all('bpm'))
        row(NEST, 'Other', 'java.util.function.Supplier<String> s = new Base()::pm; s.get()', all('bpm'))
    }

    // the declaring class, with an instance of a subclass as the receiver
    private static void declaringClass() {
        row(NEST, 'Base', 'b.z', all('bz'))
        row(NEST, 'Base', 'b.pm()', all('bpm'))
        row(NEST, 'Base', 'b.@z', all('bz'))
        row(NEST, 'Base', 'b.pg', all('bpg'))
        row(NEST, 'Base', '{ -> b.z }()', all('bz'))
        row(NEST, 'Base', '{ -> b.pm() }()', all('bpm'))
        row(NEST, 'Base', 'Base v = new Sub(); v.z', all('bz'))
        row(NEST, 'Base', 'Base v = new Sub(); v.pm()', all('bpm'))
        row(NEST, 'Base', 'Sub s = new Sub(); s.z', all('bz'))
        row(NEST, 'Base', 'Sub s = new Sub(); s.pm()', all('bpm'))
        row(NEST, 'Base', 'Sub s = new Sub(); s.@z', all('bz'))
        row(NEST, 'Base', '((Sub) b).z', all('bz'))
        row(NEST, 'Base', '((Sub) b).pm()', all('bpm'))
        row(NEST, 'Base', "b.z = 'w'; b.peek()", all('w'))
        row(NEST, 'Base', 'new Peer().pz', all('pz'))
        row(NEST, 'Base', 'new Peer().ppm()', all('ppm'))
        row(NEST, 'Base', 'Peer.pspm()', all('pspm'))
        row(NEST, 'Base', 'new Peer().ppg', all('ppg'))
        row(NEST, 'Base', "new Peer('q').pz", all('q'))
        row(NEST, 'Base', 'new Peer().@pz', all('pz'))
        row(NEST, 'Base', '{ -> new Peer().ppm() }()', all('ppm'))
        row(OVERLOADS, NEST, 'Base', "b.m('x')", all('base-string'))
        row(OVERLOADS, NEST, 'Base', "Sub s = new Sub(); s.m('x')", all('base-string'))
        row(OVERLOADS, NEST, 'Base', "m('x')", all('base-string'))
        // attribute access
        row(NEST, 'Base', 'this.@z', all('bz'))
        row(NEST, 'Base', '((Sub) b).@z', all('bz'))
        row(NEST, 'Base', "b.@z = 'w'; b.peek()", all('w'))
        // method pointers and method references
        row(NEST, 'Base', '(this.&pm)()', all('bpm'))
        row(NEST, 'Base', '(b.&pm)()', all('bpm'))
        row(NEST, 'Base', 'java.util.function.Supplier<String> s = b::pm; s.get()', all('bpm'))
    }

    // a class outside the nest
    private static void classOutsideTheNest() {
        row(NEST, 'Outside', 'sub.z', modes(CE, CE, MPE))
        row(NEST, 'Outside', '((Base) sub).z', modes(CE, CE, MPE))
        row(NEST, 'Outside', 'sub.pm()', modes(CE, CE, MME))
        row(NEST, 'Outside', '((Base) sub).pm()', modes(CE, CE, MME))
        row(NEST, 'Outside', 'sub.@z', modes(CE, CE, MFE))
        row(NEST, 'Outside', 'new Base().z', modes(CE, CE, 'bz'))
        row(NEST, 'Outside', 'new Base().pm()', modes(CE, CE, 'bpm'))
        row(NEST, 'Outside', 'Base.sz', modes(CE, CE, 'bsz'))
        row(NEST, 'Outside', 'Base.spm()', modes(CE, CE, 'bspm'))
        row(NEST, 'Outside', 'new Base.Peer().pz', modes(CE, CE, 'pz'))
        row(NEST, 'Outside', 'new Base.Peer().ppm()', modes(CE, CE, 'ppm'))
        row(NEST, 'Outside', 'Base.Peer.pspm()', modes(CE, CE, 'pspm'))
        row(NEST, 'Outside', 'new Base.Peer().ppg', modes(CE, CE, 'ppg'))
        row(NEST, 'Outside', "new Base.Peer('q').pz", modes(CE, CE, 'q'))
        row(NEST, 'Outside', '{ -> new Base.Peer().ppm() }()', modes(CE, CE, 'ppm'))
        row(OVERLOADS, NEST, 'Outside', "sub.m('x')", all('sub-object'))
        // entry points that name no calling class must not reach the member from outside the nest
        row(NEST, 'Outside', "sub.getProperty('z')", all(MPE))
        row(NEST, 'Outside', "sub.metaClass.getProperty(sub, 'z')", all(MPE))
        row(NEST, 'Outside', "sub.metaClass.getAttribute(sub, 'z')", all(MFE))
        row(NEST, 'Outside', "org.codehaus.groovy.runtime.InvokerHelper.getProperty(sub, 'z')", all(MPE))
        row(NEST, 'Outside', "sub.invokeMethod('pm', null)", all(MME))
        row(NEST, 'Outside', "sub.metaClass.invokeMethod(sub, 'pm', null)", all(MME))
        row(NEST, 'Outside', "org.codehaus.groovy.runtime.InvokerHelper.invokeMethod(sub, 'pm', null)", all(MME))
        row(NEST, 'Outside', "sub.metaClass.setProperty(sub, 'z', 'w'); sub.peek()", all(MPE))
        row(NEST, 'Outside', 'sub.with { z }', modes(CE, CE, MPE))
        // attribute access
        row(NEST, 'Outside', 'new Base().@z', all('bz'))
        row(NEST, 'Outside', 'new Base.Peer().@pz', all('pz'))
        row(NEST, 'Outside', '{ -> new Base().@z }()', all('bz'))
        row(NEST, 'Outside', "def b = new Base(); b.@z = 'w'; b.peek()", all('w'))
        row(NEST, 'Outside', 'Base.@sz', all('bsz'))
        row(NEST, 'Outside', '((Base) sub).@z', all('bz'), OPEN_DECLARED_TYPE)
        row(NEST, 'Outside', "sub.@z = 'w'; sub.peek()", modes(CE, CE, MFE))
        // method pointers and method references
        row(NEST, 'Outside', '(sub.&pm)()', modes(CE, CE, MME))
        row(NEST, 'Outside', '(new Base().&pm)()', all('bpm'))
    }

    // a subclass outside the nest
    private static void subclassOutsideTheNest() {
        row(NEST, 'Stranger', 'this.z', modes(CE, CE, MPE))
        row(NEST, 'Stranger', 'z', modes(CE, CE, MPE))
        row(NEST, 'Stranger', 'super.z', modes(CE, CE, MPE))
        row(NEST, 'Stranger', '((Base) this).z', modes(CE, CE, MPE))
        row(NEST, 'Stranger', 'this.@z', modes(CE, CE, MFE))
        row(NEST, 'Stranger', 'this.pm()', modes(CE, CE, MME))
        row(NEST, 'Stranger', 'pm()', modes(CE, CE, MME))
        row(NEST, 'Stranger', 'super.pm()', modes(CE, CE, MME))
        row(NEST, 'Stranger', '((Base) this).pm()', modes(CE, CE, MME))
        row(NEST, 'Stranger', 'sz', modes(CE, CE, MPE))
        row(NEST, 'Stranger', 'spm()', modes(CE, CE, 'bspm'))
        // attribute access
        row(NEST, 'Stranger', 'super.@z', modes(CE, CE, MFE))
        row(NEST, 'Stranger', 'that.@z', modes(CE, CE, MFE))
        row(NEST, 'Stranger', '((Base) this).@z', all('bz'), OPEN_DECLARED_TYPE)
        row(NEST, 'Stranger', 'new Base().@z', all('bz'))
    }

    // an inner subclass of its outer class: it has an enclosing instance of the declaring class
    private static void innerSubclass() {
        row(INNER_SUBCLASS, 'Sub', 'z', all('outer'))
        row(INNER_SUBCLASS, 'Sub', 'this.z', all('outer'))
        row(INNER_SUBCLASS, 'Sub', 'super.z', all('own'))
        row(INNER_SUBCLASS, 'Sub', '{ -> super.z }()', all('own'))
        row(INNER_SUBCLASS, 'Sub', "super.z = 'w'; [Base.this.@z, this.@z]", all('[outer, w]'))
        row(INNER_SUBCLASS, 'Sub', "super.z += 'w'; [Base.this.@z, this.@z]", all('[outer, ownw]'))
        row(INNER_SUBCLASS, 'Sub', '((Base) this).z', all('own'))
        row(INNER_SUBCLASS, 'Sub', 'that.z', all('own'))
        row(INNER_SUBCLASS, 'Sub', '{ -> that.z }()', all('own'))
        row(INNER_SUBCLASS, 'Sub', "that.z = 'w'; [that.@z, that.z]", all('[w, w]'))
        row(INNER_SUBCLASS, 'Sub', 'Sub.this.z', all('outer'))
        row(INNER_SUBCLASS, 'Sub', '{ -> Sub.this.z }()', all('outer'))
        row(INNER_SUBCLASS, 'Sub', '((Base) that).z', all('own'))
        row(INNER_SUBCLASS, 'Sub', 'this.@z', all('own'))
        row(INNER_SUBCLASS, 'Sub', 'Base.this.z', all('outer'))
        row(INNER_SUBCLASS, 'Sub', 'pm()', all('pm:outer'))
        row(INNER_SUBCLASS, 'Sub', 'this.pm()', all('pm:outer'))
        row(INNER_SUBCLASS, 'Sub', 'super.pm()', all('pm:own'))
        row(INNER_SUBCLASS, 'Sub', '((Base) this).pm()', all('pm:own'), OPEN_DECLARED_TYPE)
        row(INNER_SUBCLASS, 'Sub', 'that.pm()', all('pm:outer2'))
        row(INNER_SUBCLASS, 'Sub', '((Base) that).pm()', all('pm:own'), OPEN_DECLARED_TYPE)
        row(INNER_SUBCLASS, 'Sub', 'Base.this.pm()', all('pm:outer'))
        row(INNER_SUBCLASS, 'Sub', '{ -> z }()', all('outer'))
        row(INNER_SUBCLASS, 'Sub', '{ -> this.z }()', all('outer'))
        row(INNER_SUBCLASS, 'Sub', '{ -> pm() }()', all('pm:outer'))
        row(INNER_SUBCLASS, 'Sub', '{ -> this.pm() }()', all('pm:outer'))
        row(INNER_SUBCLASS, 'Sub', "z = 'w'; [Base.this.@z, this.@z]", all('[w, own]'))
        row(INNER_SUBCLASS, 'Sub', "this.z = 'w'; [Base.this.@z, this.@z]", all('[w, own]'))
        // attribute access
        row(INNER_SUBCLASS, 'Sub', 'super.@z', all('own'))
        row(INNER_SUBCLASS, 'Sub', 'that.@z', all('own'))
        row(INNER_SUBCLASS, 'Sub', '((Base) that).@z', all('own'))
        row(INNER_SUBCLASS, 'Sub', 'Base.this.@z', all('outer'))
        row(INNER_SUBCLASS, 'Sub', '{ -> this.@z }()', all('own'))
    }

    // an inner class, for members that only its outer class declares
    private static void innerClass() {
        row(INNER, 'In', 'foo()', all('fooA'))
        row(INNER, 'In', 'this.foo()', all('fooA'))
        row(INNER, 'In', 'other.foo()', all('fooB'))
        row(INNER, 'In', 'Box.this.foo()', all('fooA'))
        row(INNER, 'In', '{ -> foo() }()', all('fooA'))
        row(INNER, 'In', '{ -> this.foo() }()', all('fooA'))
        row(INNER, 'In', '{ -> other.foo() }()', all('fooB'))
        row(INNER, 'In', 'other.with { foo() }', all('fooB'))
        row(INNER, 'In', 'this?.foo()', all('fooA'))
        row(INNER, 'In', 'other?.foo()', all('fooB'))
        row(INNER, 'In', '[other]*.foo()', all('[fooB]'))
        row(INNER, 'In', '(other.&foo)()', all('fooB'))
        row(INNER, 'In', '(this.&foo)()', all('fooA'))
        row(INNER, 'In', 'id', all('A'))
        row(INNER, 'In', 'this.id', modes(CE, CE, 'A'))
        row(INNER, 'In', 'other.id', modes(CE, CE, 'B'))
        row(INNER, 'In', 'Box.this.id', all('A'))
        row(INNER, 'In', '{ -> id }()', all('A'))
        row(INNER, 'In', '{ -> other.id }()', modes(CE, CE, 'B'))
        row(INNER, 'In', "other.id = 'w'; other.id", modes(CE, CE, 'w'))
        row(INNER, 'In', "this.id = 'w'; id", modes(CE, CE, 'w'))
        row(INNER, 'In', 'other.getId()', all('B'))
        row(INNER, 'In', 'this.getId()', all('A'))
        row(INNER, 'In', 'this.@id', modes(CE, CE, MFE))
        row(INNER, 'In', 'other.@id', modes(CE, CE, MFE))
        row(INNER, 'In', 'pfoo()', all('pfooA'))
        row(INNER, 'In', 'this.pfoo()', all('pfooA'))
        row(INNER, 'In', 'other.pfoo()', all('pfooB'))
        row(INNER, 'In', 'pf', all('pf'))
        row(INNER, 'In', 'this.pf', modes(CE, CE, 'pf'))
        row(INNER, 'In', 'other.pf', modes(CE, CE, 'pf'))
        row(INNER, 'In', 'sfoo()', all('sfoo'))
        row(INNER, 'In', 'this.sfoo()', all('sfoo'))
        row(INNER, 'In', 'other.sfoo()', all('sfoo'))
        row(INNER, 'In', 'getAt(2)', all('getAtA2'))
        row(INNER, 'In', 'other[2]', all('getAtB2'))
        row(INNER, 'In', 'this[2]', all('getAtA2'))
        row(INNER, 'In', 'Box.this[2]', all('getAtA2'))
        row(INNER, 'In', 'other.getAt(2)', all('getAtB2'))
        row(INNER, 'In', "other[2] = 'v'; other.foo()", all('fooB[2=v]'))
        row(INNER, 'In', "other[2] += 'v'; other.foo()", all('fooB[2=getAtB2v]'))
        row(INNER, 'In', "other + 'x'", all('plusBx'))
        row(INNER, 'In', "this + 'x'", all('plusAx'))
        row(INNER, 'In', "plus('x')", all('plusAx'))
        row(INNER, 'In', '-other', all('negB'))
        row(INNER, 'In', 'other(3)', all('callB3'))
        row(INNER, 'In', 'other.call(3)', all('callB3'))
        row(INNER, 'In', 'call(3)', all('callA3'))
        row(INNER, 'In', 'both()', all('in'))
        row(INNER, 'In', 'this.both()', all('in'))
        row(INNER, 'In', 'other.both()', all('in'))
        row(INNER, 'In', 'Box.this.both()', all('box'))
        row(INNER, 'In', "toString().contains('In')", all('true'))
        row(INNER, 'In', "this.toString().contains('In')", all('true'))
        row(INNER, 'In', "other.toString().contains('In')", all('true'))
        row(INNER, 'In', "('' + other).contains('In')", all('true'))
        row(INNER, 'In', 'Box.this.toString()', all('Box:A'))
        row(INNER, 'In', 'def (a, b) = other; a', all('getAtB0'))
        // the receiver is of a subclass that declares the method itself. Which result is wanted is not
        // settled: these rows give the dynamic one, except for the unqualified call, where Java has an
        // answer, the method of the enclosing instance
        row(INNER, 'In', 'In o = Box.this.another(); o[2]', all('another2'), OPEN_METHOD_OF_SUBCLASS)
        row(INNER, 'In', 'In o = Box.this.another(); o.getAt(2)', all('another2'), OPEN_METHOD_OF_SUBCLASS)
        row(INNER, 'In', 'Box.this.another().viaThis()', all('another2'), OPEN_METHOD_OF_SUBCLASS)
        row(INNER, 'In', 'Box.this.another().unqualified()', all('getAtA2'), OPEN_METHOD_OF_SUBCLASS)
        // with a receiver of the class itself, the modes agree
        row(INNER, 'In', 'other.viaThis()', all('getAtB2'))
        row(INNER, 'In', 'other.unqualified()', all('getAtB2'))
        // attribute access
        row(INNER, 'In', 'Box.this.@id', all('A'))
        row(INNER, 'In', 'Box.this.@pf', all('pf'))
        row(INNER, 'In', 'this.@pf', modes(CE, CE, MFE))
        row(INNER, 'In', 'other.@pf', modes(CE, CE, MFE))
    }

    // a static nested class, for members that only its outer class declares
    private static void staticNestedClass() {
        row(STATIC_NESTED, 'Nested', 'sfoo()', all('sfoo'))
        row(STATIC_NESTED, 'Nested', 'this.sfoo()', all('sfoo'))
        row(STATIC_NESTED, 'Nested', 'other.sfoo()', all('sfoo'))
        row(STATIC_NESTED, 'Nested', 'Box.sfoo()', all('sfoo'))
        row(STATIC_NESTED, 'Nested', 'Nested.sfoo()', all('sfoo'))
        row(STATIC_NESTED, 'Nested', 'sid', all('sid'))
        row(STATIC_NESTED, 'Nested', 'this.sid', modes(CE, CE, 'sid'))
        row(STATIC_NESTED, 'Nested', 'other.sid', modes(CE, CE, 'sid'))
        row(STATIC_NESTED, 'Nested', 'Box.sid', all('sid'))
        row(STATIC_NESTED, 'Nested', 'Nested.sid', modes(CE, CE, 'sid'))
        row(STATIC_NESTED, 'Nested', 'foo()', modes(CE, CE, MME))
        row(STATIC_NESTED, 'Nested', 'other.foo()', modes(CE, CE, MME))
        // attribute access
        row(STATIC_NESTED, 'Nested', 'Box.@sid', all('sid'))
        row(STATIC_NESTED, 'Nested', 'this.@sid', modes(CE, CE, MFE))
        row(STATIC_NESTED, 'Nested', 'other.@sid', modes(CE, CE, MFE))
    }

    // an enum constant body: a subclass of the enum with no enclosing instance
    private static void enumConstantBody() {
        row(ENUM_BODY, 'A', 'z', all('ez'))
        row(ENUM_BODY, 'A', 'this.z', all('ez'))
        row(ENUM_BODY, 'A', 'super.z', all('ez'))
        row(ENUM_BODY, 'A', 'this.@z', all('ez'))
        row(ENUM_BODY, 'A', 'pm()', all('epm'))
        row(ENUM_BODY, 'A', 'this.pm()', all('epm'))
        row(ENUM_BODY, 'A', 'super.pm()', all('epm'))
        row(ENUM_BODY, 'A', 'sz', all('esz'))
        row(ENUM_BODY, 'A', 'spm()', all('espm'))
        row(ENUM_BODY, 'A', '{ -> z }()', all('ez'))
        row(ENUM_BODY, 'A', '{ -> pm() }()', all('epm'))
        row(ENUM_BODY, 'A', '{ -> super.pm() }()', all('epm'))
        row(ENUM_BODY, 'A', 'B.z', all('ez'))
        row(ENUM_BODY, 'A', 'B.pm()', all('epm'))
        row(ENUM_BODY, 'A', "super.z = 'w'; super.z", all('w'))
        row(ENUM_BODY, 'A', 'pg', all('epg'))
        row(ENUM_BODY, 'A', 'this.pg', all('epg'))
        row(ENUM_BODY, 'A', 'super.pg', all('epg'))
        // attribute access
        row(ENUM_BODY, 'A', 'super.@z', all('ez'))
        row(ENUM_BODY, 'A', 'B.@z', all('ez'))
        row(ENUM_BODY, 'A', '{ -> this.@z }()', all('ez'))
    }

    // an anonymous subclass made in an instance method: as an inner subclass
    private static void anonymousSubclassInInstanceMethod() {
        row(ANONYMOUS, 'inst', 'z', all('outer'))
        row(ANONYMOUS, 'inst', 'this.z', all('outer'))
        row(ANONYMOUS, 'inst', 'super.z', all('own'))
        row(ANONYMOUS, 'inst', 'this.@z', all('own'))
        row(ANONYMOUS, 'inst', 'pm()', all('pm:outer'))
        row(ANONYMOUS, 'inst', 'this.pm()', all('pm:outer'))
        row(ANONYMOUS, 'inst', 'super.pm()', all('pm:own'))
        row(ANONYMOUS, 'inst', '{ -> z }()', all('outer'))
        row(ANONYMOUS, 'inst', '{ -> pm() }()', all('pm:outer'))
        row(ANONYMOUS, 'inst', '{ -> super.pm() }()', all('pm:own'))
        // attribute access
        row(ANONYMOUS, 'inst', 'super.@z', all('own'))
    }

    // an anonymous subclass made in a static method: no enclosing instance
    private static void anonymousSubclassInStaticMethod() {
        row(ANONYMOUS, 'stat', 'z', all('own'))
        row(ANONYMOUS, 'stat', 'this.z', all('own'))
        row(ANONYMOUS, 'stat', 'super.z', all('own'))
        row(ANONYMOUS, 'stat', 'this.@z', all('own'))
        row(ANONYMOUS, 'stat', 'pm()', all('pm:own'))
        row(ANONYMOUS, 'stat', 'this.pm()', all('pm:own'))
        row(ANONYMOUS, 'stat', 'super.pm()', all('pm:own'))
        row(ANONYMOUS, 'stat', '{ -> z }()', all('own'))
        row(ANONYMOUS, 'stat', '{ -> pm() }()', all('pm:own'))
        row(ANONYMOUS, 'stat', '{ -> super.pm() }()', all('pm:own'))
        // made in a closure: as the method that the closure is written in
        row(ANONYMOUS, 'statClosure', 'z', all('own'))
        row(ANONYMOUS, 'statClosure', 'super.z', all('own'))
        row(ANONYMOUS, 'statClosure', 'pm()', all('pm:own'))
        row(ANONYMOUS, 'statClosure', '{ -> z }()', all('own'))
        row(ANONYMOUS, 'instClosure', 'z', all('outer'))
        row(ANONYMOUS, 'instClosure', 'this.z', all('outer'))
        row(ANONYMOUS, 'instClosure', 'pm()', all('pm:outer'))
        row(ANONYMOUS, 'instClosure', 'this.@z', all('own'))
        // attribute access
        row(ANONYMOUS, 'stat', 'super.@z', all('own'))
    }

    // a private method of an interface: used from the interface itself only
    private static void privateMethodOfInterface() {
        row(INTERFACE, 'default', 'p()', all('p'))
        row(INTERFACE, 'default', 'this.p()', all('p'))
        row(INTERFACE, 'default', "q('x')", all('qx'))
        row(INTERFACE, 'default', '{ -> p() }()', all('p'))
        row(INTERFACE, 'default', '{ -> this.p() }()', all('p'))
        row(INTERFACE, 'default', 'java.util.function.Supplier<String> s = () -> p(); s.get()', all('p'))
        row(INTERFACE, 'default', '[1].collect { p() }[0]', all('p'))
        row(INTERFACE, 'default', 'sp()', all('sp'))
        row(INTERFACE, 'default', 'Greeter.sp()', all('sp'))
        row(INTERFACE, 'default', '{ -> sp() }()', all('sp'))
        row(INTERFACE, 'default', 'ps()', all('ps'))
        row(INTERFACE, 'default', '{ -> ps() }()', all('ps'))
        row(INTERFACE, 'default', 'java.util.function.Supplier<String> s = () -> sp(); s.get()', all('sp'))
        row(INTERFACE, 'default', '{ -> { -> sp() }() }()', all('sp'))
        row(INTERFACE, 'static', '{ -> ps() }()', all('ps'))
        row(INTERFACE, 'subinterface', 'ps()', modes(CE, CE, MME))
        row(INTERFACE, 'subinterface', '{ -> ps() }()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', 'ps()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', '{ -> ps() }()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', 'this.ps()', modes(CE, CE, MME))
        row(INTERFACE, 'other', 'c.ps()', modes(CE, CE, MME))
        row(INTERFACE, 'other', 'Greeter.ps()', all('ps'))
        row(INTERFACE, 'static', 'sp()', all('sp'))
        row(INTERFACE, 'static', 'Greeter.sp()', all('sp'))
        row(INTERFACE, 'static', '{ -> sp() }()', all('sp'))
        // not from an interface that extends it, a class that implements it or any other class;
        // dynamic Groovy does not enforce that for a static method called on the interface
        row(INTERFACE, 'subinterface', 'p()', modes(CE, CE, MME))
        row(INTERFACE, 'subinterface', 'this.p()', modes(CE, CE, MME))
        row(INTERFACE, 'subinterface', 'sp()', modes(CE, CE, MME))
        row(INTERFACE, 'subinterface', 'Greeter.sp()', modes(CE, CE, 'sp'))
        row(INTERFACE, 'subinterface', 'Greeter.super.p()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', 'p()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', 'this.p()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', 'sp()', modes(CE, CE, MME))
        row(INTERFACE, 'implementer', 'Greeter.sp()', modes(CE, CE, 'sp'))
        row(INTERFACE, 'implementer', 'Greeter.super.p()', modes(CE, CE, MME))
        row(INTERFACE, 'other', 'c.p()', modes(CE, CE, MME))
        row(INTERFACE, 'other', '((Greeter) c).p()', modes(CE, CE, MME))
        row(INTERFACE, 'other', 'Greeter.sp()', modes(CE, CE, 'sp'))
    }
}
