package org.fit4j.async

import java.util.Collections

/**
 * Immutable snapshot of tracked async submissions in the current FIT, in registration order.
 * Implements [List] so callers can stream, index and destructure entries like a plain list.
 */
class AsyncExecutionHistory internal constructor(
    tasks: List<AsyncTaskInfo>,
) : List<AsyncTaskInfo> by Collections.unmodifiableList(tasks) {

    /** Entries whose [AsyncTaskInfo.executorName] equals [executorName], preserving registration order. */
    fun filterByExecutor(executorName: String): List<AsyncTaskInfo> =
        filter { it.executorName == executorName }

    override fun toString(): String = when {
        isEmpty() -> "Async execution history (empty)"
        else -> joinToString(separator = "\n") { it.toString() }
    }
}