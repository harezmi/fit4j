package org.fit4j.async.internal

import org.fit4j.async.AsyncExecution
import org.fit4j.async.AsyncFailure
import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncThreadInfo
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

internal class DefaultAsyncProbe<T>(
    private val caller: AsyncCallerExecutor,
    private val timeout: Duration,
) : AsyncProbe<T> {

    private val timeoutNanos = timeout.toNanos().also { require(it > 0) { "Probe timeout must be positive" } }
    // Leave time for the coordinator to report its own timeout and open the gate.
    private val safetyTimeoutNanos = maxOf(Duration.ofSeconds(15), timeout.plusSeconds(1)).toNanos()
    private val used = AtomicBoolean()
    private val entered = CompletableFuture<AsyncThreadInfo>()
    private val release = CountDownLatch(1)

    @Volatile
    private var callerThread: AsyncThreadInfo? = null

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
        val worker = currentThreadInfo()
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

    private fun checkSeparateThread(worker: AsyncThreadInfo) {
        val invoking = checkNotNull(callerThread) { "Service invocation has not started" }
        check(worker.id != invoking.id) {
            "Business operation ran inline on the caller thread. " +
                "Caller: ${invoking.name} (id=${invoking.id}), worker: ${worker.name} (id=${worker.id}). " +
                "Check for synchronous execution or CallerRunsPolicy."
        }
    }

    override fun verifyFuture(invocation: Callable<CompletableFuture<T>>): AsyncExecution<T> {
        val result = verify(invocation).getOrElse { throw ExecutionException(it) }
        return AsyncExecution(result, checkNotNull(callerThread), entered.join())
    }

    override fun verifyFailure(invocation: Callable<CompletableFuture<T>>): AsyncFailure {
        val cause = checkNotNull(verify(invocation).exceptionOrNull()) {
            "Expected exceptional completion but the service future completed successfully"
        }
        return AsyncFailure(cause, checkNotNull(callerThread), entered.join())
    }

    private fun verify(invocation: Callable<CompletableFuture<T>>): Result<T> {
        check(used.compareAndSet(false, true)) { "An async probe can only be verified once" }
        val start = System.nanoTime()

        try {
            val future = invokeAndVerifyAsyncExecution(invocation, start)
            return awaitCompletion(future, remaining(start))
        } catch (ex: ExecutionException) {
            // Only the outer invocation can fail here. The service future is handled separately.
            throw ExecutionException("Service invocation failed synchronously", ex.serviceCause())
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        }
    }

    private fun awaitCompletion(future: CompletableFuture<T>, remainingNanos: Long): Result<T> =
        try {
            Result.success(future.get(remainingNanos, NANOSECONDS))
        } catch (ex: ExecutionException) {
            Result.failure(ex.serviceCause())
        }

    private fun ExecutionException.serviceCause(): Throwable {
        // Remove only the wrapper from get(). The application may throw its own ExecutionException.
        val failure = cause ?: throw this
        if (failure is CancellationException || failure is RejectedExecutionException) throw failure
        return failure
    }

    private fun remaining(start: Long) = timeoutNanos - (System.nanoTime() - start)

    private fun invokeAndVerifyAsyncExecution(
        invocation: Callable<CompletableFuture<T>>,
        start: Long,
    ): CompletableFuture<T> {
        try {
            val returned = caller.submit {
                callerThread = currentThreadInfo()
                checkNotNull(invocation.call()) { "Service invocation returned a null future" }
            }
            returned.whenComplete { _, failure ->
                if (failure != null) entered.completeExceptionally(failure)
            }
            val worker = try {
                entered.get(remaining(start), NANOSECONDS).also(::checkSeparateThread)
            } catch (ex: TimeoutException) {
                if (returned.isDone) throw IllegalStateException("Business operation did not start", ex)
                throw ex
            }
            val serviceFuture = try {
                returned.get(remaining(start), NANOSECONDS)
            } catch (ex: TimeoutException) {
                throw IllegalStateException(
                    "Business operation started but the caller did not return within $timeout " +
                        "while processing was held. Caller: ${callerThread?.name}, worker: ${worker.name}. " +
                        "Check for join(), get(), or other blocking operations.",
                    ex,
                )
            }
            check(!serviceFuture.isDone) {
                val state = when {
                    serviceFuture.isCancelled -> "cancelled"
                    serviceFuture.isCompletedExceptionally -> "failed"
                    else -> "successful"
                }
                "Future completed while the business operation was held (state: $state)"
            }
            return serviceFuture
        } finally {
            release.countDown()
        }
    }

    @Suppress("DEPRECATION") // Thread.threadId() is unavailable on Java 17.
    private fun currentThreadInfo() = Thread.currentThread().let { AsyncThreadInfo(it.id, it.name) }
}
