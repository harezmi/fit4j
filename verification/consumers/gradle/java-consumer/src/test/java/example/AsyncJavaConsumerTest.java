package example;

import org.fit4j.annotation.FIT;
import org.fit4j.async.AsyncExecution;
import org.fit4j.async.AsyncProbe;
import org.fit4j.async.AsyncTestSupport;
import org.fit4j.async.EnableFit4jAsync;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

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

    private record Notifications(AsyncTaskExecutor executor, LongFunction<String> processor) {
        CompletableFuture<String> send(long id) {
            return executor.submitCompletable(() -> processor.apply(id));
        }
    }
}
