package org.fit4j.dsl

import org.fit4j.context.Fit4jTestExecutionRegistry
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

internal class TestTrainingRegistry<T, Q, R>(
    private val protocol: String,
    private val matches: (T, Q) -> Boolean,
    private val respond: (T, Q) -> R?
) {
    private val trainingsByExecutionId = ConcurrentHashMap<String, CopyOnWriteArrayList<T>>()

    fun register(training: T) {
        val executionId = Fit4jTestExecutionRegistry.currentExecutionId()
            ?: throw IllegalStateException(
                "$protocol DSL can only be used inside an active FIT4J test method or execution scope"
            )
        // Serialize registration with reset for this ID. A late worker must not recreate a cleared list.
        trainingsByExecutionId.compute(executionId) { _, existing ->
            check(Fit4jTestExecutionRegistry.currentState() != null) {
                "$protocol DSL cannot register a stub for an inactive execution scope"
            }
            (existing ?: CopyOnWriteArrayList()).apply { add(training) }
        }
    }

    fun resolve(request: Q): R? {
        val state = Fit4jTestExecutionRegistry.currentState() ?: return null
        val trainings = trainingsByExecutionId[state.id] ?: return null
        val training = trainings.firstOrNull { matches(it, request) } ?: return null
        return respond(training, request)
    }

    fun resetCurrentTest() {
        Fit4jTestExecutionRegistry.currentExecutionId()?.let { trainingsByExecutionId.remove(it) }
    }
}
