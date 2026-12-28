package org.fit4j.async;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.annotation.*;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.support.NoOpTaskScheduler;
import java.lang.reflect.Method;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class SchedulingIdentityTest {
    static class Index extends ScheduledAnnotationBeanPostProcessor {
        final Map<ScheduledTask, Object> owners = new IdentityHashMap<>();
        final Map<ScheduledTask, Method> methods = new IdentityHashMap<>();

        @Override
        protected void processScheduled(Scheduled scheduled, Method method, Object bean) {
            var before = getScheduledTasks();
            super.processScheduled(scheduled, method, bean);
            for (var entry : getScheduledTasks()) {
                if (!before.contains(entry)) {
                    owners.put(entry, bean);
                    methods.put(entry, method);
                }
            }
        }
    }

    static class Sweep {
        int calls;
        @Scheduled(fixedRate = 60000)
        @Scheduled(fixedDelay = 60000)
        public void sweep() { calls++; }
        @Scheduled(cron = "-")
        public void disabled() { fail(); }
    }

    @Test
    void distinguishRepeatedSchedulesOnTwoBeans() {
        try (var context = new AnnotationConfigApplicationContext()) {
            context.registerBean(Index.class);
            context.registerBean("taskScheduler", NoOpTaskScheduler.class);
            context.registerBean("first", Sweep.class);
            context.registerBean("second", Sweep.class);
            context.refresh();
            var index = context.getBean(Index.class);
            var first = context.getBean("first", Sweep.class);
            var second = context.getBean("second", Sweep.class);
            assertEquals(4, index.getScheduledTasks().size());
            assertEquals(4, index.owners.size());
            for (var entry : index.getScheduledTasks()) {
                assertEquals("sweep", index.methods.get(entry).getName());
                if (index.owners.get(entry) == first) entry.getTask().getRunnable().run();
            }
            assertEquals(2, first.calls);
            assertEquals(0, second.calls);
        }
    }
}
