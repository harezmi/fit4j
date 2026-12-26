package org.fit4j.async.fixture

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.core.task.AsyncTaskExecutor
import org.springframework.scheduling.annotation.Async
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture

internal interface TestProcessor {
    fun process(id: Long): String
    fun find(id: Long): String?
}

internal open class AnnotatedAsyncService(private val processor: TestProcessor) {

    @Async("fixtureWorker")
    open fun send(id: Long) {
        processor.process(id)
    }

    @Async
    open fun submitOnDefault(id: Long): CompletableFuture<String> =
        CompletableFuture.completedFuture(processor.process(id))

    @Async("fixtureWorker")
    open fun submit(id: Long): CompletableFuture<String> =
        CompletableFuture.completedFuture(processor.process(id))

    @Async("fixtureWorker")
    open fun find(id: Long): CompletableFuture<String?> =
        CompletableFuture.completedFuture(processor.find(id))
}

internal class ExecutorBasedAsyncService(
    private val processor: TestProcessor,
    private val executor: AsyncTaskExecutor,
) {
    fun submit(id: Long): CompletableFuture<String> =
        executor.submitCompletable(Callable { processor.process(id) })

    fun send(id: Long, onFailure: (Long, Exception) -> Unit) {
        executor.execute {
            try {
                processor.process(id)
            } catch (failure: Exception) {
                onFailure(id, failure)
            }
        }
    }

    fun submitUppercase(id: Long): CompletableFuture<String> =
        submit(id).thenApply { it.uppercase() }
}

internal class InvalidAsyncServices(
    private val processor: TestProcessor,
    private val executor: AsyncTaskExecutor,
) {
    fun inline(id: Long): CompletableFuture<String> =
        CompletableFuture.completedFuture(processor.process(id))

    fun blocking(id: Long): CompletableFuture<String> {
        val result = executor.submitCompletable(Callable { processor.process(id) })
        result.join()
        return result
    }

    fun premature(id: Long): CompletableFuture<String> {
        executor.execute { processor.process(id) }
        return CompletableFuture.completedFuture("accepted")
    }
}

@TestConfiguration(proxyBeanMethods = false)
@EnableAsync
internal class AsyncShellConfiguration {

    @Bean("fixtureWorker")
    fun fixtureWorker() = ThreadPoolTaskExecutor().apply {
        setCorePoolSize(1)
        setMaxPoolSize(1)
        setQueueCapacity(8)
        setThreadNamePrefix("fixture-worker-")
    }

    @Bean
    fun annotatedService(processor: TestProcessor) = AnnotatedAsyncService(processor)

    @Bean
    fun executorBasedService(processor: TestProcessor, @Qualifier("fixtureWorker") worker: AsyncTaskExecutor) =
        ExecutorBasedAsyncService(processor, worker)

    @Bean
    fun invalidServices(processor: TestProcessor, @Qualifier("fixtureWorker") worker: AsyncTaskExecutor) =
        InvalidAsyncServices(processor, worker)
}
