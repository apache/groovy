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
package org.apache.groovy.runtime.async;

import groovy.concurrent.AsyncScope;
import groovy.concurrent.Awaitable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Default implementation of {@link AsyncScope} providing structured
 * concurrency with configurable failure policy.
 * <p>
 * A dedicated lock guards the child task list and the closed flag jointly,
 * ensuring that {@link #async(Supplier)} and {@link #close()} cannot race.
 * Child futures are registered under the lock <em>before</em> task submission
 * (register-before-submit protocol), guaranteeing every child is joined or
 * cancelled by {@link #close()}.
 *
 * @see AsyncScope
 * @since 6.0.0
 */
public final class DefaultAsyncScope implements AsyncScope {

    private static final ScopedLocal<AsyncScope> CURRENT_SCOPE = ScopedLocal.newInstance();

    private static final int PRUNE_THRESHOLD = 64;

    private static final int TIMER_PENDING = 0;
    private static final int TIMER_STOPPED = 1;
    private static final int TIMER_FIRING = 2;
    private static final int TIMER_FIRED = 3;

    private final Object lock = new Object();
    private final List<CompletableFuture<?>> children = new ArrayList<>();
    // the thread running each child that has started and not yet finished, so that cancelling
    // the child can interrupt it: CompletableFuture.cancel ignores mayInterruptIfRunning
    private final Map<CompletableFuture<?>, Thread> runners = new IdentityHashMap<>();
    // the children whose runner this scope has interrupted, so only that interrupt is cleared
    private final Set<CompletableFuture<?>> interruptedRunners = Collections.newSetFromMap(new IdentityHashMap<>());
    private final List<DefaultAsyncScope> childScopes = new ArrayList<>();
    private boolean closed;
    // set by the first child that fails in a fail-fast scope: a child launched after it is not run
    private boolean failed;
    private final Executor executor;
    private final boolean failFast;
    private final AsyncScope parent;

    /**
     * Creates a scope that runs children on {@code executor}.
     * {@code executor} must be non-null. When {@code failFast} is true, a child that
     * completes with an error cancels the other registered children with interrupt,
     * also while {@link #close()} is waiting for them, and a child launched after that
     * failure is not run. The parent is {@link #current()}. When that
     * parent is a {@code DefaultAsyncScope} and is not closed, this scope is registered
     * as its child. No task is started here.
     *
     * @param executor the executor used for child tasks
     * @param failFast whether a failed child cancels the other registered children
     */
    public DefaultAsyncScope(Executor executor, boolean failFast) {
        Objects.requireNonNull(executor, "executor must not be null");
        this.executor = executor;
        this.failFast = failFast;
        this.parent = current();
        if (parent instanceof DefaultAsyncScope parentScope) {
            parentScope.registerChildScope(this);
        }
    }

    /**
     * Creates a scope on {@code executor} with fail-fast cancellation enabled.
     * Equivalent to {@link #DefaultAsyncScope(Executor, boolean) DefaultAsyncScope(executor, true)}.
     * <p>A null {@code executor} fails immediately.
     *
     * @param executor the executor used for child tasks
     */
    public DefaultAsyncScope(Executor executor) {
        this(executor, true);
    }

    /**
     * Creates a fail-fast scope on {@link AsyncSupport#getExecutor()}.
     * Equivalent to {@link #DefaultAsyncScope(Executor, boolean)
     * DefaultAsyncScope(AsyncSupport.getExecutor(), true)}.
     */
    public DefaultAsyncScope() {
        this(AsyncSupport.getExecutor(), true);
    }

    // ---- Static operations ----------------------------------------------

    /**
     * Returns the current scope, or {@code null} when no scope is bound.
     */
    public static AsyncScope current() {
        return CURRENT_SCOPE.orElse(null);
    }

    /**
     * Executes the supplier with the given scope as current,
     * restoring the previous binding afterwards.
     */
    public static <T> T withCurrent(AsyncScope scope, Supplier<T> supplier) {
        Objects.requireNonNull(supplier, "supplier must not be null");
        return CURRENT_SCOPE.where(scope, supplier);
    }

    // ---- Instance methods -----------------------------------------------

    @Override
    public AsyncScope getParent() {
        return parent;
    }

    @Override
    public <T> Awaitable<T> async(Supplier<T> supplier) {
        Objects.requireNonNull(supplier, "supplier must not be null");
        return launchChild(supplier);
    }

    @Override
    public int getChildCount() {
        synchronized (lock) {
            return children.size();
        }
    }

    @Override
    public void cancelAll() {
        List<CompletableFuture<?>> taskSnapshot;
        List<DefaultAsyncScope> scopeSnapshot;
        synchronized (lock) {
            taskSnapshot = new ArrayList<>(children);
            scopeSnapshot = new ArrayList<>(childScopes);
        }
        for (CompletableFuture<?> child : taskSnapshot) {
            cancel(child);
        }
        for (DefaultAsyncScope child : scopeSnapshot) {
            child.cancelAll();
        }
    }

    @Override
    public void close() {
        List<CompletableFuture<?>> snapshot;
        synchronized (lock) {
            if (closed) return;
            closed = true;
            snapshot = new ArrayList<>(children);
        }
        Throwable firstError = null;
        for (CompletableFuture<?> child : snapshot) {
            try {
                child.join();
            } catch (CancellationException ignored) {
                // Cancelled tasks are silently ignored
            } catch (CompletionException e) {
                Throwable cause = AsyncSupport.unwrap(e);
                if (cause instanceof CancellationException) {
                    continue;
                }
                if (firstError == null) {
                    firstError = cause;
                } else {
                    AsyncSupport.addSuppressedOnce(firstError, cause);
                }
            } catch (Exception e) {
                if (firstError == null) {
                    firstError = e;
                } else {
                    AsyncSupport.addSuppressedOnce(firstError, e);
                }
            }
        }
        // As StructuredTaskScope.close does, wait for the threads of cancelled children
        // too: cancelling a child interrupts its thread, but the task may not stop at once,
        // or at all if it ignores the interrupt, and it must not outlive the scope. An
        // interrupt does not end the wait; it is kept for the caller.
        boolean interrupted = false;
        synchronized (lock) {
            while (!runners.isEmpty()) {
                try {
                    lock.wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        // Deregister from parent
        if (parent instanceof DefaultAsyncScope parentScope) {
            parentScope.deregisterChildScope(this);
        }
        if (firstError != null) {
            throw AsyncSupport.rethrow(firstError);
        }
    }

    // ---- Internal -------------------------------------------------------

    /**
     * Core child-launch logic using register-before-submit protocol.
     * The CF is created and registered under the lock before work is
     * submitted, guaranteeing close() will always join it.
     */
    private <T> Awaitable<T> launchChild(Supplier<T> task) {
        CompletableFuture<T> cf = new CompletableFuture<>();

        synchronized (lock) {
            if (closed) {
                cf.cancel(true);
                throw new IllegalStateException(
                        "AsyncScope is closed — cannot launch new tasks");
            }
            if (failFast && failed) {
                // a sibling has already failed: the task is not run
                cf.cancel(true);
                return GroovyPromise.of(cf);
            }
            pruneCompleted();
            children.add(cf);
            if (failFast) {
                cf.whenComplete((v, err) -> {
                    if (err != null) {
                        synchronized (lock) {
                            if (!(AsyncSupport.unwrap(err) instanceof CancellationException)) {
                                failed = true;
                            }
                            // also once closed: close() may be waiting for the siblings
                            cancelAllLocked();
                        }
                    }
                });
            }
        }

        try {
            executor.execute(() -> {
                synchronized (lock) {
                    if (cf.isDone()) return; // cancelled before it started
                    runners.put(cf, Thread.currentThread());
                }
                T result = null;
                Throwable failure = null;
                try {
                    result = withCurrent(this, task);
                } catch (Throwable t) {
                    failure = t;
                } finally {
                    boolean interruptedByScope;
                    synchronized (lock) {
                        runners.remove(cf);
                        interruptedByScope = interruptedRunners.remove(cf);
                        lock.notifyAll(); // close() may be waiting for this thread
                    }
                    // no cancel can interrupt this thread from here on; clear the scope's own
                    // interrupt, which may have come too late for the task, so that it cannot
                    // reach whatever the thread runs next
                    if (interruptedByScope) {
                        Thread.interrupted();
                    }
                }
                if (failure == null) {
                    cf.complete(result);
                } else {
                    cf.completeExceptionally(failure);
                }
            });
        } catch (RuntimeException | Error e) {
            synchronized (lock) {
                children.remove(cf);
            }
            cf.completeExceptionally(e);
            throw e;
        }

        return GroovyPromise.of(cf);
    }

    private void cancelAllLocked() {
        for (CompletableFuture<?> child : children) {
            cancel(child);
        }
    }

    /**
     * Cancels a child and interrupts the thread running it, if it has started.
     */
    private void cancel(CompletableFuture<?> child) {
        if (child.cancel(true)) {
            synchronized (lock) {
                Thread runner = runners.get(child);
                if (runner != null) {
                    interruptedRunners.add(child);
                    runner.interrupt();
                }
            }
        }
    }

    private void pruneCompleted() {
        if (children.size() >= PRUNE_THRESHOLD) {
            children.removeIf(CompletableFuture::isDone);
        }
    }

    // ---- Child scope management -----------------------------------------

    void registerChildScope(DefaultAsyncScope child) {
        synchronized (lock) {
            if (!closed) {
                childScopes.add(child);
            }
        }
    }

    void deregisterChildScope(DefaultAsyncScope child) {
        synchronized (lock) {
            childScopes.remove(child);
        }
    }

    // ---- Timeout support ------------------------------------------------

    /**
     * Creates a scope with a timeout. If the body does not complete within
     * the duration, all children are cancelled and, once they have ended,
     * {@link TimeoutException} is thrown.
     */
    public static <T> T withScopeTimeout(Executor executor, Duration timeout,
                                          Function<AsyncScope, T> body) throws TimeoutException {
        Objects.requireNonNull(timeout, "timeout must not be null");
        Objects.requireNonNull(body, "body must not be null");
        var timerState = new AtomicInteger(TIMER_PENDING);
        Thread bodyThread = Thread.currentThread();
        DefaultAsyncScope scope = new DefaultAsyncScope(executor);
        ScheduledFuture<?> timer = null;
        T result;
        // The scope is closed by hand, as in AsyncScope.withScope: try-with-resources
        // would add a failure shared by the body and a child to its own suppressed list
        try {
            timer = AsyncSupport.getScheduler().schedule(() -> {
                if (timerState.compareAndSet(TIMER_PENDING, TIMER_FIRING)) {
                    try {
                        scope.cancelAll();
                    } finally {
                        bodyThread.interrupt();
                        timerState.set(TIMER_FIRED);
                    }
                }
            }, timeout.toMillis(), TimeUnit.MILLISECONDS);
            result = withCurrent(scope, () -> body.apply(scope));
        } catch (Throwable thrown) {
            // A checked exception from a Closure body arrives wrapped by its SAM coercion
            Throwable bodyError = AsyncSupport.unwrapUndeclared(thrown);
            if (stopTimer(timer, timerState) && !(bodyError instanceof Error)) {
                TimeoutException te = new TimeoutException("Scope timed out after " + timeout);
                te.initCause(bodyError);
                bodyError = te;
            }
            try {
                scope.close();
            } catch (Throwable closeError) {
                AsyncSupport.addSuppressedOnce(bodyError, closeError);
            }
            throw AsyncSupport.rethrow(bodyError);
        }
        stopTimer(timer, timerState);
        scope.close();
        return result;
    }

    /**
     * Stops a scope timer once the body has finished.
     *
     * @return whether the timer fired first
     */
    private static boolean stopTimer(ScheduledFuture<?> timer, AtomicInteger timerState) {
        if (timer != null) {
            timer.cancel(false);
        }
        if (timerState.compareAndSet(TIMER_PENDING, TIMER_STOPPED)) {
            return false;
        }
        // Wait for the timer's interrupt, then clear it, so it cannot reach the caller later
        while (timerState.get() != TIMER_FIRED) {
            Thread.onSpinWait();
        }
        Thread.interrupted();
        return true;
    }

    @Override
    public String toString() {
        synchronized (lock) {
            return "AsyncScope[children=" + children.size()
                    + ", closed=" + closed
                    + ", failFast=" + failFast + "]";
        }
    }
}
