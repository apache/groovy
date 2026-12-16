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

import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Candidate;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Change;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Declaration;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Hit;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Outline;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.OutlineNode;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Refs;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Rename;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Signature;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.SignatureSet;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Site;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Span;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Symbol;
import org.apache.groovy.lsp.internal.engine.GroovyLanguageEngine.Token;
import org.apache.groovy.lsp.internal.util.Uris;
import org.apache.groovy.mcp.McpServerConfig;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns MCP arguments into {@link GroovyLanguageEngine} queries.
 * Edits are returned to the client. Nothing is written.
 */
public final class EngineBridge {

    /** Default in-memory buffer. Not a file URI, so the compiler does not treat it as a path. */
    public static final URI SNIPPET = URI.create("groovy-buffer:snippet");

    static final int DIAGNOSTIC_CAP = 200;
    static final int SITE_CAP = 50;
    static final int COMPLETION_CAP = 200;
    static final int TOKEN_CAP = 4000;
    static final int EDIT_CAP = 2000;
    static final int MAX_LINE = 1_000_000;
    static final int MAX_CHARACTER = 100_000;
    static final int MAX_IDENTIFIER = 200;
    static final int DEFAULT_MAX_RESULTS = 50;
    static final int MAX_RESULTS = 200;
    static final int CANDIDATE_CAP = 20;
    static final int OUTLINE_NODE_CAP = 500;
    static final int MAX_OUTLINE_DEPTH = 64;
    private static final int MAX_URI_PART = 200;

    private final GroovyLanguageEngine engine;
    private final McpServerConfig config;
    private final PathPolicy paths;
    /** Buffers opened from a {@code path}, which follow the file on disk. */
    private final Set<URI> files = new LinkedHashSet<>();
    /** Whether {@link #SNIPPET} is open for a {@code text} that came without a {@code uri}. */
    private boolean unnamedSnippet;
    /** The length of each open buffer, for the caps on open buffers. */
    private final Map<URI, Integer> lengths = new LinkedHashMap<>();
    private long openChars;

    /**
     * @param engine session owned by the server
     * @param config launch limits
     */
    public EngineBridge(final GroovyLanguageEngine engine, final McpServerConfig config) {
        this.engine = engine;
        this.config = config;
        this.paths = new PathPolicy(config.root());
    }

    /**
     * @param args tool arguments
     * @return diagnostics for one buffer
     */
    public Map<String, Object> diagnostics(final ArgumentMap args) {
        URI uri = openForQuery(args, true);
        List<Map<String, Object>> hits = new ArrayList<>();
        for (Hit hit : engine.diagnostics(uri)) {
            hits.add(hit(hit));
        }
        return page("diagnostics", hits, DIAGNOSTIC_CAP);
    }

    /**
     * @param args tool arguments
     * @return hover markdown
     */
    public Map<String, Object> describe(final ArgumentMap args) {
        if (bySymbol(args)) {
            return ordered("markdown", engine.describeSymbol(args.requiredString("symbol")));
        }
        URI uri = openForQuery(args, true);
        return ordered("markdown", engine.describe(uri, line(args), character(args)));
    }

    /**
     * @param args tool arguments
     * @return definition sites
     */
    public Map<String, Object> definition(final ArgumentMap args) {
        Set<Site> found = new LinkedHashSet<>();
        for (At at : each(args)) {
            found.addAll(engine.definition(at.uri(), at.line(), at.character()));
        }
        return sites("definitions", List.copyOf(found));
    }

    /**
     * @param args tool arguments
     * @return implementation sites
     */
    public Map<String, Object> implementations(final ArgumentMap args) {
        Set<Site> found = new LinkedHashSet<>();
        for (At at : each(args)) {
            found.addAll(engine.implementations(at.uri(), at.line(), at.character()));
        }
        return sites("implementations", List.copyOf(found));
    }

    /**
     * @param args tool arguments
     * @return references, already capped by the engine
     */
    public Map<String, Object> references(final ArgumentMap args) {
        At at = one(args);
        int max = args.optionalInt("maxResults", DEFAULT_MAX_RESULTS, 1, MAX_RESULTS);
        Refs refs = engine.references(at.uri(), at.line(), at.character(), max);
        List<Map<String, Object>> locations = new ArrayList<>();
        for (Site site : refs.locations()) {
            locations.add(site(site));
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("total", refs.total());
        map.put("truncated", refs.truncated());
        map.put("locations", List.copyOf(locations));
        return map;
    }

    /**
     * @param args tool arguments
     * @return symbol hits over the buffers that are open
     */
    public Map<String, Object> symbols(final ArgumentMap args) {
        openForQuery(args, false);
        String query = args.optionalString("query");
        int max = args.optionalInt("maxResults", DEFAULT_MAX_RESULTS, 1, MAX_RESULTS);
        List<Symbol> found = engine.symbols(query == null ? "" : query, max + 1);
        boolean truncated = found.size() > max;
        int limit = truncated ? max : found.size();
        List<Map<String, Object>> hits = new ArrayList<>();
        for (int i = 0; i < limit; i++) {
            hits.add(symbol(found.get(i)));
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("symbols", List.copyOf(hits));
        map.put("truncated", truncated);
        return map;
    }

    /**
     * The declarations of one buffer as a tree. At most
     * {@link #OUTLINE_NODE_CAP} nodes are returned, parents before children
     * in document order, and fewer when the JSON would otherwise pass the
     * result limit.
     *
     * @param args tool arguments
     * @return the tree, the package, and how many diagnostics the buffer has
     */
    public Map<String, Object> outline(final ArgumentMap args) {
        URI uri = openForQuery(args, true);
        int depth = args.optionalInt("maxDepth", MAX_OUTLINE_DEPTH, 1, MAX_OUTLINE_DEPTH);
        boolean generated = args.optionalBoolean("includeGenerated", true);
        Outline outline = engine.outline(uri, depth, generated, OUTLINE_NODE_CAP);
        int diagnostics = engine.diagnostics(uri).size();
        int budget = OUTLINE_NODE_CAP;
        while (true) {
            // {nodes still allowed, 1 once a node was left out}
            int[] left = {budget, 0};
            List<Map<String, Object>> nodes = outlineNodes(outline.nodes(), left);
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("uri", outline.uri().toString());
            if (outline.packageName() != null) {
                map.put("package", outline.packageName());
            }
            map.put("outline", nodes);
            map.put("truncated", outline.truncated() || left[1] != 0);
            map.put("diagnosticCount", diagnostics);
            int kept = budget - left[0];
            int length = kept == 0 ? 0 : ToolResults.length(map);
            if (length <= config.maxResultChars()) {
                return map;
            }
            // keep the share of nodes that fits, and at least one fewer than before
            budget = (int) Math.min(kept - 1L, (long) kept * config.maxResultChars() / length);
        }
    }

    private static List<Map<String, Object>> outlineNodes(final List<OutlineNode> nodes, final int[] left) {
        List<Map<String, Object>> maps = new ArrayList<>();
        for (OutlineNode node : nodes) {
            if (left[0] == 0) {
                left[1] = 1;
                break;
            }
            left[0]--;
            maps.add(outlineNode(node, left));
        }
        return List.copyOf(maps);
    }

    /** Empty and absent values are left out, so a node is no longer than what it says. */
    private static Map<String, Object> outlineNode(final OutlineNode node, final int[] left) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", node.name());
        map.put("kind", node.kind());
        if (node.detail() != null) {
            map.put("detail", node.detail());
        }
        if (!node.modifiers().isEmpty()) {
            map.put("modifiers", node.modifiers());
        }
        if (!node.annotations().isEmpty()) {
            map.put("annotations", node.annotations());
        }
        if (node.symbol() != null) {
            map.put("symbol", node.symbol());
        }
        if (node.generated()) {
            map.put("generated", Boolean.TRUE);
        }
        if (node.generatedBy() != null) {
            map.put("generatedBy", node.generatedBy());
        }
        if (node.range() != null) {
            map.put("range", range(node.range()));
        }
        if (node.selection() != null) {
            map.put("selection", range(node.selection()));
        }
        List<Map<String, Object>> children = outlineNodes(node.children(), left);
        if (!children.isEmpty()) {
            map.put("children", children);
        }
        return map;
    }

    /**
     * @param args tool arguments
     * @return completion candidates
     */
    public Map<String, Object> complete(final ArgumentMap args) {
        URI uri = openForQuery(args, true);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Candidate candidate : engine.complete(uri, line(args), character(args))) {
            items.add(candidate(candidate));
        }
        return page("completions", items, COMPLETION_CAP);
    }

    /**
     * @param args tool arguments
     * @return signature help
     */
    public Map<String, Object> signatures(final ArgumentMap args) {
        SignatureSet set;
        if (bySymbol(args)) {
            set = engine.signaturesOf(args.requiredString("symbol"));
        } else {
            URI uri = openForQuery(args, true);
            set = engine.signatures(uri, line(args), character(args));
        }
        List<Map<String, Object>> signatures = new ArrayList<>();
        for (Signature signature : set.signatures()) {
            signatures.add(signature(signature));
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("activeSignature", set.activeSignature());
        map.put("activeParameter", set.activeParameter());
        map.put("signatures", List.copyOf(signatures));
        return map;
    }

    /**
     * @param args tool arguments
     * @return absolute semantic-token spans
     */
    public Map<String, Object> tokens(final ArgumentMap args) {
        URI uri = openForQuery(args, true);
        List<Map<String, Object>> tokens = new ArrayList<>();
        for (Token token : engine.tokens(uri)) {
            tokens.add(token(token));
        }
        return page("tokens", tokens, TOKEN_CAP);
    }

    /**
     * @param args tool arguments
     * @return format edits
     */
    public Map<String, Object> format(final ArgumentMap args) {
        URI uri = openForQuery(args, true);
        int tab = args.optionalInt("tabSize", 4, 1, 16);
        boolean spaces = args.optionalBoolean("insertSpaces", true);
        return edits(engine.format(uri, tab, spaces));
    }

    /**
     * @param args tool arguments
     * @return organize-imports edits
     */
    public Map<String, Object> organizeImports(final ArgumentMap args) {
        return edits(engine.organizeImports(openForQuery(args, true)));
    }

    /**
     * @param args tool arguments
     * @return rename edits, empty when the binding is not proven
     */
    public Map<String, Object> rename(final ArgumentMap args) {
        At at = one(args);
        String name = args.requiredString("newName");
        if (!identifier(name)) {
            throw new ToolFailure("newName must be an identifier");
        }
        Rename rename = engine.rename(at.uri(), at.line(), at.character(), name);
        List<Map<String, Object>> changes = new ArrayList<>();
        for (Change change : rename.changes()) {
            changes.add(change(change));
        }
        Map<String, Object> paged = page("changes", changes, EDIT_CAP);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("newName", rename.newName());
        map.put("changeCount", rename.changeCount());
        map.put("changes", paged.get("changes"));
        map.put("truncated", paged.get("truncated"));
        return map;
    }

    /**
     * Drops a buffer, or every buffer. Does not delete a file. A file that
     * is gone from disk can still be closed by the URI it was reported under.
     *
     * @param args tool arguments
     * @return whether a buffer was open
     */
    public Map<String, Object> close(final ArgumentMap args) {
        boolean all = args.optionalBoolean("all", false);
        if (all && args.has("uri")) {
            throw new ToolFailure("pass uri or all, not both");
        }
        if (all) {
            boolean open = !lengths.isEmpty();
            for (URI uri : List.copyOf(lengths.keySet())) {
                engine.dropBuffer(uri);
                dropped(uri);
            }
            files.clear();
            unnamedSnippet = false;
            engine.compileNow();
            return ordered("closed", open);
        }
        if (!args.has("uri")) {
            throw new ToolFailure("uri or all is required");
        }
        String text = args.requiredString("uri");
        URI given = parseUri(text);
        URI uri = files.contains(given) ? given : existingUri(text);
        boolean open = engine.isOpen(uri);
        if (open) {
            files.remove(uri);
            engine.closeBuffer(uri);
            dropped(uri);
        }
        return ordered("closed", open);
    }

    /**
     * @return how many buffers are open
     */
    public int openBuffers() {
        return lengths.size();
    }

    /**
     * @return the UTF-16 length of all open buffers together
     */
    public long openChars() {
        return openChars;
    }

    private List<Map<String, Object>> siteMaps(final List<Site> sites) {
        List<Map<String, Object>> maps = new ArrayList<>();
        for (Site site : sites) {
            maps.add(site(site));
        }
        return maps;
    }

    private Map<String, Object> sites(final String key, final List<Site> sites) {
        return page(key, siteMaps(sites), SITE_CAP);
    }

    private Map<String, Object> edits(final List<Change> changes) {
        List<Map<String, Object>> maps = new ArrayList<>();
        for (Change change : changes) {
            maps.add(change(change));
        }
        return page("changes", maps, EDIT_CAP);
    }

    /**
     * Opens the source a call gives, and brings the other buffers up to
     * date before the compile they share.
     */
    private URI openForQuery(final ArgumentMap args, final boolean required) {
        boolean text = args.has("text");
        boolean path = args.has("path");
        boolean uri = args.has("uri");
        if (text && path) {
            throw new ToolFailure("pass text or path, not both");
        }
        if (path && uri) {
            throw new ToolFailure("pass path or uri, not both");
        }
        if (text) {
            String source = args.requiredString("text");
            if (source.length() > config.maxSourceChars()) {
                throw new ToolFailure("text exceeds the source limit");
            }
            URI id = uri ? bufferUri(args.requiredString("uri")) : SNIPPET;
            reloadFiles(null);
            leaveSnippet(id);
            admit(id, source.length());
            unnamedSnippet = !uri;
            return opened(id, "groovy", source);
        }
        if (path) {
            PathPolicy.SourceFile file = paths.readFile(args.requiredString("path"), config.maxSourceChars());
            String language = Uris.isJavaFileName(file.path().getFileName().toString()) ? "java" : "groovy";
            URI id = Uris.normalize(file.path().toUri());
            reloadFiles(id);
            leaveSnippet(id);
            if (!files.contains(id)) {
                admit(id, file.text().length());
            }
            files.add(id);
            return opened(id, language, file.text());
        }
        if (uri) {
            URI id = existingUri(args.requiredString("uri"));
            reloadFiles(null);
            if (!engine.isOpen(id)) {
                throw new ToolFailure("uri is not open");
            }
            leaveSnippet(id);
            engine.compileNow();
            return id;
        }
        if (!required) {
            reloadFiles(null);
            engine.compileNow();
            return null;
        }
        throw new ToolFailure("text, path, or uri is required");
    }

    /**
     * Reads the files that are open again, so a query does not answer from
     * text that is no longer on disk. A file that can no longer be read
     * under the rules for {@code path} is dropped.
     *
     * @param current a file the caller has just read, or {@code null}
     */
    private void reloadFiles(final URI current) {
        for (Iterator<URI> it = files.iterator(); it.hasNext(); ) {
            URI uri = it.next();
            if (uri.equals(current)) {
                continue;
            }
            String text = textOnDisk(uri);
            if (text == null) {
                it.remove();
                engine.dropBuffer(uri);
                dropped(uri);
            } else {
                engine.updateBuffer(uri, text);
                track(uri, text.length());
            }
        }
    }

    /**
     * Refuses a buffer that would pass a cap on open buffers. A buffer that
     * is already open counts as replaced. Nothing is evicted: a buffer the
     * client thinks is open would otherwise go missing from the compile.
     */
    private void admit(final URI uri, final int length) {
        Integer current = lengths.get(uri);
        if (current == null && lengths.size() >= config.maxOpenBuffers()) {
            throw new ToolFailure("too many open buffers (limit " + config.maxOpenBuffers()
                    + "); close some with groovy_close");
        }
        long total = openChars - (current == null ? 0 : current) + length;
        if (total > config.maxOpenChars()) {
            throw new ToolFailure("open buffers would pass " + config.maxOpenChars()
                    + " characters; close some with groovy_close");
        }
    }

    private URI opened(final URI uri, final String language, final String text) {
        URI result = engine.openBuffer(uri, language, text);
        track(uri, text.length());
        return result;
    }

    private void track(final URI uri, final int length) {
        Integer previous = lengths.put(uri, length);
        openChars += length - (previous == null ? 0 : previous);
    }

    private void dropped(final URI uri) {
        Integer previous = lengths.remove(uri);
        if (previous != null) {
            openChars -= previous;
        }
    }

    private String textOnDisk(final URI uri) {
        try {
            PathPolicy.SourceFile file = paths.readFile(Uris.toPath(uri).toString(), config.maxSourceChars());
            // a symlink put in its place leads to another file
            return uri.equals(Uris.normalize(file.path().toUri())) ? file.text() : null;
        } catch (ToolFailure ignored) {
            return null;
        }
    }

    /**
     * Drops the snippet a {@code text} without a {@code uri} opened once a
     * call uses another source. The client gave it no name to keep it by,
     * and its classes would clash with the file it was a draft of.
     */
    private void leaveSnippet(final URI next) {
        if (unnamedSnippet && !SNIPPET.equals(next)) {
            unnamedSnippet = false;
            engine.dropBuffer(SNIPPET);
            dropped(SNIPPET);
        }
    }

    /**
     * Whether the call names a declaration. A source argument given with
     * {@code symbol} is opened first, and the lookup then spans every open
     * buffer.
     */
    private boolean bySymbol(final ArgumentMap args) {
        boolean position = args.has("line") || args.has("character");
        if (!args.has("symbol")) {
            if (!position) {
                throw new ToolFailure("symbol, or line and character, is required");
            }
            return false;
        }
        if (position) {
            throw new ToolFailure("pass symbol or line and character, not both");
        }
        openForQuery(args, false);
        return true;
    }

    /** Every position the call addresses: the one given, or each buffer declaration the symbol names. */
    private List<At> each(final ArgumentMap args) {
        if (!bySymbol(args)) {
            return List.of(new At(openForQuery(args, true), line(args), character(args)));
        }
        List<At> places = new ArrayList<>();
        for (Declaration declaration : inBuffers(args)) {
            places.add(at(declaration));
        }
        return places;
    }

    /** The one position the call addresses. A symbol that names several declarations is refused. */
    private At one(final ArgumentMap args) {
        if (!bySymbol(args)) {
            return new At(openForQuery(args, true), line(args), character(args));
        }
        List<Declaration> found = inBuffers(args);
        if (found.stream().allMatch(Declaration::constructor)) {
            // a constructor is used through its class, whose references are not proven complete
            throw new ToolFailure("references and rename do not accept a constructor");
        }
        if (found.size() == 1) {
            return at(found.get(0));
        }
        // the labels are the declarations' own names, not the argument
        StringBuilder message = new StringBuilder("symbol names ").append(found.size())
                .append(" declarations; add parameter types or the package. Candidates: ");
        int listed = Math.min(found.size(), CANDIDATE_CAP);
        for (int i = 0; i < listed; i++) {
            message.append(i == 0 ? "" : "; ").append(found.get(i).label());
        }
        if (found.size() > listed) {
            message.append("; and ").append(found.size() - listed).append(" more");
        }
        throw new ToolFailure(message.toString());
    }

    private List<Declaration> inBuffers(final ArgumentMap args) {
        List<Declaration> named = new ArrayList<>();
        boolean classpath = false;
        for (Declaration declaration : engine.locate(args.requiredString("symbol"))) {
            if (declaration.site() != null) {
                named.add(declaration);
            }
            classpath |= declaration.classpath();
        }
        if (named.isEmpty()) {
            throw new ToolFailure(classpath
                    ? "only groovy_describe and groovy_signatures accept classpath symbols"
                    : "symbol is not named in an open buffer");
        }
        return named;
    }

    // a site is already in the engine's 0-based numbering
    private static At at(final Declaration declaration) {
        Site site = declaration.site();
        return new At(site.uri(), site.startLine(), site.startCharacter());
    }

    private URI bufferUri(final String text) {
        URI uri = parseUri(text);
        if (!"groovy-buffer".equals(uri.getScheme())) {
            throw new ToolFailure("in-memory uri must use the groovy-buffer scheme");
        }
        String part = uri.getSchemeSpecificPart();
        if (part == null || part.isBlank() || part.length() > MAX_URI_PART) {
            throw new ToolFailure("uri is not valid");
        }
        return uri;
    }

    private URI existingUri(final String text) {
        URI uri = parseUri(text);
        if ("groovy-buffer".equals(uri.getScheme())) {
            return bufferUri(text);
        }
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            Path path;
            try {
                path = Uris.toPath(uri);
            } catch (IllegalArgumentException ex) {
                throw new ToolFailure("uri is not valid");
            }
            Path real = paths.requireInside(path);
            // open(Path) stores the real path, not the URI the client spelled.
            return Uris.normalize(real.toUri());
        }
        throw new ToolFailure("uri scheme is not supported");
    }

    private static URI parseUri(final String text) {
        try {
            return URI.create(text);
        } catch (IllegalArgumentException ex) {
            throw new ToolFailure("uri is not valid");
        }
    }

    // MCP positions are 1-based; the engine's are 0-based (LSP numbering)
    private static int line(final ArgumentMap args) {
        return args.requiredInt("line", 1, MAX_LINE) - 1;
    }

    private static int character(final ArgumentMap args) {
        return args.requiredInt("character", 1, MAX_CHARACTER) - 1;
    }

    static boolean identifier(final String name) {
        if (name == null || name.isEmpty() || name.length() > MAX_IDENTIFIER) {
            return false;
        }
        int first = name.codePointAt(0);
        if (!Character.isJavaIdentifierStart(first)) {
            return false;
        }
        for (int i = Character.charCount(first); i < name.length(); ) {
            int point = name.codePointAt(i);
            if (!Character.isJavaIdentifierPart(point)) {
                return false;
            }
            i += Character.charCount(point);
        }
        return true;
    }

    private static Map<String, Object> page(final String key, final List<Map<String, Object>> items, final int cap) {
        int total = items.size();
        int limit = Math.min(total, cap);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, List.copyOf(items.subList(0, limit)));
        map.put("total", total);
        map.put("truncated", total > cap);
        return map;
    }

    /** A 0-based engine position. */
    private record At(URI uri, int line, int character) {
    }

    private static Map<String, Object> ordered(final String key, final Object value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }

    private static Map<String, Object> hit(final Hit hit) {
        Map<String, Object> map = span(hit.uri(), hit.startLine(), hit.startCharacter(), hit.endLine(), hit.endCharacter());
        map.put("severity", hit.severity());
        map.put("message", hit.message());
        return map;
    }

    private static Map<String, Object> site(final Site site) {
        Map<String, Object> map = span(site.uri(), site.startLine(), site.startCharacter(), site.endLine(), site.endCharacter());
        map.put("snippet", site.snippet());
        return map;
    }

    private static Map<String, Object> change(final Change change) {
        Map<String, Object> map = span(change.uri(), change.startLine(), change.startCharacter(),
                change.endLine(), change.endCharacter());
        map.put("newText", change.newText());
        return map;
    }

    private static Map<String, Object> span(final URI uri, final int startLine, final int startCharacter,
                                            final int endLine, final int endCharacter) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("uri", uri == null ? "" : uri.toString());
        map.putAll(range(new Span(startLine, startCharacter, endLine, endCharacter)));
        return map;
    }

    // the one place a 0-based engine range becomes a 1-based MCP range
    private static Map<String, Object> range(final Span span) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("startLine", span.startLine() + 1);
        map.put("startCharacter", span.startCharacter() + 1);
        map.put("endLine", span.endLine() + 1);
        map.put("endCharacter", span.endCharacter() + 1);
        return map;
    }

    private static Map<String, Object> symbol(final Symbol symbol) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", symbol.name());
        map.put("kind", symbol.kind());
        map.put("location", site(symbol.location()));
        return map;
    }

    private static Map<String, Object> candidate(final Candidate candidate) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("label", candidate.label());
        map.put("kind", candidate.kind());
        map.put("detail", candidate.detail());
        map.put("insertText", candidate.insertText());
        map.put("documentation", candidate.documentation());
        return map;
    }

    private static Map<String, Object> signature(final Signature signature) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("label", signature.label());
        map.put("documentation", signature.documentation());
        map.put("parameters", signature.parameters());
        return map;
    }

    private static Map<String, Object> token(final Token token) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("line", token.line() + 1);
        map.put("character", token.character() + 1);
        map.put("length", token.length());
        map.put("type", token.type());
        map.put("modifiers", token.modifiers());
        return map;
    }
}
