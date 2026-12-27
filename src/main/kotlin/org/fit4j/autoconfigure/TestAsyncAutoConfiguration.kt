package org.fit4j.autoconfigure

import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.internal.AsyncCallerExecutor
import org.fit4j.async.internal.AsyncExecutorPostProcessor
import org.fit4j.async.internal.AsyncTrackingSettings
import org.fit4j.async.internal.DefaultAsyncTestSupport
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.core.env.Environment
import java.time.Duration

@AutoConfiguration
@EnableOnIT
@Import(AsyncTrackingSettings::class, AsyncExecutorPostProcessor::class)
@ConditionalOnProperty(name = ["fit4j.async.enabled"], havingValue = "true")
@ConditionalOnMissingBean(AsyncTestSupport::class)
class TestAsyncAutoConfiguration {

    @Bean
    internal fun fit4jCallerExecutor() = AsyncCallerExecutor()

    @Bean
    internal fun asyncTestSupport(caller: AsyncCallerExecutor, environment: Environment): AsyncTestSupport {
        val binder = Binder.get(environment)
        return DefaultAsyncTestSupport(
            caller,
            binder.bind("fit4j.async.timeout", Duration::class.java).orElse(null) ?: Duration.ofSeconds(5),
            binder.bind("fit4j.async.probe-release-timeout", Duration::class.java).orElse(null) ?: Duration.ofSeconds(15),
        )
    }
}
