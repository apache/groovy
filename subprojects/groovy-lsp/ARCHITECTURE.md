<!--
  Licensed to the Apache Software Foundation (ASF) under one
  or more contributor license agreements.  See the NOTICE file
  distributed with this work for additional information
  regarding copyright ownership.  The ASF licenses this file
  to you under the Apache License, Version 2.0 (the
  "License"); you may not use this file except in compliance
  with the License.  You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

  Unless required by applicable law or agreed to in writing,
  software distributed under the License is distributed on an
  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
  KIND, either express or implied.  See the License for the
  specific language governing permissions and limitations
  under the License.
-->

# groovy-lsp — Architecture

Apache Groovy's Language Server Protocol implementation. The compiler AST
is the source of truth; Eclipse LSP4J is the JSON-RPC transport.

This document is the contributor map for `subprojects/groovy-lsp/`.
User-facing usage lives in
[`src/spec/doc/lsp-userguide.adoc`](src/spec/doc/lsp-userguide.adoc).

## Why a first-party server

Community servers (`groovy-language-server`, `gvy`/`gls`,
`trustytrojan/groovyls`, `tomaszrup/groovy-language-server-edt`),
`kotlin-lsp`, Metals, and Eclipse JDT LS informed the shape, but
this module is original Apache License 2.0 code. It compiles with the
in-tree Groovy compiler rather than a fork, so language changes land
here automatically.

### What it is for

A **Groovy language core** that editors and AI tools can share:

- Humans in an editor that speaks LSP (VS Code, IntelliJ via an LSP
  client, Vim, …) get diagnostics, completion, hover, navigation and
  conservative rename on `.groovy` sources.
- AI agents get the same snapshot: structure, types where the compiler
  knows them, and edits that refuse to guess. `groovy-mcp` wraps this
  in-process engine so a model can ask “what is this identifier?”
  without re-implementing the compiler.

It is intended for **direct use by an IDE or editor as an LSP
server**, as the **semantic backend** for Groovy-aware AI, and as an
**in-process language-services library**. `feature/*` and `compile/*`
answer questions about sources; `protocol/*` is the LSP adapter.
Console, groovysh, a notebook kernel, or an MCP process can pull
answers from that library. There is no public extension SPI in this
first cut.

It is not a complete IDE. Eclipse JDT / groovy-eclipse remain a
parallel stack. GDSL, Maven downloads, and a forced-STC toggle are
out of scope here; the last of those would be a configuration key,
not an extension.

### What it is not

The server does **not** try to replace Groovy-Eclipse, IntelliJ IDEA,
or a Gradle/Maven-aware IDE. Out of scope:

- A full Java language server (completion, format, and Java-only rename).
  Joint Groovy+Java *type resolution* uses the in-tree
  `JavaAwareCompilationUnit` (`memStub`) so Groovy and Java sources
  in the same workspace can see each other; go-to-definition and
  javac diagnostics work across that pair. Eclipse JDT / groovy-eclipse
  remains the stack for joint *IDE* features.
- GDSL / Jenkins pipeline descriptors
- Invoking Gradle or Maven (the client pushes `groovy.classpath`)
- Debugger, test runner, build tool windows
- Identifier-text “rename every `foo` in the file” fallbacks

Those are the differentiator of `groovy-language-server-edt` (EPL,
JDT + groovy-eclipse) and, for Jenkins GDSL, `groovyls` (Apache 2.0
fork of Prominic). This module stays on the Groovy AST.

### Positions (not an LSP break)

GROOVY-12085 made **compiler AST columns** 1-based Unicode code
points. LSP positions stay 0-based in the negotiated encoding. The
server converts; clients never see AST columns. Existing LSP clients
do not need to change.

### Semantic guarantees

| Feature | When `methodTarget` is set | When it is not (typical dynamic Groovy) |
|---|---|---|
| Hover | Bound signature | Unique arity match on a resolved receiver, labelled `_inferred_`; otherwise `name(...)` |
| Definition | That method | Every arity-matching candidate with a source location; never a random first match |
| Rename / prepareRename | Allowed | **Refused.** A heuristic must not rewrite the wrong overload. |

Declarations (class, method, field, parameter, bound local) rename by
identity (owner + name + descriptor), not the unqualified identifier.

### Relation to other Groovy language servers

- **Prominic `groovy-language-server`.** Earlier community server;
  this module is a new implementation on the current compiler, not a
  fork.
- **`trustytrojan/groovyls`.** Apache 2.0 fork adding Jenkins GDSL and
  a forced static-type-checking pass. Designs that fit (initializer
  types, refuse unresolved rename) are reimplemented here. GDSL and
  Aether downloads are not.
- **`tomaszrup/groovy-language-server-edt`.** EPL 2.0, Equinox + JDT +
  groovy-eclipse: library sources, file-move imports, a full Java LS.
  Complementary product; none of its source is copied. groovy-lsp
  joint-compiles with `JavaAwareCompilationUnit` instead of JDT.
  Its identifier-scan rename fallback is intentionally **not** used.

### AI / MCP

A model using this server (directly over LSP, or through
`groovy-mcp`) can trust: document symbols, diagnostics, hover, and
definition candidates. On `@TypeChecked` / `@CompileStatic` members
it can also trust STC-bound calls and `INFERRED_TYPE` metadata.
It cannot yet trust flow-sensitive types on unannotated `def`, Java
members without a client-supplied classpath, or rename of a dynamic
call. Wrong edits are worse for an agent than a refused rename.

## Layers

```
┌──────────────────────────────────────────────┐
│  GroovyLanguageServer / Launcher (stdio)     │
├──────────────────────────────────────────────┤
│  GroovyTextDocumentService                   │
│  GroovyWorkspaceService                      │
├──────────────────────────────────────────────┤
│  engine/*    (in-process URI queries)        │
│  feature/*   one type per LSP feature        │
├──────────────────────────────────────────────┤
│  compile/*   (CompilationUnit, AstQuery)     │
│  position/*  (Groovy 1-based code points ↔   │
│               LSP encoding)                  │
│  workspace/* (open buffers)                  │
└──────────────────────────────────────────────┘
```

- **Features.** `LanguageFeatures` is the composition root (completion,
  hover, navigation, symbols, rename, hierarchy, signature help,
  highlights, folding, formatting, semantic tokens, inlays, code
  lenses, selection ranges, document links, code actions). The
  session does not own them. `MethodBinding` is the shared call and
  override resolver.
- **Transport.** Eclipse LSP4J 1.0 (LSP 3.18 types). EPL 2.0 Category B
  binary; not mixed into Groovy sources. See `licenses/lsp4j-BINZIP.txt`.
- **Compile.** Groovy sources go through
  `CompilationUnit.compile(Phases.SEMANTIC_ANALYSIS)` with
  `tolerance = 0` (unlimited). Groovy class generation is skipped.
  When `.java` files are present, the unit is a
  `JavaAwareCompilationUnit` with `memStub`: Parrot to CONVERSION,
  in-memory Java stubs, `javax.tools` javac (`-proc:none`), then Groovy
  semantic analysis. A compile without `.java` files also runs the
  local transforms of the CONVERSION phase, which the compiler otherwise
  runs only in a joint compile (`GroovyCompiler.withConversionTransforms`
  takes the steps `JavaAwareCompilationUnit` takes). Those are the
  stubbers: each adds a placeholder for a member that its transform
  generates in a later phase. So the `toString()` of `@ToString` or a
  constructor of `@TupleConstructor` is in the snapshot, although the
  compile stops before the transform runs. A placeholder has no source
  position, and rename and symbols do not report one. The definition of
  a generated member (`NavigationService.generatedLink`) is the
  annotation that produced it, read with `StubberSupport.stubSource`,
  where the source writes that annotation, and otherwise the class that
  declares the member. It is never the call site. A
  stubber copies types into its placeholders, so the compiler reports
  an unresolved type once more for each copy;
  `DiagnosticConverter.withoutRepeats` leaves those repeats out. The
  single-buffer compile that repairs a member access for completion
  (`compileFragment`) runs the stubbers too.
  Javac `.class` output is a private directory from
  `Files.createTempDirectory` with owner-only POSIX permissions when the
  filesystem supports them, deleted on the next compile. It is not
  written under the user home directory. Errors are
  collected; a partial AST is still queried. A compile that fails
  without a message, such as the parser running out of stack on
  deeply nested source, adds an error to the source that failed, so
  the buffer does not read as clean. `@Grab` is disabled via
  `disabledGlobalASTTransformations`. `@ASTTest` is a local transform, so
  it is disabled with `groovy.asttest.enable=false` (and Grape with
  `groovy.grape.enable=false`) unless the client sets
  `groovy.astTestEnabled` / `groovy.grapeEnabled`. Diagnostics are
  filtered to the owning source unit — `CompilationUnit` shares one
  `ErrorCollector` across files. The `GroovyClassLoader` is reused until
  the classpath (or Grape / `@ASTTest` flags) change, and closed on
  session shutdown.
- **Navigation.** `AstQuery.nodeAt` lifts method/property name
  `ConstantExpression` leaves to the enclosing call, and the compiler
  query visits parameters so a caret on `bar` in `def foo(String bar)`
  hits the parameter. Rename and references match declaration identity
  (owner + name + descriptor), not the unqualified identifier. A class
  is matched where the source writes its name: `TypeReferences` reads
  the declaration, the constructor names and every type reference the
  compiler kept a position for, and each class a qualified name such as
  `Order.Line` writes. An import alias is not the class's name and is
  left alone. Names are read from `GroovyLexer` tokens, not from text. A
  class is not renamed when no open buffer declares it, when a Java
  buffer or one that did not parse writes its name, or when a buffer
  has an identifier of that name that `TypeReferences` cannot place: it
  may be a use the rename would miss. So a variable or map key with the
  class's name also blocks the rename. Call and
  type hierarchy incoming/outgoing/super/sub walk the snapshot.
  Types that resolved from Java sources jump via `JavaSymbolIndex`
  (javac `Trees`, captured before `generate()`).
- **In-process engine.** `GroovyLanguageEngine` is the library facade.
  It compiles through the same snapshot as the LSP handlers and returns
  JDK types with source snippets — no JSON-RPC, no LSP4J in result
  records. Positions are 0-based UTF-16. Rename, format and
  organize-imports return edits; they do not write files. `open(Path)`
  reads a file from disk. Queries take the URI that open returned.
  Buffer methods (`openBuffer` / `updateBuffer` / `closeBuffer` /
  `dropBuffer`) take any URI the caller chooses. `updateBuffer` and
  `dropBuffer` leave the compile to the next query.
  A non-`file:` URI keeps the compiler from treating the buffer
  as a path. The engine does not reserve buffer names and does not add
  workspace folders, so constructing it never compiles a checkout root.
  Completions, semantic tokens and signature help are URI queries on an
  open buffer. Semantic tokens on that path are absolute spans; the
  protocol delta-encoding stays in `SemanticTokensService.encode`.
  Three engine queries take a declaration name and no position:
  `locate`, `describeSymbol` and `signaturesOf`. The name is
  `[package.]Type[.Nested | $Nested][#member][(ParamType, ...)]`, and
  `SymbolLookup` parses and matches it. A type is looked up in the
  snapshot's sources first, then on the classpath as written, then
  under `ResolveVisitor.DEFAULT_IMPORTS`. `locate` returns the site of
  each source declaration's name, which the position queries accept.
  The other two answer from the node, so they also cover the
  classpath. A classpath type comes from
  `CompilationSnapshot.classpathType`, which asks the
  `ClassNodeResolver` of the compile that built the snapshot. That
  resolver reads the class file, and a class it has to load is loaded
  without being initialized. A source file found for the name is not
  compiled. Extension methods come from
  `ExtensionCatalog.applicable`, which filters the static catalog by
  receiver type. It does not create a metaclass for the named class,
  because a metaclass introspects the class and can load its
  `BeanInfo` companion. Parameter names missing from the class file's
  `MethodParameters` are read from its `LocalVariableTable`, which
  loads the class and does not initialize it.
  `outline` lists one buffer's declarations as a tree, built by
  `OutlineService`. It is not `textDocument/documentSymbol`, which
  keeps its flat list of written members. A node has the range of the
  declaration, the range of its name, and the label `locate` returns
  for it, taken from `SymbolLookup`. A member without a source
  position is generated. Property accessors are not in the AST at
  these phases, so they are never listed. A default constructor, the
  members every enum is given, and synthetic members are left out; a
  trait is the exception, because the compiler replaces its properties
  with synthetic accessors. `outline` reads the snapshot and compiles
  nothing. The snapshot stops at `SEMANTIC_ANALYSIS`, before most
  transforms add their members, so what it holds for such a transform
  is the placeholders of its stubber (see Compile). A placeholder
  records the annotation it comes from, and `OutlineService` reads it
  with `StubberSupport.stubSource`: `generatedBy` is that annotation's
  name as the source writes it, and `range` is where it is written.
  The annotations an alias expands to keep the position of the alias,
  so a member of `@Canonical` is attributed to `Canonical`. When the
  source writes no annotation, as for the constructors of a `record`,
  `generatedBy` is the simple name of the annotation type and there is
  no `range`. A generated member that is not a placeholder has no
  `generatedBy`: the transform added it by `SEMANTIC_ANALYSIS`, as the
  record transform does, or the transform has no stubber. A member
  that a transform adds later and its stubber does not announce, such
  as the comparators of `@Sortable`, is not in the snapshot and is not
  listed.
  Groovy Console and groovysh dogfood this server the way a remote editor
  does. Both use `GroovyLanguageClient` in this package. It constructs
  `GroovyLanguageServer`, connects itself as the `LanguageClient`,
  and calls `initialize` (no workspace root), `textDocument/didOpen`,
  full-text `didChange`, `completion`, `hover`, `signatureHelp`,
  `semanticTokens/full`, `didChangeConfiguration`, and
  `workspace/executeCommand`. The calls are direct. They are not written
  out as JSON on each keystroke, and a highlight request does not compile:
  the highlighter sets `groovy.compile` to `false`, so `didChange` stays
  lexical. A compiled overlay is used for semantic tokens only when its
  text is the current buffer. String modifiers `slashy` and `singleQuoted`
  are append-only (a string without them is double-quoted, and a GString
  part keeps the modifier of the token that opened the literal). The `$`
  that ends a GString begin or part is left out of the string token.
  `groovy.imports` and `groovy.starImports` are comma-separated names.
  An empty value adds no import customizer. `groovy.scriptBaseClass` sets
  the script base class. `groovy.parentLoader` takes a `ClassLoader` for
  an in-process client. A remote client uses `groovy.classpath`.
  `groovy.scriptNames` returns script-level names. `groovy.compile`
  compiles immediately and publishes diagnostics. Hosts send configuration
  again only when the loader identity, classpath, or compiler configuration
  changed. `didChange` keeps the document version when the text is
  unchanged, so the next compile reuses the snapshot. In-place `addURL`
  is still visible because the fingerprint includes that loader's URLs.
  Brace matching uses the `delimiter` semantic-token type from the same
  full-token request, including `?[`. The console does not lex the buffer
  itself. groovysh keeps nanorc. The engine facade
  still exposes `lexicalTokens`, `setParentLoader`, `setHostConfiguration`,
  and `updateBuffer` for tests. `setHostConfiguration` drops the cached
  compile on every call, including a repeat of the same instance. Workspace symbol
  search accepts CamelHumps (`ASF` → `AbstractServerFactory`) as well
  as a case-insensitive substring. Hover Groovydoc is Markdown
  (`{@code}`, `{@link}`, `@param`).
- **Edits.** `groovy.lsp.organizeImports` preserves star, static and
  alias imports and sorts them. Unused simple imports are a separate
  "Remove unused imports" action. The organize command applies a
  `WorkspaceEdit` when the client advertised `workspace.applyEdit`.
  Extra actions (Metals / JDT LS inspired, original code): remove
  unused imports, implement abstract methods, insert inferred field
  types (the {@code def} immediately before the name), add a package
  from the file path, create a missing class as a sibling
  {@code Name.groovy} in the referencing file's package when that
  type is not already defined, drop {@code private} so a field becomes a
  property, insert {@code @ToString} / {@code @EqualsAndHashCode} /
  {@code @TupleConstructor}, and add {@code @Override}. Reference-count code lenses. Renaming a
  class whose name matches the file stem also renames the file.
  Completions of workspace types include `additionalTextEdits`;
  `completionItem/resolve` fills Groovydoc. Groovy's default imports
  are not re-inserted. Newline on-type formatting indents the next
  line. Compile reports `window/workDoneProgress` when the client
  supports it. References skip files that do not contain the
  identifier as a word.
- **Compile cache.** A fingerprint of open buffers, extra-file mtimes,
  settings, parent-loader identity and URLs, host
  `CompilerConfiguration` identity, script base class, and each
  compilation customizer's class and identity skips a full recompile
  when nothing changed. Editing a customizer in place does not change
  that key. `updateBuffer` does not bump the document version
  when the text is unchanged, so that key can match.
  `setHostConfiguration` drops the cached key even for the same
  instance, which is how an in-place customizer edit is compiled.
  Compile
  runs off the session lock so document sync is not blocked; a
  generation counter drops superseded compiles. When the client omits
  classpath and source paths, `WorkspaceLayout` uses `src/main/groovy`
  (and friends) plus `lib/*.jar` from every workspace folder — it never
  invokes Gradle or Maven. Inferred roots are absolute to that folder.
  An explicit list is not inferred over.
- **Static type checking.** After `SEMANTIC_ANALYSIS`, a core
  `StaticTypeCheckingPass` runs `StaticTypeCheckingVisitor` on
  `@TypeChecked` / `@CompileStatic` members only (not
  `TypeCheckingMode.SKIP`) and copies `DIRECT_METHOD_CALL_TARGET`
  onto `methodTarget`. Dynamic Groovy is left alone. `TypeInference`
  also reads `StaticTypesMarker.INFERRED_TYPE` when that pass wrote
  it. A throwing class is isolated so the snapshot still publishes.
- **Configuration.** `workspace/didChangeConfiguration` applies the
  `groovy` map (or the root map). After `initialized`, if the client
  advertised `workspace.configuration`, the server also pulls section
  `groovy` via `workspace/configuration` without blocking the JSON-RPC
  reader. Keys: `classpath`,
  `sourcePaths`, `ignoredDirectories`, `grapeEnabled`, `astTestEnabled`,
  plus opaque extra
  `groovy.*` strings that force a recompile and rebuild the class
  loader. `ignoredDirectories` is unioned with
  `WorkspaceScanner.DEFAULT_IGNORED_DIRECTORIES` (`build`, `out`,
  `target`, `.git`, `.gradle`, `node_modules`). There is no ServiceLoader order.
- **Semantic tokens.** The advertised legend is append-only. The
  service collects absolute spans. `encode` delta-encodes them for
  the protocol. Lexer tokens (`GroovySourceTokens`) fill `keyword` /
  `string` / `number` / `comment` / `variable` even when the AST is
  missing. Identifiers are `variable` until a declaration or use-site
  overlay replaces the same span (`dedupeSameSpan` keeps
  `declaration`). Live highlighters call `lexicalTokenSpans` (lenient);
  compiled `tokenSpans` still uses a fail-closed `tokenize`.
  Declarations and use-site method/property names overlay from the
  module. Multiline comments and triple-quoted strings are split per
  line (`multilineTokenSupport` is not advertised).
- **Positions.** AST columns are 1-based Unicode code points (see
  `PositionConfigureUtils` and GROOVY-12085). LSP characters are 0-based
  in the negotiated encoding (`utf-16` default, `utf-8` / `utf-32`
  optional). Identifier selection for rename/highlight is
  `Positions.toNameRange`: it finds the node's name in its source
  span so groovy-lsp does not add fields to `AnnotatedNode`.
  Implicit-this calls without `methodTarget` resolve against the enclosing
  class. Field references keep the declaring type, so two `name` fields
  do not collide.

## Capability policy

Advertise only what is implemented. Groovy has no document colors or
notebook cells, so those capabilities are omitted. Incoming 3.19 fields
the server does not understand are ignored (LSP rule).

## Concurrency

Document store is concurrent. Compilation runs on a single daemon thread
with 150 ms debounce on `didChange`. Feature requests read the last
completed `CompilationSnapshot` and do not block the compile thread.

## Testing

In-process: construct `GroovyLanguageServer`, connect a collecting
`LanguageClient`, `didOpen`, then `context.recompile()` (do not wait on
the debounce in unit tests). Do not set `initialize.rootUri` to the
process working directory — that would compile the whole checkout.
JSON-RPC round-trips are not required to prove feature logic.
`GroovyLanguageEngine` tests use `openBuffer` with a caller-chosen
non-file URI (or a temp file) and never add workspace folders. Console and
groovysh take an `implementation` dependency on groovy-lsp and construct
their adapters directly. Hosts call `diagnostics(uri, text)` and the
matching query-with-text overloads rather than `updateBuffer` plus a
second call. Snippet flattening and UTF-16 span math live on the
engine (`flattenSnippet`, `spanOf`). Result records are JDK types.
The console and groovysh hosts import the LSP4J types they pass
through (`CompletionItem`, `Diagnostic`, `SignatureInformation`) and
do not import `org.apache.groovy.lsp.internal`. Feature services still use LSP4J
types internally, so the engine jar still needs LSP4J at runtime;
splitting a protocol-free engine module is a later cut. The compile
fingerprint includes `URLClassLoader` URLs so in-place `addURL`
(`/grab`, console classpath) does not need a host-side stamp.

## Related

- LSP 3.18: https://microsoft.github.io/language-server-protocol/specifications/lsp/3.18/specification/
- LSP 3.19 (draft): https://microsoft.github.io/language-server-protocol/specifications/lsp/3.19/specification/
- Compiler pipeline: repository-root `ARCHITECTURE.md`
