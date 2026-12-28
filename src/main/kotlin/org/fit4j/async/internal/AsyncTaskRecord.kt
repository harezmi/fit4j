package org.fit4j.async.internal

import org.fit4j.async.AsyncTaskInfo
import org.fit4j.async.AsyncTaskState
import org.fit4j.async.AsyncThreadInfo
import org.fit4j.async.currentThreadInfo
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit.NANOSECONDS

/** One submission attempt, owned by the submitting execution state. */
internal class AsyncTaskRecord(val executorName: String, val submissionMethod: String) {
    enum class State(val publicState: AsyncTaskState) {
        SUBMITTING(AsyncTaskState.WAITING),
        QUEUED(AsyncTaskState.WAITING),
        RUNNING(AsyncTaskState.RUNNING),
        COMPLETED(AsyncTaskState.COMPLETED),
        CANCELLED(AsyncTaskState.CANCELLED),
        REJECTED(AsyncTaskState.REJECTED),
    }

    private val submittedAt = System.nanoTime()
    private var worker: AsyncThreadInfo? = null
    private val finished = CountDownLatch(1)

    fun awaitCompletion(remainingNanos: Long): Boolean = finished.await(remainingNanos, NANOSECONDS)

    @Volatile
    var state = State.SUBMITTING
        private set(value) {
            field = value
            if (!isPending) finished.countDown()
        }

    @Volatile
    var cancellationRequested = false
        private set

    private val isPending: Boolean
        get() = when (state) {
            State.SUBMITTING, State.QUEUED, State.RUNNING -> true
            State.COMPLETED, State.CANCELLED, State.REJECTED -> false
        }

    @Synchronized
    fun snapshot(id: Long) = AsyncTaskInfo(id, executorName, state.publicState, worker, cancellationRequested)

    @Synchronized
    fun pendingDescription(taskId: Int): String? {
        if (!isPending) return null
        val elapsed = Duration.ofNanos(System.nanoTime() - submittedAt)
        return buildString {
            append("Task #$taskId: executor=$executorName, method=$submissionMethod, state=$state, elapsed=$elapsed")
            worker?.name?.let { append(", worker=$it") }
            if (cancellationRequested) append(", cancellation requested")
        }
    }

    fun reject() = resolveSubmission(State.REJECTED)

    // A worker may already be running or finished when submission returns or throws.
    @Synchronized
    private fun resolveSubmission(outcome: State) {
        if (state == State.SUBMITTING) state = outcome
    }

    fun submit(submission: () -> Any?): Any? {
        val result = try {
            submission()
        } catch (failure: Throwable) {
            reject()
            throw failure
        }
        resolveSubmission(State.QUEUED)
        return when (result) {
            is CompletableFuture<*> -> result.also { future ->
                future.whenComplete { _, _ -> if (future.isCancelled) cancelled() }
            }
            is Future<*> -> observeCancellation(result)
            else -> result
        }
    }

    private fun <T> observeCancellation(future: Future<T>): Future<T> = object : Future<T> by future {
        override fun cancel(mayInterruptIfRunning: Boolean): Boolean {
            val accepted = future.cancel(mayInterruptIfRunning)
            if (accepted) cancelled()
            return accepted
        }
    }

    @Synchronized
    private fun cancelled() {
        cancellationRequested = true
        if (state == State.QUEUED) state = State.CANCELLED
    }

    @Synchronized
    private fun start() {
        if (state == State.CANCELLED) throw CancellationException()
        worker = currentThreadInfo()
        state = State.RUNNING
    }

    @Synchronized
    private fun complete() {
        state = State.COMPLETED
    }

    fun <T> run(task: () -> T): T {
        start()
        try {
            return task()
        } finally {
            complete()
        }
    }
}
