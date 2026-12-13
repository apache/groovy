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
package org.apache.groovy.contracts.generation;

import org.apache.groovy.contracts.ViolationTracker;
import org.apache.groovy.contracts.ast.visitor.BaseVisitor;
import org.apache.groovy.contracts.util.AnnotationUtils;
import org.apache.groovy.contracts.util.ExpressionUtils;
import org.codehaus.groovy.ast.AnnotationNode;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.VariableScope;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.BooleanExpression;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.control.io.ReaderSource;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.stream.Collectors;

import static org.codehaus.groovy.ast.tools.GeneralUtils.andX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.args;
import static org.codehaus.groovy.ast.tools.GeneralUtils.assignS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.block;
import static org.codehaus.groovy.ast.tools.GeneralUtils.boolX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.callX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.classX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.constX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.declS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.fieldX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.ifS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.localVarX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.notX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.orX;
import static org.codehaus.groovy.ast.tools.GeneralUtils.stmt;
import static org.codehaus.groovy.ast.tools.GeneralUtils.tryCatchS;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;

/**
 * Base class for groovy-contracts code generators.
 */
public abstract class BaseGenerator {

    /**
     * Prefix used for synthetic methods that evaluate class invariants.
     */
    public static final String INVARIANT_CLOSURE_PREFIX = "invariant";

    /**
     * Node metadata flag indicating that assertions can be emitted in inline mode.
     */
    public static final String META_DATA_USE_INLINE_MODE = "org.apache.groovy.contracts.USE_INLINE_MODE";

    /**
     * The inline-mode node-metadata key for one contract kind. The flag is written while composing
     * inherited contract calls and read when generating that kind's assertion; it MUST be qualified
     * by kind — preconditions are processed before postconditions, and a single shared key let the
     * precondition pass's "no inherited preconditions" verdict leak into the postcondition
     * generator, whose inline path then dropped composed inherited postconditions.
     *
     * @param annotationType the contract kind's meta annotation (Precondition/Postcondition)
     * @return the per-kind metadata key
     */
    protected static String inlineModeKey(final Class<? extends Annotation> annotationType) {
        return META_DATA_USE_INLINE_MODE + "." + annotationType.getName();
    }

    /**
     * Reader source used by generators that need source-aware AST construction.
     */
    protected final ReaderSource source;

    /**
     * Creates a generator bound to the supplied reader source.
     *
     * @param source the reader source backing the current source unit
     */
    protected BaseGenerator(final ReaderSource source) {
        this.source = source;
    }

    /**
     * Ensures the given method's body is a {@link BlockStatement} so that contract code generators can
     * weave assertions into it. Earlier transforms (e.g. {@code @Synchronized}, which runs at
     * CANONICALIZATION) may have replaced the body with a non-block statement such as a
     * {@code SynchronizedStatement}; in that case the original statement is wrapped in a fresh block.
     * A {@code null} body (e.g. an abstract method or a not-yet-populated synthetic body) is left
     * untouched. Mirrors the body normalization the precondition path already performs (GROOVY-12066)
     * so the post-condition and invariant generators see a consistent body shape (GROOVY-12084).
     *
     * @param method the method whose body should be normalized to a block
     */
    protected static void ensureBlockBody(final MethodNode method) {
        if (method.getCode() != null && !(method.getCode() instanceof BlockStatement)) {
            method.setCode(block(method.getCode()));
        }
    }

    /**
     * @param classNode the {@link ClassNode} used to look up the invariant closure field
     * @return the field name of the invariant closure field of the given <tt>classNode</tt>
     */
    public static String getInvariantMethodName(final ClassNode classNode) {
        return INVARIANT_CLOSURE_PREFIX + "_" + classNode.getName().replaceAll("\\.", "_");
    }

    /**
     * @param classNode the {@link ClassNode} used to look up the invariant closure field
     * @return the {@link MethodNode} which contains the invariant of the given <tt>classNode</tt>
     */
    public static MethodNode getInvariantMethodNode(final ClassNode classNode) {
        return classNode.getDeclaredMethod(getInvariantMethodName(classNode), Parameter.EMPTY_ARRAY);
    }

    /**
     * Extracts the inline-mode assertion block from the supplied wrapper block.
     *
     * @param blockStatement the block containing generated assertion statements
     * @return an inline-mode block guarded by the contracts-enabled flag
     */
    protected BlockStatement getInlineModeBlockStatement(BlockStatement blockStatement) {
        BooleanExpression combinedBooleanExpression = ExpressionUtils.getBooleanExpression(ExpressionUtils.getBooleanExpressionsFromAssertionStatements(blockStatement));
        return block(ifS(
                boolX(varX(BaseVisitor.GCONTRACTS_ENABLED_VAR, ClassHelper.boolean_TYPE)),
                block(ifS(notX(combinedBooleanExpression), blockStatement))));
    }

    /**
     * Wraps a contract predicate with tracking, violation rethrowing, and execution guards.
     *
     * @param type the declaring class
     * @param methodNode the method whose assertion is being emitted
     * @param classInvariantExpression the predicate to evaluate
     * @param assertionType the logical assertion kind
     * @return the generated wrapper block
     */
    protected BlockStatement wrapAssertionBooleanExpression(ClassNode type, MethodNode methodNode, BooleanExpression classInvariantExpression, String assertionType) {
        ClassNode violationTrackerClassNode = ClassHelper.makeWithoutCaching(ViolationTracker.class);
        VariableExpression gcResult = varX("$_gc_result", ClassHelper.boolean_TYPE);
        gcResult.setAccessedVariable(gcResult);

        BlockStatement ifBlockStatement = block(
                declS(gcResult, ConstantExpression.FALSE),
                stmt(callX(classX(violationTrackerClassNode), "init")),
                assignS(gcResult, classInvariantExpression),
                ifS(
                        boolX(notX(callX(gcResult, "booleanValue"))),
                        ifS(
                                boolX(callX(classX(violationTrackerClassNode), "violationsOccurred")),
                                tryCatchS(
                                        stmt(callX(classX(violationTrackerClassNode), "rethrowFirst")),
                                        block(stmt(callX(classX(violationTrackerClassNode), "deinit"))))
                        )
                )
        );

        // only the check that was tracked is cleared; a nested one that was refused must leave the outer one tracked
        Statement trackedStatement = ifS(
                boolX(callX(classX(ClassHelper.make(ContractExecutionTracker.class)), "track", args(constX(type.getName()), constX(methodNode.getTypeDescriptor()), constX(assertionType), methodNode.isStatic() ? ConstantExpression.TRUE : ConstantExpression.FALSE))),
                tryCatchS(
                        ifBlockStatement,
                        block(new VariableScope(), stmt(callX(
                                classX(ClassHelper.make(ContractExecutionTracker.class)),
                                "clear",
                                args(constX(type.getName()), constX(methodNode.getTypeDescriptor()), constX(assertionType), methodNode.isStatic() ? ConstantExpression.TRUE : ConstantExpression.FALSE)
                        )))));

        return block(ifS(boolX(contractsEnabled(type)), trackedStatement));
    }

    /**
     * Returns an expression reading the contracts-enabled flag of the given type. An interface's flag is
     * read directly, since the name would otherwise be looked up in the class of the receiver.
     *
     * @param type the class or interface the check is woven into
     * @return the flag expression
     */
    protected static Expression contractsEnabled(ClassNode type) {
        FieldNode flag = type.isInterface() ? type.getDeclaredField(BaseVisitor.GCONTRACTS_ENABLED_VAR) : null;
        return flag != null ? fieldX(flag) : varX(BaseVisitor.GCONTRACTS_ENABLED_VAR, ClassHelper.boolean_TYPE);
    }

    // TODO: what about constructor method nodes - does it find a constructor node in the super class?
    /**
     * Merges inherited contract closures into the supplied predicate for the given method.
     *
     * @param type the declaring class
     * @param methodNode the method whose inherited contracts should be consulted
     * @param annotationType the contract meta-annotation to search for
     * @param booleanExpression the predicate built from the current declaration
     * @param isPostcondition whether postcondition calling conventions should be used
     * @return the predicate augmented with inherited contract closures
     */
    protected BooleanExpression addCallsToSuperMethodNodeAnnotationClosure(final ClassNode type, final MethodNode methodNode, final Class<? extends Annotation> annotationType, BooleanExpression booleanExpression, boolean isPostcondition) {
        List<AnnotationNode> contractElementAnnotations = AnnotationUtils.getAnnotationNodeInHierarchyWithMetaAnnotation(type.getSuperClass(), methodNode, ClassHelper.makeWithoutCaching(annotationType));
        if (!isPostcondition) {
            // An unwoven precondition (@Requires(woven = false)) never contributes to generated
            // assertions — inherited arms included, so an override does not weave a check its
            // declaring class deliberately left to existing enforcement.
            contractElementAnnotations = contractElementAnnotations.stream()
                    .filter(a -> !isUnwoven(a))
                    .collect(Collectors.toList());
        }
        if (contractElementAnnotations.isEmpty()) {
            methodNode.putNodeMetaData(inlineModeKey(annotationType), Boolean.TRUE);
        } else {
            BooleanExpression collectedPre = null;
            for (AnnotationNode contractElementAnnotation : contractElementAnnotations) {
                ArgumentListExpression argumentList = new ArgumentListExpression();
                for (Parameter parameter : methodNode.getParameters()) {
                    argumentList.addExpression(varX(parameter));
                }
                if (isPostcondition && !methodNode.isVoidMethod()) {
                    argumentList.addExpression(localVarX("result", methodNode.getReturnType()));
                }
                if (isPostcondition && !methodNode.isConstructor()) {
                    argumentList.addExpression(localVarX("old", ClassHelper.MAP_TYPE.getPlainNodeReference()));
                }

                BooleanExpression predicate = BaseVisitor.asConditionExecution(contractElementAnnotation);
                ((MethodCallExpression) predicate.getExpression()).setArguments(argumentList);

                if (isPostcondition) {
                    booleanExpression = boolX(andX(booleanExpression, predicate));
                } else {
                    if (collectedPre == null) {
                        collectedPre = predicate;
                    } else {
                        collectedPre = boolX(andX(collectedPre, predicate));
                    }
                }
            }
            if (collectedPre != null) {
                booleanExpression = boolX(orX(booleanExpression, collectedPre));
            }
        }
        return booleanExpression;
    }

    /** True for a contract arm carrying {@code woven = false} (enforced elsewhere, never asserted). */
    private static boolean isUnwoven(final AnnotationNode annotationNode) {
        Expression member = annotationNode.getMember("woven");
        return member instanceof ConstantExpression constant
                && Boolean.FALSE.equals(constant.getValue());
    }
}
