package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import java.util.concurrent.Callable
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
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

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun selectedWorker(async: AsyncTestSupport) = ThreadPoolTaskExecutor().apply {
            setTaskDecorator(async.taskDecorator())
        }

        @Bean
        fun unselectedWorker() = ThreadPoolTaskExecutor()
    }
}
