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
package typing

import groovy.transform.stc.StaticTypeCheckingTestCase
import org.junit.jupiter.api.Test

/**
 * This unit test contains both assertScript and new GroovyShell().evaluate
 * calls. It is important *not* to replace the evaluate calls with assertScript, or the semantics
 * of the tests would be very different!
 */
final class TypeCheckingTest extends StaticTypeCheckingTestCase {

    @Test
    void testIntroduction() {
        new GroovyShell().evaluate '''
        // tag::stc_intro_magic[]
        Person.metaClass.getFormattedName = { "$delegate.firstName $delegate.lastName" }
        // end::stc_intro_magic[]
        // tag::stc_intro[]
        class Person {                                                          // <1>
            String firstName
            String lastName
        }
        def p = new Person(firstName: 'Raymond', lastName: 'Devos')             // <2>
        assert p.formattedName == 'Raymond Devos'                               // <3>
        // end::stc_intro[]
        '''
    }

    @Test
    void testTypeCheckedAnnotation() {
        def shell = new GroovyShell()
        shell.evaluate '''
        // tag::typechecked_class[]
        @groovy.transform.TypeChecked
        class Calculator {
            int sum(int x, int y) { x+y }
        }
        // end::typechecked_class[]
        assert new Calculator().sum(4,5) == 9
        '''
        shell.evaluate '''
        // tag::typechecked_method[]
        class Calculator {
            @groovy.transform.TypeChecked
            int sum(int x, int y) { x+y }
        }
        // end::typechecked_method[]
        assert new Calculator().sum(4,5) == 9
        '''
    }

    @Test
    void testTypeCheckingAssignmentRules() {
        assertScript '''
            // tag::stc_assign_equals[]
            Date now = new Date()
            // end::stc_assign_equals[]
        '''
        assertScript '''
            // tag::stc_assign_specialcase[]
            String s = new Date() // implicit call to toString
            Boolean boxed = 'some string'       // Groovy truth
            boolean prim = 'some string'        // Groovy truth
            Class clazz = 'java.lang.String'    // class coercion
            // end::stc_assign_specialcase[]
        '''

        assertScript '''
            // tag::stc_assign_null[]
            String s = null         // passes
            // end::stc_assign_null[]
        '''

        shouldFailWithMessages '''
            // tag::stc_assign_null2prim[]
            int i = null            // fails
            // end::stc_assign_null2prim[]
        ''', 'Cannot assign value of type java.lang.Object to variable of type int'

        assertScript '''
            // tag::stc_assign_array[]
            int[] i = new int[4]        // passes
            // end::stc_assign_array[]
        '''

        assertScript '''
            // tag::stc_assign_array_list[]
            int[] i = [1,2,3]               // passes
            // end::stc_assign_array_list[]
        '''

        assertScript '''
            // tag::stc_assign_array_set[]
            Set set = [1,2,3]
            Number[] na = set               // passes
            // end::stc_assign_array_set[]
        '''

        assertScript '''
            // tag::stc_assign_array_stream[]
            def stream = Arrays.stream(1,2,3)
            int[] i = stream                // passes
            // end::stc_assign_array_stream[]
        '''

        shouldFailWithMessages '''
            // tag::stc_assign_array_fail[]
            int[] i = new String[4]     // fails
            // end::stc_assign_array_fail[]
        ''', 'Cannot assign value of type java.lang.String[] to variable of type int[]'

        shouldFailWithMessages '''
            // tag::stc_assign_array_list_fail[]
            int[] i = [1,2, new Date()]     // fails
            // end::stc_assign_array_list_fail[]
        ''', 'Cannot assign value of type java.util.Date into array of type int[]'

        assertScript '''
            // tag::stc_assign_superclass[]
            AbstractList list = new ArrayList()     // passes
            // end::stc_assign_superclass[]
        '''

        shouldFailWithMessages '''
            // tag::stc_assign_superclass_fail[]
            LinkedList list = new ArrayList()       // fails
            // end::stc_assign_superclass_fail[]
        ''', 'Cannot assign value of type java.util.ArrayList to variable of type java.util.LinkedList'

        assertScript '''
            // tag::stc_assign_interface[]
            List list = new ArrayList()             // passes
            // end::stc_assign_interface[]
        '''

        shouldFailWithMessages '''
            // tag::stc_assign_interface_fail[]
            RandomAccess list = new LinkedList()    // fails
            // end::stc_assign_interface_fail[]
        ''', 'Cannot assign value of type java.util.LinkedList to variable of type java.util.RandomAccess'

        assertScript '''
            // tag::stc_assign_prim[]
            int i = 0
            Integer bi = 1
            int x = Integer.valueOf(123)
            double d = Float.valueOf(5f)
            // end::stc_assign_prim[]
        '''

        assertScript '''
            // tag::stc_closure_coercion[]
            Runnable r = { println 'Hello' }
            interface SAMType {
                int doSomething()
            }
            SAMType sam = { 123 }
            assert sam.doSomething() == 123
            abstract class AbstractSAM {
                int calc() { 2* value() }
                abstract int value()
            }
            AbstractSAM c = { 123 }
            assert c.calc() == 246
            // end::stc_closure_coercion[]
        '''

        assertScript '''
            // tag::stc_assign_to_double[]
            Double d1 = 4d
            Double d2 = 4f
            Double d3 = 4l
            Double d4 = 4i
            Double d5 = (short) 4
            Double d6 = (byte) 4
            // end::stc_assign_to_double[]
        '''

        assertScript '''
            // tag::stc_assign_to_float[]
            Float f1 = 4f
            Float f2 = 4l
            Float f3 = 4i
            Float f4 = (short) 4
            Float f5 = (byte) 4
            // end::stc_assign_to_float[]
        '''

        assertScript '''
            // tag::stc_assign_to_long[]
            Long l1 = 4l
            Long l2 = 4i
            Long l3 = (short) 4
            Long l4 = (byte) 4
            // end::stc_assign_to_long[]
        '''

        assertScript '''
            // tag::stc_assign_to_int[]
            Integer i1 = 4i
            Integer i2 = (short) 4
            Integer i3 = (byte) 4
            // end::stc_assign_to_int[]
        '''

        assertScript '''
            // tag::stc_assign_to_short[]
            Short s1 = (short) 4
            Short s2 = (byte) 4
            // end::stc_assign_to_short[]
        '''

        assertScript '''
            // tag::stc_assign_to_byte[]
            Byte b1 = (byte) 4
            // end::stc_assign_to_byte[]
        '''
    }

    @Test
    void testGroovyConstructors() {
        assertScript '''
            // tag::stc_ctor_point_classic[]
            @groovy.transform.TupleConstructor
            class Person {
                String firstName
                String lastName
            }
            Person classic = new Person('Ada','Lovelace')
            // end::stc_ctor_point_classic[]
            // tag::stc_ctor_point_list[]
            Person list = ['Ada','Lovelace']
            // end::stc_ctor_point_list[]
            // tag::stc_ctor_point_map[]
            Person map = [firstName:'Ada', lastName:'Lovelace']
            // end::stc_ctor_point_map[]
        '''
        shouldFailWithMessages '''
            // tag::stc_ctor_fail[]
            @groovy.transform.TupleConstructor
            class Person {
                String firstName
                String lastName
            }
            Person map = [firstName:'Ada', lastName:'Lovelace', age: 24]     // <1>
            // end::stc_ctor_fail[]
        ''', 'No such property: age for class: Person'
    }

    @Test
    void testMatchArgumentsWithParameters() {
        assertScript '''
            // tag::stc_argparam_equals[]
            int sum(int x, int y) {
                x+y
            }
            assert sum(3,4) == 7
            // end::stc_argparam_equals[]
        '''
        assertScript '''
            // tag::stc_argparam_specialcase[]
            String format(String str) {
                "Result: $str"
            }
            assert format("${3+4}") == "Result: 7"
            // end::stc_argparam_specialcase[]
        '''

        assertScript '''
            // tag::stc_argparam_null[]
            String format(int value) {
                "Result: $value"
            }
            assert format(7) == "Result: 7"
            // end::stc_argparam_null[]
        '''

        shouldFailWithMessages '''
            String format(int value) {
                "Result: $value"
            }
            // tag::stc_argparam_null2prim[]
            format(null)           // fails
            // end::stc_argparam_null2prim[]
        ''', '#format(int) with arguments [<unknown parameter type>]'

        assertScript '''
            // tag::stc_argparam_array[]
            String format(String[] values) {
                "Result: ${values.join(' ')}"
            }
            assert format(['a','b'] as String[]) == "Result: a b"
            // end::stc_argparam_array[]
        '''

        shouldFailWithMessages '''
            String format(String[] values) {
                "Result: ${values.join(' ')}"
            }
            // tag::stc_argparam_array_fail[]
            format([1,2] as int[])              // fails
            // end::stc_argparam_array_fail[]
        ''', '#format(int[]). Please check if the declared type is correct and if the method exists.'


        assertScript '''
            // tag::stc_argparam_superclass[]
            String format(AbstractList list) {
                list.join(',')
            }
            format(new ArrayList())              // passes
            // end::stc_argparam_superclass[]
        '''

        shouldFailWithMessages '''
            // tag::stc_argparam_superclass_fail[]
            String format(LinkedList list) {
                list.join(',')
            }
            format(new ArrayList())              // fails
            // end::stc_argparam_superclass_fail[]
        ''', '#format(java.util.ArrayList). Please check if the declared type is correct and if the method exists.'

        assertScript '''
            // tag::stc_argparam_interface[]
            String format(List list) {
                list.join(',')
            }
            format(new ArrayList())                  // passes
            // end::stc_argparam_interface[]
        '''

        shouldFailWithMessages '''
            // tag::stc_argparam_interface_fail[]
            String format(RandomAccess list) {
                'foo'
            }
            format(new LinkedList())                 // fails
            // end::stc_argparam_interface_fail[]
        ''', '#format(java.util.LinkedList). Please check if the declared type is correct and if the method exists.'

        assertScript '''
            // tag::stc_argparam_prim[]
            int sum(int x, Integer y) {
                x+y
            }
            assert sum(3, new Integer(4)) == 7
            assert sum(new Integer(3), 4) == 7
            assert sum(new Integer(3), new Integer(4)) == 7
            assert sum(new Integer(3), 4) == 7
            // end::stc_argparam_prim[]
        '''

        assertScript '''
            // tag::stc_arg_closure_coercion[]
            interface SAMType {
                int doSomething()
            }
            int twice(SAMType sam) { 2*sam.doSomething() }
            assert twice { 123 } == 246
            abstract class AbstractSAM {
                int calc() { 2* value() }
                abstract int value()
            }
            int eightTimes(AbstractSAM sam) { 4*sam.calc() }
            assert eightTimes { 123 } == 984
            // end::stc_arg_closure_coercion[]
        '''

    }

    @Test
    void testNoMatchingMethodError() {
        new GroovyShell().parse '''
            // tag::method_not_type_checked[]
            class MyService {
                void doSomething() {
                    printLine 'Do something'            // <1>
                }
            }
            // end::method_not_type_checked[]
        '''
        shouldFailWithMessages '''
            // tag::method_type_checked[]
            @groovy.transform.TypeChecked
            class MyService {
                void doSomething() {
                    printLine 'Do something'            // <1>
                }
            }
            // end::method_type_checked[]
        ''','Cannot find matching method MyService#printLine(java.lang.String)'
    }

    @Test
    void testDuckTypingShouldFailWithTypeChecked() {
        shouldFailWithMessages '''
            // tag::ducktyping_failure[]
            class Duck {
                void quack() {              // <1>
                    println 'Quack!'
                }
            }
            class QuackingBird {
                void quack() {              // <2>
                    println 'Quack!'
                }
            }
            @groovy.transform.TypeChecked
            void accept(quacker) {
                quacker.quack()             // <3>
            }
            accept(new Duck())              // <4>
            // end::ducktyping_failure[]
        ''', 'Cannot find matching method java.lang.Object#quack()'
    }

    @Test
    void testTypeInference() {
        assertScript '''
        // tag::simple_var_type_inference[]
        def message = 'Welcome to Groovy!'              // <1>
        println message.toUpperCase()                   // <2>
        // end::simple_var_type_inference[]
        '''
        shouldFailWithMessages '''
        def message = 'Welcome to Groovy!'
        // tag::simple_var_type_inference_fail[]
        println message.upper() // compile time error   <3>
        // end::simple_var_type_inference_fail[]
        ''', 'Cannot find matching method java.lang.String#upper()'
    }

    @Test
    void testCollectionLiteralInference() {
        assertScript '''
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
            def type = node.getNodeMetaData(INFERRED_TYPE)
            assert type == make(ArrayList)
        })
        // tag::empty_list_literal_inference[]
        def list = []
        // end::empty_list_literal_inference[]
        '''

        assertScript '''
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
            def type = node.getNodeMetaData(INFERRED_TYPE)
            assert type == make(ArrayList)
            assert type.genericsTypes[0].type == STRING_TYPE
        })
        // tag::list_literal_inference_simple[]
        def list = ['foo','bar']
        // end::list_literal_inference_simple[]
        '''

        assertScript '''
        def foo = 1
        def bar = 2
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
            def type = node.getNodeMetaData(INFERRED_TYPE)
            assert type == make(ArrayList)
            assert type.genericsTypes[0].type == GSTRING_TYPE
        })
        // tag::list_literal_inference_gstring[]
        def list = ["${foo}","${bar}"]
        // end::list_literal_inference_gstring[]
        '''
        assertScript '''
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
             def type = node.getNodeMetaData(INFERRED_TYPE)
             assert type == make(LinkedHashMap)
        })
        // tag::empty_map_literal_inference[]
        def map = [:]
        // end::empty_map_literal_inference[]
        '''

        assertScript '''
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
             def type = node.getNodeMetaData(INFERRED_TYPE)
             assert type == make(LinkedHashMap)
             assert type.genericsTypes[0].type == STRING_TYPE
             assert type.genericsTypes[1].type == STRING_TYPE
        })
        // tag::map_literal_inference_simple[]
        def map1 = [someKey: 'someValue']
        def map2 = ['someKey': 'someValue']
        // end::map_literal_inference_simple[]
        '''

        assertScript '''
        def someKey = 123
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
             def inft = node.getNodeMetaData(INFERRED_TYPE)
             assert inft == make(LinkedHashMap)
             assert inft.genericsTypes[0].type == GSTRING_TYPE
             assert inft.genericsTypes[1].type == STRING_TYPE
        })
        // tag::map_literal_inference_gstring[]
        def map = ["${someKey}": 'someValue']
        // end::map_literal_inference_gstring[]
        '''

        assertScript '''
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
            def type = node.getNodeMetaData(INFERRED_TYPE)
            assert type == make(IntRange)
        })
        // tag::intRange_literal_inference[]
        def intRange = (0..10)
        // end::intRange_literal_inference[]
        '''

        assertScript '''
        @ASTTest(phase=INSTRUCTION_SELECTION,value={
            def type = node.getNodeMetaData(INFERRED_TYPE)
            assert type == RANGE_TYPE
            assert type.genericsTypes[0].type == STRING_TYPE
        })
        // tag::charRange_literal_inference[]
        def charRange = ('a'..'z')
        // end::charRange_literal_inference[]
        '''
    }

    @Test
    void testTypeInferenceFieldVsLocalVariable() {
        shouldFailWithMessages '''
            // tag::typeinference_field_vs_local_variable[]
            class SomeClass {
                def someUntypedField                                                                // <1>
                String someTypedField                                                               // <2>

                void someMethod() {
                    someUntypedField = '123'                                                        // <3>
                    someUntypedField = someUntypedField.toUpperCase()  // compile-time error        // <4>
                }

                void someSafeMethod() {
                    someTypedField = '123'                                                          // <5>
                    someTypedField = someTypedField.toUpperCase()                                   // <6>
                }

                void someMethodUsingLocalVariable() {
                    def localVariable = '123'                                                       // <7>
                    someUntypedField = localVariable.toUpperCase()                                  // <8>
                }
            }
            // end::typeinference_field_vs_local_variable[]
            SomeClass
        ''', 'Cannot find matching method java.lang.Object#toUpperCase()'
    }

    @Test
    void testTypeInferenceFinalField() {
        assertScript '''
            // tag::typeinference_final_field[]
            class SomeClass {
                final someUntypedField = '123'                                                      // <1>

                String someMethod() {
                    someUntypedField.toUpperCase()                                                  // <2>
                }

                String someClosure() {
                    def closure = { -> someUntypedField.toString() }                                // <3>
                    closure()
                }
            }
            // end::typeinference_final_field[]
            assert new SomeClass().someMethod() == '123'
            assert new SomeClass().someClosure() == '123'
        '''
    }

    @Test
    void testLeastUpperBound() {
        assertScript '''import org.codehaus.groovy.ast.ClassHelper

            import static org.codehaus.groovy.ast.tools.WideningCategories.lowestUpperBound

            Class leastUpperBound(Class a, Class b) {
                lowestUpperBound(ClassHelper.make(a), ClassHelper.make(b)).typeClass
            }

            // tag::least_upper_bound_simple[]
            class Top {}
            class Bottom1 extends Top {}
            class Bottom2 extends Top {}

            assert leastUpperBound(String, String) == String                    // <1>
            assert leastUpperBound(ArrayList, LinkedList) == AbstractList       // <2>
            assert leastUpperBound(ArrayList, List) == List                     // <3>
            assert leastUpperBound(List, List) == List                          // <4>
            assert leastUpperBound(Bottom1, Bottom2) == Top                     // <5>
            assert leastUpperBound(List, Serializable) == Object                // <6>
            // end::least_upper_bound_simple[]
        '''

        assertScript '''import org.codehaus.groovy.ast.ClassHelper
import org.codehaus.groovy.ast.ClassNode

import static org.codehaus.groovy.ast.tools.WideningCategories.lowestUpperBound as leastUpperBound

            // tag::least_upper_bound_complex[]
            interface Foo {}
            class Top {}
            class Bottom extends Top implements Serializable, Foo {}
            class SerializableFooImpl implements Serializable, Foo {}
            // end::least_upper_bound_complex[]

            def lub = leastUpperBound(ClassHelper.make(Bottom), ClassHelper.make(SerializableFooImpl))
            assert lub instanceof ClassNode
            assert lub.superClass == ClassHelper.OBJECT_TYPE
            assert lub.interfaces.size() == 3 // because of Serializable, Foo and GroovyObject
            assert (lub.interfaces as Set).containsAll([ClassHelper.make(Serializable), ClassHelper.make(Foo)])
        '''
    }

    @Test
    void testLUBInferenceInCombinationWithMethodCall() {
        shouldFailWithMessages '''
            // tag::least_upper_bound_collection_inference[]
            interface Greeter { void greet() }                  // <1>
            interface Salute { void salute() }                  // <2>

            class A implements Greeter, Salute {                // <3>
                void greet() { println "Hello, I'm A!" }
                void salute() { println "Bye from A!" }
            }
            class B implements Greeter, Salute {                // <4>
                void greet() { println "Hello, I'm B!" }
                void salute() { println "Bye from B!" }
                void exit() { println 'No way!' }               // <5>
            }
            def list = [new A(), new B()]                       // <6>
            list.each {
                it.greet()                                      // <7>
                it.salute()                                     // <8>
                it.exit()                                       // <9>
            }
            // end::least_upper_bound_collection_inference[]
        ''',
        'Cannot find matching method (Greeter & Salute','#exit()'
    }

    @Test
    void testInstanceOfInference() {
        assertScript '''
            // tag::instanceof_inference[]
            class Greeter {
                String greeting() { 'Hello' }
            }

            void doSomething(def o) {
                if (o instanceof Greeter) {     // <1>
                    println o.greeting()        // <2>
                }
            }

            doSomething(new Greeter())
            // end::instanceof_inference[]
            /*
            // tag::instanceof_java_equiv[]
            if (o instanceof Greeter) {
                System.out.println(((Greeter)o).greeting());
            }
            // end::instanceof_java_equiv[]
            */
        '''
    }

    @Test
    void testSwitchInstanceOfInference() {
        new GroovyShell().evaluate '''
            // tag::switch_instanceof_inference[]
            class Greeter {
                String greeting() { 'Hello' }
            }

            @groovy.transform.TypeChecked
            String describe(Object o) {
                switch (o) {
                    case Greeter:
                        return o.greeting()                 // <1>
                    case ArrayDeque:
                    case Stack:
                        return "top: ${o.peek()}"           // <2>
                    default:
                        return o.toString()
                }
            }

            assert describe(new Greeter()) == 'Hello'
            assert describe(new Stack().tap { push 3 }) == 'top: 3'
            assert describe(42) == '42'
            // end::switch_instanceof_inference[]
        '''
    }

    @Test
    void testFlowTyping() {
        new GroovyShell().evaluate '''
            // tag::flowtyping_basics[]
            @groovy.transform.TypeChecked
            void flowTyping() {
                def o = 'foo'                       // <1>
                o = o.toUpperCase()                 // <2>
                o = 9d                              // <3>
                o = Math.sqrt(o)                    // <4>
            }
            // end::flowtyping_basics[]
            flowTyping()
        '''
        shouldFailWithMessages '''
            def o
            // tag::flowtyping_basics_fail[]
            o = 9d
            o = o.toUpperCase()
            // end::flowtyping_basics_fail[]

        ''', 'toUpperCase'
    }

    @Test
    void testFlowTypingTypeConstraints() {
        shouldFailWithMessages '''
            // tag::flowtyping_typeconstraints[]
            @groovy.transform.TypeChecked
            void flowTypingWithExplicitType() {
                List list = ['a','b','c']           // <1>
                list = list*.toUpperCase()          // <2>
                list = 'foo'                        // <3>
            }
            // end::flowtyping_typeconstraints[]
            flowTypingWithExplicitType()
        ''',
        'Cannot assign value of type java.lang.String to variable of type java.util.List'
    }

    @Test
    void testFlowTypingTypeConstraints2() {
        shouldFailWithMessages '''
            // tag::flowtyping_typeconstraints_failure[]
            @groovy.transform.TypeChecked
            void flowTypingTypeConstraints1() {
                def list = ['a','b','c']            // <1>
                list.add(1)                         // <2>
            }
            @groovy.transform.TypeChecked
            void flowTypingTypeConstraints2() {
                List<?> list = []                   // <3>
                list.addAll(['a','b','c'])          // <4>
                list.add(1)                         // <5>
            }
            // end::flowtyping_typeconstraints_failure[]
        ''',
        'Cannot call java.util.ArrayList#add(java.lang.String) with arguments [int]',
        'Cannot call java.util.ArrayList#addAll(java.util.Collection<? extends capture-of ?>) with arguments [java.util.ArrayList<java.lang.String>]',
        'Cannot call java.util.ArrayList#add(capture-of ?) with arguments [int]'

        assertScript '''
            // tag::flowtyping_typeconstraints_fixed[]
            @groovy.transform.TypeChecked
            void flowTypingTypeConstraints3() {
                List<Serializable> list = []        // <1>
                list.addAll(['a','b','c'])          // <2>
                list.add(1)                         // <3>
            }
            // end::flowtyping_typeconstraints_fixed[]
            flowTypingTypeConstraints3()
        '''
    }

    @Test
    void testFlowTypingMethodSelectionGroovy() {
        new GroovyShell().evaluate '''
            // tag::groovy_method_selection[]
            int compute(String string) { string.length() }
            String compute(Object o) { "Nope" }
            Object o = 'string'
            def result = compute(o)
            println result
            // end::groovy_method_selection[]
            assert result == 6
        '''
    }

    @Test
    void testIfElse() {
        shouldFailWithMessages '''
            // tag::flow_lub_ifelse_header[]
            class Top {
               void methodFromTop() {}
            }
            class Bottom extends Top {
               void methodFromBottom() {}
            }
            // end::flow_lub_ifelse_header[]
            [true, false].each { someCondition ->
                // tag::flow_lub_ifelse_test[]
                def o
                if (someCondition) {
                    o = new Top()                               // <1>
                } else {
                    o = new Bottom()                            // <2>
                }
                o.methodFromTop()                               // <3>
                o.methodFromBottom()  // compilation error      // <4>
                // end::flow_lub_ifelse_test[]
            }
        ''','Cannot find matching method Top#methodFromBottom()'
    }

    @Test
    void testClosureSharedVariable(){
        assertScript '''
            // tag::closure_shared_variable_definition[]
            def text = 'Hello, world!'                          // <1>
            def closure = {
                println text                                    // <2>
            }
            // end::closure_shared_variable_definition[]
        '''

        assertScript '''
            void doSomething(Closure cl) { cl('hello') }
            // tag::closure_shared_variable_ex1[]
            String result
            doSomething { String it ->
                result = "Result: $it"
            }
            result = result?.toUpperCase()
            // end::closure_shared_variable_ex1[]
        '''

        shouldFailWithMessages '''
            // tag::closure_shared_variable_ex2[]
            class Top {
               void methodFromTop() {}
            }
            class Bottom extends Top {
               void methodFromBottom() {}
            }
            def o = new Top()                               // <1>
            Thread.start {
                o = new Bottom()                            // <2>
            }
            o.methodFromTop()                               // <3>
            o.methodFromBottom()  // compilation error      // <4>
            // end::closure_shared_variable_ex2[]
            ''','Cannot find matching method Top#methodFromBottom()'
    }

    @Test
    void testClosureReturnTypeInference() {
        assertScript '''
            // tag::closure_return_type_inf[]
            @groovy.transform.TypeChecked
            int testClosureReturnTypeInference(String arg) {
                def cl = { "Arg: $arg" }                                // <1>
                def val = cl()                                          // <2>

                val.length()                                            // <3>
            }
            // end::closure_return_type_inf[]
            assert testClosureReturnTypeInference('foo') == 8
        '''
    }

    @Test
    void testShouldNotRelyOnMethodReturnTypeInference() {
        shouldFailWithMessages '''import groovy.transform.TypeChecked
            // tag::method_return_type_matters[]
            @TypeChecked
            class A {
                def compute() { 'some string' }             // <1>
                def computeFully() {
                    compute().toUpperCase()                 // <2>
                }
            }
            @TypeChecked
            class B extends A {
                def compute() { 123 }                       // <3>
            }
            // end::method_return_type_matters[]
        ''', 'Cannot find matching method java.lang.Object#toUpperCase()'
    }

    @Test
    void testMethodReturnTypeInferenceWithSoleImplementation() {
        assertScript '''
            // tag::method_return_type_sole_implementation[]
            @groovy.transform.TypeChecked
            class A {
                final def compute() { 'some string' }       // <1>
                def computeFully() {
                    compute().toUpperCase()                 // <2>
                }
            }
            @groovy.transform.CompileStatic
            class C {
                private def name() { 'some name' }          // <3>
                static def twice(int i) { i * 2 }           // <4>
                def describe() {
                    name().toUpperCase() + twice(21).intValue()
                }
            }
            // end::method_return_type_sole_implementation[]
            assert new A().computeFully() == 'SOME STRING'
            assert new C().describe() == 'SOME NAME42'
        '''
    }

    @Test
    void testClosureParameterTypeInference() {
        shouldFailWithMessages '''
        // tag::cl_pt_failure[]
        class Person {
            String name
            int age
        }

        void inviteIf(Person p, Closure<Boolean> predicate) {           // <1>
            if (predicate.call(p)) {
                // send invite
                // ...
            }
        }

        @groovy.transform.TypeChecked
        void failCompilation() {
            Person p = new Person(name: 'Gerard', age: 55)
            inviteIf(p) {                                               // <2>
                it.age >= 18 // No such property: age                   // <3>
            }
        }
        // end::cl_pt_failure[]
        ''', 'No such property: age for class: java.lang.Object'

        assertScript '''
        class Person {
            String name
            int age
        }

        void inviteIf(Person p, Closure<Boolean> predicate) {
            if (predicate.call(p)) {
                // send invite
                // ...
            }
        }

        @groovy.transform.TypeChecked
        void passesCompilation() {
            Person p = new Person(name: 'Gerard', age: 55)

            // tag::cl_pt_workaround[]
            inviteIf(p) { Person it ->                                  // <1>
                it.age >= 18
            }
            // end::cl_pt_workaround[]
        }
        '''

        assertScript '''
        class Person {
            String name
            int age
        }

        // tag::cl_pt_workaround_sam[]
        interface Predicate<On> { boolean apply(On e) }                 // <1>

        void inviteIf(Person p, Predicate<Person> predicate) {          // <2>
            if (predicate.apply(p)) {
                // send invite
                // ...
            }
        }

        @groovy.transform.TypeChecked
        void passesCompilation() {
            Person p = new Person(name: 'Gerard', age: 55)

            inviteIf(p) {                                               // <3>
                it.age >= 18                                            // <4>
            }
        }
        // end::cl_pt_workaround_sam[]
        '''

        assertScript '''
// tag::cl_pt_workaround_closureparams_imports[]
import groovy.transform.stc.ClosureParams
import groovy.transform.stc.FirstParam
// end::cl_pt_workaround_closureparams_imports[]

        class Person {
            String name
            int age
        }

        // tag::cl_pt_workaround_closureparams_method[]
        void inviteIf(Person p, @ClosureParams(FirstParam) Closure<Boolean> predicate) {        // <1>
            if (predicate.call(p)) {
                // send invite
                // ...
            }
        }
        // end::cl_pt_workaround_closureparams_method[]

        @groovy.transform.TypeChecked
        void passesCompilation() {
            Person p = new Person(name: 'Gerard', age: 55)

            // tag::cl_pt_workaround_closureparams_call[]
            inviteIf(p) {                                                                       // <2>
                it.age >= 18
            }
            // end::cl_pt_workaround_closureparams_call[]
        }
        '''
    }

    @Test
    void testSkip() {
        def shell = new GroovyShell()
        shell.evaluate '''
            class SentenceBuilder {
                StringBuilder sb = new StringBuilder()
                def methodMissing(String name, args) {
                    if (sb) sb.append(' ')
                    sb.append(name)
                    this
                }

                def propertyMissing(String name) {
                    if (sb) sb.append(' ')
                    sb.append(name)
                    this
                }
                String toString() { sb }
            }

            // tag::stc_skip[]
            import groovy.transform.TypeChecked
            import groovy.transform.TypeCheckingMode

            @TypeChecked                                        // <1>
            class GreetingService {
                String greeting() {                             // <2>
                    doGreet()
                }

                @TypeChecked(TypeCheckingMode.SKIP)             // <3>
                private String doGreet() {
                    def b = new SentenceBuilder()
                    b.Hello.my.name.is.John                     // <4>
                    b
                }
            }
            def s = new GreetingService()
            assert s.greeting() == 'Hello my name is John'
            // end::stc_skip[]
            '''
    }

    @Test
    void testGenericTypeArguments() {
        shouldFailWithMessages '''
            // tag::stc_generics_invariant[]
            List<Number> widen(List<Integer> ints) {
                ints                                    // fails
            }
            // end::stc_generics_invariant[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<java.lang.Integer> to: java.util.List<java.lang.Number>'

        assertScript '''
            // tag::stc_generics_wildcards[]
            List<? extends Number> producer(List<Integer> ints) { ints }        // <1>
            List<? super Integer> consumer(List<Number> numbers) { numbers }    // <2>
            List<?> anything(List<String> strings) { strings }                  // <3>
            List<? extends Number> narrower(List<? extends Integer> ints) { ints } // <4>
            // end::stc_generics_wildcards[]
            assert producer([1]) == [1]
            assert consumer([1]) == [1]
            assert anything(['a']) == ['a']
            assert narrower([1]) == [1]
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_wildcard_range_fail[]
            List<? extends Integer> narrow(List<? extends Number> numbers) {
                numbers                                 // fails
            }
            // end::stc_generics_wildcard_range_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<? extends java.lang.Number> to: java.util.List<? extends java.lang.Integer>'

        shouldFailWithMessages '''
            // tag::stc_generics_wildcard_unbounded_fail[]
            List<? extends Number> assume(List<?> values) {
                values                                  // fails
            }
            // end::stc_generics_wildcard_unbounded_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<?> to: java.util.List<? extends java.lang.Number>'

        shouldFailWithMessages '''
            // tag::stc_generics_wildcard_exact_fail[]
            List<Number> exact(List<? extends Number> numbers) {
                numbers                                 // fails
            }
            // end::stc_generics_wildcard_exact_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<? extends java.lang.Number> to: java.util.List<java.lang.Number>'
    }

    @Test
    void testWildcardReadAndWrite() {
        assertScript '''
            // tag::stc_generics_read_write[]
            Number first(List<? extends Number> numbers) {
                numbers.get(0)                          // <1>
            }
            void fill(List<? super Integer> sink) {
                sink.add(42)                            // <2>
            }
            // end::stc_generics_read_write[]
            assert first([1.5]) == 1.5
            def sink = []
            fill(sink)
            assert sink == [42]
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_write_extends_fail[]
            void fill(List<? extends Number> numbers) {
                numbers.add(42)                         // fails
            }
            // end::stc_generics_write_extends_fail[]
        ''', 'Cannot call java.util.List#add(capture-of ? extends java.lang.Number) with arguments [int]'

        shouldFailWithMessages '''
            // tag::stc_generics_write_super_fail[]
            void fill(List<? super Integer> sink) {
                sink.add('forty-two')                   // fails
            }
            // end::stc_generics_write_super_fail[]
        ''', 'Cannot call java.util.List#add(capture-of ? super java.lang.Integer) with arguments [java.lang.String]'
    }

    @Test
    void testRawTypes() {
        assertScript '''
            // tag::stc_generics_raw[]
            List<String> assume(List raw) { raw }       // <1>
            List forget(List<String> strings) { strings } // <2>
            int count(List<Number> numbers) { numbers.size() }
            int countRaw(List raw) { count(raw) }       // <3>
            // end::stc_generics_raw[]
            assert assume(['a']) == ['a']
            assert forget(['a']) == ['a']
            assert countRaw([1, 2]) == 2
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_raw_element_fail[]
            Integer first(List raw) {
                raw.get(0)                              // fails
            }
            // end::stc_generics_raw_element_fail[]
        ''', 'Cannot return value of type java.lang.Object for method returning java.lang.Integer'

        shouldFailWithMessages '''
            // tag::stc_generics_raw_bound_fail[]
            List<? extends Map<String, Object>> rows(List<? extends Map> raw) {
                raw                                     // fails
            }
            // end::stc_generics_raw_bound_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<? extends java.util.Map> to: java.util.List<? extends java.util.Map<java.lang.String, java.lang.Object>>'
    }

    @Test
    void testGenericTypeArgumentsFromTheTarget() {
        assertScript '''
            // tag::stc_generics_literal[]
            List<Number> numbers = [1, 2.5]             // <1>
            Map<String, Number> totals = [a: 1]
            List<Number> more = new ArrayList<>()       // <2>
            more.add(3)
            // end::stc_generics_literal[]
            assert numbers.size() == 2
            assert totals.a == 1
            assert more == [3]
        '''
    }

    @Test
    void testDiamondTypeArgumentsFromTheArguments() {
        assertScript '''
            // tag::stc_generics_diamond_arguments[]
            class Holder<T extends Number> {
                T value
                Holder(List<T> list) { value = list.get(0) }
            }
            Number first(List<? extends Integer> list) {
                new Holder<>(list).value                // <1>
            }
            // end::stc_generics_diamond_arguments[]
            assert first([4]) == 4
        '''

        shouldFailWithMessages '''
            class Holder<T extends Number> {
                T value
                Holder(List<T> list) { value = list.get(0) }
            }
            // tag::stc_generics_diamond_arguments_fail[]
            def first(List<String> list) {
                new Holder<>(list).value                // fails
            }
            // end::stc_generics_diamond_arguments_fail[]
        ''', 'Cannot call Holder#<init>(java.util.List<java.lang.Number>) with arguments [java.util.List<java.lang.String>]'

        shouldFailWithMessages '''
            class Holder<T extends Number> {
                List<T> items
                Holder(List<T> items) { this.items = items }
            }
            // tag::stc_generics_diamond_target_fail[]
            Holder<Number> wrap(List<Integer> integers) {
                new Holder<>(integers)                  // fails
            }
            // end::stc_generics_diamond_target_fail[]
        ''', 'Cannot call Holder#<init>(java.util.List<java.lang.Number>) with arguments [java.util.List<java.lang.Integer>]'
    }

    @Test
    void testGenericMethodCall() {
        assertScript '''
            // tag::stc_generics_method[]
            <T extends Number> T first(List<T> list) { list.get(0) }

            Integer firstOf(List<Integer> ints) {
                first(ints)                             // <1>
            }
            // end::stc_generics_method[]
            assert firstOf([4, 5]) == 4
        '''

        shouldFailWithMessages '''
            <T extends Number> T first(List<T> list) { list.get(0) }

            // tag::stc_generics_method_fail[]
            def firstOf(List<String> strings) {
                first(strings)                          // fails
            }
            // end::stc_generics_method_fail[]
        ''', '#first(java.util.List<T>) with arguments [java.util.List<java.lang.String>]'

        shouldFailWithMessages '''
            // tag::stc_generics_method_explicit_and_inferred_fail[]
            <T> void add(List<T> list, T value) { list.add(value) }

            void bad(List<StringBuilder> builders) {
                add(builders, 'hello')                  // fails: inferred T is CharSequence
                this.<CharSequence>add(builders, 'hi')  // fails: List<StringBuilder> is not List<CharSequence>
            }
            // end::stc_generics_method_explicit_and_inferred_fail[]
        ''',
            '#add(java.util.List<T>, T) with arguments [java.util.List<java.lang.StringBuilder>, java.lang.String]',
            '#add(java.util.List<T>, T) with arguments [java.util.List<java.lang.StringBuilder>, java.lang.String]'
    }

    @Test
    void testGenericMethodCallWithWildcardArgument() {
        assertScript '''
            // tag::stc_generics_method_wildcard[]
            <T extends Number> T first(List<T> list) { list.get(0) }

            Number firstOf(List<? extends Integer> ints) {
                first(ints)                             // <1>
            }
            // end::stc_generics_method_wildcard[]
            assert firstOf([4, 5]) == 4
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_method_wildcard_fail[]
            <T extends Integer> T narrow(List<T> list) { list.get(0) }

            def narrowOf(List<? extends Number> numbers) {
                narrow(numbers)                         // fails
            }
            // end::stc_generics_method_wildcard_fail[]
        ''', '#narrow(java.util.List<T>) with arguments [java.util.List<? extends java.lang.Number>]'

        assertScript '''
            // tag::stc_generics_wildcard_pecs[]
            void copyInts(List<? extends Integer> producer, List<? super Integer> consumer) {
                Collections.copy(consumer, producer)
                consumer.add(producer.get(0))
            }
            // end::stc_generics_wildcard_pecs[]
            List<Number> target = [0, 0]
            copyInts([1, 2], target)
            assert target == [1, 2, 1]
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_wildcard_pecs_fail[]
            class Box<T> { T value }
            <T> void same(List<T> a, List<T> b) { a.add(b.get(0)) }

            void bad(List<? extends Number> producer, List<?> unknown,
                     Box<? extends Number> box, List<? super Integer> a, List<? super Integer> b) {
                Collections.copy(producer, [1])         // fails: producer is not a consumer
                unknown << 1                            // fails: cannot write to List<?>
                box.value = 1                           // fails: cannot write to Box<? extends Number>
                same(a, b)                              // fails: distinct wildcard captures
            }
            // end::stc_generics_wildcard_pecs_fail[]
        ''',
            'Collections#copy',
            'leftShift',
            'Cannot assign value of type int to variable of type capture-of ? extends java.lang.Number',
            '#same(java.util.List<T>, java.util.List<T>)'
    }

    @Test
    void testGenericMethodCallWithTarget() {
        assertScript '''
            // tag::stc_generics_method_target[]
            List<Number> numbers() {
                Collections.singletonList(1)            // <1>
            }
            // end::stc_generics_method_target[]
            assert numbers() == [1]
        '''

        assertScript '''
            // tag::stc_generics_method_target_argument[]
            int count(List<Number> numbers) {
                numbers.size()
            }
            assert count(Collections.singletonList(1)) == 1   // <1>
            // end::stc_generics_method_target_argument[]
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_method_target_fail[]
            List<Number> numbers() {
                Collections.singletonList('one')        // fails
            }
            // end::stc_generics_method_target_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.Number>'

        assertScript '''
            // tag::stc_generics_spread_target[]
            List<CharSequence> names(List<File> files) {
                files*.name                             // <1>
            }
            // end::stc_generics_spread_target[]
            assert names([new File('a.txt')]) == ['a.txt']
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_spread_target_fail[]
            List<CharSequence> names(List<File> files) {
                List<String> names = files*.name
                names                                   // fails
            }
            // end::stc_generics_spread_target_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.List<java.lang.String> to: java.util.List<java.lang.CharSequence>'

        shouldFailWithMessages '''
            // tag::stc_generics_def_argument_fail[]
            int count(List<CharSequence> names) {
                names.size()
            }
            def names = [new File('a.txt')]*.name
            count(names)                                // fails
            // end::stc_generics_def_argument_fail[]
        ''', 'Declare variable names as java.util.List<java.lang.CharSequence> to pass it'

        assertScript '''
            // tag::stc_generics_def_argument[]
            int count(List<CharSequence> names) {
                names.size()
            }
            List<CharSequence> names = [new File('a.txt')]*.name
            assert count(names) == 1
            // end::stc_generics_def_argument[]
        '''
    }

    @Test
    void testFunctionalArgumentOfGenericCallWithTarget() {
        assertScript '''
            import java.util.function.Function
            import java.util.function.Predicate

            // tag::stc_generics_functional_target[]
            <T, R> Function<T, R> orNull(Function<T, R> function) {
                (T value) -> value == null ? null : function.apply(value)
            }
            Predicate<String> notEmpty = Predicate.not(String::isEmpty)             // <1>
            Function<Optional<String>, String> value = orNull(Optional::get)        // <2>
            // end::stc_generics_functional_target[]
            assert notEmpty.test('a') && !notEmpty.test('')
            assert value.apply(Optional.of('a')) == 'a' && value.apply(null) == null
        '''

        shouldFailWithMessages '''
            import java.util.function.Predicate

            // tag::stc_generics_functional_target_fail[]
            Predicate<Object> notEmpty = Predicate.not(String::isEmpty)             // fails
            // end::stc_generics_functional_target_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.util.function.Predicate<java.lang.String> to: java.util.function.Predicate<java.lang.Object>'
    }

    @Test
    void testCheckedExceptionsAreNotChecked() {
        assertScript '''
            // tag::stc_checked_exceptions[]
            String firstLine(File file) {
                file.withReader { it.readLine() }       // <1>
            }
            void fail() {
                throw new IOException('not declared')   // <2>
            }
            // end::stc_checked_exceptions[]
            try {
                fail()
                assert false
            } catch (IOException e) {
                assert e.message == 'not declared'
            }
        '''
    }

    @Test
    void testClassTypeArgument() {
        assertScript '''
            // tag::stc_generics_class[]
            Class<? extends Number> numberType(Class<Integer> type) { type }    // <1>
            // end::stc_generics_class[]
            assert numberType(Integer) == Integer
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_class_fail[]
            Class<Number> exactType(Class<Integer> type) {
                type                                    // fails
            }
            // end::stc_generics_class_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.lang.Class<java.lang.Integer> to: java.lang.Class<java.lang.Number>'
    }

    @Test
    void testClassTypeArgumentAndConversion() {
        assertScript '''
            import org.codehaus.groovy.runtime.typehandling.GroovyCastException
            import static groovy.test.GroovyAssert.shouldFail

            // tag::stc_generics_class_conversion[]
            class Plugin {
                Class<? extends CharSequence> textType = 'java.lang.String'     // <1>
            }

            Class<? extends Number> numberType(Object value) {
                Class<? extends Number> type = value                            // <2>
                type
            }
            // end::stc_generics_class_conversion[]

            assert new Plugin().textType == String
            assert numberType('java.lang.Integer') == Integer
            assert numberType(String) == String // a Class is kept as it is
            def listOfString = new ArrayList<String>() {}.getClass().genericSuperclass
            shouldFail(GroovyCastException) { numberType(listOfString) }
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_class_unknown_fail[]
            Class<? extends CharSequence> textType(String name) {
                Class.forName(name)                     // fails
            }
            // end::stc_generics_class_unknown_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.CharSequence>'

        assertScript '''
            // tag::stc_generics_class_assubclass[]
            Class<? extends CharSequence> textType(String name) {
                Class.forName(name).asSubclass(CharSequence)
            }
            // end::stc_generics_class_assubclass[]
            assert textType('java.lang.String') == String
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_class_instanceof_fail[]
            Class<? extends Number> numberType(Object value) {
                if (value instanceof Class) {
                    return value                        // fails: value is Class<?>
                }
                Integer
            }
            // end::stc_generics_class_instanceof_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.Number>'
    }

    @Test
    void testClassOfValue() {
        assertScript '''
            // tag::stc_generics_getclass[]
            Class<? extends Number> numberType(Number number) { number.getClass() }     // <1>
            Class<? extends List> listType(List<String> strings) { strings.class }      // <2>
            // end::stc_generics_getclass[]
            assert numberType(1) == Integer
            assert listType(new ArrayList<String>()) == ArrayList
        '''

        assertScript '''
            // tag::stc_generics_getclass_instanceof[]
            Class<? extends CharSequence> textType(Object value) {
                if (value instanceof CharSequence) {
                    return value.getClass()             // <1>
                }
                String
            }
            // end::stc_generics_getclass_instanceof[]
            assert textType(new StringBuilder()) == StringBuilder
            assert textType(1) == String
        '''

        shouldFailWithMessages '''
            // tag::stc_generics_getclass_fail[]
            Class<Number> exactType(Number number) {
                number.getClass()                       // fails
            }
            // end::stc_generics_getclass_fail[]
        ''', 'Incompatible generic argument types. Cannot assign java.lang.Class<? extends java.lang.Number> to: java.lang.Class<java.lang.Number>'
    }
}
