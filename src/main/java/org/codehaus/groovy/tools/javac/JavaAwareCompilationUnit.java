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
package org.codehaus.groovy.tools.javac;

import groovy.lang.GroovyClassLoader;
import org.apache.groovy.ast.ModuleInfoNode;
import org.apache.groovy.lang.annotation.Incubating;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.GroovyClassVisitor;
import org.codehaus.groovy.ast.ModuleNode;
import org.codehaus.groovy.classgen.GeneratorContext;
import org.codehaus.groovy.control.AnnotationConstantsVisitor;
import org.codehaus.groovy.control.ClassNodeResolver;
import org.codehaus.groovy.control.CompilationFailedException;
import org.codehaus.groovy.control.CompilationResource;
import org.codehaus.groovy.control.CompilationUnit;
import org.codehaus.groovy.control.CompiledClassIndex;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.CompilerConfiguration;
import org.codehaus.groovy.control.MultipleCompilationErrorsException;
import org.codehaus.groovy.control.Phases;
import org.codehaus.groovy.control.ResolveVisitor;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.messages.Message;
import org.codehaus.groovy.control.messages.SimpleMessage;
import org.codehaus.groovy.control.messages.WarningMessage;
import org.codehaus.groovy.tools.GroovyClass;
import org.codehaus.groovy.transform.ASTTransformationCollectorCodeVisitor;
import org.codehaus.groovy.transform.ASTTransformationVisitor;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import static org.codehaus.groovy.control.CompilerConfiguration.MEM_STUB;

/**
 * Compilation unit capable of compiling Java source files.
 * <p>
 * With {@link CompilerConfiguration#MEM_STUB} and
 * {@link CompilerConfiguration#MEM_CLASS_OUTPUT} both enabled, stubs and
 * javac class files stay in memory. No stub directory or target directory
 * is required. Class bytes are published on this unit's class loader, and
 * the ordinary class-node resolver reads them from there.
 * <p>
 * Only {@link JavacJavaCompiler} supports that option. Another
 * {@link JavaCompiler} fails the compile instead of writing class files to a
 * directory the class loader is not using. Each unit publishes on the loader
 * it is given. A later unit sees those bytes only when that loader was
 * created by {@link MemClassOutputPublication} and the host published the
 * earlier unit. Java sources in that later unit resolve the published classes
 * on javac's classpath. A class the loader has already defined is not replaced.
 * An earlier classpath entry or a parent loader hides the in-memory bytes.
 * {@code memStub} is read at the start of each {@link #compile(int)}, as is
 * in-memory class output.
 */
public class JavaAwareCompilationUnit extends CompilationUnit {

    private static final byte[] EMPTY_BYTES = new byte[0];

    private final Set<String> javaSources = new HashSet<>();
    private JavaCompilerFactory compilerFactory = new JavacCompilerFactory();
    private final boolean keepStubs;
    private JavaStubGenerator stubGenerator;
    private MemClassOutputClasspath.Store memOutput;
    private Map<String, byte[]> memClassBytes;
    private final Set<String> javacWrittenResources = new LinkedHashSet<>();
    private final Set<String> explicitJavaResources = new LinkedHashSet<>();
    private boolean javacResourcesSealed;

    /**
     * Creates a joint compilation unit with the default configuration.
     */
    public JavaAwareCompilationUnit() {
        this(null, null, null);
    }

    /**
     * Creates a joint compilation unit with the supplied configuration.
     *
     * @param configuration the compiler configuration to use
     */
    public JavaAwareCompilationUnit(final CompilerConfiguration configuration) {
        this(configuration, null, null);
    }

    /**
     * Creates a joint compilation unit with the supplied configuration and
     * class loader.
     *
     * @param configuration the compiler configuration to use
     * @param groovyClassLoader the Groovy class loader to use
     */
    public JavaAwareCompilationUnit(final CompilerConfiguration configuration, final GroovyClassLoader groovyClassLoader) {
        this(configuration, groovyClassLoader, null);
    }

    /**
     * Creates a joint compilation unit with explicit Groovy and transform class
     * loaders.
     *
     * @param configuration the compiler configuration to use
     * @param groovyClassLoader the Groovy class loader to use
     * @param transformClassLoader the class loader used for AST transforms
     */
    public JavaAwareCompilationUnit(final CompilerConfiguration configuration, final GroovyClassLoader groovyClassLoader, final GroovyClassLoader transformClassLoader) {
        super(configuration, /*codeSource*/null, groovyClassLoader, transformClassLoader);

        {
            Map<String, Object> options = this.configuration.getJointCompilationOptions();
            String sourceEncoding = this.configuration.getSourceEncoding();

            this.keepStubs = Boolean.TRUE.equals(options.get("keepStubs"));
            this.stubGenerator = newStubGenerator(options, sourceEncoding);
        }

        addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) -> {
            if (!javaSources.isEmpty()) {
                ResolveVisitor resolveVisitor = new JavaAwareResolveVisitor(this);
                resolveVisitor.setClassNodeResolver(new ClassNodeResolver() {
                    @Override
                    public LookupResult resolveName(final String name, final CompilationUnit unit) {
                        LookupResult result = super.resolveName(name, unit);
                        if (result == null) { // GROOVY-8184, GROOVY-10571: look for java source
                            String spec = File.separator + name.replace('.', File.separatorChar) + ".java";
                            if (javaSources.stream().anyMatch(path -> path.endsWith(spec))) {
                                result = new LookupResult(null, NO_CLASS); // truthy value
                            }
                        }
                        return result;
                    }
                });
                resolveVisitor.startResolving(classNode, source);
                // then resolve constants in annotation instances
                new AnnotationConstantsVisitor().visitClass(classNode, source);
            }
        }, Phases.CONVERSION);

        addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) -> {
            GroovyClassVisitor visitor = new ASTTransformationCollectorCodeVisitor(source, getTransformLoader());
            visitor.visitClass(classNode);
        }, Phases.CONVERSION);

        // GEP-21: invoke any local AST transforms registered for the CONVERSION phase so
        // they can contribute to the joint-compilation stub before it is written out.
        // Uses the standard ASTTransformationVisitor to walk the class (so field-level
        // and method-level annotations are dispatched to their actual parents, not the
        // enclosing class).
        addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) -> {
            if (!javaSources.isEmpty()) {
                ASTTransformationVisitor.invokeTransformsForClass(
                        CompilePhase.CONVERSION, getASTTransformationsContext(), source, classNode);
            }
        }, Phases.CONVERSION);

        addPhaseOperation((final SourceUnit source, final GeneratorContext context, final ClassNode classNode) -> {
            try {
                if (!javaSources.isEmpty()) {
                    stubGenerator.generateClass(classNode);
                }
            } catch (FileNotFoundException fnfe) {
                source.addException(fnfe);
            }
        }, Phases.CONVERSION);
    }

    /**
     * Advances the compilation unit to the requested phase and triggers javac
     * when the semantic analysis boundary is reached.
     *
     * @param phase the target compilation phase
     * @throws CompilationFailedException if compilation fails
     */
    @Override
    public void gotoPhase(final int phase) throws CompilationFailedException {
        super.gotoPhase(phase);
        // compile Java and clean up
        if (phase == Phases.SEMANTIC_ANALYSIS && !javaSources.isEmpty()) {
            for (ModuleNode module : getAST().getModules()) {
                module.setImportsResolved(false);
            }
            try {
                JavaCompiler compiler = compilerFactory.createCompiler(configuration);
                if (configuration.isMemClassOutput() && !(compiler instanceof JavacJavaCompiler)) {
                    getErrorCollector().addFatalError(new SimpleMessage(
                            "memClassOutput requires the default javac joint compiler", this));
                }
                addJavaCompilationUnits(stubGenerator.getJavaStubCompilationUnitSet()); // add java stubs
                getCompiledClasses().clear();
                // JavacJavaCompiler records exact emitted class names and resources through
                // its JavaFileManager; only a custom JavaCompiler falls back to best-effort
                // diffing of newly written or changed files in the target directory.
                Map<String, FileStamp> before = compiler instanceof JavacJavaCompiler
                        ? null
                        : snapshotTargetFiles();
                compiler.compile(new ArrayList<>(javaSources), this);
                if (before != null) {
                    indexWrittenTargetFiles(before);
                }
                warnIfShadowed();
            } finally {
                if (!keepStubs) stubGenerator.clean();
                javaSources.clear();
            }
        }
    }

    /**
     * Compiles this unit.
     * <p>
     * With in-memory class output, bytes produced by this compile are staged
     * until output completes. A later {@code compile} on this unit that has
     * not reached output keeps that stage, so a compile that stopped at
     * semantic analysis does not discard the classes javac already produced.
     * A failed compile discards the stage and leaves classes this unit
     * already committed. Classes this compile does not produce again are not
     * removed. A class the loader has already defined is not replaced.
     * Another compilation unit sees this output only through a
     * {@link MemClassOutputPublication} the host has published to.
     * {@code memStub} and in-memory class output are read from the
     * configuration here, so a change made since the previous compile takes
     * effect.
     *
     * @param throughPhase the last phase to run
     * @throws CompilationFailedException if compilation fails
     */
    @Override
    public void compile(final int throughPhase) throws CompilationFailedException {
        rejectMemClassOutputWithoutMemStub();
        if (getPhase() < Phases.SEMANTIC_ANALYSIS || getPhase() > Phases.OUTPUT || getErrorCollector().hasErrors()) {
            synchronized (javacWrittenResources) {
                javacWrittenResources.clear();
                explicitJavaResources.clear();
                javacResourcesSealed = false;
            }
        }
        Map<String, Object> options = getConfiguration().getJointCompilationOptions();
        if (options != null) {
            this.stubGenerator = newStubGenerator(options, getConfiguration().getSourceEncoding());
        }
        boolean staging = bindMemOutput();
        boolean ok = false;
        try {
            super.compile(throughPhase);
            ok = true;
        } finally {
            if (staging) {
                if (!ok) {
                    memOutput.abort();
                    memClassBytes = null;
                } else if (getPhase() > Phases.OUTPUT) {
                    memOutput.commit();
                    memClassBytes = null;
                }
            }
        }
    }

    private void rejectMemClassOutputWithoutMemStub() throws CompilationFailedException {
        Map<String, Object> options = getConfiguration().getJointCompilationOptions();
        if (options != null
                && Boolean.TRUE.equals(options.get(CompilerConfiguration.MEM_CLASS_OUTPUT))
                && !Boolean.TRUE.equals(options.get(MEM_STUB))) {
            getErrorCollector().addFatalError(new SimpleMessage("memClassOutput requires memStub", this));
        }
    }

    /**
     * Opens this unit's store on its class loader, then the stage for this
     * compile. The store stays with this unit. A compile that has not reached
     * output reopens the same stage. Turning the option off discards an open
     * stage and stops this unit publishing further classes there.
     *
     * @return {@code true} when this compile is publishing in memory
     */
    private boolean bindMemOutput() {
        if (!getConfiguration().isMemClassOutput()) {
            if (memOutput != null) {
                memOutput.abort();
                memOutput = null;
                memClassBytes = null;
            }
            return false;
        }
        if (memOutput == null) {
            memOutput = MemClassOutputClasspath.open(getClassLoader());
        }
        memClassBytes = memOutput.begin();
        return true;
    }

    /**
     * Creates the stub generator for the options in force at this compile.
     * {@code memStub} selects in-memory stubs. Otherwise stubs are written
     * under {@code stubDir}.
     */
    private static JavaStubGenerator newStubGenerator(final Map<String, Object> options, final String encoding) {
        boolean memStub = Boolean.TRUE.equals(options.get(MEM_STUB));
        File goal = memStub ? null : (File) options.get("stubDir");
        return new JavaStubGenerator(goal, false, encoding);
    }

    /**
     * Warns when a class this compile published is hidden by an earlier
     * classpath entry. {@code getResource} is parent-first and then searches
     * URLs in order, and the in-memory URL is appended last. Javac's classes
     * are checked when javac returns. Groovy's own classes are checked as
     * they are written, which is later.
     */
    private void warnIfShadowed() {
        if (memClassBytes == null) {
            return;
        }
        for (String name : memClassBytes.keySet()) {
            if (name.endsWith(".class")) {
                warnIfShadowed(name);
            }
        }
    }

    private void warnIfShadowed(final String name) {
        URL url = getClassLoader().getResource(name);
        if (url != null && !MemClassOutputClasspath.isInMemory(url)) {
            getErrorCollector().addWarning(WarningMessage.LIKELY_ERRORS,
                    "in-memory class " + name + " is hidden by " + url, null, null);
        }
    }

    /**
     * Resource names ({@code com/example/Type.class}) of the stage opened for
     * the current compile, or {@code null} when class files are written to disk.
     *
     * @return the stage map, or {@code null}
     */
    Map<String, byte[]> memClassOutputBytes() {
        return memClassBytes;
    }

    /**
     * The store javac should read when it searches the classpath, or
     * {@code null} when this compile writes class files to disk.
     *
     * @return this unit's in-memory store
     */
    MemClassOutputClasspath.Store memClassOutputStore() {
        return memOutput;
    }

    /**
     * Configures the compilation unit and ensures the target directory is on
     * the Groovy class loader classpath.
     * <p>
     * When in-memory class output is enabled the target directory is not added.
     * Compiled classes are published from memory, and a directory already on
     * the classpath would hide those bytes with whatever was previously written there.
     *
     * @param configuration the compiler configuration to apply
     */
    @Override
    public void configure(final CompilerConfiguration configuration) {
        super.configure(configuration);
        if (this.configuration.isMemClassOutput()) {
            return;
        }
        // GroovyClassLoader should be able to find classes compiled from java sources
        File targetDir = this.configuration.getTargetDirectory();
        if (targetDir != null) {
            final String classOutput = targetDir.getAbsolutePath();
            getClassLoader().addClasspath(classOutput);
        }
    }

    /**
     * Records a non-class resource path written into the class output by a custom
     * {@link JavaCompiler} during joint compilation so {@link #validateResourcesBeforeOutput()}
     * can detect conflicts with Groovy-staged resources (even when a processor rewrites an
     * existing file with identical content and unchanged metadata).
     * <p>
     * Recorded paths supplement the best-effort target-directory diffing performed for custom
     * {@link JavaCompiler} implementations. Inside {@link JavaCompiler#compile}, callers can
     * check {@code cu instanceof JavaAwareCompilationUnit} before invoking this method, and
     * must finish all recordings before {@code JavaCompiler#compile} returns. Must be called
     * at or after {@link Phases#SEMANTIC_ANALYSIS} and before {@link Phases#OUTPUT} validation
     * seals the recorded set. Recorded paths are retained when a partially completed compilation
     * is resumed, and cleared when compiling again after output has completed or after errors.
     *
     * @param path validated relative forward-slash resource path below the class output root
     * @throws NullPointerException     if {@code path} is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative non-class resource path
     * @throws IllegalStateException    if this compilation unit is before {@link Phases#SEMANTIC_ANALYSIS},
     *                                  at or past {@link Phases#OUTPUT}, or resource validation has already begun
     * @since 7.0.0
     */
    @Incubating
    public void recordJavaGeneratedResource(final String path) {
        String validated = new CompilationResource(path, EMPTY_BYTES).getPath();
        int currentPhase = getPhase();
        if (currentPhase < Phases.SEMANTIC_ANALYSIS || currentPhase >= Phases.OUTPUT) {
            throw new IllegalStateException(
                    "Cannot record Java-generated resource '" + validated
                            + "' outside Phases.SEMANTIC_ANALYSIS..CLASS_GENERATION (current phase: "
                            + (currentPhase >= Phases.INITIALIZATION && currentPhase <= Phases.ALL
                                    ? Phases.getDescription(currentPhase)
                                    : String.valueOf(currentPhase))
                            + ")");
        }
        synchronized (javacWrittenResources) {
            if (javacResourcesSealed) {
                throw new IllegalStateException(
                        "Cannot record Java-generated resource '" + validated
                                + "' after output resource validation has begun");
            }
            javacWrittenResources.add(validated);
            explicitJavaResources.add(validated);
        }
    }

    void recordJavacResource(final String path) {
        if (path != null && !path.isEmpty()) {
            synchronized (javacWrittenResources) {
                javacWrittenResources.add(path);
            }
        }
    }

    /**
     * Reads strictly from the active {@code MEM_CLASS_OUTPUT} stage when
     * {@link CompilerConfiguration#isMemClassOutput()} is enabled (never falling back to disk or
     * committed/published output from earlier compilations). Otherwise delegates to
     * {@link CompilationUnit#readExistingResourceBytes(String)}.
     *
     * @param path validated relative forward-slash resource path
     * @return the existing bytes, or {@code null} if absent
     * @throws IOException if reading from disk fails
     * @since 7.0.0
     */
    @Override
    @Incubating
    protected byte[] readExistingResourceBytes(final String path) throws IOException {
        if (getConfiguration().isMemClassOutput()) {
            return memClassBytes == null ? null : memClassBytes.get(path);
        }
        return super.readExistingResourceBytes(path);
    }

    /**
     * {@inheritDoc}
     *
     * @since 7.0.0
     */
    @Override
    @Incubating
    protected boolean isDiskResourceOutput() {
        return !getConfiguration().isMemClassOutput() && super.isDiskResourceOutput();
    }

    /**
     * Checks staged resources for disk alias collisions and clashes against non-class resources
     * written by the Java compiler during this compilation.
     * <p>
     * An exact path match is permitted only when every staged contribution for that path opted
     * into {@link #mergeResource}.
     * Case-insensitive disk aliases with mismatched path spellings are always rejected.
     * {@link JavacJavaCompiler} records emitted resources directly through its
     * {@code JavaFileManager}; custom {@link JavaCompiler} implementations may call
     * {@link #recordJavaGeneratedResource(String)} to supplement the best-effort
     * target-directory diffing (which cannot detect a processor rewriting a file
     * with identical content and unchanged metadata).
     *
     * @throws CompilationFailedException if any staged resource clashes with a resource produced
     *                                    during joint compilation or aliases another staged file
     * @since 7.0.0
     */
    @Override
    @Incubating
    protected void validateResourcesBeforeOutput() throws CompilationFailedException {
        super.validateResourcesBeforeOutput();
        final Set<String> writtenResources;
        synchronized (javacWrittenResources) {
            javacResourcesSealed = true;
            if (javacWrittenResources.isEmpty()) {
                return;
            }
            writtenResources = new LinkedHashSet<>(javacWrittenResources);
        }
        Path targetRoot = diskResourceRoot();
        ExistingJavacFiles existingJavacFiles = resolveExistingJavacDiskFiles(targetRoot, writtenResources);
        boolean hasConflict = false;
        for (String stagedPath : getStagedResourcePaths()) {
            if (writtenResources.contains(stagedPath) && !isMergedResource(stagedPath)) {
                hasConflict = true;
                getErrorCollector().addErrorAndContinue(Message.create(
                        "Generated resource '" + stagedPath
                                + "' conflicts with a resource already produced during joint compilation"
                                + "; use mergeResource to combine them",
                        this));
                continue;
            }
            String aliasedJavacPath = findAliasedJavacResource(stagedPath, targetRoot, existingJavacFiles);
            if (aliasedJavacPath != null) {
                hasConflict = true;
                getErrorCollector().addErrorAndContinue(Message.create(
                        "Generated resource '" + stagedPath + "' conflicts with resource '" + aliasedJavacPath
                                + "' already produced during joint compilation",
                        this));
            }
        }
        if (hasConflict) {
            throw new MultipleCompilationErrorsException(getErrorCollector());
        }
    }

    private Path diskResourceRoot() {
        if (getConfiguration().isMemClassOutput()) {
            return null;
        }
        File targetDir = getConfiguration().getTargetDirectory();
        if (targetDir == null) {
            return null;
        }
        return JavacJavaCompiler.canonicalPathThroughExistingAncestor(targetDir.toPath());
    }

    private ExistingJavacFiles resolveExistingJavacDiskFiles(final Path targetRoot, final Set<String> writtenResources) {
        if (targetRoot == null) {
            return ExistingJavacFiles.EMPTY;
        }
        Map<Object, List<String>> byFileKey = new LinkedHashMap<>();
        List<Map.Entry<String, Path>> withoutFileKey = null;
        List<Map.Entry<String, Path>> allFiles = null;
        for (String javacPath : writtenResources) {
            try {
                Path resolved = targetRoot.resolve(javacPath).normalize();
                if (resolved.startsWith(targetRoot)) {
                    BasicFileAttributes attrs = readAttributesIfExists(resolved);
                    if (attrs != null) {
                        if (allFiles == null) {
                            allFiles = new ArrayList<>();
                        }
                        allFiles.add(Map.entry(javacPath, resolved));
                        Object fileKey = attrs.fileKey();
                        if (fileKey != null) {
                            byFileKey.computeIfAbsent(fileKey, k -> new ArrayList<>(1)).add(javacPath);
                        } else {
                            if (withoutFileKey == null) {
                                withoutFileKey = new ArrayList<>();
                            }
                            withoutFileKey.add(Map.entry(javacPath, resolved));
                        }
                    }
                }
            } catch (InvalidPathException ignored) {
                // Ignore non-filesystem paths
            }
        }
        if (allFiles == null) {
            return ExistingJavacFiles.EMPTY;
        }
        return new ExistingJavacFiles(byFileKey, withoutFileKey == null ? List.of() : withoutFileKey, allFiles);
    }

    private static String findAliasedJavacResource(final String stagedPath, final Path targetRoot,
            final ExistingJavacFiles existingJavacFiles) {
        if (targetRoot == null || existingJavacFiles.isEmpty()) {
            return null;
        }
        Path candidate;
        try {
            candidate = targetRoot.resolve(stagedPath).normalize();
        } catch (InvalidPathException e) {
            return null;
        }
        if (!candidate.startsWith(targetRoot)) {
            return null;
        }
        BasicFileAttributes attrs = readAttributesIfExists(candidate);
        if (attrs == null) {
            return null;
        }
        Object fileKey = attrs.fileKey();
        List<Map.Entry<String, Path>> fallback;
        if (fileKey != null) {
            List<String> matchingPaths = existingJavacFiles.byFileKey.get(fileKey);
            if (matchingPaths != null) {
                for (String recordedPath : matchingPaths) {
                    if (!recordedPath.equals(stagedPath)) {
                        return recordedPath;
                    }
                }
            }
            fallback = existingJavacFiles.withoutFileKey;
        } else {
            fallback = existingJavacFiles.allFiles;
        }
        for (Map.Entry<String, Path> entry : fallback) {
            if (entry.getKey().equals(stagedPath)) {
                continue;
            }
            try {
                if (Files.isSameFile(candidate, entry.getValue())) {
                    return entry.getKey();
                }
            } catch (IOException ignored) {
                // Ignore incomparable paths
            }
        }
        return null;
    }

    private static BasicFileAttributes readAttributesIfExists(final Path path) {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static final class ExistingJavacFiles {
        private static final ExistingJavacFiles EMPTY = new ExistingJavacFiles(Map.of(), List.of(), List.of());

        private final Map<Object, List<String>> byFileKey;
        private final List<Map.Entry<String, Path>> withoutFileKey;
        private final List<Map.Entry<String, Path>> allFiles;

        private ExistingJavacFiles(final Map<Object, List<String>> byFileKey,
                final List<Map.Entry<String, Path>> withoutFileKey,
                final List<Map.Entry<String, Path>> allFiles) {
            this.byFileKey = byFileKey;
            this.withoutFileKey = withoutFileKey;
            this.allFiles = allFiles;
        }

        private boolean isEmpty() {
            return allFiles.isEmpty();
        }
    }

    /**
     * Keeps generated Groovy classes in memory when {@link CompilerConfiguration#isMemClassOutput()}
     * is enabled. Otherwise writes them to the target directory.
     *
     * @param groovyClass the generated class
     * @throws IOException if the class file cannot be written
     */
    @Override
    protected void writeClassFile(final GroovyClass groovyClass) throws IOException {
        if (memClassBytes != null) {
            byte[] bytes = groovyClass.getBytes();
            if (bytes != null && bytes.length > 0) {
                String name = InMemoryJavaFileManager.resourceName(groovyClass.getName());
                memClassBytes.put(name, bytes.clone());
                warnIfShadowed(name);
            }
            return;
        }
        super.writeClassFile(groovyClass);
    }

    /**
     * Keeps generated resources in memory when {@link CompilerConfiguration#isMemClassOutput()}
     * is enabled (replacing any existing entry at the same path). Otherwise delegates to
     * {@link CompilationUnit#writeResource(CompilationResource)} to write to the target directory.
     *
     * @param resource the generated resource
     * @throws NullPointerException if {@code resource} is {@code null}
     * @throws IOException          if the resource cannot be written
     * @since 7.0.0
     */
    @Override
    @Incubating
    protected void writeResource(final CompilationResource resource) throws IOException {
        Objects.requireNonNull(resource, "resource");
        if (memClassBytes != null) {
            memClassBytes.put(resource.getPath(), resource.getBytes());
            return;
        }
        super.writeResource(resource);
    }

    private void addJavaOrGroovySource(final File file) {
        // module-info.java is a modular compilation unit (JLS §7.3). Routing it
        // to javac would put the joint compilation in single-module mode, where
        // the unnamed classpath (Groovy stubs and the runtime) is unreadable.
        // Groovy parses and emits module-info; javac compiles the sibling .java files.
        if (ModuleInfoNode.isModuleInfoSource(file)) {
            addSource(file);
        } else if (file.getName().endsWith(".java")) {
            addJavaSource(file);
        } else {
            addSource(file);
        }
    }

    private Map<String, FileStamp> snapshotTargetFiles() {
        File targetDir = this.configuration.getTargetDirectory();
        try {
            return snapshotFiles(targetDir);
        } catch (IOException e) {
            throw failIndexing(targetDir, e);
        }
    }

    private void indexWrittenTargetFiles(final Map<String, FileStamp> before) {
        File targetDir = this.configuration.getTargetDirectory();
        Map<String, FileStamp> after;
        try {
            after = snapshotFiles(targetDir);
        } catch (IOException e) {
            throw failIndexing(targetDir, e);
        }
        boolean indexClasses = getCompiledClasses().isEmpty();
        CompiledClassIndex index = getCompiledClasses();
        Set<String> explicitSnapshot;
        synchronized (javacWrittenResources) {
            explicitSnapshot = explicitJavaResources.isEmpty() ? Set.of() : new LinkedHashSet<>(explicitJavaResources);
        }
        Path targetRoot = explicitSnapshot.isEmpty() ? null : diskResourceRoot();
        ExistingJavacFiles explicitDiskFiles = explicitSnapshot.isEmpty()
                ? ExistingJavacFiles.EMPTY
                : resolveExistingJavacDiskFiles(targetRoot, explicitSnapshot);
        for (Map.Entry<String, FileStamp> entry : after.entrySet()) {
            String relative = entry.getKey();
            FileStamp previous = before.get(relative);
            if (previous == null || !previous.sameAs(entry.getValue())) {
                if (relative.endsWith(".class")) {
                    if (indexClasses) {
                        index.add(relative.substring(0, relative.length() - 6).replace('/', '.'));
                    }
                } else if (!(relative.length() >= 6 && relative.regionMatches(true, relative.length() - 6, ".class", 0, 6))) {
                    // If the custom compiler already explicitly recorded this exact disk file under
                    // its logical spelling, avoid adding a duplicate stale-case disk spelling from the scan.
                    if (explicitSnapshot.contains(relative)
                            || (!explicitDiskFiles.isEmpty()
                                    && findAliasedJavacResource(relative, targetRoot, explicitDiskFiles) != null)) {
                        continue;
                    }
                    recordJavacResource(relative);
                }
            }
        }
    }

    private Map<String, FileStamp> snapshotFiles(final File targetDir) throws IOException {
        Map<String, FileStamp> stamps = new LinkedHashMap<>();
        if (targetDir == null || !targetDir.isDirectory()) {
            return stamps;
        }
        Path root = targetDir.toPath();
        try (Stream<Path> paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile).forEach(path -> {
                String relative = root.relativize(path).toString().replace(File.separatorChar, '/');
                boolean isClassFile = relative.length() >= 6
                        && relative.regionMatches(true, relative.length() - 6, ".class", 0, 6);
                try {
                    stamps.put(relative, FileStamp.of(path, !isClassFile));
                } catch (NoSuchFileException ignored) {
                    // Ignore transient files removed concurrently during directory walk
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        return stamps;
    }

    private MultipleCompilationErrorsException failIndexing(final File targetDir, final IOException e) {
        String detail = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        getErrorCollector().addErrorAndContinue(Message.create(
                "Failed to index class files in " + targetDir + " for joint compilation: " + detail, this));
        return new MultipleCompilationErrorsException(getErrorCollector());
    }

    /**
     * Identity of a file used by the best-effort fallback scanner for custom {@link JavaCompiler}
     * implementations that write directly to the target directory without using
     * {@link JavacJavaCompiler}'s recording file manager. Non-class files also include a content
     * digest so same-size rewrites within one filesystem timestamp tick are detected.
     */
    private static final class FileStamp {
        private final long size;
        private final FileTime lastModified;
        private final Object fileKey;
        private final byte[] contentDigest;
        private final boolean hashFailed;

        private FileStamp(final long size, final FileTime lastModified, final Object fileKey,
                final byte[] contentDigest, final boolean hashFailed) {
            this.size = size;
            this.lastModified = lastModified;
            this.fileKey = fileKey;
            this.contentDigest = contentDigest;
            this.hashFailed = hashFailed;
        }

        static FileStamp of(final Path path, final boolean hashContent) throws IOException {
            BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
            byte[] digest = null;
            boolean failed = false;
            if (hashContent) {
                try {
                    digest = sha256(path);
                } catch (NoSuchFileException e) {
                    throw e;
                } catch (IOException ignored) {
                    // Best-effort scan: avoid aborting compilation on an unreadable file, but
                    // mark verification indeterminate so sameAs conservatively treats it as changed.
                    failed = true;
                }
            }
            return new FileStamp(attributes.size(), attributes.lastModifiedTime(), attributes.fileKey(), digest, failed);
        }

        private static byte[] sha256(final Path path) throws IOException {
            MessageDigest md;
            try {
                md = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 algorithm unavailable", e);
            }
            byte[] buffer = new byte[8192];
            try (InputStream in = Files.newInputStream(path)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    md.update(buffer, 0, read);
                }
            }
            return md.digest();
        }

        boolean sameAs(final FileStamp other) {
            if (hashFailed || other.hashFailed) {
                return false;
            }
            if (size != other.size || !lastModified.equals(other.lastModified)) {
                return false;
            }
            if (fileKey != null && other.fileKey != null && !fileKey.equals(other.fileKey)) {
                return false;
            }
            return Arrays.equals(contentDigest, other.contentDigest);
        }
    }

    private void addJavaSource(final File file) {
        javaSources.add(file.getAbsolutePath());
    }

    /**
     * Adds Groovy or Java sources from the supplied path strings.
     *
     * @param paths the source paths to add
     */
    @Override
    public void addSources(final String[] paths) {
        for (String path : paths) {
            addJavaOrGroovySource(new File(path));
        }
    }

    /**
     * Adds Groovy or Java sources from the supplied files.
     *
     * @param files the source files to add
     */
    @Override
    public void addSources(final File[] files) {
        for (File file : files) {
            addJavaOrGroovySource(file);
        }
    }

    /**
     * Returns the factory used to create the backing Java compiler.
     *
     * @return the Java compiler factory
     */
    public JavaCompilerFactory getCompilerFactory() {
        return compilerFactory;
    }

    /**
     * Sets the factory used to create the backing Java compiler.
     *
     * @param compilerFactory the Java compiler factory to use
     */
    public void setCompilerFactory(final JavaCompilerFactory compilerFactory) {
        this.compilerFactory = compilerFactory;
    }
}
