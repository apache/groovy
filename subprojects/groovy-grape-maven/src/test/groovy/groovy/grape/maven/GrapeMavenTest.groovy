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
