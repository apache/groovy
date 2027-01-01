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
package org.apache.groovy.mcp;

import java.nio.file.Path;
import java.util.List;

/**
 * Launch limits for one MCP server. The classpath is fixed here so a
 * model cannot load jars. A {@code null} root allows in-memory buffers
 * only. The server does not scan the root.
 * <p>
 * Use {@link #builder()} to change a cap. A cap added later gets a
 * default, so code that builds a config keeps compiling.
 */
public final class McpServerConfig {

    /** Default stdio message cap, in bytes. */
    public static final int DEFAULT_MAX_MESSAGE_BYTES = 2 * 1024 * 1024;

    /** Default source cap. See {@link #maxSourceChars()}. */
    public static final int DEFAULT_MAX_SOURCE_CHARS = 512 * 1024;

    /** Default JSON payload cap, in characters. */
    public static final int DEFAULT_MAX_RESULT_CHARS = 512 * 1024;

    /** Default cap on the buffers open at once. */
    public static final int DEFAULT_MAX_OPEN_BUFFERS = 64;

    /** Default cap on the characters of all open buffers together. */
    public static final int DEFAULT_MAX_OPEN_CHARS = 4 * 1024 * 1024;

    private final Path root;
    private final List<String> classpath;
    private final int maxMessageBytes;
    private final int maxSourceChars;
    private final int maxResultChars;
    private final int maxOpenBuffers;
    private final int maxOpenChars;

    private McpServerConfig(final Builder builder) {
        this.classpath = builder.classpath == null ? List.of() : List.copyOf(builder.classpath);
        this.root = builder.root == null ? null : builder.root.toAbsolutePath().normalize();
        if (builder.maxMessageBytes < 1 || builder.maxSourceChars < 1 || builder.maxResultChars < 1
                || builder.maxOpenBuffers < 1 || builder.maxOpenChars < 1) {
            throw new IllegalArgumentException("limits must be positive");
        }
        this.maxMessageBytes = builder.maxMessageBytes;
        this.maxSourceChars = builder.maxSourceChars;
        this.maxResultChars = builder.maxResultChars;
        this.maxOpenBuffers = builder.maxOpenBuffers;
        this.maxOpenChars = builder.maxOpenChars;
    }

    /**
     * Default caps, with an optional root and classpath.
     *
     * @param root workspace jail, or {@code null}
     * @param classpath compile classpath, or {@code null} for none
     */
    public McpServerConfig(final Path root, final List<String> classpath) {
        this(builder().root(root).classpath(classpath));
    }

    /**
     * In-memory buffers only, with the default caps.
     *
     * @return a config with no root and no classpath
     */
    public static McpServerConfig defaults() {
        return builder().build();
    }

    /**
     * @return a builder with no root, no classpath and the default caps
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * @return workspace jail, absolute and normalized, or {@code null}
     */
    public Path root() {
        return root;
    }

    /**
     * @return compile classpath entries; not scanned as sources
     */
    public List<String> classpath() {
        return classpath;
    }

    /**
     * @return maximum UTF-8 bytes of one stdio message
     */
    public int maxMessageBytes() {
        return maxMessageBytes;
    }

    /**
     * @return maximum UTF-16 length of {@code text}, and maximum file bytes of {@code path}
     */
    public int maxSourceChars() {
        return maxSourceChars;
    }

    /**
     * @return maximum JSON length of one tool result, which carries its payload twice, or of one resource body
     */
    public int maxResultChars() {
        return maxResultChars;
    }

    /**
     * @return maximum number of buffers open at once
     */
    public int maxOpenBuffers() {
        return maxOpenBuffers;
    }

    /**
     * @return maximum UTF-16 length of all open buffers together; a file
     *         that is already open is read again even when it has grown past it
     */
    public int maxOpenChars() {
        return maxOpenChars;
    }

    /**
     * Collects the settings of a {@link McpServerConfig}. Caps are checked
     * by {@link #build()}.
     */
    public static final class Builder {

        private Path root;
        private List<String> classpath;
        private int maxMessageBytes = DEFAULT_MAX_MESSAGE_BYTES;
        private int maxSourceChars = DEFAULT_MAX_SOURCE_CHARS;
        private int maxResultChars = DEFAULT_MAX_RESULT_CHARS;
        private int maxOpenBuffers = DEFAULT_MAX_OPEN_BUFFERS;
        private int maxOpenChars = DEFAULT_MAX_OPEN_CHARS;

        private Builder() {
        }

        /**
         * @param root workspace jail, or {@code null} for in-memory buffers only
         * @return this builder
         */
        public Builder root(final Path root) {
            this.root = root;
            return this;
        }

        /**
         * @param classpath compile classpath entries, or {@code null} for none
         * @return this builder
         */
        public Builder classpath(final List<String> classpath) {
            this.classpath = classpath;
            return this;
        }

        /**
         * @param maxMessageBytes see {@link McpServerConfig#maxMessageBytes()}
         * @return this builder
         */
        public Builder maxMessageBytes(final int maxMessageBytes) {
            this.maxMessageBytes = maxMessageBytes;
            return this;
        }

        /**
         * @param maxSourceChars see {@link McpServerConfig#maxSourceChars()}
         * @return this builder
         */
        public Builder maxSourceChars(final int maxSourceChars) {
            this.maxSourceChars = maxSourceChars;
            return this;
        }

        /**
         * @param maxResultChars see {@link McpServerConfig#maxResultChars()}
         * @return this builder
         */
        public Builder maxResultChars(final int maxResultChars) {
            this.maxResultChars = maxResultChars;
            return this;
        }

        /**
         * @param maxOpenBuffers see {@link McpServerConfig#maxOpenBuffers()}
         * @return this builder
         */
        public Builder maxOpenBuffers(final int maxOpenBuffers) {
            this.maxOpenBuffers = maxOpenBuffers;
            return this;
        }

        /**
         * @param maxOpenChars see {@link McpServerConfig#maxOpenChars()}
         * @return this builder
         */
        public Builder maxOpenChars(final int maxOpenChars) {
            this.maxOpenChars = maxOpenChars;
            return this;
        }

        /**
         * @return the config; copies the classpath
         * @throws IllegalArgumentException when a cap is not positive
         */
        public McpServerConfig build() {
            return new McpServerConfig(this);
        }
    }
}
