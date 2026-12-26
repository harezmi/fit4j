package org.fit4j.examples.async

fun interface PaymentNotificationProcessor {
    fun process(paymentId: Long): NotificationResult
}

data class NotificationResult(val delivered: Boolean)
