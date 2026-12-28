package org.fit4j.async.internal

import org.fit4j.async.AsyncExecutionHistory
import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.AwaitCompletionFailedException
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

    override fun awaitCompletion() = awaitCompletionSafely {
        withTracking { tracker, timeout -> tracker.awaitCompletion(timeout) }
    }

    override fun awaitCompletion(timeout: Duration) = awaitCompletionSafely {
        settings.validateTimeout(timeout, "awaitCompletion timeout")
        withTracking { tracker, _ -> tracker.awaitCompletion(timeout) }
    }

    private inline fun awaitCompletionSafely(block: () -> Unit) {
        try {
            block()
        } catch (failure: Throwable) {
            throw AwaitCompletionFailedException(failure.message ?: "awaitCompletion failed", failure)
        }
    }

    override fun executionHistory(): AsyncExecutionHistory =
        withTracking { tracker, _ -> AsyncExecutionHistory(tracker.snapshot()) }

    private inline fun <T> withTracking(action: (AsyncTaskTracker, Duration) -> T): T {
        val state = checkNotNull(Fit4jTestExecutionRegistry.currentState()) {
            "No active FIT execution. Use async tracking within an @FIT test with @EnableFit4jAsync."
        }
        val timeout = checkNotNull(state.asyncAwaitTimeout) {
            "Async tracking is unavailable. Use @FIT with @EnableFit4jAsync and fit4j.async.tracking.enabled=true."
        }
        return action(state.asyncTracker, timeout)
    }

    private fun <T> createProbe(timeout: Duration): AsyncProbe<T> =
        DefaultAsyncProbe(caller, timeout, maxOf(settings.releaseTimeout, timeout.plusSeconds(1)))
}
