package org.fit4j.async

import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.awaitility.Awaitility.await
import org.fit4j.annotation.FIT
import org.fit4j.async.fixture.AnnotatedAsyncService
import org.fit4j.async.fixture.AsyncShellConfiguration
import org.fit4j.async.fixture.ExecutorBasedAsyncService
import org.fit4j.async.fixture.TestProcessor
import org.fit4j.async.internal.AsyncTaskRecord
import org.fit4j.async.internal.AsyncTaskRecord.State
import org.fit4j.context.FailedCall
import org.fit4j.context.Fit4JTestContextManager
import org.fit4j.context.Fit4JTestExtension
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtensionContext
import org.opentest4j.AssertionFailedError
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.task.TaskRejectedException
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException

@FIT
@EnableFit4jAsync(executors = ["fixtureWorker"])
@TestPropertySource(properties = ["fit4j.async.tracking.enabled=true"])
@Import(AsyncShellConfiguration::class)
internal class AsyncTaskTrackingFIT @Autowired constructor(
    private val async: AsyncTestSupport,
    private val annotated: AnnotatedAsyncService,
    private val programmatic: ExecutorBasedAsyncService,
    @param:Qualifier("fixtureWorker") private val worker: ThreadPoolTaskExecutor,
    @param:Qualifier("taskExecutor") private val unselected: ThreadPoolTaskExecutor,
) {
    private val tracker get() = checkNotNull(Fit4jTestExecutionRegistry.currentState()).asyncTracker

    @Test
    fun `both shells should record one submission each on the selected executor`() {
        assertEquals("processed 42", annotated.submit(42).get(5, SECONDS))
        assertEquals("processed 73", programmatic.submit(73).get(5, SECONDS))

        assertEquals(listOf("fixtureWorker", "fixtureWorker"), async.executionHistory().map { it.executorName })
        assertEquals(listOf("submitCompletable", "submitCompletable"), tracker.tasks.map { it.submissionMethod })
    }

    @Test
    fun `runnable and callable submissions should be visible before the worker starts them`() {
        val release = CountDownLatch(1)
        val busy = worker.submit(Callable { check(release.await(10, SECONDS)) })
        val executed = CountDownLatch(1)
        try {
            worker.execute { executed.countDown() }
            val submitted = worker.submit(Runnable {})
            val callable = worker.submitCompletable(Callable { 42 })
            val runnable = worker.submitCompletable(Runnable {})
            assertEquals(listOf("submit", "execute", "submit", "submitCompletable", "submitCompletable"),
                tracker.tasks.map { it.submissionMethod })
            assertTrue(tracker.tasks.drop(1).all { it.state == State.QUEUED })
            release.countDown()
            assertTrue(executed.await(5, SECONDS))
            submitted.get(5, SECONDS)
            assertEquals(42, callable.get(5, SECONDS))
            runnable.get(5, SECONDS)
            assertTrue(async.executionHistory().all { it.state == AsyncTaskState.COMPLETED })
        } finally {
            release.countDown()
            busy.get(5, SECONDS)
        }
    }

    @Test
    fun `only selected workers with an active submission scope should create records`() {
        val thread = worker.submit(Callable { Thread.currentThread() }).get(5, SECONDS)
        for (id in listOf(null, "expired")) {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) {
                assertEquals(thread, worker.submit(Callable { Thread.currentThread() }).get(5, SECONDS))
            }
        }
        unselected.submit(Callable { 42 }).get(5, SECONDS)
        assertEquals(1, async.executionHistory().size)
    }

    @Test
    fun `cancelling queued futures should close their records without running the tasks`() {
        val release = CountDownLatch(1)
        val busy = worker.submit(Callable { check(release.await(10, SECONDS)) })
        val executed = CountDownLatch(1)
        try {
            val queued = listOf(
                worker.submit(Runnable { executed.countDown() }),
                worker.submitCompletable(Callable { executed.countDown() }),
            )
            val waiting = async.executionHistory().drop(1)
            queued.forEach { assertTrue(it.cancel(false)) }
            val cancelled = async.executionHistory().drop(1)

            assertEquals(listOf(2L, 3L), waiting.map { it.id })
            assertEquals(waiting.map { it.id }, cancelled.map { it.id })
            assertTrue(waiting.all { it.state == AsyncTaskState.WAITING && !it.cancellationRequested })
            cancelled.forEach {
                assertEquals(AsyncTaskState.CANCELLED, it.state)
                assertTrue(it.cancellationRequested)
                assertNull(it.worker)
            }
        } finally {
            release.countDown()
            busy.get(5, SECONDS)
        }
        async.awaitCompletion(Duration.ofSeconds(5))
        worker.submit(Runnable {}).get(5, SECONDS)
        assertEquals(1L, executed.count)
    }

    @Test
    fun `cancelling a running future should keep its record pending until the worker exits`() {
        for (completable in listOf(false, true)) {
            val started = CountDownLatch(1)
            val release = CountDownLatch(1)
            val task = Callable {
                started.countDown()
                check(release.await(10, SECONDS))
            }
            val future = if (completable) worker.submitCompletable(task) else worker.submit(task)
            val running: AsyncTaskInfo
            try {
                assertTrue(started.await(5, SECONDS))
                assertTrue(future.cancel(false))
                assertTrue(future.isCancelled)
                running = async.executionHistory().last()
                assertTrue(running.cancellationRequested)
                assertEquals(AsyncTaskState.RUNNING, running.state)
                assertThrows<TimeoutException> { async.awaitCompletion(Duration.ofMillis(50)) }
            } finally {
                release.countDown()
            }
            async.awaitCompletion(Duration.ofSeconds(5))
            val completed = async.executionHistory().last()
            assertEquals(running.id, completed.id)
            assertEquals(AsyncTaskState.COMPLETED, completed.state)
            assertTrue(completed.cancellationRequested)
            assertEquals(checkNotNull(running.worker).id, completed.worker?.id)
            assertEquals(running.worker.name, completed.worker?.name)
        }
    }

    @Test
    fun `an interrupted worker should stay pending while it cleans up`() {
        val started = CountDownLatch(1)
        val cleaningUp = CountDownLatch(1)
        val release = CountDownLatch(1)
        val future = worker.submit(Runnable {
            started.countDown()
            try {
                release.await(10, SECONDS)
            } catch (_: InterruptedException) {
                cleaningUp.countDown()
                check(release.await(10, SECONDS))
            }
        })
        try {
            assertTrue(started.await(5, SECONDS))
            assertTrue(future.cancel(true))
            assertTrue(cleaningUp.await(5, SECONDS))
            val running = async.executionHistory().single()
            assertTrue(running.cancellationRequested)
            assertEquals(AsyncTaskState.RUNNING, running.state)
        } finally {
            release.countDown()
        }
        async.awaitCompletion()
        assertEquals(AsyncTaskState.COMPLETED, async.executionHistory().single().state)
    }

    @Test
    fun `rejected submission should close only its own record and propagate the rejection`() {
        val release = CountDownLatch(1)
        val started = CountDownLatch(1)
        val busy = worker.submit(Callable {
            started.countDown()
            check(release.await(10, SECONDS))
        })
        try {
            assertTrue(started.await(5, SECONDS))
            val queued = List(worker.queueCapacity) { worker.submit(Runnable {}) }
            assertThrows<TaskRejectedException> { worker.execute {} }
            val history = async.executionHistory()
            val rejected = history.last()
            assertEquals(AsyncTaskState.REJECTED, rejected.state)
            assertEquals("fixtureWorker", rejected.executorName)
            assertNull(rejected.worker)
            assertFalse(rejected.cancellationRequested)
            assertEquals(AsyncTaskState.RUNNING, history.first().state)
            assertEquals(queued.size, history.count { it.state == AsyncTaskState.WAITING })
            release.countDown()
            async.awaitCompletion(Duration.ofSeconds(5))
            queued.forEach { it.get(5, SECONDS) }
        } finally {
            release.countDown()
            busy.get(5, SECONDS)
        }
    }

    @Test
    fun `worker failure should complete the record and preserve the original cause`() {
        val failure = IllegalStateException("processing failed")
        val future = worker.submitCompletable(Callable<String> { throw failure })
        async.awaitCompletion(Duration.ofSeconds(5))
        assertSame(failure, assertThrows<ExecutionException> { future.get(5, SECONDS) }.cause)
        val failed = async.executionHistory().single()
        assertEquals(AsyncTaskState.COMPLETED, failed.state)
        assertFalse(failed.cancellationRequested)
    }

    @Test
    fun `exception and completion callbacks should verify worker calls only once`() {
        val extension = Fit4JTestExtension()
        val context = mockk<ExtensionContext>()
        val primary = IllegalArgumentException("test failure")
        worker.execute { Fit4JTestContextManager.addFailedCall(FailedCall("HTTP", "/late", "POST")) }

        val thrown = assertThrows<IllegalArgumentException> {
            extension.handleTestExecutionException(context, primary)
        }
        assertSame(primary, thrown)
        val verification = thrown.suppressed.single()
        assertTrue(verification is AssertionFailedError)
        assertTrue(verification.message.orEmpty().contains("/late"))
        extension.afterTestExecution(context)
    }

    @Test
    fun `finalization should verify accepted children despite cancellation and rejection of siblings`() {
        val unexpected = CountDownLatch(1)
        val parent = worker.submit(Callable {
            // The single worker holds the parent while its children fill the queue.
            val cancelled = worker.submitCompletable(Runnable { unexpected.countDown() })
            worker.execute { Fit4JTestContextManager.addFailedCall(FailedCall("HTTP", "/child", "POST")) }
            repeat(worker.queueCapacity - 2) { worker.execute {} }
            assertThrows<TaskRejectedException> { worker.execute { unexpected.countDown() } }
            assertTrue(cancelled.cancel(false))
        })

        val failure = assertThrows<AssertionFailedError> { Fit4JTestExtension().afterTestExecution(mockk()) }

        parent.get(5, SECONDS)
        assertTrue(failure.message.orEmpty().contains("/child"))
        assertEquals(1L, unexpected.count)
        // Rejection happens before cancellation, but history follows registration order.
        val expected = listOf(AsyncTaskState.COMPLETED, AsyncTaskState.CANCELLED) +
            List(worker.queueCapacity - 1) { AsyncTaskState.COMPLETED } + AsyncTaskState.REJECTED
        assertEquals(expected, async.executionHistory().map { it.state })
    }

    @Test
    fun `explicit wait should include a child submitted while waiting for its parent`() {
        val allowSubmission = CountDownLatch(1)
        val childStarted = CountDownLatch(1)
        val releaseChild = CountDownLatch(1)
        val parent = worker.submit(Callable {
            check(allowSubmission.await(10, SECONDS))
            worker.submit(Callable {
                childStarted.countDown()
                check(releaseChild.await(10, SECONDS))
                "sent"
            })
        })
        val completion = FutureTask { async.awaitCompletion(Duration.ofSeconds(10)) }
        val waiter = Thread(async.taskDecorator().decorate(completion))
        try {
            waiter.start()
            // Register the child only after the wait has reached the parent.
            await().atMost(5, SECONDS).until { waiter.state == Thread.State.TIMED_WAITING }
            allowSubmission.countDown()
            val child = parent.get(5, SECONDS)

            // The single worker cannot start the child until the parent has exited.
            assertTrue(childStarted.await(5, SECONDS))
            await().atMost(5, SECONDS).until { completion.isDone || waiter.state == Thread.State.TIMED_WAITING }
            assertFalse(completion.isDone)
            releaseChild.countDown()
            completion.get(5, SECONDS)
            assertEquals("sent", child.get(5, SECONDS))
        } finally {
            allowSubmission.countDown()
            releaseChild.countDown()
            waiter.join(5000)
        }
    }

    @Test
    fun `a child registered during an explicit wait should receive only the remaining budget`() {
        // Observe the budgets directly instead of asserting wall-clock timing on a busy worker.
        val parent = mockk<AsyncTaskRecord>()
        val child = mockk<AsyncTaskRecord>()
        val parentBudget = slot<Long>()
        val childBudget = slot<Long>()
        every { parent.awaitCompletion(capture(parentBudget)) } answers {
            tracker.register(child)
            true
        } andThen true
        every { child.awaitCompletion(capture(childBudget)) } returns true
        tracker.register(parent)

        val timeout = Duration.ofSeconds(2)
        async.awaitCompletion(timeout)

        assertTrue(parentBudget.captured in 1..timeout.toNanos())
        assertTrue(childBudget.captured in 1 until parentBudget.captured)
    }

    @Test
    fun `a second explicit wait should include work submitted after the first wait returned`() {
        worker.execute {}
        async.awaitCompletion(Duration.ofSeconds(5))

        val release = CountDownLatch(1)
        val second = worker.submit(Callable {
            check(release.await(10, SECONDS))
            "sent"
        })
        try {
            val timeout = assertThrows<TimeoutException> { async.awaitCompletion(Duration.ofMillis(50)) }
            assertTrue(timeout.message.orEmpty().contains("Task #2:"))
        } finally {
            release.countDown()
        }
        val followUp = worker.submit(Callable { "confirmed" })
        async.awaitCompletion(Duration.ofSeconds(5))
        assertEquals("sent", second.get(5, SECONDS))
        assertEquals("confirmed", followUp.get(5, SECONDS))
    }

    @Test
    fun `should wait for child tasks submitted while finalization is in progress`() {
        val allowSubmission = CountDownLatch(1)
        val childStarted = CountDownLatch(1)
        val releaseChild = CountDownLatch(1)
        val parent = worker.submit(Callable {
            check(allowSubmission.await(5, SECONDS))
            worker.submit(Callable {
                childStarted.countDown()
                check(releaseChild.await(10, SECONDS))
                "sent"
            })
        })

        try {
            assertTrue(tracker.beginFinalization())
            allowSubmission.countDown()
            val child = parent.get(5, SECONDS)
            assertTrue(childStarted.await(5, SECONDS))

            // Only the child is outstanding. Returning normally would mean it was skipped.
            val timeout = assertThrows<TimeoutException> { tracker.awaitCompletionAndClose(Duration.ofMillis(50)) }
            assertTrue(timeout.message.orEmpty().contains("Task #2:"))
            assertEquals(listOf(AsyncTaskState.COMPLETED, AsyncTaskState.RUNNING), async.executionHistory().map { it.state })

            releaseChild.countDown()
            assertEquals("sent", child.get(5, SECONDS))
        } finally {
            allowSubmission.countDown()
            releaseChild.countDown()
        }
    }

    @Test
    fun `should reject new submissions after finalization has completed`() {
        worker.submit(Runnable {}).get(5, SECONDS)
        Fit4JTestExtension().afterTestExecution(mockk())

        val failure = assertThrows<IllegalStateException> { worker.submit(Runnable {}) }

        assertTrue(failure.message.orEmpty().contains("registration has closed"))
        assertEquals(AsyncTaskState.COMPLETED, async.executionHistory().single().state)
    }

    @Test
    fun `interrupted explicit wait should restore the interrupt flag and allow new work and retry`() {
        val release = CountDownLatch(1)
        val first = worker.submit(Callable {
            check(release.await(10, SECONDS))
            "sent"
        })
        try {
            Thread.currentThread().interrupt()
            assertThrows<InterruptedException> { async.awaitCompletion(Duration.ofSeconds(5)) }
            assertTrue(Thread.interrupted())
            assertFalse(first.isDone)
        } finally {
            Thread.interrupted()
            release.countDown()
        }

        val second = worker.submit(Callable { "confirmed" })
        async.awaitCompletion(Duration.ofSeconds(5))
        assertEquals("sent", first.get(5, SECONDS))
        assertEquals("confirmed", second.get(5, SECONDS))
    }

    @Test
    fun `interrupted finalization should close registration without cancelling the running task`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val extension = Fit4JTestExtension()
        val context = mockk<ExtensionContext>()
        val running = worker.submit(Callable {
            started.countDown()
            check(release.await(10, SECONDS))
            "finished"
        })

        try {
            assertTrue(started.await(5, SECONDS))
            Thread.currentThread().interrupt()
            assertThrows<InterruptedException> { extension.afterTestExecution(context) }
            assertTrue(Thread.interrupted())
            assertThrows<IllegalStateException> { worker.execute {} }
        } finally {
            Thread.interrupted()
            release.countDown()
        }
        assertEquals("finished", running.get(5, SECONDS))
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
