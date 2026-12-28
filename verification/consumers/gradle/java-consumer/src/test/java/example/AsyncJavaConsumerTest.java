package example;

import org.fit4j.annotation.FIT;
import org.fit4j.async.AsyncExecution;
import org.fit4j.async.AsyncProbe;
import org.fit4j.async.AsyncTaskInfo;
import org.fit4j.async.AsyncTaskState;
import org.fit4j.async.AsyncTestSupport;
import org.fit4j.async.EnableFit4jAsync;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@FIT
@EnableFit4jAsync(executors = {"applicationTaskExecutor"})
@Import(JavaConsumerTest.TestApplication.class)
class AsyncJavaConsumerTest {
    @Test
    void verifiesProgrammaticSubmission(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor) {
        AsyncProbe<String> probe = async.probe(Duration.ofSeconds(5));
        Notifications service = new Notifications(executor, id -> probe.holdReturning("sent " + id));

        AsyncExecution<String> execution = probe.verifyFuture(() -> service.send(42L));

        assertEquals("sent 42", execution.getResult());
        assertNotEquals(execution.getCaller().getId(), execution.getWorker().getId());
    }

    @Test
    void readsImmutableHistoryAfterAwaitingCompletion(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor executor)
            throws TimeoutException, InterruptedException {
        Notifications service = new Notifications(executor, id -> Thread.currentThread().getName());

        CompletableFuture<String> workerName = service.send(42L);
        async.awaitCompletion();
        List<AsyncTaskInfo> history = async.executionHistory();
        assertEquals(1, history.size());
        AsyncTaskInfo task = history.get(0);
        assertEquals(1L, task.getId());
        assertEquals("applicationTaskExecutor", task.getExecutorName());
        assertEquals(AsyncTaskState.COMPLETED, task.getState());
        assertFalse(task.getCancellationRequested());
        assertEquals(workerName.getNow(null), task.getWorker().getName());
        assertThrows(UnsupportedOperationException.class, history::clear);

        service.send(73L);
        async.awaitCompletion(Duration.ofSeconds(5));
        assertEquals(2, async.executionHistory().size());
        assertEquals(1, history.size());
    }

    private record Notifications(AsyncTaskExecutor executor, LongFunction<String> processor) {
        CompletableFuture<String> send(long id) {
            return executor.submitCompletable(() -> processor.apply(id));
        }
    }
}
