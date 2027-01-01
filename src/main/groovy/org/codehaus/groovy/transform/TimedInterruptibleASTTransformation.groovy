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
package org.codehaus.groovy.transform

import groovy.transform.AutoFinal
import groovy.transform.CompileStatic
import groovy.transform.TimedInterrupt
import org.codehaus.groovy.ast.ASTNode
import org.codehaus.groovy.ast.AnnotatedNode
import org.codehaus.groovy.ast.AnnotationNode
import org.codehaus.groovy.ast.ClassCodeVisitorSupport
import org.codehaus.groovy.ast.ClassHelper
import org.codehaus.groovy.ast.ClassNode
import org.codehaus.groovy.ast.FieldNode
import org.codehaus.groovy.ast.MethodNode
import org.codehaus.groovy.ast.PropertyNode
import org.codehaus.groovy.ast.expr.ClosureExpression
import org.codehaus.groovy.ast.expr.ConstantExpression
import org.codehaus.groovy.ast.expr.DeclarationExpression
import org.codehaus.groovy.ast.expr.Expression
import org.codehaus.groovy.ast.stmt.BlockStatement
import org.codehaus.groovy.ast.stmt.DoWhileStatement
import org.codehaus.groovy.ast.stmt.ForStatement
import org.codehaus.groovy.ast.stmt.LoopingStatement
import org.codehaus.groovy.ast.stmt.Statement
import org.codehaus.groovy.ast.stmt.WhileStatement
import org.codehaus.groovy.control.SourceUnit

import java.lang.reflect.Modifier
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

import static org.codehaus.groovy.ast.tools.GeneralUtils.args
import static org.codehaus.groovy.ast.tools.GeneralUtils.block
import static org.codehaus.groovy.ast.tools.GeneralUtils.callX
import static org.codehaus.groovy.ast.tools.GeneralUtils.classX
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX
import static org.codehaus.groovy.ast.tools.GeneralUtils.ctorX
import static org.codehaus.groovy.ast.tools.GeneralUtils.ifS
import static org.codehaus.groovy.ast.tools.GeneralUtils.ltX
import static org.codehaus.groovy.ast.tools.GeneralUtils.plusX
import static org.codehaus.groovy.ast.tools.GeneralUtils.propX
import static org.codehaus.groovy.ast.tools.GeneralUtils.throwS
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX
import static org.codehaus.groovy.transform.AbstractInterruptibleASTTransformation.isDisabled
import static org.codehaus.groovy.transform.AbstractInterruptibleASTTransformation.isUncheckedRecordMethod

/**
 * Allows "interrupt-safe" executions of scripts by adding timer expiration
 * checks on loops (for, while, do) and first statement of closures. By default,
 * also adds an interrupt check statement on the beginning of method calls.
 *
 * @see groovy.transform.ThreadInterrupt
 * @since 1.8.0
 */
@AutoFinal @CompileStatic @GroovyASTTransformation
class TimedInterruptibleASTTransformation extends AbstractASTTransformation {

    private static final ClassNode MY_TYPE = ClassHelper.make(TimedInterrupt)
    private static final String CHECK_METHOD_START_MEMBER = 'checkOnMethodStart'
    private static final String APPLY_TO_ALL_CLASSES = 'applyToAllClasses'
    private static final String APPLY_TO_ALL_MEMBERS = 'applyToAllMembers'
    private static final String THROWN_EXCEPTION_TYPE = 'thrown'

    /**
     * Applies the timed interrupt transformation to the annotated target.
     *
     * @param nodes the annotation node and annotated AST node
     * @param source the source unit containing the annotation
     */
    @Override
    void visit(ASTNode[] nodes, SourceUnit source) {
        init(nodes, source)
        AnnotationNode node = (AnnotationNode) nodes[0]
        AnnotatedNode annotatedNode = (AnnotatedNode) nodes[1]
        if (!MY_TYPE.equals(node.classNode)) {
            internalError("Transformation called from wrong annotation: $node.classNode.name")
        }
        // an annotation with enabled=false only marks its node to be left out
        if (memberHasValue(node, 'enabled', false)) return
        if (node.getMember('value') == null) {
            addError('@TimedInterrupt needs a value unless enabled is false', node)
            return
        }

        def checkOnMethodStart = getConstantAnnotationParameter(node, CHECK_METHOD_START_MEMBER, Boolean.TYPE, true)
        def applyToAllMembers = getConstantAnnotationParameter(node, APPLY_TO_ALL_MEMBERS, Boolean.TYPE, true)
        def applyToAllClasses = applyToAllMembers ? getConstantAnnotationParameter(node, APPLY_TO_ALL_CLASSES, Boolean.TYPE, true) : false
        def maximum = getConstantAnnotationParameter(node, 'value', Long.TYPE, Long.MAX_VALUE)
        def thrown = AbstractInterruptibleASTTransformation.getClassAnnotationParameter(node, THROWN_EXCEPTION_TYPE, ClassHelper.make(TimeoutException))

        Expression unit = node.getMember('unit') ?: propX(classX(TimeUnit), 'SECONDS')

        // should be limited to the current SourceUnit or propagated to the whole CompilationUnit
        // DO NOT inline visitor creation in code below. It has state that must not persist between calls
        if (applyToAllClasses) {
            // guard every class and method defined in this script
            source.AST?.classes?.each { ClassNode it ->
                def visitor = new TimedInterruptionVisitor(source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, unit, thrown, node.hashCode())
                visitor.visitClass(it)
            }
        } else if (annotatedNode instanceof ClassNode) {
            // only guard this particular class
            def visitor = new TimedInterruptionVisitor(source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, unit, thrown, node.hashCode())
            visitor.visitClass annotatedNode
        } else if (!applyToAllMembers && annotatedNode instanceof MethodNode) {
            // only guard this particular method (plus initCode for class)
            def visitor = new TimedInterruptionVisitor(source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, unit, thrown, node.hashCode())
            visitor.visitMethod annotatedNode
            visitor.visitClass annotatedNode.declaringClass
        } else if (!applyToAllMembers && annotatedNode instanceof FieldNode) {
            // only guard this particular field (plus initCode for class)
            def visitor = new TimedInterruptionVisitor(source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, unit, thrown, node.hashCode())
            visitor.visitField annotatedNode
            visitor.visitClass annotatedNode.declaringClass
        } else if (!applyToAllMembers && annotatedNode instanceof DeclarationExpression) {
            // only guard this particular declaration (plus initCode for class)
            def visitor = new TimedInterruptionVisitor(source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, unit, thrown, node.hashCode())
            visitor.visitDeclarationExpression annotatedNode
            visitor.visitClass annotatedNode.declaringClass
        } else {
            // only guard the script class
            source.AST?.classes?.each { ClassNode it ->
                if (it.isScript()) {
                    def visitor = new TimedInterruptionVisitor(source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, unit, thrown, node.hashCode())
                    visitor.visitClass(it)
                }
            }
        }
    }

    /**
     * Resolves a constant annotation member, coercing it to the requested type when possible.
     *
     * @param node the annotation node to inspect
     * @param parameterName the member name to resolve
     * @param type the expected value type
     * @param defaultValue the fallback value when the member is absent
     * @return the resolved constant value or {@code defaultValue}
     */
    static getConstantAnnotationParameter(AnnotationNode node, String parameterName, Class type, defaultValue) {
        def member = node.getMember(parameterName)
        if (member) {
            if (member instanceof ConstantExpression) {
                // TODO not sure this try offers value - testing Groovy annotation type handing - throw GroovyBugError or remove?
                try {
                    return member.value.asType(type)
                } catch (ignore) {
                    internalError("Expecting boolean value for ${parameterName} annotation parameter. Found $member")
                }
            } else {
                internalError("Expecting boolean value for ${parameterName} annotation parameter. Found $member")
            }
        }
        defaultValue
    }

    private static void internalError(String message) {
        throw new RuntimeException("Internal error: $message")
    }

    private static class TimedInterruptionVisitor extends ClassCodeVisitorSupport {
        /**
         * Source unit currently being transformed.
         */
        final SourceUnit sourceUnit
        final private boolean checkOnMethodStart
        final private boolean applyToAllClasses
        final private boolean applyToAllMembers
        private FieldNode expireTimeField = null
        private FieldNode startTimeField = null
        private final Expression unit
        private final maximum
        private final ClassNode thrown
        private final String basename

        /**
         * Creates a visitor with the resolved timed-interrupt settings.
         *
         * @param source the source unit being transformed
         * @param checkOnMethodStart whether to add checks at method entry
         * @param applyToAllClasses whether all classes in the source unit should be visited
         * @param applyToAllMembers whether all class members should be visited
         * @param maximum the configured timeout value
         * @param unit the timeout unit expression
         * @param thrown the exception type to throw on timeout
         * @param hash unique suffix used for generated member names
         */
        TimedInterruptionVisitor(SourceUnit source, checkOnMethodStart, applyToAllClasses, applyToAllMembers, maximum, Expression unit, ClassNode thrown, hash) {
            this.sourceUnit = source
            this.checkOnMethodStart = checkOnMethodStart
            this.applyToAllClasses = applyToAllClasses
            this.applyToAllMembers = applyToAllMembers
            this.unit = unit
            this.maximum = maximum
            this.thrown = thrown
            this.basename = 'timedInterrupt' + hash
        }

        /**
         * @return Returns the interruption check statement.
         */
        private Statement createInterruptStatement() {
            ifS(
                    ltX(
                            propX(varX('this'), basename + '$expireTime'),
                            callX(ClassHelper.make(System), 'nanoTime')
                    ),
                    throwS(
                            ctorX(thrown,
                                    args(
                                            plusX(
                                                    plusX(
                                                            constX('Execution timed out after ' + maximum + ' '),
                                                            callX(callX(unit, 'name'), 'toLowerCase', propX(classX(Locale), 'US'))
                                                    ),
                                                    plusX(
                                                            constX('. Start time: '),
                                                            propX(varX('this'), basename + '$startTime')
                                                    )
                                            )

                                    )
                            )
                    )
            )
        }

        /**
         * Takes a statement and wraps it into a block statement which first element is the interruption check statement.
         * @param statement the statement to be wrapped
         * @return a {@link BlockStatement block statement}    which first element is for checking interruption, and the
         * second one the statement to be wrapped.
         */
        private BlockStatement wrapBlock(Statement statement) {
            block().tap {
                addStatement(createInterruptStatement())
                addStatement(statement)
            }
        }

        /**
         * Adds the timing fields to the class and visits eligible members.
         *
         * @param node the class being transformed
         */
        @Override
        void visitClass(ClassNode node) {
            if (isDisabled(node, MY_TYPE)) return
            String startTime = basename + '$startTime'
            String expireTime = basename + '$expireTime'
            if (node.getDeclaredField(expireTime) == null) {
                expireTimeField = node.addFieldFirst(
                        expireTime,
                        Modifier.FINAL | Modifier.PRIVATE,
                        ClassHelper.long_TYPE,
                        plusX(
                                callX(ClassHelper.make(System), 'nanoTime'),
                                callX(
                                        propX(classX(TimeUnit), 'NANOSECONDS'),
                                        'convert',
                                        args(constX(maximum, true), unit)
                                )
                        )
                )
                expireTimeField.synthetic = true

                ClassNode dateClass = ClassHelper.make(Date)
                startTimeField = node.addFieldFirst(
                        startTime,
                        Modifier.FINAL | Modifier.PRIVATE,
                        dateClass,
                        ctorX(dateClass)
                )
                startTimeField.synthetic = true

                if (applyToAllMembers) {
                    super.visitClass(node)
                }
            }
        }

        /**
         * Wraps closure bodies with the timeout check.
         *
         * @param closureExpr the closure being visited
         */
        @Override
        void visitClosureExpression(ClosureExpression closureExpr) {
            def code = closureExpr.code
            if (code instanceof BlockStatement) {
                code.statements.add(0, createInterruptStatement())
            } else {
                closureExpr.code = wrapBlock(code)
            }
            super.visitClosureExpression closureExpr
        }

        /**
         * Visits eligible instance fields.
         *
         * @param node the field being visited
         */
        @Override
        void visitField(FieldNode node) {
            if (!node.isStatic() && !node.isSynthetic() && !isDisabled(node, MY_TYPE)) {
                super.visitField node
            }
        }

        /**
         * Visits eligible instance properties.
         *
         * @param node the property being visited
         */
        @Override
        void visitProperty(PropertyNode node) {
            if (!node.isStatic() && !node.isSynthetic() && !isDisabled(node, MY_TYPE)) {
                super.visitProperty node
            }
        }

        /**
         * Skips a declaration whose own annotation turns this transformation off.
         *
         * @param expression the declaration being visited
         */
        @Override
        void visitDeclarationExpression(DeclarationExpression expression) {
            if (!isDisabled(expression, MY_TYPE)) {
                super.visitDeclarationExpression(expression)
            }
        }

        /**
         * Shortcut method which avoids duplicating code for every type of loop.
         * Actually wraps the loopBlock of different types of loop statements.
         */
        private visitLoop(LoopingStatement loopStatement) {
            Statement statement = loopStatement.loopBlock
            loopStatement.loopBlock = wrapBlock(statement)
        }

        /**
         * Wraps a {@code for} loop body with the timeout check.
         *
         * @param forStatement the loop being visited
         */
        @Override
        void visitForLoop(ForStatement forStatement) {
            visitLoop(forStatement)
            super.visitForLoop(forStatement)
        }

        /**
         * Wraps a {@code do/while} loop body with the timeout check.
         *
         * @param doWhileStatement the loop being visited
         */
        @Override
        void visitDoWhileLoop(DoWhileStatement doWhileStatement) {
            visitLoop(doWhileStatement)
            super.visitDoWhileLoop(doWhileStatement)
        }

        /**
         * Wraps a {@code while} loop body with the timeout check.
         *
         * @param whileStatement the loop being visited
         */
        @Override
        void visitWhileLoop(WhileStatement whileStatement) {
            visitLoop(whileStatement)
            super.visitWhileLoop(whileStatement)
        }

        /**
         * Wraps eligible methods with the timeout check.
         *
         * @param node the method being visited
         */
        @Override
        void visitMethod(MethodNode node) {
            if (isDisabled(node, MY_TYPE)) return
            if (checkOnMethodStart && !node.isSynthetic() && !node.isStatic() && !node.isAbstract()
                    && !isUncheckedRecordMethod(node)) {
                def code = node.code
                node.code = wrapBlock(code)
            }
            if (!node.isSynthetic() && !node.isStatic()) {
                super.visitMethod(node)
            }
        }
    }
}
