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
package org.apache.groovy.lsp.internal.feature;

import groovy.lang.MetaMethod;
import org.apache.groovy.lsp.internal.compile.CompilationSnapshot;
import org.apache.groovy.lsp.internal.compile.CompiledDocument;
import org.apache.groovy.lsp.internal.position.PositionEncoding;
import org.apache.groovy.lsp.internal.position.Positions;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.AnnotatedNode;
import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.ConstructorNode;
import org.codehaus.groovy.ast.FieldNode;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.Parameter;
import org.codehaus.groovy.ast.PropertyNode;
import org.codehaus.groovy.control.ResolveVisitor;
import org.codehaus.groovy.reflection.CachedClass;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.SignatureInformation;
import org.objectweb.asm.Opcodes;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Finds declarations by name, so a caller that has no source position can
 * still ask about one. The name is
 * {@code [package.]Type[.Nested | $Nested][#member][(ParamType, ...)]}.
 * <p>
 * A type is looked up in the sources of the snapshot first, by its
 * qualified name or by its name without the package. When no source
 * declares it, the classpath of the snapshot is asked, first for the name
 * as written and then under each default import. A member is a method, a
 * field or a property of the type or of a supertype. The simple name of the
 * type names its constructors. A parameter list selects overloads by
 * erased type, written simple or qualified, and {@code T...} is
 * {@code T[]}. For a classpath type the extension methods that apply to it
 * are members too.
 * <p>
 * Classpath classes are read by the compiler's resolver. They are not
 * initialized.
 */
public final class SymbolLookup {

    /** Longest name accepted. */
    public static final int MAX_LENGTH = 1000;

    private static final int MAX_NESTING = 4;
    private static final int MAX_SUPERTYPES = 200;
    private static final String SECTION_BREAK = "\n\n---\n\n";
    private static final String VARARGS = "...";
    private static final String ARRAY = "[]";
    private static final Pattern UNNAMED_PARAMETER = Pattern.compile("(arg|param)\\d+");

    /**
     * One declaration a name matched.
     *
     * @param node the class, method, constructor, field or property
     * @param document the source that declares it, or {@code null} for a classpath declaration
     */
    public record Match(AnnotatedNode node, CompiledDocument document) {

        /**
         * @return {@code true} when a source of the snapshot declares the node
         */
        public boolean inSource() {
            return document != null;
        }
    }

    private record Name(String type, String member, List<String> parameters) {
    }

    /**
     * Declarations that {@code symbol} names.
     *
     * @param symbol the name
     * @param snapshot latest compile
     * @return matches, possibly empty
     * @throws IllegalArgumentException when the name is malformed or too long
     */
    public List<Match> find(final String symbol, final CompilationSnapshot snapshot) {
        Name name = parse(symbol);
        if (snapshot == null) {
            return List.of();
        }
        Map<ClassNode, CompiledDocument> sources = new IdentityHashMap<>();
        List<ClassNode> types = new ArrayList<>();
        String wanted = dotted(name.type());
        for (CompiledDocument document : snapshot.documents()) {
            if (document.getModule() == null) {
                continue;
            }
            for (ClassNode classNode : document.getModule().getClasses()) {
                sources.put(classNode, document);
                if (wanted.equals(dotted(classNode.getName()))
                        || wanted.equals(dotted(classNode.getNameWithoutPackage()))) {
                    types.add(classNode);
                }
            }
        }
        if (types.isEmpty()) {
            ClassNode loaded = classpathType(name.type(), snapshot);
            if (loaded != null) {
                types.add(loaded);
            }
        }
        List<Match> matches = new ArrayList<>();
        for (ClassNode type : types) {
            if (name.member() == null) {
                matches.add(new Match(type, sources.get(type)));
                continue;
            }
            try {
                addMembers(matches, type, name, sources);
            } catch (GroovyBugError | RuntimeException | LinkageError ignored) {
                // a supertype that cannot be read ends the walk; what was found stays
            }
        }
        return List.copyOf(matches);
    }

    /**
     * The name of a match, in the syntax {@link #find} accepts.
     *
     * @param match a match
     * @return the qualified name, with the parameter types of a method
     */
    public String label(final Match match) {
        return label(match, false);
    }

    /**
     * The name of a match, in the syntax {@link #find} accepts.
     *
     * @param match a match
     * @param qualified whether parameter types keep their package, which
     *        tells apart overloads whose types share a simple name
     * @return the qualified name, with the parameter types of a method
     */
    public String label(final Match match, final boolean qualified) {
        AnnotatedNode node = match.node();
        if (node instanceof ClassNode classNode) {
            return classNode.getName();
        }
        String owner = node.getDeclaringClass() == null ? "" : node.getDeclaringClass().getName();
        if (node instanceof MethodNode method) {
            StringBuilder label = new StringBuilder(owner).append('#').append(writtenName(method)).append('(');
            Parameter[] parameters = method.getParameters();
            for (int i = 0; i < parameters.length; i++) {
                if (i > 0) {
                    label.append(", ");
                }
                label.append(dotted(erased(parameters[i].getType(), !qualified)));
            }
            return label.append(')').toString();
        }
        if (node instanceof FieldNode field) {
            return owner + "#" + field.getName();
        }
        if (node instanceof PropertyNode property) {
            return owner + "#" + property.getName();
        }
        return owner;
    }

    /**
     * Where a source declaration is named.
     *
     * @param match a match
     * @param encoding negotiated encoding
     * @return the range of the name, or {@code null} for a classpath
     *         declaration and for one whose name is not written, such as
     *         the class of a script
     */
    public Range nameRange(final Match match, final PositionEncoding encoding) {
        if (!match.inSource()) {
            return null;
        }
        AnnotatedNode node = match.node();
        String text = match.document().getText();
        if (node instanceof ClassNode classNode) {
            // a nested class is written with its last name only
            return classNode.isScript() ? null
                    : Positions.findIdentifier(classNode, simpleName(classNode), text, encoding);
        }
        if (node instanceof ConstructorNode constructor) {
            return Positions.findIdentifier(constructor, writtenName(constructor), text, encoding);
        }
        return Positions.toNameRange(node, text, encoding);
    }

    /**
     * Hover markdown for the matches, one section each.
     *
     * @param matches matches
     * @return markdown, empty when there is nothing to say
     */
    public String markdown(final List<Match> matches) {
        Set<String> sections = new LinkedHashSet<>();
        for (Match match : matches) {
            String section = HoverService.render(match.node());
            if (section != null && !section.isBlank()) {
                sections.add(section);
            }
        }
        return String.join(SECTION_BREAK, sections);
    }

    /**
     * Call signatures of the matches. A method or constructor has one. A
     * type has one for each constructor. A field or property has none.
     *
     * @param matches matches
     * @return signatures, possibly empty
     */
    public List<SignatureInformation> signatures(final List<Match> matches) {
        List<SignatureInformation> signatures = new ArrayList<>();
        for (Match match : matches) {
            if (match.node() instanceof MethodNode method) {
                signatures.add(SignatureHelpService.signatureInformation(writtenName(method), method));
            } else if (match.node() instanceof ClassNode type) {
                for (ConstructorNode constructor : type.getDeclaredConstructors()) {
                    if (declared(constructor, type, type)) {
                        MethodNode shown = match.inSource() ? constructor : named(constructor);
                        signatures.add(SignatureHelpService.signatureInformation(writtenName(shown), shown));
                    }
                }
            }
        }
        return signatures;
    }

    private static void addMembers(final List<Match> matches, final ClassNode type, final Name name,
                                   final Map<ClassNode, CompiledDocument> sources) {
        String member = name.member();
        boolean source = type.isPrimaryClassNode();
        Set<String> seen = new HashSet<>();
        if (member.equals(simpleName(type))) {
            for (ConstructorNode constructor : type.getDeclaredConstructors()) {
                if (declared(constructor, type, type) && accepts(constructor, name)) {
                    matches.add(new Match(source ? constructor : named(constructor), sources.get(type)));
                }
            }
        }
        List<ClassNode> owners = supertypes(type);
        for (ClassNode owner : owners) {
            for (MethodNode method : owner.getDeclaredMethods(member)) {
                if (declared(method, owner, type) && !method.isScriptBody() && seen.add(key(method))
                        && accepts(method, name)) {
                    CompiledDocument document = sources.get(owner);
                    matches.add(new Match(document == null ? named(method) : method, document));
                }
            }
        }
        if (!source) {
            for (MetaMethod extension : ExtensionCatalog.applicable(typeClass(type), member)) {
                MethodNode method = extensionNode(extension);
                if (seen.add(key(method)) && accepts(method, name)) {
                    matches.add(new Match(method, null));
                }
            }
        }
        if (name.parameters() != null) {
            return;
        }
        for (ClassNode owner : owners) {
            PropertyNode property = owner.getProperty(member);
            if (property != null && !property.isSynthetic()) {
                matches.add(new Match(property, sources.get(owner)));
                return;
            }
            FieldNode field = owner.getDeclaredField(member);
            if (field != null && visible(field, field.getModifiers(), owner, type)) {
                matches.add(new Match(field, sources.get(owner)));
                return;
            }
        }
    }

    /** The type, its superclasses, then every interface, then {@code Object}. */
    private static List<ClassNode> supertypes(final ClassNode type) {
        Set<ClassNode> all = new LinkedHashSet<>();
        for (ClassNode next = type; next != null && all.size() < MAX_SUPERTYPES; next = next.getSuperClass()) {
            if (!all.add(next.redirect())) {
                break;
            }
        }
        for (ClassNode declared : List.copyOf(all)) {
            for (ClassNode face : declared.getAllInterfaces()) {
                if (all.size() < MAX_SUPERTYPES) {
                    all.add(face.redirect());
                }
            }
        }
        all.add(ClassHelper.OBJECT_TYPE);
        return List.copyOf(all);
    }

    /** A source member needs a position. Generated members have none. */
    private static boolean declared(final MethodNode method, final ClassNode owner, final ClassNode type) {
        if (!visible(method, method.getModifiers(), owner, type)) {
            return false;
        }
        return !owner.isPrimaryClassNode() || method.getLineNumber() > 0;
    }

    /** Private members count only in the source type that was named. */
    private static boolean visible(final AnnotatedNode node, final int modifiers, final ClassNode owner,
                                   final ClassNode type) {
        if (node.isSynthetic() || (modifiers & Opcodes.ACC_SYNTHETIC) != 0) {
            return false;
        }
        return !Modifier.isPrivate(modifiers) || (owner == type && owner.isPrimaryClassNode());
    }

    private static boolean accepts(final MethodNode method, final Name name) {
        List<String> wanted = name.parameters();
        if (wanted == null) {
            return true;
        }
        Parameter[] parameters = method.getParameters();
        if (parameters.length != wanted.size()) {
            return false;
        }
        for (int i = 0; i < parameters.length; i++) {
            ClassNode type = parameters[i].getType();
            String spec = wanted.get(i);
            if (!spec.equals(dotted(erased(type, false))) && !spec.equals(dotted(erased(type, true)))
                    && !spec.equals(dotted(unresolved(type)))) {
                return false;
            }
        }
        return true;
    }

    private static String key(final MethodNode method) {
        StringBuilder key = new StringBuilder(method.getName());
        for (Parameter parameter : method.getParameters()) {
            key.append('\0').append(erased(parameter.getType(), false));
        }
        return key.toString();
    }

    private static String erased(final ClassNode type, final boolean simple) {
        if (type.isArray()) {
            return erased(type.getComponentType(), simple) + ARRAY;
        }
        return simple ? type.getNameWithoutPackage() : type.getName();
    }

    /** A type variable keeps the name it was written with. */
    private static String unresolved(final ClassNode type) {
        if (type.isArray()) {
            return unresolved(type.getComponentType()) + ARRAY;
        }
        return type.getUnresolvedName();
    }

    private static String writtenName(final MethodNode method) {
        if (method instanceof ConstructorNode && method.getDeclaringClass() != null) {
            return simpleName(method.getDeclaringClass());
        }
        return method.getName();
    }

    private static String simpleName(final ClassNode type) {
        String name = type.getNameWithoutPackage();
        return name.substring(name.lastIndexOf('$') + 1);
    }

    private static String dotted(final String name) {
        return name.replace('$', '.');
    }

    private static Class<?> typeClass(final ClassNode type) {
        return ClassHelper.isObjectType(type) ? Object.class : ExtensionCatalog.typeClass(type);
    }

    /**
     * A classpath method with the parameter names its class file records.
     * The resolver names them {@code param0} when the class was compiled
     * without {@code -parameters}.
     */
    private static MethodNode named(final MethodNode method) {
        Parameter[] parameters = method.getParameters();
        boolean unnamed = false;
        for (Parameter parameter : parameters) {
            unnamed |= UNNAMED_PARAMETER.matcher(parameter.getName()).matches();
        }
        if (!unnamed) {
            return method;
        }
        String[] names = CompletionService.reflectedParameterNames(method, parameters);
        if (names.length != parameters.length) {
            return method;
        }
        Parameter[] renamed = new Parameter[parameters.length];
        for (int i = 0; i < parameters.length; i++) {
            renamed[i] = new Parameter(parameters[i].getType(), names[i]);
        }
        MethodNode shown = method instanceof ConstructorNode
                ? new ConstructorNode(method.getModifiers(), renamed, method.getExceptions(), null)
                : new MethodNode(method.getName(), method.getModifiers(), method.getReturnType(), renamed,
                        method.getExceptions(), null);
        shown.setDeclaringClass(method.getDeclaringClass());
        return shown;
    }

    /** An extension method as the caller writes it: the receiver is the declaring class. */
    private static MethodNode extensionNode(final MetaMethod extension) {
        CachedClass[] types = extension.getParameterTypes();
        int count = types == null ? 0 : types.length;
        String[] names = ExtensionCatalog.parameterNames(extension, count);
        Parameter[] parameters = new Parameter[count];
        for (int i = 0; i < count; i++) {
            Class<?> type = types[i] == null ? Object.class : types[i].getTheClass();
            parameters[i] = new Parameter(ClassHelper.make(type), names[i]);
        }
        MethodNode method = new MethodNode(extension.getName(), extension.getModifiers(),
                ClassHelper.make(extension.getReturnType()), parameters, ClassNode.EMPTY_ARRAY, null);
        method.setDeclaringClass(ClassHelper.make(extension.getDeclaringClass().getTheClass()));
        return method;
    }

    /**
     * The name as written, then with each trailing dot read as a nested-class
     * separator, then the same under every default import.
     */
    private static ClassNode classpathType(final String type, final CompilationSnapshot snapshot) {
        List<String> candidates = new ArrayList<>();
        String candidate = type;
        candidates.add(candidate);
        for (int i = 0; i < MAX_NESTING; i++) {
            int dot = candidate.lastIndexOf('.');
            if (dot < 0) {
                break;
            }
            candidate = candidate.substring(0, dot) + '$' + candidate.substring(dot + 1);
            candidates.add(candidate);
        }
        for (String name : candidates) {
            ClassNode found = snapshot.classpathType(name);
            if (found != null) {
                return found;
            }
        }
        for (String prefix : ResolveVisitor.DEFAULT_IMPORTS) {
            for (String name : candidates) {
                ClassNode found = snapshot.classpathType(prefix + name);
                if (found != null) {
                    return found;
                }
            }
        }
        // the compiler imports these two classes as well, not their package
        if ("BigInteger".equals(type)) {
            return ClassHelper.BigInteger_TYPE;
        }
        return "BigDecimal".equals(type) ? ClassHelper.BigDecimal_TYPE : null;
    }

    private static Name parse(final String symbol) {
        if (symbol == null || symbol.length() > MAX_LENGTH) {
            throw malformed();
        }
        String text = symbol.strip();
        int hash = text.indexOf('#');
        String type = hash < 0 ? text : text.substring(0, hash);
        requireQualifiedName(type);
        if (hash < 0) {
            return new Name(type, null, null);
        }
        String rest = text.substring(hash + 1);
        int open = rest.indexOf('(');
        String member = open < 0 ? rest : rest.substring(0, open);
        if (!identifier(member)) {
            throw malformed();
        }
        if (open < 0) {
            return new Name(type, member, null);
        }
        if (!rest.endsWith(")")) {
            throw malformed();
        }
        String list = rest.substring(open + 1, rest.length() - 1);
        List<String> parameters = new ArrayList<>();
        if (!list.isBlank()) {
            for (String part : list.split(",", -1)) {
                parameters.add(parameterType(part.strip()));
            }
        }
        return new Name(type, member, List.copyOf(parameters));
    }

    /** {@code Type}, {@code Type[]} or {@code Type...}, in the form {@link #erased} produces. */
    private static String parameterType(final String part) {
        String base = part;
        StringBuilder suffix = new StringBuilder();
        if (base.endsWith(VARARGS)) {
            suffix.append(ARRAY);
            base = base.substring(0, base.length() - VARARGS.length()).stripTrailing();
        }
        while (base.endsWith(ARRAY)) {
            suffix.append(ARRAY);
            base = base.substring(0, base.length() - ARRAY.length()).stripTrailing();
        }
        requireQualifiedName(base);
        return dotted(base) + suffix;
    }

    private static void requireQualifiedName(final String name) {
        for (String segment : name.split("[.$]", -1)) {
            if (!identifier(segment)) {
                throw malformed();
            }
        }
    }

    /** A Java identifier without {@code $}, which separates nested classes here. */
    private static boolean identifier(final String text) {
        if (text.isEmpty() || !Character.isJavaIdentifierStart(text.codePointAt(0))) {
            return false;
        }
        for (int i = 0; i < text.length(); ) {
            int point = text.codePointAt(i);
            if (point == '$' || !Character.isJavaIdentifierPart(point) || Character.isIdentifierIgnorable(point)) {
                return false;
            }
            i += Character.charCount(point);
        }
        return true;
    }

    private static IllegalArgumentException malformed() {
        return new IllegalArgumentException("malformed symbol");
    }
}
