package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@EnableFit4jAsync(executors = ["notificationExecutor"])
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
internal class AsyncSimpleTaskExecutorFIT @Autowired constructor(
    private val async: AsyncTestSupport,
    @param:Qualifier("notificationExecutor") private val worker: AsyncTaskExecutor,
) {

    @Test
    fun `should propagate track and finalize work through discovered SimpleAsyncTaskExecutor`() {
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        val observed = worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentState() })
        assertSame(scope, observed.get(5, SECONDS))
        assertEquals(
            listOf("notificationExecutor"),
            async.executionHistory().map { it.executorName },
        )
        async.awaitCompletion()
        assertEquals(listOf(AsyncTaskState.COMPLETED), async.executionHistory().map { it.state })
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun notificationExecutor(): AsyncTaskExecutor = SimpleAsyncTaskExecutor()
    }
}