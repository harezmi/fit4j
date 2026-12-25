package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.async.fixture.AnnotatedAsyncService
import org.fit4j.async.fixture.AsyncShellConfiguration
import org.fit4j.async.fixture.ExecutorBasedAsyncService
import org.fit4j.async.fixture.TestProcessor
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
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
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@EnableFit4jAsync(executors = ["fixtureWorker"])
@TestPropertySource(properties = ["fit4j.async.tracking.enabled=true"])
@Import(AsyncShellConfiguration::class)
internal class AsyncTaskTrackingFIT @Autowired constructor(
    private val annotated: AnnotatedAsyncService,
    private val programmatic: ExecutorBasedAsyncService,
    @param:Qualifier("fixtureWorker") private val worker: ThreadPoolTaskExecutor,
    @param:Qualifier("taskExecutor") private val unselected: ThreadPoolTaskExecutor,
) {
    @Test
    fun `both shells should record one submission each on the selected executor`() {
        val tasks = checkNotNull(Fit4jTestExecutionRegistry.currentState()).asyncTasks
        assertEquals("processed 42", annotated.submit(42).get(5, SECONDS))
        assertEquals("processed 73", programmatic.submit(73).get(5, SECONDS))

        assertEquals(listOf("fixtureWorker", "fixtureWorker"), tasks.map { it.executorName })
        assertEquals(listOf("submitCompletable", "submitCompletable"), tasks.map { it.submissionMethod })
    }

    @Test
    fun `runnable and callable submissions should be visible before the worker starts them`() {
        val tasks = checkNotNull(Fit4jTestExecutionRegistry.currentState()).asyncTasks
        val release = CountDownLatch(1)
        val busy = worker.submit(Callable { check(release.await(10, SECONDS)) })
        val executed = CountDownLatch(1)
        try {
            worker.execute { executed.countDown() }
            val submitted = worker.submit(Runnable {})
            val callable = worker.submitCompletable(Callable { 42 })
            val runnable = worker.submitCompletable(Runnable {})
            assertEquals(listOf("submit", "execute", "submit", "submitCompletable", "submitCompletable"),
                tasks.map { it.submissionMethod })
            release.countDown()
            assertTrue(executed.await(5, SECONDS))
            submitted.get(5, SECONDS)
            assertEquals(42, callable.get(5, SECONDS))
            runnable.get(5, SECONDS)
        } finally {
            release.countDown()
            busy.get(5, SECONDS)
        }
    }

    @Test
    fun `only selected workers with an active submission scope should create records`() {
        val tasks = checkNotNull(Fit4jTestExecutionRegistry.currentState()).asyncTasks
        val thread = worker.submit(Callable { Thread.currentThread() }).get(5, SECONDS)
        for (id in listOf(null, "expired")) {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) {
                assertEquals(thread, worker.submit(Callable { Thread.currentThread() }).get(5, SECONDS))
            }
        }
        unselected.submit(Callable { 42 }).get(5, SECONDS)
        assertEquals(1, tasks.size)
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun taskExecutor() = ThreadPoolTaskExecutor()

        @Bean
        fun processor(): TestProcessor = object : TestProcessor {
            override fun process(id: Long) = "processed $id"
            override fun find(id: Long) = process(id)
        }
    }
}
