package org.fit4j.async

import org.fit4j.async.internal.ProbeGate
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.util.concurrent.TimeoutException

internal class ProbeGateTest {

    @Test
    fun `safety expiry reaches the coordinator even when the worker failure is caught`() {
        val gate = ProbeGate(Duration.ofMillis(1))
        val expired = assertThrows(IllegalStateException::class.java) { gate.awaitRelease() }

        assertTrue(expired.cause is TimeoutException)
        assertSame(expired, assertThrows(IllegalStateException::class.java) { gate.close() })
    }

    @Test
    fun `worker interruption is suppressed when verification already failed`() {
        val primary = AssertionError("Verification failed")
        val failure = assertThrows(AssertionError::class.java) {
            ProbeGate(Duration.ofSeconds(5)).use { gate ->
                Thread.currentThread().interrupt()
                try {
                    assertThrows(InterruptedException::class.java) { gate.awaitRelease() }
                    assertTrue(Thread.currentThread().isInterrupted)
                } finally {
                    Thread.interrupted()
                }
                throw primary
            }
        }

        assertSame(primary, failure)
        assertTrue(failure.suppressed.single().cause is InterruptedException)
    }
}
