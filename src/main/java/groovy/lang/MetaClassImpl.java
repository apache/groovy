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
package groovy.lang;

import groovy.transform.Internal;
import org.apache.groovy.internal.util.UncheckedThrow;
import org.apache.groovy.runtime.indy.IndyInvalidation;
import org.apache.groovy.util.BeanUtils;
import org.apache.groovy.util.SystemUtil;
import org.codehaus.groovy.GroovyBugError;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.classgen.asm.BytecodeHelper;
import org.codehaus.groovy.control.CompilationUnit;
import org.codehaus.groovy.control.Phases;
import org.codehaus.groovy.reflection.CachedClass;
import org.codehaus.groovy.reflection.CachedConstructor;
import org.codehaus.groovy.reflection.CachedField;
import org.codehaus.groovy.reflection.CachedMethod;
import org.codehaus.groovy.reflection.ClassInfo;
import org.codehaus.groovy.reflection.GeneratedMetaMethod;
import org.codehaus.groovy.reflection.ParameterTypes;
import org.codehaus.groovy.reflection.ReflectionCache;
import org.codehaus.groovy.reflection.android.AndroidSupport;
import org.codehaus.groovy.runtime.ArrayTypeUtils;
import org.codehaus.groovy.runtime.ConvertedClosure;
import org.codehaus.groovy.runtime.CurriedClosure;
import org.codehaus.groovy.runtime.DefaultGroovyMethods;
import org.codehaus.groovy.runtime.FormatHelper;
import org.codehaus.groovy.runtime.GeneratedClosure;
import org.codehaus.groovy.runtime.GroovyCategorySupport;
import org.codehaus.groovy.runtime.GroovyCategorySupport.CategoryMethod;
import org.codehaus.groovy.runtime.InvokerHelper;
import org.codehaus.groovy.runtime.InvokerInvocationException;
import org.codehaus.groovy.runtime.MetaClassHelper;
import org.codehaus.groovy.runtime.MethodClosure;
import org.codehaus.groovy.runtime.PackedClosure;
import org.codehaus.groovy.runtime.metaclass.ClosureMetaMethod;
import org.codehaus.groovy.runtime.metaclass.MetaClassRegistryImpl;
import org.codehaus.groovy.runtime.metaclass.MetaMethodIndex;
import org.codehaus.groovy.runtime.metaclass.MethodMetaProperty.GetBeanMethodMetaProperty;
import org.codehaus.groovy.runtime.metaclass.MethodMetaProperty.GetMethodMetaProperty;
import org.codehaus.groovy.runtime.metaclass.MethodSelectionException;
import org.codehaus.groovy.runtime.metaclass.MissingMethodExceptionNoStack;
import org.codehaus.groovy.runtime.metaclass.MissingMethodExecutionFailed;
import org.codehaus.groovy.runtime.metaclass.MissingPropertyExceptionNoStack;
import org.codehaus.groovy.runtime.metaclass.MixinInstanceMetaMethod;
import org.codehaus.groovy.runtime.metaclass.MultipleSetterProperty;
import org.codehaus.groovy.runtime.metaclass.NewInstanceMetaMethod;
import org.codehaus.groovy.runtime.metaclass.NewMetaMethod;
import org.codehaus.groovy.runtime.metaclass.NewStaticMetaMethod;
import org.codehaus.groovy.runtime.metaclass.TransformMetaMethod;
import org.codehaus.groovy.runtime.typehandling.DefaultTypeTransformation;
import org.codehaus.groovy.runtime.typehandling.NumberMathModificationInfo;
import org.codehaus.groovy.runtime.wrappers.Wrapper;
import org.codehaus.groovy.util.FastArray;
import org.codehaus.groovy.vmplugin.VMPlugin;
import org.codehaus.groovy.vmplugin.VMPluginFactory;
import org.objectweb.asm.Opcodes;

import javax.annotation.Nullable;
import java.beans.BeanInfo;
import java.beans.EventSetDescriptor;
import java.beans.Introspector;
import java.beans.MethodDescriptor;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import static groovy.lang.Tuple.tuple;
import static org.apache.groovy.ast.tools.ClassNodeUtils.isValidAccessorName;
import static org.apache.groovy.util.Arrays.concat;
import static org.codehaus.groovy.ast.tools.GeneralUtils.inSamePackage;
import static org.codehaus.groovy.reflection.ReflectionUtils.checkAccessible;

/**
 * Allows methods to be dynamically added to existing classes at runtime
 *
 * @see groovy.lang.MetaClass
 */
public class MetaClassImpl implements MetaClass, MutableMetaClass {

    /**
     * Shared empty argument array used by MOP dispatch helpers.
     */
    public static final Object[] EMPTY_ARGUMENTS = MetaClassHelper.EMPTY_ARRAY;

    /**
     * Synthetic method name used for static {@code methodMissing} dispatch.
     */
    protected static final String STATIC_METHOD_MISSING = "$static_methodMissing";
    /**
     * Synthetic method name used for static {@code propertyMissing} dispatch.
     */
    protected static final String STATIC_PROPERTY_MISSING = "$static_propertyMissing";
    /**
     * Conventional Groovy instance {@code methodMissing} hook name.
     */
    protected static final String METHOD_MISSING = "methodMissing";
    /**
     * Conventional Groovy instance {@code propertyMissing} hook name.
     */
    protected static final String PROPERTY_MISSING = "propertyMissing";
    /**
     * Conventional Groovy instance {@code invokeMethod} hook name.
     */
    protected static final String INVOKE_METHOD_METHOD = "invokeMethod";

    private static final String CALL_METHOD = "call";
    private static final String DO_CALL_METHOD = "doCall";
    private static final String CONSTRUCTOR_NAME = "<init>";
    private static final String GET_PROPERTY_METHOD = "getProperty";
    private static final String SET_PROPERTY_METHOD = "setProperty";

    private static final Class<?>[] GETTER_MISSING_ARGS = {String.class};
    private static final Class<?>[] SETTER_MISSING_ARGS = {String.class,Object.class};
    private static final Class<?>[] METHOD_MISSING_ARGS = {String.class,Object.class};
    private static final MetaMethod AMBIGUOUS_LISTENER_METHOD = new DummyMetaMethod();
    private static final Comparator<CachedClass> CACHED_CLASS_NAME_COMPARATOR = Comparator.comparing(CachedClass::getName);
    private static final boolean PERMISSIVE_PROPERTY_ACCESS = SystemUtil.getBooleanSafe("groovy.permissive.property.access");
    private static final VMPlugin VM_PLUGIN = VMPluginFactory.getPlugin();

    /**
     * Java class represented by this meta class.
     */
    protected final Class theClass;
    /**
     * Cached reflection view for {@link #theClass}.
     */
    protected final CachedClass theCachedClass;
    /**
     * Indicates whether {@link #theClass} implements {@link GroovyObject}.
     */
    protected final boolean isGroovyObject;
    /**
     * Indicates whether {@link #theClass} is assignable from {@link Map}.
     */
    protected final boolean isMap;
    /**
     * Method index used for Groovy method selection and caching.
     */
    protected final MetaMethodIndex metaMethodIndex;

    private static Map<String, MetaProperty> subMap(Map<CachedClass, Map<String, MetaProperty>> map, CachedClass key) {
        return map.computeIfAbsent(key, k -> new LinkedHashMap<>());
    }
    private final Map<CachedClass, Map<String, MetaProperty>> classPropertyIndexForSuper = new ConcurrentHashMap<>();
    private final Map<CachedClass, Map<String, MetaProperty>> classPropertyIndex = new ConcurrentHashMap<>();
    private final Map<String, MetaProperty> staticPropertyIndex = new LinkedHashMap<>();

    private final Map<String, MetaMethod> listeners = new LinkedHashMap<>();
    private final List<MetaMethod> allMethods = new ArrayList<>();
    private final Set<MetaMethod> newGroovyMethodsSet = new LinkedHashSet<>();
    private final MetaMethod[] myNewMetaMethods;
    private final MetaMethod[] additionalMetaMethods;

    /**
     * Effective {@code getProperty} handler discovered for this meta class.
     */
    protected MetaMethod getPropertyMethod;
    /**
     * Effective {@code invokeMethod} handler discovered for this meta class.
     */
    protected MetaMethod invokeMethodMethod;
    /**
     * Effective {@code setProperty} handler discovered for this meta class.
     */
    protected MetaMethod setPropertyMethod;
    /**
     * Registry that owns this meta class.
     */
    protected MetaClassRegistry registry;
    private ClassNode classNode;
    private FastArray constructors;
    private volatile boolean initialized;
    private MetaMethod genericGetMethod;
    private MetaMethod genericSetMethod;
    private MetaMethod propertyMissingGet;
    private MetaMethod propertyMissingSet;
    private MetaMethod methodMissing;
    private Map<String, MetaMethodIndex.Cache> mainClassMethodHeader;
    private boolean permissivePropertyAccess = PERMISSIVE_PROPERTY_ACCESS;

    /**
     * Constructor
     *
     * @param theClass The class this is the metaclass for
     * @param add      The methods for this class
     */
    public MetaClassImpl(final Class theClass, final MetaMethod[] add) {
        this.theClass = theClass;
        theCachedClass = ReflectionCache.getCachedClass(theClass);
        this.isGroovyObject = GroovyObject.class.isAssignableFrom(theClass);
        this.isMap = Map.class.isAssignableFrom(theClass);
        this.registry = GroovySystem.getMetaClassRegistry();
        metaMethodIndex = new MetaMethodIndex(theCachedClass);
        final MetaMethod[] metaMethods = theCachedClass.getNewMetaMethods();
        if (add != null && add.length != 0) {
            myNewMetaMethods = concat(metaMethods, add);
            additionalMetaMethods = metaMethods;
        } else {
            myNewMetaMethods = metaMethods;
            additionalMetaMethods = MetaMethod.EMPTY_ARRAY;
        }
    }

    /**
     * Constructor that sets the methods to null
     *
     * @param theClass The class this is the metaclass for
     */
    public MetaClassImpl(final Class theClass) {
        this(theClass, null);
    }

    /**
     * Constructor with registry
     *
     * @param registry The metaclass registry for this MetaClass
     * @param theClass The class
     * @param add      The methods
     */
    public MetaClassImpl(final MetaClassRegistry registry, final Class theClass, final MetaMethod[] add) {
        this(theClass, add);
        this.registry = registry;
        this.constructors = new FastArray(theCachedClass.getConstructors());
    }

    /**
     * Constructor with registry setting methods to null
     *
     * @param registry The metaclass registry for this MetaClass
     * @param theClass The class
     */
    public MetaClassImpl(MetaClassRegistry registry, final Class theClass) {
        this(registry, theClass, null);
    }

    /**
     * Returns the cached class for this metaclass
     *
     * @return The cached class.
     */
    public final CachedClass getTheCachedClass() {
        return theCachedClass;
    }

    /**
     * Returns the registry for this metaclass
     *
     * @return The registry
     */
    public MetaClassRegistry getRegistry() {
        return registry;
    }

    /**
     * @see MetaObjectProtocol#respondsTo(Object, String, Object[])
     */
    @Override
    public List<MetaMethod> respondsTo(final Object obj, final String name, final Object[] argTypes) {
        MetaMethod m = getMetaMethod(name, MetaClassHelper.castArgumentsToClassArray(argTypes));
        return (m != null ? Collections.singletonList(m) : Collections.emptyList());
    }

    /**
     * @see MetaObjectProtocol#respondsTo(Object, String)
     */
    @Override
    public List<MetaMethod> respondsTo(final Object obj, final String name) {
        Object o = getMethods(getTheClass(), name, false);
        if (o instanceof FastArray array) {
            return (List<MetaMethod>) array.toList();
        }
        return Collections.singletonList((MetaMethod) o);
    }

    /**
     * @see MetaObjectProtocol#hasProperty(Object, String)
     */
    @Override
    public MetaProperty hasProperty(final Object obj, final String name) {
        return getMetaProperty(name);
    }

    /**
     * @see MetaObjectProtocol#getMetaProperty(String)
     */
    @Override
    public MetaProperty getMetaProperty(final String name) {
        MetaProperty metaProperty;

        var propertyMap = classPropertyIndex.get(theCachedClass);
        if (propertyMap != null) {
            metaProperty = propertyMap.get(name);
            if (metaProperty != null) {
                return metaProperty;
            }
        }

        metaProperty = staticPropertyIndex.get(name);
        if (metaProperty != null) {
            return metaProperty;
        }

        propertyMap = classPropertyIndexForSuper.get(theCachedClass);
        if (propertyMap != null) {
            metaProperty = propertyMap.get(name);
            if (metaProperty != null) {
                return metaProperty;
            }
        }

        var metaBeanProperty = findPropertyInClassHierarchy(name, theCachedClass);
        if (metaBeanProperty != null) {
            metaProperty = metaBeanProperty;
            onSuperPropertyFoundInHierarchy(metaBeanProperty);
        }

        return metaProperty;
    }

    /**
     * @see MetaObjectProtocol#getStaticMetaMethod(String, Object[])
     */
    @Override
    public MetaMethod getStaticMetaMethod(final String name, final Object[] argTypes) {
        return pickStaticMethod(name, MetaClassHelper.castArgumentsToClassArray(argTypes));
    }

    /**
     * @see MetaObjectProtocol#getMetaMethod(String, Object[])
     */
    @Override
    public MetaMethod getMetaMethod(final String name, final Object[] argTypes) {
        return pickMethod(name, MetaClassHelper.castArgumentsToClassArray(argTypes));
    }

    /**
     * Returns the class this metaclass represents.
     */
    @Override
    public Class getTheClass() {
        return this.theClass;
    }

    /**
     * Indicates if the represented class is an instance of the {@link GroovyObject} class.
     */
    public boolean isGroovyObject() {
        return isGroovyObject;
    }

    /**
     * Indicates if the represented class comes from a Groovy closure or lambda expression.
     */
    private boolean isGroovyFunctor() {
        return GeneratedClosure.class.isAssignableFrom(theClass);
    }

    private void fillMethodIndex() {
        mainClassMethodHeader = metaMethodIndex.getHeader(theClass);

        Set<CachedClass> interfaces    = theCachedClass.getInterfaces();
        List<CachedClass> superClasses = getSuperClasses(); // in reverse order
        CachedClass firstGroovySuper   = calcFirstGroovySuperClass(superClasses);

        for (CachedClass c : interfaces) {
            for (CachedMethod m : c.getMethods()) {
                if (c == theCachedClass || (m.isPublic() && !m.isStatic())) { // GROOVY-8164
                    addMetaMethodToIndex(m, mainClassMethodHeader);
                }
                if (c != theCachedClass && isValidAccessorName(m.getName())) { // GROOVY-11803
                    boolean inheritable = m.isPublic() && !m.isStatic();
                    for (CachedClass i : interfaces) {
                        if (i == c || (inheritable && i != theCachedClass && c.isAssignableFrom(i.getTheClass()))) { // GROOVY-12888
                            metaMethodIndex.addMetaMethod(m, metaMethodIndex.indexMap.computeIfAbsent(i.getTheClass(), k -> new HashMap<>()));
                        }
                    }
                }
            }
        }

        populateMethods(superClasses, firstGroovySuper);

        inheritInterfaceNewMetaMethods(interfaces);

        if (isGroovyObject()) {
            metaMethodIndex.copyMethodsToSuper(); // methods --> methodsForSuper
            connectMultimethods(superClasses, firstGroovySuper);
            removeMultimethodsOverloadedWithPrivateMethods();
            replaceWithMOPCalls(theCachedClass.mopMethods);
        }
    }

    private void populateMethods(final List<CachedClass> superClasses, final CachedClass firstGroovySuper) {
        var header = metaMethodIndex.getHeader(firstGroovySuper.getTheClass());
        CachedClass c;
        Iterator<CachedClass> iter = superClasses.iterator();
        while (iter.hasNext()) {
            c = iter.next();

            for (var metaMethod : c.getMethods()) {
                addToAllMethodsIfPublic(metaMethod);
                if (c == firstGroovySuper || (metaMethod.isPublic() || metaMethod.isProtected() ||
                        (!metaMethod.isPrivate() && inSamePackage(metaMethod.getDeclaringClass().getTheClass(), theClass)))) { // GROOVY-11357
                    addMetaMethodToIndex(metaMethod, header);
                }
            }

            for (var metaMethod : getNewMetaMethods(c)) {
                if (newGroovyMethodsSet.add(metaMethod)) {
                    addMetaMethodToIndex(metaMethod, header);
                }
            }

            if (c == firstGroovySuper)
                break;
        }

        var last = header;
        while (iter.hasNext()) {
            c = iter.next();
            header = metaMethodIndex.getHeader(c.getTheClass());

            if (last != null) {
                metaMethodIndex.copyNonPrivateMethods(last, header);
            }
            last = header;

            for (var metaMethod : c.getMethods()) {
                addToAllMethodsIfPublic(metaMethod);
                addMetaMethodToIndex(metaMethod, header);
            }

            for (var metaMethod : getNewMetaMethods(c)) {
                if (metaMethod.getName().equals(CONSTRUCTOR_NAME)
                        && !metaMethod.getDeclaringClass().equals(theCachedClass)) continue;
                if (newGroovyMethodsSet.add(metaMethod)) {
                    addMetaMethodToIndex(metaMethod, header);
                }
            }
        }
    }

    private MetaMethod[] getNewMetaMethods(final CachedClass c) {
        if (c != theCachedClass) {
            return c.getNewMetaMethods();
        }
        return myNewMetaMethods;
    }

    /**
     * Returns the cached super-class chain used while building method and property indexes.
     *
     * @return the cached super classes in lookup order
     */
    protected LinkedList<CachedClass> getSuperClasses() {
        LinkedList<CachedClass> superClasses = new LinkedList<>();

        if (theClass.isInterface()) {
            superClasses.add(ReflectionCache.OBJECT_CLASS);
        } else {
            for (CachedClass c = theCachedClass; c != null; c = c.getCachedSuperClass()) {
                superClasses.addFirst(c);
            }
            if (theCachedClass.isArray && theClass != Object[].class && !theClass.getComponentType().isPrimitive()) {
                superClasses.addFirst(ReflectionCache.OBJECT_ARRAY_CLASS);
            }
        }
        return superClasses;
    }

    private void removeMultimethodsOverloadedWithPrivateMethods() {
        var mia = new MethodIndexAction() {
            /**
             * Determines whether a class should be skipped while iterating method indexes.
             *
             * @param clazz the class being considered
             * @return {@code true} to skip the class
             */
            @Override
            public boolean skipClass(final Class<?> clazz) {
                return clazz == theClass;
            }

            /** {@inheritDoc} */
            @Override
            public void methodNameAction(final Class<?> clazz, final MetaMethodIndex.Cache entry) {
                if (hasPrivateInMethods(clazz, entry)) { // GROOVY-5193, etc.
                    // We have private methods for that name, so remove the
                    // multimethods. That is the same as in our index for
                    // super, so just copy the list from there. It is not
                    // possible to use a pointer here because the methods
                    // in the index for super are replaced later by MOP
                    // methods like super$5$foo
                    Object o = entry.methodsForSuper;
                    if (o instanceof FastArray) {
                        entry.methods = ((FastArray) o).copy();
                    } else {
                        entry.methods = o;
                    }
                }
            }

            private boolean hasPrivateInMethods(final Class<?> clazz, final MetaMethodIndex.Cache entry) {
                if (entry.methods instanceof FastArray methods) {
                    int size = methods.size();
                    var data = methods.getArray();
                    for (int i = 0; i != size; ++i) {
                        MetaMethod method = (MetaMethod) data[i];
                        if (method.isPrivate() && method.getDeclaringClass().getTheClass() == clazz) {
                            return true;
                        }
                    }
                } else if (entry.methods instanceof MetaMethod method) {
                    if (method.isPrivate() && method.getDeclaringClass().getTheClass() == clazz) {
                        return true;
                    }
                }
                return false;
            }
        };
        mia.iterate();
    }

    private void replaceWithMOPCalls(final CachedMethod[] mopMethods) {
        /**
         * Iterates method index entries while replacing methods with MOP bridge calls.
         */
        class MOPIter extends MethodIndexAction {
            /**
             * Selects whether instance or super-method slots are rewritten.
             */
            boolean useThis;

            /**
             * Extension methods of the superclass by name, per class of the hierarchy.
             */
            Map<Class<?>, Map<String, List<MetaMethod>>> superExtensionMethods;

            /** {@inheritDoc} */
            @Override
            public void methodNameAction(final Class<?> c, final MetaMethodIndex.Cache e) {
                Object arrayOrMethod = (useThis ? e.methods : e.methodsForSuper);
                if (arrayOrMethod instanceof FastArray methods) {
                    Object[] data = methods.getArray();
                    for (int i = 0; i < methods.size(); i += 1) {
                        MetaMethod method = (MetaMethod) data[i];
                        int matchedMethod = mopArrayIndex(method, c);
                        if (matchedMethod >= 0) {
                            methods.set(i, mopMethods[matchedMethod]);
                        } else if (!useThis && notSuperUseful(method, c)) {
                            MetaMethod replacement = superMethodOfAnotherRuntimePackage(method, c);
                            if (replacement == null) {
                                replacement = getHiddenExtensionMethod(method, c);
                            }
                            if (replacement == null) {
                                replacement = getHiddenStaticMethod(method, c);
                            }
                            if (replacement != null) {
                                methods.set(i, replacement);
                            } else {
                                methods.remove(i--); // not fit for super usage
                            }
                        }
                    }
                    if (!useThis) {
                        int n = methods.size();
                        if (n == 0) e.methodsForSuper = null;
                        else if (n == 1) e.methodsForSuper = data[0];
                    }
                } else if (arrayOrMethod != null) {
                    MetaMethod method = (MetaMethod) arrayOrMethod;
                    int matchedMethod = mopArrayIndex(method, c);
                    if (matchedMethod >= 0) {
                        if (useThis) e.methods = mopMethods[matchedMethod];
                        else e.methodsForSuper = mopMethods[matchedMethod];
                    } else if (!useThis && notSuperUseful(method, c)) {
                        e.methodsForSuper = superMethodOfAnotherRuntimePackage(method, c);
                        if (e.methodsForSuper == null) {
                            e.methodsForSuper = getHiddenExtensionMethod(method, c);
                        }
                        if (e.methodsForSuper == null) {
                            e.methodsForSuper = getHiddenStaticMethod(method, c); // null: not fit for super usage
                        }
                    }
                }
            }

            private int mopArrayIndex(final MetaMethod method, final Class<?> c) {
                if (mopMethods == null || mopMethods.length == 0) return -1;
                if (isDGM(method) || (useThis ^ method.isPrivate())) return -1;
                if (useThis) return mopArrayIndex(method, method.getMopName());
                // GROOVY-4922: Due to a numbering scheme change, find the super$number$methodName with
                // the highest value. If we don't, no method may be found, leading to a stack overflow!
                int distance = ReflectionCache.getCachedClass(c).getSuperClassDistance() - 1;
                // GROOVY-6663: a bridge method is only fit for super usage via a MOP method of
                // class c; one declared by a super class would skip a level of the hierarchy.
                // GROOVY-12247: the overridden method may be declared more than one level up,
                // so keep searching the distances instead of checking the closest one only.
                boolean bridge = isBridge(method);
                while (distance > 0) {
                    int index = mopArrayIndex(method, "super$" + distance + "$" + method.getName());
                    if (index >= 0 && (bridge ? mopMethods[index].getDeclaringClass().getTheClass() == c
                                              : !skipsLevel(mopMethods[index], method, c))) return index;
                    distance -= 1;
                }
                return -1;
            }

            /**
             * A MOP method calls the super method of the class that declares it. If class
             * {@code c} inherits {@code method}, a MOP method of its declaring class, or of a super class
             * of that, calls a method further up. This is the only match when {@code c} has no MOP method
             * for the name, like when the super call is made from a closure or an inner class.
             */
            private boolean skipsLevel(final MetaMethod mopMethod, final MetaMethod method, final Class<?> c) {
                Class<?> declaringClass = method.getDeclaringClass().getTheClass();
                return declaringClass != c && mopMethod.getDeclaringClass().getTheClass().isAssignableFrom(declaringClass);
            }

            private int mopArrayIndex(final MetaMethod method, final String mopName) {
                int index = Arrays.binarySearch(mopMethods, mopName, CachedClass.CachedMethodComparatorWithString.INSTANCE);
                if (index >= 0) {
                    int from = index, to = index; // include overloads in search
                    while (from > 0 && mopMethods[from - 1].getName().equals(mopName)) from -= 1;
                    while (to < mopMethods.length - 1 && mopMethods[to + 1].getName().equals(mopName)) to += 1;

                    for (index = from; index <= to; index += 1) {
                        CachedClass[] params1 = mopMethods[index].getParameterTypes();
                        CachedClass[] params2 = method.getParameterTypes();
                        if (MetaMethod.equal(params1, params2)) {
                            return index;
                        }
                    }
                }
                return -1;
            }

            /**
             * Finds the static method of a superclass that a static method of
             * class {@code c} hides: "super.name()" within {@code c} calls it.
             */
            private MetaMethod getHiddenStaticMethod(final MetaMethod method, final Class<?> c) {
                if (!method.isStatic() || isDGM(method) || method.getDeclaringClass().getTheClass() != c) return null;
                for (CachedClass sc = ReflectionCache.getCachedClass(c).getCachedSuperClass(); sc != null; sc = sc.getCachedSuperClass()) {
                    for (CachedMethod m : sc.getMethods()) {
                        if (m.isStatic() && m.getName().equals(method.getName())
                                && MetaMethod.equal(m.getParameterTypes(), method.getParameterTypes())
                                && (m.isPublic() || m.isProtected() || (!m.isPrivate() && inSamePackage(sc.getTheClass(), c)))) {
                            return m;
                        }
                    }
                }
                return null;
            }

            /**
             * Finds the superclass method that a method declared by class c
             * replaced in the index, if it is a package-private method of a
             * class with the same package name but another class loader, so of
             * another run-time package. The JVM does not let the method of c
             * override it, and no super$ method can call it, but invoked
             * reflectively it is the method a super call should reach.
             */
            private MetaMethod superMethodOfAnotherRuntimePackage(final MetaMethod method, final Class<?> c) {
                if (c != method.getDeclaringClass().getTheClass()) return null;
                for (Class<?> sc = c.getSuperclass(); sc != null; sc = sc.getSuperclass()) {
                    for (CachedMethod cm : ReflectionCache.getCachedClass(sc).getMethods()) {
                        if (cm.getName().equals(method.getName()) && !cm.isStatic()
                                && MetaMethod.equal(cm.getParameterTypes(), method.getParameterTypes())) {
                            // the nearest method decides; if it is not of another run-time package, it hides any deeper one
                            return cm.isPackagePrivate() && sc.getClassLoader() != c.getClassLoader()
                                    && sc.getPackageName().equals(c.getPackageName()) ? cm : null;
                        }
                    }
                }
                return null;
            }

            /**
             * Finds the extension method of a superclass, or of an interface that
             * {@code c} or a superclass implements, that a method of class {@code c}
             * overrides: "super.name()" within {@code c} calls it, as there is no
             * super$ helper for it. The one for the most specific type wins; of two
             * for unrelated types, the one met first in the order of
             * {@link #getExtensionMethodsOfSupertypes(Class)}.
             */
            private MetaMethod getHiddenExtensionMethod(final MetaMethod method, final Class<?> c) {
                if (method.isStatic() || isBridge(method) || method.getDeclaringClass().getTheClass() != c || c.getSuperclass() == null) return null;
                if (superExtensionMethods == null) superExtensionMethods = new HashMap<>();
                List<MetaMethod> candidates = superExtensionMethods.computeIfAbsent(c, this::getExtensionMethodsOfSupertypes).get(method.getName());
                MetaMethod hidden = null;
                if (candidates != null) {
                    for (MetaMethod m : candidates) {
                        if (MetaMethod.equal(m.getParameterTypes(), method.getParameterTypes())
                                && (hidden == null || hidden.getDeclaringClass().getTheClass().isAssignableFrom(m.getDeclaringClass().getTheClass()))) {
                            hidden = m; // the one for the most specific type
                        }
                    }
                }
                return hidden;
            }

            /**
             * The extension methods of the supertypes of {@code c} by name: those of
             * the superclasses, nearest first, then those of the interfaces of
             * {@code c} and of each superclass in turn, each in the order the class
             * declares them, breadth first. The order is that of the declarations,
             * not of {@link CachedClass#getInterfaces()}, which is a hash set.
             */
            private Map<String, List<MetaMethod>> getExtensionMethodsOfSupertypes(final Class<?> c) {
                Set<Class<?>> types = new LinkedHashSet<>();
                for (Class<?> sc = c.getSuperclass(); sc != null; sc = sc.getSuperclass()) {
                    types.add(sc);
                }
                Deque<Class<?>> interfaces = new ArrayDeque<>();
                for (Class<?> t = c; t != null; t = t.getSuperclass()) {
                    Collections.addAll(interfaces, t.getInterfaces());
                }
                while (!interfaces.isEmpty()) {
                    Class<?> i = interfaces.removeFirst();
                    if (types.add(i)) Collections.addAll(interfaces, i.getInterfaces());
                }

                Map<String, List<MetaMethod>> methodsByName = new HashMap<>();
                for (Class<?> type : types) {
                    for (MetaMethod m : ReflectionCache.getCachedClass(type).getNewMetaMethods()) {
                        if (isDGM(m) && !m.isStatic()) {
                            methodsByName.computeIfAbsent(m.getName(), name -> new ArrayList<>()).add(m);
                        }
                    }
                }
                return methodsByName;
            }

            private boolean notSuperUseful(final MetaMethod method, final Class<?> c) {
                return !isDGM(method) && (isBridge(method)
                    || method.isAbstract() // GROOVY-11929
                    || c == method.getDeclaringClass().getTheClass());
            }

            private boolean isBridge(final MetaMethod method) {
                return (method.getModifiers() & Opcodes.ACC_BRIDGE) != 0;
            }

            private boolean isDGM(final MetaMethod method) {
                return method instanceof GeneratedMetaMethod || method instanceof NewMetaMethod;
            }
        }
        MOPIter iter = new MOPIter();

        // replace all calls for super with the correct MOP method
        iter.useThis = false;
        iter.iterate();

        if (mopMethods == null || mopMethods.length == 0) return;

        // replace all calls for this with the correct MOP method
        iter.useThis = true;
        iter.iterate();
    }

    private void inheritInterfaceNewMetaMethods(final Set<CachedClass> interfaces) {
        Method[] theClassMethods = null;
        // add methods declared by extension for interfaces
        for (CachedClass face : interfaces) {
        mm: for (MetaMethod mm : getNewMetaMethods(face)) {
                if (mm instanceof GeneratedMetaMethod) {
                    // skip DGM methods on an interface if the class already has the method
                    // but do not skip GroovyObject-related methods as it breaks things :-(
                    if (!GroovyObject.class.isAssignableFrom(mm.getDeclaringClass().getTheClass())) {
                        String generatedMethodName = mm.getName();
                        CachedClass[] generatedMethodParameterTypes = mm.getParameterTypes();
                        for (Method m : (theClassMethods == null ? theClassMethods = theClass.getMethods() : theClassMethods)) {
                            if (generatedMethodName.equals(m.getName())
                                    // below not true for DGM#push and also co-variant return scenarios
                                    //&& method.getReturnType().equals(m.getReturnType())
                                    && MetaMethod.equal(generatedMethodParameterTypes, m.getParameterTypes())) {
                                continue mm;
                            }
                        }
                    }
                }
                if (newGroovyMethodsSet.add(mm)) {
                    addMetaMethodToIndex(mm, mainClassMethodHeader);
                }
            }
        }
    }

    private void connectMultimethods(final List<CachedClass> superClasses, final CachedClass firstGroovyClass) {
        Map<String, MetaMethodIndex.Cache> last = null;
        for (ListIterator<CachedClass> iter = superClasses.listIterator(superClasses.size()); iter.hasPrevious(); ) {
            CachedClass c = iter.previous();

            var methodIndex = metaMethodIndex.getHeader(c.getTheClass());
            // We don't copy DGM methods to superclasses' indexes
            // The reason we can do that is particular set of DGM methods in use,
            // if at some point we will define DGM method for some Groovy class or
            // for a class derived from such, we will need to revise this condition.
            // It saves us a lot of space and some noticeable time
            if (last != null) metaMethodIndex.copyNonPrivateNonNewMetaMethods(last, methodIndex);
            last = methodIndex;

            if (c == firstGroovyClass)
                break;
        }
    }

    private CachedClass calcFirstGroovySuperClass(final List<CachedClass> superClasses) {
        if (theCachedClass.isInterface)
            return ReflectionCache.OBJECT_CLASS;

        CachedClass firstGroovy = null;
        Iterator<CachedClass> iter = superClasses.iterator();
        while (iter.hasNext()) {
            CachedClass c = iter.next();
            if (GroovyObject.class.isAssignableFrom(c.getTheClass())) {
                firstGroovy = c;
                break;
            }
        }

        if (firstGroovy == null) {
            return isGroovyObject() ? theCachedClass.getCachedSuperClass() : theCachedClass;
        }
        // Closure for closures and GroovyObjectSupport for extenders (including Closure)
        if (firstGroovy.getTheClass() == GroovyObjectSupport.class) {
            if (iter.hasNext()) { var nextGroovy = iter.next() ;
                if (nextGroovy.getTheClass() == Closure.class) {
                    if (iter.hasNext()) return nextGroovy;
                }
                return firstGroovy; // GroovyObjectSupport
            }
        }
        return firstGroovy.getCachedSuperClass();
    }

    /**
     * Gets all the normal object methods of this class for the given name.
     *
     * @return object methods available from this class for given name
     */
    private Object getMethods(final Class<?> sender, final String name, final boolean isCallToSuper) {
        Object answer;

        var entry = metaMethodIndex.getMethods( sender , name);
        if (entry == null && !isGroovyFunctor()) {
            entry = metaMethodIndex.getMethods(theClass, name);
        }
        if (entry == null) {
            answer = FastArray.EMPTY_LIST;
        } else if (isCallToSuper) {
            answer = entry.methodsForSuper;
        } else {
            answer = entry.methods;
        }

        if (answer == null) answer = FastArray.EMPTY_LIST;

        if (!isCallToSuper) {
            List<CategoryMethod> methods = GroovyCategorySupport.getCategoryMethods(name);
            if (methods != null) {
                FastArray array;
                if (answer instanceof FastArray fastArray) {
                    array = fastArray.copy();
                } else {
                    array = new FastArray();
                    array.add(answer);
                }
                for (CategoryMethod cm : methods) {
                    Class<?> cmdc = cm.getDeclaringClass().getTheClass();
                    if (cmdc == Object.class ? !isGroovyFunctor() // GROOVY-7685
                                             : cmdc.isAssignableFrom(theClass)) // GROOVY-11813
                        filterMatchingMethodForCategory(array, cm);
                }
                answer = array;
            }
        }
        return answer;
    }

    /**
     * Gets all the normal static methods of this class for the given name.
     *
     * @return static methods available from this class for given name
     */
    private Object getStaticMethods(final Class<?> sender, final String name) {
        final MetaMethodIndex.Cache entry = metaMethodIndex.getMethods(sender, name);
        if (entry == null)
            return FastArray.EMPTY_LIST;
        Object answer = entry.staticMethods;
        if (answer == null)
            return FastArray.EMPTY_LIST;
        return answer;
    }

    /**
     * Returns whether this MetaClassImpl has been modified. Since MetaClassImpl
     * is not designed for modification this method always returns false
     *
     * @return false
     */
    @Override
    public boolean isModified() {
        return false;  // MetaClassImpl not designed for modification, just return false
    }

    /**
     * Adds an instance method to this metaclass. Must not be called after
     * initialization: call-site caches are never told about the change, so
     * the method could remain invisible to already-linked call sites.
     *
     * @param method The method to be added
     * @throws RuntimeException if this metaclass is already initialized
     */
    @Override
    public void addNewInstanceMethod(final Method method) {
        if (isInitialized()) {
            throw new RuntimeException("Already initialized, cannot add new method: " + method);
        }
        CachedMethod cachedMethod = CachedMethod.find(method);
        NewInstanceMetaMethod newMethod = new NewInstanceMetaMethod(cachedMethod);
        addNewInstanceMethodToIndex(newMethod, metaMethodIndex.getHeader(newMethod.getDeclaringClass().getTheClass()));
    }

    private void addNewInstanceMethodToIndex(final MetaMethod newMethod, final Map<String, MetaMethodIndex.Cache> header) {
        if (!newGroovyMethodsSet.contains(newMethod)) {
            newGroovyMethodsSet.add(newMethod);
            addMetaMethodToIndex(newMethod, header);
        }
    }

    /**
     * Adds a static method to this metaclass. Must not be called after
     * initialization: call-site caches are never told about the change, so
     * the method could remain invisible to already-linked call sites.
     *
     * @param method The method to be added
     * @throws RuntimeException if this metaclass is already initialized
     */
    @Override
    public void addNewStaticMethod(final Method method) {
        if (isInitialized()) {
            throw new RuntimeException("Already initialized, cannot add new method: " + method);
        }
        CachedMethod cachedMethod = CachedMethod.find(method);
        NewStaticMetaMethod newMethod = new NewStaticMetaMethod(cachedMethod);
        addNewStaticMethodToIndex(newMethod, metaMethodIndex.getHeader(newMethod.getDeclaringClass().getTheClass()));
    }

    private void addNewStaticMethodToIndex(final MetaMethod newMethod, final Map<String,MetaMethodIndex.Cache> header) {
        if (!newGroovyMethodsSet.contains(newMethod)) {
            newGroovyMethodsSet.add(newMethod);
            addMetaMethodToIndex(newMethod, header);
        }
    }

    /**
     * Invoke a method on the given object with the given arguments.
     *
     * @param object     The object the method should be invoked on.
     * @param methodName The name of the method to invoke.
     * @param arguments  The arguments to the invoked method as null, a Tuple, an array or a single argument of any type.
     * @return The result of the method invocation.
     */
    @Override
    public Object invokeMethod(final Object object, final String methodName, final Object arguments) {
        if (arguments == null) {
            return invokeMethod(object, methodName, EMPTY_ARGUMENTS);
        }
        if (arguments instanceof Tuple) {
            return invokeMethod(object, methodName, ((Tuple<?>) arguments).toArray());
        }
        if (arguments instanceof Object[]) {
            return invokeMethod(object, methodName, (Object[]) arguments);
        }
        return invokeMethod(object, methodName, new Object[]{arguments});
    }

    /**
     * Invoke a missing method on the given object with the given arguments.
     *
     * @param instance   The object the method should be invoked on.
     * @param methodName The name of the method to invoke.
     * @param arguments  The arguments to the invoked method.
     * @return The result of the method invocation.
     */
    @Override
    public Object invokeMissingMethod(final Object instance, final String methodName, final Object[] arguments) {
        return invokeMissingMethod(instance, methodName, arguments, null, false);
    }

    /**
     * Invoke a missing property on the given object with the given arguments.
     *
     * @param instance      The object the method should be invoked on.
     * @param propertyName  The name of the property to invoke.
     * @param optionalValue The (optional) new value for the property
     * @param isGetter      Whether the method is a getter
     * @return The result of the method invocation.
     */
    @Override
    public Object invokeMissingProperty(final Object instance, final String propertyName, final Object optionalValue, final boolean isGetter) {
        MetaBeanProperty property = findPropertyInClassHierarchy(propertyName, theCachedClass);
        if (property != null) {
            onSuperPropertyFoundInHierarchy(property);
            if (isGetter) {
                return property.getProperty(instance);
            } else {
                property.setProperty(instance, optionalValue);
                return null;
            }
        }

        // look for getProperty or setProperty
        if (isGetter) {
            MetaMethod method = findMethodInClassHierarchy(instance.getClass(), GET_PROPERTY_METHOD, GETTER_MISSING_ARGS, this);
            if (method instanceof ClosureMetaMethod) {
                onGetPropertyFoundInHierarchy(method);
                return method.invoke(instance, new Object[]{propertyName});
            }
        } else {
            MetaMethod method = findMethodInClassHierarchy(instance.getClass(), SET_PROPERTY_METHOD, SETTER_MISSING_ARGS, this);
            if (method instanceof ClosureMetaMethod) {
                onSetPropertyFoundInHierarchy(method);
                return method.invoke(instance, new Object[]{propertyName, optionalValue});
            }
        }

        if (!(instance instanceof Class)) {
            MetaMethod propertyMissing = isGetter ? propertyMissingGet : propertyMissingSet;
            if (propertyMissing != null) {
                var arguments = isGetter ? new Object[]{propertyName}
                                         : new Object[]{propertyName, optionalValue};
                try {
                    return propertyMissing.invoke(instance, arguments);
                } catch (InvokerInvocationException iie) {
                    throw iie.getCause() instanceof MissingPropertyException mpe ? mpe : iie;
                }
            }
        }

        throw new MissingPropertyExceptionNoStack(propertyName, instance instanceof Class ? (Class<?>) instance : instance.getClass());
    }

    private Object invokeMissingMethod(final Object instance, final String methodName, final Object[] arguments, final RuntimeException original, final boolean isCallToSuper) {
        if (isCallToSuper) {
            MetaClass metaClass = InvokerHelper.getMetaClass(theClass.getSuperclass());
            return metaClass.invokeMissingMethod(instance, methodName, arguments);
        }

        Class<?> instanceKlazz = instance.getClass();
        if (theClass != instanceKlazz && theClass.isAssignableFrom(instanceKlazz)) {
            instanceKlazz = theClass;
        }
        Class<?>[] argClasses = MetaClassHelper.convertToTypeArray(arguments);

        MetaMethod method = findMixinMethod(methodName, argClasses);
        if (method != null) {
            onMixinMethodFound(method);
            return method.invoke(instance, arguments);
        }

        method = findMethodInClassHierarchy(instanceKlazz, methodName, argClasses, this);
        if (method != null) {
            onSuperMethodFoundInHierarchy(method);
            return method.invoke(instance, arguments);
        }

        // still not method here, so see if there is an invokeMethod method up the hierarchy
        final Class<?>[] invokeMethodArgs = {String.class, Object[].class};
        method = findMethodInClassHierarchy(instanceKlazz, INVOKE_METHOD_METHOD, invokeMethodArgs, this);
        if (method instanceof ClosureMetaMethod) {
            onInvokeMethodFoundInHierarchy(method);
            return method.invoke(instance, invokeMethodArgs);
        }

        // last resort: look in the category
        if (method == null && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            method = getCategoryMethodMissing(instanceKlazz);
            if (method != null) {
                return method.invoke(instance, new Object[]{methodName, arguments});
            }
        }

        if (theClass != Class.class && instance instanceof Class) { // GROOVY-11781
            return invokeStaticMissingMethod((Class<?>) instance, methodName, arguments);
        }
        if (methodMissing != null) {
            try {
                return methodMissing.invoke(instance, new Object[]{methodName, arguments});
            } catch (InvokerInvocationException iie) {
                if (methodMissing instanceof ClosureMetaMethod && iie.getCause() instanceof MissingMethodException mme) {
                    throw new MissingMethodExecutionFailed(mme.getMethod(), mme.getClass(), mme.getArguments(), mme.isStatic(), mme);
                }
                throw iie;
            } catch (MissingMethodException mme) {
                if (methodMissing instanceof ClosureMetaMethod) {
                    throw new MissingMethodExecutionFailed(mme.getMethod(), mme.getClass(), mme.getArguments(), mme.isStatic(), mme);
                }
                throw mme;
            }
        }

        if (original != null) throw original;

        // GROOVY-12046: MissingMethodException reports theClass (a supertype)
        // instead of the receiver's runtime class, breaking the GroovyObject.invokeMethod fallback.
        //
        // The MOP fallback guard in IndyGuardsFiltersAndSignatures.invokeGroovyObjectInvoker checks
        // `receiver.getClass() == e.getType()` before delegating to GroovyObject.invokeMethod.
        // A per-instance metaclass may have theClass set to a supertype of the actual receiver (a
        // common pattern in mocking frameworks), so we must use the receiver's runtime class as the
        // exception type in that case; otherwise the guard fails and the fallback is silently skipped.
        Class<?> type = theClass;
        Class<?> instanceClass = instance.getClass();
        if (type != instanceClass
                && !(instance instanceof Class)
                && type.isAssignableFrom(instanceClass)
                && lookupObjectMetaClass(instance) == this) {
            type = instanceClass;
        }
        throw new MissingMethodExceptionNoStack(methodName, type, arguments, false);
    }

    /**
     * Callback invoked when a super-class bean property is discovered during initialization.
     *
     * @param property the inherited property
     */
    protected void onSuperPropertyFoundInHierarchy(MetaBeanProperty property) {
    }

    /**
     * Callback invoked when a mixin method is discovered during initialization.
     *
     * @param method the discovered mixin method
     */
    protected void onMixinMethodFound(MetaMethod method) {
    }

    /**
     * Callback invoked when a super-class method is discovered during initialization.
     *
     * @param method the inherited method
     */
    protected void onSuperMethodFoundInHierarchy(MetaMethod method) {
    }

    /**
     * Callback invoked when an {@code invokeMethod} implementation is discovered.
     *
     * @param method the discovered handler
     */
    protected void onInvokeMethodFoundInHierarchy(MetaMethod method) {
    }

    /**
     * Callback invoked when a {@code setProperty} implementation is discovered.
     *
     * @param method the discovered handler
     */
    protected void onSetPropertyFoundInHierarchy(MetaMethod method) {
    }

    /**
     * Callback invoked when a {@code getProperty} implementation is discovered.
     *
     * @param method the discovered handler
     */
    protected void onGetPropertyFoundInHierarchy(MetaMethod method) {
    }

    /**
     * Hook to deal with the case of missing property for static properties. The
     * method attempts to look up "$static_propertyMissing" handlers and invoke
     * them otherwise throws a MissingPropertyException.
     *
     * @param instance      the class instance
     * @param propertyName  the name of the property
     * @param optionalValue the value in the case of a setter
     * @param isGetter      true for property read, false for property write
     * @return The value in the case of a getter or null in the case of a setter.
     * @throws MissingPropertyException
     */
    protected Object invokeStaticMissingProperty(final Object instance, final String propertyName, final Object optionalValue, final boolean isGetter) {
        MetaMethod propertyMissing = getMetaMethod(STATIC_PROPERTY_MISSING, isGetter ? GETTER_MISSING_ARGS : SETTER_MISSING_ARGS);
        if (propertyMissing != null) {
            var arguments = isGetter ? new Object[]{propertyName} : new Object[]{propertyName, optionalValue};
            try {
                return propertyMissing.invoke(instance, arguments);
            } catch (InvokerInvocationException iie) {
                throw iie.getCause() instanceof MissingPropertyException mpe ? mpe : iie;
            }
        }

        throw new MissingPropertyExceptionNoStack(propertyName, theClass);
    }

    /**
     * Invokes a method on the given receiver for the specified arguments.
     * The MetaClass will attempt to establish the method to invoke based on the name and arguments provided.
     *
     * @param object     The object which the method was invoked on
     * @param methodName The name of the method
     * @param arguments  The arguments to the method
     * @return The return value of the method
     * @see MetaClass#invokeMethod(Class, Object, String, Object[], boolean, boolean)
     */
    @Override
    public Object invokeMethod(Object object, String methodName, Object[] arguments) {
        return invokeMethod(theClass, object, methodName, arguments, false, false);
    }

    private Object invokeMethodClosure(final MethodClosure closure, final Object[] arguments) {
        var owner = closure.getOwner();
        var method = closure.getMethod();
        var ownerClass = closure.getOwnerClass();
        var ownerIsClass = (owner instanceof Class);
        var ownerMetaClass = registry.getMetaClass(ownerClass);
        try {
            return ownerMetaClass.invokeMethod(ownerClass, owner, method, arguments, false, false);
        } catch (GroovyRuntimeException e) { // GroovyRuntimeException(cause:IllegalArgumentException) thrown for final field
                                             // InvokerInvocationException(cause:MissingMethodException) thrown for not found
            if (!ownerIsClass && e instanceof MissingMethodException && closure.getCallerClass() != null
                    && ownerMetaClass instanceof MetaClassImpl mci) {
                // GROOVY-12610: a private method of a superclass that the class that made the closure reaches
                MetaMethod nestmateMethod = mci.getNestmatePrivateMethod(closure.getCallerClass(), method, arguments);
                if (nestmateMethod != null) return nestmateMethod.doMethodInvoke(owner, arguments);
            }
            if (!ownerIsClass || !(e instanceof MissingMethodException || e.getCause() instanceof MissingMethodException || e.getCause() instanceof IllegalArgumentException)) {
                throw e;
            }
            if (MethodClosure.NEW.equals(method)) {
              // CONSTRUCTOR REFERENCE

                if (!ownerClass.isArray())
                    return ownerMetaClass.invokeConstructor(arguments);

                int nArguments = arguments.length;
                if (nArguments == 0) {
                    throw new GroovyRuntimeException("The arguments(specifying size) are required to create array[" + ownerClass.getCanonicalName() + "]");
                }
                int arrayDimension = ArrayTypeUtils.dimension(ownerClass);
                if (arrayDimension < nArguments) {
                    throw new GroovyRuntimeException("The length[" + nArguments + "] of arguments should not be greater than the dimensions[" + arrayDimension + "] of array[" + ownerClass.getCanonicalName() + "]");
                }
                var elementType = arrayDimension == nArguments
                        ? ArrayTypeUtils.elementType(ownerClass)
                        : ArrayTypeUtils.elementType(ownerClass, arrayDimension - nArguments);
                return Array.newInstance(elementType, Arrays.stream(arguments).mapToInt(argument ->
                    argument instanceof Integer ? (Integer) argument : Integer.parseInt(String.valueOf(argument))
                ).toArray());
            } else {
              // METHOD REFERENCE

                // if the owner is a class and the method closure can be related to some instance method(s)
                // try to invoke method with adjusted arguments -- first argument is instance of owner type
                if (arguments.length > 0 && ownerClass.isInstance(arguments[0])
                        && (Boolean) closure.getProperty(MethodClosure.ANY_INSTANCE_METHOD_EXISTS)) {
                    try {
                        Object newReceiver = arguments[0];
                        Object[] newArguments = Arrays.copyOfRange(arguments, 1, arguments.length);
                        return ownerMetaClass.invokeMethod(ownerClass, newReceiver, method, newArguments, false, false);
                    } catch (MissingMethodException ignore) {}
                }

                if (ownerClass != Class.class) { // maybe it's a reference to a Class method
                    try {
                        MetaClass cmc = registry.getMetaClass(Class.class);
                        return cmc.invokeMethod(Class.class, owner, method, arguments, false, false);
                    } catch (MissingMethodException ignore) {}
                }

                try {
                    return invokeMissingMethod(closure, method, arguments);
                } catch (MissingMethodException mme) { // GROOVY-11676: owner class
                    mme = new MissingMethodException(method, ownerClass, arguments);
                    mme.addSuppressed(e);
                    throw mme;
                }
            }
        }
    }

    /**
     * Invokes a method on the given receiver for the specified arguments. The sender is the class that invoked the method on the object.
     * The MetaClass will attempt to establish the method to invoke based on the name and arguments provided.
     * <p>
     * The isCallToSuper and fromInsideClass help the Groovy runtime perform optimisations on the call to go directly
     * to the super class if necessary
     *
     * @param sender            The java.lang.Class instance that invoked the method
     * @param object            The object which the method was invoked on
     * @param methodName        The name of the method
     * @param originalArguments The arguments to the method
     * @param isCallToSuper     Whether the method is a call to a super class method
     * @param fromInsideClass   Whether the call was invoked from the inside or the outside of the class
     * @return The return value of the method.
     * @see MetaClass#invokeMethod(Class, Object, String, Object[], boolean, boolean)
     */
    @Override
    public Object invokeMethod(final Class sender, final Object object, final String methodName, final Object[] originalArguments, final boolean isCallToSuper, final boolean fromInsideClass) {
        checkInitalised();
        if (object == null) {
            throw new NullPointerException("Cannot invoke method: " + methodName + " on null object");
        }

        final Object[] arguments = originalArguments == null ? EMPTY_ARGUMENTS : originalArguments;
        // a packed closure's literal is checked against the cast types, which getMetaMethod unwraps
        final Object[] castArguments = (object instanceof PackedClosure && hasCast(arguments)) ? arguments.clone() : null;

        MetaMethod method = getMetaMethod(sender, object, methodName, isCallToSuper, arguments);
        // GROOVY-12610: a sender-less call (invokeMethod(Object,String,Object[]), GroovyObject
        // fallbacks) names the receiver's class as sender, so it cannot vouch for the caller;
        // this.m() reaches a nest-mate's private method through Selector and ClosureMetaClass
        if (method == null && (isCallToSuper || sender != theClass)) {
            method = getNestmatePrivateMethod(sender, methodName, arguments, isCallToSuper);
        }

        if (object instanceof Closure closure) {
            final Object owner = closure.getOwner();

            if (CALL_METHOD.equals(methodName) || DO_CALL_METHOD.equals(methodName)) {
                var closureClass = closure.getClass();
                if (closureClass == MethodClosure.class) {
                    return invokeMethodClosure((MethodClosure) closure, arguments);
                } else if (closureClass == CurriedClosure.class) {
                    MetaClass ownerMetaClass = registry.getMetaClass(owner instanceof Class ? (Class) owner : owner.getClass());
                    return ownerMetaClass.invokeMethod(owner, methodName, ((CurriedClosure) closure).getUncurriedArguments(arguments));
                } else if (closure instanceof PackedClosure packed && !isCallToSuper && (method == null || isPackedDoCall(method))) {
                    // nothing but the adapter's own doCall, whose parameters are erased: the
                    // literal's declared signature decides, as on a generated closure class. A call
                    // it does not take, as it stands or as the elements of a single List, is a
                    // missing method for this selection, which a methodMissing answers. An argument cast
                    // at the call site is taken as the cast types say where the literal takes them;
                    // where it does not, this selection goes on to the values, as it does for a
                    // closure class through its missing-method fallback.
                    Object[] taken = (castArguments != null) ? takenAsCast(packed, castArguments) : null;
                    if (taken != null) return packed.dispatchAll(taken);
                    if (!takesCall(packed, arguments)) return invokeMissingMethod(object, methodName, arguments);
                    return packed.dispatchAll(arguments);
                }
                if (method == null) invokeMissingMethod(object, methodName, arguments);
            }

            final Object delegate = closure.getDelegate();
            final int resolveStrategy = closure.getResolveStrategy();

            final Class[] argClasses = MetaClassHelper.convertToTypeArray(arguments);

            switch (resolveStrategy) {
                case Closure.TO_SELF:
                    method = closure.getMetaClass().pickMethod(methodName, argClasses);
                    if (method != null) return method.invoke(closure, arguments);
                    break;

                case Closure.DELEGATE_ONLY:
                    if (method == null && delegate != null && delegate != closure) {
                        MetaClass delegateMetaClass = lookupObjectMetaClass(delegate);
                        method = delegateMetaClass.pickMethod(methodName, argClasses);
                        if (method != null) {
                            return delegateMetaClass.invokeMethod(delegate, methodName, originalArguments);
                        }
                        if (delegate instanceof GroovyObject) {
                            return invokeMethodOnGroovyObject(methodName, originalArguments, delegate);
                        }
                    }
                    break;

                case Closure.OWNER_ONLY:
                    if (method == null && owner != closure && owner != null) {
                        MetaClass ownerMetaClass = lookupObjectMetaClass(owner);
                        return ownerMetaClass.invokeMethod(owner, methodName, originalArguments);
                    }
                    break;

                case Closure.DELEGATE_FIRST:
                    Tuple2<Object, MetaMethod> tuple = invokeMethod(method, delegate, closure, methodName, argClasses, originalArguments, owner);
                    Object result = tuple.getV1();
                    method = tuple.getV2();
                    if (InvokeMethodResult.NONE != result) {
                        return result;
                    }
                    if (method == null && resolveStrategy != Closure.TO_SELF) {
                        // still no methods found, test if delegate or owner are GroovyObjects
                        // and invoke the method on them if so.
                        MissingMethodException last = null;
                        if (delegate != closure && delegate instanceof GroovyObject) {
                            try {
                                return invokeMethodOnGroovyObject(methodName, originalArguments, delegate);
                            } catch (MissingMethodException mme) {
                                if (last == null) last = mme;
                            }
                        }
                        if (owner != closure && owner instanceof GroovyObject) {
                            try {
                                return invokeMethodOnGroovyObject(methodName, originalArguments, owner);
                            } catch (MissingMethodException mme) {
                                last = mme;
                            }
                        }
                        if (last != null)
                            return invokeMissingMethod(object, methodName, originalArguments, last, isCallToSuper);
                    }
                    break;

                default:
                    Tuple2<Object, MetaMethod> t = invokeMethod(method, delegate, closure, methodName, argClasses, originalArguments, owner);
                    Object r = t.getV1();
                    method = t.getV2();
                    if (InvokeMethodResult.NONE != r) {
                        return r;
                    }
                    if (method == null && resolveStrategy != Closure.TO_SELF) {
                        // still no methods found, if delegate or owner are GroovyObjects, invoke the method on them
                        MissingMethodException last = null;
                        if (owner != closure && owner instanceof GroovyObject) {
                            try {
                                return invokeMethodOnGroovyObject(methodName, originalArguments, owner);
                            } catch (MissingMethodException mme) {
                                if (methodName.equals(mme.getMethod())) {
                                    if (last == null) last = mme;
                                } else {
                                    throw mme;
                                }
                            } catch (InvokerInvocationException iie) {
                                if (iie.getCause() instanceof MissingMethodException mme) {
                                    if (methodName.equals(mme.getMethod())) {
                                        if (last == null) last = mme;
                                    } else {
                                        throw iie;
                                    }
                                } else {
                                    throw iie;
                                }
                            }
                        }
                        if (delegate != closure && delegate instanceof GroovyObject) {
                            try {
                                return invokeMethodOnGroovyObject(methodName, originalArguments, delegate);
                            } catch (MissingMethodException mme) {
                                last = mme;
                            } catch (InvokerInvocationException iie) {
                                if (iie.getCause() instanceof MissingMethodException) {
                                    last = (MissingMethodException) iie.getCause();
                                } else {
                                    throw iie;
                                }
                            }
                        }
                        if (last != null)
                            return invokeMissingMethod(object, methodName, originalArguments, last, isCallToSuper);
                    }
            }
        }

        if (method != null && (method.isStatic() || theClass == Class.class || !(object instanceof Class))) { // GROOVY-12045
            if (arguments.length == 0 && "clone".equals(methodName) && method.getDeclaringClass() == ReflectionCache.OBJECT_CLASS) {
                throw method.processDoMethodInvokeException(new CloneNotSupportedException(), object, arguments);
            }
            MetaMethod transformedMetaMethod = VM_PLUGIN.transformMetaMethod(this, method);
            return transformedMetaMethod.doMethodInvoke(object, arguments);
        }

        try {
            return invokePropertyOrMissing(sender, object, methodName, originalArguments, fromInsideClass, isCallToSuper);
        } catch (MissingMethodException mme) {
            if (!isCallToSuper) {
                return invokeOuterMethod(sender, object, methodName, originalArguments, mme); // GROOVY-11823
            }
            throw mme;
        }
    }

    private Object invokeOuterMethod(final Class<?> sender, final Object object, final String methodName, final Object[] arguments, final MissingMethodException mme) {
        if ((sender == theClass || sender.isInterface()) ? isGroovyObject() : GroovyObject.class.isAssignableFrom(sender)) {
            var outerClass = getNonClosureOuter(sender); // check outer class nesting of call site
            if (outerClass != null && (sender == theClass || sender.isAssignableFrom(theClass))) {
                MetaClass omc = registry.getMetaClass(outerClass);
                Object target = getOuterReference(sender, object);
                try {
                    return omc.invokeMethod(outerClass, target, methodName, arguments, false, false);
                } catch (MissingMethodException e) {
                    mme.addSuppressed(e);
                }
            }
        }
        throw mme;
    }

    private Object getOuterReference(final Class<?> innerClass, final Object object) {
        Object outer = null;
        // non-static inner class may have outer class reference available in this$0 field
        if (!(object instanceof Class) && (innerClass.getModifiers() & Opcodes.ACC_STATIC) == 0) {
            try {
                innerClass.getDeclaredField("this$0");
                outer = getAttribute(object,"this$0");
                if (outer instanceof GeneratedClosure) {
                    outer = ((Closure<?>) outer).getThisObject(); // skip closure(s)
                }
            } catch (NoSuchFieldException ignored) {
                // an AIC is non-static but may not have this$0
            } catch (Throwable t) {
                throw new GroovyRuntimeException(t);
            }
        }
        if (outer == null) {
            outer = getNonClosureOuter(innerClass);
        }
        return outer;
    }

    /**
     * A call site in a closure has the closure class as its sender; the call
     * site is nested in the class that declares the closure.
     */
    private static Class<?> getNonClosureSender(Class<?> c) {
        while (c != null && GeneratedClosure.class.isAssignableFrom(c)) {
            c = c.getEnclosingClass();
        }
        return c;
    }

    /**
     * @since 6.0.0
     */
    protected static Class<?> getNonClosureOuter(Class<?> c) {
        do { c = c.getEnclosingClass();
        } while (c != null && GeneratedClosure.class.isAssignableFrom(c));

        return c;
    }

    private MetaMethod getMetaMethod(final Class<?> sender, final Object object, final String methodName, final boolean isCallToSuper, final Object[] arguments) {
        MetaMethod method = null;
        if (CALL_METHOD.equals(methodName) && object instanceof GeneratedClosure) {
            method = getMethodWithCaching(sender, DO_CALL_METHOD, arguments, isCallToSuper);
        }
        if (method == null) {
            method = getMethodWithCaching(sender, methodName, arguments, isCallToSuper);
        }
        MetaClassHelper.unwrap(arguments);
        if (method == null) {
            method = tryListParamMetaMethod(sender, methodName, isCallToSuper, arguments);
        }
        return method;
    }

    private MetaMethod tryListParamMetaMethod(final Class<?> sender, final String methodName, final boolean isCallToSuper, final Object[] arguments) {
        MetaMethod method = null;
        if (arguments.length == 1 && arguments[0] instanceof List) {
            Object[] newArguments = ((List) arguments[0]).toArray();
            method = getMethodWithCaching(sender, methodName, newArguments, isCallToSuper);
            // the elements of a list for a packed closure's erased doCall: PackedClosure destructures
            // by the literal's declared signature when invokeMethod hands it the list
            if (method != null && isPackedDoCall(method)) return null;
            method = createTransformMetaMethod(method);
        }
        return method;
    }

    /**
     * Indicates whether a method is a {@code doCall} that a {@link PackedClosure} adapter class
     * declares: one of the fixed-arity family's erased signatures ({@code Object} parameters),
     * which accept arguments the literal's declared parameter types may not.
     */
    private static boolean isPackedDoCall(final MetaMethod method) {
        return method instanceof CachedMethod cm && DO_CALL_METHOD.equals(cm.getName())
                && PackedClosure.class.isAssignableFrom(cm.getDeclaringClass().getTheClass());
    }

    /**
     * The arguments of a call some of which were cast at the call site, as a packed closure's
     * literal takes them by their cast types ({@code ParameterTypes#correctArguments} decides by
     * those whether a value for a trailing array is the array or one element of it), or
     * {@code null} where the literal does not take the cast types.
     */
    private static Object[] takenAsCast(final PackedClosure packed, final Object[] arguments) {
        ParameterTypes signature = new ParameterTypes(packed.getParameterTypes());
        if (!signature.isValidMethod(MetaClassHelper.convertToTypeArray(arguments))) return null;
        Object[] corrected = signature.correctArguments(arguments);
        MetaClassHelper.unwrap(corrected); // correctArguments unwraps only what meets a trailing array
        return corrected;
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
     * Whether this metaclass is that of a member of the {@link PackedClosure} adapter family.
     */
    private boolean isPackedFamily() {
        return theClass.getSuperclass() == PackedClosure.class;
    }

    /**
     * Drops the selection of a packed adapter's erased {@code doCall} for a call of {@code call} or
     * {@code doCall}, so the call goes to
     * {@link #invokeMethod(Class, Object, String, Object[], boolean, boolean)}, which decides by the
     * literal's signature. Anything else the selection finds, such as a category method, stands.
     */
    private static MetaMethod withoutErasedSelection(final String methodName, final MetaMethod method) {
        return (method != null && (CALL_METHOD.equals(methodName) || DO_CALL_METHOD.equals(methodName))
                && isPackedDoCall(method)) ? null : method;
    }

    /**
     * Whether a packed closure's literal takes the arguments of a call, as its generated closure
     * class's selection would: as they stand, or, for a single {@code List}, as its elements.
     */
    private static boolean takesCall(final PackedClosure packed, final Object[] arguments) {
        ParameterTypes signature = new ParameterTypes(packed.getParameterTypes());
        return signature.isValidMethod(arguments)
                || (arguments.length == 1 && arguments[0] instanceof List<?> list && signature.isValidMethod(list.toArray()));
    }

    /**
     * Whether this metaclass is that of {@link PackedClosure.Fixed1} or {@link PackedClosure.FixedN},
     * whose erased {@code doCall(Object)} and {@code doCall(Object...)} take a null, or no argument,
     * for every literal they serve.
     */
    private boolean isPackedForNull() {
        return theClass == PackedClosure.Fixed1.class || theClass == PackedClosure.FixedN.class;
    }

    /**
     * Drops the selection of a packed adapter's erased {@code doCall} for a call without arguments
     * or with a lone null. {@code Fixed1.doCall(Object)} takes no argument as an implicit null, and
     * it and {@code FixedN.doCall(Object...)} take a lone null, for every literal they serve. A
     * generated closure class declares {@code doCall} with the literal's own parameter types,
     * which may take neither: {@code { int i -> }()} and {@code { int i -> }(null)} are each a
     * {@code MissingMethodException} for this selection. Once the adapter's {@code doCall} runs, an
     * implicit null cannot be told from an explicit one. Selecting nothing sends the call to
     * {@link #invokeMethod(Class, Object, String, Object[], boolean, boolean)}, which decides by the
     * literal's signature. Anything else the selection finds, such as a category method, stands.
     */
    private MetaMethod withoutNullSelection(final String methodName, final boolean noneOrLoneNull, final MetaMethod method) {
        return (noneOrLoneNull && method != null && DO_CALL_METHOD.equals(methodName) && isPackedDoCall(method)) ? null : method;
    }

    /**
     * Wraps a meta method so single-list arguments are expanded before invocation.
     *
     * @param method the method to wrap
     * @return the transforming method, or {@code null} if the input method is {@code null}
     */
    protected MetaMethod createTransformMetaMethod(final MetaMethod method) {
        if (method == null) {
            return null;
        }

        return new TransformMetaMethod(method) {
            /** {@inheritDoc} */
            @Override
            public Object invoke(Object object, Object[] arguments) {
                Object firstArgument = arguments[0];
                List list = (List) firstArgument;
                arguments = list.toArray();
                return super.invoke(object, arguments);
            }
        };
    }

    /**
     * Determines whether the reflective access path can actually reach the given
     * property, treating a field of a strongly encapsulated declaring class as
     * absent at the point of use so the normal missing-member handling applies.
     * This is a use-site decision only: member <em>selection</em> (see
     * {@code getEffectiveGetMetaProperty}) and indy linkage stay unfiltered, so a
     * call-site {@code Lookup} with its own rights can still reach such a field.
     */
    private static boolean isReflectivelyAccessible(final MetaProperty mp) {
        return !(mp instanceof CachedField cf) || cf.canAccessViaReflection();
    }

    /**
     * Tries to find a callable property and make the call.
     */
    private Object invokePropertyOrMissing(final Class<?> sender, final Object object, final String methodName, final Object[] originalArguments, final boolean fromInsideClass, final boolean isCallToSuper) {
        MetaProperty metaProperty = getEffectiveGetMetaProperty(sender, object, methodName, isCallToSuper); // GROOVY-11762

        Object value = null;
        if (!(metaProperty instanceof ReadOnlyMetaProperty)) {
            if (isReflectivelyAccessible(metaProperty)) { // GROOVY-12314: unreachable field is absent
                value = metaProperty.getProperty(object);
            }
        } else if (object instanceof Map<?, ?> map) {
            value = map.get(methodName);
        } else if (object instanceof Script script) {
            value = script.getBinding().getVariables().get(methodName);
        }

        if (value instanceof Closure closure) {
            MetaClass metaClass = closure.getMetaClass();
            try {
                return metaClass.invokeMethod(closure.getClass(), closure, DO_CALL_METHOD, originalArguments, false, fromInsideClass);
            } catch (MissingMethodException mme) {
                // fall through -- "doCall" is not intrinsic to Closure
            }
        }

        if (value != null && !(value instanceof Map) && !methodName.equals(CALL_METHOD)) {
            try {
                MetaClass metaClass = ((MetaClassRegistryImpl) registry).getMetaClass(value);
                return metaClass.invokeMethod(value, CALL_METHOD, originalArguments); // delegate to call method of property value
            } catch (MissingMethodException mme) {
                // ignore
            }
        }

        return invokeMissingMethod(object, methodName, originalArguments, null, isCallToSuper);
    }

    private MetaClass lookupObjectMetaClass(Object object) {
        if (object instanceof GroovyObject groovyObject) {
            return groovyObject.getMetaClass();
        }
        Class<?> ownerClass = object.getClass();
        if (ownerClass == Class.class) {
            ownerClass = (Class<?>) object;
        }
        return registry.getMetaClass(ownerClass);
    }

    private static Object invokeMethodOnGroovyObject(String methodName, Object[] originalArguments, Object owner) {
        GroovyObject go = (GroovyObject) owner;
        return go.invokeMethod(methodName, originalArguments);
    }

    /**
     * Resolves a method and caches the selection for the supplied argument types.
     *
     * @param sender the calling class
     * @param methodName the method name
     * @param arguments the runtime arguments
     * @param isCallToSuper whether the dispatch originated from {@code super}
     * @return the selected meta method, or {@code null} if none matches
     */
    public MetaMethod getMethodWithCaching(final Class sender, final String methodName, final Object[] arguments, final boolean isCallToSuper) {
        MetaMethod method = selectMethodWithCaching(sender, methodName, arguments, isCallToSuper);
        if (!isPackedFamily()) return method;
        if (!isCallToSuper && hasCast(arguments)) return withoutErasedSelection(methodName, method);
        if (!isPackedForNull()) return method;
        return withoutNullSelection(methodName, arguments == null || arguments.length == 0 || arguments.length == 1 && arguments[0] == null, method);
    }

    private MetaMethod selectMethodWithCaching(final Class sender, final String methodName, final Object[] arguments, final boolean isCallToSuper) {
        if (!isCallToSuper && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            return getMethodWithoutCaching(sender, methodName, MetaClassHelper.convertToTypeArray(arguments), isCallToSuper);
        }
        var e = metaMethodIndex.getMethods(sender, methodName);
        if (e == null ? (sender == theClass && !sender.isEnum() && (sender.getModifiers() & Opcodes.ACC_ENUM) != 0) // GROOVY-9523: private
                      : (isCallToSuper && e.methodsForSuper == null)) { // allow "super.name()" to find DGM if class declares method "name"
            e = metaMethodIndex.getMethods(sender.getSuperclass(), methodName);
        }
        if (e == null && !isGroovyFunctor()) { // GROOVY-4322, GROOVY-11568
            e = metaMethodIndex.getMethods(theClass, methodName);
        }
        if (e == null) {
            return null;
        } else if (isCallToSuper) {
            return getSuperMethodWithCaching(arguments, e);
        } else {
            return getNormalMethodWithCaching(arguments, e);
        }
    }

    /**
     * Finds a private field of a superclass of {@code theClass} that the sender
     * may access as a nest-mate of the declaring class (JVMS 5.4.4), the way
     * statically compiled code accesses it. The view of the metaclass for a
     * subclass does not list private fields of its superclasses, so without
     * this a nested subclass, or another class of the nest, cannot reach one
     * dynamically. Consulted only when the sender's view has no such property.
     * <p>
     * The sender must be the calling class, not a class standing in for it.
     *
     * @param sender the calling class
     * @param name the field name
     * @param isStatic whether only a static field will do
     * @return the field, or {@code null} if there is none
     */
    public MetaProperty getNestmatePrivateField(final Class<?> sender, final String name, final boolean isStatic) {
        return getNestmatePrivateField(sender, name, isStatic, false);
    }

    private MetaProperty getNestmatePrivateField(final Class<?> sender, final String name, final boolean isStatic, final boolean ownMember) {
        if (sender == null || name == null || !hasNestmateSuperclass()) return null;
        for (Class<?> c = theClass.getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
            for (CachedField field : ReflectionCache.getCachedClass(c).getFields()) {
                if (field.isPrivate() && field.getName().equals(name) && (!isStatic || field.isStatic())) {
                    // check the caller only for a candidate: a miss is the common case
                    if (isNestmateAccessor(sender, c, ownMember)) return field;
                    break;
                }
            }
        }
        return null;
    }

    /**
     * Finds a private field of a superclass of {@code theClass} for an attribute
     * access, {@code x.@name}, by a nest-mate of the declaring class. See
     * {@link #getNestmatePrivateField(Class, String, boolean)}. An attribute
     * access names a field of the object itself and never one of an enclosing
     * instance, so an inner subclass reaches the field as well.
     * <p>
     * The sender must be the calling class, not a class standing in for it.
     *
     * @param sender the calling class
     * @param name the field name
     * @param isStatic whether only a static field will do
     * @return the field, or {@code null} if there is none
     * @since 7.0.0
     */
    public MetaProperty getNestmatePrivateAttribute(final Class<?> sender, final String name, final boolean isStatic) {
        return getNestmatePrivateField(sender, name, isStatic, true);
    }

    /**
     * Finds a private field of a superclass of {@code theClass}, or failing that
     * its private accessors, for a property access on a receiver other than
     * {@code this} by a nest-mate of the declaring class, where the class of the
     * receiver has no such property itself. An inner subclass looks a name that
     * it lacks up on its enclosing instance, but only for itself: a property of
     * another object is that object's own. See
     * {@link #getNestmatePrivateProperty(Class, String, boolean)}.
     * <p>
     * The sender must be the calling class, not a class standing in for it.
     *
     * @param sender the calling class
     * @param name the property name
     * @return the field, or a property of the accessors, or {@code null} if there is none
     * @since 7.0.0
     */
    public MetaProperty getNestmatePrivatePropertyOfOtherObject(final Class<?> sender, final String name) {
        if (sender == null || name == null || !hasNestmateSuperclass()
                || lookupMetaProperty(sender, name, false, false) != null) {
            return null;
        }
        return getNestmatePrivateProperty(sender, name, false, true);
    }

    /**
     * Finds a private field of a superclass of {@code theClass}, or failing that
     * its private getter and setter for the given property name, that the sender
     * may use as a nest-mate of the declaring class. See
     * {@link #getNestmatePrivateField(Class, String, boolean)}.
     * <p>
     * The sender must be the calling class, not a class standing in for it.
     *
     * @param sender the calling class
     * @param name the property name
     * @param isStatic whether only a static member will do
     * @return the field, or a property of the accessors, or {@code null} if there is none
     * @since 7.0.0
     */
    public MetaProperty getNestmatePrivateProperty(final Class<?> sender, final String name, final boolean isStatic) {
        return getNestmatePrivateProperty(sender, name, isStatic, false);
    }

    private MetaProperty getNestmatePrivateProperty(final Class<?> sender, final String name, final boolean isStatic, final boolean viaSuper) {
        MetaProperty field = getNestmatePrivateField(sender, name, isStatic, viaSuper);
        if (field != null || sender == null || name == null || name.isEmpty() || !hasNestmateSuperclass()) return field;
        String suffix = BeanUtils.capitalize(name);
        for (Class<?> c = theClass.getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
            CachedMethod getter = null, setter = null;
            for (CachedMethod method : ReflectionCache.getCachedClass(c).getMethods()) {
                if (!method.isPrivate() || (isStatic && !method.isStatic())) continue;
                String methodName = method.getName();
                int parameters = method.getParameterTypes().length;
                if (parameters == 0 && (methodName.equals("get" + suffix)
                        || (methodName.equals("is" + suffix) && method.getReturnType() == boolean.class))) {
                    getter = method;
                } else if (parameters == 1 && methodName.equals("set" + suffix)) {
                    setter = method;
                }
            }
            // check the caller only for a candidate: a miss is the common case
            if ((getter != null || setter != null) && isNestmateAccessor(sender, c, viaSuper)) {
                Class<?> type = getter != null ? getter.getReturnType() : setter.getParameterTypes()[0].getTheClass();
                return new MetaBeanProperty(name, type, getter, setter);
            }
        }
        return null;
    }

    /**
     * Determines if code of the sender, a class of the nest of {@code declaringClass},
     * reaches a private member of that superclass on an instance of {@code theClass}:
     * the sender, or the class enclosing a closure, must be a subclass of the
     * declaring class and the receiver an instance of it (a private member is not
     * inherited, so a nest-mate outside the hierarchy does not reach through the
     * receiver -- GROOVY-10198), and the sender must not be an inner class whose
     * chain of enclosing instances leads to the declaring class, which instead
     * reaches the member of the enclosing instance (GROOVY-12533).
     */
    private volatile Boolean hasNestmateSuperclass;

    /**
     * Determines once whether a superclass of {@code theClass} shares a nest with
     * a class between it and {@code theClass}; only then can a nest-mate reach a
     * private member of that superclass through an instance of {@code theClass}.
     * Keeps the common miss path to a field read.
     */
    private boolean hasNestmateSuperclass() {
        Boolean result = hasNestmateSuperclass;
        if (result == null) {
            result = Boolean.FALSE;
            outer:
            for (Class<?> c = theClass.getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Class<?> k = theClass; k != c; k = k.getSuperclass()) {
                    if (k.isNestmateOf(c)) { result = Boolean.TRUE; break outer; }
                }
            }
            hasNestmateSuperclass = result;
        }
        return result;
    }

    private boolean isNestmateAccessor(final Class<?> sender, final Class<?> declaringClass, final boolean viaSuper) {
        Class<?> caller = GeneratedClosure.class.isAssignableFrom(sender) ? getNonClosureOuter(sender) : sender;
        if (caller == null || caller == declaringClass || !declaringClass.isAssignableFrom(caller)
                || !caller.isAssignableFrom(theClass) || !caller.isNestmateOf(declaringClass)) {
            return false;
        }
        if (viaSuper) return true; // super names the member of the superclass, never one of an enclosing instance
        for (Class<?> c = caller; c != declaringClass; ) {
            c = ENCLOSING_INSTANCE_CLASS.get(c);
            if (c == void.class) return true; // no enclosing instance to resolve to
        }
        return false;
    }

    /**
     * The class whose instance encloses the instances of a class, or {@code void}
     * for a class that has no enclosing instance: a top-level or static nested
     * class, an enum constant body, or an anonymous class made in a static
     * context. Such a class has no {@code this$0} field. An anonymous class made
     * in a closure has the closure as its {@code this$0}, and then goes by the
     * method that the outermost closure was written in.
     */
    private static final ClassValue<Class<?>> ENCLOSING_INSTANCE_CLASS = new ClassValue<>() {
        @Override
        protected Class<?> computeValue(final Class<?> type) {
            Class<?> enclosing = type.getEnclosingClass();
            if (enclosing == null || (type.getModifiers() & Opcodes.ACC_STATIC) != 0) return void.class;
            Class<?> c = type;
            if (!Closure.class.isAssignableFrom(c)) {
                Class<?> outerThis = null;
                for (Field field : c.getDeclaredFields()) {
                    if (field.getName().equals("this$0")) outerThis = field.getType();
                }
                if (outerThis == null) return void.class;
                if (!Closure.class.isAssignableFrom(outerThis)) return enclosing;
                c = enclosing; // the closure the class was made in
            }
            while (c.getEnclosingClass() != null && Closure.class.isAssignableFrom(c.getEnclosingClass())) {
                c = c.getEnclosingClass(); // the outermost closure
            }
            Method method = c.getEnclosingMethod();
            boolean staticContext = (method != null) ? (method.getModifiers() & Opcodes.ACC_STATIC) != 0
                    : c.getEnclosingConstructor() == null && c.getName().contains("__clinit__");
            return staticContext || c.getEnclosingClass() == null ? void.class : c.getEnclosingClass();
        }
    };

    /**
     * Finds a private method of a superclass of {@code theClass} that the
     * sender may call as a nest-mate of the declaring class. See
     * {@link #getNestmatePrivateField(Class, String, boolean)}.
     * <p>
     * The sender must be the calling class, not a class standing in for it.
     *
     * @param sender the calling class
     * @param name the method name
     * @param arguments the arguments of the call
     * @return the method, or {@code null} if there is none
     */
    public MetaMethod getNestmatePrivateMethod(final Class<?> sender, final String name, final Object[] arguments) {
        return getNestmatePrivateMethod(sender, name, arguments, false);
    }

    private MetaMethod getNestmatePrivateMethod(final Class<?> sender, final String name, final Object[] arguments, final boolean viaSuper) {
        if (sender == null || name == null) return null;
        MetaMethod ofInterface = getPrivateMethodOfCallingInterface(sender, name, arguments);
        if (ofInterface != null || !hasNestmateSuperclass()) return ofInterface;
        for (Class<?> c = theClass.getSuperclass(); c != null && c != Object.class; c = c.getSuperclass()) {
            FastArray candidates = null;
            for (CachedMethod method : ReflectionCache.getCachedClass(c).getMethods()) {
                if (method.isPrivate() && method.getName().equals(name)) {
                    if (candidates == null) candidates = new FastArray(2);
                    candidates.add(method);
                }
            }
            // check the caller only for candidates: a miss is the common case
            if (candidates != null && isNestmateAccessor(sender, c, viaSuper)) {
                Object chosen = chooseMethod(name, candidates, MetaClassHelper.convertToTypeArray(arguments));
                if (chosen != null) return (MetaMethod) chosen;
            }
        }
        return null;
    }

    /**
     * Finds a private or static method of the interface whose code makes the
     * call, a default method or a closure in one, on an object of a class that
     * implements it. A private method of an interface is called only from the
     * interface itself, and a static one is not inherited by the classes that
     * implement it (JLS 9.4, 8.4.8), so the metaclass of the implementing
     * class lists neither.
     */
    private MetaMethod getPrivateMethodOfCallingInterface(final Class<?> sender, final String name, final Object[] arguments) {
        Class<?> caller = GeneratedClosure.class.isAssignableFrom(sender) ? getNonClosureOuter(sender) : sender;
        if (caller == null || !caller.isInterface() || !caller.isAssignableFrom(theClass)) return null;
        FastArray candidates = null;
        for (CachedMethod method : ReflectionCache.getCachedClass(caller).getMethods()) {
            if ((method.isPrivate() || method.isStatic()) && method.getName().equals(name)
                    && method.getDeclaringClass().getTheClass() == caller) {
                if (candidates == null) candidates = new FastArray(2);
                candidates.add(method);
            }
        }
        return candidates == null ? null : (MetaMethod) chooseMethod(name, candidates, MetaClassHelper.convertToTypeArray(arguments));
    }

    private static boolean sameClasses(final Class[] params, final Class[] arguments) {
        // we do here a null check because the params field might not have been set yet
        if (params == null || params.length != arguments.length)
            return false;

        for (int i = params.length - 1; i >= 0; i -= 1) {
            Object arg = arguments[i];
            if (arg != null) {
                if (params[i] != arguments[i]) return false;
            } else {
                return false;
            }
        }

        return true;
    }

    /**
     * Selects a method using pre-converted parameter types and the call-site
     * style method cache (keyed by {@code Class[]}).
     * <p>
     * Prefer {@link #getMethodWithCaching(Class, String, Object[], boolean)}
     * when only runtime argument values are available. This overload exists so
     * optional runtime modules (e.g. classic call-site dispatch) can share the
     * same selection path without depending on package-private state.
     *
     * @param sender the class whose meta-method index is consulted
     * @param methodName the method name
     * @param params the argument types (must not be {@code null})
     * @return the selected meta method, or {@code null} if none matches
     * @since 6.0.0
     */
    public MetaMethod getMethodWithCaching(final Class sender, final String methodName, final Class<?>[] params) {
        MetaMethod method = selectMethodWithCaching(sender, methodName, params);
        // classic call sites select by these classes, where a cast argument's is its cast type,
        // which nothing tells from a value's own class
        return isPackedFamily() ? withoutErasedSelection(methodName, method) : method;
    }

    private MetaMethod selectMethodWithCaching(final Class sender, final String methodName, final Class<?>[] params) {
        if (GroovyCategorySupport.hasCategoryInCurrentThread())
            return getMethodWithoutCaching(sender, methodName, params, false);

        MetaMethodIndex.Cache e = metaMethodIndex.getMethods(sender, methodName);
        if (e == null || e.methods == null)
            return null;

        MetaMethodIndex.MetaMethodCache cacheEntry = e.cachedMethod;
        if (cacheEntry != null && (sameClasses(cacheEntry.params, params))) {
            return cacheEntry.method;
        }

        cacheEntry = e.cachedMethod = new MetaMethodIndex.MetaMethodCache(params, (MetaMethod) chooseMethod(e.name, e.methods, params));

        return cacheEntry.method;
    }

    /**
     * Selects a constructor matching the given parameter types.
     *
     * @param argTypes the constructor argument types
     * @return the matching cached constructor, or {@code null}
     * @since 6.0.0
     */
    public CachedConstructor chooseConstructor(final Class<?>[] argTypes) {
        return (CachedConstructor) chooseMethod(CONSTRUCTOR_NAME, constructors, argTypes);
    }

    /**
     * Selects a no-arg (or outer-instance) constructor used for named-argument
     * construction, after a direct map-style match has already failed.
     *
     * @param argTypes the original argument types including the trailing map
     * @param args the original arguments including the trailing map
     * @return the matching constructor as a {@link CachedConstructor}, or
     *         another {@link ParameterTypes} result from method selection
     * @since 6.0.0
     */
    public Object chooseNamedArgCompatibleConstructor(final Class<?>[] argTypes, final Object[] args) {
        return retrieveNamedArgCompatibleConstructor(argTypes, args);
    }

    private MetaMethod getSuperMethodWithCaching(final Object[] arguments, final MetaMethodIndex.Cache e) {
        if (e.methodsForSuper == null)
            return null;

        MetaMethodIndex.MetaMethodCache cacheEntry = e.cachedMethodForSuper;

        if (cacheEntry != null && cacheEntry.method != null
                && MetaClassHelper.sameClasses(cacheEntry.params, arguments, e.methodsForSuper instanceof MetaMethod)) {
            return cacheEntry.method;
        }

        Class<?>[] types = MetaClassHelper.convertToTypeArray(arguments);
        MetaMethod method = (MetaMethod) chooseMethod(e.name, e.methodsForSuper, types);
        cacheEntry = e.cachedMethodForSuper = new MetaMethodIndex.MetaMethodCache(types, method == null || method.isAbstract() ? null : method);

        return cacheEntry.method;
    }

    private MetaMethod getNormalMethodWithCaching(final Object[] arguments, final MetaMethodIndex.Cache e) {
        if (e.methods == null)
            return null;

        MetaMethodIndex.MetaMethodCache cacheEntry = e.cachedMethod;

        if (cacheEntry != null && cacheEntry.method != null
                && MetaClassHelper.sameClasses(cacheEntry.params, arguments, e.methods instanceof MetaMethod)) {
            return cacheEntry.method;
        }

        Class<?>[] types = MetaClassHelper.convertToTypeArray(arguments);
        if (MetaClassHelper.dependsOnMethodClosureArity(e.methods, types, arguments)) {
            return (MetaMethod) chooseMethod(e.name, e.methods, types, arguments); // not cached: depends on the arguments
        }
        MetaMethod method = (MetaMethod) chooseMethod(e.name, e.methods, types);
        cacheEntry = e.cachedMethod = new MetaMethodIndex.MetaMethodCache(types, method);

        return cacheEntry.method;
    }

    /**
     * Resolves a constructor by parameter types.
     *
     * @param arguments the constructor parameter types
     * @return the matching constructor, or {@code null} if none matches
     */
    public Constructor retrieveConstructor(Class[] arguments) {
        CachedConstructor constructor = (CachedConstructor) chooseMethod(CONSTRUCTOR_NAME, constructors, arguments);
        if (constructor != null) {
            return constructor.getCachedConstructor();
        }
        return null;
    }

    /**
     * Resolves a method without populating the method cache.
     *
     * @param sender the calling class
     * @param methodName the method name
     * @param arguments the parameter types
     * @param isCallToSuper whether the dispatch originated from {@code super}
     * @return the selected meta method, or {@code null} if none matches
     */
    public MetaMethod getMethodWithoutCaching(Class sender, String methodName, Class[] arguments, boolean isCallToSuper) {
        MetaMethod method = null;
        Object methods = getMethods(sender, methodName, isCallToSuper);
        if (methods != null) {
            method = (MetaMethod) chooseMethod(methodName, methods, arguments);
        }
        return method;
    }

    /**
     * Resolves a static method and caches the selection when possible.
     *
     * @param methodName the method name
     * @param arguments the runtime arguments
     * @return the selected static meta method, or {@code null} if none matches
     */
    public MetaMethod retrieveStaticMethod(final String methodName, final Object[] arguments) {
        MetaMethodIndex.Cache e = metaMethodIndex.getMethods(theClass, methodName);
        if (e != null) {
            MetaMethodIndex.MetaMethodCache cacheEntry = e.cachedStaticMethod;

            if (cacheEntry != null && MetaClassHelper.sameClasses(cacheEntry.params, arguments, e.staticMethods instanceof MetaMethod)) {
                return cacheEntry.method;
            }

            Class<?>[] classes = MetaClassHelper.convertToTypeArray(arguments);
            Object statics = getStaticMethods(theClass, methodName);
            if (MetaClassHelper.dependsOnMethodClosureArity(statics, classes, arguments)) {
                MetaMethod method = (MetaMethod) chooseMethod(methodName, statics, classes, arguments); // not cached
                return method != null ? method : pickStaticMethod(methodName, classes);
            }
            cacheEntry = new MetaMethodIndex.MetaMethodCache(classes, pickStaticMethod(methodName, classes));

            e.cachedStaticMethod = cacheEntry;

            return cacheEntry.method;
        }

        return pickStaticMethod(methodName, MetaClassHelper.convertToTypeArray(arguments));
    }

    /** {@inheritDoc} */
    @Override
    public Object invokeStaticMethod(final Object object, final String methodName, final Object[] arguments) {
        checkInitalised();

        {
            var sender = object instanceof Class ? (Class<?>) object : object.getClass();
            if (sender != theClass) { MetaClass mc = registry.getMetaClass(sender);
                return mc.invokeStaticMethod(sender, methodName, arguments);
            }
            if (sender == Class.class) {
                return invokeMethod(object, methodName, arguments);
            }
        }

        Object[] nonNullArguments = arguments != null ? arguments.clone() : EMPTY_ARGUMENTS;

        // let's try to use the cache to find the method
        MetaMethod method = retrieveStaticMethod(methodName, nonNullArguments);
        if (method != null) {
            MetaClassHelper.unwrap(nonNullArguments);
            return method.doMethodInvoke(object, nonNullArguments);
        }

        Class<?>[] argumentTypes = MetaClassHelper.convertToTypeArray(nonNullArguments);
        MetaClassHelper.unwrap(nonNullArguments);

        for (var superClass = theClass.getSuperclass(); superClass != null; superClass = superClass.getSuperclass()) {
            MetaClass mc = registry.getMetaClass(superClass);
            method = mc.getStaticMetaMethod(methodName, argumentTypes);
            if (method != null) return method.doMethodInvoke(object, nonNullArguments);
        }

        Object propertyValue = null; // GROOVY-3284, GROOVY-3422, GROOVY-9779
        try {
            propertyValue = getProperty(theClass, theClass, methodName, false, false);
        } catch (MissingPropertyException ignore) {
        }
        if (propertyValue != null) {
            if (propertyValue instanceof Closure closure) {
                return closure.getMetaClass().invokeMethod(theClass, closure, DO_CALL_METHOD, arguments, false, false);
            } else {
                return registry.getMetaClass(propertyValue.getClass()).invokeMethod(propertyValue, CALL_METHOD, arguments);
            }
        }

        try {
            return invokeStaticMissingMethod(theClass, methodName, nonNullArguments);
        } catch (MissingMethodException missing) {
            if (isGroovyObject()) { // GROOVY-11823, et al.
                var outerClass = getNonClosureOuter(theClass);
                if (outerClass != null && object instanceof Class) {
                    MetaClass omc = registry.getMetaClass(outerClass);
                    try {
                        return omc.invokeStaticMethod(outerClass, methodName, arguments);
                    } catch (MissingMethodException mme) {
                        missing.addSuppressed(mme);
                    }
                }
            }
            throw missing;
        }
    }

    private Object invokeStaticMissingMethod(final Class<?> sender, final String methodName, final Object[] arguments) {
        MetaMethod metaMethod = getStaticMetaMethod(STATIC_METHOD_MISSING, METHOD_MISSING_ARGS);
        if (metaMethod != null) {
            return metaMethod.invoke(sender, new Object[]{methodName, arguments});
        }
        throw new MissingMethodExceptionNoStack(methodName, sender, arguments, true);
    }

    private MetaMethod pickStaticMethod(final String methodName, final Class<?>[] argumentTypes) throws MethodSelectionException {
        MetaMethod method = null;
        MethodSelectionException mse = null;
        Object methods = getStaticMethods(theClass, methodName);

        if (!(methods instanceof FastArray) || !((FastArray) methods).isEmpty()) {
            try {
                method = (MetaMethod) chooseMethod(methodName, methods, argumentTypes);
            } catch (MethodSelectionException msex) {
                mse = msex;
            }
        }
        if (method == null && theClass != Class.class) {
            MetaClass cmc = registry.getMetaClass(Class.class);
            method = cmc.pickMethod(methodName, argumentTypes);
        }
        if (method == null) {
            method = (MetaMethod) chooseMethod(methodName, methods, argumentTypes);
        }

        if (method == null && mse != null) {
            throw mse;
        } else {
            return method;
        }
    }

    /** {@inheritDoc} */
    @Override
    public Object invokeConstructor(Object[] arguments) {
        return invokeConstructor(theClass, arguments);
    }

    /** {@inheritDoc} */
    @Override
    public int selectConstructorAndTransformArguments(int numberOfConstructors, Object[] arguments) {
        if (numberOfConstructors == -1) {
            return selectConstructorAndTransformArguments1(arguments);
        }
        // falling back to pre 2.1.9 selection algorithm
        // in practice this branch will only be reached if the class calling this code is a Groovy class
        // compiled with an earlier version of the Groovy compiler
        return selectConstructorAndTransformArguments0(numberOfConstructors, arguments);
    }

    private int selectConstructorAndTransformArguments0(final int numberOfConstructors, Object[] arguments) {
        //TODO: that is just a quick prototype, not the real thing!
        if (numberOfConstructors != constructors.size()) {
            throw new IncompatibleClassChangeError("the number of constructors during runtime and compile time for " +
                    this.theClass.getName() + " do not match. Expected " + numberOfConstructors + " but got " + constructors.size());
        }

        CachedConstructor constructor = createCachedConstructor(arguments);
        List<CachedConstructor> list = new ArrayList(constructors.toList());
        list.sort((Comparator<CachedConstructor>) (cc0, cc1) -> {
            String descriptor0 = BytecodeHelper.getMethodDescriptor(Void.TYPE, cc0.getNativeParameterTypes());
            String descriptor1 = BytecodeHelper.getMethodDescriptor(Void.TYPE, cc1.getNativeParameterTypes());
            return descriptor0.compareTo(descriptor1);
        });
        int found = -1;
        for (int i = 0, n = list.size(); i < n; i++) {
            if (list.get(i) != constructor) continue;
            found = i;
            break;
        }
        // NOTE: must be changed to "1 |" if constructor was vargs
        return (found << 8);
    }

    private CachedConstructor createCachedConstructor(Object[] arguments) {
        if (arguments == null) arguments = EMPTY_ARGUMENTS;
        Class[] argClasses = MetaClassHelper.convertToTypeArray(arguments);
        MetaClassHelper.unwrap(arguments);
        CachedConstructor constructor = (CachedConstructor) chooseMethod(CONSTRUCTOR_NAME, constructors, argClasses);
        if (constructor != null) {
            return constructor;
        }
        throw new GroovyRuntimeException(
            "Could not find matching constructor for: "
                + theClass.getName()
                + "(" + FormatHelper.toTypeString(arguments) + ")");
    }

    /**
     * Constructor selection algorithm for Groovy 2.1.9+.
     * This selection algorithm was introduced as a workaround for GROOVY-6080. Instead of generating an index between
     * 0 and N where N is the number of super constructors at the time the class is compiled, this algorithm uses
     * a hash of the constructor descriptor instead.
     * <p>
     * This has the advantage of letting the super class add new constructors while being binary compatible. But there
     * are still problems with this approach:
     * <ul>
     *     <li>There's a risk of hash collision, even if it's very low (two constructors of the same class must have the same hash)</li>
     *     <li>If the super class adds a new constructor which takes as an argument a superclass of an existing constructor parameter and
     *     that this new constructor is selected at runtime, it would not find it.</li>
     * </ul>
     * <p>
     * Hopefully in the last case, the error message is much nicer now since it explains that it's a binary incompatible change.
     *
     * @param arguments the actual constructor call arguments
     * @return a hash used to identify the constructor to be called
     * @since 2.1.9
     */
    private int selectConstructorAndTransformArguments1(Object[] arguments) {
        CachedConstructor constructor = createCachedConstructor(arguments);
        final String methodDescriptor = BytecodeHelper.getMethodDescriptor(Void.TYPE, constructor.getNativeParameterTypes());
        // keeping 3 bits for additional information such as vargs
        return BytecodeHelper.hashCode(methodDescriptor);
    }

    /**
     * checks if the initialisation of the class id complete.
     * This method should be called as a form of assert, it is no
     * way to test if there is still initialisation work to be done.
     * Such logic must be implemented in a different way.
     *
     * @throws IllegalStateException if the initialisation is incomplete yet
     */
    protected void checkInitalised() {
        if (!isInitialized())
            throw new IllegalStateException(
                    "initialize must be called for meta " +
                            "class of " + theClass +
                            "(" + this.getClass() + ") " +
                            "to complete initialisation process " +
                            "before any invocation or field/property " +
                            "access can be done");
    }

    /**
     * This is a helper class which is used only by indy. It is for internal use.
     *
     * @since 2.1.0
     */
    @Internal
    public static final class MetaConstructor extends MetaMethod {
        private final CachedConstructor cc;
        private final boolean beanConstructor;

        private MetaConstructor(CachedConstructor cc, boolean bean) {
            super(cc.getNativeParameterTypes());
            this.setParametersTypes(cc.getParameterTypes());
            this.cc = cc;
            this.beanConstructor = bean;
        }

        /** {@inheritDoc} */
        @Override
        public int getModifiers() {
            return cc.getModifiers();
        }

        /** {@inheritDoc} */
        @Override
        public String getName() {
            return CONSTRUCTOR_NAME;
        }

        /** {@inheritDoc} */
        @Override
        public Class getReturnType() {
            return cc.getCachedClass().getTheClass();
        }

        /** {@inheritDoc} */
        @Override
        public CachedClass getDeclaringClass() {
            return cc.getCachedClass();
        }

        /** {@inheritDoc} */
        @Override
        public Object invoke(Object object, Object[] arguments) {
            return cc.doConstructorInvoke(arguments);
        }

        /**
         * Returns the cached constructor wrapped by this meta constructor.
         *
         * @return the cached constructor
         */
        public CachedConstructor getCachedConstrcutor() {
            return cc;
        }

        /**
         * Indicates whether this constructor performs Groovy bean-style map population.
         *
         * @return {@code true} for bean constructors
         */
        public boolean isBeanConstructor() {
            return beanConstructor;
        }
    }

    /**
     * This is a helper method which is used only by indy. It is for internal use.
     *
     * @since 2.1.0
     */
    @Internal
    public MetaMethod retrieveConstructor(Object[] arguments) {
        checkInitalised();
        if (arguments == null) arguments = EMPTY_ARGUMENTS;
        Class[] argTypes = MetaClassHelper.convertToTypeArray(arguments);
        MetaClassHelper.unwrap(arguments);
        Object res = chooseMethod(CONSTRUCTOR_NAME, constructors, argTypes);
        if (res instanceof MetaMethod) return (MetaMethod) res;
        CachedConstructor constructor = (CachedConstructor) res;
        if (constructor != null) return new MetaConstructor(constructor, false);
        // handle named args on class or inner class (one level only for now)
        if ((arguments.length == 1 && arguments[0] instanceof Map) ||
                (arguments.length == 2 && arguments[1] instanceof Map &&
                        theClass.getEnclosingClass() != null &&
                        theClass.getEnclosingClass().isAssignableFrom(argTypes[0]))) {
            res = retrieveNamedArgCompatibleConstructor(argTypes, arguments);
        }
        if (res instanceof MetaMethod) return (MetaMethod) res;
        constructor = (CachedConstructor) res;
        if (constructor != null) return new MetaConstructor(constructor, true);

        return null;
    }

    private Object retrieveNamedArgCompatibleConstructor(Class[] origArgTypes, Object[] origArgs) {
        // if we get here Map variant already not found so allow for no-arg plus setters
        Class[] argTypes = Arrays.copyOf(origArgTypes, origArgTypes.length - 1);
        Object[] args = Arrays.copyOf(origArgs, origArgs.length - 1);
        Object res = chooseMethod(CONSTRUCTOR_NAME, constructors, argTypes);
        // chooseMethod allows fuzzy matching implicit null case but we don't want that here
        // code here handles inner class case but we currently don't do fuzzy matching for inner classes
        if (res instanceof ParameterTypes && ((ParameterTypes) res).getParameterTypes().length == origArgTypes.length) {
            String prettyOrigArgs = FormatHelper.toTypeString(origArgs);
            if (prettyOrigArgs.endsWith("LinkedHashMap")) {
                prettyOrigArgs = prettyOrigArgs.replaceFirst("LinkedHashMap$", "Map");
            }
            throw new GroovyRuntimeException(
                    "Could not find named-arg compatible constructor. Expecting one of:\n"
                            + theClass.getName() + "(" + prettyOrigArgs + ")\n"
                            + theClass.getName() + "(" + FormatHelper.toTypeString(args) + ")"
            );
        }
        return res;
    }

    private Object invokeConstructor(Class at, Object[] arguments) {
        checkInitalised();
        if (arguments == null) arguments = EMPTY_ARGUMENTS;
        Class[] argTypes = MetaClassHelper.convertToTypeArray(arguments);
        MetaClassHelper.unwrap(arguments);
        CachedConstructor constructor = (CachedConstructor) chooseMethod(CONSTRUCTOR_NAME, constructors, argTypes);
        if (constructor != null) {
            return constructor.doConstructorInvoke(arguments);
        }
        // handle named args on class or inner class (one level only for now)
        if ((arguments.length == 1 && arguments[0] instanceof Map) ||
                (arguments.length == 2 && arguments[1] instanceof Map &&
                        theClass.getEnclosingClass() != null &&
                        theClass.getEnclosingClass().isAssignableFrom(argTypes[0]))) {
            constructor = (CachedConstructor)  retrieveNamedArgCompatibleConstructor(argTypes, arguments);
            if (constructor != null) {
                Object[] args = Arrays.copyOf(arguments, arguments.length - 1);
                Object bean = constructor.doConstructorInvoke(args);
                setProperties(bean, ((Map) arguments[arguments.length - 1]));
                return bean;
            }
        }

        throw new GroovyRuntimeException(
                "Could not find matching constructor for: "
                        + theClass.getName()
                        + "(" + FormatHelper.toTypeString(arguments) + ")");
    }

    /**
     * Sets a number of bean properties from the given Map where the keys are
     * the String names of properties and the values are the values of the
     * properties to set
     */
    public void setProperties(Object bean, Map map) {
        checkInitalised();
        for (Object o : map.entrySet()) {
            Map.Entry entry = (Map.Entry) o;
            String key = entry.getKey().toString();

            Object value = entry.getValue();
            setProperty(bean, key, value);
        }
    }

    /** {@inheritDoc} */
    @Override
    public Object getProperty(final Class sender, final Object object, final String name, final boolean useSuper, final boolean fromInsideClass) {

        //----------------------------------------------------------------------
        // handling of static
        //----------------------------------------------------------------------
        boolean isStatic = (theClass != Class.class && object instanceof Class);
        if (isStatic && object != theClass) {
            MetaClass mc = registry.getMetaClass((Class<?>) object);
            return mc.getProperty(sender, object, name, useSuper, false);
        }

        checkInitalised();

        //----------------------------------------------------------------------
        // getter
        //----------------------------------------------------------------------
        Tuple2<MetaMethod, MetaProperty> methodAndProperty = createMetaMethodAndMetaProperty(sender, name, useSuper, isStatic, fromInsideClass);
        MetaMethod method = methodAndProperty.getV1();
        MetaProperty prop = methodAndProperty.getV2();

        if (method == null || isSpecialProperty(name) || isVisibleProperty(prop, method, sender)) {
            //------------------------------------------------------------------
            // public field
            //------------------------------------------------------------------
            if (prop != null && prop.isPublic()) {
                try {
                    return prop.getProperty(object);
                } catch (GroovyRuntimeException e) {
                    // can't access the field directly but there may be a getter
                    prop = null;
                }
            }

            //------------------------------------------------------------------
            // java.util.Map get method
            //------------------------------------------------------------------
            if (isMap && !isStatic) {
                return ((Map<?,?>) object).get(name);
            }

            //------------------------------------------------------------------
            // non-public field
            //------------------------------------------------------------------
            if (prop != null) {
                try {
                    return prop.getProperty(object);
                } catch (GroovyRuntimeException e) {
                }
            }
        }

        //----------------------------------------------------------------------
        // java.util.Map get method before non-public getter -- see GROOVY-11367
        //----------------------------------------------------------------------
        if (isMap && !isStatic && !method.isPublic()) {
            return ((Map<?,?>) object).get(name);
        }

        //----------------------------------------------------------------------
        // propertyMissing (via category) or generic get method
        //----------------------------------------------------------------------
        Object[] arguments = EMPTY_ARGUMENTS;
        if (method == null && !useSuper && !isStatic && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            // check for propertyMissing provided through a category; TODO:should this have lower precedence?
            method = getCategoryMethodGetter(theClass, PROPERTY_MISSING, true);
            if (method == null) {
                // check for a generic get method provided through a category
                method = getCategoryMethodGetter(theClass, "get", true);
            }
            if (method != null) arguments = new Object[]{name};
        }
        if (method == null && genericGetMethod != null && (genericGetMethod.isStatic() || !isStatic)) {
            arguments = new Object[]{name};
            method = genericGetMethod;
        }

        if (method != null) {
            //------------------------------------------------------------------
            // executing the method
            //------------------------------------------------------------------
            MetaMethod metaMethod = VM_PLUGIN.transformMetaMethod(this, method);
            return metaMethod.doMethodInvoke(object, arguments);
        }

        //------------------------------------------------------------------
        // special cases -- maybe these cases should be special MetaClasses!
        //------------------------------------------------------------------
        if (isStatic) {
            return getClassProperty(sender, (Class<?>) object, name);
        }
        if (object instanceof Collection) {
            return DefaultGroovyMethods.getAt((Collection<?>) object, name);
        }
        if (object instanceof Object[]) {
            return DefaultGroovyMethods.getAt(Arrays.asList((Object[]) object), name);
        }
        if (listeners.get(name) != null) {
            // TODO: one day we could try return the previously registered Closure listener for easy removal
            return null;
        }

        //----------------------------------------------------------------------
        // missing property protocol
        //----------------------------------------------------------------------
        try {
            return invokeMissingProperty(object, name, null, true);
        } catch (MissingPropertyException mpe) {
            return getOuterProperty(sender, object, name, mpe);
        }
    }

    private Object getClassProperty(final Class<?> sender, final Class<?> receiver, final String name) throws MissingPropertyException {
        try {
            MetaClass cmc = registry.getMetaClass(Class.class);
            return cmc.getProperty(Class.class, receiver, name, false, false);
        } catch (MissingPropertyException ignored) {
        }

        try {
            // try $static_propertyMissing / throw MissingPropertyException
            return invokeStaticMissingProperty(receiver, name, null, true);
        } catch (MissingPropertyException missing) {
            if (isGroovyObject()) { // GROOVY-11823, et al.
                var outerClass = getNonClosureOuter(theClass);
                if (outerClass != null && sender.isNestmateOf(outerClass)) {
                    try {
                        MetaClass omc = registry.getMetaClass(outerClass);
                        return omc.getProperty(sender, outerClass, name, false, false);
                    } catch (MissingPropertyException mpe) {
                        missing.addSuppressed(mpe);
                    }
                }
            }
            throw missing;
        }
    }

    private Object getOuterProperty(Class<?> sender, final Object object, final String name, final MissingPropertyException mpe) {
        sender = getNonClosureSender(sender); // GROOVY-12627
        if ((sender == theClass || sender.isInterface()) ? isGroovyObject() : GroovyObject.class.isAssignableFrom(sender)) {
            var outerClass = getNonClosureOuter(sender); // check outer class nesting of call site
            if (outerClass != null && (sender == theClass || sender.isAssignableFrom(theClass))) {
                MetaClass omc = registry.getMetaClass(outerClass);
                Object target = getOuterReference(sender, object);
                try {
                    return omc.getProperty(outerClass, target, name, false, false);
                } catch (MissingPropertyException e) {
                    mpe.addSuppressed(e);
                }
            }
        }
        throw mpe;
    }

    /**
     * Returns the effective readable meta property for a property access.
     *
     * @param sender the calling class
     * @param object the receiver object or class
     * @param name the property name
     * @param useSuper whether the lookup should start at the super class
     * @return the effective readable meta property
     */
    public MetaProperty getEffectiveGetMetaProperty(final Class sender, final Object object, final String name, final boolean useSuper) {
        return getEffectiveGetMetaProperty(sender, object, name, useSuper, false);
    }

    /**
     * Returns the effective readable meta property for a property access.
     *
     * @param sender the calling class
     * @param object the receiver object or class
     * @param name the property name
     * @param useSuper whether the lookup should start at the super class
     * @param callerKnown whether {@code sender} is the class that makes the access, and not
     *        the receiver's class standing in for an unknown caller
     * @return the effective readable meta property
     * @since 7.0.0
     */
    public MetaProperty getEffectiveGetMetaProperty(final Class sender, final Object object, final String name, final boolean useSuper, final boolean callerKnown) {

        //----------------------------------------------------------------------
        // handling of static
        //----------------------------------------------------------------------
        boolean isStatic = (theClass != Class.class && object instanceof Class);
        if (isStatic && object != theClass) {
            return new ReadOnlyMetaProperty(name) {
                /** {@inheritDoc} */
                @Override
                public Object getProperty(final Object receiver) {
                    MetaClass mc = registry.getMetaClass((Class<?>) receiver);
                    return mc.getProperty(sender, receiver, getName(), useSuper, false);
                }
            };
        }

        checkInitalised();

        //----------------------------------------------------------------------
        // getter
        //----------------------------------------------------------------------
        Tuple2<MetaMethod, MetaProperty> methodAndProperty = createMetaMethodAndMetaProperty(sender, name, useSuper, isStatic, callerKnown);
        MetaMethod method = methodAndProperty.getV1();
        MetaProperty prop = methodAndProperty.getV2();

        if (method == null || isSpecialProperty(name) || isVisibleProperty(prop, method, sender)) {
            //------------------------------------------------------------------
            // public field
            //------------------------------------------------------------------
            if (prop != null && prop.isPublic()) {
                return prop;
            }

            //------------------------------------------------------------------
            // java.util.Map get method
            //------------------------------------------------------------------
            if (isMap && !isStatic) {
                return new ReadOnlyMetaProperty(name) {
                    /** {@inheritDoc} */
                    @Override
                    public Object getProperty(final Object receiver) {
                        return ((Map<?,?>) receiver).get(getName());
                    }
                };
            }

            //------------------------------------------------------------------
            // non-public field
            //------------------------------------------------------------------
            if (prop != null) {
                return prop;
            }
        }

        //----------------------------------------------------------------------
        // java.util.Map get method before non-public getter -- see GROOVY-11367
        //----------------------------------------------------------------------
        if (isMap && !isStatic && !method.isPublic()) {
            return new ReadOnlyMetaProperty(name) {
                /** {@inheritDoc} */
                @Override
                public Object getProperty(final Object receiver) {
                    return ((Map<?,?>) receiver).get(getName());
                }
            };
        }

        if (method != null) {
            return new GetBeanMethodMetaProperty(name, VM_PLUGIN.transformMetaMethod(this, method));
        }

        //----------------------------------------------------------------------
        // generic get method
        //----------------------------------------------------------------------
        if (!useSuper && !isStatic && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            method = getCategoryMethodGetter(theClass, "get", true);
            if (null == method) {
                method = getCategoryMethodGetter(theClass, PROPERTY_MISSING, true);
            }
            if (method != null) {
                return new GetMethodMetaProperty(name, VM_PLUGIN.transformMetaMethod(this, method));
            }
        }
        if (genericGetMethod != null && (genericGetMethod.isStatic() || !isStatic)) {
            return new GetMethodMetaProperty(name, VM_PLUGIN.transformMetaMethod(this, genericGetMethod));
        }

        //----------------------------------------------------------------------
        // special cases
        //----------------------------------------------------------------------
        if (isStatic) {
            return new ReadOnlyMetaProperty(name) {
                /** {@inheritDoc} */
                @Override
                public Object getProperty(final Object receiver) {
                    return getClassProperty(sender, (Class<?>) receiver, getName());
                }
            };
        }
        if (object instanceof Collection) {
            return new ReadOnlyMetaProperty(name) {
                /** {@inheritDoc} */
                @Override
                public Object getProperty(final Object receiver) {
                    return DefaultGroovyMethods.getAt((Collection<?>) receiver, getName());
                }
            };
        }
        if (object instanceof Object[]) {
            return new ReadOnlyMetaProperty(name) {
                /** {@inheritDoc} */
                @Override
                public Object getProperty(final Object receiver) {
                    return DefaultGroovyMethods.getAt(Arrays.asList((Object[]) receiver), getName());
                }
            };
        }
        if (listeners.get(name) != null) {
            return new ReadOnlyMetaProperty(name) {
                /** {@inheritDoc} */
                @Override
                public Object getProperty(final Object receiver) { return null; }
            };
        }

        //----------------------------------------------------------------------
        // missing property protocol
        //----------------------------------------------------------------------
        return new ReadOnlyMetaProperty(name) {
            /** {@inheritDoc} */
            @Override
            public Object getProperty(final Object receiver) {
                try {
                    return invokeMissingProperty(receiver, getName(), null, true);
                } catch (MissingPropertyException mpe) {
                    return getOuterProperty(sender, receiver, getName(), mpe);
                }
            }
        };
    }

    private static abstract class ReadOnlyMetaProperty extends MetaProperty {
        /**
         * Creates a read-only meta property placeholder.
         *
         * @param name the property name
         */
        ReadOnlyMetaProperty(final String name) {
            super(name, Object.class);
        }

        /** {@inheritDoc} */
        @Override
        public int getModifiers() {
            return Opcodes.ACC_FINAL | Opcodes.ACC_PUBLIC;
        }

        /** {@inheritDoc} */
        @Override
        public void setProperty(final Object object, final Object newValue) {
            throw new UnsupportedOperationException("Cannot set read-only property: " + getName());
        }
    }

    /**
     * Object#getClass and Map#isEmpty
     */
    private boolean isSpecialProperty(final String name) {
        return "class".equals(name) || (isMap && "empty".equals(name));
    }

    private boolean isVisibleProperty(final MetaProperty field, final MetaMethod method, final Class<?> sender) {
        if (field == null
            || sender == null // GROOVY-11745
            || field.isPrivate()
            || !(field instanceof CachedField cachedField)) return false;

        Class<?> owner = cachedField.getDeclaringClass();
        // ensure access originates within the type hierarchy of the field owner
        if (owner.equals(sender) || !owner.isAssignableFrom(sender)) return false;

        if (!field.isPublic() && !field.isProtected() && !inSamePackage(owner, sender)) return false;

        // GROOVY-8283: non-private field that hides class access method
        return !owner.isAssignableFrom(method.getDeclaringClass().getTheClass()) && !method.getDeclaringClass().isInterface();
    }

    private Tuple2<MetaMethod, MetaProperty> createMetaMethodAndMetaProperty(final Class<?> sender, final String name, final boolean useSuper, final boolean isStatic, final boolean callerKnown) {
        MetaMethod   mm = null;
        MetaProperty mp = getMetaProperty(sender, name, useSuper, isStatic, callerKnown);

        if ((mp == null || mp instanceof CachedField)
                && name != null && !name.isEmpty() && Character.isUpperCase(name.charAt(0)) // GROOVY-11874
                && (name.length() == 1 || (!Character.isUpperCase(name.charAt(1)) && !name.equals("Class") && !name.equals("MetaClass"))) ) {
            // GROOVY-9618: adjust because capitalised properties aren't stored as meta bean props
            MetaProperty saved = mp;
            mp = getMetaProperty(sender, BeanUtils.decapitalize(name), useSuper, isStatic, callerKnown);
            if (mp == null || (saved != null && mp instanceof CachedField)) {
                // restore if we didn't find something better
                mp = saved;
            }
        }

        if (mp instanceof MetaBeanProperty mbp) {
            mm = mbp.getGetter();
            mp = mbp.getField();
        }

        // check for a category method named like a getter
        if (!useSuper && !isStatic && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            var getterName = GroovyCategorySupport.getPropertyCategoryGetterName(name);
            if (getterName != null) {
                MetaMethod categoryMethod = getCategoryMethodGetter(theClass, getterName, false);
                if (categoryMethod != null && (mm == null || Boolean.TRUE.equals(getMatchKindForCategory(mm, categoryMethod)))) { // GROOVY-11820
                    mm = categoryMethod;
                }
            }
        }

        return tuple(mm, mp);
    }

    private static CategoryMethod getCategoryMethodMissing(final Class<?> sender) {
        return findCategoryMethod(METHOD_MISSING, sender, params ->
            params.length == 2 && params[0].getTheClass() == String.class
        );
    }

    private static CategoryMethod getCategoryMethodGetter(final Class<?> sender, final String name, final boolean useLongVersion) {
        return findCategoryMethod(name, sender, params ->
            useLongVersion ? params.length == 1 && params[0].getTheClass() == String.class : params.length == 0
        );
    }

    private static CategoryMethod getCategoryMethodSetter(final Class<?> sender, final String name, final boolean useLongVersion) {
        return findCategoryMethod(name, sender, params ->
            useLongVersion ? params.length == 2 && params[0].getTheClass() == String.class : params.length == 1
        );
    }

    private static CategoryMethod findCategoryMethod(final String name, final Class<?> sender, final Predicate<CachedClass[]> paramFilter) {
        List<CategoryMethod> categoryMethods = GroovyCategorySupport.getCategoryMethods(name);
        if (categoryMethods != null) {
            List<CategoryMethod> choices = new ArrayList<>();
            for (CategoryMethod categoryMethod : categoryMethods) {
                if (categoryMethod.getOwnerClass().isAssignableFrom(sender)
                        && paramFilter.test(categoryMethod.getParameterTypes())) {
                    choices.add(categoryMethod);
                }
            }
            if (!choices.isEmpty()) {
                if (choices.size() > 1) { // GROOVY-5453, GROOVY-10214: order by self-type distance
                    choices.sort(Comparator.comparingLong(m -> MetaClassHelper.calculateParameterDistance(
                            new Class[]{sender}, new ParameterTypes(new CachedClass[]{m.getOwnerClass()}))));
                }
                return choices.get(0);
            }
        }
        return null;
    }

    /**
     * Returns the available properties for this type.
     *
     * @return a list of {@code MetaProperty} objects
     */
    @Override
    public List<MetaProperty> getProperties() {
        checkInitalised();
        Map<String, MetaProperty> propertyMap = classPropertyIndex.get(theCachedClass);
        if (propertyMap == null) {
            // GROOVY-6903: May happen in some special environment, like Android, due to class-loading issues
            propertyMap = Collections.emptyMap();
        }
        // simply return the values of the metaproperty map as a List
        List<MetaProperty> ret = new ArrayList<>(propertyMap.size());
        for (MetaProperty mp : propertyMap.values()) {
            if (mp instanceof CachedField cf) {
                if (cf.isSynthetic()
                        || cf.isAnnotationPresent(Internal.class)
                        // GROOVY-5169, GROOVY-9081, GROOVY-9103, GROOVY-10438, GROOVY-10555, et al.
                        || (!permissivePropertyAccess && !checkAccessible(getClass(), cf.getDeclaringClass(), cf.getModifiers(), false))) {
                    continue;
                }
            } else if (mp instanceof MetaBeanProperty mbp) {
                if (isMarkedInternal(mbp)) continue;
                // filter out extrinsic properties (DGM, ...)
                boolean getter = true, setter = true;
                MetaMethod getterMetaMethod = mbp.getGetter();
                if (getterMetaMethod == null || getterMetaMethod instanceof GeneratedMetaMethod || getterMetaMethod instanceof NewInstanceMetaMethod) {
                    getter = false;
                }
                MetaMethod setterMetaMethod = mbp.getSetter();
                if (setterMetaMethod == null || setterMetaMethod instanceof GeneratedMetaMethod || setterMetaMethod instanceof NewInstanceMetaMethod) {
                    setter = false;
                }
                if (!getter && !setter) continue;

                if (isMap && isSpecialProperty(mp.getName())) continue;

                if (!permissivePropertyAccess) { // GROOVY-5169, GROOVY-9081, GROOVY-9103
                    boolean getterAccessible = canAccessLegally(getterMetaMethod);
                    boolean setterAccessible = canAccessLegally(setterMetaMethod);
                    if (!(getterAccessible && setterAccessible)) continue;
                }
            }

            ret.add(mp);
        }
        return ret;
    }

    private static boolean canAccessLegally(final MetaMethod method) {
        return !(method instanceof CachedMethod)
            || ((CachedMethod) method).canAccessLegally(MetaClassImpl.class);
    }

    private static boolean isMarkedInternal(final MetaBeanProperty mbp) {
        CachedField field = mbp.getField();
        if (field != null && field.isAnnotationPresent(Internal.class)) {
            return true;
        }
        MetaMethod getter = mbp.getGetter();
        if (getter instanceof CachedMethod cm && cm.getAnnotation(Internal.class) != null) {
            return true;
        }
        MetaMethod setter = mbp.getSetter();
        if (setter instanceof CachedMethod cm && cm.getAnnotation(Internal.class) != null) {
            return true;
        }
        return false;
    }

    /**
     * return null if nothing valid has been found, a MetaMethod (for getter always the case if not null) or
     * a LinkedList&lt;MetaMethod&gt; if there are multiple setter
     */
    private static Object filterPropertyMethod(Object methodOrList, boolean isGetter, boolean booleanGetter) {
        // Method has been optimized to reach a target of 325 bytecode size, making it JIT'able
        Object ret = null;

        if (methodOrList instanceof MetaMethod method) {
            int parameterCount = method.getParameterTypes().length;
            Class<?> returnType = method.getReturnType();
            if (!isGetter && parameterCount == 1
                    //&& returnType == Void.TYPE
            ) {
                ret = method;
            }
            if (isGetter && parameterCount == 0 && (booleanGetter ? returnType == Boolean.TYPE
                    : returnType != Void.TYPE && returnType != Void.class)) {
                ret = method;
            }
        } else if (methodOrList instanceof FastArray methods) {
            final int n = methods.size();
            final Object[] data = methods.getArray();
            for (int i = 0; i < n; i += 1) {
                MetaMethod element = (MetaMethod) data[i];
                int parameterCount = element.getParameterTypes().length;
                Class<?> returnType = element.getReturnType();
                if (!isGetter && parameterCount == 1
                        //&& returnType == Void.TYPE
                ) {
                    ret = addElementToList(ret, element);
                }
                if (isGetter && parameterCount == 0 && (booleanGetter ? returnType == Boolean.TYPE
                        : returnType != Void.TYPE && returnType != Void.class)) {
                    ret = addElementToList(ret, element);
                }
            }
        }

        if (ret == null
                || (ret instanceof MetaMethod)
                || !isGetter) {
            return ret;
        }

        // we found multiple matching methods
        // this is a problem, because we can use only one
        // if it is a getter, then use the most general return
        // type to decide which method to use. If it is a setter
        // we use the type of the first parameter
        MetaMethod method = null;
        int distance = -1;
        for (final Object o : ((List) ret)) {
            MetaMethod element = (MetaMethod) o;
            int localDistance = distanceToObject(element.getReturnType());
            //TODO: maybe implement the case localDistance==distance
            if (distance == -1 || distance > localDistance) {
                distance = localDistance;
                method = element;
            }
        }
        return method;
    }

    private static Object addElementToList(Object ret, MetaMethod element) {
        if (ret == null) {
            ret = element;
        } else if (ret instanceof List) {
            ((List) ret).add(element);
        } else {
            List list = new LinkedList();
            list.add(ret);
            list.add(element);
            ret = list;
        }
        return ret;
    }

    private static int distanceToObject(Class c) {
        int count;
        for (count = 0; c != null; count++) {
            c = c.getSuperclass();
        }
        return count;
    }

    /**
     * Populates the map of MetaProperty objects, keyed by class and property name.
     *
     * @param propertyDescriptors the property descriptors
     */
    private void setUpProperties(final PropertyDescriptor[] propertyDescriptors) {
        if (theCachedClass.isInterface) {
            addConsts(theCachedClass, subMap(classPropertyIndex, theCachedClass));

            applyPropertyDescriptors(propertyDescriptors);
            CachedClass superClass = ReflectionCache.OBJECT_CLASS;
            applyStrayPropertyMethods(superClass, subMap(classPropertyIndex, superClass), true);
        } else {
            List<CachedClass> superClasses = getSuperClasses();
            List<CachedClass> superInterfaces = new ArrayList<>(theCachedClass.getInterfaces());
            // sort interfaces so that we may ensure a deterministic behaviour in case of
            // ambiguous fields -- class implementing two interfaces using the same field
            if (superInterfaces.size() > 1) {
                superInterfaces.sort(CACHED_CLASS_NAME_COMPARATOR); // GROOVY-5272
            }

            if (theCachedClass.isArray) { // add the special read-only "length" property
                subMap(classPropertyIndex, theCachedClass).put("length", new MetaArrayLengthProperty());
            }

            inheritStaticInterfaceFields(superClasses, superInterfaces);
            inheritFields(superClasses);

            applyPropertyDescriptors(propertyDescriptors);

            applyStrayPropertyMethods(superClasses, classPropertyIndex, true);
            applyStrayPropertyMethods(superInterfaces, classPropertyIndex, true);
            applyStrayPropertyMethods(superClasses, classPropertyIndexForSuper, false);
        }
        fillStaticPropertyIndex();
    }

    private void fillStaticPropertyIndex() {
        BiConsumer<String, MetaProperty> indexStaticProperty = (name, prop) -> {
            if (prop instanceof CachedField field) {
                if (!field.isStatic()) { prop = null; }
            } else if (prop instanceof MetaBeanProperty) {
                prop = establishStaticMetaProperty(prop);
            } else if (prop instanceof MultipleSetterProperty) {
                prop = ((MultipleSetterProperty) prop).createStaticVersion();
            } else {
                prop = null; // ignore all other types
            }
            if (prop != null) {
                staticPropertyIndex.put(name, prop);
            }
        };

        subMap(classPropertyIndex, theCachedClass).forEach(indexStaticProperty);

        if (theCachedClass.isInterface) { // GROOVY-10592: static interface accessors
            Map<String, MetaProperty> strayProperties = new LinkedHashMap<>();
            applyStrayPropertyMethods(theCachedClass, strayProperties, true);
            strayProperties.forEach(indexStaticProperty);
        }
    }

    private MetaMethod findStaticAccessMethod(final MetaBeanProperty mbp) {
        MetaMethod getterMethod = mbp.getGetter();
        // GROOVY-10962: non-static isser shadows static getter
        if (getterMethod != null && !getterMethod.isStatic()) {
            String name = getterMethod.getName();
            if (name.startsWith("is")) {
                name = "get" + name.substring(2);
                Object getter = filterPropertyMethod(getStaticMethods(theClass, name), true, false);
                if (getter != null) { // keep original if no static getter
                    getterMethod = (MetaMethod) getter;
                }
            }
        }
        return getterMethod;
    }

    private MetaProperty establishStaticMetaProperty(final MetaProperty mp) {
        MetaBeanProperty mbp = (MetaBeanProperty) mp;
        final MetaMethod setterMethod = mbp.getSetter();
        final MetaMethod getterMethod = findStaticAccessMethod(mbp);
        final CachedField cachedField = mbp.getField();
        final CachedField staticField = cachedField != null && cachedField.isStatic() ? cachedField : null;

        boolean getter = getterMethod == null || getterMethod.isStatic();
        boolean setter = setterMethod == null || setterMethod.isStatic();
        boolean field  = staticField  != null;

        MetaProperty staticProperty = staticField;
        if (getter || setter || field) {
            if (getter && setter) {
                boolean shadow = (getterMethod != mbp.getGetter());
                if (field && !shadow) {
                    staticProperty = mbp; // mbp has static field, null or static getter and null or static setter
                } else if (getterMethod != null || setterMethod != null) {
                    Class<?> type = mbp.getType();
                    if (type == Boolean.TYPE && shadow)
                        type = getterMethod.getReturnType();
                    staticProperty = new MetaBeanProperty(mbp.getName(), type, getterMethod, setterMethod);
                }
            } else if (getter) {
                if (getterMethod != null) {
                    Class<?> type = getterMethod.getReturnType();
                    MetaBeanProperty newmp = new MetaBeanProperty(mbp.getName(), type, getterMethod, null);
                    newmp.setField(staticField);
                    staticProperty = newmp;
                }
            } else if (setter) {
                if (setterMethod != null) {
                    MetaBeanProperty newmp = new MetaBeanProperty(mbp.getName(), mbp.getType(), null, setterMethod);
                    newmp.setField(staticField);
                    staticProperty = newmp;
                }
            }
        }
        return staticProperty;
    }

    private void inheritStaticInterfaceFields(List<CachedClass> superClasses, Iterable<CachedClass> interfaces) {
        for (CachedClass iface : interfaces) {
            Map<String, MetaProperty> iPropertyIndex = classPropertyIndex.computeIfAbsent(iface, x -> {
                var index = new LinkedHashMap<String, MetaProperty>();
                addConsts(iface, index);
                return index;
            });
            for (CachedClass superClass : superClasses) {
                if (!iface.getTheClass().isAssignableFrom(superClass.getTheClass())) continue;
                Map<String, MetaProperty> sPropertyIndex = subMap(classPropertyIndex, superClass);
                copyNonPrivateFields(iPropertyIndex, sPropertyIndex, null);
            }
        }
    }

    private void inheritFields(final Iterable<CachedClass> superClasses) {
        Map<String, MetaProperty> sci = null;
        for (CachedClass cc : superClasses) {
            Map<String, MetaProperty> cci = subMap(classPropertyIndex, cc);
            if (sci != null && !sci.isEmpty()) {
                copyNonPrivateFields(sci, cci, cc);
                // GROOVY-9608, GROOVY-9609: add public, protected, and package-private fields to index for super
                copyNonPrivateFields(sci, subMap(classPropertyIndexForSuper, cc), cc);
            }
            sci = cci;
            addFields(cc, cci);
        }
    }

    private static void addConsts(final CachedClass iface, final Map<String, MetaProperty> index) {
        for (CachedClass superInterface : iface.getDeclaredInterfaces()) { // GROOVY-11639
            addConsts(superInterface, index);
        }
        addFields(iface, index);
    }

    private static void addFields(final CachedClass klass, final Map<String, MetaProperty> index) {
        for (CachedField field : klass.getFields()) {
            index.put(field.getName(), field);
        }
    }

    private static void copyNonPrivateFields(Map<String, MetaProperty> from, Map<String, MetaProperty> to, @Nullable CachedClass klass) {
        for (Map.Entry<String, MetaProperty> entry : from.entrySet()) {
            if (entry.getValue() instanceof CachedField field && (field.isPublic() || field.isProtected()
                    || (!field.isPrivate() && klass != null && inSamePackage(field.getDeclaringClass(), klass.getTheClass())))) {
                to.put(entry.getKey(), field);
            }
        }
    }

    private void applyStrayPropertyMethods(Iterable<CachedClass> classes, Map<CachedClass, Map<String, MetaProperty>> propertyIndex, boolean isThis) {
        for (CachedClass cc : classes) {
            applyStrayPropertyMethods(cc, subMap(propertyIndex, cc), isThis);
        }
    }

    /**
     * Looks for any stray getters/setters that may be used to define a property.
     */
    private void applyStrayPropertyMethods(CachedClass source, Map<String, MetaProperty> target, boolean isThis) {
        var header = metaMethodIndex.getHeader(source.getTheClass());
        if (header == null) return;
        for (MetaMethodIndex.Cache e : header.values()) {
            String methodName = e.name;
            int methodNameLength = methodName.length();
            boolean isBooleanGetter = methodName.startsWith("is");
            if (methodNameLength < (isBooleanGetter ? 3 : 4)) continue;

            boolean isGetter = isBooleanGetter || methodName.startsWith("get");
            boolean isSetter = !isGetter       && methodName.startsWith("set");
            if (!isGetter && !isSetter) continue;

            Object propertyMethods = filterPropertyMethod(isThis ? e.methods : e.methodsForSuper, isGetter, isBooleanGetter);
            if (propertyMethods == null) continue;

            String propertyName = BeanUtils.decapitalize(methodName.substring(isBooleanGetter ? 2 : 3));
            if (propertyMethods instanceof MetaMethod propertyMethod) {
                createMetaBeanProperty(target, propertyName, isGetter, propertyMethod);
            } else {
                for (MetaMethod m : (Iterable<MetaMethod>) propertyMethods) {
                    createMetaBeanProperty(target, propertyName, isGetter, m);
                }
            }
        }
    }

    private static MetaProperty makeReplacementMetaProperty(MetaProperty mp, String propName, boolean isGetter, MetaMethod propertyMethod) {
        if (mp == null) {
            if (isGetter) {
                return new MetaBeanProperty(propName,
                        propertyMethod.getReturnType(),
                        propertyMethod, null);
            } else {
                //isSetter
                return new MetaBeanProperty(propName,
                        propertyMethod.getParameterTypes()[0].getTheClass(),
                        null, propertyMethod);
            }
        }

        if (mp instanceof CachedField mfp) {
            MetaBeanProperty mbp = new MetaBeanProperty(propName, mfp.getType(),
                    isGetter ? propertyMethod : null,
                    isGetter ? null : propertyMethod);
            mbp.setField(mfp);
            return mbp;
        } else if (mp instanceof MultipleSetterProperty msp) {
            if (isGetter) {
                // GROOVY-10133: do not replace "isPropName()" with "getPropName()" or ...
                if (msp.getGetter() == null || !isBooleanGetter(msp.getGetter())) {
                    msp.setGetter(propertyMethod);
                }
            }
            return msp;
        } else if (mp instanceof MetaBeanProperty mbp) {
            if (isGetter) {
                // GROOVY-10133: do not replace "isPropName()" with "getPropName()" or ...
                if (mbp.getGetter() == null || !isBooleanGetter(mbp.getGetter())) {
                    mbp.setGetter(propertyMethod);
                }
                return mbp;
            } else if (mbp.getSetter() == null || mbp.getSetter() == propertyMethod) {
                mbp.setSetter(propertyMethod);
                return mbp;
            } else {
                MultipleSetterProperty msp = new MultipleSetterProperty(propName);
                msp.setField(mbp.getField());
                msp.setGetter(mbp.getGetter());
                return msp;
            }
        } else {
            throw new GroovyBugError("unknown MetaProperty class used. Class is " + mp.getClass());
        }
    }

    /**
     * Checks for an "isPropName()" getter. For super usage the getter of an
     * overridden method is the MOP method "super$N$isPropName" (GROOVY-12520).
     */
    private static boolean isBooleanGetter(final MetaMethod getter) {
        String name = getter.getName();
        if (name.startsWith("super$")) {
            name = name.substring(name.indexOf('$', 6) + 1);
        }
        return name.startsWith("is");
    }

    private static void createMetaBeanProperty(Map<String, MetaProperty> propertyIndex, String propName, boolean isGetter, MetaMethod propertyMethod) {
        // is this property already accounted for?
        MetaProperty mp = propertyIndex.get(propName);
        MetaProperty newMp = makeReplacementMetaProperty(mp, propName, isGetter, propertyMethod);
        if (newMp != mp) {
            propertyIndex.put(propName, newMp);
        }
    }

    /**
     * Turns JavaBeans property descriptors into Groovy meta properties.
     *
     * @param propertyDescriptors the descriptors to apply
     */
    protected void applyPropertyDescriptors(PropertyDescriptor[] propertyDescriptors) {
        // now iterate over the map of property descriptors and generate
        // MetaBeanProperty objects
        for (PropertyDescriptor pd : propertyDescriptors) {
            // skip if the property type is unknown (this seems to be the case if the
            // property descriptor is based on a setX() method that has two parameters,
            // which is not a valid property)
            if (pd.getPropertyType() == null)
                continue;

            // get the getter method
            Method readMethod = pd.getReadMethod();
            MetaMethod getter = readMethod != null ? findMethod(readMethod) : null;

            // get the setter method
            Method writeMethod = pd.getWriteMethod();
            MetaMethod setter = writeMethod != null ? findMethod(writeMethod) : null;

            // now create the MetaProperty object
            MetaBeanProperty mp = new MetaBeanProperty(pd.getName(), pd.getPropertyType(), getter, setter);
            addMetaBeanProperty(mp);
        }
    }

    /**
     * Adds a new MetaBeanProperty to this MetaClass. Must not be called after
     * initialization (mirroring {@link #addMetaMethod}): the mutation bumps no
     * version and fires no invalidation, so call-site caches would keep
     * serving the metaclass's pre-change state. Runtime changes belong on
     * {@link ExpandoMetaClass}, whose mutation window lifts the restriction.
     *
     * @param mp The MetaBeanProperty
     * @throws RuntimeException if this metaclass is already initialized
     */
    @Override
    public void addMetaBeanProperty(MetaBeanProperty mp) {
        if (isInitialized()) {
            throw new RuntimeException("Already initialized, cannot add new property: " + mp.getName());
        }
        MetaProperty staticProperty = establishStaticMetaProperty(mp);
        if (staticProperty != null) {
            staticPropertyIndex.put(mp.getName(), mp);
        } else {
            Map<String, MetaProperty> propertyMap = subMap(classPropertyIndex, theCachedClass);
            // remember field
            CachedField field;
            MetaProperty old = propertyMap.get(mp.getName());
            if (old != null) {
                if (old instanceof MetaBeanProperty) {
                    field = ((MetaBeanProperty) old).getField();
                } else if (old instanceof MultipleSetterProperty) {
                    field = ((MultipleSetterProperty) old).getField();
                } else {
                    field = (CachedField) old;
                }
                mp.setField(field);
            }

            // put it in the list
            // this will overwrite a possible field property
            propertyMap.put(mp.getName(), mp);
        }
    }

    /**
     * Writes a property on the given receiver for the specified arguments. The
     * sender is the class that is requesting the property from the object. The
     * MetaClass will attempt to establish the method to invoke based on the name
     * and arguments provided.
     * <p>
     * The useSuper and fromInsideClass help the runtime perform optimisations
     * on the call to go directly to the super class if necessary
     *
     * @param sender          The java.lang.Class instance that is mutating the property
     * @param object          The Object which the property is being set on
     * @param name            The name of the property
     * @param newValue        The new value of the property to set
     * @param useSuper        Whether the call is to a super class property
     * @param fromInsideClass Whether the call was invoked from the inside or the outside of the class.
     */
    @Override
    public void setProperty(final Class sender, final Object object, final String name, Object newValue, final boolean useSuper, final boolean fromInsideClass) {

        //----------------------------------------------------------------------
        // handling of static
        //----------------------------------------------------------------------
        boolean isStatic = (theClass != Class.class && object instanceof Class);
        if (isStatic && object != theClass) {
            MetaClass mc = registry.getMetaClass((Class<?>) object);
            mc.setProperty(sender, object, name, newValue, useSuper, fromInsideClass);
            return;
        }

        checkInitalised();

        //----------------------------------------------------------------------
        // Unwrap wrapped values for now - the new MOP will handle them properly
        //----------------------------------------------------------------------
        if (newValue instanceof Wrapper) newValue = ((Wrapper) newValue).unwrap();

        MetaMethod method = null;
        Object[] arguments = null;

        //----------------------------------------------------------------------
        // setter
        //----------------------------------------------------------------------
        MetaProperty mp = getMetaProperty(sender, name, useSuper, isStatic, fromInsideClass);
        MetaProperty field = null;
        if (mp != null) {
            if (mp instanceof MetaBeanProperty mbp) {
                method = mbp.getSetter();
                MetaProperty f = mbp.getField();
                if (method != null || (f != null && !f.isFinal())) {
                    arguments = new Object[]{newValue};
                    field = f;
                }
            } else if (useSuper && !isStatic && mp instanceof MultipleSetterProperty) {
                // GROOVY-12521: choose among the setters of the super class
                invokeMethod(sender, object, MetaProperty.getSetterName(mp.getName()), new Object[]{newValue}, true, fromInsideClass);
                return;
            } else {
                field = mp;
            }
        }

        // check for a category method named like a setter
        if (!useSuper && !isStatic && !name.isEmpty() && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            var setterName = GroovyCategorySupport.getPropertyCategorySetterName(name);
            if (setterName != null) {
                MetaMethod categoryMethod = getCategoryMethodSetter(theClass, setterName, false);
                if (categoryMethod != null && (method == null || Boolean.TRUE.equals(getMatchKindForCategory(method, categoryMethod)))) { // GROOVY-11820
                    method = categoryMethod;
                    arguments = new Object[]{newValue};
                }
            }
        }

        //----------------------------------------------------------------------
        // listener method
        //----------------------------------------------------------------------
        boolean ambiguousListener = false;
        if (method == null) {
            method = listeners.get(name);
            ambiguousListener = (method == AMBIGUOUS_LISTENER_METHOD);
            if (method != null && !ambiguousListener && newValue instanceof Closure) {
                // bean.name = { -> } is short for bean.addSomeListener({ -> });
                // where "name" derives from the SomeListener interface's method
                var listener = method.getParameterTypes()[0].getTheClass();
                Object proxy = Proxy.newProxyInstance(
                        listener.getClassLoader(),
                        new Class[]{listener},
                        new ConvertedClosure((Closure<?>) newValue, name));
                arguments = new Object[]{proxy};
                newValue = proxy;
            } else {
                method = null;
            }
        }

        //----------------------------------------------------------------------
        // field
        //----------------------------------------------------------------------
        if (field != null && (method == null || isVisibleProperty(field, method, sender))
                && (!isMap || isStatic // GROOVY-8065
                    || field.isPublic()) // GROOVY-11367
                && isReflectivelyAccessible(field)) { // GROOVY-12314: unreachable field is absent
            if (!field.isFinal()) {
                field.setProperty(object, newValue);
                return;
            } else {
                throw new ReadOnlyPropertyException(name, theClass); // GROOVY-5985
            }
        }

        //----------------------------------------------------------------------
        // generic set method
        //----------------------------------------------------------------------
        // check for a generic set method provided through a category
        if (method == null && !useSuper && !isStatic && GroovyCategorySupport.hasCategoryInCurrentThread()) {
            method = getCategoryMethodSetter(theClass, "set", true);
            if (method != null) arguments = new Object[]{name, newValue};
        }
        if (method == null && genericSetMethod != null && (genericSetMethod.isStatic() || !isStatic)) {
            arguments = new Object[]{name, newValue};
            method = genericSetMethod;
        }

        //----------------------------------------------------------------------
        // java.util.Map put method before non-public method -- see GROOVY-11367
        //----------------------------------------------------------------------
        if (isMap && !isStatic && !(method != null && method.isPublic())
                  && (mp == null || !mp.isPublic() || isSpecialProperty(name))) {
            ((Map) object).put(name, newValue);
            return;
        }

        //----------------------------------------------------------------------
        // executing the method
        //----------------------------------------------------------------------
        if (method != null) {
            if (arguments.length == 1) {
                newValue = DefaultTypeTransformation.castToType(
                        newValue,
                        method.getParameterTypes()[0].getTheClass());
                arguments[0] = newValue;
            } else {
                newValue = DefaultTypeTransformation.castToType(
                        newValue,
                        method.getParameterTypes()[1].getTheClass());
                arguments[1] = newValue;
            }

            VM_PLUGIN.transformMetaMethod(this, method).doMethodInvoke(object, arguments);
            return;
        }

        //----------------------------------------------------------------------
        // metaClass property
        //----------------------------------------------------------------------
        if (isStatic && name.equals("metaClass")) {
            MetaClass cmc = registry.getMetaClass(Class.class);
            cmc.setProperty(Class.class, object, name, newValue, false, false);
            return;
        }

        //----------------------------------------------------------------------
        // missing property protocol
        //----------------------------------------------------------------------
        if (ambiguousListener) {
            throw new GroovyRuntimeException("There are multiple listeners for the property " + name + ". Please do not use the bean short form to access this listener.");
        }
        if (mp != null) {
            throw new ReadOnlyPropertyException(name, theClass);
        }
        try {
            if (!isStatic) {
                invokeMissingProperty(object, name, newValue, false);
            } else {
                invokeStaticMissingProperty(object, name, newValue, false);
            }
        } catch (MissingPropertyException e) {
            if (!useSuper) setOuterProperty(sender, object, name, newValue, e); else throw e; // GROOVY-11823
        }
    }

    private void setOuterProperty(Class<?> sender, final Object object, final String name, final Object newValue, final MissingPropertyException mpe) {
        if (sender == null) sender = theClass; // GROOVY-11745
        sender = getNonClosureSender(sender); // GROOVY-12627
        if ((sender == theClass || sender.isInterface()) ? isGroovyObject() : GroovyObject.class.isAssignableFrom(sender)) {
            var outerClass = getNonClosureOuter(sender); // check outer class nesting of call site
            if (outerClass != null && (sender == theClass || sender.isAssignableFrom(theClass))) {
                MetaClass omc = registry.getMetaClass(outerClass);
                Object target = getOuterReference(sender, object);
                try {
                    omc.setProperty(outerClass, target, name, newValue, false, false);
                    return;
                } catch (MissingPropertyException e) {
                    mpe.addSuppressed(e);
                }
            }
        }
        throw mpe;
    }

    /**
     * @param callerKnown whether {@code clazz} is the calling class. An entry point that names
     *        no calling class passes {@code theClass} in its place and cannot vouch for the caller,
     *        so it does not reach a private field of a nest-mate superclass (GROOVY-12610).
     */
    private MetaProperty getMetaProperty(final Class<?> clazz, final String name, final boolean useSuper, final boolean useStatic, final boolean callerKnown) {
        MetaProperty mp = lookupMetaProperty(clazz, name, useSuper, useStatic);
        if (mp == null && (callerKnown || useSuper || clazz != theClass)) {
            mp = getNestmatePrivateProperty(clazz, name, useStatic, useSuper);
        }
        return mp;
    }

    private MetaProperty lookupMetaProperty(final Class<?> clazz, final String name, final boolean useSuper, final boolean useStatic) {
        CachedClass cachedClass = (clazz == null || clazz == theClass) ? theCachedClass : ReflectionCache.getCachedClass(clazz);

        Map<String, MetaProperty> propertyMap;
        if (useStatic) {
            propertyMap = staticPropertyIndex;
        } else if (!useSuper) {
            propertyMap = classPropertyIndex.get(cachedClass);
        } else {
            propertyMap = classPropertyIndexForSuper.get(cachedClass);
        }

        if (propertyMap != null) {
            return propertyMap.get(name);
        } else if (cachedClass != theCachedClass) {
            return lookupMetaProperty(theClass, name, useSuper, useStatic);
        } else {
            return null;
        }
    }

    /**
     * Retrieves the value of an attribute (field). This method is to support the Groovy runtime and not for general client API usage.
     *
     * @param sender      The class of the object that requested the attribute
     * @param object      The instance
     * @param attribute   The name of the attribute
     * @param useSuper    Whether to look-up on the super class or not
     * @return The attribute value
     */
    @Override
    public Object getAttribute(final Class sender, final Object object, final String attribute, final boolean useSuper) {
        return getAttribute(sender, object, attribute, useSuper, false);
    }

    /**
     * Retrieves the value of an attribute (field). This method is to support the Groovy runtime and not for general client API usage.
     *
     * @param sender          The class of the object that requested the attribute
     * @param object          The instance the attribute is to be retrieved from
     * @param attribute       The name of the attribute
     * @param useSuper        Whether to look-up on the super class or not
     * @param fromInsideClass Whether the call was invoked from the inside or the outside of the class.
     * @return The attribute value
     */
    public Object getAttribute(final Class sender, final Object object, final String attribute, final boolean useSuper, final boolean fromInsideClass) {
        checkInitalised();

        boolean isStatic = (theClass != Class.class && object instanceof Class);
        if (isStatic && object != theClass) {
            MetaClass mc = registry.getMetaClass((Class<?>) object);
            return mc.getAttribute(sender, object, attribute, useSuper);
        }

        MetaProperty mp = getMetaProperty(sender, attribute, useSuper, isStatic, fromInsideClass);
        if (mp instanceof MetaBeanProperty mbp) {
            mp = mbp.getField();
        }
        if (mp == null && (fromInsideClass || useSuper || sender != theClass)) {
            mp = getNestmatePrivateAttribute(sender, attribute, isStatic);
        }
        if (mp != null) {
            try {
                // delegate the get operation to the metaproperty
                if (mp != null && isReflectivelyAccessible(mp)) { // GROOVY-12314: unreachable field reports missing
                    return mp.getProperty(object);
                }
            } catch (Exception e) {
                throw new GroovyRuntimeException("Cannot read field: " + attribute, e);
            }
        }

        throw new MissingFieldException(attribute, !useSuper ? theClass : theClass.getSuperclass());
    }

    /**
     * <p>Sets an attribute on the given receiver for the specified arguments. The sender is the class that is setting the attribute from the object.
     * The MetaClass will attempt to establish the method to invoke based on the name and arguments provided.
     *
     * <p>The isCallToSuper and fromInsideClass help the Groovy runtime perform optimisations on the call to go directly
     * to the super class if necessary
     *
     * @param sender          The java.lang.Class instance that is mutating the property
     * @param object          The Object which the property is being set on
     * @param attribute       The name of the attribute,
     * @param newValue        The new value of the attribute to set
     * @param useSuper        Whether the call is to a super class property
     * @param fromInsideClass Whether the call was invoked from the inside or the outside of the class
     */
    @Override
    public void setAttribute(final Class sender, final Object object, final String attribute, final Object newValue, final boolean useSuper, final boolean fromInsideClass) {
        checkInitalised();

        boolean isStatic = (theClass != Class.class && object instanceof Class);
        if (isStatic && object != theClass) {
            MetaClass mc = registry.getMetaClass((Class<?>) object);
            mc.setAttribute(sender, object, attribute, newValue, useSuper, fromInsideClass);
            return;
        }

        MetaProperty mp = getMetaProperty(sender, attribute, useSuper, isStatic, fromInsideClass);
        if (mp instanceof MetaBeanProperty mbp) {
            mp = mbp.getField();
        }
        if (mp == null && (fromInsideClass || useSuper || sender != theClass)) {
            mp = getNestmatePrivateAttribute(sender, attribute, isStatic);
        }
        if (mp != null) {
            if (isReflectivelyAccessible(mp)) { // GROOVY-12314: unreachable field reports missing
                mp.setProperty(object, newValue);
                return;
            }
        }

        throw new MissingFieldException(attribute, !useSuper ? theClass : theClass.getSuperclass());
    }

    /**
     * Obtains a reference to the original AST for the MetaClass if it is available at runtime
     *
     * @return The original AST or null if it cannot be returned
     */
    @Override
    public ClassNode getClassNode() {
        if (classNode == null && isGroovyObject()) {
            // let's try load it from the classpath
            String groovyFile = theClass.getName();
            int idx = groovyFile.indexOf('$');
            if (idx > 0) {
                groovyFile = groovyFile.substring(0, idx);
            }
            groovyFile = groovyFile.replace('.', '/') + ".groovy";

            //System.out.println("Attempting to load: " + groovyFile);
            URL url = theClass.getClassLoader().getResource(groovyFile);
            if (url == null) {
                url = Thread.currentThread().getContextClassLoader().getResource(groovyFile);
            }
            if (url != null) {
                try {

                    /*
                     * todo there is no CompileUnit in scope so class name
                     * checking won't work but that mostly affects the bytecode
                     * generation rather than viewing the AST
                     */
                    CompilationUnit.ClassgenCallback search = (writer, node) -> {
                        if (node.getName().equals(theClass.getName())) {
                            MetaClassImpl.this.classNode = node;
                        }
                    };

                    CompilationUnit unit = new CompilationUnit();
                    unit.setClassgenCallback(search);
                    unit.addSource(url);
                    unit.compile(Phases.CLASS_GENERATION);
                } catch (Exception e) {
                    throw new GroovyRuntimeException("Exception thrown parsing: " + groovyFile + ". Reason: " + e, e);
                }
            }

        }
        return classNode;
    }

    /**
     * Returns a string representation of this metaclass
     */
    @Override
    public String toString() {
        return super.toString() + "[" + theClass + "]";
    }

    // Implementation methods
    //--------------------------------------------------------------------------

    /**
     * Adds a MetaMethod to this class. WARNING: this method will not
     * do the necessary steps for multimethod logic and using this
     * method doesn't mean, that a method added here is replacing another
     * method from a parent class completely. These steps are usually done
     * by initialize, which means if you need these steps, you have to add
     * the method before running initialize the first time.
     *
     * @see #initialize()
     */
    @Override
    public void addMetaMethod(MetaMethod method) {
        if (isInitialized()) {
            throw new RuntimeException("Already initialized, cannot add new method: " + method);
        }

        final CachedClass declaringClass = method.getDeclaringClass();
        addMetaMethodToIndex(method, metaMethodIndex.getHeader(declaringClass.getTheClass()));
    }

    /**
     * Adds a meta method to the supplied method index after standard-hook bookkeeping.
     *
     * @param method the method to index
     * @param cacheIndex the target index bucket
     */
    protected void addMetaMethodToIndex(MetaMethod method, Map<String, MetaMethodIndex.Cache> cacheIndex) {
        checkIfStdMethod(method);
        metaMethodIndex.addMetaMethod(method, cacheIndex);
    }

    /**
     * Checks if the metaMethod is getProperty, setProperty, or invokeMethod.
     *
     * @see GroovyObject
     */
    protected final void checkIfGroovyObjectMethod(final MetaMethod metaMethod) {
        if (metaMethod instanceof ClosureMetaMethod
                || metaMethod instanceof NewInstanceMetaMethod
                || metaMethod instanceof MixinInstanceMetaMethod) {
            switch (metaMethod.getName()) {
              case GET_PROPERTY_METHOD:
                if (checkMatch(metaMethod, getPropertyMethod, GETTER_MISSING_ARGS) && metaMethod.getReturnType() != Void.TYPE) {
                    getPropertyMethod = metaMethod;
                }
                break;
              case SET_PROPERTY_METHOD:
                if (checkMatch(metaMethod, setPropertyMethod, SETTER_MISSING_ARGS)) {
                    setPropertyMethod = metaMethod;
                }
                break;
              case INVOKE_METHOD_METHOD:
                if (checkMatch(metaMethod, invokeMethodMethod, METHOD_MISSING_ARGS)) {
                    invokeMethodMethod = metaMethod;
                }
                break;
            }
        }
    }

    private void checkIfStdMethod(final MetaMethod metaMethod) {
        switch (metaMethod.getName()) {
          case GET_PROPERTY_METHOD:
          case SET_PROPERTY_METHOD:
          case INVOKE_METHOD_METHOD:
            checkIfGroovyObjectMethod(metaMethod);
            break;
          case "get":
            // GROOVY-11986: parameter must be String exactly, not just assignable from String,
            // to avoid hijacking unrelated single-arg get(X) methods (e.g. get(Serializable),
            // get(Object)) as the generic property getter, which silently shadows propertyMissing
            if (checkMatch(metaMethod, genericGetMethod, GETTER_MISSING_ARGS) && metaMethod.getReturnType() != Void.TYPE
                    && metaMethod.getParameterTypes()[0].getTheClass() == String.class) {
                genericGetMethod = metaMethod;
            }
            break;
          case "set":
            if (checkMatch(metaMethod, genericSetMethod, SETTER_MISSING_ARGS)) {
                genericSetMethod = metaMethod;
            }
            break;
          case METHOD_MISSING:
            if (checkMatch(metaMethod, methodMissing, METHOD_MISSING_ARGS)) {
                methodMissing = metaMethod;
            }
            break;
          case PROPERTY_MISSING:
            if (checkMatch(metaMethod, propertyMissingSet, SETTER_MISSING_ARGS)) {
                propertyMissingSet = metaMethod;
            } else if (checkMatch(metaMethod, propertyMissingGet, GETTER_MISSING_ARGS) && metaMethod.getReturnType() != Void.TYPE) {
                propertyMissingGet = metaMethod;
            }
            break;
          default:
            if (theCachedClass.isNumber) {
                NumberMathModificationInfo.instance.checkIfStdMethod(metaMethod);
            }
        }
    }

    private static boolean checkMatch(final MetaMethod newMethod, final MetaMethod oldMethod, final Class<?>[] arguments) {
        return newMethod.isValidExactMethod(arguments) && (oldMethod == null
            // GROOVY-11829: new method may provide closer match to arguments
            || MetaClassHelper.calculateParameterDistance(arguments, newMethod)
                <= MetaClassHelper.calculateParameterDistance(arguments, oldMethod));
    }

    /**
     * Indicates whether this meta class finished initialization.
     *
     * @return {@code true} once initialization completed
     */
    protected boolean isInitialized() {
        return initialized;
    }

    /**
     * Updates the initialization flag for this meta class.
     *
     * @param initialized the new initialization state
     */
    protected void setInitialized(boolean initialized) {
        this.initialized = initialized;
    }

    /**
     * @return {@code false}: add method
     *         {@code null} : ignore method
     *         {@code true} : replace
     */
    private static Boolean getMatchKindForCategory(final MetaMethod aMethod, final MetaMethod categoryMethod) {
        CachedClass[] paramTypes1 = aMethod.getParameterTypes();
        CachedClass[] paramTypes2 = categoryMethod.getParameterTypes();
        int n = paramTypes1.length;
        if (n != paramTypes2.length) return Boolean.FALSE;
        for (int i = 0; i < n; i += 1) {
            if (paramTypes1[i] != paramTypes2[i]) return Boolean.FALSE;
        }

        Class selfType1 = aMethod.getDeclaringClass().getTheClass();
        Class selfType2 = categoryMethod.getDeclaringClass().getTheClass();
        // replace if self type is the same or the category self type is more specific
        if (selfType1 == selfType2 || selfType1.isAssignableFrom(selfType2)) return Boolean.TRUE;
        // GROOVY-6363: replace if the private method self type is more specific
        if (aMethod.isPrivate() && selfType2.isAssignableFrom(selfType1)) return Boolean.TRUE;

        return null;
    }

    private static void filterMatchingMethodForCategory(FastArray list, MetaMethod method) {
        int len = list.size();
        if (len == 0) {
            list.add(method);
            return;
        }

        Object[] data = list.getArray();
        for (int j = 0; j != len; ++j) {
            MetaMethod aMethod = (MetaMethod) data[j];
            Boolean match = getMatchKindForCategory(aMethod, method);
            // true == replace
            if (Boolean.TRUE.equals(match)) {
                list.set(j, method);
                return;
                // null == ignore (we have a better method already)
            } else if (match == null) {
                return;
            }
        }
        // the cases true and null for a match are through, the
        // remaining case is false and that means adding the method
        // to our list
        list.add(method);
    }

    private MetaMethod findMethod(Method method) {
        CachedMethod cachedMethod = CachedMethod.find(method);
        return cachedMethod == null ? null : findMethod(cachedMethod);
    }

    /**
     * @return the matching method which should be found
     */
    private MetaMethod findMethod(CachedMethod aMethod) {
        Object methods = getMethods(theClass, aMethod.getName(), false);
        if (methods instanceof FastArray m) {
            final int len = m.size();
            final Object[] data = m.getArray();
            for (int i = 0; i != len; ++i) {
                MetaMethod method = (MetaMethod) data[i];
                if (method.isMethod(aMethod)) {
                    return method;
                }
            }
        } else {
            MetaMethod method = (MetaMethod) methods;
            if (method.getName().equals(aMethod.getName())
                    && method.getReturnType().equals(aMethod.getReturnType())
            // TODO && method.compatibleModifiers(method.getModifiers(), aMethod.getModifiers())
                    && MetaMethod.equal(method.getParameterTypes(), aMethod.getParameterTypes())) {
                return method;
            }
        }
        return aMethod;
    }

    /**
     * Chooses the correct method to use from a list of methods which match by
     * name.
     *
     * @param methodOrList the possible methods to choose from
     * @param arguments    the arguments
     */
    protected Object chooseMethod(String methodName, Object methodOrList, Class[] arguments) throws MethodSelectionException {
        return chooseMethod(methodName, methodOrList, arguments, null);
    }

    /**
     * Chooses as {@link #chooseMethod(String, Object, Class[])} does and, given the argument
     * values, prefers the candidates whose functional interfaces the method closures among
     * them can implement; a choice that is not cacheable by argument classes.
     */
    private Object chooseMethod(String methodName, Object methodOrList, Class[] arguments, Object[] values) throws MethodSelectionException {
        Object method = chooseMethodInternal(methodName, methodOrList, arguments, values);
        if (method instanceof GeneratedMetaMethod.Proxy)
            return ((GeneratedMetaMethod.Proxy) method).proxy();
        return method;
    }

    private Object chooseMethodInternal(String methodName, Object methodOrList, Class[] arguments, Object[] values) throws MethodSelectionException {
        if (methodOrList instanceof ParameterTypes) {
            if (((ParameterTypes) methodOrList).isValidMethod(arguments)) {
                return methodOrList;
            }
            return null;
        }

        var methods = (FastArray) methodOrList;
        if (methods == null) return null;
        int methodCount = methods.size();
        if (methodCount <= 0) {
            return null;
        } else if (methodCount == 1) {
            Object method = methods.get(0);
            if (((ParameterTypes) method).isValidMethod(arguments)) {
                return method;
            }
            return null;
        }
        if (arguments == null || arguments.length == 0) {
            var method = MetaClassHelper.chooseEmptyMethodParams(methods);
            if (method != null) {
                return method;
            }
            throw new MethodSelectionException(methodName, methods, arguments);
        }

        List<MetaMember> matchingMethods = new ArrayList<>(methodCount);
        Object[] methodArray = methods.getArray();
        for (int i = 0; i < methodCount; i += 1) {
            var method = (ParameterTypes & MetaMember) methodArray[i];
            if (method.isValidMethod(arguments)) {
                matchingMethods.add(method);
            }
        }
        methodCount = matchingMethods.size();
        if (methodCount == 0) {
            return null;
        } else if (methodCount == 1) {
            return matchingMethods.get(0);
        }
        matchingMethods = MetaClassHelper.filterByClosureArity(matchingMethods, arguments);
        if (values != null) {
            matchingMethods = MetaClassHelper.filterByMethodClosureArity(matchingMethods, values);
        }
        if (matchingMethods.size() == 1) {
            return matchingMethods.get(0);
        }
        return doChooseMostSpecificParams(theClass.getName(), methodName, matchingMethods, arguments, false);
    }

    /**
     * Chooses the most specific overload among matching parameter type candidates.
     *
     * @param theClassName the receiver class name used in diagnostics
     * @param name the method name
     * @param matchingMethods the candidate methods
     * @param arguments the runtime argument types
     * @param checkParameterCompatibility whether candidates should be filtered for compatibility first
     * @return the selected candidate, or {@code null} if none matches
     */
    protected static Object doChooseMostSpecificParams(final String theClassName, final String name, final List matchingMethods, final Class[] arguments, final boolean checkParameterCompatibility) {
        var matchesDistance = -1L;
        var matches = new LinkedList<>();
        for (Object method : matchingMethods) {
            var parameterTypes = (ParameterTypes) method;
            if (!checkParameterCompatibility || MetaClassHelper.parametersAreCompatible(arguments, parameterTypes.getNativeParameterTypes())) {
                long dist = MetaClassHelper.calculateParameterDistance(arguments, parameterTypes);
                matchesDistance = handleMatches(matchesDistance, matches, method, dist);
            }
        }

        int size = matches.size();
        if (size > 1) { // GROOVY-11258
            for (var iter = matches.iterator(); iter.hasNext(); ) {
                Object outer = iter.next(); // if redundant, remove
                for (Object inner : matches) {
                    if (inner == outer) continue;
                    Class<?>[] innerTypes = ((ParameterTypes) inner).getNativeParameterTypes();
                    Class<?>[] outerTypes = ((ParameterTypes) outer).getNativeParameterTypes();
                    if (!Arrays.equals(innerTypes, outerTypes) && MetaClassHelper.parametersAreCompatible(innerTypes, outerTypes)) {
                        iter.remove(); // for the given argument type(s), inner can accept everything that outer can
                        size -= 1;
                        break;
                    }
                }
            }
        }

        if (size == 0) {
            return null;
        }
        if (size == 1) {
            return matches.getFirst();
        }
        throw new GroovyRuntimeException(createErrorMessageForAmbiguity(theClassName, name, arguments, matches));
    }

    /**
     * Creates the diagnostic message for an ambiguous overload selection.
     *
     * @param theClassName the receiver class name
     * @param name the method name
     * @param arguments the runtime argument types
     * @param matches the ambiguous candidates
     * @return the ambiguity message
     */
    protected static String createErrorMessageForAmbiguity(String theClassName, String name, Class[] arguments, LinkedList matches) {
        StringBuilder msg = new StringBuilder("Ambiguous method overloading for method ");
        msg.append(theClassName).append("#").append(name)
                .append(".\nCannot resolve which method to invoke for ")
                .append(FormatHelper.toArrayString(arguments))
                .append(" due to overlapping prototypes between:");
        for (final Object match : matches) {
            CachedClass[] types = ((ParameterTypes) match).getParameterTypes();
            msg.append("\n\t").append(FormatHelper.toArrayString(types));
        }
        return msg.toString();
    }

    /**
     * Updates the current best-match set using the supplied distance metric.
     *
     * @param matchesDistance the best distance seen so far
     * @param matches the current best candidates
     * @param method the candidate method
     * @param dist the candidate distance
     * @return the updated best distance
     */
    protected static long handleMatches(long matchesDistance, LinkedList matches, Object method, long dist) {
        if (matches.isEmpty()) {
            matches.add(method);
            matchesDistance = dist;
        } else if (dist < matchesDistance) {
            matchesDistance = dist;
            matches.clear();
            matches.add(method);
        } else if (dist == matchesDistance) {
            matches.add(method);
        }
        return matchesDistance;
    }

    /**
     * Complete the initialisation process. After this method
     * is called no methods should be added to the metaclass.
     * Invocation of methods or access to fields/properties is
     * forbidden unless this method is called. This method
     * should contain any initialisation code, taking a longer
     * time to complete. An example is the creation of the
     * Reflector. It is suggested to synchronize this
     * method.
     */
    @Override
    public synchronized void initialize() {
        if (!isInitialized()) {
            reinitialize();
        }
    }

    /**
     * Rebuilds method, property and call-site state for this meta class.
     */
    protected synchronized void reinitialize() {
        fillMethodIndex();
        try {
            addProperties();
        } catch (Throwable t) {
            if (!AndroidSupport.isRunningAndroid()) {
                UncheckedThrow.rethrow(t);
            }
            // Introspection failure...
            // May happen in Android
        }
        setInitialized(true);
    }

    private void addProperties() {
        BeanInfo info;
        try {
            if (isBeanDerivative(theClass)) {
                info = Introspector.getBeanInfo(theClass, Introspector.IGNORE_ALL_BEANINFO);
            } else if (GroovyClassLoader.isGeneratedClassName(theClass)) {
                // Skip this class's BeanInfo. Superclass BeanInfo is still
                // read. The JDK still probes <name>Customizer; the defining
                // loader answers that probe for a generated name without
                // delegating it.
                info = Introspector.getBeanInfo(theClass, Introspector.IGNORE_IMMEDIATE_BEANINFO);
            } else {
                info = Introspector.getBeanInfo(theClass);
            }
        } catch (Exception e) {
            throw new GroovyRuntimeException("exception during bean introspection", e);
        }
        PropertyDescriptor[] descriptors = info.getPropertyDescriptors();
        // build up the metaproperties based on the public fields, property descriptors,
        // and the getters and setters
        setUpProperties(descriptors);
        addRecordProperties(info);

        EventSetDescriptor[] eventDescriptors = info.getEventSetDescriptors();
        for (EventSetDescriptor descriptor : eventDescriptors) {
            Method[] listenerMethods = descriptor.getListenerMethods();
            for (Method listenerMethod : listenerMethods) {
                final MetaMethod metaMethod = CachedMethod.find(descriptor.getAddListenerMethod());
                // GROOVY-5202
                // there might be a non-public listener of some kind
                // we skip that here
                if (metaMethod == null) continue;
                addToAllMethodsIfPublic(metaMethod);
                String name = listenerMethod.getName();
                if (listeners.containsKey(name)) {
                    listeners.put(name, AMBIGUOUS_LISTENER_METHOD);
                } else {
                    listeners.put(name, metaMethod);
                }
            }
        }
    }

    private void addRecordProperties(BeanInfo info) {
        VMPlugin plugin = VMPluginFactory.getPlugin();
        Set<String> componentNames = new HashSet<>(plugin.getRecordComponentNames(theClass));
        if (!componentNames.isEmpty()) {
            MethodDescriptor[] methodDescriptors = info.getMethodDescriptors();
            Map<String, MetaProperty> propIndex = subMap(classPropertyIndex, theCachedClass);
            for (MethodDescriptor md : methodDescriptors) {
                if (md.getMethod().getParameterCount() != 0) continue;
                String name = md.getName();
                if (componentNames.contains(name)) {
                    MetaMethod accessor = findMethod(md.getMethod());
                    if (accessor != null) {
                        createMetaBeanProperty(propIndex, name, true, accessor);
                    }
                }
            }
        }
    }

    private static boolean isBeanDerivative(Class theClass) {
        Class next = theClass;
        while (next != null) {
            if (Arrays.asList(next.getInterfaces()).contains(BeanInfo.class)) return true;
            next = next.getSuperclass();
        }
        return false;
    }

    private void addToAllMethodsIfPublic(final MetaMethod metaMethod) {
        if (metaMethod.isPublic())
            allMethods.add(metaMethod);
    }

    /**
     * Retrieves the list of MetaMethods held by the class. This list does not include MetaMethods added by groovy.lang.ExpandoMetaClass.
     *
     * @return A list of MetaMethods
     */
    @Override
    public List<MetaMethod> getMethods() {
        return allMethods;
    }

    /**
     * Retrieves the list of MetaMethods held by this class. This list includes MetaMethods added by groovy.lang.ExpandoMetaClass.
     *
     * @return A list of MetaMethods
     */
    @Override
    public List<MetaMethod> getMetaMethods() {
        return new ArrayList<>(newGroovyMethodsSet);
    }

    /**
     * Clears cached static method selections for the supplied method name.
     *
     * @param name the method name whose cache entries should be cleared
     */
    protected void dropStaticMethodCache(String name) {
        metaMethodIndex.clearCaches(name);
    }

    /**
     * Clears cached instance method selections for the supplied method name.
     *
     * @param name the method name whose cache entries should be cleared
     */
    protected void dropMethodCache(String name) {
        metaMethodIndex.clearCaches(name);
    }

    /**
     * Returns the ClassInfo for the contained Class
     *
     * @return The ClassInfo for the contained class.
     */
    public ClassInfo getClassInfo() {
        return theCachedClass.classInfo;
    }

    /**
     * Returns version of the contained Class
     *
     * @return The version of the contained class.
     */
    public int getVersion() {
        return theCachedClass.classInfo.getVersion();
    }

    /**
     * Increments version of the contained Class
     */
    public void incVersion() {
        theCachedClass.classInfo.incVersion();
    }

    /**
     * Retrieves a list of additional MetaMethods held by this class
     *
     * @return A list of MetaMethods
     */
    public MetaMethod[] getAdditionalMetaMethods() {
        return additionalMetaMethods;
    }

    /**
     * Searches the class hierarchy for a mutable meta-class bean property on the
     * missing-property path. Linked miss sites re-enter this walk live (no
     * SwitchPoint fan-out); see {@link IndyInvalidation}.
     *
     * @param propertyName the property name
     * @param theClass the class to start searching from
     * @return the matching bean property, or {@code null} if none is found
     */
    protected MetaBeanProperty findPropertyInClassHierarchy(String propertyName, CachedClass theClass) {
        if (theClass == null || theClass == ReflectionCache.OBJECT_CLASS)
            return null;

        final CachedClass superClass = theClass.getCachedSuperClass();
        if (superClass == null)
            return null;

        MetaBeanProperty property = null;

        MetaClass metaClass = this.registry.getMetaClass(superClass.getTheClass());
        if (metaClass instanceof MutableMetaClass) {
            property = getMetaPropertyFromMutableMetaClass(propertyName, metaClass);
            if (property == null) {
                if (superClass != ReflectionCache.OBJECT_CLASS) {
                    property = findPropertyInClassHierarchy(propertyName, superClass);
                }
                if (property == null) {
                    final Class[] interfaces = theClass.getTheClass().getInterfaces();
                    property = searchInterfacesForMetaProperty(propertyName, interfaces);
                }
            }
        }
        return property;
    }

    private MetaBeanProperty searchInterfacesForMetaProperty(String propertyName, Class[] interfaces) {
        MetaBeanProperty property = null;
        for (Class anInterface : interfaces) {
            MetaClass metaClass = registry.getMetaClass(anInterface);
            if (metaClass instanceof MutableMetaClass) {
                property = getMetaPropertyFromMutableMetaClass(propertyName, metaClass);
                if (property != null) break;
            }
            Class[] superInterfaces = anInterface.getInterfaces();
            if (superInterfaces.length > 0) {
                property = searchInterfacesForMetaProperty(propertyName, superInterfaces);
                if (property != null) break;
            }
        }
        return property;
    }

    private static MetaBeanProperty getMetaPropertyFromMutableMetaClass(String propertyName, MetaClass metaClass) {
        final boolean isModified = ((MutableMetaClass) metaClass).isModified();
        if (isModified) {
            final MetaProperty metaProperty = metaClass.getMetaProperty(propertyName);
            if (metaProperty instanceof MetaBeanProperty)
                return (MetaBeanProperty) metaProperty;
        }
        return null;
    }

    /**
     * Searches for a matching mixin method.
     *
     * @param methodName the method name
     * @param arguments the parameter types
     * @return the matching mixin method, or {@code null} if none is found
     */
    protected MetaMethod findMixinMethod(String methodName, Class[] arguments) {
        return null;
    }

    /**
     * Searches a meta-class hierarchy for the most specific visible method on the
     * <em>missing-method</em> path.
     * <p>
     * For a starting {@link MetaClassImpl}, the walk opens only when some strong
     * MetaClass in the receiver hierarchy is a modified {@link MutableMetaClass}
     * (typically {@link ExpandoMetaClass}). This is how patterns such as
     * {@code Object.metaClass.foo = …} / parent EMC methods become visible on
     * subclass receivers without giving every subtype its own EMC.
     * <p>
     * <b>6.0 (GROOVY-12191):</b> this walk is retained. Linked miss sites re-enter
     * it live without SwitchPoint fan-out — see
     * {@link IndyInvalidation}.
     *
     * @param instanceKlazz the runtime receiver class
     * @param methodName the method name
     * @param arguments the parameter types
     * @param metaClass the starting meta class
     * @return the selected method, or {@code null} if none matches
     */
    protected static MetaMethod findMethodInClassHierarchy(Class instanceKlazz, String methodName, Class[] arguments, MetaClass metaClass) {
out:    if (metaClass instanceof MetaClassImpl metaClassImpl) {
            for (ClassInfo ci : metaClassImpl.theCachedClass.getHierarchy()) {
                if (ci.getStrongMetaClass() instanceof MutableMetaClass mmc && mmc.isModified()) {
                    break out;
                }
            }
            return null;
        }

        final Class<?> superClass, theClass = metaClass.getTheClass();
        if (theClass.isArray() && !theClass.getComponentType().isPrimitive() && theClass.getComponentType() != Object.class) {
            superClass = Object[].class;
        } else if (theClass.isInterface()) {
            superClass = Object.class;
        } else {
            superClass = theClass.getSuperclass();
        }

        MetaMethod method = null;
        if (superClass != null) {
            MetaClass superMetaClass = GroovySystem.getMetaClassRegistry().getMetaClass(superClass);
            method = findMethodInClassHierarchy(instanceKlazz, methodName, arguments, superMetaClass);
        }

        method = getMetaMethod(instanceKlazz, methodName, arguments, metaClass, method);

        return method;
    }

    private static MetaMethod getMetaMethod(Class instanceKlazz, String methodName, Class[] arguments, MetaClass metaClass, MetaMethod method) {
        MetaMethod infMethod = null;
        for (Class face : metaClass.getTheClass().getInterfaces()) {
            MetaClass faceMetaClass = GroovySystem.getMetaClassRegistry().getMetaClass(face);
            infMethod = getMetaMethod(instanceKlazz, methodName, arguments, faceMetaClass, infMethod);
        }
        if (infMethod != null) {
            method = (method == null ? infMethod : mostSpecific(method, infMethod, instanceKlazz));
        }

        method = findSubClassMethod(instanceKlazz, methodName, arguments, metaClass, method);

        method = findOwnMethod(instanceKlazz, methodName, arguments, metaClass, method);

        return method;
    }

    private static MetaMethod findSubClassMethod(Class instanceKlazz, String methodName, Class[] arguments, MetaClass metaClass, MetaMethod method) {
        if (metaClass instanceof MetaClassImpl metaClassImpl) {
            var result = metaClassImpl.getSubclassMetaMethods(methodName);
            if (result instanceof MetaMethod mm) {
                method = findSubClassMethod(instanceKlazz, arguments, method, mm);
            } else if (result instanceof FastArray arr) {
                for (int i = 0; i < arr.size(); i += 1) {
                    method = findSubClassMethod(instanceKlazz, arguments, method, (MetaMethod) arr.get(i));
                }
            }
        }
        return method;
    }

    private static MetaMethod findSubClassMethod(Class instanceKlazz, Class[] arguments, MetaMethod method, MetaMethod m) {
        if (m.getDeclaringClass().getTheClass().isAssignableFrom(instanceKlazz) && m.isValidExactMethod(arguments)) {
            method = (method == null ? m : mostSpecific(method, m, instanceKlazz));
        }
        return method;
    }

    private static MetaMethod mostSpecific(MetaMethod method, MetaMethod newMethod, Class instanceKlazz) {
        Class<?> newMethodC = newMethod.getDeclaringClass().getTheClass();
        if (!newMethodC.isAssignableFrom(instanceKlazz)) {
            return method;
        }
        Class<?> methodC = method.getDeclaringClass().getTheClass();
        if (newMethodC == methodC) {
            return newMethod;
        }
        if (newMethodC.isAssignableFrom(methodC)) {
            return method;
        }
        if (methodC.isAssignableFrom(newMethodC)) {
            return newMethod;
        }
        return newMethod;
    }

    /**
     * Chooses the best method declared directly on the supplied meta class.
     *
     * @param instanceKlazz the runtime receiver class
     * @param methodName the method name
     * @param arguments the parameter types
     * @param metaClass the meta class being inspected
     * @param method the current best method candidate
     * @return the updated best method candidate
     */
    protected static MetaMethod findOwnMethod(Class instanceKlazz, String methodName, Class[] arguments, MetaClass metaClass, MetaMethod method) {
        if (instanceKlazz != metaClass.getTheClass()) {
            MetaMethod ownMethod = metaClass.pickMethod(methodName, arguments);
            if (ownMethod != null && !isPrivate(ownMethod, instanceKlazz)) { // GROOVY-10198
                method = (method == null ? ownMethod : mostSpecific(method, ownMethod, instanceKlazz));
            }
        }
        return method;
    }

    private static boolean isPrivate(MetaMethod method, Class instanceKlazz) {
        return method.isPrivate() || (method.isPackagePrivate() && !inSamePackage(method.getDeclaringClass().getTheClass(), instanceKlazz));
    }

    /**
     * Returns subclass-scoped meta methods contributed by specialized meta classes.
     *
     * @param methodName the method name
     * @return subclass methods for the name, or {@code null} if none are registered
     */
    protected Object getSubclassMetaMethods(String methodName) {
        return null;
    }

    private abstract class MethodIndexAction {
        /**
         * Iterates every indexed method cache entry that is visible to this action.
         */
        public void iterate() {
            for (Map.Entry<Class<?>, Map<String, MetaMethodIndex.Cache>> classEntry : metaMethodIndex.indexMap.entrySet()) {
                Class<?> clazz = classEntry.getKey();
                if (skipClass(clazz)) continue;
                var header = classEntry.getValue();
                for (MetaMethodIndex.Cache nameEntry : header.values()) {
                    methodNameAction(clazz, nameEntry);
                }
            }
        }

        /**
         * Applies the action to the cached methods for a single class and method name.
         *
         * @param clazz the declaring class represented by the cache entry
         * @param methods the cached methods for one name on that class
         */
        public abstract void methodNameAction(Class<?> clazz, MetaMethodIndex.Cache methods);

        /**
         * Determines whether a class should be skipped while iterating method indexes.
         *
         * @param clazz the class being considered
         * @return {@code true} to skip the class
         */
        public boolean skipClass(final Class<?> clazz) {
            return false;
        }
    }

    /**
     * Retrieves a property on the given object for the specified arguments.
     *
     * @param object   The Object which the property is being retrieved from
     * @param property The name of the property
     * @return The property's value
     */
    @Override
    public Object getProperty(Object object, String property) {
        return getProperty(theClass, object, property, false, false);
    }

    /**
     * Sets a property on the given object for the specified arguments.
     *
     * @param object   The Object which the property is being retrieved from
     * @param property The name of the property
     * @param newValue The new value
     */
    @Override
    public void setProperty(Object object, String property, Object newValue) {
        setProperty(theClass, object, property, newValue, false, false);
    }

    /**
     * Retrieves the value of an attribute (field). This method is to support the Groovy runtime and not for general client API usage.
     *
     * @param object    The object to get the attribute from
     * @param attribute The name of the attribute
     * @return The attribute value
     */
    @Override
    public Object getAttribute(final Object object, final String attribute) {
        return getAttribute(theClass, object, attribute, false, false);
    }

    /**
     * Sets the value of an attribute (field). This method is to support the Groovy runtime and not for general client API usage.
     *
     * @param object    The object to get the attribute from
     * @param attribute The name of the attribute
     * @param newValue  The new value of the attribute
     */
    @Override
    public void setAttribute(final Object object, final String attribute, final Object newValue) {
        setAttribute(theClass, object, attribute, newValue, false, false);
    }

    /**
     * Selects a method by name and argument classes. This method
     * does not search for an exact match, it searches for a compatible
     * method. For this the method selection mechanism is used as provided
     * by the implementation of this MetaClass. pickMethod may or may
     * not be used during the method selection process when invoking a method.
     * There is no warranty for that.
     *
     * @param methodName the name of the method to pick
     * @param arguments  the method arguments
     * @return a matching MetaMethod or null
     * @throws GroovyRuntimeException if there is more than one matching method
     */
    @Override
    public MetaMethod pickMethod(String methodName, Class[] arguments) {
        return getMethodWithoutCaching(theClass, methodName, arguments, false);
    }

    /**
     * indicates is the metaclass method invocation for non-static methods is done
     * through a custom invoker object.
     *
     * @return true - if the method invocation is not done by the metaclass itself
     */
    public boolean hasCustomInvokeMethod() {
        return invokeMethodMethod != null;
    }

    /**
     * indicates is the metaclass method invocation for static methods is done
     * through a custom invoker object.
     *
     * @return true - if the method invocation is not done by the metaclass itself
     */
    public boolean hasCustomStaticInvokeMethod() {
        return false;
    }

    /**
     * remove all method call cache entries. This should be done if a
     * method is added during runtime, but not by using a category.
     */
    protected void clearInvocationCaches() {
        metaMethodIndex.clearCaches();
    }

    private static class DummyMetaMethod extends MetaMethod {

        /** {@inheritDoc} */
        @Override
        public int getModifiers() {
            return 0;
        }

        /** {@inheritDoc} */
        @Override
        public String getName() {
            return null;
        }

        /** {@inheritDoc} */
        @Override
        public Class getReturnType() {
            return null;
        }

        /** {@inheritDoc} */
        @Override
        public CachedClass getDeclaringClass() {
            return null;
        }

        /** {@inheritDoc} */
        @Override
        public Object invoke(Object object, Object[] arguments) {
            return null;
        }
    }

    private Tuple2<Object, MetaMethod> invokeMethod(MetaMethod method,
                                                    Object delegate,
                                                    Closure closure,
                                                    String methodName,
                                                    Class[] argClasses,
                                                    Object[] originalArguments,
                                                    Object owner) {
        if (method == null && delegate != closure && delegate != null) {
            MetaClass delegateMetaClass = lookupObjectMetaClass(delegate);
            method = delegateMetaClass.pickMethod(methodName, argClasses);
            if (method != null)
                return tuple(delegateMetaClass.invokeMethod(delegate, methodName, originalArguments), method);
        }
        if (method == null && owner != closure && owner != null) {
            MetaClass ownerMetaClass = lookupObjectMetaClass(owner);
            method = ownerMetaClass.pickMethod(methodName, argClasses);
            if (method != null)
                return tuple(ownerMetaClass.invokeMethod(owner, methodName, originalArguments), method);
        }

        return tuple(InvokeMethodResult.NONE, method);
    }

    private enum InvokeMethodResult {
        /**
         * Marker used when a delegated closure method lookup did not resolve a method.
         */
        NONE
    }

    /**
     * Indicates whether permissive property access semantics are enabled.
     *
     * @return {@code true} if missing getters may still resolve fields or map entries
     */
    public boolean isPermissivePropertyAccess() {
        return permissivePropertyAccess;
    }

    /**
     * Enables or disables permissive property access semantics.
     *
     * @param permissivePropertyAccess the new permissive-property-access flag
     */
    public void setPermissivePropertyAccess(boolean permissivePropertyAccess) {
        this.permissivePropertyAccess = permissivePropertyAccess;
    }
}
