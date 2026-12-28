package org.fit4j.async

import io.mockk.mockk
import org.fit4j.async.internal.AsyncCallerExecutor
import org.fit4j.async.internal.AsyncTaskRecord.State
import org.fit4j.autoconfigure.TestAsyncAutoConfiguration
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Role
import org.springframework.context.annotation.Scope
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.core.task.SimpleAsyncTaskExecutor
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
        fit.withPropertyValues("fit4j.async.tracking.await-timeout=0s")
            .withBean("customSupport", AsyncTestSupport::class.java, { custom })
            .run { context ->
                assertNull(context.startupFailure)
                assertSame(custom, context.getBean(AsyncTestSupport::class.java))
                assertTrue(context.getBeansOfType(AsyncCallerExecutor::class.java).isEmpty())
            }
    }

    private val enabled = runner.withPropertyValues("fit4j.testClass.isIntegrationTest=true", "fit4j.async.enabled=true")
    private val fit = enabled.withPropertyValues("fit4j.testClass.isFunctionalIntegrationTest=true")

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
    fun `should identify invalid async timeouts at startup`() {
        for (key in listOf("timeout", "probe-release-timeout", "tracking.await-timeout")) {
            for (value in listOf("0s", "-1s", "invalid", "9223372037s")) {
                fit.withPropertyValues("fit4j.async.$key=$value").run { context ->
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
    fun `discovery should propagate and track SimpleAsyncTaskExecutor`() {
        fit.withBean("simpleWorker", SimpleAsyncTaskExecutor::class.java, { SimpleAsyncTaskExecutor() })
            .run { context ->
                assertNull(context.startupFailure)
                val worker = context.getBean("simpleWorker", AsyncTaskExecutor::class.java)
                Fit4jTestExecutionRegistry.beginExecutionScope()
                try {
                    val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                    val observed = worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentState() })
                    assertSame(scope, observed.get(5, SECONDS))
                    assertEquals(listOf("simpleWorker"), scope.asyncTracker.tasks.map { it.executorName })
                } finally {
                    Fit4jTestExecutionRegistry.endExecutionScope()
                }
            }
    }

    @Test
    fun `explicit selection should accept SimpleAsyncTaskExecutor`() {
        fit.withPropertyValues("fit4j.async.executors=simpleWorker")
            .withBean("simpleWorker", SimpleAsyncTaskExecutor::class.java, { SimpleAsyncTaskExecutor() })
            .run { context ->
                assertNull(context.startupFailure)
                val worker = context.getBean("simpleWorker", AsyncTaskExecutor::class.java)
                Fit4jTestExecutionRegistry.runWithExecutionId("selected") {
                    val observed = worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentExecutionId() })
                    assertEquals("selected", observed.get(5, SECONDS))
                }
            }
    }

    @Test
    fun `discovery should propagate through virtual thread SimpleAsyncTaskExecutor when supported`() {
        assumeTrue(Runtime.version().feature() >= 21)
        fit.withBean("simpleWorker", SimpleAsyncTaskExecutor::class.java, {
            SimpleAsyncTaskExecutor().apply { setVirtualThreads(true) }
        }).run { context ->
            assertNull(context.startupFailure)
            val worker = context.getBean("simpleWorker", AsyncTaskExecutor::class.java)
            Fit4jTestExecutionRegistry.beginExecutionScope()
            try {
                val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                val observed = worker.submitCompletable(Callable {
                    check(Thread.currentThread().isVirtual)
                    Fit4jTestExecutionRegistry.currentState()
                })
                assertSame(scope, observed.get(5, SECONDS))
            } finally {
                Fit4jTestExecutionRegistry.endExecutionScope()
            }
        }
    }

    @Test
    fun `tracked SimpleAsyncTaskExecutor should start without pool rejection policy validation`() {
        fit.withPropertyValues("fit4j.async.executors=simpleWorker")
            .withBean("simpleWorker", SimpleAsyncTaskExecutor::class.java, { SimpleAsyncTaskExecutor() })
            .run { context -> assertNull(context.startupFailure) }
    }

    @Test
    fun `discovery should propagate and track only local application singletons`() {
        ApplicationContextRunner().withBean("parentWorker", ThreadPoolTaskExecutor::class.java, { ThreadPoolTaskExecutor() })
            .run { parent ->
                fit.withParent(parent).withUserConfiguration(Workers::class.java).run { context ->
                    Fit4jTestExecutionRegistry.beginExecutionScope()
                    try {
                        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                        for (name in listOf("first", "second", "infrastructure", "support", "prototype", "parentWorker")) {
                            val worker = context.getBean(name, ThreadPoolTaskExecutor::class.java)
                            try {
                                val observed = worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentState() })
                                val expected = if (name == "first" || name == "second") scope else null
                                assertSame(expected, observed.get(5, SECONDS), name)
                            } finally {
                                if (name == "prototype") worker.destroy()
                            }
                        }
                        assertEquals(listOf("first", "second"), scope.asyncTracker.tasks.map { it.executorName })
                    } finally {
                        Fit4jTestExecutionRegistry.endExecutionScope()
                    }
                }
            }
    }

    @Test
    fun `explicit selection should override discovery and allow infrastructure executors`() {
        enabled.withPropertyValues("fit4j.async.executors=infrastructure")
            .withUserConfiguration(Workers::class.java).run { context ->
                Fit4jTestExecutionRegistry.runWithExecutionId("test") {
                    fun observedId(name: String) = context.getBean(name, ThreadPoolTaskExecutor::class.java)
                        .submitCompletable(Callable { Fit4jTestExecutionRegistry.currentExecutionId() }).get(5, SECONDS)
                    assertEquals("test", observedId("infrastructure"))
                    assertNull(observedId("first"))
                }
            }
    }

    @Test
    fun `only the probe timeout needs room for the worker safety margin`() {
        val max = Duration.ofNanos(Long.MAX_VALUE)
        fit.withPropertyValues(
            "fit4j.async.timeout=${max.minusSeconds(1)}",
            "fit4j.async.probe-release-timeout=$max",
            "fit4j.async.tracking.await-timeout=$max",
        ).run { context ->
            assertNull(context.startupFailure)
            val async = context.getBean(AsyncTestSupport::class.java)
            async.probe<String>()
            assertThrows<IllegalArgumentException> { async.probe<String>(max.minusSeconds(1).plusNanos(1)) }
        }
    }

    @Test
    fun `probes should remain available without a discoverable executor`() {
        enabled.withPropertyValues("fit4j.async.tracking.enabled=true").run { context ->
            assertNull(context.startupFailure)
            context.getBean(AsyncTestSupport::class.java).probe<String>()
        }
    }

    @Test
    fun `silent rejection should only prevent startup when tracking is enabled`() {
        val configuration = enabled.withPropertyValues("fit4j.async.executors=worker")
            .withBean("worker", ThreadPoolTaskExecutor::class.java, {
                ThreadPoolTaskExecutor().apply { setRejectedExecutionHandler(ThreadPoolExecutor.DiscardPolicy()) }
            })
        configuration.run { assertNull(it.startupFailure) }
        val tracked = configuration.withPropertyValues("fit4j.testClass.isFunctionalIntegrationTest=true")
        tracked.withPropertyValues("fit4j.async.tracking.enabled=false").run { assertNull(it.startupFailure) }
        tracked.run { context ->
            val failure = checkNotNull(context.startupFailure)
            assertTrue(failure.stackTraceToString().contains("AbortPolicy or CallerRunsPolicy on 'worker'"))
        }
    }

    @Test
    fun `disabling tracking should preserve propagation and the original caller runs policy`() {
        verifyPropagationOnly(
            fit.withPropertyValues("fit4j.async.tracking.enabled=false", "fit4j.async.tracking.await-timeout=0s")
        )
    }

    @Test
    fun `IT should preserve the caller runs policy and propagate a manual scope even when tracking is requested`() {
        verifyPropagationOnly(enabled.withPropertyValues("fit4j.async.tracking.enabled=true"))
    }

    private fun verifyPropagationOnly(configuration: ApplicationContextRunner) {
        val policy = ThreadPoolExecutor.CallerRunsPolicy()
        configuration
            .withBean("worker", ThreadPoolTaskExecutor::class.java, {
                ThreadPoolTaskExecutor().apply { setRejectedExecutionHandler(policy) }
            }).run { context ->
                val worker = context.getBean(ThreadPoolTaskExecutor::class.java)
                assertSame(policy, worker.threadPoolExecutor.rejectedExecutionHandler)
                Fit4jTestExecutionRegistry.beginExecutionScope()
                try {
                    val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                    val result = worker.submitCompletable(Callable { Fit4jTestExecutionRegistry.currentState() })
                    assertSame(scope, result.get(5, SECONDS))
                    assertTrue(scope.asyncTracker.tasks.isEmpty())
                    val async = context.getBean(AsyncTestSupport::class.java)
                    val failures = listOf(
                        assertThrows<AwaitCompletionFailedException> { async.awaitCompletion() },
                        assertThrows<AwaitCompletionFailedException> { async.awaitCompletion(Duration.ofSeconds(1)) },
                        assertThrows<IllegalStateException> { async.executionHistory() },
                    )
                    for (failure in failures) {
                        val message = checkNotNull((failure as? AwaitCompletionFailedException)?.cause?.message ?: failure.message)
                        assertTrue(message.contains("@FIT"))
                        assertTrue(message.contains("@EnableFit4jAsync"))
                        assertTrue(message.contains("fit4j.async.tracking.enabled=true"))
                    }
                } finally {
                    Fit4jTestExecutionRegistry.endExecutionScope()
                }
            }
    }

    @Test
    fun `caller runs shutdown should silently reject all submission paths without pending records`() {
        fit.withPropertyValues("fit4j.async.executors=worker")
            .withBean("worker", ThreadPoolTaskExecutor::class.java, {
                ThreadPoolTaskExecutor().apply {
                    setRejectedExecutionHandler(ThreadPoolExecutor.CallerRunsPolicy())
                    setTaskDecorator { task -> Runnable { task.run() } }
                }
            }).run { context ->
                val worker = context.getBean(ThreadPoolTaskExecutor::class.java)
                Fit4jTestExecutionRegistry.beginExecutionScope()
                try {
                    val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                    worker.submit(Runnable {}).get(5, SECONDS)
                    worker.threadPoolExecutor.shutdown()
                    val task = Runnable { error("Shutdown must discard the task") }
                    worker.execute(task)
                    val submitted = worker.submit(task)
                    val completable = worker.submitCompletable(Callable { task.run() })

                    // CallerRunsPolicy leaves the application futures incomplete on shutdown.
                    assertFalse(submitted.isDone)
                    assertFalse(completable.isDone)
                    assertEquals(
                        listOf(State.COMPLETED, State.REJECTED, State.REJECTED, State.REJECTED),
                        scope.asyncTracker.tasks.map { it.state },
                    )
                } finally {
                    Fit4jTestExecutionRegistry.endExecutionScope()
                }
            }
    }

    @Test
    fun `caller runs should restore the outer submission after nested inline work`() {
        var onNextDecoration: (() -> Unit)? = null
        fit.withBean("worker", ThreadPoolTaskExecutor::class.java, {
            ThreadPoolTaskExecutor().apply {
                setMaxPoolSize(1)
                setQueueCapacity(0)
                setRejectedExecutionHandler(ThreadPoolExecutor.CallerRunsPolicy())
                setTaskDecorator { task ->
                    val action = onNextDecoration
                    onNextDecoration = null
                    action?.invoke()
                    task
                }
            }
        }).run { context ->
            val worker = context.getBean(ThreadPoolTaskExecutor::class.java)
            Fit4jTestExecutionRegistry.beginExecutionScope()
            try {
                val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
                worker.submit(Runnable {
                    // The only worker is busy here. Decorating the outer task submits an inline child.
                    val caller = Thread.currentThread()
                    onNextDecoration = {
                        worker.execute {
                            assertSame(caller, Thread.currentThread())
                            worker.threadPoolExecutor.shutdown()
                        }
                    }
                    worker.execute { error("Shutdown must discard the outer task") }
                }).get(5, SECONDS)

                val history = scope.asyncTracker.snapshot()
                assertEquals(listOf(1L, 2L, 3L), history.map { it.id })
                val (parent, outer, inline) = history
                assertEquals(AsyncTaskState.COMPLETED, parent.state)
                assertEquals(AsyncTaskState.REJECTED, outer.state)
                assertNull(outer.worker)
                assertEquals(AsyncTaskState.COMPLETED, inline.state)
                assertEquals(checkNotNull(parent.worker).id, inline.worker?.id)
                assertEquals(parent.worker.name, inline.worker?.name)
            } finally {
                Fit4jTestExecutionRegistry.endExecutionScope()
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Workers {
        @Bean
        fun first() = ThreadPoolTaskExecutor()

        @Bean
        fun second() = ThreadPoolTaskExecutor()

        @Bean
        @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
        fun infrastructure() = ThreadPoolTaskExecutor()

        @Bean
        @Role(BeanDefinition.ROLE_SUPPORT)
        fun support() = ThreadPoolTaskExecutor()

        @Bean
        @Scope("prototype")
        fun prototype() = ThreadPoolTaskExecutor()
    }

    private fun assertDisabled(contextRunner: ApplicationContextRunner) {
        contextRunner.run { context ->
            assertNull(context.startupFailure)
            assertTrue(context.getBeansOfType(AsyncTestSupport::class.java).isEmpty())
            assertTrue(context.getBeansOfType(AsyncCallerExecutor::class.java).isEmpty())
        }
    }
}
