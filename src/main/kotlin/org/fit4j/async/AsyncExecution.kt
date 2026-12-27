package org.fit4j.async

/** A successful service [result] and the threads observed at invocation and core entry. */
class AsyncExecution<T> internal constructor(
    /** The service future's completion value, including any shell transformation or successful null. */
    val result: T,
    val caller: AsyncThreadInfo,
    val worker: AsyncThreadInfo,
)

/** An exceptional service completion and the threads observed at invocation and core entry. */
class AsyncFailure internal constructor(
    /** The exception reported by the service future, with its domain cause chain intact. */
    val cause: Throwable,
    val caller: AsyncThreadInfo,
    val worker: AsyncThreadInfo,
)

/** Immutable thread identity and diagnostic name captured at execution time. */
class AsyncThreadInfo internal constructor(val id: Long, val name: String)

@Suppress("DEPRECATION") // Thread.threadId() is unavailable on Java 17.
internal fun currentThreadInfo() = Thread.currentThread().let { AsyncThreadInfo(it.id, it.name) }
