package org.fit4j.async.internal

import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.context.annotation.Role
import org.springframework.core.env.Environment
import java.time.Duration

@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
internal class AsyncTrackingSettings(environment: Environment) {
    private val binder = Binder.get(environment)
    val enabled = environment.getProperty("fit4j.testClass.isFunctionalIntegrationTest", Boolean::class.java, false) &&
        (binder.bind("fit4j.async.tracking.enabled", Boolean::class.java).orElse(null) ?: true)

    val awaitTimeout = if (enabled) {
        binder.bind("fit4j.async.tracking.await-timeout", Duration::class.java).orElse(null) ?: Duration.ofSeconds(10)
    } else null

    init {
        require(awaitTimeout == null || (awaitTimeout > Duration.ZERO && awaitTimeout <= Duration.ofNanos(Long.MAX_VALUE))) {
            "fit4j.async.tracking.await-timeout must be positive and fit in nanoseconds"
        }
    }
}
