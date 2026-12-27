package org.fit4j.autoconfigure

import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.internal.AsyncCallerExecutor
import org.fit4j.async.internal.AsyncExecutorPostProcessor
import org.fit4j.async.internal.AsyncSettings
import org.fit4j.async.internal.DefaultAsyncTestSupport
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import

@AutoConfiguration
@EnableOnIT
@Import(AsyncSettings::class, AsyncExecutorPostProcessor::class)
@ConditionalOnProperty(name = ["fit4j.async.enabled"], havingValue = "true")
@ConditionalOnMissingBean(AsyncTestSupport::class)
class TestAsyncAutoConfiguration {

    @Bean
    internal fun fit4jCallerExecutor() = AsyncCallerExecutor()

    @Bean
    internal fun asyncTestSupport(caller: AsyncCallerExecutor, settings: AsyncSettings): AsyncTestSupport =
        DefaultAsyncTestSupport(caller, settings)
}
