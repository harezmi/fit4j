package org.fit4j.context

import org.fit4j.async.internal.AsyncSettings
import org.fit4j.http.Fit4jTestRestTemplateSupport
import org.junit.jupiter.api.Assertions
import org.springframework.boot.resttestclient.TestRestTemplate
import org.springframework.test.context.junit.jupiter.SpringExtension
import org.junit.jupiter.api.extension.AfterEachCallback
import org.junit.jupiter.api.extension.AfterTestExecutionCallback
import org.junit.jupiter.api.extension.BeforeEachCallback
import org.junit.jupiter.api.extension.BeforeTestExecutionCallback
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.api.extension.TestExecutionExceptionHandler

class Fit4JTestExtension : BeforeEachCallback, AfterEachCallback,
    BeforeTestExecutionCallback, AfterTestExecutionCallback, TestExecutionExceptionHandler {

    override fun beforeEach(context: ExtensionContext) {
        Fit4jTestExecutionRegistry.beginTestMethod(context)
        val state = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        state.asyncAwaitTimeout = state.applicationContext
            ?.getBeanProvider(AsyncSettings::class.java)?.ifAvailable?.awaitTimeout
    }

    override fun afterEach(context: ExtensionContext) {
        try {
            // Setup failures can skip afterTestExecution.
            finalizeTest(trackedOnly = true)
        } finally {
            Fit4jTestExecutionRegistry.endTestMethod(context)
        }
    }

    override fun handleTestExecutionException(context: ExtensionContext, throwable: Throwable) {
        finalizeTest(throwable)
        throw throwable
    }

    override fun beforeTestExecution(context: ExtensionContext) {
        ensureTestRestTemplateExecutionIdPropagation(context)
    }

    private fun ensureTestRestTemplateExecutionIdPropagation(context: ExtensionContext) {
        try {
            val applicationContext = SpringExtension.getApplicationContext(context)
            applicationContext.getBeansOfType(TestRestTemplate::class.java).values.forEach { template ->
                Fit4jTestRestTemplateSupport.ensureExecutionIdPropagation(template)
            }
        } catch (_: Exception) {
        }
    }

    override fun afterTestExecution(context: ExtensionContext) {
        finalizeTest()
    }

    private fun finalizeTest(primary: Throwable? = null, trackedOnly: Boolean = false) {
        val state = Fit4jTestExecutionRegistry.currentState() ?: return
        val timeout = state.asyncAwaitTimeout
        if (timeout == null) {
            if (!trackedOnly) verifyFailedCalls(state.failedCalls)
            return
        }
        if (!state.asyncTracker.beginFinalization()) return

        var failure = primary
        fun attempt(action: () -> Unit) {
            try {
                action()
            } catch (ex: Throwable) {
                if (failure == null) failure = ex else failure?.addSuppressed(ex)
            }
        }
        attempt { state.asyncTracker.awaitCompletionAndClose(timeout) }
        attempt { verifyFailedCalls(state.failedCalls) }
        if (primary == null) failure?.let { throw it }
    }

    private fun verifyFailedCalls(failedCalls: List<FailedCall>) {
        if (failedCalls.isEmpty()) return
        Assertions.fail<Unit>(
            "There are failed calls on the server side due to untrained external component interactions:\n" +
                failedCalls.joinToString(separator = "\n", postfix = "\n")
        )
    }
}
