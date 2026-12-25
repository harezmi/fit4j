package org.fit4j.async;

import org.fit4j.annotation.IT;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.test.context.TestPropertySource;

import java.util.concurrent.ExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

@IT
@TestPropertySource(properties = "fit4j.async.enabled=true")
class AsyncProbeJavaIT {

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
