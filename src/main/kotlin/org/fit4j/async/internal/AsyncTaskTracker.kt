package org.fit4j.async.internal

import java.time.Duration
import java.util.concurrent.TimeoutException

/** One test's submissions. Never hold the registration lock while waiting for a worker. */
internal class AsyncTaskTracker {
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

    fun awaitCompletion(timeout: Duration) {
        val start = System.nanoTime()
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
                val remaining = timeout.toNanos() - (System.nanoTime() - start)
                if (!record.awaitCompletion(remaining)) {
                    throw TimeoutException("Async tasks did not complete within $timeout")
                }
            }
        } catch (failure: Throwable) {
            synchronized(this) { closed = true }
            if (failure is InterruptedException) Thread.currentThread().interrupt()
            throw failure
        }
    }
}
