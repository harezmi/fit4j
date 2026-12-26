package org.fit4j.context

import org.fit4j.async.internal.AsyncExecutorPostProcessor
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
            ?.getBeanProvider(AsyncExecutorPostProcessor::class.java)?.ifAvailable?.awaitTimeout
    }

    override fun afterEach(context: ExtensionContext) {
        try {
            // Setup failures can skip afterTestExecution.
            finalizeTrackedTest()
        } finally {
            Fit4jTestExecutionRegistry.endTestMethod(context)
        }
    }

    override fun handleTestExecutionException(context: ExtensionContext, throwable: Throwable) {
        if (!finalizeTrackedTest(throwable)) failIfThereExistsFailedCalls()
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
        if (!finalizeTrackedTest()) failIfThereExistsFailedCalls()
    }

    private fun finalizeTrackedTest(primary: Throwable? = null): Boolean {
        val state = Fit4jTestExecutionRegistry.currentState() ?: return false
        val timeout = state.asyncAwaitTimeout ?: return false
        if (!state.asyncTracker.beginFinalization()) return true

        var failure = primary
        fun attempt(action: () -> Unit) {
            try {
                action()
            } catch (ex: Throwable) {
                if (failure == null) failure = ex else failure?.addSuppressed(ex)
            }
        }
        attempt { state.asyncTracker.awaitCompletion(timeout) }
        attempt { failIfThereExistsFailedCalls() }
        if (primary == null) failure?.let { throw it }
        return true
    }

    private fun failIfThereExistsFailedCalls() {
        val failedCalls = Fit4JTestContextManager.getFailedCalls()
        if (!failedCalls.isNullOrEmpty()) {
            Assertions.fail<String>("There are failed calls on the server side due to untrained external component interactions:\n${printFailedCalls(failedCalls)}")
        }
    }

    private fun printFailedCalls(failedCalls: List<FailedCall>): String {
        val builder = StringBuilder()
        failedCalls.forEach {
            builder.append(it.toString() + "\n")
        }
        return builder.toString()
    }
}
