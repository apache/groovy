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

import groovy.lang.Tuple2;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.GenericsType;
import org.codehaus.groovy.ast.GenericsType.GenericsTypeName;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.expr.ClassExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.ConstantExpression;
import org.codehaus.groovy.ast.expr.Expression;
import org.codehaus.groovy.ast.expr.MethodCall;
import org.codehaus.groovy.ast.expr.MethodCallExpression;
import org.codehaus.groovy.ast.expr.MethodPointerExpression;
import org.codehaus.groovy.ast.expr.MethodReferenceExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.ReturnStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.tools.GenericsUtils;
import org.codehaus.groovy.classgen.asm.InvocationWriter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

import static org.codehaus.groovy.ast.ClassHelper.CLOSURE_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.int_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveType;
import static org.codehaus.groovy.ast.ClassHelper.isPrimitiveVoid;
import static org.codehaus.groovy.ast.ClassHelper.isSAMType;
import static org.codehaus.groovy.ast.tools.WideningCategories.lowestUpperBound;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.anyTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.applyGenericsContext;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.chooseBestMethod;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.containsInferencePlaceholder;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.extractGenericsConnections;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.filterMethodsByVisibility;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.findDGMMethodsForClassNode;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.getCombinedBoundType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.hasIncompatibleGenerics;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.implementsInterfaceOrIsSubclassOf;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isAssignableTo;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isRawType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isSubtypeOfRigidTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.isSubtypeWithoutConversion;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.mentionsAnyTypeVariable;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.prettyPrintType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.typeArgumentsKeepBounds;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.CALL_TARGET_TYPE;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.EMPTY_METHODNODE_LIST;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.extractTypesFromParameters;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.isCovariantReturn;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingVisitor.wrapTypeIfNecessary;
import static org.codehaus.groovy.transform.stc.StaticTypesMarker.DIRECT_METHOD_CALL_TARGET;

/**
 * Pure overload, signature, and return-type resolution helpers for method pointers,
 * method references, closures, and lambdas under static type checking.
 */
final class FunctorSignatureResolver {

    private FunctorSignatureResolver() {}

    /**
     * The parameter types a method reference or pointer can be called with, whether the
     * last is a varargs parameter, and the type parameters and declared return type of the
     * method, if any.
     */
    @SuppressWarnings("java:S6218") // internal data carrier; equals/hashCode/toString are never used
    record FunctorSignature(ClassNode[] parameterTypes, boolean varargs, GenericsType[] typeParameters, ClassNode returnType) {
        /**
         * The type of the parameter that takes argument {@code i} of {@code argumentTypes}:
         * the component type of a varargs parameter, unless one array is given for it.
         */
        ClassNode parameterTypeFor(final int i, final ClassNode[] argumentTypes) {
            int count = parameterTypes.length;
            ClassNode parameterType = parameterTypes[Math.min(i, count - 1)];
            if (varargs && i >= count - 1 && !(argumentTypes.length == count
                    && argumentTypes[i] != null && argumentTypes[i].isArray())) {
                parameterType = parameterType.getComponentType();
            }
            return parameterType;
        }
    }

    /**
     * Pure result of validating a closure, lambda, or method reference/pointer against a
     * target-typed parameter: resolved open method type parameters, an optional concrete
     * functional interface type for deferred method-reference retargeting, and any nested
     * target-type resolutions that must commit only when the enclosing call succeeds.
     */
    record FunctorTargetResult(Map<GenericsTypeName, GenericsType> resolvedOpen, ClassNode retargetedType,
            List<TargetTypeResolver.Resolution> nestedResolutions) {
        static final FunctorTargetResult MATCH = new FunctorTargetResult(Collections.emptyMap(), null, Collections.emptyList());

        static FunctorTargetResult of(final Map<GenericsTypeName, GenericsType> resolvedOpen, final ClassNode retargetedType,
                final List<TargetTypeResolver.Resolution> nestedResolutions) {
            return resolvedOpen.isEmpty() && retargetedType == null && nestedResolutions.isEmpty()
                    ? MATCH
                    : new FunctorTargetResult(resolvedOpen, retargetedType, nestedResolutions);
        }
    }

    /**
     * Returns the numbers of arguments a method reference or pointer can be called with,
     * as the methods of its name allow: their own parameters for a static method or a
     * bound receiver, one more (the receiver) for {@code Type::instanceMethod}; or
     * {@code null} if no method is known.
     */
    static IntPredicate functorArity(final StaticTypeCheckingVisitor visitor, final MethodPointerExpression pointer) {
        List<FunctorSignature> signatures = functorSignatures(visitor, pointer, null);
        if (signatures == null) return null;

        BitSet counts = new BitSet();
        int varargsFrom = Integer.MAX_VALUE;
        for (FunctorSignature signature : signatures) {
            int count = signature.parameterTypes().length;
            counts.set(count);
            if (signature.varargs()) {
                varargsFrom = Math.min(varargsFrom, count - 1);
            }
        }
        int fromVarargs = varargsFrom;
        return n -> n >= fromVarargs || counts.get(n);
    }

    /**
     * Returns the parameter types of each method or constructor a method reference or pointer
     * can call: their own parameters for a static method, a constructor or a bound receiver,
     * preceded by the receiver for {@code Type::instanceMethod}; or {@code null} if no method
     * is known.
     */
    static List<FunctorSignature> functorSignatures(final StaticTypeCheckingVisitor visitor,
            final MethodPointerExpression pointer, final ClassNode[] dynamicSamArgs) {
        if (!(pointer.getMethodName() instanceof ConstantExpression)) return null;
        String name = pointer.getMethodName().getText();
        Expression receiver = pointer.getExpression();
        boolean typeReceiver = receiver instanceof ClassExpression;
        ClassNode receiverType = typeReceiver ? receiver.getType() : visitor.getType(receiver);
        if (receiverType == null) return null;
        receiverType = wrapTypeIfNecessary(receiverType);

        List<MethodNode> methods = new ArrayList<>();
        if ("new".equals(name)) {
            if (receiverType.isArray()) return Collections.singletonList(new FunctorSignature(new ClassNode[]{int_TYPE}, false, null, null));
            methods.addAll(receiverType.getDeclaredConstructors());
            typeReceiver = false;
        } else {
            methods.addAll(visitor.findMethodsWithGenerated(receiverType, name));
            methods.addAll(findDGMMethodsForClassNode(visitor.getSourceUnit().getClassLoader(), receiverType, name));
        }
        if (methods.isEmpty()) return null;

        if (dynamicSamArgs != null && !"new".equals(name)) {
            List<MethodNode> visible = filterMethodsByVisibility(methods, visitor.typeCheckingContext.getEnclosingClassNode());
            methods = findSelectableMethods(pointer, receiverType, visible, dynamicSamArgs);
        }

        // the receiver of Type::instanceMethod with the type parameters of its class, so that
        // they take their type arguments from the functional interface
        ClassNode declaredReceiverType = receiverType;
        if (receiverType.getGenericsTypes() == null && receiverType.redirect().getGenericsTypes() != null) {
            declaredReceiverType = receiverType.getPlainNodeReference();
            declaredReceiverType.setGenericsTypes(receiverType.redirect().getGenericsTypes());
        }

        List<FunctorSignature> signatures = new ArrayList<>(methods.size());
        for (MethodNode method : methods) {
            ClassNode[] parameterTypes;
            boolean varargs;
            if (typeReceiver && method instanceof ExtensionMethodNode extension && !extension.isStaticExtension()) {
                method = extension.getExtensionMethodNode(); // its first parameter is the receiver
                parameterTypes = extractTypesFromParameters(method.getParameters());
                varargs = parameterTypes.length > 1 && parameterTypes[parameterTypes.length - 1].isArray();
            } else {
                parameterTypes = extractTypesFromParameters(method.getParameters());
                varargs = parameterTypes.length > 0 && parameterTypes[parameterTypes.length - 1].isArray();
                if (typeReceiver && !method.isStatic()) {
                    ClassNode[] withReceiver = new ClassNode[parameterTypes.length + 1];
                    withReceiver[0] = declaredReceiverType;
                    System.arraycopy(parameterTypes, 0, withReceiver, 1, parameterTypes.length);
                    parameterTypes = withReceiver;
                }
            }
            signatures.add(new FunctorSignature(parameterTypes, varargs, method.getGenericsTypes(),
                    method instanceof ConstructorNode ? null : method.getReturnType()));
        }
        return signatures;
    }

    /**
     * Returns the methods a method reference or pointer names that can be called with the
     * parameter types of a SAM: they take that many arguments, and each SAM parameter type is
     * assignable to the method's parameter, or to the component type of its varargs parameter.
     * Under dynamic dispatch (method pointers and {@code @TypeChecked} method references),
     * when all SAM parameter types are concrete, delegates overload selection to
     * {@link #findSelectableMethods} so every runtime-selectable overload is checked.
     * Returns {@code null} if the functor's methods are not known.
     */
    static List<FunctorSignature> fittingSignatures(final StaticTypeCheckingVisitor visitor,
            final MethodPointerExpression pointer, final ClassNode[] samParameterTypes) {
        boolean dynamicConcrete = !(pointer instanceof MethodReferenceExpression && visitor.isStaticDispatchScope())
                && pointer.getMethodName() instanceof ConstantExpression ce && !"new".equals(ce.getText())
                && Arrays.stream(samParameterTypes).noneMatch(t -> t == null || GenericsUtils.hasUnresolvedGenerics(t));
        List<FunctorSignature> signatures = functorSignatures(visitor, pointer, dynamicConcrete ? samParameterTypes : null);
        if (signatures == null) return null;
        int n = samParameterTypes.length;
        List<FunctorSignature> fitting = new ArrayList<>();
        for (FunctorSignature functor : signatures) {
            if (signatureFits(functor, samParameterTypes, n, dynamicConcrete)) {
                fitting.add(functor);
            }
        }
        return fitting;
    }

    private static boolean signatureFits(final FunctorSignature functor, final ClassNode[] samParameterTypes,
            final int n, final boolean dynamicConcrete) {
        int count = functor.parameterTypes().length;
        if (n != count && !(functor.varargs() && n >= count - 1)) return false;
        // the type arguments of the receiver of Type::instanceMethod, from the first SAM parameter
        Map<GenericsTypeName, GenericsType> receiverSpec = extractUnboundReceiverSpec(functor, samParameterTypes, n, count);
        for (int i = 0; i < n; i += 1) {
            ClassNode samParameterType = samParameterTypes[i];
            ClassNode parameterType = functor.parameterTypeFor(i, samParameterTypes);
            if (i > 0 && !receiverSpec.isEmpty()) parameterType = applyGenericsContext(receiverSpec, parameterType);
            if (samParameterType == null || GenericsUtils.hasUnresolvedGenerics(samParameterType)) continue;
            if (GenericsUtils.hasUnresolvedGenerics(parameterType)) {
                // a parameterized type such as List<T> is checked by its class
                if (parameterType.isGenericsPlaceHolder() || parameterType.isArray()) continue;
                parameterType = parameterType.getPlainNodeReference();
            }
            ClassNode wrappedSam = wrapTypeIfNecessary(samParameterType);
            ClassNode wrappedParam = wrapTypeIfNecessary(parameterType);
            if (!isAssignableTo(wrappedSam, wrappedParam) && !(dynamicConcrete && isAssignableTo(wrappedParam, wrappedSam))) {
                return false;
            }
        }
        if (functor.typeParameters() != null) {
            Map<GenericsTypeName, GenericsType> spec = new HashMap<>();
            for (int i = 0; i < n; i += 1) {
                ClassNode samParameterType = samParameterTypes[i];
                ClassNode parameterType = functor.parameterTypeFor(i, samParameterTypes);
                if (samParameterType != null && !GenericsUtils.hasUnresolvedGenerics(samParameterType)
                        && GenericsUtils.hasUnresolvedGenerics(parameterType)) {
                    extractGenericsConnections(spec, wrapTypeIfNecessary(samParameterType), parameterType);
                }
            }
            spec.values().removeIf(value -> value.isWildcard() || value.isPlaceholder());
            return typeArgumentsKeepBounds(functor.typeParameters(), spec, false);
        }
        return true;
    }

    private static Map<GenericsTypeName, GenericsType> extractUnboundReceiverSpec(final FunctorSignature functor,
            final ClassNode[] samParameterTypes, final int n, final int count) {
        if (n <= 0 || count <= 0 || samParameterTypes[0] == null || GenericsUtils.hasUnresolvedGenerics(samParameterTypes[0])
                || functor.parameterTypes()[0].isGenericsPlaceHolder() || functor.parameterTypes()[0].isArray()
                || !GenericsUtils.hasUnresolvedGenerics(functor.parameterTypes()[0])) {
            return Collections.emptyMap();
        }
        Map<GenericsTypeName, GenericsType> receiverSpec = new HashMap<>();
        extractGenericsConnections(receiverSpec, wrapTypeIfNecessary(samParameterTypes[0]), functor.parameterTypes()[0]);
        receiverSpec.values().removeIf(value -> value.isWildcard() || value.isPlaceholder());
        if (functor.typeParameters() != null) { // a type parameter of the method takes its type from every parameter
            for (GenericsType tp : functor.typeParameters()) receiverSpec.remove(new GenericsTypeName(tp.getName()));
        }
        return receiverSpec;
    }

    /**
     * Finds the methods that a method pointer (or a dynamically dispatched method reference) can
     * call for values of the parameter types of the functional interface it implements. It selects
     * its method at run time from the argument values, so these are the best match for the
     * parameter types and any method with narrower parameter types, which a value of a subtype
     * selects. A method that takes the arguments only by converting them, such as {@code abs(long)}
     * for an {@code Integer}, is not selected while {@code abs(int)} exists.
     *
     * @return the selectable methods, or an empty list if none match
     */
    static List<MethodNode> findSelectableMethods(final MethodPointerExpression expression, final ClassNode receiverType,
            final List<MethodNode> candidates, final ClassNode[] arguments) {
        List<MethodNode> selectable = new ArrayList<>();
        if (expression.getExpression() instanceof ClassExpression) {
            List<MethodNode> staticMethods = new ArrayList<>();
            List<MethodNode> instanceMethods = new ArrayList<>();
            for (MethodNode candidate : candidates) {
                if (candidate instanceof ExtensionMethodNode emn ? emn.isStaticExtension() : candidate.isStatic()) {
                    staticMethods.add(candidate);
                } else {
                    instanceMethods.add(candidate);
                }
            }
            if (!staticMethods.isEmpty()) {
                collectSelectableMethods(receiverType, staticMethods, arguments, selectable);
            }
            if (!instanceMethods.isEmpty() && arguments.length > 0
                    && implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(arguments[0]), receiverType)) {
                ClassNode[] instanceArgs = Arrays.copyOfRange(arguments, 1, arguments.length);
                collectSelectableMethods(receiverType, instanceMethods, instanceArgs, selectable);
            }
        } else {
            collectSelectableMethods(receiverType, candidates, arguments, selectable);
        }
        return selectable;
    }

    private static void collectSelectableMethods(final ClassNode receiverType, final List<MethodNode> candidates,
            final ClassNode[] arguments, final List<MethodNode> target) {
        List<MethodNode> bestMatches = chooseBestMethod(receiverType, candidates, arguments);
        for (MethodNode candidate : candidates) {
            if (bestMatches.contains(candidate)
                    || (takesSubtypesOf(candidate.getParameters(), arguments)
                        && !isShadowedByBestMatch(candidate, bestMatches))) {
                target.add(candidate);
            }
        }
    }

    private static boolean isShadowedByBestMatch(final MethodNode candidate, final List<MethodNode> bestMatches) {
        ClassNode[] candidateParams = extractTypesFromParameters(candidate.getParameters());
        ClassNode candidateOwner = candidate.getDeclaringClass();
        for (MethodNode best : bestMatches) {
            if (takesSubtypesOf(best.getParameters(), candidateParams)
                    && implementsInterfaceOrIsSubclassOf(best.getDeclaringClass(), candidateOwner)) {
                return true;
            }
        }
        return false;
    }

    private static boolean takesSubtypesOf(final Parameter[] parameters, final ClassNode[] types) {
        if (parameters.length != types.length) return false;
        for (int i = 0, n = parameters.length; i < n; i += 1) {
            if (!implementsInterfaceOrIsSubclassOf(wrapTypeIfNecessary(parameters[i].getType()), wrapTypeIfNecessary(types[i]))) return false;
        }
        return true;
    }

    /**
     * Checks that every selectable return type of a method pointer or method reference fits
     * the SAM's declared return type, reporting a static type error when invalid.
     */
    static void checkMethodPointerReturnType(final StaticTypeCheckingVisitor visitor, final MethodPointerExpression expression,
            final ClassNode targetSAM, final List<ClassNode> returnTypes, final ClassNode returnType) {
        if (!isSAMType(targetSAM)) return;
        ClassNode samReturnType = GenericsUtils.parameterizeSAM(targetSAM).getV2();
        boolean invalidReturn;
        if (isPrimitiveType(samReturnType)) {
            invalidReturn = !isPrimitiveVoid(samReturnType)
                    && !returnType.isGenericsPlaceHolder()
                    && !visitor.checkReturnValue(samReturnType, returnType, expression, null);
        } else if (visitor.isRigidEnclosingTypeVariable(samReturnType)) {
            invalidReturn = returnTypes.stream().anyMatch(type ->
                    (!type.isGenericsPlaceHolder() || visitor.isRigidEnclosingTypeVariable(type))
                            && !isSubtypeOfRigidTypeVariable(wrapTypeIfNecessary(type), samReturnType));
        } else if (samReturnType.isGenericsPlaceHolder()) {
            List<ClassNode> bounds = GenericsType.concreteUpperBoundsOf(samReturnType);
            invalidReturn = returnTypes.stream().anyMatch(type ->
                    !type.isGenericsPlaceHolder()
                            && bounds.stream().anyMatch(bound -> !isCovariantReturn(bound, type)));
        } else {
            ClassNode expected = samReturnType.getPlainNodeReference();
            invalidReturn = returnTypes.stream().anyMatch(type ->
                    !type.isGenericsPlaceHolder() && !isCovariantReturn(expected, type));
        }
        if (invalidReturn) {
            visitor.addStaticTypeError(
                    "Invalid return type: " + prettyPrintType(returnType) + " is not convertible to " + prettyPrintType(samReturnType),
                    expression);
        }
    }

    /**
     * Whether {@code expression} is a direct argument to an enclosing generic call whose
     * SAM parameter types still depend on an open type parameter of that call (erased to
     * {@code Object} or left as a placeholder until target typing resolves it).
     */
    static boolean isOpenEnclosingCallSAM(final StaticTypeCheckingVisitor visitor, final MethodPointerExpression expression,
            final ClassNode[] samArguments) {
        Expression enclosing = visitor.typeCheckingContext.getEnclosingMethodCall();
        if (!(enclosing instanceof MethodCall call)) return false;
        MethodNode selectedMethod = enclosing.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (selectedMethod == null) return false;
        MethodNode method = selectedMethod instanceof ExtensionMethodNode emn ? emn.getExtensionMethodNode() : selectedMethod;
        GenericsType[] typeParameters = method.getGenericsTypes();
        if (typeParameters == null || typeParameters.length == 0) return false;
        if (enclosing instanceof MethodCallExpression mce && mce.isUsingGenerics()
                && mce.getGenericsTypes() != null && mce.getGenericsTypes().length == typeParameters.length) {
            return false;
        }
        List<Expression> argExprs = InvocationWriter.makeArgumentList(call.getArguments()).getExpressions();
        int argIndex = argExprs.indexOf(expression);
        Parameter[] params = selectedMethod.getParameters();
        if (argIndex < 0 || params.length == 0) return false;
        ClassNode paramType = params[Math.min(argIndex, params.length - 1)].getOriginType();
        if (!isSAMType(paramType) || !GenericsUtils.hasUnresolvedGenerics(paramType)) return false;
        ClassNode[] declaredSamParams = GenericsUtils.parameterizeSAM(paramType).getV1();
        for (int i = 0, n = Math.min(declaredSamParams.length, samArguments.length); i < n; i += 1) {
            ClassNode declaredParam = declaredSamParams[i];
            ClassNode samArg = samArguments[i];
            if (samArg == null) continue;
            for (GenericsType tp : typeParameters) {
                if (anyTypeVariable(declaredParam, tp.getName()::equals)
                        && (GenericsUtils.hasUnresolvedGenerics(samArg) || isObjectType(samArg))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * When overloaded method reference candidates were all eliminated by erased SAM parameter
     * types (such as {@code [Object, Object]} for an open generic call), retries candidate
     * filtering with the SAM parameter types determined by the enclosing call's target type.
     */
    static List<MethodNode> retryMethodReferenceCandidatesWithCallTarget(final StaticTypeCheckingVisitor visitor,
            final MethodReferenceExpression reference, final List<MethodNode> unfiltered) {
        Expression enclosing = visitor.typeCheckingContext.getEnclosingMethodCall();
        if (!(enclosing instanceof MethodCall call)) return EMPTY_METHODNODE_LIST;
        ClassNode callTargetType = enclosing.getNodeMetaData(CALL_TARGET_TYPE);
        MethodNode selectedMethod = enclosing.getNodeMetaData(DIRECT_METHOD_CALL_TARGET);
        if (callTargetType == null || selectedMethod == null) return EMPTY_METHODNODE_LIST;
        MethodNode method = selectedMethod instanceof ExtensionMethodNode emn ? emn.getExtensionMethodNode() : selectedMethod;
        GenericsType[] typeParameters = method.getGenericsTypes();
        if (typeParameters == null || typeParameters.length == 0) return EMPTY_METHODNODE_LIST;
        List<Expression> argExprs = InvocationWriter.makeArgumentList(call.getArguments()).getExpressions();
        int argIndex = argExprs.indexOf(reference);
        Parameter[] params = selectedMethod.getParameters();
        if (argIndex < 0 || params.length == 0) return EMPTY_METHODNODE_LIST;
        ClassNode paramType = params[Math.min(argIndex, params.length - 1)].getOriginType();
        if (!isSAMType(paramType) || !GenericsUtils.hasUnresolvedGenerics(paramType)) return EMPTY_METHODNODE_LIST;
        Map<GenericsTypeName, GenericsType> context = new HashMap<>();
        visitor.extractGenericsConnectionsFromCallTarget(call.getArguments(), method.getReturnType(), typeParameters, context);
        if (context.isEmpty()) return EMPTY_METHODNODE_LIST;
        ClassNode resolvedParam = applyGenericsContext(context, paramType);
        ClassNode[] samArgs = GenericsUtils.parameterizeSAM(resolvedParam).getV1();
        return visitor.filterMethodCandidates(unfiltered, reference.getExpression(), samArgs);
    }

    /**
     * Resolves a type parameter of the referenced method that the method returns, from the
     * parameter types of the functional interface.
     *
     * @return the type argument, or {@code returnType} if it cannot be resolved or violates a bound
     */
    static ClassNode resolveMethodReferenceReturnType(final MethodPointerExpression expression, final MethodNode candidate,
            final ClassNode returnType, final ClassNode[] arguments) {
        boolean referenceThroughClass = expression.getExpression() instanceof ClassExpression;
        MethodNode method = candidate;
        int offset = 0; // index of the functional interface parameter given to the method's first parameter
        if (candidate instanceof ExtensionMethodNode extension && !extension.isStaticExtension()) {
            method = extension.getExtensionMethodNode(); // the self parameter comes first
            if (!referenceThroughClass) offset = -1; // the receiver is the self parameter
        } else if (!candidate.isStatic() && referenceThroughClass) {
            offset = 1; // the first parameter is the receiver
        }
        Parameter[] parameters = method.getParameters();
        Map<GenericsTypeName, GenericsType> spec = new HashMap<>();
        for (int i = Math.max(0, -offset), n = parameters.length; i < n && i + offset < arguments.length; i += 1) {
            ClassNode parameterType = parameters[i].getType();
            ClassNode argumentType = wrapTypeIfNecessary(arguments[i + offset]);
            if (parameterType.isArray() && !argumentType.isArray() && i == n - 1) {
                parameterType = parameterType.getComponentType(); // variadic
            }
            extractGenericsConnections(spec, argumentType, parameterType);
        }
        if (method.getGenericsTypes() != null && !typeArgumentsKeepBounds(method.getGenericsTypes(), spec, false)) {
            return returnType;
        }
        ClassNode resolved = applyGenericsContext(spec, returnType);
        return resolved.isGenericsPlaceHolder() ? returnType : resolved;
    }

    /**
     * Purely validates a closure, lambda, or method-pointer argument against its target-typed
     * parameter and returns any open type parameters it resolves, an optional concrete
     * functional interface type for deferred retargeting, and any nested deferred resolutions.
     * Never mutates AST nodes or {@code connections} / {@code openTypeParameters}.
     */
    static FunctorTargetResult checkTargetTypedFunctorArgument(final StaticTypeCheckingVisitor visitor,
            final Expression argument, final ClassNode rawParameterType, final GenericsType[] typeParameters,
            final Map<GenericsTypeName, GenericsType> connections, final Set<String> openTypeParameters) {
        boolean parameterHasOpenTypeVar = mentionsAnyTypeVariable(rawParameterType, openTypeParameters);
        ClassNode parameterType = applyGenericsContext(connections, rawParameterType);
        ClassNode expected = null;
        boolean expectedHasOpenTypeVar = false;
        ClassNode[] samParameterTypes = null;
        List<FunctorSignature> fitting = null;
        ClassNode retargetedType = null;
        if (CLOSURE_TYPE.equals(parameterType)) {
            GenericsType[] rawGts = rawParameterType.getGenericsTypes();
            if (rawGts != null && rawGts.length == 1) {
                ClassNode rawExpected = rawGts[0].isPlaceholder() ? rawGts[0].getType() : getCombinedBoundType(rawGts[0]);
                expectedHasOpenTypeVar = mentionsAnyTypeVariable(rawExpected, openTypeParameters);
            }
            GenericsType[] gts = parameterType.getGenericsTypes();
            if (gts != null && gts.length == 1) {
                expected = gts[0].isPlaceholder() ? gts[0].getType() : getCombinedBoundType(gts[0]);
            }
        } else if (isSAMType(parameterType)) {
            expectedHasOpenTypeVar = isSAMType(rawParameterType)
                    ? mentionsAnyTypeVariable(GenericsUtils.parameterizeSAM(rawParameterType).getV2(), openTypeParameters)
                    : parameterHasOpenTypeVar;
            Tuple2<ClassNode[], ClassNode> sam = GenericsUtils.parameterizeSAM(parameterType);
            expected = sam.getV2();
            samParameterTypes = sam.getV1();
            if (argument instanceof ClosureExpression closure && !acceptsParameters(closure, samParameterTypes)) return null;
            if (argument instanceof MethodPointerExpression pointer) {
                fitting = fittingSignatures(visitor, pointer, samParameterTypes);
                if (fitting != null && fitting.isEmpty()) return null;
                if (pointer instanceof MethodReferenceExpression && parameterType.isInterface() && !parameterHasOpenTypeVar) {
                    retargetedType = parameterType;
                }
            }
        }
        if (expected == null || isPrimitiveVoid(expected)) {
            return FunctorTargetResult.of(Collections.emptyMap(), retargetedType, Collections.emptyList());
        }

        ClassNode inferred = argument instanceof MethodPointerExpression
                ? getMethodPointerReturnType(visitor, argument)
                : visitor.getInferredReturnType(argument);
        boolean declared = inferred == null && fitting != null && !fitting.isEmpty()
                && fitting.stream().allMatch(f -> f.returnType() != null);
        if (inferred == null && !declared) {
            return expectedHasOpenTypeVar ? FunctorTargetResult.of(Collections.emptyMap(), retargetedType, Collections.emptyList()) : null;
        }
        boolean dynamicMulti = !visitor.isStaticDispatchScope() && fitting != null && fitting.size() > 1;
        boolean useFitting = declared || dynamicMulti
                || (fitting != null && (fitting.size() == 1
                    || (fitting.size() > 1 && fitting.stream().anyMatch(f -> f.returnType() != null && GenericsUtils.hasUnresolvedGenerics(f.returnType())))));
        List<FunctorSignature> functors = useFitting ? fitting : Collections.singletonList(null);
        boolean singleFittingRef = argument instanceof MethodPointerExpression && fitting != null && fitting.size() == 1;
        Map<GenericsTypeName, GenericsType> resolvedOpen = expectedHasOpenTypeVar ? new HashMap<>() : Collections.emptyMap();
        List<TargetTypeResolver.Resolution> nestedResolutions = Collections.emptyList();
        for (FunctorSignature functor : functors) {
            ClassNode actual = resolveFunctorReturnType(functor, inferred, declared || singleFittingRef || dynamicMulti, samParameterTypes);
            if (expectedHasOpenTypeVar) {
                if (argument instanceof MethodPointerExpression && GenericsUtils.hasUnresolvedGenerics(actual)) continue;
                if (!bindOpenReturnType(actual, expected, typeParameters, connections, openTypeParameters, resolvedOpen)) {
                    return null;
                }
                continue;
            }
            if (functor != null && functor.typeParameters() != null && GenericsUtils.hasUnresolvedGenerics(actual)) {
                Map<GenericsTypeName, GenericsType> returned = TargetTypeResolver.typeArgumentsFromTarget(functor.typeParameters(), actual, expected);
                if (!typeArgumentsKeepBounds(functor.typeParameters(), returned, false)) return null;
                actual = applyGenericsContext(returned, actual);
            }
            if (argument instanceof MethodPointerExpression && GenericsUtils.hasUnresolvedGenerics(actual)) continue;
            actual = wrapTypeIfNecessary(actual);
            if (!StaticTypeCheckingSupport.typeCheckMethodArgumentWithGenerics(expected, actual, false)
                    || !isSubtypeWithoutConversion(actual, expected)
                    || hasIncompatibleGenerics(wrapTypeIfNecessary(expected), actual)) {
                Expression returnExpr = argument instanceof ClosureExpression closure && containsInferencePlaceholder(actual)
                        ? singleClosureReturnExpression(closure) : null;
                if (returnExpr == null) return null;
                TargetTypeResolver.Resolution nested = TargetTypeResolver.resolveTargetTyped(visitor, expected, actual, returnExpr);
                if (!nested.isAccepted()) return null;
                if (nested.hasDeferredCommits()) {
                    if (nestedResolutions.isEmpty()) nestedResolutions = new ArrayList<>(1);
                    nestedResolutions.add(nested);
                }
            }
        }
        if (!resolvedOpen.isEmpty() && argument instanceof MethodReferenceExpression) {
            retargetedType = resolveRetargetedFunctionalType(rawParameterType, connections, openTypeParameters, resolvedOpen, retargetedType);
        }
        return FunctorTargetResult.of(resolvedOpen, retargetedType, nestedResolutions);
    }

    private static boolean bindOpenReturnType(final ClassNode actual, final ClassNode expected,
            final GenericsType[] typeParameters, final Map<GenericsTypeName, GenericsType> connections,
            final Set<String> openTypeParameters, final Map<GenericsTypeName, GenericsType> resolvedOpen) {
        Map<GenericsTypeName, GenericsType> fromReturn = new HashMap<>();
        extractGenericsConnections(fromReturn, wrapTypeIfNecessary(actual), expected);
        fromReturn.keySet().removeIf(k -> !openTypeParameters.contains(k.getName()));
        if (fromReturn.isEmpty()) return true;
        Map<GenericsTypeName, GenericsType> candidateMap = new HashMap<>(connections);
        candidateMap.putAll(fromReturn);
        if (!typeArgumentsKeepBounds(typeParameters, candidateMap, false)) return false;
        for (Map.Entry<GenericsTypeName, GenericsType> e : fromReturn.entrySet()) {
            resolvedOpen.merge(e.getKey(), e.getValue(),
                    (a, b) -> lowestUpperBound(a.getType(), b.getType()).asGenericsType());
        }
        return true;
    }

    private static ClassNode resolveRetargetedFunctionalType(final ClassNode rawParameterType,
            final Map<GenericsTypeName, GenericsType> connections, final Set<String> openTypeParameters,
            final Map<GenericsTypeName, GenericsType> resolvedOpen, final ClassNode currentRetargeted) {
        Map<GenericsTypeName, GenericsType> merged = new HashMap<>(connections);
        merged.putAll(resolvedOpen);
        Set<String> remainingOpen = new HashSet<>(openTypeParameters);
        resolvedOpen.keySet().forEach(k -> remainingOpen.remove(k.getName()));
        ClassNode resolvedParam = applyGenericsContext(merged, rawParameterType);
        return resolvedParam.isInterface() && !mentionsAnyTypeVariable(rawParameterType, remainingOpen)
                ? resolvedParam
                : currentRetargeted;
    }

    private static ClassNode resolveFunctorReturnType(final FunctorSignature functor, final ClassNode inferred,
            final boolean useDeclaredReturn, final ClassNode[] samParameterTypes) {
        ClassNode actual = useDeclaredReturn && functor != null && functor.returnType() != null ? functor.returnType() : inferred;
        if (functor == null) return actual;
        Map<GenericsTypeName, GenericsType> spec = new HashMap<>();
        boolean rawReceiverArg = false;
        for (int j = 0; j < samParameterTypes.length; j += 1) {
            if (samParameterTypes[j] != null) {
                ClassNode functorParam = functor.parameterTypeFor(j, samParameterTypes);
                if (j == 0 && isRawType(samParameterTypes[j]) && !functorParam.isGenericsPlaceHolder()
                        && GenericsUtils.hasUnresolvedGenerics(functorParam)) {
                    rawReceiverArg = true;
                }
                extractGenericsConnections(spec, samParameterTypes[j], functorParam);
            }
        }
        if (functor.returnType() != null && GenericsUtils.hasUnresolvedGenerics(functor.returnType())) {
            ClassNode returned = applyGenericsContext(spec, functor.returnType());
            if (!GenericsUtils.hasUnresolvedGenerics(returned)) {
                actual = returned;
            } else if (rawReceiverArg) {
                actual = StaticTypeCheckingVisitor.erasureOf(returned);
            }
        }
        if (GenericsUtils.hasUnresolvedGenerics(actual)) actual = applyGenericsContext(spec, actual);
        return actual;
    }

    /**
     * Whether each explicitly typed parameter of a closure or lambda accepts the type that the
     * SAM passes to it. A parameter whose type the target does not determine is not checked.
     */
    private static boolean acceptsParameters(final ClosureExpression closure, final ClassNode[] samParameterTypes) {
        Parameter[] parameters = closure.getParameters();
        if (parameters == null || parameters.length != samParameterTypes.length) return true;
        for (int i = 0; i < parameters.length; i += 1) {
            ClassNode samParameterType = samParameterTypes[i];
            if (parameters[i].isDynamicTyped() || samParameterType == null || GenericsUtils.hasUnresolvedGenerics(samParameterType)) continue;
            if (!isAssignableTo(wrapTypeIfNecessary(samParameterType), wrapTypeIfNecessary(parameters[i].getOriginType()))) return false;
        }
        return true;
    }

    private static ClassNode getMethodPointerReturnType(final StaticTypeCheckingVisitor visitor, final Expression pointer) {
        ClassNode type = visitor.getType(pointer);
        if (!CLOSURE_TYPE.equals(type)) return null;
        GenericsType[] gts = type.getGenericsTypes();
        if (gts == null || gts.length != 1 || gts[0].isWildcard() || gts[0].isPlaceholder()) return null;
        return gts[0].getType();
    }

    private static Expression singleClosureReturnExpression(final ClosureExpression closure) {
        Statement code = closure.getCode();
        if (code instanceof BlockStatement block && block.getStatements().size() == 1) {
            code = block.getStatements().get(0);
        }
        if (code instanceof ReturnStatement rs) return rs.getExpression();
        if (code instanceof ExpressionStatement es) return es.getExpression();
        return null;
    }
}
