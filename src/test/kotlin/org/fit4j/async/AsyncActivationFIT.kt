package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
internal class AsyncActivationFIT @Autowired constructor(private val async: AsyncTestSupport) {

    @Test
    fun `should discover the Spring Boot application executor without explicit names`(
        @Autowired @Qualifier("applicationTaskExecutor") worker: AsyncTaskExecutor,
    ) {
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        val observed = worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentState() })
        assertSame(scope, observed.get(5, SECONDS))
        assertEquals("applicationTaskExecutor", scope.asyncTracker.tasks.single().executorName)
    }

    @Test
    fun `should provide independent probes in an enabled FIT context`() {
        assertNotSame(async.probe<String>(), async.probe<String>())
    }

    @Test
    fun `awaitCompletion should return without work and leave the scope open for submissions`(
        @Autowired @Qualifier("applicationTaskExecutor") worker: AsyncTaskExecutor,
    ) {
        async.awaitCompletion()
        val result = worker.submit(Callable { "sent" })
        async.awaitCompletion()
        assertEquals("sent", result.get(5, SECONDS))
    }

    @Test
    fun `awaitCompletion should resolve the active scope on each call`() {
        async.awaitCompletion()
        for (id in listOf(null, "expired-execution")) {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) {
                val failure = assertThrows<IllegalStateException> { async.awaitCompletion() }
                assertTrue(failure.message.orEmpty().contains("@FIT"))
            }
        }
        async.awaitCompletion()
    }
}
