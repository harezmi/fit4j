package org.fit4j.async.internal

import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit.NANOSECONDS

/** One submission attempt, owned by the submitting execution state. */
internal class AsyncTaskRecord(val executorName: String, val submissionMethod: String) {
    enum class State { SUBMITTING, QUEUED, RUNNING, COMPLETED, CANCELLED, REJECTED }

    private val submittedAt = System.nanoTime()
    private var workerName: String? = null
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

    val isPending: Boolean
        get() = when (state) {
            State.SUBMITTING, State.QUEUED, State.RUNNING -> true
            else -> false
        }

    @Synchronized
    fun pendingDescription(taskId: Int): String? {
        if (!isPending) return null
        val elapsed = Duration.ofNanos(System.nanoTime() - submittedAt)
        return buildString {
            append("Task #$taskId: executor=$executorName, method=$submissionMethod, state=$state, elapsed=$elapsed")
            workerName?.let { append(", worker=$it") }
            if (cancellationRequested) append(", cancellation requested")
        }
    }

    @Synchronized
    fun reject() {
        if (state == State.SUBMITTING) state = State.REJECTED
    }

    fun submit(submission: () -> Any?): Any? {
        val result = try {
            submission()
        } catch (failure: Throwable) {
            reject()
            throw failure
        }
        // A fast worker can start or finish before the executor returns.
        synchronized(this) {
            if (state == State.SUBMITTING) state = State.QUEUED
        }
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

    fun <T> run(task: () -> T): T {
        synchronized(this) {
            if (state == State.CANCELLED) throw CancellationException()
            workerName = Thread.currentThread().name
            state = State.RUNNING
        }
        try {
            return task()
        } finally {
            synchronized(this) {
                state = State.COMPLETED
            }
        }
    }
}
