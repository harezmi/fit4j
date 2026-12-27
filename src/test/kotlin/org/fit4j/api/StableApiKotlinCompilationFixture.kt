package org.fit4j.api

import org.fit4j.Fit4J
import org.fit4j.annotation.FIT
import org.fit4j.annotation.FixtureForFIT
import org.fit4j.annotation.IT
import org.fit4j.async.AsyncProbe
import org.fit4j.async.AsyncTaskInfo
import org.fit4j.async.AsyncTaskState
import org.fit4j.async.AsyncTestSupport
import org.fit4j.async.EnableFit4jAsync
import org.fit4j.kafka.KafkaMessageTracker
import org.fit4j.mock.MockResponseProvider
import org.fit4j.postgres.EmbeddedPostgresServer
import org.fit4j.testcontainers.TestContainerDataPopulator
import org.springframework.core.io.Resource
import java.time.Duration
import java.util.concurrent.CompletableFuture

/** Compile-only coverage for supported Kotlin call sites. */
@FIT(fixtureFilePath = "fixtures.yml")
class StableApiKotlinCompilationFixture {
    private val tracker = KafkaMessageTracker()
    private val postgres = EmbeddedPostgresServer(0, "schema.sql")

    @FixtureForFIT("happy-path")
    fun supportedCallsCompile() {
        Fit4J.http {
            path("/health").respond { status(200) }
        }
        tracker.getMessagesPublishedAt("events")
        postgres.builder
    }

    fun awaitAndReadHistory(async: AsyncTestSupport, timeout: Duration? = null): List<AsyncTaskInfo> {
        if (timeout == null) async.awaitCompletion() else async.awaitCompletion(timeout = timeout)
        return async.executionHistory()
    }

    fun completedWorker(task: AsyncTaskInfo): String? =
        if (task.state == AsyncTaskState.COMPLETED && !task.cancellationRequested) task.worker?.name else null

    fun verifyAsync(async: AsyncTestSupport, invoke: () -> CompletableFuture<String>): String =
        async.probe<String>().verifyFuture { invoke() }.result

    fun verifyAsyncFailure(async: AsyncTestSupport, invoke: () -> CompletableFuture<String>): Throwable =
        async.probe<String>().verifyFailure { invoke() }.cause

    fun verifyNotification(async: AsyncTestSupport, send: () -> Unit) {
        async.probe<Unit>().verifyFireAndForget { send() }
    }

    fun answer(probe: AsyncProbe<String>, failure: Throwable?): String =
        if (failure == null) probe.holdReturning("processed") else probe.holdThrowing(failure)

    private val responseProvider = object : MockResponseProvider {
        override fun isApplicableFor(request: Any?) = request is String
        override fun getResponseFor(request: Any?): Any = "response"
    }

    private val dataPopulator = object : TestContainerDataPopulator {
        override fun populateData(resource: Resource) = Unit
    }
}

@IT
@EnableFit4jAsync(executors = ["notificationExecutor"])
class StableItKotlinCompilationFixture
