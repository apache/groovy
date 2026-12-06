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
package org.codehaus.groovy.tools.stubgenerator

final class Groovy12852 extends StringSourcesStubTestCase {

    @Override
    Map<String, String> provideSources() {
        [
            'foo/Base.groovy': '''
                package foo

                class Base {
                    String shared
                }
            ''',
            'foo/Child.groovy': '''
                package foo

                class Child extends Base {
                    String own
                }
            ''',
            'foo/PojoBase.groovy': '''
                package foo

                import groovy.transform.CompileStatic
                import groovy.transform.stc.POJO

                @CompileStatic
                @POJO
                class PojoBase {
                    String baseProp
                }
            ''',
            'foo/GroovyChildOfPojo.groovy': '''
                package foo

                class GroovyChildOfPojo extends PojoBase {
                    String childProp
                }
            ''',
            'foo/PojoMid.groovy': '''
                package foo

                import groovy.transform.CompileStatic
                import groovy.transform.stc.POJO

                @CompileStatic
                @POJO
                class PojoMid extends Base {
                }
            ''',
            'foo/Chain.groovy': '''
                package foo

                class Chain extends PojoMid {
                }
            ''',
            'foo/Outer.groovy': '''
                package foo

                class Outer {
                    static class In extends Outer {
                    }
                }
            ''',
            'foo/AbstractPojoGO.groovy': '''
                package foo

                import groovy.transform.CompileStatic
                import groovy.transform.stc.POJO

                @CompileStatic
                @POJO
                abstract class AbstractPojoGO implements GroovyObject {
                }
            ''',
            'foo/KidOfAbstractPojoGO.groovy': '''
                package foo

                class KidOfAbstractPojoGO extends AbstractPojoGO {
                }
            ''',
            'foo/HalfPojoGO.groovy': '''
                package foo

                import groovy.transform.CompileStatic
                import groovy.transform.stc.POJO

                @CompileStatic
                @POJO
                abstract class HalfPojoGO implements GroovyObject {
                    MetaClass getMetaClass() {
                        GroovySystem.metaClassRegistry.getMetaClass(HalfPojoGO)
                    }
                }
            ''',
            'foo/KidOfHalfPojoGO.groovy': '''
                package foo

                class KidOfHalfPojoGO extends HalfPojoGO {
                }
            ''',
            'foo/HelperName.groovy': '''
                package foo

                class HelperBase {
                    public static final int $staticClassInfo = 7
                }

                class HelperUser extends HelperBase {
                    public static final int N = HelperUser.$staticClassInfo
                }
            ''',
            'foo/PackageScopeFields.groovy': '''
                package foo

                import groovy.transform.PackageScope
                import groovy.transform.PackageScopeTarget

                @PackageScope(PackageScopeTarget.FIELDS)
                class PackageScopeFields {
                    String name
                }
            ''',
            'foo/JavaUser.java': '''
                package foo;

                public class JavaUser {
                    public static groovy.lang.MetaClass metaOf(Child child) {
                        return child.getMetaClass();
                    }

                    public static groovy.lang.MetaClass metaOfPojoChild(GroovyChildOfPojo child) {
                        return child.getMetaClass();
                    }

                    public static groovy.lang.MetaClass metaOfChain(Chain chain) {
                        return chain.getMetaClass();
                    }

                    public static groovy.lang.MetaClass metaOfInner(Outer.In inner) {
                        return inner.getMetaClass();
                    }

                    public static groovy.lang.MetaClass metaOfKid(KidOfAbstractPojoGO kid) {
                        return kid.getMetaClass();
                    }

                    public static groovy.lang.MetaClass metaOfHalfKid(KidOfHalfPojoGO kid) {
                        return kid.getMetaClass();
                    }

                    public static boolean isHelperConstant(int value) {
                        switch (value) {
                            case HelperUser.N: return true;
                            default: return false;
                        }
                    }
                }
            '''
        ]
    }

    @Override
    void verifyStubs() {
        // Base implements GroovyObject and declares getMetaClass/setMetaClass
        String baseStub = stubJavaSourceFor('foo.Base')
        assert baseStub.contains('groovy.lang.GroovyObject')
        assert baseStub.contains('getMetaClass()')
        assert baseStub.contains('setMetaClass(')

        // Child extends a Groovy superclass in the same compilation unit:
        // its stub must not re-declare implements GroovyObject or getMetaClass/setMetaClass
        String childStub = stubJavaSourceFor('foo.Child')
        assert !childStub.contains('groovy.lang.GroovyObject')
        assert !childStub.contains('getMetaClass()')
        assert !childStub.contains('setMetaClass(')

        // GroovyChildOfPojo extends a @POJO @CompileStatic superclass, so it still implements GroovyObject
        String pojoChildStub = stubJavaSourceFor('foo.GroovyChildOfPojo')
        assert pojoChildStub.contains('groovy.lang.GroovyObject')
        assert pojoChildStub.contains('getMetaClass()')
        assert pojoChildStub.contains('setMetaClass(')

        // Chain inherits GroovyObject from Base through the @POJO @CompileStatic PojoMid
        String chainStub = stubJavaSourceFor('foo.Chain')
        assert !chainStub.contains('groovy.lang.GroovyObject')
        assert !chainStub.contains('getMetaClass()')
        assert !chainStub.contains('setMetaClass(')

        // Outer.In extends its outer class: only Outer itself declares GroovyObject and its methods
        String outerStub = stubJavaSourceFor('foo.Outer')
        assert outerStub.count('groovy.lang.GroovyObject') == 1
        assert outerStub.count('getMetaClass()') == 1
        assert outerStub.count('setMetaClass(') == 1

        // a @POJO @CompileStatic base implements GroovyObject without one or both accessors,
        // so its Groovy subclass declares the missing ones, as in the compiled class
        String kidStub = stubJavaSourceFor('foo.KidOfAbstractPojoGO')
        assert !kidStub.contains('groovy.lang.GroovyObject')
        assert kidStub.contains('getMetaClass()')
        assert kidStub.contains('setMetaClass(')
        String halfKidStub = stubJavaSourceFor('foo.KidOfHalfPojoGO')
        assert !halfKidStub.contains('groovy.lang.GroovyObject')
        assert !halfKidStub.contains('getMetaClass()')
        assert halfKidStub.contains('setMetaClass(')

        // the constant is read from HelperBase, not from the ClassInfo field the stub Verifier adds to HelperUser
        assert stubJavaSourceFor('foo.HelperUser').contains('N = 7;')

        // class-level @PackageScope(FIELDS) exposes the source fields, not the fields the stub Verifier adds
        String packageScopeStub = stubJavaSourceFor('foo.PackageScopeFields')
        assert packageScopeStub.contains('java.lang.String name;')
        assert !packageScopeStub.contains('$staticClassInfo')
        assert !packageScopeStub.contains('__$stMC')
        assert !packageScopeStub.contains('metaClass;')

        // Compiled bytecode must not have duplicate $staticClassInfo$ or dead metaClass field on Child
        Class<?> baseClass = loader.loadClass('foo.Base')
        Set<String> baseFields = baseClass.declaredFields*.name as Set
        assert baseFields.contains('$staticClassInfo')
        assert !baseFields.contains('$staticClassInfo$')
        assert baseFields.contains('metaClass')

        Class<?> childClass = loader.loadClass('foo.Child')
        Set<String> childFields = childClass.declaredFields*.name as Set
        assert childFields.contains('$staticClassInfo')
        assert !childFields.contains('$staticClassInfo$')
        assert !childFields.contains('metaClass')

        Class<?> chainClass = loader.loadClass('foo.Chain')
        Set<String> chainFields = chainClass.declaredFields*.name as Set
        assert chainFields.contains('$staticClassInfo')
        assert !chainFields.contains('$staticClassInfo$')
        assert !chainFields.contains('metaClass')

        Class<?> innerClass = loader.loadClass('foo.Outer$In')
        Set<String> innerFields = innerClass.declaredFields*.name as Set
        assert innerFields.contains('$staticClassInfo')
        assert !innerFields.contains('$staticClassInfo$')
        assert !innerFields.contains('metaClass')

        Class<?> javaUser = loader.loadClass('foo.JavaUser')
        assert javaUser.metaOf(childClass.getDeclaredConstructor().newInstance()) != null
        Class<?> pojoChildClass = loader.loadClass('foo.GroovyChildOfPojo')
        assert javaUser.metaOfPojoChild(pojoChildClass.getDeclaredConstructor().newInstance()) != null
        assert javaUser.metaOfChain(chainClass.getDeclaredConstructor().newInstance()) != null
        assert javaUser.metaOfInner(innerClass.getDeclaredConstructor().newInstance()) != null

        Class<?> kidClass = loader.loadClass('foo.KidOfAbstractPojoGO')
        assert kidClass.declaredMethods*.name.toSet().containsAll(['getMetaClass', 'setMetaClass'])
        assert javaUser.metaOfKid(kidClass.getDeclaredConstructor().newInstance()) != null
        Class<?> halfKidClass = loader.loadClass('foo.KidOfHalfPojoGO')
        assert !('getMetaClass' in halfKidClass.declaredMethods*.name)
        assert 'setMetaClass' in halfKidClass.declaredMethods*.name
        assert javaUser.metaOfHalfKid(halfKidClass.getDeclaredConstructor().newInstance()) != null

        assert javaUser.isHelperConstant(7)
    }
}
