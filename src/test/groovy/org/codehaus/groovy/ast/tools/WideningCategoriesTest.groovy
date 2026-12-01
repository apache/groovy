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
package org.codehaus.groovy.ast.tools

import org.junit.jupiter.api.Test

import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.GenericsType
import org.codehaus.groovy.ast.GenericsTestCase
import org.codehaus.groovy.ast.MethodNode
import org.codehaus.groovy.ast.Parameter
import org.codehaus.groovy.classgen.asm.BytecodeHelper

import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicBoolean

import static org.codehaus.groovy.ast.ClassHelper.*
import static org.codehaus.groovy.ast.tools.WideningCategories.*

final class WideningCategoriesTest extends GenericsTestCase {

    @Test
    void testBuildCommonTypeWithNullClassNode() {
        ClassNode a = null
        ClassNode b = SERIALIZABLE_TYPE
        assert lowestUpperBound(a,b) == null
        assert lowestUpperBound(b,a) == null
    }

    @Test
    void testBuildCommonTypeWithObjectClassNode() {
        ClassNode a = OBJECT_TYPE
        ClassNode b = SERIALIZABLE_TYPE
        assert lowestUpperBound(a,b) == OBJECT_TYPE
        assert lowestUpperBound(b,a) == OBJECT_TYPE
    }

    @Test
    void testBuildCommonTypeWithVoidClassNode() {
        ClassNode a = VOID_TYPE
        ClassNode b = VOID_TYPE
        assert lowestUpperBound(a,b) == VOID_TYPE
        assert lowestUpperBound(b,a) == VOID_TYPE
    }

    @Test
    void testBuildCommonTypeWithVoidClassNodeAndAnyNode() {
        ClassNode a = VOID_TYPE
        ClassNode b = SET_TYPE
        assert lowestUpperBound(a,b) == OBJECT_TYPE
        assert lowestUpperBound(b,a) == OBJECT_TYPE
    }

    @Test
    void testBuildCommonTypeWithTwoIdenticalClasses() {
        ClassNode a = make(HashSet)
        ClassNode b = make(HashSet)
        assert lowestUpperBound(a,b) == make(HashSet)
        assert lowestUpperBound(b,a) == make(HashSet)
    }

    @Test
    void testBuildCommonTypeWithIdenticalInterfaces() {
        ClassNode a = SERIALIZABLE_TYPE
        ClassNode b = SERIALIZABLE_TYPE
        assert lowestUpperBound(a,b) == SERIALIZABLE_TYPE
    }

    @Test
    void testBuildCommonTypeWithDivergentInterfaces() {
        ClassNode a = SET_TYPE
        ClassNode b = LIST_TYPE
        assert lowestUpperBound(a,b) == COLLECTION_TYPE
        assert lowestUpperBound(b,a) == COLLECTION_TYPE
    }

    @Test
    void testBuildCommonTypeWithOneInterfaceExtendsOther() {
        ClassNode a = SET_TYPE
        ClassNode b = make(SortedSet)
        assert lowestUpperBound(a,b) == SET_TYPE
        assert lowestUpperBound(b,a) == SET_TYPE
    }

    @Test
    void testBuildCommonTypeWithTwoIncompatibleInterfaces() {
        ClassNode a = SET_TYPE
        ClassNode b = MAP_TYPE
        assert lowestUpperBound(a,b) == OBJECT_TYPE
        assert lowestUpperBound(b,a) == OBJECT_TYPE
    }

    @Test
    void testBuildCommonTypeWithOneClassAndOneImplementedInterface() {
        ClassNode a = SET_TYPE
        ClassNode b = make(HashSet)
        assert lowestUpperBound(a,b) == SET_TYPE
        assert lowestUpperBound(b,a) == SET_TYPE
    }

    @Test
    void testBuildCommonTypeWithOneClassAndNoImplementedInterface() {
        ClassNode a = MAP_TYPE
        ClassNode b = make(HashSet)
        assert lowestUpperBound(a,b) == OBJECT_TYPE
        assert lowestUpperBound(b,a) == OBJECT_TYPE
    }

    @Test
    void testBuildCommonTypeWithTwoClassesWithoutSuperClass() {
        ClassNode a = make(ClassA)
        ClassNode b = make(ClassB)
        assert lowestUpperBound(a,b) == GROOVY_OBJECT_TYPE // GroovyObject because Groovy classes implicitly implement GroovyObject
        assert lowestUpperBound(b,a) == GROOVY_OBJECT_TYPE
    }

    @Test
    void testBuildCommonTypeWithOneClassInheritsFromAnother() {
        ClassNode a = make(HashSet)
        ClassNode b = make(LinkedHashSet)
        assert lowestUpperBound(a,b) == make(HashSet)
        assert lowestUpperBound(b,a) == make(HashSet)
    }

    @Test
    void testBuildCommonTypeWithIdenticalPrimitiveTypes() {
        [byte_TYPE, short_TYPE, int_TYPE, long_TYPE, float_TYPE, double_TYPE, boolean_TYPE].each {
            ClassNode a = it
            ClassNode b = it
            assert lowestUpperBound(a,b) == it
            assert lowestUpperBound(b,a) == it
        }
    }

    @Test
    void testBuildCommonTypeWithPrimitiveAndWrapperType() {
        [byte_TYPE, short_TYPE, int_TYPE, long_TYPE, float_TYPE, double_TYPE, boolean_TYPE].each {
            ClassNode a = it
            ClassNode b = getWrapper(it)
            assert lowestUpperBound(a,b) == getWrapper(it)
            assert lowestUpperBound(b,a) == getWrapper(it)
        }
    }

    // GROOVY-11014
    @Test
    void testBuildCommonTypeWithPrimitiveAndWrapperType2() {
        [[Float_TYPE, Double_TYPE], [double_TYPE]].combinations().each { ClassNode a, ClassNode b ->
            assert lowestUpperBound(a,b) == Double_TYPE
            assert lowestUpperBound(b,a) == Double_TYPE
        }
        [[Float_TYPE, Double_TYPE], [int_TYPE, long_TYPE, float_TYPE]].combinations().each { ClassNode a, ClassNode b ->
            assert lowestUpperBound(a,b) == a
            assert lowestUpperBound(b,a) == a
        }
        [[Byte_TYPE, Short_TYPE, Integer_TYPE/*, Long_TYPE*/], [int_TYPE]].combinations().each { ClassNode a, ClassNode b ->
            assert lowestUpperBound(a,b) == Integer_TYPE
            assert lowestUpperBound(b,a) == Integer_TYPE
        }
    }

    @Test
    void testBuildCommonTypeWithTwoInterfacesSharingOneParent() {
        ClassNode a = make(InterfaceCA)
        ClassNode b = make(InterfaceDA)
        assert lowestUpperBound(a,b) == make(InterfaceA)
        assert lowestUpperBound(b,a) == make(InterfaceA)
    }

    // GROOVY-11189
    @Test
    void testBuildCommonTypeWithTwoInterfacesSharingOneParent2() {
        ClassNode a = make(InterfaceCCA)
        ClassNode b = make(InterfaceDDA)
        assert lowestUpperBound(a,b) == make(InterfaceA)
        assert lowestUpperBound(b,a) == make(InterfaceA)
    }

    @Test
    void testBuildCommonTypeWithTwoInterfacesSharingTwoParents() {
        ClassNode a = make(InterfaceCAB)
        ClassNode b = make(InterfaceDAB)
        assert lowestUpperBound(a,b).interfaces as Set == [make(InterfaceA), make(InterfaceB)] as Set
        assert lowestUpperBound(b,a).interfaces as Set == [make(InterfaceA), make(InterfaceB)] as Set
    }

    @Test
    void testBuildCommonTypeWithTwoInterfacesSharingTwoParentsAndOneDifferent() {
        ClassNode a = make(InterfaceCAB)
        ClassNode b = make(InterfaceDABE)
        assert lowestUpperBound(a,b).interfaces as Set == [make(InterfaceA), make(InterfaceB)] as Set
        assert lowestUpperBound(b,a).interfaces as Set == [make(InterfaceA), make(InterfaceB)] as Set
    }

    @Test
    void testBuildCommonTypeFromTwoClassesInDifferentBranches() {
        ClassNode a = make(ClassA1)
        ClassNode b = make(ClassB1)
        assert lowestUpperBound(a,b) == GROOVY_OBJECT_TYPE
        assert lowestUpperBound(b,a) == GROOVY_OBJECT_TYPE
    }

    @Test
    void testBuildCommonTypeFromTwoClassesInDifferentBranchesAndOneCommonInterface() {
        ClassNode a = make(ClassA1_Serializable)
        ClassNode b = make(ClassB1_Serializable)
        assert lowestUpperBound(a,b).interfaces as Set == [SERIALIZABLE_TYPE, GROOVY_OBJECT_TYPE] as Set
        assert lowestUpperBound(b,a).interfaces as Set == [SERIALIZABLE_TYPE, GROOVY_OBJECT_TYPE] as Set
    }

    @Test
    void testBuildCommonTypeFromTwoClassesWithCommonSuperClassAndOneCommonInterface() {
        ClassNode a = make(BottomA)
        ClassNode b = make(BottomB)
        ClassNode type = lowestUpperBound(a, b)
        assert type.name =~ /.*Top/
        assert type.superClass == make(Top) // includes interface GroovyObject
        assert type.interfaces as Set == [SERIALIZABLE_TYPE] as Set // extra interface
        type = lowestUpperBound(b, a)
        assert type.name =~ /.*Top/
        assert type.superClass == make(Top)
        assert type.interfaces as Set == [SERIALIZABLE_TYPE] as Set
    }

    // GROOVY-8111
    @Test
    void testBuildCommonTypeFromTwoClassesWithTwoCommonInterfacesOneIsSelfReferential() {
        ClassNode a = boolean_TYPE
        ClassNode b = extractTypesFromCode("${this.class.name}.Pair<String,String> type").type
        ClassNode lub = lowestUpperBound(a, b)

        assert lub.superClass == OBJECT_TYPE
        assert lub.interfaces as Set == [COMPARABLE_TYPE, SERIALIZABLE_TYPE] as Set

        lub = lowestUpperBound(b, a)
        assert lub.superClass == OBJECT_TYPE
        assert lub.interfaces as Set == [COMPARABLE_TYPE, SERIALIZABLE_TYPE] as Set
    }

    @Test
    void testStringWithGString() {
        ClassNode a = make(String)
        ClassNode b = make(GString)
        ClassNode type = lowestUpperBound(a,b)
        assert type.interfaces as Set == [make(CharSequence), COMPARABLE_TYPE, SERIALIZABLE_TYPE] as Set
    }

    @Test
    void testDistinctPrimitiveTypes() {
        ClassNode a = int_TYPE // primitive int
        ClassNode b = long_TYPE // primitive long
        assert lowestUpperBound(a,b) == long_TYPE
    }

    @Test
    void testIdenticalPrimitiveTypes() {
        ClassNode a = int_TYPE // primitive int
        ClassNode b = int_TYPE // primitive int
        assert lowestUpperBound(a,b) == int_TYPE
        assert lowestUpperBound(b,a) == int_TYPE
    }

    @Test
    void testLUBWithTwoInterfacesAndSameGenericArg() {
        ClassNode a = extractTypesFromCode('List<String> type').type
        ClassNode b = extractTypesFromCode('List<String> type').type
        ClassNode lub = lowestUpperBound(a,b)
        assert lub == LIST_TYPE
        assert lub.genericsTypes.length == 1
        assert lub.genericsTypes[0].type == STRING_TYPE
    }

    @Test
    void testLUBWithTwoInterfacesAndCommonSuperClassGenericArg() {
        ClassNode a = extractTypesFromCode('List<Integer> type').type
        ClassNode b = extractTypesFromCode('List<Long> type').type
        ClassNode lub = lowestUpperBound(a,b)
        assert lub == LIST_TYPE
        assert lub.genericsTypes.length == 1
        assert lub.genericsTypes[0].wildcard
        assert lub.genericsTypes[0].upperBounds[0].name == 'java.lang.Number'
        assert COMPARABLE_TYPE in lub.genericsTypes[0].upperBounds[0].interfaces
    }

    @Test
    void testLUBWithTwoInterfacesAndSingleCommonInterface() {
        ClassNode a = extractTypesFromCode('List<Set> type').type
        ClassNode b = extractTypesFromCode('List<Queue> type').type
        ClassNode lub = lowestUpperBound(a,b)
        assert lub == LIST_TYPE
        assert lub.genericsTypes.length == 1
        assert lub.genericsTypes[0].wildcard
        assert lub.genericsTypes[0].upperBounds[0] == COLLECTION_TYPE
    }

    @Test
    void testLUBWithTwoInterfacesAndNestedSingleCommonInterface() {
        ClassNode a = extractTypesFromCode('Collection<List<Set>> type').type
        ClassNode b = extractTypesFromCode('Collection<List<SortedSet>> type').type
        ClassNode lub = lowestUpperBound(a,b)
        assert lub == COLLECTION_TYPE
        assert lub.genericsTypes.length == 1
        def nestedType = lub.genericsTypes[0].type
        assert nestedType == LIST_TYPE
        assert nestedType.genericsTypes.length == 1
        assert nestedType.genericsTypes[0].wildcard
        assert nestedType.genericsTypes[0].upperBounds[0] == SET_TYPE
    }

    @Test
    void testLUBWithTwoArgumentTypesSharingOneInterfaceNotImplementedBySuperClass() {
        // BottomA extends Top implements Serializable
        // BottomB extends Top implements Serializable
        // Top does not implement Serializable
        ClassNode a = extractTypesFromCode('List<org.codehaus.groovy.ast.tools.WideningCategoriesTest.BottomA> type').type
        ClassNode b = extractTypesFromCode('List<org.codehaus.groovy.ast.tools.WideningCategoriesTest.BottomB> type').type
        ClassNode lub = lowestUpperBound(a,b)
        assert lub == LIST_TYPE // List<? extends Top>
        assert lub.genericsTypes.length == 1
        assert lub.genericsTypes[0].wildcard
        ClassNode genericType = lub.genericsTypes[0].upperBounds[0]
        assert genericType instanceof LowestUpperBoundClassNode
        assert genericType.superClass == make(Top)
        assert genericType.interfaces == [SERIALIZABLE_TYPE]
    }

    @Test
    void testLUBWithTwoParameterizedTypesSharingOneInterfaceNotImplementedBySuperClass() {
        // PTopInt extends PTop<Integer> implements Serializable
        // PTopLong extends PTop<Long> implements Serializable
        // PTop<E> does not implement Serializable
        ClassNode a = extractTypesFromCode('org.codehaus.groovy.ast.tools.WideningCategoriesTest.PTopInt type').type
        ClassNode b = extractTypesFromCode('org.codehaus.groovy.ast.tools.WideningCategoriesTest.PTopLong type').type
        ClassNode lub = lowestUpperBound(a,b)
        assert lub instanceof LowestUpperBoundClassNode // a virtual class which extends PTop<? extends Number> and implements Serializable
        assert lub.interfaces == [SERIALIZABLE_TYPE]
        assert lub.unresolvedSuperClass == make(PTop)
        assert lub.unresolvedSuperClass.genericsTypes.length == 1
        assert lub.unresolvedSuperClass.genericsTypes[0].wildcard // ? extends Number
        ClassNode upperBound = lub.unresolvedSuperClass.genericsTypes[0].upperBounds[0]
        assert upperBound.superClass == Number_TYPE
        assert upperBound.interfaces.contains(COMPARABLE_TYPE)
    }

    @Test
    void testCommonAssignableType() {
        def typeA = extractTypesFromCode('LinkedList type').type
        def typeB = extractTypesFromCode('List type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType == LIST_TYPE
    }

    @Test
    void testCommonAssignableType2() {
        def typeA = extractTypesFromCode('LinkedHashSet type').type
        def typeB = extractTypesFromCode('Queue type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType == COLLECTION_TYPE
    }

    @Test
    void testCommonAssignableTypeWithGenerics() {
        def typeA = extractTypesFromCode('LinkedHashSet<String> type').type
        def typeB = extractTypesFromCode('Queue<String> type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType == COLLECTION_TYPE
    }

    @Test
    void testLUBOfTwoListTypes() {
        def typeA = extractTypesFromCode('ArrayList type').type
        def typeB = extractTypesFromCode('LinkedList type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType instanceof LowestUpperBoundClassNode
        assert superType.superClass == make(AbstractList)
        assert superType.interfaces as Set == [SERIALIZABLE_TYPE, make(Cloneable)] as Set
    }

    @Test
    void testLUBOfTwoListTypesWithSameGenerics() {
        def typeA = extractTypesFromCode('ArrayList<String> type').type
        def typeB = extractTypesFromCode('LinkedList<String> type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType instanceof LowestUpperBoundClassNode
        assert superType.superClass == make(AbstractList)
        assert superType.interfaces as Set == [SERIALIZABLE_TYPE, make(Cloneable)] as Set
        assert superType.genericsTypes.length == 1
        assert superType.genericsTypes[0].type == STRING_TYPE

    }

    @Test
    void testLUBOfTwoListTypesWithDistinctGenerics() {
        def typeA = extractTypesFromCode('ArrayList<String> type').type
        def typeB = extractTypesFromCode('LinkedList<Integer> type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType instanceof LowestUpperBoundClassNode
        assert superType.superClass == make(AbstractList)
        assert superType.interfaces as Set == [SERIALIZABLE_TYPE, make(Cloneable)] as Set
        assert superType.genericsTypes.length == 1
        def type = superType.genericsTypes[0]
        assert type.wildcard
        assert type.upperBounds[0] instanceof LowestUpperBoundClassNode
        assert type.upperBounds[0].interfaces.contains(COMPARABLE_TYPE)
        assert type.upperBounds[0].interfaces.contains(SERIALIZABLE_TYPE)
        assertNoZeroArityParameterization(superType)
    }

    @Test
    void testLubOfStringAndIntegerIsNotAParameterizedSerializable() {
        ClassNode lub = lowestUpperBound(STRING_TYPE, Integer_TYPE)
        assertNoZeroArityParameterization(lub)
        String signature = BytecodeHelper.getGenericsBounds(lub)
        assert signature == null || !signature.contains('Serializable<')
    }

    private static void assertNoZeroArityParameterization(ClassNode type) {
        assertNoZeroArityParameterization(type, new IdentityHashMap<ClassNode, Boolean>())
    }

    private static void assertNoZeroArityParameterization(ClassNode type, IdentityHashMap<ClassNode, Boolean> seen) {
        if (type == null || seen.put(type, Boolean.TRUE) != null) return
        GenericsType[] arguments = type.genericsTypes
        if (arguments != null && arguments.length > 0 && declaresNoTypeParameters(type)) {
            assert false : "parameterized ${type.name} with ${arguments.length} type argument(s)"
        }
        if (arguments != null) {
            for (GenericsType argument : arguments) {
                assertNoZeroArityParameterization(argument.type, seen)
                if (argument.upperBounds != null) {
                    for (ClassNode bound : argument.upperBounds) {
                        assertNoZeroArityParameterization(bound, seen)
                    }
                }
                assertNoZeroArityParameterization(argument.lowerBound, seen)
            }
        }
        if (type instanceof LowestUpperBoundClassNode) {
            assertNoZeroArityParameterization(type.unresolvedSuperClass, seen)
            for (ClassNode face : type.interfaces) {
                assertNoZeroArityParameterization(face, seen)
            }
        }
    }

    private static boolean declaresNoTypeParameters(ClassNode type) {
        ClassNode declared = type.redirect()
        if (declared instanceof LowestUpperBoundClassNode) {
            ClassNode named = make(type.name)
            if (!named.redirect().resolved || named.redirect().array) return false
            return named.redirect().typeClass.typeParameters.length == 0
        }
        if (!declared.resolved || declared.array) return false
        return declared.typeClass.typeParameters.length == 0
    }

    @Test
    void testLubOfDifferentlyParameterizedListsStaysAList() {
        ClassNode strings = GenericsUtils.makeClassSafeWithGenerics(List, STRING_TYPE)
        ClassNode ints = GenericsUtils.makeClassSafeWithGenerics(List, Integer_TYPE)
        ClassNode lub = lowestUpperBound(strings, ints)
        assert lub.redirect() == LIST_TYPE.redirect() || lub.name.contains('List') || lub.name.contains('Collection')
        assertNoZeroArityParameterization(lub)
        ClassNode other = lowestUpperBound(ints, strings)
        assert other.redirect().name == lub.redirect().name
        assertNoZeroArityParameterization(other)
    }

    @Test
    void testLubOfStringAndStringBuilderDoesNotParameterizeSerializable() {
        ClassNode lub = lowestUpperBound(STRING_TYPE, make(StringBuilder))
        assertNoZeroArityParameterization(lub)
        String signature = BytecodeHelper.getGenericsBounds(lub)
        assert signature == null || !signature.contains('Serializable<')
    }

    @Test
    void testLUBOfArrayTypes() {
        def typeA = extractTypesFromCode('Number[] type').type
        def typeB = extractTypesFromCode('Integer[] type').type
        def superType = lowestUpperBound(typeA, typeB)
        assert superType.isArray()
        assert superType.componentType == Number_TYPE
    }

    // GROOVY-10127
    @Test
    void testLUBWithTypeVariablePlaceholders() {
        def makePlaceholder = { String name, ClassNode redirect, ClassNode[] bounds = null, def decl = null ->
            ClassNode cn = makeWithoutCaching(name)
            cn.genericsPlaceHolder = true
            cn.redirect = redirect
            if (bounds != null || decl != null) {
                def gt = new GenericsType(cn, bounds, null)
                gt.placeholder = true
                if (decl != null) gt.genericDeclaration = decl
                cn.genericsTypes = [gt] as GenericsType[]
            }
            cn
        }

        // Unbounded placeholder (with and without genericsTypes)
        ClassNode bareT = makePlaceholder('T', OBJECT_TYPE)
        assert lowestUpperBound(bareT, bareT) == bareT
        assert lowestUpperBound(bareT, STRING_TYPE) == OBJECT_TYPE
        assert lowestUpperBound(STRING_TYPE, bareT) == OBJECT_TYPE

        // Distinct shadowed type variables with same name must not collapse to a placeholder
        ClassNode owner1 = new ClassNode('Owner1', 0, OBJECT_TYPE)
        ClassNode owner2 = new ClassNode('Owner2', 0, OBJECT_TYPE)
        ClassNode t1 = makePlaceholder('T', make(ClassA), [make(ClassA)] as ClassNode[], owner1)
        ClassNode t2 = makePlaceholder('T', make(ClassA), [make(ClassA)] as ClassNode[], owner2)
        owner1.genericsTypes = t1.genericsTypes
        owner2.genericsTypes = t2.genericsTypes
        ClassNode shadowedLub = lowestUpperBound(t1, t2)
        assert !shadowedLub.genericsPlaceHolder
        assert shadowedLub == make(ClassA)

        // Single-bounded class/interface/array placeholders do not collapse concrete subtypes into T
        ClassNode boundedClassLub = lowestUpperBound(t1, make(ClassA1))
        assert !boundedClassLub.genericsPlaceHolder && boundedClassLub == make(ClassA)
        ClassNode boundedClassLubRev = lowestUpperBound(make(ClassA1), t1)
        assert !boundedClassLubRev.genericsPlaceHolder && boundedClassLubRev == make(ClassA)
        ClassNode arrLub = lowestUpperBound(t1.makeArray(), make(ClassA1).makeArray())
        assert arrLub.isArray() && !arrLub.componentType.genericsPlaceHolder && arrLub.componentType == make(ClassA)
        ClassNode sameArrLub = lowestUpperBound(t1.makeArray(), t1.makeArray())
        assert sameArrLub.isArray() && sameArrLub.componentType == t1

        // Subtype chain resolved via MethodNode declaration: V extends U, U extends T, S2 extends T
        MethodNode methodDecl = new MethodNode('m', 0, VOID_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, null)
        ClassNode mT = makePlaceholder('T', make(ClassA), [make(ClassA)] as ClassNode[], methodDecl)
        ClassNode mU = makePlaceholder('U', make(ClassA), [mT] as ClassNode[], methodDecl)
        ClassNode mV = makePlaceholder('V', make(ClassA), [mU] as ClassNode[], methodDecl)
        ClassNode mS2 = makePlaceholder('S2', make(ClassA), [mT] as ClassNode[], methodDecl)
        methodDecl.genericsTypes = [mT.genericsTypes[0], mU.genericsTypes[0], mV.genericsTypes[0], mS2.genericsTypes[0]] as GenericsType[]
        // Usage-site copies without upperBounds on their own GenericsType resolve through genericDeclaration
        ClassNode useV = makePlaceholder('V', make(ClassA), null, methodDecl)
        ClassNode useS2 = makePlaceholder('S2', make(ClassA), null, methodDecl)
        assert lowestUpperBound(useV, mT) == mT
        assert lowestUpperBound(mT, useV) == mT
        assert lowestUpperBound(useV, useS2) == mT

        // Multi-bounded placeholders: class + interface, interface + interface, LUB base, interface base, primitive, placeholder other
        ClassNode multiCI = makePlaceholder('CI', make(ClassA), [make(ClassA), make(InterfaceA)] as ClassNode[])
        ClassNode multiII = makePlaceholder('II', make(InterfaceA), [make(InterfaceA), make(InterfaceB)] as ClassNode[])
        ClassNode multiSer = makePlaceholder('MS', make(Exception), [make(Exception), make(InterfaceA)] as ClassNode[])
        ClassNode multiArrList = makePlaceholder('AL', make(ArrayList), [make(ArrayList), make(InterfaceA)] as ClassNode[])
        ClassNode multiObjSer = makePlaceholder('OS', OBJECT_TYPE, [OBJECT_TYPE, SERIALIZABLE_TYPE] as ClassNode[])

        assert lowestUpperBound(multiCI, make(ClassA1)) == make(ClassA)
        assert lowestUpperBound(multiCI, make(InterfaceA)) == make(InterfaceA)
        assert lowestUpperBound(multiII, make(InterfaceCAB)) instanceof LowestUpperBoundClassNode
        assert lowestUpperBound(multiII, make(InterfaceA)) == make(InterfaceA)
        assert lowestUpperBound(multiII, STRING_TYPE) == OBJECT_TYPE
        // baseLub is an interface (Serializable) with single common interface
        assert lowestUpperBound(multiSer, make(AtomicBoolean)) == SERIALIZABLE_TYPE
        // baseLub is an interface (Serializable) combined with an additional shared interface (InterfaceA)
        ClassNode multiSerIface = makePlaceholder('MSI', make(ClassB1_Serializable), [make(ClassB1_Serializable), make(InterfaceA)] as ClassNode[])
        ClassNode serAndIface = lowestUpperBound(multiSer, multiSerIface)
        assert serAndIface instanceof LowestUpperBoundClassNode && serAndIface.interfaces.contains(SERIALIZABLE_TYPE) && serAndIface.interfaces.contains(make(InterfaceA))
        // baseLub is a LowestUpperBoundClassNode (AbstractList & Serializable & Cloneable)
        ClassNode lubBase = lowestUpperBound(multiArrList, make(LinkedList))
        assert lubBase instanceof LowestUpperBoundClassNode && lubBase.superClass == make(AbstractList)
        // primitive operand in collectInterfaces
        assert lowestUpperBound(multiObjSer, int_TYPE) == SERIALIZABLE_TYPE
        // placeholder operands (multi-bound + unbounded) in collectInterfaces
        assert lowestUpperBound(multiCI, bareT) == OBJECT_TYPE
        ClassNode multiCI2 = makePlaceholder('CI2', make(ClassA), [make(ClassA), make(InterfaceA)] as ClassNode[])
        ClassNode bothMulti = lowestUpperBound(multiCI, multiCI2)
        assert bothMulti instanceof LowestUpperBoundClassNode && bothMulti.superClass == make(ClassA) && bothMulti.interfaces.contains(make(InterfaceA))

        // Cyclic placeholder terminates cleanly in both LUB and collectInterfaces
        ClassNode cycA = makeWithoutCaching('CycA')
        cycA.genericsPlaceHolder = true
        cycA.redirect = OBJECT_TYPE
        ClassNode cycB = makeWithoutCaching('CycB')
        cycB.genericsPlaceHolder = true
        cycB.redirect = OBJECT_TYPE
        def gtCycA = new GenericsType(cycA, [cycB] as ClassNode[], null).tap { placeholder = true }
        def gtCycB = new GenericsType(cycB, [cycA] as ClassNode[], null).tap { placeholder = true }
        cycA.genericsTypes = [gtCycA] as GenericsType[]
        cycB.genericsTypes = [gtCycB] as GenericsType[]
        assert lowestUpperBound(cycA, cycB) == OBJECT_TYPE
        assert lowestUpperBound(multiCI, cycA) == OBJECT_TYPE
    }

    // ---------- Classes and Interfaces used in this unit test ----------------

    private static interface InterfaceA {}
    private static interface InterfaceB {}
    private static interface InterfaceE {}
    private static interface InterfaceCA extends InterfaceA {}
    private static interface InterfaceDA extends InterfaceA {}
    private static interface InterfaceCCA extends InterfaceCA {}
    private static interface InterfaceDDA extends InterfaceDA {}
    private static interface InterfaceCAB extends InterfaceA, InterfaceB {}
    private static interface InterfaceDAB extends InterfaceA, InterfaceB {}
    private static interface InterfaceDABE extends InterfaceA, InterfaceB, InterfaceE {}

    private static class ClassA {}
    private static class ClassB {}
    private static class ClassA1 extends ClassA {}
    private static class ClassB1 extends ClassB {}
    private static class ClassA1_Serializable extends ClassA implements Serializable {}
    private static class ClassB1_Serializable extends ClassB implements Serializable {}

    private static class Top {}
    private static class BottomA extends Top implements Serializable {}
    private static class BottomB extends Top implements Serializable {}

    private static class PTop<E> {}
    private static class PTopInt extends PTop<Integer> implements Serializable {}
    private static class PTopLong extends PTop<Long  > implements Serializable {}

    private static class Pair<L,R> implements Map.Entry<L,R>, Comparable<Pair<L,R>>, Serializable {
        public final L left
        public final R right
        private Pair(final L left, final R right) {
            this.left = left
            this.right = right
        }
        static <L, R> Pair<L, R> of(final L left, final R right) {
            return new Pair<>(left, right)
        }
        L getKey() { left }
        R getValue() { right }
        R setValue(R value) { right }
        int compareTo(Pair<L,R> that) { 0 }
    }
}
