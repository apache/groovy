/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements. See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership. The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License. You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied. See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package groovy.transform.stc

import org.codehaus.groovy.control.CompilationUnit
import org.codehaus.groovy.control.Phases
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.tree.ClassNode
import org.objectweb.asm.tree.FieldInsnNode
import org.objectweb.asm.tree.InvokeDynamicInsnNode
import org.objectweb.asm.tree.MethodInsnNode
import org.objectweb.asm.tree.TypeInsnNode


/**
 * Unit tests for POJO marker interface handling
 */

import static groovy.test.GroovyAssert.assertScript
import static groovy.test.GroovyAssert.shouldFail

class POJOTest {

    @Test
    void testDelegateWithPOJO() {
        assertScript '''
            import groovy.transform.*
            import groovy.transform.stc.POJO

            @CompileStatic
            @POJO
            class Foo {
                @Delegate List foo = ['bar']
            }

            def foo = new Foo()
            foo.add('baz')
            assert foo.size() == 2
            assert !(foo instanceof GroovyObject)
        '''
    }

    // GROOVY-10691
    @Test
    void testInnerClassWithPOJO() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            class Outer {
              static String prop = 'SomeProp'
              @CompileStatic @POJO
              static class Inner {
                  String lowerProp() {
                      prop.toLowerCase()
                  }
              }
              static main(args) {
                  def inner = new Inner()
                  assert inner.lowerProp() == 'someprop'
                  assert inner !instanceof GroovyObject
                  assert Inner.superclass == Object
                  assert Inner.methods.size() == 1 + Object.methods.size()
              }
            }
        '''
    }

    /**
     * Returns the Groovy runtime types that the code of the classes compiled from the given
     * source refers to: owners of called methods and accessed fields, instantiated or cast
     * types, and bootstrap methods of invokedynamic instructions.
     */
    private static Set<String> runtimeReferences(String source) {
        def unit = new CompilationUnit()
        unit.addSource('Probe.groovy', source)
        unit.compile(Phases.CLASS_GENERATION)
        Set<String> references = new TreeSet<>()
        for (compiled in unit.classes) {
            def classNode = new ClassNode()
            new ClassReader(compiled.bytes).accept(classNode, 0)
            for (method in classNode.methods) {
                for (insn in method.instructions) {
                    String type = switch (insn) {
                        case MethodInsnNode -> insn.owner
                        case FieldInsnNode -> insn.owner
                        case TypeInsnNode -> insn.desc
                        case InvokeDynamicInsnNode -> insn.bsm.owner
                        default -> null
                    }
                    if (type != null && (type.startsWith('org/codehaus/groovy/') || type.startsWith('org/apache/groovy/') || type.startsWith('groovy/'))) {
                        references << "${compiled.name}.${method.name}: $type".toString()
                    }
                }
            }
        }
        references
    }

    // GROOVY-12864
    @Test
    void testEnumWithPOJONeedsNoRuntime() {
        assert runtimeReferences('''
            import groovy.transform.CompileStatic
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            enum Color { RED, GREEN, BLUE }
        ''').isEmpty()
    }

    // GROOVY-12864
    @Test
    void testEnumWithPOJO() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.stc.POJO

            @CompileStatic @POJO
            enum Color { RED, GREEN, BLUE }

            assert Color.RED.next() == Color.GREEN
            assert Color.BLUE.next() == Color.RED
            assert Color.RED.previous() == Color.BLUE
            assert Color.GREEN.previous() == Color.RED
            assert Color.values() == [Color.RED, Color.GREEN, Color.BLUE] as Color[]
            assert !Color.values().is(Color.values())
            assert Color.valueOf('GREEN') == Color.GREEN
            assert (Color.RED..Color.BLUE).toList() == [Color.RED, Color.GREEN, Color.BLUE]
            assert Color.RED !instanceof GroovyObject
        '''
    }

    // GROOVY-12863
    @Test
    void testEqualsHashCodeAndToStringWithPOJONeedNoRuntime() {
        assert runtimeReferences('''
            import groovy.transform.CompileStatic
            import groovy.transform.EqualsAndHashCode
            import groovy.transform.ToString
            import groovy.transform.stc.POJO

            @CompileStatic @POJO @EqualsAndHashCode @ToString
            class Point {
                String label
                int x
                long y
            }
        ''').isEmpty()
    }

    // GROOVY-12864
    @Test
    void testNamedArgumentKeysWithPOJO() {
        assertScript '''
            import groovy.transform.CompileStatic
            import groovy.transform.MapConstructor
            import groovy.transform.stc.POJO

            @CompileStatic @POJO @MapConstructor
            class Named {
                String name
            }

            assert new Named(name: 'n').name == 'n'
            def key = 'name'
            new Named([("$key".toString()): 'n'])
            new Named([("$key"): 'n'])
        '''
        def err = shouldFail IllegalArgumentException, '''
            import groovy.transform.CompileStatic
            import groovy.transform.MapConstructor
            import groovy.transform.stc.POJO

            @CompileStatic @POJO @MapConstructor
            class Named {
                String name
            }

            new Named([(1): 'n'])
        '''
        assert err.message == 'Unknown named argument: 1'
    }
}
