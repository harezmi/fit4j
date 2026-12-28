package org.fit4j.examples.async

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

@Configuration(proxyBeanMethods = false)
@EnableAsync
class AsyncConfiguration {
    /** Pooled worker for predictable thread names in ITs. A local `SimpleAsyncTaskExecutor` singleton is also discovered when async support is enabled. */
    @Bean
    fun notificationExecutor() = ThreadPoolTaskExecutor().apply {
        setThreadNamePrefix("notification-")
    }
}
