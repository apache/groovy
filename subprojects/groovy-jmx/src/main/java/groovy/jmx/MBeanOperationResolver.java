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
package groovy.jmx;

import groovy.lang.GroovyRuntimeException;
import groovy.lang.MissingMethodException;
import org.codehaus.groovy.reflection.CachedClass;
import org.codehaus.groovy.reflection.ParameterTypes;
import org.codehaus.groovy.runtime.FormatHelper;
import org.codehaus.groovy.runtime.MetaClassHelper;
import org.codehaus.groovy.runtime.wrappers.Wrapper;

import javax.management.ObjectName;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Resolves overloaded JMX MBean operations and prepares invocation arguments
 * using Groovy's dynamic parameter distance and coercion rules.
 */
final class MBeanOperationResolver {

    private static final int MAX_ARRAY_DIMENSIONS = 255;

    private static final Map<String, Class<?>> PRIMITIVE_TYPES = Map.of(
            "boolean", boolean.class,
            "byte", byte.class,
            "char", char.class,
            "short", short.class,
            "int", int.class,
            "long", long.class,
            "float", float.class,
            "double", double.class);

    private MBeanOperationResolver() {
    }

    static List<Operation> filter(List<Operation> grouped, String method, int arity) {
        if (grouped == null) {
            return List.of();
        }
        List<Operation> matched = new ArrayList<>(grouped.size());
        for (Operation operation : grouped) {
            if (operation.matches(method, arity)) {
                matched.add(operation);
            }
        }
        return matched;
    }

    /**
     * Selects the overload with the smallest Groovy parameter distance. Among
     * candidates with equal distance, a strictly more specific signature wins;
     * if none does, the call is ambiguous. When no overload whose parameter
     * types are known on the client is applicable, an operation whose types
     * cannot be loaded here may still match on the server: the last such
     * operation is chosen. Otherwise no operation is applicable.
     *
     * @throws MissingMethodException if no operation is applicable
     * @throws GroovyRuntimeException if the call is ambiguous
     */
    static Selection select(List<Operation> matches, Object[] args, ObjectName name) {
        Class<?>[] argTypes = args.length == 0
                ? MetaClassHelper.EMPTY_TYPE_ARRAY
                : MetaClassHelper.convertToTypeArray(args);
        List<Selection> best = new ArrayList<>(2);
        long bestDistance = Long.MAX_VALUE;
        Operation unresolved = null;

        for (Operation operation : matches) {
            ParameterTypes types = operation.parameterTypes(argTypes);
            if (types == null) {
                unresolved = operation;
                continue;
            }
            if (!isApplicable(types, argTypes, args)) {
                continue;
            }
            long distance = MetaClassHelper.calculateParameterDistance(argTypes, types);
            if (distance < bestDistance) {
                bestDistance = distance;
                best.clear();
            }
            if (distance == bestDistance) {
                best.add(new Selection(operation, types));
            }
        }

        if (best.isEmpty()) {
            if (unresolved != null) {
                return new Selection(unresolved, null);
            }
            throw new MissingMethodException(matches.get(0).name, GroovyMBean.class, args);
        }
        return best.size() == 1 ? best.get(0) : mostSpecific(best, args, name);
    }

    static Object[] prepareArguments(Object[] args, ParameterTypes types) {
        if (args.length == 0) {
            return args;
        }
        CachedClass[] params = types == null ? null : types.getParameterTypes();
        Object[] callArgs = null;
        for (int i = 0; i < args.length; i++) {
            Object original = args[i];
            Object value = original instanceof Wrapper wrapper ? wrapper.unwrap() : original;
            if (params != null && value != null) {
                value = params[i].coerceArgument(value);
            }
            if (value != original) {
                if (callArgs == null) {
                    // Use Object[].class so storing a coerced value into a covariant array
                    // (e.g. BigDecimal[] or GString[]) cannot trigger ArrayStoreException
                    callArgs = Arrays.copyOf(args, args.length, Object[].class);
                }
                callArgs[i] = value;
            }
        }
        return callArgs != null ? callArgs : args;
    }

    private static boolean isApplicable(ParameterTypes types, Class<?>[] argTypes, Object[] args) {
        CachedClass[] params = types.getParameterTypes();
        for (int i = 0; i < params.length; i++) {
            CachedClass param = params[i];
            Object arg = args[i] instanceof Wrapper wrapper ? wrapper.unwrap() : args[i];
            if (param.isPrimitive() && arg == null) {
                return false;
            }
            if (!param.isAssignableFrom(argTypes[i])) {
                return false;
            }
        }
        return true;
    }

    private static Selection mostSpecific(List<Selection> tied, Object[] args, ObjectName name) {
        List<Selection> undominated = new ArrayList<>(tied.size());
        for (Selection candidate : tied) {
            if (!isDominated(candidate, tied)) {
                undominated.add(candidate);
            }
        }
        if (undominated.size() == 1) {
            return undominated.get(0);
        }
        StringBuilder msg = new StringBuilder("Ambiguous method overloading for operation ")
                .append(name).append('#').append(tied.get(0).operation.name)
                .append(".\nCannot resolve which operation to invoke for ")
                .append(FormatHelper.toArrayString(args))
                .append(" due to overlapping signatures between:");
        for (Selection candidate : undominated) {
            msg.append("\n\t").append(Arrays.toString(candidate.operation.signature));
        }
        msg.append("\nUse server().invoke(name(), operation, arguments, signature) to choose one.");
        throw new GroovyRuntimeException(msg.toString());
    }

    private static boolean isDominated(Selection candidate, List<Selection> tied) {
        Class<?>[] candidateTypes = candidate.types.getNativeParameterTypes();
        for (Selection other : tied) {
            if (other != candidate && isStrictlyMoreSpecific(other.types.getNativeParameterTypes(), candidateTypes)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isStrictlyMoreSpecific(Class<?>[] left, Class<?>[] right) {
        boolean stricter = false;
        for (int i = 0; i < left.length; i++) {
            if (!right[i].isAssignableFrom(left[i])) {
                return false;
            }
            if (!left[i].isAssignableFrom(right[i])) {
                stricter = true;
            }
        }
        return stricter;
    }

    /**
     * Loads a type named in an MBean signature, in source ({@code java.lang.String[]})
     * or JVM descriptor ({@code [Ljava.lang.String;}) form, or returns {@code null}.
     */
    private static Class<?> loadType(String typeName, Class<?>[] argTypes, int index) {
        if (typeName == null || typeName.isEmpty()) {
            return null;
        }
        int dimensions = 0;
        String baseName = typeName;
        if (baseName.charAt(0) != '[') {
            while (baseName.endsWith("[]")) {
                if (++dimensions > MAX_ARRAY_DIMENSIONS) {
                    return null;
                }
                baseName = baseName.substring(0, baseName.length() - 2);
            }
        }
        Class<?> type = PRIMITIVE_TYPES.get(baseName);
        if (type == null) {
            type = loadClass(baseName, argTypes, index);
        }
        if (type == null) {
            return null;
        }
        for (int i = 0; i < dimensions; i++) {
            type = type.arrayType();
        }
        return type;
    }

    /**
     * Tries the class loader of the argument in the same position, then those of
     * the other arguments, the thread context class loader and the class loader
     * of {@code GroovyMBean}. An argument's own loader comes first so that a type
     * shadowed in another loader resolves to the class of the argument.
     */
    private static Class<?> loadClass(String className, Class<?>[] argTypes, int index) {
        Set<ClassLoader> loaders = new LinkedHashSet<>();
        if (argTypes[index] != null) {
            loaders.add(argTypes[index].getClassLoader());
        }
        for (Class<?> argType : argTypes) {
            if (argType != null) {
                loaders.add(argType.getClassLoader());
            }
        }
        ClassLoader tccl = Thread.currentThread().getContextClassLoader();
        if (tccl != null) {
            loaders.add(tccl);
        }
        loaders.add(GroovyMBean.class.getClassLoader());
        for (ClassLoader loader : loaders) {
            try {
                return Class.forName(className, false, loader);
            } catch (ClassNotFoundException | LinkageError | SecurityException
                     | IllegalArgumentException | IllegalStateException ignore) {
                // try the next loader
            }
        }
        return null;
    }

    /**
     * Whether a class from this loader may be cached for every later call:
     * the bootstrap loader, or {@code GroovyMBean}'s loader or one of its parents.
     */
    private static boolean isStandardLoader(ClassLoader loader) {
        for (ClassLoader ancestor = GroovyMBean.class.getClassLoader(); ancestor != null; ancestor = ancestor.getParent()) {
            if (ancestor == loader) {
                return true;
            }
        }
        return loader == null;
    }

    static final class Operation {
        final String name;
        final String[] signature;
        private volatile ParameterTypes cachedTypes;

        Operation(String name, String[] signature) {
            this.name = name;
            this.signature = signature;
        }

        boolean matches(String method, int arity) {
            return signature.length == arity && Objects.equals(name, method);
        }

        boolean matches(String method, String[] types) {
            return Objects.equals(name, method) && Arrays.equals(signature, types);
        }

        /**
         * Returns the parameter types, or {@code null} if one of them cannot be loaded
         * on the client. Types resolved by standard loaders are cached; types of other
         * loaders depend on the arguments and are resolved for each call.
         */
        ParameterTypes parameterTypes(Class<?>[] argTypes) {
            ParameterTypes types = cachedTypes;
            if (types != null) {
                return types;
            }
            Class<?>[] resolved = new Class<?>[signature.length];
            boolean cacheable = true;
            for (int i = 0; i < signature.length; i++) {
                Class<?> type = loadType(signature[i], argTypes, i);
                if (type == null) {
                    return null;
                }
                cacheable &= isStandardLoader(type.getClassLoader());
                resolved[i] = type;
            }
            types = new ParameterTypes(resolved);
            types.getParameterTypes(); // initialize before publishing to other threads
            if (cacheable) {
                cachedTypes = types;
            }
            return types;
        }
    }

    static final class Selection {
        final Operation operation;
        final ParameterTypes types;

        Selection(Operation operation, ParameterTypes types) {
            this.operation = operation;
            this.types = types;
        }
    }
}
