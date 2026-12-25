package org.fit4j.async.fixture

import org.slf4j.MDC
import org.springframework.core.task.TaskDecorator

/** Application-owned MDC propagation, following the execution shell sample. */
internal class MdcTaskDecorator : TaskDecorator {

    override fun decorate(task: Runnable): Runnable {
        val submitted = MDC.getCopyOfContextMap()
        return Runnable {
            val previous = MDC.getCopyOfContextMap()
            try {
                restore(submitted)
                task.run()
            } finally {
                restore(previous)
            }
        }
    }

    private fun restore(context: Map<String, String>?) {
        if (context == null) MDC.clear() else MDC.setContextMap(context)
    }
}
