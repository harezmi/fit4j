package org.fit4j.async

/** A successful service [result] and the threads observed at invocation and core entry. */
class AsyncExecution<T> internal constructor(
    val result: T,
    val caller: AsyncThreadInfo,
    val worker: AsyncThreadInfo,
)

/** Immutable thread identity and diagnostic name captured during verification. */
class AsyncThreadInfo internal constructor(val id: Long, val name: String)
