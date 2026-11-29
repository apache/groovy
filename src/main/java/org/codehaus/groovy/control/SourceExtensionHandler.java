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

import groovy.lang.GroovyRuntimeException;
import org.codehaus.groovy.util.URLStreams;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Looks for source file extensions in META-INF/services/org.codehaus.groovy.source.Extensions
 */
public class SourceExtensionHandler {

    /**
     * Loads the registered source file extensions visible to the supplied class loader.
     *
     * @param loader the class loader used to discover extension descriptors
     * @return the registered source extensions, including {@code groovy}
     */
    public static Set<String> getRegisteredExtensions(final ClassLoader loader) {
        Set<String> extensions = new LinkedHashSet<>();
        extensions.add("groovy"); // standard extension
        try {
            Stream.concat(
                loader.resources("META-INF/groovy/org.codehaus.groovy.source.Extensions"),
                loader.resources("META-INF/services/org.codehaus.groovy.source.Extensions")
            ).distinct().forEach((spec) -> {
                read(spec, extensions::add);
            });
        } catch (UncheckedIOException ex) {
            throw new GroovyRuntimeException("IO Exception getting registered source extensions.", ex);
        }
        return extensions;
    }

    private static void read(final URL resource, final Consumer<String> withLine) {
        try (var reader = new BufferedReader(new InputStreamReader(URLStreams.openUncachedStream(resource), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            while (line != null) {
                line = line.trim();
                if (!line.startsWith("#") && !line.isEmpty()) {
                    withLine.accept(line);
                }
                line = reader.readLine();
            }
        } catch (IOException ex) {
            throw new GroovyRuntimeException("IO Exception attempting to load registered source extension " + resource.toExternalForm() + ".", ex);
        }
    }
}
