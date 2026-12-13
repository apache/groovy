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
package org.apache.groovy.lsp.internal.compile;

import org.apache.groovy.lsp.internal.util.Uris;
import org.apache.groovy.lsp.internal.workspace.TextDocument;
import org.codehaus.groovy.ast.ClassNode;

import java.net.URI;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Immutable result of one workspace compile.
 */
public final class CompilationSnapshot {

    /**
     * Snapshot with no documents and an empty Java symbol index.
     */
    public static final CompilationSnapshot EMPTY = new CompilationSnapshot(Map.of(), JavaSymbolIndex.EMPTY);

    private final Map<URI, CompiledDocument> documents;
    private final JavaSymbolIndex javaSymbols;
    private final Function<String, ClassNode> classpath;
    private final AtomicReference<TypeIndex> types = new AtomicReference<>();

    /**
     * @param documents compiled documents keyed by normalized URI
     */
    public CompilationSnapshot(final Map<URI, CompiledDocument> documents) {
        this(documents, JavaSymbolIndex.EMPTY);
    }

    /**
     * @param documents compiled documents keyed by normalized URI
     * @param javaSymbols types and members from joint-compiled Java sources
     */
    public CompilationSnapshot(final Map<URI, CompiledDocument> documents, final JavaSymbolIndex javaSymbols) {
        this(documents, javaSymbols, null);
    }

    /**
     * @param documents compiled documents keyed by normalized URI
     * @param javaSymbols types and members from joint-compiled Java sources
     * @param classpath resolves a fully qualified name the way this compile did, or {@code null}
     */
    CompilationSnapshot(final Map<URI, CompiledDocument> documents, final JavaSymbolIndex javaSymbols,
                        final Function<String, ClassNode> classpath) {
        // Map.copyOf drops LinkedHashMap encounter order. Completion limits
        // and workspace walks use this iteration order.
        this.documents = Collections.unmodifiableMap(new LinkedHashMap<>(documents));
        this.javaSymbols = javaSymbols == null ? JavaSymbolIndex.EMPTY : javaSymbols;
        this.classpath = classpath;
    }

    /**
     * A class on the classpath this snapshot was compiled against. The
     * compiler's resolver answers, so a class file is read and the class
     * is not initialized. Sources of this snapshot are not searched.
     *
     * @param name fully qualified name, with {@code $} before a nested class
     * @return the class, or {@code null} when the classpath has none
     */
    public ClassNode classpathType(final String name) {
        return classpath == null || name == null || name.isEmpty() ? null : classpath.apply(name);
    }

    /**
     * @return Java types and members from the last joint compile
     */
    public JavaSymbolIndex javaSymbols() {
        return javaSymbols;
    }

    /**
     * @return types declared in this snapshot
     */
    public TypeIndex types() {
        TypeIndex index = types.get();
        if (index != null) {
            return index;
        }
        TypeIndex created = TypeIndex.of(this);
        if (types.compareAndSet(null, created)) {
            return created;
        }
        return types.get();
    }

    /**
     * @param uri document URI
     * @return the compiled document, or {@code null}
     */
    public CompiledDocument get(final URI uri) {
        return documents.get(Uris.normalize(uri));
    }

    /**
     * @param document open or reconstructed buffer
     * @return the compiled document, or {@code null}
     */
    public CompiledDocument get(final TextDocument document) {
        return document == null ? null : get(document.getUri());
    }

    /**
     * @param uriString document URI string
     * @return the compiled document, or {@code null}
     */
    public CompiledDocument get(final String uriString) {
        return get(Uris.parse(uriString));
    }

    /**
     * @return every compiled document, in builder encounter order
     */
    public Collection<CompiledDocument> documents() {
        return documents.values();
    }

    /**
     * @return a mutable copy of the map, for builders
     */
    static Map<URI, CompiledDocument> newMap() {
        return new LinkedHashMap<>();
    }
}
