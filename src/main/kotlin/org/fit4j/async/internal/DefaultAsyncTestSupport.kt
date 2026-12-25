package org.fit4j.async.internal

import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncTestSupport
import java.time.Duration

internal class DefaultAsyncTestSupport(
    private val caller: AsyncCallerExecutor,
    private val defaultTimeout: Duration,
    private val releaseTimeout: Duration,
) : AsyncTestSupport {

    init {
        validateTimeout(defaultTimeout)
        require(releaseTimeout > Duration.ZERO && releaseTimeout <= Duration.ofNanos(Long.MAX_VALUE)) {
            "fit4j.async.probe-release-timeout must be positive and fit in nanoseconds"
        }
    }

    override fun <T> probe(): AsyncProbe<T> = probe(defaultTimeout)

    override fun <T> probe(timeout: Duration): AsyncProbe<T> {
        validateTimeout(timeout)
        return DefaultAsyncProbe(caller, timeout, maxOf(releaseTimeout, timeout.plusSeconds(1)))
    }

    private fun validateTimeout(timeout: Duration) {
        require(timeout > Duration.ZERO && timeout <= Duration.ofNanos(Long.MAX_VALUE).minusSeconds(1)) {
            "Probe timeout (fit4j.async.timeout) must be positive and leave room for a one-second safety margin in nanoseconds"
        }
    }
}
