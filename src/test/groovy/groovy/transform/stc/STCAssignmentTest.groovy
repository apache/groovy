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
package groovy.transform.stc

import org.junit.jupiter.api.Test

/**
 * Unit tests for static type checking : assignments.
 */
class STCAssignmentTest extends StaticTypeCheckingTestCase {

    @Test
    void testAssignmentFailure1() {
        shouldFailWithMessages '''
            int i = new Object()
        ''',
        'Cannot assign value of type java.lang.Object to variable of type int'
    }

    @Test
    void testAssignmentFailure2() {
        shouldFailWithMessages '''
            Set s = new Object()
        ''',
        'Cannot assign value of type java.lang.Object to variable of type java.util.Set'
    }

    @Test
    void testAssignmentFailure3() {
        shouldFailWithMessages '''
            Set s = new Integer(2)
        ''',
        'Cannot assign value of type java.lang.Integer to variable of type java.util.Set'
    }

    @Test
    void testAssignmentFailure4() {
        shouldFailWithMessages '''
            def o = new Object()
            int i = o
        ''',
        'Cannot assign value of type java.lang.Object to variable of type int'
    }

    @Test
    void testAssignmentFailure5() {
        shouldFailWithMessages '''
            def o = new Object()
            Set s = o
        ''',
        'Cannot assign value of type java.lang.Object to variable of type java.util.Set'
    }

    @Test
    void testAssignmentFailure6() {
        shouldFailWithMessages '''
            int i = 2
            Set s = i
        ''',
        'Cannot assign value of type int to variable of type java.util.Set'
    }

    // GROOVY-11289
    @Test
    void testAssignmentFailure7() {
        shouldFailWithMessages '''
            class C {
                void setP(java.util.regex.Matcher matcher) {}
                void setP(java.util.regex.Pattern pattern) {}
            }
            new C(p: new Object())
        ''',
        'Cannot assign value of type java.lang.Object to variable of type java.util.regex.Matcher or java.util.regex.Pattern'
    }

    @Test
    void testAssignmentToEnum() {
        assertScript '''
            enum MyEnum { a, b, c }
            MyEnum e = MyEnum.a
            e = 'a' // string to enum is implicit
            e = "${'a'}" // gstring to enum is implicit too
        '''
        shouldFailWithMessages '''
            enum MyEnum { a, b, c }
            MyEnum e = MyEnum.a
            e = 1
        ''',
        'Cannot assign value of type int to variable of type MyEnum'
    }

    @Test
    void testAssignmentToClass() {
        assertScript '''
            Class c = 'java.lang.String'
        '''
    }

    // GROOVY-12756
    @Test
    void testAssignmentToParameterizedClass() {
        assertScript '''
            import java.lang.reflect.ParameterizedType
            import java.lang.reflect.Type

            abstract class Editor<T> {
                final Class<T> targetType
                Editor() {
                    Type[] types = ((ParameterizedType) getClass().genericSuperclass).actualTypeArguments
                    targetType = types[0]
                }
            }
            class StringEditor extends Editor<String> {}
            assert new StringEditor().targetType == String

            Class<String> c = 'java.lang.String'
            assert c == String

            Class<? extends Number> go(Object o) {
                Class<? extends Number> n = o
                n
            }
            assert go(Integer) == Integer

            class C {
                Class<String> init = 'java.lang.String'
                Class<String> f
                void viaProperty(C other, String name) {
                    this.f = name
                    other.f = name
                }
            }
            def x = new C(), y = new C()
            assert x.init == String
            x.viaProperty(y, 'java.lang.String')
            assert x.f == String
            assert y.f == String

            Map<String, Class<String>> m = [:]
            m.k = 'java.lang.String'
            assert m.k == String
            m['k'] = 'java.lang.String'
            assert m.k == String
        '''

        shouldFailWithMessages '''
            void test(Class<?> type) {
                Class<? extends CharSequence> c = type
            }
        ''',
        'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.CharSequence>'

        shouldFailWithMessages '''
            class D {
                static Class<?> any = Object
                Class<? extends CharSequence> init = any
                Class<? extends CharSequence> f
                void viaProperty(D other, Class<?> type) {
                    this.f = type
                    other.f = type
                }
                void viaMap(Map<String, Class<? extends CharSequence>> m, Class<?> type) {
                    m.k = type
                }
            }
        ''',
        'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.CharSequence>',
        'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.CharSequence>',
        'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.CharSequence>',
        'Incompatible generic argument types. Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.CharSequence>'
    }

    @Test
    void testAssignmentToString() {
        assertScript '''
            String s = new Object()
        '''
    }

    @Test
    void testAssignmentToNumbers() {
        for (type in ['byte','short','int','long','float','double',
            'java.lang.Byte','java.lang.Short','java.lang.Integer',
            'java.lang.Long','java.lang.Float','java.lang.Double']) {
            boolean primitive = !type.contains('.')
            shouldFailWithMessages """
                $type x = 0
                x = (byte)1
                x = (char)2 // cannot assign
                x =(short)3 // possible loss -- GROOVY-11348
                x = 4
                x = 5L
                x = 6f
                x = 7d
                x = 8g      // cannot assign
              //x = 9.0g    // okay for float and double
                x = (Number)10
            """,
            "Cannot assign value of type ${primitive ? 'char' : 'java.lang.Character'} to variable of type $type",
            "Cannot assign value of type java.math.BigInteger to variable of type $type",
            "Cannot assign value of type java.lang.Number to variable of type $type"
        }
    }

    @Test
    void testAssignmentToBoolean() {
        assertScript '''
            boolean b = new Object()
            assert b === true
        '''
    }

    @Test
    void testAssignmentToBoolean2() {
        assertScript '''
            Boolean b = new Object()
            assert b == Boolean.TRUE
        '''
    }

    @Test
    void testAssignmentToInterface() {
        assertScript '''
            Comparable<String> x = 'x'
            CharSequence y = 'y'
        '''
        shouldFailWithMessages '''
            Collection z = 'z'
        ''',
        'Cannot assign value of type java.lang.String to variable of type java.util.Collection'
    }

    // GROOVY-10744
    @Test
    void testAssignmentToSerializable() {
        // Number implements Serializable
        assertScript '''
            Serializable x = 0
            Serializable y = 1.2
            Serializable z = Math.PI
            assert x.class.name == 'java.lang.Integer'
            assert y.class.name == 'java.math.BigDecimal'
            assert z.class.name == 'java.lang.Double'
        '''
        // Boolean implements Serializable and Comparable<Boolean>
        assertScript '''
            Serializable x = true
            Comparable<Boolean> y = false
            assert x.class.name == 'java.lang.Boolean'
            assert y.class.name == 'java.lang.Boolean'
        '''
    }

    // GROOVY-6577
    @Test
    void testAssignNullToBoolean() {
        assertScript '''
            boolean b = null
            assert b === false
        '''
    }

    // GROOVY-11371
    @Test
    void testAssignNullToPrimitive() {
        for (type in ['byte','char','double','float','int','long','short']) {
            shouldFailWithMessages """
                $type v = null
            """,
            "Cannot assign value of type java.lang.Object to variable of type $type"
        }
    }

    @Test
    void testAssignNullToCharacter() {
        assertScript '''
            Character c = null
            assert  c === null
        '''
    }

    // GROOVY-10359
    @Test
    void testAssignNumberToChar() {
        assertScript '''
            char c = 0
            assert c == Character.MIN_VALUE
        '''
        shouldFailWithMessages '''
            char c = (Integer) null
        ''',
        'Cannot assign value of type java.lang.Integer to variable of type char'
    }

    @Test
    void testAssignStringToChar() {
        assertScript '''
            char c = 'a'
            assert c === "a".charAt(0)
        '''
    }

    @Test
    void testAssignStringToCharacter() {
        assertScript '''
            Character c = 'a'
            assert c instanceof Character
            assert c == Character.valueOf("a".charAt(0))
        '''
    }

    @Test
    void testAssignStringLongerThan1CharToChar() {
        shouldFailWithMessages '''
            char c = 'aa'
        ''',
        'Cannot assign value of type java.lang.String to variable of type char'
    }

    @Test
    void testAssignStringLongerThan1CharToCharacter() {
        shouldFailWithMessages '''
            Character c = 'aa'
        ''',
        'Cannot assign value of type java.lang.String to variable of type java.lang.Character'
    }

    @Test
    void testPossibleLossOfPrecision1() {
        assertScript '''
            byte b = 127
        '''
    }

    @Test
    void testPossibleLossOfPrecision2() {
        shouldFailWithMessages '''
            byte b = 128 // will not fit in a byte
        ''',
        'Possible loss of precision from int to byte'
    }

    @Test
    void testPossibleLossOfPrecision3() {
        assertScript '''
            short s = 128
        '''
    }

    @Test
    void testPossibleLossOfPrecision4() {
        shouldFailWithMessages '''
            short s = 32768 // will not fit in a short
        ''',
        'Possible loss of precision from int to short'
    }

    @Test
    void testPossibleLossOfPrecision5() {
        assertScript '''
            int i = 32768L // mark it as a long, but it fits into an int
        '''
    }

    @Test
    void testPossibleLossOfPrecision6() {
        assertScript '''
            int i = 32768f // mark it as a float, but it fits into an int
        '''
    }

    @Test
    void testPossibleLossOfPrecision7() {
        assertScript '''
            int i = 32768d // mark it as a double, but it fits into an int
        '''
    }

    @Test
    void testPossibleLossOfPrecision8() {
        shouldFailWithMessages '''
            int i = 32768.1d
        ''',
        'Possible loss of precision from double to int'
    }

    @Test
    void testPossibleLossOfPrecision9() {
        shouldFailWithMessages '''
            int i = Long.MAX_VALUE
        ''',
        'Possible loss of precision from long to int'
    }

    @Test
    void testPossibleLossOfPrecision10() {
        assertScript '''
            byte  b = 0L
            short s = 0L
            int   i = 0L
            float f = 0L
        '''
    }

    //--------------------------------------------------------------------------

    @Test
    void testPlusEqualsOnInt() {
        assertScript '''
            int i = 0
            i += 1
        '''
    }

    @Test
    void testMinusEqualsOnInt() {
        assertScript '''
            int i = 0
            i -= 1
        '''
    }

    @Test
    void testIntPlusEqualsObject() {
        shouldFailWithMessages '''
            int i = 0
            i += new Object()
        ''',
        'Cannot find matching method java.lang.Integer#plus(java.lang.Object)'
    }

    @Test
    void testIntMinusEqualsObject() {
        shouldFailWithMessages '''
            int i = 0
            i -= new Object()
        ''',
        'Cannot find matching method java.lang.Integer#minus(java.lang.Object)'
    }

    // GROOVY-11563
    @Test
    void testNumberPlusEqualsString() {
        shouldFailWithMessages '''
        Number n = 0
        n += "no"
    ''',
        'Cannot assign value of type java.lang.String to variable of type java.lang.Number'
    }

    @Test
    void testStringPlusEqualsString() {
        assertScript '''
            String s = 'prefix'
            s += 'suffix'
        '''
    }

    @Test
    void testPlusEqualsOnProperty() {
        assertScript '''
            class C {
                int i
            }
            def c = new C(i: 5)
            def ret = c.i += 10

            assert c.i == 15
            assert ret == 15
        '''
    }

    // GROOVY-5746
    @Test
    void testPlusEqualsAndSubscript() {
        assertScript '''
            import groovy.transform.Field

            @Field int i = 0
            int getIndex() { i++ }
            def list = ['x','y','z']

            assert (list[index] += '!') == 'x!'
            assert (list[index] += '!') == 'y!'
            assert list.toString() == '[x!, y!, z]'
        '''
    }

    // GROOVY-9385
    @Test
    void testPlusEqualsOnPrivateField() {
        assertScript '''
            class C {
                private int i

                int test() {
                    { ->
                        i += 1
                    }.call()
                }
            }
            assert new C().test() == 1
        '''
    }

    // GROOVY-9385
    @Test
    void testPrefixPlusPlusOnPrivateField() {
        assertScript '''
            class C {
                private int i

                int test() {
                    { ->
                        ++i
                    }.call()
                }
            }
            assert new C().test() == 1
        '''
    }

    // GROOVY-9385
    @Test
    void testPostfixPlusPlusOnPrivateField() {
        assertScript '''
            class C {
                private int i

                int test() {
                    { ->
                        i++
                    }.call()
                }
            }
            assert new C().test() == 0
        '''
    }

    @Test
    void testTernaryOperatorAssignmentShouldFailBecauseOfIncompatibleGenericTypes() {
        shouldFailWithMessages '''
            List<Integer> foo = true ? new LinkedList<String>() : new LinkedList<Integer>()
        ''',
        'Incompatible generic argument types. Cannot assign java.util.LinkedList<? extends java.io.Serializable & java.lang.Comparable','> to: java.util.List<java.lang.Integer>'
    }

    @Test
    void testIfElseBranch() {
        shouldFailWithMessages '''
            def x
            def y = 'foo'
            if (y) {
                x = new HashSet()
            } else {
                x = '123'
            }
            x.toInteger()
        ''',
        'Cannot find matching method java.io.Serializable#toInteger()'
    }

    @Test
    void testIfElseBranchParameter() {
        shouldFailWithMessages '''
            def foo(x) {
                def y = 'foo'
                if (y) {
                    x = new HashSet()
                } else {
                    x = '123'
                }
                x.toInteger()
            }
            foo('bar')
        ''',
        'Cannot find matching method java.lang.Object#toInteger()'
    }

    @Test
    void testIfOnly() {
        shouldFailWithMessages '''
            def x = '123'
            def y = 'foo'
            if (y) {
                x = new HashSet()
            }
            x.toInteger()
        ''',
        'Cannot find matching method java.io.Serializable#toInteger()'
    }

    @Test
    void testIfOnlyParameter() {
        shouldFailWithMessages '''
            def foo(x) {
                def y = 'foo'
                if (y) {
                    x = new HashSet()
                    assert x.isEmpty()
                }
                x.toInteger()
            }
            foo('123')
        ''',
        'Cannot find matching method java.lang.Object#toInteger()'
    }

    @Test
    void testIfWithCommonInterface() {
        assertScript '''
            interface I {
                def m()
            }
            class A implements I {
                def m() { 'A' }
            }
            class B implements I {
                def m() { 'B' }
            }

            def x = new A()
            def y = true
            if (y) {
                x = new B()
            }
            assert x.m() == 'B'
        '''
    }

    // GROOVY-5502
    @Test
    void testIfElseWithCommonSuperclass() {
        for (val in ['null', 'new A()', 'new B()', 'new C()'/*TODO:, 'new Object()'*/]) {
            assertScript """
                class A {
                    def m() { 'A' }
                }
                class B extends A {
                }
                class C extends A {
                }

                def var = $val
                if (true) {
                    var = new B()
                } else {
                    var = new C()
                }
                assert var.m() == 'A' // Cannot find matching method Object#m()
            """
        }
    }

    // GROOVY-9786
    @Test
    void testIfElseIfWithCommonInterface() {
        for (it in ['I', 'def', 'var', 'Object']) {
            assertScript """
                interface I {
                    def m()
                }
                class A implements I {
                    def m() { 'A' }
                }
                class B implements I {
                    def m() { 'B' }
                }

                $it x
                def y = false
                def z = true
                if (y) {
                    x = new A()
                } else if (z) {
                    x = new B()
                }
                assert x.m() == 'B'
            """
        }
    }

    // GROOVY-11450
    @Test
    void testIfElseIfInNestedBlock() {
        shouldFailWithMessages '''
            class C {
                def m() { }
            }

            def x
            x = new C()
            if (false) {
                x = new C()
            } else {
                if (true) {
                    x = 1
                }
            }
            x.m() // x should be LUB(C,int)
        ''',
        'Cannot find matching method java.lang.Object#m()'
    }

    @Test
    void testForLoopWithAssignment() {
        shouldFailWithMessages '''
            def x = '123'
            for (int i = 0; i < -1; i += 1) {
                x = new HashSet()
            }
            x.toInteger()
        ''',
        'Cannot find matching method java.io.Serializable#toInteger()'
    }

    // GROOVY-11353
    @Test
    void testForLoopWithAssignment2() {
        assertScript '''
            def x = null // Cannot cast object 'null' to class 'int'
            for (int i = 0; i < 1; i += 1) {
                x = i
            }
            assert x == 0
        '''
    }

    // GROOVY-11870
    @Test
    void testForLoopWithAssignment3() {
        assertScript '''
            class Pogo {
                private List<Long> x
                List<Long> getList() { x }
                void setList(List<Long> list) { x = list }
            }

            void proc(List<Pogo> pogos) {
                for (pogo in pogos) {
                    pogo.list = [] // Cannot assign ArrayList<Object> to: List<Long>
                    def item = 42L
                    pogo.list.add(item)
                }
            }

            def pogo = new Pogo()
            proc([ pogo ])
            assert pogo.list[0] == 42L
        '''
    }

    @Test
    void testWhileLoopWithAssignment() {
        shouldFailWithMessages '''
            def x = '123'
            while (false) {
                x = new HashSet()
            }
            x.toInteger()
        ''',
        'Cannot find matching method java.io.Serializable#toInteger()'
    }

    // GROOVY-11474
    @Test
    void testWhileLoopWithAssignment2() {
        shouldFailWithMessages '''
            def i = 0
            def x = 1
            while (i++ < 1) {
                Integer y = x
                x = " "
            }
        ''',
        'Cannot assign value of type (java.io.Serializable & java.lang.Comparable',') to variable of type java.lang.Integer'
    }

    @Test
    void testTernaryWithNestedAssignment() {
        shouldFailWithMessages '''
            def x = '123'
            def y = (false ? (x = new HashSet()) : 42)
            x.toInteger()
        ''',
        'Cannot find matching method java.io.Serializable#toInteger()'
    }

    // GROOVY-11457
    @Test
    void testTryCatchFinallyWithAssignment() {
        assertScript '''
            def x = (Appendable) null
            if (true)  {
                x = 1
            }
            try {
                ;
            } finally {
                x = (Appendable) null
            }
            Appendable y = x
        '''
        shouldFailWithMessages '''
            def x = (Appendable) null
            if (true)  {
                x = 1
            }
            try {
                ;
            } catch (e) {
                x = (Appendable) null
            }
            Appendable y = x // Cannot cast object '1' with class 'Integer' to class 'Appendable'
        ''',
        'Cannot assign value of type java.lang.Object to variable of type java.lang.Appendable'
    }

    @Test
    void testFloatSub() {
        assertScript '''
            float x = 1.0f
            float y = 1.0f
            float z = x-y
        '''
    }

    @Test
    void testDoubleMinusInt() {
        assertScript '''
            double m() {
                double a = 10d
                int b = 1
                double c = a-b
            }
            assert m()==9d
        '''
    }

    @Test
    void testDoubleMinusFloat() {
        assertScript '''
            double m() {
                double a = 10d
                float b = 1f
                double c = a-b
            }
            assert m()==9d
        '''
    }

    @Test
    void testBigDecimalSub() {
        assertScript '''
            BigDecimal m() {
                BigDecimal a = 10
                BigDecimal b = 10
                BigDecimal c = a-b
            }
            assert m()==0
            assert m().getClass() == BigDecimal
        '''
    }

    @Test
    void testBigDecimalMinusDouble() {
        assertScript '''
            BigDecimal m() {
                BigDecimal a = 10
                double b = 10d
                BigDecimal c = a-b
            }
            assert m()==0
            assert m().getClass() == BigDecimal
        '''
    }

    @Test
    void testFloatSum() {
        assertScript '''
            float x = 1.0f
            float y = 1.0f
            float z = x+y
        '''
    }

    @Test
    void testDoublePlusInt() {
        assertScript '''
            double m() {
                double a = 10d
                int b = 1
                double c = a+b
            }
            assert m()==11d
        '''
    }

    @Test
    void testDoublePlusFloat() {
        assertScript '''
            double m() {
                double a = 10d
                float b = 1f
                double c = a+b
            }
            assert m()==11d
        '''
    }

    @Test
    void testBigDecimalSum() {
        assertScript '''
            BigDecimal m() {
                BigDecimal a = 10
                BigDecimal b = 10
                BigDecimal c = a+b
            }
            assert m()==20
            assert m().getClass() == BigDecimal
        '''
    }

    @Test
    void testBigDecimalPlusDouble() {
        assertScript '''
            BigDecimal m() {
                BigDecimal a = 10
                double b = 10d
                BigDecimal c = a+b
            }
            assert m()==20
            assert m().getClass() == BigDecimal
        '''
    }

    @Test
    void testBigIntegerAssignment() {
        assertScript '''
            BigInteger bigInt = 6666666666666666666666666666666666666
            assert bigInt.toString()=='6666666666666666666666666666666666666'
            assert bigInt.class == BigInteger
        '''
    }

    @Test
    void testBigIntegerSum() {
        assertScript '''
            BigInteger a = 6666666666666666666666666666666666666
            BigInteger b = 6666666666666666666666666666666666666
            BigInteger c = a + b
            assert c.toString()=='13333333333333333333333333333333333332'
            assert c.class == BigInteger
        '''
    }

    @Test
    void testBigIntegerSub() {
        assertScript '''
            BigInteger a = 6666666666666666666666666666666666666
            BigInteger b = 6666666666666666666666666666666666666
            BigInteger c = a - b
            assert c.toString()=='0'
            assert c.class == BigInteger
        '''
    }

    @Test
    void testBigIntegerMult() {
        assertScript '''
            BigInteger a = 6666666666666666666666666666666666666
            BigInteger b = 2
            BigInteger c = a * b
            assert c.toString()=='13333333333333333333333333333333333332'
            assert c.class == BigInteger
        '''
    }

    @Test
    void testBigIntegerMultDouble() {
       assertScript '''
            BigInteger a = 333
            double b = 2d
            BigDecimal c = a * b
            assert c == 666
            assert c.getClass() == BigDecimal
        '''

        shouldFailWithMessages '''
            BigInteger a = 333
            double b = 2d
            BigInteger c = a * b
        ''',
        'Cannot assign value of type java.math.BigDecimal to variable of type java.math.BigInteger'
    }

    @Test
    void testBigIntegerMultInteger() {
        assertScript '''
            BigInteger a = 333
            int b = 2
            BigDecimal c = a * b
            assert c == 666
            assert c.getClass() == BigDecimal
        '''
    }

    // GROOVY-6435
    @Test
    void testBigDecAndBigIntSubclass() {
        assertScript '''
            class MyDecimal extends BigDecimal {
              public MyDecimal(String s) {super(s)}
            }
            class MyInteger extends BigInteger {
              public MyInteger(String s) {super(s)}
            }

            BigDecimal d = new MyDecimal('3.0')
            BigInteger i = new MyInteger('3')
        '''
    }

    @Test
    void testPostfixOnInt() {
        assertScript '''
            int i = 0
            i++
        '''
        assertScript '''
            int i = 0
            i--
        '''
    }

    @Test
    void testPostfixOnDate() {
        assertScript '''
            Date d = new Date()
            d++
        '''
        assertScript '''
            Date d = new Date()
            d--
        '''
    }

    // GROOVY-9389
    @Test
    void testPostfixOnNumber() {
        assertScript '''
            class Pogo {
                Integer integer = 0
                Integer getInteger() { return integer }
                void setInteger(Integer i) { integer = i }
            }
            new Pogo().integer++
        '''
        shouldFailWithMessages '''
            class Pogo {
                Integer integer = 0
                Integer getInteger() { return integer }
                void setInteger(Character c) { integer = (c as int) }
            }
            new Pogo().integer++
        ''',
        'Cannot assign value of type java.lang.Integer to variable of type java.lang.Character'
    }

    // GROOVY-12625
    @Test
    void testPostfixAndPrefixOnSubscriptOfNumber() {
        assertScript '''
            List<BigDecimal> list = [1.0]
            def r = list[0]++
            assert r == 1.0 && list == [2.0]
            r = ++list[0]
            assert r == 3.0 && list == [3.0]
            r = list[0]--
            assert r == 3.0 && list == [2.0]
            r = --list[0]
            assert r == 1.0 && list == [1.0]

            BigDecimal[] array = [1.0]
            r = array[0]++
            assert r == 1.0 && array[0] == 2.0
            r = --array[0]
            assert r == 1.0 && array[0] == 1.0

            Map<String, BigDecimal> map = [x: 1.0]
            r = map['x']++
            assert r == 1.0 && map == [x: 2.0]
            r = --map['x']
            assert r == 1.0 && map == [x: 1.0]
            r = map.x++
            assert r == 1.0 && map == [x: 2.0]

            List<BigInteger> big = [1G]
            r = big[0]++
            assert r == 1G && big == [2G]

            List<List<BigDecimal>> nested = [[1.0]]
            r = ++nested[0][0]
            assert r == 2.0 && nested == [[2.0]]

            List<BigDecimal> safe = [1.0]
            r = safe?[0]++
            assert r == 1.0 && safe == [2.0]

            list[0]++
            ++list[0]
            array[0]--
            --array[0]
            assert list == [3.0] && array[0] == -1.0
        '''
    }

    // GROOVY-12625
    @Test
    void testPostfixAndPrefixOnSubscriptOfNonNumber() {
        assertScript '''
            List<String> strings = ['a']
            def r = strings[0]++
            assert r == 'a' && strings == ['b']
            r = ++strings[0]
            assert r == 'c' && strings == ['c']
            r = --strings[0]
            assert r == 'b' && strings == ['b']

            String[] array = ['a']
            r = array[0]--
            assert r == 'a' && array[0] == '`'

            List<Character> chars = ['a' as Character]
            r = chars[0]++
            assert r == 'a' && chars == ['b' as Character]

            char[] primitive = ['a' as char]
            r = ++primitive[0]
            assert r == 'b' && primitive[0] == ('b' as char)

            Map<String, String> map = [x: 'a']
            r = map['x']++
            assert r == 'a' && map == [x: 'b']
        '''
        assertScript '''
            class Counter {
                int n
                Counter next() { new Counter(n: n + 1) }
                Counter previous() { new Counter(n: n - 1) }
            }

            List<Counter> list = [new Counter()]
            Counter c = list[0]++
            assert c.n == 0 && list[0].n == 1
            c = --list[0]
            assert c.n == 0 && list[0].n == 0
            c = ++list[0]
            assert c.n == 1 && list[0].n == 1
        '''
    }

    // GROOVY-12625
    @Test
    void testPostfixAndPrefixOnSubscriptOfCustomGetAtAndPutAt() {
        assertScript '''
            class Box {
                BigDecimal value = 1.0
                String text = 'a'
                BigDecimal getAt(int i) { value }
                void putAt(int i, BigDecimal v) { value = v }
                String getAt(String key) { text }
                void putAt(String key, String v) { text = v }
            }

            def box = new Box()
            def r = box[0]++
            assert r == 1.0 && box.value == 2.0
            r = ++box[0]
            assert r == 3.0 && box.value == 3.0
            r = box['k']++
            assert r == 'a' && box.text == 'b'
            r = --box['k']
            assert r == 'a' && box.text == 'a'
        '''
    }

    // GROOVY-12625
    @Test
    void testPostfixAndPrefixOnSubscriptOfMissingMapKey() {
        assertScript '''
            Map<String, BigDecimal> map = [:].withDefault { 0.0 }
            def r = map['x']++
            assert r == 0.0 && map == [x: 1.0]
            r = --map['y']
            assert r == -1.0 && map == [x: 1.0, y: -1.0]
        '''
        assertScript '''
            Map<String, String> map = [:]
            try {
                map['x']++
                assert false
            } catch (NullPointerException expected) {
            }
        '''
    }

    // GROOVY-12625
    @Test
    void testPostfixAndPrefixOnSubscriptInClosureLambdaAndStaticMethod() {
        assertScript '''
            class C {
                List<BigDecimal> list = [1.0]
                static BigDecimal[] array = [1.0]
                BigDecimal viaClosure() {
                    def closure = { -> list[0]++ }
                    closure()
                }
                BigDecimal viaLambda() {
                    java.util.function.Supplier<BigDecimal> supplier = () -> ++list[0]
                    supplier.get()
                }
                static BigDecimal viaStatic() {
                    array[0]--
                }
            }

            def c = new C()
            assert c.viaClosure() == 1.0 && c.list == [2.0]
            assert c.viaLambda() == 3.0 && c.list == [3.0]
            assert C.viaStatic() == 1.0 && C.array[0] == 0.0
        '''
    }

    // GROOVY-12625
    @Test
    void testPostfixAndPrefixOnSubscriptOfObject() {
        shouldFailWithMessages '''
            List<Object> list = [1]
            list[0]++
        ''',
        'Cannot find matching method java.lang.Object#next()'
        shouldFailWithMessages '''
            Object[] array = [1]
            --array[0]
        ''',
        'Cannot find matching method java.lang.Object#previous()'
    }

    // an element of a raw list has no type argument; the message names its bound
    @Test
    void testPostfixAndPrefixOnSubscriptOfRawList() {
        shouldFailWithMessages '''
            def test(List list) {
                list[0]++
            }
        ''',
        'Cannot find matching method java.lang.Object#next()'
        shouldFailWithMessages '''
            def test(List list) {
                list[0].foo()
            }
        ''',
        'Cannot find matching method java.lang.Object#foo()'
        shouldFailWithMessages '''
            def <T> void test(List<T> list) {
                list[0]++
            }
        ''',
        'Cannot find matching method T#next()'
    }

    @Test
    void testPostfixOnObject() {
        shouldFailWithMessages '''
            Object o = new Object()
            o++
        ''',
        'Cannot find matching method java.lang.Object#next()'
        shouldFailWithMessages '''
            Object o = new Object()
            o--
        ''',
        'Cannot find matching method java.lang.Object#previous()'
    }

    @Test
    void testPrefixOnInt() {
        assertScript '''
            int i = 0
            ++i
        '''
        assertScript '''
            int i = 0
            --i
        '''
    }

    @Test
    void testPrefixOnDate() {
        assertScript '''
            Date d = new Date()
            ++d
        '''
        assertScript '''
            Date d = new Date()
            --d
        '''
    }

    @Test
    void testPrefixOnObject() {
        shouldFailWithMessages '''
            Object o = new Object()
            ++o
        ''',
        'Cannot find matching method java.lang.Object#next()'
        shouldFailWithMessages '''
            Object o = new Object()
            --o
        ''',
        'Cannot find matching method java.lang.Object#previous()'
    }

    // GROOVY-12622
    @Test
    void testPostfixAndPrefixOnPropertyCallGetterOnce() {
        assertScript '''
            class Counter {
                int n
                Counter next() { new Counter(n: n + 1) }
                Counter previous() { new Counter(n: n - 1) }
            }
            class Box {
                int gets
                BigDecimal d = 1
                Integer i = 1
                Long l = 1L
                String s = 'a'
                Character ch = 'a' as Character
                Counter c = new Counter()
                BigDecimal getD() { gets++; d }
                Integer getI() { gets++; i }
                Long getL() { gets++; l }
                String getS() { gets++; s }
                Character getCh() { gets++; ch }
                Counter getC() { gets++; c }
            }

            def b = new Box()
            def r = b.d++
            assert r == 1 && b.@d == 2 && b.gets == 1
            r = ++b.d
            assert r == 3 && b.@d == 3 && b.gets == 2
            r = b.d--
            assert r == 3 && b.@d == 2 && b.gets == 3
            r = --b.d
            assert r == 1 && b.@d == 1 && b.gets == 4

            b = new Box()
            r = b.i++
            assert r == 1 && b.@i == 2 && b.gets == 1
            r = ++b.i
            assert r == 3 && b.@i == 3 && b.gets == 2

            b = new Box()
            r = b.l--
            assert r == 1L && b.@l == 0L && b.gets == 1
            r = --b.l
            assert r == -1L && b.@l == -1L && b.gets == 2

            b = new Box()
            r = b.s++
            assert r == 'a' && b.@s == 'b' && b.gets == 1
            r = ++b.s
            assert r == 'c' && b.@s == 'c' && b.gets == 2

            b = new Box()
            r = b.ch++
            assert r == 'a' && b.@ch == 'b' && b.gets == 1

            b = new Box()
            Counter c = b.c++
            assert c.n == 0 && b.@c.n == 1 && b.gets == 1
            c = --b.c
            assert c.n == 0 && b.@c.n == 0 && b.gets == 2

            b = new Box()
            b.d++
            ++b.d
            assert b.@d == 3 && b.gets == 2
        '''
    }

    // GROOVY-12622
    @Test
    void testPostfixAndPrefixOnPropertyCallGetterOnce2() {
        assertScript '''
            class Box {
                static int gets
                static BigDecimal d = 1
                static BigDecimal getD() { gets++; d }

                int count
                BigDecimal e = 1
                BigDecimal getE() { count++; e }

                def inClosure() {
                    def r = { -> e++ }()
                    assert r == 1 && this.@e == 2 && count == 1
                }
                def inLambda() {
                    java.util.function.Supplier<BigDecimal> s = () -> ++e
                    def r = s.get()
                    assert r == 3 && this.@e == 3 && count == 2
                }
            }

            def r = Box.d++
            assert r == 1 && Box.@d == 2 && Box.gets == 1
            r = ++Box.d
            assert r == 3 && Box.@d == 3 && Box.gets == 2

            def b = new Box()
            b.inClosure()
            b.inLambda()

            r = b?.e++
            assert r == 3 && b.@e == 4 && b.count == 3
        '''
    }

    // GROOVY-12622
    @Test
    void testPostfixAndPrefixOnSubscriptCallGetAtOnce() {
        assertScript '''
            class C {
                int gets
                List<Integer> list = [1]
                Integer getAt(int i) { gets++; list[i] }
                void putAt(int i, Integer v) { list[i] = v }
            }

            def c = new C()
            def r = c[0]++
            assert r == 1 && c.list == [2] && c.gets == 1
            r = ++c[0]
            assert r == 3 && c.list == [3] && c.gets == 2
            r = c[0]--
            assert r == 3 && c.list == [2] && c.gets == 3
            r = --c[0]
            assert r == 1 && c.list == [1] && c.gets == 4
        '''
    }

    // GROOVY-12622
    @Test
    void testPostfixAndPrefixOnSubscriptEvaluateIndexOnce() {
        assertScript '''
            int calls = 0, idx = 0
            List<Integer> list = [10, 20]
            def r = ({ -> calls++; list }())[idx++]++
            assert r == 10 && list == [11, 20] && idx == 1 && calls == 1

            idx = 0
            r = ++list[idx++]
            assert r == 12 && list == [12, 20] && idx == 1

            Integer[] array = [10, 20]
            idx = 0
            r = array[idx++]--
            assert r == 10 && array == [9, 20] as Integer[] && idx == 1
        '''
    }

    // GROOVY-12622
    @Test
    void testPostfixAndPrefixOnLocalVariable() {
        assertScript '''
            Integer i = 1
            def r = i++
            assert r == 1 && i == 2
            r = --i
            assert r == 1 && i == 1

            String s = 'a'
            r = s++
            assert r == 'a' && s == 'b'

            BigDecimal d = 1
            r = ++d
            assert r == 2 && d == 2

            char c = 'a'
            r = c++
            assert r == 'a' && c == 'b'
        '''
    }

    // GROOVY-5535, GROOVY-10623
    @Test
    void testAssignToNullInsideIf() {
        ['Date', 'def', 'var'].each {
            assertScript """
                Date test() {
                    $it x = new Date()
                    if (true) {
                        x = null
                        Date y = x
                    }
                    Date z = x
                    return x
                }
                assert test() == null
            """
        }
    }

    // GROOVY-10294
    @Test
    void testAssignToNullInsideIf2() {
        assertScript '''
            CharSequence test() {
                def x = 'works'
                if (false) {
                    x = null
                }
                x
            }
            assert test() == 'works'
        '''
    }

    // GROOVY-10308
    @Test
    void testAssignToNullAfterCall() {
        assertScript '''
            class C<T> {
                T p
            }
            def x = { -> new C<String>() }
            def y = x()
            def z = y.p // false positive: field access error
            y = null
        '''
    }

    // GROOVY-10623
    @Test
    void testAssignToNullAfterInit() {
        assertScript '''
            class C {
            }
            def x = new C()
            x = null
            C c = x
        '''
    }

    // GROOVY-5798
    @Test
    void testShouldNotThrowConversionError() {
        assertScript '''
            char m( int v ) {
              char c = (char)v
              c
            }

            println m( 65 )
        '''
    }

    // GROOVY-7015
    @Test
    void testAssingmentToSuperclassFieldWithDifferingGenerics() {
        assertScript '''
            class Base {}
            class Derived extends Base {
                public String sayHello() { 'hello' }
            }

            class GBase<T extends Base> {
                T myVar;
            }
            class GDerived extends GBase<Derived> {
                GDerived() { myVar = new Derived(); }
                public String method() {myVar.sayHello()}
            }

            GDerived d = new GDerived();
            assert d.method() == 'hello'
        '''
    }

    // GROOVY-8157
    @Test
    void testFlowTypingAfterParameterAssignment() {
        assertScript '''
            class A {}
            class B extends A { def bbb() { 42 } }

            def fooParameterAssignment(A a) {
                a = new B()
                a.bbb()
            }
            assert fooParameterAssignment(null) == 42
        '''
    }

    // GROOVY-8220
    @Test
    void testFlowTypingParameterTempTypeAssignmentTracking1() {
        assertScript '''
            class Foo {
                CharSequence makeEnv( env, StringBuilder result = new StringBuilder() ) {
                    if (env instanceof File) {
                        env = env.toPath()
                    }
                    if (env instanceof String && env.contains('=')) {
                        result << 'export ' << env << ';'
                    }
                    return result.toString()
                }
            }
            assert new Foo().makeEnv('X=1') == 'export X=1;'
        '''
    }

    // GROOVY-8237
    @Test
    void testFlowTypingParameterTempTypeAssignmentTracking2() {
        assertScript '''
            class Foo {
                String parse(Reader reader) {
                    if (reader == null)
                        reader = new BufferedReader(reader)
                    int i = reader.read()
                    return (i != -1) ? 'bar' : 'baz'
                }
            }
            assert new Foo().parse(new StringReader('foo')) == 'bar'
        '''
    }

    @Test
    void testFlowTypingParameterTempTypeAssignmentTracking3() {
        assertScript '''
            class M {
                Map<String, List<Object>> mvm = new HashMap<String, List<Object>>()
                void setProperty(String name, value) {
                    if (value instanceof File) {
                        value = new File(value, 'bar.txt')
                    } else if (value instanceof URL) {
                        value = value.toURI()
                    } else if (value instanceof InputStream) {
                        value = new BufferedInputStream(value)
                    } else if (value instanceof GString) {
                        value = value.toString()
                    }
                    mvm.computeIfAbsent(name, k -> [] as List<Object>).add(value)
                }
            }
            new M().setProperty('foo', 'bar')
        '''
    }

    //--------------------------------------------------------------------------

    // GROOVY-10419
    @Test
    void testElvisAssignmentAndSetter1() {
        assertScript '''
            class C {
                def p
                void setP(p) {
                    this.p = p
                }
            }
            def c = new C()
            c.p ?= 'x'
            assert c.p == 'x'
            c.with {
                p ?= 'y'
            }
            assert c.p == 'x'
        '''
    }

    // GROOVY-10628
    @Test
    void testElvisAssignmentAndSetter2() {
        assertScript '''
            class C {
                String getFoo() {
                }
                void setFoo(String foo) {
                }
            }
            new C().foo ?= 'bar'
        '''
    }

    @Test
    void testElvisAssignmentMismatched() {
        shouldFailWithMessages '''
            class C {
                Number foo
            }
            new C().foo ?= 'bar'
        ''',
        'Cannot assign value of type java.io.Serializable to variable of type java.lang.Number'
    }

    // GROOVY-12442
    @Test
    void testNullCoalescingAssignmentAndSetter1() {
        assertScript '''
            class C {
                def p
                void setP(p) {
                    this.p = p
                }
            }
            def c = new C()
            c.p ??= 'x'
            assert c.p == 'x'
            c.with {
                p ??= 'y'
            }
            assert c.p == 'x'
        '''
    }

    // GROOVY-12442
    @Test
    void testNullCoalescingAssignmentAndSetter2() {
        assertScript '''
            class C {
                String getFoo() {
                }
                void setFoo(String foo) {
                }
            }
            new C().foo ??= 'bar'
        '''
    }

    // GROOVY-12442
    @Test
    void testNullCoalescingAssignmentKeepsFalsyValue() {
        assertScript '''
            class C {
                Integer n = 0
                int i = 0
                String s = ''
            }
            def c = new C()
            c.n ??= 1
            c.i ??= 1
            c.s ??= 'x'
            assert c.n == 0 && c.i == 0 && c.s == ''
            c.n = null
            c.s = null
            assert (c.n ??= 1) == 1
            assert (c.s ??= 'x') == 'x'
            assert c.n == 1 && c.s == 'x'
        '''
    }

    // GROOVY-12442
    @Test
    void testNullCoalescingAssignmentMismatched() {
        shouldFailWithMessages '''
            class C {
                Number foo
            }
            new C().foo ??= 'bar'
        ''',
        'Cannot assign value of type java.io.Serializable to variable of type java.lang.Number'
    }

    @Test
    void testMultipleAssignment1() {
        assertScript '''
            def (x,y) = [1,2]
            assert x == 1
            assert y == 2
        '''
    }

    @Test
    void testMultipleAssignmentWithExplicitTypes() {
        assertScript '''
            int x
            int y
            (x,y) = [1,2]
            assert x == 1
            assert y == 2
        '''
    }

    @Test
    void testMultipleAssignmentWithIncompatibleTypes() {
        shouldFailWithMessages '''
            List x
            List y
            (x,y) = [1,2]
        ''',
        'Cannot assign value of type int to variable of type java.util.List'
    }

    @Test
    void testMultipleAssignmentWithoutEnoughArgs() {
        shouldFailWithMessages '''
            int x
            int y
            (x,y) = [1]
        ''',
        'Incorrect number of values. Expected:2 Was:1'
    }

    @Test
    void testMultipleAssignmentTooManyArgs() {
        assertScript '''
            int x
            int y
            (x,y) = [1,2,3]
            assert x == 1
            assert y == 2
        '''
    }

    @Test
    void testMultipleAssignmentFromVariable() {
        // GEP-20: declared-type RHS is accepted when the type has a statically-resolvable
        // getAt(int). The previous "Multiple assignments without list or tuple" restriction
        // has been lifted for this case.
        assertScript '''
            def list = [1,2,3]
            def (x,y) = list
            assert x == 1
            assert y == 2
        '''
    }

    // GROOVY-8223, GROOVY-8887, GROOVY-10063
    @Test
    void testMultipleAssignmentFromTupleTypes() {
        assertScript '''
            def (String string) = Tuple.tuple('answer')
            assert string == 'answer'
        '''

        assertScript '''
            def (String string, Integer number) = Tuple.tuple('answer', 42)
            assert string == 'answer'
            assert number == 42
        '''

        shouldFailWithMessages '''
            def (String string, Integer number) = Tuple.tuple('answer', '42')
        ''',
        'Cannot assign value of type java.lang.String to variable of type java.lang.Integer'

        assertScript '''
            def (int a, int b, int c, int d, int e, int f, int g, int h, int i, int j, int k, int l, int m, int n, int o, int p) = Tuple.tuple(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
            assert a == 1
            assert b == 2
            assert c == 3
            assert d == 4
            assert e == 5
            assert f == 6
            assert g == 7
            assert h == 8
            assert i == 9
            assert j == 10
            assert k == 11
            assert l == 12
            assert m == 13
            assert n == 14
            assert o == 15
            assert p == 16
        '''

        assertScript '''
            def (String string, Integer number) = new Tuple2<String, Integer>('answer', 42)
            assert string == 'answer'
            assert number == 42
        '''

        assertScript '''
            Tuple2<String, Integer> m() {
                new Tuple2<>('answer', 42)
            }

            def (String string, Integer number) = m()
            assert string == 'answer'
            assert number == 42
        '''

        assertScript '''
            Tuple2<String, Integer> m() {
                new Tuple2<>('answer', 42)
            }

            def tuple = m()
            def (String string, Integer number) = tuple
            assert string == 'answer'
            assert number == 42
        '''

        assertScript '''
            static Tuple2<String, Integer> m() {
                new Tuple2<>('answer', 42)
            }

            def (String string, Integer number) = m()
            assert string == 'answer'
            assert number == 42
        '''

        assertScript '''
            class C {
                static Tuple2<String, Integer> m() {
                    new Tuple2<>('answer', 42)
                }
            }

            def (String string, Integer number) = C.m()
            assert string == 'answer'
            assert number == 42
        '''

        assertScript '''
            class C {
                Tuple2<String, Integer> getM() {
                    new Tuple2<>('answer', 42)
                }
            }

            def (String string, Integer number) = new C().m
            assert string == 'answer'
            assert number == 42
        '''
    }

    // GROOVY-12455
    @Test
    void testMultipleAssignmentToPropertiesWithSetters() {
        assertScript '''
            class C {
                private String s
                private Integer n
                void setString(String s) { this.s = s }
                String getString() { s }
                void setNumber(Integer n) { this.n = n }
                Integer getNumber() { n }

                void m() {
                    (string, number) = new Tuple2<String, Integer>('answer', 42)
                }
            }

            def c = new C()
            c.m()
            assert c.string == 'answer'
            assert c.number == 42
        '''

        assertScript '''
            class P {
                String string
                Integer number
            }
            class C extends P {
                void m() {
                    (string, number) = new Tuple2<String, Integer>('answer', 42)
                }
                void n() {
                    (string, number) = ['other', 7]
                }
            }

            def c = new C()
            c.m()
            assert c.string == 'answer'
            assert c.number == 42
            c.n()
            assert c.string == 'other'
            assert c.number == 7
        '''

        shouldFailWithMessages '''
            class P {
                String string
                Integer number
            }
            class C extends P {
                void m() {
                    (string, number) = new Tuple2<String, String>('answer', '42')
                }
            }
        ''',
        'Cannot assign value of type java.lang.String to variable of type java.lang.Integer'

        shouldFailWithMessages '''
            class P {
                final String string = 'final'
                Integer number
            }
            class C extends P {
                void m() {
                    (string, number) = new Tuple2<String, Integer>('answer', 42)
                }
            }
        ''',
        'Cannot set read-only property: string'
    }

    @Test
    void testMultiAssign() {
        assertScript '''
            def m() {
                def row = ['', '', '']
                def (left, right) = [row[0], row[1]]
                left.toUpperCase()
            }
        '''
    }

    // GROOVY-10953
    @Test
    void testMultiAssign2() {
        assertScript '''
            def m() {
                def (x, y, z) = 1..4
                assert "$x $y $z" == '1 2 3'
                (x, y, z) = -5..-6
                assert "$x ${y.intValue()} $z" == '-5 -6 null'
                def (a, _, c) = 'a'..'c'
                assert "${a.toUpperCase()} ${c.endsWith('c')}" == 'A true'
            }
            m()
        '''
    }

    // GROOVY-12228
    @Test
    void testMultiAssignRetainsDeclaredType1() {
        assertScript '''
            def m() {
                String a, b
                (a, b) = ["x${1}", "y${2}"]
                assert a instanceof String
                assert a.class === String && b.class === String
                assert a == 'x1' && b == 'y2'
            }
            m()
        '''
    }

    // GROOVY-12228
    @Test
    void testMultiAssignRetainsDeclaredType2() {
        assertScript '''
            def m() {
                def (String a, String b) = ["x${1}", "y${2}"]
                assert a.class === String && b.class === String
            }
            m()
        '''
    }

    // GROOVY-12228
    @Test
    void testMultiAssignRetainsDeclaredType3() {
        assertScript '''
            def m() {
                Long a, b
                (a, b) = [1, 2]
                assert a.class === Long && b.class === Long
            }
            m()
        '''
    }

    // GROOVY-12700
    @Test
    void testMultiAssignValueNamesFieldNotEarlierTarget() {
        assertScript '''
            class C {
                String a = 'field a'
                static d = 'static d'
                def untyped() {
                    def (a, b) = [1, a]
                    def (c, d, e) = [1, 2, d]
                    [a, b, c, d, e]
                }
                def typed() {
                    def (int a, String b) = [1, a]
                    [a, b]
                }
                def closure() {
                    def (a, b) = [1, { -> a }()]
                    [a, b]
                }
            }
            def c = new C()
            assert c.untyped() == [1, 'field a', 1, 2, 'static d']
            assert c.typed() == [1, 'field a']
            assert c.closure() == [1, 'field a']
            assert c.a == 'field a' && C.d == 'static d'
        '''
    }

    // GROOVY-12700
    @Test
    void testMultiAssignValueIsTheList() {
        assertScript '''
            def swapLast() { def a = 1, b = 2; (a, b) = [b, a] }
            def declarationLast() { def (a, b) = [1, 2] }
            def swapUsed() { def a = 1, b = 2; def r = ((a, b) = [b, a]); [r, a, b] }
            def swapInBranch(x) { def a = 1, b = 2; if (x) { (a, b) = [b, a] } else { (a, b) = [a, b] } }
            def fibonacci() { def n = 1, r = 1; 3.times { (n, r) = [r, n + r] }; [n, r] }
            def swapInClosure() { def a = 1, b = 2; def r = { -> (a, b) = [b, a] }(); [r, a, b] }

            assert swapLast() == [2, 1]
            assert declarationLast() == [1, 2]
            assert swapUsed() == [[2, 1], 2, 1]
            assert swapInBranch(true) == [2, 1]
            assert swapInBranch(false) == [1, 2]
            assert fibonacci() == [3, 5]
            assert swapInClosure() == [[2, 1], 2, 1]
        '''
    }

    // GROOVY-12700
    @Test
    void testMultiAssignValueIsTheListRetainsDeclaredType() {
        assertScript '''
            def m() {
                String x, y
                Long p, q
                def r = { -> (x, y) = ["x${1}", "y${2}"] }()
                def s = { -> (p, q) = [1, 2] }()
                assert r == ['x1', 'y2'] && s == [1, 2]
                assert x.class === String && y.class === String
                assert p.class === Long && q.class === Long
            }
            m()
        '''
    }

    // GROOVY-12700: a multiple assignment whose value is not used keeps its single-assignment form
    @Test
    void testMultiAssignStatement() {
        assertScript '''
            class C {
                void m() {
                    int a = 1, b = 2
                    (a, b) = [b, a]
                    def (int c, int d) = [a, b]
                    assert a == 2 && b == 1 && c == 2 && d == 1
                }
            }
            new C().m()
        '''
    }

    // GROOVY-10943
    @Test
    void testMultiAssignUnderscorePlaceholder1() {
        assertScript '''
            def m() {
                def (x, _, y, _, z) = [1, 2, 3, 4, 5]
                assert "$x $y $z" == '1 3 5'
            }
            m()
        '''
    }

    // GROOVY-10943, GROOVY-11744
    @Test
    void testMultiAssignUnderscorePlaceholder2() {
        assertScript '''
            def m() {
                def (x, _, y, _, z) = [1, 2, 3, 4, 5]
                assert _ == 4
            }

            m()
        '''
    }

    // GROOVY-12698
    @Test
    void testMultiAssignWithAnnotation() {
        assertScript '''
            def m() {
                @SuppressWarnings('unused') def (x, y) = [1, 2]
                assert x + y == 3
            }
            m()
        '''
    }

    // GROOVY-10943, GROOVY-11744
    @Test
    void testClosureUnderscorePlaceholder() {
        assertScript '''
            def m() {
                def g = { String a, _, _ -> a + _ }
                assert g('a', 'b', 'c') == 'ac'
            }

            m()
        '''
    }

    // GROOVY-10943, GROOVY-11744
    @Test
    void testLambdaUnderscorePlaceholder() {
        assertScript '''
            def m() {
                def h = (String a, _, _) -> a + _
                assert h('a', 'b', 'c') == 'ac'
            }

            m()
        '''
    }

    // GROOVY-12770
    @Test
    void testInstanceOfClassNarrowsToWildcard() {
        assertScript '''
            void check(Serializable s, Class<String> exact) {
                if (s instanceof Class) {
                    Class<?> wild = s
                    Class raw = s
                    assert wild.simpleName == 'String'
                    assert raw == String
                    Class<? extends CharSequence> sub = s.asSubclass(CharSequence)
                    assert sub == String
                }
                if (s !instanceof Class) {
                    assert false
                } else {
                    Class<?> wild = s
                    assert wild == String
                }
                if (exact instanceof Class) {
                    Class<String> preserved = exact
                    assert preserved == String
                }
            }
            check(String, String)
        '''

        shouldFailWithMessages '''
            void test(Serializable s) {
                if (s instanceof Class) {
                    Class<? extends Number> c1 = s
                    Class<String> c2 = s
                }
            }
        ''',
            'Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.Number>',
            'Cannot assign java.lang.Class<?> to: java.lang.Class<java.lang.String>'

        shouldFailWithMessages '''
            void test(Serializable s) {
                if (s !instanceof Class) return
                Class<? extends Number> c = s
            }
        ''',
            'Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.Number>'

        shouldFailWithMessages '''
            void test(Serializable s) {
                if (!(s instanceof Class)) return
                Class<? extends Number> c = s
            }
        ''',
            'Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.Number>'

        shouldFailWithMessages '''
            void accept(Class<? extends Number> c) {}
            void accept(Integer i) {}
            void test(Serializable s) {
                if (!(!(s instanceof Class) && !(s instanceof Integer))) {
                    accept(s)
                }
            }
        ''',
            '#accept(java.lang.Class<?> or java.lang.Integer)'

        shouldFailWithMessages '''
            void test(Serializable s) {
                switch (s) {
                    case Class:
                        Class<? extends Number> c = s
                        break
                }
            }
        ''',
            'Cannot assign java.lang.Class<?> to: java.lang.Class<? extends java.lang.Number>'
    }
}
