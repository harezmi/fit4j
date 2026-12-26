package org.fit4j.async

import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture

/**
 * Controls a business operation during one asynchronous execution check.
 * Call a hold method from the fake or mock that implements the operation.
 * All verification methods release the operation on exit. Verification timeouts raise
 * [IllegalStateException] with a [java.util.concurrent.TimeoutException] cause.
 * An interrupted wait restores the thread's interrupt flag before propagating the interruption.
 */
interface AsyncProbe<T> {

    /** Waits for the verification to release the operation, then returns [result]. */
    fun holdReturning(result: T): T

    /** Waits for release, then throws [exception]. The return type fits typed Java and Kotlin answers. */
    fun holdThrowing(exception: Throwable): T

    /**
     * Invokes the service on a separate caller thread. The caller must return a pending future
     * while a different thread is held in the core. Releases the core before awaiting the result.
     * The invocation must return a future. Its completion value is preserved, including null
     * for a nullable Kotlin type or a Java CompletableFuture<Void>.
     * This probe cannot be reused, including after failed verification.
     */
    fun verifyFuture(invocation: Callable<CompletableFuture<T>>): AsyncExecution<T>

    /**
     * Applies the same execution checks as [verifyFuture] and expects exceptional completion
     * after release. Inspect [AsyncFailure.cause] to verify the application exception.
     * Normal completion, synchronous failure, rejection, cancellation and verification timeout
     * all fail verification. This consumes the probe even when verification fails.
     */
    fun verifyFailure(invocation: Callable<CompletableFuture<T>>): AsyncFailure

    /**
     * Verifies that the caller returns while a different thread is held in the core.
     * Releases the core on exit. Does not wait for worker completion or intercept its errors.
     * Verify application error handlers separately. This consumes the probe.
     */
    fun verifyFireAndForget(invocation: Runnable)
}
