package org.fit4j.async.internal

import org.fit4j.async.AsyncProbe
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

internal class DefaultAsyncProbe<T>(
    private val caller: AsyncCallerExecutor,
    timeout: Duration,
) : AsyncProbe<T> {

    private val timeoutNanos = timeout.toNanos().also { require(it > 0) { "Probe timeout must be positive" } }
    // Leave time for the coordinator to report its own timeout and open the gate.
    private val safetyTimeoutNanos = maxOf(Duration.ofSeconds(15), timeout.plusSeconds(1)).toNanos()
    private val used = AtomicBoolean()
    private val entered = CompletableFuture<ThreadSnapshot>()
    private val release = CountDownLatch(1)

    @Volatile
    private var callerThread: ThreadSnapshot? = null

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
        val worker = ThreadSnapshot(Thread.currentThread())
        entered.complete(worker)
        // A caller running its own task cannot return until this method exits.
        checkSeparateThread(worker)
        try {
            check(release.await(safetyTimeoutNanos, NANOSECONDS)) { "Business operation was not released" }
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        }
    }

    private fun checkSeparateThread(worker: ThreadSnapshot) {
        val invoking = checkNotNull(callerThread) { "Service invocation has not started" }
        check(worker.id != invoking.id) {
            "Business operation ran inline on the caller thread. " +
                "Caller: ${invoking.name} (id=${invoking.id}), worker: ${worker.name} (id=${worker.id}). " +
                "Check for synchronous execution or CallerRunsPolicy."
        }
    }

    internal fun invokeAndVerifyAsyncExecution(
        invocation: Callable<CompletableFuture<T>>,
    ): CompletableFuture<T> {
        check(used.compareAndSet(false, true)) { "An async probe can only be verified once" }
        val start = System.nanoTime()
        fun remaining() = timeoutNanos - (System.nanoTime() - start)

        try {
            val returned = caller.submit {
                callerThread = ThreadSnapshot(Thread.currentThread())
                invocation.call()
            }
            returned.whenComplete { _, failure ->
                if (failure != null) entered.completeExceptionally(failure)
            }
            // An executor can capture the inline failure in the service future.
            val worker = try {
                entered.get(remaining(), NANOSECONDS)
            } catch (ex: TimeoutException) {
                if (returned.isDone) throw IllegalStateException("Business operation did not start", ex)
                throw ex
            }
            checkSeparateThread(worker)
            val serviceFuture = returned.get(remaining(), NANOSECONDS)
            check(!serviceFuture.isDone) { "Future completed while the business operation was held" }
            return serviceFuture
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        } finally {
            release.countDown()
        }
    }

    private class ThreadSnapshot(thread: Thread) {
        @Suppress("DEPRECATION") // Thread.threadId() is unavailable on Java 17.
        val id = thread.id
        val name = thread.name
    }
}
