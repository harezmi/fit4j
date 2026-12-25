package org.fit4j.async

import org.fit4j.annotation.IT
import org.fit4j.async.fixture.AnnotatedAsyncService
import org.fit4j.async.fixture.AsyncShellConfiguration
import org.fit4j.async.fixture.ExecutorBasedAsyncService
import org.fit4j.async.fixture.TestProcessor
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit.SECONDS

@IT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
@Import(AsyncShellConfiguration::class)
internal class AsyncExecutorPolicyIT @Autowired constructor(
    async: AsyncTestSupport,
    private val processor: FakeProcessor,
    private val annotated: AnnotatedAsyncService,
    private val programmatic: ExecutorBasedAsyncService,
    @param:Qualifier("taskExecutor") private val applicationWorker: ThreadPoolTaskExecutor,
    @param:Qualifier("fixtureWorker") private val namedWorker: ThreadPoolTaskExecutor,
) {
    private val probe = async.probe<String>()

    @BeforeEach
    fun prepareProcessor() {
        processor.probe = probe
    }

    @Test
    fun `unqualified async service uses the application default executor`() {
        val expected = applicationWorker.submitCompletable(Callable { Thread.currentThread() }).get(5, SECONDS)

        val execution = probe.verifyFuture { annotated.submitOnDefault(42L) }

        assertSame(expected, processor.thread)
        assertEquals("processed 42", execution.result)
    }

    @Test
    fun `qualified async service keeps its named executor`() {
        val expected = namedWorker.submitCompletable(Callable { Thread.currentThread() }).get(5, SECONDS)

        val execution = probe.verifyFuture { annotated.submit(42L) }

        assertSame(expected, processor.thread)
        assertEquals("processed 42", execution.result)
    }

    @Test
    fun `explicit submission works with a hand-written processor`() {
        val execution = probe.verifyFuture { programmatic.submit(73L) }

        assertEquals("processed 73", execution.result)
    }

    @Test
    fun `caller runs overflow is reported as inline execution without displacing queued work`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val busy = applicationWorker.submitCompletable(Callable {
            started.countDown()
            check(release.await(15, SECONDS))
            Thread.currentThread()
        })

        val queued = try {
            assertTrue(started.await(5, SECONDS))
            val pending = applicationWorker.submitCompletable(Callable { Thread.currentThread() })
            assertFalse(pending.isDone)

            lateinit var caller: Thread
            val failure = assertThrows(IllegalStateException::class.java) {
                probe.verifyFuture {
                    caller = Thread.currentThread()
                    annotated.submitOnDefault(42L)
                }
            }

            assertSame(caller, processor.thread)
            assertTrue(failure.message.orEmpty().contains("ran inline on the caller thread"))
            assertTrue(failure.message.orEmpty().contains("CallerRunsPolicy"))
            pending
        } finally {
            release.countDown()
        }
        assertSame(busy.get(5, SECONDS), queued.get(5, SECONDS))
    }

    class FakeProcessor : TestProcessor {
        lateinit var probe: AsyncProbe<String>
        lateinit var thread: Thread
            private set

        override fun process(id: Long): String {
            thread = Thread.currentThread()
            return probe.holdReturning("processed $id")
        }

        override fun find(id: Long): String = process(id)
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun processor() = FakeProcessor()

        @Bean
        fun taskExecutor() = ThreadPoolTaskExecutor().apply {
            setCorePoolSize(1)
            setMaxPoolSize(1)
            setQueueCapacity(1)
            setRejectedExecutionHandler(ThreadPoolExecutor.CallerRunsPolicy())
        }
    }
}
