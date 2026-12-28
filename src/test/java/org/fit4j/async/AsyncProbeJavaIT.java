package org.fit4j.async;

import org.fit4j.annotation.IT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@IT
@EnableFit4jAsync
class AsyncProbeJavaIT {

    @Test
    void shouldVerifyFireAndForgetSubmission(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor worker) throws Exception {
        AsyncProbe<String> probe = async.probe();
        CompletableFuture<String> processed = new CompletableFuture<>();

        probe.verifyFireAndForget(() -> worker.execute(() -> processed.complete(probe.holdReturning("sent"))));

        assertEquals("sent", processed.get(5, TimeUnit.SECONDS));
    }

    @Test
    void shouldRejectANullFuture(@Autowired AsyncTestSupport async) {
        AsyncProbe<Void> probe = async.probe();

        ExecutionException failure = assertThrows(ExecutionException.class, () -> probe.verifyFuture(() -> null));

        assertEquals("Service invocation returned a null future", failure.getCause().getMessage());
    }

    @Test
    void shouldExposeTheOriginalWorkerFailure(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor worker) {
        AsyncProbe<String> probe = async.probe();
        IllegalStateException failure = new IllegalStateException("Processing failed");

        AsyncFailure execution = probe.verifyFailure(
                () -> worker.submitCompletable(() -> probe.holdThrowing(failure)));

        assertSame(failure, execution.getCause());
    }

    @Test
    void shouldPreserveSuccessfulVoidCompletion(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor worker) {
        AsyncProbe<Void> probe = async.probe();

        AsyncExecution<Void> execution = probe.verifyFuture(
                () -> worker.submitCompletable(() -> probe.holdReturning(null)));

        assertNull(execution.getResult());
    }
}
