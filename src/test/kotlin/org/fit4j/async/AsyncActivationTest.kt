package org.fit4j.async

import io.mockk.mockk
import org.fit4j.async.internal.AsyncCallerExecutor
import org.fit4j.autoconfigure.TestAsyncAutoConfiguration
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit.SECONDS

internal class AsyncActivationTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(TestAsyncAutoConfiguration::class.java))

    @Test
    fun `should stay disabled by default in IT and FIT contexts`() {
        val integration = runner.withPropertyValues("fit4j.testClass.isIntegrationTest=true")
        assertDisabled(integration)
        assertDisabled(integration.withPropertyValues("fit4j.testClass.isFunctionalIntegrationTest=true"))
        assertDisabled(integration.withPropertyValues("fit4j.async.enabled=false"))
    }

    @Test
    fun `should ignore the async flag outside fit4j integration tests`() {
        assertDisabled(runner.withPropertyValues("fit4j.async.enabled=true"))
    }

    @Test
    fun `should preserve custom support without creating a caller pool`() {
        val custom = mockk<AsyncTestSupport>()
        runner.withPropertyValues("fit4j.testClass.isIntegrationTest=true", "fit4j.async.enabled=true")
            .withBean("customSupport", AsyncTestSupport::class.java, { custom })
            .run { context ->
                assertNull(context.startupFailure)
                assertSame(custom, context.getBean(AsyncTestSupport::class.java))
                assertTrue(context.getBeansOfType(AsyncCallerExecutor::class.java).isEmpty())
            }
    }

    private val enabled = runner.withPropertyValues("fit4j.testClass.isIntegrationTest=true", "fit4j.async.enabled=true")

    @Test
    fun `should reject unknown executor names and non-executor beans at startup`() {
        for (name in listOf("missing", "wrongType")) {
            enabled.withBean("wrongType", String::class.java, { "not an executor" })
                .withPropertyValues("fit4j.async.executors=$name")
                .run { context ->
                    assertTrue(checkNotNull(context.startupFailure).message.orEmpty().contains(name))
                }
        }
    }

    @Test
    fun `should reject invalid verification and release timeouts at startup`() {
        for (key in listOf("timeout", "probe-release-timeout")) {
            for (value in listOf("0s", "-1s", "invalid")) {
                enabled.withPropertyValues("fit4j.async.$key=$value").run { context ->
                    val failure = checkNotNull(context.startupFailure)
                    assertTrue(failure.stackTraceToString().contains("fit4j.async.$key"))
                }
            }
        }
    }

    @Test
    fun `should use the configured timeout unless the probe overrides it`() {
        enabled.withPropertyValues("fit4j.async.timeout=50ms").run { context ->
            val async = context.getBean(AsyncTestSupport::class.java)
            fun verifyTimeout(probe: AsyncProbe<String>, expected: Duration) {
                val failure = assertThrows<IllegalStateException> {
                    probe.verifyFuture { CompletableFuture<String>() }
                }
                assertTrue(failure.message.orEmpty().contains("Timeout: $expected."))
            }
            verifyTimeout(async.probe(), Duration.ofMillis(50))
            verifyTimeout(async.probe(Duration.ofMillis(100)), Duration.ofMillis(100))
        }
    }

    @Test
    fun `should leave workers untouched when no executor names are configured`() {
        assertWorkerUntouched(enabled)
    }

    @Test
    fun `should keep probes available when worker propagation is disabled`() {
        assertWorkerUntouched(
            enabled.withPropertyValues("fit4j.async.executors=worker", "fit4j.async.context-propagation.enabled=false")
        )
    }

    @Test
    fun `tracking should require selected executors and propagation`() {
        val tracking = enabled.withPropertyValues("fit4j.async.tracking.enabled=true")
        for (configuration in listOf(
            tracking,
            tracking.withPropertyValues("fit4j.async.executors=worker", "fit4j.async.context-propagation.enabled=false")
        )) {
            configuration.run { context ->
                val failure = checkNotNull(context.startupFailure)
                assertTrue(failure.stackTraceToString().contains("fit4j.async.tracking.enabled requires"))
            }
        }
    }

    @Test
    fun `silent rejection should only prevent startup when tracking is enabled`() {
        val configuration = enabled.withPropertyValues("fit4j.async.executors=worker")
            .withBean("worker", ThreadPoolTaskExecutor::class.java, {
                ThreadPoolTaskExecutor().apply { setRejectedExecutionHandler(ThreadPoolExecutor.DiscardPolicy()) }
            })
        configuration.run { assertNull(it.startupFailure) }
        configuration.withPropertyValues("fit4j.async.tracking.enabled=true").run { context ->
            val failure = checkNotNull(context.startupFailure)
            assertTrue(failure.stackTraceToString().contains("AbortPolicy on 'worker'"))
        }
    }

    private fun assertWorkerUntouched(contextRunner: ApplicationContextRunner) {
        contextRunner.withBean("worker", ThreadPoolTaskExecutor::class.java, { ThreadPoolTaskExecutor() })
            .run { context ->
                context.getBean(AsyncTestSupport::class.java).probe<String>()
                val worker = context.getBean(ThreadPoolTaskExecutor::class.java)
                Fit4jTestExecutionRegistry.runWithExecutionId("test") {
                    assertNull(worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentExecutionId() }).get(5, SECONDS))
                }
            }
    }

    private fun assertDisabled(contextRunner: ApplicationContextRunner) {
        contextRunner.run { context ->
            assertNull(context.startupFailure)
            assertTrue(context.getBeansOfType(AsyncTestSupport::class.java).isEmpty())
            assertTrue(context.getBeansOfType(AsyncCallerExecutor::class.java).isEmpty())
        }
    }
}
