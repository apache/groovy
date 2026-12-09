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
package org.apache.groovy.mcp.internal;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * Confines file access to one workspace root. The real path has to stay
 * inside the root's real path, so a symlink cannot step outside it. The
 * path as written has to be under the root as given or under its real
 * path, so a root reached through a symlink, such as {@code /tmp} on
 * macOS, still accepts the real-path URIs the server reports. The root is
 * not walked.
 */
public final class PathPolicy {

    private final Path root;

    /**
     * @param root absolute normalized workspace root, or {@code null} when files are refused
     */
    public PathPolicy(final Path root) {
        this.root = root;
    }

    /**
     * A regular file under the root and the UTF-8 text it holds.
     *
     * @param path the real path
     * @param text the file's text
     */
    public record SourceFile(Path path, String text) {
    }

    /**
     * Reads a regular file under the root, once, from its real path. The
     * read stops one byte past {@code maxBytes}, so a file that grows after
     * its size is checked is still refused.
     *
     * @param raw path from the client
     * @param maxBytes maximum file size
     * @return the real path and the text read from it
     */
    public SourceFile readFile(final String raw, final int maxBytes) {
        Path absolute = absolute(raw);
        if (!Files.isRegularFile(absolute)) {
            throw new ToolFailure("path is not a file");
        }
        Path real = realInside(absolute);
        if (sizeOf(real) > maxBytes) {
            throw new ToolFailure("file exceeds the source limit");
        }
        byte[] bytes;
        try (InputStream in = Files.newInputStream(real, LinkOption.NOFOLLOW_LINKS)) {
            bytes = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 8L, maxBytes + 1L));
        } catch (IOException ex) {
            throw new ToolFailure("path is not readable");
        }
        if (bytes.length > maxBytes) {
            throw new ToolFailure("file exceeds the source limit");
        }
        try {
            return new SourceFile(real, StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException ex) {
            throw new ToolFailure("file is not UTF-8");
        }
    }

    /**
     * Checks that an existing file URI's path is still inside the root.
     * The returned path is the real path, which is the identity
     * {@code open(Path)} stores.
     *
     * @param path file path
     * @return the real path inside the root
     */
    public Path requireInside(final Path path) {
        if (root == null) {
            throw new ToolFailure("path requires --root");
        }
        if (path == null) {
            throw new ToolFailure("path is outside the workspace root");
        }
        Path absolute = path.toAbsolutePath().normalize();
        if (!underRoot(absolute)) {
            throw new ToolFailure("path is outside the workspace root");
        }
        return realInside(absolute);
    }

    private Path absolute(final String raw) {
        if (root == null) {
            throw new ToolFailure("path requires --root");
        }
        if (raw == null || raw.isBlank()) {
            throw new ToolFailure("path is empty");
        }
        Path candidate;
        try {
            candidate = Path.of(raw);
        } catch (InvalidPathException ex) {
            throw new ToolFailure("path is not valid");
        }
        Path absolute = (candidate.isAbsolute() ? candidate : root.resolve(candidate)).normalize();
        if (!underRoot(absolute)) {
            throw new ToolFailure("path is outside the workspace root");
        }
        return absolute;
    }

    private boolean underRoot(final Path absolute) {
        if (inside(root, absolute)) {
            return true;
        }
        try {
            return inside(root.toRealPath(), absolute);
        } catch (IOException ex) {
            return false;
        }
    }

    private Path realInside(final Path absolute) {
        Path realRoot;
        Path real;
        try {
            realRoot = root.toRealPath();
            real = absolute.toRealPath();
        } catch (IOException ex) {
            throw new ToolFailure("path is not readable");
        }
        if (!inside(realRoot, real)) {
            throw new ToolFailure("path is outside the workspace root");
        }
        return real;
    }

    private static long sizeOf(final Path path) {
        try {
            return Files.size(path);
        } catch (IOException ex) {
            throw new ToolFailure("path is not readable");
        }
    }

    /**
     * {@link Path#startsWith} compares name elements, so {@code /root/foo}
     * does not contain {@code /root/foobar}.
     */
    static boolean inside(final Path root, final Path candidate) {
        return root != null && candidate != null && candidate.startsWith(root);
    }
}
