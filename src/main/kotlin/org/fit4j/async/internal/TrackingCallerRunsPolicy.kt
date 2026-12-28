package org.fit4j.async.internal

import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor

/** Mirrors the JDK policy and records its silent shutdown rejection. */
internal class TrackingCallerRunsPolicy : RejectedExecutionHandler {
    // Rejection is synchronous. The pool may receive a decorated Runnable or FutureTask.
    private val submitting = ThreadLocal<AsyncTaskRecord>()

    fun submit(record: AsyncTaskRecord, submission: () -> Any?): Any? {
        val previous = submitting.get()
        submitting.set(record)
        try {
            return submission()
        } finally {
            if (previous == null) submitting.remove() else submitting.set(previous)
        }
    }

    override fun rejectedExecution(task: Runnable, executor: ThreadPoolExecutor) {
        if (executor.isShutdown) {
            submitting.get()?.reject()
        } else {
            // Inline work may itself submit tasks. It no longer owns the submission slot.
            submitting.remove()
            task.run()
        }
    }
}
