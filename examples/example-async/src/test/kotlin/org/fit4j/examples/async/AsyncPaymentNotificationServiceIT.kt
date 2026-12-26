package org.fit4j.examples.async

import org.springframework.beans.factory.annotation.Autowired

class AsyncPaymentNotificationServiceIT @Autowired constructor(
    private val service: AsyncPaymentNotificationService,
) : AsyncPaymentNotificationContract() {
    override fun notifyPaymentCompleted(paymentId: Long) = service.notifyPaymentCompleted(paymentId)
}
