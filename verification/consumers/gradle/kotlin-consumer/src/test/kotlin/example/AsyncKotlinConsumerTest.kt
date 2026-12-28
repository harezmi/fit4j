package example

import org.fit4j.annotation.FIT
import org.fit4j.async.AsyncTaskState
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.EnableFit4jAsync
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.annotation.EnableAsync
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@EnableFit4jAsync
@Import(KotlinConsumerTest.TestApplication::class, AsyncKotlinConsumerTest.Config::class)
class AsyncKotlinConsumerTest @Autowired constructor(
    private val async: AsyncTestSupport,
    private val service: Notifications,
    private val processor: FakeProcessor,
) {
    @Test
    fun `preserves the original exception through a Spring async proxy`() {
        val probe = async.probe<String>()
        val failure = IllegalStateException("Notification failed")
        processor.process = { probe.holdThrowing(failure) }

        val execution = probe.verifyFailure { service.send(42L) }

        assertSame(failure, execution.cause)
    }

    @Test
    fun `verifies a fire and forget notification`() {
        val probe = async.probe<String>()
        val sent = CompletableFuture<String>()
        processor.process = { id -> probe.holdReturning("sent $id").also { sent.complete(it) } }

        probe.verifyFireAndForget { service.sendAndForget(73L) }

        assertEquals("sent 73", sent.get(5, SECONDS))
    }

    @Test
    fun `custom support can override the default wait and delegate history`() {
        val support = object : AsyncTestSupport by async {
            override fun awaitCompletion() = async.awaitCompletion(timeout = Duration.ofSeconds(5))
        }
        val sent = mutableListOf<Long>()
        processor.process = { id ->
            sent.add(id)
            "sent $id"
        }

        service.sendAndForget(42L)
        support.awaitCompletion()
        assertEquals(listOf(42L), sent)
        val first = support.executionHistory().single()
        assertEquals(AsyncTaskState.COMPLETED, first.state)
        assertEquals("applicationTaskExecutor", first.executorName)

        service.sendAndForget(73L)
        support.awaitCompletion(Duration.ofSeconds(5))
        assertEquals(listOf(42L, 73L), sent)
        assertEquals(listOf(1L, 2L), support.executionHistory().map { it.id })
    }

    class FakeProcessor {
        lateinit var process: (Long) -> String
    }

    open class Notifications(private val processor: FakeProcessor) {
        @Async
        open fun send(id: Long): CompletableFuture<String> =
            CompletableFuture.completedFuture(processor.process(id))

        @Async
        open fun sendAndForget(id: Long) {
            processor.process(id)
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableAsync
    class Config {
        @Bean
        fun processor() = FakeProcessor()

        @Bean
        fun notifications(processor: FakeProcessor) = Notifications(processor)
    }
}
