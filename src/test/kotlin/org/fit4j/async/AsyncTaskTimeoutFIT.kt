package org.fit4j.async

import io.mockk.mockk
import org.fit4j.annotation.FIT
import org.fit4j.context.FailedCall
import org.fit4j.context.Fit4JTestContextManager
import org.fit4j.context.Fit4JTestExtension
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtensionContext
import org.opentest4j.AssertionFailedError
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.TimeoutException

@FIT
@EnableFit4jAsync
@TestPropertySource(properties = [
    "fit4j.async.tracking.await-timeout=50ms",
    "spring.task.execution.pool.core-size=1",
    "spring.task.execution.pool.max-size=1",
])
internal class AsyncTaskTimeoutFIT @Autowired constructor(
    private val async: AsyncTestSupport,
    @param:Qualifier("applicationTaskExecutor") private val worker: AsyncTaskExecutor,
) {
    private val extension = Fit4JTestExtension()
    private val context = mockk<ExtensionContext>()

    @Test
    fun `timeout should identify only outstanding submissions including a cancelled running worker`() {
        val id = checkNotNull(Fit4jTestExecutionRegistry.currentExecutionId())
        worker.submit(Runnable {}).get(5, SECONDS)
        val started = CompletableFuture<String>()
        val release = CountDownLatch(1)
        val running = worker.submit(Callable {
            started.complete(Thread.currentThread().name)
            check(release.await(10, SECONDS))
        })
        val queued = worker.submitCompletable(Callable { "sent" })
        try {
            val thread = started.get(5, SECONDS)
            assertTrue(running.cancel(false))
            assertTrue(worker.submit(Runnable {}).cancel(false))

            val (finished, active, waiting, cancelled) = async.executionHistory()
            assertEquals(AsyncTaskState.COMPLETED, finished.state)
            assertEquals(AsyncTaskState.RUNNING, active.state)
            assertEquals(thread, active.worker?.name)
            assertTrue(active.cancellationRequested)
            assertEquals(AsyncTaskState.WAITING, waiting.state)
            assertEquals(AsyncTaskState.CANCELLED, cancelled.state)

            val explicit = assertThrows<TimeoutException> { async.awaitCompletion() }
            val finalization = assertThrows<TimeoutException> { extension.afterTestExecution(context) }
            for (failure in listOf(explicit, finalization)) {
                val message = checkNotNull(failure.message)
                assertTrue(message.contains("PT0.05S"))
                assertTrue(message.contains("Execution ID: $id"))
                assertTrue(message.contains("Pending tasks (2)"))
                val runningLine = message.lineSequence().single { it.startsWith("Task #${active.id}:") }
                assertTrue(runningLine.contains("executor=${active.executorName}, method=submit, state=RUNNING, elapsed=PT"))
                assertTrue(runningLine.contains("worker=$thread, cancellation requested"))
                val queuedLine = message.lineSequence().single { it.startsWith("Task #${waiting.id}:") }
                assertTrue(queuedLine.contains("executor=${waiting.executorName}, method=submitCompletable, state=QUEUED"))
                assertFalse(queuedLine.contains("cancellation requested"))
                assertFalse(message.contains("Task #${finished.id}:"))
                assertFalse(message.contains("Task #${cancelled.id}:"))
            }
        } finally {
            release.countDown()
            assertEquals("sent", queued.get(5, SECONDS))
        }
    }

    @Test
    fun `a late parent should not reopen registration after a timeout`() {
        val release = CountDownLatch(1)
        val parent = worker.submit(Callable {
            check(release.await(10, SECONDS))
            assertThrows<IllegalStateException> { worker.execute { error("Unexpected child") } }
        })
        try {
            assertThrows<TimeoutException> { extension.afterTestExecution(context) }
        } finally {
            release.countDown()
        }
        val failure = parent.get(5, SECONDS)
        assertTrue(failure.message.orEmpty().contains("registration has closed"))
        assertEquals(1, checkNotNull(Fit4jTestExecutionRegistry.currentState()).asyncTracker.tasks.size)
    }

    @Test
    fun `timeout and failed calls should be suppressed once on the original test failure`() {
        val primary = AssertionError("payment assertion failed")
        val release = CountDownLatch(1)
        val pending = worker.submit(Callable { check(release.await(10, SECONDS)) })
        try {
            Fit4JTestContextManager.addFailedCall(FailedCall("HTTP", "/payment", "POST"))
            assertThrows<TimeoutException> { async.awaitCompletion() }
            val thrown = assertThrows<AssertionError> {
                extension.handleTestExecutionException(context, primary)
            }
            extension.afterTestExecution(context)

            assertSame(primary, thrown)
            assertEquals(2, thrown.suppressed.size)
            assertTrue(thrown.suppressed[0] is TimeoutException)
            assertTrue(thrown.suppressed[0].message.orEmpty().contains("Task #1:"))
            assertTrue(thrown.suppressed[1] is AssertionFailedError)
            assertTrue(thrown.suppressed[1].message.orEmpty().contains("/payment"))
        } finally {
            release.countDown()
            pending.get(5, SECONDS)
        }
    }

    @Test
    fun `awaitCompletion should use the configured tracking timeout without cancelling work`() {
        val release = CountDownLatch(1)
        val pending = worker.submit(Callable {
            check(release.await(10, SECONDS))
            "sent"
        })
        try {
            val failure = assertThrows<TimeoutException> { async.awaitCompletion() }
            assertTrue(failure.message.orEmpty().contains("PT0.05S"))
            assertTrue(failure.message.orEmpty().contains("Task #1:"))
            assertFalse(pending.isDone)
        } finally {
            release.countDown()
        }
        assertEquals("sent", pending.get(5, SECONDS))
    }

    @Test
    fun `a wait override should leave the configured budget for later waits and finalization`() {
        val release = CountDownLatch(1)
        val pending = worker.submit(Callable { check(release.await(10, SECONDS)) })
        try {
            val override = assertThrows<TimeoutException> { async.awaitCompletion(Duration.ofMillis(5)) }
            assertTrue(override.message.orEmpty().contains("PT0.005S"))
            val next = assertThrows<TimeoutException> { async.awaitCompletion() }
            assertTrue(next.message.orEmpty().contains("PT0.05S"))
            val finalization = assertThrows<TimeoutException> { extension.afterTestExecution(context) }
            assertTrue(finalization.message.orEmpty().contains("PT0.05S"))
        } finally {
            release.countDown()
            pending.get(5, SECONDS)
        }
    }

    @Test
    fun `an explicit timeout should remain primary when finalization reports a failed call`() {
        val release = CountDownLatch(1)
        val pending = worker.submit(Callable { check(release.await(10, SECONDS)) })
        val timeout = try {
            Fit4JTestContextManager.addFailedCall(FailedCall("HTTP", "/refund", "POST"))
            assertThrows<TimeoutException> { async.awaitCompletion() }
        } finally {
            release.countDown()
            pending.get(5, SECONDS)
        }

        val thrown = assertThrows<TimeoutException> {
            extension.handleTestExecutionException(context, timeout)
        }
        extension.afterTestExecution(context)

        assertSame(timeout, thrown)
        val verification = thrown.suppressed.single()
        assertTrue(verification is AssertionFailedError)
        assertTrue(verification.message.orEmpty().contains("/refund"))
        assertThrows<IllegalStateException> { worker.execute {} }
    }
}
