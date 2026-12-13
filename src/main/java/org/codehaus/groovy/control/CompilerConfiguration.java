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

import groovy.lang.Groovydoc;
import groovy.lang.Reference;
import groovy.transform.stc.ClassTag;
import org.apache.groovy.control.ModuleOptions;
import org.apache.groovy.lang.annotation.Incubating;
import org.apache.groovy.util.Maps;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.control.customizers.CompilationCustomizer;
import org.codehaus.groovy.control.io.NullWriter;
import org.codehaus.groovy.control.messages.WarningMessage;
import org.codehaus.groovy.vmplugin.JavaFeatureVersion;
import org.objectweb.asm.Opcodes;

import java.io.File;
import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.StringTokenizer;

import static org.apache.groovy.util.SystemUtil.getBooleanSafe;
import static org.apache.groovy.util.SystemUtil.getIntegerSafe;
import static org.apache.groovy.util.SystemUtil.getLongSafe;
import static org.apache.groovy.util.SystemUtil.getSystemPropertySafe;
import static org.codehaus.groovy.runtime.StringGroovyMethods.isAtLeast;

/**
 * Compilation control flags and coordination stuff.
 */
public class CompilerConfiguration {

    /** Optimization Option for enabling <code>invokedynamic</code> compilation. */
    public static final String INVOKEDYNAMIC = "indy";

    /** Optimization Option for enabling attaching groovydoc as AST node metadata. */
    public static final String GROOVYDOC = "groovydoc";

    /** Optimization Option for enabling attaching {@link Groovydoc} annotation. */
    public static final String RUNTIME_GROOVYDOC = "runtimeGroovydoc";

    /** Optimization Option for enabling parallel parsing. */
    public static final String PARALLEL_PARSE = "parallelParse";

    /**
     * Option for resolving a class of the default package that is on the class path, or on the source
     * path of the Groovy class loader, before the default imports in a compilation unit of the default
     * package, as a class of a named package is resolved for a compilation unit of the same package.
     * Enabled by default. Disable it, or set the system property {@code groovy.resolve.default.package.first}
     * to {@code false}, where a class or script next to a script, named like a default-import type such as
     * {@code Node} or {@code Timer}, must not take the place of that type.
     * Stored in {@link #getOptimizationOptions()} for consistency with other compiler feature flags.
     *
     * @since 7.0.0
     */
    public static final String DEFAULT_PACKAGE_FIRST = "defaultPackageFirst";

    /**
     * Option for including the {@code .groovy} sources on the source path of the Groovy class loader in the lookup
     * that {@link #DEFAULT_PACKAGE_FIRST} enables, which then also takes in the classes the class loader has
     * already compiled or loaded. Enabled by default, and ignored when {@link #DEFAULT_PACKAGE_FIRST} is disabled.
     * Disable it, or set the system property {@code groovy.resolve.default.package.sources} to {@code false}, to
     * look up only the {@code .class} files of the default package before the default imports; a source of the
     * default package is then still found, but only after them, as before 7.0.
     * Stored in {@link #getOptimizationOptions()} for consistency with other compiler feature flags.
     *
     * @since 7.0.0
     */
    public static final String DEFAULT_PACKAGE_SOURCES = "defaultPackageSources";

    /**
     * Option for enabling ANTLR parser error recovery on the Parrot parser.
     * <p>
     * Disabled by default. When enabled (typically for IDE editing), the parser
     * resynchronizes after recognition errors so multiple diagnostics can be
     * collected in one pass instead of failing fast on the first error.
     * Stored in {@link #getOptimizationOptions()} for consistency with other
     * compiler feature flags (e.g. {@link #GROOVYDOC}).
     * </p>
     *
     * @see #isErrorRecoveryEnabled()
     * @since 6.0.0
     */
    @Incubating
    public static final String ERROR_RECOVERY = "errorRecovery";

    /**
     * Option for reporting, when a class is generated, what statically compiled
     * code accesses in another run-time package, which is the package name and
     * the class loader.
     * <p>
     * A {@code GroovyClassLoader} defines each compilation in memory
     * with a class loader of its own. A protected or package-private constructor,
     * method or field of a class of another compilation, or of a precompiled
     * class, is therefore out of reach of the JVM even with the same package name,
     * apart from what a subclass can do with a protected member. Such code fails
     * at run time with {@code IllegalAccessError}.
     * <p>
     * Disabled by default, except that {@code GroovyShell} enables it
     * for the class loader it creates unless this option is set. It has no effect
     * on code compiled to class files, or on dynamic and {@code @TypeChecked} code,
     * which reach such members through the meta-class. Set it through
     * {@link #getOptimizationOptions()} or the {@code groovy.runtime.package.check}
     * system property.
     *
     * @since 6.0.1
     */
    @Incubating
    public static final String RUNTIME_PACKAGE_CHECK = "runtimePackageCheck";

    /** Joint Compilation Option for enabling generating stubs in memory. */
    public static final String MEM_STUB = "memStub";

    /**
     * Joint compilation option for keeping javac {@code CLASS_OUTPUT} in memory.
     * <p>
     * Honored only together with {@link #MEM_STUB}. Setting this option without
     * {@code memStub} fails the compile. When both are {@link Boolean#TRUE},
     * joint compilation does not require {@code stubDir} or a filesystem
     * target directory: javac class bytes stay on the heap and Groovy resolves
     * them from the compilation class loader. When this option is absent or
     * not {@code Boolean.TRUE}, class files are written to the target directory
     * as before (the default for Ant and Gradle joint builds).
     * <p>
     * Only the default javac joint compiler implements this option. Each
     * compilation unit publishes on the loader it is given. A later unit
     * does not see those bytes unless the loader came from
     * {@code MemClassOutputPublication} and the earlier output was published
     * to it. Java sources in that later unit then resolve the classes on
     * javac's classpath. {@code memStub} and this option are both read at
     * the start of each compile. The publication does not append a URL to
     * the long-lived parent,
     * and the parent does not define the compiled classes. A class a loader
     * has already defined is not replaced.
     * {@code getResource} is parent-first and then searches URLs in insertion
     * order, so a parent loader or an earlier classpath entry hides these
     * bytes. Annotation processing is disabled unless the joint options
     * request a processor.
     * <p>
     * The {@code groovy.mem.stub} system property enables {@link #MEM_STUB} only.
     * It does not enable in-memory class output.
     *
     * @see #MEM_STUB
     * @see #isMemClassOutput()
     * @since 7.0.0
     */
    public static final String MEM_CLASS_OUTPUT = "memClassOutput";

    /**
     * System-property name for the GEP-27 incubating option that automatically packs provably-safe
     * closures (hoisting their bodies to a shared adapter instead of a class): under
     * {@code @CompileStatic}, those the type checker resolved without a delegate; under dynamic
     * compilation, those whose body has no free name (no implicit-{@code this} call and no name
     * other than a parameter or local variable), which no delegate can affect.
     * Incubating: this switch may change or be removed until the feature graduates.
     */
    @Incubating
    public static final String CLOSURE_PACKING = "groovy.target.closure.pack";

    /**
     * System-property name for the GEP-27 incubating option that, on the {@link #CLOSURE_PACKING}
     * path, reports (as compiler warnings) each closure that could not be packed and why.
     */
    @Incubating
    public static final String CLOSURE_PACKING_REPORT = "groovy.target.closure.pack.report";

    /**
     * System-property name for the GEP-27 incubating option that hoists eligible SAM lambdas to a
     * metafactory method instead of generating a per-lambda class.
     */
    @Incubating
    public static final String LAMBDA_HOISTING = "groovy.target.lambda.hoist";

    /**
     * System-property name for the incubating option that compiles a {@code @CompileStatic} lambda passed for a
     * parameter declared with a type parameter, such as {@code E} of {@code List.add(E)}, for the functional
     * interface the call binds the type parameter to, instead of as a closure. Callers can tell the difference:
     * the value is an instance of the interface only, so dynamic code can no longer call it as a closure. A method
     * reference in such a parameter is compiled for the interface whether or not the option is set.
     * <p>
     * The option is read from the system properties of the compiling JVM whenever such a call is type checked;
     * there is no {@code CompilerConfiguration} setting for it.
     * Incubating: this switch may change or be removed until the feature graduates.
     *
     * @since 7.0.0
     */
    @Incubating
    public static final String LAMBDA_TYPE_ARGUMENT = "groovy.target.lambda.typearg";

    /**
     * System-property name for the incubating option that converts a {@code @CompileStatic} closure literal
     * to the functional interface it is passed, assigned, returned or cast to with a class generated at
     * compile time, instead of a {@code java.lang.reflect.Proxy} created at run time. The generated class
     * behaves as the proxy does, apart from the differences the invokedynamic chapter of the Groovy
     * documentation lists, along with the conversions that still happen at run time. Among them: where the
     * generated class calls the {@code doCall} method of the closure directly, a metaclass that intercepts
     * {@code doCall} is not consulted; and a converted value serializes as an instance of the generated
     * class, so values serialized with this option may not deserialize once the generated class changes.
     * <p>
     * Like {@link #CLOSURE_PACKING}, the option is read from the system properties of the compiling JVM
     * whenever a closure is compiled; there is no {@code CompilerConfiguration} setting for it.
     * Incubating: this switch may change or be removed until the feature graduates.
     *
     * @since 7.0.0
     */
    @Incubating
    public static final String CLOSURE_SAM_CONVERSION = "groovy.target.closure.sam";

    /** Historical bytecode level {@code "1.4"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK4 = "1.4";
    /** Historical bytecode level {@code "1.5"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK5 = "1.5";
    /** Historical bytecode level {@code "1.6"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK6 = "1.6";
    /** Historical bytecode level {@code "1.7"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK7 = "1.7";
    /** Historical bytecode level {@code "1.8"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK8 = "1.8";
    /** Historical bytecode level {@code "9"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK9 =   "9";
    /** Historical bytecode level {@code "10"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK10 = "10";
    /** Historical bytecode level {@code "11"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK11 = "11";
    /** Historical bytecode level {@code "12"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK12 = "12";
    /** Historical bytecode level {@code "13"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK13 = "13";
    /** Historical bytecode level {@code "14"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK14 = "14";
    /** Historical bytecode level {@code "15"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK15 = "15";
    /** Historical bytecode level {@code "16"}. Not an accepted compilation target; accepted levels are 17 through 28. */
    @Deprecated public static final String JDK16 = "16";
    /** This (<code>"17"</code>) is the value for targetBytecode to compile for a JDK 17. */
    public static final String JDK17 = "17";
    /** This (<code>"18"</code>) is the value for targetBytecode to compile for a JDK 18. */
    public static final String JDK18 = "18";
    /** This (<code>"19"</code>) is the value for targetBytecode to compile for a JDK 19. */
    public static final String JDK19 = "19";
    /** This (<code>"20"</code>) is the value for targetBytecode to compile for a JDK 20. */
    public static final String JDK20 = "20";
    /** This (<code>"21"</code>) is the value for targetBytecode to compile for a JDK 21. */
    public static final String JDK21 = "21";
    /** This (<code>"22"</code>) is the value for targetBytecode to compile for a JDK 22. */
    public static final String JDK22 = "22";
    /** This (<code>"23"</code>) is the value for targetBytecode to compile for a JDK 23. */
    public static final String JDK23 = "23";
    /** This (<code>"24"</code>) is the value for targetBytecode to compile for a JDK 24. */
    public static final String JDK24 = "24";
    /** This (<code>"25"</code>) is the value for targetBytecode to compile for a JDK 25. */
    public static final String JDK25 = "25";
    /** This (<code>"26"</code>) is the value for targetBytecode to compile for a JDK 26. */
    public static final String JDK26 = "26";
    /** This (<code>"27"</code>) is the value for targetBytecode to compile for a JDK 27. */
    public static final String JDK27 = "27";
    /** This (<code>"28"</code>) is the value for targetBytecode to compile for a JDK 28. */
    public static final String JDK28 = "28";

    /**
     * JDK version to bytecode version mapping.
     */
    public static final Map<String, Integer> JDK_TO_BYTECODE_VERSION_MAP = Maps.of(
            JDK17, Opcodes.V17,
            JDK18, Opcodes.V18,
            JDK19, Opcodes.V19,
            JDK20, Opcodes.V20,
            JDK21, Opcodes.V21,
            JDK22, Opcodes.V22,
            JDK23, Opcodes.V23,
            JDK24, Opcodes.V24,
            JDK25, Opcodes.V25,
            JDK26, Opcodes.V26,
            JDK27, Opcodes.V27,
            JDK28, Opcodes.V28
    );

    /**
     * Target bytecode selected when none is configured.
     * This is the running JVM's feature version when that version is a key of
     * {@link #JDK_TO_BYTECODE_VERSION_MAP}, and {@link #JDK17} otherwise.
     */
    public static final String DEFAULT_TARGET_BYTECODE = defaultTargetBytecode();

    /**
     * The valid targetBytecode values.
     */
    public static final String[] ALLOWED_JDKS = JDK_TO_BYTECODE_VERSION_MAP.keySet().toArray(new String[0]);

    /**
     * The ASM API version used when loading/parsing classes and generating proxy adapter classes.
     */
    public static final int ASM_API_VERSION = Opcodes.ASM9;

    /**
     * The default source encoding.
     */
    public static final String DEFAULT_SOURCE_ENCODING = "UTF-8";

    /**
     * The default number of non-fatal errors tolerated before compilation is aborted.
     *
     * @see #setTolerance(int)
     * @since 6.0.0
     */
    public static final int DEFAULT_TOLERANCE = 10;

    /**
     *  A convenience for getting a default configuration.  Do not modify it!
     *  See {@link #CompilerConfiguration(Properties)} for an example on how to
     *  make a suitable copy to modify.  But if you're really starting from a
     *  default context, then you probably just want <code>new CompilerConfiguration()</code>.
     */
    public static final CompilerConfiguration DEFAULT = new CompilerConfiguration() {
        @Override
        public List<String> getClasspath() {
            return Collections.unmodifiableList(super.getClasspath());
        }

        @Override
        public List<String> getModulePath() {
            return Collections.unmodifiableList(super.getModulePath());
        }

        @Override
        public List<String> getUpgradeModulePath() {
            return Collections.unmodifiableList(super.getUpgradeModulePath());
        }

        @Override
        public List<String> getAddModules() {
            return Collections.unmodifiableList(super.getAddModules());
        }

        @Override
        public List<String> getLimitModules() {
            return Collections.unmodifiableList(super.getLimitModules());
        }

        @Override
        public List<String> getAddReads() {
            return Collections.unmodifiableList(super.getAddReads());
        }

        @Override
        public List<String> getAddExports() {
            return Collections.unmodifiableList(super.getAddExports());
        }

        @Override
        public List<CompilationCustomizer> getCompilationCustomizers() {
            return Collections.unmodifiableList(super.getCompilationCustomizers());
        }

        @Override
        public Set<String> getDisabledGlobalASTTransformations() {
            Set<String> disabled = super.getDisabledGlobalASTTransformations();
            return disabled != null ? Collections.unmodifiableSet(disabled) : null;
        }

        @Override
        public Map<String, Object> getJointCompilationOptions() {
            Map<String, Object> options = super.getJointCompilationOptions();
            return options != null ? Collections.unmodifiableMap(options) : null;
        }

        @Override
        public Map<String, Boolean> getOptimizationOptions() {
            return Collections.unmodifiableMap(super.getOptimizationOptions());
        }

        @Override
        public Set<String> getScriptExtensions() {
            return Collections.unmodifiableSet(super.getScriptExtensions());
        }

        @Override
        public void setClassTagPreemptionDisabled(final boolean classTagPreemptionDisabled) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setBytecodePostprocessor(final BytecodeProcessor bytecodePostprocessor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setClasspath(final String classpath) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setClasspathList(final List<String> parts) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setModulePath(final String modulePath) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setModulePathList(final List<String> parts) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setUpgradeModulePath(final String upgradeModulePath) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setUpgradeModulePathList(final List<String> parts) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setModuleVersion(final String moduleVersion) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setAddModules(final List<String> addModules) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setLimitModules(final List<String> limitModules) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setAddReads(final List<String> addReads) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setAddExports(final List<String> addExports) {
            throw new UnsupportedOperationException();
        }

        @Override
        public CompilerConfiguration addCompilationCustomizers(final CompilationCustomizer... customizers) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setDebug(final boolean debug) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setDefaultScriptExtension(final String defaultScriptExtension) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setDisabledGlobalASTTransformations(final Set<String> disabledGlobalASTTransformations) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setForInPerIterationCaptureEnabled(final boolean forInPerIterationCapture) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setJointCompilationOptions(final Map<String, Object> options) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setMinimumRecompilationInterval(final int time) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setOptimizationOptions(final Map<String, Boolean> options) {
            throw new UnsupportedOperationException();
        }

        @Override
        @Deprecated
        public void setOutput(final PrintWriter output) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setParameters(final boolean parameters) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setPluginFactory(final ParserPluginFactory pluginFactory) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setPreviewFeatures(final boolean previewFeatures) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setRecompileGroovySource(final boolean recompile) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setScriptBaseClass(final String scriptBaseClass) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setScriptExtensions(final Set<String> scriptExtensions) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setSourceEncoding(final String encoding) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setTargetBytecode(final String version) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setTargetDirectory(final File directory) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setErrorFormat(final ErrorFormat errorFormat) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setTargetPhase(final int targetPhase) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setTargetPhase(final CompilePhase targetPhase) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setTargetDirectory(final String directory) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setTolerance(final int tolerance) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setVerbose(final boolean verbose) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setWarningLevel(final int level) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setLogClassgen(boolean logClassgen) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setLogClassgenStackTraceMaxDepth(int logClassgenStackTraceMaxDepth) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setFrameComputationMaxBytes(final int maxBytes) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void setFrameComputationMaxOperations(final long maxOperations) {
            throw new UnsupportedOperationException();
        }
    };

    /**
     * See {@link WarningMessage} for levels.
     */
    private int warningLevel;

    /**
     * Encoding for source files.
     */
    private String sourceEncoding;

    /**
     * The <code>PrintWriter</code> does nothing.
     */
    private PrintWriter output;

    /**
     * Directory into which to write classes.
     */
    private File targetDirectory;

    /**
     * Classpath for use during compilation.
     */
    private List<String> classpath;

    /**
     * Application module path ({@code --module-path} / {@code -p}) for JPMS compilation (JEP 261).
     */
    private List<String> modulePath;

    /**
     * Upgrade module path ({@code --upgrade-module-path}) for JPMS compilation (JEP 261).
     */
    private List<String> upgradeModulePath;

    /**
     * Optional version recorded on a compiled module descriptor ({@code --module-version}, JEP 261).
     */
    private String moduleVersion;

    /**
     * Additional root modules ({@code --add-modules}, JEP 261).
     */
    private List<String> addModules;

    /**
     * Observable module universe restriction ({@code --limit-modules}, JEP 261).
     */
    private List<String> limitModules;

    /**
     * Additional compile-time readability edges ({@code --add-reads}, JEP 261).
     */
    private List<String> addReads;

    /**
     * Additional compile-time package exports ({@code --add-exports}, JEP 261 / JEP 396 / JEP 403).
     */
    private List<String> addExports;

    /**
     * If true, the compiler should produce action information.
     */
    private boolean verbose;

    /**
     * If true, debugging code should be activated.
     */
    private boolean debug;

    /**
     * If true, generates metadata for reflection on method parameters.
     */
    private boolean parameters;

    /**
     * The number of non-fatal errors to allow before bailing.
     */
    private int tolerance;

    /**
     * Base class name for scripts (must derive from Script).
     */
    private String scriptBaseClass;

    private ParserPluginFactory pluginFactory;

    /**
     * Extension used to find a groovy file.
     */
    private String defaultScriptExtension;

    /**
     * Extensions used to find a groovy files.
     */
    private Set<String> scriptExtensions = new LinkedHashSet<>();

    /**
     * Global consumer opt-out for {@link ClassTag @ClassTag} preemption under
     * static compilation (GROOVY-12115). Preemption is declared by the API author
     * ({@code @ClassTag(preempt=true)}) and contained to the declaring class; setting this flag
     * lets the consuming build veto every preemptive upgrade anyway. Additive injection (supplying
     * an otherwise-mandatory token, such as for {@code asChecked}) is never gated by this flag.
     * Seeded from the {@code groovy.classtag.preemption.disable} system property; false (the
     * default) honours declared intent.
     */
    private boolean classTagPreemptionDisabled = getBooleanSafe("groovy.classtag.preemption.disable");

    /**
     * If set to true recompilation is enabled.
     */
    private boolean recompileGroovySource;

    /**
     * The minimum of time after a script can be recompiled.
     */
    private int minimumRecompilationInterval;

    /**
     * The bytecode version target.
     */
    private String targetBytecode;

    /**
     * Whether the bytecode version has preview features enabled (JEP 12).
     */
    private boolean previewFeatures;

    /**
     * Whether logging class generation is enabled
     */
    private boolean logClassgen;

    /**
     * sets logging class generation stack trace max depth
     */
    private int logClassgenStackTraceMaxDepth;

    /**
     * The maximum number of bytes ASM may allocate computing the stack map frames of one method.
     */
    private int frameComputationMaxBytes;

    /**
     * The maximum number of operations ASM may perform computing the stack map frames of one method.
     */
    private long frameComputationMaxOperations;

    /**
     * Options for joint compilation (null by default == no joint compilation).
     */
    private Map<String, Object> jointCompilationOptions;

    /**
     * Options for optimizations (empty map by default).
     */
    private Map<String, Boolean> optimizationOptions;

    /**
     * Language-compatibility flag (GROOVY-11792): when {@code true} (the default),
     * for-in loop variables shared with closures, lambdas, or anonymous inner
     * classes receive a fresh {@link Reference} each iteration.
     * Classic {@code for} / {@code while} loops are unaffected. Independent of
     * {@link #getOptimizationOptions()} (including {@code "all"} → false).
     *
     * @see #isForInPerIterationCaptureEnabled()
     * @see #setForInPerIterationCaptureEnabled(boolean)
     */
    private boolean forInPerIterationCapture = true;

    /**
     * The target compile phase: the last phase to be processed when
     * {@link CompilationUnit#compile()} is called without an explicit phase.
     * Defaults to {@link Phases#ALL}.
     * <p>
     * {@link Phases#CLASS_GENERATION} gives a check-only compilation: every check runs,
     * but the class files are never written, because that happens in {@link Phases#OUTPUT}.
     * This is what {@code groovyc --check} selects.
     * <p>
     * Earlier phases stop sooner and so report fewer errors. {@link Phases#INSTRUCTION_SELECTION}
     * reports parse, resolution, and static type-checking errors, but not those raised
     * during class verification or bytecode generation.
     */
    private int targetPhase = Phases.ALL;

    /**
     * How compilation errors and warnings are rendered (GROOVY-12312).
     * Defaults to {@link ErrorFormat#FULL}.
     */
    private ErrorFormat errorFormat = ErrorFormat.FULL;

    private final List<CompilationCustomizer> compilationCustomizers = new LinkedList<>();

    /**
     * Global AST transformations which should not be loaded even if defined in
     * <tt>META-INF/services/org.codehaus.groovy.transform.ASTTransformation</tt>
     * files. By default, none are disabled.
     */
    private Set<String> disabledGlobalASTTransformations;

    private BytecodeProcessor bytecodePostprocessor;

    /**
     * Sets the compiler flags/settings to default values.
     *
     * The following system properties are referenced when setting the configuration:
     * <blockquote>
     * <table summary="Groovy Compiler Configuration Properties">
     *   <tr><th>Property Key</th><th>Related Property Getter</th></tr>
     *   <tr><td><code>groovy.source.encoding</code> (defaulting to <code>file.encoding</code>)</td><td>{@link #getSourceEncoding}</td></tr>
     *   <tr><td><code>groovy.target.bytecode</code></td><td>{@link #getTargetBytecode}</td></tr>
     *   <tr><td><code>groovy.target.directory</code></td><td>{@link #getTargetDirectory}</td></tr>
     *   <tr><td><code>groovy.parameters</code></td><td>{@link #getParameters()}</td></tr>
     *   <tr><td><code>groovy.preview.features</code></td><td>{@link #isPreviewFeatures}</td></tr>
     *   <tr><td><code>groovy.default.scriptExtension</code></td><td>{@link #getDefaultScriptExtension}</td></tr>
     *   <tr><td><code>groovy.frame.computation.max.bytes</code></td><td>{@link #getFrameComputationMaxBytes}</td></tr>
     *   <tr><td><code>groovy.frame.computation.max.operations</code></td><td>{@link #getFrameComputationMaxOperations}</td></tr>
     * </table>
     * </blockquote>
     *
     * The following system properties are referenced when setting the configuration optimization options:
     * <blockquote>
     * <table summary="Groovy Compiler Optimization Properties">
     *   <tr><th>Property Key</th><th>Related Property Getter</th></tr>
     *   <tr><td><code>groovy.target.indy</code></td><td>{@link #getOptimizationOptions}</td></tr>
     *   <tr><td><code>groovy.parallel.parse</code></td><td>{@link #getOptimizationOptions}</td></tr>
     *   <tr><td><code>groovy.attach.groovydoc</code></td><td>{@link #getOptimizationOptions}</td></tr>
     *   <tr><td><code>groovy.attach.runtime.groovydoc</code></td><td>{@link #getOptimizationOptions}</td></tr>
     *   <tr><td><code>groovy.parser.error.recovery</code></td><td>{@link #getOptimizationOptions} / {@link #isErrorRecoveryEnabled}</td></tr>
     *   <tr><td><code>groovy.runtime.package.check</code></td><td>{@link #getOptimizationOptions}</td></tr>
     *   <tr><td><code>groovy.resolve.default.package.first</code></td><td>{@link #getOptimizationOptions}</td></tr>
     *   <tr><td><code>groovy.resolve.default.package.sources</code></td><td>{@link #getOptimizationOptions}</td></tr>
     * </table>
     * </blockquote>
     * Additional language-compatibility system properties (not optimization options):
     * <blockquote>
     * <table summary="Groovy Language Compatibility Properties">
     *   <tr><th>Property Key</th><th>Related Property Getter</th></tr>
     *   <tr><td><code>groovy.forin.per.iteration.capture</code></td><td>{@link #isForInPerIterationCaptureEnabled}</td></tr>
     * </table>
     * </blockquote>
     */
    public CompilerConfiguration() {
        classpath = new LinkedList<>();
        modulePath = new LinkedList<>();
        upgradeModulePath = new LinkedList<>();
        addModules = new LinkedList<>();
        limitModules = new LinkedList<>();
        addReads = new LinkedList<>();
        addExports = new LinkedList<>();

        tolerance = DEFAULT_TOLERANCE;
        minimumRecompilationInterval = 100;
        warningLevel = WarningMessage.LIKELY_ERRORS;
        parameters = getBooleanSafe("groovy.parameters");
        previewFeatures = getBooleanSafe("groovy.preview.features");
        logClassgen = getBooleanSafe("groovy.log.classgen");
        logClassgenStackTraceMaxDepth = getIntegerSafe("groovy.log.classgen.stacktrace.max.depth", 0);
        frameComputationMaxBytes = getIntegerSafe("groovy.frame.computation.max.bytes", Integer.MAX_VALUE);
        if (frameComputationMaxBytes < 1) frameComputationMaxBytes = Integer.MAX_VALUE;
        frameComputationMaxOperations = getLongSafe("groovy.frame.computation.max.operations", Long.MAX_VALUE);
        if (frameComputationMaxOperations < 1) frameComputationMaxOperations = Long.MAX_VALUE;
        sourceEncoding = getSystemPropertySafe("groovy.source.encoding",
                getSystemPropertySafe("file.encoding", DEFAULT_SOURCE_ENCODING));
        setTargetDirectorySafe(getSystemPropertySafe("groovy.target.directory"));
        setTargetBytecodeIfValid(getSystemPropertySafe("groovy.target.bytecode", DEFAULT_TARGET_BYTECODE));
        defaultScriptExtension = getSystemPropertySafe("groovy.default.scriptExtension", ".groovy");
        forInPerIterationCapture = getBooleanSafe("groovy.forin.per.iteration.capture", true);

        optimizationOptions = new HashMap<>(5);
        handleOptimizationOption(INVOKEDYNAMIC, getSystemPropertySafe("groovy.target.indy", "true"));
        handleOptimizationOption(GROOVYDOC, getSystemPropertySafe("groovy.attach.groovydoc"));
        handleOptimizationOption(RUNTIME_GROOVYDOC, getSystemPropertySafe("groovy.attach.runtime.groovydoc"));
        handleOptimizationOption(PARALLEL_PARSE, getSystemPropertySafe("groovy.parallel.parse", "true"));
        handleOptimizationOption(ERROR_RECOVERY, getSystemPropertySafe("groovy.parser.error.recovery"));
        handleOptimizationOption(RUNTIME_PACKAGE_CHECK, getSystemPropertySafe("groovy.runtime.package.check"));
        handleOptimizationOption(DEFAULT_PACKAGE_FIRST, getSystemPropertySafe("groovy.resolve.default.package.first"));
        handleOptimizationOption(DEFAULT_PACKAGE_SOURCES, getSystemPropertySafe("groovy.resolve.default.package.sources"));

        if (getBooleanSafe("groovy.mem.stub")) {
            jointCompilationOptions = new HashMap<>(2);
            jointCompilationOptions.put(MEM_STUB, Boolean.TRUE);
        }
    }

    private void handleOptimizationOption(String key, String val) {
        if (val != null) optimizationOptions.put(key, Boolean.valueOf(val));
    }

    /**
     * Copy constructor. Use this if you have a mostly correct configuration
     * for your compilation but you want to make a some changes programmatically.
     * An important reason to prefer this approach is that your code will most
     * likely be forward compatible with future changes to this configuration API.
     * <p>
     * An example of this copy constructor at work:
     * <blockquote><pre>
     * // In all likelihood there is already a configuration in your code's context
     * // for you to copy, but for the sake of this example we'll use the global default.
     * CompilerConfiguration myConfiguration = new CompilerConfiguration(CompilerConfiguration.DEFAULT);
     * myConfiguration.setDebug(true);
     * </pre></blockquote>
     * <p>
     * The supplied configuration's {@link #getCompilationCustomizers() compilation customizers}
     * are copied along with everything else. Prior to Groovy 6, they were not; code which copies a
     * configuration and then adds its own customizers will now see the copied ones as well as its
     * own. Use {@link #CompilerConfiguration(CompilerConfiguration, boolean)} with {@code false} if
     * you want only your own.
     *
     * @param configuration The configuration to copy.
     */
    public CompilerConfiguration(final CompilerConfiguration configuration) {
        this(configuration, true);
    }

    /**
     * Copy constructor which optionally omits the supplied configuration's
     * {@link #getCompilationCustomizers() compilation customizers}.
     * <p>
     * Pass {@code false} when deriving a configuration for a <em>nested</em> compilation, such as
     * compiling a synthetic class node or a DSL script encountered while compiling something else.
     * A customizer is registered for a particular compilation and commonly assumes its source units
     * and class nodes, so applying one to a nested compilation may misbehave or fail outright.
     *
     * @param configuration The configuration to copy.
     * @param copyCustomizers whether to also copy the compilation customizers
     * @since 6.0.0
     */
    public CompilerConfiguration(final CompilerConfiguration configuration, final boolean copyCustomizers) {
        setWarningLevel(configuration.getWarningLevel());
        setTargetDirectory(configuration.getTargetDirectory());
        setClasspathList(configuration.getClasspath());
        setModulePathList(configuration.getModulePath());
        setUpgradeModulePathList(configuration.getUpgradeModulePath());
        setModuleVersion(configuration.getModuleVersion());
        setAddModules(configuration.getAddModules());
        setLimitModules(configuration.getLimitModules());
        setAddReads(configuration.getAddReads());
        setAddExports(configuration.getAddExports());
        setVerbose(configuration.getVerbose());
        setDebug(configuration.getDebug());
        setParameters(configuration.getParameters());
        setTolerance(configuration.getTolerance());
        setScriptBaseClass(configuration.getScriptBaseClass());
        setRecompileGroovySource(configuration.getRecompileGroovySource());
        setMinimumRecompilationInterval(configuration.getMinimumRecompilationInterval());
        setTargetBytecode(configuration.getTargetBytecode());
        setTargetPhase(configuration.getTargetPhase());
        setErrorFormat(configuration.getErrorFormat());
        setPreviewFeatures(configuration.isPreviewFeatures());
        setLogClassgen(configuration.isLogClassgen());
        setLogClassgenStackTraceMaxDepth(configuration.getLogClassgenStackTraceMaxDepth());
        setFrameComputationMaxBytes(configuration.getFrameComputationMaxBytes());
        setFrameComputationMaxOperations(configuration.getFrameComputationMaxOperations());
        setDefaultScriptExtension(configuration.getDefaultScriptExtension());
        setSourceEncoding(configuration.getSourceEncoding());
        setPluginFactory(configuration.getPluginFactory());
        setDisabledGlobalASTTransformations(configuration.getDisabledGlobalASTTransformations());
        setScriptExtensions(new LinkedHashSet<>(configuration.getScriptExtensions()));
        setClassTagPreemptionDisabled(configuration.isClassTagPreemptionDisabled());
        setOptimizationOptions(new HashMap<>(configuration.getOptimizationOptions()));
        setForInPerIterationCaptureEnabled(configuration.isForInPerIterationCaptureEnabled());
        setBytecodePostprocessor(configuration.getBytecodePostprocessor());

        Map<String, Object> jointCompilationOptions = configuration.getJointCompilationOptions();
        setJointCompilationOptions(null != jointCompilationOptions ? new HashMap<>(jointCompilationOptions) : jointCompilationOptions);

        if (copyCustomizers) {
            compilationCustomizers.addAll(configuration.getCompilationCustomizers());
        }
    }

    /**
     * Sets the configuration flags/settings according to values from the supplied {@code Properties} instance
     * or if not found, supplying a default value.
     *
     * Note that unlike {@link #CompilerConfiguration()}, the "defaults" here do <em>not</em> in general
     * include checking the settings in {@link System#getProperties()}.
     * If you want to set a few flags but keep Groovy's default
     * configuration behavior then be sure to make your settings in
     * a {@code Properties} object that is backed by <code>System.getProperties()</code> (which
     * is done using this constructor). That might be done like this:
     * <blockquote><pre>
     * Properties myProperties = new Properties(System.getProperties());
     * myProperties.setProperty("groovy.output.debug", "true");
     * myConfiguration = new CompilerConfiguration(myProperties);
     * </pre></blockquote>
     * And you also have to contend with a possible {@code SecurityException} when
     * getting the system properties (See {@link System#getProperties()}).
     * A safer approach would be to copy a default
     * {@code CompilerConfiguration} and make your changes there using the setter:
     * <blockquote><pre>
     * // In all likelihood there is already a configuration for you to copy,
     * // but for the sake of this example we'll use the global default.
     * CompilerConfiguration myConfiguration = new CompilerConfiguration(CompilerConfiguration.DEFAULT);
     * myConfiguration.setDebug(true);
     * </pre></blockquote>
     *
     * The following properties are referenced when setting the configuration:
     *
     * <blockquote>
     * <table summary="Groovy Compiler Configuration Properties">
     *   <tr><th>Property Key</th><th>Related Property Getter</th></tr>
     *   <tr><td><code>groovy.warnings</code></td><td>{@link #getWarningLevel}</td></tr>
     *   <tr><td><code>groovy.source.encoding</code> (defaulting to <code>file.encoding</code>)</td><td>{@link #getSourceEncoding}</td></tr>
     *   <tr><td><code>groovy.target.directory</code></td><td>{@link #getTargetDirectory}</td></tr>
     *   <tr><td><code>groovy.target.bytecode</code></td><td>{@link #getTargetBytecode}</td></tr>
     *   <tr><td><code>groovy.parameters</code></td><td>{@link #getParameters()}</td></tr>
     *   <tr><td><code>groovy.preview.features</code></td><td>{@link #isPreviewFeatures}</td></tr>
     *   <tr><td><code>groovy.classpath</code></td><td>{@link #getClasspath}</td></tr>
     *   <tr><td><code>groovy.output.verbose</code></td><td>{@link #getVerbose}</td></tr>
     *   <tr><td><code>groovy.output.debug</code></td><td>{@link #getDebug}</td></tr>
     *   <tr><td><code>groovy.errors.tolerance</code></td><td>{@link #getTolerance}</td></tr>
     *   <tr><td><code>groovy.default.scriptExtension</code></td><td>{@link #getDefaultScriptExtension}</td></tr>
     *   <tr><td><code>groovy.script.base</code></td><td>{@link #getScriptBaseClass}</td></tr>
     *   <tr><td><code>groovy.recompile</code></td><td>{@link #getRecompileGroovySource}</td></tr>
     *   <tr><td><code>groovy.recompile.minimumInterval</code></td><td>{@link #getMinimumRecompilationInterval}</td></tr>
     *   <tr><td><code>groovy.disabled.global.ast.transformations</code></td><td>{@link #getDisabledGlobalASTTransformations}</td></tr>
     *   <tr><td><code>groovy.forin.per.iteration.capture</code></td><td>{@link #isForInPerIterationCaptureEnabled}</td></tr>
     *   <tr><td><code>groovy.frame.computation.max.bytes</code></td><td>{@link #getFrameComputationMaxBytes}</td></tr>
     *   <tr><td><code>groovy.frame.computation.max.operations</code></td><td>{@link #getFrameComputationMaxOperations}</td></tr>
     * </table>
     * </blockquote>
     *
     * @param configuration The properties to get flag values from.
     */
    public CompilerConfiguration(final Properties configuration) throws ConfigurationException {
        this();
        configure(configuration);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 1.5+ compatible
     * bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 1.5+
     */
    @Deprecated
    public static boolean isPostJDK5(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK5);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 1.7+ compatible
     * bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 1.7+
     */
    @Deprecated
    public static boolean isPostJDK7(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK7);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 1.8+ compatible
     * bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 1.8+
     */
    @Deprecated
    public static boolean isPostJDK8(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK8);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 9+ compatible
     * bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 9+
     */
    @Deprecated
    public static boolean isPostJDK9(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK9);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 10+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 10+
     */
    @Deprecated
    public static boolean isPostJDK10(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK10);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 11+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 11+
     */
    @Deprecated
    public static boolean isPostJDK11(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK11);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 12+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 12+
     */
    @Deprecated
    public static boolean isPostJDK12(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK12);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 13+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 13+
     */
    @Deprecated
    public static boolean isPostJDK13(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK13);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 14+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 14+
     */
    @Deprecated
    public static boolean isPostJDK14(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK14);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 15+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 15+
     */
    @Deprecated
    public static boolean isPostJDK15(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK15);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 16+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 16+
     */
    @Deprecated
    public static boolean isPostJDK16(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK16);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 17+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 17+
     */
    public static boolean isPostJDK17(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK17);
    }

    /**
     * Checks if the specified bytecode version string represents a JDK 18+ compatible bytecode version.
     *
     * @param bytecodeVersion The parameter can take one of the values in {@link #ALLOWED_JDKS}.
     * @return true if the bytecode version is JDK 18+
     */
    public static boolean isPostJDK18(final String bytecodeVersion) {
        return isAtLeast(bytecodeVersion, JDK18);
    }

    /**
     * Method to configure a CompilerConfiguration by using Properties.
     * For a list of available properties look at {@link #CompilerConfiguration(Properties)}.
     *
     * @param configuration The properties to get flag values from.
     */
    public void configure(final Properties configuration) throws ConfigurationException {
        String text;
        int numeric;

        numeric = getWarningLevel();
        text = configuration.getProperty("groovy.warnings", "likely errors");
        try {
            numeric = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            text = text.toLowerCase(Locale.ROOT);
            if (text.equals("none")) {
                numeric = WarningMessage.NONE;
            } else if (text.startsWith("likely")) {
                numeric = WarningMessage.LIKELY_ERRORS;
            } else if (text.startsWith("possible")) {
                numeric = WarningMessage.POSSIBLE_ERRORS;
            } else if (text.startsWith("paranoia")) {
                numeric = WarningMessage.PARANOIA;
            } else {
                throw new ConfigurationException("unrecognized groovy.warnings: " + text);
            }
        }
        setWarningLevel(numeric);

        text = configuration.getProperty("groovy.source.encoding");
        if (text == null) {
            text = configuration.getProperty("file.encoding", DEFAULT_SOURCE_ENCODING);
        }
        setSourceEncoding(text);

        text = configuration.getProperty("groovy.target.directory");
        if (text != null) setTargetDirectory(text);

        text = configuration.getProperty("groovy.target.bytecode");
        if (text != null) setTargetBytecode(text);

        text = configuration.getProperty("groovy.parameters");
        if (text != null) setParameters(Boolean.parseBoolean(text));

        text = configuration.getProperty("groovy.forin.per.iteration.capture");
        if (text != null) setForInPerIterationCaptureEnabled(Boolean.parseBoolean(text));

        text = configuration.getProperty("groovy.preview.features");
        if (text != null) setPreviewFeatures(Boolean.parseBoolean(text));

        text = configuration.getProperty("groovy.log.classgen");
        if (text != null) setLogClassgen(Boolean.parseBoolean(text));

        text = configuration.getProperty("groovy.log.classgen.stacktrace.max.depth");
        if (text != null) {
            int logClassgenStackTraceMaxDepth = 0;
            try {
                logClassgenStackTraceMaxDepth = Integer.parseInt(text);
            } catch (Exception ignored) {
            }
            setLogClassgenStackTraceMaxDepth(Math.max(logClassgenStackTraceMaxDepth, 0));
        }

        try {
            text = configuration.getProperty("groovy.frame.computation.max.bytes");
            if (text != null) setFrameComputationMaxBytes(Integer.parseInt(text));

            text = configuration.getProperty("groovy.frame.computation.max.operations");
            if (text != null) setFrameComputationMaxOperations(Long.parseLong(text));
        } catch (IllegalArgumentException e) {
            throw new ConfigurationException(e);
        }

        text = configuration.getProperty("groovy.classpath");
        if (text != null) setClasspath(text);

        text = configuration.getProperty("groovy.output.verbose");
        if (text != null) setVerbose(Boolean.parseBoolean(text));

        text = configuration.getProperty("groovy.output.debug");
        if (text != null) setDebug(Boolean.parseBoolean(text));

        numeric = DEFAULT_TOLERANCE;
        text = configuration.getProperty("groovy.errors.tolerance", Integer.toString(DEFAULT_TOLERANCE));
        try {
            numeric = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new ConfigurationException(e);
        }
        setTolerance(numeric);

        text = configuration.getProperty("groovy.default.scriptExtension");
        if (text != null) setDefaultScriptExtension(text);

        text = configuration.getProperty("groovy.script.base");
        if (text != null) setScriptBaseClass(text);

        text = configuration.getProperty("groovy.recompile");
        if (text != null) setRecompileGroovySource(Boolean.parseBoolean(text));

        numeric = 100;
        text = configuration.getProperty("groovy.recompile.minimumIntervall"); // legacy misspelling
        try {
            if (text == null) text = configuration.getProperty("groovy.recompile.minimumInterval");
            if (text != null) {
                numeric = Integer.parseInt(text);
            }
        } catch (NumberFormatException e) {
            throw new ConfigurationException(e);
        }
        setMinimumRecompilationInterval(numeric);

        text = configuration.getProperty("groovy.disabled.global.ast.transformations");
        if (text != null) {
            String[] classNames = text.split(",\\s*}");
            Set<String> disabledTransforms = new HashSet<>(Arrays.asList(classNames));
            setDisabledGlobalASTTransformations(disabledTransforms);
        }
    }

    /**
     * Gets the currently configured warning level. See {@link WarningMessage}
     * for level details.
     */
    public int getWarningLevel() {
        return this.warningLevel;
    }

    /**
     * Sets the warning level. See {@link WarningMessage} for level details.
     */
    public void setWarningLevel(final int level) {
        if (level < WarningMessage.NONE || level > WarningMessage.PARANOIA) {
            this.warningLevel = WarningMessage.LIKELY_ERRORS;
        } else {
            this.warningLevel = level;
        }
    }

    /**
     * Gets the currently configured source file encoding.
     */
    public String getSourceEncoding() {
        return this.sourceEncoding;
    }

    /**
     * Sets the encoding to be used when reading source files.
     */
    public void setSourceEncoding(final String encoding) {
        this.sourceEncoding = Objects.requireNonNullElse(encoding, DEFAULT_SOURCE_ENCODING);
    }

    /**
     * Gets the currently configured output writer.
     *
     * @deprecated not used anymore
     */
    @Deprecated
    public PrintWriter getOutput() {
        return this.output;
    }

    /**
     * Sets the output writer.
     *
     * @deprecated not used anymore, has no effect
     */
    @Deprecated
    public void setOutput(final PrintWriter output) {
        this.output = Objects.requireNonNullElseGet(output, () -> new PrintWriter(NullWriter.DEFAULT));
    }

    /**
     * Gets the target directory for writing classes.
     */
    public File getTargetDirectory() {
        return this.targetDirectory;
    }

    /**
     * Sets the target directory.
     */
    public void setTargetDirectory(final String directory) {
        setTargetDirectorySafe(directory);
    }

    private void setTargetDirectorySafe(final String directory) {
        if (directory != null && !directory.isEmpty()) {
            this.targetDirectory = new File(directory);
        } else {
            this.targetDirectory = null;
        }
    }

    /**
     * Sets the target directory.
     */
    public void setTargetDirectory(final File directory) {
        this.targetDirectory = directory;
    }

    /**
     * @return the classpath
     */
    public List<String> getClasspath() {
        return this.classpath;
    }

    /**
     * Sets the classpath.
     */
    public void setClasspath(final String classpath) {
        this.classpath = new LinkedList<>();
        StringTokenizer tokenizer = new StringTokenizer(classpath, File.pathSeparator);
        while (tokenizer.hasMoreTokens()) {
            this.classpath.add(tokenizer.nextToken());
        }
    }

    /**
     * sets the classpath using a list of Strings
     *
     * @param parts list of strings containing the classpath parts
     */
    public void setClasspathList(final List<String> parts) {
        this.classpath = new LinkedList<>(parts);
    }

    /**
     * Returns the JPMS application module path ({@code --module-path} / {@code -p}).
     *
     * @return the module path entries
     * @since 7.0.0
     */
    public List<String> getModulePath() {
        return this.modulePath;
    }

    /**
     * Sets the JPMS application module path from a {@link File#pathSeparator}-delimited string.
     *
     * @param modulePath path-separator-delimited module path entries, or {@code null} to clear
     * @since 7.0.0
     */
    public void setModulePath(final String modulePath) {
        this.modulePath = new LinkedList<>(ModuleOptions.splitPath(modulePath));
    }

    /**
     * Sets the JPMS application module path from a list of entries.
     *
     * @param parts list of module path entries, or {@code null} to clear
     * @since 7.0.0
     */
    public void setModulePathList(final List<String> parts) {
        this.modulePath = parts == null ? new LinkedList<>() : new LinkedList<>(parts);
    }

    /**
     * Returns the JPMS upgrade module path ({@code --upgrade-module-path}).
     *
     * @return the upgrade module path entries
     * @since 7.0.0
     */
    public List<String> getUpgradeModulePath() {
        return this.upgradeModulePath;
    }

    /**
     * Sets the JPMS upgrade module path from a {@link File#pathSeparator}-delimited string.
     *
     * @param upgradeModulePath path-separator-delimited upgrade module path entries, or {@code null} to clear
     * @since 7.0.0
     */
    public void setUpgradeModulePath(final String upgradeModulePath) {
        this.upgradeModulePath = new LinkedList<>(ModuleOptions.splitPath(upgradeModulePath));
    }

    /**
     * Sets the JPMS upgrade module path from a list of entries.
     *
     * @param parts list of upgrade module path entries, or {@code null} to clear
     * @since 7.0.0
     */
    public void setUpgradeModulePathList(final List<String> parts) {
        this.upgradeModulePath = parts == null ? new LinkedList<>() : new LinkedList<>(parts);
    }

    /**
     * Returns the version recorded on a compiled module descriptor ({@code --module-version}),
     * or {@code null} when unset.
     *
     * @return the module version string, or {@code null}
     * @since 7.0.0
     */
    public String getModuleVersion() {
        return this.moduleVersion;
    }

    /**
     * Sets the version recorded on a compiled module descriptor ({@code --module-version}).
     *
     * @param moduleVersion a valid JPMS module version string, or {@code null}
     * @since 7.0.0
     */
    public void setModuleVersion(final String moduleVersion) {
        this.moduleVersion = moduleVersion;
    }

    /**
     * Returns additional root modules ({@code --add-modules}).
     *
     * @return additional root module names
     * @since 7.0.0
     */
    public List<String> getAddModules() {
        return this.addModules;
    }

    /**
     * Sets additional root modules ({@code --add-modules}).
     *
     * @param addModules module names (including {@code ALL-DEFAULT}, {@code ALL-SYSTEM}, and {@code ALL-MODULE-PATH}), or {@code null} to clear
     * @since 7.0.0
     */
    public void setAddModules(final List<String> addModules) {
        this.addModules = addModules == null ? new LinkedList<>() : new LinkedList<>(addModules);
    }

    /**
     * Returns the observable module universe limit ({@code --limit-modules}).
     *
     * @return module names limiting observable modules
     * @since 7.0.0
     */
    public List<String> getLimitModules() {
        return this.limitModules;
    }

    /**
     * Sets the observable module universe limit ({@code --limit-modules}).
     *
     * @param limitModules module names limiting observable modules, or {@code null} to clear
     * @since 7.0.0
     */
    public void setLimitModules(final List<String> limitModules) {
        this.limitModules = limitModules == null ? new LinkedList<>() : new LinkedList<>(limitModules);
    }

    /**
     * Returns additional compile-time readability specifications ({@code --add-reads}).
     * Each entry has the JEP 261 form {@code <source-module>=<target-module>(,<target-module>)*}.
     *
     * @return {@code --add-reads} specifications
     * @since 7.0.0
     */
    public List<String> getAddReads() {
        return this.addReads;
    }

    /**
     * Sets additional compile-time readability specifications ({@code --add-reads}).
     *
     * @param addReads specifications of the form {@code <source>=<target>(,<target>)*}, or {@code null} to clear
     * @since 7.0.0
     */
    public void setAddReads(final List<String> addReads) {
        this.addReads = addReads == null ? new LinkedList<>() : new LinkedList<>(addReads);
    }

    /**
     * Returns additional compile-time package export specifications ({@code --add-exports}).
     * Each entry has the JEP 261 form {@code <source-module>/<package>=<target-module>(,<target-module>)*},
     * where {@code <target-module>} may be {@code ALL-UNNAMED}.
     *
     * @return {@code --add-exports} specifications
     * @since 7.0.0
     */
    public List<String> getAddExports() {
        return this.addExports;
    }

    /**
     * Sets additional compile-time package export specifications ({@code --add-exports}).
     *
     * @param addExports specifications of the form {@code <source>/<package>=<target>(,<target>)*}, or {@code null} to clear
     * @since 7.0.0
     */
    public void setAddExports(final List<String> addExports) {
        this.addExports = addExports == null ? new LinkedList<>() : new LinkedList<>(addExports);
    }

    /**
     * Returns true if verbose operation has been requested.
     */
    public boolean getVerbose() {
        return this.verbose;
    }

    /**
     * Turns verbose operation on or off.
     */
    public void setVerbose(final boolean verbose) {
        this.verbose = verbose;
    }

    /**
     * Returns true if debugging operation has been requested.
     */
    public boolean getDebug() {
        return this.debug;
    }

    /**
     * Turns debugging operation on or off.
     */
    public void setDebug(final boolean debug) {
        this.debug = debug;
    }

    /**
     * Returns true if parameter metadata generation has been enabled.
     */
    public boolean getParameters() {
        return this.parameters;
    }

    /**
     * Turns parameter metadata generation on or off.
     */
    public void setParameters(final boolean parameters) {
        this.parameters = parameters;
    }

    /**
     * Returns the requested error tolerance. Zero or less means unlimited.
     *
     * @see #setTolerance(int)
     */
    public int getTolerance() {
        return this.tolerance;
    }

    /**
     * Sets the error tolerance, which is the number of
     * non-fatal errors (per unit) that should be tolerated before
     * compilation is aborted. Defaults to {@value #DEFAULT_TOLERANCE}.
     * <p>
     * A value of zero or less means unlimited: every error is collected and
     * reported, and compilation is never cut short by the error count alone
     * (GROOVY-12306).
     */
    public void setTolerance(final int tolerance) {
        this.tolerance = tolerance;
    }

    /**
     * Gets the name of the base class for scripts.  It must be a subclass
     * of Script.
     */
    public String getScriptBaseClass() {
        return this.scriptBaseClass;
    }

    /**
     * Sets the name of the base class for scripts.  It must be a subclass
     * of Script.
     */
    public void setScriptBaseClass(final String scriptBaseClass) {
        this.scriptBaseClass = scriptBaseClass;
    }

    /**
     * Returns the parser plugin factory to use for source parsing.
     *
     * @return the configured parser plugin factory
     */
    public ParserPluginFactory getPluginFactory() {
        if (pluginFactory == null) {
            pluginFactory = ParserPluginFactory.antlr4();
        }
        return pluginFactory;
    }

    /**
     * Sets the parser plugin factory to use for source parsing.
     *
     * @param pluginFactory the parser plugin factory to use
     */
    public void setPluginFactory(final ParserPluginFactory pluginFactory) {
        this.pluginFactory = pluginFactory;
    }

    /**
     * Replaces the set of recognized script file extensions.
     *
     * @param scriptExtensions the script extensions to use
     */
    public void setScriptExtensions(final Set<String> scriptExtensions) {
        this.scriptExtensions = Objects.requireNonNullElseGet(scriptExtensions, LinkedHashSet::new);
    }

    /**
     * Returns the recognized script file extensions.
     *
     * @return the configured script extensions
     */
    public Set<String> getScriptExtensions() {
        if (scriptExtensions == null || scriptExtensions.isEmpty()) {
            /*
             *  this happens
             *  *    when groovyc calls FileSystemCompiler in forked mode, or
             *  *    when FileSystemCompiler is run from the command line directly, or
             *  *    when groovy was not started using groovyc or FileSystemCompiler either
             */
            scriptExtensions = SourceExtensionHandler.getRegisteredExtensions(getClass().getClassLoader());
        }
        return scriptExtensions;
    }

    /**
     * Whether {@link ClassTag @ClassTag} preemption is disabled globally
     * under static compilation (GROOVY-12115). Preemption requires the API author's declared
     * intent ({@code @ClassTag(preempt=true)}) and is contained to the declaring class; this flag
     * lets the consuming build veto every preemptive upgrade anyway. Additive injection, such as
     * for {@code asChecked}, is never gated by this flag. False (the default) honours declared
     * intent.
     *
     * @return whether preemption is disabled
     * @since 6.0.0
     */
    public boolean isClassTagPreemptionDisabled() {
        return classTagPreemptionDisabled;
    }

    /**
     * Disables (or re-enables) {@link ClassTag @ClassTag} preemption
     * globally under static compilation (GROOVY-12115).
     *
     * @param classTagPreemptionDisabled whether to disable preemption
     * @since 6.0.0
     */
    public void setClassTagPreemptionDisabled(final boolean classTagPreemptionDisabled) {
        this.classTagPreemptionDisabled = classTagPreemptionDisabled;
    }

    /**
     * Returns the default file extension used for generated scripts.
     *
     * @return the default script extension
     */
    public String getDefaultScriptExtension() {
        return defaultScriptExtension;
    }

    /**
     * Sets the default file extension used for generated scripts.
     *
     * @param defaultScriptExtension the default script extension
     */
    public void setDefaultScriptExtension(final String defaultScriptExtension) {
        this.defaultScriptExtension = defaultScriptExtension;
    }

    /**
     * Indicates whether Groovy sources should be recompiled when they change.
     *
     * @return {@code true} if recompilation is enabled
     */
    public boolean getRecompileGroovySource() {
        return recompileGroovySource;
    }

    /**
     * Sets whether changed Groovy sources should be recompiled.
     *
     * @param recompile {@code true} to enable recompilation checks
     */
    public void setRecompileGroovySource(final boolean recompile) {
        recompileGroovySource = recompile;
    }

    /**
     * Returns the minimum interval between recompilation checks.
     *
     * @return the recompilation interval in milliseconds
     */
    public int getMinimumRecompilationInterval() {
        return minimumRecompilationInterval;
    }

    /**
     * Sets the minimum interval between recompilation checks.
     *
     * @param time the recompilation interval in milliseconds
     */
    public void setMinimumRecompilationInterval(final int time) {
        minimumRecompilationInterval = Math.max(0,time);
    }

    /**
     * Sets the bytecode compatibility level. The parameter can take one of the
     * values in {@link #ALLOWED_JDKS}.
     *
     * @param version the bytecode compatibility level
     */
    public void setTargetBytecode(final String version) {
        setTargetBytecodeIfValid(version);
    }

    private void setTargetBytecodeIfValid(final String version) {
        int index = Arrays.binarySearch(ALLOWED_JDKS, !version.startsWith("1") && !version.startsWith("2") ? "1." + version : version);
        if (index >= 0) {
            targetBytecode = ALLOWED_JDKS[index];
        } else {
            index = Math.abs(index) - 2; // closest version
            targetBytecode = ALLOWED_JDKS[Math.max(0, index)];
        }
    }

    /**
     * Retrieves the compiler bytecode compatibility level. Defaults to the minimum
     * officially supported bytecode version for any particular Groovy version.
     *
     * @return bytecode compatibility level
     */
    public String getTargetBytecode() {
        return this.targetBytecode;
    }

    /**
     * Returns the targeted bytecode (aka Java class file) version number.
     *
     * @since 4.0.0
     */
    public final int getBytecodeVersion() {
        Integer bytecodeVersion = JDK_TO_BYTECODE_VERSION_MAP.get(getTargetBytecode());
        if (bytecodeVersion == null) {
            throw new GroovyBugError("Bytecode version '" + getTargetBytecode() + "' is not supported by the compiler");
        }

        if (isPreviewFeatures()) {
            return bytecodeVersion | Opcodes.V_PREVIEW;
        } else {
            return bytecodeVersion;
        }
    }

    /**
     * Returns the default target bytecode compatibility level
     *
     * @return the default target bytecode compatibility level
     * @since 4.0.0
     */
    private static String defaultTargetBytecode() {
        String javaVersion = Integer.toString(JavaFeatureVersion.current());
        if (JDK_TO_BYTECODE_VERSION_MAP.containsKey(javaVersion)) {
            return javaVersion;
        }
        return JDK17;
    }

    /**
     * Whether the bytecode version has preview features enabled (JEP 12)
     *
     * @return preview features
     */
    public boolean isPreviewFeatures() {
        return previewFeatures;
    }

    /**
     * Sets whether the bytecode version has preview features enabled (JEP 12).
     *
     * @param previewFeatures whether to support preview features
     */
    public void setPreviewFeatures(final boolean previewFeatures) {
        this.previewFeatures = previewFeatures;
    }

    /**
     * Returns whether logging class generation is enabled
     *
     * @return whether logging class generation is enabled
     * @since 4.0.0
     */
    public boolean isLogClassgen() {
        return logClassgen;
    }

    /**
     * Sets whether logging class generation is enabled
     *
     * @param logClassgen whether to enable logging class generation
     * @since 4.0.0
     */
    public void setLogClassgen(boolean logClassgen) {
        this.logClassgen = logClassgen;
    }

    /**
     * Returns stack trace max depth of logging class generation
     *
     * @return stack trace max depth of logging class generation
     * @since 4.0.0
     */
    public int getLogClassgenStackTraceMaxDepth() {
        return logClassgenStackTraceMaxDepth;
    }

    /**
     * Sets stack trace max depth of logging class generation
     *
     * @param logClassgenStackTraceMaxDepth stack trace max depth of logging class generation
     * @since 4.0.0
     */
    public void setLogClassgenStackTraceMaxDepth(int logClassgenStackTraceMaxDepth) {
        this.logClassgenStackTraceMaxDepth = logClassgenStackTraceMaxDepth;
    }

    /**
     * Returns the maximum number of bytes that may be allocated while computing
     * the maximum stack size, maximum locals and stack map frames of a method.
     * The default, {@link Integer#MAX_VALUE}, imposes no practical limit.
     *
     * @return the per-method frame computation memory limit in bytes
     * @since 6.0.1
     */
    public int getFrameComputationMaxBytes() {
        return frameComputationMaxBytes;
    }

    /**
     * Sets the maximum number of bytes that may be allocated while computing
     * the maximum stack size, maximum locals and stack map frames of a method.
     * A method exceeding the limit fails compilation. Lowering it bounds the
     * resources one method of untrusted source can consume.
     *
     * @param maxBytes the per-method frame computation memory limit in bytes
     * @throws IllegalArgumentException if {@code maxBytes} is less than 1
     * @since 6.0.1
     */
    public void setFrameComputationMaxBytes(final int maxBytes) {
        if (maxBytes < 1) throw new IllegalArgumentException("frame computation max bytes must be positive: " + maxBytes);
        this.frameComputationMaxBytes = maxBytes;
    }

    /**
     * Returns the maximum number of operations that may be performed while computing
     * the maximum stack size, maximum locals and stack map frames of a method.
     * The default, {@link Long#MAX_VALUE}, imposes no practical limit.
     *
     * @return the per-method frame computation operation limit
     * @since 6.0.1
     */
    public long getFrameComputationMaxOperations() {
        return frameComputationMaxOperations;
    }

    /**
     * Sets the maximum number of operations that may be performed while computing
     * the maximum stack size, maximum locals and stack map frames of a method.
     * The operation count is deterministic and roughly proportional to computation
     * time. A method exceeding the limit fails compilation. Lowering it bounds the
     * resources one method of untrusted source can consume.
     *
     * @param maxOperations the per-method frame computation operation limit
     * @throws IllegalArgumentException if {@code maxOperations} is less than 1
     * @since 6.0.1
     */
    public void setFrameComputationMaxOperations(final long maxOperations) {
        if (maxOperations < 1) throw new IllegalArgumentException("frame computation max operations must be positive: " + maxOperations);
        this.frameComputationMaxOperations = maxOperations;
    }

    /**
     * Gets the joint compilation options for this configuration.
     *
     * @return the options
     */
    public Map<String, Object> getJointCompilationOptions() {
        return jointCompilationOptions;
    }

    /**
     * Sets the joint compilation options for this configuration.
     * Using null will disable joint compilation.
     *
     * @param options the options
     */
    public void setJointCompilationOptions(final Map<String, Object> options) {
        jointCompilationOptions = options;
    }

    /**
     * Returns whether joint compilation keeps javac class files in memory.
     * <p>
     * True only when joint compilation is configured and both {@link #MEM_STUB}
     * and {@link #MEM_CLASS_OUTPUT} are {@link Boolean#TRUE}. Disk
     * {@code stubDir} and target-directory output stay the default otherwise.
     *
     * @return {@code true} when in-memory class output is enabled
     * @since 7.0.0
     */
    public boolean isMemClassOutput() {
        Map<String, Object> options = jointCompilationOptions;
        return options != null
                && Boolean.TRUE.equals(options.get(MEM_STUB))
                && Boolean.TRUE.equals(options.get(MEM_CLASS_OUTPUT));
    }

    /**
     * Gets the optimization options for this configuration.
     *
     * @return the options (always not null)
     */
    public Map<String, Boolean> getOptimizationOptions() {
        return optimizationOptions;
    }

    /**
     * Sets the optimization options for this configuration.
     * No entry or a true for that entry means to enable that optimization,
     * a false means the optimization is disabled.
     * Valid keys include {@code "all"}, {@code "int"}, {@link #INVOKEDYNAMIC},
     * {@link #PARALLEL_PARSE}, {@link #GROOVYDOC}, {@link #RUNTIME_GROOVYDOC}, {@link #DEFAULT_PACKAGE_FIRST},
     * and {@link #DEFAULT_PACKAGE_SOURCES}.
     * For-in per-iteration capture (GROOVY-11792) is not an optimization option; use
     * {@link #setForInPerIterationCaptureEnabled(boolean)} instead.
     *
     * @param options the options.
     * @throws IllegalArgumentException if the options are null
     */
    public void setOptimizationOptions(final Map<String, Boolean> options) {
        if (options == null) throw new IllegalArgumentException("provided option map must not be null");
        optimizationOptions = options;
    }

    /**
     * Adds compilation customizers to the compilation process. A compilation customizer is a class node
     * operation which performs various operations going from adding imports to access control.
     *
     * @param customizers the list of customizers to be added
     * @return this configuration instance
     */
    public CompilerConfiguration addCompilationCustomizers(final CompilationCustomizer... customizers) {
        if (customizers == null) throw new IllegalArgumentException("provided customizers list must not be null");
        Collections.addAll(compilationCustomizers, customizers);
        return this;
    }

    /**
     * Returns the list of compilation customizers.
     *
     * @return the customizers (always not null)
     */
    public List<CompilationCustomizer> getCompilationCustomizers() {
        return compilationCustomizers;
    }

    /**
     * Returns the list of disabled global AST transformation class names.
     *
     * @return a list of global AST transformation fully qualified class names
     */
    public Set<String> getDisabledGlobalASTTransformations() {
        return disabledGlobalASTTransformations;
    }

    /**
     * Disables the specified global AST transformations. In order to avoid class loading side effects,
     * it is not recommended to use MyASTTransformation.class.getName() but instead directly use the class
     * name as a string. Disabled AST transformations only apply to automatically loaded global AST
     * transformations, that is to say transformations defined in a
     * META-INF/services/org.codehaus.groovy.transform.ASTTransformation file.
     * If you explicitly add a global AST transformation in your compilation process,
     * for example using the {@code ASTTransformationCustomizer} or
     * using a {@link CompilationUnit.IPrimaryClassNodeOperation},
     * then nothing will prevent the transformation from being loaded.
     *
     * @param disabledGlobalASTTransformations a set of fully qualified class names of global AST transformations
     * which should not be loaded.
     */
    public void setDisabledGlobalASTTransformations(final Set<String> disabledGlobalASTTransformations) {
        this.disabledGlobalASTTransformations = disabledGlobalASTTransformations;
    }

    /**
     * Returns the optional bytecode post-processor.
     *
     * @return the configured bytecode post-processor, or {@code null}
     */
    public BytecodeProcessor getBytecodePostprocessor() {
        return bytecodePostprocessor;
    }

    /**
     * Sets the bytecode post-processor applied to generated classes.
     *
     * @param bytecodePostprocessor the post-processor to use
     */
    public void setBytecodePostprocessor(final BytecodeProcessor bytecodePostprocessor) {
        this.bytecodePostprocessor = bytecodePostprocessor;
    }

    /**
     * Checks if invoke dynamic is enabled.
     * <p>
     * Enabled by default since Groovy 4.0. Can be disabled by setting
     * the system property {@code groovy.target.indy} to {@code false}
     * or by setting the {@code indy} optimization option to {@code false}.
     * Disabling indy emits classic call-site bytecode that requires the
     * optional {@code groovy-callsite} module on the compile and runtime
     * classpaths (see GROOVY-11158). The ability to disable may be removed
     * in a future version.
     */
    public boolean isIndyEnabled() {
        return !Boolean.FALSE.equals(getOptimizationOptions().get(INVOKEDYNAMIC));
    }

    /**
     * Checks if groovydoc is enabled.
     */
    public boolean isGroovydocEnabled() {
        return Boolean.TRUE.equals(getOptimizationOptions().get(GROOVYDOC));
    }

    /**
     * Checks if runtime groovydoc is enabled.
     */
    public boolean isRuntimeGroovydocEnabled() {
        return Boolean.TRUE.equals(getOptimizationOptions().get(RUNTIME_GROOVYDOC));
    }

    /**
     * Checks if ANTLR parser error recovery is enabled.
     * <p>
     * Disabled by default. Enable via {@link #ERROR_RECOVERY} or the
     * {@code groovy.parser.error.recovery} system property. Intended for IDE
     * editing (multiple syntax diagnostics per pass). Leave off for production
     * compilation: fail-fast is cheaper and avoids building partial trees.
     * </p>
     *
     * @return {@code true} if parser error recovery is enabled
     * @since 6.0.0
     */
    public boolean isErrorRecoveryEnabled() {
        return Boolean.TRUE.equals(getOptimizationOptions().get(ERROR_RECOVERY));
    }

    /**
     * Checks if per-iteration capture of for-in (enhanced for-each) loop
     * variables is enabled (GROOVY-11792). Classic {@code for} and
     * {@code while} loops are not affected by this flag.
     * <p>
     * This is a language-compatibility switch (not a performance optimization)
     * and is independent of {@link #getOptimizationOptions()}. Enabled by
     * default. Disable via system property {@code groovy.forin.per.iteration.capture=false}
     * or {@link #setForInPerIterationCaptureEnabled(boolean) setForInPerIterationCaptureEnabled(false)},
     * which restores the historical behaviour where a single shared
     * {@link Reference} is updated across for-in iterations.
     *
     * @return {@code true} if each for-in iteration should allocate a fresh
     *         reference for loop variables shared with closures, lambdas, or
     *         anonymous inner classes
     * @see #setForInPerIterationCaptureEnabled(boolean)
     */
    public boolean isForInPerIterationCaptureEnabled() {
        return forInPerIterationCapture;
    }

    /**
     * Enables or disables per-iteration capture of for-in (enhanced for-each)
     * loop variables shared with closures, lambdas, or anonymous inner classes
     * (GROOVY-11792). Classic {@code for} and {@code while} loops are not
     * affected. Default is {@code true}. Setting {@code false} restores the
     * historical single shared {@link Reference} across iterations.
     *
     * @param forInPerIterationCapture {@code true} to allocate a fresh reference each
     *        for-in iteration for shared loop variables
     * @see #isForInPerIterationCaptureEnabled()
     */
    public void setForInPerIterationCaptureEnabled(final boolean forInPerIterationCapture) {
        this.forInPerIterationCapture = forInPerIterationCapture;
    }

    /**
     * Gets the target compile phase: the last phase to be processed when
     * {@link CompilationUnit#compile()} is called without an explicit phase.
     * Defaults to {@link Phases#ALL}.
     *
     * @return the target phase number, one of the {@link Phases} constants
     * @see #setTargetPhase(int)
     * @since 6.0.0
     */
    public int getTargetPhase() {
        return targetPhase;
    }

    /**
     * Sets the target compile phase: the last phase to be processed when
     * {@link CompilationUnit#compile()} is called without an explicit phase.
     * Values outside the range of the {@link Phases} constants are clamped into range.
     * Setting {@link Phases#CLASS_GENERATION} gives a check-only
     * compilation, as used by the {@code groovyc --check} option.
     * Callers that pass an explicit phase to {@link CompilationUnit#compile(int)},
     * such as the AST browser, are unaffected by this setting.
     *
     * @param targetPhase the target phase number, one of the {@link Phases} constants
     * @see #getTargetPhase()
     * @since 6.0.0
     */
    public void setTargetPhase(final int targetPhase) {
        this.targetPhase = Math.max(Phases.INITIALIZATION, Math.min(targetPhase, Phases.ALL));
    }

    /**
     * Convenience overload of {@link #setTargetPhase(int)} taking the
     * {@link CompilePhase} enum, e.g. for configuration scripts:
     * {@code configuration.targetPhase = CompilePhase.INSTRUCTION_SELECTION}.
     *
     * @param targetPhase the target phase
     * @since 6.0.0
     */
    public void setTargetPhase(final CompilePhase targetPhase) {
        setTargetPhase(targetPhase.getPhaseNumber());
    }

    /**
     * Returns how compilation errors and warnings are rendered.
     *
     * @return the error format, never {@code null}
     * @see #setErrorFormat(ErrorFormat)
     * @since 6.0.0
     */
    public ErrorFormat getErrorFormat() {
        return this.errorFormat;
    }

    /**
     * Sets how compilation errors and warnings are rendered. {@link ErrorFormat#FULL},
     * the default, keeps the human-oriented rendering with the offending source line
     * and a caret. {@link ErrorFormat#SHORT} emits one
     * {@code file:line:column: severity: message} line per diagnostic, which suits
     * editors, CI log parsers, and other tools (GROOVY-12312).
     *
     * @param errorFormat the error format; {@code null} selects the default
     * @since 6.0.0
     */
    public void setErrorFormat(final ErrorFormat errorFormat) {
        this.errorFormat = (errorFormat != null ? errorFormat : ErrorFormat.FULL);
    }
}
