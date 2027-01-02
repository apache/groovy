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
package org.codehaus.groovy.control;

import org.apache.groovy.lang.annotation.Incubating;
import org.codehaus.groovy.ast.ClassNode;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Records the originating classes of a {@link CompilationResource}.
 * <p>
 * Originating classes are stored as binary class names (for example,
 * {@code com.example.Foo}). An empty set of originating classes indicates that
 * provenance is unknown or unspecified (matching {@code javax.annotation.processing.Filer#createResource}
 * when no originating elements are supplied). The {@link #ofClassNodes(ClassNode...) ClassNode}
 * factories resolve redirects and normalize inner class nodes to their outermost enclosing class.
 * <p>
 * Provenance metadata is recorded on {@link CompilationResource} primarily for future
 * build-tool and incremental-compilation integration. {@link CompilationUnit#mergeResource}
 * inspects originating class names when folding staged-only contributions (unioning them,
 * or yielding {@link #unknown()} if any contributor is unknown or an external baseline is
 * merged); {@link CompilationUnit} does not otherwise act on provenance yet.
 *
 * @since 7.0.0
 */
@Incubating
public final class ResourceOrigin {

    private static final ResourceOrigin UNKNOWN = new ResourceOrigin(Collections.emptySet());

    private final Set<String> originatingClasses;

    private ResourceOrigin(final Set<String> originatingClasses) {
        this.originatingClasses = originatingClasses;
    }

    /**
     * Returns an origin with no recorded originating classes, indicating that
     * resource provenance is unknown or unspecified.
     *
     * @return the unknown resource origin
     */
    public static ResourceOrigin unknown() {
        return UNKNOWN;
    }

    /**
     * Creates a resource origin from zero or more binary class names.
     * Returns {@link #unknown()} when no class names are supplied.
     *
     * @param binaryClassNames binary class names of originating classes
     * @return a resource origin recording the supplied binary class names
     * @throws NullPointerException     if {@code binaryClassNames} or any element is {@code null}
     * @throws IllegalArgumentException if any class name is blank or contains path separators
     */
    public static ResourceOrigin of(final String... binaryClassNames) {
        Objects.requireNonNull(binaryClassNames, "binaryClassNames");
        return of(Arrays.asList(binaryClassNames));
    }

    /**
     * Creates a resource origin from a collection of binary class names.
     * Returns {@link #unknown()} when the collection is empty.
     *
     * @param binaryClassNames binary class names of originating classes
     * @return a resource origin recording the supplied binary class names
     * @throws NullPointerException     if {@code binaryClassNames} or any element is {@code null}
     * @throws IllegalArgumentException if any class name is blank or contains path separators
     */
    public static ResourceOrigin of(final Collection<String> binaryClassNames) {
        Objects.requireNonNull(binaryClassNames, "binaryClassNames");
        if (binaryClassNames.isEmpty()) {
            return UNKNOWN;
        }
        Set<String> names = new LinkedHashSet<>(binaryClassNames.size());
        for (String name : binaryClassNames) {
            names.add(validateBinaryClassName(name));
        }
        return new ResourceOrigin(Collections.unmodifiableSet(names));
    }

    /**
     * Creates a resource origin from zero or more {@link ClassNode}s, resolving redirects
     * and normalizing inner class nodes to their outermost enclosing class.
     * Returns {@link #unknown()} when no class nodes are supplied.
     *
     * @param classNodes originating class nodes
     * @return a resource origin recording the normalized outermost binary class names
     * @throws NullPointerException     if {@code classNodes} or any element is {@code null}
     * @throws IllegalArgumentException if any normalized class name is blank or contains path separators
     */
    public static ResourceOrigin ofClassNodes(final ClassNode... classNodes) {
        Objects.requireNonNull(classNodes, "classNodes");
        return ofClassNodes(Arrays.asList(classNodes));
    }

    /**
     * Creates a resource origin from a collection of {@link ClassNode}s, resolving redirects
     * and normalizing inner class nodes to their outermost enclosing class.
     * Returns {@link #unknown()} when the collection is empty.
     *
     * @param classNodes originating class nodes
     * @return a resource origin recording the normalized outermost binary class names
     * @throws NullPointerException     if {@code classNodes} or any element is {@code null}
     * @throws IllegalArgumentException if any normalized class name is blank or contains path separators
     */
    public static ResourceOrigin ofClassNodes(final Collection<ClassNode> classNodes) {
        Objects.requireNonNull(classNodes, "classNodes");
        if (classNodes.isEmpty()) {
            return UNKNOWN;
        }
        Set<String> names = new LinkedHashSet<>(classNodes.size());
        for (ClassNode classNode : classNodes) {
            names.add(toPrimaryBinaryName(classNode));
        }
        return new ResourceOrigin(Collections.unmodifiableSet(names));
    }

    /**
     * Returns an unmodifiable set of binary class names that originated this resource.
     * An empty set means provenance is unknown or unspecified.
     *
     * @return an unmodifiable set of binary class names
     */
    public Set<String> getOriginatingClasses() {
        return originatingClasses;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ResourceOrigin that)) {
            return false;
        }
        return originatingClasses.equals(that.originatingClasses);
    }

    @Override
    public int hashCode() {
        return originatingClasses.hashCode();
    }

    @Override
    public String toString() {
        if (originatingClasses.isEmpty()) {
            return "ResourceOrigin[unknown]";
        }
        return "ResourceOrigin[originatingClasses=" + originatingClasses + "]";
    }

    private static String toPrimaryBinaryName(final ClassNode classNode) {
        Objects.requireNonNull(classNode, "classNode");
        ClassNode current = classNode.redirect();
        ClassNode outer;
        while ((outer = current.getOuterClass()) != null) {
            current = outer.redirect();
        }
        return validateBinaryClassName(current.getName());
    }

    private static String validateBinaryClassName(final String binaryClassName) {
        Objects.requireNonNull(binaryClassName, "binaryClassName");
        if (binaryClassName.isBlank()) {
            throw new IllegalArgumentException("Binary class name must not be blank");
        }
        if (binaryClassName.indexOf('/') >= 0 || binaryClassName.indexOf('\\') >= 0) {
            throw new IllegalArgumentException(
                    "Binary class name must use '.' rather than path separators: " + binaryClassName);
        }
        return binaryClassName;
    }
}
