package org.fit4j.async.internal

import java.time.Duration
import java.util.concurrent.TimeoutException

/** One test's submissions. Never hold the registration lock while waiting for a worker. */
internal class AsyncTaskTracker(private val executionId: String) {
    private val records = mutableListOf<AsyncTaskRecord>()
    private var finalizing = false
    private var closed = false

    val tasks: List<AsyncTaskRecord> get() = synchronized(this) { records.toList() }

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
        val snapshot = synchronized(this) {
            closed = true
            records.toList()
        }
        val pending = snapshot.mapIndexedNotNull { index, record -> record.pendingDescription(index + 1) }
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

    fun awaitCompletion(timeout: Duration) {
        val deadlineNanos = System.nanoTime() + timeout.toNanos()
        var index = 0
        try {
            while (true) {
                val record = synchronized(this) {
                    // A running parent can submit children while the test is waiting.
                    if (index == records.size) {
                        closed = true
                        return
                    }
                    records[index++]
                }
                val remaining = deadlineNanos - System.nanoTime()
                if (!record.awaitCompletion(remaining)) {
                    throw timeoutFailure(timeout)
                }
            }
        } catch (failure: Throwable) {
            synchronized(this) { closed = true }
            if (failure is InterruptedException) Thread.currentThread().interrupt()
            throw failure
        }
    }
}
