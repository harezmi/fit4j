package org.fit4j.examples.async

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor

@Configuration(proxyBeanMethods = false)
@EnableAsync
class AsyncConfiguration {
    @Bean
    fun notificationExecutor() = ThreadPoolTaskExecutor().apply {
        setThreadNamePrefix("notification-")
    }
}
