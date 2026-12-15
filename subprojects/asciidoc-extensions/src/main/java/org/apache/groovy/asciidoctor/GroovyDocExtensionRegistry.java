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
package org.apache.groovy.asciidoctor;

import org.asciidoctor.Asciidoctor;
import org.asciidoctor.extension.spi.ExtensionRegistry;

/**
 * Automatically registers the extensions used by Groovy's documentation, the
 * documentation link inline macros (jdk, gjdk, gapi, gapid) and the processor
 * that keeps the alt text of an inlined SVG diagram, when this JAR is on the
 * AsciidoctorJ classpath. Requires AsciidoctorJ 3.1.0 or later.
 *
 * @since 7.0.0
 */
public class GroovyDocExtensionRegistry implements ExtensionRegistry {
    /**
     * Registers Groovy's documentation extensions with the supplied Asciidoctor instance.
     *
     * @param asciidoctor the Asciidoctor instance to extend
     */
    @Override
    public void register(Asciidoctor asciidoctor) {
        asciidoctor.getExtensionRegistry()
                .inlineMacro(new DocLinkMacroProcessor("jdk", true, true))
                .inlineMacro(new DocLinkMacroProcessor("gjdk", false))
                .inlineMacro(new DocLinkMacroProcessor("gapi", false))
                .inlineMacro(new DocLinkMacroProcessor("gapid", true))
                .treeprocessor(new InlineSvgLabelTreeprocessor());
    }
}
