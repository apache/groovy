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
package groovy.grape.maven

import groovy.grape.Grape
import org.eclipse.aether.transfer.ChecksumFailureException
import org.junit.jupiter.api.Test

import java.nio.file.Files
import java.util.jar.JarOutputStream

import static groovy.test.GroovyAssert.shouldFail

final class GrapeMavenTest {
    private static File writeEmptyJar(File jarFile) {
        jarFile.parentFile.mkdirs()
        jarFile.withOutputStream { os ->
            new JarOutputStream(os).close()
        }
        jarFile
    }

    private static void deleteCachedGroup(String groupId) {
        File cachedGroupDir = new File(GrapeMaven.grapeCacheDir, groupId.replace('.' as char, File.separatorChar))
        if (cachedGroupDir.exists()) {
            cachedGroupDir.deleteDir()
        }
    }

    private static File writePom(File pomFile, String groupId, String artifactId, String version,
                                 List<Map<String, Object>> deps = [], List<Map<String, Object>> managedDeps = []) {
        pomFile.parentFile.mkdirs()
        String depsXml = dependenciesXml(deps)
        String managedXml = managedDeps ? """\
  <dependencyManagement>
    <dependencies>
${dependenciesXml(managedDeps)}
    </dependencies>
  </dependencyManagement>
""" : ''

        pomFile.text = (
"""<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
  <modelVersion>4.0.0</modelVersion>
  <groupId>${groupId}</groupId>
  <artifactId>${artifactId}</artifactId>
  <version>${version}</version>
  <packaging>jar</packaging>
${managedXml}  <dependencies>
${depsXml}
  </dependencies>
</project>
"""
        )
        pomFile
    }

    private static String dependenciesXml(List<Map<String, Object>> deps) {
        deps.collect { Map<String, Object> dep ->
            String optionalXml = dep.optional ? '\n      <optional>true</optional>' : ''
            if (dep.exclude) {
                optionalXml += "\n      <exclusions><exclusion><groupId>${dep.groupId}</groupId><artifactId>${dep.exclude}</artifactId></exclusion></exclusions>"
            }
            """\
    <dependency>
      <groupId>${dep.groupId}</groupId>
      <artifactId>${dep.artifactId}</artifactId>
      <version>${dep.version}</version>
      <scope>compile</scope>${optionalXml}
    </dependency>""".stripIndent()
        }.join('\n')
    }

    private static void publishArtifact(File repoDir, String groupId, String artifactId, String version,
                                        List<Map<String, Object>> deps = [], List<Map<String, Object>> managedDeps = []) {
        String relPath = groupId.replace('.', '/') + "/${artifactId}/${version}"
        File artifactDir = new File(repoDir, relPath)
        writePom(new File(artifactDir, "${artifactId}-${version}.pom"), groupId, artifactId, version, deps, managedDeps)
        writeEmptyJar(new File(artifactDir, "${artifactId}-${version}.jar"))
    }

    private static Set<String> jarNames(GroovyClassLoader loader) {
        loader.URLs.collect { url -> url.path.split('/')[-1] } as Set
    }

    @Test
    void testResolveReturnsUris() {
        URI[] uris = Grape.resolve([autoDownload: true, classLoader: new GroovyClassLoader()],
            [groupId: 'commons-logging', artifactId: 'commons-logging', version: '1.2'])

        assert uris.length > 0
        assert uris.any { it.toString().contains('commons-logging-1.2') }
    }

    @Test
    void testListDependenciesAfterGrab() {
        def loader = new GroovyClassLoader()

        Grape.grab(classLoader: loader,
            [groupId: 'commons-logging', artifactId: 'commons-logging', version: '1.2'])

        Map[] loadedDependencies = Grape.listDependencies(loader)
        assert loadedDependencies.find {
            it.group == 'commons-logging' && it.module == 'commons-logging' && it.version == '1.2'
        }
    }

    @Test
    void testNonTransitiveGrabResolvesOnlyDirectArtifact() {
        URI[] uris = Grape.resolve([autoDownload: true, classLoader: new GroovyClassLoader()],
            [groupId: 'org.apache.httpcomponents', artifactId: 'httpclient', version: '4.5.14', transitive: false])

        assert uris.any { it.toString().contains('httpclient-4.5.14') }
        assert !uris.any { it.toString().contains('httpcore-') }
    }

    @Test
    void testClassifierResolvesJsonLibJdk15() {
        def loader = new GroovyClassLoader()

        Grape.grab(classLoader: loader,
            [groupId: 'net.sf.json-lib', artifactId: 'json-lib', version: '2.2.3', classifier: 'jdk15'])

        Set jars = jarNames(loader)
        assert jars.any { it == 'json-lib-2.2.3-jdk15.jar' }
        assert jars.any { it.startsWith('ezmorph-') }
    }

    @Test
    void testOptionalDependencyIsNotPulledTransitively() {
        File tempRoot = Files.createTempDirectory('grape-maven-optional-test').toFile()
        File repoDir = new File(tempRoot, 'repo')

        String g = 'dev.grape.optional'
        deleteCachedGroup(g)
        publishArtifact(repoDir, g, 'dep-required', '1.0.0')
        publishArtifact(repoDir, g, 'dep-optional', '1.0.0')
        publishArtifact(repoDir, g, 'root-artifact', '1.0.0', [
            [groupId: g, artifactId: 'dep-required', version: '1.0.0', optional: false],
            [groupId: g, artifactId: 'dep-optional', version: '1.0.0', optional: true],
        ])

        Grape.addResolver(name: 'local-optional-test', root: repoDir.toURI().toString(), m2Compatible: true)
        URI[] uris = Grape.resolve([autoDownload: true, classLoader: new GroovyClassLoader()],
            [groupId: g, artifactId: 'root-artifact', version: '1.0.0'])

        assert uris.any { it.toString().contains('root-artifact-1.0.0.jar') }
        assert uris.any { it.toString().contains('dep-required-1.0.0.jar') }
        assert !uris.any { it.toString().contains('dep-optional-1.0.0.jar') }
    }

    /** The names of the jars that {@code root:1.0} brings, from a new repository filled by the body. */
    private static List<String> resolveRoot(Map resolveArgs = [:], String groupId, Closure publish) {
        File repoDir = Files.createTempDirectory('grape-maven-conflict-test').toFile()
        deleteCachedGroup(groupId)
        try {
            publish { Map args = [:], String artifactId, String version, Map<String, Object>... deps ->
                publishArtifact(repoDir, groupId, artifactId, version,
                    deps.collect { [groupId: groupId] + it }, args.managed.collect { [groupId: groupId] + it })
            }
            List<String> jars = null
            withResolver(groupId, repoDir.toURI().toString()) {
                jars = resolve(resolveArgs, groupId, 'root', '1.0').collect { it.path.tokenize('/').last() }
            }
            return jars
        } finally {
            repoDir.deleteDir()
            deleteCachedGroup(groupId)
        }
    }

    @Test
    void testOneVersionOfEachDependencyIsUsed() {
        List<String> jars = resolveRoot('dev.grape.conflict') { publish ->
            publish('shared', '1.0')
            publish('shared', '2.0')
            publish('left', '1.0', [artifactId: 'shared', version: '1.0'])
            publish('right', '1.0', [artifactId: 'shared', version: '2.0'])
            publish('root', '1.0', [artifactId: 'left', version: '1.0'], [artifactId: 'right', version: '1.0'])
        }

        // both are as near to the root, so the first declared is used, as in a Maven build
        assert jars.toSorted() == ['left-1.0.jar', 'right-1.0.jar', 'root-1.0.jar', 'shared-1.0.jar']
    }

    @Test
    void testNearestVersionOfADependencyIsUsed() {
        List<String> jars = resolveRoot('dev.grape.nearest') { publish ->
            publish('shared', '1.0')
            publish('shared', '2.0')
            publish('left', '1.0', [artifactId: 'shared', version: '1.0'])
            publish('root', '1.0', [artifactId: 'left', version: '1.0'], [artifactId: 'shared', version: '2.0'])
        }

        assert jars.toSorted() == ['left-1.0.jar', 'root-1.0.jar', 'shared-2.0.jar']
    }

    @Test
    void testDependencyUsedTwiceIsReturnedOnce() {
        List<String> jars = resolveRoot('dev.grape.diamond') { publish ->
            publish('shared', '1.0')
            publish('left', '1.0', [artifactId: 'shared', version: '1.0'])
            publish('right', '1.0', [artifactId: 'shared', version: '1.0'])
            publish('root', '1.0', [artifactId: 'left', version: '1.0'], [artifactId: 'right', version: '1.0'])
        }

        assert jars.toSorted() == ['left-1.0.jar', 'right-1.0.jar', 'root-1.0.jar', 'shared-1.0.jar']
    }

    @Test
    void testDependencyManagementAppliesToTransitiveDependencies() {
        List<String> jars = resolveRoot('dev.grape.managed') { publish ->
            publish('shared', '1.0')
            publish('shared', '1.1')
            publish('left', '1.0', [artifactId: 'shared', version: '1.0'])
            publish('root', '1.0', [artifactId: 'left', version: '1.0'], managed: [[artifactId: 'shared', version: '1.1']])
        }

        assert jars.toSorted() == ['left-1.0.jar', 'root-1.0.jar', 'shared-1.1.jar']
    }

    @Test
    void testExclusionsInPomAreHonoured() {
        List<String> jars = resolveRoot('dev.grape.pomexclusion') { publish ->
            publish('unwanted', '1.0')
            publish('wanted', '1.0')
            publish('left', '1.0', [artifactId: 'unwanted', version: '1.0'], [artifactId: 'wanted', version: '1.0'])
            publish('root', '1.0', [artifactId: 'left', version: '1.0', exclude: 'unwanted'])
        }

        assert jars.toSorted() == ['left-1.0.jar', 'root-1.0.jar', 'wanted-1.0.jar']
    }

    @Test
    void testGrabExcludeKeepsDependenciesThatOthersNeed() {
        String g = 'dev.grape.grabexclude'
        List<String> jars = resolveRoot(g, excludes: [[group: g, module: 'left']]) { publish ->
            publish('shared', '1.0')
            publish('shared', '2.0')
            publish('left', '1.0', [artifactId: 'shared', version: '1.0'])
            publish('right', '1.0', [artifactId: 'shared', version: '2.0'])
            publish('root', '1.0', [artifactId: 'left', version: '1.0'], [artifactId: 'right', version: '1.0'])
        }

        assert !jars.any { it.startsWith('left-') }
        assert jars.count { it.startsWith('shared-') } == 1
    }

    @Test
    void testTransitiveFalseInGrabCoordinates() {
        File repoDir = Files.createTempDirectory('grape-maven-nontransitive-test').toFile()
        String g = 'dev.grape.nontransitive'
        deleteCachedGroup(g)
        publishArtifact(repoDir, g, 'shared', '1.0')
        publishArtifact(repoDir, g, 'root', '1.0', [[groupId: g, artifactId: 'shared', version: '1.0']])

        withResolver(g, repoDir.toURI().toString()) {
            ['': ['root-1.0.jar', 'shared-1.0.jar'], ';transitive=false': ['root-1.0.jar']].each { suffix, expected ->
                def loader = new GroovyClassLoader()
                loader.parseClass("@Grab('$g:root:1.0$suffix') import java.lang.Object")
                assert jarNames(loader) == expected as Set
            }
        }
    }

    @Test
    void testArtifactWithoutChecksumsResolves() {
        File repoDir = new File(Files.createTempDirectory('grape-maven-nochecksum-test').toFile(), 'repo')

        String g = 'dev.grape.nochecksum'
        deleteCachedGroup(g)
        publishArtifact(repoDir, g, 'plain', '1.0.0')

        Grape.addResolver(name: 'local-nochecksum-test', root: repoDir.toURI().toString(), m2Compatible: true)
        URI[] uris = Grape.resolve([autoDownload: true, classLoader: new GroovyClassLoader()],
            [groupId: g, artifactId: 'plain', version: '1.0.0'])

        // A repository that publishes no .sha1/.md5 must still resolve, matching the Ivy engine.
        assert uris.any { it.toString().contains('plain-1.0.0.jar') }
    }

    @Test
    void testArtifactWithMismatchedChecksumIsRejected() {
        File repoDir = new File(Files.createTempDirectory('grape-maven-badchecksum-test').toFile(), 'repo')

        String g = 'dev.grape.badchecksum'
        deleteCachedGroup(g)
        publishArtifact(repoDir, g, 'tampered', '1.0.0')

        // Publish a checksum that does not describe the jar, as a tampered mirror would.
        File artifactDir = new File(repoDir, g.replace('.', '/') + '/tampered/1.0.0')
        new File(artifactDir, 'tampered-1.0.0.jar.sha1').text = '0' * 40

        Grape.addResolver(name: 'local-badchecksum-test', root: repoDir.toURI().toString(), m2Compatible: true)
        def ex = shouldFail {
            Grape.resolve([autoDownload: true, classLoader: new GroovyClassLoader()],
                [groupId: g, artifactId: 'tampered', version: '1.0.0'])
        }

        // Ensure it failed for the checksum, not for some unrelated resolution problem.
        assert hasCauseOfType(ex, ChecksumFailureException)
    }

    /** Runs the body with a new, empty {@code user.home}, which also holds {@code .m2}. */
    private static void withUserHome(Closure body) {
        String saved = System.getProperty('user.home')
        File home = Files.createTempDirectory('grape-maven-home').toFile()
        System.setProperty('user.home', home.path)
        try {
            body(home)
        } finally {
            System.setProperty('user.home', saved)
            home.deleteDir()
        }
    }

    /** Runs the body with an extra resolver, which is removed afterwards. */
    private static void withResolver(String name, String root, Closure body) {
        Grape.addResolver(name: name, root: root, m2Compatible: true)
        try {
            body()
        } finally {
            ((GrapeMaven) Grape.instance).repos.removeIf { it.id == name }
        }
    }

    private static URI[] resolve(Map args = [:], String groupId, String artifactId, String version) {
        Grape.resolve([autoDownload: true, classLoader: new GroovyClassLoader()] + args,
            [groupId: groupId, artifactId: artifactId, version: version])
    }

    private static boolean isUnder(URI uri, File dir) {
        new File(uri).canonicalPath.startsWith(dir.canonicalPath + File.separator)
    }

    @Test
    void testArtifactInLocalMavenRepositoryIsUsedInPlace() {
        withUserHome {
            String g = 'dev.grape.localm2'
            deleteCachedGroup(g)
            publishArtifact(GrapeMaven.localMavenRepositoryDir, g, 'installed', '1.0.0')

            URI[] uris = resolve(g, 'installed', '1.0.0')

            assert uris.size() == 1
            assert isUnder(uris[0], GrapeMaven.localMavenRepositoryDir)
            assert !new File(GrapeMaven.grapeCacheDir, 'dev/grape/localm2').exists()
        }
    }

    @Test
    void testTransitiveDependenciesFromLocalMavenRepository() {
        withUserHome {
            String g = 'dev.grape.localm2.transitive'
            deleteCachedGroup(g)
            publishArtifact(GrapeMaven.localMavenRepositoryDir, g, 'dep', '1.0.0')
            publishArtifact(GrapeMaven.localMavenRepositoryDir, g, 'root', '1.0.0', [[groupId: g, artifactId: 'dep', version: '1.0.0']])

            URI[] uris = resolve(g, 'root', '1.0.0')

            assert uris.collect { it.path.split('/')[-1] } as Set == ['root-1.0.0.jar', 'dep-1.0.0.jar'] as Set
        }
    }

    @Test
    void testPomWithoutJarInLocalMavenRepositoryFallsThroughToRemote() {
        withUserHome {
            String g = 'dev.grape.localm2.halfpopulated'
            deleteCachedGroup(g)
            writePom(new File(GrapeMaven.localMavenRepositoryDir, 'dev/grape/localm2/halfpopulated/half/1.0.0/half-1.0.0.pom'), g, 'half', '1.0.0')
            File repoDir = new File(Files.createTempDirectory('grape-maven-half-test').toFile(), 'repo')
            publishArtifact(repoDir, g, 'half', '1.0.0')

            withResolver('local-half-test', repoDir.toURI().toString()) {
                URI[] uris = resolve(g, 'half', '1.0.0')

                assert uris.size() == 1
                assert isUnder(uris[0], GrapeMaven.grapeCacheDir)
            }
        }
    }

    @Test
    void testGrapeCacheIsSearchedBeforeLocalMavenRepository() {
        withUserHome {
            String g = 'dev.grape.localm2.precedence'
            deleteCachedGroup(g)
            publishArtifact(GrapeMaven.grapeCacheDir, g, 'both', '1.0.0')
            publishArtifact(GrapeMaven.localMavenRepositoryDir, g, 'both', '1.0.0')

            URI[] uris = resolve(g, 'both', '1.0.0')

            assert isUnder(uris[0], GrapeMaven.grapeCacheDir)
        }
    }

    @Test
    void testVersionRangeSeesVersionsInstalledInLocalMavenRepository() {
        withUserHome {
            String g = 'dev.grape.localm2.range'
            deleteCachedGroup(g)
            File m2 = GrapeMaven.localMavenRepositoryDir
            publishArtifact(m2, g, 'ranged', '1.0.0')
            publishArtifact(m2, g, 'ranged', '1.1.0')
            // the metadata that mvn install writes
            new File(m2, 'dev/grape/localm2/range/ranged/maven-metadata-local.xml').text = """\
                <?xml version="1.0" encoding="UTF-8"?>
                <metadata>
                  <groupId>${g}</groupId>
                  <artifactId>ranged</artifactId>
                  <versioning>
                    <release>1.1.0</release>
                    <versions><version>1.0.0</version><version>1.1.0</version></versions>
                    <lastUpdated>20261201000000</lastUpdated>
                  </versioning>
                </metadata>
                """.stripIndent()

            URI[] uris = resolve(g, 'ranged', '[1.0,2.0)')

            assert uris.collect { it.path.split('/')[-1] } == ['ranged-1.1.0.jar']
        }
    }

    @Test
    void testAutoDownloadFalseOnlyUsesArtifactsAlreadyCached() {
        String g = 'dev.grape.offline'
        deleteCachedGroup(g)
        File repoDir = new File(Files.createTempDirectory('grape-maven-offline-test').toFile(), 'repo')
        publishArtifact(repoDir, g, 'cached', '1.0.0')
        publishArtifact(repoDir, g, 'uncached', '1.0.0')

        withResolver('local-offline-test', repoDir.toURI().toString()) {
            def ex = shouldFail { resolve(g, 'cached', '1.0.0', autoDownload: false) }
            assert ex.message.contains('offline')

            assert resolve(g, 'cached', '1.0.0').size() == 1
            URI[] uris = resolve(g, 'cached', '1.0.0', autoDownload: false)
            assert uris.size() == 1 && isUnder(uris[0], GrapeMaven.grapeCacheDir)

            ex = shouldFail { resolve(g, 'uncached', '1.0.0', autoDownload: false) }
            assert ex.message.contains('offline')
        }
    }

    @Test
    void testAutoDownloadFalseUsesLocalMavenRepository() {
        withUserHome {
            String g = 'dev.grape.offline.localm2'
            deleteCachedGroup(g)
            publishArtifact(GrapeMaven.localMavenRepositoryDir, g, 'installed', '1.0.0')

            URI[] uris = resolve(g, 'installed', '1.0.0', autoDownload: false)

            assert uris.size() == 1 && isUnder(uris[0], GrapeMaven.localMavenRepositoryDir)
        }
    }

    @Test
    void testJvmProxyPropertiesAreUsed() {
        String g = 'dev.grape.jvmproxy'
        deleteCachedGroup(g)
        File repoDir = new File(Files.createTempDirectory('grape-maven-jvmproxy-test').toFile(), 'repo')
        publishArtifact(repoDir, g, 'proxied', '1.0.0')
        def keys = ['http.proxyHost', 'http.proxyPort']
        Map<String, String> saved = keys.collectEntries { [it, System.getProperty(it)] }
        new RepositoryServer(repoDir).withCloseable { proxy ->
            System.setProperty('http.proxyHost', '127.0.0.1')
            System.setProperty('http.proxyPort', String.valueOf(proxy.port))
            try {
                // the host does not exist, so the artifact can only be fetched through the proxy
                withResolver('jvm-proxy-test', 'http://grape-proxy-test.invalid/') {
                    URI[] uris = resolve(g, 'proxied', '1.0.0')

                    assert uris.size() == 1
                    assert proxy.requests.contains('http://grape-proxy-test.invalid/dev/grape/jvmproxy/proxied/1.0.0/proxied-1.0.0.jar')
                }
            } finally {
                saved.each { k, v -> v == null ? System.clearProperty(k) : System.setProperty(k, v) }
            }
        }
    }

    /** Runs the body with a new {@code user.home} whose {@code .m2/settings.xml} has the given content. */
    private static void withSettings(String settingsXml, Closure body) {
        withUserHome { File home ->
            File settings = new File(home, '.m2/settings.xml')
            settings.parentFile.mkdirs()
            settings.text = settingsXml
            body(home)
        }
    }

    @Test
    void testMirrorFromSettingsReplacesCentral() {
        String g = 'dev.grape.settings.mirror'
        deleteCachedGroup(g)
        File mirrorDir = new File(Files.createTempDirectory('grape-maven-mirror-test').toFile(), 'repo')
        publishArtifact(mirrorDir, g, 'mirrored', '1.0.0')

        withSettings("""\
            <settings>
              <mirrors>
                <mirror>
                  <id>settings-mirror</id>
                  <mirrorOf>central</mirrorOf>
                  <url>${mirrorDir.toURI()}</url>
                </mirror>
              </mirrors>
            </settings>
            """.stripIndent()) {
            URI[] uris = resolve(g, 'mirrored', '1.0.0')

            assert uris.size() == 1 && isUnder(uris[0], GrapeMaven.grapeCacheDir)
        }
    }

    @Test
    void testServerCredentialsFromSettings() {
        String g = 'dev.grape.settings.server'
        deleteCachedGroup(g)
        File repoDir = new File(Files.createTempDirectory('grape-maven-server-test').toFile(), 'repo')
        publishArtifact(repoDir, g, 'secured', '1.0.0')
        String previous = System.getProperty('grape.test.password')
        System.setProperty('grape.test.password', 's3cret')
        try {
            new RepositoryServer(repoDir, 'grape', 's3cret').withCloseable { server ->
                withResolver('secured-test', server.url) {
                    withUserHome {
                        shouldFail { resolve(g, 'secured', '1.0.0') }
                    }
                    withSettings('''\
                        <settings>
                          <servers>
                            <server>
                              <id>secured-test</id>
                              <username>grape</username>
                              <password>${grape.test.password}</password>
                            </server>
                          </servers>
                        </settings>
                        '''.stripIndent()) {
                        URI[] uris = resolve(g, 'secured', '1.0.0')

                        assert uris.size() == 1 && isUnder(uris[0], GrapeMaven.grapeCacheDir)
                    }
                }
            }
        } finally {
            previous == null ? System.clearProperty('grape.test.password') : System.setProperty('grape.test.password', previous)
        }
    }

    @Test
    void testServerWithEncryptedPasswordIsIgnored() {
        String g = 'dev.grape.settings.encrypted'
        deleteCachedGroup(g)
        File repoDir = new File(Files.createTempDirectory('grape-maven-encrypted-test').toFile(), 'repo')
        publishArtifact(repoDir, g, 'secured', '1.0.0')
        new RepositoryServer(repoDir, 'grape', 's3cret').withCloseable { server ->
            withResolver('encrypted-test', server.url) {
                withSettings('''\
                    <settings>
                      <servers>
                        <server>
                          <id>encrypted-test</id>
                          <username>grape</username>
                          <password>{COQLCE6DU6GtcS5P=}</password>
                        </server>
                      </servers>
                    </settings>
                    '''.stripIndent()) {
                    shouldFail { resolve(g, 'secured', '1.0.0') }
                    assert !server.requests.isEmpty()
                }
            }
        }
    }

    @Test
    void testProxyFromSettings() {
        String g = 'dev.grape.settings.proxy'
        deleteCachedGroup(g)
        File repoDir = new File(Files.createTempDirectory('grape-maven-settings-proxy-test').toFile(), 'repo')
        publishArtifact(repoDir, g, 'proxied', '1.0.0')
        new RepositoryServer(repoDir).withCloseable { proxy ->
            withSettings("""\
                <settings>
                  <proxies>
                    <proxy>
                      <id>settings-proxy</id>
                      <active>true</active>
                      <protocol>http</protocol>
                      <host>127.0.0.1</host>
                      <port>${proxy.port}</port>
                    </proxy>
                  </proxies>
                </settings>
                """.stripIndent()) {
                // the host does not exist, so the artifact can only be fetched through the proxy
                withResolver('settings-proxy-test', 'http://grape-settings-proxy-test.invalid/') {
                    URI[] uris = resolve(g, 'proxied', '1.0.0')

                    assert uris.size() == 1
                    assert proxy.requests.contains('http://grape-settings-proxy-test.invalid/dev/grape/settings/proxy/proxied/1.0.0/proxied-1.0.0.jar')
                }
            }
        }
    }

    @Test
    void testLocalRepositoryFromSettings() {
        String g = 'dev.grape.settings.localrepo'
        deleteCachedGroup(g)
        File localRepo = Files.createTempDirectory('grape-maven-settings-local-repo').toFile()
        publishArtifact(localRepo, g, 'installed', '1.0.0')

        withSettings("""\
            <settings>
              <localRepository>${localRepo.path}</localRepository>
            </settings>
            """.stripIndent()) {
            URI[] uris = resolve(g, 'installed', '1.0.0')

            assert uris.size() == 1 && isUnder(uris[0], localRepo)
        }
    }

    @Test
    void testOfflineFromSettings() {
        String g = 'dev.grape.settings.offline'
        deleteCachedGroup(g)
        File repoDir = new File(Files.createTempDirectory('grape-maven-settings-offline-test').toFile(), 'repo')
        publishArtifact(repoDir, g, 'remote', '1.0.0')

        withResolver('settings-offline-test', repoDir.toURI().toString()) {
            withSettings('<settings><offline>true</offline></settings>') {
                def ex = shouldFail { resolve(g, 'remote', '1.0.0') }
                assert ex.message.contains('offline')
            }
        }
    }

    @Test
    void testUnreadableSettingsAreIgnored() {
        withSettings('<settings><mirrors>') { File home ->
            String g = 'dev.grape.settings.unreadable'
            deleteCachedGroup(g)
            publishArtifact(new File(home, '.m2/repository'), g, 'installed', '1.0.0')

            assert resolve(g, 'installed', '1.0.0').size() == 1
        }
    }

    private static boolean hasCauseOfType(Throwable t, Class<? extends Throwable> type) {
        for (Throwable c = t; c != null; c = c.cause) {
            if (type.isInstance(c)) return true
            for (Throwable s : c.suppressed) {
                if (hasCauseOfType(s, type)) return true
            }
            if (c.cause.is(c)) break
        }
        return false
    }

    @Test
    void testInvalidVersionDotDot() {
        def ex = shouldFail '''
            groovy.grape.Grape.grab(group: 'org.ejml', module: 'ejml-simple', version: '..')
        '''
        assert ex.message.contains('for version')
        assert ex.message.contains("should not contain '..'")
    }

    @Test
    void testInvalidGroupDotDot() {
        def ex = shouldFail '''
            groovy.grape.Grape.grab(group: '..', module: 'ejml-simple', version: '0.41')
        '''
        assert ex.message.contains('for group')
        assert ex.message.contains("should not contain '..'")
    }

    @Test
    void testInvalidModuleDotDot() {
        def ex = shouldFail '''
            groovy.grape.Grape.grab(group: 'org.ejml', module: '..', version: '0.41')
        '''
        assert ex.message.contains('for module')
        assert ex.message.contains("should not contain '..'")
    }

    // GROOVY-12458
    @Test
    void testGrabIntoGroovyClassLoaderAncestorOfPassedLoader() {
        File repoDir = new File(Files.createTempDirectory('grape-maven-ancestor-test').toFile(), 'repo')

        String g = 'dev.grape.ancestor'
        deleteCachedGroup(g)
        publishArtifact(repoDir, g, 'lib', '1.0.0')

        Grape.addResolver(name: 'local-ancestor-test', root: repoDir.toURI().toString(), m2Compatible: true)
        def loader = new GroovyClassLoader()
        // a host loader below the GroovyClassLoader, such as one defining compiled script classes
        def hostLoader = new ClassLoader(loader) {}
        Grape.grab(classLoader: hostLoader, [groupId: g, artifactId: 'lib', version: '1.0.0'])

        assert 'lib-1.0.0.jar' in jarNames(loader)
    }
}
