package org.fit4j.scheduling

import org.aopalliance.intercept.MethodInterceptor
import org.fit4j.annotation.FIT
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.EnableFit4jAsync
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.aop.framework.Advised
import org.springframework.aop.framework.ProxyFactory
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.support.MergedBeanDefinitionPostProcessor
import org.springframework.beans.factory.support.RootBeanDefinition
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.scheduling.TaskScheduler
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler
import org.springframework.scheduling.support.NoOpTaskScheduler
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicInteger

@FIT
@EnableFit4jAsync
internal class DefaultAsyncSchedulingFIT : SelectiveSchedulingFIT(true)

@FIT
@EnableFit4jAsync(executors = ["controlled"])
internal class ExplicitAsyncSchedulingFIT : SelectiveSchedulingFIT(true)

@FIT
internal class StandaloneSchedulingFIT : SelectiveSchedulingFIT(false)

@Import(SchedulingFixture::class)
internal abstract class SelectiveSchedulingFIT(private val tracked: Boolean) {
    @Test
    fun `only selected schedules are suppressed and executor submissions still run`(
        @Autowired @Qualifier("controlled") pool: ThreadPoolTaskScheduler,
        @Autowired capture: ScheduleCapture,
        @Autowired shell: SchedulingShell,
        @Autowired support: ObjectProvider<AsyncTestSupport>,
    ) {
        assertTrue(shell.dispatched.await(5, SECONDS))
        assertEquals(6, capture.calls.size)
        // Spring registers even zero-delay fixed-delay tasks with an explicit start instant.
        pool.scheduleWithFixedDelay(shell::sweep, Duration.ofMinutes(1))
        assertEquals(7, capture.calls.size)
        assertEquals(capture.signatures.keys, capture.calls.toSet())
        assertEquals(1, (pool as Advised).advisors.count { it.advice === capture.advice })
        val async = support.ifAvailable
        assertEquals(tracked, async != null)
        assertTrue(async == null || async.executionHistory().isEmpty())

        assertEquals(42, pool.submit(Callable { 42 }).get(5, SECONDS))
        async?.awaitCompletion(Duration.ofSeconds(5))
        assertEquals(0, shell.calls.get())
        assertTrue(pool.scheduledThreadPoolExecutor.queue.isEmpty())
        if (async != null) assertEquals("controlled", async.executionHistory().single().executorName)
    }
}

@TestConfiguration(proxyBeanMethods = false)
@EnableScheduling
internal class SchedulingFixture {
    companion object {
        @Bean
        @JvmStatic
        fun capture() = ScheduleCapture()
    }

    @Bean
    fun controlled() = ThreadPoolTaskScheduler()

    @Bean
    fun unrelated() = ThreadPoolTaskScheduler()

    @Bean
    fun shell() = SchedulingShell()
}

internal class SchedulingShell {
    val calls = AtomicInteger()
    val dispatched = CountDownLatch(1)

    @Scheduled(initialDelay = 0, scheduler = "unrelated")
    fun realDispatch() = dispatched.countDown()

    @Scheduled(initialDelay = 0, scheduler = "controlled")
    @Scheduled(cron = "0 0 0 * * *", scheduler = "controlled")
    @Scheduled(fixedRate = 60000, scheduler = "controlled")
    @Scheduled(fixedRate = 60000, initialDelay = 1000, scheduler = "controlled")
    @Scheduled(fixedDelay = 60000, scheduler = "controlled")
    @Scheduled(fixedDelay = 60000, initialDelay = 1000, scheduler = "controlled")
    fun sweep() {
        calls.incrementAndGet()
    }
}

// Spring runs internal post-processors after ordinary ones, including FIT4J's async processor.
internal class ScheduleCapture : MergedBeanDefinitionPostProcessor {
    private val suppressed = NoOpTaskScheduler()
    val signatures = TaskScheduler::class.java.methods
        .filter { it.name.startsWith("schedule") && !it.isDefault }
        .associateBy { it.name to it.parameterTypes.toList() }
    val calls = mutableListOf<Pair<String, List<Class<*>>>>()
    val advice = MethodInterceptor { invocation ->
        val signature = invocation.method.name to invocation.method.parameterTypes.toList()
        val method = signatures[signature] ?: return@MethodInterceptor invocation.proceed()
        calls.add(signature)
        method.invoke(suppressed, *invocation.arguments)
    }

    override fun postProcessMergedBeanDefinition(definition: RootBeanDefinition, type: Class<*>, name: String) = Unit

    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any {
        if (beanName != "controlled" || bean !is ThreadPoolTaskScheduler) return bean
        if (bean is Advised) {
            bean.addAdvice(advice)
            return bean
        }
        return ProxyFactory(bean).apply {
            isProxyTargetClass = true
            addAdvice(advice)
        }.proxy
    }
}
