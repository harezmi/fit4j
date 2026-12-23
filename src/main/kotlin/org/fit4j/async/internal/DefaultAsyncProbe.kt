package org.fit4j.async.internal

import org.fit4j.async.AsyncProbe
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.atomic.AtomicBoolean

internal class DefaultAsyncProbe<T>(
    private val caller: AsyncCallerExecutor,
    timeout: Duration,
) : AsyncProbe<T> {

    private val timeoutNanos = timeout.toNanos().also { require(it > 0) { "Probe timeout must be positive" } }
    // Leave time for the coordinator to report its own timeout and open the gate.
    private val safetyTimeoutNanos = maxOf(Duration.ofSeconds(15), timeout.plusSeconds(1)).toNanos()
    private val used = AtomicBoolean()
    private val entered = CountDownLatch(1)
    private val release = CountDownLatch(1)

    override fun holdReturning(result: T): T {
        hold()
        return result
    }

    override fun holdThrowing(exception: Throwable): T {
        hold()
        throw exception
    }

    private fun hold() {
        check(used.get() && release.count != 0L) { "Probe is not active" }
        entered.countDown()
        try {
            check(release.await(safetyTimeoutNanos, NANOSECONDS)) { "Business operation was not released" }
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        }
    }

    internal fun invokeAndVerifyAsyncExecution(
        invocation: Callable<CompletableFuture<T>>,
    ): CompletableFuture<T> {
        check(used.compareAndSet(false, true)) { "An async probe can only be verified once" }
        val start = System.nanoTime()
        fun remaining() = timeoutNanos - (System.nanoTime() - start)

        try {
            val serviceFuture = caller.submit(invocation).get(remaining(), NANOSECONDS)
            check(entered.await(remaining(), NANOSECONDS)) { "Business operation did not start" }
            check(!serviceFuture.isDone) { "Future completed while the business operation was held" }
            return serviceFuture
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } finally {
            release.countDown()
        }
    }
}
