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
package org.apache.groovy.parser.antlr4;

import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.ModifierNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.EmptyStatement;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.ErrorCollector;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.SyntaxErrorMessage;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.apache.groovy.parser.antlr4.GroovyParser.ABSTRACT;
import static org.apache.groovy.parser.antlr4.GroovyParser.DEF;
import static org.apache.groovy.parser.antlr4.GroovyParser.FINAL;
import static org.apache.groovy.parser.antlr4.GroovyParser.NATIVE;
import static org.apache.groovy.parser.antlr4.GroovyParser.PRIVATE;
import static org.apache.groovy.parser.antlr4.GroovyParser.PROTECTED;
import static org.apache.groovy.parser.antlr4.GroovyParser.PUBLIC;
import static org.apache.groovy.parser.antlr4.GroovyParser.STATIC;
import static org.apache.groovy.parser.antlr4.GroovyParser.SYNCHRONIZED;
import static org.apache.groovy.parser.antlr4.GroovyParser.VOLATILE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ModifierManager}.
 */
final class ModifierManagerTest {

    @Test
    void validatesEmptySingleSmallAndLargeModifierLists() {
        AstBuilder astBuilder = newAstBuilder();

        ModifierManager empty = new ModifierManager(astBuilder, Collections.emptyList());
        assertEquals(0, empty.getModifierCount());

        ModifierManager single = new ModifierManager(astBuilder, List.of(mod(PUBLIC, "public")));
        assertEquals(1, single.getModifierCount());

        // Small list (<= 8) with repeatable annotations and distinct modifiers
        List<ModifierNode> small = List.of(
                ann("A"), ann("A"), mod(PUBLIC, "public"), mod(STATIC, "static"), mod(FINAL, "final")
        );
        ModifierManager smallManager = new ModifierManager(astBuilder, small);
        assertEquals(5, smallManager.getModifierCount());

        // Large list (> 8) exercises HashSet-backed validation including duplicate repeatable annotations
        List<ModifierNode> large = new ArrayList<>();
        ModifierNode sharedAnn = ann("RepeatableAnn");
        large.add(sharedAnn);
        large.add(sharedAnn);
        for (int i = 0; i < 4; i++) {
            large.add(ann("Ann" + i));
        }
        large.add(mod(PUBLIC, "public"));
        large.add(mod(STATIC, "static"));
        large.add(mod(FINAL, "final"));
        large.add(mod(SYNCHRONIZED, "synchronized"));
        ModifierManager largeManager = new ModifierManager(astBuilder, large);
        assertEquals(10, largeManager.getModifierCount());
    }

    @Test
    void rejectsDuplicateModifiersAndMultipleVisibilitiesInSmallAndLargeLists() {
        AstBuilder astBuilder = newAstBuilder();

        // Small list duplicates
        CompilationFailedException smallDup = assertThrows(CompilationFailedException.class,
                () -> new ModifierManager(astBuilder, List.of(mod(STATIC, "static"), mod(STATIC, "static"))));
        assertTrue(lastSyntaxError(smallDup).contains("Cannot repeat modifier 'static'"));

        CompilationFailedException smallVis = assertThrows(CompilationFailedException.class,
                () -> new ModifierManager(astBuilder, List.of(mod(PUBLIC, "public"), mod(PRIVATE, "private"))));
        assertTrue(lastSyntaxError(smallVis).contains("access scope has already been defined"));

        // Large list (> 8) duplicate non-repeatable modifier
        List<ModifierNode> largeDup = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            largeDup.add(ann("Ann" + i));
        }
        largeDup.add(mod(FINAL, "final"));
        largeDup.add(mod(FINAL, "final"));
        CompilationFailedException largeDupEx = assertThrows(CompilationFailedException.class,
                () -> new ModifierManager(astBuilder, largeDup));
        assertTrue(lastSyntaxError(largeDupEx).contains("Cannot repeat modifier 'final'"));

        // Large list (> 8) duplicate visibility modifier
        List<ModifierNode> largeVis = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            largeVis.add(ann("Ann" + i));
        }
        largeVis.add(mod(PUBLIC, "public"));
        largeVis.add(mod(PROTECTED, "protected"));
        CompilationFailedException largeVisEx = assertThrows(CompilationFailedException.class,
                () -> new ModifierManager(astBuilder, largeVis));
        assertTrue(lastSyntaxError(largeVisEx).contains("access scope has already been defined"));
    }

    @Test
    void validatesMethodAndConstructorRestrictions() {
        AstBuilder astBuilder = newAstBuilder();
        MethodNode method = new MethodNode("foo", Opcodes.ACC_PUBLIC, ClassHelper.VOID_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE);
        ConstructorNode ctor = new ConstructorNode(Opcodes.ACC_PUBLIC, EmptyStatement.INSTANCE);

        new ModifierManager(astBuilder, List.of(mod(PUBLIC, "public"), mod(STATIC, "static"))).validate(method);
        CompilationFailedException volatileMethod = assertThrows(CompilationFailedException.class,
                () -> new ModifierManager(astBuilder, List.of(mod(PUBLIC, "public"), mod(VOLATILE, "volatile"))).validate(method));
        assertTrue(lastSyntaxError(volatileMethod).contains("not allowed on a method"));

        new ModifierManager(astBuilder, List.of(mod(PUBLIC, "public"))).validate(ctor);
        for (ModifierNode illegal : List.of(
                mod(STATIC, "static"),
                mod(FINAL, "final"),
                mod(ABSTRACT, "abstract"),
                mod(NATIVE, "native"))) {
            CompilationFailedException ex = assertThrows(CompilationFailedException.class,
                    () -> new ModifierManager(astBuilder, List.of(illegal)).validate(ctor));
            assertTrue(lastSyntaxError(ex).contains("not allowed on a constructor"));
        }
    }

    @Test
    void computesOpcodesQueriesAndAppliesModifiersToAstNodes() {
        AstBuilder astBuilder = newAstBuilder();

        ModifierManager noVis = new ModifierManager(astBuilder, List.of(mod(FINAL, "final"), mod(DEF, "def")));
        assertEquals(Opcodes.ACC_FINAL | Opcodes.ACC_PUBLIC | Opcodes.ACC_SYNTHETIC, noVis.getClassModifiersOpValue());
        assertEquals(Opcodes.ACC_FINAL | Opcodes.ACC_PUBLIC, noVis.getClassMemberModifiersOpValue());
        assertTrue(noVis.getAnnotations().isEmpty());
        assertFalse(noVis.containsAnnotations());
        assertFalse(noVis.containsVisibilityModifier());
        assertTrue(noVis.containsNonVisibilityModifier());
        assertTrue(noVis.containsAny(STATIC, FINAL));
        assertFalse(noVis.containsAny(STATIC, ABSTRACT));
        assertEquals(Optional.of(mod(FINAL, "final")), noVis.get(FINAL));
        assertTrue(noVis.get(STATIC).isEmpty());

        ModifierNode a1 = ann("First");
        ModifierNode a2 = ann("Second");
        ModifierManager withVisAndAnns = new ModifierManager(astBuilder, List.of(a1, mod(PRIVATE, "private"), mod(STATIC, "static"), a2));
        assertEquals(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, withVisAndAnns.getClassModifiersOpValue());
        assertEquals(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, withVisAndAnns.getClassMemberModifiersOpValue());
        assertEquals(List.of(a1.getAnnotationNode(), a2.getAnnotationNode()), withVisAndAnns.getAnnotations());
        assertTrue(withVisAndAnns.containsAnnotations());
        assertTrue(withVisAndAnns.containsVisibilityModifier());
        assertTrue(withVisAndAnns.containsNonVisibilityModifier());

        ModifierManager onlyVis = new ModifierManager(astBuilder, List.of(mod(PROTECTED, "protected")));
        assertFalse(onlyVis.containsNonVisibilityModifier());

        // processParameter
        Parameter param = new Parameter(ClassHelper.OBJECT_TYPE, "p");
        param.setModifiers(Opcodes.ACC_FINAL);
        assertSame(param, withVisAndAnns.processParameter(param));
        assertEquals(Opcodes.ACC_FINAL | Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, param.getModifiers());
        assertEquals(2, param.getAnnotations().size());

        // clearVisibilityModifiers and processMethodNode (with & without visibility replacement)
        assertEquals(Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                withVisAndAnns.clearVisibilityModifiers(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED | Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL));

        MethodNode mn = new MethodNode("m", Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL, ClassHelper.VOID_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE);
        assertSame(mn, withVisAndAnns.processMethodNode(mn));
        assertEquals(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL, mn.getModifiers());
        assertEquals(2, mn.getAnnotations().size());

        MethodNode mn2 = new MethodNode("m2", Opcodes.ACC_PROTECTED, ClassHelper.VOID_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE);
        assertSame(mn2, noVis.processMethodNode(mn2));
        assertEquals(Opcodes.ACC_PROTECTED | Opcodes.ACC_FINAL, mn2.getModifiers());

        // processVariableExpression ignores annotations
        VariableExpression ve = new VariableExpression("x");
        assertSame(ve, withVisAndAnns.processVariableExpression(ve));
        assertEquals(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, ve.getModifiers());

        // attachAnnotations attaches only annotations
        ClassNode cn = new ClassNode("Target", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);
        assertSame(cn, withVisAndAnns.attachAnnotations(cn));
        assertEquals(2, cn.getAnnotations().size());
        assertEquals(Opcodes.ACC_PUBLIC, cn.getModifiers());

        // Empty (0-element) and single-element (annotation vs keyword) fast paths
        ModifierManager empty = new ModifierManager(astBuilder, Collections.emptyList());
        assertTrue(empty.getAnnotations().isEmpty());
        assertTrue(empty.get(PUBLIC).isEmpty());
        assertFalse(empty.containsAnnotations());
        assertFalse(empty.containsVisibilityModifier());
        assertFalse(empty.containsNonVisibilityModifier());
        assertFalse(empty.containsAny(PUBLIC, STATIC));
        empty.validate(mn);
        assertSame(param, empty.processParameter(param));
        assertSame(mn, empty.processMethodNode(mn));
        assertSame(ve, empty.processVariableExpression(ve));
        assertSame(cn, empty.attachAnnotations(cn));

        ModifierManager singleAnn = new ModifierManager(astBuilder, List.of(a1));
        assertEquals(List.of(a1.getAnnotationNode()), singleAnn.getAnnotations());
        assertTrue(singleAnn.containsAnnotations());
        assertFalse(singleAnn.containsVisibilityModifier());
        assertTrue(singleAnn.get(PUBLIC).isEmpty());

        assertTrue(onlyVis.getAnnotations().isEmpty());
        assertEquals(Optional.of(mod(PROTECTED, "protected")), onlyVis.get(PROTECTED));
        assertTrue(onlyVis.get(PUBLIC).isEmpty());
        assertTrue(onlyVis.containsAny(PROTECTED));
        assertFalse(onlyVis.containsAny(STATIC));
    }

    private static AstBuilder newAstBuilder() {
        CompilerConfiguration config = new CompilerConfiguration();
        config.getOptimizationOptions().put(CompilerConfiguration.ERROR_RECOVERY, true);
        SourceUnit su = new SourceUnit("ModifierManagerTest.groovy", "", config, null, new ErrorCollector(config));
        return new AstBuilder(su, false, false);
    }

    private static String lastSyntaxError(CompilationFailedException ex) {
        return ((SyntaxErrorMessage) ex.getUnit().getErrorCollector().getLastError()).getCause().getMessage();
    }

    private static ModifierNode mod(int type, String text) {
        return new ModifierNode(type, text);
    }

    private static ModifierNode ann(String name) {
        return new ModifierNode(new AnnotationNode(ClassHelper.make(name)), "@" + name);
    }
}
