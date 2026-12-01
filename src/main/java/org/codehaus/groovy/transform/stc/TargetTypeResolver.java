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

import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.GenericsType;
import org.codehaus.groovy.ast.GenericsType.GenericsTypeName;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.ConstructorCallExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.LambdaExpression;
import org.codehaus.groovy.ast.expr.ListExpression;
import org.codehaus.groovy.ast.expr.MapExpression;
import org.codehaus.groovy.ast.expr.MethodCall;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.MethodPointerExpression;
import org.codehaus.groovy.ast.expr.MethodReferenceExpression;
import org.codehaus.groovy.ast.expr.PropertyExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.tools.GenericsUtils;
import org.codehaus.groovy.ast.tools.WideningCategories;
import org.codehaus.groovy.classgen.asm.InvocationWriter;
import org.codehaus.groovy.transform.sc.StaticCompilationMetadataKeys;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static org.apache.groovy.ast.tools.ExpressionUtils.isNullConstant;
import static org.codehaus.groovy.ast.ClassHelper.CLOSURE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.LIST_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.OBJECT_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.ast.ClassHelper.isSAMType;
import static org.codehaus.groovy.ast.tools.ParameterUtils.isVargs;
import static org.codehaus.groovy.ast.tools.WideningCategories.lowestUpperBound;
import static org.codehaus.groovy.runtime.ArrayGroovyMethods.asBoolean;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.ArrayList_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.LinkedHashMap_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.UNKNOWN_PARAMETER_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.anyTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.applyGenericsContext;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.checkCompatibleAssignmentTypes;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.containsInferencePlaceholder;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.extractGenericsConnections;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getCombinedBoundType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getLiteralResultType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.hasIncompatibleGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.implementsInterfaceOrIsSubclassOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isAssignableTo;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isRawType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isSubtypeWithoutConversion;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.mentionsAnyTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeCheckMethodArgumentWithGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeCheckMethodsWithGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.TARGET_TYPED;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.wrapTypeIfNecessary;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.CLOSURE_ARGUMENTS;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.DIRECT_METHOD_CALL_TARGET;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.PARAMETER_TYPE;

/**
 * Pure target-type and diamond-constructor resolution for static type checking.
 *
 * <p>All resolution entry points ({@link #resolve}, {@link #isApplicable},
 * {@link #resolveDiamond}) are side-effect free: they never mutate AST nodes or
 * attach {@code NodeMetaData}. Deferred metadata updates ({@code TARGET_TYPED},
 * retargeted method-reference {@code PARAMETER_TYPE}/{@code CLOSURE_ARGUMENTS},
 * and diamond type adjustments) are collected into the returned value object and
 * applied only when the caller explicitly invokes {@code commit}.
 */
final class TargetTypeResolver {

    private TargetTypeResolver() {}

    record RetargetedReference(MethodReferenceExpression reference, ClassNode functionalType) {}

    private record SuperConstructorCall(ConstructorNode constructor, ArgumentListExpression arguments) {}

    /**
     * Immutable result of applying a target type to an expression.
     */
    static final class Resolution {
        static final Resolution REJECTED = new Resolution(null, null, null, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());

        private final ClassNode resolvedType;
        private final Expression targetTypedExpression;
        private final ClassNode targetTypedValue;
        private final List<RetargetedReference> retargetedReferences;
        private final List<Resolution> nestedResolutions;
        private final List<DiamondResolution> nestedDiamonds;

        private Resolution(final ClassNode resolvedType, final Expression targetTypedExpression, final ClassNode targetTypedValue,
                final List<RetargetedReference> retargetedReferences, final List<Resolution> nestedResolutions,
                final List<DiamondResolution> nestedDiamonds) {
            this.resolvedType = resolvedType;
            this.targetTypedExpression = targetTypedExpression;
            this.targetTypedValue = targetTypedValue;
            this.retargetedReferences = retargetedReferences;
            this.nestedResolutions = nestedResolutions;
            this.nestedDiamonds = nestedDiamonds;
        }

        static Resolution accepted(final ClassNode resolvedType) {
            return new Resolution(resolvedType, null, null, Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        }

        static Resolution adapted(final Expression targetTypedExpression, final ClassNode targetType,
                final List<RetargetedReference> retargetedReferences, final List<Resolution> nestedResolutions) {
            return new Resolution(targetType, targetTypedExpression, targetType, retargetedReferences, nestedResolutions, Collections.emptyList());
        }

        static Resolution adapted(final Expression targetTypedExpression, final ClassNode resolvedType, final ClassNode targetType,
                final List<RetargetedReference> retargetedReferences, final List<Resolution> nestedResolutions) {
            return new Resolution(resolvedType, targetTypedExpression, targetType, retargetedReferences, nestedResolutions, Collections.emptyList());
        }

        static Resolution adapted(final Expression targetTypedExpression, final ClassNode targetType,
                final List<RetargetedReference> retargetedReferences, final List<Resolution> nestedResolutions,
                final List<DiamondResolution> nestedDiamonds) {
            return new Resolution(targetType, targetTypedExpression, targetType, retargetedReferences, nestedResolutions, nestedDiamonds);
        }

        boolean isAccepted() {
            return resolvedType != null;
        }

        ClassNode resolvedType() {
            return resolvedType;
        }

        boolean hasDeferredCommits() {
            return targetTypedExpression != null || !retargetedReferences.isEmpty()
                    || !nestedResolutions.isEmpty() || !nestedDiamonds.isEmpty();
        }

        /**
         * Commits deferred AST metadata for an accepted target-typed expression and its
         * nested poly expressions. Must only be called once the enclosing check succeeds.
         */
        void commit(final StaticTypeCheckingVisitor visitor) {
            if (targetTypedExpression != null && targetTypedValue != null) {
                targetTypedExpression.putNodeMetaData(TARGET_TYPED, targetTypedValue);
            }
            for (RetargetedReference ref : retargetedReferences) {
                ref.reference().putNodeMetaData(PARAMETER_TYPE, ref.functionalType());
                ref.reference().putNodeMetaData(CLOSURE_ARGUMENTS, GenericsUtils.parameterizeSAM(ref.functionalType()).getV1());
            }
            for (DiamondResolution nested : nestedDiamonds) {
                nested.commit(visitor);
            }
            for (Resolution nested : nestedResolutions) {
                nested.commit(visitor);
            }
        }
    }

    /**
     * Immutable result of pure diamond-constructor inference and constructor-argument validation.
     */
    static final class DiamondResolution {
        private final ConstructorCallExpression call;
        private final ClassNode diamondType;
        private final boolean anonymousInnerClass;
        private final ClassNode inferredType;
        private final ClassNode concreteType;
        private final boolean constructorValid;
        private final ConstructorNode failedConstructor;
        private final ClassNode[] failedArgTypes;
        private final List<Expression> failedArguments;
        private final List<Resolution> nestedResolutions;
        private final List<DiamondResolution> nestedDiamonds;

        private DiamondResolution(final ConstructorCallExpression call, final ClassNode diamondType, final boolean anonymousInnerClass,
                final ClassNode inferredType, final ClassNode concreteType, final boolean constructorValid,
                final ConstructorNode failedConstructor, final ClassNode[] failedArgTypes, final List<Expression> failedArguments,
                final List<Resolution> nestedResolutions, final List<DiamondResolution> nestedDiamonds) {
            this.call = call;
            this.diamondType = diamondType;
            this.anonymousInnerClass = anonymousInnerClass;
            this.inferredType = inferredType;
            this.concreteType = concreteType;
            this.constructorValid = constructorValid;
            this.failedConstructor = failedConstructor;
            this.failedArgTypes = failedArgTypes;
            this.failedArguments = failedArguments;
            this.nestedResolutions = nestedResolutions;
            this.nestedDiamonds = nestedDiamonds;
        }

        static final DiamondResolution NOT_A_DIAMOND = new DiamondResolution(null, null, false, null, null, true, null, null, null, Collections.emptyList(), Collections.emptyList());

        boolean isDiamond() {
            return call != null;
        }

        boolean isConstructorValid() {
            return constructorValid;
        }

        ClassNode inferredType() {
            return inferredType;
        }

        /**
         * Commits the inferred diamond type onto the constructor call expression and,
         * when valid, commits any deferred nested poly-expression resolutions; when invalid,
         * reports the constructor generics mismatch once.
         */
        void commit(final StaticTypeCheckingVisitor visitor) {
            if (!isDiamond()) return;
            if (constructorValid) {
                for (DiamondResolution nested : nestedDiamonds) {
                    nested.commit(visitor);
                }
                for (Resolution nested : nestedResolutions) {
                    nested.commit(visitor);
                }
            } else if (failedConstructor != null) {
                visitor.typeCheckMethodsWithGenericsOrFail(concreteType, failedArgTypes, failedConstructor, call, failedArguments);
            }
            visitor.adjustGenerics(inferredType, diamondType);
            visitor.storeType(call, anonymousInnerClass ? call.getType() : diamondType);
        }
    }

    /**
     * Purely resolves {@code expression} (whose inferred type is {@code type}) against
     * parameterized {@code targetType}, returning a {@link Resolution} without mutating AST nodes.
     */
    static Resolution resolve(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ClassNode type, final Expression expression) {
        return resolve(visitor, targetType, type, expression, Collections.emptySet());
    }

    static Resolution resolve(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ClassNode type, final Expression expression, final Set<String> enclosingMethodTypeParams) {
        ClassNode wrapped = wrapTypeIfNecessary(type);
        boolean openOrIncompatible = hasIncompatibleGenerics(targetType, wrapped, expression);
        if (openOrIncompatible
                || ((GenericsUtils.hasUnresolvedGenerics(wrapped) || containsEmptyDiamond(wrapped))
                    && !GenericsUtils.hasUnresolvedGenerics(targetType) && !containsEmptyDiamond(targetType))) {
            Resolution adapted = applyTargetType(visitor, targetType, wrapped, expression, enclosingMethodTypeParams);
            if (adapted.isAccepted()) {
                return adapted;
            }
            if (openOrIncompatible) {
                return Resolution.REJECTED;
            }
        }
        return Resolution.accepted(type);
    }

    /**
     * Pure applicability check (never commits metadata), used by diagnostic hints such as
     * {@code declaredTypeHint}.
     */
    static boolean isApplicable(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ClassNode type, final Expression expression) {
        return resolveTargetTyped(visitor, targetType, type, expression).isAccepted();
    }

    /**
     * Strict pure target-type resolution for expressions whose own type already failed
     * compatibility against {@code targetType}: returns an adapted {@link Resolution} if
     * {@code expression} is a target-typed generic call, diamond, or spread expression, or
     * {@link Resolution#REJECTED} otherwise (never falling back to {@code accepted(type)}).
     */
    static Resolution resolveTargetTyped(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ClassNode type, final Expression expression) {
        return applyTargetType(visitor, targetType, wrapTypeIfNecessary(type), expression, Collections.emptySet());
    }

    private static Resolution resolveTargetTyped(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ClassNode type, final Expression expression, final Set<String> enclosingMethodTypeParams) {
        return applyTargetType(visitor, targetType, wrapTypeIfNecessary(type), expression, enclosingMethodTypeParams);
    }

    private static Resolution applyTargetType(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ClassNode type, final Expression expression, final Set<String> enclosingMethodTypeParams) {
        if (expression instanceof MethodCall && !(expression instanceof MethodCallExpression mce && mce.isUsingGenerics())) {
            Resolution res = resolveGenericMethodCall(visitor, targetType, expression);
            if (res.isAccepted()) return res;
        }
        if (isSpreadApplicable(targetType, type, expression)) {
            return Resolution.adapted(expression, targetType, Collections.emptyList(), Collections.emptyList());
        }
        if (expression instanceof ConstructorCallExpression cce) {
            return resolveDiamondForTarget(visitor, targetType, cce, enclosingMethodTypeParams);
        }
        return Resolution.REJECTED;
    }

    /**
     * Purely infers diamond type arguments for {@code cce} given target {@code targetType}
     * and validates constructor arguments against any target-supplied type arguments.
     */
    static DiamondResolution resolveDiamond(final StaticTypeCheckingVisitor visitor,
            final ConstructorCallExpression cce, final ClassNode targetType) {
        ClassNode cceType = cce.getType();
        boolean isAIC = cce.isUsingAnonymousInnerClass();
        if (isAIC) {
            ClassNode diamond = GenericsUtils.diamondTargetOfAnonymousClass(cce.getType());
            if (diamond != null) cceType = diamond;
        }
        if (cceType.getGenericsTypes() == null || cceType.getGenericsTypes().length != 0) {
            return DiamondResolution.NOT_A_DIAMOND;
        }
        ClassNode resolvedTarget = unwrapPlaceholderBound(targetType);
        boolean targetCompatible = resolvedTarget.equals(cceType)
                || (resolvedTarget.isInterface() ? cceType.implementsInterface(resolvedTarget) : cceType.isDerivedFrom(resolvedTarget));
        ClassNode inferredType = targetCompatible ? resolvedTarget : OBJECT_TYPE;

        SuperConstructorCall superCall = resolveSuperConstructor(visitor, cce, cceType, isAIC);
        ConstructorNode constructor = superCall.constructor();
        ArgumentListExpression argumentList = superCall.arguments();
        boolean valid = true;
        ClassNode concretePType = null;
        ClassNode[] failedArgTypes = null;
        List<Resolution> nestedCommits = Collections.emptyList();
        List<DiamondResolution> nestedDiamonds = Collections.emptyList();

        if (!argumentList.getExpressions().isEmpty() && constructor != null) {
            ClassNode type = GenericsUtils.parameterizeType(cceType, cceType);
            type = visitor.inferReturnTypeGenerics(type, constructor, argumentList);
            if (targetCompatible && resolvedTarget.getGenericsTypes() != null
                    && (containsInferencePlaceholder(type)
                    || containsNestedEmptyDiamond(type)
                    || (GenericsUtils.hasUnresolvedGenerics(type) && !GenericsUtils.hasUnresolvedGenerics(resolvedTarget))
                    || checkCompatibleAssignmentTypes(resolvedTarget, type, cce) && !GenericsUtils.buildWildcardType(resolvedTarget).isCompatibleWith(type))) {
                ClassNode pType = GenericsUtils.parameterizeType(resolvedTarget, type);
                GenericsType[] lhs = pType.getGenericsTypes(), rhs = type.getGenericsTypes();
                if (lhs == null || rhs == null || lhs.length != rhs.length) {
                    throw new GroovyBugError("Parameterization failed: " + prettyPrintType(pType) + " ~ " + prettyPrintType(type));
                }
                if (IntStream.range(0, lhs.length).allMatch(i ->
                        GenericsUtils.buildWildcardType(getCombinedBoundType(lhs[i])).isCompatibleWith(getCombinedBoundType(rhs[i])))) {
                    concretePType = concreteDiamondType(pType, type);
                    List<Resolution> pending = new ArrayList<>();
                    List<DiamondResolution> pendingDiamonds = new ArrayList<>();
                    ClassNode[] argTypes = resolveDiamondArgumentTypes(visitor, concretePType, constructor, argumentList, pending, pendingDiamonds);
                    valid = typeCheckMethodsWithGenerics(concretePType, argTypes, constructor,
                            visitor.resolveExplicitTypeArguments(cce.getGenericsTypes()), argumentList.getExpressions());
                    if (valid) {
                        type = pType;
                        nestedCommits = pending;
                        nestedDiamonds = pendingDiamonds;
                    } else {
                        type = concretePType;
                        failedArgTypes = argTypes;
                    }
                }
            }
            inferredType = type;
        }
        return new DiamondResolution(cce, cceType, isAIC, inferredType,
                concretePType != null ? concretePType : inferredType,
                valid, valid ? null : constructor, failedArgTypes,
                valid ? null : argumentList.getExpressions(), nestedCommits, nestedDiamonds);
    }

    static ClassNode unwrapPlaceholderBound(ClassNode type) {
        Set<String> visited = null;
        while (type != null && type.isGenericsPlaceHolder() && asBoolean(type.getGenericsTypes())) {
            String name = type.getUnresolvedName();
            if (name != null) {
                if (visited == null) visited = new HashSet<>(2);
                if (!visited.add(name)) {
                    ClassNode redirect = type.redirect();
                    return redirect != null && !redirect.isGenericsPlaceHolder() ? redirect : OBJECT_TYPE;
                }
            }
            ClassNode next = getCombinedBoundType(type.getGenericsTypes()[0]);
            if (next == null || next == type) {
                ClassNode redirect = type.redirect();
                return redirect != null && !redirect.isGenericsPlaceHolder() ? redirect : OBJECT_TYPE;
            }
            type = next;
        }
        return type;
    }

    private static boolean containsNestedEmptyDiamond(final ClassNode type) {
        GenericsType[] gts = type != null ? type.getGenericsTypes() : null;
        if (gts == null || gts.length == 0) return false;
        for (GenericsType gt : gts) {
            if (containsEmptyDiamond(gt.getType()) || containsEmptyDiamond(gt.getLowerBound())) {
                return true;
            }
            if (gt.getUpperBounds() != null) {
                for (ClassNode ub : gt.getUpperBounds()) {
                    if (containsEmptyDiamond(ub)) return true;
                }
            }
        }
        return false;
    }

    private static boolean containsEmptyDiamond(final ClassNode type) {
        if (type == null) return false;
        if (type.isArray()) return containsEmptyDiamond(type.getComponentType());
        GenericsType[] gts = type.getGenericsTypes();
        if (gts == null) return false;
        if (gts.length == 0) return true;
        return containsNestedEmptyDiamond(type);
    }

    private static Resolution resolveDiamondForTarget(final StaticTypeCheckingVisitor visitor, final ClassNode targetType,
            final ConstructorCallExpression cce, final Set<String> enclosingMethodTypeParams) {
        if (cce.isUsingAnonymousInnerClass()) {
            return Resolution.REJECTED;
        }
        ClassNode cceType = cce.getType();
        GenericsType[] cceGts = cceType.getGenericsTypes();
        boolean uninferredDiamond = cceGts != null
                && (cceGts.length == 0 || containsInferencePlaceholder(cceType) || containsNestedEmptyDiamond(cceType));
        boolean enclosingPlaceholderDiamond = !uninferredDiamond && !enclosingMethodTypeParams.isEmpty()
                && cceGts != null && mentionsAnyTypeVariable(cceType, enclosingMethodTypeParams);
        if (!uninferredDiamond && !enclosingPlaceholderDiamond) {
            return Resolution.REJECTED;
        }
        if (!cceType.equals(targetType) && !implementsInterfaceOrIsSubclassOf(cceType, targetType)) {
            return Resolution.REJECTED;
        }
        ClassNode pType = GenericsUtils.parameterizeType(targetType, cceType.getPlainNodeReference());
        ArgumentListExpression argumentList = InvocationWriter.makeArgumentList(cce.getArguments());
        ConstructorNode constructor = cce.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        ClassNode argumentInferred = !argumentList.getExpressions().isEmpty() && constructor != null
                ? visitor.inferReturnTypeGenerics(GenericsUtils.parameterizeType(cceType, cceType), constructor, argumentList)
                : null;
        ClassNode concretePType = concreteDiamondType(pType, argumentInferred);
        if (hasIncompatibleGenerics(targetType, concretePType)) {
            return Resolution.REJECTED;
        }
        if (argumentList.getExpressions().isEmpty()) {
            return Resolution.adapted(cce, targetType, Collections.emptyList(), Collections.emptyList());
        }
        if (constructor == null) {
            return Resolution.REJECTED;
        }
        List<Resolution> nestedCommits = new ArrayList<>();
        List<DiamondResolution> nestedDiamonds = new ArrayList<>();
        ClassNode[] argTypes = resolveDiamondArgumentTypes(visitor, concretePType, constructor, argumentList, nestedCommits, nestedDiamonds);
        boolean ok = typeCheckMethodsWithGenerics(concretePType, argTypes, constructor,
                visitor.resolveExplicitTypeArguments(cce.getGenericsTypes()), argumentList.getExpressions());
        return ok ? Resolution.adapted(cce, targetType, Collections.emptyList(), nestedCommits, nestedDiamonds) : Resolution.REJECTED;
    }

    /**
     * Resolves the super-class constructor and matching super arguments for a diamond call.
     * For anonymous inner classes, strips synthetic enclosing-instance and captured-variable
     * prefix arguments using the generated {@code super(...)} call and selects the super
     * constructor via {@link StaticTypeCheckingVisitor#findMethod} (type-directed overload
     * and varargs resolution rather than an arity scan).
     */
    private static SuperConstructorCall resolveSuperConstructor(final StaticTypeCheckingVisitor visitor,
            final ConstructorCallExpression cce, final ClassNode cceType, final boolean isAIC) {
        ArgumentListExpression argumentList = InvocationWriter.makeArgumentList(cce.getArguments());
        ConstructorNode constructor = cce.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (isAIC && constructor != null && constructor.getDeclaringClass() != cceType.redirect()) {
            ArgumentListExpression superArgs = extractSuperConstructorArguments(constructor, argumentList);
            ClassNode[] superArgTypes = visitor.getArgumentTypes(superArgs);
            List<MethodNode> matches = visitor.findMethod(cceType.redirect(), "<init>", superArgTypes);
            ConstructorNode superCtor = matches.size() == 1 && matches.get(0) instanceof ConstructorNode cn ? cn : null;
            return new SuperConstructorCall(superCtor, superArgs);
        }
        return new SuperConstructorCall(constructor, argumentList);
    }

    private static ArgumentListExpression extractSuperConstructorArguments(final ConstructorNode aicConstructor,
            final ArgumentListExpression fullArgs) {
        int superArgCount = findSuperCallArgumentCount(aicConstructor.getCode());
        List<Expression> exprs = fullArgs.getExpressions();
        if (superArgCount < 0 || superArgCount >= exprs.size()) {
            return fullArgs;
        }
        return new ArgumentListExpression(exprs.subList(exprs.size() - superArgCount, exprs.size()));
    }

    private static int findSuperCallArgumentCount(final Statement code) {
        if (code instanceof ExpressionStatement es && es.getExpression() instanceof ConstructorCallExpression c && c.isSuperCall()) {
            return InvocationWriter.makeArgumentList(c.getArguments()).getExpressions().size();
        }
        if (code instanceof BlockStatement block) {
            for (Statement stmt : block.getStatements()) {
                int count = findSuperCallArgumentCount(stmt);
                if (count >= 0) return count;
            }
        }
        return -1;
    }

    private static ClassNode[] resolveDiamondArgumentTypes(final StaticTypeCheckingVisitor visitor, final ClassNode concreteType,
            final ConstructorNode constructor, final ArgumentListExpression argumentList,
            final List<Resolution> nestedCommits, final List<DiamondResolution> nestedDiamonds) {
        ClassNode[] argTypes = visitor.getArgumentTypes(argumentList);
        Map<GenericsTypeName, GenericsType> spec = GenericsUtils.extractPlaceholders(concreteType);
        Parameter[] params = constructor.getParameters();
        if (params.length == 0) return argTypes;
        boolean varargs = isVargs(params);
        int n = argumentList.getExpressions().size();
        for (int i = 0; i < n; i += 1) {
            int pIdx = Math.min(i, params.length - 1);
            ClassNode pt = applyGenericsContext(spec, params[pIdx].getOriginType());
            if (varargs && i >= params.length - 1 && pt.isArray() && (n != params.length || !argTypes[i].isArray())) {
                pt = pt.getComponentType();
            }
            if (!pt.isUsingGenerics() && !pt.isGenericsPlaceHolder()) continue;
            Expression arg = argumentList.getExpression(i);
            if (arg instanceof ListExpression) {
                argTypes[i] = getLiteralResultType(pt, argTypes[i], ArrayList_TYPE);
            } else if (arg instanceof MapExpression) {
                argTypes[i] = getLiteralResultType(pt, argTypes[i], LinkedHashMap_TYPE);
            } else if (arg instanceof ConstructorCallExpression innerCce && !GenericsUtils.hasUnresolvedGenerics(pt)
                    && (innerCce.getType().equals(pt) || implementsInterfaceOrIsSubclassOf(innerCce.getType(), pt))) {
                DiamondResolution innerDiamond = resolveDiamond(visitor, innerCce, pt);
                if (innerDiamond.isDiamond() && innerDiamond.isConstructorValid()) {
                    argTypes[i] = innerDiamond.inferredType();
                    nestedDiamonds.add(innerDiamond);
                }
            } else if (!GenericsUtils.hasUnresolvedGenerics(pt)) {
                Resolution nested = resolve(visitor, pt, argTypes[i], arg);
                if (nested.isAccepted() && nested.resolvedType() != argTypes[i]) {
                    argTypes[i] = nested.resolvedType();
                    if (nested.hasDeferredCommits()) {
                        nestedCommits.add(nested);
                    }
                }
            }
        }
        return argTypes;
    }

    /**
     * Replaces any wildcard type arguments derived from a target type with a concrete
     * instantiation so the diamond's constructor can be checked against concrete type
     * arguments. For a lower-bounded wildcard ({@code ? super L}) with a concrete
     * argument-inferred witness {@code A}, the least upper bound of {@code L} and {@code A}
     * satisfies both the target's lower bound and the constructor argument (JLS 18.5.2).
     */
    static ClassNode concreteDiamondType(final ClassNode parameterizedType, final ClassNode argumentInferred) {
        GenericsType[] gts = parameterizedType.getGenericsTypes();
        if (gts == null) return parameterizedType;
        boolean hasWildcard = false;
        for (GenericsType gt : gts) {
            if (gt.isWildcard()) {
                hasWildcard = true;
                break;
            }
        }
        if (!hasWildcard) return parameterizedType;
        GenericsType[] inferredGts = argumentInferred != null && argumentInferred.equals(parameterizedType)
                ? argumentInferred.getGenericsTypes() : null;
        GenericsType[] declaredGts = parameterizedType.redirect().getGenericsTypes();
        GenericsType[] concrete = new GenericsType[gts.length];
        for (int i = 0; i < gts.length; i += 1) {
            GenericsType gt = gts[i];
            if (!gt.isWildcard()) {
                concrete[i] = gt;
                continue;
            }
            ClassNode bound = concreteWildcardBound(gt);
            if (gt.getLowerBound() == null && gt.getUpperBounds() == null && isObjectType(bound)
                    && declaredGts != null && i < declaredGts.length && declaredGts[i].getUpperBounds() != null) {
                ClassNode declaredBound = getCombinedBoundType(declaredGts[i]);
                if (!GenericsUtils.hasUnresolvedGenerics(declaredBound)) {
                    bound = declaredBound;
                }
            }
            if (gt.getLowerBound() != null && inferredGts != null && i < inferredGts.length) {
                GenericsType inferred = inferredGts[i];
                if (!inferred.isWildcard() && !inferred.isPlaceholder() && !containsInferencePlaceholder(inferred.getType())) {
                    ClassNode argType = wrapTypeIfNecessary(inferred.getType());
                    if (!implementsInterfaceOrIsSubclassOf(argType, bound)) {
                        ClassNode widened = lowestUpperBound(bound, argType);
                        if (widened instanceof WideningCategories.LowestUpperBoundClassNode lub) {
                            widened = lub.getSuperClass();
                        }
                        if (declaredGts == null || i >= declaredGts.length || declaredGts[i].isCompatibleWith(widened)) {
                            bound = widened;
                        }
                    }
                }
            }
            concrete[i] = bound.asGenericsType();
        }
        ClassNode copy = parameterizedType.getPlainNodeReference();
        copy.setGenericsTypes(concrete);
        return copy;
    }

    private record CallReceiverInfo(MethodNode method, ClassNode receiverForCheck,
            Map<GenericsTypeName, GenericsType> receiverContext, boolean rawReceiver) {}

    private record AdaptedCallArguments(ClassNode[] argTypes, List<RetargetedReference> retargeted,
            List<Resolution> nestedCommits) {}

    /**
     * Resolves an unparameterized generic method call against {@code targetType} by binding
     * target-determined method type parameters, validating functor and nested poly arguments
     * purely, and delegating full receiver/bound/argument/varargs/LUB validation to
     * {@link StaticTypeCheckingSupport#typeCheckMethodsWithGenerics}.
     */
    private static Resolution resolveGenericMethodCall(final StaticTypeCheckingVisitor visitor,
            final ClassNode targetType, final Expression call) {
        MethodNode selectedMethod = call.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (selectedMethod == null) return Resolution.REJECTED;
        CallReceiverInfo receiverInfo = resolveCallReceiver(visitor, selectedMethod, call);
        if (receiverInfo == null) return Resolution.REJECTED;

        MethodNode method = receiverInfo.method();
        GenericsType[] typeParameters = method.getGenericsTypes();
        ClassNode returnType = method.getReturnType();
        if (typeParameters == null || typeParameters.length == 0 || !GenericsUtils.hasUnresolvedGenerics(returnType)) {
            return Resolution.REJECTED;
        }
        Set<String> names = new HashSet<>(typeParameters.length);
        for (GenericsType tp : typeParameters) names.add(tp.getName());
        Map<GenericsTypeName, GenericsType> receiverContext = receiverInfo.receiverContext();
        if (!receiverContext.isEmpty()) {
            receiverContext = new HashMap<>(receiverContext);
            for (String name : names) receiverContext.remove(new GenericsTypeName(name));
            returnType = applyGenericsContext(receiverContext, returnType);
            typeParameters = applyGenericsContext(receiverContext, typeParameters);
        }
        if (!mentionsAnyTypeVariable(returnType, names)) return Resolution.REJECTED;
        if (receiverInfo.rawReceiver() && anyTypeVariable(returnType, name -> !names.contains(name))) return Resolution.REJECTED;

        ClassNode viewed = viewReturnTypeAsTarget(returnType, targetType);
        if (viewed == null) return Resolution.REJECTED;

        Map<GenericsTypeName, GenericsType> targetConnections = new HashMap<>();
        extractGenericsConnections(targetConnections, targetType, viewed);
        targetConnections.keySet().removeIf(name -> !names.contains(name.getName()));
        normalizeWildcardTargetConnections(targetConnections, typeParameters);
        if (targetConnections.isEmpty()) return Resolution.REJECTED;

        List<Expression> arguments = InvocationWriter.makeArgumentList(((MethodCall) call).getArguments()).getExpressions();
        Parameter[] parameters = selectedMethod.getParameters();
        int n = arguments.size();
        if (n != parameters.length && !(isVargs(parameters) && n >= parameters.length - 1)) return Resolution.REJECTED;

        Map<GenericsTypeName, GenericsType> workingConnections = new HashMap<>(targetConnections);
        Set<String> openTypeParameters = new HashSet<>(names);
        workingConnections.keySet().forEach(resolved -> openTypeParameters.remove(resolved.getName()));
        bindOpenParametersFromConcreteInputs(visitor, selectedMethod, method, receiverInfo.receiverForCheck(),
                receiverContext, parameters, arguments, typeParameters, workingConnections, openTypeParameters);

        AdaptedCallArguments adapted = resolveCallArguments(visitor, parameters, arguments,
                receiverContext, typeParameters, names, workingConnections, openTypeParameters);
        if (adapted == null) return Resolution.REJECTED;

        Map<GenericsTypeName, GenericsType> resolvedGenerics = new HashMap<>();
        if (!typeCheckMethodsWithGenerics(receiverInfo.receiverForCheck(), adapted.argTypes(), selectedMethod, null,
                targetConnections, arguments, resolvedGenerics)) {
            return Resolution.REJECTED;
        }
        Set<String> stillOpen = new HashSet<>();
        for (GenericsType tp : typeParameters) {
            GenericsType val = resolvedGenerics.get(new GenericsTypeName(tp.getName()));
            if (StaticTypeCheckingSupport.isUnresolvedMethodTypeParameter(tp, val)) {
                stillOpen.add(tp.getName());
            }
        }
        ClassNode instantiated = applyGenericsContext(resolvedGenerics, viewed);
        if (!mentionsAnyTypeVariable(viewed, stillOpen) && hasIncompatibleGenerics(targetType, instantiated)) {
            return Resolution.REJECTED;
        }
        ClassNode resolvedReturn = targetType;
        if (!mentionsAnyTypeVariable(returnType, stillOpen)) {
            ClassNode concreteReturn = applyGenericsContext(resolvedGenerics, returnType);
            if (!containsInferencePlaceholder(concreteReturn) && !hasIncompatibleGenerics(targetType, concreteReturn)) {
                resolvedReturn = concreteReturn;
            }
        }
        return Resolution.adapted(call, resolvedReturn, targetType, adapted.retargeted(), adapted.nestedCommits());
    }

    private static CallReceiverInfo resolveCallReceiver(final StaticTypeCheckingVisitor visitor,
            final MethodNode selectedMethod, final Expression call) {
        MethodNode method = selectedMethod;
        ClassNode receiverForCheck = selectedMethod.getDeclaringClass();
        Map<GenericsTypeName, GenericsType> receiverContext = Collections.emptyMap();
        boolean rawReceiver = false;
        if (selectedMethod instanceof ExtensionMethodNode emn) {
            if (!(call instanceof MethodCallExpression mce)) return null;
            receiverForCheck = resolveCallReceiverType(visitor, mce.getObjectExpression());
            if (receiverForCheck == null) return null;
            method = emn.getExtensionMethodNode();
        } else if (call instanceof MethodCallExpression mce && !selectedMethod.isStatic()) {
            ClassNode receiverType = resolveCallReceiverType(visitor, mce.getObjectExpression());
            if (receiverType != null && implementsInterfaceOrIsSubclassOf(receiverType, selectedMethod.getDeclaringClass())) {
                receiverForCheck = receiverType;
                if (isRawType(receiverType)) {
                    rawReceiver = true;
                } else if (receiverType.getGenericsTypes() != null) {
                    receiverContext = StaticTypeCheckingVisitor.extractPlaceHoldersVisibleToDeclaration(receiverType, selectedMethod, null);
                }
            }
        }
        return new CallReceiverInfo(method, receiverForCheck, receiverContext, rawReceiver);
    }

    private static AdaptedCallArguments resolveCallArguments(final StaticTypeCheckingVisitor visitor,
            final Parameter[] parameters, final List<Expression> arguments,
            final Map<GenericsTypeName, GenericsType> receiverContext, final GenericsType[] typeParameters,
            final Set<String> names, final Map<GenericsTypeName, GenericsType> workingConnections,
            final Set<String> openTypeParameters) {
        int n = arguments.size();
        ClassNode[] argTypes = new ClassNode[n];
        List<RetargetedReference> retargeted = Collections.emptyList();
        List<Resolution> nestedCommits = Collections.emptyList();

        for (int i = 0; i < n; i += 1) {
            Expression argument = arguments.get(i);
            boolean lastArg = i >= parameters.length - 1;
            ClassNode rawParamType = parameters[Math.min(i, parameters.length - 1)].getOriginType();
            if (!receiverContext.isEmpty()) {
                rawParamType = applyGenericsContext(receiverContext, rawParamType);
            }
            if (isNullConstant(argument)) {
                argTypes[i] = UNKNOWN_PARAMETER_TYPE;
                continue;
            }
            ClassNode argType = wrapTypeIfNecessary(visitor.getType(argument));
            if (lastArg && rawParamType.isArray() && (n != parameters.length || !argType.isArray())) {
                rawParamType = rawParamType.getComponentType();
            }
            if (GenericsUtils.hasUnresolvedGenerics(rawParamType)) {
                if (argument instanceof ClosureExpression || argument instanceof LambdaExpression || argument instanceof MethodPointerExpression) {
                    FunctorSignatureResolver.FunctorTargetResult result = FunctorSignatureResolver.checkTargetTypedFunctorArgument(
                            visitor, argument, rawParamType, typeParameters, workingConnections, openTypeParameters);
                    if (result == null) return null;
                    if (!result.resolvedOpen().isEmpty()) {
                        workingConnections.putAll(result.resolvedOpen());
                        result.resolvedOpen().keySet().forEach(k -> openTypeParameters.remove(k.getName()));
                    }
                    if (result.retargetedType() != null && argument instanceof MethodReferenceExpression reference) {
                        if (retargeted.isEmpty()) retargeted = new ArrayList<>(1);
                        retargeted.add(new RetargetedReference(reference, result.retargetedType()));
                    }
                    if (!result.nestedResolutions().isEmpty()) {
                        if (nestedCommits.isEmpty()) nestedCommits = new ArrayList<>(result.nestedResolutions().size());
                        nestedCommits.addAll(result.nestedResolutions());
                    }
                    ClassNode resolvedParam = applyGenericsContext(workingConnections, rawParamType);
                    if (CLOSURE_TYPE.equals(resolvedParam) || isSAMType(resolvedParam)) {
                        argType = concreteFunctionalType(resolvedParam);
                    }
                } else {
                    Resolution nestedArg = resolveValueArgument(visitor, argument, argType, rawParamType, lastArg,
                            typeParameters, names, workingConnections, openTypeParameters);
                    if (!nestedArg.isAccepted()) return null;
                    argType = nestedArg.resolvedType();
                    if (nestedArg.hasDeferredCommits()) {
                        if (nestedCommits.isEmpty()) nestedCommits = new ArrayList<>(1);
                        nestedCommits.add(nestedArg);
                    }
                }
            } else if ((argument instanceof ClosureExpression || argument instanceof LambdaExpression || argument instanceof MethodPointerExpression)
                    && isSAMType(rawParamType)) {
                argType = concreteFunctionalType(rawParamType);
            }
            argTypes[i] = argType;
        }
        return new AdaptedCallArguments(argTypes, retargeted, nestedCommits);
    }

    /**
     * Replaces top-level wildcards on a resolved functional interface or {@code Closure}
     * parameter type (e.g. {@code Function<? super T, ? extends U>}) with their concrete bounds
     * ({@code Function<T, U>}) so passing the validated functor into
     * {@link StaticTypeCheckingSupport#typeCheckMethodsWithGenerics} does not bind type
     * parameters to wildcards.
     */
    private static ClassNode concreteFunctionalType(final ClassNode functionalType) {
        GenericsType[] gts = functionalType.getGenericsTypes();
        if (gts == null || gts.length == 0) return functionalType;
        GenericsType[] concrete = null;
        for (int i = 0; i < gts.length; i += 1) {
            if (gts[i].isWildcard()) {
                if (concrete == null) concrete = gts.clone();
                concrete[i] = concreteWildcardBound(gts[i]).asGenericsType();
            }
        }
        if (concrete == null) return functionalType;
        ClassNode copy = functionalType.getPlainNodeReference();
        copy.setGenericsTypes(concrete);
        return copy;
    }

    private static void bindOpenParametersFromConcreteInputs(final StaticTypeCheckingVisitor visitor,
            final MethodNode selectedMethod, final MethodNode method, final ClassNode receiverForCheck,
            final Map<GenericsTypeName, GenericsType> receiverContext, final Parameter[] parameters,
            final List<Expression> arguments, final GenericsType[] typeParameters,
            final Map<GenericsTypeName, GenericsType> connections, final Set<String> openTypeParameters) {
        if (openTypeParameters.isEmpty()) return;
        if (selectedMethod instanceof ExtensionMethodNode) {
            Parameter[] underlying = method.getParameters();
            if (underlying.length > 0) {
                extractOpenBindings(visitor, wrapTypeIfNecessary(receiverForCheck), underlying[0].getOriginType(),
                        typeParameters, connections, openTypeParameters);
            }
        }
        int n = arguments.size();
        for (int i = 0; i < n && !openTypeParameters.isEmpty(); i += 1) {
            Expression argument = arguments.get(i);
            if (isNullConstant(argument) || argument instanceof ClosureExpression || argument instanceof MethodPointerExpression) continue;
            ClassNode paramType = parameters[Math.min(i, parameters.length - 1)].getOriginType();
            if (!receiverContext.isEmpty()) {
                paramType = applyGenericsContext(receiverContext, paramType);
            }
            if (!mentionsAnyTypeVariable(paramType, openTypeParameters)) continue;
            ClassNode argType = wrapTypeIfNecessary(visitor.getType(argument));
            if (argType == null) continue;
            if (i >= parameters.length - 1 && paramType.isArray() && (n != parameters.length || !argType.isArray())) {
                paramType = paramType.getComponentType();
            }
            extractOpenBindings(visitor, argType, paramType, typeParameters, connections, openTypeParameters);
        }
    }

    private static void extractOpenBindings(final StaticTypeCheckingVisitor visitor, final ClassNode argType, final ClassNode paramType,
            final GenericsType[] typeParameters, final Map<GenericsTypeName, GenericsType> connections,
            final Set<String> openTypeParameters) {
        Map<GenericsTypeName, GenericsType> fromArg = new HashMap<>();
        extractGenericsConnections(fromArg, argType, paramType);
        fromArg.entrySet().removeIf(e -> {
            GenericsType v = e.getValue();
            if (!openTypeParameters.contains(e.getKey().getName()) || v == null) return true;
            if (v.isWildcard()) {
                ClassNode bound = v.getLowerBound() != null ? v.getLowerBound()
                        : (v.getUpperBounds() != null && v.getUpperBounds().length > 0 ? v.getUpperBounds()[0]
                                : (v.getType() != null && !"?".equals(v.getType().getUnresolvedName()) ? v.getType() : null));
                if (bound == null || containsInferencePlaceholder(bound)) return true;
                return bound.isGenericsPlaceHolder() && !visitor.isRigidEnclosingTypeVariable(bound);
            }
            ClassNode vt = v.getType();
            if (vt == null || containsInferencePlaceholder(vt)) return true;
            return v.isPlaceholder() && !visitor.isRigidEnclosingTypeVariable(vt);
        });
        if (!fromArg.isEmpty()) {
            normalizeWildcardTargetConnections(fromArg, typeParameters);
            connections.putAll(fromArg);
            fromArg.keySet().forEach(k -> openTypeParameters.remove(k.getName()));
        }
    }

    /**
     * Purely resolves {@code expression} (whose inferred type is {@code type}) against any
     * concrete upper bounds of an open method type parameter {@code openParameterType}.
     * Upper bounds that still reference another parameter in {@code openTypeParameters} are
     * deferred until an enclosing target supplies them.
     */
    static Resolution resolveOpenTypeParameter(final StaticTypeCheckingVisitor visitor,
            final ClassNode openParameterType, final ClassNode type, final Expression expression,
            final Set<String> openTypeParameters) {
        return resolveOpenTypeParameterArgument(visitor, expression, type, openParameterType,
                null, Collections.emptyMap(), Collections.emptySet(), openTypeParameters, false);
    }

    private static Resolution resolveValueArgument(final StaticTypeCheckingVisitor visitor, final Expression argument,
            final ClassNode argumentType, final ClassNode rawParameterType, final boolean lastArg,
            final GenericsType[] typeParameters, final Set<String> names,
            final Map<GenericsTypeName, GenericsType> connections, final Set<String> openTypeParameters) {
        boolean parameterHasOpenTypeVar = mentionsAnyTypeVariable(rawParameterType, openTypeParameters);
        ClassNode parameterType = applyGenericsContext(connections, rawParameterType);
        ClassNode resolvedArgumentType = containsInferencePlaceholder(argumentType)
                ? getLiteralResultType(parameterType, argumentType, argument)
                : argumentType;
        if (parameterHasOpenTypeVar) {
            if (parameterType.isGenericsPlaceHolder() && openTypeParameters.contains(parameterType.getUnresolvedName())) {
                return resolveOpenTypeParameterArgument(visitor, argument, resolvedArgumentType, parameterType,
                        typeParameters, connections, names, openTypeParameters, true);
            }
            ClassNode wildcardedParam = replaceOpenTypeParametersWithWildcards(typeParameters, openTypeParameters, parameterType);
            if (!isAssignableTo(resolvedArgumentType, parameterType) || hasIncompatibleGenerics(wildcardedParam, resolvedArgumentType, argument)) {
                return resolveTargetTyped(visitor, wildcardedParam, resolvedArgumentType, argument, names);
            }
            return Resolution.accepted(resolvedArgumentType);
        }
        if (typeCheckMethodArgumentWithGenerics(parameterType, resolvedArgumentType, lastArg)
                && isSubtypeWithoutConversion(resolvedArgumentType, parameterType)
                && !hasIncompatibleGenerics(wrapTypeIfNecessary(parameterType), resolvedArgumentType, argument)) {
            if (containsEmptyDiamond(resolvedArgumentType) && !containsEmptyDiamond(parameterType)) {
                Resolution adapted = resolveTargetTyped(visitor, parameterType, resolvedArgumentType, argument, names);
                if (adapted.isAccepted()) {
                    return adapted;
                }
            }
            return Resolution.accepted(resolvedArgumentType);
        }
        return resolveTargetTyped(visitor, parameterType, resolvedArgumentType, argument, names);
    }

    private static Resolution resolveOpenTypeParameterArgument(final StaticTypeCheckingVisitor visitor,
            final Expression argument, final ClassNode argumentType, final ClassNode parameterType,
            final GenericsType[] typeParameters, final Map<GenericsTypeName, GenericsType> connections,
            final Set<String> names, final Set<String> openTypeParameters, final boolean wildcardOpenBounds) {
        Resolution accepted = Resolution.accepted(argumentType);
        List<ClassNode> checkedBounds = new ArrayList<>();
        for (ClassNode rawUb : effectiveUpperBoundsForOpen(parameterType, openTypeParameters)) {
            ClassNode ub = connections.isEmpty() ? rawUb : applyGenericsContext(connections, rawUb);
            if (!wildcardOpenBounds && mentionsAnyTypeVariable(ub, openTypeParameters)) {
                continue;
            }
            ClassNode bound = wildcardOpenBounds
                    ? replaceOpenTypeParametersWithWildcards(typeParameters, openTypeParameters, ub)
                    : ub;
            checkedBounds.add(bound);
            ClassNode effectiveArgType = containsInferencePlaceholder(accepted.resolvedType())
                    ? getLiteralResultType(bound, accepted.resolvedType(), argument)
                    : accepted.resolvedType();
            if (!isSubtypeWithoutConversion(effectiveArgType, bound)
                    || hasIncompatibleGenerics(bound, effectiveArgType, argument)) {
                Resolution resolved = resolveTargetTyped(visitor, bound, effectiveArgType, argument, names);
                if (!resolved.isAccepted()) {
                    return Resolution.REJECTED;
                }
                accepted = resolved;
            }
        }
        if (accepted.hasDeferredCommits() && checkedBounds.size() > 1) {
            ClassNode finalType = accepted.resolvedType();
            for (ClassNode bound : checkedBounds) {
                if (!isSubtypeWithoutConversion(finalType, bound)
                        || hasIncompatibleGenerics(bound, finalType, argument)) {
                    return Resolution.REJECTED;
                }
            }
        }
        return accepted;
    }

    private static List<ClassNode> effectiveUpperBoundsForOpen(final ClassNode openTypeParam, final Set<String> openTypeParameters) {
        List<ClassNode> result = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        Deque<ClassNode> work = new ArrayDeque<>();
        work.add(openTypeParam);
        while (!work.isEmpty()) {
            ClassNode current = work.poll();
            if (current.isGenericsPlaceHolder() && openTypeParameters.contains(current.getUnresolvedName())) {
                if (!visited.add(current.getUnresolvedName())) continue;
                ClassNode[] bounds = GenericsType.upperBoundsOf(current);
                if (bounds != null) {
                    for (ClassNode b : bounds) {
                        if (b != null) work.add(b);
                    }
                }
            } else {
                result.add(current);
            }
        }
        return result.isEmpty() ? List.of(OBJECT_TYPE) : result;
    }

    private static ClassNode resolveCallReceiverType(final StaticTypeCheckingVisitor visitor, final Expression objectExpression) {
        ClassNode receiverType = objectExpression.getNodeMetaData(StaticCompilationMetadataKeys.PROPERTY_OWNER);
        return receiverType != null ? receiverType : visitor.getType(objectExpression);
    }

    private static ClassNode viewReturnTypeAsTarget(final ClassNode returnType, final ClassNode targetType) {
        if (returnType.isGenericsPlaceHolder() || returnType.equals(targetType)) {
            return returnType;
        }
        if (returnType.isArray() && targetType.isArray()) {
            return returnType;
        }
        if (!implementsInterfaceOrIsSubclassOf(returnType, targetType)) {
            return null;
        }
        return GenericsUtils.parameterizeType(returnType, targetType);
    }

    /**
     * A spread expression such as {@code list*.getClass()} or {@code list*.name} makes a new
     * list, so in an assignment or return context its element type is taken from the target,
     * as it is for {@code list.collect { it.getClass() }}. The expression is accepted when the
     * type of its elements fits the type argument of the target.
     */
    private static boolean isSpreadApplicable(final ClassNode targetType, final ClassNode spreadType, final Expression expression) {
        boolean spread = expression instanceof MethodCallExpression mce ? mce.isSpreadSafe()
                : expression instanceof PropertyExpression pe && pe.isSpreadSafe();
        if (!spread || !LIST_TYPE.equals(spreadType)) return false;
        GenericsType[] elementTypes = spreadType.getGenericsTypes();
        if (elementTypes == null || elementTypes.length != 1 || elementTypes[0].isWildcard() || elementTypes[0].isPlaceholder()) return false;
        if (!LIST_TYPE.equals(targetType) && !implementsInterfaceOrIsSubclassOf(LIST_TYPE, targetType)) return false;

        ClassNode declared = LIST_TYPE.redirect();
        ClassNode viewed = LIST_TYPE.equals(targetType) ? declared : GenericsUtils.parameterizeType(declared, targetType);
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        extractGenericsConnections(connections, targetType, viewed);
        GenericsType expected = connections.get(new GenericsTypeName(declared.getGenericsTypes()[0].getName()));
        if (expected == null || expected.isWildcard() || expected.isPlaceholder()) return false;

        ClassNode elementType = wrapTypeIfNecessary(elementTypes[0].getType());
        return typeCheckMethodArgumentWithGenerics(expected.getType(), elementType, false)
                && isSubtypeWithoutConversion(elementTypes[0].getType(), expected.getType())
                && !hasIncompatibleGenerics(expected.getType(), elementType);
    }

    static ClassNode concreteWildcardBound(final GenericsType wildcard) {
        if (wildcard.getLowerBound() != null) return wildcard.getLowerBound();
        if (wildcard.getUpperBounds() != null) return wildcard.getUpperBounds()[0];
        ClassNode type = wildcard.getType();
        return type != null && !"?".equals(type.getUnresolvedName()) ? type : OBJECT_TYPE;
    }

    private static void normalizeWildcardTargetConnections(final Map<GenericsTypeName, GenericsType> connections,
            final GenericsType[] typeParameters) {
        for (Map.Entry<GenericsTypeName, GenericsType> entry : connections.entrySet()) {
            GenericsType value = entry.getValue();
            if (value.isWildcard()) {
                ClassNode bound = concreteWildcardBound(value);
                if (value.getLowerBound() == null && typeParameters != null) {
                    for (GenericsType tp : typeParameters) {
                        if (entry.getKey().getName().equals(tp.getName())) {
                            if (tp.getUpperBounds() != null) {
                                ClassNode tpBound = getCombinedBoundType(tp);
                                if (!isObjectType(tpBound) && implementsInterfaceOrIsSubclassOf(tpBound, bound)
                                        && !GenericsUtils.hasUnresolvedGenerics(tpBound)) {
                                    bound = tpBound;
                                }
                            }
                            break;
                        }
                    }
                }
                entry.setValue(bound.asGenericsType());
            }
        }
    }

    private static ClassNode replaceOpenTypeParametersWithWildcards(final GenericsType[] typeParameters,
            final Set<String> openTypeParameters, final ClassNode parameterType) {
        if (parameterType.isGenericsPlaceHolder()) {
            return parameterType;
        }
        Map<GenericsTypeName, GenericsType> openWildcards = new HashMap<>();
        for (GenericsType tp : typeParameters) {
            if (!openTypeParameters.contains(tp.getName())) continue;
            ClassNode[] upperBounds = tp.getUpperBounds();
            if (upperBounds != null) {
                if (upperBounds.length == 1 && isObjectType(upperBounds[0]) && !upperBounds[0].isGenericsPlaceHolder()) {
                    upperBounds = null;
                } else {
                    for (ClassNode upper : upperBounds) {
                        if (mentionsAnyTypeVariable(upper, openTypeParameters)) {
                            upperBounds = null;
                            break;
                        }
                    }
                }
            }
            GenericsType wildcard = new GenericsType(ClassHelper.makeWithoutCaching("?"), upperBounds, null);
            wildcard.setWildcard(true);
            openWildcards.put(new GenericsTypeName(tp.getName()), wildcard);
        }
        return openWildcards.isEmpty() ? parameterType : applyGenericsContext(openWildcards, parameterType);
    }

    /**
     * The type arguments that {@code targetType} gives the type parameters named in {@code type},
     * a wildcard taken as its bound. Empty if {@code type} is not a {@code targetType}.
     */
    static Map<GenericsTypeName, GenericsType> typeArgumentsFromTarget(final GenericsType[] typeParameters,
            final ClassNode type, final ClassNode targetType) {
        Map<GenericsTypeName, GenericsType> connections = new HashMap<>();
        ClassNode viewed = type;
        if (!type.isGenericsPlaceHolder() && !type.equals(targetType)) {
            if (!implementsInterfaceOrIsSubclassOf(type, targetType)) return connections;
            viewed = GenericsUtils.parameterizeType(type, targetType);
        }
        extractGenericsConnections(connections, targetType, viewed);
        Set<String> names = new HashSet<>(typeParameters.length);
        for (GenericsType tp : typeParameters) names.add(tp.getName());
        connections.keySet().removeIf(name -> !names.contains(name.getName()));
        connections.values().removeIf(GenericsType::isPlaceholder);
        normalizeWildcardTargetConnections(connections, null);
        return connections;
    }
}
