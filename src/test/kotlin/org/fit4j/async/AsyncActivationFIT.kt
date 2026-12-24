package org.fit4j.async

import org.fit4j.annotation.FIT
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource

@FIT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
internal class AsyncActivationFIT @Autowired constructor(private val async: AsyncTestSupport) {

    @Test
    fun `should provide independent probes in an enabled FIT context`() {
        assertNotSame(async.probe<String>(), async.probe<String>())
    }
}
