package org.fit4j.examples.async

import org.springframework.scheduling.annotation.Async
import org.springframework.stereotype.Service
import java.util.concurrent.CompletableFuture

@Service
class AsyncPaymentNotificationService(private val processor: PaymentNotificationProcessor) {
    @Async("notificationExecutor")
    fun notifyPaymentCompleted(paymentId: Long): CompletableFuture<NotificationResult> =
        CompletableFuture.completedFuture(processor.process(paymentId))

    @Async("notificationExecutor")
    fun notifyPaymentCompletedAndForget(paymentId: Long) {
        processor.process(paymentId)
    }
}
