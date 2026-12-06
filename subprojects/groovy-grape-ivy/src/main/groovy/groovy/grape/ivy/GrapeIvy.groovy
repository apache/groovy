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
package groovy.grape.ivy

import groovy.grape.GrapeEngine
import groovy.grape.GrapeUtil

import groovy.transform.AutoFinal
import groovy.transform.CompileDynamic
import groovy.transform.CompileStatic
import groovy.transform.EqualsAndHashCode
import groovy.transform.NamedParam
import groovy.transform.NamedParams
import groovy.transform.PackageScope
import org.apache.ivy.Ivy
import org.apache.ivy.core.IvyContext
import org.apache.ivy.core.event.IvyListener
import org.apache.ivy.core.event.download.PrepareDownloadEvent
import org.apache.ivy.core.event.resolve.StartResolveEvent
import org.apache.ivy.core.module.descriptor.Configuration
import org.apache.ivy.core.module.descriptor.DefaultDependencyArtifactDescriptor
import org.apache.ivy.core.module.descriptor.DefaultDependencyDescriptor
import org.apache.ivy.core.module.descriptor.DefaultExcludeRule
import org.apache.ivy.core.module.descriptor.DefaultModuleDescriptor
import org.apache.ivy.core.module.id.ArtifactId
import org.apache.ivy.core.module.id.ModuleId
import org.apache.ivy.core.module.id.ModuleRevisionId
import org.apache.ivy.core.report.ArtifactDownloadReport
import org.apache.ivy.core.report.ResolveReport
import org.apache.ivy.core.resolve.IvyNode
import org.apache.ivy.core.resolve.ResolveOptions
import org.apache.ivy.core.settings.IvySettings
import org.apache.ivy.plugins.matcher.ExactPatternMatcher
import org.apache.ivy.plugins.matcher.PatternMatcher
import org.apache.ivy.plugins.resolver.ChainResolver
import org.apache.ivy.plugins.resolver.IBiblioResolver
import org.apache.ivy.plugins.resolver.ResolverSettings
import org.apache.ivy.util.Message
import org.codehaus.groovy.reflection.ReflectionUtils
import org.w3c.dom.Element

import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException
import java.nio.file.Path
import java.text.ParseException
import java.util.logging.Level
import java.util.logging.Logger
import java.util.regex.Pattern

/**
 * Implementation supporting {@code @Grape} and {@code @Grab} annotations based on Ivy.
 * The shipped Ivy settings give the Maven Central resolver a connection timeout of
 * 30 seconds and a read timeout of 60 seconds. {@code -Dgrape.config} selects
 * {@code default}, {@code relaxed}, a {@code classpath:} resource, or a file.
 */
@AutoFinal @CompileStatic
class GrapeIvy implements GrapeEngine {

    static {
        // GROOVY-12005 / 2026-05: Maven Central (Fastly) currently returns HTTP 404
        // with a 1-byte body for requests whose User-Agent is the JDK URLConnection
        // default "Java/<version>". Maven's own requests are not blocked, so we
        // adopt a Maven-shaped User-Agent — that's the value Maven Resolver's HTTP
        // transport sends, and it passes the CDN cleanly. Ivy 2.5.3's
        // BasicURLHandler uses java.net.URLConnection, which honours -Dhttp.agent.
        //
        // This static initializer covers direct grape use (CLI `grape install`,
        // `groovy script-with-@Grab.groovy`, embedded usage) — those paths load
        // GrapeIvy before any other class touches the network, so it runs early
        // enough that HttpURLConnection's userAgent static init reads our value.
        //
        // For test JVMs the same property MUST be set on the JVM command line —
        // see the matching `systemProperty 'http.agent', ...` in
        // build-logic/.../org.apache.groovy-tested.gradle — because by the time
        // GrapeIvy is class-loaded for the first @Grab in a test, HttpURLConnection
        // has already been initialised and its userAgent is locked in.
        //
        // Respect any value the user has already configured (e.g. -Dhttp.agent=…).
        if (System.getProperty('http.agent') == null) {
            // Maven version is decorative — the CDN's filter is on the bare
            // "Java/<version>" default, not on a specific Maven version string.
            String ua = "Apache-Maven/3.9.14 (Java ${System.getProperty('java.version')}; ${System.getProperty('os.name')} ${System.getProperty('os.version')})"
            System.setProperty('http.agent', ua)
        }
    }

    private static final Logger LOGGER = Logger.getLogger('groovy.grape.ivy')

    private static final List<String> DEFAULT_CONF = Collections.singletonList('default')
    /** Name of the timeout constraint, if the Ivy settings define one, used by resolvers added with addResolver. */
    private static final String GRAPE_TIMEOUT_CONSTRAINT = 'grape'
    private static final Map<String, Set<String>> MUTUALLY_EXCLUSIVE_KEYS = processGrabArgs([
            ['group', 'groupId', 'organisation', 'organization', 'org'],
            ['module', 'artifactId', 'artifact'],
            ['version', 'revision', 'rev'],
            ['conf', 'scope', 'configuration'],
    ])

    @CompileDynamic // maps a->[b,c], b->[a,c] and c->[a,b] given [a,b,c]
    private static Map<String, Set<String>> processGrabArgs(List<List<String>> grabArgs) {
        grabArgs.inject([:]) { Map m, List g -> g.each { a -> m[a] = (g - a) as Set }; m }
    }

    /** Enables or disables grape resolution. */
    boolean enableGrapes = true

    /** Active Ivy instance used for dependency resolution. */
    Ivy ivyInstance
    /** Ivy settings backing this engine. */
    IvySettings settings
    /** Artifact files downloaded during the last resolution. */
    Set<String> downloadedArtifacts = []
    /** Module revisions resolved during the last resolution. */
    Set<String> resolvedDependencies = []
    // weak hash map so we don't leak loaders directly
    /** Dependencies loaded into each class loader. */
    final Map<ClassLoader, Set<IvyGrabRecord>> loadedDeps = [] as WeakHashMap
    /** Stores the IvyGrabRecord(s) for all dependencies in each grab() call. */
    final Set<IvyGrabRecord> grabRecordsForCurrDependencies = [] as LinkedHashSet

    /**
     * Creates an Ivy-backed grape engine.
     */
    GrapeIvy() {
        Message.setDefaultLogger(new PlatformLoggingMessageLogger())

        settings = new IvySettings()
        def url = new File(System.getProperty('user.home')).toURI().toURL() as String
        settings.setVariable('user.home.url', url.endsWith("/") ? url[0..-2] : url)
        URL defaultConfig = GrapeIvy.getResource('defaultGrapeConfig.xml')
        URL effective = resolveGrapeConfigUrl() ?: defaultConfig
        try {
            loadIvySettings(effective)
        } catch (ParseException e) {
            LOGGER.log(Level.WARNING,
                "Ivy config '${effective}' appears corrupt - ignoring and using default config. Error: ${e.message}", e)
            loadIvySettings(defaultConfig)
        }
        settings.setDefaultCache(getGrapeCacheDir())
        settings.setVariable('ivy.default.configuration.m2compatible', 'true')

        ivyInstance = Ivy.newInstance(settings)
        IvyContext.getContext().setIvy(ivyInstance)
    }

    /**
     * Returns the configured Groovy home directory for grape state.
     *
     * @return the Groovy home directory
     */
    File getGroovyRoot() {
        String root = System.getProperty('groovy.root')
        def groovyRoot
        if (root == null) {
            groovyRoot = new File(System.getProperty('user.home'), '.groovy')
        } else {
            groovyRoot = new File(root)
        }
        try {
            groovyRoot = groovyRoot.getCanonicalFile()
        } catch (IOException ignore) {
            // skip canonicalization then, it may not exist yet
        }
        groovyRoot
    }

    /**
     * Returns the root directory used by grape.
     *
     * @return the grape root directory
     */
    File getGrapeDir() {
        String root = System.getProperty('grape.root')
        if (root == null) {
            return getGroovyRoot()
        }
        File grapeRoot = new File(root)
        try {
            grapeRoot = grapeRoot.getCanonicalFile()
        } catch (IOException ignore) {
            // skip canonicalization then, it may not exist yet
        }
        grapeRoot
    }

    /**
     * Returns the cache directory used for downloaded artifacts.
     *
     * @return the grape cache directory
     */
    File getGrapeCacheDir() {
        File cache = new File(getGrapeDir(), 'grapes')
        if (!cache.exists()) {
            cache.mkdirs()
        } else if (!cache.isDirectory()) {
            throw new RuntimeException("The grape cache dir $cache is not a directory")
        }
        cache
    }

    /**
     * Returns the local Ivy grape configuration file.
     *
     * <p>Retained for backwards compatibility — only honors filesystem-path forms
     * of {@code -Dgrape.config}. The runtime now resolves the active config
     * through {@link #resolveGrapeConfigUrl}, which additionally accepts the
     * {@code relaxed}, {@code default}, and {@code classpath:<resource>} shorthand
     * forms.</p>
     *
     * @return the grape configuration file (may not exist on disk)
     */
    File getLocalGrapeConfig() {
        String grapeConfig = System.getProperty('grape.config')
        if (grapeConfig) {
            new File(grapeConfig)
        } else {
            new File(getGrapeDir(), 'grapeConfig.xml')
        }
    }

    /**
     * Resolves the active Grape Ivy config URL.
     *
     * <p>Precedence:</p>
     * <ol>
     *   <li>{@code -Dgrape.config=<value>} — see {@link #resolveExplicitConfig}.
     *       If the value is set but cannot be resolved, a {@code WARNING} is
     *       logged and the method returns null so the caller falls back to
     *       {@code defaultGrapeConfig.xml}. (This matches the existing semantics
     *       where a missing sys-prop file bypasses {@code ~/.groovy/grapeConfig.xml}.)</li>
     *   <li>{@code ~/.groovy/grapeConfig.xml} (or the configured grape dir).</li>
     *   <li>{@code null} — caller is expected to fall back to {@code defaultGrapeConfig.xml}.</li>
     * </ol>
     *
     * @return the resolved config URL, or null if no override was selected
     */
    URL resolveGrapeConfigUrl() {
        String prop = System.getProperty('grape.config')
        if (prop) {
            URL fromProp = resolveExplicitConfig(prop)
            if (fromProp != null) {
                LOGGER.log(Level.FINE, "Using grape.config='${prop}' (${fromProp})")
                return fromProp
            }
            LOGGER.log(Level.WARNING,
                "grape.config='${prop}' could not be resolved; falling back to defaultGrapeConfig.xml")
            return null
        }
        File userConfig = new File(getGrapeDir(), 'grapeConfig.xml')
        if (userConfig.exists()) {
            return userConfig.toURI().toURL()
        }
        return null
    }

    /**
     * Visible for testing: resolves a {@code -Dgrape.config=<value>} setting to a
     * URL. Accepted forms:
     * <ul>
     *   <li>{@code relaxed} — packaged {@code relaxedGrapeConfig.xml} (plain
     *       {@code <filesystem>} / {@code <ibiblio>} resolvers, no strictness).</li>
     *   <li>{@code default} — packaged {@code defaultGrapeConfig.xml} (explicit
     *       selection of the shipped default; useful for symmetry).</li>
     *   <li>{@code classpath:<resource>} — arbitrary classpath resource looked up
     *       via the GrapeIvy classloader, then the thread context classloader.</li>
     *   <li>any other value — interpreted as a filesystem path.</li>
     * </ul>
     *
     * @return the resolved URL, or null if the value could not be located
     */
    @PackageScope static URL resolveExplicitConfig(String prop) {
        if (prop == 'relaxed') return GrapeIvy.getResource('relaxedGrapeConfig.xml')
        if (prop == 'default') return GrapeIvy.getResource('defaultGrapeConfig.xml')
        if (prop.startsWith('classpath:')) {
            String name = prop.substring('classpath:'.length())
            URL res = GrapeIvy.classLoader?.getResource(name)
            if (res != null) return res
            return Thread.currentThread().contextClassLoader?.getResource(name)
        }
        File f = new File(prop)
        return f.exists() ? f.toURI().toURL() : null
    }

    /**
     * Loads the given URL into the Ivy settings. For {@code file:} URLs backed
     * by a real file we route through the {@code load(File)} overload, because
     * {@code IvySettings.load(File)} sets {@code ivy.settings.dir} to a filesystem
     * path while {@code IvySettings.load(URL)} sets it to a {@code file:}-prefixed
     * URL string. User-supplied ivysettings.xml files commonly interpolate
     * {@code ${ivy.settings.dir}} into resolver patterns expecting a path
     * (e.g. {@code <filesystem>} {@code ivy} / {@code artifact} patterns), so
     * the URL form silently breaks those resolvers. Classpath / jar / http
     * resources go through the URL overload since {@code ivy.settings.dir}
     * isn't meaningful as a filesystem path for them anyway.
     */
    private void loadIvySettings(URL url) throws ParseException, IOException {
        File asFile = urlAsLocalFile(url)
        if (asFile != null) {
            settings.load(asFile)
        } else {
            settings.load(url)
        }
    }

    /**
     * Returns {@code url} as a file when it is a {@code file:} URL of a regular
     * file. A null URL, any other protocol, a directory, or a URL that is not
     * a URI yields null.
     *
     * @param url the settings location
     * @return the file, or null
     */
    @PackageScope static File urlAsLocalFile(URL url) {
        if (url == null || url.protocol != 'file') return null
        try {
            File f = new File(url.toURI())
            return f.isFile() ? f : null
        } catch (Exception ignored) {
            return null
        }
    }

    /**
     * Chooses the target class loader for a grab operation.
     *
     * @param args grab arguments
     * @return the chosen class loader
     */
    ClassLoader chooseClassLoader(Map args) {
        ClassLoader loader = (ClassLoader) args.classLoader
        // a loader defined below a GroovyClassLoader (e.g. by a host) grabs into that ancestor
        while (loader && !isValidTargetClassLoader(loader)) {
            loader = loader.getParent()
        }
        if (!isValidTargetClassLoader(loader)) {
            int calleeDepth = (int) (args.calleeDepth ?: 1)
            Class caller = args.refObject?.getClass() ?: ReflectionUtils.getCallingClass(calleeDepth)
            loader = caller?.getClassLoader()
            while (loader && !isValidTargetClassLoader(loader)) {
                loader = loader.getParent()
            }
            // Some call paths (e.g. instance-style static dispatch) can shift frames.
            if (!isValidTargetClassLoader(loader)) {
                int from = Math.max(1, calleeDepth - 2)
                int to = calleeDepth + 2
                for (int i = from; i <= to && !isValidTargetClassLoader(loader); i += 1) {
                    Class alt = ReflectionUtils.getCallingClass(i)
                    ClassLoader altLoader = alt?.getClassLoader()
                    while (altLoader && !isValidTargetClassLoader(altLoader)) {
                        altLoader = altLoader.getParent()
                    }
                    if (isValidTargetClassLoader(altLoader)) {
                        loader = altLoader
                    }
                }
            }
            // Refless/static contexts can hide the script loader from stack walking.
            if (!isValidTargetClassLoader(loader)) {
                loader = Thread.currentThread().getContextClassLoader()
            }
            if (!isValidTargetClassLoader(loader)) {
                loader = GrapeIvy.class.getClassLoader()
            }
            if (!isValidTargetClassLoader(loader)) {
                throw new RuntimeException('No suitable ClassLoader found for grab')
            }
        }
        loader
    }

    private boolean isValidTargetClassLoader(ClassLoader loader) {
        isValidTargetClassLoaderClass(loader?.getClass())
    }

    private boolean isValidTargetClassLoaderClass(Class loaderClass) {
        loaderClass != null && (loaderClass.getName() == 'groovy.lang.GroovyClassLoader'
                || loaderClass.getName() == 'org.codehaus.groovy.tools.RootLoader'
                || isValidTargetClassLoaderClass(loaderClass.getSuperclass()))
    }

    /**
     * Converts dependency coordinates into an Ivy grab record.
     *
     * @param dep the dependency map
     * @return the corresponding grab record
     */
    IvyGrabRecord createGrabRecord(Map dep) {
        String module = dep.module ?: dep.artifactId ?: dep.artifact
        if (!module) {
            throw new RuntimeException('grab requires at least a module: or artifactId: or artifact: argument')
        }

        // check for malformed components of the coordinates
        dep.each { k, v ->
            if (v instanceof CharSequence) {
                if (k.toString().contains('v')) { // revision, version, rev
                    if (!(v ==~ '[^\\\\/:"<>|]*')) {
                        throw new RuntimeException("Grab: invalid value of '$v' for $k: should not contain any of / \\ : \" < > |")
                    }
                } else {
                    if (!(v ==~ '[-._a-zA-Z0-9]*')) {
                        throw new RuntimeException("Grab: invalid value of '$v' for $k: should only contain - . _ a-z A-Z 0-9")
                    }
                }
                if (v.toString().contains('..')) {
                    throw new RuntimeException("Grab: invalid value of '$v' for $k: should not contain '..'")
                }
            }
        }

        // check for mutually exclusive arguments
        Set<String> keys = (Set<String>) dep.keySet()
        keys.each { key ->
            Set<String> badArgs = MUTUALLY_EXCLUSIVE_KEYS[key]
            if (badArgs && !badArgs.disjoint(keys)) {
                throw new RuntimeException("Grab: mutually exclusive arguments: ${keys.intersect(badArgs) + key}")
            }
        }

        String groupId = dep.group ?: dep.groupId ?: dep.organisation ?: dep.organization ?: dep.org ?: ''
        // TODO: accept ranges and decode them?  except '1.0.0'..<'2.0.0' won't work in groovy
        String version = dep.version ?: dep.revision ?: dep.rev ?: '*'
        if (version == '*') version = 'latest.default'
        String classifier = dep.classifier ?: null
        String ext = dep.ext ?: dep.type ?: ''
        String type = dep.type ?: ''

        ModuleRevisionId mrid = ModuleRevisionId.newInstance(groupId, module, version)

        boolean force = dep.containsKey('force') ? dep.force : true
        boolean changing = dep.containsKey('changing') ? dep.changing : false
        boolean transitive = dep.containsKey('transitive') ? dep.transitive : true

        new IvyGrabRecord(mrid: mrid, conf: getConfList(dep), force: force, changing: changing, transitive: transitive, ext: ext, type: type, classifier: classifier)
    }

    @CompileDynamic
    private List<String> getConfList(Map dep) {
        def conf = dep.conf ?: dep.scope ?: dep.configuration ?: DEFAULT_CONF
        if (conf instanceof String) {
            if (conf.startsWith('[') && conf.endsWith(']')) conf = conf[1..-2]
            conf = conf.split(',').toList()
        }
        conf
    }

    /**
     * Grabs the endorsed module for the current Groovy version.
     *
     * @param endorsedModule the endorsed module name
     */
    @Override // TODO deprecate
    grab(String endorsedModule) {
        grab(group: 'groovy.endorsed', module: endorsedModule, version: GroovySystem.getVersion())
    }

    /**
     * Grabs a dependency described by a single argument map.
     *
     * @param args the grab arguments
     * @return the grab result or exception when suppressed
     */
    @Override
    grab(Map args) {
        args.calleeDepth = args.calleeDepth ?: DEFAULT_CALLEE_DEPTH + 1
        grab(args, args)
    }

    /**
     * Grabs one or more dependencies and adds them to the target class loader.
     *
     * @param args the shared grab arguments
     * @param dependencies the dependency descriptors
     * @return {@code null} on success or the suppressed exception
     */
    @Override
    grab(Map args, Map... dependencies) {
        ClassLoader loader = null
        grabRecordsForCurrDependencies.clear()

        try {
            // identify the target classloader early, so we fail before checking repositories
            loader = chooseClassLoader(
                    refObject: args.remove('refObject'),
                    classLoader: args.remove('classLoader'),
                    calleeDepth: args.calleeDepth ?: DEFAULT_CALLEE_DEPTH,
            )

            // check for non-fail null
            // if we were in fail mode we would have already thrown an exception
            if (!loader) return

            URI[] uris = resolve(loader, args, dependencies)
            for (URI uri : uris) {
                GrapeUtil.addURL(loader, uri)
            }
            boolean runnerServicesFound = false
            for (URI uri : uris) {
                // TODO: check artifact type, jar vs library, etc.
                File file = new File(uri)
                GrapeUtil.processExtensionMethods(loader, file)
                Collection<String> services = GrapeUtil.processMetaInfServices(loader, file)
                if (!runnerServicesFound) {
                    runnerServicesFound = GrapeUtil.checkForRunner(services)
                }
            }
            GrapeUtil.processDeferredExtensionModules()
            if (runnerServicesFound) {
                GrapeUtil.registryLoad(loader)
            }
        } catch (Exception e) {
            // clean-up the state first
            Set<IvyGrabRecord> grabRecordsForCurrLoader = getLoadedDepsForLoader(loader)
            grabRecordsForCurrLoader.removeAll(grabRecordsForCurrDependencies)
            grabRecordsForCurrDependencies.clear()

            if (args.noExceptions) {
                return e
            }
            throw e
        }
        null
    }

    /**
     * Resolves the supplied grab records with Ivy.
     *
     * @param args the resolution arguments
     * @param grabRecords the dependencies to resolve
     * @return the Ivy resolve report
     */
    ResolveReport getDependencies(Map args, IvyGrabRecord... grabRecords) {
        def cacheManager = ivyInstance.getResolutionCacheManager()
        def millis = System.currentTimeMillis()
        def md = new DefaultModuleDescriptor(ModuleRevisionId.newInstance('caller', 'all-caller', 'working' + millis.toString()[-2..-1]), 'integration', null, true)
        md.addConfiguration(new Configuration('default'))
        md.setLastModified(millis)

        addExcludesIfNeeded(args, md)

        for (IvyGrabRecord grabRecord : grabRecords) {
            List<String> confs = grabRecord.conf ?: ['*']
            DefaultDependencyDescriptor dd = (DefaultDependencyDescriptor) md.getDependencies().find {
                it.getDependencyRevisionId() == grabRecord.mrid
            }
            if (!dd) {
                dd = new DefaultDependencyDescriptor(md, grabRecord.mrid, grabRecord.force, grabRecord.changing, grabRecord.transitive)
                confs.each { conf -> dd.addDependencyConfiguration('default', conf) }
                md.addDependency(dd)
            }

            if (grabRecord.classifier != null
                    || (grabRecord.ext != null && grabRecord.ext != 'jar')
                    || (grabRecord.type != null && grabRecord.type != 'jar')) {
                // add artifact descriptor to dependency descriptor
                def dad = new DefaultDependencyArtifactDescriptor(dd, grabRecord.mrid.name, grabRecord.type ?: 'jar', grabRecord.ext ?: 'jar', null, grabRecord.classifier ? [classifier: grabRecord.classifier] : null)
                confs.each { conf -> dd.addDependencyArtifact(conf, dad) }
            }
        }

        // resolve grab and dependencies
        def resolveOptions = new ResolveOptions(
            confs: DEFAULT_CONF as String[], outputReport: false,
            validate: (args.containsKey('validate') ? (boolean) args.validate : false)
        )
        ivyInstance.getSettings().setDefaultResolver(args.autoDownload ? 'downloadGrapes' : 'cachedGrapes')
        if (args.disableChecksums) {
            ivyInstance.getSettings().setVariable('ivy.checksums', '')
        }
        boolean reportDownloads = Boolean.getBoolean('groovy.grape.report.downloads')
        if (reportDownloads) {
            addIvyListener()
        }

        ResolveReport report = null
        int attempt = 8 // max of 8 times
        while (true) {
            try {
                report = ivyInstance.resolve(md, resolveOptions)
                break
            } catch (IOException e) {
                if (attempt--) {
                    if (reportDownloads) System.err.println('Grab Error: retrying...')
                    sleep(attempt > 4 ? 350 : 1000)
                    continue
                }
                throw new RuntimeException("Error grabbing grapes -- ${e.getMessage()}")
            }
        }

        if (report.hasError()) {
            throw new RuntimeException("Error grabbing Grapes -- ${report.getAllProblemMessages()}${diagnoseHalfPopulatedLocalM2(report)}")
        }
        if (report.getDownloadSize() && reportDownloads) {
            System.err.println("Downloaded ${report.getDownloadSize() >> 10} Kbytes in ${report.getDownloadTime()}ms:\n  ${report.getAllArtifactsReports()*.toString().join('\n  ')}")
        }

        if (!args.preserveFiles) {
            def revision = report.getModuleDescriptor().getModuleRevisionId()
            cacheManager.getResolvedIvyPropertiesInCache(revision).delete()
            cacheManager.getResolvedIvyFileInCache(revision).delete()
        }

        report
    }

    /**
     * When a download fails, check whether the local Maven cache has the POM but
     * not the primary artifact for any failed dependency. Ivy binds artifact
     * downloads to the resolver that resolved the descriptor, so a localm2 with
     * only the POM blocks the chain from falling through to Maven Central.
     */
    private static String diagnoseHalfPopulatedLocalM2(ResolveReport report) {
        File m2root = new File(System.getProperty('user.home'), '.m2/repository')
        if (!m2root.isDirectory()) return ''
        StringBuilder hint = new StringBuilder()
        Set<String> seen = new LinkedHashSet<String>()
        // Artifact-level failures ("download failed: g#a;v!a.jar") — primary half-population.
        for (ArtifactDownloadReport adr : report.getFailedArtifactsReports()) {
            String classifier = (String) adr.getArtifact().getExtraAttribute('classifier')
            appendHintForCoord(adr.getArtifact().getModuleRevisionId(),
                    adr.getArtifact().getName(),
                    adr.getArtifact().getExt() ?: 'jar',
                    classifier, m2root, hint, seen)
        }
        // Dependency-level failures ("unresolved dependency: g#a;v not found") — typical when
        // the JAR-only-in-localm2 case combines with a transient Central descriptor lookup miss.
        for (IvyNode node : report.getUnresolvedDependencies()) {
            appendHintForCoord(node.getId(), node.getId().getName(), 'jar', null, m2root, hint, seen)
        }
        return hint.toString()
    }

    private static void appendHintForCoord(ModuleRevisionId mrid, String artName, String ext,
                                           String classifier, File m2root, StringBuilder hint,
                                           Set<String> seen) {
        String org = mrid.getOrganisation()
        String mod = mrid.getName()
        String rev = mrid.getRevision()
        String coord = "${org}:${mod}:${rev}".toString()
        if (!seen.add(coord)) return
        File dir = new File(m2root, "${org.replace('.', '/')}/${mod}/${rev}")
        if (!dir.isDirectory()) return
        File pom = new File(dir, "${mod}-${rev}.pom")
        String suffix = classifier ? "-${classifier}" : ''
        File primary = new File(dir, "${artName}-${rev}${suffix}.${ext}")
        if (pom.exists() && !primary.exists()) {
            File grapeIvyXml = new File(System.getProperty('user.home'),
                    ".groovy/grapes/${org}/${mod}/ivy-${rev}.xml")
            hint.append('\nHint: ').append(coord)
                .append(' has a POM but no ').append(ext).append(' in your local Maven cache.\n')
                .append('Either run:  mvn dependency:get -Dartifact=').append(coord).append('\n')
                .append('or remove these so Grape can fetch from Maven Central:\n')
                .append('  ').append(dir).append('\n')
                .append('  ').append(grapeIvyXml).append(' (and ivy-')
                .append(rev).append('.xml.original, ivydata-').append(rev).append('.properties)')
        } else if (primary.exists() && !pom.exists()) {
            hint.append('\nHint: ').append(coord)
                .append(' has a ').append(ext).append(' but no POM in your local Maven cache.\n')
                .append('Ivy needs the POM to resolve the descriptor; without it the chain falls through ')
                .append('to Maven Central and any transient Central failure surfaces as "not found".\n')
                .append('Either run:  mvn dependency:get -Dartifact=').append(coord).append('\n')
                .append('or remove ').append(dir).append(' to force a clean fetch.')
        }
    }

    private addIvyListener() {
        ivyInstance.eventManager.addIvyListener { ivyEvent ->
            switch (ivyEvent) {
            case StartResolveEvent:
                ((StartResolveEvent) ivyEvent).getModuleDescriptor().getDependencies().each {
                    def name = it.toString()
                    if (resolvedDependencies.add(name)) {
                        System.err.println("Resolving $name")
                    }
                }
                break
            case PrepareDownloadEvent:
                ((PrepareDownloadEvent) ivyEvent).getArtifacts().each {
                    def name = it.toString()
                    if (downloadedArtifacts.add(name)) {
                        System.err.println("Preparing to download artifact $name")
                    }
                }
                break
            }
        }
    }

    /**
     * Removes a cached artifact version from the grape cache.
     *
     * @param group the artifact group
     * @param module the artifact module
     * @param rev the artifact revision
     */
    void uninstallArtifact(String group, String module, String rev) {
        // TODO: consider transitive uninstall as an option
        Pattern ivyFilePattern = ~/ivy-(.*)\.xml/ // TODO: get pattern from ivy conf
        grapeCacheDir.eachDir { File groupDir ->
            if (groupDir.getName() == group) groupDir.eachDir { File moduleDir ->
                if (moduleDir.getName() == module) moduleDir.eachFileMatch(ivyFilePattern) { File ivyFile ->
                    def m = ivyFilePattern.matcher(ivyFile.getName())
                    if (m.matches() && m.group(1) == rev) {
                        // TODO: handle other types? e.g. 'dlls'
                        def jardir = new File(moduleDir, 'jars')
                        if (!jardir.exists()) return
                        def dbf = DocumentBuilderFactory.newInstance()
                        try {
                            dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                            dbf.setFeature('http://apache.org/xml/features/disallow-doctype-decl', true)
                        } catch (ParserConfigurationException ignored) {
                            // feature not supported by this JAXP impl
                        }
                        dbf.setXIncludeAware(false)
                        dbf.setExpandEntityReferences(false)
                        def db = dbf.newDocumentBuilder()
                        def root = db.parse(ivyFile).getDocumentElement()
                        def publis = root.getElementsByTagName('publications')
                        for (int i = 0; i < publis.length; i += 1) {
                            def artifacts = ((Element) publis.item(i)).getElementsByTagName('artifact')
                            processArtifacts(artifacts, rev, jardir)
                        }
                        ivyFile.delete()
                    }
                }
            }
        }
    }

    private void processArtifacts(org.w3c.dom.NodeList artifacts, String rev, File jardir) {
        for (int i = 0, n = artifacts.getLength(); i < n; i += 1) {
            org.w3c.dom.Node artifact = artifacts.item(i)
            def attrs = artifact.getAttributes()
            def name = attrs.getNamedItem('name').getTextContent() + "-$rev"
            def classifier = attrs.getNamedItemNS('m', 'classifier')?.getTextContent()
            if (classifier) name += "-$classifier"
            name += ".${attrs.getNamedItem('ext').getTextContent()}"
            def jarfile = new File(jardir, name)
            if (!isWithin(jardir, jarfile)) {
                // the name comes from a cached descriptor; a value carrying a path separator or
                // a ".." segment would otherwise delete a file outside the module's jars directory
                System.err.println("Skipping ${name}: artifact path escapes the module cache directory")
                continue
            }
            if (jarfile.exists()) {
                System.err.println("Deleting ${jarfile.getName()}")
                jarfile.delete()
            }
        }
    }

    /**
     * Whether {@code file} resolves to a location inside {@code dir}. Uses canonical paths, so a
     * {@code ..} segment or a path separator in the name — or a symbolic link along the way —
     * cannot carry the resolved file out of the directory.
     *
     * @param dir the directory the file must stay within
     * @param file the candidate file
     * @return whether the file is contained in the directory
     */
    private static boolean isWithin(File dir, File file) {
        try {
            Path root = dir.canonicalFile.toPath()
            Path target = file.canonicalFile.toPath()
            target.startsWith(root)
        } catch (IOException ignored) {
            false
        }
    }

    private addExcludesIfNeeded(Map args, DefaultModuleDescriptor md) {
        args.excludes?.each { Map<String, String> map ->
            def excludeRule = new DefaultExcludeRule(
                    new ArtifactId(
                            new ModuleId(map.group, map.module),
                            PatternMatcher.ANY_EXPRESSION,
                            PatternMatcher.ANY_EXPRESSION,
                            PatternMatcher.ANY_EXPRESSION),
                    ExactPatternMatcher.INSTANCE,
                    null)
            excludeRule.addConfiguration('default')
            md.addExcludeRule(excludeRule)
        }
    }

    /**
     * Enumerates cached grapes by group, module, and version.
     *
     * @return the cached grape coordinates
     */
    @Override
    Map<String, Map<String, List<String>>> enumerateGrapes() {
        Map<String, Map<String, List<String>>> bunches = [:]
        Pattern ivyFilePattern = ~/ivy-(.*)\.xml/ // TODO: get pattern from ivy conf
        grapeCacheDir.eachDir { File groupDir ->
            Map<String, List<String>> grapes = [:]
            bunches[groupDir.getName()] = grapes
            groupDir.eachDir { File moduleDir ->
                List<String> versions = []
                moduleDir.eachFileMatch(ivyFilePattern) { File ivyFile ->
                    def m = ivyFilePattern.matcher(ivyFile.getName())
                    if (m.matches()) versions.add(m.group(1))
                }
                grapes[moduleDir.getName()] = versions
            }
        }
        bunches
    }

    /**
     * Resolves dependencies using the implicit target class loader.
     *
     * @param args the resolution arguments
     * @param dependencies the dependencies to resolve
     * @return the resolved artifact URIs
     */
    @Override
    URI[] resolve(Map args, Map... dependencies) {
        resolve(args, null, dependencies)
    }

    /**
     * Resolves dependencies and optionally collects dependency metadata.
     *
     * @param args the resolution arguments
     * @param depsInfo the optional dependency metadata sink
     * @param dependencies the dependencies to resolve
     * @return the resolved artifact URIs
     */
    @Override
    URI[] resolve(Map args, List depsInfo, Map... dependencies) {
        // identify the target classloader early, so we fail before checking repositories
        ClassLoader loader = chooseClassLoader(
                refObject: args.remove('refObject'),
                classLoader: args.remove('classLoader'),
                calleeDepth: args.calleeDepth ?: DEFAULT_CALLEE_DEPTH,
        )

        // check for non-fail null
        // if we were in fail mode we would have already thrown an exception
        if (!loader) {
            return new URI[0]
        }

        resolve(loader, args, depsInfo, dependencies)
    }

    /**
     * Resolves dependencies for an explicit class loader.
     *
     * @param loader the target class loader
     * @param args the resolution arguments
     * @param dependencies the dependencies to resolve
     * @return the resolved artifact URIs
     */
    URI[] resolve(ClassLoader loader, Map args, Map... dependencies) {
        resolve(loader, args, null, dependencies)
    }

    /**
     * Resolves dependencies for an explicit class loader and optional metadata sink.
     *
     * @param loader the target class loader
     * @param args the resolution arguments
     * @param depsInfo the optional dependency metadata sink
     * @param dependencies the dependencies to resolve
     * @return the resolved artifact URIs
     */
    URI[] resolve(ClassLoader loader, Map args, List depsInfo, Map... dependencies) {
        // check the kill switch
        if (!enableGrapes) {
            return new URI[0]
        }

        boolean populateDepsInfo = (depsInfo != null)
        Set<IvyGrabRecord> localDeps = getLoadedDepsForLoader(loader)
        dependencies.each { Map dep ->
            IvyGrabRecord igr = createGrabRecord(dep)
            grabRecordsForCurrDependencies.add(igr)
            localDeps.add(igr)
        }
        // the call to reverse ensures that the newest additions are in
        // front causing existing dependencies to come last and thus
        // claiming higher priority.  Thus when module versions clash we
        // err on the side of using the class already loaded into the
        // classloader rather than adding another jar of the same module
        // with a different version
        ResolveReport report = null
        try {
            report = getDependencies(args, (localDeps as IvyGrabRecord[]).reverse(true))
        } catch (Exception e) {
            localDeps.removeAll(grabRecordsForCurrDependencies)
            grabRecordsForCurrDependencies.clear()
            throw e
        }

        List<URI> results = []
        for (ArtifactDownloadReport adl : report.getAllArtifactsReports()) {
            // TODO: check artifact type, jar vs library, etc.
            def adlLocalFile = adl.getLocalFile()
            if (adlLocalFile) {
                results.add(adlLocalFile.toURI())
            }
        }

        if (populateDepsInfo) {
            report.getDependencies().each { ivyNode ->
                def id = ivyNode.id
                depsInfo << ['group': id.organisation, 'module': id.name, 'revision': id.revision]
            }
        }

        results as URI[]
    }

    private Set<IvyGrabRecord> getLoadedDepsForLoader(ClassLoader loader) {
        // use a LinkedHashSet to preserve the initial insertion order
        loadedDeps.computeIfAbsent(loader, k -> [] as LinkedHashSet)
    }

    /**
     * Lists dependencies already loaded into the supplied class loader.
     *
     * @param classLoader the class loader to inspect
     * @return the loaded dependency descriptors
     */
    @Override
    Map[] listDependencies(ClassLoader classLoader) {
        List<? extends Map> results = loadedDeps[classLoader]?.collect { IvyGrabRecord grabbed ->
            Map<String, Object> dep = [
                    group  : grabbed.mrid.getOrganisation(),
                    module : grabbed.mrid.getName(),
                    version: grabbed.mrid.getRevision()
            ]
            if (grabbed.conf != DEFAULT_CONF) {
                dep.conf = grabbed.conf
            }
            if (grabbed.changing) {
                dep.changing = grabbed.changing
            }
            if (!grabbed.transitive) {
                dep.transitive = grabbed.transitive
            }
            if (!grabbed.force) {
                dep.force = grabbed.force
            }
            if (grabbed.classifier) {
                dep.classifier = grabbed.classifier
            }
            if (grabbed.ext) {
                dep.ext = grabbed.ext
            }
            if (grabbed.type) {
                dep.type = grabbed.type
            }
            dep
        }
        results as Map[]
    }

    /**
     * Adds a resolver to the front of the Ivy resolver chain.
     *
     * @param args the resolver configuration
     */
    @Override
    void addResolver(@NamedParams([
        @NamedParam(value='name', type=String, required=true),
        @NamedParam(value='root', type=String, required=true),
        @NamedParam(value='m2Compatible', type=Boolean, required=false)
    ]) Map<String, Object> args) {
        def resolver = new IBiblioResolver(
            name: (String) args.name,
            root: (String) args.root,
            settings: (ResolverSettings) settings,
            m2compatible: (boolean) args.getOrDefault('m2Compatible', Boolean.TRUE)
        )
        // GROOVY-12640: use the timeouts of the configured resolvers, if any
        if (settings.getTimeoutConstraint(GRAPE_TIMEOUT_CONSTRAINT) != null) {
            resolver.setTimeoutConstraint(GRAPE_TIMEOUT_CONSTRAINT)
            resolver.validate()
        }

        def chainResolver = (ChainResolver) settings.getResolver('downloadGrapes')
        chainResolver.resolvers.add(0, resolver)

        ivyInstance = Ivy.newInstance(settings)
        resolvedDependencies = []
        downloadedArtifacts = []
    }

    /**
     * Creates an Ivy listener from a progress closure.
     *
     * @param c the progress callback
     * @return the corresponding Ivy listener
     */
    IvyListener makeIvyListener(Closure c) {
        [progress: c] as IvyListener
    }

    /**
     * Sets the Ivy logging verbosity.
     *
     * @param level the grape logging level
     */
    @Override
    void setLoggingLevel(int level) {
        // Map numeric level (from grape -q/-w/-i/-V/-d flags) to JUL level
        // for the platform logging backed Ivy logger.
        // 0=quiet/errors only, 1=warn, 2=info, 3=verbose, 4=debug
        Level julLevel
        switch (level) {
            case 0:
                julLevel = Level.SEVERE
                break
            case 1:
                julLevel = Level.WARNING
                break
            case 2:
                julLevel = Level.INFO
                break
            case 3:
                julLevel = Level.FINE
                break
            case 4:
                julLevel = Level.FINEST
                break
            default:
                julLevel = Level.INFO
        }
        Logger.getLogger('groovy.grape.ivy').setLevel(julLevel)
    }
}

/**
 * Value object describing a grabbed Ivy dependency.
 */
@CompileStatic
@EqualsAndHashCode
class IvyGrabRecord {
    /** Ivy module revision coordinates. */
    ModuleRevisionId mrid
    /** Requested Ivy configurations. */
    List<String> conf
    /** Requested extension. */
    String ext
    /** Requested artifact type. */
    String type
    /** Requested classifier. */
    String classifier
    /** Whether this dependency is forced. */
    boolean force
    /** Whether this dependency may change over time. */
    boolean changing
    /** Whether transitive dependencies should be resolved. */
    boolean transitive
}
