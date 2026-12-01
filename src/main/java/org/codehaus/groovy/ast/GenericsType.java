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
package org.codehaus.groovy.ast;

import org.codehaus.groovy.ast.tools.GenericsUtils;
import org.codehaus.groovy.ast.tools.WideningCategories;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;

import static org.codehaus.groovy.ast.ClassHelper.OBJECT_TYPE;
import static org.codehaus.groovy.ast.ClassHelper.isObjectType;
import static org.codehaus.groovy.transform.stc.StaticTypeCheckingSupport.implementsInterfaceOrIsSubclassOf;

/**
 * Represents generic type information for parameterized types in Groovy/Java, including type variables,
 * wildcard types, and type bounds. Supports placeholders for type parameters, wildcards with upper/lower bounds,
 * and tracks resolution state for multi-phase compilation. Provides compatibility checking for generic type constraints.
 *
 * @see ClassNode
 * @see GenericsTypeName
 */
public class GenericsType extends ASTNode {
    /**
     * Zero-length array shared by nodes that have no type arguments.
     */
    public static final GenericsType[] EMPTY_ARRAY = new GenericsType[0];
    private static final ClassNode[] OBJECT_UPPER_BOUNDS = {OBJECT_TYPE};

    private String name;
    private ClassNode type;
    private final ClassNode lowerBound;
    private final ClassNode[] upperBounds;
    private boolean placeholder, resolved, wildcard;
    /**
     * The generic declaration that introduced this type variable
     * ({@link ClassNode} or {@link MethodNode}), or {@code null} when
     * unknown (capture, inference, or a use that has not yet been bound).
     * Analogous to {@code java.lang.reflect.TypeVariable#getGenericDeclaration()}.
     * Not used as a {@link GenericsTypeName} map key: those maps are
     * in-scope name lookup and stay name-only (JLS 6.4.1).
     */
    private AnnotatedNode genericDeclaration;

    /**
     * Creates a generics type with optional upper and lower bounds.
     * The type is marked as a placeholder if the provided type is a generics placeholder.
     *
     * @param type the {@link ClassNode} representing the main generic type (never null)
     * @param upperBounds optional array of upper bound {@link ClassNode}s (e.g., for "? extends Bound" or "T extends Bound")
     * @param lowerBound optional lower bound {@link ClassNode} (e.g., for "? super Bound")
     */
    public GenericsType(final ClassNode type, final ClassNode[] upperBounds, final ClassNode lowerBound) {
        setType(type);
        this.lowerBound = lowerBound;
        this.upperBounds = upperBounds;
        this.placeholder = type.isGenericsPlaceHolder();
        setName(placeholder ? type.getUnresolvedName() : type.getName());
    }

    /**
     * Creates a simple generics type with no bounds for a concrete type.
     *
     * @param basicType the {@link ClassNode} representing the concrete type (never null)
     */
    public GenericsType(final ClassNode basicType) {
        this(basicType, null, null);
    }

    /**
     * Returns the underlying {@link ClassNode} for this generic type.
     *
     * @return the type
     */
    public ClassNode getType() {
        return type;
    }

    /**
     * Sets the underlying {@link ClassNode} for this generic type.
     *
     * @param type the {@link ClassNode} to set (never null)
     * @throws NullPointerException if type is null
     */
    public void setType(final ClassNode type) {
        this.type = Objects.requireNonNull(type); // TODO: ensure type is not primitive
    }

    @Override
    public String toString() {
        return toString(this, new HashSet<>());
    }

    private static String toString(final GenericsType gt, final Set<String> visited) {
        String name = gt.getName();
        ClassNode type = gt.getType();
        boolean wildcard = gt.isWildcard();
        boolean placeholder = gt.isPlaceholder();
        ClassNode lowerBound = gt.getLowerBound();
        ClassNode[] upperBounds = gt.getUpperBounds();

        if (placeholder) visited.add(name);

        StringBuilder ret = new StringBuilder(wildcard || placeholder ? name : genericsBounds(type, visited));
        if (lowerBound != null) {
            ret.append(" super ").append(genericsBounds(lowerBound, visited));
        } else if (upperBounds != null
                // T extends Object should just be printed as T
                && !(placeholder && upperBounds.length == 1 && !upperBounds[0].isGenericsPlaceHolder() && upperBounds[0].getName().equals(ClassHelper.OBJECT))) {
            ret.append(" extends ");
            for (int i = 0, n = upperBounds.length; i < n; i += 1) {
                if (i != 0) ret.append(" & ");
                ret.append(genericsBounds(upperBounds[i], visited));
            }
        }
        return ret.toString();
    }

    private static String genericsBounds(final ClassNode theType, final Set<String> visited) {
        if (theType instanceof WideningCategories.LowestUpperBoundClassNode) {
            var ret = new StringJoiner(" & ");
            for (ClassNode type : theType.asGenericsType().getUpperBounds()) {
                ret.add(genericsBounds(type, visited));
            }
            return ret.toString();
        }

        StringBuilder ret = appendName(theType, new StringBuilder());
        GenericsType[] genericsTypes = theType.getGenericsTypes();
        if (genericsTypes != null && genericsTypes.length > 0
                && !theType.isGenericsPlaceHolder()) { // GROOVY-10583
            ret.append('<');
            for (int i = 0, n = genericsTypes.length; i < n; i += 1) {
                if (i != 0) ret.append(", ");
                GenericsType type = genericsTypes[i];
                if (type.isPlaceholder() && visited.contains(type.getName())) {
                    ret.append(type.getName());
                } else {
                    ret.append(toString(type, visited));
                }
            }
            ret.append('>');
        }
        return ret.toString();
    }

    private static StringBuilder appendName(final ClassNode theType, final StringBuilder sb) {
        if (theType.isArray()) {
            appendName(theType.getComponentType(), sb).append("[]");
        } else if (theType.isGenericsPlaceHolder()) {
            sb.append(theType.getUnresolvedName());
        } else if (theType.getOuterClass() != null) {
            String parentClassNodeName = theType.getOuterClass().getName();
            if (Modifier.isStatic(theType.getModifiers()) || theType.isInterface()) {
                sb.append(parentClassNodeName);
            } else {
                ClassNode outerClass = theType.getOuterClassType();
                if (outerClass != null || !theType.isRedirectNode()) {
                    if (outerClass == null) outerClass = theType.getOuterClass();
                    sb.append(genericsBounds(outerClass, new HashSet<>()));
                } else { // a use of the type with no enclosing type is the raw type
                    sb.append(parentClassNodeName);
                }
            }
            sb.append('.');
            sb.append(theType.getName(), parentClassNodeName.length() + 1, theType.getName().length());
        } else {
            sb.append(theType.getName());
        }
        return sb;
    }

    /**
     * Returns the name of this generic type. For wildcard types, returns "?"; otherwise returns the type name.
     *
     * @return the type name
     */
    public String getName() {
        return (isWildcard() ? "?" : name);
    }

    /**
     * Sets the name of this generic type.
     *
     * @param name the type name (never null)
     * @throws NullPointerException if name is null
     */
    public void setName(final String name) {
        this.name = Objects.requireNonNull(name);
    }

    /**
     * Returns true if this generic type has been resolved during compilation phases.
     *
     * @return true if resolved
     */
    public boolean isResolved() {
        return resolved;
    }

    /**
     * Marks this generic type as resolved. Setting to true also implicitly sets resolved=true.
     *
     * @param resolved true to mark as resolved
     */
    public void setResolved(final boolean resolved) {
        this.resolved = resolved;
    }

    /**
     * Returns true if this generic type represents a type variable placeholder (e.g., T in &lt;T&gt;).
     *
     * @return true if this is a placeholder type variable
     */
    public boolean isPlaceholder() {
        return placeholder;
    }

    /**
     * Returns the generic declaration that introduced this type variable, or
     * {@code null} if this is not a type-variable placeholder or the
     * declaration is unknown.
     *
     * @return the declaring {@link ClassNode} or {@link MethodNode}, or {@code null}
     * @since 6.0.0
     */
    public AnnotatedNode getGenericDeclaration() {
        return genericDeclaration;
    }

    /**
     * Records the generic declaration that introduced this type variable.
     * Callers must pass the class, method or constructor that owns the
     * type-parameter section, not a use-site {@link ClassNode}.
     *
     * @param genericDeclaration the declaring {@link ClassNode} or {@link MethodNode}
     * @since 6.0.0
     */
    public void setGenericDeclaration(final AnnotatedNode genericDeclaration) {
        this.genericDeclaration = genericDeclaration;
    }

    /**
     * Stamps every placeholder in {@code types} with {@code declaration}.
     *
     * @since 6.0.0
     */
    public static void setGenericDeclaration(final GenericsType[] types, final AnnotatedNode declaration) {
        if (types == null || declaration == null) return;
        for (GenericsType type : types) {
            if (type != null && type.isPlaceholder()) {
                type.setGenericDeclaration(declaration);
            }
        }
    }

    /**
     * The generic declaration recorded on a placeholder {@link ClassNode}, or
     * {@code null} if {@code type} is not a type variable or has no stamp.
     *
     * @since 6.0.0
     */
    public static AnnotatedNode genericDeclarationOf(final ClassNode type) {
        if (type == null || !type.isGenericsPlaceHolder()) return null;
        GenericsType[] genericsTypes = type.getGenericsTypes();
        if (genericsTypes != null && genericsTypes.length > 0 && genericsTypes[0] != null) {
            return genericsTypes[0].getGenericDeclaration();
        }
        return null;
    }

    /**
     * True when both nodes are type-variable placeholders with the same
     * spelling but known, different generic declarations (class {@code T}
     * vs method {@code T}). Different names are left to the existing bound
     * and redirect checks. Unstamped placeholders keep name-only behaviour.
     *
     * @since 6.0.0
     */
    public static boolean areDistinctTypeVariables(final ClassNode left, final ClassNode right) {
        if (left == null || right == null || !left.isGenericsPlaceHolder() || !right.isGenericsPlaceHolder()) {
            return false;
        }
        if (!left.getUnresolvedName().equals(right.getUnresolvedName())) {
            return false;
        }
        AnnotatedNode leftDeclaration = genericDeclarationOf(left);
        AnnotatedNode rightDeclaration = genericDeclarationOf(right);
        return leftDeclaration != null && rightDeclaration != null && leftDeclaration != rightDeclaration;
    }

    /**
     * Returns {@code true} when both nodes are type-variable placeholders with the same
     * spelling and compatible generic declarations.
     *
     * @param left  first type node
     * @param right second type node
     * @return {@code true} if both nodes represent the same type variable
     * @since 7.0.0
     */
    public static boolean isSameTypeVariable(final ClassNode left, final ClassNode right) {
        return left != null && right != null
                && left.isGenericsPlaceHolder() && right.isGenericsPlaceHolder()
                && Objects.equals(left.getUnresolvedName(), right.getUnresolvedName())
                && !areDistinctTypeVariables(left, right);
    }

    /**
     * Returns the direct declared upper bounds of a type-variable placeholder,
     * preserving intersection bounds by consulting the generic declaration when the
     * use-site node only carries an erased redirect. Returns {@code null} when
     * {@code placeholder} is {@code null} or is not a generics placeholder.
     *
     * @param placeholder a type-variable {@link ClassNode}
     * @return non-empty array of direct upper bounds (defaulting to {@code Object}),
     *         or {@code null} if {@code placeholder} is not a placeholder
     * @since 7.0.0
     */
    public static ClassNode[] upperBoundsOf(final ClassNode placeholder) {
        if (placeholder == null || !placeholder.isGenericsPlaceHolder()) return null;
        GenericsType[] gts = placeholder.getGenericsTypes();
        GenericsType gt = (gts != null && gts.length > 0) ? gts[0] : null;
        return declaredUpperBounds(gt, placeholder);
    }

    /**
     * Returns the direct declared upper bounds of a placeholder {@link GenericsType},
     * or {@code null} when {@code placeholder} is {@code null} or not a placeholder.
     *
     * @param placeholder a type-variable {@link GenericsType}
     * @return non-empty array of direct upper bounds (defaulting to {@code Object}),
     *         or {@code null} if {@code placeholder} is not a placeholder
     * @since 7.0.0
     */
    public static ClassNode[] upperBoundsOf(final GenericsType placeholder) {
        if (placeholder == null || !placeholder.isPlaceholder()) return null;
        return declaredUpperBounds(placeholder, placeholder.getType());
    }

    private static ClassNode[] declaredUpperBounds(final GenericsType gt, final ClassNode type) {
        if (gt != null) {
            ClassNode[] explicit = gt.getUpperBounds();
            boolean hasExplicit = explicit != null && explicit.length > 0;
            if (!hasExplicit) {
                ClassNode[] fromDecl = upperBoundsFromDeclaration(gt, type);
                if (fromDecl != null) return fromDecl;
            } else if (explicit.length == 1 && type != null) {
                // ClassNode.asGenericsType() synthesizes a single-element [this.redirect] bound for
                // bare use-site placeholders; prefer the declaring type parameter's full bounds.
                boolean erasedRedirect = explicit[0] == type.redirect()
                        || (!explicit[0].isGenericsPlaceHolder() && explicit[0].getGenericsTypes() == null
                            && explicit[0].equals(type.redirect()));
                if (erasedRedirect || explicit[0].isGenericsPlaceHolder()) {
                    ClassNode[] fromDecl = upperBoundsFromDeclaration(gt, type);
                    if (fromDecl != null && (erasedRedirect
                            || (fromDecl.length > 1 && isSameTypeVariable(explicit[0], fromDecl[0])))) {
                        return fromDecl;
                    }
                }
                return explicit;
            } else {
                return explicit;
            }
        }
        if (type != null && type.isGenericsPlaceHolder()) {
            // ClassNode.asGenericsType() inspects the one-hop redirect field rather than the
            // transitive redirect(), preserving chains such as V -> U -> T -> Object.
            ClassNode[] fromNode = type.asGenericsType().getUpperBounds();
            if (fromNode != null && fromNode.length > 0) {
                return (fromNode.length == 1 && fromNode[0] == type) ? OBJECT_UPPER_BOUNDS : fromNode;
            }
        }
        return OBJECT_UPPER_BOUNDS;
    }

    private static ClassNode[] upperBoundsFromDeclaration(final GenericsType gt, final ClassNode type) {
        GenericsType[] declaredParams = null;
        AnnotatedNode decl = gt.getGenericDeclaration();
        if (decl == null) decl = genericDeclarationOf(type);
        if (decl instanceof ClassNode cn) {
            declaredParams = cn.getGenericsTypes();
        } else if (decl instanceof MethodNode mn) {
            declaredParams = mn.getGenericsTypes();
        }
        if (declaredParams == null) return null;
        String varName = type != null && type.isGenericsPlaceHolder() ? type.getUnresolvedName() : gt.getName();
        if (varName == null) return null;
        for (GenericsType tp : declaredParams) {
            if (varName.equals(tp.getName()) && tp.getUpperBounds() != null && tp.getUpperBounds().length > 0) {
                return tp.getUpperBounds();
            }
        }
        return null;
    }

    /**
     * Resolves all transitive non-placeholder upper bounds of a type variable,
     * preserving every component of intersection bounds (e.g. {@code T extends Number & Serializable})
     * and guarding against cyclic type-variable bounds.
     *
     * @param placeholder a type-variable {@link ClassNode} (or concrete type)
     * @return non-empty list of concrete upper bounds (or empty list if {@code placeholder} is {@code null})
     * @since 7.0.0
     */
    public static List<ClassNode> concreteUpperBoundsOf(final ClassNode placeholder) {
        if (placeholder == null) return Collections.emptyList();
        if (!placeholder.isGenericsPlaceHolder()) return Collections.singletonList(placeholder);
        return collectConcreteUpperBounds(placeholder.getUnresolvedName(), upperBoundsOf(placeholder));
    }

    /**
     * Resolves all transitive non-placeholder upper bounds of a placeholder {@link GenericsType}.
     *
     * @param placeholder a type-variable {@link GenericsType}
     * @return non-empty list of concrete upper bounds (or empty list if {@code placeholder} is {@code null})
     * @since 7.0.0
     */
    public static List<ClassNode> concreteUpperBoundsOf(final GenericsType placeholder) {
        if (placeholder == null) return Collections.emptyList();
        if (!placeholder.isPlaceholder()) return concreteUpperBoundsOf(placeholder.getType());
        return collectConcreteUpperBounds(placeholder.getName(), upperBoundsOf(placeholder));
    }

    private static List<ClassNode> collectConcreteUpperBounds(final String startName, final ClassNode[] initialBounds) {
        List<ClassNode> concrete = new ArrayList<>(2);
        Set<String> visited = new HashSet<>(2);
        if (startName != null) visited.add(startName);
        Deque<ClassNode> work = new ArrayDeque<>(2);
        if (initialBounds != null) {
            for (ClassNode b : initialBounds) {
                if (b != null) work.add(b);
            }
        }
        while (!work.isEmpty()) {
            ClassNode current = work.poll();
            if (current.isGenericsPlaceHolder()) {
                String currentName = current.getUnresolvedName();
                if (currentName != null && !visited.add(currentName)) continue;
                ClassNode[] next = upperBoundsOf(current);
                if (next != null) {
                    for (ClassNode b : next) {
                        if (b != null && b != current) work.add(b);
                    }
                }
            } else {
                concrete.add(current);
            }
        }
        return concrete.isEmpty() ? Collections.singletonList(OBJECT_TYPE) : concrete;
    }

    /**
     * JLS 4.10.2: returns {@code true} when type-variable placeholder {@code source}
     * denotes the same type variable as {@code target} or reaches {@code target} through
     * its declared upper-bound chain.
     *
     * @param source candidate subtype placeholder
     * @param target candidate supertype placeholder
     * @return {@code true} if {@code source <: target} via identity or upper-bound chains
     * @since 7.0.0
     */
    public static boolean reachesTypeVariable(final ClassNode source, final ClassNode target) {
        if (source == null || target == null
                || !source.isGenericsPlaceHolder() || !target.isGenericsPlaceHolder()) {
            return false;
        }
        return reachesTypeVariable(source, upperBoundsOf(source), target, null);
    }

    private static boolean reachesTypeVariable(final ClassNode source, final ClassNode[] bounds,
            final ClassNode target, Set<String> visited) {
        if (isSameTypeVariable(source, target)) return true;
        if (bounds == null || bounds.length == 0) return false;
        String sourceName = source.getUnresolvedName();
        if (visited == null) {
            visited = new HashSet<>(2);
        }
        if (sourceName == null || !visited.add(sourceName)) return false;
        for (ClassNode bound : bounds) {
            if (bound != null && bound.isGenericsPlaceHolder()
                    && reachesTypeVariable(bound, upperBoundsOf(bound), target, visited)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Marks this generic type as a placeholder type variable. Setting to true also sets resolved=true
     * and clears the wildcard flag, since placeholders and wildcards are mutually exclusive.
     *
     * @param placeholder true to mark as a placeholder
     */
    public void setPlaceholder(final boolean placeholder) {
        this.placeholder = placeholder;
        this.resolved = resolved || placeholder;
        this.wildcard = wildcard && !placeholder;
        if (placeholder) {
            assert lowerBound  == null                                                             : "type param cannot have lower bound";
            assert upperBounds == null || Arrays.stream(upperBounds).noneMatch(ClassNode::isArray) : "type param cannot have array bound";
        }
        getType().setGenericsPlaceHolder(placeholder);
    }

    /**
     * Returns true if this generic type represents a wildcard (e.g., ? or ? extends/super Bound).
     *
     * @return true if this is a wildcard type
     */
    public boolean isWildcard() {
        return wildcard;
    }

    /**
     * Marks this generic type as a wildcard. Clears the placeholder flag if set, since
     * wildcards and placeholders are mutually exclusive.
     *
     * @param wildcard true to mark as a wildcard
     */
    public void setWildcard(final boolean wildcard) {
        this.wildcard = wildcard;
        this.placeholder = placeholder && !wildcard;
    }

    /**
     * Returns the lower bound for this wildcard type (e.g., Bound in "? super Bound"), or null
     * if this is not a lower-bounded wildcard.
     *
     * @return the lower bound {@link ClassNode}, or null
     */
    public ClassNode getLowerBound() {
        return lowerBound;
    }

    /**
     * Returns the upper bounds for this wildcard or placeholder type
     * (e.g., {@code Bound} in {@code ? extends Bound} or
     * {@code Bound1 & Bound2} in {@code T extends Bound1 & Bound2}),
     * or null if this type has no upper bounds.
     *
     * @return array of upper bound {@link ClassNode}s, or null
     */
    public ClassNode[] getUpperBounds() {
        return upperBounds;
    }

    /**
     * Determines if the provided type is compatible with this generic type specification.
     * The check is complete and recursive, including nested generic parameters.
     * Accounts for wildcards, placeholders, bounds, and generic type covariance rules.
     *
     * @param classNode the {@link ClassNode} to check for compatibility
     * @return true if classNode satisfies this generic type specification
     */
    public boolean isCompatibleWith(final ClassNode classNode) {
        GenericsType[] genericsTypes = classNode.getGenericsTypes();
        if (genericsTypes != null && genericsTypes.length == 0) {
            return true; // diamond always matches
        }
        if (classNode.isGenericsPlaceHolder()) {
            if (genericsTypes == null) {
                return true;
            }
            String name = genericsTypes[0].getName();
            if (!isWildcard()) {
                return name.equals(getName());
            }
            if (getLowerBound() != null) {
                // check for "? super T" vs "T"
                ClassNode lowerBound = getLowerBound();
                if (name.equals(lowerBound.getUnresolvedName())) {
                    return true;
                }
            } else if (getUpperBounds() != null) {
                // check for "? extends T & I" vs "T" or "I"
                for (ClassNode upperBound : getUpperBounds()) {
                    if (name.equals(upperBound.getUnresolvedName())) {
                        return true;
                    }
                }
            }
            // check for "? extends/super X" vs "T extends/super X"
            return checkGenerics(classNode);
        }
        if (isWildcard() || isPlaceholder()) {
            ClassNode lowerBound = getLowerBound();
            if (lowerBound != null) {
                // test bound and type in reverse for lower bound vs upper bound
                if (!implementsInterfaceOrIsSubclassOf(lowerBound, classNode)) {
                    return false;
                }
                return checkGenerics(classNode);
            }
            ClassNode[] upperBounds = getUpperBounds();
            if (upperBounds != null) {
                // check that provided type extends or implements all upper bounds
                for (ClassNode upperBound : upperBounds) {
                    if (!implementsInterfaceOrIsSubclassOf(classNode, upperBound)) {
                        return false;
                    }
                }
                // if the provided type is a subclass of the upper bound(s) then
                // check that the generic types supplied are compatible with this
                // for example, this spec could be "Type<X>" but type is "Type<Y>"
                return checkGenerics(classNode);
            }
            // if there are no bounds, the generic type is basically Object and everything is compatible
            return true;
        }
        // not placeholder or wildcard; no covariance allowed for type or bound(s)
        return classNode.equals(getType()) && compareGenericsWithBound(classNode, getType());
    }

    /**
     * Compares the bounds of this generics specification against the given type
     * for compatibility.  Ex: String would satisfy &lt;? extends CharSequence>.
     */
    private boolean checkGenerics(final ClassNode classNode) {
        ClassNode lowerBound = getLowerBound();
        if (lowerBound != null) {
            return compareGenericsWithBound(lowerBound, classNode, null, null);
        }
        ClassNode[] upperBounds = getUpperBounds();
        if (upperBounds != null) {
            GenericsType selfTypeParam = isPlaceholder() ? this : null;
            for (ClassNode upperBound : upperBounds) {
                if (!compareGenericsWithBound(classNode, upperBound, selfTypeParam, classNode)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * JLS 4.10: {@code specific} is a subtype of {@code general}. When both are
     * parameterizations of the same generic type, type arguments must be contained
     * (JLS 4.5.1). A non-generic {@code general} does not skip the subtype test.
     */
    private static boolean containedByBound(final ClassNode specific, final ClassNode general) {
        return containedByBound(specific, general, null, null);
    }

    private static boolean containedByBound(final ClassNode specific, final ClassNode general,
            final GenericsType selfTypeParam, final ClassNode selfArg) {
        if (specific == null || general == null) return false;
        if (specific.equals(general)) {
            return compareGenericsWithBound(specific, general, selfTypeParam, selfArg);
        }
        if (!implementsInterfaceOrIsSubclassOf(specific, general)) return false;
        if (general.getGenericsTypes() == null) {
            ClassNode redirect = general.redirect();
            if (redirect == null || redirect == general || redirect.getGenericsTypes() == null) {
                return true;
            }
        }
        return compareGenericsWithBound(specific, general, selfTypeParam, selfArg);
    }

    private static boolean isSelfTypeParameter(final GenericsType gt, final GenericsType selfTypeParam) {
        if (selfTypeParam == null || !gt.getName().equals(selfTypeParam.getName())) return false;
        AnnotatedNode gtDecl = genericDeclarationOf(gt.getType());
        AnnotatedNode selfDecl = selfTypeParam.getGenericDeclaration();
        if (selfDecl == null) selfDecl = genericDeclarationOf(selfTypeParam.getType());
        return gtDecl == null || selfDecl == null || gtDecl == selfDecl;
    }

    /**
     * JLS 4.10.2: whether type-variable placeholder {@code typeVar} is a subtype of {@code target}.
     * Used for wildcard containment involving type variables (e.g. {@code ? super A <= ? super T}
     * iff {@code T <: A}).
     */
    private static boolean placeholderSubtypeOf(final GenericsType typeVar, final ClassNode target) {
        if (typeVar == null || target == null) return false;
        ClassNode placeholder = typeVar.getType();
        if (placeholder == null) return false;
        if (isInferencePlaceholderName(placeholder.getUnresolvedName())) {
            return inferencePlaceholderCouldBeSubtypeOf(typeVar, target);
        }
        if (target.isGenericsPlaceHolder()) {
            if (isInferencePlaceholderName(target.getUnresolvedName())) {
                // T <: #E requires T <: U for every upper bound U of #E
                for (ClassNode ub : concreteUpperBoundsOf(target)) {
                    if (!placeholderSubtypeOf(typeVar, ub)) return false;
                }
                return true;
            }
            return reachesTypeVariable(placeholder, upperBoundsOf(typeVar), target, null);
        }
        if (isObjectType(target)) return true;
        for (ClassNode bound : concreteUpperBoundsOf(typeVar)) {
            if (containedByBound(bound, target)) return true;
        }
        return false;
    }

    private static boolean inferencePlaceholderCouldBeSubtypeOf(final GenericsType inferenceVar, final ClassNode target) {
        if (target.isGenericsPlaceHolder()) {
            if (isInferencePlaceholderName(target.getUnresolvedName())) return true;
            // #T <: R is satisfiable only when R satisfies every upper bound of #T
            GenericsType targetGt = target.asGenericsType();
            for (ClassNode ub : concreteUpperBoundsOf(inferenceVar)) {
                if (!placeholderSubtypeOf(targetGt, ub)) return false;
            }
            return true;
        }
        if (isObjectType(target)) return true;
        List<ClassNode> upperBounds = concreteUpperBoundsOf(inferenceVar);
        for (ClassNode ub : upperBounds) {
            if (containedByBound(ub, target)) return true;
        }
        // Otherwise #T must be instantiated with a subtype of both target and every upper bound ub
        for (ClassNode ub : upperBounds) {
            if (isObjectType(ub) || containedByBound(target, ub)) continue;
            if (!typesMayShareCommonSubtype(ub, target)) return false;
        }
        return true;
    }

    private static boolean typesMayShareCommonSubtype(final ClassNode a, final ClassNode b) {
        if (a.isInterface()) return b.isInterface() || !Modifier.isFinal(b.getModifiers());
        if (b.isInterface()) return !Modifier.isFinal(a.getModifiers());
        return implementsInterfaceOrIsSubclassOf(a, b) || implementsInterfaceOrIsSubclassOf(b, a);
    }

    private static boolean isInferencePlaceholderName(final String name) {
        return name != null && name.startsWith("#");
    }

    /**
     * Subtype test that includes type arguments unless {@code specific} is a raw type
     * or {@code general} is not parameterized. A non-generic subtype of a parameterized
     * type (such as {@code class IntList extends ArrayList<Integer>}) is checked against
     * {@code general}'s type arguments rather than erased to a raw subtype test.
     */
    private static boolean genericSubtype(final ClassNode specific, final ClassNode general) {
        if (specific != null && general != null && general.getGenericsTypes() != null
                && !(specific.getGenericsTypes() == null && specific.redirect().getGenericsTypes() != null)) {
            return containedByBound(specific, general);
        }
        return implementsInterfaceOrIsSubclassOf(specific, general);
    }

    /**
     * Given a parameterized type (List&lt;String&gt; for example), checks that its
     * generic types are compatible with those from a bound.
     * @param classNode the classnode from which we will compare generics types
     * @param bound the bound to which the types will be compared
     * @return true if generics are compatible
     */
    private static boolean compareGenericsWithBound(final ClassNode classNode, final ClassNode bound) {
        return compareGenericsWithBound(classNode, bound, null, null);
    }

    private static boolean compareGenericsWithBound(final ClassNode classNode, final ClassNode bound,
            final GenericsType selfTypeParam, final ClassNode selfArg) {
        if (classNode == null) return false;
        if (bound.getGenericsTypes() == null
                || classNode.isGenericsPlaceHolder() // GROOVY-10556: "T" vs "C<T extends C<?>>" bound
                || (classNode.getGenericsTypes() == null && classNode.redirect().getGenericsTypes() != null))
            // if the bound is not using generics or the class node is a raw type, there's nothing to compare
            return true;

        if (!classNode.equals(bound)) {
             // the class nodes are on different types
            // in this situation, we must choose the correct execution path : either the bound
            // is an interface and we must find the implementing interface from the classnode
            // to compare their parameterized generics, or the bound is a regular class and we
            // must compare the bound with a superclass
            if (bound.isInterface()) {
                // iterate over all interfaces to check if any corresponds to the bound we are
                // comparing to
                for (ClassNode face : classNode.getAllInterfaces()) {
                    if (face.equals(bound)) {
                        // when we obtain an interface, the types represented by the interface
                        // class node are not parameterized. This means that we must create a
                        // new class node with the parameterized types that the current class node
                        // has defined.
                        if (face.getGenericsTypes() != null) {
                            face = GenericsUtils.parameterizeType(classNode, face);
                        }
                        return compareGenericsWithBound(face, bound, selfTypeParam, selfArg);
                    }
                }
            }
            if (bound instanceof WideningCategories.LowestUpperBoundClassNode) {
                // another special case here, where the bound is a "virtual" type
                // we must then check the superclass and the interfaces
                if (compareGenericsWithBound(classNode, bound.getSuperClass(), selfTypeParam, selfArg)
                        && Arrays.stream(bound.getInterfaces()).allMatch(face -> compareGenericsWithBound(classNode, face, selfTypeParam, selfArg))) {
                    return true;
                }
            }
            if (isObjectType(classNode)) {
                return false;
            }
            ClassNode superClass = classNode.getUnresolvedSuperClass();
            if (superClass == null) {
                superClass = ClassHelper.OBJECT_TYPE;
            } else if (superClass.getGenericsTypes() != null) {
                superClass = GenericsUtils.parameterizeType(classNode, superClass);
            }
            return compareGenericsWithBound(superClass, bound, selfTypeParam, selfArg);
        }

        GenericsType[] cnTypes = classNode.getGenericsTypes();
        if (cnTypes == null) {
            cnTypes = classNode.redirect().getGenericsTypes();
        }
        if (cnTypes == null) {
            // may happen if generic type is Foo<T extends Foo> and ClassNode is Foo -> Foo
            return true;
        }

        GenericsType[] redirectBoundGenericTypes = bound.redirect().getGenericsTypes();
        Map<GenericsTypeName, GenericsType> boundPlaceHolders = GenericsUtils.extractPlaceholders(bound);
        Map<GenericsTypeName, GenericsType> classNodePlaceholders = GenericsUtils.extractPlaceholders(classNode);
        boolean match = true;
        for (int i = 0; redirectBoundGenericTypes != null && i < redirectBoundGenericTypes.length && match; i += 1) {
            GenericsType redirectBoundType = redirectBoundGenericTypes[i];
            GenericsType classNodeType = cnTypes[i];
            if (classNodeType.isPlaceholder()) {
                GenericsTypeName name = new GenericsTypeName(classNodeType.getName());
                if (redirectBoundType.isPlaceholder()) {
                    GenericsTypeName gtn = new GenericsTypeName(redirectBoundType.getName());
                    match = name.equals(gtn)
                            || name.equals(new GenericsTypeName("#" + redirectBoundType.getName()));
                    if (!match) {
                        GenericsType boundGenericsType = boundPlaceHolders.get(gtn);
                        if (boundGenericsType != null) {
                            if (boundGenericsType.isPlaceholder()) {
                                match = true;
                            } else if (boundGenericsType.isWildcard()) {
                                if (boundGenericsType.getUpperBounds() != null) { // ? supports single bound only
                                    match = placeholderSubtypeOf(classNodeType, boundGenericsType.getUpperBounds()[0]);
                                } else if (boundGenericsType.getLowerBound() != null) {
                                    match = classNodeType.isCompatibleWith(boundGenericsType.getLowerBound());
                                } else {
                                    match = true;
                                }
                            }
                        }
                    }
                } else {
                    match = classNodePlaceholders.getOrDefault(name, classNodeType).isCompatibleWith(redirectBoundType.getType());
                }
            } else {
                if (redirectBoundType.isPlaceholder()) {
                    if (classNodeType.isPlaceholder()) {
                        match = classNodeType.getName().equals(redirectBoundType.getName());
                    } else {
                        GenericsTypeName name = new GenericsTypeName(redirectBoundType.getName());
                        if (boundPlaceHolders.containsKey(name)) {
                            redirectBoundType = boundPlaceHolders.get(name);
                            if (redirectBoundType.isPlaceholder()) {
                                redirectBoundType = classNodePlaceholders.getOrDefault(name, redirectBoundType);

                            } else if (redirectBoundType.isWildcard()) {
                                if (redirectBoundType.getLowerBound() != null) {
                                    // ex: class Comparable<Integer> <=> bound Comparable<? super T>
                                    GenericsType gt = new GenericsType(redirectBoundType.getLowerBound());
                                    if (gt.isPlaceholder() && selfArg != null && isSelfTypeParameter(gt, selfTypeParam)) {
                                        // recursive generic typedef, like in <T extends Comparable<? super T>>
                                        gt = new GenericsType(selfArg);
                                    }
                                    // GROOVY-6095, GROOVY-9338
                                    // JLS 4.5.1: "? super A <= ? super S" iff S <: A.
                                    // "? extends ..." and unbounded "?" are not contained in "? super S".
                                    if (classNodeType.isWildcard()) {
                                        ClassNode sourceLower = classNodeType.getLowerBound();
                                        if (sourceLower == null) {
                                            // "? extends ..." and unbounded "?" are not contained in "? super S"
                                            match = false;
                                        } else if (gt.isPlaceholder()) {
                                            match = placeholderSubtypeOf(gt, sourceLower);
                                        } else if (!sourceLower.isGenericsPlaceHolder()) {
                                            // "? super A <= ? super S" iff S <: A
                                            match = containedByBound(gt.getType(), sourceLower, selfTypeParam, selfArg);
                                        } else if (isInferencePlaceholderName(sourceLower.getUnresolvedName())) {
                                            // S <: #E requires S <: U for every upper bound U of #E
                                            match = true;
                                            for (ClassNode ub : concreteUpperBoundsOf(sourceLower)) {
                                                if (!containedByBound(gt.getType(), ub, selfTypeParam, selfArg)) {
                                                    match = false;
                                                    break;
                                                }
                                            }
                                        } else {
                                            match = false;
                                        }
                                    } else if (gt.isPlaceholder()) {
                                        match = placeholderSubtypeOf(gt, classNodeType.getType());
                                    } else {
                                        // "T <= ? super S" iff S <: T. Raw types stay on the
                                        // historical subtype test so diamond inference is unchanged.
                                        match = genericSubtype(gt.getType(), classNodeType.getType());
                                    }
                                } else if (redirectBoundType.getUpperBounds() != null) {
                                    // ex: class Comparable<Integer> <=> bound Comparable<? extends T & I>
                                    for (ClassNode upperBound : redirectBoundType.getUpperBounds()) {
                                        GenericsType gt = new GenericsType(upperBound);
                                        if (gt.isPlaceholder() && selfArg != null && isSelfTypeParameter(gt, selfTypeParam)) {
                                            // recursive generic typedef, like in <T extends List<? extends T>>
                                            gt = new GenericsType(selfArg);
                                        }
                                        // GROOVY-6095, GROOVY-9338
                                        // JLS 4.5.1: "? extends Object" contains every type argument.
                                        // "? extends A <= ? extends B" iff A <: B.
                                        // "? super A <= ? extends B" only when B is Object.
                                        if (!gt.isPlaceholder() && !gt.isWildcard() && isObjectType(gt.getType())) {
                                            match = true;
                                        } else if (classNodeType.isWildcard()) {
                                            if (gt.isPlaceholder()) {
                                                if (classNodeType.getLowerBound() != null) {
                                                    // JLS 4.5.1: "? super A" is not contained in "? extends T"
                                                    match = false;
                                                } else if (classNodeType.getUpperBounds() != null) {
                                                    ClassNode sourceUpper = classNodeType.getUpperBounds()[0];
                                                    if (isInferencePlaceholderName(gt.getName())) {
                                                        if (sourceUpper.isGenericsPlaceHolder()) {
                                                            match = placeholderSubtypeOf(sourceUpper.asGenericsType(), gt.getType());
                                                        } else {
                                                            match = true;
                                                            for (ClassNode ub : concreteUpperBoundsOf(gt)) {
                                                                if (!containedByBound(sourceUpper, ub, selfTypeParam, selfArg)) {
                                                                    match = false;
                                                                    break;
                                                                }
                                                            }
                                                        }
                                                    } else if (sourceUpper.isGenericsPlaceHolder()) {
                                                        match = isInferencePlaceholderName(sourceUpper.getUnresolvedName())
                                                                ? inferencePlaceholderCouldBeSubtypeOf(sourceUpper.asGenericsType(), gt.getType())
                                                                : placeholderSubtypeOf(sourceUpper.asGenericsType(), gt.getType());
                                                    } else {
                                                        match = gt.checkGenerics(sourceUpper);
                                                    }
                                                } else { // GROOVY-10576: "?" vs "? extends Object" (citation required) or no match
                                                    match = false;
                                                }
                                            } else if (classNodeType.getLowerBound() != null) {
                                                match = false;
                                            } else if (classNodeType.getUpperBounds() != null
                                                    && !classNodeType.getUpperBounds()[0].isGenericsPlaceHolder()) {
                                                // "? extends A <= ? extends B" iff A <: B.
                                                match = containedByBound(classNodeType.getUpperBounds()[0], gt.getType(), selfTypeParam, selfArg);
                                            } else if (classNodeType.getUpperBounds() != null) {
                                                // A type variable or inference placeholder is witnessed through its own bounds;
                                                // checking satisfiability preserves un-substituted diamonds ("? extends T") while
                                                // rejecting incompatible bounds (e.g. "? extends #T" where "#T extends Number" vs String).
                                                match = inferencePlaceholderCouldBeSubtypeOf(classNodeType.getUpperBounds()[0].asGenericsType(), gt.getType());
                                            } else {
                                                // GROOVY-9338: unbounded "?" is "? extends Object".
                                                // It is contained in "? extends B" only when B is Object,
                                                // which is handled above. "? extends B" does not contain "?".
                                                match = false;
                                            }
                                        } else {
                                            // "T <= ? extends B" iff T <: B. Raw types stay on the
                                            // historical subtype test so diamond inference is unchanged.
                                            match = genericSubtype(classNodeType.getType(), gt.getType());
                                        }
                                        if (!match) break;
                                    }
                                }
                                continue; // GROOVY-10010
                            }
                        }
                        match = redirectBoundType.isCompatibleWith(classNodeType.getType());
                    }
                } else {
                    // TODO: the check for isWildcard should be replaced with a more complete check
                    match = redirectBoundType.isWildcard() || classNodeType.isCompatibleWith(redirectBoundType.getType());
                }
            }
        }
        return match;
    }

    /**
     * Represents the name of a {@link GenericsType} for use as a map key.
     * Equality and hashing are name-only: that is the JLS 6.4.1 in-scope
     * lookup rule and the JVMS 4.7.9.1 {@code TypeVariableSignature} spelling.
     *
     * <p>Type-variable <em>identity</em> (class {@code T} vs method {@code T})
     * lives on {@link GenericsType#getGenericDeclaration()}, not on this key.
     * Do not add a declaring class to {@code equals}/{@code hashCode}: mixed
     * null-owner keys are not an equivalence, and substitution maps that mean
     * "in this scope, name T means String" would stop matching uses.
     */
    public static class GenericsTypeName {
        private final String name;

        /**
         * Creates a generics type name with the specified string.
         *
         * @param name the generic type name (never null)
         * @throws NullPointerException if name is null
         */
        public GenericsTypeName(final String name) {
            this.name = Objects.requireNonNull(name);
        }

        /**
         * Returns the generic type name.
         *
         * @return the name
         */
        public String getName() {
            return name;
        }

        /**
         * Compares this GenericsTypeName with another object for equality based on the type name.
         *
         * @param that the object to compare with
         * @return true if both objects are GenericsTypeNames with equal names
         */
        @Override
        public boolean equals(Object that) {
            if (this == that) return true;
            if (!(that instanceof GenericsTypeName)) return false;
            return getName().equals(((GenericsTypeName) that).getName());
        }

        /**
         * Returns the hash code based on the type name.
         *
         * @return the hash code
         */
        @Override
        public int hashCode() {
            return getName().hashCode();
        }

        /**
         * Returns the string representation of this generics type name.
         *
         * @return the name
         */
        @Override
        public String toString() {
            return getName();
        }
    }
}
