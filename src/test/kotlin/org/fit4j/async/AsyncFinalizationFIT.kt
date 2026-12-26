package org.fit4j.async

import org.fit4j.annotation.FIT
import org.fit4j.context.Fit4jTestExecutionRegistry
import org.fit4j.scope.TestScope
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.extension.AfterTestExecutionCallback
import org.junit.jupiter.api.extension.RegisterExtension
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS

@FIT
@EnableFit4jAsync
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class AsyncFinalizationFIT @Autowired constructor(
    @param:Qualifier("paymentWorker") private val worker: ThreadPoolTaskExecutor,
    private val jdbc: JdbcTemplate,
    private val scope: TestScope,
) {
    private val testReturned = CountDownLatch(1)
    private var workerScope: String? = null
    private var disposedAfterCompletion = false
    private var rowsAtDisposal: Int? = null

    // JUnit runs this instance callback before the class-level fit4j callback.
    @JvmField
    @RegisterExtension
    final val releaseWorker = AfterTestExecutionCallback { testReturned.countDown() }

    @Test
    fun `nested work submitted after test return should finish before scope and database cleanup`() {
        jdbc.execute("CREATE TABLE async_finalization (id BIGINT PRIMARY KEY)")
        val state = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        scope.registerDestructionCallback("payment") {
            rowsAtDisposal = countPayments()
            disposedAfterCompletion = state.asyncTasks.none { it.isPending } && workerScope == state.id
        }

        worker.execute {
            check(testReturned.await(5, SECONDS))
            // This single worker can start the child only after the parent exits.
            worker.execute {
                workerScope = Fit4jTestExecutionRegistry.currentState()?.id
                jdbc.update("INSERT INTO async_finalization VALUES (42)")
            }
        }
        assertTrue(state.asyncTasks.single().isPending)
    }

    @AfterEach
    fun verifyBeforeCleanup() {
        val state = checkNotNull(Fit4jTestExecutionRegistry.currentState())
        assertEquals(2, state.asyncTasks.size)
        assertTrue(state.asyncTasks.none { it.isPending })
        assertEquals(state.id, workerScope)
        assertEquals(1, countPayments())
    }

    @AfterAll
    fun verifyAfterCleanup() {
        try {
            assertNull(Fit4jTestExecutionRegistry.currentState())
            assertTrue(disposedAfterCompletion)
            assertEquals(1, rowsAtDisposal)
            assertEquals(0, countPayments())
        } finally {
            jdbc.execute("DROP TABLE IF EXISTS async_finalization")
        }
    }

    private fun countPayments() = jdbc.queryForObject("SELECT COUNT(*) FROM async_finalization", Int::class.java)

    @TestConfiguration(proxyBeanMethods = false)
    class Config {
        @Bean
        fun paymentWorker() = ThreadPoolTaskExecutor()
    }
}
