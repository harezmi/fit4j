package org.fit4j.examples.async

import org.fit4j.annotation.IT
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.EnableFit4jAsync
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.bean.override.mockito.MockitoBean
import java.util.concurrent.CompletableFuture

@IT
@EnableFit4jAsync
abstract class AsyncPaymentNotificationContract {
    @Autowired
    private lateinit var async: AsyncTestSupport

    @MockitoBean
    private lateinit var processor: PaymentNotificationProcessor

    protected abstract fun notifyPaymentCompleted(paymentId: Long): CompletableFuture<NotificationResult>

    @Test
    fun `caller returns a pending future while the notification worker processes the payment`() {
        val probe = async.probe<NotificationResult>()
        val result = NotificationResult(delivered = true)
        `when`(processor.process(123L)).thenAnswer { probe.holdReturning(result) }

        val execution = probe.verifyFuture { notifyPaymentCompleted(123L) }

        assertTrue(execution.worker.name.startsWith("notification-"))
        assertSame(result, execution.result)
        verify(processor).process(123L)
    }

    @Test
    fun `future propagates the original business failure`() {
        val probe = async.probe<NotificationResult>()
        val failure = IllegalStateException("Payment notification failed")
        `when`(processor.process(123L)).thenAnswer { probe.holdThrowing(failure) }

        val execution = probe.verifyFailure { notifyPaymentCompleted(123L) }

        assertSame(failure, execution.cause)
    }
}
