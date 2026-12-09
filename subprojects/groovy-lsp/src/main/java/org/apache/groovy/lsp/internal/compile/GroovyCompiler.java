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

import groovy.lang.GroovyClassLoader;
import org.apache.groovy.lsp.internal.intelligence.StaticTypeCheckingPass;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.ModuleNode;
import org.apache.groovy.lsp.internal.util.Uris;
import org.apache.groovy.lsp.internal.workspace.TextDocument;
import org.codehaus.groovy.classgen.GeneratorContext;
import org.codehaus.groovy.control.AnnotationConstantsVisitor;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.ClassNodeResolver;
import org.codehaus.groovy.control.CompilationUnit;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.Phases;
import org.codehaus.groovy.control.ResolveVisitor;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.SyntaxErrorMessage;
import org.codehaus.groovy.syntax.SyntaxException;
import org.codehaus.groovy.transform.ASTTestTransformation;
import org.codehaus.groovy.transform.ASTTransformationCollectorCodeVisitor;
import org.codehaus.groovy.transform.ASTTransformationVisitor;
import org.codehaus.groovy.tools.javac.JavaAwareCompilationUnit;
import org.codehaus.groovy.tools.javac.JavaAwareResolveVisitor;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Compiles Groovy sources through semantic analysis (no class files) so
 * the language server can offer diagnostics and navigation on a partial
 * AST. Errors are collected rather than aborting the compile.
 */
public final class GroovyCompiler implements AutoCloseable {
    private static final Object PROCESS_FLAGS = new Object();

    private GroovyClassLoader groovyLoader;
    private URLClassLoader classpathLoader;
    private LoaderKey loaderKey;
    private ClasspathTypes classpathTypes;
    private Path javacOutput;

    /**
     * Compiles {@code openDocuments} together with extra files from disk
     * that are not already open. Open buffers overlay the filesystem.
     *
     * @param openDocuments open editor buffers
     * @param extraFiles additional Groovy files
     * @param settings compiler settings
     * @param parentLoader parent class loader
     * @return an immutable snapshot
     */
    public CompilationSnapshot compile(final Collection<TextDocument> openDocuments, final Collection<Path> extraFiles,
                                       final CompilerSettings settings, final ClassLoader parentLoader) {
        return compile(openDocuments, extraFiles, settings, parentLoader, null);
    }

    /**
     * Compiles with an optional host {@link CompilerConfiguration} so import
     * and AST customizers from Console or groovysh are visible.
     *
     * @param hostConfiguration console or groovysh configuration, or {@code null}
     * @return an immutable snapshot
     */
    public CompilationSnapshot compile(final Collection<TextDocument> openDocuments, final Collection<Path> extraFiles,
                                       final CompilerSettings settings, final ClassLoader parentLoader,
                                       final CompilerConfiguration hostConfiguration) {
        synchronized (this) {
            CompilerConfiguration configuration = settings.toConfiguration(hostConfiguration);
            return withProcessFlags(settings, () ->
                    compileUnit(openDocuments, extraFiles, settings, parentLoader, configuration));
        }
    }

    private CompilationSnapshot compileUnit(final Collection<TextDocument> openDocuments, final Collection<Path> extraFiles,
                                            final CompilerSettings settings, final ClassLoader parentLoader,
                                            final CompilerConfiguration configuration) {
        Map<URI, Integer> versions = new LinkedHashMap<>();
        Map<URI, String> texts = new LinkedHashMap<>();
        Map<URI, String> javaOverlays = new LinkedHashMap<>();
        List<File> javaFiles = collectJavaSources(openDocuments, extraFiles, versions, texts, javaOverlays);
        LspJavaCompiler javaCompiler = javaFiles.isEmpty() ? null : new LspJavaCompiler(javaOverlays);
        CompilationUnit unit = compilationUnit(settings, parentLoader, configuration, javaCompiler, !javaFiles.isEmpty());
        addOpenDocuments(unit, openDocuments, versions, texts);
        addExtraFiles(unit, extraFiles, versions, texts);
        if (unit instanceof JavaAwareCompilationUnit javaUnit && !javaFiles.isEmpty()) {
            javaUnit.addSources(javaFiles.toArray(File[]::new));
        }

        try {
            unit.compile(settings.getThroughPhase());
        } catch (CompilationFailedException | StackOverflowError failure) {
            // keep the partial AST and collected messages
            reportSilentFailure(unit, failure);
        }
        StaticTypeCheckingPass.apply(unit);

        Map<URI, CompiledDocument> compiled = CompilationSnapshot.newMap();
        var sourceIterator = unit.iterator();
        while (sourceIterator.hasNext()) {
            addCompiled(compiled, versions, texts, sourceIterator.next());
        }
        Map<URI, List<JavaMessage>> javaMessages = javaCompiler == null ? Map.of() : javaCompiler.messages();
        for (Map.Entry<URI, String> entry : texts.entrySet()) {
            compiled.computeIfAbsent(entry.getKey(), uri -> new CompiledDocument(uri,
                    versions.getOrDefault(uri, -1), entry.getValue(), null, null, null));
        }
        for (Map.Entry<URI, List<JavaMessage>> entry : javaMessages.entrySet()) {
            compiled.compute(entry.getKey(), (uri, current) -> {
                CompiledDocument base = current == null
                        ? new CompiledDocument(uri, versions.getOrDefault(uri, -1),
                        texts.getOrDefault(uri, ""), null, null, null) : current;
                return base.withJavaMessages(entry.getValue());
            });
        }
        JavaSymbolIndex javaSymbols = javaCompiler == null ? JavaSymbolIndex.EMPTY : javaCompiler.index();
        return new CompilationSnapshot(compiled, javaSymbols, classpathTypes(unit.getClassLoader(), configuration));
    }

    /**
     * A compile can fail without a message: the parser records no
     * diagnostic when it runs out of stack, so deeply nested source would
     * otherwise read as clean. The source that failed, or every source
     * when the failure names none and none has an error, gets an error.
     */
    private static void reportSilentFailure(final CompilationUnit unit, final Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompilationFailedException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        String message = cause instanceof StackOverflowError
                ? "source is nested too deeply to compile"
                : "compilation failed: " + cause.getClass().getSimpleName();
        if (failure instanceof CompilationFailedException failed && failed.getUnit() instanceof SourceUnit source) {
            if (!source.getErrorCollector().hasErrors()) {
                addError(source, message);
            }
            return;
        }
        List<SourceUnit> sources = new ArrayList<>();
        unit.iterator().forEachRemaining(sources::add);
        if (sources.stream().noneMatch(source -> source.getErrorCollector().hasErrors())) {
            sources.forEach(source -> addError(source, message));
        }
    }

    private static void addError(final SourceUnit source, final String message) {
        source.getErrorCollector().addErrorAndContinue(new SyntaxErrorMessage(new SyntaxException(message, 1, 1), source));
    }

    /**
     * The classpath lookup for {@code loader}, shared by every snapshot
     * compiled with it, so a snapshot does not keep its compilation unit.
     */
    private synchronized ClasspathTypes classpathTypes(final GroovyClassLoader loader,
                                                       final CompilerConfiguration configuration) {
        if (classpathTypes == null || classpathTypes.loader != loader) {
            classpathTypes = new ClasspathTypes(loader, configuration);
        }
        return classpathTypes;
    }

    /**
     * Resolves fully qualified names with the compiler's resolver, using an
     * empty compilation unit over the compile's loader. The unit is created
     * on first use and never compiles: a source file found for a name is
     * not compiled.
     */
    private static final class ClasspathTypes implements Function<String, ClassNode> {
        private final GroovyClassLoader loader;
        private final CompilerConfiguration configuration;
        private CompilationUnit unit;

        ClasspathTypes(final GroovyClassLoader loader, final CompilerConfiguration configuration) {
            this.loader = loader;
            this.configuration = configuration;
        }

        @Override
        public synchronized ClassNode apply(final String name) {
            try {
                if (unit == null) {
                    unit = new CompilationUnit(configuration, null, loader);
                }
                ClassNodeResolver.LookupResult found = unit.getClassNodeResolver().resolveName(name, unit);
                return found != null && found.isClassNode() ? found.getClassNode() : null;
            } catch (GroovyBugError | RuntimeException | LinkageError ignored) {
                // a class that cannot be read or linked is treated as absent
                return null;
            }
        }
    }

    private CompilationUnit compilationUnit(final CompilerSettings settings, final ClassLoader parentLoader,
                                            final CompilerConfiguration configuration, final LspJavaCompiler javaCompiler,
                                            final boolean joint) {
        if (!joint || javaCompiler == null) {
            return withConversionTransforms(
                    new CompilationUnit(configuration, null, loaderFor(settings, parentLoader, configuration)));
        }
        Map<String, Object> jointOptions = new HashMap<>();
        jointOptions.put(CompilerConfiguration.MEM_STUB, Boolean.TRUE);
        configuration.setJointCompilationOptions(jointOptions);
        GroovyClassLoader loader = loaderFor(settings, parentLoader, configuration);
        if (!prepareJavacOutput(configuration)) {
            return withConversionTransforms(new CompilationUnit(configuration, null, loader));
        }
        JavaAwareCompilationUnit unit = new JavaAwareCompilationUnit(configuration, loader);
        unit.setCompilerFactory(javaCompiler);
        return unit;
    }

    /**
     * Makes a plain unit run the local transforms of the {@code CONVERSION}
     * phase, which the compiler otherwise runs only in a joint compile.
     * Those are the stubbers that add a placeholder for each member a
     * later transform will generate, so the members are in the tree when
     * the compile stops at semantic analysis.
     * <p>
     * The steps are those of {@link JavaAwareCompilationUnit}, which a
     * compile with Java sources already takes: resolve the class outline
     * without reporting errors, collect the transforms, run the ones for
     * {@code CONVERSION}, and leave the imports to be resolved again so
     * that semantic analysis reports them.
     *
     * @param unit a unit that is not a {@link JavaAwareCompilationUnit}
     * @return {@code unit}
     */
    private static CompilationUnit withConversionTransforms(final CompilationUnit unit) {
        unit.addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) -> {
            ResolveVisitor resolveVisitor = new JavaAwareResolveVisitor(unit);
            resolveVisitor.setClassNodeResolver(unit.getClassNodeResolver());
            resolveVisitor.startResolving(classNode, source);
            new AnnotationConstantsVisitor().visitClass(classNode, source);
        }, Phases.CONVERSION);
        unit.addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) ->
                new ASTTransformationCollectorCodeVisitor(source, unit.getTransformLoader()).visitClass(classNode),
                Phases.CONVERSION);
        unit.addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) ->
                ASTTransformationVisitor.invokeTransformsForClass(
                        CompilePhase.CONVERSION, unit.getASTTransformationsContext(), source, classNode),
                Phases.CONVERSION);
        unit.addPhaseOperation((final SourceUnit source) -> {
            if (source.getAST() != null) {
                source.getAST().setImportsResolved(false);
            }
        }, Phases.CONVERSION);
        return unit;
    }

    private synchronized boolean prepareJavacOutput(final CompilerConfiguration configuration) {
        deleteJavacOutput();
        try {
            javacOutput = createOwnerOnlyTempDirectory("groovy-lsp-javac-");
            configuration.setTargetDirectory(javacOutput.toFile());
            return true;
        } catch (IOException | RuntimeException ignored) {
            javacOutput = null;
            return false;
        }
    }

    /**
     * Creates a uniquely named directory with owner-only access. POSIX
     * permissions are applied atomically at creation time; other
     * filesystems get a best-effort restriction afterwards.
     *
     * @param prefix directory-name prefix
     * @return the new directory
     * @throws IOException when the directory cannot be created
     */
    private static Path createOwnerOnlyTempDirectory(final String prefix) throws IOException {
        try {
            return Files.createTempDirectory(prefix, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
        } catch (UnsupportedOperationException ignored) {
            return createTempDirectoryWithoutPosix(prefix);
        }
    }

    @SuppressWarnings("java:S5443") // NTFS has no POSIX FileAttribute; restrictOwner is best-effort
    private static Path createTempDirectoryWithoutPosix(final String prefix) throws IOException {
        Path directory = Files.createTempDirectory(prefix);
        restrictOwner(directory);
        return directory;
    }

    private static void restrictOwner(final Path directory) {
        try {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // NTFS and similar have no POSIX bits
        }
    }

    private List<File> collectJavaSources(final Collection<TextDocument> openDocuments, final Collection<Path> extraFiles,
                                          final Map<URI, Integer> versions, final Map<URI, String> texts,
                                          final Map<URI, String> javaOverlays) {
        List<File> javaFiles = new ArrayList<>();
        addOpenJava(openDocuments, versions, texts, javaOverlays, javaFiles);
        addDiskJava(extraFiles, versions, texts, javaFiles);
        javaFiles.sort(Comparator.comparing(File::getAbsolutePath));
        return javaFiles;
    }

    private static void addOpenJava(final Collection<TextDocument> openDocuments, final Map<URI, Integer> versions,
                                    final Map<URI, String> texts, final Map<URI, String> javaOverlays,
                                    final List<File> javaFiles) {
        if (openDocuments == null) {
            return;
        }
        for (TextDocument document : openDocuments) {
            if (Uris.isJavaDocument(document.getUri(), document.getLanguageId())) {
                URI uri = Uris.normalize(document.getUri());
                javaOverlays.put(uri, document.getText());
                versions.put(uri, document.getVersion());
                texts.put(uri, document.getText());
                addJavaFile(javaFiles, uri);
            }
        }
    }

    private static void addDiskJava(final Collection<Path> extraFiles, final Map<URI, Integer> versions,
                                    final Map<URI, String> texts, final List<File> javaFiles) {
        if (extraFiles == null) {
            return;
        }
        for (Path path : extraFiles) {
            if (path == null || !Files.isRegularFile(path) || !Uris.isJavaFileName(path.getFileName().toString())) {
                continue;
            }
            URI uri = Uris.normalize(path.toUri());
            if (texts.containsKey(uri)) {
                addJavaFile(javaFiles, uri);
            } else {
                addReadableJava(path, uri, versions, texts, javaFiles);
            }
        }
    }

    private static void addReadableJava(final Path path, final URI uri, final Map<URI, Integer> versions,
                                        final Map<URI, String> texts, final List<File> javaFiles) {
        try {
            texts.put(uri, Files.readString(path, StandardCharsets.UTF_8));
            versions.put(uri, -1);
            addJavaFile(javaFiles, uri);
        } catch (IOException ignored) {
            // skip unreadable files
        }
    }

    private static void addJavaFile(final List<File> javaFiles, final URI uri) {
        if (uri == null || !"file".equalsIgnoreCase(uri.getScheme())) {
            return;
        }
        File file = Uris.toPath(uri).toFile();
        if (!javaFiles.contains(file)) {
            javaFiles.add(file);
        }
    }

    private static void addCompiled(final Map<URI, CompiledDocument> compiled, final Map<URI, Integer> versions,
                                    final Map<URI, String> texts, final SourceUnit sourceUnit) {
        URI uri;
        try {
            uri = Uris.parse(sourceUnit.getName());
        } catch (IllegalArgumentException ex) {
            return;
        }
        compiled.put(uri, new CompiledDocument(uri, versions.getOrDefault(uri, -1),
                texts.getOrDefault(uri, ""), sourceUnit.getAST(), sourceUnit, sourceUnit.getErrorCollector()));
    }

    private static void addOpenDocuments(final CompilationUnit unit, final Collection<TextDocument> openDocuments,
                                         final Map<URI, Integer> versions, final Map<URI, String> texts) {
        if (openDocuments == null) {
            return;
        }
        for (TextDocument document : openDocuments) {
            if (Uris.isGroovyDocument(document.getUri(), document.getLanguageId())) {
                URI uri = Uris.normalize(document.getUri());
                unit.addSource(uri.toString(), document.getText());
                versions.put(uri, document.getVersion());
                texts.put(uri, document.getText());
            }
        }
    }

    private static void addExtraFiles(final CompilationUnit unit, final Collection<Path> extraFiles,
                                      final Map<URI, Integer> versions, final Map<URI, String> texts) {
        if (extraFiles == null) {
            return;
        }
        for (Path path : extraFiles) {
            addExtraFile(unit, path, versions, texts);
        }
    }

    private static void addExtraFile(final CompilationUnit unit, final Path path,
                                     final Map<URI, Integer> versions, final Map<URI, String> texts) {
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        URI uri = Uris.normalize(path.toUri());
        if (texts.containsKey(uri) || !Uris.isGroovyDocument(uri, null)) {
            return;
        }
        try {
            String text = Files.readString(path, StandardCharsets.UTF_8);
            unit.addSource(uri.toString(), text);
            versions.put(uri, -1);
            texts.put(uri, text);
        } catch (IOException ignored) {
            // skip unreadable files
        }
    }

    /**
     * Compiles one buffer with the same settings as a workspace compile.
     * {@code @Grab} is omitted through {@code disabledGlobalASTTransformations}.
     * {@code @ASTTest} is a local transform, so it follows a per-thread override
     * rather than the JVM system property.
     *
     * @param name source name
     * @param source buffer text
     * @param settings compiler settings, or {@code null} for {@link CompilerSettings#defaults()}
     * @param parentLoader parent loader, or {@code null} for this class's loader
     * @param host console or groovysh configuration, or {@code null}
     * @param phase compile phase, a {@code Phases} constant
     * @return the module, or {@code null} when the buffer produced none
     */
    public static ModuleNode compileFragment(final String name, final String source, final CompilerSettings settings,
                                             final ClassLoader parentLoader, final CompilerConfiguration host,
                                             final int phase) {
        CompilerSettings effective = settings == null ? CompilerSettings.defaults() : settings;
        CompilerConfiguration configuration = effective.toConfiguration(host);
        configuration.setTolerance(100);
        ClassLoader parent = parentLoader == null ? GroovyCompiler.class.getClassLoader() : parentLoader;
        return withProcessFlags(effective, () -> {
            ModuleNode found = null;
            try (GroovyClassLoader loader = new GroovyClassLoader(parent, configuration)) {
                CompilationUnit unit = withConversionTransforms(new CompilationUnit(configuration, null, loader));
                unit.addSource(name == null ? "fragment.groovy" : name, source == null ? "" : source);
                try {
                    unit.compile(phase);
                } catch (CompilationFailedException ignored) {
                    // a repair stand-in can still carry the declarations above the caret
                }
                var sources = unit.iterator();
                while (sources.hasNext()) {
                    SourceUnit src = sources.next();
                    if (src.getAST() != null) {
                        found = src.getAST();
                    }
                }
                return found;
            } catch (IOException ignored) {
                // close failed; the module already holds the resolved JDK types
                return found;
            }
        });
    }

    /**
     * Runs {@code action} with a per-thread {@code @ASTTest} override taken
     * from {@code settings}. The override can only force the annotation off.
     * It does not evaluate {@code @ASTTest} when {@code groovy.asttest.enable}
     * is {@code false}. {@code groovy.grape.enable} is left alone. The lock
     * serializes tooling compiles so two sessions do not overlap.
     *
     * @param settings compiler settings
     * @param action work that must see those flags
     * @param <T> result type
     * @return the action result
     */
    static <T> T withProcessFlags(final CompilerSettings settings, final Supplier<T> action) {
        synchronized (PROCESS_FLAGS) {
            Boolean previous = ASTTestTransformation.currentThreadEnabled();
            try {
                ASTTestTransformation.setThreadEnabled(settings != null && settings.isAstTestEnabled());
                return action.get();
            } finally {
                ASTTestTransformation.setThreadEnabled(previous);
            }
        }
    }

    private synchronized GroovyClassLoader loaderFor(final CompilerSettings settings, final ClassLoader parentLoader,
                                                     final CompilerConfiguration configuration) {
        LoaderKey key = new LoaderKey(settings.getClasspath(), configuration.getClasspath(),
                settings.getExtra(), settings.isGrapeEnabled(), settings.isAstTestEnabled(), parentLoader);
        if (groovyLoader != null && key.equals(loaderKey)) {
            return groovyLoader;
        }
        closeQuietly();
        loaderKey = key;
        classpathLoader = settings.createClassLoader(parentLoader);
        groovyLoader = new GroovyClassLoader(classpathLoader, configuration);
        return groovyLoader;
    }

    /**
     * Closes the reused class loaders.
     */
    @Override
    public synchronized void close() {
        closeQuietly();
    }

    private void closeQuietly() {
        if (groovyLoader != null) {
            try {
                groovyLoader.close();
            } catch (IOException ignored) {
                // best-effort close
            }
            groovyLoader = null;
        }
        if (classpathLoader != null) {
            try {
                classpathLoader.close();
            } catch (IOException ignored) {
                // best-effort close
            }
            classpathLoader = null;
        }
        loaderKey = null;
        classpathTypes = null;
        deleteJavacOutput();
    }

    private void deleteJavacOutput() {
        if (javacOutput == null) {
            return;
        }
        try (var stream = Files.walk(javacOutput)) {
            stream.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best-effort cleanup
                }
            });
        } catch (IOException ignored) {
            // best-effort cleanup
        }
        javacOutput = null;
    }

    private record LoaderKey(List<String> classpath, List<String> configuredClasspath, Map<String, String> extra,
                             boolean grape, boolean astTest, ClassLoader parent) {

        LoaderKey {
            classpath = classpath == null ? List.of() : List.copyOf(classpath);
            configuredClasspath = configuredClasspath == null ? List.of() : List.copyOf(configuredClasspath);
            extra = extra == null || extra.isEmpty() ? Map.of() : Map.copyOf(extra);
        }

        /**
         * Compares classpath lists, extra settings, and the grape and AST-test
         * flags, and compares the parent loader by identity.
         */
        @Override
            public boolean equals(final Object other) {
                if (this == other) {
                    return true;
                }
                if (!(other instanceof LoaderKey key)) {
                    return false;
                }
                return grape == key.grape && astTest == key.astTest
                    && Objects.equals(classpath, key.classpath)
                    && Objects.equals(configuredClasspath, key.configuredClasspath)
                    && Objects.equals(extra, key.extra) && parent == key.parent;
            }

            /**
             * Hashes the classpath lists, extra settings, and flags, using the parent
             * loader's identity hash code.
             */
            @Override
            public int hashCode() {
                return Objects.hash(classpath, configuredClasspath, extra, grape, astTest,
                        System.identityHashCode(parent));
            }
        }
}
