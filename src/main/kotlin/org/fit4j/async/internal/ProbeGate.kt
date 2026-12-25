package org.fit4j.async.internal

import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.NANOSECONDS
import java.util.concurrent.TimeoutException

/** The first release or worker failure determines the outcome for both sides of the gate. */
internal class ProbeGate(private val safetyTimeout: Duration) : AutoCloseable {

    private val outcome = CompletableFuture<IllegalStateException?>()

    val isOpen: Boolean get() = outcome.isDone

    fun awaitRelease() {
        val failure = try {
            outcome.get(safetyTimeout.toNanos(), NANOSECONDS)
        } catch (ex: TimeoutException) {
            val expired = IllegalStateException("Worker was not released within $safetyTimeout", ex)
            outcome.complete(expired)
            outcome.join()
        } catch (ex: InterruptedException) {
            outcome.complete(IllegalStateException("Worker interrupted while awaiting probe release", ex))
            Thread.currentThread().interrupt()
            throw ex
        }
        if (failure != null) throw failure
    }

    override fun close() {
        outcome.complete(null)
        outcome.join()?.let { throw it }
    }
}
