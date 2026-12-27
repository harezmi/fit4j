package org.fit4j.async.internal

import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncTestSupport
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

    private fun <T> createProbe(timeout: Duration): AsyncProbe<T> =
        DefaultAsyncProbe(caller, timeout, maxOf(settings.releaseTimeout, timeout.plusSeconds(1)))
}
