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

import org.asciidoctor.ast.Document;
import org.asciidoctor.ast.StructuralNode;
import org.asciidoctor.extension.Treeprocessor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps the alt text of a diagram that is inlined into HTML as SVG, such as one written as
 * {@code [plantuml, Name, svg, opts=inline, alt="..."]}.
 * <p>
 * Asciidoctor copies an inlined SVG into the page without its alt text. Before the page is
 * converted, this processor writes the alt text into the diagram's SVG file, as
 * {@code role="img"} and {@code aria-label} on its {@code <svg>} element, so the copy carries
 * it as its accessible name. Only diagrams are handled: for an inlined SVG, asciidoctor-diagram
 * sets the image target to the absolute path of the file it wrote. A diagram whose alt text is
 * only the default one, derived from its file name, is left alone.
 *
 * @since 7.0.0
 */
public class InlineSvgLabelTreeprocessor extends Treeprocessor {

    private static final Pattern SVG_START_TAG = Pattern.compile("<svg\\b[^>]*>");

    /** The attributes this processor adds, removed first so that labelling a file twice is harmless. */
    private static final Pattern OWN_ATTRIBUTES = Pattern.compile(" (?:role=\"img\"|aria-label=\"[^\"]*\")");

    /**
     * Labels the inlined SVG diagrams of an HTML document that have alt text of their own.
     *
     * @param document the parsed document
     * @return the same document
     */
    @Override
    public Document process(Document document) {
        if (!"html".equals(document.getAttribute("basebackend"))) {
            return document;
        }
        for (StructuralNode image : document.findBy(Map.<Object, Object>of("context", ":image"))) {
            if (!image.isOption("inline")) {
                continue;
            }
            Path file = Path.of(String.valueOf(image.getAttribute("target", "")));
            String label = label(image, file);
            if (label != null && file.isAbsolute() && Files.isRegularFile(file)) {
                addLabel(file, label);
            }
        }
        return document;
    }

    /**
     * Finds the alt text an inlined SVG diagram should carry.
     *
     * @param image an image block
     * @param file  the image file
     * @return the alt text, or null if the image is not an SVG or has only default alt text
     */
    private static String label(StructuralNode image, Path file) {
        String name = String.valueOf(file.getFileName());
        if (!name.endsWith(".svg")) {
            return null;
        }
        Object alt = image.getAttribute("alt");
        if (alt == null || alt.toString().isBlank()) {
            return null;
        }
        String text = alt.toString();
        // asciidoctor-diagram derives a default from the file name, as Asciidoctor does for an image
        String defaultAlt = name.substring(0, name.length() - ".svg".length()).replace('_', ' ').replace('-', ' ');
        return text.equals(defaultAlt) ? null : text;
    }

    /**
     * Puts the label on the {@code <svg>} element of a file. The file is replaced rather than
     * rewritten in place, since asciidoctor-diagram may have hard-linked it to its cached copy.
     *
     * @param file  the SVG file
     * @param label the alt text
     */
    private static void addLabel(Path file, String label) {
        try {
            String svg = Files.readString(file, StandardCharsets.UTF_8);
            Matcher start = SVG_START_TAG.matcher(svg);
            if (!start.find()) {
                return;
            }
            String tag = OWN_ATTRIBUTES.matcher(start.group()).replaceAll("");
            String labelled = "<svg role=\"img\" aria-label=\"" + escape(label) + "\"" + tag.substring("<svg".length());
            String result = svg.substring(0, start.start()) + labelled + svg.substring(start.end());
            Files.delete(file);
            Files.writeString(file, result, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not add alt text to " + file, e);
        }
    }

    /**
     * Makes text safe as an attribute value. An ampersand is left as it is: asciidoctor-diagram
     * has already replaced the special characters of a diagram's alt text with entities.
     *
     * @param text the alt text
     * @return the text with quotes and angle brackets replaced by entities
     */
    private static String escape(String text) {
        return text.replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
