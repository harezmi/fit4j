package org.fit4j.async

import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.fit4j.annotation.IT
import org.fit4j.async.fixture.AnnotatedAsyncService
import org.fit4j.async.fixture.AsyncShellConfiguration
import org.fit4j.async.fixture.ExecutorBasedAsyncService
import org.fit4j.async.fixture.InvalidAsyncServices
import org.fit4j.async.fixture.TestProcessor
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.task.TaskRejectedException
import org.springframework.test.context.TestPropertySource
import java.time.Duration
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException

@IT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
@Import(AsyncShellConfiguration::class)
internal class AsyncProbeTest @Autowired constructor(
    private val async: AsyncTestSupport,
    private val processor: TestProcessor,
    private val annotated: AnnotatedAsyncService,
    private val programmatic: ExecutorBasedAsyncService,
    private val invalid: InvalidAsyncServices,
) {
    @AfterEach
    fun resetProcessor() = clearMocks(processor)

    @Test
    fun `should verify annotated async execution`() {
        val probe = async.probe<String>()
        val expected = "processed"
        every { processor.process(42L) } answers { probe.holdReturning(expected) }

        val execution = probe.verifyFuture { annotated.submit(42L) }

        assertSame(expected, execution.result)
        assertNotEquals(execution.caller.id, execution.worker.id)
        verify(exactly = 1) { processor.process(42L) }
    }

    @Test
    fun `should verify executor based async execution`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }

        val execution = probe.verifyFuture { programmatic.submit(42L) }

        assertEquals("processed", execution.result)
        assertNotEquals(execution.caller.id, execution.worker.id)
        verify(exactly = 1) { processor.process(42L) }
    }

    @Test
    fun `should return the value transformed by the execution shell`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }

        val execution = probe.verifyFuture { programmatic.submitUppercase(42L) }

        assertEquals("PROCESSED", execution.result)
    }

    @Test
    fun `should preserve a successful null result through the async proxy`() {
        val probe = async.probe<String?>()
        every { processor.find(42L) } answers { probe.holdReturning(null) }

        val execution = probe.verifyFuture { annotated.find(42L) }

        assertNull(execution.result)
        verify(exactly = 1) { processor.find(42L) }
    }

    @Test
    fun `should preserve the original domain failure through the async proxy`() {
        val probe = async.probe<String>()
        val failure = IllegalStateException("Processing failed", IllegalArgumentException("Invalid input"))
        every { processor.process(42L) } answers { probe.holdThrowing(failure) }

        val execution = probe.verifyFailure { annotated.submit(42L) }

        assertSame(failure, execution.cause)
        assertNotEquals(execution.caller.id, execution.worker.id)
        verify(exactly = 1) { processor.process(42L) }
    }

    @Test
    fun `should preserve the failure from an explicit executor`() {
        val probe = async.probe<String>()
        val failure = IllegalArgumentException("Invalid input")
        every { processor.process(42L) } answers { probe.holdThrowing(failure) }

        val execution = probe.verifyFailure { programmatic.submit(42L) }

        assertSame(failure, execution.cause)
        assertThrows(IllegalStateException::class.java) { probe.verifyFuture { programmatic.submit(42L) } }
    }

    @Test
    fun `should preserve an execution exception thrown by the processor`() {
        val probe = async.probe<String>()
        val failure = ExecutionException(IllegalArgumentException("Invalid input"))
        every { processor.process(42L) } answers { probe.holdThrowing(failure) }

        val execution = probe.verifyFailure { programmatic.submit(42L) }

        assertSame(failure, execution.cause)
    }

    @Test
    fun `should propagate worker failure when success is expected`() {
        val probe = async.probe<String>()
        val failure = IllegalStateException("Processing failed")
        every { processor.process(42L) } answers { probe.holdThrowing(failure) }

        val thrown = assertThrows(ExecutionException::class.java) {
            probe.verifyFuture { annotated.submit(42L) }
        }

        assertSame(failure, thrown.cause)
    }

    @Test
    fun `should reject successful completion when a failure is expected`() {
        val probe = async.probe<String?>()
        every { processor.find(42L) } answers { probe.holdReturning(null) }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFailure { annotated.find(42L) }
        }

        assertTrue(failure.message.orEmpty().contains("completed successfully"))
    }

    @Test
    fun `should distinguish synchronous failure from exceptional completion`() {
        val probe = async.probe<String>()
        val failure = IllegalArgumentException("Invalid request")

        val thrown = assertThrows(ExecutionException::class.java) {
            probe.verifyFailure { throw failure }
        }

        assertSame(failure, thrown.cause)
        assertTrue(thrown.message.orEmpty().contains("synchronously"))
    }

    @Test
    fun `should propagate submission rejection`() {
        val probe = async.probe<String>()
        val rejection = TaskRejectedException("Worker queue full")

        val thrown = assertThrows(TaskRejectedException::class.java) {
            probe.verifyFailure { throw rejection }
        }

        assertSame(rejection, thrown)
    }

    @Test
    fun `should reject cancellation after core release`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }

        assertThrows(CancellationException::class.java) {
            probe.verifyFailure {
                val result = CompletableFuture<String>()
                programmatic.submit(42L).thenRun { result.cancel(false) }
                result
            }
        }
    }

    @Test
    fun `should reject inline failure even when a failure is expected`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdThrowing(IllegalArgumentException()) }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFailure { invalid.inline(42L) }
        }

        assertTrue(failure.message.orEmpty().contains("ran inline on the caller thread"))
    }

    @Test
    fun `fire and forget should reject inline execution and consume the probe`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdReturning("sent") }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFireAndForget { processor.process(42L) }
        }

        assertTrue(failure.message.orEmpty().contains("ran inline on the caller thread"))
        assertThrows(IllegalStateException::class.java) { probe.verifyFuture { annotated.submit(42L) } }
        verify(exactly = 1) { processor.process(42L) }
    }

    @Test
    fun `fire and forget should reject a blocking caller and release the worker`() {
        val probe = async.probe<String>(Duration.ofSeconds(1))
        val returned = CompletableFuture<String>()
        every { processor.process(42L) } answers { probe.holdReturning("sent") }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFireAndForget { returned.complete(programmatic.submit(42L).join()) }
        }

        assertTrue(failure.message.orEmpty().contains("caller did not return"))
        assertEquals("sent", returned.get(5, SECONDS))
    }

    @Test
    fun `should reject inline execution`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFuture { invalid.inline(42L) }
        }

        assertTrue(failure.message.orEmpty().contains("ran inline on the caller thread"))
    }

    @Test
    fun `should report a blocking caller and release the joined worker`() {
        val probe = async.probe<String>(Duration.ofSeconds(1))
        every { processor.process(42L) } answers { probe.holdReturning("processed") }
        val returned = CompletableFuture<String>()

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFuture { invalid.blocking(42L).also { returned.complete(it.getNow(null)) } }
        }

        assertTrue(failure.message.orEmpty().contains("caller did not return"))
        assertEquals("processed", returned.get(5, SECONDS))
    }

    @Test
    fun `should reject premature completion and release the worker`() {
        val probe = async.probe<String>()
        val processed = CompletableFuture<String>()
        every { processor.process(42L) } answers {
            probe.holdReturning("processed").also { processed.complete(it) }
        }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFuture { invalid.premature(42L) }
        }

        assertTrue(failure.message.orEmpty().contains("Future completed while the business operation was held"))
        assertEquals("processed", processed.get(5, SECONDS))
    }

    @Test
    fun `should reject reuse before invoking the service again`() {
        val probe = async.probe<String>()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }
        probe.verifyFuture { programmatic.submit(42L) }

        assertThrows(IllegalStateException::class.java) {
            probe.verifyFuture { programmatic.submit(42L) }
        }
        verify(exactly = 1) { processor.process(42L) }
    }

    @Test
    fun `should reject processor answers outside the active verification`() {
        val probe = async.probe<String>()
        assertThrows(IllegalStateException::class.java) { probe.holdReturning("early") }

        every { processor.process(42L) } answers { probe.holdReturning("processed") }
        probe.verifyFuture { annotated.submit(42L) }

        assertThrows(IllegalStateException::class.java) { probe.holdReturning("late") }
    }

    @Test
    fun `should reject invalid timeout budgets before submission`() {
        for (timeout in listOf(Duration.ZERO, Duration.ofSeconds(-1), Duration.ofSeconds(Long.MAX_VALUE))) {
            assertThrows(IllegalArgumentException::class.java) { async.probe<String>(timeout) }
        }
    }

    @Test
    fun `should report a missing core invocation even if the service returned`() {
        val probe = async.probe<String>(Duration.ofSeconds(1))
        every { processor.process(42L) } returns "uncontrolled"

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFuture { programmatic.submit(42L) }
        }

        assertTrue(failure.message.orEmpty().contains("Caller returned but the business operation did not start"))
        assertTrue(failure.message.orEmpty().contains("worker: not observed"))
        assertTrue(failure.cause is TimeoutException)
        assertThrows(IllegalStateException::class.java) { probe.holdReturning("late") }
    }

    @Test
    fun `should distinguish a stalled future after release from a worker failure`() {
        val probe = async.probe<String>(Duration.ofSeconds(1))
        val stalled = CompletableFuture<String>()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.verifyFailure { programmatic.submit(42L).thenCompose { stalled } }
        }

        assertTrue(failure.message.orEmpty().contains("Service future did not complete after"))
        assertTrue(failure.message.orEmpty().contains("Caller: fit4j-caller-"))
        assertTrue(failure.message.orEmpty().contains("worker: fixture-worker-"))
        assertTrue(failure.cause is TimeoutException)
    }

    @Test
    fun `should preserve an application timeout as a worker exception`() {
        val probe = async.probe<String>()
        val timeout = TimeoutException("Provider timed out")
        every { processor.process(42L) } answers { probe.holdThrowing(timeout) }

        assertSame(timeout, probe.verifyFailure { annotated.submit(42L) }.cause)
    }

    @Test
    fun `should restore interrupt status when verification is interrupted after release`() {
        val probe = async.probe<String>()
        val coordinator = Thread.currentThread()
        every { processor.process(42L) } answers { probe.holdReturning("processed") }

        try {
            assertThrows(InterruptedException::class.java) {
                probe.verifyFuture {
                    programmatic.submit(42L).thenCompose {
                        coordinator.interrupt()
                        CompletableFuture<String>()
                    }
                }
            }
            assertTrue(coordinator.isInterrupted)
        } finally {
            Thread.interrupted()
        }
    }

    @Test
    fun `should suppress worker interruption on the synchronous invocation failure`() {
        val probe = async.probe<String>()
        val failure = IllegalStateException("Invocation failed")
        every { processor.process(42L) } answers {
            Thread.currentThread().interrupt()
            try {
                probe.holdReturning("processed")
            } finally {
                Thread.interrupted()
            }
        }

        val thrown = assertThrows(ExecutionException::class.java) {
            probe.verifyFuture {
                // Finish the interrupted worker before failing the caller.
                programmatic.submit(42L).exceptionally { "recovered" }.get(5, SECONDS)
                throw failure
            }
        }

        assertSame(failure, thrown.cause)
        assertEquals(1, thrown.suppressed.size)
        assertTrue(thrown.suppressed.single().cause is InterruptedException)
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun processor(): TestProcessor = mockk()
    }
}
