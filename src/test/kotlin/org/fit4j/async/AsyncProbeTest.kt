package org.fit4j.async

import org.fit4j.async.config.Fit4jAsyncConfiguration
import org.fit4j.async.internal.AsyncCallerExecutor
import org.fit4j.async.internal.DefaultAsyncProbe
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit.SECONDS

@SpringJUnitConfig(Fit4jAsyncConfiguration::class, AsyncProbeTest.Config::class)
internal class AsyncProbeTest @Autowired constructor(
    caller: AsyncCallerExecutor,
    private val worker: AsyncTaskExecutor,
) {
    private val probe = DefaultAsyncProbe<String>(caller, Duration.ofSeconds(5))

    @Test
    fun `should release the operation and reject reuse`() {
        val expected = "processed"
        val invocation = Callable { worker.submitCompletable(Callable { probe.holdReturning(expected) }) }

        val result = probe.invokeAndVerifyAsyncExecution(invocation)

        assertSame(expected, result.get(5, SECONDS))
        assertThrows(IllegalStateException::class.java) { probe.invokeAndVerifyAsyncExecution(invocation) }
    }

    @Test
    fun `should throw the original exception after release`() {
        val failure = IllegalArgumentException("Invalid request")
        val result = probe.invokeAndVerifyAsyncExecution {
            worker.submitCompletable(Callable { probe.holdThrowing(failure) })
        }

        val thrown = assertThrows(ExecutionException::class.java) { result.get(5, SECONDS) }
        assertSame(failure, thrown.cause)
    }

    @Test
    fun `should release the worker when the service returns a completed future`() {
        val expected = "processed"
        lateinit var workerResult: CompletableFuture<String>

        val failure = assertThrows(IllegalStateException::class.java) {
            probe.invokeAndVerifyAsyncExecution {
                workerResult = worker.submitCompletable(Callable { probe.holdReturning(expected) })
                CompletableFuture.completedFuture("accepted")
            }
        }

        assertEquals("Future completed while the business operation was held", failure.message)
        assertSame(expected, workerResult.get(5, SECONDS))
        assertThrows(IllegalStateException::class.java) {
            probe.invokeAndVerifyAsyncExecution { error("Invocation must not run twice") }
        }
    }

    @Test
    fun `should reject reuse without releasing the active invocation`() {
        probe.invokeAndVerifyAsyncExecution {
            assertThrows(IllegalStateException::class.java) {
                probe.invokeAndVerifyAsyncExecution { error("Invocation must not run twice") }
            }
            worker.submitCompletable(Callable { probe.holdReturning("ok") })
        }.get(5, SECONDS)
    }

    @Test
    fun `should reject hold calls outside verification`() {
        assertThrows(IllegalStateException::class.java) { probe.holdReturning("early") }
        probe.invokeAndVerifyAsyncExecution {
            worker.submitCompletable(Callable { probe.holdReturning("ok") })
        }.get(5, SECONDS)
        assertThrows(IllegalStateException::class.java) { probe.holdReturning("late") }
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun worker() = ThreadPoolTaskExecutor()
    }
}
