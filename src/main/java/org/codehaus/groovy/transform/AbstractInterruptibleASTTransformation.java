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
package org.codehaus.groovy.transform;

import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ASTNode;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassCodeVisitorSupport;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.ModuleNode;
import org.codehaus.groovy.ast.PropertyNode;
import org.codehaus.groovy.ast.expr.ClassExpression;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.DeclarationExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.DoWhileStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.ast.stmt.LoopingStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.stmt.WhileStatement;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.runtime.DefaultGroovyMethods;
import org.objectweb.asm.Opcodes;

import java.util.Arrays;
import java.util.List;

import static org.apache.groovy.ast.tools.AnnotatedNodeUtils.hasAnnotation;
import static org.apache.groovy.ast.tools.AnnotatedNodeUtils.isGenerated;
import static org.codehaus.groovy.ast.tools.GeneralUtils.args;
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ifS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.throwS;

/**
 * Base class for AST Transformations which will automatically throw an {@link InterruptedException} when
 * some conditions are met.
 *
 * @since 1.8.0
 */
public abstract class AbstractInterruptibleASTTransformation extends ClassCodeVisitorSupport implements ASTTransformation, Opcodes {

    /**
     * Name of the annotation member that controls a check at method entry.
     */
    protected static final String CHECK_METHOD_START_MEMBER = "checkOnMethodStart";
    private static final String APPLY_TO_ALL_CLASSES = "applyToAllClasses";
    private static final String APPLY_TO_ALL_MEMBERS = "applyToAllMembers";
    private static final String ENABLED = "enabled";
    /**
     * Name of the annotation member that names the exception to throw.
     */
    protected static final String THROWN_EXCEPTION_TYPE = "thrown";
    /**
     * Source unit being transformed. Set at the start of each {@link #visit}.
     */
    protected SourceUnit source;
    /**
     * Whether to wrap a method body with the interrupt check. Taken from
     * the annotation, and true when the member is omitted. Subclasses
     * consult this from their method visitor.
     */
    protected boolean checkOnMethodStart;
    /**
     * Whether every class in the source unit is visited. True only when
     * the annotation's {@code applyToAllMembers} and
     * {@code applyToAllClasses} members are both true. When false, only
     * the annotated class, or the script class, is visited.
     */
    protected boolean applyToAllClasses;
    /**
     * Whether every member is visited. Taken from the annotation, and true
     * when the member is omitted. When false, {@link #visit} limits itself
     * to the annotated method, field, or declaration and forces
     * {@link #applyToAllClasses} false.
     */
    protected boolean applyToAllMembers;
    /**
     * Exception constructed by the interrupt check. Taken from the
     * annotation's {@code thrown} member, or {@link InterruptedException}
     * when that member is omitted.
     */
    protected ClassNode thrownExceptionType;

    @Override
    protected SourceUnit getSourceUnit() {
        return source;
    }

    /**
     * Returns the annotation type this transformation accepts.
     * {@link #visit} rejects a call whose annotation is a different type.
     *
     * @return the annotation class node this transform handles
     */
    protected abstract ClassNode type();

    /**
     * Subclasses should implement this method to set the condition of the interruption statement
     */
    protected abstract Expression createCondition();

    /**
     * Subclasses should implement this method to provide good error resolution. 
     */
    protected abstract String getErrorMessage();

    /**
     * Copies {@code checkOnMethodStart}, {@code applyToAllMembers},
     * {@code applyToAllClasses}, and {@code thrown} from {@code node}.
     * Omitted members default to true, true, true, and
     * {@link InterruptedException}. {@code applyToAllClasses} is forced
     * false when {@code applyToAllMembers} is false.
     *
     * @param node annotation that triggered this transformation
     */
    protected void setupTransform(AnnotationNode node) {
        checkOnMethodStart = getBooleanAnnotationParameter(node, CHECK_METHOD_START_MEMBER, true);
        applyToAllMembers = getBooleanAnnotationParameter(node, APPLY_TO_ALL_MEMBERS, true);
        applyToAllClasses = applyToAllMembers && getBooleanAnnotationParameter(node, APPLY_TO_ALL_CLASSES, true);
        thrownExceptionType = getClassAnnotationParameter(node, THROWN_EXCEPTION_TYPE, ClassHelper.make(InterruptedException.class));
    }

    @Override
    public void visit(ASTNode[] nodes, SourceUnit source) {
        if (nodes.length != 2 || !(nodes[0] instanceof AnnotationNode) || !(nodes[1] instanceof AnnotatedNode)) {
            internalError("Expecting [AnnotationNode, AnnotatedNode] but got: " + Arrays.asList(nodes));
        }

        this.source = source;
        AnnotationNode node = (AnnotationNode) nodes[0];
        AnnotatedNode annotatedNode = (AnnotatedNode) nodes[1];

        if (!type().equals(node.getClassNode())) {
            internalError("Transformation called from wrong annotation: " + node.getClassNode().getName());
        }

        // an annotation with enabled=false only marks its node to be left out
        if (!getBooleanAnnotationParameter(node, ENABLED, true)) return;

        setupTransform(node);

        // should be limited to the current SourceUnit or propagated to the whole CompilationUnit
        final ModuleNode tree = source.getAST();
        if (applyToAllClasses) {
            // guard every class and method defined in this script
            if (tree != null) {
                final List<ClassNode> classes = tree.getClasses();
                for (ClassNode classNode : classes) {
                    visitClassUnlessDisabled(classNode);
                }
            }
        } else if (annotatedNode instanceof ClassNode) {
            // only guard this particular class
            visitClassUnlessDisabled((ClassNode) annotatedNode);
        } else if (!applyToAllMembers && annotatedNode instanceof MethodNode) {
            this.visitMethod((MethodNode) annotatedNode);
            visitClassUnlessDisabled(annotatedNode.getDeclaringClass());
        } else if (!applyToAllMembers && annotatedNode instanceof FieldNode) {
            this.visitField((FieldNode) annotatedNode);
            visitClassUnlessDisabled(annotatedNode.getDeclaringClass());
        } else if (!applyToAllMembers && annotatedNode instanceof DeclarationExpression) {
            this.visitDeclarationExpression((DeclarationExpression) annotatedNode);
            visitClassUnlessDisabled(annotatedNode.getDeclaringClass());
        } else {
            // only guard the script class
            if (tree != null) {
                final List<ClassNode> classes = tree.getClasses();
                for (ClassNode classNode : classes) {
                    if (classNode.isScript()) {
                        visitClassUnlessDisabled(classNode);
                    }
                }
            }
        }
    }

    private void visitClassUnlessDisabled(final ClassNode node) {
        if (!isDisabled(node, type())) visitClass(node);
    }

    /**
     * Skips a field whose own annotation turns this transformation off.
     */
    @Override
    public void visitField(final FieldNode node) {
        if (!isDisabled(node, type())) super.visitField(node);
    }

    /**
     * Skips a property whose own annotation turns this transformation off.
     */
    @Override
    public void visitProperty(final PropertyNode node) {
        if (!isDisabled(node, type())) super.visitProperty(node);
    }

    /**
     * Skips a declaration whose own annotation turns this transformation off.
     */
    @Override
    public void visitDeclarationExpression(final DeclarationExpression expression) {
        if (!isDisabled(expression, type())) super.visitDeclarationExpression(expression);
    }

    /**
     * Whether {@code node} carries an annotation of {@code type} with {@code enabled=false},
     * which leaves the node out of the checks that another annotation of that type adds.
     */
    static boolean isDisabled(final AnnotatedNode node, final ClassNode type) {
        for (AnnotationNode annotation : node.getAnnotations(type)) {
            if (!getBooleanAnnotationParameter(annotation, ENABLED, true)) return true;
        }
        return false;
    }

    /**
     * Reads a boolean annotation member. A missing member yields
     * {@code defaultValue}. A constant is converted with Groovy's
     * {@code as Boolean} coercion.
     * <p>Fails with {@link GroovyBugError} when the member is present but is not a constant, or cannot be coerced to {@code boolean}.
     *
     * @param node annotation to read
     * @param parameterName member name
     * @param defaultValue used when the member is absent
     * @return the member as a boolean, or {@code defaultValue}
     */
    protected static boolean getBooleanAnnotationParameter(AnnotationNode node, String parameterName, boolean defaultValue) {
        Expression member = node.getMember(parameterName);
        if (member != null) {
            if (member instanceof ConstantExpression) {
                try {
                    return DefaultGroovyMethods.asType(((ConstantExpression) member).getValue(), Boolean.class);
                } catch (Exception e) {
                    internalError("Expecting boolean value for " + parameterName + " annotation parameter. Found " + member + "member");
                }
            } else {
                internalError("Expecting boolean value for " + parameterName + " annotation parameter. Found " + member + "member");
            }
        }
        return defaultValue;
    }

    /**
     * Reads a class annotation member. A missing member yields
     * {@code defaultValue}. A class expression yields its type.
     * <p>Fails with {@link GroovyBugError} when the member is present but is not a class expression.
     *
     * @param node annotation to read
     * @param parameterName member name
     * @param defaultValue used when the member is absent
     * @return the member's class node, or {@code defaultValue}
     */
    protected static ClassNode getClassAnnotationParameter(AnnotationNode node, String parameterName, ClassNode defaultValue) {
        Expression member = node.getMember(parameterName);
        if (member != null) {
            if (member instanceof ClassExpression) {
                try {
                    return member.getType();
                } catch (Exception e) {
                    internalError("Expecting class value for " + parameterName + " annotation parameter. Found " + member + "member");
                }
            } else {
                internalError("Expecting class value for " + parameterName + " annotation parameter. Found " + member + "member");
            }
        }
        return defaultValue;
    }

    /**
     * Throws a bug error prefixed with {@code Internal error:}.
     * <p>Fails with {@link GroovyBugError} always.
     *
     * @param message detail appended to that prefix
     */
    protected static void internalError(String message) {
        throw new GroovyBugError("Internal error: " + message);
    }

    /**
     * @return Returns the interruption check statement.
     */
    protected Statement createInterruptStatement() {
        return ifS(createCondition(),
                throwS(
                        ctorX(thrownExceptionType, args(constX(getErrorMessage())))
                )
        );
    }

    /**
     * Takes a statement and wraps it into a block statement which first element is the interruption check statement.
     *
     * @param statement the statement to be wrapped
     * @return a {@link BlockStatement block statement}   which first element is for checking interruption, and the
     *         second one the statement to be wrapped.
     */
    protected final Statement wrapBlock(Statement statement) {
        BlockStatement stmt = new BlockStatement();
        stmt.addStatement(createInterruptStatement());
        stmt.addStatement(statement);
        return stmt;
    }

    @Override
    public final void visitForLoop(ForStatement forStatement) {
        visitLoop(forStatement);
        super.visitForLoop(forStatement); 
    }

    /**
     * Shortcut method which avoids duplicating code for every type of loop.
     * Actually wraps the loopBlock of different types of loop statements.
     */
    private void visitLoop(LoopingStatement loopStatement) {
        Statement statement = loopStatement.getLoopBlock();
        loopStatement.setLoopBlock(wrapBlock(statement));
    }

    @Override
    public final void visitDoWhileLoop(DoWhileStatement doWhileStatement) {
        visitLoop(doWhileStatement); 
        super.visitDoWhileLoop(doWhileStatement);
    }

    @Override
    public final void visitWhileLoop(WhileStatement whileStatement) {
        visitLoop(whileStatement);
        super.visitWhileLoop(whileStatement);
    }

    /**
     * Whether a method of a record goes without the check at its start. A native record's
     * generated methods can be written as bytecode that ends the method, so nothing can go
     * before it. A record's generated {@code copyWith}, like its constructors and accessors,
     * only builds a value from the components, so it goes without the check in an emulated
     * record too.
     */
    static boolean isUncheckedRecordMethod(final MethodNode method) {
        if (!isGenerated(method)) return false;
        ClassNode type = method.getDeclaringClass();
        return type.isRecord() || (RecordTypeASTTransformation.COPY_WITH.equals(method.getName())
                && hasAnnotation(type, RecordTypeASTTransformation.MY_TYPE));
    }
}
