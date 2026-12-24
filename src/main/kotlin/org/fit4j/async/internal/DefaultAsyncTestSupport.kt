package org.fit4j.async.internal

import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncTestSupport
import java.time.Duration

internal class DefaultAsyncTestSupport(private val caller: AsyncCallerExecutor) : AsyncTestSupport {

    override fun <T> probe(): AsyncProbe<T> = probe(Duration.ofSeconds(5))

    override fun <T> probe(timeout: Duration): AsyncProbe<T> = DefaultAsyncProbe(caller, timeout)
}
