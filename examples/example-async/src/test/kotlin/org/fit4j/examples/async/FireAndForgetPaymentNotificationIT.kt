package org.fit4j.examples.async

import org.fit4j.annotation.IT
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.EnableFit4jAsync
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS

@IT
@EnableFit4jAsync
class FireAndForgetPaymentNotificationIT @Autowired constructor(
    private val async: AsyncTestSupport,
    private val annotated: AsyncPaymentNotificationService,
    private val programmatic: ExecutorBasedPaymentNotificationService,
) {
    @MockitoBean
    private lateinit var processor: PaymentNotificationProcessor

    @Test
    fun `annotated shell returns before processing finishes`() {
        verifyNotification(annotated::notifyPaymentCompletedAndForget)
    }

    @Test
    fun `executor based shell returns before processing finishes`() {
        verifyNotification(programmatic::notifyPaymentCompletedAndForget)
    }

    private fun verifyNotification(notify: (Long) -> Unit) {
        val probe = async.probe<NotificationResult>()
        val worker = CompletableFuture<String>()
        `when`(processor.process(123L)).thenAnswer {
            val result = probe.holdReturning(NotificationResult(delivered = true))
            worker.complete(Thread.currentThread().name)
            result
        }

        probe.verifyFireAndForget { notify(123L) }

        assertTrue(worker.get(5, SECONDS).startsWith("notification-"))
    }
}
