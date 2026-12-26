package example;

import org.fit4j.annotation.FIT;
import org.fit4j.async.AsyncProbe;
import org.fit4j.async.AsyncTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.test.context.TestPropertySource;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
