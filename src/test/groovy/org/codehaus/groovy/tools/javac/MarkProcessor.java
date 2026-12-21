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

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.StandardLocation;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * The annotation processor run by {@link JointAnnotationProcessingTest}.
 * For each type marked {@link Mark} it generates a class {@code gen.<Type>Gen}
 * with a static {@code origin()} method. It also writes one resource,
 * {@link #SEEN}, with a line for each type listing the members it was shown.
 * javac loads it in a class loader of its own, so a test reads what it saw
 * from that output, not from static state.
 */
@SupportedAnnotationTypes("org.codehaus.groovy.tools.javac.MarkProcessor.Mark")
public class MarkProcessor extends AbstractProcessor {

    /** Marks a type to process. */
    public @interface Mark {
        /** When set, the processor reports this message as an error. */
        String reject() default "";
    }

    /** Resource listing each processed type and its members. */
    public static final String SEEN = "META-INF/marked.txt";

    private final Map<String, String> seen = new TreeMap<>();

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(final Set<? extends TypeElement> annotations, final RoundEnvironment round) {
        try {
            for (Element type : round.getElementsAnnotatedWith(Mark.class)) {
                String message = type.getAnnotation(Mark.class).reject();
                if (!message.isEmpty()) {
                    processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, message, type);
                    continue;
                }
                String name = type.getSimpleName().toString();
                seen.put(name, type.getEnclosedElements().stream()
                        .map(member -> member.getSimpleName().toString())
                        .distinct().sorted().collect(Collectors.joining(",")));
                try (Writer writer = processingEnv.getFiler().createSourceFile("gen." + name + "Gen", type).openWriter()) {
                    writer.write("package gen; public class " + name + "Gen {"
                            + " public static String origin() { return \"" + name + "\"; } }");
                }
            }
            if (round.processingOver() && !seen.isEmpty()) {
                try (Writer writer = processingEnv.getFiler().createResource(StandardLocation.CLASS_OUTPUT, "", SEEN).openWriter()) {
                    for (Map.Entry<String, String> entry : seen.entrySet()) {
                        writer.write(entry.getKey() + "=" + entry.getValue() + "\n");
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return false;
    }
}
