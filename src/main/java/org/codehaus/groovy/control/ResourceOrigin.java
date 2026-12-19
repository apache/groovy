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

import org.codehaus.groovy.ast.ClassNode;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Describes the provenance of a {@link CompilationResource} so incremental build tools
 * can track which compiled classes contributed to a generated resource, decide when to
 * recompile contributors, and prune stale resources when originating sources are deleted.
 * <p>
 * Two provenance kinds are supported:
 * <ul>
 *     <li>{@link Kind#ISOLATING}: derived solely from {@link #getOriginatingClasses()}.
 *         When all originating classes are deleted, a build tool can delete the generated
 *         resource without recompiling unrelated sources.</li>
 *     <li>{@link Kind#AGGREGATING}: aggregates information across contributing classes
 *         ({@link #getOriginatingClasses()}) or across all compilation sources when
 *         {@link #isAllSources()} is {@code true}.</li>
 * </ul>
 * Originating classes are recorded as binary class names (for example,
 * {@code com.example.Foo}). The {@link ClassNode} factory overloads normalize inner
 * classes to their outermost enclosing primary class.
 *
 * @since 7.0.0
 */
public final class ResourceOrigin {

    /**
     * Provenance classification for a generated resource.
     *
     * @since 7.0.0
     */
    public enum Kind {
        /**
         * Derived solely from {@link #getOriginatingClasses()}; may be deleted
         * automatically if all originating classes are deleted.
         */
        ISOLATING,
        /**
         * Aggregates across contributing classes (or all sources); invalidated on
         * source change or deletion.
         */
        AGGREGATING
    }

    private static final ResourceOrigin AGGREGATING_ALL =
            new ResourceOrigin(Kind.AGGREGATING, Collections.emptySet(), true);

    private final Kind kind;
    private final Set<String> originatingClasses;
    private final boolean allSources;

    private ResourceOrigin(final Kind kind, final Set<String> originatingClasses, final boolean allSources) {
        this.kind = kind;
        this.originatingClasses = originatingClasses;
        this.allSources = allSources;
    }

    /**
     * Creates an {@link Kind#ISOLATING} origin from one or more binary class names.
     *
     * @param binaryClassNames one or more binary class names
     * @return an isolating resource origin
     * @throws NullPointerException if {@code binaryClassNames} or any element is {@code null}
     * @throws IllegalArgumentException if no class names are provided or any name is invalid
     */
    public static ResourceOrigin isolating(final String... binaryClassNames) {
        Objects.requireNonNull(binaryClassNames, "binaryClassNames");
        return isolating(Arrays.asList(binaryClassNames));
    }

    /**
     * Creates an {@link Kind#ISOLATING} origin from one or more {@link ClassNode}s,
     * normalizing inner classes to their outermost enclosing primary class.
     *
     * @param classNodes one or more class nodes
     * @return an isolating resource origin
     * @throws NullPointerException if {@code classNodes} or any element is {@code null}
     * @throws IllegalArgumentException if no class nodes are provided or any normalized name is invalid
     */
    public static ResourceOrigin isolating(final ClassNode... classNodes) {
        Objects.requireNonNull(classNodes, "classNodes");
        Set<String> names = collectPrimaryBinaryNames(classNodes);
        if (names.isEmpty()) {
            throw new IllegalArgumentException("ISOLATING origin requires at least one originating class");
        }
        return new ResourceOrigin(Kind.ISOLATING, Collections.unmodifiableSet(names), false);
    }

    /**
     * Creates an {@link Kind#ISOLATING} origin from a collection of binary class names.
     *
     * @param binaryClassNames one or more binary class names
     * @return an isolating resource origin
     * @throws NullPointerException if {@code binaryClassNames} or any element is {@code null}
     * @throws IllegalArgumentException if the collection is empty or any name is invalid
     */
    public static ResourceOrigin isolating(final Collection<String> binaryClassNames) {
        Objects.requireNonNull(binaryClassNames, "binaryClassNames");
        Set<String> names = collectBinaryNames(binaryClassNames);
        if (names.isEmpty()) {
            throw new IllegalArgumentException("ISOLATING origin requires at least one originating class");
        }
        return new ResourceOrigin(Kind.ISOLATING, Collections.unmodifiableSet(names), false);
    }

    /**
     * Creates a bounded {@link Kind#AGGREGATING} origin from contributing binary class names.
     * Incremental build tools can recompile only changed sources together with surviving
     * contributors rather than forcing a full rebuild of the compilation unit.
     *
     * @param contributingBinaryClassNames binary names of contributing classes
     * @return a bounded aggregating resource origin
     * @throws NullPointerException if {@code contributingBinaryClassNames} or any element is {@code null}
     * @throws IllegalArgumentException if any name is invalid
     */
    public static ResourceOrigin aggregating(final String... contributingBinaryClassNames) {
        Objects.requireNonNull(contributingBinaryClassNames, "contributingBinaryClassNames");
        return aggregating(Arrays.asList(contributingBinaryClassNames));
    }

    /**
     * Creates a bounded {@link Kind#AGGREGATING} origin from contributing binary class names.
     *
     * @param contributingBinaryClassNames binary names of contributing classes
     * @return a bounded aggregating resource origin
     * @throws NullPointerException if {@code contributingBinaryClassNames} or any element is {@code null}
     * @throws IllegalArgumentException if any name is invalid
     */
    public static ResourceOrigin aggregating(final Collection<String> contributingBinaryClassNames) {
        Objects.requireNonNull(contributingBinaryClassNames, "contributingBinaryClassNames");
        Set<String> names = collectBinaryNames(contributingBinaryClassNames);
        return new ResourceOrigin(Kind.AGGREGATING, Collections.unmodifiableSet(names), false);
    }

    /**
     * Creates a bounded {@link Kind#AGGREGATING} origin from contributing {@link ClassNode}s,
     * normalizing inner classes to their outermost enclosing primary class.
     *
     * @param classNodes contributing class nodes
     * @return a bounded aggregating resource origin
     * @throws NullPointerException if {@code classNodes} or any element is {@code null}
     * @throws IllegalArgumentException if any normalized name is invalid
     */
    public static ResourceOrigin aggregating(final ClassNode... classNodes) {
        Objects.requireNonNull(classNodes, "classNodes");
        Set<String> names = collectPrimaryBinaryNames(classNodes);
        return new ResourceOrigin(Kind.AGGREGATING, Collections.unmodifiableSet(names), false);
    }

    /**
     * Returns an unbounded {@link Kind#AGGREGATING} origin indicating that the resource
     * depends on all sources in the compilation unit.
     *
     * @return an unbounded aggregating resource origin
     */
    public static ResourceOrigin aggregatingAll() {
        return AGGREGATING_ALL;
    }

    /**
     * Merges this origin with another origin contributing to the same resource path.
     * <ul>
     *     <li>If either origin has {@link #isAllSources()} set, returns {@link #aggregatingAll()}.</li>
     *     <li>If both origins are equal, returns {@code this}.</li>
     *     <li>Distinct {@link Kind#ISOLATING} origins promote to a bounded {@link Kind#AGGREGATING}
     *         origin covering the union of both sets of originating classes.</li>
     *     <li>Combining any bounded {@link Kind#AGGREGATING} origin with another bounded origin
     *         yields a bounded {@link Kind#AGGREGATING} origin covering the union of both sets.</li>
     * </ul>
     *
     * @param other the origin to merge with this origin
     * @return the merged resource origin
     * @throws NullPointerException if {@code other} is {@code null}
     */
    public ResourceOrigin merge(final ResourceOrigin other) {
        Objects.requireNonNull(other, "other");
        if (this.equals(other)) {
            return this;
        }
        if (this.allSources || other.allSources) {
            return AGGREGATING_ALL;
        }
        Set<String> merged = new LinkedHashSet<>(this.originatingClasses.size() + other.originatingClasses.size());
        merged.addAll(this.originatingClasses);
        merged.addAll(other.originatingClasses);
        return new ResourceOrigin(Kind.AGGREGATING, Collections.unmodifiableSet(merged), false);
    }

    /**
     * Returns the provenance kind of this origin.
     *
     * @return the provenance kind, never {@code null}
     */
    public Kind getKind() {
        return kind;
    }

    /**
     * Returns an unmodifiable set of binary class names that originated or contributed to
     * the resource. Empty when {@link #isAllSources()} is {@code true} or for an empty
     * bounded aggregating origin.
     *
     * @return an unmodifiable set of binary class names
     */
    public Set<String> getOriginatingClasses() {
        return originatingClasses;
    }

    /**
     * Returns {@code true} if this origin represents an unbounded dependency on all sources
     * in the compilation unit.
     *
     * @return {@code true} when all sources contribute to the resource
     */
    public boolean isAllSources() {
        return allSources;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ResourceOrigin that)) {
            return false;
        }
        return allSources == that.allSources
                && kind == that.kind
                && originatingClasses.equals(that.originatingClasses);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, originatingClasses, allSources);
    }

    @Override
    public String toString() {
        if (allSources) {
            return "ResourceOrigin[AGGREGATING, allSources=true]";
        }
        return "ResourceOrigin[" + kind + ", originatingClasses=" + originatingClasses + "]";
    }

    private static Set<String> collectBinaryNames(final Collection<String> binaryClassNames) {
        Set<String> names = new LinkedHashSet<>(binaryClassNames.size());
        for (String name : binaryClassNames) {
            names.add(validateBinaryClassName(name));
        }
        return names;
    }

    private static Set<String> collectPrimaryBinaryNames(final ClassNode[] classNodes) {
        Set<String> names = new LinkedHashSet<>(classNodes.length);
        for (ClassNode classNode : classNodes) {
            names.add(toPrimaryBinaryName(classNode));
        }
        return names;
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
