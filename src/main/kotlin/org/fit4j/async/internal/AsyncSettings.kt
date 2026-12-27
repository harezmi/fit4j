package org.fit4j.async.internal

import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.boot.context.properties.bind.Bindable
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.context.annotation.Role
import org.springframework.core.env.Environment
import java.time.Duration

@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
internal class AsyncSettings(environment: Environment) {
    private val binder = Binder.get(environment)

    val executorNames = binder.bind("fit4j.async.executors", Bindable.listOf(String::class.java))
        .orElse(null).orEmpty().toSet()
    val probeTimeout = duration("fit4j.async.timeout", 5).also(::validateProbeTimeout)
    val releaseTimeout = timeout("fit4j.async.probe-release-timeout", 15)
    val trackingEnabled = environment.getProperty("fit4j.testClass.isFunctionalIntegrationTest", Boolean::class.java, false) &&
        (binder.bind("fit4j.async.tracking.enabled", Boolean::class.java).orElse(null) ?: true)
    val awaitTimeout = if (trackingEnabled) timeout("fit4j.async.tracking.await-timeout", 10) else null

    private fun duration(key: String, defaultSeconds: Long): Duration =
        binder.bind(key, Duration::class.java).orElse(null) ?: Duration.ofSeconds(defaultSeconds)

    private fun timeout(key: String, defaultSeconds: Long): Duration =
        duration(key, defaultSeconds).also { validateTimeout(it, key) }

    fun validateTimeout(timeout: Duration, name: String) {
        require(timeout > Duration.ZERO && timeout <= Duration.ofNanos(Long.MAX_VALUE)) {
            "$name must be positive and fit in nanoseconds"
        }
    }

    fun validateProbeTimeout(timeout: Duration) {
        require(timeout > Duration.ZERO && timeout <= Duration.ofNanos(Long.MAX_VALUE).minusSeconds(1)) {
            "Probe timeout (fit4j.async.timeout) must be positive and leave room for a one-second safety margin in nanoseconds"
        }
    }
}
