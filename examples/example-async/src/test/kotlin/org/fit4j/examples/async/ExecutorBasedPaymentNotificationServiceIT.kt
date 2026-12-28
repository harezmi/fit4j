package org.fit4j.examples.async

import org.springframework.beans.factory.annotation.Autowired

class ExecutorBasedPaymentNotificationServiceIT @Autowired constructor(
    private val service: ExecutorBasedPaymentNotificationService,
) : AsyncPaymentNotificationContract() {
    override fun notifyPaymentCompleted(paymentId: Long) = service.notifyPaymentCompleted(paymentId)
}
