package org.fit4j.async

import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.fit4j.annotation.IT
import org.fit4j.async.fixture.AnnotatedAsyncService
import org.fit4j.async.fixture.AsyncShellConfiguration
import org.fit4j.async.fixture.ExecutorBasedAsyncService
import org.fit4j.async.fixture.TestProcessor
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.scheduling.annotation.AsyncConfigurer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS

@IT
@EnableFit4jAsync
@Import(AsyncShellConfiguration::class)
internal class FireAndForgetIT @Autowired constructor(
    private val async: AsyncTestSupport,
    private val processor: TestProcessor,
    private val annotated: AnnotatedAsyncService,
    private val programmatic: ExecutorBasedAsyncService,
    private val config: Config,
    @param:Qualifier("fixtureWorker") private val worker: AsyncTaskExecutor,
) {
    @AfterEach
    fun resetMocks() = clearMocks(processor, config.handler)

    @Test
    fun `both shells should return while processing is held on a worker`() {
        fun verifySubmission(id: Long, send: (Long) -> Unit) {
            val probe = async.probe<String>()
            val processed = CompletableFuture<String>()
            every { processor.process(id) } answers {
                probe.holdReturning("sent").also { processed.complete(it) }
            }

            probe.verifyFireAndForget { send(id) }

            assertEquals("sent", processed.get(5, SECONDS))
            verify(exactly = 1) { processor.process(id) }
        }

        verifySubmission(42L, annotated::send)
        verifySubmission(73L) { id -> programmatic.send(id) { _, failure -> throw failure } }
    }

    @Test
    fun `annotated shell should route the original failure to the Spring handler`() {
        val probe = async.probe<String>()
        val failure = IllegalStateException("Notification failed")
        every { processor.process(42L) } answers { probe.holdThrowing(failure) }

        probe.verifyFireAndForget { annotated.send(42L) }

        // The single worker handles the exception before it can run the next submission.
        worker.submit(Runnable {}).get(5, SECONDS)
        verify(exactly = 1) {
            config.handler.handleUncaughtException(failure, match { it.name == "send" }, 42L)
        }
    }

    @Test
    fun `programmatic shell should report the failure only to its own handler`() {
        val probe = async.probe<String>()
        val failure = IllegalStateException("Notification failed")
        val errors = mutableListOf<Pair<Long, Exception>>()
        every { processor.process(73L) } answers { probe.holdThrowing(failure) }

        probe.verifyFireAndForget { programmatic.send(73L) { id, ex -> errors.add(id to ex) } }

        worker.submit(Runnable {}).get(5, SECONDS)
        assertEquals(listOf(73L to failure), errors)
        verify(exactly = 0) { config.handler.handleUncaughtException(any(), any(), *anyVararg()) }
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config : AsyncConfigurer {
        val handler = mockk<AsyncUncaughtExceptionHandler>(relaxed = true)

        override fun getAsyncUncaughtExceptionHandler() = handler

        @Bean
        fun processor(): TestProcessor = mockk()
    }
}
