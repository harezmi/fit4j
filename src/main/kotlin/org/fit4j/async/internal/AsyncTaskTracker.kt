package org.fit4j.async.internal

import org.fit4j.async.AsyncTaskInfo
import java.time.Duration
import java.util.Collections
import java.util.concurrent.TimeoutException

/** One test's submissions. Never hold the registration lock while waiting for a worker. */
internal class AsyncTaskTracker(private val executionId: String) {
    private val records = mutableListOf<AsyncTaskRecord>()
    private var finalizing = false
    private var closed = false

    val tasks: List<AsyncTaskRecord> get() = synchronized(this) { records.toList() }

    // Copy registration order first, then lock only one record at a time.
    fun snapshot(): List<AsyncTaskInfo> =
        Collections.unmodifiableList(tasks.mapIndexed { index, record -> record.snapshot(index + 1L) })

    @Synchronized
    fun register(record: AsyncTaskRecord) {
        check(!closed) { "Async task registration has closed for this test" }
        records.add(record)
    }

    @Synchronized
    fun beginFinalization(): Boolean {
        if (finalizing) return false
        finalizing = true
        return true
    }

    private fun timeoutFailure(timeout: Duration): TimeoutException {
        val pending = tasks.mapIndexedNotNull { index, record -> record.pendingDescription(index + 1) }
        return TimeoutException(buildString {
            append("Async tasks did not complete within $timeout. Execution ID: $executionId.")
            if (pending.isEmpty()) {
                append(" All tasks finished before diagnostics were collected.")
            } else {
                append("\nPending tasks (${pending.size}):\n")
                append(pending.joinToString("\n"))
            }
        })
    }

    fun awaitCompletion(timeout: Duration) = awaitCompletion(timeout, closeRegistration = false)

    fun awaitCompletionAndClose(timeout: Duration) = awaitCompletion(timeout, closeRegistration = true)

    private fun awaitCompletion(timeout: Duration, closeRegistration: Boolean) {
        fun closeOnFailure() {
            if (closeRegistration) synchronized(this) { closed = true }
        }

        try {
            val deadlineNanos = System.nanoTime() + timeout.toNanos()
            var index = 0
            while (true) {
                val record = synchronized(this) {
                    // A running parent can submit children while the test is waiting.
                    if (index == records.size) {
                        if (closeRegistration) closed = true
                        return
                    }
                    records[index++]
                }
                val remaining = deadlineNanos - System.nanoTime()
                if (!record.awaitCompletion(remaining)) {
                    break
                }
            }
        } catch (failure: Throwable) {
            closeOnFailure()
            if (failure is InterruptedException) Thread.currentThread().interrupt()
            throw failure
        }

        closeOnFailure()
        throw timeoutFailure(timeout)
    }
}
