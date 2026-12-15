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
package org.codehaus.groovy.reflection

import groovy.transform.CompileStatic
import org.junit.jupiter.api.Test

import java.lang.reflect.Method
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

final class CachedMethodTest {

    @Test
    void testCompareTo() {
        int methodCount = String.metaClass.methods.size()
        int uniqueCount = String.metaClass.methods.unique().size()

        assert methodCount == uniqueCount
    }

    // GROOVY-11293
    @Test
    void testIsVargsMethod() {
        def cachedMethod = new CachedMethod(String.getMethod('join', CharSequence, CharSequence[]))

        assert cachedMethod.isVargsMethod()
    }

    @CompileStatic
    @Test
    void testIsVargsMethodConcurrentInitialization() {
        Method joinMethod = String.getMethod('join', CharSequence, CharSequence[])
        Class[] varargArgTypes = [CharSequence, CharSequence] as Class[]
        // Warm ReflectionCache so concurrent getParametersTypes0() calls race directly on setParametersTypes()
        ReflectionCache.getCachedClass(CharSequence)
        ReflectionCache.getCachedClass(CharSequence[])

        int iterations = 50_000
        CachedMethod[] methods = new CachedMethod[iterations]
        for (int i = 0; i < iterations; i++) {
            methods[i] = new CachedMethod(joinMethod)
        }

        AtomicInteger readerReady = new AtomicInteger(-1)
        AtomicInteger initStarted = new AtomicInteger(-1)
        AtomicBoolean stopped = new AtomicBoolean(false)
        AtomicInteger observedFalse = new AtomicInteger(0)

        ExecutorService executor = Executors.newFixedThreadPool(2)
        try {
            Future<?> initializer = executor.submit({ ->
                try {
                    for (int i = 0; i < iterations && !stopped.get(); i++) {
                        while (readerReady.get() < i && !stopped.get()) {
                            // spin to align concurrent initialization and read
                        }
                        initStarted.set(i)
                        methods[i].getParameterTypes()
                    }
                } catch (Throwable t) {
                    stopped.set(true)
                    throw t
                }
            } as Runnable)

            Future<?> reader = executor.submit({ ->
                try {
                    for (int i = 0; i < iterations && !stopped.get(); i++) {
                        readerReady.set(i)
                        while (initStarted.get() < i && !stopped.get()) {
                            // spin to align concurrent initialization and read
                        }
                        if (!methods[i].isVargsMethod() || !methods[i].isValidMethod(varargArgTypes)) {
                            observedFalse.incrementAndGet()
                        }
                    }
                } catch (Throwable t) {
                    stopped.set(true)
                    throw t
                }
            } as Runnable)

            initializer.get(30, TimeUnit.SECONDS)
            reader.get(30, TimeUnit.SECONDS)
        } finally {
            stopped.set(true)
            executor.shutdownNow()
        }

        assert observedFalse.get() == 0 : "Observed uninitialized isVargsMethod == false ${observedFalse.get()} / ${iterations} times"
    }

    @Test
    void testIsCallerSensitive_plainMethodIsNot() {
        def cachedMethod = new CachedMethod(String.getMethod('length'))
        assert !cachedMethod.callerSensitive
    }

    @Test
    void testIsCallerSensitive_jdkCallerSensitiveAnnotation() {
        def cachedMethod = new CachedMethod(Class.getMethod('forName', String))
        assert cachedMethod.callerSensitive
    }

    @Test
    void testIsCallerSensitive_objectStreamDeclaringClass() {
        def cachedMethod = new CachedMethod(ObjectInputStream.getDeclaredMethod('readObject'))
        assert cachedMethod.callerSensitive
    }

    @Test
    void testIsCallerSensitive_objectOutputStreamDeclaringClass() {
        def cachedMethod = new CachedMethod(ObjectOutputStream.getDeclaredMethod('writeObject', Object))
        assert cachedMethod.callerSensitive
    }
}
