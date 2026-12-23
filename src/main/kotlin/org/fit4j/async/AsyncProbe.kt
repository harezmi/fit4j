package org.fit4j.async

/**
 * Controls a business operation during one asynchronous execution check.
 * Call a hold method from the fake or mock that implements the operation.
 */
interface AsyncProbe<T> {

    /** Waits for the verification to release the operation, then returns [result]. */
    fun holdReturning(result: T): T

    /** Waits for release, then throws [exception]. The return type fits typed Java and Kotlin answers. */
    fun holdThrowing(exception: Throwable): T
}
