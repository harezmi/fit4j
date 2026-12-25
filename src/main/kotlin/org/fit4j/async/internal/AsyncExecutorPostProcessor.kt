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

internal class AsyncExecutorPostProcessor(
    private val factory: ConfigurableListableBeanFactory,
    environment: Environment,
) : BeanPostProcessor, SmartInitializingSingleton {
    private val binder = Binder.get(environment)
    private val names = binder.bind("fit4j.async.executors", Bindable.listOf(String::class.java))
        .orElse(null).orEmpty().toSet()
    private val propagate = binder.bind("fit4j.async.context-propagation.enabled", Boolean::class.java).orElse(null) ?: true

    override fun afterSingletonsInstantiated() {
        for (name in names) {
            require(factory.containsBeanDefinition(name) && factory.isTypeMatch(name, ThreadPoolTaskExecutor::class.java)) {
                "fit4j.async.executors requires a local ThreadPoolTaskExecutor bean named '$name'"
            }
        }
    }

    override fun postProcessAfterInitialization(bean: Any, beanName: String): Any {
        if (!propagate || beanName !in names || bean !is ThreadPoolTaskExecutor) return bean

        // Wrap submissions without replacing the application's TaskDecorator or executor policies.
        return ProxyFactory(bean).apply {
            isProxyTargetClass = true
            addAdvice(MethodInterceptor { invocation ->
                if (invocation.method.name in submissionMethods) {
                    val args = invocation.arguments
                    when (val task = args.firstOrNull()) {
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

    private val submissionMethods = setOf("execute", "submit", "submitCompletable")
}
