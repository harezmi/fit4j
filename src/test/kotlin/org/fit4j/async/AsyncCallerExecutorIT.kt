package org.fit4j.async

import org.fit4j.annotation.IT
import org.fit4j.async.config.Fit4jAsyncConfiguration
import org.fit4j.async.internal.AsyncCallerExecutor
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.context.ApplicationContext
import org.springframework.context.annotation.Import
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit.SECONDS

@IT
@Import(Fit4jAsyncConfiguration::class)
internal class AsyncCallerExecutorIT @Autowired constructor(
    private val caller: AsyncCallerExecutor,
    private val context: ApplicationContext,
) {

    @Test
    fun `should execute the invocation on a separate caller thread`() {
        val callerThread = caller.submit { Thread.currentThread() }.get(5, SECONDS)

        assertNotSame(Thread.currentThread(), callerThread)
    }

    @Test
    fun `should keep the caller out of application executor candidates`() {
        val callerName = context.getBeanNamesForType(AsyncCallerExecutor::class.java).single()

        assertFalse(context.isTypeMatch(callerName, Executor::class.java))
    }
}
