package org.fit4j.async

/**
 * [AsyncTestSupport.awaitCompletion] did not finish before work completed or the wait ended
 * unsuccessfully. Inspect [cause] for the specific reason:
 *
 * - [java.util.concurrent.TimeoutException] when tracked work remains after the budget expires
 * - [java.lang.InterruptedException] when the waiting thread is interrupted (flag restored)
 * - [IllegalStateException] when there is no active tracked FIT scope
 * - [IllegalArgumentException] when a duration override is non-positive or overflows nanoseconds
 */
class AwaitCompletionFailedException(
    message: String,
    cause: Throwable,
) : RuntimeException(message, cause)