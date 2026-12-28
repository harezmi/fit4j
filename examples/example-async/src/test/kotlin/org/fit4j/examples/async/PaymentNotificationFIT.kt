package org.fit4j.examples.async

import org.fit4j.annotation.FIT
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.EnableFit4jAsync
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration

@FIT
@EnableFit4jAsync
class PaymentNotificationFIT @Autowired constructor(
    private val service: AsyncPaymentNotificationService,
    private val async: AsyncTestSupport,
    private val jdbc: JdbcTemplate,
) {
    @Test
    fun `a completed payment produces a delivery record`() {
        service.notifyPaymentCompletedAndForget(123L)
        async.awaitCompletion()

        val status = jdbc.queryForObject(
            "SELECT status FROM payment_notification WHERE payment_id = ?", String::class.java, 123L
        )
        assertEquals("DELIVERED", status)
    }

    @Test
    fun `payment notifications use the dedicated executor`() {
        service.notifyPaymentCompletedAndForget(456L)
        async.awaitCompletion(Duration.ofSeconds(5))

        val submission = async.executionHistory().single()
        assertEquals("notificationExecutor", submission.executorName)
    }

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        // An unqualified @Async call would run here instead of on notificationExecutor.
        @Bean
        fun taskExecutor() = ThreadPoolTaskExecutor()

        @Bean
        fun processor(jdbc: JdbcTemplate) = PaymentNotificationProcessor { paymentId ->
            jdbc.update("INSERT INTO payment_notification (payment_id, status) VALUES (?, 'DELIVERED')", paymentId)
            NotificationResult(delivered = true)
        }
    }
}
