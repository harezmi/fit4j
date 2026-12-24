package org.fit4j.async

import java.time.Duration

/** Creates independent, single-use probes for tests of asynchronous services. */
interface AsyncTestSupport {

    /** Creates a probe with the default verification timeout of five seconds. */
    fun <T> probe(): AsyncProbe<T>

    /** Creates a probe with a positive [timeout] shared by invocation and completion. */
    fun <T> probe(timeout: Duration): AsyncProbe<T>
}
