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
package org.codehaus.groovy.ast

import org.codehaus.groovy.ast.tools.GenericsUtils
import org.junit.jupiter.api.Test

import java.lang.reflect.Modifier

import static org.codehaus.groovy.ast.GenericsType.GenericsTypeName

/**
 * Various tests aimed at testing the {@link GenericsType} class.
 */
public class GenericsTypeTest extends GenericsTestCase {

    @Test
    void testSimpleGenericsType() {
        // <Number>
        def generics = extractTypesFromCode('List<Number> type').generics[0]
        assert generics.toString() == 'java.lang.Number'
        assert generics.isCompatibleWith(ClassHelper.Number_TYPE)
        assert !generics.isCompatibleWith(ClassHelper.Integer_TYPE)
        assert !generics.isCompatibleWith(ClassHelper.OBJECT_TYPE)

        // <? extends Number>
        generics = extractTypesFromCode('List<? extends Number> type').generics[0]
        assert generics.toString() == '? extends java.lang.Number'
        assert generics.isCompatibleWith(ClassHelper.Number_TYPE)
        assert generics.isCompatibleWith(ClassHelper.Integer_TYPE)
        assert !generics.isCompatibleWith(ClassHelper.OBJECT_TYPE)

        // <? super Number>
        generics = extractTypesFromCode('List<? super Number> type').generics[0]
        assert generics.toString() == '? super java.lang.Number'
        assert generics.isCompatibleWith(ClassHelper.Number_TYPE)
        assert !generics.isCompatibleWith(ClassHelper.Integer_TYPE)
        assert !generics.isCompatibleWith(ClassHelper.STRING_TYPE)
        assert generics.isCompatibleWith(ClassHelper.OBJECT_TYPE)

    }

    @Test
    void testMultipleUpperBounds() {
        def generics = extractTypesFromCode('''public <T extends AbstractMap & SortedMap> List<T> type(){}''').generics[0]
        assert generics.toString() == 'T extends java.util.AbstractMap & java.util.SortedMap'
        assert generics.isCompatibleWith(ClassHelper.make(TreeMap))
        assert !generics.isCompatibleWith(ClassHelper.make(AbstractMap))
        assert !generics.isCompatibleWith(ClassHelper.make(SortedMap))
    }

    @Test
    void testMultipleUpperBounds2() {
        def generics = extractTypesFromCode('''public <U,V,T extends AbstractMap<U,V> & SortedMap<U,V>> List<T> type(){}''').generics[2]
        def type = extractTypesFromCode('''TreeMap<String,String> type''').type
        assert generics.toString() == 'T extends java.util.AbstractMap<U, V> & java.util.SortedMap<U, V>'

        assert generics.isCompatibleWith(ClassHelper.make(TreeMap))
        assert !generics.isCompatibleWith(ClassHelper.make(AbstractMap))
        assert !generics.isCompatibleWith(ClassHelper.make(SortedMap))
        assert generics.isCompatibleWith(type)
    }

    @Test
    void testNestedGenerics() {
        def listStringType  = extractTypesFromCode('List<String> type').type
        def listIntegerType = extractTypesFromCode('List<Integer> type').type
        def stringListType  = extractTypesFromCode('org.codehaus.groovy.ast.GenericsTypeTest.StringList type').type
        def integerListType = extractTypesFromCode('org.codehaus.groovy.ast.GenericsTypeTest.IntegerList type').type

        def typeinfo = extractTypesFromCode('List<? extends List<String>> type')
        def generics = typeinfo.generics[0]

        assert generics.toString() == '? extends java.util.List<java.lang.String>'
        assert generics.isCompatibleWith(listStringType)
        assert !generics.isCompatibleWith(listIntegerType)
        assert generics.isCompatibleWith(stringListType)
        assert !generics.isCompatibleWith(integerListType)
        assert generics.isCompatibleWith(ClassHelper.LIST_TYPE.plainNodeReference)
        assert generics.isCompatibleWith(ClassHelper.make(LinkedList).plainNodeReference)
        assert !generics.isCompatibleWith(ClassHelper.OBJECT_TYPE)
    }

    @Test
    void testNestedGenerics2() {
        def listOfStringListType = extractTypesFromCode('List<List<String>> type').type
        def listOfIntegerListType = extractTypesFromCode('List<List<Integer>> type').type
        def listOfStringListType2 = extractTypesFromCode('List<org.codehaus.groovy.ast.GenericsTypeTest.StringList> type').type
        def listOfIntegerListType2 = extractTypesFromCode('List<org.codehaus.groovy.ast.GenericsTypeTest.IntegerList> type').type
        def typeinfo = extractTypesFromCode('Set<? extends List<List<String>>> type')
        def generics = typeinfo.generics[0]
        assert generics.toString() == '? extends java.util.List<java.util.List<java.lang.String>>'
        assert generics.isCompatibleWith(listOfStringListType)
        assert !generics.isCompatibleWith(listOfIntegerListType)
        assert !generics.isCompatibleWith(listOfStringListType2) // strict matching (not List<? extends List<String>>)
        assert !generics.isCompatibleWith(listOfIntegerListType2)
    }

    @Test
    void testGenericSignatureFromSort() {
        def generics = extractTypesFromCode('public <T extends Comparable<? super T>> List<T> type(){}').generics[0]
        def weirdComparable = extractTypesFromCode('List<org.codehaus.groovy.ast.GenericsTypeTest.WeirdComparable> type').type
        assert generics.isCompatibleWith(ClassHelper.COMPARABLE_TYPE)
        assert !generics.isCompatibleWith(ClassHelper.Number_TYPE) // Number does not implement Comparable
        assert generics.isCompatibleWith(ClassHelper.Integer_TYPE) // Integer implements Comparable<Integer>
        assert !generics.isCompatibleWith(weirdComparable) // WeirdComparable implements Comparable<Integer>
    }

    @Test
    void testMultipleGenericArguments() {
        def generics = extractTypesFromCode('List<Map<String,String>> type').generics[0]
        def stringToString = extractTypesFromCode('Map<String,String> type').type
        def stringToInt = extractTypesFromCode('Map<String,Integer> type').type
        assert generics.toString() == 'java.util.Map<java.lang.String, java.lang.String>'
        assert generics.isCompatibleWith(ClassHelper.MAP_TYPE)
        assert generics.isCompatibleWith(stringToString)
        assert !generics.isCompatibleWith(stringToInt)
    }

    @Test
    void testMultipleNestedGenericArguments() {
        def generics = extractTypesFromCode('List<Map<String,Map<String,Integer>>> type').generics[0]
        def correctType = extractTypesFromCode('Map<String,Map<String,Integer>> type').type
        def incorrectType = extractTypesFromCode('Map<String,Map<Integer,Integer>> type').type
        assert generics.toString() == 'java.util.Map<java.lang.String, java.util.Map<java.lang.String, java.lang.Integer>>'
        assert generics.isCompatibleWith(ClassHelper.MAP_TYPE)
        assert generics.isCompatibleWith(correctType)
        assert !generics.isCompatibleWith(incorrectType)
    }

    @Test
    void testPlaceholderExtract() {
        def type = extractTypesFromCode("List<String> type").type
        def placeholders = GenericsUtils.extractPlaceholders(type)
        assert placeholders[new GenericsTypeName('E')]?.type == ClassHelper.STRING_TYPE
    }

    @Test
    void testPlaceholderExtract2() {
        def type = extractTypesFromCode("Map<String,Integer> type").type
        def placeholders = GenericsUtils.extractPlaceholders(type)
        assert placeholders[new GenericsTypeName('K')]?.type == ClassHelper.STRING_TYPE
        assert placeholders[new GenericsTypeName('V')]?.type == ClassHelper.Integer_TYPE
    }

    @Test
    void testPlaceholderExtract3() {
        def type = extractTypesFromCode("List<Map<String,Integer>> type").type
        def placeholders = GenericsUtils.extractPlaceholders(type)
        assert placeholders[new GenericsTypeName('E')]?.type == ClassHelper.MAP_TYPE
        placeholders = GenericsUtils.extractPlaceholders(placeholders[new GenericsTypeName('E')].type)
        assert placeholders[new GenericsTypeName('K')]?.type == ClassHelper.STRING_TYPE
        assert placeholders[new GenericsTypeName('V')]?.type == ClassHelper.Integer_TYPE
    }

    @Test
    void testTypeVariableBoundAndReachabilityHelpers() {
        def makeVar = { String name, ClassNode redirect = ClassHelper.OBJECT_TYPE, AnnotatedNode decl = null, ClassNode[] upper = null ->
            ClassNode cn = ClassHelper.makeWithoutCaching(name)
            cn.setRedirect(redirect)
            cn.genericsPlaceHolder = true
            cn.usingGenerics = true
            GenericsType gt = new GenericsType(cn, upper, null)
            gt.placeholder = true
            gt.genericDeclaration = decl
            cn.genericsTypes = [gt] as GenericsType[]
            [cn, gt]
        }

        ClassNode ownerA = new ClassNode('OwnerA', Modifier.PUBLIC, ClassHelper.OBJECT_TYPE)
        ClassNode ownerB = new ClassNode('OwnerB', Modifier.PUBLIC, ClassHelper.OBJECT_TYPE)
        MethodNode methodDecl = new MethodNode('m', Modifier.PUBLIC, ClassHelper.VOID_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null)

        def (ClassNode tA, GenericsType gtTA) = makeVar('T', ClassHelper.OBJECT_TYPE, ownerA, null)
        def (ClassNode tB, GenericsType gtTB) = makeVar('T', ClassHelper.OBJECT_TYPE, ownerB, null)
        def (ClassNode tUnstamped, GenericsType gtTUnstamped) = makeVar('T', ClassHelper.OBJECT_TYPE, null, null)

        // isSameTypeVariable
        assert !GenericsType.isSameTypeVariable(null, tA)
        assert !GenericsType.isSameTypeVariable(tA, null)
        assert !GenericsType.isSameTypeVariable(ClassHelper.STRING_TYPE, tA)
        assert !GenericsType.isSameTypeVariable(tA, ClassHelper.STRING_TYPE)
        assert GenericsType.isSameTypeVariable(tA, tA)
        assert !GenericsType.isSameTypeVariable(tA, tB) // distinct generic declarations
        assert GenericsType.isSameTypeVariable(tA, tUnstamped)

        // Intersection bounds recovered from genericDeclaration (both bare use-site and asGenericsType() synthetic redirect)
        ClassNode runnableType = ClassHelper.make(Runnable)
        ClassNode serializableType = ClassHelper.SERIALIZABLE_TYPE
        def (ClassNode interDeclNode, GenericsType interDeclGt) = makeVar('I', ClassHelper.Number_TYPE, methodDecl, [ClassHelper.Number_TYPE, runnableType] as ClassNode[])
        methodDecl.genericsTypes = [interDeclGt] as GenericsType[]
        def (ClassNode interUse, GenericsType interUseGt) = makeVar('I', ClassHelper.Number_TYPE, methodDecl, null)

        assert GenericsType.upperBoundsOf((ClassNode) null) == null
        assert GenericsType.upperBoundsOf(ClassHelper.STRING_TYPE) == null
        assert GenericsType.upperBoundsOf((GenericsType) null) == null
        assert GenericsType.upperBoundsOf(new GenericsType(ClassHelper.STRING_TYPE)) == null
        assert GenericsType.upperBoundsOf(interUse).toList() == [ClassHelper.Number_TYPE, runnableType]
        assert GenericsType.upperBoundsOf(interUse.asGenericsType()).toList() == [ClassHelper.Number_TYPE, runnableType]
        assert GenericsType.concreteUpperBoundsOf(interUse) == [ClassHelper.Number_TYPE, runnableType]
        assert GenericsType.concreteUpperBoundsOf(interUse.asGenericsType()) == [ClassHelper.Number_TYPE, runnableType]
        assert GenericsType.concreteUpperBoundsOf((ClassNode) null).isEmpty()
        assert GenericsType.concreteUpperBoundsOf((GenericsType) null).isEmpty()
        assert GenericsType.concreteUpperBoundsOf(ClassHelper.STRING_TYPE) == [ClassHelper.STRING_TYPE]
        assert GenericsType.concreteUpperBoundsOf(new GenericsType(ClassHelper.STRING_TYPE)) == [ClassHelper.STRING_TYPE]

        // Substituted explicit parameterized bound preserved over unresolved declaration bound
        ClassNode listOfX = GenericsUtils.makeClassSafe0(ClassHelper.LIST_TYPE, tA.asGenericsType())
        ClassNode listOfString = GenericsUtils.makeClassSafe0(ClassHelper.LIST_TYPE, ClassHelper.STRING_TYPE.asGenericsType())
        def (ClassNode subDeclNode, GenericsType subDeclGt) = makeVar('S', ClassHelper.LIST_TYPE, ownerA, [listOfX] as ClassNode[])
        ownerA.genericsTypes = [gtTA, subDeclGt] as GenericsType[]
        def (ClassNode subUse, GenericsType subUseGt) = makeVar('S', ClassHelper.LIST_TYPE, ownerA, [listOfString] as ClassNode[])
        assert GenericsType.upperBoundsOf(subUse).toList() == [listOfString]

        // Placeholder-bounded intersection declaration wrapped via asGenericsType() recovers full bounds
        def (ClassNode uDeclNode, GenericsType uDeclGt) = makeVar('U', tA, ownerB, [tB, runnableType] as ClassNode[])
        ownerB.genericsTypes = [gtTB, uDeclGt] as GenericsType[]
        def (ClassNode uBare, GenericsType uBareGt) = makeVar('U', tB, ownerB, null)
        assert GenericsType.upperBoundsOf(uBare.asGenericsType()).toList() == [tB, runnableType]
        assert GenericsType.concreteUpperBoundsOf(uBare) == [runnableType, ClassHelper.OBJECT_TYPE]

        // One-hop redirect chain (V -> U -> T -> Object) with null genericsTypes on use-site node
        ClassNode chainT = ClassHelper.makeWithoutCaching('T')
        chainT.genericsPlaceHolder = true
        chainT.usingGenerics = true
        chainT.setRedirect(ClassHelper.OBJECT_TYPE)
        ClassNode chainU = ClassHelper.makeWithoutCaching('U')
        chainU.genericsPlaceHolder = true
        chainU.usingGenerics = true
        chainU.setRedirect(chainT)
        ClassNode chainV = ClassHelper.makeWithoutCaching('V')
        chainV.genericsPlaceHolder = true
        chainV.usingGenerics = true
        chainV.setRedirect(chainU)

        assert GenericsType.upperBoundsOf(chainV).toList() == [chainU]
        assert GenericsType.reachesTypeVariable(chainV, chainT)
        assert GenericsType.reachesTypeVariable(chainV, chainU)
        assert !GenericsType.reachesTypeVariable(chainT, chainV)
        assert !GenericsType.reachesTypeVariable(null, chainT)
        assert !GenericsType.reachesTypeVariable(ClassHelper.STRING_TYPE, chainT)

        // Self-redirecting placeholder falls back to Object without looping
        ClassNode selfPh = ClassHelper.makeWithoutCaching('Z')
        selfPh.genericsPlaceHolder = true
        selfPh.usingGenerics = true
        assert GenericsType.upperBoundsOf(selfPh).toList() == [ClassHelper.OBJECT_TYPE]

        // Cyclic bounds terminate cleanly without StackOverflowError
        ClassNode cycA = ClassHelper.makeWithoutCaching('A')
        cycA.genericsPlaceHolder = true
        cycA.usingGenerics = true
        ClassNode cycB = ClassHelper.makeWithoutCaching('B')
        cycB.genericsPlaceHolder = true
        cycB.usingGenerics = true
        cycA.setRedirect(cycB)
        cycB.setRedirect(cycA)
        assert GenericsType.concreteUpperBoundsOf(cycA) == [ClassHelper.OBJECT_TYPE]
        assert !GenericsType.reachesTypeVariable(cycA, chainT)
        assert GenericsType.reachesTypeVariable(cycA, cycB)
    }

    // ------------------ Support methods -------------------------

    protected static class StringList extends LinkedList<String> {}
    protected static class IntegerList extends LinkedList<Integer> {}
    protected static class WeirdComparable implements Comparable<Integer> {
        int compareTo(Integer o) {
            return 0
        }
    }
}
