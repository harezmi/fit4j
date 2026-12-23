package org.fit4j.async.internal

import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.InitializingBean
import org.springframework.core.task.TaskDecorator
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture

// Keep the pool private so it cannot participate in application executor selection.
internal class AsyncCallerExecutor(decorator: TaskDecorator? = null) : InitializingBean, DisposableBean {

    private val executor = ThreadPoolTaskExecutor().apply {
        setThreadNamePrefix("fit4j-caller-")
        // Allow a subsequent invocation to proceed if a timed-out caller is still blocked.
        setCorePoolSize(1)
        setMaxPoolSize(2)
        setQueueCapacity(0)
        setDaemon(true)
        if (decorator != null) setTaskDecorator(decorator)
    }

    override fun afterPropertiesSet() = executor.initialize()

    fun <T> submit(invocation: Callable<T>): CompletableFuture<T> =
        executor.submitCompletable(invocation)

    override fun destroy() = executor.shutdown()
}
