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

import groovy.lang.Groovydoc;
import groovy.lang.groovydoc.GroovydocHolder;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.tree.TerminalNodeImpl;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.ModuleNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.stmt.EmptyStatement;
import org.codehaus.groovy.control.CompilationUnit;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.Phases;
import org.codehaus.groovy.control.SourceUnit;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GroovydocManager}.
 */
final class GroovydocManagerTest {

    @Test
    void disabledManagerAndNullArgumentsAreNoOps() {
        ClassNode classNode = new ClassNode("Dummy", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);
        GroovyParser.GroovyParserRuleContext ctx = new GroovyParser.GroovyParserRuleContext();

        new GroovydocManager(false, false).handle(classNode, ctx);
        assertNull(classNode.getNodeMetaData(GroovydocManager.DOC_COMMENT));

        GroovydocManager enabled = new GroovydocManager(true, true);
        enabled.handle(null, ctx);
        enabled.handle(classNode, null);
        assertNull(classNode.getNodeMetaData(GroovydocManager.DOC_COMMENT));
    }

    @Test
    void classBodyContextAndRootContextHaveNoDocComment() {
        ClassNode classNode = new ClassNode("Dummy", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);
        GroovydocManager manager = new GroovydocManager(true, true);

        GroovyParser.ClassBodyContext classBody = new GroovyParser.ClassBodyContext(null, 0);
        manager.handle(classNode, classBody);
        assertNull(classNode.getNodeMetaData(GroovydocManager.DOC_COMMENT));

        GroovyParser.GroovyParserRuleContext root = new GroovyParser.GroovyParserRuleContext();
        manager.handle(classNode, root);
        assertNull(classNode.getNodeMetaData(GroovydocManager.DOC_COMMENT));
    }

    @Test
    void missingChildInParentThrowsGroovyBugError() {
        GroovydocManager manager = new GroovydocManager(true, false);
        ClassNode classNode = new ClassNode("Dummy", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);

        GroovyParser.GroovyParserRuleContext parentNullChildren = new GroovyParser.GroovyParserRuleContext();
        GroovyParser.GroovyParserRuleContext orphan1 = new GroovyParser.GroovyParserRuleContext(parentNullChildren, 0);
        assertThrows(GroovyBugError.class, () -> manager.handle(classNode, orphan1));

        GroovyParser.GroovyParserRuleContext parentOtherChild = new GroovyParser.GroovyParserRuleContext();
        parentOtherChild.children = new ArrayList<>();
        parentOtherChild.children.add(new TerminalNodeImpl(new CommonToken(GroovyParser.SEMI, ";")));
        GroovyParser.GroovyParserRuleContext orphan2 = new GroovyParser.GroovyParserRuleContext(parentOtherChild, 0);
        assertThrows(GroovyBugError.class, () -> manager.handle(classNode, orphan2));
    }

    @Test
    void backwardScanHandlesSiblingsNonDocCommentsSeparatorsAndRuntimeAnnotations() {
        String source = """
                /** class doc */
                class Sample {
                    /** first field doc */
                    int first
                    int second
                    /** blocked doc */
                    // line comment blocks previous groovydoc
                    int third
                    /**@ runtime method doc */
                    void run() {}
                    /** plain method doc */
                    void plain() {}
                }
                """;

        ModuleNode module = parseWithGroovydoc(source, true, true);
        ClassNode sample = module.getClasses().get(0);
        assertEquals("/** class doc */", docContent(sample));

        FieldNode first = sample.getField("first");
        FieldNode second = sample.getField("second");
        FieldNode third = sample.getField("third");
        assertEquals("/** first field doc */", docContent(first));
        assertNull(docContent(second));
        assertNull(docContent(third));

        MethodNode run = sample.getDeclaredMethod("run", Parameter.EMPTY_ARRAY);
        assertEquals("/**@ runtime method doc */", docContent(run));
        List<AnnotationNode> runAnnotations = run.getAnnotations(ClassHelper.make(Groovydoc.class));
        assertEquals(1, runAnnotations.size());
        assertEquals("/**@ runtime method doc */", runAnnotations.get(0).getMember("value").getText());

        MethodNode plain = sample.getDeclaredMethod("plain", Parameter.EMPTY_ARRAY);
        assertEquals("/** plain method doc */", docContent(plain));
        assertTrue(plain.getAnnotations(ClassHelper.make(Groovydoc.class)).isEmpty());
    }

    @Test
    void nonDocCommentWithoutEarlierSameTypeSiblingFallsBackToParent() {
        GroovydocManager manager = new GroovydocManager(true, false);

        GroovyParser.GroovyParserRuleContext grandParent = new GroovyParser.GroovyParserRuleContext();
        grandParent.children = new ArrayList<>();
        grandParent.children.add(nlToken("/** parent doc */"));

        GroovyParser.GroovyParserRuleContext parent = new GroovyParser.GroovyParserRuleContext(grandParent, 0);
        grandParent.children.add(parent);
        parent.children = new ArrayList<>();

        // Earlier doc comment is shadowed by a non-doc comment directly preceding target
        parent.children.add(nlToken("/** shadowed doc */"));
        parent.children.add(nlToken("// non-doc blocker"));
        parent.children.add(nlToken(" \t\f\u000B\r\n"));

        GroovyParser.GroovyParserRuleContext target = new GroovyParser.GroovyParserRuleContext(parent, 0);
        parent.children.add(target);

        ClassNode classNode = new ClassNode("Target", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);
        manager.handle(classNode, target);
        assertEquals("/** parent doc */", docContent(classNode));
    }

    @Test
    void sepContextHandlesMixedTokensWhitespaceEmptyNullAndMissingChildren() {
        GroovydocManager manager = new GroovydocManager(true, false);

        // SepContext containing doc comment followed by whitespace-only NL, null-text NL, and SEMI
        GroovyParser.GroovyParserRuleContext parent = new GroovyParser.GroovyParserRuleContext();
        parent.children = new ArrayList<>();

        GroovyParser.SepContext sepWithDoc = new GroovyParser.SepContext(parent, 0);
        sepWithDoc.children = new ArrayList<>();
        sepWithDoc.children.add(nlToken("/** sep doc */"));
        sepWithDoc.children.add(nlToken(" \t\r\n\f\u000B"));
        sepWithDoc.children.add(new TerminalNodeImpl(new CommonToken(GroovyParser.NL, null)));
        sepWithDoc.children.add(new TerminalNodeImpl(new CommonToken(GroovyParser.SEMI, ";")));
        parent.children.add(sepWithDoc);

        // Empty SepContext with children == null should be safely skipped
        GroovyParser.SepContext emptySep = new GroovyParser.SepContext(parent, 0);
        parent.children.add(emptySep);

        GroovyParser.GroovyParserRuleContext target = new GroovyParser.GroovyParserRuleContext(parent, 0);
        parent.children.add(target);

        ClassNode classNode = new ClassNode("FromSep", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);
        manager.handle(classNode, target);
        assertEquals("/** sep doc */", docContent(classNode));

        // Empty-string NL text is treated as non-whitespace (not a doc comment), blocking earlier doc
        GroovyParser.GroovyParserRuleContext parentEmptyNl = new GroovyParser.GroovyParserRuleContext();
        parentEmptyNl.children = new ArrayList<>();
        parentEmptyNl.children.add(nlToken("/** blocked by empty NL */"));
        parentEmptyNl.children.add(nlToken(""));
        GroovyParser.GroovyParserRuleContext target2 = new GroovyParser.GroovyParserRuleContext(parentEmptyNl, 0);
        parentEmptyNl.children.add(target2);

        ClassNode blockedNode = new ClassNode("Blocked", Opcodes.ACC_PUBLIC, ClassHelper.OBJECT_TYPE);
        manager.handle(blockedNode, target2);
        assertNull(docContent(blockedNode));
    }

    @Test
    void runtimeOnlyAndNonHolderAstNodesAreHandledGracefully() {
        GroovyParser.GroovyParserRuleContext parent = new GroovyParser.GroovyParserRuleContext();
        parent.children = new ArrayList<>();
        parent.children.add(nlToken("/**@ runtime only */"));
        GroovyParser.GroovyParserRuleContext target = new GroovyParser.GroovyParserRuleContext(parent, 0);
        parent.children.add(target);

        // Runtime-only manager skips metadata attachment but adds @Groovydoc annotation
        MethodNode methodNode = new MethodNode("m", Opcodes.ACC_PUBLIC, ClassHelper.VOID_TYPE, Parameter.EMPTY_ARRAY, ClassNode.EMPTY_ARRAY, EmptyStatement.INSTANCE);
        new GroovydocManager(false, true).handle(methodNode, target);
        assertNull(methodNode.getNodeMetaData(GroovydocManager.DOC_COMMENT));
        assertEquals(1, methodNode.getAnnotations(ClassHelper.make(Groovydoc.class)).size());

        // Plain ASTNode implements neither GroovydocHolder nor AnnotatedNode
        ASTNode plainNode = new ASTNode();
        new GroovydocManager(true, true).handle(plainNode, target);
        assertNull(plainNode.getNodeMetaData(GroovydocManager.DOC_COMMENT));
    }

    @Test
    void directSepParsingPreservesDocCommentsAcrossSemicolons() {
        String source = "int a;\n/** doc after semi */\nclass C {}\n";
        GroovyLangLexer lexer = new GroovyLangLexer(CharStreams.fromString(source));
        GroovyLangParser parser = new GroovyLangParser(new CommonTokenStream(lexer));
        GroovyParser.CompilationUnitContext cu = parser.compilationUnit();
        assertNotNull(cu);

        ModuleNode module = parseWithGroovydoc(source, true, false);
        ClassNode c = module.getClasses().stream()
                .filter(cn -> "C".equals(cn.getName()))
                .findFirst()
                .orElseThrow();
        assertEquals("/** doc after semi */", docContent(c));

        // Standalone \r line terminators between Groovydoc and declaration are skipped as blank NL tokens
        ModuleNode bareCrModule = parseWithGroovydoc("/** bare CR doc */\rclass CrClass {}\r", true, false);
        ClassNode crClass = bareCrModule.getClasses().stream()
                .filter(cn -> "CrClass".equals(cn.getName()))
                .findFirst()
                .orElseThrow();
        assertEquals("/** bare CR doc */", docContent(crClass));
    }

    private static TerminalNodeImpl nlToken(String text) {
        return new TerminalNodeImpl(new CommonToken(GroovyParser.NL, text));
    }

    private static String docContent(GroovydocHolder<?> node) {
        var doc = node.getGroovydoc();
        return doc != null && doc.isPresent() ? doc.getContent() : null;
    }

    private static ModuleNode parseWithGroovydoc(String source, boolean groovydocEnabled, boolean runtimeGroovydocEnabled) {
        CompilerConfiguration config = new CompilerConfiguration();
        config.setOptimizationOptions(Map.of(
                CompilerConfiguration.GROOVYDOC, groovydocEnabled,
                CompilerConfiguration.RUNTIME_GROOVYDOC, runtimeGroovydocEnabled
        ));
        CompilationUnit cu = new CompilationUnit(config);
        SourceUnit su = cu.addSource("GroovydocSample.groovy", source);
        cu.compile(Phases.CONVERSION);
        return su.getAST();
    }
}
