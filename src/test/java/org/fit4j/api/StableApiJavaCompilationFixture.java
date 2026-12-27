package org.fit4j.api;

import org.fit4j.Fit4J;
import org.fit4j.annotation.FIT;
import org.fit4j.annotation.FixtureForFIT;
import org.fit4j.annotation.IT;
import org.fit4j.async.AsyncProbe;
import org.fit4j.async.AsyncTaskInfo;
import org.fit4j.async.AsyncTaskState;
import org.fit4j.async.AsyncTestSupport;
import org.fit4j.async.EnableFit4jAsync;
import org.fit4j.kafka.KafkaMessageTracker;
import org.fit4j.mock.MockResponseProvider;
import org.fit4j.postgres.EmbeddedPostgresServer;
import org.fit4j.testcontainers.TestContainerDataPopulator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;

/** Compile-only coverage for supported Java call sites. */
@FIT(fixtureFilePath = "fixtures.yml", webEnvironment = SpringBootTest.WebEnvironment.MOCK)
class StableApiJavaCompilationFixture {

    private final KafkaMessageTracker tracker = new KafkaMessageTracker();
    private final EmbeddedPostgresServer postgres = new EmbeddedPostgresServer(0, "schema.sql");

    @FixtureForFIT(name = "happy-path")
    void supportedCallsCompile() {
        Fit4J.http(http -> http.path("/health").respond(response -> response.status(200)));
        tracker.getMessagesPublishedAt("events");
        postgres.getBuilder();
    }

    List<AsyncTaskInfo> awaitAndReadHistory(AsyncTestSupport async, Duration timeout)
            throws TimeoutException, InterruptedException {
        if (timeout == null) {
            async.awaitCompletion();
        } else {
            async.awaitCompletion(timeout);
        }
        return async.executionHistory();
    }

    boolean isRejectedSubmission(AsyncTaskInfo task, long id, String executor) {
        return task.getId() == id && task.getExecutorName().equals(executor)
                && task.getState() == AsyncTaskState.REJECTED
                && task.getWorker() == null && !task.getCancellationRequested();
    }

    void configureWorker(AsyncTestSupport async, ThreadPoolTaskExecutor worker) {
        worker.setTaskDecorator(async.taskDecorator());
    }

    String verifyAsync(AsyncTestSupport async, Callable<CompletableFuture<String>> invocation) {
        AsyncProbe<String> probe = async.probe(Duration.ofSeconds(5));
        return probe.verifyFuture(() -> invocation.call()).getResult();
    }

    Throwable verifyAsyncFailure(AsyncTestSupport async, Callable<CompletableFuture<String>> invocation) {
        return async.<String>probe().verifyFailure(invocation).getCause();
    }

    void verifyNotification(AsyncTestSupport async, Runnable send) {
        async.<Void>probe().verifyFireAndForget(send);
    }

    String answer(AsyncProbe<String> probe, Throwable failure) {
        return failure == null ? probe.holdReturning("processed") : probe.holdThrowing(failure);
    }

    private final MockResponseProvider responseProvider = new MockResponseProvider() {
        @Override
        public boolean isApplicableFor(Object request) {
            return request instanceof String;
        }

        @Override
        public Object getResponseFor(Object request) {
            return "response";
        }

        @Override
        public int getOrder() {
            return 0;
        }
    };

    private final TestContainerDataPopulator dataPopulator = new TestContainerDataPopulator() {
        @Override
        public void populateData(Resource resource) {
            // Consumer-provided population hook.
        }
    };
}

@IT
@EnableFit4jAsync(executors = {"notificationExecutor"})
class StableItJavaCompilationFixture {
}
