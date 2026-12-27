package org.fit4j.async.internal

import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncTestSupport
import org.fit4j.context.Fit4jTestExecutionRegistry
import java.time.Duration

internal class DefaultAsyncTestSupport(
    private val caller: AsyncCallerExecutor,
    private val settings: AsyncSettings,
) : AsyncTestSupport {

    override fun <T> probe(): AsyncProbe<T> = createProbe(settings.probeTimeout)

    override fun <T> probe(timeout: Duration): AsyncProbe<T> {
        settings.validateProbeTimeout(timeout)
        return createProbe(timeout)
    }

    override fun awaitCompletion() = awaitTrackedTasks(null)

    override fun awaitCompletion(timeout: Duration) {
        settings.validateTimeout(timeout, "awaitCompletion timeout")
        awaitTrackedTasks(timeout)
    }

    private fun awaitTrackedTasks(overrideTimeout: Duration?) {
        val state = checkNotNull(Fit4jTestExecutionRegistry.currentState()) {
            "No active FIT execution. Call awaitCompletion() within an @FIT test with @EnableFit4jAsync."
        }
        val timeout = checkNotNull(state.asyncAwaitTimeout) {
            "Async tracking is unavailable. Use @FIT with @EnableFit4jAsync and fit4j.async.tracking.enabled=true."
        }
        state.asyncTracker.awaitCompletion(overrideTimeout ?: timeout)
    }

    private fun <T> createProbe(timeout: Duration): AsyncProbe<T> =
        DefaultAsyncProbe(caller, timeout, maxOf(settings.releaseTimeout, timeout.plusSeconds(1)))
}
