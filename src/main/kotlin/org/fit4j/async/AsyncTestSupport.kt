package org.fit4j.async

import java.time.Duration

/** Creates independent, single-use probes for tests of asynchronous services. */
interface AsyncTestSupport {

    /** Creates a probe with the default verification timeout of five seconds. */
    fun <T> probe(): AsyncProbe<T>

    /**
     * Creates a probe with one positive [timeout] shared by invocation, core entry and completion.
     * The timeout plus a one-second worker safety margin must fit in nanoseconds.
     */
    fun <T> probe(timeout: Duration): AsyncProbe<T>
}
