package org.fit4j.async.internal

import org.fit4j.context.Fit4jTestExecutionRegistry
import org.springframework.core.task.TaskDecorator

internal object Fit4jTaskDecorator : TaskDecorator {

    override fun decorate(task: Runnable): Runnable {
        val executionId = Fit4jTestExecutionRegistry.currentExecutionId()
        return Runnable {
            Fit4jTestExecutionRegistry.runWithExecutionId(executionId) { task.run() }
        }
    }
}
