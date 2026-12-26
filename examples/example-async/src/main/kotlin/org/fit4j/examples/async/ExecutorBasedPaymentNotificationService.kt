package org.fit4j.examples.async

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.stereotype.Service
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture

@Service
class ExecutorBasedPaymentNotificationService(
    private val processor: PaymentNotificationProcessor,
    @Qualifier("notificationExecutor") private val executor: AsyncTaskExecutor,
) {
    fun notifyPaymentCompleted(paymentId: Long): CompletableFuture<NotificationResult> =
        executor.submitCompletable(Callable { processor.process(paymentId) })

    fun notifyPaymentCompletedAndForget(paymentId: Long) {
        executor.execute { processor.process(paymentId) }
    }
}
