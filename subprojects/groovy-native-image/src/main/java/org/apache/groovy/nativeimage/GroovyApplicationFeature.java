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
package org.apache.groovy.nativeimage;

import org.codehaus.groovy.runtime.MetaClassHelper;
import org.graalvm.nativeimage.hosted.Feature;
import org.graalvm.nativeimage.hosted.RuntimeProxyCreation;
import org.graalvm.nativeimage.hosted.RuntimeReflection;
import org.graalvm.nativeimage.hosted.RuntimeResourceAccess;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * A GraalVM feature that registers what a dynamic Groovy application reflects
 * over, so that the application builds into a native image without a
 * native-image agent run. It complements the metadata the Groovy jars ship for
 * the runtime's own needs, and is enabled by this module being on the class
 * path of the image build.
 * <p>
 * The <em>application</em> is every class-path entry that holds a class
 * compiled by Groovy, other than the Groovy jars. As the analysis reaches types:
 * <ul>
 * <li>a type of the application is registered with all its members, since any
 * of them may be called dynamically, by a computed name included;</li>
 * <li>any other public type, in the JDK, a library or Groovy itself, has those
 * public members registered whose <em>name</em> reached application code uses
 * dynamically (see {@link DynamicUsage}): the receiver of a dynamic call is not
 * known at build time but its name is;</li>
 * <li>an interface that application code coerces to, or that a method
 * registered above takes as a parameter and has a single abstract method, is
 * registered for a dynamic proxy, for a closure to be coerced to.</li>
 * </ul>
 * Resources of the application's entries, and of the class-path directories,
 * are included as well.
 * <p>
 * What only run-time values determine stays out of reach, and needs reachability
 * metadata as before: classes loaded by a computed name, and members of
 * non-application types called by a computed name.
 *
 * @since 7.0.0
 */
public class GroovyApplicationFeature implements Feature {

    private static final String[] GROOVY_PACKAGES = {"groovy.", "org.codehaus.groovy.", "org.apache.groovy."};
    private static final String[] BUILDER_MODULES = {"org.graalvm.", "jdk.graal.", "jdk.internal.", "com.oracle."};

    /**
     * Methods the runtime itself calls by name on an application's behalf, so
     * that no call site names them: {@code list.sum()} calls {@code plus}, a
     * range calls {@code next}, and {@code switch} calls {@code isCase}.
     */
    private static final Set<String> CALLED_BY_RUNTIME = Set.of(
            "asBoolean", "asType", "call", "clone", "compareTo", "div", "getAt", "isCase", "iterator",
            "minus", "multiply", "negative", "next", "plus", "positive", "previous");

    /** The bytes of every application class compiled by Groovy, and {@code null} for other application classes. */
    private final Map<String, byte[]> applicationClasses = new HashMap<>();
    private final Queue<Class<?>> reached = new ConcurrentLinkedQueue<>();

    private final List<Class<?>> otherTypes = new ArrayList<>();
    private final Set<String> methodNames = new HashSet<>(CALLED_BY_RUNTIME);
    private final Set<String> propertyNames = new HashSet<>();
    private final Set<Class<?>> constructed = new HashSet<>();
    private final Set<Class<?>> proxied = new HashSet<>();
    private final Set<Object> registeredMembers = new HashSet<>();
    private int applicationTypes;

    @Override
    public String getDescription() {
        return "Registers what a dynamic Groovy application reflects over";
    }

    @Override
    public void beforeAnalysis(BeforeAnalysisAccess access) {
        Module application = access.getApplicationClassLoader().getUnnamedModule();
        List<Path> entries = new ArrayList<>(access.getApplicationClassPath());
        entries.addAll(access.getApplicationModulePath());
        for (Path entry : entries) {
            try {
                readEntry(entry, application);
            } catch (IOException e) {
                throw new UncheckedIOException("cannot read class path entry " + entry, e);
            }
        }
        access.registerSubtypeReachabilityHandler((a, type) -> reached.add(type), Object.class);
    }

    @Override
    public void duringAnalysis(DuringAnalysisAccess access) {
        int before = registeredMembers.size() + proxied.size() + applicationTypes;
        Set<String> newMethods = new HashSet<>();
        Set<String> newProperties = new HashSet<>();
        List<Class<?>> newTypes = new ArrayList<>();
        for (Class<?> type; (type = reached.poll()) != null; ) {
            if (type.isArray() || type.isPrimitive()) continue;
            if (applicationClasses.containsKey(type.getName())) {
                registerApplicationType(type);
                byte[] classFile = applicationClasses.get(type.getName());
                if (classFile != null) {
                    DynamicUsage usage = DynamicUsage.scan(classFile);
                    newMethods.addAll(usage.methodNames);
                    newProperties.addAll(usage.propertyNames);
                    for (String name : usage.classConstants) registerConstructors(access.findClassByName(name));
                    for (String name : usage.coercionTargets) registerProxy(access.findClassByName(name), false);
                }
            } else if (isAccessible(type)) {
                newTypes.add(type);
            }
        }
        newMethods.removeAll(methodNames);
        newProperties.removeAll(propertyNames);
        if (!newMethods.isEmpty() || !newProperties.isEmpty()) {
            for (Class<?> type : otherTypes) registerNamedMembers(type, newMethods, newProperties);
            methodNames.addAll(newMethods);
            propertyNames.addAll(newProperties);
        }
        for (Class<?> type : newTypes) registerNamedMembers(type, methodNames, propertyNames);
        otherTypes.addAll(newTypes);
        if (registeredMembers.size() + proxied.size() + applicationTypes != before) access.requireAnalysisIteration();
    }

    @Override
    public void afterAnalysis(AfterAnalysisAccess access) {
        System.out.printf("Groovy application: registered %d application types, %d methods, constructors and fields, and %d proxies, for %d method and %d property names%n",
                applicationTypes, registeredMembers.size(), proxied.size(), methodNames.size(), propertyNames.size());
    }

    //--------------------------------------------------------------------------
    // the application's class-path entries

    private void readEntry(Path entry, Module module) throws IOException {
        if (Files.isDirectory(entry)) {
            readTree(entry, true, module);
        } else if (Files.isRegularFile(entry)) {
            try (FileSystem jar = FileSystems.newFileSystem(entry, (ClassLoader) null)) {
                Path root = jar.getPath("/");
                if (!isGroovyJar(root)) readTree(root, false, module);
            }
        }
    }

    private void readTree(Path root, boolean directory, Module module) throws IOException {
        // an application packed together with Groovy into a single jar
        boolean containsGroovy = Files.exists(root.resolve("groovy/lang/GroovyObject.class"));
        Map<String, byte[]> classes = new HashMap<>();
        List<String> resources = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                String path = root.relativize(file).toString().replace(file.getFileSystem().getSeparator(), "/");
                if (!path.endsWith(".class")) {
                    if (isApplicationResource(path)) resources.add(path);
                } else if (!path.startsWith("META-INF/") && !path.endsWith("module-info.class")) {
                    String name = path.substring(0, path.length() - ".class".length()).replace('/', '.');
                    if (containsGroovy && (startsWithAny(name, GROOVY_PACKAGES) || name.startsWith("groovyjarjar"))) continue;
                    byte[] classFile = Files.readAllBytes(file);
                    classes.put(name, DynamicUsage.isCompiledByGroovy(classFile) ? classFile : null);
                }
            }
        }
        boolean compiledByGroovy = classes.values().stream().anyMatch(classFile -> classFile != null);
        if (compiledByGroovy) classes.forEach(applicationClasses::putIfAbsent);
        // build tools keep resources in a directory of their own
        if (compiledByGroovy || directory) {
            for (String resource : resources) RuntimeResourceAccess.addResource(module, resource);
        }
    }

    private static boolean isGroovyJar(Path root) throws IOException {
        Path file = root.resolve("META-INF/MANIFEST.MF");
        if (!Files.exists(file)) return false;
        try (InputStream in = Files.newInputStream(file)) {
            Attributes attributes = new Manifest(in).getMainAttributes();
            String title = attributes.getValue(Attributes.Name.IMPLEMENTATION_TITLE);
            return title != null && title.startsWith("Groovy:")
                    && "The Apache Software Foundation".equals(attributes.getValue(Attributes.Name.IMPLEMENTATION_VENDOR));
        }
    }

    /** Leaves out what describes the entry to build tools rather than being read by the application. */
    private static boolean isApplicationResource(String path) {
        return !path.startsWith("META-INF/native-image/") && !path.startsWith("META-INF/maven/")
                && !path.equals("META-INF/MANIFEST.MF") && !path.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)");
    }

    //--------------------------------------------------------------------------
    // registration

    private void registerApplicationType(Class<?> type) {
        applicationTypes++;
        RuntimeReflection.register(type);
        RuntimeReflection.registerAllDeclaredConstructors(type);
        RuntimeReflection.registerAllDeclaredMethods(type);
        RuntimeReflection.registerAllMethods(type);
        RuntimeReflection.registerAllDeclaredFields(type);
        if (type.isRecord()) RuntimeReflection.registerAllRecordComponents(type);
        try {
            RuntimeReflection.register(type.getDeclaredConstructors());
            for (Method method : type.getDeclaredMethods()) registerMethod(method);
            // inherited from types outside the application, protected ones included
            for (Class<?> c = type.getSuperclass(); c != null && !applicationClasses.containsKey(c.getName()); c = c.getSuperclass()) {
                if (startsWithAny(c.getName(), GROOVY_PACKAGES)) break; // the Groovy jars ship these
                for (Method method : c.getDeclaredMethods()) {
                    if ((method.getModifiers() & (Modifier.PUBLIC | Modifier.PROTECTED)) != 0) registerMethod(method);
                }
            }
            for (Field field : type.getDeclaredFields()) {
                RuntimeReflection.register(field);
                registerProxy(field.getType(), true);
            }
        } catch (LinkageError e) {
            // a signature names a type of an absent optional dependency
            System.out.println("Warning: members of " + type.getName() + " not registered: " + e);
        }
        // names the metaclass registry and the JavaBeans Introspector probe for
        RuntimeReflection.registerClassLookup("groovy.runtime.metaclass." + type.getName() + "MetaClass");
        RuntimeReflection.registerClassLookup(type.getName() + "BeanInfo");
        RuntimeReflection.registerClassLookup(type.getName() + "Customizer");
    }

    private void registerNamedMembers(Class<?> type, Set<String> methods, Set<String> properties) {
        try {
            for (Method method : type.getDeclaredMethods()) {
                if (!Modifier.isPublic(method.getModifiers())) continue;
                String name = method.getName();
                if (methods.contains(name) || isAccessorOfAny(name, properties)) registerMethod(method);
            }
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isPublic(field.getModifiers()) && properties.contains(field.getName()) && registeredMembers.add(field)) {
                    RuntimeReflection.register(field);
                }
            }
        } catch (LinkageError ignore) {
            // a signature names a type of an absent optional dependency: the type is unusable reflectively on a JVM too
        }
    }

    private void registerMethod(Method method) {
        if (!registeredMembers.add(method)) return;
        RuntimeReflection.register(method);
        for (Class<?> parameter : method.getParameterTypes()) registerProxy(parameter, true);
    }

    private void registerConstructors(Class<?> type) {
        if (type == null || applicationClasses.containsKey(type.getName()) || !isAccessible(type)
                || Modifier.isAbstract(type.getModifiers()) || !constructed.add(type)) return;
        try {
            for (Constructor<?> constructor : type.getConstructors()) {
                registeredMembers.add(constructor);
                RuntimeReflection.register(constructor);
                for (Class<?> parameter : constructor.getParameterTypes()) registerProxy(parameter, true);
            }
        } catch (LinkageError ignore) {
            // as in registerNamedMembers
        }
    }

    private void registerProxy(Class<?> type, boolean functionalOnly) {
        if (type == null || !type.isInterface() || type.isAnnotation() || type.isSealed()) return;
        if (!applicationClasses.containsKey(type.getName()) && !isAccessible(type)) return;
        if (functionalOnly && !hasSingleAbstractMethod(type)) return;
        if (proxied.add(type)) RuntimeProxyCreation.register(type);
    }

    static boolean hasSingleAbstractMethod(Class<?> type) {
        Set<String> names = new HashSet<>();
        for (Method method : type.getMethods()) {
            if (Modifier.isAbstract(method.getModifiers()) && !isObjectMethod(method)) names.add(method.getName());
        }
        return names.size() == 1;
    }

    private static boolean isObjectMethod(Method method) {
        try {
            Object.class.getMethod(method.getName(), method.getParameterTypes());
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    static boolean isAccessorOfAny(String method, Set<String> properties) {
        int prefix = method.startsWith("get") || method.startsWith("set") ? 3 : method.startsWith("is") ? 2 : 0;
        if (prefix == 0 || method.length() == prefix) return false;
        String capitalized = method.substring(prefix);
        return properties.contains(capitalized) || properties.contains(MetaClassHelper.convertPropertyName(capitalized))
                || properties.contains(Character.toLowerCase(capitalized.charAt(0)) + capitalized.substring(1));
    }

    /** Whether code in another module may use the type, and it belongs to the image rather than its builder. */
    private static boolean isAccessible(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getEnclosingClass()) {
            if (!Modifier.isPublic(c.getModifiers())) return false;
        }
        Module module = type.getModule();
        return !startsWithAny(type.getName(), BUILDER_MODULES) && (!module.isNamed() || module.isExported(type.getPackageName()));
    }

    private static boolean startsWithAny(String name, String[] prefixes) {
        for (String prefix : prefixes) {
            if (name.startsWith(prefix)) return true;
        }
        return false;
    }
}
