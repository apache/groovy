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

import groovy.transform.AutoFinal
import groovy.transform.CompileStatic
import groovy.transform.PackageScope
import org.apache.maven.api.settings.Mirror
import org.apache.maven.api.settings.Server
import org.apache.maven.api.settings.Settings
import org.apache.maven.settings.v4.SettingsStaxReader
import org.eclipse.aether.repository.Authentication
import org.eclipse.aether.repository.AuthenticationSelector
import org.eclipse.aether.repository.MirrorSelector
import org.eclipse.aether.repository.Proxy
import org.eclipse.aether.repository.ProxySelector
import org.eclipse.aether.repository.RemoteRepository
import org.eclipse.aether.util.repository.AuthenticationBuilder
import org.eclipse.aether.util.repository.DefaultAuthenticationSelector
import org.eclipse.aether.util.repository.DefaultMirrorSelector
import org.eclipse.aether.util.repository.DefaultProxySelector
import org.eclipse.aether.util.repository.JreProxySelector

import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Matcher
import java.util.regex.Pattern

import static java.lang.System.Logger.Level.WARNING

/**
 * The parts of the Maven user settings, {@code ~/.m2/settings.xml}, that apply to grabbing:
 * mirrors, proxies, server credentials, the local repository and offline mode.
 * <p>
 * Values may refer to environment variables as {@code ${env.NAME}} and to system
 * properties as {@code ${name}}. Encrypted passwords are not supported: a server
 * whose password or passphrase is encrypted is skipped, with a warning.
 */
@AutoFinal
@CompileStatic
@PackageScope
final class GrapeMavenSettings {
    private static final System.Logger LOGGER = System.getLogger(GrapeMavenSettings.name)
    /** Warnings already logged, so that each is logged once rather than on every grab. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet()
    private static final Pattern PLACEHOLDER = ~/\$\{([^}]+)}/
    /** A password encrypted by Maven, such as {@code {COQLCE6DU6GtcS5P=}}. */
    private static final Pattern ENCRYPTED = ~/^\{.*}$/

    /** The local Maven repository named by the settings, or {@code null}. */
    final File localRepository
    /** Whether the settings ask for offline resolution. */
    final boolean offline
    final MirrorSelector mirrorSelector
    /** Proxies from the settings, then from the JVM proxy properties. */
    final ProxySelector proxySelector
    final AuthenticationSelector authenticationSelector

    /**
     * Reads the Maven user settings. A missing file gives no settings, and an unreadable one
     * is ignored, with a warning.
     *
     * @return the settings
     */
    static GrapeMavenSettings load() {
        File file = settingsFile
        Settings settings = null
        if (file.isFile()) {
            try {
                file.withInputStream { InputStream input ->
                    def reader = new SettingsStaxReader({ String value, String field -> interpolate(value) } as SettingsStaxReader.ContentTransformer)
                    settings = reader.read(input, false, null)
                }
            } catch (Exception e) {
                warnOnce("Ignoring the Maven settings in ${file}: ${e.message}")
            }
        }
        new GrapeMavenSettings(settings, file)
    }

    /**
     * Returns the Maven user settings file, {@code ~/.m2/settings.xml}.
     *
     * @return the settings file, which need not exist
     */
    static File getSettingsFile() {
        new File(System.getProperty('user.home'), '.m2' + File.separator + 'settings.xml')
    }

    private GrapeMavenSettings(Settings settings, File file) {
        localRepository = settings?.localRepository ? new File(settings.localRepository) : null
        offline = settings?.offline ?: false

        def mirrors = new DefaultMirrorSelector()
        for (Mirror mirror : settings?.mirrors ?: Collections.<Mirror>emptyList()) {
            mirrors.add(mirror.id, mirror.url, mirror.layout, false, mirror.blocked, mirror.mirrorOf, mirror.mirrorOfLayouts)
        }
        mirrorSelector = mirrors

        def proxies = new DefaultProxySelector()
        boolean hasProxies = false
        for (org.apache.maven.api.settings.Proxy proxy : settings?.proxies ?: Collections.<org.apache.maven.api.settings.Proxy>emptyList()) {
            if (!proxy.active) continue
            Authentication authentication = proxy.username ? new AuthenticationBuilder()
                .addUsername(proxy.username).addPassword(proxy.password).build() : null
            proxies.add(new Proxy(proxy.protocol, proxy.host, proxy.port, authentication), proxy.nonProxyHosts)
            hasProxies = true
        }
        def jreProxies = new JreProxySelector()
        proxySelector = hasProxies ? { RemoteRepository repository ->
            proxies.getProxy(repository) ?: jreProxies.getProxy(repository)
        } as ProxySelector : jreProxies

        def authentications = new DefaultAuthenticationSelector()
        for (Server server : settings?.servers ?: Collections.<Server>emptyList()) {
            if (isEncrypted(server.password) || isEncrypted(server.passphrase)) {
                warnOnce("Ignoring the credentials of server '${server.id}' in ${file}: encrypted passwords are not supported")
                continue
            }
            def builder = new AuthenticationBuilder()
            if (server.username) builder.addUsername(server.username)
            if (server.password) builder.addPassword(server.password)
            if (server.privateKey) builder.addPrivateKey(server.privateKey, server.passphrase)
            authentications.add(server.id, builder.build())
        }
        authenticationSelector = authentications
    }

    private static boolean isEncrypted(String password) {
        password != null && ENCRYPTED.matcher(password).matches()
    }

    /**
     * Replaces {@code ${env.NAME}} with the environment variable and {@code ${name}} with
     * the system property. A reference to a value that is not set is kept as it is.
     */
    private static String interpolate(String value) {
        if (value == null || !value.contains('${')) return value
        Matcher matcher = PLACEHOLDER.matcher(value)
        StringBuilder result = new StringBuilder()
        while (matcher.find()) {
            String name = matcher.group(1)
            String replacement = name.startsWith('env.') ? System.getenv(name.substring(4)) : System.getProperty(name)
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement != null ? replacement : matcher.group()))
        }
        matcher.appendTail(result)
        result.toString()
    }

    private static void warnOnce(String message) {
        if (WARNED.add(message)) {
            LOGGER.log(WARNING, message)
        }
    }
}
