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
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.TestPropertySource
import java.time.Duration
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
    fun `waiting and history should resolve the active scope on each call`() {
        async.awaitCompletion()
        for (id in listOf(null, "expired-execution")) {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) {
                val failures = listOf(
                    assertThrows<IllegalStateException> { async.awaitCompletion() },
                    assertThrows<IllegalStateException> { async.awaitCompletion(Duration.ofSeconds(1)) },
                    assertThrows<IllegalStateException> { async.executionHistory() },
                )
                for (failure in failures) {
                    val message = checkNotNull(failure.message)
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
            assertThrows<IllegalArgumentException> { async.awaitCompletion(timeout) }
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
    fun `successive waits should expose the payment and then its refund`(
        @Autowired @Qualifier("applicationTaskExecutor") worker: AsyncTaskExecutor,
        @Autowired jdbc: JdbcTemplate,
    ) {
        fun paymentStatus() = jdbc.queryForObject(
            "SELECT status FROM async_payments WHERE id = 42", String::class.java
        )

        jdbc.execute("CREATE TABLE async_payments (id BIGINT PRIMARY KEY, status VARCHAR(20))")
        try {
            worker.execute { jdbc.update("INSERT INTO async_payments VALUES (42, 'PAID')") }
            async.awaitCompletion()
            assertEquals("PAID", paymentStatus())
            val payment = async.executionHistory().single()
            assertEquals(AsyncTaskState.COMPLETED, payment.state)

            worker.execute { jdbc.update("UPDATE async_payments SET status = 'REFUNDED' WHERE id = 42") }
            async.awaitCompletion(Duration.ofSeconds(5))
            assertEquals("REFUNDED", paymentStatus())
            val history = async.executionHistory()
            assertEquals(listOf(payment.id, payment.id + 1), history.map { it.id })
            assertTrue(history.all { it.state == AsyncTaskState.COMPLETED })
        } finally {
            jdbc.execute("DROP TABLE async_payments")
        }
    }
}
