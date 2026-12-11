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
package org.codehaus.groovy.runtime;

import groovy.lang.Closure;
import groovy.lang.MissingMethodException;
import org.apache.groovy.internal.util.UncheckedThrow;
import org.codehaus.groovy.classgen.asm.util.TypeUtil;
import org.codehaus.groovy.reflection.CachedClass;
import org.codehaus.groovy.reflection.ParameterTypes;
import org.codehaus.groovy.reflection.ReflectionCache;
import org.codehaus.groovy.reflection.stdclasses.CachedSAMClass;
import org.codehaus.groovy.runtime.typehandling.DefaultTypeTransformation;

import java.io.IOException;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.io.Serial;
import java.lang.reflect.Array;
import java.util.List;

/**
 * The shared {@link Closure} adapter family for {@code @PackedClosures} compact closure
 * compilation.
 * <p>
 * Normally the Groovy compiler generates one inner class per closure literal
 * (e.g. {@code Owner$_method_closure1}). Under {@code @PackedClosures} an <em>eligible</em>
 * closure body is instead hoisted into a synthetic method on the enclosing ("owner")
 * class, and the closure literal is replaced by an instance of the fixed-arity family
 * member matching its declared parameter count ({@link Fixed0}..{@link Fixed4},
 * {@link FixedIt} for implicit-parameter literals, {@link FixedN} for higher and vararg
 * arities), which dispatches back to that method. This removes the per-closure generated
 * class (and the deeply-nested {@code $_closure1$_closure2$_closure3} name explosion)
 * while still yielding a real {@code Closure} instance, so features that
 * operate through {@code call()} (iteration, {@code curry}, {@code memoize},
 * {@code trampoline}) continue to work — and the family member's declared {@code doCall}
 * signature(s) give class-level introspection (SAM-overload selection, MOP method
 * selection) exactly the view a generated closure class would present.
 * <p>
 * Dispatch goes through the hosting class's {@link GeneratedDispatcher} tables: the adapter
 * holds the class's shared dispatchers, the hoisted method's compile-time id, and its own
 * dispatch receiver (captured at construction, so {@code dehydrate()} leaves the closure
 * callable; {@code rehydrate()} can hand a new this object on as the copy's receiver). A target
 * taking one or two values beyond the receiver — the overwhelmingly common closure shapes —
 * dispatches through the array-free per-arity tables,
 * passing the receiver, captured values and arguments as plain parameters; anything else
 * packs {@code [receiver, captured..., args...]} into one array for the general table.
 * Either way the chain is ordinary, JIT-friendly bytecode — no reflection, and no
 * per-instance {@code MethodHandle} (which the JIT cannot constant-fold, making its invoker
 * path many times slower than a direct call). The id binds the exact hoisted method, so an
 * inherited packed closure can never misdispatch to a same-named method a subclass happens
 * to declare. Argument adaptation on every route replicates metaclass dispatch on a
 * generated closure class: arity mismatches raise {@code MissingMethodException}, a single
 * {@code List} the signature does not accept as it stands is destructured across the
 * parameters (whatever their number: {@code { String s -> }} takes {@code ['x']} as it takes
 * {@code 'x'}), trailing-array parameters
 * vararg-collect, and per-parameter coercion follows the metaclass compatibility rules
 * (including {@code Closure}-to-SAM).
 */
public abstract class PackedClosure extends Closure<Object> {

    @Serial
    private static final long serialVersionUID = 1L;
    private static final Object[] EMPTY = new Object[0];
    // one null argument; nothing writes into an argument array once it is handed to dispatchAll
    private static final Object[] SINGLE_NULL = {null};

    /**
     * Fixed-arity members of the adapter family: the compiler instantiates the member matching the
     * literal's declared parameter count ({@link FixedN} serves higher arities), so a packed
     * closure's arity is visible to class-level introspection exactly as on a generated closure
     * class — notably {@code MetaClassHelper}'s SAM-overload disambiguation, which reflects the
     * argument <em>class</em>'s declared {@code doCall} and cannot consult the instance. Each
     * member declares ONLY the arity-matched {@code doCall}(s) (delegating to {@link #dispatchAll})
     * and carries the {@link GeneratedClosure} marker that introspection keys on, so MOP method
     * selection sees exactly the signatures a generated closure class would declare — in
     * particular, no varargs {@code doCall(Object[])} that would exact-match a single
     * {@code Object[]} argument and spread it. The hot entry points remain the base {@code call}
     * lanes, which do not allocate for these shapes.
     */
    public static final class Fixed0 extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the zero-parameter packed closure. {@link #doCall()} then
         * forwards a shared empty argument array to {@link #dispatchAll}.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public Fixed0(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Invokes the hoisted method with no call arguments.
         * <p>
         * Passes the shared empty array to {@link #dispatchAll}, so this entry
         * allocates no argument array. A stored parameter count of zero packs the
         * receiver and the captured values and invokes the hoisted method. A single
         * non-array parameter is bound to null, and a single array parameter is
         * bound to an empty array of its component type. A stored count above one
         * raises {@link MissingMethodException}. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall() { return dispatchAll(EMPTY); }
    }

    /** Packed closure whose only {@code doCall} takes one argument and passes it to {@link #dispatchOne} after coercion. */
    public static final class Fixed1 extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the one-parameter packed closure. {@link #doCall(Object)}
         * coerces that argument and dispatches the one value.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public Fixed1(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Coerces {@code a} to the first stored parameter type and invokes
         * the hoisted method with that one value.
         * <p>
         * A parameter type of {@code Object}, an argument that is already an
         * instance of the parameter type, or a null argument for a reference
         * parameter type is passed through. A null argument for a primitive
         * parameter type raises {@link NullPointerException}, as on a generated
         * closure class. A {@link List} the parameter type does not accept is
         * destructured, as on a generated closure class: its one element is the
         * argument, a list no signature accepts the elements of raises
         * {@link MissingMethodException}, and one whose elements the closure class
         * would select but could not be passed as they are (a {@code GString} for
         * a {@code String}, or no element at all) raises
         * {@link IllegalArgumentException}. Every other value is coerced with the
         * metaclass rules used for a generated closure, and a value that cannot be
         * coerced raises {@link MissingMethodException}. No captured values use the
         * one-value dispatch table, one captured value uses the two-value
         * table with the capture before the argument, and any further
         * captures are packed with the receiver and the argument for the
         * general table. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @param a value supplied for the closure's parameter
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall(final Object a) { return dispatchOne(coerceSole(a)); }
    }

    /**
     * The implicit-parameter literal ({@code { it * 2 }}): a generated closure class declares both
     * {@code doCall()} and {@code doCall(Object)} for it, which class-level introspection reads as
     * the fuzzy "0 or 1" arity that lets the closure match both zero- and one-parameter SAM
     * overloads (GROOVY-10905) — so this member declares the same pair.
     */
    public static final class FixedIt extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the implicit-parameter packed closure. This member
         * declares both {@link #doCall()} and {@link #doCall(Object)}.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public FixedIt(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Invokes the implicit-parameter body with no supplied argument.
         * <p>
         * Passes the shared empty array to {@link #dispatchAll}, so this entry
         * allocates no argument array. A stored parameter count of zero packs the
         * receiver and the captured values and invokes the hoisted method. A single
         * non-array parameter is bound to null, and a single array parameter is
         * bound to an empty array of its component type. A stored count above one
         * raises {@link MissingMethodException}. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall() { return dispatchAll(EMPTY); }

        /**
         * Coerces the implicit parameter and invokes the hoisted method with it.
         * <p>
         * The argument goes through the same coercion as the one argument of
         * {@link Fixed1#doCall(Object)}. The implicit parameter is stored as
         * {@code Object}, as a generated closure class declares it, so in practice
         * every argument, a null or a {@link List} included, is passed through as
         * it stands. No captured values use the
         * one-value dispatch table, one captured value uses the two-value
         * table with the capture before the argument, and any further
         * captures are packed with the receiver and the argument for the
         * general table. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @param a value supplied for the implicit parameter
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall(final Object a) { return dispatchOne(coerceSole(a)); }
    }

    /** Packed closure whose only {@code doCall} takes two arguments and passes them to {@link #dispatchTwo}. */
    public static final class Fixed2 extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the two-parameter packed closure.
         * {@link #doCall(Object, Object)} coerces the pair and dispatches them.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public Fixed2(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Coerces both arguments and invokes the hoisted method with them.
         * <p>
         * When nothing was captured, each argument is coerced to the matching
         * stored parameter type and the two-value table is used. Otherwise
         * the two arguments are packed with the receiver and the captured
         * values and coerced on the way into the general table. A value that
         * cannot be coerced raises {@link MissingMethodException}. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @param a value supplied for the first parameter
         * @param b value supplied for the second parameter
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall(final Object a, final Object b) { return dispatchTwo(a, b); }
    }

    /** Packed closure whose only {@code doCall} takes three arguments and forwards them to {@link #dispatchAll}. */
    public static final class Fixed3 extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the three-parameter packed closure.
         * {@link #doCall(Object, Object, Object)} copies the three values into
         * an array and passes that array to {@link #dispatchAll}.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public Fixed3(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Copies the three arguments into a new array and dispatches that list.
         * <p>
         * When the stored parameter count is three, each value is coerced to
         * the matching parameter type and packed with the receiver and the
         * captured values for the general dispatcher. A different stored
         * count is adapted by {@link #dispatchAll}. An argument list that
         * still does not fit, or a value that cannot be coerced, raises
         * {@link MissingMethodException}. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @param a value supplied for the first parameter
         * @param b value supplied for the second parameter
         * @param c value supplied for the third parameter
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall(final Object a, final Object b, final Object c) { return dispatchAll(new Object[]{a, b, c}); }
    }

    /** Packed closure whose only {@code doCall} takes four arguments and forwards them to {@link #dispatchAll}. */
    public static final class Fixed4 extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the four-parameter packed closure.
         * {@link #doCall(Object, Object, Object, Object)} copies the four
         * values into an array and passes that array to {@link #dispatchAll}.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public Fixed4(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Copies the four arguments into a new array and dispatches that list.
         * <p>
         * When the stored parameter count is four, each value is coerced to
         * the matching parameter type and packed with the receiver and the
         * captured values for the general dispatcher. A different stored
         * count is adapted by {@link #dispatchAll}. An argument list that
         * still does not fit, or a value that cannot be coerced, raises
         * {@link MissingMethodException}. An exception thrown by the
         * hoisted method propagates to the caller.
         *
         * @param a value supplied for the first parameter
         * @param b value supplied for the second parameter
         * @param c value supplied for the third parameter
         * @param d value supplied for the fourth parameter
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall(final Object a, final Object b, final Object c, final Object d) { return dispatchAll(new Object[]{a, b, c, d}); }
    }

    /**
     * Arities above four (rare) and vararg-shaped literals (trailing array parameter, e.g.
     * {@code { ...z -> }}, any arity): a varargs {@code doCall} — MOP selection packs the
     * arguments back into one array, and {@link #dispatchAll} applies the same arity/coercion
     * contract as the base {@code call} lanes. For the vararg shapes this varargs declaration is
     * also the <em>faithful</em> one: their generated class declares a vararg {@code doCall},
     * whose selection flexibility (zero arguments collect to an empty trailing array where a
     * fixed one-parameter {@code doCall} would null-fill) a {@code Fixed*} member cannot
     * reproduce. A single {@code Object[]} argument spreads through MOP routes here, exactly as
     * it feeds the trailing array of a classed vararg {@code doCall}.
     */
    public static final class FixedN extends PackedClosure implements GeneratedClosure {
        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * Initializes the packed closure used for five or more parameters and
         * for a trailing array parameter. {@link #doCall(Object...)} forwards
         * its array to {@link #dispatchAll}.
         * <p>
         * The arguments are forwarded to {@link PackedClosure}. {@code owner} is
         * stored as the closure owner, the delegate, and the {@code this} object,
         * and as the receiver each later dispatch passes to the hoisted method.
         * The general, one-value, and two-value dispatchers are taken from
         * {@code dispatchers}. {@code id} and {@code method} are stored.
         * {@code captured} is kept by reference, and a null array is replaced with
         * an empty one. {@link Closure} first fills the parameter metadata by
         * reflecting this member's {@code doCall}; that metadata is then replaced
         * by {@code visibleTypes}, which is also kept by reference.
         *
         * @param owner the object stored as the closure owner, the delegate, and the
         *     {@code this} object, and as the receiver passed to the hoisted method.
         *     A static hoisted method is given the enclosing class
         * @param dispatchers the hosting class's {@link GeneratedDispatcher} tables.
         *     The general, one-value, and two-value dispatchers are read from this bundle
         * @param id index of the hoisted method in those tables
         * @param method name of the hoisted method, kept for diagnostics
         * @param captured values closed over from the enclosing scope and passed ahead
         *     of the call arguments. {@code null} is stored as an empty array; a
         *     non-null array is retained by reference
         * @param visibleTypes declared parameter types, retained by reference and
         *     installed as this closure's parameter metadata in place of the types
         *     reflected from {@code doCall}
         * @param strict value stored for the delegate and resolve-strategy guards.
         *     {@code true} makes a non-null delegate other than the owner, or a strategy other
         *     than owner-first or owner-only, fail when it is set
         */
        public FixedN(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
            super(owner, dispatchers, id, method, captured, visibleTypes, strict);
        }

        /**
         * Forwards the varargs array to the hoisted method.
         * <p>
         * A null array is a single null argument. A caller that passes one
         * {@code Object[]} supplies that array as {@code args}, so its
         * elements are the call arguments. An exact stored parameter count
         * coerces each value and dispatches. When the argument list holds one
         * {@link List} the signature does not accept as it stands, its elements
         * are the arguments, as on a generated closure class: elements no
         * signature accepts raise {@link MissingMethodException}, and elements the
         * closure class would select but could not be passed as they are (a
         * {@code GString} for a {@code String}, a missing or extra element) raise
         * {@link IllegalArgumentException}. A lone null argument no signature
         * accepts raises {@link NullPointerException}, as on a generated closure
         * class. A trailing array parameter collects extra arguments, and a call
         * one argument short of that signature supplies an empty array for it.
         * An argument list that still does not fit, or a value that cannot
         * be coerced, raises {@link MissingMethodException}. An exception
         * thrown by the hoisted method propagates to the caller.
         *
         * @param args call arguments already packed into one array. {@code null} is one null argument
         * @return the value returned by the hoisted method, or {@code null} when that method is void
         */
        public Object doCall(final Object... args) {
            // a null array is a lone null argument that method selection passed as the array
            // itself (no arguments at all arrive as an empty array): the closure class's own
            // doCall binds it as that one argument, so it stays one argument here too
            return dispatchAll((args != null) ? args : SINGLE_NULL);
        }
    }

    /**
     * The single entry point for creating a packed closure, reached from generated bytecode via
     * {@link ScriptBytecodeAdapter#packedClosure} (so neither this class nor the fixed-arity family
     * members appear on the emitted-bytecode surface). The runtime shape switch is negligible
     * against the object-creation cost. {@code implicit} marks an implicit-{@code it} literal
     * (fuzzy 0/1 arity), {@code vararg} a trailing-array parameter; both need the varargs
     * {@code doCall} that only {@code FixedIt}/{@code FixedN} declare.
     */
    public static PackedClosure create(final Object owner, final GeneratedDispatcher.Bundle dispatchers,
            final int id, final String method, final Object[] captured, final Class[] visibleTypes,
            final boolean strict, final boolean implicit, final boolean vararg) {
        return create(owner, dispatchers, id, method, captured, visibleTypes, strict, implicit, vararg, false);
    }

    /**
     * As {@link #create(Object, GeneratedDispatcher.Bundle, int, String, Object[], Class[], boolean, boolean, boolean)},
     * with {@code usesReceiver} marking a hoisted body that uses its receiver (see {@link #rehydrate}).
     */
    public static PackedClosure create(final Object owner, final GeneratedDispatcher.Bundle dispatchers,
            final int id, final String method, final Object[] captured, final Class[] visibleTypes,
            final boolean strict, final boolean implicit, final boolean vararg, final boolean usesReceiver) {
        PackedClosure closure = member(owner, dispatchers, id, method, captured, visibleTypes, strict, implicit, vararg);
        closure.usesReceiver = usesReceiver;
        return closure;
    }

    private static PackedClosure member(final Object owner, final GeneratedDispatcher.Bundle dispatchers,
            final int id, final String method, final Object[] captured, final Class[] visibleTypes,
            final boolean strict, final boolean implicit, final boolean vararg) {
        if (implicit) return new FixedIt(owner, dispatchers, id, method, captured, visibleTypes, strict);
        if (!vararg) {
            switch (visibleTypes.length) {
                case 0: return new Fixed0(owner, dispatchers, id, method, captured, visibleTypes, strict);
                case 1: return new Fixed1(owner, dispatchers, id, method, captured, visibleTypes, strict);
                case 2: return new Fixed2(owner, dispatchers, id, method, captured, visibleTypes, strict);
                case 3: return new Fixed3(owner, dispatchers, id, method, captured, visibleTypes, strict);
                case 4: return new Fixed4(owner, dispatchers, id, method, captured, visibleTypes, strict);
                default: break;
            }
        }
        return new FixedN(owner, dispatchers, id, method, captured, visibleTypes, strict);
    }

    /**
     * The hoisted method's receiver, captured at construction. Dispatch uses this — never
     * {@code getOwner()} — so {@code dehydrate()} (which nulls the visible owner for its
     * disconnect contract) leaves the closure callable, exactly as a generated closure class whose
     * body never touches the owner. Only {@link #rehydrate} replaces it, on the copy it returns,
     * and only where that method's guard allows it.
     * Serialization stays blocked either way ({@link #writeObject}).
     */
    private Object receiver;
    /**
     * Whether the compiler found that the hoisted body uses its receiver, which it can only use as
     * an instance of the enclosing class ({@code this}, an instance member, an inner class
     * creation). {@code false} for a body that does not, and for classes compiled before the
     * compiler passed it.
     */
    private boolean usesReceiver;
    private final GeneratedDispatcher dispatcher;
    private final GeneratedDispatcher.Arity1 arity1;
    private final GeneratedDispatcher.Arity2 arity2;
    private final int id;
    private final String method;
    private final Object[] captured;
    private final boolean strict;
    // GEP-27 open closures: the live resolver an open closure's free names go through (also
    // its captured[0]), attached by OpenClosure#create; null for an ordinary packed closure.
    // It replaces the strict guard rather than coexisting with it: OpenClosure#create, the only
    // caller of openOver, always passes strict=false, so classic and strict exclude each other.
    private OpenClosure.ClassicResolver classic;
    // Lazy: only the out-of-line paths need it (an arity mismatch, and an argument that is not an
    // instance of its parameter type and may be a List to destructure), and building it in the
    // constructor would put an allocation on every closure creation and push <init> past the JIT's
    // inline budget. Volatile, and published only once fully initialised: see paramInfo().
    private volatile ParameterTypes paramInfo;

    /**
     * @param owner        the enclosing instance the hoisted method lives on (also used as thisObject;
     *                     the enclosing class itself for a hoisted method in a static context)
     * @param dispatchers  the hosting class's shared dispatch tables (see {@link GeneratedDispatcher})
     * @param id           the hoisted method's compile-time-assigned index in those tables
     * @param method       the name of the hoisted synthetic method (kept for diagnostics only)
     * @param captured     values captured from the enclosing scope, passed before the call arguments
     *                     on every dispatch (a written capture passes its shared
     *                     {@code groovy.lang.Reference} unchanged, so writes still propagate)
     * @param visibleTypes the closure's declared parameter types, so callers that key behaviour on
     *                     {@code getParameterTypes()} (DGM arity/type decisions) and argument
     *                     adaptation (vararg collection into a trailing array parameter) behave
     *                     exactly as with a generated closure class
     * @param strict       whether the delegate guard throws. {@code true} for the dynamic trust path
     *                     (an unverifiable {@code @PackedClosures} assertion must fail fast on misuse);
     *                     {@code false} when the type checker PROVED every free name owner-resolved,
     *                     or the body has no free name at all.
     */
    public PackedClosure(final Object owner, final GeneratedDispatcher.Bundle dispatchers, final int id, final String method, final Object[] captured, final Class[] visibleTypes, final boolean strict) {
        super(owner, owner);
        this.receiver = owner;
        this.dispatcher = dispatchers.dispatcher;
        this.arity1 = dispatchers.arity1;
        this.arity2 = dispatchers.arity2;
        this.id = id;
        this.method = method;
        this.captured = (captured != null) ? captured : EMPTY;
        this.strict = strict;
        this.maximumNumberOfParameters = visibleTypes.length;
        this.parameterTypes = visibleTypes;
    }

    /** Attaches the open body's resolver, so delegate/strategy changes reconfigure name resolution. */
    void openOver(final OpenClosure.ClassicResolver resolver) {
        this.classic = resolver;
        resolver.bind(this);
    }

    // GEP-27 runtime guard: a hoisted body binds free names to the owner at compile time, so it
    // cannot honour a caller-set delegate. Rather than silently mis-resolve (returning the owner's
    // member where a normal closure would reach the delegate), fail fast at the point of misuse.
    // Setting the delegate to the owner is the harmless default and stays a no-op.
    @Override
    public void setDelegate(final Object delegate) {
        if (strict && delegate != null && delegate != getOwner()) {
            throw delegateRefused();
        }
        // checked first, so a rejected delegate changes nothing (classic is null when strict)
        if (classic != null) classic.setDelegate(delegate);
        super.setDelegate(delegate);
    }

    // GROOVY-12661: Closure.rehydrate writes delegate, owner and thisObject on the copy directly,
    // past setDelegate, while the hoisted body keeps calling the receiver captured at construction.
    // So the same guard applies here: on the dynamic trust path refuse a delegate, owner or this
    // object other than that receiver. null (the dehydrate() disconnect) and the receiver itself
    // stay allowed, so rehydrating onto the original owner keeps working. A body with no free name
    // is not strict: it cannot observe the new objects, so rehydrating it anywhere keeps working.
    // GROOVY-12666: a @CompileStatic closure class runs its body against getThisObject(), so a copy
    // rehydrated with another this object calls that object's members, or throws
    // ClassCastException when called if the object is not an instance of the enclosing class. The
    // hoisted body runs against the receiver, so the copy takes the new this object as its receiver
    // when that is sound or the body needs it: always for a body that uses its receiver (the
    // dispatch table's checkcast then throws the same ClassCastException for a foreign object), and
    // for any other body only when the object is an instance of the receiver's class or of the
    // enclosing class (the receiver may be a subclass instance running an inherited method). A body
    // that does not use its receiver keeps the old one for a foreign object, so rehydrating it onto a
    // builder or other unrelated this object (the DSL idiom) keeps working. A null this object, the
    // dehydrate() disconnect, keeps the receiver too.
    @Override
    public Closure<Object> rehydrate(final Object delegate, final Object owner, final Object thisObject) {
        if (strict) {
            if (delegate != null && delegate != receiver) {
                throw delegateRefused();
            }
            if ((owner != null && owner != receiver) || (thisObject != null && thisObject != receiver)) {
                throw new UnsupportedOperationException(
                        "Cannot rehydrate a @PackedClosures closure (hoisted method '" + method
                        + "') with a different owner or this object: its free names were bound to the "
                        + "owner at compile time, so a new owner cannot be honoured. Remove "
                        + "@PackedClosures from this scope, or exclude this closure, if it relies on "
                        + "owner- or delegate-based resolution.");
            }
        }
        PackedClosure result = (PackedClosure) super.rehydrate(delegate, owner, thisObject);
        if (!strict && thisObject != null && thisObject != receiver
                && (usesReceiver || receiver.getClass().isInstance(thisObject) || isEnclosingClassInstance(thisObject))) {
            result.receiver = thisObject;
        }
        return result;
    }

    /**
     * Whether the object is an instance of the class hosting the hoisted method. The dispatch
     * tables are lambdas spun in that class, so they are its nestmates, but their nest host is the
     * top-level class, not a nested hosting class. The receiver is an instance of the hosting
     * class, so the first nestmate among the receiver's class and its superclasses is the hosting
     * class or a subclass of it, and an instance of that is always one of the hosting class. Where
     * the lambdas are ordinary classes (native images) they are their own nest host and have no
     * such nestmate; that, or a failed lookup, leaves only the receiver's class to count.
     */
    private boolean isEnclosingClassInstance(final Object thisObject) {
        if (dispatcher == null) return false;
        try {
            Class<?> table = dispatcher.getClass();
            for (Class<?> c = receiver.getClass(); c != null; c = c.getSuperclass()) {
                if (c.isNestmateOf(table)) return c.isInstance(thisObject);
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private UnsupportedOperationException delegateRefused() {
        return new UnsupportedOperationException(
                "Cannot set a delegate on a @PackedClosures closure (hoisted method '" + method
                + "'): its free names were bound to the owner at compile time, so an external "
                + "delegate cannot be honoured. Remove @PackedClosures from this scope, or "
                + "exclude this closure, if it relies on delegate-based resolution.");
    }

    @Override
    public void setResolveStrategy(final int resolveStrategy) {
        // DELEGATE_FIRST/DELEGATE_ONLY need a delegate the hoisted body cannot consult; TO_SELF
        // would resolve names against this shared adapter, which has no user-defined members.
        // Only owner-based resolution (OWNER_FIRST/OWNER_ONLY) is reproducible by a hoisted body.
        if (strict && resolveStrategy != OWNER_FIRST && resolveStrategy != OWNER_ONLY) {
            throw new UnsupportedOperationException(
                    "Cannot set resolveStrategy=" + strategyName(resolveStrategy)
                    + " on a @PackedClosures closure (hoisted method '" + method + "'): a hoisted "
                    + "body resolves free names against the owner at compile time, so only "
                    + "OWNER_FIRST/OWNER_ONLY are supported. Remove @PackedClosures from this "
                    + "scope, or exclude this closure.");
        }
        // checked first, so a rejected strategy changes nothing (classic is null when strict)
        if (classic != null) classic.setResolveStrategy(resolveStrategy);
        super.setResolveStrategy(resolveStrategy);
    }

    /**
     * Names the hoisted body, so diagnostics identify the literal the way a generated class's
     * name would ({@code Script$_run_closure1} becomes {@code Script.$packed$closure$0}).
     */
    @Override
    public String toString() {
        Object owner = getOwner();
        Class<?> oc = (owner instanceof Class) ? (Class<?>) owner : (owner != null ? owner.getClass() : null);
        return (oc != null ? oc.getName() : "?") + "." + method + "@" + Integer.toHexString(hashCode());
    }

    private static String strategyName(final int s) {
        switch (s) {
            case DELEGATE_FIRST: return "DELEGATE_FIRST";
            case DELEGATE_ONLY:  return "DELEGATE_ONLY";
            case TO_SELF:        return "TO_SELF";
            default:             return String.valueOf(s);
        }
    }

    /**
     * Packed closures are not serializable: the dispatch state is bound to hidden classes of the
     * hosting class's module. Without this, the default field walk would fail deep inside
     * {@code ObjectOutputStream} with a cryptic hidden-class name; instead fail fast with a
     * message naming the closure and the opt-out. Note {@code Closure#dehydrate()} — the classed
     * closure's route to serializability — does not help a packed closure: the dispatch fields
     * remain, so opting the declaring scope out of packing is the remedy.
     *
     */
    @Serial
    private void writeObject(final ObjectOutputStream out) throws IOException {
        Object owner = getOwner();
        String where = (owner == null) ? ""
                : " on " + ((owner instanceof Class) ? ((Class<?>) owner).getName() : owner.getClass().getName());
        throw new NotSerializableException(
                "packed closure (hoisted body '" + method + "'" + where + "). Packed closures are not"
                + " serializable and dehydrate() does not help (the dispatch state remains); exclude"
                + " the declaring scope from packing -- e.g. @PackedClosures(mode = DISABLED) on the"
                + " method or class, or compile without groovy.target.closure.pack -- if this closure"
                + " must be serialized.");
    }

    // Dispatch call() straight to dispatchAll: a varargs doCall would be vararg-ambiguous
    // through the metaclass when a single argument is itself an Object[] (the metaclass would treat
    // the element as the whole argument list and spread it) — which is exactly why dispatchAll is
    // NOT named doCall. No reflective step lies between this lane and the hoisted body, so there is
    // no invoker wrapping to undo: body exceptions propagate as-is, as on Closure.call's cached
    // handle path (only mopCall, which goes through the metaclass, unwraps).
    @Override
    public final Object call(final Object... args) {
        if (!mopUnperturbed()) return mopCall((args != null) ? args : EMPTY);
        return dispatchAll((args != null) ? args : EMPTY);
    }

    // Fast lane for the ubiquitous one-argument call (each/collect on an arity-1 closure): the base
    // class would wrap the argument in an Object[] and re-enter the varargs path, costing an array
    // and a hop through doCall. This method must stay SMALL: it sits between a hot caller loop and
    // the hoisted body, and inlines into it when hot — with the per-arity tables there is then no
    // argument array at all on the common shapes.
    @Override
    public final Object call(final Object arguments) {
        // one fused branch to the cold path keeps this lane small enough to inline even at
        // cool call sites (and its own standalone compilation lean): the argument-wrapping
        // fallbacks allocate, so they live out-of-line in callGeneral
        if (maximumNumberOfParameters != 1 || !mopUnperturbed()) return callGeneral(arguments);
        return dispatchOne(coerceSole(arguments));
    }

    private Object callGeneral(final Object arguments) {
        if (maximumNumberOfParameters != 1) return call(new Object[]{arguments});
        return mopCall(new Object[]{arguments});
    }

    // The MOP guard (Closure#mopUnperturbed) sits on the call entry points only; dispatchAll stays
    // direct because the subclass doCalls the MOP fallback selects delegate straight to it.

    /** The full MOP route for perturbed instances: interception, categories and EMC all apply. */
    private Object mopCall(final Object[] args) {
        try {
            return getMetaClass().invokeMethod(this, "doCall", args);
        } catch (InvokerInvocationException e) {
            UncheckedThrow.rethrow(e.getCause());
            return null; // unreachable
        }
    }

    /**
     * The single dispatch entry every route funnels into: the {@code call} lanes, the
     * {@code Fixed*} subclasses' arity-true {@code doCall}s, and the
     * {@code PackedClosureMetaClass} short-circuit. Deliberately NOT named {@code doCall}: a
     * public varargs {@code doCall(Object[])} inherited by every family member would, under
     * MOP-routed dispatch, exact-match a single {@code Object[]} argument, beat
     * {@code doCall(Object)}, and spread the array — a generated closure class declares no such
     * method, so a classed closure never spreads.
     *
     * @param args the arguments passed to the call
     */
    public final Object dispatchAll(final Object[] args) {
        // Like call(Object), the exact-arity paths here must stay small enough to inline.
        // Anything rare lives in doCallAdapted/coerce, out of the inlining budget.
        Object[] provided = (args != null) ? args : EMPTY;
        int arity = maximumNumberOfParameters; // direct field reads: cheaper than the virtual getters
        // the caller supplied exactly the declared number of arguments (the common each()/collect()
        // call): skip correctArguments and vararg-collection adaptation -- the dispatch table's
        // case does any primitive unboxing -- and dispatch. A lone argument still goes through
        // coerceSole, whose out-of-line tail destructures a List the parameter does not accept.
        if (provided.length != arity) return doCallAdapted(provided, arity);
        if (arity == 1) return dispatchOne(coerceSole(provided[0]));
        Class<?>[] types = parameterTypes;
        if (arity == 2 && captured.length == 0) {
            Object a = provided[0], b = provided[1];
            if (!plain(a, types[0]) || !plain(b, types[1])) {
                Object[] converted = converted(provided, provided);
                a = converted[0];
                b = converted[1];
            }
            return arity2.dispatch2(id, receiver, a, b);
        }
        return dispatchArray(provided, arity);
    }

    /**
     * Dispatches a single value: through the array-free tables while the captured values fit
     * ({@code dispatch1} for none, {@code dispatch2} for one — together the overwhelmingly
     * common closure shapes), else through the general array table.
     *
     * @param arg the value passed to the wrapped closure
     */
    final Object dispatchOne(final Object arg) {
        Object[] captured = this.captured;
        int caps = captured.length;
        if (caps == 0) return arity1.dispatch1(id, receiver, arg);
        if (caps == 1) return arity2.dispatch2(id, receiver, captured[0], arg);
        Object[] all = new Object[2 + caps];
        all[0] = receiver;
        System.arraycopy(captured, 0, all, 1, caps);
        all[1 + caps] = arg;
        return dispatcher.dispatch(id, all);
    }

    /** Two values: the array-free table when nothing is captured, else the general array table. */
    final Object dispatchTwo(final Object a, final Object b) {
        if (captured.length != 0) return dispatchArray(new Object[]{a, b}, 2);
        Class<?>[] types = parameterTypes;
        if (plain(a, types[0]) && plain(b, types[1])) return arity2.dispatch2(id, receiver, a, b);
        Object[] both = {a, b};
        Object[] converted = converted(both, both);
        return arity2.dispatch2(id, receiver, converted[0], converted[1]);
    }

    /** The general shape: coerce and pack {@code [owner, captured..., args...]} for the array table. */
    private Object dispatchArray(final Object[] provided, final int arity) {
        Object[] captured = this.captured;
        int base = 1 + captured.length;
        Object[] all = new Object[base + arity];
        all[0] = receiver;
        System.arraycopy(captured, 0, all, 1, captured.length);
        System.arraycopy(converted(provided, provided), 0, all, base, arity);
        return dispatcher.dispatch(id, all);
    }

    // The fast test of coerceArg: an argument the parameter takes with no conversion at all.
    private static boolean plain(final Object arg, final Class<?> t) {
        return t == Object.class || t.isInstance(arg) || (arg == null && !t.isPrimitive());
    }

    /**
     * The arguments of a call of the declared length, each as its parameter takes it. A generated
     * closure class selects a {@code doCall} for all the arguments before it converts any of them,
     * so a call with an argument no {@code doCall} takes is a {@link MissingMethodException}
     * reporting the caller's arguments, and nothing is converted for it: a lazy {@code GString}
     * is not rendered, and a conversion that would fail (a float infinity for a {@code BigDecimal}
     * parameter) is not tried. Once the call is taken, the conversions are those of the closure
     * class's invocation, and what one of them throws goes to the caller as it is.
     *
     * @param args     one argument per parameter; returned as it is when no argument needs converting
     * @param original the caller's arguments, which the closure class selects by
     */
    private Object[] converted(final Object[] args, final Object[] original) {
        Class<?>[] types = parameterTypes;
        int i = 0;
        while (i < args.length && takesAsItIs(args[i], types[i])) i += 1;
        if (i == args.length) return args;
        if (!paramInfo().isValidMethod(original)) {
            throw new MissingMethodException("doCall", getClass(), original);
        }
        Object[] converted = args.clone(); // args may be correctArguments' shared ARRAY_WITH_NULL
        for (; i < args.length; i += 1) {
            converted[i] = coerceArg(args[i], types[i]);
        }
        return converted;
    }

    // plain, or a primitive parameter's own wrapper, which the dispatch table unboxes
    private static boolean takesAsItIs(final Object arg, final Class<?> t) {
        return plain(arg, t) || (arg != null && t.isPrimitive() && TypeUtil.autoboxType(t).isInstance(arg));
    }

    // The dispatch table's case checkcasts/unboxes to the declared types; only a reference type
    // the argument is NOT already an instance of needs Groovy coercion (e.g. GString -> String),
    // matching a generated closure class. Cheapest test first: Object-typed parameters (every
    // implicit-it and untyped param) exit on one comparison. Primitive parameters are checked
    // against their wrapper, exactly as metaclass selection autoboxes ({ int x -> } accepts an
    // Integer, coerces a compatible number shape, and rejects a Long with MME).
    final Object coerceArg(final Object arg, final Class<?> t) {
        // hot-path shape matters: this inlines into the call lanes, so it is a few cheap tests
        // with everything rare out-of-line (a primitive parameter fails isInstance and re-checks
        // against its wrapper in the tail, exactly as metaclass selection autoboxes). null binds
        // to any reference type; only null for a primitive parameter leaves the lane. One fused
        // test keeps the method within the JIT's MaxInlineSize.
        if (t == Object.class || t.isInstance(arg) || (arg == null && !t.isPrimitive())) return arg;
        return coerceArgSlow(arg, t);
    }

    // The lone argument of a one-parameter closure, on every route (call(Object), an argument
    // array of one, the family members' doCall(Object)). The tests are those of coerceArg, so an
    // argument the parameter takes as it stands costs what it did; only one that is not an
    // instance of the parameter type goes on to ask whether it is a List to destructure.
    final Object coerceSole(final Object arg) {
        Class<?> t = parameterTypes[0];
        if (t == Object.class || t.isInstance(arg) || (arg == null && !t.isPrimitive())) return arg;
        return coerceSoleSlow(arg, t);
    }

    private Object coerceSoleSlow(final Object arg, final Class<?> t) {
        if (arg == null) throw loneNullRefused(); // only a primitive parameter gets here with null
        // a primitive parameter given its own wrapper ({ int x -> }.call(1)) is the common case
        // here, and a wrapper is never a List: settle it before the List test
        if (t.isPrimitive() && TypeUtil.autoboxType(t).isInstance(arg)) return arg;
        if (arg instanceof List) {
            Object[] sole = {arg};
            if (!paramInfo().isValidMethod(sole)) return destructure((List<?>) arg, sole)[0];
        }
        return coerceArgSlow(arg, t);
    }

    // A lone null that no doCall accepts (null for a primitive parameter, or for a signature of
    // another length) is a NullPointerException on a generated closure class and not the
    // MissingMethodException of any other unaccepted argument: ClosureMetaClass#invokeMethod goes
    // on to ask whether the single argument is a List to destructure, of an argument class that
    // is null (List.class.isAssignableFrom(argClasses[0]), after pickClosureMethod finds nothing).
    // Callers see that exception, so it is the one raised here; a comment there points back here,
    // so the two change together.
    private static NullPointerException loneNullRefused() {
        return new NullPointerException("Cannot call a closure with a single null argument that none of its signatures accepts");
    }

    private ParameterTypes paramInfo() {
        ParameterTypes info = paramInfo;
        if (info == null) {
            // Racing initialisations build equivalent objects from the final parameterTypes, so any
            // winner will do, but each must be complete before another thread can see it.
            // ParameterTypes fills its fields lazily, and setParametersTypes writes isVargsMethod
            // after the volatile parameterTypes, so a thread reading the shared object in the middle
            // of that could see a stale isVargsMethod. Filling it here, before the volatile write
            // that publishes it, leaves nothing to fill later. The checks also use the
            // isValidMethod(Object[]) form, which reads the parameter types and not the flag.
            info = new ParameterTypes(parameterTypes);
            info.getParameterTypes();
            paramInfo = info;
        }
        return info;
    }

    /**
     * The elements of a single {@code List} argument as the closure's arguments, for a call the
     * signature does not accept with the list as it stands. This is the second step of
     * {@code ClosureMetaClass#invokeMethod}: it selects {@code doCall} for the list first, and
     * only when none applies selects again for the list's elements and invokes that method with
     * them. The second selection is by the same rule as the first, so elements no {@code doCall}
     * applies to are a {@link MissingMethodException}; the invocation is reflective and adapts
     * nothing, so elements the selection accepts but the method cannot take unconverted (a
     * {@code GString} for a {@code String}, none for a parameter that would default to null,
     * several for a trailing array) are the {@link IllegalArgumentException} of
     * {@code Method.invoke}.
     *
     * @param list     the single argument of the call
     * @param original the caller's arguments, for the exception
     * @return the elements, one per parameter, ready for the dispatch table
     */
    private Object[] destructure(final List<?> list, final Object[] original) {
        Object[] elements = list.toArray();
        if (!paramInfo().isValidMethod(elements)) {
            throw new MissingMethodException("doCall", getClass(), original);
        }
        Class<?>[] types = parameterTypes;
        if (elements.length != types.length) {
            throw new IllegalArgumentException("wrong number of arguments: " + elements.length + " expected: " + types.length);
        }
        for (int i = 0; i < elements.length; i++) {
            Object element = elements[i];
            Class<?> t = types[i];
            if (element == null ? t.isPrimitive() : !t.isInstance(element)) {
                if (element == null || !t.isPrimitive() || !widens(element.getClass(), t)) {
                    throw new IllegalArgumentException("argument type mismatch");
                }
                // left as it is: the dispatch table unboxes with DefaultTypeTransformation's
                // <type>Unbox, which takes any Number (and a Character as its code point) and so
                // performs every widening Method.invoke would, infinities included. Nothing is
                // written back into the array, which the list's toArray() may have typed narrower.
            }
        }
        return elements;
    }

    // Method.invoke unboxes an argument for a primitive parameter and then widens it as an
    // assignment would (JLS 5.1.2); it never narrows and never converts to or from boolean.
    private static boolean widens(final Class<?> boxed, final Class<?> primitive) {
        if (boxed == TypeUtil.autoboxType(primitive)) return true;
        int from = primitiveRank(boxed);
        return from != 0 && primitive != char.class && primitive != boolean.class
                && primitiveRank(TypeUtil.autoboxType(primitive)) > from;
    }

    private static int primitiveRank(final Class<?> boxed) {
        if (boxed == Byte.class) return 1;
        if (boxed == Short.class || boxed == Character.class) return 2;
        if (boxed == Integer.class) return 3;
        if (boxed == Long.class) return 4;
        if (boxed == Float.class) return 5;
        if (boxed == Double.class) return 6;
        return 0;
    }

    private Object coerceArgSlow(final Object arg, final Class<?> t) {
        if (t.isPrimitive()) {
            // no doCall applies to null for a primitive parameter; a call with one is refused
            // before any argument is converted (see converted), so this only guards the path
            if (arg == null) throw new MissingMethodException("doCall", getClass(), new Object[]{null});
            Class<?> ct = TypeUtil.autoboxType(t);
            return ct.isInstance(arg) ? arg : coerce(arg, ct);
        }
        return coerce(arg, t);
    }

    // A generated closure class accepts an argument exactly when metaclass method selection would:
    // MetaClassHelper-compatible shapes coerce (BigDecimal literal -> double parameter, GString ->
    // String, Closure -> SAM), an array parameter vararg-collects a single value, and anything else
    // is a MissingMethodException -- never a quiet castToType (String -> Integer would parse, and
    // String -> Object[] would explode into characters, where the metaclass rejects both).
    private Object coerce(final Object arg, final Class<?> t) {
        if (t.isArray()) {
            Class<?> ac = arg.getClass();
            // an array of the same dimension IS the parameter array, arriving in a different
            // guise (Integer[] where int[] is declared -- e.g. re-boxed by an upstream varargs
            // hop): convert it element-wise, exactly as CachedMethod invocation coerces after
            // ParameterTypes#fitToVargs applies the same dimension rule. Anything else is a
            // single element to vararg-wrap -- never castToType a non-array (String -> Object[]
            // would explode into characters, where the metaclass wraps).
            if (ac.isArray() && ArrayTypeUtils.dimension(ac) == ArrayTypeUtils.dimension(t)) {
                try {
                    return DefaultTypeTransformation.castToType(arg, t);
                } catch (RuntimeException e) {
                    throw new MissingMethodException("doCall", getClass(), new Object[]{arg});
                }
            }
            Object boxed = Array.newInstance(t.getComponentType(), 1);
            Array.set(boxed, 0, arg);
            return boxed;
        }
        // A number for a number parameter (the wrapper of a primitive one included) is accepted
        // and converted by the parameter's CachedClass, as the closure class's method selection
        // (ParameterTypes#isValidMethod) and invocation (CachedClass#coerceArgument) do.
        // MetaClassHelper.isAssignableFrom refuses a BigDecimal or BigInteger for a float, and
        // castToType a float infinity for a double, where the closure class takes both; an
        // infinite BigDecimal is coerceArgument's IllegalArgumentException, as it is there.
        if (arg instanceof Number && Number.class.isAssignableFrom(t)) {
            CachedClass parameter = ReflectionCache.getCachedClass(t);
            if (parameter.isAssignableFrom(arg.getClass())) {
                Object converted = parameter.coerceArgument(arg);
                if (t.isInstance(converted)) return converted;
            }
            throw new MissingMethodException("doCall", getClass(), new Object[]{arg});
        }
        // a Closure argument coerces to a SAM-interface parameter (metaclass selection accepts
        // Closure for SAM params -- e.g. action.run({->}) into { Proc it -> it.doSomething() });
        // castToType performs the standard proxy conversion
        boolean closureToSam = Closure.class.isAssignableFrom(arg.getClass())
                && t.isInterface()
                && CachedSAMClass.getSAMMethod(t) != null;
        if (!closureToSam && !MetaClassHelper.isAssignableFrom(t, arg.getClass())) {
            throw new MissingMethodException("doCall", getClass(), new Object[]{arg});
        }
        // taken: converted as the closure class's invocation converts it (a GString rendered for a
        // String, a Closure made a SAM proxy), and what the conversion throws (a lazy GString's
        // rendering) goes to the caller; a value it leaves unconverted is Method.invoke's mismatch
        Object converted = ReflectionCache.getCachedClass(t).coerceArgument(arg);
        if (!t.isInstance(converted)) throw new IllegalArgumentException("argument type mismatch");
        return converted;
    }

    private Object doCallAdapted(Object[] provided, final int arity) {
        int base = 1 + captured.length; // packed layout: [owner, captured..., args...]
        final Object[] original = provided; // MME reports the caller's argument types, pre-adaptation
        ParameterTypes info = paramInfo();
        // A real closure destructures a single List/Tuple argument across its parameters
        // ({ a, b -> } called with one Tuple2; { -> } driven with a Tuple0) when its signature
        // does not accept the list as it stands ({ a, Object... rest -> } does, and binds it to
        // a). A one-parameter closure's single argument never gets here; its list is coerceSole's.
        // A lone null no signature accepts is not a List to look into: see loneNullRefused.
        if (provided.length == 1 && provided[0] == null && !info.isValidMethod(provided)) {
            throw loneNullRefused();
        }
        if (provided.length == 1 && provided[0] instanceof List && !info.isValidMethod(provided)) {
            provided = destructure((List<?>) provided[0], original);
            Object[] all = new Object[base + arity];
            all[0] = receiver;
            System.arraycopy(captured, 0, all, 1, captured.length);
            System.arraycopy(provided, 0, all, base, arity);
            return dispatcher.dispatch(id, all);
        }
        // With the real parameter types available, adapt arguments exactly as metaclass dispatch on
        // a generated closure class would -- collecting excess args into a trailing array parameter
        // ({ Object[] args -> } called with several values), and coercing each argument to its
        // declared parameter type (Closure -> SAM interface, GString -> String, number conversions)
        // as metaclass dispatch does.
        // The closure class selects by the caller's arguments before it adapts them, so a call its
        // signature does not take is refused here, before correctArguments, which would drop the
        // arguments of a zero-parameter closure ({ -> } invoked by each()) and convert a tail element
        // no trailing array takes ({ String... a -> } called with 'a', 1) while it collects them.
        if (!info.isValidMethod(original)) {
            throw new MissingMethodException("doCall", getClass(), original);
        }
        // taken, so what collecting a trailing array's elements throws (a lazy GString's rendering
        // for a String component) goes to the caller, as from the closure class's invocation
        provided = info.correctArguments(provided);
        // A generated closure class accepts exactly two arity adaptations beyond the vararg
        // collection above: zero arguments to a one-parameter closure ({ it -> }() and
        // { x -> }() both bind null, which correctArguments supplies), and the single-List
        // destructuring that returned above. Any other mismatch is a MissingMethodException from
        // metaclass method selection -- callers like MockFor depend on the failure ({ -> }
        // invoked with arguments must not run).
        if (provided.length != arity) {
            throw new MissingMethodException("doCall", getClass(), original);
        }
        Object[] all = new Object[base + arity];
        all[0] = receiver;
        System.arraycopy(captured, 0, all, 1, captured.length);
        System.arraycopy(converted(provided, original), 0, all, base, arity);
        return dispatcher.dispatch(id, all);
    }
}
