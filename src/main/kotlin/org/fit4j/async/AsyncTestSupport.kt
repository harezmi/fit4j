package org.fit4j.async

import org.fit4j.async.internal.Fit4jTaskDecorator
import org.springframework.core.task.TaskDecorator
import java.time.Duration
import kotlin.jvm.JvmDefaultWithoutCompatibility

/** Provides single-use execution probes and opt-in test context propagation. */
@JvmDefaultWithoutCompatibility
interface AsyncTestSupport {

    /** Creates a probe with the configured verification timeout (five seconds by default). */
    fun <T> probe(): AsyncProbe<T>

    /**
     * Creates a probe with one positive [timeout] shared by invocation, core entry and completion.
     * The timeout plus a one-second worker safety margin must fit in nanoseconds.
     */
    fun <T> probe(timeout: Duration): AsyncProbe<T>

    /**
     * Captures the fit4j execution ID at submission and restores the worker's previous ID on exit.
     * Install on workers outside automatic or explicit selection. Compose with existing task decorators
     * using Spring's CompositeTaskDecorator. No probe is required.
     */
    fun taskDecorator(): TaskDecorator = Fit4jTaskDecorator
}
