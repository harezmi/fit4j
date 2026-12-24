package org.fit4j.async

import io.mockk.mockk
import org.fit4j.async.internal.AsyncCallerExecutor
import org.fit4j.autoconfigure.TestAsyncAutoConfiguration
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner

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

    private fun assertDisabled(contextRunner: ApplicationContextRunner) {
        contextRunner.run { context ->
            assertNull(context.startupFailure)
            assertTrue(context.getBeansOfType(AsyncTestSupport::class.java).isEmpty())
            assertTrue(context.getBeansOfType(AsyncCallerExecutor::class.java).isEmpty())
        }
    }
}
