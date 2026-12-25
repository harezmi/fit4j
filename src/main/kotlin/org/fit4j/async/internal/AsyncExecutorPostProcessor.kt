package org.fit4j.async.internal

import org.aopalliance.intercept.MethodInterceptor
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.springframework.aop.framework.ProxyFactory
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.core.env.Environment
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.Callable
import java.util.concurrent.ThreadPoolExecutor

internal class AsyncExecutorPostProcessor(
    private val factory: ConfigurableListableBeanFactory,
    environment: Environment,
) : BeanPostProcessor, SmartInitializingSingleton {
    private val binder = Binder.get(environment)
    private val names = binder.bind("fit4j.async.executors", Bindable.listOf(String::class.java))
        .orElse(null).orEmpty().toSet()
    private val propagate = binder.bind("fit4j.async.context-propagation.enabled", Boolean::class.java).orElse(null) ?: true

    private val tracking = binder.bind("fit4j.async.tracking.enabled", Boolean::class.java).orElse(null) ?: false

    init {
        require(!tracking || (propagate && names.isNotEmpty())) {
            "fit4j.async.tracking.enabled requires selected executors and context propagation"
        }
    }

    override fun afterSingletonsInstantiated() {
        for (name in names) {
            require(factory.containsBeanDefinition(name) && factory.isTypeMatch(name, ThreadPoolTaskExecutor::class.java)) {
                "fit4j.async.executors requires a local ThreadPoolTaskExecutor bean named '$name'"
            }
        }
    }

    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any {
        if (!propagate || beanName !in names || bean !is ThreadPoolTaskExecutor) return bean

        if (tracking) {
            require(bean.threadPoolExecutor.rejectedExecutionHandler.javaClass == ThreadPoolExecutor.AbortPolicy::class.java) {
                "Async tracking requires AbortPolicy on '$beanName' so rejected submissions are observable"
            }
        }

        // Wrap submissions without replacing the application's TaskDecorator or executor policies.
        return ProxyFactory(bean).apply {
            isProxyTargetClass = true
            addAdvice(MethodInterceptor { invocation ->
                val method = invocation.method
                if (method.name in submissionMethods && method.parameterTypes.firstOrNull() in taskTypes) {
                    if (tracking) {
                        Fit4jTestExecutionRegistry.currentState()?.asyncTasks?.add(AsyncTaskRecord(beanName, method.name))
                    }
                    val args = invocation.arguments
                    when (val task = args[0]) {
                        is Runnable -> args[0] = Fit4jTaskDecorator.decorate(task)
                        is Callable<*> -> {
                            val id = Fit4jTestExecutionRegistry.currentExecutionId()
                            args[0] = Callable { Fit4jTestExecutionRegistry.withExecutionId(id) { task.call() } }
                        }
                    }
                }
                invocation.proceed()
            })
        }.proxy
    }

    private val taskTypes = setOf<Class<*>>(Runnable::class.java, Callable::class.java)
    private val submissionMethods = setOf("execute", "submit", "submitCompletable")
}
