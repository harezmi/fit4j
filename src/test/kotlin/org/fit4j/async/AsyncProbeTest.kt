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
import org.springframework.test.context.TestPropertySource
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS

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

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun processor(): TestProcessor = mockk()
    }
}
