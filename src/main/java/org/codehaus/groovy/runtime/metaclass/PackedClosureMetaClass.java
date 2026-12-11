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
package org.codehaus.groovy.runtime.metaclass;

import groovy.lang.MetaClassImpl;
import groovy.lang.MetaClassRegistry;
import groovy.lang.MetaMethod;
import groovy.lang.MissingMethodException;
import org.codehaus.groovy.reflection.ParameterTypes;
import org.codehaus.groovy.runtime.MetaClassHelper;
import org.codehaus.groovy.runtime.PackedClosure;
import org.codehaus.groovy.runtime.wrappers.Wrapper;

import java.util.Collections;
import java.util.List;

/**
 * The stock metaclass for {@link PackedClosure}, giving packed closures their own MOP
 * standing (the analog of {@link ClosureMetaClass} for generated closure classes, whose
 * per-class metaclasses packed closures deliberately do not have).
 * <p>
 * {@code invokeMethod("call"/"doCall")} dispatches straight to the adapter — a plain
 * virtual call that routes to the hosting class's dispatch tables — with no reflection
 * anywhere on the path, and, matching {@link ClosureMetaClass#invokeMethod}, without consulting
 * categories for the closure-invocation names. (A dynamic call site selects with
 * {@code getMethodWithCaching} first, which finds a category method for either kind of
 * closure.) An argument cast at a dynamic call site is checked by its cast type, as
 * {@code ClosureMetaClass} selects by it: {@link MetaClassImpl}'s selection does not take the
 * adapter's erased {@code doCall} for such a call, nor, for a classic call site, which selects by
 * classes that do not tell a cast type from a value's class, for any call of {@code call} or
 * {@code doCall}, so the call comes here with its cast arguments. Each fixed-arity family member class gets its own instance of
 * this metaclass from the registry (a per-class registry can only be per-adapter-class),
 * so class-level metaclass changes affect every packed closure of that member's arity;
 * per-instance {@code setMetaClass} is honoured as usual — the adapter's dispatch guard
 * routes perturbed instances through the replacement's {@code invokeMethod}.
 * <p>
 * {@code respondsTo(Object, String, Object[])} is instance-faithful: the fixed-arity
 * family member's {@code doCall}(s) are erased to {@code Object} parameters (and
 * {@code FixedN}'s is varargs), so the answer for the closure-invocation names is
 * additionally filtered by the instance's declared parameter types (which the adapter
 * carries for exactly this purpose). Purely class-level introspection
 * ({@code pickMethod}, {@code getMetaMethods}) necessarily reflects the shared adapter
 * class, not any single literal.
 *
 * @since 6.0.0
 */
public final class PackedClosureMetaClass extends MetaClassImpl {

    private static final Object[] NO_ARGS = new Object[0];

    /**
     * Creates the metaclass for one packed-closure adapter class.
     *
     * @param registry registry that owns this metaclass
     * @param theClass adapter class for one fixed-arity family member
     */
    public PackedClosureMetaClass(final MetaClassRegistry registry, final Class theClass) {
        super(registry, theClass);
    }

    @Override
    public Object invokeMethod(final Class sender, final Object object, final String methodName,
                               final Object[] originalArguments, final boolean isCallToSuper, final boolean fromInsideClass) {
        if (!isCallToSuper && object instanceof PackedClosure closure && isClosureCall(methodName)) {
            // reflection-free: a plain virtual call into the adapter, which coerces and routes
            // to the hosting class's dispatch tables; user exceptions propagate unwrapped, as
            // Closure.call's fallback expects. dispatchAll receives the argument array INTACT
            // (a single Object[] argument stays one argument, as on a generated closure class),
            // where MetaMethod selection on a varargs doCall would spread it.
            Object[] arguments = (originalArguments != null) ? originalArguments : NO_ARGS;
            return closure.dispatchAll(hasCast(arguments) ? uncast(closure, arguments) : arguments);
        }
        return super.invokeMethod(sender, object, methodName, originalArguments, isCallToSuper, fromInsideClass);
    }

    /**
     * {@inheritDoc}
     * <p>
     * Selects nothing for {@code call} and {@code doCall}. Only classic call sites select by
     * classes, and they never link a call of a generated closure class, whose metaclass is a
     * {@link ClosureMetaClass}: they call {@link #invokeMethod} with the call site's arguments,
     * whose cast types it decides by. The classes of a cast argument here are its cast type, and
     * nothing tells them from the classes of the values, which the adapter's erased {@code doCall}
     * would take.
     */
    @Override
    public MetaMethod getMethodWithCaching(final Class sender, final String methodName, final Class<?>[] params) {
        return isClosureCall(methodName) ? null : super.getMethodWithCaching(sender, methodName, params);
    }

    private static boolean isClosureCall(final String methodName) {
        return "call".equals(methodName) || "doCall".equals(methodName);
    }

    private static boolean hasCast(final Object[] arguments) {
        if (arguments != null) {
            for (Object argument : arguments) {
                if (argument instanceof Wrapper) return true;
            }
        }
        return false;
    }

    /**
     * The values of a call some of whose arguments were cast at the call site. A dynamic call
     * site passes such an argument as a {@link Wrapper} that carries the cast type, and
     * {@link ClosureMetaClass} selects {@code doCall} by that type, not by the value's class:
     * {@code { String s -> }.call((Object) 'x')} is a {@link MissingMethodException} on a
     * generated closure class, and {@code (Object) ['x']} is not a {@code List} to destructure.
     * The adapter's {@code doCall} is erased to {@code Object} parameters, so the cast types are
     * checked here against the literal's declared ones before they are dropped.
     * <p>
     * The cast types also decide how the arguments meet a trailing array parameter, by
     * {@link ParameterTypes#correctArguments}, which a closure class applies to the same arguments:
     * a value cast to the array type, or to an array of its dimension ({@code (GString[]) null} for
     * {@code String... a}), is the array, and one cast to another type ({@code (Object) null} for
     * {@code Object... a}) is one element of it.
     * <p>
     * A single argument cast to a {@code List} type the signature does not take is a list to
     * destructure, as on a closure class, which selects again for the list's elements: a call
     * with no list ({@code (List) null}), or with elements no {@code doCall} takes, is a
     * {@link MissingMethodException}, even where the signature takes the list's own class
     * ({@code { ArrayList a -> }}). For elements it does take, {@code ClosureMetaClass} casts the
     * {@code Wrapper} itself to {@code List} and fails with a {@code ClassCastException}; that is
     * not mirrored, and the elements are the arguments.
     */
    private static Object[] uncast(final PackedClosure closure, final Object[] arguments) {
        Class<?>[] castTypes = MetaClassHelper.convertToTypeArray(arguments);
        Object[] values = arguments.clone();
        MetaClassHelper.unwrap(values);
        ParameterTypes signature = new ParameterTypes(closure.getParameterTypes());
        if (signature.isValidMethod(castTypes)) {
            Object[] corrected = signature.correctArguments(arguments.clone());
            MetaClassHelper.unwrap(corrected); // correctArguments unwraps only what meets a trailing array
            return corrected;
        }
        if (values.length == 1 && List.class.isAssignableFrom(castTypes[0]) && values[0] != null) {
            Object[] elements = ((List<?>) values[0]).toArray();
            if (signature.isValidMethod(elements)) {
                // the adapter destructures a list its signature does not take as it stands
                return signature.isValidMethod(values) ? elements : values;
            }
        }
        throw new MissingMethodException("doCall", closure.getClass(), values);
    }

    @Override
    public List<MetaMethod> respondsTo(final Object obj, final String name, final Object[] argTypes) {
        List<MetaMethod> answer = super.respondsTo(obj, name, argTypes);
        if (!answer.isEmpty() && obj instanceof PackedClosure
                && ("call".equals(name) || "doCall".equals(name))) {
            // the generic varargs doCall answers everything; filter by the instance's
            // declared parameter types so introspection matches a generated closure class
            Class<?>[] classes = MetaClassHelper.castArgumentsToClassArray(argTypes);
            if (!new ParameterTypes(((PackedClosure) obj).getParameterTypes()).isValidMethod(classes)) {
                return Collections.emptyList();
            }
        }
        return answer;
    }
}
