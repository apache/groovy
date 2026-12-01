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
package org.codehaus.groovy.transform.stc;

import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.GenericsType;
import org.codehaus.groovy.ast.GenericsType.GenericsTypeName;
import org.codehaus.groovy.ast.expr.BinaryExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.VariableExpression;
import org.codehaus.groovy.ast.tools.GenericsUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.apache.groovy.ast.tools.ExpressionUtils.isNullConstant;
import static org.codehaus.groovy.ast.ClassHelper.OBJECT_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.getWrapper;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.UNKNOWN_PARAMETER_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.anyTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.applyGenericsContext;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.classPlaceHolders;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.hasIncompatibleGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.implementsInterfaceOrIsSubclassOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isAssignment;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isRawType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isSubtypeOfRigidTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintCapture;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintType;

/**
 * Checks writes to generic fields, properties, and attributes on wildcard-parameterized
 * receivers under JLS 5.1.10 capture conversion without allocating synthetic method nodes.
 */
final class WildcardMemberWriteChecker {

    private static final String WILDCARD_MEMBER_WRITE = "_WILDCARD_MEMBER_WRITE";

    private record WildcardMemberWrite(ClassNode receiverType, ClassNode declaringClass, ClassNode declaredType) {}

    private WildcardMemberWriteChecker() {}

    /**
     * Records member-write metadata on {@code expression} (and its enclosing LHS variable,
     * if any) when {@code expression} is the target of a write to a non-static generic member
     * whose declared type mentions a wildcard type argument of {@code receiverType}.
     */
    static void record(final boolean lhsOfAssignment, final boolean isStatic, final ClassNode declaredType,
            final ClassNode receiverType, final ClassNode declaringClass,
            final Expression expression, final TypeCheckingContext context) {
        boolean isWrite = lhsOfAssignment || context.isTargetOfEnclosingAssignment(expression);
        if (!isWrite || isStatic || !GenericsUtils.hasUnresolvedGenerics(declaredType)
                || !hasWildcardTypeArgument(receiverType)) {
            return;
        }
        Map<GenericsTypeName, GenericsType> placeholders = classPlaceHolders(receiverType, declaringClass, receiverType.getOuterClassType());
        if (!mentionsWildcardPlaceholder(declaredType, placeholders)) {
            return;
        }
        WildcardMemberWrite write = new WildcardMemberWrite(receiverType, declaringClass, declaredType);
        expression.putNodeMetaData(WILDCARD_MEMBER_WRITE, write);
        BinaryExpression enclosing = context.getEnclosingBinaryExpression();
        if (enclosing != null && isAssignment(enclosing.getOperation().getType())
                && enclosing.getLeftExpression() instanceof VariableExpression lhs && lhs != expression) {
            lhs.putNodeMetaData(WILDCARD_MEMBER_WRITE, write);
        }
    }

    /**
     * Validates a previously recorded wildcard member write against {@code valueType}
     * and reports a static type error on {@code rightExpression} if capture conversion
     * rejects the write.
     */
    static boolean check(final StaticTypeCheckingVisitor visitor, final Expression leftExpression,
            final Expression rightExpression, final ClassNode valueType) {
        WildcardMemberWrite write = leftExpression.getNodeMetaData(WILDCARD_MEMBER_WRITE);
        if (write == null || isNullConstant(rightExpression) || UNKNOWN_PARAMETER_TYPE.equals(valueType)) {
            return true;
        }
        ClassNode effectiveValue = valueType;
        if (rightExpression != null) {
            ClassNode exprType = visitor.getType(rightExpression);
            if (exprType != null && isRawType(exprType)) {
                effectiveValue = exprType;
            }
        }
        ClassNode wrappedValue = StaticTypeCheckingVisitor.wrapTypeIfNecessary(effectiveValue);
        if (isWriteAllowed(write.receiverType(), write.declaringClass(), write.declaredType(), wrappedValue)) {
            return true;
        }
        String targetDescription = formatTarget(write);
        visitor.addStaticTypeError(
                "Cannot assign value of type " + prettyPrintType(valueType) + " to variable of type " + targetDescription,
                rightExpression);
        return false;
    }

    /**
     * Pure capture-conversion write check: determines whether a non-null value of type
     * {@code valueType} can be written to a member declared with type {@code declaredType}
     * on {@code declaringClass} through a receiver of type {@code receiverType}.
     */
    static boolean isWriteAllowed(final ClassNode receiverType, final ClassNode declaringClass,
            final ClassNode declaredType, final ClassNode valueType) {
        Map<GenericsTypeName, GenericsType> placeholders = classPlaceHolders(receiverType, declaringClass, receiverType.getOuterClassType());
        return matchesCapturedType(declaredType, valueType, declaringClass, placeholders);
    }

    private static boolean matchesCapturedType(final ClassNode declaredType, final ClassNode valueType,
            final ClassNode declaringClass, final Map<GenericsTypeName, GenericsType> placeholders) {
        if (declaredType.isGenericsPlaceHolder()) {
            GenericsType arg = placeholders.get(new GenericsTypeName(declaredType.getUnresolvedName()));
            if (arg == null || !arg.isWildcard()) return true;
            ClassNode lowerBound = arg.getLowerBound();
            return lowerBound != null && isSubtypeOfBound(valueType, lowerBound);
        }
        if (declaredType.isArray()) {
            if (!valueType.isArray()) return false;
            return matchesCapturedType(declaredType.getComponentType(), valueType.getComponentType(), declaringClass, placeholders);
        }
        if (!mentionsWildcardPlaceholder(declaredType, placeholders)) {
            return true;
        }
        if (isRawType(valueType)) {
            return implementsInterfaceOrIsSubclassOf(valueType, declaredType);
        }
        if (!implementsInterfaceOrIsSubclassOf(valueType, declaredType)) {
            return false;
        }
        ClassNode viewed = declaredType.equals(valueType) ? valueType : GenericsUtils.parameterizeType(valueType, declaredType);
        GenericsType[] declaredArgs = declaredType.getGenericsTypes();
        GenericsType[] actualArgs = viewed.getGenericsTypes();
        if (declaredArgs == null || actualArgs == null || declaredArgs.length != actualArgs.length) {
            return false;
        }
        for (int i = 0; i < declaredArgs.length; i += 1) {
            if (!matchesCapturedArgument(declaredArgs[i], actualArgs[i], declaringClass, placeholders)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesCapturedArgument(final GenericsType declaredArg, final GenericsType actualArg,
            final ClassNode declaringClass, final Map<GenericsTypeName, GenericsType> placeholders) {
        if (!argumentMentionsWildcard(declaredArg, placeholders)) {
            return true;
        }
        if (declaredArg.isWildcard()) {
            if (declaredArg.getLowerBound() != null) {
                return matchesContravariantWildcard(declaredArg.getLowerBound(), actualArg, declaringClass, placeholders);
            }
            if (actualArg.isWildcard()) {
                if (actualArg.getLowerBound() != null || actualArg.getUpperBounds() == null || actualArg.getUpperBounds().length == 0) {
                    return false;
                }
                return matchesCapturedType(declaredArg.getUpperBounds()[0], actualArg.getUpperBounds()[0], declaringClass, placeholders);
            }
            return matchesCapturedType(declaredArg.getUpperBounds()[0], actualArg.getType(), declaringClass, placeholders);
        }
        // JLS 5.1.10: any invariant type argument mentioning a fresh capture variable
        // (such as List<T>, List<T[]>, or List<Box<? extends T>>) cannot equal any
        // distinct concrete or wildcard argument.
        return false;
    }

    private static boolean matchesContravariantWildcard(final ClassNode declaredLower, final GenericsType actualArg,
            final ClassNode declaringClass, final Map<GenericsTypeName, GenericsType> placeholders) {
        ClassNode actualLower;
        if (actualArg.isWildcard()) {
            if (actualArg.getLowerBound() == null) return false;
            actualLower = actualArg.getLowerBound();
        } else {
            actualLower = actualArg.getType();
        }
        if (isObjectType(actualLower) && !actualLower.isGenericsPlaceHolder()) {
            return true;
        }
        if (declaredLower.isGenericsPlaceHolder()) {
            GenericsType arg = placeholders.get(new GenericsTypeName(declaredLower.getUnresolvedName()));
            if (arg == null || !arg.isWildcard()) return true;
            for (ClassNode captureUpper : captureUpperBounds(declaredLower.getUnresolvedName(), arg, declaringClass, placeholders)) {
                if (isSubtypeOfBound(captureUpper, actualLower)) {
                    return true;
                }
            }
            return false;
        }
        return isSubtypeOfBound(applyGenericsContext(placeholders, declaredLower), actualLower);
    }

    private static List<ClassNode> captureUpperBounds(final String paramName, final GenericsType wildcard,
            final ClassNode declaringClass, final Map<GenericsTypeName, GenericsType> placeholders) {
        List<ClassNode> bounds = new ArrayList<>(2);
        if (wildcard.getUpperBounds() != null) {
            for (ClassNode ub : wildcard.getUpperBounds()) {
                bounds.addAll(GenericsType.concreteUpperBoundsOf(ub));
            }
        }
        GenericsType[] declaredParams = declaringClass.redirect().getGenericsTypes();
        if (declaredParams != null) {
            for (GenericsType tp : declaredParams) {
                if (paramName.equals(tp.getName()) && tp.getUpperBounds() != null) {
                    for (ClassNode ub : applyGenericsContext(placeholders, tp.getUpperBounds())) {
                        if (!GenericsUtils.hasUnresolvedGenerics(ub)) {
                            bounds.add(ub);
                        }
                    }
                    break;
                }
            }
        }
        if (bounds.isEmpty()) {
            bounds.add(OBJECT_TYPE);
        }
        return bounds;
    }

    private static boolean isSubtypeOfBound(ClassNode candidate, ClassNode targetBound) {
        if (candidate == null || targetBound == null) return false;
        if (isPrimitiveType(candidate)) candidate = getWrapper(candidate);
        if (isPrimitiveType(targetBound)) targetBound = getWrapper(targetBound);
        if (targetBound.isGenericsPlaceHolder()) {
            return isSubtypeOfRigidTypeVariable(candidate, targetBound);
        }
        if (candidate.isGenericsPlaceHolder()) {
            for (ClassNode bound : GenericsType.concreteUpperBoundsOf(candidate)) {
                if (isSubtypeOfBound(bound, targetBound)) return true;
            }
            return false;
        }
        if (!implementsInterfaceOrIsSubclassOf(candidate, targetBound)) {
            return false;
        }
        if (isRawType(candidate) || targetBound.getGenericsTypes() == null) {
            return true;
        }
        return !hasIncompatibleGenerics(targetBound, candidate);
    }

    private static boolean hasWildcardTypeArgument(final ClassNode receiverType) {
        for (ClassNode current = receiverType; current != null; current = current.getOuterClassType()) {
            GenericsType[] gts = current.getGenericsTypes();
            if (gts != null) {
                for (GenericsType gt : gts) {
                    if (gt.isWildcard()) return true;
                }
            }
        }
        return false;
    }

    private static boolean mentionsWildcardPlaceholder(final ClassNode type, final Map<GenericsTypeName, GenericsType> placeholders) {
        for (Map.Entry<GenericsTypeName, GenericsType> entry : placeholders.entrySet()) {
            if (entry.getValue().isWildcard() && anyTypeVariable(type, entry.getKey().getName()::equals)) {
                return true;
            }
        }
        return false;
    }

    private static boolean argumentMentionsWildcard(final GenericsType arg, final Map<GenericsTypeName, GenericsType> placeholders) {
        if (arg.isWildcard()) {
            if (arg.getLowerBound() != null && mentionsWildcardPlaceholder(arg.getLowerBound(), placeholders)) {
                return true;
            }
            if (arg.getUpperBounds() != null) {
                for (ClassNode ub : arg.getUpperBounds()) {
                    if (mentionsWildcardPlaceholder(ub, placeholders)) return true;
                }
            }
            return false;
        }
        return mentionsWildcardPlaceholder(arg.getType(), placeholders);
    }

    private static String formatTarget(final WildcardMemberWrite write) {
        Map<GenericsTypeName, GenericsType> placeholders = classPlaceHolders(write.receiverType(), write.declaringClass(), write.receiverType().getOuterClassType());
        if (write.declaredType().isGenericsPlaceHolder()) {
            GenericsType gt = placeholders.get(new GenericsTypeName(write.declaredType().getUnresolvedName()));
            if (gt != null && gt.isWildcard()) {
                return prettyPrintCapture(gt);
            }
        }
        return prettyPrintType(applyGenericsContext(placeholders, write.declaredType()));
    }
}
