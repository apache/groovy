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

import org.apache.groovy.lang.annotation.Incubating;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable representation of a non-class classpath resource produced during compilation
 * (for example, {@code META-INF/services/*} files or framework descriptors).
 * <p>
 * Resource paths are relative, forward-slash-delimited paths below the class output root.
 * Leading or trailing slashes, backslashes, NUL characters, colons ({@code :}), empty segments,
 * relative navigation segments ({@code .} and {@code ..}), segments ending in {@code .} or a
 * space, and {@code .class} files are rejected at construction time.
 *
 * @see ResourceOrigin
 * @since 7.0.0
 */
@Incubating
public final class CompilationResource {

    private final String path;
    private final byte[] bytes;
    private final ResourceOrigin origin;

    /**
     * Creates a compilation resource from raw bytes with {@link ResourceOrigin#unknown()} provenance.
     *
     * @param path  relative forward-slash resource path
     * @param bytes resource contents (defensively copied)
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative resource path
     */
    public CompilationResource(final String path, final byte[] bytes) {
        this(path, bytes, ResourceOrigin.unknown());
    }

    /**
     * Creates a compilation resource from raw bytes and provenance metadata.
     *
     * @param path   relative forward-slash resource path
     * @param bytes  resource contents (defensively copied)
     * @param origin provenance of the resource
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative resource path
     */
    public CompilationResource(final String path, final byte[] bytes, final ResourceOrigin origin) {
        this(path, Objects.requireNonNull(bytes, "bytes"), origin, true);
    }

    private CompilationResource(final String path, final byte[] bytes, final ResourceOrigin origin, final boolean copyBytes) {
        this.path = validatePath(path);
        this.bytes = copyBytes ? bytes.clone() : bytes;
        this.origin = Objects.requireNonNull(origin, "origin");
    }

    /**
     * Creates a UTF-8 encoded text compilation resource with {@link ResourceOrigin#unknown()} provenance.
     *
     * @param path    relative forward-slash resource path
     * @param content text content to encode as UTF-8
     * @return the compilation resource
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative resource path
     */
    public static CompilationResource ofUtf8(final String path, final String content) {
        return ofText(path, content, StandardCharsets.UTF_8, ResourceOrigin.unknown());
    }

    /**
     * Creates a UTF-8 encoded text compilation resource.
     *
     * @param path    relative forward-slash resource path
     * @param content text content to encode as UTF-8
     * @param origin  provenance of the resource
     * @return the compilation resource
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative resource path
     */
    public static CompilationResource ofUtf8(final String path, final String content, final ResourceOrigin origin) {
        return ofText(path, content, StandardCharsets.UTF_8, origin);
    }

    /**
     * Creates a text compilation resource encoded with the supplied charset and
     * {@link ResourceOrigin#unknown()} provenance.
     *
     * @param path    relative forward-slash resource path
     * @param content text content to encode
     * @param charset character set used to encode {@code content}
     * @return the compilation resource
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative resource path
     */
    public static CompilationResource ofText(final String path, final String content, final Charset charset) {
        return ofText(path, content, charset, ResourceOrigin.unknown());
    }

    /**
     * Creates a text compilation resource encoded with the supplied charset.
     *
     * @param path    relative forward-slash resource path
     * @param content text content to encode
     * @param charset character set used to encode {@code content}
     * @param origin  provenance of the resource
     * @return the compilation resource
     * @throws NullPointerException     if any argument is {@code null}
     * @throws IllegalArgumentException if {@code path} is not a valid relative resource path
     */
    public static CompilationResource ofText(final String path, final String content, final Charset charset, final ResourceOrigin origin) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(charset, "charset");
        return new CompilationResource(path, content.getBytes(charset), origin, false);
    }

    /**
     * Returns the validated relative forward-slash resource path.
     *
     * @return the resource path, never {@code null}
     */
    public String getPath() {
        return path;
    }

    /**
     * Returns a defensive copy of the resource bytes.
     *
     * @return a fresh copy of the resource byte content
     */
    public byte[] getBytes() {
        return bytes.clone();
    }

    /**
     * Returns the provenance of this resource.
     *
     * @return the resource origin, never {@code null}
     */
    public ResourceOrigin getOrigin() {
        return origin;
    }

    @Override
    public boolean equals(final Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof CompilationResource that)) {
            return false;
        }
        return path.equals(that.path)
                && origin.equals(that.origin)
                && Arrays.equals(bytes, that.bytes);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(path, origin);
        return 31 * result + Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
        return "CompilationResource[path=" + path + ", size=" + bytes.length + ", origin=" + origin + "]";
    }

    static String validatePath(final String path) {
        Objects.requireNonNull(path, "path");
        if (path.isEmpty()) {
            throw new IllegalArgumentException("Resource path must not be empty");
        }
        if (path.charAt(0) == '/') {
            throw new IllegalArgumentException("Resource path must be relative (no leading '/'): " + path);
        }
        if (path.charAt(path.length() - 1) == '/') {
            throw new IllegalArgumentException("Resource path must not end with '/': " + path);
        }
        if (path.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("Resource path must use '/' separators and must not contain '\\': " + path);
        }
        if (path.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Resource path must not contain NUL characters");
        }
        if (path.indexOf(':') >= 0) {
            throw new IllegalArgumentException("Resource path must not contain ':': " + path);
        }
        if (path.length() >= 6 && path.regionMatches(true, path.length() - 6, ".class", 0, 6)) {
            throw new IllegalArgumentException("Resource path must not target a '.class' file: " + path);
        }

        int segmentStart = 0;
        int len = path.length();
        while (segmentStart <= len) {
            int slash = path.indexOf('/', segmentStart);
            int segmentEnd = slash < 0 ? len : slash;
            int segmentLen = segmentEnd - segmentStart;
            if (segmentLen == 0) {
                throw new IllegalArgumentException("Resource path must not contain empty segments: " + path);
            }
            if ((segmentLen == 1 && path.charAt(segmentStart) == '.')
                    || (segmentLen == 2 && path.charAt(segmentStart) == '.' && path.charAt(segmentStart + 1) == '.')) {
                throw new IllegalArgumentException("Resource path must not contain '.' or '..' segments: " + path);
            }
            char lastChar = path.charAt(segmentEnd - 1);
            if (lastChar == '.' || lastChar == ' ') {
                throw new IllegalArgumentException("Resource path segments must not end with '.' or space: " + path);
            }
            if (slash < 0) {
                break;
            }
            segmentStart = slash + 1;
        }
        return path;
    }
}
