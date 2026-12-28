package example;

import org.fit4j.annotation.FIT;
import org.fit4j.async.AsyncProbe;
import org.fit4j.async.AsyncTaskInfo;
import org.fit4j.async.AsyncTaskState;
import org.fit4j.async.AsyncTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.test.context.TestPropertySource;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@FIT
@TestPropertySource(properties = "fit4j.async.enabled=true")
@Import(MavenConsumerTest.TestApplication.class)
class AsyncMavenConsumerTest {
    @Test
    void verifiesFireAndForgetUsingPublishedPom(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor worker) throws Exception {
        AsyncProbe<String> probe = async.probe();
        CompletableFuture<String> sent = new CompletableFuture<>();

        probe.verifyFireAndForget(() -> worker.execute(() -> sent.complete(probe.holdReturning("sent"))));

        assertEquals("sent", sent.get(5, TimeUnit.SECONDS));
    }

    @Test
    void waitsAndReadsHistoryUsingPublishedPom(
            @Autowired AsyncTestSupport async,
            @Autowired @Qualifier("applicationTaskExecutor") AsyncTaskExecutor worker) throws Exception {
        CompletableFuture<String> sent = new CompletableFuture<>();
        worker.execute(() -> sent.complete("sent"));
        async.awaitCompletion(Duration.ofSeconds(5));
        assertEquals("sent", sent.getNow(null));

        List<AsyncTaskInfo> history = async.executionHistory();
        assertEquals(AsyncTaskState.COMPLETED, history.get(0).getState());
        assertThrows(UnsupportedOperationException.class, history::clear);
        worker.execute(() -> {});
        async.awaitCompletion();
        assertEquals(2, async.executionHistory().size());
        assertEquals(1, history.size());
    }
}
