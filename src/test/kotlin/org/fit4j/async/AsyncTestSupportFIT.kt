package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
internal class AsyncTestSupportFIT @Autowired constructor(private val async: AsyncTestSupport) {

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
    fun `waiting and history should resolve the active scope on each call`() {
        async.awaitCompletion()
        for (id in listOf(null, "expired-execution")) {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) {
                val failures = listOf(
                    assertThrows<AwaitCompletionFailedException> { async.awaitCompletion() },
                    assertThrows<AwaitCompletionFailedException> { async.awaitCompletion(Duration.ofSeconds(1)) },
                    assertThrows<IllegalStateException> { async.executionHistory() },
                )
                for (failure in failures) {
                    val message = checkNotNull((failure as? AwaitCompletionFailedException)?.cause?.message ?: failure.message)
                    assertTrue(message.contains("No active FIT execution"))
                    assertTrue(message.contains("@FIT"))
                    assertTrue(message.contains("@EnableFit4jAsync"))
                }
            }
        }
        async.awaitCompletion()
    }

    @Test
    fun `explicit wait should accept the full positive nanosecond range and reject invalid budgets`() {
        val max = Duration.ofNanos(Long.MAX_VALUE)
        async.awaitCompletion(Duration.ofNanos(1))
        async.awaitCompletion(max)

        for (timeout in listOf(Duration.ZERO, Duration.ofNanos(-1), max.plusNanos(1))) {
            val failure = assertThrows<AwaitCompletionFailedException> { async.awaitCompletion(timeout) }
            assertTrue(failure.cause is IllegalArgumentException)
        }
    }

    @Test
    fun `a short wait override should leave the default probe timeout unchanged`(
        @Autowired @Qualifier("applicationTaskExecutor") worker: AsyncTaskExecutor,
    ) {
        async.awaitCompletion(Duration.ofNanos(1))
        val probe = async.probe<String>()
        val execution = probe.verifyFuture {
            worker.submitCompletable(Callable { probe.holdReturning("sent") })
        }
        assertEquals("sent", execution.result)
    }

    @Test
    fun `successive waits should expose each notification and retain earlier submissions`(
        @Autowired @Qualifier("applicationTaskExecutor") worker: AsyncTaskExecutor,
    ) {
        val notifications = mutableListOf<Long>()

        worker.execute { notifications.add(42L) }
        async.awaitCompletion()

        assertEquals(listOf(42L), notifications)
        val first = async.executionHistory().single()
        assertEquals(AsyncTaskState.COMPLETED, first.state)

        worker.execute { notifications.add(73L) }
        async.awaitCompletion(Duration.ofSeconds(5))

        assertEquals(listOf(42L, 73L), notifications)
        val history = async.executionHistory()
        val executorName = history.first().executorName
        assertEquals(2, history.filterByExecutor(executorName).size)
        assertTrue(history.toString().contains("executor=$executorName"))
        assertEquals(listOf(first.id, first.id + 1), history.map { it.id })
        assertTrue(history.all { it.state == AsyncTaskState.COMPLETED })
    }
}
