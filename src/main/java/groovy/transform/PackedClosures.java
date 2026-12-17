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
package groovy.transform;

import org.apache.groovy.lang.annotation.Incubating;
import org.codehaus.groovy.runtime.PackedClosure;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Opt-in for compact closure compilation: within the annotated class, method or constructor (whose
 * scope includes the instance initializer blocks and field initializers run by it), an eligible closure
 * literal's body is hoisted into a synthetic method on the enclosing class and the literal is replaced
 * by a shared {@link PackedClosure} adapter, instead of generating one
 * inner class per closure. The value stays a real {@code groovy.lang.Closure}, so {@code curry},
 * {@code memoize}, {@code trampoline} and iteration keep working; captured values are threaded by
 * value (read-only) or via a shared {@code groovy.lang.Reference} (when written), so a packed closure
 * behaves identically to the class-based form.
 * <p>
 * Packing is best-effort: a closure that cannot be packed is compiled exactly as today (a generated
 * closure class), so the annotation is always safe to add. A closure is kept as a class when it:
 * <ul>
 *   <li>reads a property of the closure itself — {@code owner}, {@code delegate}, {@code thisObject},
 *       {@code resolveStrategy}, {@code directive}, {@code metaClass}, {@code maximumNumberOfParameters}
 *       or {@code parameterTypes} — or writes one that {@code Closure} has a setter for
 *       ({@code delegate}, {@code resolveStrategy}, {@code directive}, {@code metaClass}), or uses
 *       {@code super}: it needs a real {@code Closure}. A parameter or local variable of that name does
 *       not count, a field of the enclosing class does. A plain assignment to one of the other
 *       properties cannot set the closure's own value, so it is a write of that name like any other,
 *       under the rules below;</li>
 *   <li>has default parameter values, or contains an anonymous inner class;</li>
 *   <li>is nested inside another closure, or visibly escapes its method (returned, stored to a
 *       field/property/index or a script binding variable, initialising a field, appended, or placed
 *       in a collection literal);</li>
 *   <li>is visibly serialization-bound (cast or coerced to a {@code Serializable} type, passed
 *       directly to a {@code writeObject} call, or held in a local that is) — it keeps its class
 *       so serialization works;</li>
 *   <li>is written where the adapter cannot stand in for a generated class: as an argument to a
 *       {@code this(...)}/{@code super(...)} constructor call, inside a trait, or cast to an
 *       intersection type;</li>
 *   <li>under dynamic compilation, resolves any free name — an implicit-this call, a bare
 *       field/property-bound or dynamic variable, or an explicit {@code this}-property — that the
 *       delegate chain or the MOP could intercept;</li>
 *   <li>under {@code @CompileStatic}, resolves a name against a delegate (e.g. via {@code @DelegatesTo}
 *       or {@code with}), is left to runtime resolution by a type-checking extension (mixed-mode
 *       dynamic islands), names a field or property of the owner by its bare name where a closure
 *       class resolves it at run time, so that a delegate set later could take it (reading a field
 *       that has no getter, or assigning a field or property, other than a private field),
 *       touches {@code this}-properties of a {@code Map}-implementing owner, or
 *       makes an implicit call of a method of {@code Object} such as {@code toString()} or of an
 *       instance extension method of {@code Object} other than the print methods, whose receiver
 *       depends on what {@code rehydrate} leaves — packing is otherwise proven sound from the type
 *       checker's resolution.</li>
 * </ul>
 * Under dynamic compilation the annotation is a trust assertion the compiler cannot verify; the
 * {@code PackedClosure} adapter then fails fast if a delegate, or a delegate-consulting
 * {@code resolveStrategy}, is later set on a packed closure whose body has a free name, or if such
 * a closure is rehydrated with a delegate, owner or this object other than its original owner.
 * Automatic packing of provably-safe closures — without this annotation — is
 * available behind the {@code groovy.target.closure.pack} flag: {@code @CompileStatic} closures the
 * type checker resolved without a delegate, and dynamically compiled closures whose body has no
 * free name. Use {@link #mode()} to have declines
 * reported (or to opt a scope out); on the un-annotated flag path,
 * {@code groovy.target.closure.pack.report=true} reports every decline with its reason as a
 * compiler warning — the operational way to see where the packability boundary falls in a codebase
 * (with {@code groovy.compiler.warnings=stderr} where the build tool doesn't show compiler warnings).
 * <p>
 * Because every packed closure is an instance of a small fixed-arity adapter family
 * ({@code PackedClosure$Fixed0..4}, {@code $FixedIt}, {@code $FixedN}) rather than its own class,
 * three differences from the class-based form remain that cannot, in general, be detected at
 * compile time (the visibly serialization-bound cases above are the detectable exception):
 * <ul>
 *   <li><em>Serialization:</em> a packed closure is not serializable — attempting it fails fast
 *       at runtime with a message naming the closure and this opt-out (note {@code dehydrate()}
 *       cannot make it serializable — the dispatch state remains — although a dehydrated packed
 *       closure stays callable), so scopes that serialize their closures should not be packed;</li>
 *   <li><em>Class identity:</em> {@code closure.getClass()} distinguishes arity (enough for
 *       class-level introspection such as SAM-overload selection) but not individual literals, so
 *       code keyed on per-closure generated class names or types will not find them;</li>
 *   <li><em>Class-level metaclass changes:</em> modifying a family member's metaclass affects
 *       every packed closure of that arity, where a per-closure-class change was scoped to one
 *       literal. Per-instance {@code setMetaClass} is fully honoured — a packed closure whose
 *       metaclass has been replaced or wrapped routes all dispatch through it, exactly as a
 *       generated closure class does.</li>
 * </ul>
 *
 * @see PackMode
 */
@Incubating
@Retention(RetentionPolicy.SOURCE)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR})
public @interface PackedClosures {
    /**
     * The packing behaviour of this scope: {@link PackMode#LENIENT} (pack, silent on declines, the
     * default), {@link PackMode#WARN} (pack, a compiler warning per decline with the reason),
     * {@link PackMode#STRICT} (pack, a compiler error on any decline), or {@link PackMode#DISABLED}
     * (do not pack). The most-specific declaration wins, so a {@code DISABLED} method opts out of a
     * packed class (and {@code DISABLED} also overrides the automatic {@code groovy.target.closure.pack}
     * flag); the WARN/STRICT diagnostics apply only to the annotated scope, never to the flag.
     */
    PackMode mode() default PackMode.LENIENT;

    /**
     * The packing behaviour of a {@link PackedClosures} scope. {@link #LENIENT}, {@link #WARN} and
     * {@link #STRICT} all pack, differing only in how they report a closure that could <em>not</em> be
     * packed (declines are otherwise silent). {@link #DISABLED} is the opposite: it opts the scope out
     * of packing entirely, so the most-specific declaration wins — a {@code DISABLED} method inside a
     * packed class, or vice versa, and it overrides the automatic {@code groovy.target.closure.pack}
     * flag as well.
     */
    @Incubating
    enum PackMode {

        /** Do not pack any closure in this scope; overrides an enclosing opt-in and the automatic flag. */
        DISABLED,

        /** Silently fall back to a generated closure class for any closure that cannot be packed (default). */
        LENIENT,

        /** Emit a compiler warning, naming the closure and why it declined, for each that cannot be packed. */
        WARN,

        /** Emit a compiler error for any closure in the scope that cannot be packed. */
        STRICT
    }
}
