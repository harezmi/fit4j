package org.fit4j.async.internal

import org.fit4j.async.AsyncExecution
import org.fit4j.async.AsyncFailure
import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncThreadInfo
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

internal class DefaultAsyncProbe<T>(
    private val caller: AsyncCallerExecutor,
    private val timeout: Duration,
    releaseTimeout: Duration,
) : AsyncProbe<T> {

    private val timeoutNanos = timeout.toNanos()
    private val gate = ProbeGate(releaseTimeout)
    private val used = AtomicBoolean()
    private val entered = CompletableFuture<AsyncThreadInfo>()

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
        check(used.get() && !gate.isOpen) { "Probe is not active" }
        val worker = currentThreadInfo()
        entered.complete(worker)
        // A caller running its own task cannot return until this method exits.
        checkSeparateThread(worker)
        gate.awaitRelease()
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
        val result = verifyCompletion(invocation).getOrElse { throw ExecutionException(it) }
        return AsyncExecution(result, checkNotNull(callerThread), entered.join())
    }

    override fun verifyFailure(invocation: Callable<CompletableFuture<T>>): AsyncFailure {
        val cause = checkNotNull(verifyCompletion(invocation).exceptionOrNull()) {
            "Expected exceptional completion but the service future completed successfully"
        }
        return AsyncFailure(cause, checkNotNull(callerThread), entered.join())
    }

    override fun verifyFireAndForget(invocation: Runnable) {
        runOnce { start ->
            gate.use { verifyInvocation(start) { invocation.run() } }
        }
    }

    private fun verifyCompletion(invocation: Callable<CompletableFuture<T>>): Result<T> = runOnce { start ->
        val future = gate.use {
            verifyInvocation(start) {
                checkNotNull(invocation.call()) { "Service invocation returned a null future" }
            }.also(::checkPending)
        }
        awaitCompletion(future, start)
    }

    private fun <R> runOnce(verification: (Long) -> R): R {
        check(used.compareAndSet(false, true)) { "An async probe can only be verified once" }
        try {
            return verification(System.nanoTime())
        } catch (ex: InterruptedException) {
            Thread.currentThread().interrupt()
            throw ex
        }
    }

    private fun <R> CompletableFuture<R>.awaitInvocation(start: Long): R =
        try {
            awaitUntilDeadline(start)
        } catch (ex: ExecutionException) {
            // Translate before the gate closes so cleanup failures reach the caller as suppressed exceptions.
            throw ExecutionException("Service invocation failed synchronously", ex.serviceCause())
        }

    private fun awaitCompletion(future: CompletableFuture<T>, start: Long): Result<T> =
        try {
            Result.success(future.awaitUntilDeadline(start))
        } catch (ex: TimeoutException) {
            throw timeoutFailure(
                "Service future did not complete after the business operation was released",
                ex,
                entered.join(),
            )
        } catch (ex: ExecutionException) {
            Result.failure(ex.serviceCause())
        }

    private fun ExecutionException.serviceCause(): Throwable {
        // Remove only the wrapper from get(). The application may throw its own ExecutionException.
        val failure = cause ?: throw this
        if (failure is CancellationException || failure is RejectedExecutionException) throw failure
        return failure
    }

    private fun <R> CompletableFuture<R>.awaitUntilDeadline(start: Long): R {
        val remaining = timeoutNanos - (System.nanoTime() - start)
        if (remaining <= 0) throw TimeoutException()
        return get(remaining, NANOSECONDS)
    }

    private fun timeoutFailure(
        message: String,
        cause: TimeoutException,
        worker: AsyncThreadInfo? = null,
    ): IllegalStateException {
        return IllegalStateException(
            "$message. Timeout: $timeout. Caller: ${callerThread?.name ?: "not started"}, " +
                "worker: ${worker?.name ?: "not observed"}.",
            cause,
        )
    }

    private fun <R> verifyInvocation(start: Long, invocation: () -> R): R {
        val returned = caller.submit {
            callerThread = currentThreadInfo()
            invocation()
        }
        returned.whenComplete { _, failure ->
            if (failure != null) entered.completeExceptionally(failure)
        }
        val worker = try {
            entered.awaitInvocation(start).also(::checkSeparateThread)
        } catch (ex: TimeoutException) {
            val message = when {
                returned.isDone -> "Caller returned but the business operation did not start. " +
                    "Check mock arguments and the worker queue"
                callerThread == null -> "Caller task did not start"
                else -> "Caller did not return and the business operation did not start"
            }
            throw timeoutFailure(message, ex)
        }
        return try {
            returned.awaitInvocation(start)
        } catch (ex: TimeoutException) {
            throw timeoutFailure(
                "Business operation started but the caller did not return while processing was held. " +
                    "Check for join(), get(), or other blocking operations",
                ex,
                worker,
            )
        }
    }

    private fun checkPending(serviceFuture: CompletableFuture<T>) {
        check(!serviceFuture.isDone) {
            val state = when {
                serviceFuture.isCancelled -> "cancelled"
                serviceFuture.isCompletedExceptionally -> "failed"
                else -> "successful"
            }
            "Future completed while the business operation was held (state: $state)"
        }
    }

    @Suppress("DEPRECATION") // Thread.threadId() is unavailable on Java 17.
    private fun currentThreadInfo() = Thread.currentThread().let { AsyncThreadInfo(it.id, it.name) }
}
