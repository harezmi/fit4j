package org.fit4j.async

import org.fit4j.Fit4J
import org.fit4j.annotation.FIT
import org.fit4j.async.fixture.TestProcessor
import org.fit4j.context.FailedCall
import org.fit4j.context.Fit4jExecutionState
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Import
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.HttpServerErrorException
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@TestPropertySource(properties = ["fit4j.async.enabled=true", "fit4j.async.executors=fixtureWorker"])
@Import(AsyncHttpFIT.Config::class)
internal class AsyncScopeIsolationFIT @Autowired constructor(
    @param:Qualifier("fixtureWorker") private val worker: ThreadPoolTaskExecutor,
    private val processor: TestProcessor,
    private val async: AsyncTestSupport,
) {
    @Test
    fun `reused worker should resolve only the current scope's HTTP stub and failed calls`() {
        lateinit var originalWorker: Thread
        inScope { first ->
            train("first")
            originalWorker = worker.submitCompletable(Callable {
                assertEquals("first", processor.process(42L))
                Thread.currentThread()
            }).get(5, SECONDS)
            assertTrue(first.failedCalls.isEmpty())
        }

        inScope { second ->
            worker.submitCompletable(Callable {
                assertSame(originalWorker, Thread.currentThread())
                assertSame(second, Fit4jTestExecutionRegistry.currentState())
                assertThrows<HttpServerErrorException.InternalServerError> { processor.process(42L) }
            }).get(5, SECONDS)
            assertEquals(listOf(FailedCall("HTTP", "/async/payments/42/notification", "POST")), second.failedCalls)
            train("second")
            assertEquals("second", worker.submitCompletable(Callable { processor.process(42L) }).get(5, SECONDS))
        }
    }

    @Test
    fun `late worker should neither resolve the new stub nor attribute its failure to the new scope`() {
        val started = CountDownLatch(1)
        val resume = CountDownLatch(1)
        lateinit var late: CompletableFuture<Unit>
        lateinit var original: AsyncTaskInfo
        try {
            inScope { first ->
                train("first")
                late = worker.submitCompletable(Callable {
                    assertSame(first, Fit4jTestExecutionRegistry.currentState())
                    started.countDown()
                    check(resume.await(10, SECONDS))
                    assertNull(Fit4jTestExecutionRegistry.currentState())
                    assertThrows<IllegalStateException> { async.executionHistory() }
                    assertThrows<HttpServerErrorException.InternalServerError> { processor.process(42L) }
                    assertTrue(first.failedCalls.isEmpty())
                })
                assertTrue(started.await(5, SECONDS))
                original = async.executionHistory().single()
                assertEquals(AsyncTaskState.RUNNING, original.state)
            }

            inScope { second ->
                train("second")
                assertTrue(async.executionHistory().isEmpty())
                val current = worker.submit(Callable { processor.process(42L) })
                val queued = async.executionHistory().single()
                assertEquals(1L, queued.id)
                assertEquals(AsyncTaskState.WAITING, queued.state)
                resume.countDown()
                late.get(5, SECONDS)
                assertEquals("second", current.get(5, SECONDS))
                assertTrue(second.failedCalls.isEmpty())
                val completed = async.executionHistory().single()
                assertEquals(queued.id, completed.id)
                assertEquals(AsyncTaskState.COMPLETED, completed.state)
                assertEquals(AsyncTaskState.RUNNING, original.state)
            }
        } finally {
            resume.countDown()
        }
    }

    @Test
    fun `queued task should not register a stub for a closed scope`() {
        val release = CountDownLatch(1)
        val busy = worker.submitCompletable(Callable { check(release.await(10, SECONDS)) })
        lateinit var queued: CompletableFuture<Unit>
        try {
            inScope {
                queued = worker.submitCompletable(Callable {
                    assertNull(Fit4jTestExecutionRegistry.currentState())
                    assertThrows<IllegalStateException> { train("late") }
                    Unit
                })
            }
        } finally {
            release.countDown()
            busy.get(5, SECONDS)
        }
        queued.get(5, SECONDS)
    }

    private fun train(response: String) {
        Fit4J.http {
            path("/async/payments/42/notification").method("POST").respond { bodyAsText(response) }
        }
    }

    // Exercise successive lifetimes without depending on JUnit method order or closing the enclosing FIT.
    private fun inScope(block: (Fit4jExecutionState) -> Unit) {
        // Manual scopes bypass the JUnit callback that supplies the FIT tracking budget.
        val timeout = checkNotNull(Fit4jTestExecutionRegistry.currentState()).asyncAwaitTimeout
        Fit4jTestExecutionRegistry.runWithExecutionId(null) {
            Fit4jTestExecutionRegistry.beginExecutionScope()
            try {
                val state = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                state.asyncAwaitTimeout = timeout
                block(state)
            } finally {
                Fit4jTestExecutionRegistry.endExecutionScope()
            }
        }
    }
}
