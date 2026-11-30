package org.fit4j.autoconfigure

import feign.RequestInterceptor
import org.fit4j.context.Fit4jTestExecutionConstants.EXECUTION_ID_HTTP_HEADER
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.context.annotation.Bean

@AutoConfiguration
@EnableOnFIT
@ConditionalOnClass(name = ["feign.RequestInterceptor"])
class TestFeignAutoConfiguration {

    @Bean
    fun fit4jExecutionIdFeignInterceptor(): RequestInterceptor = RequestInterceptor { request ->
        val executionId = Fit4jTestExecutionRegistry.currentExecutionId()
        if (executionId != null && request.headers().keys.none { it.equals(EXECUTION_ID_HTTP_HEADER, ignoreCase = true) }) {
            request.header(EXECUTION_ID_HTTP_HEADER, executionId)
        }
    }
}
