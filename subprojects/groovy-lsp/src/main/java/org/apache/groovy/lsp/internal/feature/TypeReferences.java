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

import org.apache.groovy.lsp.internal.position.Positions;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassCodeVisitorSupport;
import org.codehaus.groovy.ast.ClassNode;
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
import org.codehaus.groovy.ast.expr.TupleExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.CatchStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.control.SourceUnit;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every place a module writes the name of a class: the class declaration,
 * its constructors, and each type reference the compiler kept a source
 * position for (declared, parameter and return types, casts, generic
 * arguments and bounds, {@code extends} and {@code implements},
 * {@code throws}, {@code catch}, imports, annotations, class literals and
 * constructor calls).
 * <p>
 * A span counts only where the source text there is the class's simple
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

    private final String text;
    private final Map<String, Segment> segments = new LinkedHashMap<>();

    private TypeReferences(final String text) {
        this.text = text;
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
        super.visitConstructorCallExpression(call);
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
            reference(node.getType(), null);
        }
    }

    private void declaration(final ClassNode classNode) {
        if (classNode.getLineNumber() <= 0) {
            return;
        }
        if (!classNode.isScript() && !(classNode instanceof InnerClassNode inner && inner.isAnonymous())) {
            name(classNode, classNode, false);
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
            name(constructor, owner, true);
        }
    }

    /**
     * The first time a declaration's span writes the class name, after its
     * annotations. A constructor's name is followed by its parameter list.
     */
    private void name(final AnnotatedNode node, final ClassNode type, final boolean constructor) {
        String name = simpleName(type);
        int line = node.getLineNumber();
        int column = node.getColumnNumber();
        for (AnnotationNode annotation : node.getAnnotations()) {
            if (annotation.getLastLineNumber() > line
                    || (annotation.getLastLineNumber() == line && annotation.getLastColumnNumber() > column)) {
                line = annotation.getLastLineNumber();
                column = annotation.getLastColumnNumber();
            }
        }
        int lastLine = node.getLastLineNumber() > 0 ? node.getLastLineNumber() : line;
        for (int at = line; at <= lastLine; at++) {
            int[] cps = Positions.lineText(text, at).codePoints().toArray();
            int from = at == line ? Math.max(column - 1, 0) : 0;
            int to = at == node.getLastLineNumber() && node.getLastColumnNumber() > 0
                    ? Math.min(cps.length, node.getLastColumnNumber() - 1) : cps.length;
            int hit = indexOfWord(cps, name, from, to);
            if (hit >= 0) {
                int end = hit + name.codePointCount(0, name.length());
                if (!constructor || opensParameters(cps, end)) {
                    add(new Segment(at, hit + 1, end + 1, type, true));
                }
                return;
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
        generics(type.getGenericsTypes());
    }

    /**
     * Matches the dotted name at the start of {@code span} against the
     * class and its outer classes, from the last name back. Matching stops
     * at the first name that differs, which is a package or an alias.
     */
    private void qualifiedName(final ASTNode span, final ClassNode type) {
        int line = span.getLineNumber();
        int[] cps = Positions.lineText(text, line).codePoints().toArray();
        int to = span.getLastLineNumber() == line && span.getLastColumnNumber() > 0
                ? Math.min(cps.length, span.getLastColumnNumber() - 1) : cps.length;
        int i = Math.max(span.getColumnNumber() - 1, 0);
        while (i < to && (cps[i] == '.' || Character.isWhitespace(cps[i]))) {
            i++;
        }
        List<int[]> names = new ArrayList<>();
        while (i < to && Character.isJavaIdentifierStart(cps[i])) {
            int start = i;
            while (i < to && Character.isJavaIdentifierPart(cps[i])) {
                i++;
            }
            names.add(new int[]{start, i});
            if (i + 1 < to && cps[i] == '.' && Character.isJavaIdentifierStart(cps[i + 1])) {
                i++;
            } else {
                break;
            }
        }
        // Order.class, Outer.this and Outer.super end in a keyword, not a class
        if (names.size() > 1) {
            int[] last = names.get(names.size() - 1);
            String word = new String(cps, last[0], last[1] - last[0]);
            if ("class".equals(word) || "this".equals(word) || "super".equals(word)) {
                names.remove(names.size() - 1);
            }
        }
        ClassNode current = type;
        while (current.isArray()) {
            current = current.getComponentType();
        }
        current = current.redirect();
        for (int k = names.size() - 1; k >= 0 && current != null; k--) {
            int[] name = names.get(k);
            if (!simpleName(current).equals(new String(cps, name[0], name[1] - name[0]))) {
                return;
            }
            add(new Segment(line, name[0] + 1, name[1] + 1, current, false));
            current = current.getOuterClass();
        }
    }

    private void add(final Segment segment) {
        segments.putIfAbsent(segment.line() + ":" + segment.column(), segment);
    }

    private static boolean opensParameters(final int[] cps, final int from) {
        int i = from;
        while (i < cps.length && Character.isWhitespace(cps[i])) {
            i++;
        }
        return i < cps.length && cps[i] == '(';
    }

    private static int indexOfWord(final int[] cps, final String name, final int from, final int to) {
        int[] word = name.codePoints().toArray();
        for (int i = Math.max(from, 0); i + word.length <= to; i++) {
            boolean match = true;
            for (int j = 0; j < word.length && match; j++) {
                match = cps[i + j] == word[j];
            }
            if (match && (i == 0 || !Character.isJavaIdentifierPart(cps[i - 1]))
                    && (i + word.length >= cps.length || !Character.isJavaIdentifierPart(cps[i + word.length]))) {
                return i;
            }
        }
        return -1;
    }
}
