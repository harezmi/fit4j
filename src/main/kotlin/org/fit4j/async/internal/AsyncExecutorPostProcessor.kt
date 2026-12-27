package org.fit4j.async.internal

import org.aopalliance.intercept.MethodInterceptor
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.springframework.aop.framework.ProxyFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.core.env.Environment
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.Callable
import java.util.concurrent.ThreadPoolExecutor

internal class AsyncExecutorPostProcessor(
    private val factory: ConfigurableListableBeanFactory,
    environment: Environment,
) : BeanPostProcessor, SmartInitializingSingleton {
    private val binder = Binder.get(environment)
    private val names = binder.bind("fit4j.async.executors", Bindable.listOf(String::class.java))
        .orElse(null).orEmpty().toSet()
    private val tracking = environment.getProperty("fit4j.testClass.isFunctionalIntegrationTest", Boolean::class.java, false) &&
        (binder.bind("fit4j.async.tracking.enabled", Boolean::class.java).orElse(null) ?: true)

    val awaitTimeout = if (tracking) {
        binder.bind("fit4j.async.tracking.await-timeout", Duration::class.java).orElse(null) ?: Duration.ofSeconds(10)
    } else null

    init {
        require(awaitTimeout == null || (awaitTimeout > Duration.ZERO && awaitTimeout <= Duration.ofNanos(Long.MAX_VALUE))) {
            "fit4j.async.tracking.await-timeout must be positive and fit in nanoseconds"
        }
    }

    override fun afterSingletonsInstantiated() {
        for (name in names) {
            require(factory.containsBeanDefinition(name) && factory.isTypeMatch(name, ThreadPoolTaskExecutor::class.java)) {
                "fit4j.async.executors requires a local ThreadPoolTaskExecutor bean named '$name'"
            }
        }
    }

    private fun isSelectedExecutor(beanName: String): Boolean {
        if (!factory.containsBeanDefinition(beanName)) return false
        if (names.isNotEmpty()) return beanName in names

        val definition = factory.getMergedBeanDefinition(beanName)
        return definition.isSingleton && definition.role == BeanDefinition.ROLE_APPLICATION
    }

    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any {
        if (bean !is ThreadPoolTaskExecutor || !isSelectedExecutor(beanName)) return bean

        val callerRuns = if (tracking) configureRejectionHandling(bean.threadPoolExecutor, beanName) else null

        return ProxyFactory(bean).apply {
            isProxyTargetClass = true
            addAdvice(MethodInterceptor { invocation ->
                val method = invocation.method
                if (method.name !in submissionMethods || method.parameterTypes.firstOrNull() !in taskTypes) {
                    return@MethodInterceptor invocation.proceed()
                }

                val scope = if (tracking) Fit4jTestExecutionRegistry.currentState() else null
                val record = scope?.let { AsyncTaskRecord(beanName, method.name) }
                val id = Fit4jTestExecutionRegistry.currentExecutionId()
                val args = invocation.arguments
                args[0] = when (val task = args[0]) {
                    is Runnable -> Runnable { runTask(record, id) { task.run() } }
                    is Callable<*> -> Callable { runTask(record, id) { task.call() } }
                    else -> return@MethodInterceptor invocation.proceed()
                }
                if (record == null) return@MethodInterceptor invocation.proceed()
                scope.asyncTracker.register(record)
                record.submit {
                    if (callerRuns == null) invocation.proceed() else callerRuns.submit(record, invocation::proceed)
                }
            })
        }.proxy
    }

    private fun configureRejectionHandling(pool: ThreadPoolExecutor, beanName: String): TrackingCallerRunsPolicy? =
        when (pool.rejectedExecutionHandler.javaClass) {
            ThreadPoolExecutor.AbortPolicy::class.java -> null
            ThreadPoolExecutor.CallerRunsPolicy::class.java ->
                TrackingCallerRunsPolicy().also { pool.rejectedExecutionHandler = it }
            else -> throw IllegalArgumentException(
                "Async tracking requires AbortPolicy or CallerRunsPolicy on '$beanName'. " +
                    "Set fit4j.async.tracking.enabled=false to use other rejection policies."
            )
        }

    private fun <T> runTask(record: AsyncTaskRecord?, id: String?, task: () -> T): T {
        if (record == null) return Fit4jTestExecutionRegistry.withExecutionId(id, task)
        return record.run { Fit4jTestExecutionRegistry.withExecutionId(id, task) }
    }

    private val taskTypes = setOf<Class<*>>(Runnable::class.java, Callable::class.java)
    private val submissionMethods = setOf("execute", "submit", "submitCompletable")
}
