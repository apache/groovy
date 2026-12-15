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
package bugs

import org.codehaus.groovy.ast.ClassHelper
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.ConstructorNode
import org.codehaus.groovy.ast.InnerClassNode
import org.codehaus.groovy.ast.MethodNode
import org.codehaus.groovy.ast.Parameter
import org.codehaus.groovy.ast.expr.MethodCall
import org.codehaus.groovy.ast.expr.MethodCallExpression
import org.codehaus.groovy.ast.expr.VariableExpression
import org.codehaus.groovy.control.SourceUnit
import org.codehaus.groovy.syntax.Token
import org.codehaus.groovy.syntax.Types
import org.codehaus.groovy.transform.stc.AbstractTypeCheckingExtension
import org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor
import org.codehaus.groovy.transform.stc.StaticTypesMarker
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail
import static org.codehaus.groovy.ast.tools.GeneralUtils.binX
import static org.codehaus.groovy.ast.tools.GeneralUtils.callX
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorX
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX
import static org.objectweb.asm.Opcodes.ACC_PUBLIC

/**
 * An operator's receiver is its operand, never an implicit this, so static type checking does not
 * resolve an operator on an instance of an inner class against a method of an outer class, as it
 * does not resolve a property of an explicit receiver against an outer property (GROOVY-12820).
 */
final class Groovy12820 {

    private static final String BOX = '''
        MODE
        class Box {
            String id
            Box(String id) { this.id = id }
            String getAt(int i) { 'g' + id + i }
            void putAt(int i, String v) { id = 'put(' + v + ')' }
            String plus(String s) { 'p' + id + s }
            void plusAssign(String s) { id = 'pa(' + s + ')' }
            String leftShift(String s) { 'l' + id + s }
            String negative() { 'n' + id }
            String bitwiseNegate() { 'b' + id }
            String next() { 'x' + id }
            boolean isCase(Object o) { true }
            int compareTo(String s) { 0 }
            Iterator<String> iterator() { ['i' + id].iterator() }
            class In {
                MEMBER
            }
            In inner() { new In() }
        }
    '''

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testOperatorOnInstanceOfInnerClass(String mode) {
        [
            'def m(In other) { other[2] }'              : 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { other?[2] }'             : 'Cannot find matching method Box$In#getAt(int)',
            'def m() { this[2] }'                       : 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { other[2] += "w" }'       : 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { other[2]++ }'            : 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { other[2] ?= "e" }'       : 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { other[2] = "v" }'        : 'Cannot find matching method Box$In#putAt(int, java.lang.String)',
            'String getAt(int i) { "in" }; def m(In other) { other[2] = "v" }': 'Cannot find matching method Box$In#putAt(int, java.lang.String)',
            'class Deep { def m(Deep other) { other[2] } }'                  : 'Cannot find matching method Box$In$Deep#getAt(int)',
            'def m() { def c = { -> new Object() { def n() { this[2] } } } }': 'Cannot find matching method Box$In$1#getAt(int)',
            'def m(In other) { other + "s" }'           : 'Cannot find matching method Box$In#plus(java.lang.String)',
            'def m(In other) { other += "s" }'          : 'Cannot find matching method Box$In#plus(java.lang.String)',
            'def m(In other) { other << "s" }'          : 'Cannot find matching method Box$In#leftShift(java.lang.String)',
            'def m(In other) { other <=> "s" }'         : 'Cannot find matching method Box$In#compareTo(java.lang.String)',
            'def m(In other) { -other }'                : 'Cannot find matching method Box$In#negative()',
            'def m(In other) { ~other }'                : 'Cannot find matching method Box$In#bitwiseNegate()',
            'def m(In other) { def x = other; x++ }'    : 'Cannot find matching method Box$In#next()',
            'def m(In other) { def x = other; ++x }'    : 'Cannot find matching method Box$In#next()',
            'def m(In other) { other*.toUpperCase() }'  : 'Spread-dot operator can only be used on iterable types',
            'def m(In other) { other[getAt(2).size()] }': 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { plus(other[2]) }'        : 'Cannot find matching method Box$In#getAt(int)',
            'def m(In other) { switch ("s") { case other[2]: return 1 } }': 'Cannot find matching method Box$In#getAt(int)',
        ].each { member, message ->
            def err = shouldFail BOX.replace('MODE', mode).replace('MEMBER', member) + "new Box('A')"
            assert err.message.contains(message)
        }

        def err = shouldFail """
            $mode
            class Box {
                static String getAt(int i) { 'g' + i }
                static class Nested {
                    def m(Nested other) { other[2] }
                }
            }
            new Box.Nested()
        """
        assert err.message.contains('Cannot find matching method Box$Nested#getAt(int)')

        err = shouldFail """
            class Box {
                static String plus(String s) { 'box' + s }
                $mode
                static class In {
                    def m() { def x = new In1(); def c = { -> x + 's' }; x = new In2(); c() }
                }
                static class In1 extends In { String plus(String s) { '1' + s } }
                static class In2 extends In { String plus(String s) { '2' + s } }
            }
            new Box.In()
        """
        assert err.message.contains('the method plus(java.lang.String) does not exist in the lowest upper bound of those types: Box$In')
    }

    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testOuterMethodOnlyThroughImplicitThisOrOuterReceiver(String mode) {
        assertScript BOX.replace('MODE', mode).replace('MEMBER', '''
            def implicitThis() { getAt(2) }
            def outerThis() { Box.this[2] }
            def contains(In other) { 's' in other }
            def matches(In other) { switch ('s') { case other: return true; default: return false } }
            def matchesExpr(In other) { switch ('s') { case other -> true; default -> false } }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().implicitThis() == 'gA2'
            assert a.inner().outerThis() == 'gA2'
            // Object#isCase, not Box#isCase
            assert !a.inner().contains(b.inner())
            assert !a.inner().matches(b.inner())
            assert !a.inner().matchesExpr(b.inner())
        '''
    }

    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testOperatorAndImplicitThisCallNestedInEachOther(String mode) {
        assertScript BOX.replace('MODE', mode).replace('MEMBER', '''
            String getAt(String s) { 'in' + s }
            def callInOperator(In other) { other[getAt(2)] }
            def closureCallInOperator(In other) { other[{ -> getAt(2) }()] }
            def operatorInCall(In other) { plus(other['x']) }
            def operatorInClosureInCall(In other) { plus({ -> other['x'] }()) }
            def operatorInOperator(In other) { other[other['x']] }
            def outerOperatorInOperator(In other) { other[Box.this[2]] }
            def callInCaseLabel() { switch ('gA2') { case getAt(2): return true; default: return false } }
            def operatorInCaseLabel(In other) { switch ('inx') { case other['x']: return true; default: return false } }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().callInOperator(b.inner()) == 'ingA2'
            assert a.inner().closureCallInOperator(b.inner()) == 'ingA2'
            assert a.inner().operatorInCall(b.inner()) == 'pAinx'
            assert a.inner().operatorInClosureInCall(b.inner()) == 'pAinx'
            assert a.inner().operatorInOperator(b.inner()) == 'ininx'
            assert a.inner().outerOperatorInOperator(b.inner()) == 'ingA2'
            assert a.inner().callInCaseLabel()
            assert a.inner().operatorInCaseLabel(b.inner())
        '''
    }

    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testSubscriptNestedInSubscriptWrite(String mode) {
        [
            // each entry: the calls on a, then the calls on b; every index is evaluated once
            'a[b[2]] = 7'       : [['put 12=7'], ['get 2']],
            'a[b[2]++] = 7'     : [['put 12=7'], ['get 2', 'put 2=13']],
            'a[++b[2]] = 7'     : [['put 13=7'], ['get 2', 'put 2=13']],
            'a[b[2] += 3] = 7'  : [['put 15=7'], ['get 2', 'put 2=15']],
            'a[b[2]] += 7'      : [['get 12', 'put 12=29'], ['get 2']],
            'a[b[2]++] += 7'    : [['get 12', 'put 12=29'], ['get 2', 'put 2=13']],
            'a[b[2] += 3] += 7' : [['get 15', 'put 15=32'], ['get 2', 'put 2=15']],
            'a[b[2]]++'         : [['get 12', 'put 12=23'], ['get 2']],
            'a[b[2]++]++'       : [['get 12', 'put 12=23'], ['get 2', 'put 2=13']],
            'a[b[b[2]]] = 7'    : [['put 22=7'], ['get 2', 'get 12']],
            'a[b[2]] = b[3]'    : [['put 12=13'], ['get 2', 'get 3']],
            'a[b[2]] += b[3]++' : [['get 12', 'put 12=35'], ['get 2', 'get 3', 'put 3=14']],
            // the implicit-this call still finds Box#plus(String)
            'a[b[plus("s").size()]++] += 7': [['get 13', 'put 13=30'], ['get 3', 'put 3=14']],
        ].each { statement, calls ->
            assertScript BOX.replace('MODE', mode).replace('MEMBER', """
                List<String> calls = []
                Integer getAt(Integer i) { calls << ('get ' + i); i + 10 }
                void putAt(Integer i, Integer n) { calls << ('put ' + i + '=' + n) }
                void m(In a, In b) { $statement }
            """) + """
                def a = new Box('A').inner(), b = new Box('B').inner()
                new Box('C').inner().m(a, b)
                assert [a.calls, b.calls] == ${calls.inspect()}
            """
        }
    }

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testMissingSubscriptMethodNestedInSubscriptWrite(String mode) {
        [
            // only Box declares getAt(int)
            'a[b[2]] = "v"'            : 'Cannot find matching method Box$In#getAt(int)',
            'a[b[2]++] = "v"'          : 'Cannot find matching method Box$In#getAt(int)',
            'a[b[2]] += "v"'           : 'Cannot find matching method Box$In#getAt(int)',
            'a["k"] = b[2]'            : 'Cannot find matching method Box$In#getAt(int)',
            // the nested read is fine, and only Box declares putAt(int, String)
            'a[b["x"].size()] = "v"'   : 'Cannot find matching method Box$In#putAt(int, java.lang.String)',
        ].each { statement, message ->
            def err = shouldFail BOX.replace('MODE', mode).replace('MEMBER', """
                String getAt(String s) { s }
                void putAt(String s, String v) { }
                void m(In a, In b) { $statement }
            """) + "new Box('A')"
            assert err.message.contains(message)
        }
    }

    @ParameterizedTest
    @ValueSource(strings=['TypeChecked', 'CompileStatic'])
    void testExtensionLooksUpMethodWhileOperatorIsTyped(String mode) {
        String extended = "@groovy.transform.$mode(extensions='bugs.Groovy12820\$OuterLookupProbe')"
        assertScript BOX.replace('MODE', extended).replace('MEMBER', '''
            def matches(In other) { switch ('s') { case other: return true; default: return false } }
        ''') + '''
            assert !new Box('A').inner().matches(new Box('B').inner())
        '''

        assertScript BOX.replace('MODE', extended).replace('MEMBER', '''
            Integer getAt(Object o) { 42 }
            def read(In other) { other[2].intValue() }
        ''') + '''
            assert new Box('A').inner().read(new Box('B').inner()) == 42
        '''

        assertScript BOX.replace('MODE', extended).replace('MEMBER', '''
            def loop(In other) { int n = 0; for (x in other) n++; n }
        ''') + '''
            assert new Box('A').inner().loop(new Box('B').inner()) == 1
        '''
    }

    @ParameterizedTest
    @ValueSource(strings=['TypeChecked', 'CompileStatic'])
    void testExtensionVisitsCallOnOperandAgain(String mode) {
        String extended = "@groovy.transform.$mode(extensions='bugs.Groovy12820\$RevisitProbe')"
        assertScript BOX.replace('MODE', extended).replace('MEMBER', '''
            Integer getAt(Object o) { 42 }
            def matches(In other) { switch ('s') { case other: return true; default: return false } }
        ''') + '''
            assert !new Box('A').inner().matches(new Box('B').inner())
        '''
    }

    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testOperatorUsesMethodsOfItsOperand(String mode) {
        assertScript BOX.replace('MODE', mode).replace('MEMBER', '''
            Integer getAt(Object o) { 42 }
            def read(In other) { other[2].intValue() }
            def destructure(In other) { def (x, y) = other; x.intValue() + y.intValue() }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().read(b.inner()) == 42
            assert a.inner().destructure(b.inner()) == 84
        '''

        assertScript BOX.replace('MODE', mode).replace('MEMBER', '''
            String value
            void putAt(int i, String s) { value = s }
            def write(In other) { other[2] = 'w'; other.value }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().write(b.inner()) == 'w'
            assert b.id == 'B'
        '''

        assertScript """
            $mode
            class Top {
                String value
                void putAt(int i, String s) { value = s }
                static String write(Top top) { top[2] = 'w'; top.value }
            }
            assert Top.write(new Top()) == 'w'
        """
    }

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testAmbiguousPutAtOfSubscriptAssignment(String mode) {
        ['', 'def getAt(int i) { v }'].each { getAt ->
            def err = shouldFail """
                interface A {}
                interface B {}
                class C implements A, B {}
                class Sink {
                    def v
                    $getAt
                    void putAt(int i, A a) { v = 'A' }
                    void putAt(int i, B b) { v = 'B' }
                }
                $mode
                def write(Sink sink) { sink[0] = new C() }
            """
            assert err.message.contains('Reference to method is ambiguous. Cannot choose between [void Sink#putAt(int, A), void Sink#putAt(int, B)]')
        }
    }

    @Test
    void testCompoundAssignmentThroughAssignMethodOfElement() {
        assertScript '''
            class Counter {
                String text = ''
                void plusAssign(String s) { text += s }
            }
            @groovy.transform.CompileStatic
            class Box {
                void putAt(int i, String s) { throw new IllegalStateException('Box.putAt') }
                class In {
                    Counter counter = new Counter()
                    Counter getAt(int i) { counter }
                    def m(In other) { other[0] += 'x'; other.counter.text }
                }
                In inner() { new In() }
            }
            @groovy.transform.CompileStatic
            class Top {
                Counter counter = new Counter()
                Counter getAt(int i) { counter }
                static m(Top top) { top[0] += 'x'; top.counter.text }
            }
            assert new Box().inner().m(new Box().inner()) == 'x'
            assert Top.m(new Top()) == 'x'
        '''

        // dynamic code, which @TypeChecked code is, reads and writes the element: getAt, plus and putAt
        def err = shouldFail '''
            class Counter {
                void plusAssign(String s) { }
            }
            @groovy.transform.TypeChecked
            class Top {
                Counter getAt(int i) { new Counter() }
                static m(Top top) { top[0] += 'x' }
            }
        '''
        assert err.message.contains('Cannot find matching method Top#putAt(int, java.lang.String)')
    }

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testIncrementOfSubscriptWithoutMatchingPutAt(String mode) {
        def err = shouldFail BOX.replace('MODE', mode).replace('MEMBER', '''
            Integer getAt(Object o) { 5 }
            def m(In other) { other[0]++ }
        ''') + "new Box('A')"
        assert err.message.contains('Cannot find matching method Box$In#putAt(int, java.lang.Integer)')

        [
            'top[0]++'  : 'Cannot find matching method Top#putAt(int, java.lang.Integer)',
            '--top[0]'  : 'Cannot find matching method Top#putAt(int, java.lang.Integer)',
            'top[1L]++' : 'Cannot find matching method Top#putAt(long, java.lang.String)',
            '--top[1L]' : 'Cannot find matching method Top#putAt(long, java.lang.Integer)',
        ].each { increment, message ->
            err = shouldFail """
                class K {
                    String next() { 'next' }
                    Integer previous() { 0 }
                }
                class Top {
                    Integer getAt(int i) { 5 }
                    K getAt(long i) { new K() }
                    void putAt(long i, K k) { }
                }
                $mode
                def m(Top top) { $increment }
            """
            assert err.message.contains(message)
        }
    }

    @ParameterizedTest
    @ValueSource(strings=['', '@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testIncrementOfSubscriptWritesValueOfNextOrPrevious(String mode) {
        assertScript """
            class K {
                int n
                K next() { new K(n: n + 1) }
                K previous() { new K(n: n - 1) }
            }
            class Top {
                K k = new K()
                Integer i = 5
                K getAt(String s) { k }
                void putAt(String s, K v) { k = v }
                Integer getAt(int x) { i }
                void putAt(int x, Integer v) { i = v }
            }
            $mode
            def m() {
                def top = new Top()
                top['k']++; ++top['k']; top['k']--
                top[0]++; --top[0]; ++top[0]
                List<String> list = ['a']
                list[0]++
                [top.k.n, top.i, list[0]]
            }
            assert m() == [1, 6, 'b']
        """
    }

    @ParameterizedTest
    @ValueSource(strings=['@groovy.transform.TypeChecked', '@groovy.transform.CompileStatic'])
    void testMapValueConversionWithPutAtOfOuterClass(String mode) {
        assertScript '''
            MODE
            class Box {
                void putAt(Integer key, GString value) { throw new IllegalStateException() }
                class In extends LinkedHashMap<Integer, String> {
                    def m(In other) { def value = "${'v'}"; other[1] = value; other[1] }
                }
                In inner() { new In() }
            }
            def value = new Box().inner().m(new Box().inner())
            assert value instanceof String && value == 'v'
        '''.replace('MODE', mode)
    }

    @Test
    void testDynamicOperatorOnInstanceOfInnerClass() {
        assertScript BOX.replace('MODE', '').replace('MEMBER', '''
            def read(In other) { other[2] }
            def append(In other) { other + 's' }
            void compound(In other) { other[2] += 'w' }
        ''') + '''
            def a = new Box('A'), b = new Box('B')
            assert a.inner().read(b.inner()) == 'gB2'
            assert a.inner().append(b.inner()) == 'pBs'
            a.inner().compound(b.inner())
            assert b.id == 'put(gB2w)'
            assert a.id == 'A'
        '''
    }

    @Test
    void testLookupThroughOverrideOfFindMethod() {
        def box = new ClassNode('Box', ACC_PUBLIC, ClassHelper.OBJECT_TYPE)
        def string = [new Parameter(ClassHelper.STRING_TYPE, 's')] as Parameter[]
        def helper = box.addMethod('helper', ACC_PUBLIC, ClassHelper.STRING_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null)
        def outerPlus = box.addMethod('plus', ACC_PUBLIC, ClassHelper.STRING_TYPE, string, ClassNode.EMPTY_ARRAY, null)
        def type = new InnerClassNode(box, 'Box$In', ACC_PUBLIC, ClassHelper.OBJECT_TYPE)
        def plus = new MethodNode('plus', ACC_PUBLIC, ClassHelper.STRING_TYPE, string, ClassNode.EMPTY_ARRAY, null)
        plus.declaringClass = type
        def init = new ConstructorNode(ACC_PUBLIC, null)
        init.declaringClass = type
        def visitor = new Lookup(SourceUnit.create('Box.groovy', ''), type, [plus: plus, '<init>': init])

        // the operator gets its method from the override; the type checker's own candidates for it
        // leave out Box#plus, while an ordinary lookup made meanwhile, as for helper(), finds Box#helper
        def sum = binX(varX('other', type), Token.newSymbol(Types.PLUS, -1, -1), constX('s'))
        assert visitor.getResultType(type, Types.PLUS, ClassHelper.STRING_TYPE, sum) == ClassHelper.STRING_TYPE
        assert !visitor.found['plus'].contains(outerPlus)
        assert visitor.found['helper'] == [helper]

        // findMethodOrFail is an ordinary lookup, as for a call of helper() in In, and for a constructor
        assert visitor.findMethodOrFail(callX(varX('this', type), 'helper'), type, 'helper').is(helper)
        assert visitor.findMethodOrFail(ctorX(type), type, '<init>').is(init)
    }

    private static class Lookup extends StaticTypeCheckingVisitor {
        final Map<String, List<MethodNode>> found = [:]
        private final Map<String, MethodNode> methods

        Lookup(SourceUnit source, ClassNode type, Map<String, MethodNode> methods) {
            super(source, type)
            this.methods = methods
        }

        @Override
        protected List<MethodNode> findMethod(ClassNode receiver, String name, ClassNode... args) {
            if (methods.containsKey(name)) {
                found[name] = super.findMethod(receiver, name, args)
                found['helper'] = super.findMethod(receiver, 'helper')
                return [methods[name]]
            }
            super.findMethod(receiver, name, args)
        }
    }

    /**
     * When the type checker types an operator with a call on the operand, such as the isCase of
     * a case label or the getAt of a subscript, checks from the hook after that call that an
     * implicit-this call of a method that only the outer class declares still finds it. Some of
     * those calls are checked with their errors discarded, so the method reports what it missed.
     */
    static class OuterLookupProbe extends AbstractTypeCheckingExtension {
        private final List<String> missed = []

        OuterLookupProbe(StaticTypeCheckingVisitor visitor) {
            super(visitor)
        }

        @Override
        void afterMethodCall(MethodCall call) {
            if (call instanceof MethodCallExpression && call.objectExpression instanceof VariableExpression
                    && call.objectExpression.name.startsWith('#')) {
                def outerCall = callX(varX('this'), 'leftShift', constX('s'))
                outerCall.implicitThis = true
                context.pushErrorCollector()
                try {
                    typeCheckingVisitor.visitMethodCallExpression(outerCall)
                } finally {
                    context.popErrorCollector()
                }
                if (outerCall.getNodeMetaData(StaticTypesMarker.DIRECT_METHOD_CALL_TARGET)?.declaringClass?.name != 'Box') {
                    missed << call.methodAsString
                }
            }
        }

        @Override
        void afterVisitMethod(MethodNode node) {
            if (missed) {
                addStaticTypeError("leftShift('s') does not find Box#leftShift from the hook of ${missed.unique().join(', ')}", node)
                missed.clear()
            }
        }
    }

    /**
     * Before the isCase of a case label is checked, has other[0] typed, which checks a getAt
     * on the operand, and from the hook of that getAt checks the isCase, which then keeps the
     * method found for it.
     */
    static class RevisitProbe extends AbstractTypeCheckingExtension {
        private MethodCallExpression isCase
        private boolean revisited

        RevisitProbe(StaticTypeCheckingVisitor visitor) {
            super(visitor)
        }

        private static boolean isCallOnOperand(MethodCall call, String name) {
            call instanceof MethodCallExpression && call.methodAsString == name
                && call.objectExpression instanceof VariableExpression && call.objectExpression.name.startsWith('#')
        }

        @Override
        boolean beforeMethodCall(MethodCall call) {
            if (isCase == null && isCallOnOperand(call, 'isCase')) {
                isCase = (MethodCallExpression) call
                def other = varX(enclosingMethod.parameters[0])
                typeCheckingVisitor.visitBinaryExpression(binX(other, Token.newSymbol(Types.LEFT_SQUARE_BRACKET, -1, -1), constX(0)))
                return true
            }
            if (isCase != null && !revisited && isCallOnOperand(call, 'getAt')) {
                revisited = true
                typeCheckingVisitor.visitMethodCallExpression(isCase)
            }
            false
        }
    }
}
