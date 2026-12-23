package org.fit4j.async.config

import org.fit4j.async.internal.AsyncCallerExecutor
import org.springframework.context.annotation.Bean

// Import explicitly to keep async support out of component scanning.
internal class Fit4jAsyncConfiguration {

    @Bean
    fun fit4jCallerExecutor() = AsyncCallerExecutor()
}
