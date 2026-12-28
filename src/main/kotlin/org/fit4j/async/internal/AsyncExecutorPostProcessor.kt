package org.fit4j.async.internal

import org.aopalliance.intercept.MethodInterceptor
import org.aopalliance.intercept.MethodInvocation
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.springframework.aop.framework.ProxyFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.Callable
import java.util.concurrent.ThreadPoolExecutor

internal class AsyncExecutorPostProcessor(
    private val factory: ConfigurableListableBeanFactory,
    settings: AsyncSettings,
) : BeanPostProcessor, SmartInitializingSingleton {
    private val names = settings.executorNames
    private val tracking = settings.trackingEnabled

    override fun afterSingletonsInstantiated() {
        for (name in names) {
            require(factory.containsBeanDefinition(name) && factory.isTypeMatch(name, AsyncTaskExecutor::class.java)) {
                "fit4j.async.executors requires a local AsyncTaskExecutor bean named '$name'"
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
        if (bean !is AsyncTaskExecutor || !isSelectedExecutor(beanName)) return bean
        return createExecutorProxy(bean, beanName)
    }

    private fun createExecutorProxy(executor: AsyncTaskExecutor, beanName: String): Any {
        val callerRuns = if (tracking) poolRejectionAdapter(executor, beanName) else null
        return ProxyFactory(executor).apply {
            isProxyTargetClass = true
            addAdvice(MethodInterceptor { interceptSubmission(it, beanName, callerRuns) })
        }.proxy
    }

    private fun poolRejectionAdapter(executor: AsyncTaskExecutor, beanName: String): TrackingCallerRunsPolicy? {
        if (executor !is ThreadPoolTaskExecutor) return null
        return configureRejectionHandling(executor.threadPoolExecutor, beanName)
    }

    private fun interceptSubmission(
        invocation: MethodInvocation,
        beanName: String,
        callerRuns: TrackingCallerRunsPolicy?,
    ): Any? {
        val method = invocation.method
        if (method.name !in submissionMethods || method.parameterTypes.firstOrNull() !in taskTypes) {
            return invocation.proceed()
        }

        val scope = if (tracking) Fit4jTestExecutionRegistry.currentState() else null
        val record = scope?.let { AsyncTaskRecord(beanName, method.name) }
        val args = invocation.arguments
        args[0] = wrapTask(args[0], record) ?: return invocation.proceed()
        if (record == null) return invocation.proceed()

        scope.asyncTracker.register(record)
        return record.submit {
            if (callerRuns == null) invocation.proceed() else callerRuns.submit(record, invocation::proceed)
        }
    }

    private fun wrapTask(task: Any?, record: AsyncTaskRecord?): Any? = when (task) {
        is Runnable -> {
            val decorated = Fit4jTaskDecorator.decorate(task)
            if (record == null) decorated else Runnable { record.run { decorated.run() } }
        }
        is Callable<*> -> {
            val decorated = Fit4jTaskDecorator.decorate(task)
            if (record == null) decorated else Callable { record.run { decorated.call() } }
        }
        else -> null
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

    private val taskTypes = setOf<Class<*>>(Runnable::class.java, Callable::class.java)
    private val submissionMethods = setOf("execute", "submit", "submitCompletable")
}
