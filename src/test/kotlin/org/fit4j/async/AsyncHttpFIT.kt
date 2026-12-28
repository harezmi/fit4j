package org.fit4j.async

import io.mockk.mockk
import org.awaitility.Awaitility.await
import org.fit4j.Fit4J
import org.fit4j.annotation.FIT
import org.fit4j.async.fixture.AnnotatedAsyncService
import org.fit4j.async.fixture.TestProcessor
import org.fit4j.context.FailedCall
import org.fit4j.context.Fit4JTestExtension
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.fit4j.helper.VerificationHelper
import org.fit4j.http.MockWebServerProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.opentest4j.AssertionFailedError
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.scheduling.annotation.EnableAsync
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import org.springframework.test.context.TestPropertySource
import org.springframework.web.client.HttpServerErrorException
import org.springframework.web.client.RestClient
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@EnableFit4jAsync
@TestPropertySource(properties = ["fit4j.async.executors=fixtureWorker"])
internal class AsyncHttpFIT @Autowired constructor(
    private val service: AnnotatedAsyncService,
    private val verification: VerificationHelper,
) {
    @Test
    fun `worker should resolve the current FIT stub and send the payment ID`() {
        Fit4J.http {
            path("/async/payments/42/notification").method("POST").respond {
                status(200).bodyAsText("accepted")
            }
        }

        val result = service.submit(42L).get(5, SECONDS)

        assertEquals("accepted", result)
        // The dispatcher records the trace after writing the response.
        await().atMost(5, SECONDS).untilAsserted {
            verification.verifyHttpRequest("/async/payments/42/notification", "POST")
        }
    }

    @Test
    fun `untrained worker request should fail the originating FIT verification`(
        @Autowired async: AsyncTestSupport,
    ) {
        val scope = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        val expected = FailedCall("HTTP", "/async/payments/73/notification", "POST")
        try {
            val response = service.submit(73L)
            async.awaitCompletion()

            val failure = assertThrows<ExecutionException> { response.get(5, SECONDS) }
            assertTrue(failure.cause is HttpServerErrorException.InternalServerError)
            assertEquals(listOf(expected), scope.failedCalls)

            val report = assertThrows<AssertionFailedError> {
                Fit4JTestExtension().afterTestExecution(mockk())
            }
            assertTrue(report.message.orEmpty().contains(expected.toString()))
        } finally {
            // Remove only the expected call after explicitly exercising the once-only verification.
            scope.failedCalls.remove(expected)
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableAsync
    class Config {
        @Bean
        fun annotatedService(processor: TestProcessor) = AnnotatedAsyncService(processor)

        @Bean
        fun fixtureWorker() = ThreadPoolTaskExecutor()

        @Bean
        fun processor(builder: RestClient.Builder, server: MockWebServerProperties): TestProcessor {
            val client = builder.baseUrl(server.baseUrl()).build()
            return object : TestProcessor {
                override fun process(id: Long): String = checkNotNull(
                    client.post().uri("/async/payments/{id}/notification", id).retrieve().body(String::class.java)
                )

                override fun find(id: Long): String? = error("Not used by the notification shell")
            }
        }
    }
}
