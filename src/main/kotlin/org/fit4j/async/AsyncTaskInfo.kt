package org.fit4j.async

/** State of a tracked submission at the time it was observed. */
enum class AsyncTaskState {
    /** Submission is in progress or the task is queued. */
    WAITING,

    /** The task body has started and has not yet exited, even if cancellation was requested. */
    RUNNING,

    /** The task body exited normally or exceptionally. This does not imply business success. */
    COMPLETED,

    /** Cancellation prevented the task body from starting. */
    CANCELLED,

    /**
     * Submission failed before the body started, including executor rejection or a failure
     * in TaskDecorator.decorate. A body that throws during inline execution is [COMPLETED].
     */
    REJECTED,
}

/** Immutable snapshot of one submission in a tracked FIT execution. */
class AsyncTaskInfo internal constructor(
    /** One-based registration number within this execution, matching timeout diagnostics. */
    val id: Long,
    /** Name of the executor bean that received the submission. */
    val executorName: String,
    /** Task state when the snapshot was taken. */
    val state: AsyncTaskState,
    /** Thread observed at body entry, including inline execution, or null if the body never started. */
    val worker: AsyncThreadInfo?,
    /** True once an accepted cancellation is observed, even if the body runs to completion. */
    val cancellationRequested: Boolean,
) {
    override fun toString(): String = buildString {
        append("Task #$id: executor=$executorName, state=$state")
        worker?.name?.let { append(", worker=$it") }
        if (cancellationRequested) append(", cancellation requested")
    }
}
