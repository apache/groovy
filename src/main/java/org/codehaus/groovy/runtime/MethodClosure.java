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
import groovy.lang.MetaMethod;
import groovy.transform.Internal;
import org.codehaus.groovy.reflection.ReflectionCache;
import org.codehaus.groovy.runtime.wrappers.Wrapper;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectStreamException;
import java.io.Serial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Represents a method on an object using a closure, which can be invoked at any
 * time.
 */
public class MethodClosure extends Closure {

    /**
     * Enables flexible object serialization behavior for MethodClosure instances.
     */
    public static boolean ALLOW_RESOLVE; // choose readObject/readResolve return/throw

    /**
     * Property name indicating whether an instance method exists for this method closure.
     */
    public static final String ANY_INSTANCE_METHOD_EXISTS = "anyInstanceMethodExists";

    /**
     * Method name constant for constructor invocations.
     */
    public static final String NEW = "new";

    //

    @Serial private static final long serialVersionUID = -2491254866810955844L;

    /**
     * Indicates if this may be related to an instance method.
     */
    private boolean anyInstanceMethodExists;

    private final String method;

    /**
     * The class whose code made this closure with {@code x.&name} or {@code x::name}, if known.
     * It is not serialized: a deserialized closure has no known caller.
     */
    private transient Class<?> callerClass;

    //--------------------------------------------------------------------------

    /**
     * Constructs a MethodClosure wrapping a method of the given owner object.
     *
     * @param owner the object on which the method is invoked, or a Class for static methods
     * @param method the name of the method to wrap, or "new" for constructor invocations
     */
    public MethodClosure(final Object owner, final String method) {
        super(owner);
        this.method = method;
        this.maximumNumberOfParameters = 0;
        this.parameterTypes = MetaClassHelper.EMPTY_TYPE_ARRAY;

        for (Class<?>[] signature : loadSignatures(true)) {
            setParameterTypesAndNumber(signature);
        }
    }

    /**
     * Parameter types of each method or constructor this closure dispatches to.
     * An instance-method reference whose owner is a {@link Class} includes that
     * class as the first parameter, which is the shape {@link #getParameterTypes()}
     * is taken from. Each array is a copy.
     */
    @Internal
    public List<Class<?>[]> getMethodSignatures() {
        if (getOwner() == null) { // dehydrated
            return List.of();
        }
        List<Class<?>[]> signatures = loadSignatures(false);
        List<Class<?>[]> copies = new ArrayList<>(signatures.size());
        for (Class<?>[] signature : signatures) {
            copies.add(signature.clone());
        }
        return copies;
    }

    @SuppressWarnings("unchecked")
    private List<Class<?>[]> loadSignatures(final boolean trackInstanceMethods) {
        List<Class<?>[]> signatures = new ArrayList<>();
        Class<?> ownerClass = getOwnerClass();
        if (method.equals(NEW)) {
            if (ownerClass.isArray()) {
                Class<?>[] sizeTypes = new Class<?>[ArrayTypeUtils.dimension(ownerClass)];
                Arrays.fill(sizeTypes, int.class);
                signatures.add(sizeTypes);
            } else {
                for (var c : ReflectionCache.getCachedClass(ownerClass).getConstructors()) {
                    signatures.add(c.getNativeParameterTypes());
                }
            }
        } else {
            Object owner = getOwner();
            for (var m : InvokerHelper.getMetaClass(ownerClass).respondsTo(owner, method)) {
                signatures.add(makeParameterTypes(owner, m));
                if (trackInstanceMethods && !m.isStatic()) {
                    this.anyInstanceMethodExists = true;
                }
            }
        }
        return signatures;
    }

    private void setParameterTypesAndNumber(final Class<?>[] parameterTypes) {
        if (parameterTypes.length > this.maximumNumberOfParameters) {
            this.maximumNumberOfParameters = parameterTypes.length;
            this.parameterTypes = parameterTypes;
        }
    }

    /*
     * Creates an array of parameter types. If the owner is a class instance (ex:
     * String) and the method is instance method, we expand the original array of
     * parameter type by inserting the owner at the first position of the array.
     */
    private static Class[] makeParameterTypes(final Object owner, final MetaMethod m) {
        Class[] newParameterTypes;

        if (owner instanceof Class && !m.isStatic()) {
            Class[] nativeParameterTypes = m.getNativeParameterTypes();
            newParameterTypes = new Class[nativeParameterTypes.length + 1];

            System.arraycopy(nativeParameterTypes, 0, newParameterTypes, 1, nativeParameterTypes.length);
            newParameterTypes[0] = (Class) owner;
        } else {
            newParameterTypes = m.getNativeParameterTypes();
        }

        return newParameterTypes;
    }

    //--------------------------------------------------------------------------

    /**
     * The method name this closure invokes, or {@code "new"} when it invokes a constructor.
     *
     * @return the name passed to the constructor
     */
    public String getMethod() {
        return method;
    }

    @Override
    public Object getOwner() {
        var owner = super.getOwner();
        if (owner instanceof Wrapper) {
            owner = ((Wrapper) owner).unwrap(); // GROOVY-5051
        }
        return owner;
    }

    /**
     * Returns the class of the owner object, unwrapping it if it's a Wrapper.
     * If the owner is a Class, returns that Class; otherwise, returns the class of the owner.
     *
     * @return the class of the owner object
     * @since 5.0.0
     */
    public Class<?> getOwnerClass() {
        var owner = super.getOwner();
        if (owner instanceof Wrapper) {
            return ((Wrapper) owner).getType(); // GROOVY-5051
        }
        var theClass = owner.getClass();
        return (theClass == Class.class ? (Class<?>) owner : theClass);
    }

    /**
     * Returns the class whose code made this closure, or {@code null} if it is not known.
     * A call through the closure may use what that class may use: a private method of a
     * superclass of the owner that the class reaches as a nest-mate.
     *
     * @since 7.0.0
     */
    @Internal
    public Class<?> getCallerClass() {
        return callerClass;
    }

    /**
     * Sets the class whose code made this closure.
     *
     * @since 7.0.0
     */
    @Internal
    public void setCallerClass(final Class<?> callerClass) {
        this.callerClass = callerClass;
    }

    @Override
    public Object getProperty(final String property) {
        return switch (property) {
            case "method" -> getMethod();
            case ANY_INSTANCE_METHOD_EXISTS -> anyInstanceMethodExists;
            default -> super.getProperty(property);
        };
    }

    /**
     * The numbers of arguments the methods of this closure's name accept, for the owner
     * class they were found on. Worked out when first needed and again when the owner
     * changes class (as {@link #rehydrate} may do), and not serialized, so the serial form
     * is unchanged and a deserialized method closure works them out afresh.
     */
    @SuppressWarnings("java:S3077") // ArgumentCounts is an immutable snapshot; volatile publishes replacement without per-instance AtomicReference allocation
    private transient volatile ArgumentCounts argumentCounts;

    private record ArgumentCounts(Class<?> ownerClass, BitSet counts, int varargsFrom) {
        boolean accepts(final int n) {
            return n >= varargsFrom || counts.get(n);
        }
    }

    /**
     * Tells whether a method of this closure's name can be called with {@code n} arguments,
     * counting the receiver of a {@code Type::instanceMethod} reference. Answers
     * {@code true} when that is not known, for instance once the closure is dehydrated.
     */
    boolean acceptsArgumentCount(final int n) {
        Object owner = getOwner();
        if (owner == null) return true;
        Class<?> ownerClass = getOwnerClass();
        ArgumentCounts known = argumentCounts;
        if (known == null || known.ownerClass() != ownerClass) {
            argumentCounts = known = findArgumentCounts(owner, ownerClass);
        }
        return known.accepts(n);
    }

    private ArgumentCounts findArgumentCounts(final Object owner, final Class<?> ownerClass) {
        BitSet counts = new BitSet();
        int varargsFrom = Integer.MAX_VALUE;
        if (method.equals(NEW)) {
            if (ownerClass.isArray()) {
                counts.set(ArrayTypeUtils.dimension(ownerClass));
            } else {
                for (var c : ReflectionCache.getCachedClass(ownerClass).getConstructors()) {
                    int count = c.getNativeParameterTypes().length;
                    counts.set(count);
                    if (c.isVargsMethod()) varargsFrom = Math.min(varargsFrom, count - 1);
                }
            }
        } else {
            for (var m : InvokerHelper.getMetaClass(ownerClass).respondsTo(owner, method)) {
                int count = makeParameterTypes(owner, m).length;
                counts.set(count);
                if (m.isVargsMethod()) varargsFrom = Math.min(varargsFrom, count - 1);
            }
        }
        if (counts.isEmpty()) varargsFrom = 0; // no method known: accept any count
        return new ArgumentCounts(ownerClass, counts, varargsFrom);
    }

    // TODO: This method seems to be never called..., because MetaClassImpl.invokeMethod will intercept calls and return the result.
    /**
     * Invokes {@link #getMethod()} on {@link #getOwner()} with {@code arguments}.
     *
     * @param arguments the argument object passed to
     *        {@link InvokerHelper#invokeMethod(Object, String, Object)}
     * @return the object produced by invoking that method
     */
    protected Object doCall(final Object arguments) {
        return InvokerHelper.invokeMethod(getOwner(), getMethod(), arguments);
    }

    @Serial
    private void readObject(final ObjectInputStream stream) throws IOException, ClassNotFoundException {
        if (ALLOW_RESOLVE) {
            stream.defaultReadObject();
        }
        throw new UnsupportedOperationException();
    }

    @Serial
    private Object readResolve() throws ObjectStreamException {
        if (ALLOW_RESOLVE) {
            Closure.checkForReferenceCycle(this);
            return this;
        }
        throw new UnsupportedOperationException();
    }
}
