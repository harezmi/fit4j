package org.fit4j.async

import org.fit4j.async.internal.Fit4jTaskDecorator
import org.springframework.core.task.TaskDecorator
import java.time.Duration
import java.util.concurrent.TimeoutException
import kotlin.jvm.JvmDefaultWithoutCompatibility

/** Provides execution probes, tracked FIT waits, execution history and test context propagation. */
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
     * Waits for all tracked work in the current FIT, including children registered before the
     * last task exits. Uses fit4j.async.tracking.await-timeout (10 seconds by default) per call.
     * Returns immediately for an empty scope. Later submissions remain allowed.
     *
     * Call from the test thread. Completion includes exceptional exits and does not imply success.
     * A failed wait does not cancel tasks or replace automatic verification.
     *
     * @throws IllegalStateException if there is no active tracked FIT scope
     * @throws TimeoutException if work remains when the budget expires
     * @throws InterruptedException if interrupted while waiting, with the interrupt flag restored
     */
    @Throws(TimeoutException::class, InterruptedException::class)
    fun awaitCompletion()

    /**
     * Like [awaitCompletion], with one [timeout] shared by all tracked tasks, including nested work.
     * This override applies only to this call. It leaves later waits, probes and finalization unchanged.
     *
     * @throws IllegalArgumentException if [timeout] is non-positive or cannot fit in nanoseconds
     * @throws IllegalStateException if there is no active tracked FIT scope
     * @throws TimeoutException if work remains when the budget expires
     * @throws InterruptedException if interrupted while waiting, with the interrupt flag restored
     */
    @Throws(TimeoutException::class, InterruptedException::class)
    fun awaitCompletion(timeout: Duration)

    /**
     * Returns an immutable snapshot of all tracked submissions in the current FIT, in registration
     * order across selected executors. An execution with no submissions returns an empty list.
     *
     * Reading does not wait for completion or clear history. Each entry is consistent, but tasks
     * can progress between entries. Later submissions and state changes leave this snapshot intact.
     *
     * @throws IllegalStateException if there is no active tracked FIT scope
     */
    fun executionHistory(): List<AsyncTaskInfo>

    /**
     * Captures the fit4j execution ID at submission and restores the worker's previous ID on exit.
     * Install on workers outside automatic or explicit selection. Compose with existing task decorators
     * using Spring's CompositeTaskDecorator. No probe is required.
     */
    fun taskDecorator(): TaskDecorator = Fit4jTaskDecorator
}
