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
package org.apache.groovy.lsp.internal.feature;

import org.antlr.v4.runtime.Token;
import org.apache.groovy.ast.pattern.MatchPattern.RecordPattern;
import org.apache.groovy.ast.pattern.MatchPattern.RestPattern;
import org.apache.groovy.ast.pattern.MatchPattern.TypePattern;
import org.apache.groovy.lsp.internal.compile.Identifiers;
import org.apache.groovy.lsp.internal.util.GroovySourceTokens;
import org.apache.groovy.parser.antlr4.GroovyLexer;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassCodeVisitorSupport;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.CompileUnit;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.GenericsType;
import org.codehaus.groovy.ast.ImportNode;
import org.codehaus.groovy.ast.InnerClassNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.ModuleNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.expr.ArrayExpression;
import org.codehaus.groovy.ast.expr.CastExpression;
import org.codehaus.groovy.ast.expr.ClassExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.ConstructorCallExpression;
import org.codehaus.groovy.ast.expr.DeclarationExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.PatternExpression;
import org.codehaus.groovy.ast.expr.TupleExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.CatchStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.control.SourceUnit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every place a module writes the name of a class: the class declaration,
 * its constructors, and each type reference the compiler kept a source
 * position for (declared, parameter and return types, casts, generic
 * arguments and bounds, {@code extends} and {@code implements},
 * {@code throws}, {@code catch}, patterns, imports, annotations, class
 * literals and constructor calls).
 * <p>
 * Names are read from the lexer's tokens, so comments and spacing do not
 * matter. A span counts only where the token there is the class's simple
 * name. A qualified name such as {@code Order.Line} gives one segment for
 * each class it names, so renaming {@code Order} also rewrites that
 * qualifier. An import alias is not the class's name and is left alone.
 */
final class TypeReferences extends ClassCodeVisitorSupport {

    /**
     * One written class name, in compiler coordinates: 1-based line,
     * 1-based column and an exclusive last column.
     *
     * @param line line
     * @param column first column
     * @param lastColumn exclusive last column
     * @param type the class the name stands for
     * @param declaration whether this is the name in the class declaration or one of its constructors
     */
    record Segment(int line, int column, int lastColumn, ClassNode type, boolean declaration) {

        boolean names(final ClassNode target) {
            return target != null && type.getName().equals(target.getName());
        }

        boolean contains(final int caretLine, final int caretColumn) {
            return line == caretLine && caretColumn >= column && caretColumn <= lastColumn;
        }
    }

    /** The source's tokens, without comments and newlines. */
    private final List<Token> tokens;
    private final Map<String, Segment> segments = new LinkedHashMap<>();

    private TypeReferences(final String text) {
        this.tokens = significant(GroovySourceTokens.tokenizeLenient(text));
    }

    /**
     * @param module module AST
     * @param text source the module was compiled from
     * @return the segments in source order of discovery, without duplicates
     */
    static List<Segment> of(final ModuleNode module, final String text) {
        if (module == null || text == null) {
            return List.of();
        }
        TypeReferences collector = new TypeReferences(text);
        collector.imports(module);
        for (ClassNode classNode : module.getClasses()) {
            collector.declaration(classNode);
            collector.visitClass(classNode);
        }
        return new ArrayList<>(collector.segments.values());
    }

    /**
     * @param module module AST
     * @param text source
     * @param line 1-based caret line
     * @param column 1-based caret column
     * @return the segment under the caret, or {@code null}
     */
    static Segment at(final ModuleNode module, final String text, final int line, final int column) {
        for (Segment segment : of(module, text)) {
            if (segment.contains(line, column)) {
                return segment;
            }
        }
        return null;
    }

    /**
     * Whether {@code text} may write {@code name}, without tokenizing it.
     * {@code "$Order"} counts, though {@code $} can be part of an identifier.
     *
     * @param text source
     * @param name simple class name
     * @return {@code false} when the name is not there
     */
    static boolean mayName(final String text, final String name) {
        return Identifiers.containsWord(text, name) || (text != null && text.contains('$' + name));
    }

    /**
     * Whether each identifier {@code name} in the source is a class name
     * {@link #of} found and the compiler resolved. Otherwise the source may
     * name a class where no reference is known, and replacing the known ones
     * could break it. Comments and strings do not count.
     *
     * @param module module AST
     * @param text source the module was compiled from
     * @param name simple class name
     * @return {@code true} when no use of the name is unexplained
     */
    static boolean explain(final ModuleNode module, final String text, final String name) {
        List<Token> strict = significant(GroovySourceTokens.tokenize(text));
        if (strict.isEmpty()) {
            return false;
        }
        Map<String, Segment> found = new HashMap<>();
        for (Segment segment : of(module, text)) {
            found.put(key(segment.line(), segment.column()), segment);
        }
        for (Token token : strict) {
            if (name.equals(token.getText())) {
                Segment segment = found.get(key(token.getLine(), column(token)));
                if (segment == null || !(segment.type().isResolved() || segment.type().isPrimaryClassNode())) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * The name a class is written with: {@code Line} for {@code demo.Order$Line}.
     *
     * @param type class
     * @return its simple name
     */
    static String simpleName(final ClassNode type) {
        String name = type.getNameWithoutPackage();
        int dollar = name.lastIndexOf('$');
        return dollar < 0 ? name : name.substring(dollar + 1);
    }

    @Override
    protected SourceUnit getSourceUnit() {
        return null;
    }

    @Override
    public void visitImports(final ModuleNode node) {
        // imports belong to the module; of() reads them once
    }

    @Override
    public void visitField(final FieldNode node) {
        reference(node.getOriginType(), null);
        super.visitField(node);
    }

    @Override
    protected void visitConstructorOrMethod(final MethodNode node, final boolean isConstructor) {
        if (isConstructor) {
            constructorName((ConstructorNode) node);
        } else {
            reference(node.getReturnType(), null);
        }
        generics(node.getGenericsTypes());
        parameters(node.getParameters());
        for (Parameter parameter : node.getParameters()) {
            if (parameter.hasInitialExpression()) {
                parameter.getInitialExpression().visit(this);
            }
        }
        if (node.getExceptions() != null) {
            for (ClassNode exception : node.getExceptions()) {
                reference(exception, null);
            }
        }
        super.visitConstructorOrMethod(node, isConstructor);
    }

    @Override
    protected void visitAnnotation(final AnnotationNode node) {
        reference(node.getClassNode(), null);
        super.visitAnnotation(node);
    }

    @Override
    public void visitDeclarationExpression(final DeclarationExpression expression) {
        Expression left = expression.getLeftExpression();
        if (left instanceof VariableExpression variable) {
            reference(variable.getOriginType(), null);
        } else if (left instanceof TupleExpression tuple) {
            for (Expression element : tuple.getExpressions()) {
                if (element instanceof VariableExpression variable) {
                    reference(variable.getOriginType(), null);
                }
            }
        }
        super.visitDeclarationExpression(expression);
    }

    @Override
    public void visitCastExpression(final CastExpression expression) {
        reference(expression.getType(), null);
        super.visitCastExpression(expression);
    }

    @Override
    public void visitClassExpression(final ClassExpression expression) {
        reference(expression.getType(), expression);
        super.visitClassExpression(expression);
    }

    @Override
    public void visitConstructorCallExpression(final ConstructorCallExpression call) {
        // an anonymous class is in the module's classes, and its supertype is read there
        if (!call.isUsingAnonymousInnerClass()) {
            reference(call.getType(), null);
        }
        generics(call.getGenericsTypes());
        super.visitConstructorCallExpression(call);
    }

    @Override
    public void visitPatternExpression(final PatternExpression expression) {
        expression.getPattern().forEach(pattern -> {
            if (pattern instanceof TypePattern typed) {
                reference(typed.type(), null);
            } else if (pattern instanceof RecordPattern record) {
                reference(record.type(), null);
            } else if (pattern instanceof RestPattern rest) {
                reference(rest.type(), null);
            }
        });
        super.visitPatternExpression(expression);
    }

    @Override
    public void visitArrayExpression(final ArrayExpression expression) {
        reference(expression.getElementType(), null);
        super.visitArrayExpression(expression);
    }

    @Override
    public void visitMethodCallExpression(final MethodCallExpression call) {
        generics(call.getGenericsTypes());
        super.visitMethodCallExpression(call);
    }

    @Override
    public void visitCatchStatement(final CatchStatement statement) {
        Parameter variable = statement.getVariable();
        reference(variable == null ? statement.getExceptionType() : variable.getOriginType(), null);
        super.visitCatchStatement(statement);
    }

    @Override
    public void visitForLoop(final ForStatement loop) {
        parameters(new Parameter[]{loop.getIndexVariable(), loop.getValueVariable()});
        super.visitForLoop(loop);
    }

    @Override
    public void visitClosureExpression(final ClosureExpression expression) {
        if (expression.isParameterSpecified()) {
            parameters(expression.getParameters());
        }
        super.visitClosureExpression(expression);
    }

    private void imports(final ModuleNode module) {
        List<ImportNode> imports = new ArrayList<>(module.getImports());
        imports.addAll(module.getStaticImports().values());
        imports.addAll(module.getStaticStarImports().values());
        for (ImportNode node : imports) {
            visitAnnotations(node);
            reference(node.getType(), null);
            if (node.getFieldName() != null) {
                importedMember(node);
            }
        }
        for (ImportNode node : module.getStarImports()) {
            visitAnnotations(node);
            names(importedName(node), sourceClass(module.getUnit(), node.getPackageName()));
        }
    }

    /**
     * {@code import static demo.Order.Line} may import a nested class, which
     * the import node keeps only as a member name.
     */
    private void importedMember(final ImportNode node) {
        for (ClassNode owner = node.getType().redirect(); owner != null; owner = owner.getSuperClass()) {
            for (Iterator<InnerClassNode> it = owner.getInnerClasses(); it.hasNext(); ) {
                InnerClassNode inner = it.next();
                if (simpleName(inner).equals(node.getFieldName())) {
                    names(importedName(node), inner);
                    return;
                }
            }
        }
    }

    /** The tokens of the dotted name an import writes, without any alias. */
    private List<Token> importedName(final ImportNode node) {
        int i = indexAt(node.getLineNumber(), node.getColumnNumber());
        while (i < tokens.size() && tokens.get(i).getType() != GroovyLexer.IMPORT) {
            i = isAnnotation(i) ? afterAnnotation(i) : i + 1;
        }
        i += type(i + 1) == GroovyLexer.STATIC ? 2 : 1;
        return dottedName(i, tokens.size());
    }

    /**
     * The class being compiled that {@code import demo.Order.*} names, or
     * {@code null} when the name is a package or a compiled class.
     */
    private static ClassNode sourceClass(final CompileUnit unit, final String packageName) {
        if (unit == null || packageName == null) {
            return null;
        }
        String name = packageName.endsWith(".") ? packageName.substring(0, packageName.length() - 1) : packageName;
        while (true) {
            ClassNode found = unit.getClass(name);
            int dot = name.lastIndexOf('.');
            if (found != null || dot < 0) {
                return found;
            }
            name = name.substring(0, dot) + '$' + name.substring(dot + 1);
        }
    }

    private void declaration(final ClassNode classNode) {
        if (classNode.getLineNumber() <= 0) {
            return;
        }
        if (!classNode.isScript() && !(classNode instanceof InnerClassNode inner && inner.isAnonymous())) {
            declaredName(classNode);
        }
        reference(classNode.getUnresolvedSuperClass(false), null);
        if (classNode.getInterfaces() != null) {
            for (ClassNode face : classNode.getInterfaces()) {
                reference(face, null);
            }
        }
        generics(classNode.getGenericsTypes());
    }

    private void constructorName(final ConstructorNode constructor) {
        ClassNode owner = constructor.getDeclaringClass();
        if (owner != null && constructor.getLineNumber() > 0 && !constructor.isSynthetic()) {
            constructorName(constructor, owner);
        }
    }

    /**
     * The name after {@code class}, {@code record} and so on, and the names
     * of compact constructors, which have no node of their own.
     */
    private void declaredName(final ClassNode classNode) {
        int i = indexAt(classNode.getLineNumber(), classNode.getColumnNumber());
        int end = endIndex(classNode);
        while (i < end && !isClassKeyword(type(i))) {
            i = isAnnotation(i) ? afterAnnotation(i) : i + 1;
        }
        String name = simpleName(classNode);
        if (i + 1 >= end || !name.equals(tokens.get(i + 1).getText())) {
            return;
        }
        add(tokens.get(i + 1), classNode, true);
        int depth = 0;
        for (i += 2; i < end; i++) {
            switch (type(i)) {
                case GroovyLexer.LBRACE, GroovyLexer.LPAREN, GroovyLexer.LBRACK -> depth++;
                case GroovyLexer.RBRACE, GroovyLexer.RPAREN, GroovyLexer.RBRACK -> depth--;
                default -> {
                    if (depth == 1 && type(i + 1) == GroovyLexer.LBRACE && name.equals(tokens.get(i).getText())
                            && !endsTypeClause(i)) {
                        add(tokens.get(i), classNode, true);
                    }
                }
            }
        }
    }

    /** The constructor's name is the one its parameter list follows. */
    private void constructorName(final ConstructorNode constructor, final ClassNode owner) {
        String name = simpleName(owner);
        int end = endIndex(constructor);
        int i = indexAt(constructor.getLineNumber(), constructor.getColumnNumber());
        while (i < end && type(i) != GroovyLexer.LBRACE) {
            if (isAnnotation(i)) {
                i = afterAnnotation(i);
            } else if (name.equals(tokens.get(i).getText()) && type(i + 1) == GroovyLexer.LPAREN) {
                add(tokens.get(i), owner, true);
                return;
            } else {
                i++;
            }
        }
    }

    private void parameters(final Parameter[] parameters) {
        if (parameters == null) {
            return;
        }
        for (Parameter parameter : parameters) {
            if (parameter != null) {
                reference(parameter.getOriginType(), null);
            }
        }
    }

    private void generics(final GenericsType[] generics) {
        if (generics == null) {
            return;
        }
        for (GenericsType generic : generics) {
            if (generic == null) {
                continue;
            }
            if (!generic.isPlaceholder() && !generic.isWildcard()) {
                reference(generic.getType(), null);
            } else {
                visitAnnotations(generic.getType().getTypeAnnotations());
            }
            if (generic.getUpperBounds() != null) {
                for (ClassNode bound : generic.getUpperBounds()) {
                    reference(bound, null);
                }
            }
            reference(generic.getLowerBound(), null);
        }
    }

    /**
     * Records the names a type reference writes. A placeholder such as
     * {@code T} reports its bound's name, so it is skipped; its bounds are
     * read where it is declared.
     */
    private void reference(final ClassNode type, final ASTNode fallback) {
        if (type == null || type.isGenericsPlaceHolder()) {
            return;
        }
        if (type.getLineNumber() > 0) {
            // a class declaration is not a reference to itself; declaration() reads its name
            if (type.isRedirectNode()) {
                qualifiedName(type, type);
            }
        } else if (fallback != null && fallback.getLineNumber() > 0) {
            qualifiedName(fallback, type);
        }
        if (type.isArray()) {
            reference(type.getComponentType(), null);
        }
        visitAnnotations(type.getTypeAnnotations());
        generics(type.getGenericsTypes());
        reference(type.getOuterClassType(), null); // Outer<Order>.Inner
    }

    /**
     * Matches the dotted name at the start of {@code span} against the
     * class and its outer classes, from the last name back. Matching stops
     * at the first name that differs, which is a package or an alias.
     */
    private void qualifiedName(final ASTNode span, final ClassNode type) {
        int i = indexAt(span.getLineNumber(), span.getColumnNumber());
        int end = endIndex(span);
        if (i < end && type(i) == GroovyLexer.DOT) {
            i++;
        } else if (i < end && type(i) == GroovyLexer.LBRACK) {
            i = beforeDimensions(i); // Order[]::new has the position of its brackets
        }
        List<Token> names = dottedName(i, end);
        // Order.class, Outer.this and Outer.super end in a keyword, not a class
        if (names.size() > 1) {
            switch (names.get(names.size() - 1).getType()) {
                case GroovyLexer.CLASS, GroovyLexer.THIS, GroovyLexer.SUPER -> names.remove(names.size() - 1);
                default -> { }
            }
        }
        ClassNode named = type;
        while (named.isArray()) {
            named = named.getComponentType();
        }
        names(names, named.redirect());
    }

    private void names(final List<Token> names, final ClassNode type) {
        ClassNode current = type;
        for (int k = names.size() - 1; k >= 0 && current != null; k--) {
            if (!simpleName(current).equals(names.get(k).getText())) {
                return;
            }
            add(names.get(k), current, false);
            current = current.getOuterClass();
        }
    }

    /**
     * The names of a dotted name from token {@code from}, skipping
     * annotations and the type arguments of an enclosing class, as in
     * {@code Outer<String>.@Mark Inner}.
     */
    private List<Token> dottedName(final int from, final int end) {
        List<Token> names = new ArrayList<>();
        int i = from;
        while (i < end) {
            while (isAnnotation(i)) {
                i = afterAnnotation(i);
            }
            if (i >= end || !isWord(tokens.get(i))) {
                break;
            }
            names.add(tokens.get(i++));
            if (type(i) == GroovyLexer.LT) {
                i = afterGroup(i, GroovyLexer.LT, GroovyLexer.GT);
            }
            if (type(i) != GroovyLexer.DOT) {
                break;
            }
            i++;
        }
        return names;
    }

    private void add(final Token token, final ClassNode type, final boolean declaration) {
        int column = column(token);
        int length = token.getText().codePointCount(0, token.getText().length());
        segments.putIfAbsent(key(token.getLine(), column),
                new Segment(token.getLine(), column, column + length, type, declaration));
    }

    private static String key(final int line, final int column) {
        return line + ":" + column;
    }

    private static int column(final Token token) {
        return token.getCharPositionInLine() + 1;
    }

    /** The lexer gives a comment the type of a newline. */
    private static List<Token> significant(final List<Token> all) {
        return all.stream().filter(token -> token.getType() != GroovyLexer.NL).toList();
    }

    /** The type of token {@code i}, or {@link Token#EOF} past the last one. */
    private int type(final int i) {
        return i < tokens.size() ? tokens.get(i).getType() : Token.EOF;
    }

    /** Index of the first token at or after a position in compiler coordinates. */
    private int indexAt(final int line, final int column) {
        int low = 0;
        int high = tokens.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            Token token = tokens.get(mid);
            if (token.getLine() < line || (token.getLine() == line && column(token) < column)) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    private int endIndex(final ASTNode node) {
        return node.getLastLineNumber() > 0 ? indexAt(node.getLastLineNumber(), node.getLastColumnNumber())
                : indexAt(node.getLineNumber() + 1, 1);
    }

    /** Index of the first name of the array type whose {@code [} is token {@code at}. */
    private int beforeDimensions(final int at) {
        int i = at;
        while (i > 1 && type(i - 1) == GroovyLexer.RBRACK && type(i - 2) == GroovyLexer.LBRACK) {
            i -= 2;
        }
        i = Math.max(i - 1, 0);
        while (i > 1 && type(i - 1) == GroovyLexer.DOT) {
            i -= 2;
        }
        return i;
    }

    private static boolean isWord(final Token token) {
        return Character.isJavaIdentifierStart(token.getText().codePointAt(0));
    }

    private static boolean isClassKeyword(final int type) {
        return switch (type) {
            case GroovyLexer.CLASS, GroovyLexer.INTERFACE, GroovyLexer.ENUM, GroovyLexer.TRAIT, GroovyLexer.RECORD -> true;
            default -> false;
        };
    }

    /** Whether token {@code i} ends a clause before a body, as in {@code throws Order {}}. */
    private boolean endsTypeClause(final int i) {
        return switch (type(i - 1)) {
            case GroovyLexer.THROWS, GroovyLexer.EXTENDS, GroovyLexer.IMPLEMENTS, GroovyLexer.PERMITS,
                 GroovyLexer.COMMA, GroovyLexer.DOT -> true;
            default -> false;
        };
    }

    private boolean isAnnotation(final int i) {
        return type(i) == GroovyLexer.AT && type(i + 1) != GroovyLexer.INTERFACE;
    }

    /** Index after the annotation whose {@code @} is token {@code at}. */
    private int afterAnnotation(final int at) {
        int i = at + 2;
        while (type(i) == GroovyLexer.DOT) {
            i += 2;
        }
        return type(i) == GroovyLexer.LPAREN ? afterGroup(i, GroovyLexer.LPAREN, GroovyLexer.RPAREN) : i;
    }

    /** Index after the bracket that closes the one at {@code from}. */
    private int afterGroup(final int from, final int open, final int close) {
        int depth = 0;
        for (int i = from; i < tokens.size(); i++) {
            if (type(i) == open) {
                depth++;
            } else if (type(i) == close && --depth == 0) {
                return i + 1;
            }
        }
        return tokens.size();
    }
}
