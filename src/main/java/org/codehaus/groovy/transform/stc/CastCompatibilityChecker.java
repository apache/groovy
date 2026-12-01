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
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.ListExpression;
import org.codehaus.groovy.ast.expr.MapExpression;
import org.codehaus.groovy.ast.expr.MethodPointerExpression;
import org.codehaus.groovy.ast.tools.GenericsUtils;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.codehaus.groovy.ast.ClassHelper.CLOSURE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveType;
import static org.codehaus.groovy.ast.tools.GeneralUtils.varX;
import static org.codehaus.groovy.ast.tools.WideningCategories.implementsInterfaceOrSubclassOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.ArrayList_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.LinkedHashMap_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.implementsInterfaceOrIsSubclassOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isInferencePlaceholder;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isRawType;

/**
 * Pure JLS §5.5.1 reference-cast compatibility checks for type variables and parameterized types.
 * <p>
 * Keeps explicit casts involving type variables free of Groovy type transformations (such as
 * numeric, {@code GString}, collection, map, or closure-to-SAM coercions that cannot target an
 * erased type parameter), validates all upper bounds of multi-bound type variables, and rejects
 * casts between provably distinct parameterizations of a common generic type.
 */
final class CastCompatibilityChecker {

    private static final int MAX_PROVABLY_DISTINCT_DEPTH = 16;

    private CastCompatibilityChecker() {
    }

    /**
     * Checks whether {@code source} (of static type {@code sourceType}) can be cast to a
     * type-variable target {@code targetType} without relying on Groovy type transformations.
     */
    static boolean isCastCompatibleWithTypeVariableTarget(final ClassNode targetType, final ClassNode sourceType, final Expression source) {
        ClassNode effectiveSource = StaticTypeCheckingVisitor.wrapTypeIfNecessary(sourceType);
        List<ClassNode> targetBounds = GenericsType.concreteUpperBoundsOf(targetType);
        ClassNode exactLiteralClass = exactRuntimeClassOfLiteral(source);
        if (exactLiteralClass != null) {
            for (ClassNode targetBound : targetBounds) {
                if (!implementsInterfaceOrIsSubclassOf(exactLiteralClass, targetBound)) {
                    return false;
                }
                if (areProvablyDistinct(targetBound, effectiveSource, source, 0)) {
                    return false;
                }
            }
            return true;
        }
        if (effectiveSource.isGenericsPlaceHolder()) {
            List<ClassNode> sourceBounds = GenericsType.concreteUpperBoundsOf(effectiveSource);
            for (ClassNode targetBound : targetBounds) {
                for (ClassNode sourceBound : sourceBounds) {
                    if (!isStrictReferenceCastCompatible(targetBound, sourceBound, null)) {
                        return false;
                    }
                }
            }
            return true;
        }
        for (ClassNode targetBound : targetBounds) {
            if (!isStrictReferenceCastCompatible(targetBound, effectiveSource, source)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether a type-variable {@code sourceType} can be cast to a concrete {@code targetType}.
     * Every concrete upper bound of {@code sourceType} must be cast-compatible with {@code targetType}.
     */
    static boolean isCastCompatibleFromTypeVariableSource(final ClassNode targetType, final ClassNode sourceType,
            final Expression source, final StaticTypeCheckingVisitor visitor) {
        List<ClassNode> sourceBounds = GenericsType.concreteUpperBoundsOf(sourceType);
        if (isPrimitiveType(targetType)) {
            for (ClassNode sourceBound : sourceBounds) {
                if (!visitor.checkCast(targetType, varX("_", sourceBound))) {
                    return false;
                }
            }
            return true;
        }
        for (ClassNode sourceBound : sourceBounds) {
            if (!isStrictReferenceCastCompatible(targetType, sourceBound, source)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether two reference types are provably distinct per JLS §5.5.1 because they share
     * a parameterized supertype with provably distinct type arguments.
     */
    static boolean areProvablyDistinct(final ClassNode targetType, final ClassNode sourceType, final Expression source) {
        return areProvablyDistinct(targetType, sourceType, source, 0);
    }

    private static ClassNode exactRuntimeClassOfLiteral(final Expression source) {
        if (source instanceof ListExpression) {
            return ArrayList_TYPE;
        }
        if (source instanceof MapExpression) {
            return LinkedHashMap_TYPE;
        }
        if (source instanceof ClosureExpression || source instanceof MethodPointerExpression) {
            return CLOSURE_TYPE;
        }
        return null;
    }

    /**
     * Strict JVM reference-cast compatibility (JLS §5.5.1) without Groovy type-transformation
     * shortcuts: checks class/interface disjointness and provably distinct type arguments.
     */
    private static boolean isStrictReferenceCastCompatible(final ClassNode targetType, final ClassNode sourceType, final Expression source) {
        if (!typesMayOverlap(targetType, sourceType)) {
            return false;
        }
        return !areProvablyDistinct(targetType, sourceType, source, 0);
    }

    private static boolean typesMayOverlap(final ClassNode a, final ClassNode b) {
        if (isObjectType(a) || isObjectType(b)) {
            return true;
        }
        if (a.isArray() || b.isArray()) {
            return implementsInterfaceOrSubclassOf(a, b) || implementsInterfaceOrSubclassOf(b, a);
        }
        if (a.isInterface()) {
            return b.isInterface() || !Modifier.isFinal(b.getModifiers()) || implementsInterfaceOrIsSubclassOf(b, a);
        }
        if (b.isInterface()) {
            return !Modifier.isFinal(a.getModifiers()) || implementsInterfaceOrIsSubclassOf(a, b);
        }
        return implementsInterfaceOrIsSubclassOf(a, b) || implementsInterfaceOrIsSubclassOf(b, a);
    }

    private static boolean areProvablyDistinct(final ClassNode targetType, final ClassNode sourceType,
            final Expression source, final int depth) {
        if (depth >= MAX_PROVABLY_DISTINCT_DEPTH || targetType == null || sourceType == null) {
            return false;
        }
        if (isObjectType(targetType) || isObjectType(sourceType)) {
            return false;
        }
        if (targetType.isArray() || sourceType.isArray()) {
            if (targetType.isArray() && sourceType.isArray()) {
                return areProvablyDistinct(targetType.getComponentType(), sourceType.getComponentType(), null, depth + 1);
            }
            return false;
        }
        if (!targetType.isUsingGenerics() && !sourceType.isUsingGenerics()) {
            return false;
        }
        boolean isCollectionLiteral = source instanceof ListExpression || source instanceof MapExpression;

        if (implementsInterfaceOrIsSubclassOf(sourceType, targetType)) {
            if (targetType.getGenericsTypes() != null && !isRawType(sourceType)) {
                ClassNode asTarget = targetType.equals(sourceType)
                        ? sourceType
                        : GenericsUtils.parameterizeType(sourceType, targetType.redirect());
                if (hasProvablyDistinctArguments(targetType.getGenericsTypes(), asTarget.getGenericsTypes(), isCollectionLiteral, depth + 1)) {
                    return true;
                }
            }
        } else if (implementsInterfaceOrIsSubclassOf(targetType, sourceType)) {
            if (sourceType.getGenericsTypes() != null && !isRawType(targetType)) {
                ClassNode asSource = GenericsUtils.parameterizeType(targetType, sourceType.redirect());
                if (hasProvablyDistinctArguments(asSource.getGenericsTypes(), sourceType.getGenericsTypes(), isCollectionLiteral, depth + 1)) {
                    return true;
                }
            }
        } else {
            Set<ClassNode> targetInterfaces = targetType.getAllInterfaces();
            if (!targetInterfaces.isEmpty()) {
                Set<ClassNode> checked = new HashSet<>();
                for (ClassNode iface : targetInterfaces) {
                    ClassNode redirect = iface.redirect();
                    if (redirect.getGenericsTypes() == null || !checked.add(redirect)) continue;
                    if (!implementsInterfaceOrIsSubclassOf(sourceType, redirect)) continue;
                    ClassNode targetAsIface = GenericsUtils.parameterizeType(targetType, redirect);
                    ClassNode sourceAsIface = GenericsUtils.parameterizeType(sourceType, redirect);
                    if (hasProvablyDistinctArguments(targetAsIface.getGenericsTypes(), sourceAsIface.getGenericsTypes(), isCollectionLiteral, depth + 1)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasProvablyDistinctArguments(final GenericsType[] targetArgs, final GenericsType[] sourceArgs,
            final boolean isCollectionLiteral, final int depth) {
        if (targetArgs == null || sourceArgs == null || targetArgs.length == 0 || targetArgs.length != sourceArgs.length) {
            return false;
        }
        for (int i = 0; i < targetArgs.length; i += 1) {
            if (areTypeArgumentsProvablyDistinct(targetArgs[i], sourceArgs[i], isCollectionLiteral, depth)) {
                return true;
            }
        }
        return false;
    }

    private static boolean areTypeArgumentsProvablyDistinct(final GenericsType targetArg, final GenericsType sourceArg,
            final boolean isCollectionLiteral, final int depth) {
        if (isInferencePlaceholder(targetArg) || isInferencePlaceholder(sourceArg)) {
            return false;
        }
        if (isUnboundedWildcard(targetArg) || isUnboundedWildcard(sourceArg)) {
            return false;
        }
        if (isCollectionLiteral && !sourceArg.isWildcard() && !sourceArg.isPlaceholder()) {
            // Groovy list/map literals allow element widening to a cast target (e.g. (Map<String, Object>) [a: 'hi']),
            // while still rejecting provably incompatible element types (e.g. (List<String>) [1, 2]).
            return !literalElementMatchesTarget(targetArg, sourceArg.getType(), depth);
        }
        if (targetArg.isWildcard() || sourceArg.isWildcard()) {
            return areWildcardArgumentsProvablyDistinct(targetArg, sourceArg, depth);
        }
        if (targetArg.isPlaceholder() || sourceArg.isPlaceholder()) {
            return areTypeVariableArgumentsProvablyDistinct(targetArg, sourceArg, depth);
        }
        ClassNode tType = targetArg.getType();
        ClassNode sType = sourceArg.getType();
        if (!tType.equals(sType)) {
            return true;
        }
        return areProvablyDistinct(tType, sType, null, depth + 1);
    }

    private static boolean literalElementMatchesTarget(final GenericsType targetArg, final ClassNode elementType, final int depth) {
        if (targetArg.isWildcard()) {
            if (targetArg.getLowerBound() != null) {
                return !isBoundViolatedBySubtype(targetArg.getLowerBound(), elementType, depth)
                        || !isBoundViolatedBySubtype(elementType, targetArg.getLowerBound(), depth);
            }
            if (targetArg.getUpperBounds() != null) {
                for (ClassNode ub : targetArg.getUpperBounds()) {
                    if (!satisfiesTypeOrPlaceholder(elementType, ub, depth)) return false;
                }
            }
            return true;
        }
        if (targetArg.isPlaceholder()) {
            return satisfiesAllBounds(elementType, GenericsType.concreteUpperBoundsOf(targetArg), depth);
        }
        return implementsInterfaceOrIsSubclassOf(elementType, targetArg.getType())
                && !areProvablyDistinct(targetArg.getType(), elementType, null, depth + 1);
    }

    private static boolean areTypeVariableArgumentsProvablyDistinct(final GenericsType a, final GenericsType b, final int depth) {
        if (a.isPlaceholder() && b.isPlaceholder()) {
            return !boundsCanShareSubtype(GenericsType.concreteUpperBoundsOf(a), GenericsType.concreteUpperBoundsOf(b), depth);
        }
        GenericsType tv = a.isPlaceholder() ? a : b;
        ClassNode concrete = (a.isPlaceholder() ? b : a).getType();
        return !satisfiesAllBounds(concrete, GenericsType.concreteUpperBoundsOf(tv), depth);
    }

    private static boolean areWildcardArgumentsProvablyDistinct(final GenericsType a, final GenericsType b, final int depth) {
        if (a.isWildcard() && b.isWildcard()) {
            ClassNode aLower = a.getLowerBound();
            ClassNode bLower = b.getLowerBound();
            if (aLower != null && bLower != null) {
                return false; // Object satisfies both ? super A and ? super B
            }
            if (aLower != null) {
                return !wildcardLowerFitsUpper(aLower, b.getUpperBounds(), depth);
            }
            if (bLower != null) {
                return !wildcardLowerFitsUpper(bLower, a.getUpperBounds(), depth);
            }
            return !boundsCanShareSubtype(upperBoundsList(a), upperBoundsList(b), depth);
        }
        GenericsType wild = a.isWildcard() ? a : b;
        GenericsType other = a.isWildcard() ? b : a;
        if (other.isPlaceholder()) {
            List<ClassNode> tvBounds = GenericsType.concreteUpperBoundsOf(other);
            if (wild.getLowerBound() != null) {
                return !wildcardLowerFitsUpper(wild.getLowerBound(), tvBounds.toArray(ClassNode.EMPTY_ARRAY), depth);
            }
            return !boundsCanShareSubtype(upperBoundsList(wild), tvBounds, depth);
        }
        ClassNode concrete = other.getType();
        if (wild.getLowerBound() != null) {
            return isBoundViolatedBySubtype(wild.getLowerBound(), concrete, depth);
        }
        return !satisfiesAllBounds(concrete, upperBoundsList(wild), depth);
    }

    private static boolean wildcardLowerFitsUpper(final ClassNode lower, final ClassNode[] uppers, final int depth) {
        if (lower.isGenericsPlaceHolder()) {
            return boundsCanShareSubtype(GenericsType.concreteUpperBoundsOf(lower), List.of(uppers), depth);
        }
        for (ClassNode upper : uppers) {
            if (!satisfiesTypeOrPlaceholder(lower, upper, depth)) {
                return false;
            }
        }
        return true;
    }

    private static boolean satisfiesTypeOrPlaceholder(final ClassNode candidate, final ClassNode bound, final int depth) {
        if (bound.isGenericsPlaceHolder()) {
            return satisfiesAllBounds(candidate, GenericsType.concreteUpperBoundsOf(bound), depth);
        }
        return implementsInterfaceOrIsSubclassOf(candidate, bound)
                && !areProvablyDistinct(bound, candidate, null, depth + 1);
    }

    private static boolean satisfiesAllBounds(final ClassNode concrete, final List<ClassNode> bounds, final int depth) {
        for (ClassNode bound : bounds) {
            if (!implementsInterfaceOrIsSubclassOf(concrete, bound)
                    || areProvablyDistinct(bound, concrete, null, depth + 1)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isBoundViolatedBySubtype(final ClassNode sub, final ClassNode sup, final int depth) {
        if (sub.isGenericsPlaceHolder()) {
            return !boundsCanShareSubtype(GenericsType.concreteUpperBoundsOf(sub), List.of(sup), depth);
        }
        return !implementsInterfaceOrIsSubclassOf(sub, sup) || areProvablyDistinct(sup, sub, null, depth + 1);
    }

    private static boolean boundsCanShareSubtype(final List<ClassNode> boundsA, final List<ClassNode> boundsB, final int depth) {
        List<ClassNode> resolvedA = expandConcreteBounds(boundsA);
        List<ClassNode> resolvedB = expandConcreteBounds(boundsB);
        for (ClassNode ra : resolvedA) {
            for (ClassNode rb : resolvedB) {
                if (!typesMayOverlap(ra, rb) || areProvablyDistinct(ra, rb, null, depth + 1)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static List<ClassNode> expandConcreteBounds(final List<ClassNode> bounds) {
        List<ClassNode> result = new ArrayList<>(bounds.size());
        for (ClassNode bound : bounds) {
            if (bound.isGenericsPlaceHolder()) {
                result.addAll(GenericsType.concreteUpperBoundsOf(bound));
            } else {
                result.add(bound);
            }
        }
        return result;
    }

    private static List<ClassNode> upperBoundsList(final GenericsType wild) {
        ClassNode[] uppers = wild.getUpperBounds();
        return uppers == null ? List.of() : List.of(uppers);
    }

    private static boolean isUnboundedWildcard(final GenericsType gt) {
        return gt.isWildcard() && gt.getLowerBound() == null && gt.getUpperBounds() == null;
    }
}
