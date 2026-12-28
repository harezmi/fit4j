package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.async.fixture.MdcTaskDecorator
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.slf4j.MDC
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.core.task.support.CompositeTaskDecorator
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@EnableFit4jAsync(executors = ["selectedWorker", "notificationWorker", "failingWorker"])
@TestPropertySource(properties = ["fit4j.async.executors=unselectedWorker"])
internal class AsyncContextFIT @Autowired constructor(
    private val async: AsyncTestSupport,
    @param:Qualifier("selectedWorker") private val selected: ThreadPoolTaskExecutor,
    @param:Qualifier("unselectedWorker") private val unselected: ThreadPoolTaskExecutor,
) {

    @Test
    fun `should propagate the test execution through the probe caller to the selected worker`() {
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        val probe = async.probe<String?>()

        val execution = probe.verifyFuture {
            assertSame(scope, Fit4jTestExecutionRegistry.currentState())
            selected.submitCompletable(Callable {
                probe.holdReturning(Fit4jTestExecutionRegistry.currentExecutionId())
            })
        }

        assertEquals(scope.id, execution.result)
        assertEquals("selectedWorker", async.executionHistory().single().executorName)
    }

    @Test
    fun `should propagate the test execution to a selected worker without a probe`() {
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())

        val result = selected.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentState() })

        assertSame(scope, result.get(5, SECONDS))
    }

    @Test
    fun `should leave an unselected executor untouched`() {
        checkNotNull(Fit4jTestExecutionRegistry.currentExecutionId())

        val result = unselected.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentExecutionId() })

        assertNull(result.get(5, SECONDS))
        assertTrue(async.executionHistory().isEmpty())
    }

    @Test
    fun `native pool access should bypass tracking even with manual context propagation`() {
        val id = checkNotNull(Fit4jTestExecutionRegistry.currentExecutionId())
        val pool = selected.threadPoolExecutor

        val direct = pool.submit(Callable { Fit4jTestExecutionRegistry.currentExecutionId() })
        assertNull(direct.get(5, SECONDS))
        val decorated = async.taskDecorator().decorate {
            assertEquals(id, Fit4jTestExecutionRegistry.currentExecutionId())
        }
        pool.submit(decorated).get(5, SECONDS)

        assertTrue(async.executionHistory().isEmpty())
    }

    @Test
    fun `should capture the submission ID and restore the previous thread value`() {
        val executionId = checkNotNull(Fit4jTestExecutionRegistry.currentExecutionId())
        val task = async.taskDecorator().decorate {
            assertEquals(executionId, Fit4jTestExecutionRegistry.currentExecutionId())
        }

        Fit4jTestExecutionRegistry.runWithExecutionId("previous") {
            task.run()
            assertEquals("previous", Fit4jTestExecutionRegistry.currentExecutionId())
        }
    }

    @Test
    fun `should not borrow an active test ID for a task submitted without a scope`() {
        val current = checkNotNull(Fit4jTestExecutionRegistry.currentExecutionId())
        lateinit var task: Runnable
        Fit4jTestExecutionRegistry.runWithExecutionId(null) {
            task = async.taskDecorator().decorate {
                assertNull(Fit4jTestExecutionRegistry.currentExecutionId())
            }
        }

        task.run()

        assertEquals(current, Fit4jTestExecutionRegistry.currentExecutionId())
    }

    @Test
    fun `should propagate MDC and the FIT scope together to the selected worker`() {
        val caller = Thread.currentThread()
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())

        MDC.putCloseable("requestId", "payment-42").use {
            selected.submitCompletable(Callable {
                assertNotSame(caller, Thread.currentThread())
                assertSame(scope, Fit4jTestExecutionRegistry.currentState())
                assertEquals("payment-42", MDC.get("requestId"))
            }).get(5, SECONDS)
        }
    }

    @Test
    fun `should restore the previous worker MDC and execution ID after a task throws`() {
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        val failure = IllegalStateException("Processing failed")
        val task = MDC.putCloseable("requestId", "payment-42").use {
            CompositeTaskDecorator(listOf(MdcTaskDecorator(), async.taskDecorator())).decorate {
                assertSame(scope, Fit4jTestExecutionRegistry.currentState())
                assertEquals("payment-42", MDC.get("requestId"))
                throw failure
            }
        }

        // Run the decorated task inside a worker with its own context, without a second decoration.
        unselected.submitCompletable(Callable {
            Fit4jTestExecutionRegistry.runWithExecutionId("previous-worker") {
                MDC.putCloseable("requestId", "previous-request").use {
                    assertSame(failure, assertThrows(IllegalStateException::class.java) { task.run() })
                    assertEquals("previous-worker", Fit4jTestExecutionRegistry.currentExecutionId())
                    assertEquals("previous-request", MDC.get("requestId"))
                }
            }
        }).get(5, SECONDS)
    }

    @Test
    fun `a decorator failure before task entry should reject the submission and propagate the original error`(
        @Autowired @Qualifier("failingWorker") worker: ThreadPoolTaskExecutor,
        @Autowired config: Config,
    ) {
        val thrown = assertThrows(IllegalStateException::class.java) {
            worker.execute { error("The task should never start") }
        }

        assertSame(config.decorationFailure, thrown)
        val rejected = async.executionHistory().single()
        assertEquals(AsyncTaskState.REJECTED, rejected.state)
        assertNull(rejected.worker)
        assertFalse(rejected.cancellationRequested)
    }

    @Test
    fun `caller runs overflow should restore the caller MDC and FIT scope after failure`() {
        val caller = Thread.currentThread()
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val busy = selected.submitCompletable(Callable {
            started.countDown()
            check(release.await(15, SECONDS))
        })

        val queued = try {
            assertTrue(started.await(5, SECONDS))
            val pending = selected.submitCompletable(Callable { Thread.currentThread() })
            assertFalse(pending.isDone)
            val failure = IllegalStateException("Overflow task failed")
            MDC.putCloseable("requestId", "caller-request").use {
                val thrown = assertThrows(IllegalStateException::class.java) {
                    selected.execute {
                        assertEquals(AsyncTaskState.RUNNING, async.executionHistory().last().state)
                        assertSame(caller, Thread.currentThread())
                        assertSame(scope, Fit4jTestExecutionRegistry.currentState())
                        assertEquals("caller-request", MDC.get("requestId"))
                        MDC.put("requestId", "changed")
                        Fit4jTestExecutionRegistry.swapCurrentExecutionId("changed")
                        throw failure
                    }
                }
                assertSame(failure, thrown)
                val failed = async.executionHistory().last()
                assertEquals(AsyncTaskState.COMPLETED, failed.state)
                assertEquals(caller.name, failed.worker?.name)
                val inline = selected.submitCompletable(Callable { Thread.currentThread() })
                assertSame(caller, inline.get(5, SECONDS))
                assertEquals(AsyncTaskState.COMPLETED, async.executionHistory().last().state)
                assertSame(scope, Fit4jTestExecutionRegistry.currentState())
                assertEquals("caller-request", MDC.get("requestId"))
            }
            pending
        } finally {
            release.countDown()
            busy.get(5, SECONDS)
        }
        assertNotSame(caller, queued.get(5, SECONDS))
    }

    @Test
    fun `untracked failure should restore the selected worker execution ID`() {
        val failure = IllegalStateException("Processing failed")

        Fit4jTestExecutionRegistry.runWithExecutionId("unregistered") {
            val result = selected.submit(Callable {
                assertEquals("unregistered", Fit4jTestExecutionRegistry.currentExecutionId())
                throw failure
            })
            val thrown = assertThrows(ExecutionException::class.java) { result.get(5, SECONDS) }
            assertSame(failure, thrown.cause)
        }

        // Bypass the proxy to inspect the same single worker without installing another ID.
        val restored = selected.threadPoolExecutor.submit(Callable { Fit4jTestExecutionRegistry.currentExecutionId() })
        assertNull(restored.get(5, SECONDS))
        assertTrue(async.executionHistory().isEmpty())
    }

    @Test
    fun `history should preserve registration order and earlier snapshots across selected executors`(
        @Autowired @Qualifier("notificationWorker") notifications: ThreadPoolTaskExecutor,
    ) {
        val empty = async.executionHistory()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = selected.submit(Callable {
            started.countDown()
            check(release.await(10, SECONDS))
        })
        val pending: List<AsyncTaskInfo>
        try {
            assertTrue(started.await(5, SECONDS))
            notifications.submit(Runnable {}).get(5, SECONDS)

            pending = async.executionHistory()
            assertEquals(listOf("selectedWorker", "notificationWorker"), pending.map { it.executorName })
            assertEquals(listOf(AsyncTaskState.RUNNING, AsyncTaskState.COMPLETED), pending.map { it.state })
            assertThrows(UnsupportedOperationException::class.java) {
                @Suppress("UNCHECKED_CAST")
                (pending as java.util.List<AsyncTaskInfo>).clear()
            }
        } finally {
            release.countDown()
            first.get(5, SECONDS)
        }

        selected.submit(Runnable {}).get(5, SECONDS)
        val completed = async.executionHistory()
        assertEquals(listOf(1L, 2L, 3L), completed.map { it.id })
        assertTrue(completed.all { it.state == AsyncTaskState.COMPLETED })
        assertEquals(listOf(AsyncTaskState.RUNNING, AsyncTaskState.COMPLETED), pending.map { it.state })
        assertTrue(empty.isEmpty())
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        val decorationFailure = IllegalStateException("Task decoration failed")

        @Bean
        fun failingWorker() = ThreadPoolTaskExecutor().apply {
            setTaskDecorator { throw decorationFailure }
        }

        @Bean
        fun selectedWorker() = ThreadPoolTaskExecutor().apply {
            setMaxPoolSize(1)
            setQueueCapacity(1)
            setRejectedExecutionHandler(ThreadPoolExecutor.CallerRunsPolicy())
            setTaskDecorator(MdcTaskDecorator())
        }

        @Bean
        fun notificationWorker() = ThreadPoolTaskExecutor()

        @Bean
        fun unselectedWorker() = ThreadPoolTaskExecutor()
    }
}
