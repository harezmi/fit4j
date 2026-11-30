package org.fit4j.http

import feign.Feign
import feign.RequestInterceptor
import feign.RequestLine

import jakarta.servlet.DispatcherType
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.fit4j.annotation.FIT
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.fit4j.scope.TestScoped
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.boot.resttestclient.TestRestTemplate
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.cloud.openfeign.EnableFeignClients
import org.springframework.cloud.openfeign.FeignClient
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Profile
import org.springframework.core.Ordered
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.filter.OncePerRequestFilter
import java.net.URI
import java.util.concurrent.Callable

@FIT
@Import(ExecutionIdEmbeddedServerPropagationFIT.TestConfig::class)
@ActiveProfiles("test", ExecutionIdEmbeddedServerPropagationFIT.PROFILE)
class ExecutionIdEmbeddedServerPropagationFIT {

    companion object {
        const val PROFILE = "execution-id-propagation-fit"
    }

    @Autowired
    private lateinit var restTemplate: TestRestTemplate

    @Autowired
    private lateinit var scopedProbe: EmbeddedServerScopedProbe

    @LocalServerPort
    private var serverPort: Int = 0

    @Autowired
    @Qualifier("fit4jExecutionIdFeignInterceptor")
    private lateinit var feignInterceptor: RequestInterceptor

    @Autowired
    private lateinit var springFeignProbe: SpringFeignProbe

    @FeignClient(name = "fit4j-execution-probe", url = "http://localhost")
    interface SpringFeignProbe {
        @GetMapping("/fit4j/scoped-message")
        fun scopedMessage(server: URI): String
    }

    @Test
    fun `Spring Cloud Feign client discovers the execution interceptor automatically`() {
        scopedProbe.message = "from-spring-feign"
        assertEquals("from-spring-feign", springFeignProbe.scopedMessage(URI.create("http://localhost:$serverPort")))
    }

    interface FeignProbe {
        @RequestLine("GET /fit4j/scoped-message")
        fun scopedMessage(): String
    }

    @Test
    fun `Feign request resolves TestScoped beans on the server`() {
        val client = Feign.builder()
            .requestInterceptor(feignInterceptor)
            .target(FeignProbe::class.java, "http://localhost:$serverPort")

        scopedProbe.message = "from-feign"
        assertEquals("from-feign", client.scopedMessage())
    }

    @Test
    fun `embedded server resolves execution id and TestScoped beans on worker thread`() {
        val testThreadId = Fit4jTestExecutionRegistry.currentExecutionId()
        assertNotNull(testThreadId)

        scopedProbe.message = "from-test-thread"

        val idOnServer = restTemplate.getForObject("/fit4j/execution-id", String::class.java)
        assertEquals(testThreadId, idOnServer)

        val messageOnServer = restTemplate.getForObject("/fit4j/scoped-message", String::class.java)
        assertEquals("from-test-thread", messageOnServer)
    }

    @Test
    fun `embedded server propagates execution id and TestScoped beans to MVC Callable`() {
        val testThreadId = Fit4jTestExecutionRegistry.currentExecutionId()
        assertNotNull(testThreadId)

        scopedProbe.message = "from-test-thread"

        val asyncIdResponse = restTemplate.getForEntity("/fit4j/async-execution-id", String::class.java)
        assertEquals(testThreadId, asyncIdResponse.body)
        assertEquals(testThreadId, asyncIdResponse.headers.getFirst(ASYNC_DISPATCH_EXECUTION_ID_HEADER))

        val messageOnCallableWorker = restTemplate.getForObject("/fit4j/async-scoped-message", String::class.java)
        assertEquals("from-test-thread", messageOnCallableWorker)
    }

    @TestConfiguration
    @EnableFeignClients(clients = [SpringFeignProbe::class])
    @Profile(PROFILE)
    class TestConfig {

        @Bean
        @TestScoped
        fun scopedProbe(): EmbeddedServerScopedProbe = EmbeddedServerScopedProbe()

        @Bean
        fun probeEndpoints(scopedProbe: EmbeddedServerScopedProbe): ProbeEndpoints =
            ProbeEndpoints(scopedProbe)

        @Bean
        fun asyncDispatchProbeFilter(): FilterRegistrationBean<OncePerRequestFilter> {
            val filter: OncePerRequestFilter = object : OncePerRequestFilter() {
                override fun shouldNotFilterAsyncDispatch(): Boolean = false

                override fun doFilterInternal(
                    request: HttpServletRequest,
                    response: HttpServletResponse,
                    filterChain: FilterChain,
                ) {
                    if (request.dispatcherType == DispatcherType.ASYNC) {
                        Fit4jTestExecutionRegistry.currentExecutionId()?.let {
                            response.setHeader(ASYNC_DISPATCH_EXECUTION_ID_HEADER, it)
                        }
                    }
                    filterChain.doFilter(request, response)
                }
            }
            return FilterRegistrationBean(filter).apply {
                order = Ordered.HIGHEST_PRECEDENCE + 1
                setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC)
            }
        }
    }
}

private const val ASYNC_DISPATCH_EXECUTION_ID_HEADER = "X-Fit4j-Async-Dispatch-Execution-Id"

open class EmbeddedServerScopedProbe {
    var message: String = ""
}

@RestController
@Profile(ExecutionIdEmbeddedServerPropagationFIT.PROFILE)
class ProbeEndpoints(
    private val scopedProbe: EmbeddedServerScopedProbe,
) {

    @GetMapping("/fit4j/execution-id")
    fun executionId(): String {
        return Fit4jTestExecutionRegistry.currentExecutionId()
            ?: "missing"
    }

    @GetMapping("/fit4j/scoped-message")
    fun scopedMessage(): String = scopedProbe.message

    @GetMapping("/fit4j/async-execution-id")
    fun asyncExecutionId(): Callable<String> = Callable {
        Fit4jTestExecutionRegistry.currentExecutionId()
            ?: "missing"
    }

    @GetMapping("/fit4j/async-scoped-message")
    fun asyncScopedMessage(): Callable<String> = Callable {
        scopedProbe.message
    }
}
