package org.fit4j.async.internal

import org.fit4j.context.Fit4jTestExecutionRegistry
import org.springframework.core.task.TaskDecorator
import java.util.concurrent.Callable

internal object Fit4jTaskDecorator : TaskDecorator {

    override fun decorate(task: Runnable): Runnable {
        val executionId = Fit4jTestExecutionRegistry.currentExecutionId()
        return Runnable {
            Fit4jTestExecutionRegistry.runWithExecutionId(executionId) { task.run() }
        }
    }

    fun <T> decorate(task: Callable<T>): Callable<T> {
        val executionId = Fit4jTestExecutionRegistry.currentExecutionId()
        return Callable { Fit4jTestExecutionRegistry.withExecutionId(executionId) { task.call() } }
    }
}
