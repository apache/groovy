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

import groovy.lang.Tuple2;
import groovy.transform.CompileStatic;
import groovy.transform.NonSealed;
import groovy.transform.Sealed;
import groovy.transform.Trait;
import groovy.transform.TupleConstructor;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CharStreams;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.atn.PredictionMode;
import org.antlr.v4.runtime.misc.Interval;
import org.antlr.v4.runtime.misc.ParseCancellationException;
import org.antlr.v4.runtime.tree.ParseTree;
import org.antlr.v4.runtime.tree.TerminalNode;
import org.apache.groovy.ast.pattern.MatchPattern;
import org.apache.groovy.ast.pattern.MatchPattern.BindingPattern;
import org.apache.groovy.ast.pattern.MatchPattern.ConstantPattern;
import org.apache.groovy.ast.pattern.MatchPattern.ListPattern;
import org.apache.groovy.ast.pattern.MatchPattern.MapPattern;
import org.apache.groovy.ast.pattern.MatchPattern.RecordPattern;
import org.apache.groovy.ast.pattern.MatchPattern.RestPattern;
import org.apache.groovy.ast.pattern.MatchPattern.TypePattern;
import org.apache.groovy.ast.pattern.MatchPattern.WildcardPattern;
import org.apache.groovy.ast.pattern.PatternLowering;
import org.apache.groovy.ast.tools.TypeUseUtils;
import org.apache.groovy.parser.antlr4.internal.DescriptiveErrorStrategy;
import org.apache.groovy.parser.antlr4.util.StringUtils;
import org.apache.groovy.util.Maps;
import org.apache.groovy.util.SystemUtil;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.antlr.EnumHelper;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.CodeVisitorSupport;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.EnumConstantClassNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.GenericsType;
import org.codehaus.groovy.ast.ImportNode;
import org.codehaus.groovy.ast.InnerClassNode;
import org.codehaus.groovy.ast.IntersectionTypeClassNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.ModifierNode;
import org.codehaus.groovy.ast.ModuleNode;
import org.codehaus.groovy.ast.MultipleAssignmentMetadata;
import org.codehaus.groovy.ast.NodeMetaDataHandler;
import org.codehaus.groovy.ast.PackageNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.PropertyNode;
import org.codehaus.groovy.ast.expr.AnnotationConstantExpression;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.ArrayExpression;
import org.codehaus.groovy.ast.expr.AttributeExpression;
import org.codehaus.groovy.ast.expr.BinaryExpression;
import org.codehaus.groovy.ast.expr.BitwiseNegationExpression;
import org.codehaus.groovy.ast.expr.BooleanExpression;
import org.codehaus.groovy.ast.expr.CastExpression;
import org.codehaus.groovy.ast.expr.ClassExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.ClosureListExpression;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.ConstructorCallExpression;
import org.codehaus.groovy.ast.expr.DeclarationExpression;
import org.codehaus.groovy.ast.expr.ElvisOperatorExpression;
import org.codehaus.groovy.ast.expr.EmptyExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.GStringExpression;
import org.codehaus.groovy.ast.expr.LambdaExpression;
import org.codehaus.groovy.ast.expr.ListExpression;
import org.codehaus.groovy.ast.expr.MapEntryExpression;
import org.codehaus.groovy.ast.expr.MapExpression;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.MethodPointerExpression;
import org.codehaus.groovy.ast.expr.MethodReferenceExpression;
import org.codehaus.groovy.ast.expr.NamedArgumentListExpression;
import org.codehaus.groovy.ast.expr.NotExpression;
import org.codehaus.groovy.ast.expr.PatternExpression;
import org.codehaus.groovy.ast.expr.PostfixExpression;
import org.codehaus.groovy.ast.expr.PrefixExpression;
import org.codehaus.groovy.ast.expr.PropertyExpression;
import org.codehaus.groovy.ast.expr.RangeExpression;
import org.codehaus.groovy.ast.expr.SpreadExpression;
import org.apache.groovy.ast.ModuleInfoNode;
import org.apache.groovy.ast.ModuleInfoNode.Directive;
import org.apache.groovy.ast.ModuleInfoNode.Exports;
import org.apache.groovy.ast.ModuleInfoNode.Opens;
import org.apache.groovy.ast.ModuleInfoNode.Provides;
import org.apache.groovy.ast.ModuleInfoNode.Requires;
import org.apache.groovy.ast.ModuleInfoNode.Uses;
import org.codehaus.groovy.ast.expr.SpreadMapExpression;
import org.codehaus.groovy.ast.expr.SwitchExpression;
import org.codehaus.groovy.ast.expr.TernaryExpression;
import org.codehaus.groovy.ast.expr.TupleExpression;
import org.codehaus.groovy.ast.expr.UnaryMinusExpression;
import org.codehaus.groovy.ast.expr.UnaryPlusExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.AssertStatement;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.BreakStatement;
import org.codehaus.groovy.ast.stmt.CaseStatement;
import org.codehaus.groovy.ast.stmt.CatchStatement;
import org.codehaus.groovy.ast.stmt.ContinueStatement;
import org.codehaus.groovy.ast.stmt.DoWhileStatement;
import org.codehaus.groovy.ast.stmt.EmptyStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.ast.stmt.IfStatement;
import org.codehaus.groovy.ast.stmt.LoopingStatement;
import org.codehaus.groovy.ast.stmt.ReturnStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.stmt.SwitchStatement;
import org.codehaus.groovy.ast.stmt.SynchronizedStatement;
import org.codehaus.groovy.ast.stmt.ThrowStatement;
import org.codehaus.groovy.ast.stmt.TryCatchStatement;
import org.codehaus.groovy.ast.stmt.WhileStatement;
import org.codehaus.groovy.ast.stmt.YieldStatement;
import org.codehaus.groovy.ast.tools.ClosureUtils;
import org.codehaus.groovy.classgen.Verifier;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.ModuleImportHelper;
import org.codehaus.groovy.control.ResolveVisitor;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.SyntaxErrorMessage;
import org.codehaus.groovy.runtime.ArrayGroovyMethods;
import org.codehaus.groovy.syntax.Numbers;
import org.codehaus.groovy.syntax.SyntaxException;
import org.codehaus.groovy.syntax.Types;
import org.codehaus.groovy.transform.AsyncTransformHelper;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.module.FindException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static groovy.lang.Tuple.tuple;
import static org.apache.groovy.parser.antlr4.GroovyParser.*;
import static org.apache.groovy.parser.antlr4.util.PositionConfigureUtils.configureAST;
import static org.apache.groovy.parser.antlr4.util.PositionConfigureUtils.configureEndPosition;
import static org.codehaus.groovy.ast.tools.GeneralUtils.assignX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.block;
import static org.codehaus.groovy.ast.tools.GeneralUtils.callThisX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.closureX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.listX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.mayCompleteNormally;
import static org.codehaus.groovy.ast.tools.GeneralUtils.stmt;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.yieldS;
import static org.codehaus.groovy.classgen.asm.util.TypeUtil.isPrimitiveType;
import static org.codehaus.groovy.runtime.DefaultGroovyMethods.asBoolean;
import static org.codehaus.groovy.runtime.DefaultGroovyMethods.last;

/**
 * Builds the AST from the parse tree generated by Antlr4.
 */
public class AstBuilder extends GroovyParserBaseVisitor<Object> {

    /**
     * Creates a builder for {@code sourceUnit} and allocates its {@link ModuleNode}. The lexer
     * and parser read that source unit. Error recovery follows the compiler configuration, and
     * the parser uses a descriptive error strategy for that mode. Groovydoc handling is created
     * from {@code groovydocEnabled} and {@code runtimeGroovydocEnabled}, and a
     * try-with-resources transform is attached to this builder.
     */
    public AstBuilder(final SourceUnit sourceUnit, final boolean groovydocEnabled, final boolean runtimeGroovydocEnabled) {
        this.sourceUnit = sourceUnit;
        this.moduleNode = new ModuleNode(sourceUnit);
        CharStream charStream = this.createCharStream(sourceUnit);

        this.lexer = new GroovyLangLexer(charStream);
        this.parser = new GroovyLangParser(new CommonTokenStream(this.lexer));

        // Opt-in recovery (CompilerConfiguration.ERROR_RECOVERY): resync after syntax
        // errors so IDEs can collect multiple diagnostics in one pass. Default is fail-fast.
        // Multi-error truth for hosts is ErrorCollector; recovery may still yield a partial tree.
        this.errorRecovery = sourceUnit.getConfiguration().isErrorRecoveryEnabled();
        this.parser.setErrorHandler(DescriptiveErrorStrategy.create(charStream, this.errorRecovery));
        // JLS 7.3: only module-info is a modular compilation unit. Elsewhere
        // `module` / `requires` / `exports` / … stay ordinary identifiers.
        // Parsed via a separate start rule so regular-file diagnostics keep
        // their local unexpected-token span.
        this.moduleDescriptor = ModuleInfoNode.isModuleInfoSource(sourceUnit);

        this.groovydocManager = new GroovydocManager(groovydocEnabled, runtimeGroovydocEnabled);
        this.tryWithResourcesASTTransformation = new TryWithResourcesASTTransformation(this);
    }

    private CharStream createCharStream(final SourceUnit sourceUnit) {
        try {
            // CharStreams.fromReader already reads into its own char[] buffer and closes the reader.
            return CharStreams.fromReader(sourceUnit.getSource().getReader(), sourceUnit.getName());
        } catch (IOException e) {
            throw new RuntimeException("Error occurred when reading source code.", e);
        }
    }

    private GroovyParserRuleContext buildCST() throws CompilationFailedException {
        try {
            // An over-limit DFA cache is replaced rather than cleared in place,
            // so parsing proceeds on its own ATN without other parser sharing.

            // Recovery needs LL + listeners so every syntax error is reported.
            // Skip SLL: recovering under SLL can "succeed" with a degraded tree
            // and never re-run LL.

            // The more tokens to parse, the more possibility SLL will fail and
            // the more parsing time will waste. The option `groovy.antlr4.sll.threshold`
            // could be tuned for better parsing performance, but it is disabled
            // by default. If the token count is greater than the limit, use LL.

            if (!errorRecovery && (SLL_THRESHOLD < 0 || parser.getInputStream().size() < SLL_THRESHOLD)) {
                try {
                    lexer.removeErrorListeners();
                    parser.removeErrorListeners();

                    parser.getInterpreter().setPredictionMode(PredictionMode.SLL);

                    return this.parseRoot();
                } catch (Throwable t) {
                    // if some syntax error occurred in the lexer, no need to retry the powerful LL mode
                    if (t instanceof GroovySyntaxError gse && gse.getSource() == GroovySyntaxError.LEXER) {
                        throw t;
                    }
                    parser.getInputStream().seek(0);
                }
            }

            lexer.removeErrorListeners();
            lexer.addErrorListener(this::acceptSyntaxError);

            parser.removeErrorListeners();
            parser.addErrorListener(this::acceptSyntaxError);

            parser.getInterpreter().setPredictionMode(PredictionMode.LL);

            return this.parseRoot();
        } catch (Throwable t) {
            throw this.convertException(t);
        }
    }

    /**
     * Module descriptors use a separate start rule so a failed import in an
     * ordinary compilation unit still reports the local unexpected token.
     */
    private GroovyParserRuleContext parseRoot() {
        return this.moduleDescriptor ? parser.moduleCompilationUnit() : parser.compilationUnit();
    }

    /**
     * Records the message as a {@link SyntaxException} at the given {@code line}
     * and a 1-based column ({@code charPositionInLine + 1}). The recognizer, the
     * offending symbol and the recognition exception are not consulted.
     */
    private <Symbol> void acceptSyntaxError(final Recognizer<Symbol, ?> recognizer, final Symbol symbol, final int line, final int charPositionInLine, final String msg, final RecognitionException e) {
        this.collectSyntaxError(new SyntaxException(msg, line, charPositionInLine + 1));
    }

    private CompilationFailedException convertException(final Throwable t) {
        CompilationFailedException cfe;

        if (t instanceof CompilationFailedException) {
            cfe = (CompilationFailedException) t;
        } else if (t instanceof ParseCancellationException) {
            cfe = this.createParsingFailedException(t.getCause());
        } else {
            cfe = this.createParsingFailedException(t);
        }

        return cfe;
    }

    /**
     * Builds the {@link ModuleNode} by visiting the concrete syntax tree from {@code buildCST}.
     * <p>
     * A failure is converted to a {@link CompilationFailedException}. The partial
     * {@link #moduleNode} is returned when {@code shouldReturnPartialModuleOnFailure()} is true;
     * otherwise the exception is rethrown. The {@code finally} block releases the lexer and
     * parser and clears the parameter maps kept for this parse.
     * </p>
     */
    public ModuleNode buildAST() {
        try {
            return (ModuleNode) this.visit(this.buildCST());
        } catch (Throwable t) {
            // convertException is a no-op for an existing CompilationFailedException and
            // otherwise records (recovery) or fatally fails (default) before wrapping.
            // Under recovery, return the partial module only when diagnostics were actually
            // recorded — an empty collector with a CFE would otherwise look like silent success
            // (belt-and-braces guard suggested in PR review).
            CompilationFailedException cfe = this.convertException(t);
            if (this.shouldReturnPartialModuleOnFailure()) {
                return this.moduleNode;
            }
            throw cfe;
        } finally {
            // Drop this parse's interpreter before the recognizer can outlive the visit.
            // A replaced prediction cache stays reachable through any parser that still
            // points at the retired ATN, which is what pushes a single large class over
            // the default compiler heap during class generation.

            // Detach this parse from the shared prediction cache. The cache itself stays
            // softly reachable for the next file; this parse must not keep a retired copy.
            if (lexer != null) lexer.release();
            if (parser != null) parser.release();

            if (parameterContexts != null) {
                parameterContexts.clear();
            }
            if (parameterModifierManagers != null) {
                parameterModifierManagers.clear();
            }
        }
    }

    /**
     * Whether recovery should return the partially built {@link #moduleNode} after a
     * {@link CompilationFailedException} instead of rethrowing.
     * <p>
     * Requires both recovery mode and at least one recorded diagnostic. An empty
     * collector with recovery enabled is treated as a real failure (rethrow) so a
     * programming error in an error path cannot surface as silent success.
     * </p>
     */
    private boolean shouldReturnPartialModuleOnFailure() {
        return errorRecovery && sourceUnit.getErrorCollector().hasErrors();
    }

    /**
     * Builds the {@link ModuleNode} for a compilation unit. The package declaration is visited,
     * then each script statement is added as a statement (a declaration list is flattened into
     * its statements) or as a method, and every class collected during the walk is added.
     * <p>
     * A {@code package-info.groovy} source gains a {@code package-info} class when the module
     * does not already contain one. A module with no classes, methods, or statements receives
     * {@link ReturnStatement#RETURN_NULL_OR_VOID}. The script class dummy, when present, takes
     * its source position from the first and last statements. A number-format error recorded
     * while visiting literals is thrown after the module is assembled.
     * </p>
     */
    @Override
    public ModuleNode visitCompilationUnit(final CompilationUnitContext ctx) {
        this.visit(ctx.packageDeclaration());

        for (ASTNode node : this.visitScriptStatements(ctx.scriptStatements())) {
            if (node instanceof DeclarationListStatement) { // local variable declaration(s)
                for (Statement stmt: ((DeclarationListStatement) node).getDeclarationStatements()) {
                    this.moduleNode.addStatement(stmt);
                }
            } else if (node instanceof Statement) {
                this.moduleNode.addStatement((Statement) node);
            } else if (node instanceof MethodNode) {
                this.moduleNode.addMethod((MethodNode) node);
            }
        }

        for (ClassNode node : this.classNodeList) {
            this.moduleNode.addClass(node);
        }

        var sourceUnitName = this.sourceUnit.getName();
        if (sourceUnitName != null && sourceUnitName.endsWith("package-info.groovy")) {
            ClassNode packageInfo = ClassHelper.make(this.moduleNode.getPackageName() + "package-info");
            if (!this.moduleNode.getClasses().contains(packageInfo)) {
                this.moduleNode.addClass(packageInfo);
            }
        } else if (this.moduleNode.getClasses().isEmpty()
                && this.moduleNode.getMethods().isEmpty()
                && this.moduleNode.getStatementBlock().isEmpty()) {
            // add "return null" if script has no statements/methods/classes
            this.moduleNode.addStatement(ReturnStatement.RETURN_NULL_OR_VOID);
        }

        var scriptClassNode = this.moduleNode.getScriptClassDummy();
        if (scriptClassNode != null) {
            List<Statement> statements = this.moduleNode.getStatementBlock().getStatements();
            if (!statements.isEmpty()) {
                Statement firstStatement = statements.get(0);
                scriptClassNode.setSourcePosition(firstStatement);
                Statement lastStatement  = statements.get(statements.size() - 1);
                scriptClassNode.setLastLineNumber(lastStatement.getLastLineNumber());
                scriptClassNode.setLastColumnNumber(lastStatement.getLastColumnNumber());
            }
        }

        if (this.numberFormatError != null) {
            throw this.createParsingFailedException(this.numberFormatError.getV2().getMessage(), this.numberFormatError.getV1());
        }

        return this.moduleNode;
    }

    /**
     * Returns the script's top-level {@link ASTNode}s. An absent context yields an empty list;
     * otherwise each {@code scriptStatement} child is visited.
     */
    @Override
    public List<ASTNode> visitScriptStatements(final ScriptStatementsContext ctx) {
        if (ctx == null) {
            return Collections.emptyList();
        }

        return mapToList(ctx.scriptStatement(), e -> (ASTNode) visit(e));
    }

    /**
     * Returns the module's {@link PackageNode}. The qualified name plus a trailing dot is set as
     * the package name, annotations from the declaration are copied onto the node, and the node
     * is positioned on {@code ctx}.
     */
    @Override
    public PackageNode visitPackageDeclaration(final PackageDeclarationContext ctx) {
        String packageName = this.visitQualifiedName(ctx.qualifiedName());
        moduleNode.setPackageName(packageName + DOT_STR);

        PackageNode packageNode = moduleNode.getPackage();

        packageNode.addAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));

        return configureAST(packageNode, ctx);
    }

    /**
     * Returns the {@link ImportNode} just added to the module, positioned on {@code ctx}.
     * Annotations are collected first. A module import is expanded by
     * {@code expandModuleImport}.
     * <p>
     * A static star import, a static member import, a type star import, or a single-type import
     * is recorded on the module. An alias, when present, is the simple name; otherwise the
     * simple name is the member or the last name element. For a static member import the
     * imported type's end position stops before the member name.
     * </p>
     */
    @Override
    public ImportNode visitImportDeclaration(final ImportDeclarationContext ctx) {
        List<AnnotationNode> annotations = this.visitAnnotationsOpt(ctx.annotationsOpt());

        if (asBoolean(ctx.MODULE())) {
            String moduleName = this.visitModuleQualifiedName(ctx.moduleQualifiedName());
            return expandModuleImport(moduleName, annotations, ctx);
        }

        boolean hasStatic = asBoolean(ctx.STATIC());
        boolean hasStar   = asBoolean(ctx.MUL());
        boolean hasAlias  = asBoolean(ctx.alias);

        ImportNode importNode;

        if (hasStatic) {
            if (hasStar) { // e.g. import static java.lang.Math.*
                String qualifiedName = this.visitQualifiedName(ctx.qualifiedName());
                ClassNode importType = makeClassNode(qualifiedName);
                configureAST(importType, ctx.qualifiedName());

                moduleNode.addStaticStarImport(importType.getText(), importType, annotations);
                importNode = last(moduleNode.getStaticStarImports().values());
            } else { // e.g. import static java.lang.Math.pow
                List<? extends QualifiedNameElementContext> identifierList = ctx.qualifiedName().qualifiedNameElement();
                int identifierListSize = identifierList.size();

                String qualifiedName = identifierList.stream().limit(identifierListSize - 1).map(ParseTree::getText).collect(Collectors.joining(DOT_STR));
                ClassNode importType = makeClassNode(qualifiedName);
                configureAST(importType, ctx.qualifiedName()); // qualifiedName() includes member name
                configureEndPosition(importType, identifierList.get(Math.max(0, identifierListSize - 2)).getStop());

                String memberName = identifierList.get(identifierListSize - 1).getText();
                String simpleName = hasAlias ? ctx.alias.getText() : memberName;

                moduleNode.addStaticImport(importType, memberName, simpleName, annotations);
                importNode = last(moduleNode.getStaticImports().values());
            }
        } else {
            if (hasStar) { // e.g. import java.util.*
                String qualifiedName = this.visitQualifiedName(ctx.qualifiedName());
                moduleNode.addStarImport(qualifiedName + DOT_STR, annotations);
                importNode = last(moduleNode.getStarImports());
            } else { // e.g. import java.util.Map
                String qualifiedName = this.visitQualifiedName(ctx.qualifiedName());
                ClassNode importType = makeClassNode(qualifiedName);
                configureAST(importType, ctx.qualifiedName());

                String simpleName = hasAlias ? ctx.alias.getText()
                                             : last(ctx.qualifiedName().qualifiedNameElement()).getText();

                moduleNode.addImport(simpleName, importType, annotations);
                importNode = last(moduleNode.getImports());
            }
        }

        return configureAST(importNode, ctx);
    }

    @Override
    public ModuleNode visitModuleCompilationUnit(final ModuleCompilationUnitContext ctx) {
        if (ctx.modularCompilationUnit() != null) {
            this.visitModularCompilationUnit(ctx.modularCompilationUnit());
        }
        if (this.numberFormatError != null) {
            throw createParsingFailedException(this.numberFormatError.getV2().getMessage(), this.numberFormatError.getV1());
        }
        return this.moduleNode;
    }

    @Override
    public ModuleNode visitModularCompilationUnit(final ModularCompilationUnitContext ctx) {
        for (ImportDeclarationContext importDeclaration : ctx.importDeclaration()) {
            this.visitImportDeclaration(importDeclaration);
        }
        if (ctx.moduleDeclaration() != null) {
            return this.visitModuleDeclaration(ctx.moduleDeclaration());
        }
        return this.moduleNode;
    }

    @Override
    public ModuleNode visitModuleDeclaration(final ModuleDeclarationContext ctx) {
        ModuleHeaderContext header = ctx.moduleHeader();
        if (header == null || header.moduleQualifiedName() == null) {
            return this.moduleNode;
        }
        boolean open = header.identifier() != null;
        String name = this.visitModuleQualifiedName(header.moduleQualifiedName());
        List<Directive> directives = new ArrayList<>();
        if (ctx.moduleDirectives() != null) {
            for (ModuleDirectiveContext directive : ctx.moduleDirectives().moduleDirective()) {
                Directive built = this.visitModuleDirective(directive);
                if (built != null) {
                    directives.add(built);
                }
            }
        }
        ModuleInfoNode declaration = new ModuleInfoNode(name, open, directives);
        declaration.addAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));
        configureAST(declaration, ctx);
        // The declaration is not a class (JLS §7.7). It stays on the module
        // and the compile unit, and is visited by its own phase operation.
        this.groovydocManager.handle(declaration, ctx);
        this.moduleNode.setModuleDeclaration(declaration);
        return this.moduleNode;
    }

    @Override
    public Directive visitModuleDirective(final ModuleDirectiveContext ctx) {
        if (ctx.requiresDirective() != null) {
            return this.visitRequiresDirective(ctx.requiresDirective());
        }
        if (ctx.exportsDirective() != null) {
            return this.visitExportsDirective(ctx.exportsDirective());
        }
        if (ctx.opensDirective() != null) {
            return this.visitOpensDirective(ctx.opensDirective());
        }
        if (ctx.usesDirective() != null) {
            return this.visitUsesDirective(ctx.usesDirective());
        }
        if (ctx.providesDirective() != null) {
            return this.visitProvidesDirective(ctx.providesDirective());
        }
        return null;
    }

    @Override
    public Requires visitRequiresDirective(final RequiresDirectiveContext ctx) {
        boolean transitive = false;
        boolean staticPhase = false;
        for (RequiresModifierContext modifier : ctx.requiresModifier()) {
            if (modifier.STATIC() != null) {
                if (staticPhase) {
                    throw createParsingFailedException("modifier 'static' appears more than once", modifier);
                }
                staticPhase = true;
            } else {
                if (transitive) {
                    throw createParsingFailedException("modifier 'transitive' appears more than once", modifier);
                }
                transitive = true;
            }
        }
        Requires requires = new Requires(this.visitModuleQualifiedName(ctx.moduleQualifiedName()), transitive, staticPhase);
        return configureAST(requires, ctx);
    }

    @Override
    public Exports visitExportsDirective(final ExportsDirectiveContext ctx) {
        Exports exports = new Exports(this.visitModuleQualifiedName(ctx.moduleQualifiedName()), targetModules(ctx.toClause()));
        return configureAST(exports, ctx);
    }

    @Override
    public Opens visitOpensDirective(final OpensDirectiveContext ctx) {
        Opens opens = new Opens(this.visitModuleQualifiedName(ctx.moduleQualifiedName()), targetModules(ctx.toClause()));
        return configureAST(opens, ctx);
    }

    @Override
    public Uses visitUsesDirective(final UsesDirectiveContext ctx) {
        return configureAST(new Uses(this.visitModuleQualifiedName(ctx.moduleQualifiedName())), ctx);
    }

    @Override
    public Provides visitProvidesDirective(final ProvidesDirectiveContext ctx) {
        List<String> providers = new ArrayList<>();
        for (ModuleQualifiedNameContext name : ctx.moduleQualifiedName()) {
            // moduleQualifiedName() also returns the service= label; that name is not a provider.
            if (name == ctx.service) {
                continue;
            }
            providers.add(this.visitModuleQualifiedName(name));
        }
        Provides provides = new Provides(this.visitModuleQualifiedName(ctx.service), providers);
        return configureAST(provides, ctx);
    }

    @Override
    public String visitModuleQualifiedName(final ModuleQualifiedNameContext ctx) {
        return joinQualifiedNameElements(ctx.qualifiedNameElement());
    }

    private List<String> targetModules(final ToClauseContext toClause) {
        if (toClause == null) {
            return List.of();
        }
        List<String> targets = new ArrayList<>();
        for (ModuleQualifiedNameContext name : toClause.moduleQualifiedName()) {
            targets.add(this.visitModuleQualifiedName(name));
        }
        return targets;
    }

    /**
     * Expands {@code import module java.base} into star imports for all
     * packages exported (unqualified) by the named module and, recursively,
     * by any modules it {@code requires transitive} (per JEP 511 / JLS §7.5.5).
     * {@code java.lang.} (implicitly shadowed per JLS §6.4.1) and packages already
     * covered by existing star or module-star imports are skipped; other Groovy
     * default packages (such as {@code java.util.}) are retained so ambiguity
     * across module imports (e.g. {@code java.base} and {@code java.desktop}) is
     * detected during semantic analysis.
     * <p>
     * Modules are located following JEP 261 search order ({@code --upgrade-module-path},
     * system modules, {@code --module-path}, and classpath fallback). Automatic modules
     * are supported — all packages in the module are imported since automatic modules
     * have no explicit exports.
     * <p>
     * The module name itself is also recorded on {@link ModuleNode#getModuleImports()}
     * so semantic analysis can verify named- and unnamed-module readability, report
     * unknown modules, apply {@code --add-exports}, and expand qualified exports
     * targeting the compiling module or self-module imports (JLS §7.5.5).
     */
    private ImportNode expandModuleImport(final String moduleName, final List<AnnotationNode> annotations, final ImportDeclarationContext ctx) {
        ImportNode recorded = configureAST(new ImportNode(moduleName), ctx);
        recorded.addAnnotations(annotations);
        moduleNode.addModuleImport(recorded);

        var finder = ModuleImportHelper.moduleFinder(sourceUnit);
        List<String> packageNames;
        try {
            packageNames = ModuleImportHelper.resolveModulePackages(moduleName, finder);
        } catch (IllegalArgumentException | FindException e) {
            // Defer unknown-module and finder-error reporting to semantic analysis so a named
            // module can import itself (JEP 511) regardless of source parse order.
            return recorded;
        }
        Set<String> skip = new HashSet<>();
        skip.add("java.lang.");
        moduleNode.getStarImports().stream().map(ImportNode::getPackageName).forEach(skip::add);
        moduleNode.getModuleStarImports().stream().map(ImportNode::getPackageName).forEach(skip::add);
        ImportNode lastImport = null;
        for (String pkg : packageNames) {
            String packageName = pkg + DOT_STR;
            if (skip.add(packageName)) {
                // Separate list so resolution can apply JLS §6.4.1 shadowing:
                // explicit/customizer star imports and implicit java.lang.* shadow import module.
                moduleNode.addModuleStarImport(packageName, annotations);
                lastImport = configureAST(last(moduleNode.getModuleStarImports()), ctx);
            }
        }
        return lastImport != null ? lastImport : recorded;
    }

    private static AnnotationNode makeAnnotationNode(final Class<? extends Annotation> type) {
        AnnotationNode node = new AnnotationNode(ClassHelper.make(type));
        // TODO: source offsets
        return node;
    }

    private static ClassNode makeClassNode(final String name) {
        ClassNode node = ClassHelper.make(name);
        // TODO: shared instances
        return node;
    }

    // statement { -------------------------------------------------------------

    /**
     * Builds an {@link AssertStatement} whose condition is a {@link BooleanExpression}. An
     * assignment used as the condition is rejected. {@code visitingAssertStatementCount} is
     * raised before the condition is visited, so a postfix operator inside the assertion is
     * positioned on the operator, and is lowered on the path that also visits the message
     * expression.
     */
    @Override
    public AssertStatement visitAssertStatement(final AssertStatementContext ctx) {
        visitingAssertStatementCount += 1;

        Expression conditionExpression = (Expression) this.visit(ctx.ce);

        if (conditionExpression instanceof BinaryExpression binaryExpression) {

            if (binaryExpression.getOperation().getType() == Types.ASSIGN) {
                throw createParsingFailedException("Assignment expression is not allowed in the assert statement", conditionExpression);
            }
        }

        BooleanExpression booleanExpression =
                configureAST(
                        new BooleanExpression(conditionExpression), conditionExpression);

        if (!asBoolean(ctx.me)) {
            return configureAST(
                    new AssertStatement(booleanExpression), ctx);
        }

        AssertStatement result = configureAST(new AssertStatement(booleanExpression,
                        (Expression) this.visit(ctx.me)),
                ctx);

        visitingAssertStatementCount -= 1;

        return result;
    }

    /**
     * Returns the {@link Statement} for an {@code if}/{@code else} or a {@code switch},
     * positioned on {@code ctx}. Any other conditional form is rejected.
     */
    @Override
    public Statement visitConditionalStatement(final ConditionalStatementContext ctx) {
        if (asBoolean(ctx.ifElseStatement())) {
            return configureAST(this.visitIfElseStatement(ctx.ifElseStatement()), ctx);
        } else if (asBoolean(ctx.switchStatement())) {
            return configureAST(this.visitSwitchStatement(ctx.switchStatement()), ctx);
        }

        throw createParsingFailedException("Unsupported conditional statement", ctx);
    }

    /**
     * Builds an {@link IfStatement}. The parenthesized condition becomes a
     * {@link BooleanExpression}. The then and else statements are unpacked, and a missing
     * {@code else} is {@link EmptyStatement#INSTANCE}.
     */
    @Override
    public IfStatement visitIfElseStatement(final IfElseStatementContext ctx) {
        Expression conditionExpression = this.visitExpressionInPar(ctx.expressionInPar());
        BooleanExpression booleanExpression = configureAST(new BooleanExpression(conditionExpression), conditionExpression);

        Statement thenStatement =                      this.unpackStatement((Statement) this.visit(ctx.tb))                          ;
        Statement elseStatement = ctx.ELSE() != null ? this.unpackStatement((Statement) this.visit(ctx.fb)) : EmptyStatement.INSTANCE;

        return configureAST(new IfStatement(booleanExpression, thenStatement, elseStatement), ctx);
    }

    /**
     * Returns the loop {@link Statement}, positioned on {@code ctx}. The loop context is pushed
     * as the innermost breakable construct while its statement is visited, then popped.
     */
    @Override
    public Statement visitLoopStmtAlt(final LoopStmtAltContext ctx) {
        switchExpressionRuleContextStack.push(ctx);
        try {
            return configureAST((Statement) this.visit(ctx.loopStatement()), ctx);
        } finally {
            switchExpressionRuleContextStack.pop();
        }
    }

    /**
     * Builds a {@link ForStatement} from {@code visitForControl} applied to the unpacked body,
     * then adds any statement annotations. When {@code await} is present the statement is
     * wrapped by {@code AsyncTransformHelper.wrapForAwaitLoop} and positioned on {@code ctx}.
     */
    @Override
    public Statement visitForStmtAlt(final ForStmtAltContext ctx) {
        boolean isForAwait = asBoolean(ctx.AWAIT());
        Function<Statement, ForStatement> maker = this.visitForControl(ctx.forControl());

        Statement loopBody = this.unpackStatement((Statement) this.visit(ctx.statement()));

        ForStatement forStatement = configureAST(maker.apply(loopBody), ctx);
        visitAnnotationsOpt(ctx.annotationsOpt()).forEach(forStatement::addStatementAnnotation);

        if (isForAwait) {
            // numbered per source unit, so the generated name does not depend on compile order (GROOVY-12712)
            return configureAST(AsyncTransformHelper.wrapForAwaitLoop(forStatement, ++forAwaitLoopCount), ctx);
        }

        return forStatement;
    }

    /**
     * Returns the {@link Function} that builds a {@link ForStatement} from a loop body. An
     * enhanced for-control and a classic for-control are dispatched to their own visitors; any
     * other form is rejected.
     */
    @Override
    public Function<Statement, ForStatement> visitForControl(final ForControlContext ctx) {
        // e.g. `for (var e : x) { }` and `for (e in x) { }`
        EnhancedForControlContext enhancedCtx = ctx.enhancedForControl();
        if (asBoolean(enhancedCtx)) {
            return this.visitEnhancedForControl(enhancedCtx);
        }

        // e.g. `for (int i = 0, n = 10; i < n; i += 1) { }`
        OriginalForControlContext originalCtx = ctx.originalForControl();
        if (asBoolean(originalCtx)) {
            return this.visitOriginalForControl(originalCtx);
        }

        throw createParsingFailedException("Unsupported for control: " + ctx.getText(), ctx);
    }

    /**
     * Returns a {@link Function} that builds a for-each {@link ForStatement}. The optional index
     * parameter and the value parameter (type, name, and modifiers) are captured now. The
     * collection expression is visited only when that function is applied.
     */
    @Override
    public Function<Statement, ForStatement> visitEnhancedForControl(final EnhancedForControlContext ctx) {
        var indexParameter = asBoolean(ctx.indexVariable()) ? this.visitIndexVariable(ctx.indexVariable()) : null;

        var valueParameter = configureAST(new Parameter(this.visitType(ctx.type()), this.visitVariableDeclaratorId(ctx.variableDeclaratorId()).getName()), ctx.variableDeclaratorId());
        ModifierManager modifierManager = new ModifierManager(this, this.visitVariableModifiersOpt(ctx.variableModifiersOpt()));
        modifierManager.processParameter(valueParameter);

        return (body) -> new ForStatement(indexParameter, valueParameter, (Expression) this.visit(ctx.expression()), body);
    }

    /**
     * Builds the index {@link Parameter} of a for-each loop. A built-in primitive whose spelling
     * is not three characters is rejected. The parameter type is {@code int}, the name is the
     * identifier, and the parameter is final.
     */
    @Override
    public Parameter visitIndexVariable(final IndexVariableContext ctx) {
        var primitiveType = ctx.BuiltInPrimitiveType();
        if (primitiveType != null && primitiveType.getText().length() != 3) {
            throw this.createParsingFailedException(primitiveType.getText() + " is not allowed here", ctx);
        }

        var indexParameter = configureAST(new Parameter(ClassHelper.int_TYPE, this.visitIdentifier(ctx.identifier())), ctx.identifier());
        indexParameter.setModifiers(Opcodes.ACC_FINAL);
        return indexParameter;
    }

    /**
     * Returns a {@link Function} that builds a classic {@link ForStatement}. Init, condition,
     * and update are visited immediately and stored in a {@link ClosureListExpression}; a
     * missing condition is {@link EmptyExpression#INSTANCE}. That list is positioned on the
     * for-control, including the semicolons, and the function only attaches the body.
     */
    @Override
    public Function<Statement, ForStatement> visitOriginalForControl(final OriginalForControlContext ctx) {
        ClosureListExpression closureListExpression = new ClosureListExpression();
        closureListExpression.addExpression(this.visitForInit(ctx.forInit()));
        ExpressionContext expressionCtx = ctx.expression();
        closureListExpression.addExpression(expressionCtx != null ? (Expression) this.visit(expressionCtx) : EmptyExpression.INSTANCE);
        closureListExpression.addExpression(this.visitForUpdate(ctx.forUpdate()));
        // for-control span, including `;;`; empty init/cond/update slots stay at -1
        configureAST(closureListExpression, ctx);

        return (body) -> new ForStatement(closureListExpression, body);
    }

    /**
     * Returns the init {@link Expression} of a classic {@code for}. An absent context yields
     * {@link EmptyExpression#INSTANCE}. A local-variable declaration becomes that single
     * declaration, or a {@link ClosureListExpression} when several are declared together. An
     * expression list becomes one expression, or a {@link ClosureListExpression} when it has
     * more than one element.
     */
    @Override
    public Expression visitForInit(final ForInitContext ctx) {
        if (!asBoolean(ctx)) {
            return EmptyExpression.INSTANCE;
        }

        if (asBoolean(ctx.localVariableDeclaration())) {
            DeclarationListStatement declarationListStatement = this.visitLocalVariableDeclaration(ctx.localVariableDeclaration());
            List<? extends Expression> declarationExpressions = declarationListStatement.getDeclarationExpressions();

            if (declarationExpressions.size() == 1) {
                return configureAST(declarationExpressions.get(0), ctx);
            } else {
                return configureAST(new ClosureListExpression((List<Expression>) declarationExpressions), ctx);
            }
        }

        if (asBoolean(ctx.expressionList())) {
            return this.translateExpressionList(ctx.expressionList());
        }

        throw createParsingFailedException("Unsupported for init: " + ctx.getText(), ctx);
    }

    /**
     * Returns the update {@link Expression} of a classic {@code for}. An absent context yields
     * {@link EmptyExpression#INSTANCE}; otherwise the expression list becomes one expression, or
     * a {@link ClosureListExpression} when it has more than one element.
     */
    @Override
    public Expression visitForUpdate(final ForUpdateContext ctx) {
        if (!asBoolean(ctx)) {
            return EmptyExpression.INSTANCE;
        }

        return this.translateExpressionList(ctx.expressionList());
    }

    private Expression translateExpressionList(final ExpressionListContext ctx) {
        List<Expression> expressionList = this.visitExpressionList(ctx);

        if (expressionList.size() == 1) {
            return configureAST(expressionList.get(0), ctx);
        } else {
            return configureAST(new ClosureListExpression(expressionList), ctx);
        }
    }

    /**
     * Builds a {@link WhileStatement} from the parenthesized condition and the unpacked body,
     * adds any statement annotations, and positions the node on {@code ctx}.
     */
    @Override
    public WhileStatement visitWhileStmtAlt(final WhileStmtAltContext ctx) {
        Tuple2<BooleanExpression, Statement> conditionAndBlock = createLoopConditionExpressionAndBlock(ctx.expressionInPar(), ctx.statement());

        WhileStatement whileStatement = configureAST(new WhileStatement(conditionAndBlock.getV1(), conditionAndBlock.getV2()), ctx);
        visitAnnotationsOpt(ctx.annotationsOpt()).forEach(whileStatement::addStatementAnnotation);
        return whileStatement;
    }

    /**
     * Builds a {@link DoWhileStatement} from the parenthesized condition and the unpacked body,
     * adds any statement annotations, and positions the node on {@code ctx}.
     */
    @Override
    public DoWhileStatement visitDoWhileStmtAlt(final DoWhileStmtAltContext ctx) {
        Tuple2<BooleanExpression, Statement> conditionAndBlock = createLoopConditionExpressionAndBlock(ctx.expressionInPar(), ctx.statement());

        DoWhileStatement doWhileStatement = configureAST(new DoWhileStatement(conditionAndBlock.getV1(), conditionAndBlock.getV2()), ctx);
        visitAnnotationsOpt(ctx.annotationsOpt()).forEach(doWhileStatement::addStatementAnnotation);
        return doWhileStatement;
    }

    private Tuple2<BooleanExpression, Statement> createLoopConditionExpressionAndBlock(final ExpressionInParContext eipc, final StatementContext sc) {
        Expression conditionExpression = this.visitExpressionInPar(eipc);
        BooleanExpression booleanExpression = configureAST(new BooleanExpression(conditionExpression), conditionExpression);

        Statement loopBlock = this.unpackStatement((Statement) this.visit(sc));

        return tuple(booleanExpression, loopBlock);
    }

    /**
     * Builds a {@link TryCatchStatement}. A {@code try} with neither resources, a {@code catch},
     * nor a {@code finally} is rejected. Resources and every catch clause are added (multi-catch
     * clauses are flattened into one list), a missing {@code finally} is empty, and the node is
     * positioned on {@code ctx}, the try-with-resources transform is applied, and the result is
     * positioned on {@code ctx} again.
     */
    @Override
    public Statement visitTryCatchStatement(final TryCatchStatementContext ctx) {
        boolean resourcesExists = asBoolean(ctx.resources());
        boolean catchExists = asBoolean(ctx.catchClause());
        boolean finallyExists = asBoolean(ctx.finallyBlock());

        if (!(resourcesExists || catchExists || finallyExists)) {
            throw createParsingFailedException("Either a catch or finally clause or both is required for a try-catch-finally statement", ctx);
        }

        TryCatchStatement tryCatchStatement =
                new TryCatchStatement((Statement) this.visit(ctx.block()),
                        this.visitFinallyBlock(ctx.finallyBlock()));

        if (resourcesExists) {
            this.visitResources(ctx.resources()).forEach(tryCatchStatement::addResource);
        }

        ctx.catchClause().stream().map(this::visitCatchClause)
                .reduce(new LinkedList<>(), (r, e) -> {
                    r.addAll(e); // merge several LinkedList<CatchStatement> instances into one LinkedList<CatchStatement> instance
                    return r;
                })
                .forEach(tryCatchStatement::addCatch);

        return configureAST(
                tryWithResourcesASTTransformation.transform(
                        configureAST(tryCatchStatement, ctx)),
                ctx);
    }

    /**
     * Returns the resource {@link ExpressionStatement}s of a try-with-resources header by
     * delegating to {@link #visitResourceList}.
     */
    @Override
    public List<ExpressionStatement> visitResources(final ResourcesContext ctx) {
        return this.visitResourceList(ctx.resourceList());
    }

    /**
     * Returns one {@link ExpressionStatement} per resource, in source order, by visiting each
     * {@code resource} child.
     */
    @Override
    public List<ExpressionStatement> visitResourceList(final ResourceListContext ctx) {
        return ctx.resource().stream().map(this::visitResource).collect(Collectors.toList());
    }

    /**
     * Returns the {@link ExpressionStatement} for one try-with-resources resource. A
     * local-variable declaration is used as-is and must declare exactly one variable.
     * <p>
     * An expression must be an assignment to a variable or a bare variable. A bare variable is
     * rewritten by the try-with-resources transform. Either form is then rebuilt as a
     * {@link DeclarationExpression} whose left side is a {@link VariableExpression} of the
     * assignment's left text, and that declaration is wrapped in an {@link ExpressionStatement}
     * positioned on {@code ctx}.
     * </p>
     */
    @Override
    public ExpressionStatement visitResource(final ResourceContext ctx) {
        if (asBoolean(ctx.localVariableDeclaration())) {
            List<ExpressionStatement> declarationStatements = this.visitLocalVariableDeclaration(ctx.localVariableDeclaration()).getDeclarationStatements();

            if (declarationStatements.size() > 1) {
                throw createParsingFailedException("Multi resources can not be declared in one statement", ctx);
            }

            return declarationStatements.get(0);
        } else if (asBoolean(ctx.expression())) {
            Expression expression = (Expression) this.visit(ctx.expression());
            boolean isVariableDeclaration = expression instanceof BinaryExpression
                    && Types.ASSIGN == ((BinaryExpression) expression).getOperation().getType()
                    && ((BinaryExpression) expression).getLeftExpression() instanceof VariableExpression;
            boolean isVariableAccess = expression instanceof VariableExpression;

            if (!(isVariableDeclaration || isVariableAccess)) {
                throw createParsingFailedException("Only variable declarations or variable access are allowed to declare resource", ctx);
            }
            BinaryExpression assignmentExpression;

            if (isVariableDeclaration) {
                assignmentExpression = (BinaryExpression) expression;
            } else if (isVariableAccess) {
                assignmentExpression = tryWithResourcesASTTransformation.transformResourceAccess(expression);
            } else {
                throw createParsingFailedException("Unsupported resource declaration", ctx);
            }

            return configureAST(
                    new ExpressionStatement(
                            configureAST(
                                    new DeclarationExpression(
                                            configureAST(
                                                    new VariableExpression(assignmentExpression.getLeftExpression().getText()),
                                                    assignmentExpression.getLeftExpression()
                                            ),
                                            assignmentExpression.getOperation(),
                                            assignmentExpression.getRightExpression()
                                    ), ctx)
                    ), ctx);
        }

        throw createParsingFailedException("Unsupported resource declaration: " + ctx.getText(), ctx);
    }

    /**
     * Multi-catch(1..*) clause will be unpacked to several normal catch clauses, so the return type is List.
     * The parameter of each clause unpacked from a multi-catch carries all the types of the multi-catch,
     * as node metadata under the key {@code CatchStatement.class}, so the type checker can treat it as
     * the union of those types, as javac does.
     *
     * @param ctx the parse tree
     * @return a list of CatchStatement instances
     */
    @Override
    public List<CatchStatement> visitCatchClause(final CatchClauseContext ctx) {
        List<ClassNode> catchTypes = this.visitCatchType(ctx.catchType());
        return catchTypes.stream()
                .map(e -> {
                    Parameter parameter = new Parameter(e, this.visitVariableDeclaratorId(ctx.variableDeclaratorId()).getName());
                    if (catchTypes.size() > 1) { // GROOVY-12906
                        parameter.putNodeMetaData(CatchStatement.class, catchTypes.toArray(ClassNode.EMPTY_ARRAY));
                    }
                    return configureAST(new CatchStatement(parameter, this.visitBlock(ctx.block())), ctx);
                })
                .collect(Collectors.toList());
    }

    /**
     * Returns the exception types of a {@code catch}. An absent context yields a single dynamic
     * type; otherwise each qualified class name is visited.
     */
    @Override
    public List<ClassNode> visitCatchType(final CatchTypeContext ctx) {
        if (!asBoolean(ctx)) {
            return Collections.singletonList(ClassHelper.dynamicType());
        }

        return ctx.qualifiedClassName().stream()
                .map(this::visitQualifiedClassName)
                .collect(Collectors.toList());
    }

    /**
     * Returns the {@code finally} {@link Statement}. An absent context yields
     * {@link EmptyStatement#INSTANCE}; otherwise the block is wrapped in a block statement and
     * positioned on {@code ctx}.
     */
    @Override
    public Statement visitFinallyBlock(final FinallyBlockContext ctx) {
        if (!asBoolean(ctx)) {
            return EmptyStatement.INSTANCE;
        }

        return configureAST(
                this.createBlockStatement((Statement) this.visit(ctx.block())),
                ctx);
    }

    /**
     * Builds a {@link SwitchStatement} whose selector is the parenthesized expression. The
     * switch context is pushed while the groups are visited. Each group is flattened into case
     * statements and at most one default statement.
     * <p>
     * A second default is rejected, and a default that is not the last branch is rejected. The
     * error is anchored on the default keyword when that token was recorded. A missing default
     * is {@link EmptyStatement#INSTANCE}.
     * </p>
     */
    @Override
    public SwitchStatement visitSwitchStatement(final SwitchStatementContext ctx) {
        switchExpressionRuleContextStack.push(ctx);
        try {
            List<Statement> statementList = ctx.switchBlockStatementGroup().stream()
                    .flatMap(g -> this.visitSwitchBlockStatementGroup(g).stream())
                    .toList();

            List<CaseStatement> caseStatementList = new ArrayList<>(statementList.size());
            List<Statement> defaultStatementList = new ArrayList<>(0);

            statementList.forEach(e -> {
                if (e instanceof CaseStatement) {
                    caseStatementList.add((CaseStatement) e);
                } else if (isTrue(e, IS_SWITCH_DEFAULT)) {
                    defaultStatementList.add(e);
                }
            });

            int defaultStatementListSize = defaultStatementList.size();
            if (defaultStatementListSize > 1) {
                Statement duplicate = defaultStatementList.get(1);
                Token keyword = duplicate.getNodeMetaData(SWITCH_DEFAULT_KEYWORD);
                if (keyword != null) {
                    throw createParsingFailedException("A switch can have only one default branch", keyword);
                }
                throw createParsingFailedException("A switch can have only one default branch", duplicate);
            }

            if (defaultStatementListSize > 0 && last(statementList) instanceof CaseStatement) {
                Statement deflt = defaultStatementList.get(0);
                Token keyword = deflt.getNodeMetaData(SWITCH_DEFAULT_KEYWORD);
                if (keyword != null) {
                    throw createParsingFailedException("A default branch must appear as the last branch of a switch", keyword);
                }
                throw createParsingFailedException("A default branch must appear as the last branch of a switch", deflt);
            }

            return configureAST(
                    new SwitchStatement(
                            this.visitExpressionInPar(ctx.expressionInPar()),
                            caseStatementList,
                            defaultStatementListSize == 0 ? EmptyStatement.INSTANCE : defaultStatementList.get(0)
                    ),
                    ctx);
        } finally {
            switchExpressionRuleContextStack.pop();
        }
    }

    /**
     * Returns the {@link Statement}s for one switch group, one per label. The last {@code case}
     * label carries the group body when a body is present; earlier case labels get
     * {@link EmptyStatement#INSTANCE} and are positioned on the group's first {@code case}
     * token.
     * <p>
     * A {@code default} label is the group body, or a fresh empty statement positioned on the
     * {@code default} token when the group has no body. That statement is marked as the switch
     * default and remembers the keyword token.
     * </p>
     */
    @Override
    public List<Statement> visitSwitchBlockStatementGroup(final SwitchBlockStatementGroupContext ctx) {
        List<? extends SwitchLabelContext> labels = ctx.switchLabel();
        int labelCount = labels.size();
        BlockStatementsContext bodyCtx = ctx.blockStatements();
        boolean hasBody = bodyCtx != null;
        Token[] firstCaseLabel = new Token[1];

        return labels.stream()
                .map(this::visitSwitchLabel)
                .collect(
                        () -> new ArrayList<>(Math.max(4, labelCount)),
                        (statementList, tuple) -> {
                            Token labelToken = tuple.getV1();
                            switch (labelToken.getType()) {
                                case CASE:
                                    if (firstCaseLabel[0] == null) {
                                        firstCaseLabel[0] = labelToken;
                                    }
                                    Statement caseStatement = new CaseStatement(
                                            tuple.getV2(),
                                            // the last label carries the body; an empty final case falls through
                                            (statementList.size() == labelCount - 1 && hasBody) ? this.visitBlockStatements(bodyCtx) : EmptyStatement.INSTANCE
                                    );
                                    statementList.add(configureAST(caseStatement, firstCaseLabel[0]));
                                    break;
                                case DEFAULT:
                                    Statement defaultStatement;
                                    if (hasBody) {
                                        defaultStatement = this.visitBlockStatements(bodyCtx);
                                    } else {
                                        // not EmptyStatement.INSTANCE: the default flag is per occurrence
                                        defaultStatement = configureAST(new EmptyStatement(), labelToken);
                                    }
                                    defaultStatement.putNodeMetaData(IS_SWITCH_DEFAULT, Boolean.TRUE);
                                    defaultStatement.putNodeMetaData(SWITCH_DEFAULT_KEYWORD, labelToken);
                                    statementList.add(defaultStatement);
                                    break;
                                default:
                                    break;
                            }
                        },
                        List::addAll);
    }

    /**
     * Returns the keyword {@link Token} paired with its label {@link Expression}. {@code case}
     * visits the expression; {@code default} uses {@link EmptyExpression#INSTANCE}. Any other
     * label is rejected.
     */
    @Override
    public Tuple2<Token, Expression> visitSwitchLabel(final SwitchLabelContext ctx) {
        if (asBoolean(ctx.CASE())) {
            return tuple(ctx.CASE().getSymbol(), (Expression) this.visit(ctx.expression()));
        } else if (asBoolean(ctx.DEFAULT())) {
            return tuple(ctx.DEFAULT().getSymbol(), EmptyExpression.INSTANCE);
        }

        throw createParsingFailedException("Unsupported switch label: " + ctx.getText(), ctx);
    }

    /**
     * Builds a {@link SynchronizedStatement} from the parenthesized expression and the block,
     * positioned on {@code ctx}.
     */
    @Override
    public SynchronizedStatement visitSynchronizedStmtAlt(final SynchronizedStmtAltContext ctx) {
        return configureAST(
                new SynchronizedStatement(this.visitExpressionInPar(ctx.expressionInPar()), this.visitBlock(ctx.block())),
                ctx);
    }

    /**
     * Builds a {@link ReturnStatement}. A {@code return} inside a switch expression that
     * produces a value is rejected. A missing expression is
     * {@link ConstantExpression#EMPTY_EXPRESSION}.
     */
    @Override
    public ReturnStatement visitReturnStmtAlt(final ReturnStmtAltContext ctx) {
        if (isInsideSwitchExpression()) {
            throw createParsingFailedException("switch expression does not support `return`", ctx);
        }

        return configureAST(new ReturnStatement(asBoolean(ctx.expression())
                        ? (Expression) this.visit(ctx.expression())
                        : ConstantExpression.EMPTY_EXPRESSION),
                ctx);
    }

    /**
     * Builds a {@link ThrowStatement} for the visited expression, positioned on {@code ctx}.
     */
    @Override
    public ThrowStatement visitThrowStmtAlt(final ThrowStmtAltContext ctx) {
        return configureAST(
                new ThrowStatement((Expression) this.visit(ctx.expression())),
                ctx);
    }

    /**
     * Returns the nested {@link Statement} after adding the identifier as a statement label. The
     * statement node itself is not rebuilt.
     */
    @Override
    public Statement visitLabeledStmtAlt(final LabeledStmtAltContext ctx) {
        Statement statement = (Statement) this.visit(ctx.statement());

        statement.addStatementLabel(this.visitIdentifier(ctx.identifier()));

        return statement;
    }

    /**
     * Builds a {@link BreakStatement}. A {@code break} whose innermost breakable construct is a
     * switch expression that produces a value is rejected. The label is the identifier when one
     * is present, otherwise {@code null}.
     */
    @Override
    public BreakStatement visitBreakStatement(final BreakStatementContext ctx) {
        if (isEnclosingSwitchExpression()) {
            throw createParsingFailedException("switch expression does not support `break`", ctx);
        }

        String label = asBoolean(ctx.identifier())
                ? this.visitIdentifier(ctx.identifier())
                : null;

        return configureAST(new BreakStatement(label), ctx);
    }

    /**
     * Builds a {@link YieldStatement} for the visited expression, positioned on {@code ctx}.
     */
    @Override
    public YieldStatement visitYieldStatement(final YieldStatementContext ctx) {
        return configureAST(yieldS((Expression) this.visit(ctx.expression())), ctx);
    }

    /**
     * Builds an {@link ExpressionStatement} whose expression is the call produced by
     * {@code AsyncTransformHelper.buildYieldReturnCall} for the visited expression.
     */
    @Override
    public ExpressionStatement visitYieldReturnStmtAlt(final YieldReturnStmtAltContext ctx) {
        Expression expr = (Expression) this.visit(ctx.expression());
        return configureAST(new ExpressionStatement(AsyncTransformHelper.buildYieldReturnCall(expr)), ctx);
    }

    /**
     * Returns the {@link YieldStatement} from {@link #visitYieldStatement}, positioned on
     * {@code ctx}.
     */
    @Override
    public YieldStatement visitYieldStmtAlt(final YieldStmtAltContext ctx) {
        return configureAST(this.visitYieldStatement(ctx.yieldStatement()), ctx);
    }

    /**
     * Builds an {@link ExpressionStatement} whose expression is the call produced by
     * {@code AsyncTransformHelper.buildDeferCall}. {@code defer} is rejected unless the
     * innermost closure or lambda frame is the closure of an {@code async} expression; a nested
     * closure inside that frame gets a distinct error.
     * <p>
     * A closure expression is passed through as the action. Any other statement expression is
     * wrapped in a closure whose body is that statement and whose source position is the
     * statement.
     * </p>
     */
    @Override
    public ExpressionStatement visitDeferStmtAlt(final DeferStmtAltContext ctx) {
        if (!Boolean.TRUE.equals(asyncClosureStack.peek())) {
            throw createParsingFailedException(
                    asyncClosureStack.contains(Boolean.TRUE)
                            ? "defer must be used directly in the body of an async closure, not in a nested closure"
                            : "defer must be used inside an async closure",
                    ctx);
        }
        Expression action;
        ExpressionStatement stmtExprStmt = (ExpressionStatement) this.visit(ctx.statementExpression());
        Expression expr = stmtExprStmt.getExpression();
        if (expr instanceof ClosureExpression) {
            action = expr;
        } else {
            ClosureExpression wrapper = new ClosureExpression(Parameter.EMPTY_ARRAY, block(stmtExprStmt));
            wrapper.setSourcePosition(stmtExprStmt);
            action = wrapper;
        }
        return configureAST(new ExpressionStatement(AsyncTransformHelper.buildDeferCall(action)), ctx);
    }

    /**
     * Builds a {@link ContinueStatement}. A {@code continue} whose innermost breakable construct
     * is a switch expression that produces a value is rejected. The label is the identifier when
     * one is present, otherwise {@code null}.
     */
    @Override
    public ContinueStatement visitContinueStatement(final ContinueStatementContext ctx) {
        if (isEnclosingSwitchExpression()) {
            throw createParsingFailedException("switch expression does not support `continue`", ctx);
        }

        String label = asBoolean(ctx.identifier())
                ? this.visitIdentifier(ctx.identifier())
                : null;

        return configureAST(new ContinueStatement(label), ctx);
    }

    /**
     * Returns the {@link SwitchExpression} from {@link #visitSwitchExpression}, positioned on
     * {@code ctx}.
     */
    @Override
    public Expression visitSwitchExprAlt(final SwitchExprAltContext ctx) {
        return configureAST(this.visitSwitchExpression(ctx.switchExpression()), ctx);
    }

    /**
     * Builds a {@link SwitchExpression} as specified by JEP 361.
     * Arrow arms that are a single expression become {@link YieldStatement}s;
     * colon arms use explicit {@code yield}.
     * <p>
     * A pattern label (GEP-19) is a {@link PatternExpression}; its matching
     * code is derived later by {@link PatternLowering}.
     */
    @Override
    public SwitchExpression visitSwitchExpression(final SwitchExpressionContext ctx) {
        switchExpressionRuleContextStack.push(ctx);
        try {
            validateSwitchExpressionLabels(ctx);
            List<Statement> statementList = ctx.switchBlockStatementExpressionGroup().stream()
                    .flatMap(g -> this.visitSwitchBlockStatementExpressionGroup(g).stream())
                    .toList();
            if (statementList.isEmpty()) {
                throw createParsingFailedException("`case` or `default` branches are expected", ctx.LBRACE());
            }

            // Last group must complete: every path yields or throws (JEP 361).
            // Intermediate colon groups may still fall through. Arrow arms
            // are independent: any arm that completes normally is incomplete.
            // Statement-position switches with an incomplete arrow block are
            // rewritten to SwitchStatement in visitCommandExprAlt.
            Statement lastArm = last(statementList);
            if (switchArmsIncomplete(statementList) && !isSwitchUsedAsStatement(ctx)) {
                throw createParsingFailedException("`yield` or `throw` is expected", lastArm);
            }

            List<CaseStatement> caseStatements = new ArrayList<>(statementList.size());
            Statement defaultStatement = null;
            for (Statement statement : statementList) {
                if (statement instanceof CaseStatement caseStatement) {
                    if (defaultStatement != null) {
                        throw createParsingFailedException("default case should appear last", defaultStatement);
                    }
                    caseStatements.add(caseStatement);
                } else if (isTrue(statement, IS_SWITCH_DEFAULT)) {
                    if (defaultStatement != null) {
                        throw createParsingFailedException("switch expression should have only one default case", statement);
                    }
                    defaultStatement = statement;
                }
            }

            return configureAST(
                    new SwitchExpression(
                            this.visitExpressionInPar(ctx.expressionInPar()),
                            caseStatements,
                            defaultStatement != null ? defaultStatement : EmptyStatement.INSTANCE),
                    ctx);
        } finally {
            switchExpressionRuleContextStack.pop();
        }
    }

    /**
     * Returns the case and default {@link Statement}s of one switch-expression group. The group
     * must have a label, and an arrow label cannot share the group with another label.
     * <p>
     * The arm is built by {@code switchExpressionArm}: an arrow arm must be a single statement,
     * an expression statement becomes a {@link YieldStatement}, and an empty arrow arm is kept
     * only when the enclosing switch is in statement position. Only the last label receives that
     * arm; earlier labels in the group get an empty statement. A {@code default} arm is marked
     * as the switch default.
     * </p>
     */
    @Override
    public List<Statement> visitSwitchBlockStatementExpressionGroup(final SwitchBlockStatementExpressionGroupContext ctx) {
        List<SwitchExpressionLabel> labels = ctx.switchExpressionLabel().stream()
                .map(this::switchExpressionLabel)
                .toList();
        if (labels.isEmpty()) {
            throw createParsingFailedException("`case` or `default` branches are expected", ctx);
        }

        if (labels.size() > 1 && labels.stream().anyMatch(SwitchExpressionLabel::isArrow)) {
            throw createParsingFailedException("`case ... ->` does not support falling through cases", labels.get(0).keyword());
        }

        BlockStatement arm = this.switchExpressionArm(ctx, labels.get(0).isArrow());
        Token firstKeyword = labels.get(0).keyword();
        SwitchExpressionLabel lastLabel = last(labels);

        return labels.stream().collect(
                ArrayList::new,
                (cases, label) -> this.addSwitchExpressionCases(cases, label, arm, firstKeyword, label == lastLabel),
                ArrayList::addAll);
    }

    private BlockStatement switchExpressionArm(final SwitchBlockStatementExpressionGroupContext ctx, final boolean arrow) {
        BlockStatement block = this.visitBlockStatements(ctx.blockStatements());
        List<Statement> statements = block.getStatements();
        if (statements.isEmpty()) {
            if (arrow && isEnclosingSwitchUsedAsStatement()) {
                return block;
            }
            throw createParsingFailedException("`yield` is expected", ctx.blockStatements());
        }
        if (!arrow) {
            return block;
        }
        if (statements.size() > 1) {
            throw createParsingFailedException("Arrow switch cases must contain a single statement, but " + statements.size() + " were found", ctx.blockStatements());
        }

        Statement body = unwrapSingletonBlock(statements.get(0));
        if (body instanceof YieldStatement || body instanceof ThrowStatement) {
            return configureAST(createBlockStatement(body), body);
        }
        if (body instanceof ExpressionStatement expressionStatement) {
            return configureAST(
                    createBlockStatement(configureAST(yieldS(expressionStatement.getExpression()), body)),
                    body);
        }
        if (mayCompleteNormally(body) && !isEnclosingSwitchUsedAsStatement()) {
            throw createParsingFailedException("`yield` or `throw` is expected", body);
        }
        return configureAST(createBlockStatement(body), body);
    }

    private void addSwitchExpressionCases(
            final List<Statement> cases,
            final SwitchExpressionLabel label,
            final BlockStatement arm,
            final Token firstKeyword,
            final boolean lastLabel) {
        switch (label.keyword().getType()) {
            case CASE -> {
                List<Expression> values = label.values();
                for (int i = 0, n = values.size(); i < n; i++) {
                    Expression value = values.get(i);
                    Statement code = lastLabel && i == n - 1 ? arm : EmptyStatement.INSTANCE;
                    CaseStatement caseStatement = new CaseStatement(value, code);
                    caseStatement.setArrow(label.isArrow());
                    cases.add(configureAST(caseStatement, firstKeyword));
                }
            }
            case DEFAULT -> {
                arm.putNodeMetaData(IS_SWITCH_DEFAULT, Boolean.TRUE);
                cases.add(arm);
            }
            default -> throw createParsingFailedException("Unsupported switch label: " + label.keyword().getText(), label.keyword());
        }
    }

    private static Statement unwrapSingletonBlock(final Statement statement) {
        if (statement instanceof BlockStatement block && block.getStatements().size() == 1) {
            return block.getStatements().get(0);
        }
        return statement;
    }

    /**
     * True when the arms of this {@code switch} need not yield: it makes up a
     * whole statement whose value is either discarded or an implicit return,
     * so an incomplete arm rewrites it to a {@code SwitchStatement}. Nested
     * {@code case L -> switch (...)} follows its own switch: the inner one is
     * an expression only where the outer produces a value.
     */
    private boolean isSwitchUsedAsStatement(final SwitchExpressionContext ctx) {
        StatementContext statement = switchAsStatement(ctx);
        return statement != null && !isSwitchValueUsed(statement);
    }

    /** Whether a switch-expression group uses arrow labels, making its sole statement the arm value. */
    private static boolean isArrowGroup(final SwitchBlockStatementExpressionGroupContext group) {
        return group.switchExpressionLabel(0).ac.getType() == ARROW;
    }

    private boolean isEnclosingSwitchUsedAsStatement() {
        ParserRuleContext ctx = switchExpressionRuleContextStack.peek();
        return ctx instanceof SwitchExpressionContext seCtx && isSwitchUsedAsStatement(seCtx);
    }

    /**
     * Whether the innermost breakable construct is a switch that produces a
     * value, which {@code break} and {@code continue} cannot leave (JEP 361).
     * In statement position both target the switch or an enclosing loop, as
     * in Java.
     */
    private boolean isEnclosingSwitchExpression() {
        ParserRuleContext ctx = switchExpressionRuleContextStack.peek();
        return ctx instanceof SwitchExpressionContext seCtx && !isSwitchUsedAsStatement(seCtx);
    }

    private static boolean switchArmsIncomplete(final List<Statement> statementList) {
        boolean arrow = false;
        for (Statement statement : statementList) {
            if (statement instanceof CaseStatement cs && cs.isArrow()) {
                arrow = true;
                break;
            }
        }
        if (arrow) {
            for (Statement statement : statementList) {
                Statement code = statement instanceof CaseStatement cs ? cs.getCode() : statement;
                // Comma-separated `case 1, 2 ->` desugars to empty prefixes
                // that fall through into the shared arm; those are not incomplete.
                if (!code.isEmpty() && mayCompleteNormally(code)) {
                    return true;
                }
            }
            return false;
        }
        Statement last = last(statementList);
        Statement lastCode = last instanceof CaseStatement cs ? cs.getCode() : last;
        return mayCompleteNormally(lastCode);
    }

    private static boolean switchExpressionHasIncompleteArm(final SwitchExpression expression) {
        for (CaseStatement caseStatement : expression.getCaseStatements()) {
            Statement code = caseStatement.getCode();
            if (!code.isEmpty() && mayCompleteNormally(code)) {
                return true;
            }
        }
        Statement dflt = expression.getDefaultStatement();
        return dflt != null && !dflt.isEmpty() && mayCompleteNormally(dflt);
    }

    /**
     * Desugars a statement-position switch expression to a switch statement
     * and inserts {@code break} after each arrow arm that would otherwise fall
     * through. A {@code yield} that ends its arm is unwrapped, so its value is
     * what the arm leaves behind (the implicit return picks it up). An earlier
     * {@code yield} must still leave the switch, so it becomes a block that
     * evaluates the value and breaks out; the block and its {@code break} are
     * marked with their switch so that {@code ReturnAdder} can make the block
     * a {@code return} when the switch is in return position.
     */
    private SwitchStatement switchExpressionAsStatement(final SwitchExpression expression) {
        ArmYields yields = new ArmYields("yield#" + (++yieldLabelCount));
        List<CaseStatement> cases = new ArrayList<>(expression.getCaseStatements().size());
        for (CaseStatement caseStatement : expression.getCaseStatements()) {
            Statement code = armCodeAsStatement(caseStatement.getCode(), true, false, yields);
            if (caseStatement.isArrow() && !code.isEmpty() && mayCompleteNormally(code)) {
                code = appendBreak(code);
            }
            CaseStatement copy = new CaseStatement(caseStatement.getExpression(), code);
            copy.setArrow(caseStatement.isArrow());
            copy.setSourcePosition(caseStatement);
            copy.copyStatementLabels(caseStatement);
            cases.add(copy);
        }
        Statement dflt = armCodeAsStatement(expression.getDefaultStatement(), true, false, yields);
        SwitchStatement statement = new SwitchStatement(
                expression.getExpression(),
                cases,
                dflt != null ? dflt : EmptyStatement.INSTANCE);
        statement.setSourcePosition(expression);
        if (yields.labelled) {
            statement.addStatementLabel(yields.label);
        }
        for (BlockStatement block : yields.blocks) {
            block.putNodeMetaData(YieldStatement.class, statement);
            last(block.getStatements()).putNodeMetaData(YieldStatement.class, statement);
        }
        return statement;
    }

    /**
     * Lowers the {@code yield} statements of one arm.
     *
     * @param tail     whether {@code code} ends its arm
     * @param labelled whether a plain {@code break} would leave a nested loop
     *                 or switch rather than the arm's own switch
     */
    private Statement armCodeAsStatement(final Statement code, final boolean tail, final boolean labelled, final ArmYields yields) {
        if (code == null || code.isEmpty()) {
            return code;
        }
        if (code instanceof YieldStatement ys) {
            ExpressionStatement es = new ExpressionStatement(ys.getExpression());
            es.setSourcePosition(ys);
            if (tail) {
                return es;
            }
            yields.labelled |= labelled;
            BreakStatement exit = new BreakStatement(labelled ? yields.label : null);
            exit.setSourcePosition(ys);
            BlockStatement block = block(es, exit);
            block.setSourcePosition(ys);
            yields.blocks.add(block);
            return block;
        }
        if (code instanceof BlockStatement block) {
            List<Statement> statements = block.getStatements();
            for (int i = 0, n = statements.size(); i < n; i += 1) {
                statements.set(i, armCodeAsStatement(statements.get(i), tail && i == n - 1, labelled, yields));
            }
            return block;
        }
        if (code instanceof IfStatement iff) {
            iff.setIfBlock(armCodeAsStatement(iff.getIfBlock(), tail, labelled, yields));
            iff.setElseBlock(armCodeAsStatement(iff.getElseBlock(), tail, labelled, yields));
            return iff;
        }
        if (code instanceof TryCatchStatement tcs) {
            tcs.setTryStatement(armCodeAsStatement(tcs.getTryStatement(), tail, labelled, yields));
            tcs.setFinallyStatement(armCodeAsStatement(tcs.getFinallyStatement(), false, labelled, yields));
            tcs.getCatchStatements().forEach(cs -> cs.setCode(armCodeAsStatement(cs.getCode(), tail, labelled, yields)));
            return tcs;
        }
        if (code instanceof SynchronizedStatement ss) {
            ss.setCode(armCodeAsStatement(ss.getCode(), tail, labelled, yields));
            return ss;
        }
        if (code instanceof LoopingStatement loop) {
            loop.setLoopBlock(armCodeAsStatement(loop.getLoopBlock(), false, true, yields));
            return code;
        }
        if (code instanceof SwitchStatement ss) {
            ss.getCaseStatements().forEach(cs -> cs.setCode(armCodeAsStatement(cs.getCode(), false, true, yields)));
            ss.setDefaultStatement(armCodeAsStatement(ss.getDefaultStatement(), false, true, yields));
            return ss;
        }
        return code;
    }

    /**
     * The early {@code yield}s of one statement-position switch, and the label
     * they break to when a plain {@code break} would not reach it.
     */
    private static final class ArmYields {
        final String label;
        final List<BlockStatement> blocks = new ArrayList<>();
        boolean labelled;

        ArmYields(final String label) {
            this.label = label;
        }
    }

    private static Statement appendBreak(final Statement code) {
        if (code instanceof BlockStatement block) {
            block.addStatement(new BreakStatement());
            return block;
        }
        return block(code, new BreakStatement());
    }

    /**
     * True when a switch frame that produces a value is more recent than any
     * closure or lambda frame. {@code return} in that region would leave the
     * enclosing method rather than complete the expression (JEP 361). A switch
     * in statement position produces no value, so {@code return} from one of
     * its arms is an ordinary return, as in Java, and the scan continues
     * outward past it.
     */
    private boolean isInsideSwitchExpression() {
        for (var ctx : switchExpressionRuleContextStack) {
            if (ctx instanceof SwitchExpressionContext seCtx) {
                if (!isSwitchUsedAsStatement(seCtx)) {
                    return true;
                }
            } else if (ctx instanceof ClosureContext || ctx instanceof StandardLambdaExpressionContext) {
                return false;
            }
        }
        return false;
    }

    private void validateSwitchExpressionLabels(SwitchExpressionContext ctx) {
        Map<String, List<SwitchExpressionLabelContext>> acMap =
                ctx.switchBlockStatementExpressionGroup().stream()
                        .flatMap(e -> e.switchExpressionLabel().stream())
                        .collect(Collectors.groupingBy(e -> e.ac.getText()));
        if (acMap.size() > 1) {
            List<SwitchExpressionLabelContext> lastSelcList = acMap.values().stream().reduce((prev, next) -> next).orElse(null);
            throw createParsingFailedException(acMap.keySet().stream().collect(Collectors.joining("` and `", "`", "`")) + " cannot be used together", lastSelcList.get(0).ac);
        }
    }

    /**
     * Returns the label descriptor from {@code switchExpressionLabel}: the {@code case} or
     * {@code default} keyword, the label expressions, and the colon or arrow separator.
     * <p>
     * A pattern label is visited as a pattern expression and must use the arrow form. A colon
     * label that is a zero-argument call, or a list or map literal that is not pattern-shaped,
     * is rebuilt as that legacy expression; a {@code when} guard on such a list or map is
     * rejected. A plain {@code case} uses the expression list, and {@code default} uses an empty
     * expression.
     * </p>
     */
    @Override
    public Object visitSwitchExpressionLabel(final SwitchExpressionLabelContext ctx) {
        return this.switchExpressionLabel(ctx);
    }

    private SwitchExpressionLabel switchExpressionLabel(final SwitchExpressionLabelContext ctx) {
        if (asBoolean(ctx.CASE())) {
            if (asBoolean(ctx.casePattern())) { // GEP-19
                if (isLegacyCallLabel(ctx)) {
                    return new SwitchExpressionLabel(ctx.CASE().getSymbol(), Collections.singletonList(this.rebuildCallExpression(ctx.casePattern().recordPattern())), ctx.ac.getType());
                }
                if (!isPatternLabel(ctx.casePattern())) {
                    // a plain list or map literal that parsed via the broader listPattern or
                    // mapPattern rule, e.g. `case [1, 2, 3]:` -- it keeps its legacy isCase semantics
                    if (asBoolean(ctx.casePattern().caseGuard())) {
                        throw createParsingFailedException("`when` guards are only supported on pattern labels; a list or map pattern needs a binding form", ctx.casePattern().caseGuard());
                    }
                    Expression legacyLabel = asBoolean(ctx.casePattern().listPattern())
                            ? this.rebuildListExpression(ctx.casePattern().listPattern())
                            : this.rebuildMapExpression(ctx.casePattern().mapPattern());
                    return new SwitchExpressionLabel(ctx.CASE().getSymbol(), Collections.singletonList(legacyLabel), ctx.ac.getType());
                }
                if (ARROW != ctx.ac.getType()) {
                    throw createParsingFailedException("`case` with a pattern label supports only the arrow form (`->`)", ctx.casePattern());
                }
                return new SwitchExpressionLabel(ctx.CASE().getSymbol(), Collections.singletonList(this.visitCasePattern(ctx.casePattern())), ctx.ac.getType());
            }
            return new SwitchExpressionLabel(ctx.CASE().getSymbol(), this.visitExpressionList(ctx.expressionList()), ctx.ac.getType());
        }
        if (asBoolean(ctx.DEFAULT())) {
            return new SwitchExpressionLabel(ctx.DEFAULT().getSymbol(), Collections.singletonList(EmptyExpression.INSTANCE), ctx.ac.getType());
        }
        throw createParsingFailedException("Unsupported switch expression label: " + ctx.getText(), ctx);
    }

    /**
     * Builds the label of a pattern arm (GEP-19): a {@link PatternExpression}
     * holding the pattern and its {@code when} guard.
     */
    @Override
    public Expression visitCasePattern(final CasePatternContext ctx) {
        Expression guard = asBoolean(ctx.caseGuard()) ? (Expression) this.visit(ctx.caseGuard().expression()) : null;
        MatchPattern pattern;
        if (asBoolean(ctx.typePattern())) {
            pattern = this.buildTypePattern(ctx.typePattern());
        } else if (asBoolean(ctx.recordPattern())) {
            pattern = this.buildRecordPattern(ctx.recordPattern());
        } else if (asBoolean(ctx.listPattern())) {
            pattern = this.buildListPattern(ctx.listPattern());
        } else {
            pattern = this.buildMapPattern(ctx.mapPattern());
        }
        return configureAST(new PatternExpression(pattern, guard), ctx);
    }

    /**
     * Whether a label of the shape {@code case Foo():} keeps calling {@code Foo()}: a
     * zero-component record pattern needs the arrow form, as every pattern label does,
     * so with a colon it is the legacy method call label it was before patterns.
     */
    private static boolean isLegacyCallLabel(final SwitchExpressionLabelContext ctx) {
        CasePatternContext casePattern = ctx.casePattern();
        return COLON == ctx.ac.getType() && !asBoolean(casePattern.caseGuard())
                && asBoolean(casePattern.recordPattern()) && !asBoolean(casePattern.recordPattern().recordPatternComponents());
    }

    private static boolean isPatternLabel(final CasePatternContext ctx) {
        if (!asBoolean(ctx)) return false;
        // a `[...]` label parses via the broader listPattern/mapPattern rules; only a
        // pattern-shaped literal is treated as a pattern (see isPatternShapedList)
        if (asBoolean(ctx.listPattern())) return isPatternShapedList(ctx.listPattern());
        if (asBoolean(ctx.mapPattern())) return isPatternShapedMap(ctx.mapPattern());
        return true;
    }

    /**
     * Whether a {@code [...]} literal is a list pattern (GEP-19) rather than a legacy
     * {@code isCase} label: it is a pattern if and only if it is empty, or some element
     * is a binding form (a rest binding, a {@code var}/{@code def} binding or a type
     * pattern) or a nested pattern (a record pattern or a pattern-shaped list or map
     * literal).
     */
    private static boolean isPatternShapedList(final ListPatternContext ctx) {
        if (!asBoolean(ctx.listPatternElements())) return true; // `[]` is the empty list pattern
        for (ListPatternElementContext elementCtx : ctx.listPatternElements().listPatternElement()) {
            if (isPatternShapedElement(elementCtx)) return true;
        }
        return false;
    }

    private static boolean isPatternShapedElement(final ListPatternElementContext ctx) {
        return asBoolean(ctx.listPatternRest())
                || asBoolean(ctx.recordPattern())
                || asBoolean(ctx.typePattern())
                || null != ctx.DEF() || null != ctx.VAR()
                || (asBoolean(ctx.listPattern()) && isPatternShapedList(ctx.listPattern()))
                || (asBoolean(ctx.mapPattern()) && isPatternShapedMap(ctx.mapPattern()));
    }

    /**
     * Whether a {@code [k: v, ...]} literal is a map pattern (GEP-19) rather than a
     * legacy {@code isCase} label: it is a pattern if and only if it is empty
     * ({@code [:]}), or it has a rest binding, or some entry value is a binding form
     * or a nested pattern.
     */
    private static boolean isPatternShapedMap(final MapPatternContext ctx) {
        if (ctx.mapPatternEntry().isEmpty()) return true; // `[:]` is the empty map pattern
        for (MapPatternEntryContext entryCtx : ctx.mapPatternEntry()) {
            if (asBoolean(entryCtx.ELLIPSIS()) || isPatternShapedElement(entryCtx.listPatternElement())) {
                return true;
            }
        }
        return false;
    }

    /** Rebuilds the legacy call {@code a.b.Foo()} from a label that parsed as a zero-component record pattern. */
    private Expression rebuildCallExpression(final RecordPatternContext ctx) {
        // the record pattern rule admits only a dotted name before the empty parentheses here
        String[] names = ctx.type().getText().split("\\.");
        Expression call;
        if (names.length == 1) {
            call = this.createMethodCallExpression(configureAST(new VariableExpression(names[0]), ctx.type()), new ArgumentListExpression());
        } else {
            Expression receiver = new VariableExpression(names[0]);
            for (int i = 1; i < names.length - 1; i += 1) {
                receiver = new PropertyExpression(receiver, names[i]);
            }
            MethodCallExpression mce = new MethodCallExpression(receiver, names[names.length - 1], new ArgumentListExpression());
            mce.setImplicitThis(false);
            call = mce;
        }
        return configureAST(call, ctx);
    }

    /** Rebuilds a legacy list expression from a {@code [...]} literal that parsed via the listPattern rule but is not pattern-shaped. */
    private Expression rebuildListExpression(final ListPatternContext ctx) {
        List<Expression> expressions = new ArrayList<>();
        if (asBoolean(ctx.listPatternElements())) {
            for (ListPatternElementContext elementCtx : ctx.listPatternElements().listPatternElement()) {
                expressions.add(this.rebuildElementExpression(elementCtx));
            }
        }
        return configureAST(new ListExpression(expressions), ctx);
    }

    /** Rebuilds a legacy map expression from a {@code [k: v, ...]} literal that parsed via the mapPattern rule but is not pattern-shaped. */
    private Expression rebuildMapExpression(final MapPatternContext ctx) {
        List<MapEntryExpression> entries = new ArrayList<>();
        for (MapPatternEntryContext entryCtx : ctx.mapPatternEntry()) {
            Expression keyExpr = this.visitMapEntryLabel(entryCtx.mapEntryLabel());
            Expression valueExpr = this.rebuildElementExpression(entryCtx.listPatternElement());
            entries.add(configureAST(new MapEntryExpression(keyExpr, valueExpr), entryCtx));
        }
        return configureAST(new MapExpression(entries), ctx);
    }

    private Expression rebuildElementExpression(final ListPatternElementContext ctx) {
        if (asBoolean(ctx.listPattern())) return this.rebuildListExpression(ctx.listPattern());
        if (asBoolean(ctx.mapPattern())) return this.rebuildMapExpression(ctx.mapPattern());
        return (Expression) this.visit(ctx.expression());
    }

    /**
     * Declares the variable a pattern binds, positioned at its name, with the
     * given type; {@code _} binds nothing. The variable is the declaring node
     * that references in a guard or an arm resolve to, and that the lowered
     * matching code later declares.
     */
    private VariableExpression bindingVariable(final IdentifierContext ctx, final ClassNode type) {
        String name = this.visitIdentifier(ctx);
        return "_".equals(name) ? null : configureAST(MatchPattern.variable(name, type), ctx);
    }

    private TypePattern buildTypePattern(final TypePatternContext ctx) {
        ClassNode type = this.visitType(ctx.type());
        return new TypePattern(type, this.bindingVariable(ctx.identifier(), type));
    }

    private RecordPattern buildRecordPattern(final RecordPatternContext ctx) {
        ClassNode type = this.visitType(ctx.type());
        if (ClassHelper.isPrimitiveType(type)) {
            throw createParsingFailedException("a record pattern cannot deconstruct a primitive type", ctx);
        }
        List<MatchPattern> components = new ArrayList<>();
        if (asBoolean(ctx.recordPatternComponents())) { // otherwise a zero-component record pattern
            for (RecordPatternComponentContext componentCtx : ctx.recordPatternComponents().recordPatternComponent()) {
                components.add(this.buildRecordPatternComponent(componentCtx));
            }
        }
        return new RecordPattern(type, components);
    }

    private MatchPattern buildRecordPatternComponent(final RecordPatternComponentContext ctx) {
        if (asBoolean(ctx.recordPattern())) {
            return this.buildRecordPattern(ctx.recordPattern());
        }
        if (asBoolean(ctx.typePattern())) {
            return this.buildTypePattern(ctx.typePattern());
        }
        if (null == ctx.DEF() && null == ctx.VAR() && !"_".equals(this.visitIdentifier(ctx.identifier()))) {
            throw createParsingFailedException("record pattern component must be a type pattern, a var/def binding, a nested record pattern or `_`", ctx);
        }
        VariableExpression variable = this.bindingVariable(ctx.identifier(), ClassHelper.dynamicType());
        return variable == null ? new WildcardPattern() : new BindingPattern(variable);
    }

    private ListPattern buildListPattern(final ListPatternContext ctx) {
        List<MatchPattern> elements = new ArrayList<>();
        if (asBoolean(ctx.listPatternElements())) {
            boolean restSeen = false;
            for (ListPatternElementContext elementCtx : ctx.listPatternElements().listPatternElement()) {
                MatchPattern element = this.buildListPatternElement(elementCtx);
                if (element instanceof RestPattern) {
                    if (restSeen) {
                        throw createParsingFailedException("a list pattern supports at most one rest binding", elementCtx);
                    }
                    restSeen = true;
                }
                elements.add(element);
            }
        }
        return new ListPattern(elements);
    }

    private MatchPattern buildListPatternElement(final ListPatternElementContext ctx) {
        if (asBoolean(ctx.listPatternRest())) {
            ListPatternRestContext restCtx = ctx.listPatternRest();
            return new RestPattern(
                    asBoolean(restCtx.type()) ? this.visitType(restCtx.type()) : null,
                    asBoolean(restCtx.identifier()) ? this.bindingVariable(restCtx.identifier(), ClassHelper.dynamicType()) : null);
        }
        if (asBoolean(ctx.recordPattern())) {
            return this.buildRecordPattern(ctx.recordPattern());
        }
        if (asBoolean(ctx.listPattern())) { // a plain list literal element is matched by equality
            return isPatternShapedList(ctx.listPattern())
                    ? this.buildListPattern(ctx.listPattern())
                    : new ConstantPattern(this.rebuildListExpression(ctx.listPattern()));
        }
        if (asBoolean(ctx.mapPattern())) { // a plain map literal element is matched by equality
            return isPatternShapedMap(ctx.mapPattern())
                    ? this.buildMapPattern(ctx.mapPattern())
                    : new ConstantPattern(this.rebuildMapExpression(ctx.mapPattern()));
        }
        if (asBoolean(ctx.typePattern())) {
            return this.buildTypePattern(ctx.typePattern());
        }
        if (null != ctx.DEF() || null != ctx.VAR()) {
            VariableExpression variable = this.bindingVariable(ctx.identifier(), ClassHelper.dynamicType());
            return variable == null ? new WildcardPattern() : new BindingPattern(variable);
        }
        return new ConstantPattern((Expression) this.visit(ctx.expression())); // matched by equality
    }

    private MapPattern buildMapPattern(final MapPatternContext ctx) {
        List<MapPattern.Entry> entries = new ArrayList<>();
        RestPattern rest = null;
        for (MapPatternEntryContext entryCtx : ctx.mapPatternEntry()) {
            if (asBoolean(entryCtx.ELLIPSIS())) {
                if (rest != null) {
                    throw createParsingFailedException("a map pattern supports at most one rest binding", entryCtx);
                }
                rest = new RestPattern(null, asBoolean(entryCtx.identifier()) ? this.bindingVariable(entryCtx.identifier(), ClassHelper.dynamicType()) : null);
            } else {
                Expression keyExpr = this.visitMapEntryLabel(entryCtx.mapEntryLabel());
                if (!(keyExpr instanceof ConstantExpression)) {
                    throw createParsingFailedException("map pattern keys must be constants", entryCtx.mapEntryLabel());
                }
                MatchPattern value = this.buildListPatternElement(entryCtx.listPatternElement());
                if (value instanceof RestPattern) {
                    throw createParsingFailedException("a rest binding is not supported as a map pattern value", entryCtx.listPatternElement());
                }
                entries.add(new MapPattern.Entry(((ConstantExpression) keyExpr).getValue(), value));
            }
        }
        return new MapPattern(entries, rest);
    }

    // } statement -------------------------------------------------------------

    /**
     * Returns the {@link ClassNode} for a class, interface, trait, enum, record, or annotation
     * declaration. The class-or-interface modifiers are stored on the class-declaration context
     * before it is visited, and the result is positioned on {@code ctx}. Any other type
     * declaration is rejected.
     */
    @Override
    public ClassNode visitTypeDeclaration(final TypeDeclarationContext ctx) {
        ClassDeclarationContext classDecl = ctx.classDeclaration();
        if (classDecl != null) { // e.g. class A {}
            return configureAST(
                    this.visitClassDeclaration(classDecl, this.visitClassOrInterfaceModifiersOpt(ctx.classOrInterfaceModifiersOpt())),
                    ctx);
        }

        throw createParsingFailedException("Unsupported type declaration: " + ctx.getText(), ctx);
    }

    /**
     * Builds the {@link ClassNode} for a class, interface, trait, enum, record, or annotation,
     * positioned on {@code ctx}. An enum is built with {@link EnumHelper}, including a nested
     * enum. A nested non-enum type is an {@link InnerClassNode}. A top-level non-enum type uses
     * the package plus the identifier. {@code var}, and {@code val} when that spelling is
     * enabled, are rejected as type names.
     * <p>
     * Annotation, enum, interface, and record declarations reject the clauses and modifiers the
     * grammar still allows them to carry (type parameters, {@code extends}, {@code implements},
     * {@code sealed}, {@code non-sealed}, or a header that is not a record header).
     * {@code sealed} together with {@code non-sealed} or {@code final} is rejected, and
     * {@code permits} is rejected on a type that is not sealed.
     * </p>
     * <p>
     * The synthetic-public bit is stripped from the modifiers and recorded with
     * {@code setSyntheticPublic}. Generics are applied. Sealed, non-sealed, trait, and record
     * markers are added as annotations, along with the annotations carried by the modifiers. A
     * sealed type's permitted subclasses are a list of class expressions when a {@code permits}
     * clause is present. Classes and traits take a single superclass and their interfaces.
     * Interfaces and annotations receive the interface and abstract modifiers (and static when
     * nested) and their mixin list is cleared; an annotation also receives the annotation
     * modifier and the annotation interface. Records turn the header into properties.
     * </p>
     * <p>
     * The class is pushed while its body is visited. A record is then rejected if it still has
     * an instance field that the header did not generate, or an instance initializer. A
     * top-level class, followed by its inner classes, is appended to the module's class list.
     * Groovydoc is attached, and the class node is returned.
     * </p>
     */
    @Override
    public ClassNode visitClassDeclaration(final ClassDeclarationContext ctx) {
        return this.visitClassDeclaration(ctx, ctx.getNodeMetaData(TYPE_DECLARATION_MODIFIERS));
    }

    private ClassNode visitClassDeclaration(final ClassDeclarationContext ctx, final List<ModifierNode> modifierNodeList) {
        String packageName = this.moduleNode.getPackageName();
        if (packageName == null) packageName = "";
        String className = this.visitIdentifier(ctx.identifier());
        if ("var".equals(className) || (VAL_ENABLED && "val".equals(className))) {
            throw createParsingFailedException(className + " cannot be used for type declarations", ctx.identifier());
        }

        boolean isAnnotation = asBoolean(ctx.AT());
        if (isAnnotation) {
            if (asBoolean(ctx.typeParameters())) {
                throw createParsingFailedException("annotation declaration cannot have type parameters", ctx.typeParameters());
            }

            if (asBoolean(ctx.EXTENDS())) {
                throw createParsingFailedException("No extends clause allowed for annotation declaration", ctx.EXTENDS());
            }

            if (asBoolean(ctx.IMPLEMENTS())) {
                throw createParsingFailedException("No implements clause allowed for annotation declaration", ctx.IMPLEMENTS());
            }
        }

        boolean isEnum = asBoolean(ctx.ENUM());
        if (isEnum) {
            if (asBoolean(ctx.typeParameters())) {
                throw createParsingFailedException("enum declaration cannot have type parameters", ctx.typeParameters());
            }

            if (asBoolean(ctx.EXTENDS())) {
                throw createParsingFailedException("No extends clause allowed for enum declaration", ctx.EXTENDS());
            }
        }

        boolean isInterface = (asBoolean(ctx.INTERFACE()) && !isAnnotation);
        if (isInterface) {
            if (asBoolean(ctx.IMPLEMENTS())) {
                throw createParsingFailedException("No implements clause allowed for interface declaration", ctx.IMPLEMENTS());
            }
        }

        ModifierManager modifierManager = new ModifierManager(this, modifierNodeList);

        Optional<ModifierNode> finalModifier = modifierManager.get(FINAL);
        Optional<ModifierNode> sealedModifier = modifierManager.get(SEALED);
        Optional<ModifierNode> nonSealedModifier = modifierManager.get(NON_SEALED);
        boolean isFinal = finalModifier.isPresent();
        boolean isSealed = sealedModifier.isPresent();
        boolean isNonSealed = nonSealedModifier.isPresent();

        boolean isRecord = asBoolean(ctx.RECORD());
        boolean hasRecordHeader = asBoolean(ctx.formalParameters());
        if (isRecord) {
            if (!hasRecordHeader) {
                throw createParsingFailedException("Record '" + className + "' is missing a header, for example: record " + className + "(...)", ctx.identifier());
            }
            if (asBoolean(ctx.EXTENDS())) {
                throw createParsingFailedException("No extends clause allowed for record declaration", ctx.EXTENDS());
            }
            if (isSealed) {
                throw createParsingFailedException("`sealed` is not allowed for record declaration", sealedModifier.get());
            }
            if (isNonSealed) {
                throw createParsingFailedException("`non-sealed` is not allowed for record declaration", nonSealedModifier.get());
            }
        } else {
            if (hasRecordHeader) {
                throw createParsingFailedException("Only records can have a compact header, for example: record " + className + "(...)", ctx.formalParameters());
            }
        }

        if (isSealed && isNonSealed) {
            throw createParsingFailedException("type cannot be defined with both `sealed` and `non-sealed`", nonSealedModifier.get());
        }

        if (isFinal && (isSealed || isNonSealed)) {
            throw createParsingFailedException("type cannot be defined with both " + (isSealed ? "`sealed`" : "`non-sealed`") + " and `final`", finalModifier.get());
        }

        if ((isAnnotation || isEnum) && (isSealed || isNonSealed)) {
            ModifierNode mn = isSealed ? sealedModifier.get() : nonSealedModifier.get();
            throw createParsingFailedException("modifier `" + mn.getText() + "` is not allowed for " + (isEnum ? "enum" : "annotation definition"), mn);
        }

        boolean hasPermits = asBoolean(ctx.PERMITS());
        if (!isSealed && hasPermits) {
            throw createParsingFailedException("only sealed type declarations should have `permits` clause", ctx);
        }

        int modifiers = modifierManager.getClassModifiersOpValue();

        boolean syntheticPublic = ((modifiers & Opcodes.ACC_SYNTHETIC) != 0);
        modifiers &= ~Opcodes.ACC_SYNTHETIC;

        ClassNode classNode, outerClass = this.classNodeStack.peek();

        if (isEnum) {
            classNode = EnumHelper.makeEnumNode(
                    asBoolean(outerClass) ? className : packageName + className,
                    modifiers,
                    null,
                    outerClass
            );
        } else if (outerClass != null) {
            classNode = new InnerClassNode(
                    outerClass,
                    outerClass.getName() + "$" + className,
                    modifiers,
                    ClassHelper.OBJECT_TYPE.getPlainNodeReference()
            );
        } else {
            classNode = new ClassNode(
                    packageName + className,
                    modifiers,
                    ClassHelper.OBJECT_TYPE.getPlainNodeReference()
            );
        }

        configureAST(classNode, ctx);
        classNode.setSyntheticPublic(syntheticPublic);
        classNode.setGenericsTypes(this.visitTypeParameters(ctx.typeParameters()));
        boolean isInterfaceWithDefaultMethods = (isInterface && this.containsDefaultOrPrivateMethods(ctx));

        if (isSealed) {
            AnnotationNode sealedAnnotationNode = makeAnnotationNode(Sealed.class);
            if (asBoolean(ctx.ps)) {
                ListExpression permittedSubclassesListExpression =
                        listX(Arrays.stream(this.visitTypeList(ctx.ps))
                                .map(ClassExpression::new)
                                .collect(Collectors.toList()));
                sealedAnnotationNode.setMember("permittedSubclasses", permittedSubclassesListExpression);
                configureAST(sealedAnnotationNode, ctx.PERMITS());
                sealedAnnotationNode.setNodeMetaData("permits", Boolean.TRUE);
            }
            classNode.addAnnotation(sealedAnnotationNode);
        } else if (isNonSealed) {
            classNode.addAnnotation(makeAnnotationNode(NonSealed.class));
        }
        if (asBoolean(ctx.TRAIT())) {
            classNode.addAnnotation(makeAnnotationNode(Trait.class));
        }
        classNode.addAnnotations(modifierManager.getAnnotations());
        if (isRecord && classNode.getAnnotations().stream().noneMatch(a ->
                        a.getClassNode().getName().equals(RECORD_TYPE_NAME))) {
            classNode.addAnnotation(new AnnotationNode(ClassHelper.makeWithoutCaching(RECORD_TYPE_NAME))); // TODO: makeAnnotationNode(RecordType.class)
        }

        if (isInterfaceWithDefaultMethods) {
            classNode.putNodeMetaData(IS_INTERFACE_WITH_DEFAULT_METHODS, Boolean.TRUE);
        }
        classNode.putNodeMetaData(CLASS_NAME, className);

        if (asBoolean(ctx.CLASS()) || asBoolean(ctx.TRAIT())) {
            if (asBoolean(ctx.scs)) {
                ClassNode[] scs = this.visitTypeList(ctx.scs);
                if (scs.length > 1) {
                    throw createParsingFailedException("Cannot extend multiple classes", ctx.EXTENDS());
                }
                classNode.setSuperClass(scs[0]);
            }
            classNode.setInterfaces(this.visitTypeList(ctx.is));
            this.checkUsingGenerics(classNode);

        } else if (isInterface) {
            classNode.setModifiers(classNode.getModifiers() | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT | (outerClass != null ? Opcodes.ACC_STATIC : 0));
            classNode.setInterfaces(this.visitTypeList(ctx.scs));
            this.checkUsingGenerics(classNode);
            this.hackMixins(classNode);

        } else if (isEnum || isRecord) {
            if (isRecord) this.transformRecordHeaderToProperties(ctx, classNode);
            classNode.setInterfaces(this.visitTypeList(ctx.is));
            this.checkUsingGenerics(classNode);

        } else if (isAnnotation) {
            classNode.setModifiers(classNode.getModifiers() | Opcodes.ACC_ANNOTATION | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT | (outerClass != null ? Opcodes.ACC_STATIC : 0));
            classNode.addInterface(ClassHelper.Annotation_TYPE);
            this.hackMixins(classNode);

        } else {
            throw createParsingFailedException("Unsupported class declaration: " + ctx.getText(), ctx);
        }

        this.classNodeStack.push(classNode);
        this.visitClassBody(ctx.classBody(), classNode);
        if (isRecord) {
            classNode.getFields().stream().filter(f -> !isTrue(f, IS_RECORD_GENERATED) && !f.isStatic()).findFirst()
                    .ifPresent(fn -> {
                        throw this.createParsingFailedException("Instance field is not allowed in `record`", fn);
                    });

            final List<Statement> objectInitializerStatements = classNode.getObjectInitializerStatements();
            if (asBoolean(objectInitializerStatements)) {
                throw this.createParsingFailedException("Instance initializer is not allowed in `record`", objectInitializerStatements.get(0));
            }
        }
        this.classNodeStack.pop();

        // The first element in classNodeList determines what GCL#parseClass for
        // example will return. So we have to ensure it won't be an inner class.
        if (outerClass == null) {
            this.addToClassNodeList(classNode);
        }
        this.groovydocManager.handle(classNode, ctx);

        return classNode;
    }

    private void addToClassNodeList(final ClassNode classNode) {
        this.classNodeList.add(classNode); // GROOVY-11117: outer class first
        classNode.getInnerClasses().forEachRemaining(this::addToClassNodeList);
    }

    private void checkUsingGenerics(final ClassNode classNode) {
        if (!classNode.isUsingGenerics()) {
            if (!classNode.isEnum() && classNode.getSuperClass().isUsingGenerics()) {
                classNode.setUsingGenerics(true);
            } else if (classNode.getInterfaces() != null) {
                for (ClassNode interfaceNode : classNode.getInterfaces()) {
                    if (interfaceNode.isUsingGenerics()) {
                        classNode.setUsingGenerics(true);
                        break;
                    }
                }
            }
        }
    }

    private void transformRecordHeaderToProperties(final ClassDeclarationContext ctx, final ClassNode classNode) {
        Parameter[] parameters = this.visitFormalParameters(ctx.formalParameters());
        classNode.putNodeMetaData(RECORD_HEADER, parameters);

        final int n = parameters.length;
        for (int i = 0; i < n; i += 1) {
            Parameter parameter = parameters[i];
            FormalParameterContext parameterCtx = (FormalParameterContext) parameterContexts.get(parameter);
            ModifierManager parameterModifierManager = parameterModifierManagers.get(parameter);
            PropertyNode propertyNode = declareProperty(parameterCtx, parameterModifierManager, parameter.getType(), classNode, i,
                    parameter, parameter.getName(), parameter.getModifiers() | Opcodes.ACC_FINAL, parameter.getInitialExpression());
            propertyNode.getField().putNodeMetaData(IS_RECORD_GENERATED, Boolean.TRUE);
        }
    }

    private boolean containsDefaultOrPrivateMethods(final ClassDeclarationContext ctx) {
        List<MethodDeclarationContext> methodDeclarationContextList =
                (List<MethodDeclarationContext>) ctx.classBody().classBodyDeclaration().stream()
                        .map(ClassBodyDeclarationContext::memberDeclaration)
                        .filter(Objects::nonNull)
                        .map(e -> (Object) e.methodDeclaration())
                        .filter(Objects::nonNull).reduce(new LinkedList<MethodDeclarationContext>(), (r, e) -> {
                            MethodDeclarationContext methodDeclarationContext = (MethodDeclarationContext) e;
                            if (createModifierManager(methodDeclarationContext).containsAny(DEFAULT, PRIVATE)) {
                                ((List) r).add(methodDeclarationContext);
                            }
                            return r;
                        });

        return !methodDeclarationContextList.isEmpty();
    }

    /**
     * Attaches the enum constants and class-body declarations to the class node stored on
     * {@code ctx}, passing that node down in node metadata. Returns {@code null}; the members
     * are recorded on the class as a side effect.
     */
    @Override
    public Void visitClassBody(final ClassBodyContext ctx) {
        return this.visitClassBody(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private Void visitClassBody(final ClassBodyContext ctx, final ClassNode classNode) {
        Objects.requireNonNull(classNode, "classNode should not be null");

        EnumConstantsContext enumConstants = ctx.enumConstants();
        if (enumConstants != null) {
            this.visitEnumConstants(enumConstants, classNode);
        }

        ctx.classBodyDeclaration().forEach(e -> this.visitClassBodyDeclaration(e, classNode));

        return null;
    }

    /**
     * Returns the {@link FieldNode}s of the enum constants. The enclosing class node is copied
     * onto each constant context before it is visited.
     */
    @Override
    public List<FieldNode> visitEnumConstants(final EnumConstantsContext ctx) {
        return this.visitEnumConstants(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private List<FieldNode> visitEnumConstants(final EnumConstantsContext ctx, final ClassNode classNode) {
        Objects.requireNonNull(classNode, "classNode should not be null");

        return mapToList(ctx.enumConstant(), e -> this.visitEnumConstant(e, classNode));
    }

    /**
     * Builds the enum-constant {@link FieldNode} and adds it to the enum class. An anonymous
     * body is visited with the enum as its superclass and becomes part of the constant's
     * initializer. Annotations and groovydoc are attached, and the field is positioned on
     * {@code ctx}.
     */
    @Override
    public FieldNode visitEnumConstant(final EnumConstantContext ctx) {
        return this.visitEnumConstant(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private FieldNode visitEnumConstant(final EnumConstantContext ctx, final ClassNode classNode) {
        Objects.requireNonNull(classNode, "classNode should not be null");

        InnerClassNode anonymousInnerClassNode = null;
        AnonymousInnerClassDeclarationContext anonCtx = ctx.anonymousInnerClassDeclaration();
        if (anonCtx != null) {
            anonCtx.putNodeMetaData(ANONYMOUS_INNER_CLASS_SUPER_CLASS, classNode);
            anonymousInnerClassNode = this.visitAnonymousInnerClassDeclaration(anonCtx);
        }

        FieldNode enumConstant =
                EnumHelper.addEnumConstant(
                        classNode,
                        this.visitIdentifier(ctx.identifier()),
                        createEnumConstantInitExpression(ctx.arguments(), anonymousInnerClassNode));

        enumConstant.addAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));

        groovydocManager.handle(enumConstant, ctx);

        return configureAST(enumConstant, ctx);
    }

    private Expression createEnumConstantInitExpression(final ArgumentsContext ctx, final InnerClassNode anonymousInnerClassNode) {
        if (!asBoolean(ctx) && !asBoolean(anonymousInnerClassNode)) {
            return null;
        }

        TupleExpression argumentListExpression = (TupleExpression) this.visitArguments(ctx);
        List<Expression> expressions = argumentListExpression.getExpressions();

        if (expressions.size() == 1) {
            Expression expression = expressions.get(0);

            if (expression instanceof NamedArgumentListExpression) { // e.g. SOME_ENUM_CONSTANT(a: "1", b: "2")
                List<MapEntryExpression> mapEntryExpressionList = ((NamedArgumentListExpression) expression).getMapEntryExpressions();
                ListExpression listExpression = new ListExpression(
                        mapEntryExpressionList.stream()
                                .map(e -> (Expression) e)
                                .collect(Collectors.toList()));

                if (anonymousInnerClassNode != null) {
                    listExpression.addExpression(
                            configureAST(
                                    new ClassExpression(anonymousInnerClassNode),
                                    anonymousInnerClassNode));
                }

                if (mapEntryExpressionList.size() > 1) {
                    listExpression.setWrapped(true);
                }

                return configureAST(listExpression, ctx);
            }

            if (anonymousInnerClassNode == null) {
                if (expression instanceof ListExpression) {
                    ListExpression listExpression = new ListExpression();
                    listExpression.addExpression(expression);

                    return configureAST(listExpression, ctx);
                }

                return expression;
            }

            ListExpression listExpression = new ListExpression();

            if (expression instanceof ListExpression) {
                ((ListExpression) expression).getExpressions().forEach(listExpression::addExpression);
            } else {
                listExpression.addExpression(expression);
            }

            listExpression.addExpression(
                    configureAST(
                            new ClassExpression(anonymousInnerClassNode),
                            anonymousInnerClassNode));

            return configureAST(listExpression, ctx);
        }

        ListExpression listExpression = new ListExpression(expressions);
        if (anonymousInnerClassNode != null) {
            listExpression.addExpression(
                    configureAST(
                            new ClassExpression(anonymousInnerClassNode),
                            anonymousInnerClassNode));
        }

        if (ctx != null) {
            listExpression.setWrapped(true);
            return configureAST(listExpression, ctx);
        }

        return configureAST(listExpression, anonymousInnerClassNode);
    }

    /**
     * Adds one class-body member and returns {@code null}. A member declaration is visited with
     * the enclosing class node. A {@code static} block is added as a static initializer; an
     * instance block is added as an object initializer wrapped in a block statement.
     */
    @Override
    public Void visitClassBodyDeclaration(final ClassBodyDeclarationContext ctx) {
        return this.visitClassBodyDeclaration(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private Void visitClassBodyDeclaration(final ClassBodyDeclarationContext ctx, final ClassNode classNode) {
        MemberDeclarationContext memberDeclaration = ctx.memberDeclaration();
        if (memberDeclaration != null) {
            this.visitMemberDeclaration(memberDeclaration, classNode);
            return null;
        }

        BlockContext block = ctx.block();
        if (block == null) {
            return null;
        }

        Statement statement = this.visitBlock(block);
        if (ctx.STATIC() != null) { // e.g. static { }
            classNode.addStaticInitializerStatements(Collections.singletonList(statement), false);
        } else { // e.g. { }
            classNode.addObjectInitializerStatements(configureAST(this.createBlockStatement(statement), statement));
        }

        return null;
    }

    /**
     * Dispatches one member and returns {@code null}. A method, field, or compact constructor is
     * visited with the enclosing class node; the compact constructor also receives the member's
     * modifiers. A nested type declaration receives those modifiers and is positioned on
     * {@code ctx}.
     */
    @Override
    public Void visitMemberDeclaration(final MemberDeclarationContext ctx) {
        return this.visitMemberDeclaration(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private Void visitMemberDeclaration(final MemberDeclarationContext ctx, final ClassNode classNode) {
        Objects.requireNonNull(classNode, "classNode should not be null");

        ModifiersOptContext modifiersOpt = null;
        for (int i = 0, n = ctx.getChildCount(); i < n; i += 1) {
            ParseTree child = ctx.getChild(i);
            if (child instanceof MethodDeclarationContext methodDecl) {
                this.visitMethodDeclaration(methodDecl, classNode);
                return null;
            }
            if (child instanceof FieldDeclarationContext fieldDecl) {
                this.visitFieldDeclaration(fieldDecl, classNode);
                return null;
            }
            if (child instanceof ModifiersOptContext mods) {
                modifiersOpt = mods;
                continue;
            }
            if (child instanceof CompactConstructorDeclarationContext compactCtor) {
                this.visitCompactConstructorDeclaration(compactCtor, classNode, this.visitModifiersOpt(modifiersOpt));
                return null;
            }
            if (child instanceof ClassDeclarationContext classDecl) {
                configureAST(this.visitClassDeclaration(classDecl, this.visitModifiersOpt(modifiersOpt)), ctx);
                return null;
            }
        }

        return null;
    }

    /**
     * Returns the declared {@link GenericsType}s. An absent context yields {@code null} rather
     * than an empty array; otherwise each type parameter is visited.
     */
    @Override
    public GenericsType[] visitTypeParameters(final TypeParametersContext ctx) {
        if (ctx == null) {
            return null;
        }

        return ctx.typeParameter().stream()
                .map(this::visitTypeParameter)
                .toArray(GenericsType[]::new);
    }

    /**
     * Builds one {@link GenericsType}. The parameter's class node carries the annotations
     * written on the name, and its bounds are the types from {@code visitTypeBound}. The
     * generics type is positioned on {@code ctx}.
     */
    @Override
    public GenericsType visitTypeParameter(final TypeParameterContext ctx) {
        ClassNode baseType = configureAST(ClassHelper.make(this.visitClassName(ctx.className())), ctx);
        baseType.addTypeAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));
        GenericsType genericsType = new GenericsType(baseType, this.visitTypeBound(ctx.typeBound()), null);
        return configureAST(genericsType, ctx);
    }

    /**
     * Returns the upper-bound {@link ClassNode}s of a type parameter. An absent context yields
     * {@code null}; otherwise each bound type is visited.
     */
    @Override
    public ClassNode[] visitTypeBound(final TypeBoundContext ctx) {
        if (ctx == null) {
            return null;
        }

        return ctx.type().stream()
                .map(this::visitType)
                .toArray(ClassNode[]::new);
    }

    /**
     * Adds the variable declaration as a field or property of the enclosing class and returns
     * {@code null}. The class node is stored on the variable-declaration context before
     * {@link #visitVariableDeclaration} runs.
     */
    @Override
    public Void visitFieldDeclaration(final FieldDeclarationContext ctx) {
        return this.visitFieldDeclaration(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private Void visitFieldDeclaration(final FieldDeclarationContext ctx, final ClassNode classNode) {
        Objects.requireNonNull(classNode, "classNode should not be null");

        this.visitVariableDeclaration(ctx.variableDeclaration(), classNode);

        return null;
    }

    private ConstructorCallExpression checkThisAndSuperConstructorCall(final Statement statement) {
        if (!(statement instanceof BlockStatement blockStatement)) { // method code must be a BlockStatement
            return null;
        }

        List<Statement> statementList = blockStatement.getStatements();

        for (int i = 0, n = statementList.size(); i < n; i += 1) {
            Statement s = statementList.get(i);
            if (s instanceof ExpressionStatement) {
                Expression expression = ((ExpressionStatement) s).getExpression();
                if ((expression instanceof ConstructorCallExpression) && 0 != i) {
                    return (ConstructorCallExpression) expression;
                }
            }
        }

        return null;
    }

    private ModifierManager createModifierManager(final MethodDeclarationContext ctx) {
        return new ModifierManager(this, this.visitModifiersOpt(ctx.modifiersOpt()));
    }

    private void validateParametersOfMethodDeclaration(final Parameter[] parameters, final ClassNode classNode) {
        if (!classNode.isInterface()) {
            return;
        }

        for (Parameter parameter : parameters) {
            if (parameter.hasInitialExpression()) {
                throw createParsingFailedException("Cannot specify default value for method parameter '" + parameter.getName() + " = " + parameter.getInitialExpression().getText() + "' inside an interface", parameter);
            }
        }
    }

    /**
     * Stores a record's compact-constructor body as the {@code pre} closure of its
     * {@code TupleConstructor} annotation and returns {@code null}. The declaration is rejected
     * outside a record, when a modifier is {@code val} or {@code var}, or when the name differs
     * from the record name.
     * <p>
     * The body is walked, and a property expression whose receiver text is {@code this} and
     * whose property names a record component is rejected. An existing tuple-constructor
     * annotation is reused; otherwise a new one is added.
     * </p>
     */
    @Override
    public MethodNode visitCompactConstructorDeclaration(final CompactConstructorDeclarationContext ctx) {
        return this.visitCompactConstructorDeclaration(
                ctx,
                ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE),
                ctx.getNodeMetaData(COMPACT_CONSTRUCTOR_DECLARATION_MODIFIERS));
    }

    private MethodNode visitCompactConstructorDeclaration(
            final CompactConstructorDeclarationContext ctx,
            final ClassNode classNode,
            final List<ModifierNode> modifierNodeList) {
        if (classNode.getAnnotations().stream().noneMatch(a -> a.getClassNode().getName().equals(RECORD_TYPE_NAME))) {
            throw createParsingFailedException("Compact constructors are only allowed in records", ctx);
        }

        if (new ModifierManager(this, modifierNodeList).containsAny(VAL, VAR)) {
            throw createParsingFailedException("val/var cannot be used for compact constructor declaration", ctx);
        }

        String methodName = this.visitMethodName(ctx.methodName());
        String className = classNode.getNodeMetaData(CLASS_NAME);
        if (!methodName.equals(className)) {
            throw createParsingFailedException("Compact constructor should have the same name as record: " + className, ctx.methodName());
        }

        Parameter[] header = classNode.getNodeMetaData(RECORD_HEADER);
        Statement code = this.visitMethodBody(ctx.methodBody());
        code.visit(new CodeVisitorSupport() {
            /**
             * Rejects a {@link PropertyExpression} whose receiver text is {@code this} and whose
             * property names a header component of the compact constructor being checked, then delegates
             * to the superclass visitor.
             */
            @Override
            public void visitPropertyExpression(final PropertyExpression expression) {
                String receiverText = expression.getObjectExpression().getText();
                String propertyName = expression.getPropertyAsString();
                if (THIS_STR.equals(receiverText) && Arrays.stream(header).anyMatch(p -> p.getName().equals(propertyName))) {
                    throw createParsingFailedException("Cannot assign a value to final variable '" + propertyName + "'", expression.getProperty());
                }
                super.visitPropertyExpression(expression);
            }
        });

        List<AnnotationNode> annos = classNode.getAnnotations(ClassHelper.make(TupleConstructor.class));
        AnnotationNode tupleConstructor = annos.isEmpty() ? makeAnnotationNode(TupleConstructor.class) : annos.get(0);
        tupleConstructor.setMember("pre", closureX(code));
        if (annos.isEmpty()) {
            classNode.addAnnotation(tupleConstructor);
        }

        return null;
    }

    /**
     * Builds the {@link MethodNode} or constructor for a class member or a script method. The
     * return type, parameters, and exceptions are visited, and anonymous classes created while
     * the body is visited are given this method as their enclosing method.
     * <p>
     * A declaration whose context carries a class node is added to that class, after interface
     * parameters are checked for default values. A script declaration is public unless the
     * private modifier is present, and the modifier manager then processes the node. Generics
     * are set from the type parameters, synthetic-public is set from {@code isSyntheticPublic},
     * and a static method marks its parameters and variable scope as static. The node is
     * positioned on {@code ctx}, validated, and given groovydoc.
     * </p>
     */
    @Override
    public MethodNode visitMethodDeclaration(final MethodDeclarationContext ctx) {
        return this.visitMethodDeclaration(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private MethodNode visitMethodDeclaration(final MethodDeclarationContext ctx, final ClassNode classNode) {
        ModifierManager modifierManager = createModifierManager(ctx);

        if (modifierManager.containsAny(VAL, VAR)) {
            throw createParsingFailedException("val/var cannot be used for method return types", ctx);
        }

        String methodName = this.visitMethodName(ctx.methodName());
        ReturnTypeContext returnTypeCtx = ctx.returnType();
        ClassNode returnType = this.visitReturnType(returnTypeCtx);
        Parameter[] parameters = this.visitFormalParameters(ctx.formalParameters());
        ClassNode[] exceptions = this.visitQualifiedClassNameList(ctx.qualifiedClassNameList());

        anonymousInnerClassesDefinedInMethodStack.push(new ArrayList<>(0));
        Statement code = this.visitMethodBody(ctx.methodBody());
        List<InnerClassNode> anonymousInnerClassList = anonymousInnerClassesDefinedInMethodStack.pop();

        MethodNode methodNode;
        // if classNode is not null, the method declaration is for class declaration
        if (classNode != null) {
            validateParametersOfMethodDeclaration(parameters, classNode);

            methodNode = createConstructorOrMethodNodeForClass(ctx, modifierManager, methodName, returnType, parameters, exceptions, code, classNode);
        } else { // script method declaration
            methodNode = createScriptMethodNode(modifierManager, methodName, returnType, parameters, exceptions, code);
        }
        if (!anonymousInnerClassList.isEmpty()) {
            anonymousInnerClassList.forEach(e -> e.setEnclosingMethod(methodNode));
        }

        methodNode.setGenericsTypes(this.visitTypeParameters(ctx.typeParameters()));
        methodNode.setSyntheticPublic(
                this.isSyntheticPublic(
                        this.isAnnotationDeclaration(classNode),
                        classNode instanceof EnumConstantClassNode,
                        returnTypeCtx != null,
                        modifierManager));

        if (modifierManager.containsAny(STATIC)) {
            for (Parameter parameter : methodNode.getParameters()) {
                parameter.setInStaticContext(true);
            }

            methodNode.getVariableScope().setInStaticContext(true);
        }

        configureAST(methodNode, ctx);

        validateMethodDeclaration(ctx, methodNode, modifierManager, classNode);

        groovydocManager.handle(methodNode, ctx);

        return methodNode;
    }

    private void validateMethodDeclaration(final MethodDeclarationContext ctx, final MethodNode methodNode, final ModifierManager modifierManager, final ClassNode classNode) {
        if (1 == ctx.t || 2 == ctx.t || 3 == ctx.t) { // 1: normal method declaration; 2: abstract method declaration; 3: normal method declaration OR abstract method declaration
            if (!(asBoolean(ctx.modifiersOpt().modifiers()) || asBoolean(ctx.returnType()))) {
                throw createParsingFailedException("Modifiers or return type is required", ctx);
            }
        }

        if (1 == ctx.t) {
            if (!asBoolean(ctx.methodBody())) {
                throw createParsingFailedException("Method body is required", ctx);
            }
        }

        if (2 == ctx.t) {
            if (asBoolean(ctx.methodBody())) {
                throw createParsingFailedException("Abstract method cannot have a body", ctx);
            }
        }

        boolean isAbstractMethod = methodNode.isAbstract();
        boolean hasMethodBody =
                asBoolean(methodNode.getCode())
                        && !(methodNode.getCode() instanceof ExpressionStatement);

        if (9 == ctx.ct) { // script
            if (isAbstractMethod || !hasMethodBody) { // method should not be declared abstract in the script
                throw createParsingFailedException(scriptMethodError(methodNode, isAbstractMethod, hasMethodBody), methodNode);
            }
        } else {
            if (4 == ctx.ct) { // trait
                if (isAbstractMethod && hasMethodBody) {
                    throw createParsingFailedException("Abstract method cannot have a body", ctx);
                }
            }

            if (3 == ctx.ct) { // annotation
                if (hasMethodBody) {
                    throw createParsingFailedException("Annotation type elements cannot have a body", ctx);
                }
            }

            if (!isAbstractMethod && !hasMethodBody) { // non-abstract method without body in the non-script(e.g. class, enum, trait) is not allowed!
                throw createParsingFailedException("Method '" + methodNode.getName() + "' is missing a body. Add a method body, or declare it abstract", methodNode);
            }

            boolean isInterfaceOrAbstractClass = asBoolean(classNode) && classNode.isAbstract() && !classNode.isAnnotationDefinition();
            if (isInterfaceOrAbstractClass && !modifierManager.containsAny(DEFAULT, PRIVATE) && isAbstractMethod && hasMethodBody) {
                throw createParsingFailedException("Abstract method '" + methodNode.getName() + "' cannot have a body. Remove the method body" + (classNode.isInterface() ? ", or declare it default or private" : ""), methodNode);
            }
        }

        modifierManager.validate(methodNode);

        if (methodNode instanceof ConstructorNode) {
            modifierManager.validate((ConstructorNode) methodNode);
        }
    }

    /**
     * {@code new Super() { Super() {} }} — constructor-shaped member of an
     * anonymous class. {@code new Super() { bar() {} }} is a method, not a
     * constructor (anonymous {@code CLASS_NAME} is {@code Outer$1}).
     */
    private static boolean isAnonymousConstructorDeclaration(final ClassNode classNode, final String methodName) {
        if (!(classNode instanceof InnerClassNode inner) || !inner.isAnonymous()) {
            return false;
        }
        ClassNode superClass = inner.getUnresolvedSuperClass();
        if (superClass != null && methodName.equals(superClass.getNameWithoutPackage())) {
            return true;
        }
        ClassNode[] interfaces = inner.getInterfaces();
        if (interfaces != null) {
            for (ClassNode iface : interfaces) {
                if (iface != null && methodName.equals(iface.getNameWithoutPackage())) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Scripts cannot declare abstract methods or methods without a body.
     * Wording follows javac's "missing method body, or declare abstract",
     * adapted to script scope where {@code abstract} is never legal.
     */
    private static String scriptMethodError(final MethodNode methodNode, final boolean isAbstractMethod, final boolean hasMethodBody) {
        String name = methodNode.getName();
        if (isAbstractMethod && !hasMethodBody) {
            return "Scripts cannot declare abstract method '" + name + "'. Remove 'abstract' and add a method body";
        }
        if (isAbstractMethod) {
            return "Scripts cannot declare abstract method '" + name + "'. Remove 'abstract'";
        }
        return "Scripts cannot declare method '" + name + "' without a body. Add a method body";
    }

    private MethodNode createScriptMethodNode(final ModifierManager modifierManager, final String methodName, final ClassNode returnType, final Parameter[] parameters, final ClassNode[] exceptions, final Statement code) {
        MethodNode methodNode = new MethodNode(
                methodName,
                modifierManager.containsAny(PRIVATE) ? Opcodes.ACC_PRIVATE : Opcodes.ACC_PUBLIC,
                returnType,
                parameters,
                exceptions,
                code
        );
        modifierManager.processMethodNode(methodNode);
        return methodNode;
    }

    private MethodNode createConstructorOrMethodNodeForClass(final MethodDeclarationContext ctx, final ModifierManager modifierManager, final String methodName, final ClassNode returnType, final Parameter[] parameters, final ClassNode[] exceptions, final Statement code, final ClassNode classNode) {
        MethodNode methodNode;
        String className = classNode.getNodeMetaData(CLASS_NAME);
        int modifiers = modifierManager.getClassMemberModifiersOpValue();

        boolean hasReturnType = asBoolean(ctx.returnType());
        boolean hasMethodBody = asBoolean(ctx.methodBody());

        if (!hasReturnType && hasMethodBody && methodName.equals(className)) {
            methodNode = createConstructorNodeForClass(methodName, parameters, exceptions, code, classNode, modifiers);
        } else {
            if (!hasReturnType && hasMethodBody && (0 == modifierManager.getModifierCount())) {
                if (isAnonymousConstructorDeclaration(classNode, methodName)) {
                    throw createParsingFailedException("Anonymous classes cannot declare constructors", ctx);
                }
                throw createParsingFailedException("Invalid method declaration: " + methodName, ctx);
            }
            methodNode = createMethodNodeForClass(ctx, modifierManager, methodName, returnType, parameters, exceptions, code, classNode, modifiers);
        }

        modifierManager.attachAnnotations(methodNode);
        return methodNode;
    }

    private MethodNode createMethodNodeForClass(final MethodDeclarationContext ctx, final ModifierManager modifierManager, final String methodName, final ClassNode returnType, final Parameter[] parameters, final ClassNode[] exceptions, Statement code, final ClassNode classNode, int modifiers) {
        ElementValueContext elementValue = ctx.elementValue();
        if (asBoolean(elementValue)) {
            assert this.isAnnotationDeclaration(classNode);
            Expression defaultValue = this.visitElementValue(elementValue);
            if (returnType.isArray() && defaultValue instanceof ClosureExpression closure // GROOVY-11492
                    && ClosureUtils.hasImplicitParameter(closure) && closure.getCode() instanceof BlockStatement block) {
                // listX is unpositioned; copy the authored `{ }` / `{ "foo" }` span
                defaultValue = configureAST(listX(block.getStatements().stream().map(s -> ((ExpressionStatement) s).getExpression()).toList()), closure);
            }
            code = configureAST(stmt(defaultValue), elementValue);
        }

        if (classNode.isInterface() && !modifierManager.containsAny(STATIC) && !(isTrue(classNode, IS_INTERFACE_WITH_DEFAULT_METHODS) && modifierManager.containsAny(DEFAULT, PRIVATE))) {
            modifiers |= Opcodes.ACC_ABSTRACT;
        }

        MethodNode methodNode = new MethodNode(methodName, modifiers, returnType, parameters, exceptions, code);
        methodNode.setAnnotationDefault(asBoolean(elementValue));
        classNode.addMethod(methodNode);
        return methodNode;
    }

    private ConstructorNode createConstructorNodeForClass(final String methodName, final Parameter[] parameters, final ClassNode[] exceptions, final Statement code, final ClassNode classNode, final int modifiers) {
        ConstructorCallExpression thisOrSuperConstructorCallExpression = this.checkThisAndSuperConstructorCall(code);
        if (asBoolean(thisOrSuperConstructorCallExpression)) {
            throw createParsingFailedException(thisOrSuperConstructorCallExpression.getText() + " should be the first statement in the constructor[" + methodName + "]", thisOrSuperConstructorCallExpression);
        }

        return classNode.addConstructor(
                modifiers,
                parameters,
                exceptions,
                code);
    }

    /**
     * Returns the method name. An identifier is visited as an identifier, and a string literal
     * contributes its parsed text. Any other form is rejected.
     */
    @Override
    public String visitMethodName(final MethodNameContext ctx) {
        if (asBoolean(ctx.identifier())) {
            return this.visitIdentifier(ctx.identifier());
        }

        if (asBoolean(ctx.stringLiteral())) {
            return this.visitStringLiteral(ctx.stringLiteral()).getText();
        }

        throw createParsingFailedException("Unsupported method name: " + ctx.getText(), ctx);
    }

    /**
     * Returns the method's return {@link ClassNode}. An absent context yields the dynamic type.
     * A type is visited as a type. {@code void} is a plain void node positioned on the keyword,
     * and is rejected for an annotation element. Any other form is rejected.
     */
    @Override
    public ClassNode visitReturnType(final ReturnTypeContext ctx) {
        if (!asBoolean(ctx)) {
            return ClassHelper.dynamicType();
        }

        if (asBoolean(ctx.type())) {
            return this.visitType(ctx.type());
        }

        if (asBoolean(ctx.VOID())) {
            if (ctx.ct == 3) { // annotation
                throw createParsingFailedException("Annotation type elements cannot have a void return type", ctx);
            }

            return configureAST(ClassHelper.VOID_TYPE.getPlainNodeReference(false), ctx.VOID());
        }

        throw createParsingFailedException("Unsupported return type: " + ctx.getText(), ctx);
    }

    /**
     * Returns the method body {@link Statement}. An absent context yields {@code null};
     * otherwise the block is visited and positioned on {@code ctx}.
     */
    @Override
    public Statement visitMethodBody(final MethodBodyContext ctx) {
        if (!asBoolean(ctx)) {
            return null;
        }

        return configureAST(this.visitBlock(ctx.block()), ctx);
    }

    /**
     * Returns the declaration-list statement from {@link #visitVariableDeclaration}, positioned
     * on {@code ctx}.
     */
    @Override
    public DeclarationListStatement visitLocalVariableDeclaration(final LocalVariableDeclarationContext ctx) {
        return configureAST(this.visitVariableDeclaration(ctx.variableDeclaration(), null), ctx);
    }

    private DeclarationListStatement createMultiAssignmentDeclarationListStatement(final VariableDeclarationContext ctx, final ModifierManager modifierManager) {
        List<Expression> elist = this.visitTypeNamePairs(ctx.typeNamePairs());
        for (Expression e : elist)
            modifierManager.processVariableExpression((VariableExpression) e);

        DeclarationExpression de = new DeclarationExpression(
                configureAST(new TupleExpression(elist), ctx.typeNamePairs()),
                createGroovyTokenByType(ctx.ASSIGN().getSymbol(), Types.ASSIGN),
                visitVariableInitializer(ctx.variableInitializer())           );

        configureAST(modifierManager.attachAnnotations(de), ctx);
        return configureAST(new DeclarationListStatement(de), ctx);
    }

    /**
     * Returns a declaration-list statement for a local declaration, or {@code null} when the
     * declaration is a field or property of a class. Modifiers are collected first. A
     * parenthesized type-name or keyed list is a multi-assignment declaration.
     * <p>
     * Otherwise the shared variable type is stored on the declarator list and each declarator is
     * visited. For a class, the resulting declarations are added as fields or properties. For a
     * local declaration, modifiers and annotations are applied to each variable, the
     * single-declarator form is positioned on {@code ctx}, and the first of several declarators
     * has its start moved to the start of {@code ctx}.
     * </p>
     */
    @Override
    public DeclarationListStatement visitVariableDeclaration(final VariableDeclarationContext ctx) {
        return this.visitVariableDeclaration(ctx, ctx.getNodeMetaData(CLASS_DECLARATION_CLASS_NODE));
    }

    private DeclarationListStatement visitVariableDeclaration(final VariableDeclarationContext ctx, final ClassNode classNode) {
        ModifiersContext modifiersCtx = ctx.modifiers();
        ModifierManager modifierManager =
                new ModifierManager(
                        this,
                        modifiersCtx != null ? this.visitModifiers(modifiersCtx) : Collections.emptyList()
                );

        if (ctx.typeNamePairs() != null) { // e.g. def (int a, int b) = [1, 2]
            return this.createMultiAssignmentDeclarationListStatement(ctx, modifierManager);
        }

        ClassNode variableType = this.visitType(ctx.type());
        List<DeclarationExpression> declarationExpressionList = this.visitVariableDeclarators(ctx.variableDeclarators(), variableType);

        // if classNode is not null, the variable declaration is for class declaration. In other words, it is a field declaration
        if (classNode != null) {
            return createFieldDeclarationListStatement(ctx, modifierManager, variableType, declarationExpressionList, classNode);
        }

        int size = declarationExpressionList.size();
        if (size > 0) {
            for (DeclarationExpression e : declarationExpressionList) {
                modifierManager.processVariableExpression(e.getVariableExpression());
                modifierManager.attachAnnotations(e);
            }

            DeclarationExpression declarationExpression = declarationExpressionList.get(0);
            if (size == 1) {
                configureAST(declarationExpression, ctx);
            } else { // adjust start of first declaration
                declarationExpression.setLineNumber(ctx.getStart().getLine());
                declarationExpression.setColumnNumber(ctx.getStart().getCharPositionInLine() + 1);
            }
        }

        return configureAST(new DeclarationListStatement(declarationExpressionList), ctx);
    }

    private DeclarationListStatement createFieldDeclarationListStatement(final VariableDeclarationContext ctx, final ModifierManager modifierManager, final ClassNode variableType, final List<DeclarationExpression> declarationExpressionList, final ClassNode classNode) {
        for (int i = 0, n = declarationExpressionList.size(); i < n; i += 1) {
            DeclarationExpression declarationExpression = declarationExpressionList.get(i);
            VariableExpression variableExpression = (VariableExpression) declarationExpression.getLeftExpression();

            String fieldName = variableExpression.getName();

            int modifiers = modifierManager.getClassMemberModifiersOpValue();

            Expression initialValue = declarationExpression.getRightExpression() instanceof EmptyExpression ? null : declarationExpression.getRightExpression();
            Object defaultValue = findDefaultValueByType(variableType);

            if (classNode.isInterface()) {
                if (!asBoolean(initialValue)) {
                    initialValue = !asBoolean(defaultValue) ? null : new ConstantExpression(defaultValue, true);
                }

                modifiers |= Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL;
            }

            if (isFieldDeclaration(modifierManager, classNode)) {
                declareField(ctx, modifierManager, variableType, classNode, i, variableExpression, fieldName, modifiers, initialValue);
            } else {
                declareProperty(ctx, modifierManager, variableType, classNode, i, variableExpression, fieldName, modifiers, initialValue);
            }
        }

        return null;
    }

    private static class PropertyExpander extends Verifier {
        private PropertyExpander(final ClassNode cNode) {
            setClassNode(cNode);
        }

        /**
         * Returns the setter statement used when a split property is expanded: an assignment of the
         * {@code value} variable to {@code field}.
         */
        @Override
        protected Statement createSetterBlock(final PropertyNode propertyNode, final FieldNode field) {
            return stmt(assignX(varX(field), varX(VALUE_STR, field.getType())));
        }

        /**
         * Returns the getter statement used when a split property is expanded: a read of
         * {@code field}.
         */
        @Override
        protected Statement createGetterBlock(final PropertyNode propertyNode, final FieldNode field) {
            return stmt(varX(field));
        }
    }

    private PropertyNode declareProperty(final GroovyParserRuleContext ctx, final ModifierManager modifierManager, final ClassNode variableType, final ClassNode classNode, final int i, final ASTNode startNode, final String fieldName, final int modifiers, final Expression initialValue) {
        PropertyNode propertyNode;
        FieldNode fieldNode = classNode.getDeclaredField(fieldName);

        if (fieldNode != null && !classNode.hasProperty(fieldName)) {
            if (fieldNode.hasInitialExpression() && initialValue != null) {
                throw createParsingFailedException("The split property definition named '" + fieldName + "' must not have an initial value for both the field and the property", ctx);
            }
            if (!isSameSplitPropertyType(fieldNode.getType(), variableType)) {
                throw createParsingFailedException("The split property definition named '" + fieldName + "' must not have different types for the field and the property", ctx);
            }
            classNode.getFields().remove(fieldNode);

            propertyNode = new PropertyNode(fieldNode, modifiers | Opcodes.ACC_PUBLIC, null, null);
            classNode.addProperty(propertyNode);
            if (initialValue != null) {
                fieldNode.setInitialValueExpression(initialValue);
            }
            modifierManager.attachAnnotations(propertyNode);
            propertyNode.addAnnotation(makeAnnotationNode(CompileStatic.class));
            // expand properties early so AST transforms will be handled correctly
            PropertyExpander expander = new PropertyExpander(classNode);
            expander.visitProperty(propertyNode);
        } else {
            propertyNode = new PropertyNode(fieldName, modifiers | Opcodes.ACC_PUBLIC, variableType, classNode, initialValue, null, null);
            classNode.addProperty(propertyNode);

            fieldNode = propertyNode.getField();
            fieldNode.setModifiers(modifiers & ~Opcodes.ACC_PUBLIC | Opcodes.ACC_PRIVATE);
            fieldNode.setSynthetic(!classNode.isInterface());
            modifierManager.attachAnnotations(fieldNode);
            modifierManager.attachAnnotations(propertyNode);
            if (i == 0) {
                configureAST(fieldNode, ctx, initialValue);
            } else {
                configureAST(fieldNode, startNode, initialValue);
            }
        }

        groovydocManager.handle(fieldNode, ctx);
        groovydocManager.handle(propertyNode, ctx);

        if (i == 0) {
            configureAST(propertyNode, ctx, initialValue);
        } else {
            configureAST(propertyNode, startNode, initialValue);
        }
        return propertyNode;
    }

    /**
     * Types are not yet resolved, so {@code Object} is still a bare name here;
     * {@code def}, {@code var} and {@code val} declare {@code Object} and match it.
     */
    private static boolean isSameSplitPropertyType(final ClassNode one, final ClassNode two) {
        return one.equals(two) || (isObjectOrDynamic(one) && isObjectOrDynamic(two));
    }

    private static boolean isObjectOrDynamic(final ClassNode type) {
        return ClassHelper.isDynamicTyped(type) || ClassHelper.isObjectType(type) || "Object".equals(type.getName());
    }

    private void declareField(final VariableDeclarationContext ctx, final ModifierManager modifierManager, final ClassNode variableType, final ClassNode classNode, final int i, final VariableExpression variableExpression, final String fieldName, final int modifiers, final Expression initialValue) {
        FieldNode fieldNode;
        PropertyNode propertyNode = classNode.getProperty(fieldName);

        if (propertyNode != null && propertyNode.getField().isSynthetic()) {
            if (propertyNode.hasInitialExpression() && initialValue != null) {
                throw createParsingFailedException("The split property definition named '" + fieldName + "' must not have an initial value for both the field and the property", ctx);
            }
            if (!isSameSplitPropertyType(propertyNode.getType(), variableType)) {
                throw createParsingFailedException("The split property definition named '" + fieldName + "' must not have different types for the field and the property", ctx);
            }
            classNode.getFields().remove(propertyNode.getField());
            fieldNode = new FieldNode(fieldName, modifiers, variableType, classNode.redirect(), propertyNode.hasInitialExpression() ? propertyNode.getInitialExpression() : initialValue);
            propertyNode.setField(fieldNode);
            propertyNode.addAnnotation(makeAnnotationNode(CompileStatic.class));
            classNode.addField(fieldNode);
            // expand properties early so AST transforms will be handled correctly
            PropertyExpander expander = new PropertyExpander(classNode);
            expander.visitProperty(propertyNode);
        } else {
            fieldNode =
                    classNode.addField(
                            fieldName,
                            modifiers,
                            variableType,
                            initialValue);
        }

        modifierManager.attachAnnotations(fieldNode);
        groovydocManager.handle(fieldNode, ctx);

        if (i == 0) {
            configureAST(fieldNode, ctx, initialValue);
        } else {
            configureAST(fieldNode, variableExpression, initialValue);
        }
    }

    private boolean isFieldDeclaration(final ModifierManager modifierManager, final ClassNode classNode) {
        return classNode.isInterface() || modifierManager.containsVisibilityModifier();
    }

    /**
     * Returns the target {@link Expression}s of a multi-assignment. Keyed pairs are visited as
     * keyed pairs. Otherwise each type-name pair is visited, and a second rest binding
     * ({@code *}) is rejected.
     */
    @Override
    public List<Expression> visitTypeNamePairs(final TypeNamePairsContext ctx) {
        if (asBoolean(ctx.keyedPair())) { // GEP-20 map-style: def (name: n, age: a) = person
            return ctx.keyedPair().stream().map(this::visitKeyedPair).collect(Collectors.toList());
        }
        List<Expression> pairs = ctx.typeNamePair().stream().map(this::visitTypeNamePair).collect(Collectors.toList());
        // GEP-20: at most one rest binding (*) per parens form
        boolean seenRest = false;
        for (Expression e : pairs) {
            if (Boolean.TRUE.equals(e.getNodeMetaData(MultipleAssignmentMetadata.REST_BINDING))) {
                if (seenRest) {
                    throw createParsingFailedException("Only one rest binding (*) is allowed in a multi-assignment", e);
                }
                seenRest = true;
            }
        }
        return pairs;
    }

    /**
     * Builds the {@link VariableExpression} for one multi-assignment target, positioned on
     * {@code ctx}. {@code def}, {@code val}, and {@code var} produce the dynamic type; a written
     * type is visited. {@code val} adds the final modifier. A {@code *} marks the variable as a
     * rest binding.
     */
    @Override
    public VariableExpression visitTypeNamePair(final TypeNamePairContext ctx) {
        boolean isRest = asBoolean(ctx.MUL());
        // GEP-20: typed rest (e.g. `def (h, List<Integer> *t) = list`) is accepted; the
        // declared container type is honoured by static type checking and runtime coercion.
        // `def`, `val`, and `var` are also accepted in place of a type (equivalent to omitting
        // it), for symmetry with switch case patterns and the bracket-form declaration grammar.
        // `val` additionally marks the binding as final.
        VariableExpression ve = configureAST(
                new VariableExpression(
                        this.visitVariableDeclaratorId(ctx.variableDeclaratorId()).getName(),
                        binderType(ctx.DEF(), ctx.VAL(), ctx.VAR(), ctx.type())),
                ctx);
        if (asBoolean(ctx.VAL())) {
            ve.setModifiers(ve.getModifiers() | Opcodes.ACC_FINAL);
        }
        if (isRest) {
            ve.putNodeMetaData(MultipleAssignmentMetadata.REST_BINDING, Boolean.TRUE);
        }
        return ve;
    }

    /**
     * Builds the {@link VariableExpression} for a map-style multi-assignment target
     * ({@code key: name}), positioned on {@code ctx}. {@code def}, {@code val}, and {@code var}
     * produce the dynamic type; a written type is visited. {@code val} adds the final modifier,
     * and the key identifier is stored as the map-key metadata.
     */
    @Override
    public VariableExpression visitKeyedPair(final KeyedPairContext ctx) {
        VariableExpression ve = configureAST(
                new VariableExpression(
                        this.visitVariableDeclaratorId(ctx.variableDeclaratorId()).getName(),
                        binderType(ctx.DEF(), ctx.VAL(), ctx.VAR(), ctx.type())),
                ctx);
        if (asBoolean(ctx.VAL())) {
            ve.setModifiers(ve.getModifiers() | Opcodes.ACC_FINAL);
        }
        ve.putNodeMetaData(MultipleAssignmentMetadata.MAP_KEY, this.visitIdentifier(ctx.key));
        return ve;
    }

    /** GEP-20: resolve a binder's declared type — `def`/`val`/`var` produce the dynamic type, same as omitting a type. */
    private ClassNode binderType(final TerminalNode defNode, final TerminalNode valNode, final TerminalNode varNode, final TypeContext typeCtx) {
        if (asBoolean(defNode) || asBoolean(valNode) || asBoolean(varNode)) return ClassHelper.dynamicType();
        return this.visitType(typeCtx);
    }

    /**
     * Returns one {@link DeclarationExpression} per declarator. The shared variable type stored
     * on {@code ctx} is copied onto each declarator before it is visited.
     */
    @Override
    public List<DeclarationExpression> visitVariableDeclarators(final VariableDeclaratorsContext ctx) {
        return this.visitVariableDeclarators(ctx, ctx.getNodeMetaData(VARIABLE_DECLARATION_VARIABLE_TYPE));
    }

    private List<DeclarationExpression> visitVariableDeclarators(final VariableDeclaratorsContext ctx, final ClassNode variableType) {
        Objects.requireNonNull(variableType, "variableType should not be null");

        return mapToList(ctx.variableDeclarator(), e -> this.visitVariableDeclarator(e, variableType));
    }

    /**
     * Builds a {@link DeclarationExpression} positioned on {@code ctx}. The variable's name and
     * the shared type make a {@link VariableExpression} positioned on the declarator id. The
     * operator is the written {@code =}, or a synthetic assign token when no initializer is
     * written. The right side is {@link #visitVariableInitializer}.
     */
    @Override
    public DeclarationExpression visitVariableDeclarator(final VariableDeclaratorContext ctx) {
        return this.visitVariableDeclarator(ctx, ctx.getNodeMetaData(VARIABLE_DECLARATION_VARIABLE_TYPE));
    }

    private DeclarationExpression visitVariableDeclarator(final VariableDeclaratorContext ctx, final ClassNode variableType) {
        Objects.requireNonNull(variableType, "variableType should not be null");

        org.codehaus.groovy.syntax.Token token;
        TerminalNode assignNode = ctx.ASSIGN();
        if (assignNode != null) {
            token = createGroovyTokenByType(assignNode.getSymbol(), Types.ASSIGN);
        } else {
            token = new org.codehaus.groovy.syntax.Token(Types.ASSIGN, ASSIGN_STR, ctx.start.getLine(), 1);
        }

        VariableDeclaratorIdContext idCtx = ctx.variableDeclaratorId();
        return configureAST(
                new DeclarationExpression(
                        configureAST(
                                new VariableExpression(
                                        this.visitVariableDeclaratorId(idCtx).getName(),
                                        variableType
                                ),
                                idCtx),
                        token,
                        this.visitVariableInitializer(ctx.variableInitializer())),
                ctx);
    }

    /**
     * Returns the initializer {@link Expression}. An absent context yields
     * {@link EmptyExpression#INSTANCE}; otherwise the enhanced statement expression is visited
     * and positioned on {@code ctx}.
     */
    @Override
    public Expression visitVariableInitializer(final VariableInitializerContext ctx) {
        if (!asBoolean(ctx)) {
            return EmptyExpression.INSTANCE;
        }

        return configureAST(
                this.visitEnhancedStatementExpression(ctx.enhancedStatementExpression()),
                ctx);
    }

    /**
     * Returns the block {@link Statement}. An absent context yields an empty block; otherwise
     * {@link #visitBlockStatementsOpt} is positioned on {@code ctx}.
     */
    @Override
    public Statement visitBlock(final BlockContext ctx) {
        if (!asBoolean(ctx)) {
            return this.createBlockStatement();
        }

        return configureAST(
                this.visitBlockStatementsOpt(ctx.blockStatementsOpt()),
                ctx);
    }

    /**
     * Returns an {@link ExpressionStatement} for a command expression, positioned on
     * {@code ctx}. A {@link SwitchExpression} that is the whole statement and either has an
     * incomplete arrow arm or whose value is unused is rewritten to a {@link SwitchStatement}
     * first, so statement position does not produce a value.
     */
    @Override
    public Statement visitCommandExprAlt(final CommandExprAltContext ctx) {
        Expression expr = this.visitCommandExpression(ctx.commandExpression());
        // A `switch` with `->` is parsed as a SwitchExpression (switchStatement is
        // colon-only), but as in Java (JEP 361) the arrow only decides fall-through;
        // the position decides whether a value is produced. A switch whose value is
        // not used, or whose arrow block arms do not yield, is a SwitchStatement,
        // including where it is the last statement of a method or closure: the
        // implicit return then applies to the statement, as it does to any other
        // (GROOVY-12408).
        if (expr instanceof SwitchExpression se && ctx.getParent() instanceof ExpressionStmtAltContext statement
                && (switchExpressionHasIncompleteArm(se) || !isSwitchValueUsed(statement))) {
            return configureAST(switchExpressionAsStatement(se), ctx);
        }
        return configureAST(new ExpressionStatement(expr), ctx);
    }

    /**
     * Whether the value of a switch expression statement is used, which it is
     * only as the expression of an arrow arm whose own switch produces a value.
     * An arm of a switch that is itself a statement produces nothing, so a
     * switch nested there is a statement too.
     */
    private boolean isSwitchValueUsed(final StatementContext statement) {
        SwitchExpressionContext arm = enclosingArrowArmSwitch(statement);
        if (arm == null) {
            return false;
        }
        StatementContext owner = switchAsStatement(arm);
        return owner == null || isSwitchValueUsed(owner);
    }

    /** The switch expression whose arrow arm consists of {@code statement}, else null. */
    private static SwitchExpressionContext enclosingArrowArmSwitch(final StatementContext statement) {
        ParserRuleContext blockStatements = statement.getParent() instanceof BlockStatementContext bs ? bs.getParent() : null;
        if (blockStatements == null || !(blockStatements.getParent() instanceof SwitchBlockStatementExpressionGroupContext group)
                || !isArrowGroup(group)) {
            return null;
        }
        for (ParserRuleContext p = group.getParent(); p != null; p = p.getParent()) {
            if (p instanceof SwitchExpressionContext se) return se;
        }
        return null;
    }

    /**
     * The statement that {@code ctx} alone makes up, or null when the switch is
     * part of a larger expression such as {@code foo(switch (x) {...})}, whose
     * value is used whatever the enclosing statement does with it.
     */
    private static StatementContext switchAsStatement(final SwitchExpressionContext ctx) {
        ParserRuleContext p = ctx.getParent();
        while (p != null && !(p instanceof StatementContext)) {
            p = p.getParent();
        }
        return p instanceof ExpressionStmtAltContext statement
                && statement.getStart() == ctx.getStart() && statement.getStop() == ctx.getStop() ? statement : null;
    }

    /**
     * Builds the {@link Expression} for a command expression. A command chain inside an array
     * initializer is rejected. A cast of the identifier {@code in} or {@code as} followed only
     * by an argument list is rewritten by {@code repairBinaryKeywordCast} when that rewrite
     * succeeds; otherwise the cast is kept and a resolve hint is attached.
     * <p>
     * A binary base that is not a subscript and not parenthesized is rejected. When that binary
     * is {@code <} between two type-like operands and an argument list follows, the error is a
     * missing {@code >} anchored on the argument list.
     * </p>
     * <p>
     * An argument list turns a property into a method call, keeps an existing method call, turns
     * a variable, a gstring, or a string constant into a method call after rejecting a call that
     * looks like a method definition, and otherwise calls {@code call}. The call is marked as a
     * command expression. Further command arguments are folded by {@link #visitCommandArgument},
     * each receiving the expression so far as its base.
     * </p>
     */
    @Override
    public Expression visitCommandExpression(final CommandExpressionContext ctx) {
        EnhancedArgumentListInParContext enhancedArgs = ctx.enhancedArgumentListInPar();
        List<? extends CommandArgumentContext> commandArguments = ctx.commandArgument();
        boolean hasArgumentList = enhancedArgs != null;
        boolean hasCommandArgument = !commandArguments.isEmpty();

        if ((hasArgumentList || hasCommandArgument) && visitingArrayInitializerCount > 0) {
            // To avoid ambiguities, command chain expression should not be used in array initializer
            // the old parser does not support either, so no breaking changes
            // SEE http://groovy.329449.n5.nabble.com/parrot-Command-expressions-in-array-initializer-tt5752273.html
            throw createParsingFailedException("Command chain expression can not be used in array initializer", ctx);
        }

        ExpressionContext exprCtx = ctx.expression();
        Expression baseExpr = (Expression) this.visit(exprCtx);

        if (!hasArgumentList && !hasCommandArgument) {
            return configureAST(baseExpr, ctx);
        }

        // GROOVY-10355: "(name) in x" / "(name) as T" arrive as a cast of the keyword identifier
        // plus an argument list; restore the binary reading
        if (hasArgumentList && !hasCommandArgument && baseExpr instanceof CastExpression) {
            String keyword = baseExpr.getNodeMetaData(CAST_OF_BINARY_KEYWORD);
            if (keyword != null) {
                Expression repaired = this.repairBinaryKeywordCast((CastExpression) baseExpr, keyword, ctx);
                if (repaired != null) {
                    return repaired;
                }
                // the argument shape has no faithful rewrite; should the cast's type fail to
                // resolve, at least explain how the expression was read
                String name = ((CastExpression) baseExpr).getType().getName();
                baseExpr.putNodeMetaData(ResolveVisitor.CAST_RESOLVE_HINT,
                        "; '(" + name + ") " + keyword + " ...' is parsed as a cast of '" + keyword
                                + "' - the arguments cannot be read as the right-hand side of a binary '" + keyword + "'");
            }
        }

        if (!isInsideParentheses(baseExpr)
                && baseExpr instanceof BinaryExpression bin
                && !"[".equals(bin.getOperation().getText())) {
            // `List<Integer name` is parsed as the comparison `List < Integer` plus a
            // following argument list. javac: `'>' expected`. Unmatched `>` in the
            // error strategy keeps ANTLR's offender; point at that list, not at `List`.
            // An identifier after `T < U` is argumentList, not commandArgument.
            // The list is the caret. Without one, keep the Unexpected input path
            // below instead of passing a null anchor.
            if (hasArgumentList
                    && "<".equals(bin.getOperation().getText())
                    && looksLikeTypeName(bin.getLeftExpression())
                    && looksLikeTypeName(bin.getRightExpression())) {
                throw createParsingFailedException("Missing '>'", enhancedArgs);
            }
            throw createParsingFailedException("Unexpected input: '" + getOriginalText(exprCtx) + "'", exprCtx);
        }

        MethodCallExpression methodCallExpression = null;

        if (hasArgumentList) {
            Expression arguments = this.visitEnhancedArgumentListInPar(enhancedArgs);

            if (baseExpr instanceof PropertyExpression) { // e.g. obj.a 1, 2
                methodCallExpression = configureAST(this.createMethodCallExpression((PropertyExpression) baseExpr, arguments), exprCtx, arguments);

            } else if (baseExpr instanceof MethodCallExpression && !isInsideParentheses(baseExpr)) { // e.g. m {} a, b  OR  m(...) a, b
                if (asBoolean(arguments)) {
                    // The error should never be thrown.
                    throw new GroovyBugError("When baseExpr is a instance of MethodCallExpression, which should follow NO argumentList");
                }
                methodCallExpression = (MethodCallExpression) baseExpr;

            } else if (!isInsideParentheses(baseExpr)
                    && (baseExpr instanceof VariableExpression // e.g. m 1, 2
                        || baseExpr instanceof GStringExpression // e.g. "$m" 1, 2
                        || (baseExpr instanceof ConstantExpression && isTrue(baseExpr, IS_STRING)))) { // e.g. "m" 1, 2
                validateInvalidMethodDefinition(baseExpr, arguments);

                methodCallExpression = configureAST(this.createMethodCallExpression(baseExpr, arguments), exprCtx, arguments);
            } else { // e.g. a[x] b, new A() b, etc.
                methodCallExpression = configureAST(this.createCallMethodCallExpression(baseExpr, arguments), exprCtx, arguments);
            }

            methodCallExpression.putNodeMetaData(IS_COMMAND_EXPRESSION, Boolean.TRUE);

            if (!hasCommandArgument) {
                return methodCallExpression;
            }
        }

        baseExpr.putNodeMetaData(IS_COMMAND_EXPRESSION, Boolean.TRUE);
        return configureAST(
                commandArguments.stream()
                        .reduce(methodCallExpression != null ? methodCallExpression : baseExpr,
                                (r, e) -> this.visitCommandArgument(e, r),
                                (l, r) -> r),
                ctx);
    }

    /**
     * Rebuilds {@code (name) in x} as a binary {@code in} expression and {@code (name) as T}
     * as a coercion, from the mis-parsed cast-plus-argument-list shape (GROOVY-10355).
     * The whole command argument arrives as one expression, so the repaired reading is
     * spliced in at relational precedence — {@code (x) in list && true} groups as
     * {@code (x in list) && true}, matching the unparenthesized form.
     * Returns {@code null} when the argument shape does not permit a faithful rewrite.
     */
    private Expression repairBinaryKeywordCast(final CastExpression cast, final String keyword, final CommandExpressionContext ctx) {
        Expression argumentList = this.visitEnhancedArgumentListInPar(ctx.enhancedArgumentListInPar());
        if (!(argumentList instanceof ArgumentListExpression)) return null;
        List<Expression> arguments = ((ArgumentListExpression) argumentList).getExpressions();
        if (arguments.size() != 1) return null;

        Expression keywordSource = cast.getExpression();
        Function<Expression, Expression> leafRepair;
        if ("in".equals(keyword)) {
            org.codehaus.groovy.syntax.Token inToken = new org.codehaus.groovy.syntax.Token(
                    Types.KEYWORD_IN, keyword, keywordSource.getLineNumber(), keywordSource.getColumnNumber());
            leafRepair = leaf -> {
                Expression left = this.createParenNameExpression(cast.getType().getName(), ctx.expression());
                return configureAST(new BinaryExpression(left, inToken, leaf), ctx, leaf);
            };
        } else {
            leafRepair = leaf -> {
                ClassNode coercionType = coercionTypeOf(leaf);
                if (coercionType == null) return null;
                Expression left = this.createParenNameExpression(cast.getType().getName(), ctx.expression());
                return configureAST(CastExpression.asExpression(coercionType, left), ctx, leaf);
            };
        }
        Expression repaired = this.spliceAtRelationalPrecedence(arguments.get(0), leafRepair);
        return repaired == null ? null : configureAST(repaired, ctx);
    }

    /**
     * Splices a relational-precedence reading into the left spine of {@code tree}: descends
     * through operators binding no tighter than relational (equality, regex find/match,
     * bitwise, logical, ternary/elvis, a further relational or coercion) and applies
     * {@code leafRepair} to the tighter-bound expression found there. Returns {@code null}
     * when {@code leafRepair} rejects the leaf.
     */
    private Expression spliceAtRelationalPrecedence(final Expression tree, final Function<Expression, Expression> leafRepair) {
        if (!isInsideParentheses(tree)) {
            if (tree instanceof BinaryExpression && bindsNoTighterThanRelational(((BinaryExpression) tree).getOperation().getType())) {
                BinaryExpression binary = (BinaryExpression) tree;
                Expression spliced = this.spliceAtRelationalPrecedence(binary.getLeftExpression(), leafRepair);
                if (spliced == null) return null;
                binary.setLeftExpression(spliced);
                return configureAST(binary, spliced, binary.getRightExpression());
            }
            if (tree instanceof ElvisOperatorExpression) {
                ElvisOperatorExpression elvis = (ElvisOperatorExpression) tree;
                Expression spliced = this.spliceAtRelationalPrecedence(elvis.getTrueExpression(), leafRepair);
                if (spliced == null) return null;
                return configureAST(new ElvisOperatorExpression(spliced, elvis.getFalseExpression(), elvis.isNullCoalescing()), spliced, elvis.getFalseExpression());
            }
            if (tree instanceof TernaryExpression) {
                TernaryExpression ternary = (TernaryExpression) tree;
                Expression spliced = this.spliceAtRelationalPrecedence(ternary.getBooleanExpression().getExpression(), leafRepair);
                if (spliced == null) return null;
                BooleanExpression condition = configureAST(new BooleanExpression(spliced), spliced);
                return configureAST(new TernaryExpression(condition, ternary.getTrueExpression(), ternary.getFalseExpression()), spliced, ternary.getFalseExpression());
            }
            if (tree instanceof CastExpression && ((CastExpression) tree).isCoerce()) {
                CastExpression coercion = (CastExpression) tree;
                Expression spliced = this.spliceAtRelationalPrecedence(coercion.getExpression(), leafRepair);
                if (spliced == null) return null;
                return configureAST(CastExpression.asExpression(coercion.getType(), spliced), spliced, coercion);
            }
        }
        return leafRepair.apply(tree);
    }

    private static boolean bindsNoTighterThanRelational(final int opType) {
        switch (opType) {
          case Types.KEYWORD_IN: case Types.COMPARE_NOT_IN:
          case Types.KEYWORD_INSTANCEOF: case Types.COMPARE_NOT_INSTANCEOF:
          case Types.COMPARE_LESS_THAN: case Types.COMPARE_LESS_THAN_EQUAL:
          case Types.COMPARE_GREATER_THAN: case Types.COMPARE_GREATER_THAN_EQUAL:
          case Types.COMPARE_EQUAL: case Types.COMPARE_NOT_EQUAL: case Types.COMPARE_TO:
          case Types.COMPARE_IDENTICAL: case Types.COMPARE_NOT_IDENTICAL:
          case Types.FIND_REGEX: case Types.MATCH_REGEX:
          case Types.BITWISE_AND: case Types.BITWISE_XOR: case Types.BITWISE_OR:
          case Types.LOGICAL_AND: case Types.LOGICAL_OR:
            return true;
          default:
            return false;
        }
    }

    /**
     * The coercion type an expression spells: a (qualified) class name, a class with
     * type arguments, or an empty-subscript array of either, e.g. {@code String[]}.
     */
    private static ClassNode coercionTypeOf(final Expression expression) {
        if (expression instanceof ClassExpression) { // e.g. List<String>
            return expression.getType();
        }
        if (expression instanceof BinaryExpression) {
            BinaryExpression subscript = (BinaryExpression) expression;
            if (Types.LEFT_SQUARE_BRACKET == subscript.getOperation().getType()
                    && subscript.getRightExpression() instanceof ListExpression
                    && ((ListExpression) subscript.getRightExpression()).getExpressions().isEmpty()) {
                ClassNode elementType = coercionTypeOf(subscript.getLeftExpression());
                return elementType == null ? null : elementType.makeArray();
            }
            return null;
        }
        String name = qualifiedNameOf(expression);
        return name == null ? null : ClassHelper.make(name);
    }

    /** The dotted name an expression spells, when it is a plain variable/property chain. */
    private static String qualifiedNameOf(final Expression expression) {
        if (expression instanceof VariableExpression) {
            return ((VariableExpression) expression).getName();
        }
        if (expression instanceof PropertyExpression) {
            PropertyExpression property = (PropertyExpression) expression;
            if (property.getProperty() instanceof ConstantExpression) {
                String qualifier = qualifiedNameOf(property.getObjectExpression());
                if (qualifier != null) {
                    return qualifier + "." + property.getPropertyAsString();
                }
            }
        }
        return null;
    }

    /* Validate the following invalid cases:
     *  1) void m() {}
     *  2) String m() {}
     *  Note: if the text of `VariableExpression` does not start with upper case character, e.g. task m() {}
     *        ,it may be a command expression
     */
    private void validateInvalidMethodDefinition(final Expression baseExpr, final Expression arguments) {
        if (baseExpr instanceof VariableExpression && arguments instanceof ArgumentListExpression argsList
                && (isBuiltInType(baseExpr) || Character.isUpperCase(baseExpr.getText().codePointAt(0)))) {
            List<Expression> exprList = argsList.getExpressions();
            if (exprList.size() == 1
                    && exprList.get(0) instanceof MethodCallExpression callExpr
                    && callExpr.getArguments() instanceof ArgumentListExpression callArgs) {
                exprList = callArgs.getExpressions(); // check the method call tails with a closure
                if (!exprList.isEmpty() && last(exprList) instanceof ClosureExpression closure && ClosureUtils.hasImplicitParameter(closure)) {
                    throw createParsingFailedException(
                            "Method definition not expected here",
                            tuple(baseExpr.getLineNumber(), baseExpr.getColumnNumber()),
                            tuple(callExpr.getLastLineNumber(), callExpr.getLastColumnNumber())
                    );
                }
            }
        }
    }

    /**
     * Builds the next {@link Expression} of a command chain from the base expression stored on
     * {@code ctx}.
     * <p>
     * An argument list becomes a {@link MethodCallExpression} with implicit {@code this} turned
     * off, using the primary as the method name. A property-expression base in that form is
     * rejected. A path element becomes a property of the base, then the remaining path.
     * Otherwise the result is a {@link PropertyExpression}, and a variable primary is turned
     * into a constant name.
     * </p>
     */
    @Override
    public Expression visitCommandArgument(final CommandArgumentContext ctx) {
        // e.g. x y a b     we call "x y" as the base expression
        return this.visitCommandArgument(ctx, ctx.getNodeMetaData(CMD_EXPRESSION_BASE_EXPR));
    }

    private Expression visitCommandArgument(final CommandArgumentContext ctx, final Expression baseExpr) {
        Expression primaryExpr = (Expression) this.visit(ctx.primary());

        EnhancedArgumentListInParContext enhancedArgs = ctx.enhancedArgumentListInPar();
        if (enhancedArgs != null) { // e.g. x y a b
            if (baseExpr instanceof PropertyExpression) { // the branch should never reach, because a.b.c will be parsed as a path expression, not a method call
                throw createParsingFailedException("Unsupported command argument: " + ctx.getText(), ctx);
            }

            // the following code will process "a b" of "x y a b"
            MethodCallExpression methodCallExpression =
                    new MethodCallExpression(
                            baseExpr,
                            this.createConstantExpression(primaryExpr),
                            this.visitEnhancedArgumentListInPar(enhancedArgs)
                    );
            methodCallExpression.setImplicitThis(false);

            return configureAST(methodCallExpression, ctx);
        }
        List<? extends PathElementContext> pathElements = ctx.pathElement();
        if (!pathElements.isEmpty()) { // e.g. x y a.b
            Expression pathExpression =
                    this.createPathExpression(
                            configureAST(
                                    new PropertyExpression(baseExpr, this.createConstantExpression(primaryExpr)),
                                    primaryExpr
                            ),
                            pathElements
                    );

            return configureAST(pathExpression, ctx);
        }

        // e.g. x y a
        return configureAST(
                new PropertyExpression(
                        baseExpr,
                        primaryExpr instanceof VariableExpression
                                ? this.createConstantExpression(primaryExpr)
                                : primaryExpr
                ),
                primaryExpr
        );
    }

    // expression { ------------------------------------------------------------

    /**
     * Returns the cast or coercion {@link ClassNode} by delegating to
     * {@link #visitIntersectionType}.
     */
    @Override
    public ClassNode visitCastParExpression(final CastParExpressionContext ctx) {
        return this.visitIntersectionType(ctx.intersectionType());
    }

    /**
     * Returns the cast type. A single component is that type unchanged. Several components
     * become an {@link IntersectionTypeClassNode} positioned on {@code ctx}, and a repeated
     * component name is rejected.
     */
    @Override
    public ClassNode visitIntersectionType(final IntersectionTypeContext ctx) {
        List<? extends TypeContext> typeCtxs = ctx.type();
        if (typeCtxs.size() == 1) {
            return this.visitType(typeCtxs.get(0));
        }
        ClassNode[] components = new ClassNode[typeCtxs.size()];
        Set<String> seenNames = new HashSet<>();
        for (int i = 0, n = typeCtxs.size(); i < n; i += 1) {
            ClassNode component = this.visitType(typeCtxs.get(i));
            if (!seenNames.add(component.getName())) {
                throw createParsingFailedException("Duplicate type in intersection: " + component.getName(), ctx);
            }
            components[i] = component;
        }
        return configureAST(new IntersectionTypeClassNode(components), ctx);
    }

    /**
     * Returns the coercion {@link ClassNode}. A parenthesized cast type is visited as a cast;
     * otherwise the type is visited directly.
     */
    @Override
    public ClassNode visitCoercionType(final CoercionTypeContext ctx) {
        return ctx.castParExpression() != null
                ? this.visitCastParExpression(ctx.castParExpression())
                : this.visitType(ctx.type());
    }

    /**
     * Returns the parenthesized {@link Expression}, positioned on the parentheses. The
     * inside-parentheses level stored on the inner expression is incremented first.
     */
    @Override
    public Expression visitParExpression(final ParExpressionContext ctx) {
        Expression expression = this.visitExpressionInPar(ctx.expressionInPar());

        expression.getNodeMetaData(INSIDE_PARENTHESES_LEVEL,
                k -> new AtomicInteger()).getAndAdd(1);

        return configureAST(expression, ctx);
    }

    /**
     * Returns the {@link Expression} inside parentheses by delegating to
     * {@link #visitEnhancedStatementExpression}. This method does not itself set a source
     * position.
     */
    @Override
    public Expression visitExpressionInPar(final ExpressionInParContext ctx) {
        return this.visitEnhancedStatementExpression(ctx.enhancedStatementExpression());
    }

    /**
     * Returns an {@link Expression} positioned on {@code ctx}. An expression child is visited as
     * an expression, and a lambda is visited as a lambda. Any other form is rejected.
     */
    @Override
    public Expression visitEnhancedExpression(final EnhancedExpressionContext ctx) {
        Expression expression;

        if (asBoolean(ctx.expression())) {
            expression = (Expression) this.visit(ctx.expression());
        } else if (asBoolean(ctx.standardLambdaExpression())) {
            expression = this.visitStandardLambdaExpression(ctx.standardLambdaExpression());
        } else {
            throw createParsingFailedException("Unsupported enhanced expression: " + ctx.getText(), ctx);
        }

        return configureAST(expression, ctx);
    }

    /**
     * Returns an {@link Expression} positioned on {@code ctx}. A statement expression is visited
     * and unwrapped from its {@link ExpressionStatement}. A lambda is visited as a lambda. Any
     * other form is rejected.
     */
    @Override
    public Expression visitEnhancedStatementExpression(final EnhancedStatementExpressionContext ctx) {
        Expression expression;

        if (asBoolean(ctx.statementExpression())) {
            expression = ((ExpressionStatement) this.visit(ctx.statementExpression())).getExpression();
        } else if (asBoolean(ctx.standardLambdaExpression())) {
            expression = this.visitStandardLambdaExpression(ctx.standardLambdaExpression());
        } else {
            throw createParsingFailedException("Unsupported enhanced statement expression: " + ctx.getText(), ctx);
        }

        return configureAST(expression, ctx);
    }

    /**
     * Returns the path {@link Expression}. The keyword {@code static} becomes a
     * {@link VariableExpression} of that text; otherwise the primary is visited.
     * {@code createPathExpression} then folds each path element, threading the expression so far
     * and copying a safe-chain flag forward.
     */
    @Override
    public Expression visitPathExpression(final PathExpressionContext ctx) {
        final TerminalNode staticTerminalNode = ctx.STATIC();
        Expression primaryExpr;
        if (staticTerminalNode != null) {
            primaryExpr = configureAST(new VariableExpression(staticTerminalNode.getText()), staticTerminalNode);
        } else {
            primaryExpr = (Expression) this.visit(ctx.primary());
        }

        return this.createPathExpression(primaryExpr, ctx.pathElement());
    }

    /**
     * Builds one step of a path {@link Expression} from the base expression stored on
     * {@code ctx}.
     * <p>
     * A name part with {@code .}, {@code ?.}, or {@code ??.} becomes an
     * {@link AttributeExpression} when {@code @} is present and a {@link PropertyExpression}
     * otherwise. Safe-chain ({@code ??.}) also marks the result so a later element stays safe.
     * {@code .&} is a {@link MethodPointerExpression}, {@code ::} is a
     * {@link MethodReferenceExpression}, and a spread dot sets the spread-safe flag. A creator
     * is visited with the base as its enclosing instance and with any explicit type arguments
     * stored for the constructor.
     * </p>
     * <p>
     * An index becomes a subscript {@link BinaryExpression}, safe when the base is a safe chain
     * or the index itself is safe. A named bracket argument becomes a subscript whose right side
     * is an empty spread map, a single spread-map key, or a wrapped list of entries. An argument
     * list on a property becomes a method call of that property. A parenthesized base, an
     * attribute, {@code void}, or any other base that is not a name calls {@code call}; an
     * attribute call clears spread-safe and uses implicit {@code this}. A primitive type name is
     * rejected. {@code this} or {@code super} is a constructor call unless it is inside a
     * closure, where it stays a method call. A variable, gstring, or string constant is a method
     * call of that name. A trailing closure is appended to an existing argument list, or starts
     * a call, and named arguments are rewritten as a map expression plus that closure.
     * </p>
     */
    @Override
    public Expression visitPathElement(final PathElementContext ctx) {
        return this.visitPathElement(ctx, ctx.getNodeMetaData(PATH_EXPRESSION_BASE_EXPR));
    }

    private Expression visitPathElement(final PathElementContext ctx, final Expression baseExpr) {
        Objects.requireNonNull(baseExpr, "baseExpr is required!");

        NamePartContext namePart = ctx.namePart();
        if (namePart != null) {
            return visitPathElementNamePart(ctx, baseExpr, namePart);
        }

        ArgumentsContext arguments = ctx.arguments();
        if (arguments != null) {
            return visitPathElementArguments(ctx, baseExpr, arguments);
        }

        ClosureOrLambdaExpressionContext closureOrLambda = ctx.closureOrLambdaExpression();
        if (closureOrLambda != null) {
            return visitPathElementClosureOrLambda(ctx, baseExpr, closureOrLambda);
        }

        IndexPropertyArgsContext indexPropertyArgs = ctx.indexPropertyArgs();
        if (indexPropertyArgs != null) { // e.g. list[1, 3, 5]
            Tuple2<Token, Expression> tuple = this.visitIndexPropertyArgs(indexPropertyArgs);
            boolean isSafeChain = isTrue(baseExpr, PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN);
            return configureAST(
                    new BinaryExpression(baseExpr, createGroovyToken(tuple.getV1()), tuple.getV2(), isSafeChain || indexPropertyArgs.SAFE_INDEX() != null),
                    ctx);
        }

        NamedPropertyArgsContext namedPropertyArgs = ctx.namedPropertyArgs();
        if (namedPropertyArgs != null) { // this is a special way to signify a cast, e.g. Person[name: 'Daniel.Sun', location: 'Shanghai']
            return visitPathElementNamedPropertyArgs(ctx, baseExpr, namedPropertyArgs);
        }

        CreatorContext creatorContext = ctx.creator();
        if (creatorContext != null) {
            creatorContext.putNodeMetaData(ENCLOSING_INSTANCE_EXPRESSION, baseExpr);
            NonWildcardTypeArgumentsContext typeArgs = ctx.nonWildcardTypeArguments();
            if (typeArgs != null) {
                creatorContext.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES, this.visitNonWildcardTypeArguments(typeArgs));
            }
            return configureAST(this.visitCreator(creatorContext), ctx);
        }

        throw createParsingFailedException("Unsupported path element: " + ctx.getText(), ctx);
    }

    private Expression visitPathElementNamePart(final PathElementContext ctx, final Expression baseExpr, final NamePartContext namePart) {
        Expression namePartExpr = this.visitNamePart(namePart);
        GenericsType[] genericsTypes = this.visitNonWildcardTypeArguments(ctx.nonWildcardTypeArguments());

        if (ctx.DOT() != null) {
            boolean isSafeChain = isTrue(baseExpr, PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN);
            return this.createDotExpression(ctx, baseExpr, namePartExpr, genericsTypes, isSafeChain);
        } else if (ctx.SAFE_DOT() != null) {
            return this.createDotExpression(ctx, baseExpr, namePartExpr, genericsTypes, true);
        } else if (ctx.SAFE_CHAIN_DOT() != null) { // e.g. obj??.a  OR obj??.@a
            Expression expression = createDotExpression(ctx, baseExpr, namePartExpr, genericsTypes, true);
            expression.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN, Boolean.TRUE);
            return expression;
        } else if (ctx.METHOD_POINTER() != null) { // e.g. obj.&m
            return configureAST(new MethodPointerExpression(baseExpr, namePartExpr), ctx);
        } else if (ctx.METHOD_REFERENCE() != null) { // e.g. obj::m
            return configureAST(new MethodReferenceExpression(baseExpr, namePartExpr), ctx);
        } else if (ctx.SPREAD_DOT() != null) {
            if (ctx.AT() != null) { // e.g. obj*.@a
                AttributeExpression attributeExpression = new AttributeExpression(baseExpr, namePartExpr, true);
                attributeExpression.setSpreadSafe(true);
                return configureAST(attributeExpression, ctx);
            } else { // e.g. obj*.p
                PropertyExpression propertyExpression = new PropertyExpression(baseExpr, namePartExpr, true);
                if (genericsTypes != null) {
                    propertyExpression.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES, genericsTypes);
                }
                propertyExpression.setSpreadSafe(true);
                return configureAST(propertyExpression, ctx);
            }
        }

        throw createParsingFailedException("Unsupported path element: " + ctx.getText(), ctx);
    }

    private Expression visitPathElementNamedPropertyArgs(final PathElementContext ctx, final Expression baseExpr, final NamedPropertyArgsContext namedPropertyArgsContext) {
        List<MapEntryExpression> mapEntryExpressionList = this.visitNamedPropertyArgs(namedPropertyArgsContext);

        Expression right;
        Expression firstKeyExpression;
        int mapEntryExpressionListSize = mapEntryExpressionList.size();
        if (mapEntryExpressionListSize == 0) {
            // expecting list of MapEntryExpressions later so use SpreadMap to smuggle empty MapExpression to later stages
            right = configureAST(
                    new SpreadMapExpression(configureAST(new MapExpression(), namedPropertyArgsContext)),
                    namedPropertyArgsContext);
        } else if (mapEntryExpressionListSize == 1 && (firstKeyExpression = mapEntryExpressionList.get(0).getKeyExpression()) instanceof SpreadMapExpression) {
            right = firstKeyExpression;
        } else {
            ListExpression listExpression = configureAST(
                    new ListExpression(
                            mapEntryExpressionList.stream()
                                    .map(e -> e.getKeyExpression() instanceof SpreadMapExpression ? e.getKeyExpression() : e)
                                    .collect(Collectors.toList())),
                    namedPropertyArgsContext);
            listExpression.setWrapped(true);
            right = listExpression;
        }

        TerminalNode lbrack = namedPropertyArgsContext.LBRACK();
        Token token = (lbrack == null ? namedPropertyArgsContext.SAFE_INDEX() : lbrack).getSymbol();
        return configureAST(
                new BinaryExpression(baseExpr, createGroovyToken(token), right),
                ctx);
    }

    private Expression visitPathElementArguments(final PathElementContext ctx, final Expression baseExpr, final ArgumentsContext arguments) {
        Expression argumentsExpr = this.visitArguments(arguments);
        configureAST(argumentsExpr, ctx);

        if (isInsideParentheses(baseExpr)) { // e.g. (obj.x)(), (obj.@x)()
            return configureAST(createCallMethodCallExpression(baseExpr, argumentsExpr), ctx);
        }

        if (baseExpr instanceof AttributeExpression attributeExpression) { // e.g. obj.@a(1, 2)
            attributeExpression.setSpreadSafe(false); // whether attributeExpression is spread safe or not, we must reset it as false
            return configureAST(createCallMethodCallExpression(attributeExpression, argumentsExpr, true), ctx);
        }

        if (baseExpr instanceof PropertyExpression) { // e.g. obj.a(1, 2)
            MethodCallExpression methodCallExpression = this.createMethodCallExpression((PropertyExpression) baseExpr, argumentsExpr);
            return configureAST(methodCallExpression, ctx);
        }

        if (baseExpr instanceof VariableExpression) { // void and primitive type AST node must be an instance of VariableExpression
            String baseExprText = baseExpr.getText();
            if (VOID_STR.equals(baseExprText)) { // e.g. void()
                return configureAST(this.createCallMethodCallExpression(this.createConstantExpression(baseExpr), argumentsExpr), ctx);
            } else if (isPrimitiveType(baseExprText)) { // e.g. int(), long(), float(), etc.
                throw this.createParsingFailedException("Primitive type literal: " + baseExprText + " cannot be used as a method name", ctx);
            }
        }

        if (baseExpr instanceof VariableExpression // e.g. m()
                || baseExpr instanceof GStringExpression // e.g. "$m"()
                || (baseExpr instanceof ConstantExpression && isTrue(baseExpr, IS_STRING))) { // e.g. "m"()
            String baseExprText = baseExpr.getText();
            if (THIS_STR.equals(baseExprText) || SUPER_STR.equals(baseExprText)) { // e.g. this(...), super(...)
                // class declaration is not allowed in the closure,
                // so if this and super is inside the closure, it will not be constructor call.
                // e.g. src/test/groovy/org/codehaus/groovy/transform/MapConstructorTransformTest.groovy:
                // @MapConstructor(pre={ super(args?.first, args?.last); args = args ?: [:] }, post = { first = first?.toUpperCase() })
                if (visitingClosureCount > 0) {
                    return configureAST(
                            new MethodCallExpression(
                                    baseExpr,
                                    baseExprText,
                                    argumentsExpr
                            ),
                            ctx);
                }

                ConstructorCallExpression constructorCallExpression = new ConstructorCallExpression(
                        SUPER_STR.equals(baseExprText)
                                ? ClassNode.SUPER
                                : ClassNode.THIS,
                        argumentsExpr
                );
                constructorCallExpression.setGenericsTypes(baseExpr.getNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES));
                return configureAST(constructorCallExpression, ctx);
            }

            MethodCallExpression methodCallExpression = this.createMethodCallExpression(baseExpr, argumentsExpr);
            return configureAST(methodCallExpression, ctx);
        }

        // e.g. 1(), 1.1(), ((int) 1 / 2)(1, 2), {a, b -> a + b }(1, 2), m()()
        return configureAST(this.createCallMethodCallExpression(baseExpr, argumentsExpr), ctx);
    }

    private Expression visitPathElementClosureOrLambda(final PathElementContext ctx, final Expression baseExpr, final ClosureOrLambdaExpressionContext closureOrLambda) {
        ClosureExpression closureExpression = this.visitClosureOrLambdaExpression(closureOrLambda);

        if (baseExpr instanceof MethodCallExpression methodCallExpression) {
            Expression argumentsExpression = methodCallExpression.getArguments();

            if (argumentsExpression instanceof ArgumentListExpression argumentListExpression) { // normal arguments, e.g. 1, 2
                argumentListExpression.getExpressions().add(closureExpression);
                return configureAST(methodCallExpression, ctx);
            }

            if (argumentsExpression instanceof TupleExpression tupleExpression) { // named arguments, e.g. x: 1, y: 2
                NamedArgumentListExpression namedArgumentListExpression = (NamedArgumentListExpression) tupleExpression.getExpression(0);

                if (asBoolean(tupleExpression.getExpressions())) {
                    methodCallExpression.setArguments(
                            configureAST(
                                    new ArgumentListExpression(
                                            configureAST(
                                                    new MapExpression(namedArgumentListExpression.getMapEntryExpressions()),
                                                    namedArgumentListExpression
                                            ),
                                            closureExpression
                                    ),
                                    tupleExpression
                            )
                    );
                } else {
                    // the branch should never reach, because named arguments must not be empty
                    methodCallExpression.setArguments(
                            configureAST(
                                    new ArgumentListExpression(closureExpression),
                                    tupleExpression
                            )
                    );
                }

                return configureAST(methodCallExpression, ctx);
            }
        }

        if (baseExpr instanceof PropertyExpression) { // e.g. obj.m { }
            MethodCallExpression methodCallExpression =
                    this.createMethodCallExpression(
                            (PropertyExpression) baseExpr,
                            configureAST(
                                    new ArgumentListExpression(closureExpression),
                                    closureExpression
                            )
                    );

            return configureAST(methodCallExpression, ctx);
        }

        if (baseExpr instanceof VariableExpression // e.g. m { }
                || baseExpr instanceof GStringExpression // e.g. "$m" { }
                || (baseExpr instanceof ConstantExpression && isTrue(baseExpr, IS_STRING))) { // e.g. "m" { }
            MethodCallExpression methodCallExpression =
                    this.createMethodCallExpression(
                            baseExpr,
                            configureAST(
                                    new ArgumentListExpression(closureExpression),
                                    closureExpression
                            )
                    );

            return configureAST(methodCallExpression, ctx);
        }

        // e.g. 1 { }, 1.1 { }, (1 / 2) { }, m() { }, { -> ... } { }
        MethodCallExpression methodCallExpression =
                this.createCallMethodCallExpression(
                        baseExpr,
                        configureAST(
                                new ArgumentListExpression(closureExpression),
                                closureExpression)
                );

        return configureAST(methodCallExpression, ctx);
    }

    private Expression createDotExpression(final PathElementContext ctx, final Expression baseExpr, final Expression namePartExpr, final GenericsType[] genericsTypes, final boolean safe) {
        if (ctx.AT() != null) { // e.g. obj.@a  OR  obj?.@a
            return configureAST(new AttributeExpression(baseExpr, namePartExpr, safe), ctx);
        } else { // e.g. obj.p  OR  obj?.p
            PropertyExpression propertyExpression = new PropertyExpression(baseExpr, namePartExpr, safe);
            if (genericsTypes != null) {
                propertyExpression.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES, genericsTypes);
            }
            return configureAST(propertyExpression, ctx);
        }
    }

    private MethodCallExpression createCallMethodCallExpression(final Expression baseExpr, final Expression argumentsExpr) {
        return createCallMethodCallExpression(baseExpr, argumentsExpr, false);
    }

    private MethodCallExpression createCallMethodCallExpression(final Expression baseExpr, final Expression argumentsExpr, final boolean implicitThis) {
        MethodCallExpression methodCallExpression = new MethodCallExpression(baseExpr, CALL_STR, argumentsExpr);
        methodCallExpression.setImplicitThis(implicitThis);
        return methodCallExpression;
    }

    /**
     * Returns the explicit type arguments as {@link GenericsType}s. An absent context yields
     * {@code null}; otherwise each type in the list is wrapped as a generics type.
     */
    @Override
    public GenericsType[] visitNonWildcardTypeArguments(final NonWildcardTypeArgumentsContext ctx) {
        if (ctx == null) {
            return null;
        }

        return Arrays.stream(this.visitTypeList(ctx.typeList()))
                .map(this::createGenericsType)
                .toArray(GenericsType[]::new);
    }

    /**
     * Returns the {@link ClassNode}s of a type list. An absent context yields
     * {@link ClassNode#EMPTY_ARRAY}; otherwise each type is visited.
     */
    @Override
    public ClassNode[] visitTypeList(final TypeListContext ctx) {
        if (ctx == null) {
            return ClassNode.EMPTY_ARRAY;
        }

        List<? extends TypeContext> types = ctx.type();
        if (types.isEmpty()) {
            return ClassNode.EMPTY_ARRAY;
        }

        return types.stream()
                .map(this::visitType)
                .toArray(ClassNode[]::new);
    }

    /**
     * Returns the argument {@link Expression}. A comma with no argument is rejected. An absent
     * context yields an unpositioned empty {@link ArgumentListExpression}. An empty {@code ()}
     * yields an empty argument list positioned on {@code ctx}. Otherwise the enhanced argument
     * list is visited and positioned on {@code ctx}.
     */
    @Override
    public Expression visitArguments(final ArgumentsContext ctx) {
        if (ctx == null) {
            return new ArgumentListExpression();
        }
        EnhancedArgumentListInParContext enhancedArgs = ctx.enhancedArgumentListInPar();
        if (enhancedArgs == null) {
            TerminalNode comma = ctx.COMMA();
            if (comma != null) {
                throw createParsingFailedException("Expression expected", comma);
            }
            return configureAST(new ArgumentListExpression(), ctx); // authored `()`
        }

        return configureAST(this.visitEnhancedArgumentListInPar(enhancedArgs), ctx);
    }

    /**
     * Returns the argument {@link Expression}, or {@code null} when {@code ctx} is absent.
     * Positional arguments become an {@link ArgumentListExpression}. Named arguments alone
     * become a {@link TupleExpression} holding a {@link NamedArgumentListExpression}. A mix
     * becomes an argument list whose first expression is a {@link MapExpression} of the named
     * arguments. A duplicated named argument is rejected unless its key is parenthesized.
     */
    @Override
    public Expression visitEnhancedArgumentListInPar(final EnhancedArgumentListInParContext ctx) {
        if (ctx == null) {
            return null;
        }

        List<? extends EnhancedArgumentListElementContext> elements = ctx.enhancedArgumentListElement();
        if (elements.size() == 1) {
            Expression single = this.visitEnhancedArgumentListElement(elements.get(0));
            if (single instanceof MapEntryExpression mapEntryExpression) {
                List<MapEntryExpression> mapEntryList = new ArrayList<>(1);
                mapEntryList.add(mapEntryExpression);
                return createNamedArgumentTuple(mapEntryList, ctx);
            }
            return configureAST(new ArgumentListExpression(single), ctx);
        }

        List<Expression> expressionList = new ArrayList<>(elements.size());
        List<MapEntryExpression> mapEntryExpressionList = new ArrayList<>(0);

        elements.stream()
                .map(this::visitEnhancedArgumentListElement)
                .forEach(e -> {
                    if (e instanceof MapEntryExpression mapEntryExpression) {
                        if (!mapEntryExpressionList.isEmpty()) {
                            validateDuplicatedNamedParameter(mapEntryExpressionList, mapEntryExpression);
                        }
                        mapEntryExpressionList.add(mapEntryExpression);
                    } else {
                        expressionList.add(e);
                    }
                });

        if (mapEntryExpressionList.isEmpty()) { // e.g. arguments like  1, 2 OR  someArg, e -> e
            return configureAST(
                    new ArgumentListExpression(expressionList),
                    ctx);
        }

        if (expressionList.isEmpty()) { // e.g. arguments like  x: 1, y: 2
            return createNamedArgumentTuple(mapEntryExpressionList, ctx);
        }

        // e.g. arguments like x: 1, 'a', y: 2, 'b', z: 3
        ArgumentListExpression argumentListExpression = new ArgumentListExpression(expressionList);
        argumentListExpression.getExpressions().add(0, configureAST(new MapExpression(mapEntryExpressionList), ctx));
        return configureAST(argumentListExpression, ctx);
    }

    private static TupleExpression createNamedArgumentTuple(
            final List<MapEntryExpression> mapEntryExpressionList, final EnhancedArgumentListInParContext ctx) {
        return configureAST(
                new TupleExpression(
                        configureAST(
                                new NamedArgumentListExpression(mapEntryExpressionList),
                                ctx)),
                ctx);
    }

    private void validateDuplicatedNamedParameter(final List<MapEntryExpression> mapEntryExpressionList, final MapEntryExpression mapEntryExpression) {
        Expression keyExpression = mapEntryExpression.getKeyExpression();
        if (keyExpression == null || isInsideParentheses(keyExpression)) {
            return;
        }

        String parameterName = keyExpression.getText();
        boolean isDuplicatedNamedParameter = mapEntryExpressionList.stream()
                .anyMatch(m -> m.getKeyExpression().getText().equals(parameterName));
        if (isDuplicatedNamedParameter) {
            throw createParsingFailedException("Duplicated named parameter '" + parameterName + "' found", mapEntryExpression);
        }
    }

    /**
     * Returns one argument {@link Expression}, positioned on {@code ctx}: an expression-list
     * element, a lambda, or a map entry. Any other form is rejected.
     */
    @Override
    public Expression visitEnhancedArgumentListElement(final EnhancedArgumentListElementContext ctx) {
        ExpressionListElementContext exprElem = ctx.expressionListElement();
        if (exprElem != null) {
            return configureAST(this.visitExpressionListElement(exprElem), ctx);
        }

        StandardLambdaExpressionContext lambda = ctx.standardLambdaExpression();
        if (lambda != null) {
            return configureAST(this.visitStandardLambdaExpression(lambda), ctx);
        }

        MapEntryContext mapEntry = ctx.mapEntry();
        if (mapEntry != null) {
            return configureAST(this.visitMapEntry(mapEntry), ctx);
        }

        throw createParsingFailedException("Unsupported enhanced argument list element: " + ctx.getText(), ctx);
    }

    /**
     * Returns a {@link ConstantExpression} for the parsed string contents, marked as a string
     * and positioned on {@code ctx}. Quotation marks are stripped, multiline text loses carriage
     * returns, and escapes are decoded for the literal's slashy kind.
     */
    @Override
    public ConstantExpression visitStringLiteral(final StringLiteralContext ctx) {
        String text = parseStringLiteral(ctx.StringLiteral().getText());

        ConstantExpression constantExpression = new ConstantExpression(text);
        constantExpression.putNodeMetaData(IS_STRING, Boolean.TRUE);
        return configureAST(constantExpression, ctx);
    }

    private String parseStringLiteral(String text) {
        int slashyType = getSlashyType(text);
        boolean startsWithSlash = false;

        if (text.startsWith(TSQ_STR) || text.startsWith(TDQ_STR)) {
            text = StringUtils.removeCR(text); // remove CR in the multiline string

            text = StringUtils.trimQuotations(text, 3);
        } else if (text.startsWith(SQ_STR) || text.startsWith(DQ_STR) || (startsWithSlash = text.startsWith(SLASH_STR))) {
            if (startsWithSlash) { // the slashy string can span rows, so we have to remove CR for it
                text = StringUtils.removeCR(text); // remove CR in the multiline string
            }

            text = StringUtils.trimQuotations(text, 1);
        } else if (text.startsWith(DOLLAR_SLASH_STR)) {
            text = StringUtils.removeCR(text);

            text = StringUtils.trimQuotations(text, 2);
        }

        //handle escapes.
        return StringUtils.replaceEscapes(text, slashyType);
    }

    private int getSlashyType(final String text) {
        return text.startsWith(SLASH_STR) ? StringUtils.SLASHY :
                    text.startsWith(DOLLAR_SLASH_STR) ? StringUtils.DOLLAR_SLASHY : StringUtils.NONE_SLASHY;
    }

    /**
     * Returns the index token (the bracket or the safe-index symbol) paired with the index
     * {@link Expression}. One element is that expression, unless it is a spread, in which case
     * it is an unwrapped one-element list. Several elements become a wrapped
     * {@link ListExpression} positioned on {@code ctx}.
     */
    @Override
    public Tuple2<Token, Expression> visitIndexPropertyArgs(final IndexPropertyArgsContext ctx) {
        List<Expression> expressionList = this.visitExpressionList(ctx.expressionList());
        Token token = (ctx.LBRACK() == null
                            ? ctx.SAFE_INDEX()
                            : ctx.LBRACK()).getSymbol();

        if (expressionList.size() == 1) {
            Expression expr = expressionList.get(0);

            Expression indexExpr;
            if (expr instanceof SpreadExpression) { // e.g. a[*[1, 2]]
                ListExpression listExpression = new ListExpression(expressionList);
                listExpression.setWrapped(false);

                indexExpr = configureAST(listExpression, ctx);
            } else { // e.g. a[1]
                indexExpr = expr;
            }

            return tuple(token, indexExpr);
        }

        // e.g. a[1, 2]
        ListExpression listExpression = new ListExpression(expressionList);
        listExpression.setWrapped(true);

        return tuple(token, configureAST(listExpression, ctx));
    }

    /**
     * Returns the {@link MapEntryExpression}s of a named bracket argument by delegating to
     * {@link #visitMapEntryList}.
     */
    @Override
    public List<MapEntryExpression> visitNamedPropertyArgs(final NamedPropertyArgsContext ctx) {
        return this.visitMapEntryList(ctx.mapEntryList());
    }

    /**
     * Returns the name {@link Expression}, positioned on {@code ctx}. An identifier or a keyword
     * becomes a {@link ConstantExpression} of its text, a string literal is parsed as a string,
     * and a dynamic member name is visited as one. Any other form is rejected.
     */
    @Override
    public Expression visitNamePart(final NamePartContext ctx) {
        if (asBoolean(ctx.identifier())) {
            return configureAST(new ConstantExpression(this.visitIdentifier(ctx.identifier())), ctx);
        } else if (asBoolean(ctx.stringLiteral())) {
            return configureAST(this.visitStringLiteral(ctx.stringLiteral()), ctx);
        } else if (asBoolean(ctx.dynamicMemberName())) {
            return configureAST(this.visitDynamicMemberName(ctx.dynamicMemberName()), ctx);
        } else if (asBoolean(ctx.keywords())) {
            return configureAST(new ConstantExpression(ctx.keywords().getText()), ctx);
        }

        throw createParsingFailedException("Unsupported name part: " + ctx.getText(), ctx);
    }

    /**
     * Returns the dynamic member {@link Expression}, positioned on {@code ctx}: a parenthesized
     * expression or a gstring. Any other form is rejected.
     */
    @Override
    public Expression visitDynamicMemberName(final DynamicMemberNameContext ctx) {
        if (asBoolean(ctx.parExpression())) {
            return configureAST(this.visitParExpression(ctx.parExpression()), ctx);
        } else if (asBoolean(ctx.gstring())) {
            return configureAST(this.visitGstring(ctx.gstring()), ctx);
        }

        throw createParsingFailedException("Unsupported dynamic member name: " + ctx.getText(), ctx);
    }

    /**
     * Returns the path {@link Expression}, or a {@link PostfixExpression} when an operator is
     * present. Inside an assertion the postfix node is positioned on the operator token;
     * otherwise it is positioned on {@code ctx}.
     */
    @Override
    public Expression visitPostfixExpression(final PostfixExpressionContext ctx) {
        Expression pathExpr = this.visitPathExpression(ctx.pathExpression());

        if (asBoolean(ctx.op)) {
            PostfixExpression postfixExpression = new PostfixExpression(pathExpr, createGroovyToken(ctx.op));

            if (visitingAssertStatementCount > 0) {
                // powerassert requires different column for values, so we have to copy the location of op
                return configureAST(postfixExpression, ctx.op);
            } else {
                return configureAST(postfixExpression, ctx);
            }
        }

        return configureAST(pathExpr, ctx);
    }

    /**
     * Builds a {@link NotExpression} for {@code !} or a {@link BitwiseNegationExpression} for
     * {@code ~}, positioned on {@code ctx}. When the operand is a repaired parenthesized-name
     * {@code +} or {@code -} that is not itself parenthesized, only that binary's leading
     * operand is wrapped and the binary is returned.
     */
    @Override
    public Expression visitUnaryNotExprAlt(final UnaryNotExprAltContext ctx) {
        Expression expression = (Expression) this.visit(ctx.expression());

        // GROOVY-10355: the unary operator applies to the leading operand of a repaired
        // "(name) +/- x" binary, not to the whole binary
        if (isRepairedParenNameBinary(expression) && !isInsideParentheses(expression)) {
            BinaryExpression repaired = (BinaryExpression) expression;
            Expression leading = repaired.getLeftExpression();
            Expression wrapped = asBoolean(ctx.NOT())
                    ? new NotExpression(leading)
                    : new BitwiseNegationExpression(leading);
            repaired.setLeftExpression(configureAST(wrapped, ctx, leading));
            return configureAST(repaired, ctx);
        }

        if (asBoolean(ctx.NOT())) {
            return configureAST(new NotExpression(expression), ctx);
        }

        if (asBoolean(ctx.BITNOT())) {
            return configureAST(new BitwiseNegationExpression(expression), ctx);
        }

        throw createParsingFailedException("Unsupported unary expression: " + ctx.getText(), ctx);
    }

    /**
     * Builds the cast {@link Expression}, including the parenthesized-name repairs. A bare name
     * whose final segment does not start with an uppercase letter, followed by unary {@code +}
     * or {@code -}, becomes a binary expression marked as a repaired parenthesized-name binary.
     * A bare name followed by {@code in} and a list or map subscript is rebuilt as a binary
     * {@code in} when that shape matches.
     * <p>
     * {@code super} as the operand is rejected. An operand that is the identifier {@code in} or
     * {@code as} becomes a {@link CastExpression} marked so the command-expression visitor can
     * restore the binary reading. A repaired parenthesized-name binary is cast on its leading
     * operand only. Any other operand becomes a {@link CastExpression}, and an ambiguous operand
     * (a unary sign, a prefix, a list, a map, a closure, a method call, or a parenthesized
     * expression) stores a resolve hint on the cast.
     * </p>
     */
    @Override
    public Expression visitCastExprAlt(final CastExprAltContext ctx) {
        String bareName = this.bareCastTypeName(ctx.castParExpression());

        // GROOVY-10355: "(name) + x" / "(name) - x" — class names start with an uppercase letter
        // by convention, so a bare name whose final segment starts any other way ("foo", "_foo",
        // "$foo") reads as a value, and we build the binary expression the syntax visually
        // suggests instead of a cast of a unary expression
        if (bareName != null && hasValueConventionFinalSegment(bareName) && ctx.expression() instanceof UnaryAddExprAltContext) {
            UnaryAddExprAltContext uctx = (UnaryAddExprAltContext) ctx.expression();
            int opType = uctx.op.getType();
            if (ADD == opType || SUB == opType) {
                Expression left = this.createParenNameExpression(bareName, ctx.castParExpression());
                Expression right = (Expression) this.visit(uctx.expression());
                Expression repaired = this.combineRebalancing(left, this.createGroovyToken(uctx.op), right, opType);
                repaired.putNodeMetaData(REPAIRED_PAREN_NAME_BINARY, Boolean.TRUE);
                return configureAST(repaired, ctx);
            }
        }

        // GROOVY-10355: "(name) in [x, y]" / "(name) in [k: v]" — the collection literal is
        // captured as a subscript on the keyword identifier; restore the binary reading
        if (bareName != null) {
            Expression subscriptRepair = this.tryRepairKeywordCastSubscript(bareName, ctx);
            if (subscriptRepair != null) {
                return subscriptRepair;
            }
        }

        Expression expr = (Expression) this.visit(ctx.expression());
        if (expr instanceof VariableExpression && ((VariableExpression) expr).isSuperExpression()) {
            throw this.createParsingFailedException("Cannot cast or coerce `super`", ctx); // GROOVY-9391
        }
        ClassNode type = this.visitCastParExpression(ctx.castParExpression());

        // GROOVY-10355: "(name) in x" / "(name) as T" — the binary-only keyword is captured as the
        // cast operand identifier; mark it so visitCommandExpression can restore the binary reading
        if (bareName != null && expr instanceof VariableExpression) {
            String operandName = ((VariableExpression) expr).getName();
            if ("in".equals(operandName) || "as".equals(operandName)) {
                CastExpression keywordCast = new CastExpression(type, expr);
                keywordCast.putNodeMetaData(CAST_OF_BINARY_KEYWORD, operandName);
                return configureAST(keywordCast, ctx);
            }
        }

        // GROOVY-10355: "(int)(name) + 10" — the operand was repaired to a binary expression, so
        // the cast applies to that expression's leftmost operand, not to the whole binary
        if (isRepairedParenNameBinary(expr) && !isInsideParentheses(expr)) {
            BinaryExpression repaired = (BinaryExpression) expr;
            Expression leading = repaired.getLeftExpression();
            repaired.setLeftExpression(configureAST(new CastExpression(type, leading), ctx, leading));
            return configureAST(repaired, ctx);
        }

        CastExpression cast = new CastExpression(type, expr);
        if (bareName != null && isAmbiguousCastOperand(expr)) {
            // GROOVY-10355: should the type fail to resolve, the error explains the shape. A map
            // literal is the one operand with no alternative value reading — a subscript may not
            // contain map entries either — so its hint states that instead of suggesting the
            // double-parentheses workaround, which for that shape only leads to the same dead end.
            String hint = expr instanceof MapExpression
                    ? "; '(" + bareName + ")' followed by a map literal is a coercion, which requires '" + bareName
                            + "' to be a class - map entries are not allowed in a plain subscript"
                    : "; '(" + bareName + ")' followed by an operand is parsed as a cast - if '" + bareName
                            + "' was meant as a value, wrap it in a second set of parentheses, e.g. ((" + bareName + "))";
            cast.putNodeMetaData(ResolveVisitor.CAST_RESOLVE_HINT, hint);
        }
        return configureAST(cast, ctx);
    }

    /**
     * The content of the parentheses when it is a bare, possibly-qualified class-or-variable
     * name — no primitives, generics, array dimensions, annotations or intersections.
     */
    private String bareCastTypeName(final CastParExpressionContext ctx) {
        String text = ctx.intersectionType().getText();
        if (!BARE_NAME_PATTERN.matcher(text).matches()) return null;
        if (ClassHelper.isPrimitiveType(ClassHelper.make(text))) return null;
        return text;
    }

    /** True when the final segment does not start with an uppercase letter, the class naming convention. */
    private static boolean hasValueConventionFinalSegment(final String name) {
        return !Character.isUpperCase(name.codePointAt(name.lastIndexOf('.') + 1));
    }

    private Expression createParenNameExpression(final String qualifiedName, final GroovyParserRuleContext ctx) {
        String[] parts = qualifiedName.split("\\.");
        Expression expression = new VariableExpression(parts[0]);
        for (int i = 1; i < parts.length; i += 1) {
            expression = new PropertyExpression(expression, parts[i]);
        }
        return configureAST(expression, ctx);
    }

    private static boolean isRepairedParenNameBinary(final Expression expression) {
        return expression instanceof BinaryExpression && expression.getNodeMetaData(REPAIRED_PAREN_NAME_BINARY) != null;
    }

    /**
     * Rebuilds {@code (name) in [x, y]} / {@code (name) in [k: v]} as a binary {@code in}
     * expression. The collection literal after {@code in} parses as a subscript on the
     * keyword identifier, so the literal is rebuilt from the subscript arguments (GROOVY-10355).
     */
    private Expression tryRepairKeywordCastSubscript(final String bareName, final CastExprAltContext ctx) {
        if (!(ctx.expression() instanceof PostfixExprAltContext)) return null;
        PostfixExpressionContext postfixCtx = ((PostfixExprAltContext) ctx.expression()).postfixExpression();
        if (postfixCtx.op != null) return null;
        PathExpressionContext pathCtx = postfixCtx.pathExpression();
        if (!(pathCtx.primary() instanceof IdentifierPrmrAltContext) || pathCtx.pathElement().size() != 1) return null;
        IdentifierPrmrAltContext identifierCtx = (IdentifierPrmrAltContext) pathCtx.primary();
        if (identifierCtx.typeArguments() != null || !"in".equals(identifierCtx.identifier().getText())) return null;

        PathElementContext elementCtx = pathCtx.pathElement(0);
        Expression right;
        if (elementCtx.indexPropertyArgs() != null && elementCtx.indexPropertyArgs().LBRACK() != null) {
            IndexPropertyArgsContext indexCtx = elementCtx.indexPropertyArgs();
            List<Expression> elements = indexCtx.expressionList() == null
                    ? new ArrayList<>() : this.visitExpressionList(indexCtx.expressionList());
            right = configureAST(new ListExpression(elements), indexCtx);
        } else if (elementCtx.namedPropertyArgs() != null && elementCtx.namedPropertyArgs().LBRACK() != null) {
            NamedPropertyArgsContext namedCtx = elementCtx.namedPropertyArgs();
            right = configureAST(new MapExpression(this.visitNamedPropertyArgs(namedCtx)), namedCtx);
        } else {
            return null;
        }

        Expression left = this.createParenNameExpression(bareName, ctx.castParExpression());
        org.codehaus.groovy.syntax.Token inToken = new org.codehaus.groovy.syntax.Token(Types.KEYWORD_IN, "in",
                identifierCtx.getStart().getLine(), identifierCtx.getStart().getCharPositionInLine() + 1);
        return configureAST(new BinaryExpression(left, inToken, right), ctx);
    }

    /**
     * Composes {@code left op right} preserving textual left-to-right grouping when either operand
     * is a repaired "(name) +/- x" binary whose leading operand should bind with this operator first:
     * {@code L op (name +/- x)} becomes {@code (L op name) +/- x} when {@code op} binds at least as
     * tightly as +/-, and {@code (name +/- x) op R} becomes {@code name +/- (x op R)} when
     * {@code op} binds more tightly.
     */
    private Expression combineRebalancing(final Expression left, final org.codehaus.groovy.syntax.Token op, final Expression right, final int opType) {
        boolean atLeastAdditive = POWER == opType || MUL == opType || DIV == opType || MOD == opType || ADD == opType || SUB == opType;
        if (atLeastAdditive && isRepairedParenNameBinary(right) && !isInsideParentheses(right)) {
            BinaryExpression repaired = (BinaryExpression) right;
            repaired.setLeftExpression(this.combineRebalancing(left, op, repaired.getLeftExpression(), opType));
            return configureAST(repaired, repaired.getLeftExpression(), repaired.getRightExpression());
        }
        boolean tighterThanAdditive = POWER == opType || MUL == opType || DIV == opType || MOD == opType;
        if (tighterThanAdditive && isRepairedParenNameBinary(left) && !isInsideParentheses(left)) {
            BinaryExpression repaired = (BinaryExpression) left;
            repaired.setRightExpression(this.combineRebalancing(repaired.getRightExpression(), op, right, opType));
            return configureAST(repaired, repaired.getLeftExpression(), repaired.getRightExpression());
        }
        return configureAST(new BinaryExpression(left, op, right), left, right);
    }

    private boolean isAmbiguousCastOperand(final Expression expr) {
        return expr instanceof UnaryPlusExpression || expr instanceof UnaryMinusExpression
                || expr instanceof PrefixExpression || expr instanceof ListExpression
                || expr instanceof MapExpression || expr instanceof ClosureExpression
                || expr instanceof MethodCallExpression // e.g. "(x) in (y)" — a call of "in" on the cast
                || isInsideParentheses(expr);
    }

    /**
     * Returns the expression produced by {@code AsyncTransformHelper.buildAwaitCall} for an
     * unparenthesized {@code await}, positioned on {@code ctx}.
     *
     * @see #createAwaitCall(List, GroovyParserRuleContext)
     */
    @Override
    public Expression visitAwaitExprAlt(final AwaitExprAltContext ctx) {
        return createAwaitCall(ctx.expression(), ctx);
    }

    /**
     * Returns the expression produced by {@code AsyncTransformHelper.buildAwaitCall} for a
     * parenthesized {@code await}, positioned on {@code ctx}. As a primary, a following method
     * call, property or index applies to the awaited value.
     *
     * @see #createAwaitCall(List, GroovyParserRuleContext)
     */
    @Override
    public Expression visitAwaitPrmrAlt(final AwaitPrmrAltContext ctx) {
        return createAwaitCall(ctx.expression(), ctx);
    }

    /**
     * Returns the expression produced by {@code AsyncTransformHelper.buildAwaitCall}, positioned
     * on {@code ctx}. One operand is passed through. Several operands are passed as an
     * {@link ArgumentListExpression}.
     */
    private Expression createAwaitCall(final List<? extends ExpressionContext> exprCtxs, final GroovyParserRuleContext ctx) {
        if (exprCtxs.size() == 1) {
            Expression expr = (Expression) this.visit(exprCtxs.get(0));
            return configureAST(
                    AsyncTransformHelper.buildAwaitCall(expr),
                    ctx);
        }
        // Multi-arg: await(p1, p2, ..., pn) or await p1, p2, ..., pn
        List<Expression> exprs = exprCtxs.stream()
                                            .map(ec -> (Expression) this.visit(ec))
                                            .collect(Collectors.toList());
        return configureAST(
            AsyncTransformHelper.buildAwaitCall(new ArgumentListExpression(exprs)),
            ctx);
    }

    /**
     * Returns the expression produced by {@code AsyncTransformHelper.transformAsyncClosure},
     * positioned on {@code ctx}. {@code nextClosureIsAsync} is set before the closure or lambda
     * is visited, so that visit records the closure as the body of an {@code async} expression.
     */
    @Override
    public Expression visitAsyncClosureExprAlt(final AsyncClosureExprAltContext ctx) {
        nextClosureIsAsync = true;
        ClosureExpression closure = this.visitClosureOrLambdaExpression(ctx.closureOrLambdaExpression());
        return configureAST(AsyncTransformHelper.transformAsyncClosure(closure), ctx);
    }

    /**
     * Builds a power {@link BinaryExpression} ({@code **}). The operands go through
     * {@code createBinaryExpression}, which reassociates a repaired parenthesized-name {@code +}
     * or {@code -} so the textual left-to-right grouping is kept. When the expression is marked
     * as inside a conditional, the node is positioned on the operator token; otherwise the
     * position is the whole context.
     */
    @Override
    public BinaryExpression visitPowerExprAlt(final PowerExprAltContext ctx) {
        return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);
    }

    /**
     * Builds the unary {@link Expression} for {@code +}, {@code -}, {@code ++}, or {@code --}.
     * When the operand is a repaired parenthesized-name {@code +} or {@code -} that is not
     * itself parenthesized, only that binary's leading operand is wrapped.
     * <p>
     * Unary {@code +} on a non-string constant that is not parenthesized returns that constant,
     * positioned on {@code ctx}, instead of a {@link UnaryPlusExpression}. Unary {@code -} on
     * such a constant parses the negated integer or decimal text, clears
     * {@code numberFormatError} when that parse succeeds, and returns the resulting constant; a
     * missing original literal text is a failure. {@code ++} and {@code --} are a
     * {@link PrefixExpression}.
     * </p>
     */
    @Override
    public Expression visitUnaryAddExprAlt(final UnaryAddExprAltContext ctx) {
        Expression expression = (Expression) this.visit(ctx.expression());

        // GROOVY-10355: the unary operator applies to the leading operand of a repaired
        // "(name) +/- x" binary, not to the whole binary
        if (isRepairedParenNameBinary(expression) && !isInsideParentheses(expression)) {
            BinaryExpression repaired = (BinaryExpression) expression;
            Expression leading = repaired.getLeftExpression();
            Expression wrapped;
            switch (ctx.op.getType()) {
              case ADD: wrapped = new UnaryPlusExpression(leading); break;
              case SUB: wrapped = new UnaryMinusExpression(leading); break;
              default:  wrapped = new PrefixExpression(this.createGroovyToken(ctx.op), leading); break;
            }
            repaired.setLeftExpression(configureAST(wrapped, ctx, leading));
            return configureAST(repaired, ctx);
        }

        switch (ctx.op.getType()) {
          case ADD:
            if (this.isNonStringConstantOutsideParentheses(expression)) {
                return configureAST(expression, ctx);
            }
            return configureAST(new UnaryPlusExpression(expression), ctx);

          case SUB:
            if (this.isNonStringConstantOutsideParentheses(expression)) {
                ConstantExpression constantExpression = (ConstantExpression) expression;
                try {
                    String integerLiteralText = constantExpression.getNodeMetaData(INTEGER_LITERAL_TEXT);
                    if (integerLiteralText != null) {
                        ConstantExpression result = new ConstantExpression(Numbers.parseInteger(SUB_STR + integerLiteralText), true);
                        this.numberFormatError = null; // reset
                        return configureAST(result, ctx);
                    }

                    String floatingPointLiteralText = constantExpression.getNodeMetaData(FLOATING_POINT_LITERAL_TEXT);
                    if (floatingPointLiteralText != null) {
                        ConstantExpression result = new ConstantExpression(Numbers.parseDecimal(SUB_STR + floatingPointLiteralText), true);
                        this.numberFormatError = null; // reset
                        return configureAST(result, ctx);
                    }
                } catch (Exception e) {
                    throw this.createParsingFailedException(e.getMessage(), ctx);
                }
                throw new GroovyBugError("Failed to find the original number literal text: " + constantExpression.getText());
            }
            return configureAST(new UnaryMinusExpression(expression), ctx);

          case INC:
          case DEC:
            return configureAST(new PrefixExpression(this.createGroovyToken(ctx.op), expression), ctx);

          default:
            throw this.createParsingFailedException("Unsupported unary operation: " + ctx.getText(), ctx);
        }
    }

    private boolean isNonStringConstantOutsideParentheses(final Expression expression) {
        return expression instanceof ConstantExpression
                && !(((ConstantExpression) expression).getValue() instanceof String)
                && !isInsideParentheses(expression);
    }

    /**
     * Builds a multiplicative {@link BinaryExpression} ({@code *}, {@code /}, or {@code %}). The
     * operands go through {@code createBinaryExpression}, which reassociates a repaired
     * parenthesized-name {@code +} or {@code -} so the textual left-to-right grouping is kept.
     * When the expression is marked as inside a conditional, the node is positioned on the
     * operator token; otherwise the position is the whole context.
     */
    @Override
    public BinaryExpression visitMultiplicativeExprAlt(final MultiplicativeExprAltContext ctx) {
        return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);
    }

    /**
     * Builds an additive {@link BinaryExpression} ({@code +} or {@code -}). The operands go
     * through {@code createBinaryExpression}, which reassociates a repaired parenthesized-name
     * {@code +} or {@code -} so the textual left-to-right grouping is kept. When the expression
     * is marked as inside a conditional, the node is positioned on the operator token; otherwise
     * the position is the whole context.
     */
    @Override
    public BinaryExpression visitAdditiveExprAlt(final AdditiveExprAltContext ctx) {
        return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);
    }

    /**
     * Builds a shift or range {@link Expression}. A range operator becomes a
     * {@link RangeExpression} whose left endpoint is exclusive when the operator text starts
     * with {@code <} and whose right endpoint is exclusive when it ends with {@code <}.
     * <p>
     * {@code <<}, {@code >>}, and {@code >>>} become a {@link BinaryExpression} whose operator
     * text is the bracket repeated two or three times. When the expression is marked as inside a
     * conditional, that binary is positioned on the operator token; otherwise it is positioned
     * on {@code ctx}.
     * </p>
     */
    @Override
    public Expression visitShiftExprAlt(final ShiftExprAltContext ctx) {
        Expression left = (Expression) this.visit(ctx.left);
        Expression right = (Expression) this.visit(ctx.right);

        if (asBoolean(ctx.rangeOp)) {
            return configureAST(new RangeExpression(left, right, ctx.rangeOp.getText().startsWith("<"), ctx.rangeOp.getText().endsWith("<")), ctx);
        }

        org.codehaus.groovy.syntax.Token op;
        Token antlrToken;

        if (asBoolean(ctx.dlOp)) {
            op = this.createGroovyToken(ctx.dlOp, 2);
            antlrToken = ctx.dlOp;
        } else if (asBoolean(ctx.dgOp)) {
            op = this.createGroovyToken(ctx.dgOp, 2);
            antlrToken = ctx.dgOp;
        } else if (asBoolean(ctx.tgOp)) {
            op = this.createGroovyToken(ctx.tgOp, 3);
            antlrToken = ctx.tgOp;
        } else {
            throw createParsingFailedException("Unsupported shift expression: " + ctx.getText(), ctx);
        }

        BinaryExpression binaryExpression = new BinaryExpression(left, op, right);
        if (isTrue(ctx, IS_INSIDE_CONDITIONAL_EXPRESSION)) {
            return configureAST(binaryExpression, antlrToken);
        }

        return configureAST(binaryExpression, ctx);
    }

    /**
     * Builds the relational {@link Expression}. {@code as} is a coercion, and coercing
     * {@code super} is rejected. {@code instanceof} of a record pattern or a type with a binding
     * is a {@link PatternExpression}; otherwise it is a {@link BinaryExpression} whose right
     * side is the type as a class expression. The type context is marked as inside
     * {@code instanceof} before it is visited.
     * <p>
     * {@code !instanceof} of a pattern is a {@link NotExpression} around that pattern
     * expression. {@code !instanceof} of a type is a binary expression; a parenthesized
     * intersection on the right is rejected, and a parenthesized type is marked as inside
     * {@code instanceof} before it is visited. Comparisons and {@code in} / {@code !in} are
     * binary expressions built like the other arithmetic operators, including the conditional
     * source-position rule.
     * </p>
     */
    @Override
    public Expression visitRelationalExprAlt(final RelationalExprAltContext ctx) {
        switch (ctx.op.getType()) {
          case AS:
            Expression expr = (Expression) this.visit(ctx.left);
            if (expr instanceof VariableExpression && ((VariableExpression) expr).isSuperExpression()) {
                throw this.createParsingFailedException("Cannot cast or coerce `super`", ctx); // GROOVY-9391
            }
            Expression cast = CastExpression.asExpression(this.visitCoercionType(ctx.coercionType()), expr);
            return configureAST(
                    cast,
                    ctx);

          case INSTANCEOF:
            ctx.matchingType().putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
            if (isMatchingPattern(ctx.matchingType())) { // GEP-19, JEP 394
                return configureAST(
                        PatternExpression.instanceOf(
                                (Expression) this.visit(ctx.left),
                                this.buildMatchingPattern(ctx.matchingType())),
                        ctx);
            }
            return configureAST(
                    new BinaryExpression(
                            (Expression) this.visit(ctx.left),
                            this.createGroovyToken(ctx.op),
                            this.visitMatchingType(ctx.matchingType())),
                    ctx);

          case NOT_INSTANCEOF: {
            // GROOVY-12242: !instanceof Type name (JEP 394 pattern) via matchingType;
            // parenthesised (T) / rejected intersection (A & B) via castParExpression.
            NotInstanceofTypeContext nit = ctx.notInstanceofType();
            if (nit.matchingType() != null) {
                nit.matchingType().putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
                if (isMatchingPattern(nit.matchingType())) { // GEP-19, JEP 394: negation of the instanceof form
                    PatternExpression match = PatternExpression.instanceOf(
                            (Expression) this.visit(ctx.left),
                            this.buildMatchingPattern(nit.matchingType()));
                    return configureAST(new NotExpression(configureAST(match, ctx)), ctx);
                }
                return configureAST(
                        new BinaryExpression(
                                (Expression) this.visit(ctx.left),
                                this.createGroovyToken(ctx.op),
                                this.visitMatchingType(nit.matchingType())),
                        ctx);
            }
            CastParExpressionContext castCtx = nit.castParExpression();
            if (castCtx.intersectionType().type().size() > 1) {
                throw this.createParsingFailedException("Intersection types are not supported as the right-hand side of !instanceof", ctx);
            }
            // GROOVY-11998: mark the type context for the resolver (parameterized RHS)
            castCtx.intersectionType().type(0).putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
            ClassNode notInstType = this.visitCastParExpression(castCtx);
            return configureAST(
                    new BinaryExpression(
                            (Expression) this.visit(ctx.left),
                            this.createGroovyToken(ctx.op),
                            configureAST(new ClassExpression(notInstType), castCtx)),
                    ctx);
          }

          case GT:
          case GE:
          case LT:
          case LE:
          case IN:
          case NOT_IN:
            return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);

          default:
            throw this.createParsingFailedException("Unsupported relational expression: " + ctx.getText(), ctx);
        }
    }

    /**
     * Builds an equality {@link BinaryExpression} ({@code ==}, {@code !=}, {@code ===},
     * {@code !==}, or {@code <=>}). The operands are combined by
     * {@code createBinaryExpression}. No regrouping applies to this operator.
     * The source position is the whole context.
     */
    @Override
    public BinaryExpression visitEqualityExprAlt(final EqualityExprAltContext ctx) {
        return configureAST(
                this.createBinaryExpression(ctx.left, ctx.op, ctx.right),
                ctx);
    }

    /**
     * Builds a regex {@link BinaryExpression} ({@code =~} or {@code ==~}).
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. The source position is the whole context.
     */
    @Override
    public BinaryExpression visitRegexExprAlt(final RegexExprAltContext ctx) {
        return configureAST(
                this.createBinaryExpression(ctx.left, ctx.op, ctx.right),
                ctx);
    }

    /**
     * Builds a bitwise {@link BinaryExpression} for {@code &}.
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. When the expression is marked
     * as inside a conditional, the node is positioned on the operator token;
     * otherwise the position is the whole context.
     */
    @Override
    public BinaryExpression visitAndExprAlt(final AndExprAltContext ctx) {
        return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);
    }

    /**
     * Builds a bitwise {@link BinaryExpression} for {@code ^}.
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. When the expression is marked
     * as inside a conditional, the node is positioned on the operator token;
     * otherwise the position is the whole context.
     */
    @Override
    public BinaryExpression visitExclusiveOrExprAlt(final ExclusiveOrExprAltContext ctx) {
        return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);
    }

    /**
     * Builds a bitwise {@link BinaryExpression} for {@code |}.
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. When the expression is marked
     * as inside a conditional, the node is positioned on the operator token;
     * otherwise the position is the whole context.
     */
    @Override
    public BinaryExpression visitInclusiveOrExprAlt(final InclusiveOrExprAltContext ctx) {
        return this.createBinaryExpression(ctx.left, ctx.op, ctx.right, ctx);
    }

    /**
     * Builds a logical {@link BinaryExpression} for {@code &&}.
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. The source position is the whole context.
     */
    @Override
    public BinaryExpression visitLogicalAndExprAlt(final LogicalAndExprAltContext ctx) {
        return configureAST(
                this.createBinaryExpression(ctx.left, ctx.op, ctx.right),
                ctx);
    }

    /**
     * Builds a logical {@link BinaryExpression} for {@code ||}.
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. The source position is the whole context.
     */
    @Override
    public BinaryExpression visitLogicalOrExprAlt(final LogicalOrExprAltContext ctx) {
        return configureAST(
                this.createBinaryExpression(ctx.left, ctx.op, ctx.right),
                ctx);
    }

    /**
     * Builds an implication {@link BinaryExpression} for {@code ==>}.
     * The operands are combined by {@code createBinaryExpression}.
     * No regrouping applies to this operator. The source position is the whole context.
     */
    @Override
    public BinaryExpression visitImplicationExprAlt(final ImplicationExprAltContext ctx) {
        return configureAST(
                this.createBinaryExpression(ctx.left, ctx.op, ctx.right),
                ctx);
    }

    /**
     * Builds a conditional {@link Expression}. {@code ?:} and {@code ??} become an
     * {@link ElvisOperatorExpression}; the null-coalescing flag is set only for {@code ??}. The
     * false branch is marked as inside a conditional before it is visited.
     * <p>
     * A {@code ? :} expression is a {@link TernaryExpression} whose condition is a
     * {@link BooleanExpression}. Both the true and false branches are marked as inside a
     * conditional before they are visited, which makes a shift or arithmetic operator inside
     * them take the operator's source position.
     * </p>
     */
    @Override
    public Expression visitConditionalExprAlt(final ConditionalExprAltContext ctx) {
        ctx.fb.putNodeMetaData(IS_INSIDE_CONDITIONAL_EXPRESSION, Boolean.TRUE);

        if (asBoolean(ctx.ELVIS()) || asBoolean(ctx.NULL_COALESCE())) { // e.g. a == 6 ?: 0, retries ?? 3
            return configureAST(
                    new ElvisOperatorExpression((Expression) this.visit(ctx.con), (Expression) this.visit(ctx.fb), asBoolean(ctx.NULL_COALESCE())),
                    ctx);
        }

        ctx.tb.putNodeMetaData(IS_INSIDE_CONDITIONAL_EXPRESSION, Boolean.TRUE);

        return configureAST(
                new TernaryExpression(
                        configureAST(new BooleanExpression((Expression) this.visit(ctx.con)),
                                ctx.con),
                        (Expression) this.visit(ctx.tb),
                        (Expression) this.visit(ctx.fb)),
                ctx);
    }

    /**
     * Builds a multiple-assignment {@link BinaryExpression} positioned on {@code ctx}. The left
     * side is the tuple from {@link #visitVariableNames}. The right side is visited as a
     * statement and unwrapped to its expression.
     */
    @Override
    public BinaryExpression visitMultipleAssignmentExprAlt(final MultipleAssignmentExprAltContext ctx) {
        return configureAST(
                new BinaryExpression(
                        this.visitVariableNames(ctx.left),
                        this.createGroovyToken(ctx.op),
                        ((ExpressionStatement) this.visit(ctx.right)).getExpression()),
                ctx);
    }

    /**
     * Builds an assignment {@link BinaryExpression} positioned on {@code ctx}. A built-in type
     * name on the left is rejected. A variable wrapped in exactly one set of parentheses becomes
     * a one-element {@link TupleExpression}; deeper parentheses are rejected.
     * <p>
     * Any other left side must be a variable that is not parenthesized, a property, or an index
     * expression. The right side is the visited expression.
     * </p>
     */
    @Override
    public BinaryExpression visitAssignmentExprAlt(final AssignmentExprAltContext ctx) {
        Expression leftExpr = (Expression) this.visit(ctx.left);

        if (isBuiltInType(leftExpr)) { // e.g. `long = 1`, `long += 1`, `(long) = [1]`
            throw createParsingFailedException(reservedTypeNameMessage(leftExpr.getText()), ctx.left);
        }

        if (leftExpr instanceof VariableExpression
                && isInsideParentheses(leftExpr)) { // it is a special multiple assignment whose variable count is only one, e.g. (a) = [1]

            if (leftExpr.<Number>getNodeMetaData(INSIDE_PARENTHESES_LEVEL).intValue() > 1) {
                throw createParsingFailedException("Nested parenthesis is not allowed in multiple assignment, e.g. ((a)) = b", ctx);
            }

            return configureAST(
                    new BinaryExpression(
                            configureAST(new TupleExpression(leftExpr), ctx.left),
                            this.createGroovyToken(ctx.op),
                            (Expression) this.visit(ctx.right)),
                    ctx);
        }

        // the LHS expression should be a variable which is not inside any parentheses
        if (
                !(
                        (leftExpr instanceof VariableExpression
//                                && !(THIS_STR.equals(leftExpr.getText()) || SUPER_STR.equals(leftExpr.getText()))     // commented, e.g. this = value // this will be transformed to $this
                                && !isInsideParentheses(leftExpr)) // e.g. p = 123

                                || leftExpr instanceof PropertyExpression // e.g. obj.p = 123

                                || (leftExpr instanceof BinaryExpression
//                                && !(((BinaryExpression) leftExpr).getRightExpression() instanceof ListExpression)    // commented, e.g. list[1, 2] = [11, 12]
                                && Types.LEFT_SQUARE_BRACKET == ((BinaryExpression) leftExpr).getOperation().getType()) // e.g. map[a] = 123 OR map['a'] = 123 OR map["$a"] = 123
                )

            ) {

            throw createParsingFailedException("The left-hand side of an assignment must be a variable or a field", ctx);
        }

        return configureAST(
                new BinaryExpression(
                        leftExpr,
                        this.createGroovyToken(ctx.op),
                        (Expression) this.visit(ctx.right)),
                ctx);
    }

    // } expression ------------------------------------------------------------

    // primary { ---------------------------------------------------------------

    /**
     * Returns a primary {@link Expression} positioned on {@code ctx}. With type arguments the
     * identifier is a {@link ClassExpression} whose generics are those arguments. Without them
     * it is a {@link VariableExpression} of the identifier.
     */
    @Override
    public Expression visitIdentifierPrmrAlt(final IdentifierPrmrAltContext ctx) {
        if (asBoolean(ctx.typeArguments())) {
            ClassNode classNode = ClassHelper.make(ctx.identifier().getText());

            classNode.setGenericsTypes(
                    this.visitTypeArguments(ctx.typeArguments()));

            return configureAST(new ClassExpression(classNode), ctx);
        }

        return configureAST(new VariableExpression(this.visitIdentifier(ctx.identifier())), ctx);
    }

    /**
     * Returns the creator {@link Expression}, positioned on {@code ctx}. Explicit constructor
     * type arguments, when present, are stored on the creator context before
     * {@link #visitCreator} runs.
     */
    @Override
    public Expression visitNewPrmrAlt(final NewPrmrAltContext ctx) {
        if (asBoolean(ctx.nonWildcardTypeArguments())) {
            ctx.creator().putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES, this.visitNonWildcardTypeArguments(ctx.nonWildcardTypeArguments()));
        }
        return configureAST(this.visitCreator(ctx.creator()), ctx);
    }

    /**
     * Returns a {@link VariableExpression} of the {@code this} keyword, positioned on
     * {@code ctx}. Explicit type arguments, when present, are stored on that variable for a
     * later constructor call.
     */
    @Override
    public VariableExpression visitThisPrmrAlt(final ThisPrmrAltContext ctx) {
        VariableExpression varExpr = configureAST(new VariableExpression(ctx.THIS().getText()), ctx);
        if (asBoolean(ctx.nonWildcardTypeArguments())) {
            varExpr.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES, this.visitNonWildcardTypeArguments(ctx.nonWildcardTypeArguments()));
        }
        return varExpr;
    }

    /**
     * Returns a {@link VariableExpression} of the {@code super} keyword, positioned on
     * {@code ctx}. Explicit type arguments, when present, are stored on that variable for a
     * later constructor call.
     */
    @Override
    public VariableExpression visitSuperPrmrAlt(final SuperPrmrAltContext ctx) {
        VariableExpression varExpr = configureAST(new VariableExpression(ctx.SUPER().getText()), ctx);
        if (asBoolean(ctx.nonWildcardTypeArguments())) {
            varExpr.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES, this.visitNonWildcardTypeArguments(ctx.nonWildcardTypeArguments()));
        }
        return varExpr;
    }

    // } primary ---------------------------------------------------------------

    /**
     * Builds a creation {@link Expression} positioned on {@code ctx}. With arguments, the result
     * is a {@link ConstructorCallExpression}. An enclosing instance is inserted as the first
     * positional argument and is rejected for named arguments. When that instance is itself a
     * constructor call and the created name contains no dot, the created name is prefixed with
     * the instance's type name. An anonymous body is visited with the created type as its
     * superclass, recorded when the creation is inside a method, and the call is marked as using
     * an anonymous inner class. Constructor type arguments stored on {@code ctx} are set on the
     * call.
     * <p>
     * A sized array is an {@link ArrayExpression} of the given sizes, with an empty expression
     * for each unsized dimension, and dimension annotations are applied from the array type down
     * through its array components. An initializer form wraps the element type for the inner
     * dimensions, visits the initializer with that element type, and puts the outermost
     * dimension's annotations on the expression's array type.
     * </p>
     */
    @Override
    public Expression visitCreator(final CreatorContext ctx) {
        ClassNode classNode = this.visitCreatedName(ctx.createdName());

        if (asBoolean(ctx.arguments())) { // create instance of class
            Expression arguments = this.visitArguments(ctx.arguments());
            Expression enclosingInstanceExpression = ctx.getNodeMetaData(ENCLOSING_INSTANCE_EXPRESSION);
            GenericsType[] constructorGenerics = ctx.getNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES);

            if (enclosingInstanceExpression != null) {
                if (arguments instanceof ArgumentListExpression) {
                    ((ArgumentListExpression) arguments).getExpressions().add(0, enclosingInstanceExpression);
                } else if (arguments instanceof TupleExpression) {
                    throw createParsingFailedException("Creating instance of non-static class does not support named parameters", arguments);
                } else if (arguments instanceof NamedArgumentListExpression) {
                    throw createParsingFailedException("Unexpected arguments", arguments);
                } else {
                    throw createParsingFailedException("Unsupported arguments", arguments); // should never reach here
                }
                if (enclosingInstanceExpression instanceof ConstructorCallExpression && classNode.getName().indexOf('.') < 0) {
                    classNode.setName(enclosingInstanceExpression.getType().getName() + '.' + classNode.getName()); // GROOVY-8947
                }
            }

            if (asBoolean(ctx.anonymousInnerClassDeclaration())) {
                ctx.anonymousInnerClassDeclaration().putNodeMetaData(ANONYMOUS_INNER_CLASS_SUPER_CLASS, classNode);
                InnerClassNode anonymousInnerClassNode = this.visitAnonymousInnerClassDeclaration(ctx.anonymousInnerClassDeclaration());

                List<InnerClassNode> anonymousInnerClassList = anonymousInnerClassesDefinedInMethodStack.peek();
                if (anonymousInnerClassList != null) { // if the anonymous class is created in a script, no anonymousInnerClassList is available.
                    anonymousInnerClassList.add(anonymousInnerClassNode);
                }

                ConstructorCallExpression constructorCallExpression = new ConstructorCallExpression(anonymousInnerClassNode, arguments);
                constructorCallExpression.setUsingAnonymousInnerClass(true);
                if (constructorGenerics != null) {
                    constructorCallExpression.setGenericsTypes(constructorGenerics);
                }
                return configureAST(constructorCallExpression, ctx);
            }

            ConstructorCallExpression constructorCallExpression = new ConstructorCallExpression(classNode, arguments);
            if (constructorGenerics != null) {
                constructorCallExpression.setGenericsTypes(constructorGenerics);
            }
            return configureAST(constructorCallExpression, ctx);
        }

        if (asBoolean(ctx.dim1())) { // create array: new Type[n][]
            final int nDim = ctx.dim1().size() + ctx.dim0().size();
            List<Expression> sizeExpressions = new ArrayList<>(nDim);
            List<List<AnnotationNode>> typeAnnotations = new ArrayList<>(nDim);
            for (var dim : ctx.dim1()) {
                sizeExpressions.add((Expression) this.visit(dim.expression()));
                typeAnnotations.add(this.visitAnnotationsOpt(dim.annotationsOpt()));
            }
            for (var dim : ctx.dim0()) {
                sizeExpressions.add(ConstantExpression.EMPTY_EXPRESSION);
                typeAnnotations.add(this.visitAnnotationsOpt(dim.annotationsOpt()));
            }

            ArrayExpression arrayExpression = new ArrayExpression(classNode, null, sizeExpressions);
            ClassNode arrayType = arrayExpression.getType();
            int i = 0; // annotations apply to array then component(s)
            do { arrayType.addTypeAnnotations(typeAnnotations.get(i++));
            } while ((arrayType = arrayType.getComponentType()).isArray());
            return configureAST(arrayExpression, ctx);
        }

        if (asBoolean(ctx.dim0())) { // create array: new Type[][]{ ... }
            final int nDim = ctx.dim0().size();
            List<List<AnnotationNode>> typeAnnotations = new ArrayList<>(nDim);
            for (var dim : ctx.dim0()) typeAnnotations.add(this.visitAnnotationsOpt(dim.annotationsOpt()));

            ClassNode elementType = classNode;
            for (int i = nDim - 1; i > 0; i -= 1) {
                elementType = this.createArrayType(elementType);
                elementType.addTypeAnnotations(typeAnnotations.get(i));
            }

            var initializer = ctx.arrayInitializer();
            initializer.putNodeMetaData("elementType", elementType);
            List<Expression> initExpressions = this.visitArrayInitializer(initializer);

            ArrayExpression arrayExpression = new ArrayExpression(elementType, initExpressions);
            arrayExpression.getType().addTypeAnnotations(typeAnnotations.get(0));
            return configureAST(arrayExpression, ctx);
        }

        throw createParsingFailedException("Unsupported creator: " + ctx.getText(), ctx);
    }

    /**
     * Returns the created {@link ClassNode}, with the type annotations from {@code ctx} added. A
     * primitive name is visited as a primitive. Any other name is the parameterized class type
     * from {@code visitParameterizedClassType} (type arguments or a diamond, without forcing a
     * raw enclosing type). An unrecognised name is rejected.
     */
    @Override
    public ClassNode visitCreatedName(final CreatedNameContext ctx) {
        ClassNode classNode;
        if (asBoolean(ctx.primitiveType())) {
            classNode = configureAST(this.visitPrimitiveType(ctx.primitiveType()), ctx);
        } else {
            classNode = this.visitParameterizedClassType(ctx, false);
            if (classNode != null) {
                configureAST(classNode, ctx);
            }
        }
        if (classNode == null) {
            throw createParsingFailedException("Unsupported created name: " + ctx.getText(), ctx);
        }
        classNode.addTypeAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt())); // GROOVY-11178

        return classNode;
    }

    private static String nextAnonymousClassName(final ClassNode outerClass) {
        int anonymousClassCount = 0;
        for (Iterator<InnerClassNode> it = outerClass.getInnerClasses(); it.hasNext();) {
            InnerClassNode innerClass = it.next();
            if (innerClass.isAnonymous()) {
                anonymousClassCount += 1;
            }
        }

        return outerClass.getName() + "$" + (anonymousClassCount + 1);
    }

    /**
     * Builds the anonymous {@link InnerClassNode}. The superclass is the node stored on
     * {@code ctx}, and the outer class is the class being built or, at the top level, the script
     * class dummy. The generated name is the outer name plus the next anonymous index.
     * <p>
     * An enum-constant body ({@code ctx.t} of {@code 1}) is an {@link EnumConstantClassNode};
     * any other body is an {@link InnerClassNode} of the superclass. The class is anonymous,
     * does not use generics, and is pushed while its body is visited. When that leaves the class
     * stack empty, the anonymous class is appended to the module's class list.
     * </p>
     */
    @Override
    public InnerClassNode visitAnonymousInnerClassDeclaration(final AnonymousInnerClassDeclarationContext ctx) {
        ClassNode superClass = Objects.requireNonNull(ctx.getNodeMetaData(ANONYMOUS_INNER_CLASS_SUPER_CLASS), "superClass should not be null");
        ClassNode outerClass = this.classNodeStack.peek();
        if (outerClass == null) outerClass = this.moduleNode.getScriptClassDummy();
        String innerClassName = nextAnonymousClassName(outerClass);

        InnerClassNode anonymousInnerClass;
        if (ctx.t == 1) {
            anonymousInnerClass = new EnumConstantClassNode(outerClass, innerClassName, superClass.getPlainNodeReference());
        } else {
            anonymousInnerClass = new InnerClassNode(outerClass, innerClassName, 0, superClass);
        }

        anonymousInnerClass.setAnonymous(true);
        anonymousInnerClass.setUsingGenerics(false);
        anonymousInnerClass.putNodeMetaData(CLASS_NAME, innerClassName);
        configureAST(anonymousInnerClass, ctx);

        this.classNodeStack.push(anonymousInnerClass);
        this.visitClassBody(ctx.classBody(), anonymousInnerClass);
        this.classNodeStack.pop();

        if (this.classNodeStack.isEmpty())
            this.addToClassNodeList(anonymousInnerClass);

        return anonymousInnerClass;
    }

    /**
     * Returns the initializer {@link Expression}s. An absent context yields an empty list.
     * {@code visitingArrayInitializerCount} is raised for the walk, so a command chain inside
     * the initializer is rejected, and lowered afterwards.
     * <p>
     * A nested initializer becomes an {@link ArrayExpression} of the component type, and that
     * expression's type is then set to the enclosing element type. A variable-initializer child
     * is visited as one; other children are skipped.
     * </p>
     */
    @Override
    public List<Expression> visitArrayInitializer(final ArrayInitializerContext ctx) {
        if (!asBoolean(ctx)) {
            return Collections.emptyList();
        }

        ClassNode elementType = ctx.getNodeMetaData("elementType");
        try {
            visitingArrayInitializerCount += 1;
            var initExpressions = new ArrayList<Expression>();
            for (int i = 0; i < ctx.getChildCount(); i += 1) {
                var c = ctx.getChild(i);
                if (c instanceof ArrayInitializerContext arrayInitializer) {
                    ClassNode subType = elementType.getComponentType();
                    //if (subType == null) produce closure or throw exception
                    arrayInitializer.putNodeMetaData("elementType", subType);
                    var arrayExpression = configureAST(new ArrayExpression(subType,
                            this.visitArrayInitializer(arrayInitializer)), arrayInitializer);
                    arrayExpression.setType(elementType);
                    initExpressions.add(arrayExpression);
                } else if (c instanceof VariableInitializerContext) {
                    initExpressions.add(this.visitVariableInitializer((VariableInitializerContext) c));
                }
            }
            return initExpressions;
        } finally {
            visitingArrayInitializerCount -= 1;
        }
    }

    /**
     * Builds a {@link MapExpression} from {@link #visitMapEntryList}, positioned on {@code ctx}.
     */
    @Override
    public MapExpression visitMap(final MapContext ctx) {
        return configureAST(
                new MapExpression(this.visitMapEntryList(ctx.mapEntryList())),
                ctx);
    }

    /**
     * Returns the {@link MapEntryExpression}s. An absent context yields an empty list; otherwise
     * each map entry is visited.
     */
    @Override
    public List<MapEntryExpression> visitMapEntryList(final MapEntryListContext ctx) {
        if (ctx == null) {
            return Collections.emptyList();
        }

        return mapToList(ctx.mapEntry(), this::visitMapEntry);
    }

    /**
     * Builds a {@link MapEntryExpression} positioned on {@code ctx}. A {@code *} key is a
     * {@link SpreadMapExpression} of the value. Otherwise the key is {@link #visitMapEntryLabel}
     * and the value is the enhanced expression.
     */
    @Override
    public MapEntryExpression visitMapEntry(final MapEntryContext ctx) {
        Expression valueExpr = this.visitEnhancedExpression(ctx.enhancedExpression());
        if (ctx.MUL() != null) {
            return configureAST(
                    new MapEntryExpression(configureAST(new SpreadMapExpression(valueExpr), ctx), valueExpr),
                    ctx);
        }

        MapEntryLabelContext label = ctx.mapEntryLabel();
        if (label != null) {
            return configureAST(
                    new MapEntryExpression(this.visitMapEntryLabel(label), valueExpr),
                    ctx);
        }

        throw createParsingFailedException("Unsupported map entry: " + ctx.getText(), ctx);
    }

    /**
     * Returns the key {@link Expression}, positioned on {@code ctx}. A keyword is a constant of
     * its text. A primary is visited, and a {@link VariableExpression} that is not parenthesized
     * is replaced by a {@link ConstantExpression} of its name, so a bare map key is a constant.
     */
    @Override
    public Expression visitMapEntryLabel(final MapEntryLabelContext ctx) {
        KeywordsContext keywords = ctx.keywords();
        if (keywords != null) {
            return configureAST(this.visitKeywords(keywords), ctx);
        }
        PrimaryContext primary = ctx.primary();
        if (primary != null) {
            Expression expression = (Expression) this.visit(primary);

            // if the key is variable and not inside parentheses, convert it to a constant, e.g. [a:1, b:2]
            if (expression instanceof VariableExpression && !isInsideParentheses(expression)) {
                expression =
                        configureAST(
                                new ConstantExpression(((VariableExpression) expression).getName()),
                                expression);
            }

            return configureAST(expression, ctx);
        }

        throw createParsingFailedException("Unsupported map entry label: " + ctx.getText(), ctx);
    }

    /**
     * Returns a {@link ConstantExpression} of the keyword text, positioned on {@code ctx}.
     */
    @Override
    public ConstantExpression visitKeywords(final KeywordsContext ctx) {
        return configureAST(new ConstantExpression(ctx.getText()), ctx);
    }

    /**
     * Returns a {@link VariableExpression} of {@code void} or a built-in primitive, marked as a
     * built-in type and positioned on {@code ctx}. Any other form is rejected.
     */
    @Override
    public VariableExpression visitBuiltInType(final BuiltInTypeContext ctx) {
        TerminalNode typeNode = ctx.BuiltInPrimitiveType();
        if (typeNode == null) {
            typeNode = ctx.VOID();
        }
        if (typeNode == null) {
            throw createParsingFailedException("Unsupported built-in type: " + ctx, ctx);
        }

        final VariableExpression variableExpression = new VariableExpression(typeNode.getText());
        variableExpression.setNodeMetaData(IS_BUILT_IN_TYPE, Boolean.TRUE);
        return configureAST(variableExpression, ctx);
    }

    /**
     * Builds a {@link ListExpression} from the expression list, positioned on {@code ctx}. A
     * comma in an otherwise empty list is rejected.
     */
    @Override
    public ListExpression visitList(final ListContext ctx) {
        ExpressionListContext expressionList = ctx.expressionList();
        if (expressionList == null && ctx.COMMA() != null) {
            throw createParsingFailedException("Empty list constructor should not contain any comma(,)", ctx.COMMA());
        }

        return configureAST(
                new ListExpression(
                        this.visitExpressionList(expressionList)),
                ctx);
    }

    /**
     * Returns the list's {@link Expression}s. An absent context yields an empty list; otherwise
     * each element is visited.
     */
    @Override
    public List<Expression> visitExpressionList(final ExpressionListContext ctx) {
        if (ctx == null) {
            return Collections.emptyList();
        }

        return mapToList(ctx.expressionListElement(), this::visitExpressionListElement);
    }

    /**
     * Returns one list {@link Expression}, positioned on {@code ctx}. A command call with
     * implicit {@code this} whose name is a primitive or starts with an uppercase letter is
     * rejected as a method declaration. A {@code *} wraps the expression in a
     * {@link SpreadExpression} when spreading is allowed here, and is rejected otherwise.
     */
    @Override
    public Expression visitExpressionListElement(final ExpressionListElementContext ctx) {
        Expression expression = (Expression) this.visit(ctx.expression());

        validateExpressionListElement(ctx, expression);

        TerminalNode mul = ctx.MUL();
        if (mul != null) {
            if (!ctx.canSpread) {
                throw createParsingFailedException("spread operator is not allowed here", mul);
            }

            return configureAST(new SpreadExpression(expression), ctx);
        }

        return configureAST(expression, ctx);
    }

    private void validateExpressionListElement(final ExpressionListElementContext ctx, final Expression expression) {
        if (expression instanceof MethodCallExpression methodCallExpression && isTrue(expression, IS_COMMAND_EXPRESSION)) {
            // statements like `foo(String a)` is invalid
            String methodName = methodCallExpression.getMethodAsString();
            if (methodCallExpression.isImplicitThis() && Character.isUpperCase(methodName.codePointAt(0)) || isPrimitiveType(methodName)) {
                throw createParsingFailedException("Invalid method declaration; a return type or 'def' is required", ctx);
            }
        }
    }

    // literal { ---------------------------------------------------------------

    /**
     * Returns a numeric {@link ConstantExpression} for the integer literal, remembering the
     * original text. A parse failure is stored in {@code numberFormatError} and the constant's
     * value is left null; the failure is reported later from the compilation unit. The constant
     * is positioned on {@code ctx}.
     */
    @Override
    public ConstantExpression visitIntegerLiteralAlt(final IntegerLiteralAltContext ctx) {
        String text = ctx.IntegerLiteral().getText();
        Number num = null;
        try {
            num = Numbers.parseInteger(text);
        } catch (Exception e) {
            this.numberFormatError = tuple(ctx, e);
        }

        ConstantExpression constantExpression = new ConstantExpression(num, true);
        constantExpression.putNodeMetaData(INTEGER_LITERAL_TEXT, text);
        constantExpression.putNodeMetaData(IS_NUMERIC, Boolean.TRUE);
        return configureAST(constantExpression, ctx);
    }

    /**
     * Returns a numeric {@link ConstantExpression} for the floating-point literal, remembering
     * the original text. A parse failure is stored in {@code numberFormatError} and the
     * constant's value is left null; the failure is reported later from the compilation unit.
     * The constant is positioned on {@code ctx}.
     */
    @Override
    public ConstantExpression visitFloatingPointLiteralAlt(final FloatingPointLiteralAltContext ctx) {
        String text = ctx.FloatingPointLiteral().getText();
        Number num = null;
        try {
            num = Numbers.parseDecimal(text);
        } catch (Exception e) {
            this.numberFormatError = tuple(ctx, e);
        }

        ConstantExpression constantExpression = new ConstantExpression(num, true);
        constantExpression.putNodeMetaData(FLOATING_POINT_LITERAL_TEXT, text);
        constantExpression.putNodeMetaData(IS_NUMERIC, Boolean.TRUE);
        return configureAST(constantExpression, ctx);
    }

    /**
     * Returns a {@link ConstantExpression} for {@code true} or {@code false}, positioned on
     * {@code ctx}.
     */
    @Override
    public ConstantExpression visitBooleanLiteralAlt(final BooleanLiteralAltContext ctx) {
        return configureAST(new ConstantExpression("true".equals(ctx.BooleanLiteral().getText()), true), ctx);
    }

    /**
     * Returns a {@link ConstantExpression} whose value is null, positioned on {@code ctx}.
     */
    @Override
    public ConstantExpression visitNullLiteralAlt(final NullLiteralAltContext ctx) {
        return configureAST(new ConstantExpression(null), ctx);
    }

    // } literal ---------------------------------------------------------------

    // gstring { ---------------------------------------------------------------

    /**
     * Builds a {@link GStringExpression} positioned on {@code ctx}. The begin, each part, and
     * the end are parsed as string constants by restoring the opening quotation around each
     * fragment. The values are the visited gstring values.
     * <p>
     * The verbatim text interleaves those strings and values. A variable value is appended as
     * {@code $name}; any other value is appended inside braces after {@code $}. An empty value
     * is skipped.
     * </p>
     */
    @Override
    public GStringExpression visitGstring(final GstringContext ctx) {
        TerminalNode beginNode = ctx.GStringBegin();
        TerminalNode endNode = ctx.GStringEnd();
        List<? extends TerminalNode> partNodes = ctx.GStringPart();
        List<? extends GstringValueContext> valueContexts = ctx.gstringValue();

        final List<ConstantExpression> stringLiteralList = new ArrayList<>(partNodes.size() + 2);
        final String begin = beginNode.getText();
        final String beginQuotation = beginQuotation(begin);
        final int quotationLength = beginQuotation.length();
        final int slashyType = getSlashyType(beginQuotation);
        final boolean multiline = TDQ_STR.equals(beginQuotation) || slashyType != StringUtils.NONE_SLASHY;

        stringLiteralList.add(createGStringLiteral(beginNode, begin, quotationLength, 1, multiline, slashyType));

        if (partNodes.size() == 1) {
            TerminalNode part = partNodes.get(0);
            stringLiteralList.add(createGStringLiteral(part, part.getText(), 0, 1, multiline, slashyType));
        } else if (!partNodes.isEmpty()) {
            partNodes.stream()
                    .map(e -> createGStringLiteral(e, e.getText(), 0, 1, multiline, slashyType))
                    .forEach(stringLiteralList::add);
        }

        stringLiteralList.add(createGStringLiteral(endNode, endNode.getText(), 0, quotationLength, multiline, slashyType));

        List<Expression> values = mapToList(valueContexts, this::visitGstringValue);

        int valueCount = values.size();
        int estimatedLength = Math.max(16, ctx.getStop().getStopIndex() - ctx.getStart().getStartIndex() + 1);
        StringBuilder verbatimText = new StringBuilder(estimatedLength);
        for (int i = 0, n = stringLiteralList.size(); i < n; i += 1) {
            verbatimText.append(stringLiteralList.get(i).getValue());

            if (i == valueCount) {
                continue;
            }

            Expression value = values.get(i);
            if (value == null) {
                continue;
            }

            boolean isVariableExpression = value instanceof VariableExpression;
            verbatimText.append(DOLLAR_STR);
            if (!isVariableExpression) verbatimText.append('{');
            verbatimText.append(value.getText());
            if (!isVariableExpression) verbatimText.append('}');
        }

        return configureAST(new GStringExpression(verbatimText.toString(), stringLiteralList, values), ctx);
    }

    private static ConstantExpression createGStringLiteral(
            final TerminalNode node, final String text, final int startOffset, final int endTrim,
            final boolean multiline, final int slashyType) {
        return configureAST(
                new ConstantExpression(parseGStringSegment(text.substring(startOffset, text.length() - endTrim), multiline, slashyType)),
                node);
    }

    private static boolean hasArrow(final GstringValueContext e) {
        return e.closure().ARROW() != null;
    }

    private static String parseGStringSegment(String body, final boolean multiline, final int slashyType) {
        if (multiline) {
            body = StringUtils.removeCR(body);
        }
        return StringUtils.replaceEscapes(body, slashyType);
    }

    private static String beginQuotation(final String text) {
        if (text.startsWith(TDQ_STR)) {
            return TDQ_STR;
        } else if (text.startsWith(DQ_STR)) {
            return DQ_STR;
        } else if (text.startsWith(SLASH_STR)) {
            return SLASH_STR;
        } else if (text.startsWith(DOLLAR_SLASH_STR)) {
            return DOLLAR_SLASH_STR;
        } else {
            return String.valueOf(text.charAt(0));
        }
    }

    /**
     * Returns one gstring value {@link Expression}. A path is visited as a gstring path.
     * <p>
     * A closure with no arrow contributes its single expression when the body is one expression
     * statement that is not a declaration, a null constant when the body is empty, and otherwise
     * a {@code call} of the closure with implicit {@code this}. A closure that has an arrow is
     * returned as the closure.
     * </p>
     */
    @Override
    public Expression visitGstringValue(final GstringValueContext ctx) {
        GstringPathContext gstringPath = ctx.gstringPath();
        if (gstringPath != null) {
            return configureAST(this.visitGstringPath(gstringPath), ctx);
        }

        ClosureContext closureCtx = ctx.closure();
        if (closureCtx != null) {
            ClosureExpression closureExpression = this.visitClosure(closureCtx);
            if (!hasArrow(ctx)) {
                List<Statement> statementList = ((BlockStatement) closureExpression.getCode()).getStatements();
                int size = statementList.size();
                if (1 == size) {
                    Statement statement = statementList.get(0);
                    if (statement instanceof ExpressionStatement) {
                        Expression expression = ((ExpressionStatement) statement).getExpression();
                        if (!(expression instanceof DeclarationExpression)) {
                            return expression;
                        }
                    }
                } else if (0 == size) { // e.g. "${}"
                    return configureAST(new ConstantExpression(null), ctx);
                }

                return configureAST(this.createCallMethodCallExpression(closureExpression, new ArgumentListExpression(), true), ctx);
            }

            return configureAST(closureExpression, ctx);
        }

        throw createParsingFailedException("Unsupported gstring value: " + ctx.getText(), ctx);
    }

    /**
     * Returns the {@link Expression} for a {@code $name} or {@code $name.prop} path, positioned
     * on {@code ctx}. The identifier is a {@link VariableExpression}. Each following path part,
     * with its leading character removed, becomes a constant property folded onto that variable.
     */
    @Override
    public Expression visitGstringPath(final GstringPathContext ctx) {
        IdentifierContext identifier = ctx.identifier();
        VariableExpression variableExpression = new VariableExpression(this.visitIdentifier(identifier));

        List<? extends TerminalNode> pathParts = ctx.GStringPathPart();
        if (!pathParts.isEmpty()) {
            Expression propertyExpression = pathParts.stream()
                    .map(e -> configureAST((Expression) new ConstantExpression(e.getText().substring(1)), e))
                    .reduce(configureAST(variableExpression, identifier), (r, e) -> configureAST(new PropertyExpression(r, e), e));

            return configureAST(propertyExpression, ctx);
        }

        return configureAST(variableExpression, ctx);
    }

    // } gstring ---------------------------------------------------------------

    /**
     * Builds a {@link LambdaExpression} positioned on {@code ctx}. The lambda is pushed as a
     * switch and closure frame, and {@code nextClosureIsAsync} is recorded on that frame and
     * then cleared, so a nested closure is not itself async. Both frames are popped when the
     * visit finishes.
     */
    @Override
    public LambdaExpression visitStandardLambdaExpression(final StandardLambdaExpressionContext ctx) {
        switchExpressionRuleContextStack.push(ctx);
        asyncClosureStack.push(nextClosureIsAsync);
        nextClosureIsAsync = false;
        try {
            return configureAST(this.createLambda(ctx.standardLambdaParameters(), ctx.lambdaBody()), ctx);
        } finally {
            switchExpressionRuleContextStack.pop();
            asyncClosureStack.pop();
        }
    }

    private LambdaExpression createLambda(final StandardLambdaParametersContext standardLambdaParametersContext, final LambdaBodyContext lambdaBodyContext) {
        return new LambdaExpression(
                this.visitStandardLambdaParameters(standardLambdaParametersContext),
                this.visitLambdaBody(lambdaBodyContext));
    }

    /**
     * Returns the lambda's {@link Parameter}s. A single variable name becomes one dynamic-typed
     * parameter positioned on that name. A formal parameter list is visited, and an empty list
     * is returned as {@code null} rather than an empty array.
     */
    @Override
    public Parameter[] visitStandardLambdaParameters(final StandardLambdaParametersContext ctx) {
        if (asBoolean(ctx.variableDeclaratorId())) {
            VariableExpression variable = this.visitVariableDeclaratorId(ctx.variableDeclaratorId());
            Parameter parameter = new Parameter(ClassHelper.dynamicType(), variable.getName());
            configureAST(parameter, variable);
            return new Parameter[]{parameter};
        }

        Parameter[] parameters = this.visitFormalParameters(ctx.formalParameters());
        return (parameters.length > 0 ? parameters : null);
    }

    /**
     * Returns the lambda body {@link Statement}, positioned on {@code ctx}. A block is visited
     * as a block; otherwise the statement expression is visited as a statement and is not
     * unwrapped.
     */
    @Override
    public Statement visitLambdaBody(final LambdaBodyContext ctx) {
        if (asBoolean(ctx.block())) {
            return configureAST(this.visitBlock(ctx.block()), ctx);
        }
        return configureAST((Statement) this.visit(ctx.statementExpression()), ctx);
    }

    /**
     * Builds a {@link ClosureExpression} positioned on {@code ctx}. The closure is pushed as a
     * switch and closure frame, {@code nextClosureIsAsync} is recorded on that frame and then
     * cleared, and {@code visitingClosureCount} is raised so {@code this} and {@code super}
     * calls inside stay method calls. All three are restored when the visit finishes.
     * <p>
     * Parameters come from the formal parameter list. Without an arrow they are replaced by
     * {@link Parameter#EMPTY_ARRAY}, and an empty body is positioned on {@code ctx}.
     * </p>
     */
    @Override
    public ClosureExpression visitClosure(final ClosureContext ctx) {
        switchExpressionRuleContextStack.push(ctx);
        asyncClosureStack.push(nextClosureIsAsync);
        nextClosureIsAsync = false;
        visitingClosureCount += 1;
        try {
            Parameter[] parameters = asBoolean(ctx.formalParameterList())
                    ? this.visitFormalParameterList(ctx.formalParameterList())
                    : null;

            BlockStatement code = this.visitBlockStatementsOpt(ctx.blockStatementsOpt());
            if (!asBoolean(ctx.ARROW())) {
                parameters = Parameter.EMPTY_ARRAY;

                if (code.isEmpty()) {
                    configureAST(code, ctx);
                }
            }

            return configureAST(new ClosureExpression(parameters, code), ctx);
        } finally {
            switchExpressionRuleContextStack.pop();
            asyncClosureStack.pop();
            visitingClosureCount -= 1;
        }
    }

    /**
     * Returns the {@link Parameter}s. An absent context yields {@link Parameter#EMPTY_ARRAY};
     * otherwise the formal parameter list is visited.
     */
    @Override
    public Parameter[] visitFormalParameters(final FormalParametersContext ctx) {
        if (!asBoolean(ctx)) {
            return Parameter.EMPTY_ARRAY;
        }

        return this.visitFormalParameterList(ctx.formalParameterList());
    }

    /**
     * Returns the {@link Parameter}s. An absent context yields {@link Parameter#EMPTY_ARRAY}. A
     * receiver ({@code this}) parameter is first when present, then each formal parameter. A
     * var-arg parameter that is not last is rejected, and a duplicated name is rejected; the
     * name {@code _} is not compared.
     */
    @Override
    public Parameter[] visitFormalParameterList(final FormalParameterListContext ctx) {
        if (!asBoolean(ctx)) {
            return Parameter.EMPTY_ARRAY;
        }

        ThisFormalParameterContext thisParam = ctx.thisFormalParameter();
        List<? extends FormalParameterContext> formalParameterList = ctx.formalParameter();
        int formalCount = formalParameterList.size();
        if (thisParam == null) {
            if (formalCount == 0) {
                return Parameter.EMPTY_ARRAY;
            }
            if (formalCount == 1) {
                return new Parameter[]{this.visitFormalParameter(formalParameterList.get(0))};
            }
        }

        List<Parameter> parameterList = new ArrayList<>(formalCount + (thisParam != null ? 1 : 0));

        if (thisParam != null) {
            parameterList.add(this.visitThisFormalParameter(thisParam));
        }

        if (formalCount > 0) {
            validateVarArgParameter(formalParameterList);

            formalParameterList.stream()
                    .map(this::visitFormalParameter)
                    .forEach(parameterList::add);
        }

        validateParameterList(parameterList);

        return parameterList.toArray(Parameter.EMPTY_ARRAY);
    }

    private void validateVarArgParameter(final List<? extends FormalParameterContext> formalParameterList) {
        for (int i = 0, n = formalParameterList.size(); i < n - 1; i += 1) {
            FormalParameterContext formalParameterContext = formalParameterList.get(i);
            if (formalParameterContext.ELLIPSIS() != null) {
                String name = formalParameterContext.variableDeclaratorId().getText();
                throw createParsingFailedException("The var-arg parameter " + name + " must be the last parameter", formalParameterContext);
            }
        }
    }

    private void validateParameterList(final List<Parameter> parameterList) {
        for (int n = parameterList.size(), i = n - 1; i >= 0; i -= 1) {
            Parameter parameter = parameterList.get(i);
            String name = parameter.getName();
            if ("_".equals(name)) {
                continue; // check this later
            }
            for (Parameter otherParameter : parameterList) {
                if (otherParameter == parameter) {
                    continue;
                }
                if (otherParameter.getName().equals(name)) {
                    throw createParsingFailedException("Duplicated parameter '" + name + "' found.", parameter);
                }
            }
        }
    }

    /**
     * Returns one {@link Parameter} by delegating to {@code processFormalParameter}. The type is
     * visited, a var-arg type becomes an array type, modifiers are applied, and a default
     * expression is set when present. The parameter and its modifier manager are kept in the
     * builder's parameter maps rather than on the parameter.
     */
    @Override
    public Parameter visitFormalParameter(final FormalParameterContext ctx) {
        return this.processFormalParameter(ctx, ctx.variableModifiersOpt(), ctx.type(), ctx.ELLIPSIS(), ctx.variableDeclaratorId(), ctx.expression());
    }

    /**
     * Returns the receiver {@link Parameter}: the visited type with the name {@code this},
     * positioned on {@code ctx}. Modifiers and a default value are not applied.
     */
    @Override
    public Parameter visitThisFormalParameter(final ThisFormalParameterContext ctx) {
        return configureAST(new Parameter(this.visitType(ctx.type()), THIS_STR), ctx);
    }

    /**
     * Returns the class or interface {@link ModifierNode}s. When none are written the result is
     * an empty list; otherwise each modifier is visited.
     */
    @Override
    public List<ModifierNode> visitClassOrInterfaceModifiersOpt(final ClassOrInterfaceModifiersOptContext ctx) {
        ClassOrInterfaceModifiersContext modifiers = ctx.classOrInterfaceModifiers();
        if (modifiers != null) {
            return this.visitClassOrInterfaceModifiers(modifiers);
        }

        return Collections.emptyList();
    }

    /**
     * Returns every class or interface {@link ModifierNode}, in source order.
     */
    @Override
    public List<ModifierNode> visitClassOrInterfaceModifiers(final ClassOrInterfaceModifiersContext ctx) {
        return mapToList(ctx.classOrInterfaceModifier(), this::visitClassOrInterfaceModifier);
    }

    /**
     * Returns one class or interface {@link ModifierNode}, positioned on {@code ctx}. An
     * annotation modifier carries the visited annotation node. A keyword modifier carries the
     * keyword's token type and text. Any other form is rejected.
     */
    @Override
    public ModifierNode visitClassOrInterfaceModifier(final ClassOrInterfaceModifierContext ctx) {
        AnnotationContext annotation = ctx.annotation();
        if (annotation != null) {
            return configureAST(new ModifierNode(this.visitAnnotation(annotation), ctx.getText()), ctx);
        }

        if (ctx.m != null) {
            return configureAST(new ModifierNode(ctx.m.getType(), ctx.m.getText()), ctx);
        }

        throw createParsingFailedException("Unsupported class or interface modifier: " + ctx.getText(), ctx);
    }

    /**
     * Returns one {@link ModifierNode}, positioned on {@code ctx}. A class or interface modifier
     * is visited as one. A keyword modifier carries the keyword's token type and text. Any other
     * form is rejected.
     */
    @Override
    public ModifierNode visitModifier(final ModifierContext ctx) {
        ClassOrInterfaceModifierContext classOrInterfaceModifier = ctx.classOrInterfaceModifier();
        if (classOrInterfaceModifier != null) {
            return configureAST(this.visitClassOrInterfaceModifier(classOrInterfaceModifier), ctx);
        }

        if (ctx.m != null) {
            return configureAST(new ModifierNode(ctx.m.getType(), ctx.m.getText()), ctx);
        }

        throw createParsingFailedException("Unsupported modifier: " + ctx.getText(), ctx);
    }

    /**
     * Returns every {@link ModifierNode}, in source order.
     */
    @Override
    public List<ModifierNode> visitModifiers(final ModifiersContext ctx) {
        return mapToList(ctx.modifier(), this::visitModifier);
    }

    /**
     * Returns the {@link ModifierNode}s. When none are written the result is an empty list;
     * otherwise {@link #visitModifiers} is used.
     */
    @Override
    public List<ModifierNode> visitModifiersOpt(final ModifiersOptContext ctx) {
        ModifiersContext modifiers = ctx != null ? ctx.modifiers() : null;
        return modifiers != null ? this.visitModifiers(modifiers) : Collections.emptyList();
    }

    /**
     * Returns one variable {@link ModifierNode}, positioned on {@code ctx}. An annotation
     * modifier carries the visited annotation node. A keyword modifier carries the keyword's
     * token type and text. Any other form is rejected.
     */
    @Override
    public ModifierNode visitVariableModifier(final VariableModifierContext ctx) {
        AnnotationContext annotation = ctx.annotation();
        if (annotation != null) {
            return configureAST(new ModifierNode(this.visitAnnotation(annotation), ctx.getText()), ctx);
        }

        if (ctx.m != null) {
            return configureAST(new ModifierNode(ctx.m.getType(), ctx.m.getText()), ctx);
        }

        throw createParsingFailedException("Unsupported variable modifier", ctx);
    }

    /**
     * Returns the variable {@link ModifierNode}s. When none are written the result is an empty
     * list; otherwise each modifier is visited.
     */
    @Override
    public List<ModifierNode> visitVariableModifiersOpt(final VariableModifiersOptContext ctx) {
        VariableModifiersContext variableModifiers = ctx.variableModifiers();
        if (variableModifiers != null) {
            return this.visitVariableModifiers(variableModifiers);
        }

        return Collections.emptyList();
    }

    /**
     * Returns every variable {@link ModifierNode}, in source order.
     */
    @Override
    public List<ModifierNode> visitVariableModifiers(final VariableModifiersContext ctx) {
        return mapToList(ctx.variableModifier(), this::visitVariableModifier);
    }

    // type { ------------------------------------------------------------------

    /**
     * Returns the {@link ClassNode} for a type. An absent context yields the dynamic type, and
     * {@code void} is rejected. A primitive or a reference type is visited, type annotations are
     * added, and each array dimension wraps the type and contributes its annotations.
     * <p>
     * When the type is inside {@code instanceof}, that flag is copied onto the reference type
     * and a non-reifiable result is rejected. The node is positioned on {@code ctx}.
     * </p>
     */
    @Override
    public ClassNode visitType(final TypeContext ctx) {
        if (!asBoolean(ctx)) {
            return ClassHelper.dynamicType();
        }

        if (asBoolean(ctx.VOID())) {
            throw this.createParsingFailedException("'void' type is not allowed here", ctx);
        }

        ClassNode classNode;

        if (asBoolean(ctx.primitiveType())) {
            classNode = this.visitPrimitiveType(ctx.primitiveType());
        } else {
            if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
                ctx.referenceType().putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
            }
            classNode = this.visitReferenceType(ctx.referenceType());
        }

        classNode.addTypeAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));

        if (asBoolean(ctx.dim0())) {
            List<List<AnnotationNode>> typeAnnotations = new ArrayList<>(ctx.dim0().size());
            for (var dim : ctx.dim0()) typeAnnotations.add(this.visitAnnotationsOpt(dim.annotationsOpt()));

            classNode = this.createArrayType(classNode, typeAnnotations);
        }

        if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
            rejectNonReifiableInstanceof(ctx, classNode);
        }

        return configureAST(classNode, ctx);
    }

    /**
     * Returns a plain {@link ClassNode} for the primitive named by {@code ctx}, positioned on
     * {@code ctx}.
     */
    @Override
    public ClassNode visitPrimitiveType(final PrimitiveTypeContext ctx) {
        return configureAST(ClassHelper.make(ctx.getText()).getPlainNodeReference(false), ctx);
    }

    /**
     * Returns the reference {@link ClassNode} from {@code visitParameterizedClassType},
     * positioned on {@code ctx}. A raw enclosing type is recorded when type arguments follow a
     * qualified name.
     */
    @Override
    public ClassNode visitReferenceType(final ReferenceTypeContext ctx) {
        return configureAST(this.visitParameterizedClassType(ctx, true), ctx);
    }

    /**
     * Builds a class type that may include JLS 4.5 rare types ({@code Outer<T>.Inner<U>}).
     * Shared by {@code referenceType} (type arguments only) and {@code createdName}
     * (type arguments or diamond).
     */
    private ClassNode visitParameterizedClassType(final GroovyParserRuleContext ctx, final boolean attachRawEnclosing) {
        ClassNode classNode = null;
        for (int i = 0, n = ctx.getChildCount(); i < n; i += 1) {
            ParseTree child = ctx.getChild(i);
            if (child instanceof QualifiedClassNameContext qcn) {
                if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
                    qcn.putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
                }
                classNode = this.visitQualifiedClassName(qcn);
            } else if (child instanceof QualifiedStandardClassNameContext qscn) {
                if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
                    qscn.putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
                }
                classNode = this.visitQualifiedStandardClassName(qscn);
            } else if (child instanceof TypeArgumentsContext tac) {
                GenericsType[] generics = this.visitTypeArguments(tac);
                if (attachRawEnclosing) {
                    attachRawEnclosingIfQualified(classNode);
                }
                classNode.setGenericsTypes(generics);
                if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR) && isNonReifiableSourceArgs(generics)) {
                    classNode.putNodeMetaData(NON_REIFIABLE_INSTANCEOF, Boolean.TRUE);
                }
            } else if (child instanceof TypeArgumentsOrDiamondContext tad) {
                if (attachRawEnclosing) {
                    attachRawEnclosingIfQualified(classNode);
                }
                classNode.setGenericsTypes(this.visitTypeArgumentsOrDiamond(tad));
            } else if (child instanceof IdentifierContext || child instanceof ClassNameContext) {
                ClassNode outer = classNode;
                ClassNode inner = ClassHelper.makeWithoutCaching(outer.getName() + '.' + child.getText());
                if (!isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
                    inner = this.proxyClassNode(inner);
                }
                inner.setOuterClassType(outer); // GROOVY-10646, GROOVY-12319
                classNode = configureAST(inner, (GroovyParserRuleContext) child);
            }
        }
        return classNode;
    }

    /**
     * {@code Outer.Inner<?>} is one qualified name plus type arguments, so the
     * nested-type loop never runs. Record a raw enclosing type from the name
     * prefix; {@code ResolveVisitor} drops it if that prefix is only a package.
     */
    private static void attachRawEnclosingIfQualified(final ClassNode classNode) {
        if (classNode == null || classNode.getOuterClassType() != null) return;
        String name = classNode.getName();
        int sep = Math.max(name.lastIndexOf('.'), name.lastIndexOf('$'));
        if (sep <= 0) return;
        classNode.setOuterClassType(ClassHelper.makeWithoutCaching(name.substring(0, sep)));
    }

    /**
     * {@code instanceof} type arguments are legal in the grammar so {@code List<?>}
     * can parse (JLS 15.20.2 / 4.7). Non-reifiable uses such as
     * {@code Map<String,Integer>}, {@code Outer<String>.Inner} and
     * {@code List<String>[]} are rejected once the full type (nesting and
     * array dimensions) is built.
     */
    private void rejectNonReifiableInstanceof(final GroovyParserRuleContext ctx, final ClassNode classNode) {
        if (carriesNonReifiableInstanceofArg(classNode)) { // GROOVY-11585
            throw this.createParsingFailedException(
                    "Cannot perform instanceof check against parameterized type " + TypeUseUtils.describeTypeUse(classNode)
                            + " since further generic type information will be erased at runtime", ctx);
        }
    }

    /**
     * True when the source wrote a non-reifiable type argument (not merely a
     * resolved ClassNode still carrying declaration placeholders such as
     * {@code List<E>}).
     */
    private static boolean isNonReifiableSourceArgs(final GenericsType[] generics) {
        return Arrays.stream(generics).anyMatch(gt ->
                !gt.isWildcard() || asBoolean(gt.getLowerBound()) || ArrayGroovyMethods.asBoolean(gt.getUpperBounds()));
    }

    private static boolean carriesNonReifiableInstanceofArg(ClassNode type) {
        while (type.isArray()) {
            type = type.getComponentType();
        }
        if (Boolean.TRUE.equals(type.getNodeMetaData(NON_REIFIABLE_INSTANCEOF))) {
            return true;
        }
        ClassNode outer = type.getOuterClassType();
        return outer != null && carriesNonReifiableInstanceofArg(outer);
    }

    /**
     * Returns the {@link GenericsType}s of a type-argument list or a diamond. Written arguments
     * are visited. A diamond ({@code <>}) yields {@link GenericsType#EMPTY_ARRAY}. Any other
     * form is rejected.
     */
    @Override
    public GenericsType[] visitTypeArgumentsOrDiamond(final TypeArgumentsOrDiamondContext ctx) {
        if (asBoolean(ctx.typeArguments())) {
            return this.visitTypeArguments(ctx.typeArguments());
        }

        if (asBoolean(ctx.LT())) { // e.g. <>
            return GenericsType.EMPTY_ARRAY;
        }

        throw this.createParsingFailedException("Unsupported type arguments or diamond: " + ctx.getText(), ctx);
    }

    /**
     * Returns one {@link GenericsType} per type argument, in source order.
     */
    @Override
    public GenericsType[] visitTypeArguments(final TypeArgumentsContext ctx) {
        return ctx.typeArgument().stream().map(this::visitTypeArgument).toArray(GenericsType[]::new);
    }

    /**
     * Builds one {@link GenericsType} positioned on {@code ctx}. A {@code ?} is a wildcard whose
     * base type carries the annotations written on the question mark; {@code extends} sets the
     * upper bound and {@code super} sets the lower bound. A plain type is wrapped as a
     * non-wildcard generics type. Any other form is rejected.
     */
    @Override
    public GenericsType visitTypeArgument(final TypeArgumentContext ctx) {
        if (asBoolean(ctx.QUESTION())) {
            ClassNode baseType = configureAST(ClassHelper.makeWithoutCaching(QUESTION_STR), ctx.QUESTION());
            baseType.addTypeAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));

            if (!asBoolean(ctx.type())) {
                GenericsType genericsType = new GenericsType(baseType);
                genericsType.setWildcard(true);

                return configureAST(genericsType, ctx);
            }

            ClassNode[] upperBounds = null;
            ClassNode lowerBound = null;

            ClassNode classNode = this.visitType(ctx.type());
            if (asBoolean(ctx.EXTENDS())) {
                upperBounds = new ClassNode[]{classNode};
            } else if (asBoolean(ctx.SUPER())) {
                lowerBound = classNode;
            }

            GenericsType genericsType = new GenericsType(baseType, upperBounds, lowerBound);
            genericsType.setWildcard(true);

            return configureAST(genericsType, ctx);
        } else if (asBoolean(ctx.type())) {
            ClassNode baseType = this.visitType(ctx.type());
            return configureAST(this.createGenericsType(baseType), ctx);
        }

        throw this.createParsingFailedException("Unsupported type argument: " + ctx.getText(), ctx);
    }

    // } type ------------------------------------------------------------------

    /**
     * Returns a {@link ClassExpression} for the plain type on the right of {@code instanceof},
     * positioned on {@code ctx}. When the context is marked as inside {@code instanceof}, that
     * flag is copied onto the type before it is visited. A pattern on the right is built
     * elsewhere.
     */
    @Override
    public Expression visitMatchingType(final MatchingTypeContext ctx) {
        // the plain type of `instanceof Type`; a pattern is built by buildMatchingPattern
        if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
            ctx.type().putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
        }
        return configureAST(new ClassExpression(this.visitType(ctx.type())), ctx);
    }

    /** Whether the right of {@code instanceof} is a pattern: a record pattern (GEP-19) or a type with a binding (JEP 394). */
    private static boolean isMatchingPattern(final MatchingTypeContext ctx) {
        return asBoolean(ctx.recordPattern()) || asBoolean(ctx.identifier());
    }

    /** Builds the pattern on the right of {@code instanceof}; see {@link #isMatchingPattern}. */
    private MatchPattern buildMatchingPattern(final MatchingTypeContext ctx) {
        if (asBoolean(ctx.recordPattern())) {
            return this.buildRecordPattern(ctx.recordPattern());
        }
        if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
            ctx.type().putNodeMetaData(IS_INSIDE_INSTANCEOF_EXPR, Boolean.TRUE);
        }
        ClassNode type = this.visitType(ctx.type());
        return new TypePattern(type, this.bindingVariable(ctx.identifier(), type));
    }

    /**
     * Returns a {@link VariableExpression} of the identifier, positioned on {@code ctx}. A
     * built-in type name used as the identifier is rejected.
     */
    @Override
    public VariableExpression visitVariableDeclaratorId(final VariableDeclaratorIdContext ctx) {
        if (ctx.builtInType() != null) { // e.g. `def long = 1`, `def (a, long) = [1, 2]`, `def m(long) {}`
            throw createParsingFailedException(reservedTypeNameMessage(ctx.builtInType().getText()), ctx);
        }
        return configureAST(new VariableExpression(this.visitIdentifier(ctx.identifier())), ctx);
    }

    private static String reservedTypeNameMessage(final String name) {
        return "'" + name + "' is a " + (VOID_STR.equals(name) ? "" : "primitive ") + "type name and cannot be used as a variable name";
    }

    /**
     * Builds a {@link TupleExpression} of the variable names, positioned on {@code ctx}. Each
     * name is a {@link VariableExpression} from {@link #visitVariableDeclaratorId}.
     */
    @Override
    public TupleExpression visitVariableNames(final VariableNamesContext ctx) {
        return configureAST(
                new TupleExpression(
                        ctx.variableDeclaratorId().stream()
                                .map(this::visitVariableDeclaratorId)
                                .collect(Collectors.toList())
                ),
                ctx);
    }

    /**
     * Returns a {@link ClosureExpression} positioned on {@code ctx}. A closure and a lambda are
     * each visited by their own method; a lambda is a {@link LambdaExpression}. Any other form
     * is rejected.
     */
    @Override
    public ClosureExpression visitClosureOrLambdaExpression(final ClosureOrLambdaExpressionContext ctx) {
        // GROOVY-8991: Difference in behaviour with closure and lambda
        if (asBoolean(ctx.closure())) {
            return configureAST(this.visitClosure(ctx.closure()), ctx);
        } else if (asBoolean(ctx.standardLambdaExpression())) {
            return configureAST(this.visitStandardLambdaExpression(ctx.standardLambdaExpression()), ctx);
        }

        // should never reach here
        throw createParsingFailedException("The node is not expected here" + ctx.getText(), ctx);
    }

    /**
     * Returns a {@link BlockStatement} positioned on {@code ctx}. When statements are present
     * they are visited; otherwise the block is empty.
     */
    @Override
    public BlockStatement visitBlockStatementsOpt(final BlockStatementsOptContext ctx) {
        BlockStatementsContext blockStatements = ctx.blockStatements();
        if (blockStatements != null) {
            return configureAST(this.visitBlockStatements(blockStatements), ctx);
        }

        return configureAST(new BlockStatement(), ctx);
    }

    /**
     * Builds a {@link BlockStatement} of the block's statements, positioned on {@code ctx}. A
     * statement whose visit returns {@code null} is dropped.
     */
    @Override
    public BlockStatement visitBlockStatements(final BlockStatementsContext ctx) {
        List<? extends BlockStatementContext> blockStatements = ctx.blockStatement();
        BlockStatement bs = new BlockStatement();
        if (blockStatements.size() == 1) {
            Statement statement = this.visitBlockStatement(blockStatements.get(0));
            if (statement != null) {
                appendStatementToBlockStatement(bs, statement);
            }
        } else {
            blockStatements.stream()
                    .map(this::visitBlockStatement)
                    .filter(Objects::nonNull)
                    .forEach(statement -> appendStatementToBlockStatement(bs, statement));
        }
        return configureAST(bs, ctx);
    }

    /**
     * Returns the nested {@link Statement}, or {@code null} when the visit returns {@code null}.
     * A {@link MethodNode} and an {@link ImportNode} are rejected, as is any other non-statement
     * result.
     */
    @Override
    public Statement visitBlockStatement(final BlockStatementContext ctx) {
        Object astNode = this.visit(ctx.statement());

        if (null == astNode) {
            return null;
        }

        if (astNode instanceof Statement) {
            return (Statement) astNode;
        } else if (astNode instanceof MethodNode) {
            throw createParsingFailedException("Method definition not expected here", ctx);
        } else if (astNode instanceof ImportNode) {
            throw createParsingFailedException("Import statement not expected here", ctx);
        } else {
            throw createParsingFailedException("The statement(" + astNode.getClass() + ") not expected here", ctx);
        }
    }

    /**
     * Returns the {@link AnnotationNode}s. When none are written the result is an empty list;
     * otherwise each annotation is visited.
     */
    @Override
    public List<AnnotationNode> visitAnnotationsOpt(final AnnotationsOptContext ctx) {
        return mapToList(ctx.annotation(), this::visitAnnotation);
    }

    /**
     * Builds an {@link AnnotationNode} for the annotation's class name, positioned on
     * {@code ctx}. The class node itself is positioned on the annotation name. Each element
     * value is added as a member. A method-pointer value is rewritten to a closure that calls
     * {@code this.withMethodClosure} with that pointer.
     */
    @Override
    public AnnotationNode visitAnnotation(final AnnotationContext ctx) {
        AnnotationNameContext annotationNameCtx = ctx.annotationName();
        String annotationName = this.visitAnnotationName(annotationNameCtx);
        AnnotationNode annotationNode = new AnnotationNode(makeClassNode(annotationName));
        List<Tuple2<String, Expression>> annotationElementValues = this.visitElementValues(ctx.elementValues());

        annotationElementValues.forEach(e -> {
            Expression v2 = e.getV2();
            if (v2 instanceof MethodPointerExpression) {
                v2 = closureX(Parameter.EMPTY_ARRAY, block(stmt(callThisX("withMethodClosure", v2))));
            }
            annotationNode.addMember(e.getV1(), v2);
        });
        configureAST(annotationNode.getClassNode(), annotationNameCtx);
        return configureAST(annotationNode, ctx);
    }

    /**
     * Returns the annotation member names paired with their {@link Expression}s. An absent
     * context yields an empty list. Named pairs are visited as pairs. A single unnamed value is
     * stored under the name {@code value}.
     */
    @Override
    public List<Tuple2<String, Expression>> visitElementValues(final ElementValuesContext ctx) {
        if (ctx == null) {
            return Collections.emptyList();
        }

        ElementValuePairsContext pairs = ctx.elementValuePairs();
        if (pairs != null) {
            Map<String, Expression> map = this.visitElementValuePairs(pairs);
            List<Tuple2<String, Expression>> annotationElementValues = new ArrayList<>(map.size());
            map.forEach((key, value) -> annotationElementValues.add(tuple(key, value)));
            return annotationElementValues;
        }
        ElementValueContext elementValue = ctx.elementValue();
        if (elementValue != null) {
            return Collections.singletonList(tuple(VALUE_STR, this.visitElementValue(elementValue)));
        }

        return Collections.emptyList();
    }

    /**
     * Returns the annotation class name by visiting the qualified class name and reading that
     * node's name.
     */
    @Override
    public String visitAnnotationName(final AnnotationNameContext ctx) {
        return this.visitQualifiedClassName(ctx.qualifiedClassName()).getName();
    }

    /**
     * Returns the annotation members as a map from name to {@link Expression}, in source order.
     * A duplicate name is rejected.
     */
    @Override
    public Map<String, Expression> visitElementValuePairs(final ElementValuePairsContext ctx) {
        return ctx.elementValuePair().stream()
                .map(this::visitElementValuePair)
                .collect(Collectors.toMap(
                        Tuple2::getV1,
                        Tuple2::getV2,
                        (k, v) -> {
                            throw new IllegalStateException(String.format("Duplicate key %s", k));
                        },
                        LinkedHashMap::new
                ));
    }

    /**
     * Returns the member name paired with its {@link Expression}. The name is the pair-name
     * text, and the value is {@link #visitElementValue}.
     */
    @Override
    public Tuple2<String, Expression> visitElementValuePair(final ElementValuePairContext ctx) {
        return tuple(ctx.elementValuePairName().getText(), this.visitElementValue(ctx.elementValue()));
    }

    /**
     * Returns one annotation value {@link Expression}, positioned on {@code ctx}: a visited
     * expression, an {@link AnnotationConstantExpression} for a nested annotation, or the list
     * from an array initializer. Any other form is rejected.
     */
    @Override
    public Expression visitElementValue(final ElementValueContext ctx) {
        ExpressionContext expression = ctx.expression();
        if (expression != null) {
            return configureAST((Expression) this.visit(expression), ctx);
        }

        AnnotationContext annotation = ctx.annotation();
        if (annotation != null) {
            return configureAST(new AnnotationConstantExpression(this.visitAnnotation(annotation)), ctx);
        }

        ElementValueArrayInitializerContext arrayInit = ctx.elementValueArrayInitializer();
        if (arrayInit != null) {
            return configureAST(this.visitElementValueArrayInitializer(arrayInit), ctx);
        }

        throw createParsingFailedException("Unsupported element value: " + ctx.getText(), ctx);
    }

    /**
     * Builds a {@link ListExpression} of the element values, positioned on {@code ctx}.
     */
    @Override
    public ListExpression visitElementValueArrayInitializer(final ElementValueArrayInitializerContext ctx) {
        return configureAST(listX(ctx.elementValue().stream().map(this::visitElementValue).toList()), ctx);
    }

    /**
     * Returns the class-name text of {@code ctx}.
     */
    @Override
    public String visitClassName(final ClassNameContext ctx) {
        return ctx.getText();
    }

    /**
     * Returns the identifier text of {@code ctx}.
     */
    @Override
    public String visitIdentifier(final IdentifierContext ctx) {
        return ctx.getText();
    }

    /**
     * Returns the qualified name formed by joining each name element with a dot.
     */
    @Override
    public String visitQualifiedName(final QualifiedNameContext ctx) {
        return joinQualifiedNameElements(ctx.qualifiedNameElement());
    }

    private static String joinQualifiedNameElements(final List<? extends QualifiedNameElementContext> elements) {
        return switch (elements.size()) {
            case 1 -> elements.get(0).getText();
            case 2 -> elements.get(0).getText() + DOT_STR + elements.get(1).getText();
            default -> elements.stream()
                    .map(ParseTree::getText)
                    .collect(Collectors.joining(DOT_STR));
        };
    }

    /**
     * Returns the {@link ClassNode} for a qualified class name and adds the type annotations
     * from {@code ctx}.
     */
    @Override
    public ClassNode visitAnnotatedQualifiedClassName(final AnnotatedQualifiedClassNameContext ctx) {
        ClassNode classNode = this.visitQualifiedClassName(ctx.qualifiedClassName());

        classNode.addTypeAnnotations(this.visitAnnotationsOpt(ctx.annotationsOpt()));

        return classNode;
    }

    /**
     * Returns the {@link ClassNode}s of an annotated qualified-name list. An absent context
     * yields {@link ClassNode#EMPTY_ARRAY}; otherwise each annotated name is visited.
     */
    @Override
    public ClassNode[] visitQualifiedClassNameList(final QualifiedClassNameListContext ctx) {
        if (ctx == null) {
            return ClassNode.EMPTY_ARRAY;
        }

        List<? extends AnnotatedQualifiedClassNameContext> names = ctx.annotatedQualifiedClassName();
        if (names.isEmpty()) {
            return ClassNode.EMPTY_ARRAY;
        }
        return names.stream()
                .map(this::visitAnnotatedQualifiedClassName)
                .toArray(ClassNode[]::new);
    }

    /**
     * Returns the {@link ClassNode} for a qualified class name from {@code createClassNode}.
     * Inside {@code instanceof} the node is not given a redirect; otherwise a generics-using
     * name is proxied. The node is positioned on {@code ctx}.
     */
    @Override
    public ClassNode visitQualifiedClassName(final QualifiedClassNameContext ctx) {
        return this.createClassNode(ctx);
    }

    /**
     * Returns the {@link ClassNode} for a qualified standard class name from
     * {@code createClassNode}. Inside {@code instanceof} the node is not given a redirect;
     * otherwise a generics-using name is proxied. The node is positioned on {@code ctx}.
     */
    @Override
    public ClassNode visitQualifiedStandardClassName(final QualifiedStandardClassNameContext ctx) {
        return this.createClassNode(ctx);
    }

    private ClassNode createArrayType(final ClassNode elementType, List<List<AnnotationNode>> dimAnnotationsList) {
        ClassNode arrayType = elementType;
        for (int i = dimAnnotationsList.size() - 1; i >= 0; i -= 1) {
            arrayType = this.createArrayType(arrayType);
            arrayType.addTypeAnnotations(dimAnnotationsList.get(i));
        }
        return arrayType;
    }

    private ClassNode createArrayType(final ClassNode elementType) {
        if (ClassHelper.isPrimitiveVoid(elementType)) {
            throw this.createParsingFailedException("void[] is an invalid type", elementType);
        }
        return elementType.makeArray();
    }

    private ClassNode createClassNode(final GroovyParserRuleContext ctx) {
        ClassNode result = makeClassNode(ctx.getText());
        if (isTrue(ctx, IS_INSIDE_INSTANCEOF_EXPR)) {
            // type in the "instanceof" expression shouldn't have redirect
        } else {
            result = this.proxyClassNode(result);
        }
        return configureAST(result, ctx);
    }

    private ClassNode proxyClassNode(final ClassNode classNode) {
        if (!classNode.isUsingGenerics()) {
            return classNode;
        }

        ClassNode cn = ClassHelper.makeWithoutCaching(classNode.getName());
        cn.setRedirect(classNode);
        return cn;
    }

    /**
     * Visit tree safely, no NPE occurred when the tree is null.
     *
     * @param tree an AST node
     * @return the visiting result
     */
    @Override
    public Object visit(final ParseTree tree) {
        if (!asBoolean(tree)) {
            return null;
        }

        return super.visit(tree);
    }

    // e.g. obj.a(1, 2) or obj.a 1, 2
    private MethodCallExpression createMethodCallExpression(final PropertyExpression propertyExpression, final Expression arguments) {
        MethodCallExpression methodCallExpression =
                new MethodCallExpression(
                        propertyExpression.getObjectExpression(),
                        propertyExpression.getProperty(),
                        arguments
                );

        methodCallExpression.setImplicitThis(false);
        methodCallExpression.setSafe(propertyExpression.isSafe());
        methodCallExpression.setSpreadSafe(propertyExpression.isSpreadSafe());

        // method call obj*.m(): "safe"(false) and "spreadSafe"(true)
        // property access obj*.p: "safe"(true) and "spreadSafe"(true)
        // so we have to reset safe here.
        if (propertyExpression.isSpreadSafe()) {
            methodCallExpression.setSafe(false);
        }

        // if the generics types metadata is not empty, it is a generic method call, e.g. obj.<Integer>a(1, 2)
        methodCallExpression.setGenericsTypes(
                propertyExpression.getNodeMetaData(PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES));

        return methodCallExpression;
    }

    // e.g. m(1, 2) or m 1, 2
    private MethodCallExpression createMethodCallExpression(final Expression baseExpr, final Expression arguments) {
        Expression thisExpr = new VariableExpression("this");
        thisExpr.setColumnNumber(baseExpr.getColumnNumber());
        thisExpr.setLineNumber(baseExpr.getLineNumber());

        return new MethodCallExpression(
                thisExpr,

                (baseExpr instanceof VariableExpression)
                        ? this.createConstantExpression(baseExpr)
                        : baseExpr,

                arguments
        );
    }

    private Parameter processFormalParameter(final GroovyParserRuleContext ctx, final VariableModifiersOptContext variableModifiersOptContext, final TypeContext typeContext, final TerminalNode ellipsis, final VariableDeclaratorIdContext variableDeclaratorIdContext, final ExpressionContext expressionContext) {
        ClassNode classNode = this.visitType(typeContext);

        if (asBoolean(ellipsis)) {
            classNode = this.createArrayType(classNode);
            if (!asBoolean(typeContext)) {
                configureAST(classNode, ellipsis);
            } else {
                configureAST(classNode, typeContext, configureAST(new ConstantExpression("..."), ellipsis));
            }
        }

        ModifierManager modifierManager = new ModifierManager(this, this.visitVariableModifiersOpt(variableModifiersOptContext));
        Parameter parameter =
                modifierManager
                        .processParameter(
                                configureAST(
                                        new Parameter(
                                                classNode,
                                                this.visitVariableDeclaratorId(variableDeclaratorIdContext).getName()
                                        ),
                                        ctx
                                )
                        );
        // kept by the builder, not on the parameter: a parse context's parent chain is the whole CST
        if (parameterModifierManagers == null) {
            parameterModifierManagers = new IdentityHashMap<>(8);
            parameterContexts = new IdentityHashMap<>(8);
        }
        parameterModifierManagers.put(parameter, modifierManager);
        parameterContexts.put(parameter, ctx);

        if (expressionContext != null) {
            parameter.setInitialExpression((Expression) this.visit(expressionContext));
        }

        return parameter;
    }

    private static <T, R> List<R> mapToList(final List<? extends T> items, final Function<? super T, ? extends R> mapper) {
        if (items.isEmpty()) {
            return Collections.emptyList();
        }
        if (items.size() == 1) {
            List<R> result = new ArrayList<>(1);
            result.add(mapper.apply(items.get(0)));
            return result;
        }
        return items.stream()
                .map(mapper)
                .collect(Collectors.toList());
    }

    private Expression createPathExpression(final Expression primaryExpr, final List<? extends PathElementContext> pathElementContextList) {
        return switch (pathElementContextList.size()) {
            case 1 -> this.applyPathElement(primaryExpr, pathElementContextList.get(0));
            case 2 -> this.applyPathElement(
                    this.applyPathElement(primaryExpr, pathElementContextList.get(0)),
                    pathElementContextList.get(1));
            default -> pathElementContextList.stream()
                    .reduce(primaryExpr, this::applyPathElement, (l, r) -> r);
        };
    }

    private Expression applyPathElement(final Expression baseExpr, final PathElementContext pathElementContext) {
        Expression expression = this.visitPathElement(pathElementContext, baseExpr);
        if (isTrue(baseExpr, PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN)) {
            expression.putNodeMetaData(PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN, Boolean.TRUE);
        }
        return expression;
    }

    private GenericsType createGenericsType(final ClassNode classNode) {
        return configureAST(new GenericsType(classNode), classNode);
    }

    private ConstantExpression createConstantExpression(final Expression expression) {
        if (expression instanceof ConstantExpression) {
            return (ConstantExpression) expression;
        }

        return configureAST(new ConstantExpression(expression.getText()), expression);
    }

    private BinaryExpression createBinaryExpression(final ExpressionContext left, final Token op, final ExpressionContext right) {
        return (BinaryExpression) this.combineRebalancing((Expression) this.visit(left), this.createGroovyToken(op), (Expression) this.visit(right), op.getType());
    }

    private BinaryExpression createBinaryExpression(final ExpressionContext left, final Token op, final ExpressionContext right, final ExpressionContext ctx) {
        BinaryExpression binaryExpression = this.createBinaryExpression(left, op, right);

        if (isTrue(ctx, IS_INSIDE_CONDITIONAL_EXPRESSION)) {
            return configureAST(binaryExpression, op);
        }

        return configureAST(binaryExpression, ctx);
    }

    private Statement unpackStatement(final Statement statement) {
        if (statement instanceof DeclarationListStatement) {
            // if DeclarationListStatement contains more than 1 declarations, maybe it's better to create a block to hold them
            List<ExpressionStatement> expressionStatements = ((DeclarationListStatement) statement).getDeclarationStatements();
            return expressionStatements.size() == 1 ? expressionStatements.get(0) : configureAST(this.createBlockStatement(statement), statement);
        }

        return statement != null ? statement : EmptyStatement.INSTANCE;
    }

    BlockStatement createBlockStatement(final Statement... statements) {
        return this.appendStatementsToBlockStatement(new BlockStatement(), statements);
    }

    /**
     * Adds {@code statements} to {@code bs} and returns that same block. Each
     * {@code DeclarationListStatement} is flattened into its declaration statements; every other
     * statement is added as itself.
     */
    public BlockStatement appendStatementsToBlockStatement(final BlockStatement bs, final Statement... statements) {
        for (Statement statement : statements) {
            appendStatementToBlockStatement(bs, statement);
        }
        return bs;
    }

    private static void appendStatementToBlockStatement(final BlockStatement bs, final Statement statement) {
        if (statement instanceof DeclarationListStatement dls) {
            dls.getDeclarationStatements().forEach(bs::addStatement);
        } else {
            bs.addStatement(statement);
        }
    }

    private boolean isAnnotationDeclaration(final ClassNode classNode) {
        return asBoolean(classNode) && classNode.isAnnotationDefinition();
    }

    private boolean isSyntheticPublic(final boolean isAnnotationDeclaration, final boolean isAnonymousInnerEnumDeclaration, final boolean hasReturnType, final ModifierManager modifierManager) {
        if (modifierManager.containsVisibilityModifier()) {
            return false;
        }

        if (isAnnotationDeclaration) {
            return true;
        }

        if (hasReturnType && (modifierManager.containsAny(DEF, VAL, VAR))) {
            return true;
        }

        if (!hasReturnType || modifierManager.containsNonVisibilityModifier() || modifierManager.containsAnnotations()) {
            return true;
        }

        return isAnonymousInnerEnumDeclaration;
    }

    // the mixins of interface and annotation should be null
    private void hackMixins(final ClassNode classNode) {
        classNode.setMixins(null);
    }

    private static final Map<ClassNode, Object> TYPE_DEFAULT_VALUE_MAP = Maps.of(
            ClassHelper.int_TYPE, 0,
            ClassHelper.long_TYPE, 0L,
            ClassHelper.double_TYPE, 0.0D,
            ClassHelper.float_TYPE, 0.0F,
            ClassHelper.short_TYPE, (short) 0,
            ClassHelper.byte_TYPE, (byte) 0,
            ClassHelper.char_TYPE, (char) 0,
            ClassHelper.boolean_TYPE, Boolean.FALSE
    );

    private Object findDefaultValueByType(final ClassNode type) {
        return TYPE_DEFAULT_VALUE_MAP.get(type);
    }

    private boolean isInsideParentheses(final NodeMetaDataHandler nodeMetaDataHandler) {
        Number insideParenLevel = nodeMetaDataHandler.getNodeMetaData(INSIDE_PARENTHESES_LEVEL);
        return insideParenLevel != null && insideParenLevel.intValue() > 0;
    }

    private boolean isBuiltInType(final Expression expression) {
        return (expression instanceof VariableExpression && isTrue(expression, IS_BUILT_IN_TYPE));
    }

    /**
     * Capitalized name or class literal — the left-hand side of {@code T < U}
     * when {@code T<U name} was meant as a type argument list.
     */
    private static boolean looksLikeTypeName(final Expression expression) {
        if (expression instanceof ClassExpression) {
            return true;
        }
        if (expression instanceof VariableExpression ve) {
            String name = ve.getName();
            return name != null && !name.isEmpty() && Character.isUpperCase(name.codePointAt(0));
        }
        return false;
    }

    private org.codehaus.groovy.syntax.Token createGroovyTokenByType(final Token token, final int type) {
        if (token == null) {
            throw new IllegalArgumentException("token should not be null");
        }
        return new org.codehaus.groovy.syntax.Token(type, token.getText(), token.getLine(), token.getCharPositionInLine());
    }

    private org.codehaus.groovy.syntax.Token createGroovyToken(final Token token) {
        return this.createGroovyToken(token, 1);
    }

    private org.codehaus.groovy.syntax.Token createGroovyToken(final Token token, final int cardinality) {
        int tokenType = token.getType();
        if (1 == cardinality) {
            String text = token.getText();
            return new org.codehaus.groovy.syntax.Token(
                    groovyTokenType(tokenType, text),
                    text,
                    token.getLine(),
                    token.getCharPositionInLine() + 1
            );
        }
        String text;
        int groovyType;
        if (LT == tokenType && 2 == cardinality) {
            text = "<<";
            groovyType = Types.LEFT_SHIFT;
        } else if (GT == tokenType && 2 == cardinality) {
            text = ">>";
            groovyType = Types.RIGHT_SHIFT;
        } else if (GT == tokenType && 3 == cardinality) {
            text = ">>>";
            groovyType = Types.RIGHT_SHIFT_UNSIGNED;
        } else {
            text = cardinality > 0 ? token.getText().repeat(cardinality) : "";
            groovyType = Types.lookup(text, Types.ANY);
        }
        return new org.codehaus.groovy.syntax.Token(
                groovyType,
                text,
                token.getLine(),
                token.getCharPositionInLine() + 1
        );
    }

    static int groovyTokenType(final int tokenType, final String text) {
        return switch (tokenType) {
            case RANGE_EXCLUSIVE_FULL, RANGE_EXCLUSIVE_LEFT, RANGE_EXCLUSIVE_RIGHT, RANGE_INCLUSIVE -> Types.RANGE_OPERATOR;
            case SAFE_INDEX, LBRACK -> Types.LEFT_SQUARE_BRACKET;
            case ASSIGN -> Types.EQUAL;
            case ADD -> Types.PLUS;
            case SUB -> Types.MINUS;
            case MUL -> Types.MULTIPLY;
            case DIV -> Types.DIVIDE;
            case MOD -> Types.REMAINDER;
            case POWER -> Types.POWER;
            case EQUAL -> Types.COMPARE_EQUAL;
            case NOTEQUAL -> Types.COMPARE_NOT_EQUAL;
            case IDENTICAL -> Types.COMPARE_IDENTICAL;
            case NOT_IDENTICAL -> Types.COMPARE_NOT_IDENTICAL;
            case LT -> Types.COMPARE_LESS_THAN;
            case LE -> Types.COMPARE_LESS_THAN_EQUAL;
            case GT -> Types.COMPARE_GREATER_THAN;
            case GE -> Types.COMPARE_GREATER_THAN_EQUAL;
            case SPACESHIP -> Types.COMPARE_TO;
            case IN -> Types.KEYWORD_IN;
            case NOT_IN -> Types.COMPARE_NOT_IN;
            case INSTANCEOF -> Types.KEYWORD_INSTANCEOF;
            case NOT_INSTANCEOF -> Types.COMPARE_NOT_INSTANCEOF;
            case AND -> Types.LOGICAL_AND;
            case OR -> Types.LOGICAL_OR;
            case IMPLIES -> Types.IMPLIES;
            case BITAND -> Types.BITWISE_AND;
            case BITOR -> Types.PIPE;
            case XOR -> Types.BITWISE_XOR;
            case INC -> Types.PLUS_PLUS;
            case DEC -> Types.MINUS_MINUS;
            case NOT -> Types.NOT;
            case BITNOT -> Types.REGEX_PATTERN;
            case REGEX_FIND -> Types.FIND_REGEX;
            case REGEX_MATCH -> Types.MATCH_REGEX;
            case ADD_ASSIGN -> Types.PLUS_EQUAL;
            case SUB_ASSIGN -> Types.MINUS_EQUAL;
            case MUL_ASSIGN -> Types.MULTIPLY_EQUAL;
            case DIV_ASSIGN -> Types.DIVIDE_EQUAL;
            case MOD_ASSIGN -> Types.REMAINDER_EQUAL;
            case POWER_ASSIGN -> Types.POWER_EQUAL;
            case AND_ASSIGN -> Types.BITWISE_AND_EQUAL;
            case OR_ASSIGN -> Types.BITWISE_OR_EQUAL;
            case XOR_ASSIGN -> Types.BITWISE_XOR_EQUAL;
            case LSHIFT_ASSIGN -> Types.LEFT_SHIFT_EQUAL;
            case RSHIFT_ASSIGN -> Types.RIGHT_SHIFT_EQUAL;
            case URSHIFT_ASSIGN -> Types.RIGHT_SHIFT_UNSIGNED_EQUAL;
            case ELVIS_ASSIGN -> Types.ELVIS_EQUAL;
            case NULL_COALESCE_ASSIGN -> Types.NULL_COALESCE_EQUAL;
            default -> Types.lookup(text, Types.ANY);
        };
    }

    private String getOriginalText(final ParserRuleContext context) {
        return lexer.getInputStream().getText(Interval.of(context.getStart().getStartIndex(), context.getStop().getStopIndex()));
    }

    private static boolean isTrue(final NodeMetaDataHandler obj, final String key) {
        return Boolean.TRUE.equals(obj.getNodeMetaData(key));
    }

    private CompilationFailedException createParsingFailedException(final String msg, final GroovyParserRuleContext ctx) {
        return createParsingFailedException(
                new SyntaxException(msg,
                        ctx.start.getLine(),
                        ctx.start.getCharPositionInLine() + 1,
                        ctx.stop.getLine(),
                        ctx.stop.getCharPositionInLine() + 1 + ctx.stop.getText().length()));
    }

    CompilationFailedException createParsingFailedException(final String msg, final Tuple2<Integer, Integer> start, final Tuple2<Integer, Integer> end) {
        return createParsingFailedException(
                new SyntaxException(msg,
                        start.getV1(),
                        start.getV2(),
                        end.getV1(),
                        end.getV2()));
    }

    CompilationFailedException createParsingFailedException(final String msg, final ASTNode node) {
        Objects.requireNonNull(node, "node passed into createParsingFailedException should not be null");

        return createParsingFailedException(
                new SyntaxException(msg,
                        node.getLineNumber(),
                        node.getColumnNumber(),
                        node.getLastLineNumber(),
                        node.getLastColumnNumber()));
    }

    private CompilationFailedException createParsingFailedException(final String msg, final TerminalNode node) {
        return createParsingFailedException(msg, node.getSymbol());
    }

    private CompilationFailedException createParsingFailedException(final String msg, final Token token) {
        return createParsingFailedException(
                new SyntaxException(msg,
                        token.getLine(),
                        token.getCharPositionInLine() + 1,
                        token.getLine(),
                        token.getCharPositionInLine() + 1 + token.getText().length()));
    }

    private CompilationFailedException createParsingFailedException(final Throwable t) {
        if (t instanceof SyntaxException) {
            this.collectSyntaxError((SyntaxException) t);
        } else if (t instanceof GroovySyntaxError groovySyntaxError) {
            this.collectSyntaxError(
                    new SyntaxException(
                            groovySyntaxError.getMessage(),
                            groovySyntaxError,
                            groovySyntaxError.getLine(),
                            groovySyntaxError.getColumn()));
        } else if (t instanceof Exception) {
            this.collectException((Exception) t);
        }

        return new CompilationFailedException(
                CompilePhase.PARSING.getPhaseNumber(),
                this.sourceUnit,
                t);
    }

    private void collectSyntaxError(final SyntaxException e) {
        SyntaxErrorMessage message = new SyntaxErrorMessage(e, sourceUnit);
        if (errorRecovery) {
            // Accumulate diagnostics so ANTLR resync can surface further errors in one pass.
            // Fail-fast still uses addFatalError so the first error stops compilation immediately.
            sourceUnit.getErrorCollector().addErrorAndContinue(message);
        } else {
            sourceUnit.getErrorCollector().addFatalError(message);
        }
    }

    private void collectException(final Exception e) {
        sourceUnit.getErrorCollector().addException(e, this.sourceUnit);
    }

    //--------------------------------------------------------------------------

    private record SwitchExpressionLabel(Token keyword, List<Expression> values, int separator) {
        private boolean isArrow() {
            return ARROW == separator;
        }
    }

    private static class DeclarationListStatement extends Statement {

        private final List<ExpressionStatement> declarationStatements;

        /**
         * Forwards the declarations to the list constructor.
         */
        public DeclarationListStatement(DeclarationExpression... declarations) {
            this(Arrays.asList(declarations));
        }

        /**
         * Wraps each {@link DeclarationExpression} in an {@link ExpressionStatement} positioned on
         * that declaration, and keeps those statements as this node's body.
         */
        public DeclarationListStatement(List<DeclarationExpression> declarations) {
            this.declarationStatements =
                    declarations.stream()
                            .map(e -> configureAST(new ExpressionStatement(e), e))
                            .collect(Collectors.toList());
        }

        /**
         * Returns the declaration {@link ExpressionStatement}s. When this statement has labels, each
         * child's existing labels are cleared and these labels are copied onto the child before the
         * list is returned.
         */
        public List<ExpressionStatement> getDeclarationStatements() {
            List<String> declarationListStatementLabels = this.getStatementLabels();

            if (null != declarationListStatementLabels) {
                this.declarationStatements.forEach(e -> {
                    // clear existing statement labels before setting labels
                    if (null != e.getStatementLabels()) {
                        e.getStatementLabels().clear();
                    }

                    declarationListStatementLabels.forEach(e::addStatementLabel);
                });
            }

            return this.declarationStatements;
        }

        /**
         * Returns the {@link DeclarationExpression} inside each declaration statement.
         */
        public List<DeclarationExpression> getDeclarationExpressions() {
            return this.declarationStatements.stream()
                    .map(e -> (DeclarationExpression) e.getExpression())
                    .collect(Collectors.toList());
        }
    }

    private final ModuleNode moduleNode;
    private final SourceUnit sourceUnit;
    /** The {@code for await} loops seen so far in this source unit; their source variables are numbered by it. */
    private int forAwaitLoopCount;
    private final GroovyLangLexer lexer;
    private final GroovyLangParser parser;
    private final GroovydocManager groovydocManager;
    private final TryWithResourcesASTTransformation tryWithResourcesASTTransformation;
    /** {@code true} when {@link CompilerConfiguration#ERROR_RECOVERY} is enabled. */
    private final boolean errorRecovery;
    /** {@code true} when {@code sourceUnit} is a JPMS module descriptor. */
    private final boolean moduleDescriptor;

    private final List<ClassNode> classNodeList = new ArrayList<>();
    private final Deque<ClassNode> classNodeStack = new ArrayDeque<>(4);
    private final Deque<List<InnerClassNode>> anonymousInnerClassesDefinedInMethodStack = new ArrayDeque<>(4);
    private final Deque<GroovyParserRuleContext> switchExpressionRuleContextStack = new ArrayDeque<>(4);
    private Map<Parameter, GroovyParserRuleContext> parameterContexts;
    private Map<Parameter, ModifierManager> parameterModifierManagers;
    /** one entry per enclosing closure/lambda: TRUE if it is the closure of an {@code async} expression */
    private final Deque<Boolean> asyncClosureStack = new ArrayDeque<>(4);
    /** set just before visiting the closure/lambda of an {@code async} expression; consumed by the closure/lambda visit */
    private boolean nextClosureIsAsync;

    private Tuple2<GroovyParserRuleContext, Exception> numberFormatError;

    private int visitingClosureCount;
    private int yieldLabelCount;
    private int visitingAssertStatementCount;
    private int visitingArrayInitializerCount;

    private static final int SLL_THRESHOLD = SystemUtil.getIntegerSafe("groovy.antlr4.sll.threshold", -1);
    private static final boolean VAL_ENABLED = Boolean.parseBoolean(System.getProperty("groovy.val.enabled", "true"));

    private static final String QUESTION_STR = "?";
    private static final String DOT_STR = ".";
    private static final String SUB_STR = "-";
    private static final String ASSIGN_STR = "=";
    private static final String VALUE_STR = "value";
    private static final String DOLLAR_STR = "$";
    private static final String CALL_STR = "call";
    private static final String THIS_STR = "this";
    private static final String SUPER_STR = "super";
    private static final String VOID_STR = "void";
    private static final String SLASH_STR = "/";
    private static final String TDQ_STR = "\"\"\"";
    private static final String TSQ_STR = "'''";
    private static final String SQ_STR = "'";
    private static final String DQ_STR = "\"";
    private static final String DOLLAR_SLASH_STR = "$/";

    // GROOVY-10355: a binary expression rebuilt from a "(name) +/- x" cast mis-parse; parents
    // re-associate it so the textual left-to-right grouping is preserved
    private static final String REPAIRED_PAREN_NAME_BINARY = "_REPAIRED_PAREN_NAME_BINARY";

    // GROOVY-10355: a cast whose operand is the binary-only keyword identifier "in" or "as"
    private static final String CAST_OF_BINARY_KEYWORD = "_CAST_OF_BINARY_KEYWORD";

    private static final Pattern BARE_NAME_PATTERN = Pattern.compile("[A-Za-z_$][A-Za-z0-9_$]*+(?:\\.[A-Za-z_$][A-Za-z0-9_$]*+)*+");

    private static final String CLASS_NAME = "_CLASS_NAME";
    private static final String INSIDE_PARENTHESES_LEVEL = "_INSIDE_PARENTHESES_LEVEL";
    private static final String IS_INSIDE_INSTANCEOF_EXPR = "_IS_INSIDE_INSTANCEOF_EXPR";
    private static final String NON_REIFIABLE_INSTANCEOF = "_NON_REIFIABLE_INSTANCEOF";
    private static final String IS_SWITCH_DEFAULT = "_IS_SWITCH_DEFAULT";
    private static final String SWITCH_DEFAULT_KEYWORD = "_SWITCH_DEFAULT_KEYWORD";
    private static final String IS_NUMERIC = "_IS_NUMERIC";
    private static final String IS_STRING = "_IS_STRING";
    private static final String IS_INTERFACE_WITH_DEFAULT_METHODS = "_IS_INTERFACE_WITH_DEFAULT_METHODS";
    private static final String IS_INSIDE_CONDITIONAL_EXPRESSION = "_IS_INSIDE_CONDITIONAL_EXPRESSION";
    private static final String IS_COMMAND_EXPRESSION = "_IS_COMMAND_EXPRESSION";
    private static final String IS_BUILT_IN_TYPE = "_IS_BUILT_IN_TYPE";
    private static final String PATH_EXPRESSION_BASE_EXPR = "_PATH_EXPRESSION_BASE_EXPR";
    private static final String PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES = "_PATH_EXPRESSION_BASE_EXPR_GENERICS_TYPES";
    private static final String PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN = "_PATH_EXPRESSION_BASE_EXPR_SAFE_CHAIN";
    private static final String CMD_EXPRESSION_BASE_EXPR = "_CMD_EXPRESSION_BASE_EXPR";
    private static final String TYPE_DECLARATION_MODIFIERS = "_TYPE_DECLARATION_MODIFIERS";
    private static final String COMPACT_CONSTRUCTOR_DECLARATION_MODIFIERS = "_COMPACT_CONSTRUCTOR_DECLARATION_MODIFIERS";
    private static final String CLASS_DECLARATION_CLASS_NODE = "_CLASS_DECLARATION_CLASS_NODE";
    private static final String VARIABLE_DECLARATION_VARIABLE_TYPE = "_VARIABLE_DECLARATION_VARIABLE_TYPE";
    private static final String ANONYMOUS_INNER_CLASS_SUPER_CLASS = "_ANONYMOUS_INNER_CLASS_SUPER_CLASS";
    private static final String INTEGER_LITERAL_TEXT = "_INTEGER_LITERAL_TEXT";
    private static final String FLOATING_POINT_LITERAL_TEXT = "_FLOATING_POINT_LITERAL_TEXT";
    private static final String ENCLOSING_INSTANCE_EXPRESSION = "_ENCLOSING_INSTANCE_EXPRESSION";
    private static final String IS_RECORD_GENERATED = "_IS_RECORD_GENERATED";
    private static final String RECORD_HEADER = "_RECORD_HEADER";
    private static final String RECORD_TYPE_NAME = "groovy.transform.RecordType";
}
