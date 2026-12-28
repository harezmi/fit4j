package org.fit4j.async;

import org.fit4j.annotation.FIT;
import org.junit.jupiter.api.*;
import org.springframework.aop.framework.Advised;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.*;
import org.springframework.core.annotation.Order;
import org.springframework.core.Ordered;
import org.springframework.scheduling.SchedulingAwareRunnable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.scheduling.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.config.*;
import org.springframework.scheduling.support.*;

import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

@FIT
@EnableFit4jAsync
class SchedulingFeasibilityFIT {
    @TestConfiguration(proxyBeanMethods = false)
    @EnableScheduling
    @EnableAsync
    static class Config {
        @Bean ThreadPoolTaskScheduler sweepPool() { return new ThreadPoolTaskScheduler(); }
        @Bean ThreadPoolTaskScheduler controlled() { return new ThreadPoolTaskScheduler(); }
        @Bean Capture capture(@Qualifier("controlled") ThreadPoolTaskScheduler pool) {
            return new Capture(pool);
        }
        @Bean NoOpTaskScheduler calendar() { return new NoOpTaskScheduler(); }
        @Bean SimpleAsyncTaskExecutor dispatch() { return new SimpleAsyncTaskExecutor("dispatch-"); }
        @Bean Shell shell() { return new Shell(); }
        @Bean Pause pause(@Qualifier("sweepPool") ThreadPoolTaskScheduler sweepPool) { return new Pause(sweepPool); }
    }

    record Pause(ThreadPoolTaskScheduler pool) {
        @EventListener(ContextRefreshedEvent.class)
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public void pause() { pool.stop(); }
    }

    static class Capture {
        final java.util.List<Runnable> intercepted = new CopyOnWriteArrayList<>();

        Capture(ThreadPoolTaskScheduler pool) {
            ((Advised) pool).addAdvice((MethodInterceptor) invocation -> {
                if (invocation.getMethod().getName().equals("scheduleAtFixedRate")) {
                    var task = (Runnable) invocation.getArguments()[0];
                    intercepted.add(task);
                    return new NoOpTaskScheduler().scheduleAtFixedRate(task, Duration.ofMinutes(1));
                }
                return invocation.proceed();
            });
        }
    }

    @Autowired Capture capture;
    @Autowired @Qualifier("controlled") ThreadPoolTaskScheduler controlled;

    @Test
    void sameBeanSeparatesSchedulingAndAsyncSubmission() throws Exception {
        assertEquals(1, capture.intercepted.size());
        var registered = registry.getScheduledTasks().stream().map(ScheduledTask::getTask)
                .filter(FixedRateTask.class::isInstance).findFirst().orElseThrow();
        assertSame(registered.getRunnable(), capture.intercepted.get(0));
        assertTrue(controlled.getScheduledThreadPoolExecutor().getQueue().isEmpty());
        assertTrue(async.executionHistory().isEmpty());
        assertEquals(42, controlled.submit(() -> 42).get(5, TimeUnit.SECONDS));
        async.awaitCompletion(Duration.ofSeconds(5));
        assertEquals(1, async.executionHistory().filterByExecutor("controlled").size());
    }

    static class Shell {
        @Scheduled(fixedRate = 60000, scheduler = "controlled")
        public void other() { fail("unexpected automatic run"); }

        private final AtomicInteger calls = new AtomicInteger();
        public int count() { return calls.get(); }
        @Scheduled(fixedDelay = 60000, scheduler = "sweepPool")
        public void due() { calls.incrementAndGet(); }

        @Async("dispatch")
        @Scheduled(cron = "0 0 9 * * MON-FRI", zone = "Europe/Istanbul", scheduler = "calendar")
        public void send() { calls.incrementAndGet(); }

        @Scheduled(cron = "-", scheduler = "calendar")
        public void disabled() { fail(); }
    }

    @Autowired ScheduledAnnotationBeanPostProcessor registry;
    @Autowired @Qualifier("sweepPool") ThreadPoolTaskScheduler sweepPool;
    @Autowired NoOpTaskScheduler calendar;
    @Autowired AsyncTestSupport async;
    @Autowired Shell shell;

    @RepeatedTest(3)
    void registeredRunnableUsesCurrentFit() {
        assertFalse(sweepPool.isRunning());
        assertInstanceOf(Advised.class, sweepPool);
        assertEquals(3, registry.getScheduledTasks().size());
        assertTrue(async.executionHistory().isEmpty());
        int before = shell.count();
        for (var entry : registry.getScheduledTasks()) {
            var task = entry.getTask();
            if (task instanceof FixedRateTask) continue;
            var method = assertInstanceOf(SchedulingAwareRunnable.class, task.getRunnable());
            assertFalse(method instanceof ScheduledMethodRunnable);
            if (task instanceof CronTask cron) {
                assertEquals("calendar", method.getQualifier());
                var clock = Clock.fixed(Instant.parse("2026-12-18T06:01:00Z"), ZoneOffset.UTC);
                assertEquals(Instant.parse("2026-12-21T06:00:00Z"),
                        cron.getTrigger().nextExecution(new SimpleTriggerContext(clock)));
            } else {
                assertInstanceOf(FixedDelayTask.class, task);
                assertEquals("sweepPool", method.getQualifier());
            }
            method.run();
        }
        async.awaitCompletion();
        assertEquals(before + 2, shell.count());
        AsyncExecutionHistory history = async.executionHistory();
        assertEquals(1, history.size());
        assertEquals(1, history.filterByExecutor("dispatch").size());
        assertInstanceOf(IllegalArgumentException.class,
                assertThrows(AwaitCompletionFailedException.class, () -> async.awaitCompletion(Duration.ZERO)).getCause());
    }

    @Test
    void directRegistrationBypassesHolder() {
        var future = calendar.schedule(() -> fail(), Instant.EPOCH);
        assertEquals(3, registry.getScheduledTasks().size());
        assertTrue(future.isDone());
        assertTrue(future.isCancelled());
        assertTrue(future.cancel(false));
        assertTrue(async.executionHistory().isEmpty());
    }
}
