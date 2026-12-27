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

import groovy.lang.GroovyClassLoader;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonToken;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.tree.TerminalNodeImpl;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.InnerClassNode;
import org.codehaus.groovy.ast.MixinNode;
import org.codehaus.groovy.ast.ModuleNode;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.ClassExpression;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.DeclarationExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.GStringExpression;
import org.codehaus.groovy.ast.expr.MapExpression;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.NamedArgumentListExpression;
import org.codehaus.groovy.ast.expr.PropertyExpression;
import org.codehaus.groovy.ast.expr.TupleExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilationUnit;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.ErrorCollector;
import org.codehaus.groovy.control.Phases;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.SyntaxErrorMessage;
import org.codehaus.groovy.syntax.Token;
import org.codehaus.groovy.syntax.Types;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import static org.codehaus.groovy.control.CompilerConfiguration.ERROR_RECOVERY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Parser-level snippets cannot construct every {@link InnerClassNode} shape
 * {@code isAnonymousConstructorDeclaration} defends against (interfaces live
 * on {@code new Interface()}, which is stored as the unresolved super type).
 * The same is true of empty / null names in {@code looksLikeTypeName}.
 * A binary command with a command argument and no argument list is also
 * unreachable: a following primary is always the argument list.
 */
final class AstBuilderHelperTest {

    @Test
    void anonymousConstructorMatchesAnImplementedInterfaceWhenSuperDoesNot() throws Exception {
        InnerClassNode anon = anonymous(ClassHelper.OBJECT_TYPE, new ClassNode[]{ClassHelper.make("Runnable")});
        assertTrue(isAnonymousConstructorDeclaration(anon, "Runnable"),
                "Runnable() {} inside new Object() { } that implements Runnable is a constructor-shaped member");
        assertFalse(isAnonymousConstructorDeclaration(anon, "Foo"),
                "a name that is neither the super type nor an interface is a method, not a constructor");
    }

    @Test
    void anonymousConstructorSkipsNullInterfaceEntries() throws Exception {
        InnerClassNode anon = anonymous(ClassHelper.OBJECT_TYPE, new ClassNode[]{ClassHelper.make("Runnable")});
        // ClassNode.setInterfaces walks the array when the node is not already
        // generic; mark it so a null slot is preserved for the skip branch.
        anon.setUsingGenerics(true);
        anon.setInterfaces(new ClassNode[]{null, ClassHelper.make("CharSequence")});
        assertTrue(isAnonymousConstructorDeclaration(anon, "CharSequence"));
    }

    @Test
    void anonymousConstructorIgnoresANullInterfaceArray() throws Exception {
        InnerClassNode anon = anonymous(ClassHelper.OBJECT_TYPE, ClassNode.EMPTY_ARRAY);
        anon.setInterfaces(null);
        assertFalse(isAnonymousConstructorDeclaration(anon, "Runnable"));
    }

    @Test
    void anonymousConstructorIgnoresANullSuperClassAndStillMatchesAnInterface() throws Exception {
        InnerClassNode anon = anonymous(null, new ClassNode[]{ClassHelper.make("Runnable")});
        assertTrue(isAnonymousConstructorDeclaration(anon, "Runnable"));
    }

    @Test
    void anonymousConstructorRejectsANamedInnerClassEvenWhenTheNameMatches() throws Exception {
        InnerClassNode named = new InnerClassNode(ClassHelper.make("Outer"), "Outer$Inner", 0, ClassHelper.make("Inner"));
        named.setAnonymous(false);
        assertFalse(isAnonymousConstructorDeclaration(named, "Inner"));
    }

    @Test
    void anonymousConstructorRejectsATopLevelClass() throws Exception {
        assertFalse(isAnonymousConstructorDeclaration(ClassHelper.make("Foo"), "Foo"));
    }

    /**
     * Fail-fast {@code addFatalError} throws inside {@code createParsingFailedException},
     * so Jacoco never sees the outer {@code throw}. Recovery records the diagnostic
     * and returns, which lets the {@code throw} complete while still failing the compile.
     */
    @ParameterizedTest
    @MethodSource("semanticDiagnostics")
    void recoveryModeStillReportsSemanticDiagnostics(final String source, final String fragment) {
        List<String> errors = compileRecovering(source);
        assertFalse(errors.isEmpty(), "recovery must still fail the compilation for:\n" + source);
        assertTrue(errors.stream().anyMatch(msg -> msg.contains(fragment)),
                () -> "expected '" + fragment + "' in: " + errors);
    }

    static Stream<Arguments> semanticDiagnostics() {
        return Stream.of(
                Arguments.of("""
                        switch (a) {
                            case 1:
                                break
                            default:
                                break
                            default:
                                break
                        }
                        """, "A switch can have only one default branch"),
                Arguments.of("""
                        switch (a) {
                            default:
                                break
                            case 1:
                                break
                        }
                        """, "A default branch must appear as the last branch of a switch"),
                Arguments.of("""
                        def r = switch (1) {
                            case 1 -> def x = 'a'; yield x
                            default -> 0
                        }
                        """, "Arrow switch cases must contain a single statement"),
                Arguments.of("record Fruit {}", "Record 'Fruit' is missing a header"),
                Arguments.of("class Fruit(String name) {}", "Only records can have a compact header"),
                Arguments.of("""
                        class Person {
                            public Person {
                            }
                        }
                        """, "Compact constructors are only allowed in records"),
                Arguments.of("""
                        abstract class Main {
                            abstract void meth() {}
                        }
                        """, "Abstract method 'meth' cannot have a body"),
                Arguments.of("def w()", "Scripts cannot declare method 'w' without a body"),
                Arguments.of("abstract v()", "Scripts cannot declare abstract method 'v'"),
                Arguments.of("abstract u() {}", "Scripts cannot declare abstract method 'u'"),
                Arguments.of("""
                        trait T {
                            abstract m() {}
                        }
                        """, "Abstract method cannot have a body"),
                Arguments.of("""
                        @interface A {
                            String a() {
                            }
                        }
                        """, "Annotation type elements cannot have a body"),
                Arguments.of("""
                        class A {
                            def x()
                        }
                        """, "Method 'x' is missing a body"),
                Arguments.of("""
                        interface I {
                            def foo() { 1 }
                        }
                        """, "Abstract method 'foo' cannot have a body"),
                Arguments.of("""
                        class Foo {}
                        new Foo() {
                            Foo() {}
                        }
                        """, "Anonymous classes cannot declare constructors"),
                Arguments.of("""
                        @interface A {
                            void a()
                        }
                        """, "Annotation type elements cannot have a void return type"),
                Arguments.of("List < Integer name", "Missing '>'"),
                Arguments.of("List < Integer 1, 2", "Missing '>'"),
                Arguments.of("List < Integer name foo", "Missing '>'"),
                Arguments.of("1 = 2", "The left-hand side of an assignment must be a variable or a field"),
                Arguments.of("foo(String a)", "Invalid method declaration; a return type or 'def' is required"),
                Arguments.of("""
                        class C {
                            void field
                        }
                        """, "'void' type is not allowed here"),
                Arguments.of("def def m() {}", "Cannot repeat modifier 'def'"),
                Arguments.of("""
                        class A {
                            private public a
                        }
                        """, "Cannot specify modifier 'public' when the access scope has already been defined"),
                Arguments.of("volatile x() {}", "Modifier 'volatile' is not allowed on a method")
        );
    }

    @Test
    void missingGtWithoutAnArgumentListStaysOnUnexpectedInput() {
        // `List < Integer name foo` has both an argument list and a command
        // argument. Drop the list so the `<` guard must not anchor on null.
        String source = "List < Integer name foo";
        CompilerConfiguration config = new CompilerConfiguration();
        SourceUnit unit = new SourceUnit("test.groovy", source, config,
                new GroovyClassLoader(), new ErrorCollector(config));
        AstBuilder builder = new AstBuilder(unit, false, false);

        GroovyLangLexer lexer = new GroovyLangLexer(CharStreams.fromString(source));
        GroovyLangParser parser = new GroovyLangParser(new CommonTokenStream(lexer));
        GroovyParser.CommandExpressionContext command = commandExpression(parser.compilationUnit());
        assertNotNull(command.enhancedArgumentListInPar());
        command.children.removeIf(child -> child instanceof GroovyParser.EnhancedArgumentListInParContext);

        assertThrows(CompilationFailedException.class, () -> builder.visitCommandExpression(command));
        List<String> messages = unit.getErrorCollector().getErrors().stream()
                .filter(SyntaxErrorMessage.class::isInstance)
                .map(msg -> ((SyntaxErrorMessage) msg).getCause().getMessage())
                .toList();
        assertEquals(List.of("Unexpected input: 'List < Integer' @ line 1, column 1."), messages);
    }

    private static GroovyParser.CommandExpressionContext commandExpression(final GroovyParser.CompilationUnitContext unit) {
        GroovyParser.CommandExpressionContext[] found = new GroovyParser.CommandExpressionContext[1];
        new GroovyParserBaseVisitor<Void>() {
            @Override
            public Void visitCommandExpression(final GroovyParser.CommandExpressionContext ctx) {
                if (ctx.enhancedArgumentListInPar() != null && !ctx.commandArgument().isEmpty()) {
                    found[0] = ctx;
                }
                return super.visitCommandExpression(ctx);
            }
        }.visit(unit);
        assertNotNull(found[0]);
        return found[0];
    }

    @Test
    void looksLikeTypeNameAcceptsClassLiteralsAndCapitalizedVariables() throws Exception {
        assertTrue(looksLikeTypeName(new ClassExpression(ClassHelper.STRING_TYPE)));
        assertTrue(looksLikeTypeName(new VariableExpression("List")));
        assertFalse(looksLikeTypeName(new VariableExpression("list")));
        assertFalse(looksLikeTypeName(new VariableExpression("")));
        assertFalse(looksLikeTypeName(new VariableExpression((String) null)));
        assertFalse(looksLikeTypeName(new ConstantExpression(1)));
    }

    @Test
    void groovyTokenTypeMatchesTypesLookupForEveryMappedOperator() {
        Object[][] mapped = {
                {GroovyParser.RANGE_EXCLUSIVE_FULL, "<..<", Types.RANGE_OPERATOR},
                {GroovyParser.RANGE_EXCLUSIVE_LEFT, "<..", Types.RANGE_OPERATOR},
                {GroovyParser.RANGE_EXCLUSIVE_RIGHT, "..<", Types.RANGE_OPERATOR},
                {GroovyParser.RANGE_INCLUSIVE, "..", Types.RANGE_OPERATOR},
                {GroovyParser.SAFE_INDEX, "?[", Types.LEFT_SQUARE_BRACKET},
                {GroovyParser.LBRACK, "[", Types.LEFT_SQUARE_BRACKET},
                {GroovyParser.ASSIGN, "=", Types.EQUAL},
                {GroovyParser.ADD, "+", Types.PLUS},
                {GroovyParser.SUB, "-", Types.MINUS},
                {GroovyParser.MUL, "*", Types.MULTIPLY},
                {GroovyParser.DIV, "/", Types.DIVIDE},
                {GroovyParser.MOD, "%", Types.REMAINDER},
                {GroovyParser.POWER, "**", Types.POWER},
                {GroovyParser.EQUAL, "==", Types.COMPARE_EQUAL},
                {GroovyParser.NOTEQUAL, "!=", Types.COMPARE_NOT_EQUAL},
                {GroovyParser.IDENTICAL, "===", Types.COMPARE_IDENTICAL},
                {GroovyParser.NOT_IDENTICAL, "!==", Types.COMPARE_NOT_IDENTICAL},
                {GroovyParser.LT, "<", Types.COMPARE_LESS_THAN},
                {GroovyParser.LE, "<=", Types.COMPARE_LESS_THAN_EQUAL},
                {GroovyParser.GT, ">", Types.COMPARE_GREATER_THAN},
                {GroovyParser.GE, ">=", Types.COMPARE_GREATER_THAN_EQUAL},
                {GroovyParser.SPACESHIP, "<=>", Types.COMPARE_TO},
                {GroovyParser.IN, "in", Types.KEYWORD_IN},
                {GroovyParser.NOT_IN, "!in", Types.COMPARE_NOT_IN},
                {GroovyParser.INSTANCEOF, "instanceof", Types.KEYWORD_INSTANCEOF},
                {GroovyParser.NOT_INSTANCEOF, "!instanceof", Types.COMPARE_NOT_INSTANCEOF},
                {GroovyParser.AND, "&&", Types.LOGICAL_AND},
                {GroovyParser.OR, "||", Types.LOGICAL_OR},
                {GroovyParser.IMPLIES, "==>", Types.IMPLIES},
                {GroovyParser.BITAND, "&", Types.BITWISE_AND},
                {GroovyParser.BITOR, "|", Types.PIPE},
                {GroovyParser.XOR, "^", Types.BITWISE_XOR},
                {GroovyParser.INC, "++", Types.PLUS_PLUS},
                {GroovyParser.DEC, "--", Types.MINUS_MINUS},
                {GroovyParser.NOT, "!", Types.NOT},
                {GroovyParser.BITNOT, "~", Types.REGEX_PATTERN},
                {GroovyParser.REGEX_FIND, "=~", Types.FIND_REGEX},
                {GroovyParser.REGEX_MATCH, "==~", Types.MATCH_REGEX},
                {GroovyParser.ADD_ASSIGN, "+=", Types.PLUS_EQUAL},
                {GroovyParser.SUB_ASSIGN, "-=", Types.MINUS_EQUAL},
                {GroovyParser.MUL_ASSIGN, "*=", Types.MULTIPLY_EQUAL},
                {GroovyParser.DIV_ASSIGN, "/=", Types.DIVIDE_EQUAL},
                {GroovyParser.MOD_ASSIGN, "%=", Types.REMAINDER_EQUAL},
                {GroovyParser.POWER_ASSIGN, "**=", Types.POWER_EQUAL},
                {GroovyParser.AND_ASSIGN, "&=", Types.BITWISE_AND_EQUAL},
                {GroovyParser.OR_ASSIGN, "|=", Types.BITWISE_OR_EQUAL},
                {GroovyParser.XOR_ASSIGN, "^=", Types.BITWISE_XOR_EQUAL},
                {GroovyParser.LSHIFT_ASSIGN, "<<=", Types.LEFT_SHIFT_EQUAL},
                {GroovyParser.RSHIFT_ASSIGN, ">>=", Types.RIGHT_SHIFT_EQUAL},
                {GroovyParser.URSHIFT_ASSIGN, ">>>=", Types.RIGHT_SHIFT_UNSIGNED_EQUAL},
                {GroovyParser.ELVIS_ASSIGN, "?=", Types.ELVIS_EQUAL},
                {GroovyParser.NULL_COALESCE_ASSIGN, "??=", Types.NULL_COALESCE_EQUAL},
                {GroovyParser.QUESTION, "?", Types.QUESTION}
        };
        for (Object[] row : mapped) {
            int antlrType = (Integer) row[0];
            String text = (String) row[1];
            int expected = (Integer) row[2];
            assertEquals(expected, AstBuilder.groovyTokenType(antlrType, text), "token " + text);
            if (antlrType != GroovyParser.RANGE_EXCLUSIVE_FULL
                    && antlrType != GroovyParser.RANGE_EXCLUSIVE_LEFT
                    && antlrType != GroovyParser.RANGE_EXCLUSIVE_RIGHT
                    && antlrType != GroovyParser.RANGE_INCLUSIVE
                    && antlrType != GroovyParser.SAFE_INDEX) {
                assertEquals(Types.lookup(text, Types.ANY), expected, "Types.lookup parity for " + text);
            }
        }
    }

    @Test
    void createGroovyTokenHandlesShiftCardinalitiesAndFallback() throws Exception {
        AstBuilder builder = newAstBuilder("1");
        Method m = Stream.of(AstBuilder.class.getDeclaredMethods())
                .filter(method -> "createGroovyToken".equals(method.getName()) && method.getParameterCount() == 2)
                .findFirst()
                .orElseThrow();
        m.setAccessible(true);

        var lt = new CommonToken(GroovyParser.LT, "<");
        var gt = new CommonToken(GroovyParser.GT, ">");
        var plus = new CommonToken(GroovyParser.ADD, "+");

        var lshift = (Token) m.invoke(builder, lt, 2);
        assertEquals(Types.LEFT_SHIFT, lshift.getType());
        assertEquals("<<", lshift.getText());

        var rshift = (Token) m.invoke(builder, gt, 2);
        assertEquals(Types.RIGHT_SHIFT, rshift.getType());
        assertEquals(">>", rshift.getText());

        var urshift = (Token) m.invoke(builder, gt, 3);
        assertEquals(Types.RIGHT_SHIFT_UNSIGNED, urshift.getType());
        assertEquals(">>>", urshift.getText());

        var fallback = (Token) m.invoke(builder, plus, 2);
        assertEquals(Types.PLUS_PLUS, fallback.getType());
        assertEquals("++", fallback.getText());

        var zero = (Token) m.invoke(builder, plus, 0);
        assertEquals("", zero.getText());
    }

    @Test
    void publicMetadataBasedVisitorOverridesRemainCompatible() {
        String source = """
                enum Color {
                    RED, GREEN;
                    int code = 1
                    int code() { code }
                    static class Nested {}
                }
                record Pt(int x) {
                    Pt { assert x >= 0 }
                }
                def v = 1
                obj.prop
                foo a bar b
                """;
        AstBuilder builder = newAstBuilder(source);
        GroovyLangParser parser = new GroovyLangParser(new CommonTokenStream(new GroovyLangLexer(CharStreams.fromString(source))));
        GroovyParser.CompilationUnitContext cu = parser.compilationUnit();
        assertEquals(0, parser.getNumberOfSyntaxErrors());

        ClassNode enumNode = ClassHelper.make("Color");
        ClassNode scriptNode = ClassHelper.make("ScriptClass");
        ClassNode[] recordNode = new ClassNode[1];

        new GroovyParserBaseVisitor<Void>() {
            @Override
            public Void visitClassDeclaration(final GroovyParser.ClassDeclarationContext ctx) {
                ctx.putNodeMetaData("_TYPE_DECLARATION_MODIFIERS", Collections.emptyList());
                ClassNode cls = builder.visitClassDeclaration(ctx);
                assertNotNull(cls);
                if ("Pt".equals(ctx.identifier().getText())) {
                    recordNode[0] = cls;
                }
                return super.visitClassDeclaration(ctx);
            }

            @Override
            public Void visitClassBody(final GroovyParser.ClassBodyContext ctx) {
                ClassNode owner = ctx.getParent() instanceof GroovyParser.ClassDeclarationContext parent
                        && "Pt".equals(parent.identifier().getText())
                        ? recordNode[0]
                        : enumNode;
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", owner);
                builder.visitClassBody(ctx);
                return super.visitClassBody(ctx);
            }

            @Override
            public Void visitEnumConstants(final GroovyParser.EnumConstantsContext ctx) {
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", ClassHelper.make("Color2"));
                assertEquals(2, builder.visitEnumConstants(ctx).size());
                return super.visitEnumConstants(ctx);
            }

            @Override
            public Void visitEnumConstant(final GroovyParser.EnumConstantContext ctx) {
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", ClassHelper.make("Color3"));
                assertNotNull(builder.visitEnumConstant(ctx));
                return null;
            }

            @Override
            public Void visitClassBodyDeclaration(final GroovyParser.ClassBodyDeclarationContext ctx) {
                GroovyParser.MemberDeclarationContext member = ctx.memberDeclaration();
                ClassNode owner = member != null && member.compactConstructorDeclaration() != null
                        ? recordNode[0]
                        : ClassHelper.make("Color4");
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", owner);
                builder.visitClassBodyDeclaration(ctx);
                return super.visitClassBodyDeclaration(ctx);
            }

            @Override
            public Void visitMemberDeclaration(final GroovyParser.MemberDeclarationContext ctx) {
                ClassNode owner = ctx.compactConstructorDeclaration() != null
                        ? recordNode[0]
                        : ClassHelper.make("Color5");
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", owner);
                builder.visitMemberDeclaration(ctx);
                return super.visitMemberDeclaration(ctx);
            }

            @Override
            public Void visitCompactConstructorDeclaration(final GroovyParser.CompactConstructorDeclarationContext ctx) {
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", recordNode[0]);
                ctx.putNodeMetaData("_COMPACT_CONSTRUCTOR_DECLARATION_MODIFIERS", Collections.emptyList());
                assertNull(builder.visitCompactConstructorDeclaration(ctx));
                return null;
            }

            @Override
            public Void visitMethodDeclaration(final GroovyParser.MethodDeclarationContext ctx) {
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", ClassHelper.make("Color7"));
                assertNotNull(builder.visitMethodDeclaration(ctx));
                return super.visitMethodDeclaration(ctx);
            }

            @Override
            public Void visitFieldDeclaration(final GroovyParser.FieldDeclarationContext ctx) {
                ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", ClassHelper.make("Color6"));
                builder.visitFieldDeclaration(ctx);
                return super.visitFieldDeclaration(ctx);
            }

            @Override
            public Void visitVariableDeclaration(final GroovyParser.VariableDeclarationContext ctx) {
                if (ctx.getParent() instanceof GroovyParser.FieldDeclarationContext) {
                    ctx.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", scriptNode);
                    builder.visitVariableDeclaration(ctx);
                    assertNotNull(scriptNode.getField("code"));
                } else {
                    assertNotNull(builder.visitVariableDeclaration(ctx));
                }
                return super.visitVariableDeclaration(ctx);
            }

            @Override
            public Void visitVariableDeclarators(final GroovyParser.VariableDeclaratorsContext ctx) {
                ctx.putNodeMetaData("_VARIABLE_DECLARATION_VARIABLE_TYPE", ClassHelper.int_TYPE);
                assertEquals(1, builder.visitVariableDeclarators(ctx).size());
                return super.visitVariableDeclarators(ctx);
            }

            @Override
            public Void visitVariableDeclarator(final GroovyParser.VariableDeclaratorContext ctx) {
                ctx.putNodeMetaData("_VARIABLE_DECLARATION_VARIABLE_TYPE", ClassHelper.int_TYPE);
                assertNotNull(builder.visitVariableDeclarator(ctx));
                return null;
            }

            @Override
            public Void visitCommandArgument(final GroovyParser.CommandArgumentContext ctx) {
                ctx.putNodeMetaData("_CMD_EXPRESSION_BASE_EXPR", new VariableExpression("base"));
                assertNotNull(builder.visitCommandArgument(ctx));
                return null;
            }

            @Override
            public Void visitPathElement(final GroovyParser.PathElementContext ctx) {
                ctx.putNodeMetaData("_PATH_EXPRESSION_BASE_EXPR", new VariableExpression("base"));
                assertNotNull(builder.visitPathElement(ctx));
                return null;
            }
        }.visit(cu);
        assertNotNull(recordNode[0]);
    }

    @Test
    void blockStatementHelpersAndDeclarationListStatementPreserveLabelsAndOrder() {
        String source = "int x = 1, y = 2";
        AstBuilder builder = newAstBuilder(source);
        GroovyLangParser parser = new GroovyLangParser(new CommonTokenStream(new GroovyLangLexer(CharStreams.fromString(source))));
        Statement declList = builder.visitLocalVariableDeclaration(parser.localVariableDeclaration());
        declList.addStatementLabel("lbl1");

        BlockStatement bs = new BlockStatement();
        builder.appendStatementsToBlockStatement(bs, declList, new ExpressionStatement(new ConstantExpression(2)));
        assertEquals(3, bs.getStatements().size());
        assertEquals(List.of("lbl1"), bs.getStatements().get(0).getStatementLabels());
        // the label is written once, so only the first declaration carries it
        assertNull(bs.getStatements().get(1).getStatementLabels());

        // Appending again with a second label exercises clearing previously attached child labels
        declList.addStatementLabel("lbl2");
        BlockStatement bs2 = new BlockStatement();
        builder.appendStatementsToBlockStatement(bs2, declList);
        assertEquals(List.of("lbl1", "lbl2"), bs2.getStatements().get(0).getStatementLabels());
        assertNull(bs2.getStatements().get(1).getStatementLabels());
    }

    @Test
    void astBuilderHandlesEmptyContextsAndAdditionalValidAndErrorShapes() {
        AstBuilder builder = newAstBuilder("");
        assertTrue(builder.visitScriptStatements(new GroovyParser.ScriptStatementsContext(null, 0)).isEmpty());
        assertEquals(0, builder.visitTypeList(new GroovyParser.TypeListContext(null, 0)).length);
        assertEquals(0, builder.visitFormalParameterList(new GroovyParser.FormalParameterListContext(null, 0)).length);
        assertTrue(builder.visitAnnotationsOpt(new GroovyParser.AnnotationsOptContext(null, 0)).isEmpty());
        assertTrue(builder.visitModifiersOpt(null).isEmpty());
        assertEquals("", builder.visitQualifiedName(new GroovyParser.QualifiedNameContext(null, 0)));
        assertEquals(0, builder.visitQualifiedClassNameList(new GroovyParser.QualifiedClassNameListContext(null, 0)).length);
        assertTrue(builder.visitElementValues(new GroovyParser.ElementValuesContext(null, 0)).isEmpty());

        ClassNode dummyClass = ClassHelper.make("Dummy");
        GroovyParser.ClassBodyDeclarationContext emptyClassBodyDecl = new GroovyParser.ClassBodyDeclarationContext(null, 0);
        emptyClassBodyDecl.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", dummyClass);
        assertNull(builder.visitClassBodyDeclaration(emptyClassBodyDecl));

        GroovyParser.MemberDeclarationContext emptyMemberDecl = new GroovyParser.MemberDeclarationContext(null, 0);
        emptyMemberDecl.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", dummyClass);
        assertNull(builder.visitMemberDeclaration(emptyMemberDecl));

        GroovyParser.MemberDeclarationContext unmatchedMemberDecl = new GroovyParser.MemberDeclarationContext(null, 0);
        unmatchedMemberDecl.addChild(new TerminalNodeImpl(new CommonToken(GroovyParser.SEMI, ";")));
        unmatchedMemberDecl.putNodeMetaData("_CLASS_DECLARATION_CLASS_NODE", dummyClass);
        assertNull(builder.visitMemberDeclaration(unmatchedMemberDecl));

        // Additional valid shapes: empty default branch, GString variants, spread-map/empty namedPropertyArgs, generic inner creator, void literal
        for (String valid : List.of(
                "switch (x) { case 1: break; default: }",
                "def s = [\"a$x\", \"\"\"b$x\"\"\", /c$x/, $/d$x/$]",
                "a[*:m]",
                "Person[:]",
                "foo.new <String>Bar()",
                "for (int i = 0, j = 1; i < 2; i++) {}",
                "def c = void.class")) {
            CompilerConfiguration config = new CompilerConfiguration();
            CompilationUnit cu = new CompilationUnit(config);
            cu.addSource("valid.groovy", valid);
            cu.compile(Phases.CONVERSION);
            assertFalse(cu.getErrorCollector().hasErrors(), valid);
        }

        // Additional error shapes covered by refactored loops
        assertFalse(compileRecovering("foo(a: 1, a: 2)").isEmpty());
        assertFalse(compileRecovering("foo(,)").isEmpty());
        assertFalse(compileRecovering("for (*x; ; ) {}").isEmpty());
        assertFalse(compileRecovering("class C extends A, B {}").isEmpty());
        assertFalse(compileRecovering("a + b c").isEmpty());
        assertFalse(compileRecovering("int()").isEmpty());

        // Duplicate annotation attribute key throws IllegalStateException in visitElementValuePairs
        String dupAnnoSource = "@Foo(a = 1, a = 2) class C {}";
        GroovyLangParser dupAnnoParser = new GroovyLangParser(new CommonTokenStream(new GroovyLangLexer(CharStreams.fromString(dupAnnoSource))));
        GroovyParser.CompilationUnitContext dupAnnoCu = dupAnnoParser.compilationUnit();
        AstBuilder dupAnnoBuilder = newAstBuilder(dupAnnoSource);
        assertThrows(IllegalStateException.class, () -> dupAnnoBuilder.visitCompilationUnit(dupAnnoCu));

        // Synthetic unsupported contexts exercise defensive guards with ERROR_RECOVERY so throw statements execute
        AstBuilder recoveringBuilder = newRecoveringAstBuilder();
        CommonToken dummy = new CommonToken(GroovyParser.Identifier, "x");
        dummy.setLine(1);

        GroovyParser.TypeDeclarationContext emptyTypeDecl = new GroovyParser.TypeDeclarationContext(null, 0);
        emptyTypeDecl.start = dummy;
        emptyTypeDecl.stop = dummy;
        assertThrows(CompilationFailedException.class, () -> recoveringBuilder.visitTypeDeclaration(emptyTypeDecl));

        GroovyParser.PathElementContext emptyPathElement = new GroovyParser.PathElementContext(null, 0);
        emptyPathElement.start = dummy;
        emptyPathElement.stop = dummy;
        emptyPathElement.putNodeMetaData("_PATH_EXPRESSION_BASE_EXPR", new VariableExpression("base"));
        assertThrows(CompilationFailedException.class, () -> recoveringBuilder.visitPathElement(emptyPathElement));

        GroovyParser.PathElementContext noOpNamePathElement = new GroovyParser.PathElementContext(null, 0);
        noOpNamePathElement.start = dummy;
        noOpNamePathElement.stop = dummy;
        GroovyLangParser namePartParser = new GroovyLangParser(new CommonTokenStream(new GroovyLangLexer(CharStreams.fromString("prop"))));
        noOpNamePathElement.addChild(namePartParser.namePart());
        noOpNamePathElement.putNodeMetaData("_PATH_EXPRESSION_BASE_EXPR", new VariableExpression("base"));
        assertThrows(CompilationFailedException.class, () -> recoveringBuilder.visitPathElement(noOpNamePathElement));

        GroovyParser.MapEntryContext emptyMapEntry = new GroovyParser.MapEntryContext(null, 0);
        emptyMapEntry.start = dummy;
        emptyMapEntry.stop = dummy;
        GroovyLangParser valueParser = new GroovyLangParser(new CommonTokenStream(new GroovyLangLexer(CharStreams.fromString("1"))));
        emptyMapEntry.addChild(valueParser.enhancedExpression());
        assertThrows(CompilationFailedException.class, () -> recoveringBuilder.visitMapEntry(emptyMapEntry));

        GroovyParser.BuiltInTypeContext emptyBuiltInType = new GroovyParser.BuiltInTypeContext(null, 0);
        emptyBuiltInType.start = dummy;
        emptyBuiltInType.stop = dummy;
        assertThrows(CompilationFailedException.class, () -> recoveringBuilder.visitBuiltInType(emptyBuiltInType));
    }

    @Test
    void declarativeFastPathsPreserveAstShapesAndMutability() {
        // 1-, 2-, and 3+-element path chains including safe-chain (??.) propagation
        ModuleNode paths = parseToAst("""
                a??.b
                a??.b.c
                a??.b.c.d
                """);
        List<Statement> pathStmts = paths.getStatementBlock().getStatements();
        assertEquals(3, pathStmts.size());
        PropertyExpression p1 = (PropertyExpression) ((ExpressionStatement) pathStmts.get(0)).getExpression();
        PropertyExpression p2 = (PropertyExpression) ((ExpressionStatement) pathStmts.get(1)).getExpression();
        PropertyExpression p3 = (PropertyExpression) ((ExpressionStatement) pathStmts.get(2)).getExpression();
        assertTrue(p1.isSafe());
        assertEquals("c", p2.getPropertyAsString());
        assertTrue(p2.isSafe());
        assertEquals(Boolean.TRUE, p2.getNodeMetaData("_PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN"));
        assertEquals("d", p3.getPropertyAsString());
        assertTrue(p3.isSafe());
        assertEquals(Boolean.TRUE, p3.getNodeMetaData("_PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN"));

        // Single positional, single named, multi-positional, multi-named, and mixed argument lists (all mutable)
        ModuleNode calls = parseToAst("""
                f(1)
                f(a: 1)
                f(1, 2)
                f(a: 1, b: 2)
                f(a: 1, 2, b: 3)
                """);
        List<Statement> callStmts = calls.getStatementBlock().getStatements();
        ArgumentListExpression singlePos = (ArgumentListExpression) ((MethodCallExpression) ((ExpressionStatement) callStmts.get(0)).getExpression()).getArguments();
        assertEquals(1, singlePos.getExpressions().size());
        singlePos.addExpression(new ConstantExpression(99)); // downstream transforms mutate argument lists
        assertEquals(2, singlePos.getExpressions().size());

        TupleExpression singleNamed = (TupleExpression) ((MethodCallExpression) ((ExpressionStatement) callStmts.get(1)).getExpression()).getArguments();
        NamedArgumentListExpression singleNamedEntries = (NamedArgumentListExpression) singleNamed.getExpression(0);
        assertEquals(1, singleNamedEntries.getMapEntryExpressions().size());

        ArgumentListExpression multiPos = (ArgumentListExpression) ((MethodCallExpression) ((ExpressionStatement) callStmts.get(2)).getExpression()).getArguments();
        assertEquals(2, multiPos.getExpressions().size());

        TupleExpression multiNamed = (TupleExpression) ((MethodCallExpression) ((ExpressionStatement) callStmts.get(3)).getExpression()).getArguments();
        assertEquals(2, ((NamedArgumentListExpression) multiNamed.getExpression(0)).getMapEntryExpressions().size());

        ArgumentListExpression mixed = (ArgumentListExpression) ((MethodCallExpression) ((ExpressionStatement) callStmts.get(4)).getExpression()).getArguments();
        assertEquals(2, mixed.getExpressions().size());
        assertEquals(2, ((MapExpression) mixed.getExpression(0)).getMapEntryExpressions().size());

        // GStrings with 0, 1, and 2+ GStringPart tokens (1, 2, and 3 interpolated values)
        ModuleNode gstrings = parseToAst("""
                def g1 = "a${x}b"
                def g2 = "a${x}b${y}c"
                def g3 = "a${x}b${y}c${z}d"
                """);
        List<Statement> gsStmts = gstrings.getStatementBlock().getStatements();
        GStringExpression g1 = (GStringExpression) ((DeclarationExpression) ((ExpressionStatement) gsStmts.get(0)).getExpression()).getRightExpression();
        GStringExpression g2 = (GStringExpression) ((DeclarationExpression) ((ExpressionStatement) gsStmts.get(1)).getExpression()).getRightExpression();
        GStringExpression g3 = (GStringExpression) ((DeclarationExpression) ((ExpressionStatement) gsStmts.get(2)).getExpression()).getRightExpression();
        assertEquals(1, g1.getValues().size());
        assertEquals(2, g1.getStrings().size());
        assertEquals(2, g2.getValues().size());
        assertEquals(3, g2.getStrings().size());
        assertEquals(3, g3.getValues().size());
        assertEquals(4, g3.getStrings().size());

        // Qualified names with 1, 2, and 3+ segments; formal parameter lists with 0, 1, and 2+ parameters; 1-stmt and multi-stmt blocks
        ModuleNode decls = parseToAst("""
                package a.b
                import x.y.Z
                class C {
                    int f0() { 1 }
                    int f1(int a) { def x = a; x + 1 }
                    int f2(int a, int b) { a + b }
                }
                """);
        assertEquals("a.b.", decls.getPackageName());
        assertEquals("x.y.Z", decls.getImports().get(0).getClassName());
        ClassNode c = decls.getClasses().get(0);
        assertEquals(0, c.getDeclaredMethods("f0").get(0).getParameters().length);
        assertEquals(1, c.getDeclaredMethods("f1").get(0).getParameters().length);
        assertEquals(2, c.getDeclaredMethods("f2").get(0).getParameters().length);
    }

    private static ModuleNode parseToAst(final String source) {
        CompilerConfiguration config = new CompilerConfiguration();
        SourceUnit unit = new SourceUnit("test.groovy", source, config,
                new GroovyClassLoader(), new ErrorCollector(config));
        AstBuilder builder = new AstBuilder(unit, false, false);
        ModuleNode module = builder.buildAST();
        assertFalse(unit.getErrorCollector().hasErrors(), "unexpected syntax errors for:\n" + source);
        return module;
    }

    private static AstBuilder newAstBuilder(final String source) {
        CompilerConfiguration config = new CompilerConfiguration();
        SourceUnit unit = new SourceUnit("test.groovy", source, config,
                new GroovyClassLoader(), new ErrorCollector(config));
        return new AstBuilder(unit, false, false);
    }

    private static AstBuilder newRecoveringAstBuilder() {
        CompilerConfiguration config = new CompilerConfiguration();
        config.getOptimizationOptions().put(ERROR_RECOVERY, true);
        SourceUnit unit = new SourceUnit("test.groovy", "", config,
                new GroovyClassLoader(), new ErrorCollector(config));
        return new AstBuilder(unit, false, false);
    }

    private static InnerClassNode anonymous(final ClassNode superClass, final ClassNode[] interfaces) {
        InnerClassNode inner = new InnerClassNode(
                ClassHelper.make("Outer"), "Outer$1", 0, superClass, interfaces, MixinNode.EMPTY_ARRAY);
        inner.setAnonymous(true);
        return inner;
    }

    private static boolean isAnonymousConstructorDeclaration(final ClassNode classNode, final String methodName) throws Exception {
        Method method = AstBuilder.class.getDeclaredMethod("isAnonymousConstructorDeclaration", ClassNode.class, String.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(null, classNode, methodName);
    }

    private static boolean looksLikeTypeName(final Expression expression) throws Exception {
        Method method = AstBuilder.class.getDeclaredMethod("looksLikeTypeName", Expression.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(null, expression);
    }

    private static List<String> compileRecovering(final String source) {
        CompilerConfiguration config = new CompilerConfiguration();
        config.getOptimizationOptions().put(ERROR_RECOVERY, true);
        CompilationUnit unit = new CompilationUnit(config);
        unit.addSource("test.groovy", source);
        try {
            unit.compile(Phases.CONVERSION);
        } catch (CompilationFailedException ignored) {
            // diagnostics live on the collector either way
        }
        ErrorCollector collector = unit.getErrorCollector();
        if (collector.getErrors() == null) {
            return List.of();
        }
        return collector.getErrors().stream()
                .filter(SyntaxErrorMessage.class::isInstance)
                .map(msg -> ((SyntaxErrorMessage) msg).getCause().getMessage())
                .toList();
    }
}
