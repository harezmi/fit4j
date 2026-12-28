# Scheduling shell testing design

**Status** — Proposed for review. All names and snippets below are design candidates.
See the [reference project](README.md) and [implementation plan](SCHEDULING_TESTING_PLAN.md).

## What should a test prove?

The Business Core decides which payments expire. A payment created at 09:00 with a 30-minute
timeout qualifies at 09:30. A sweep at 09:32 discovers that fact. Moving the sweep to 09:35
must leave the business deadline unchanged. Test the cutoff, idempotence and rollback directly
against the processor with an application-owned fixed `Clock`. Disable scheduling through the
application's configuration for those tests. FIT4J must never replace the business clock.

The Execution Shell selects a scheduler, defines when the processor is invoked and may hand work
to another executor. A direct call to `service.expirePayments()` can pass with a missing annotation,
a disabled cron or the wrong scheduler. The proposed test starts from what Spring registered.

| Question | Evidence | Scope |
|---|---|---|
| Did Spring register the expected method and resolve its configuration? | Inspect the actual registration, including the scheduler qualifier and resolved interval or cron | First release |
| Which calendar slot follows a given instant? | Evaluate the registered cron trigger with a fixed trigger context | First release |
| Does one invocation reach the processor and commit the expected change? | Invoke the registered runnable once and assert the observable outcome | First release |
| Does a scheduled method dispatch an asynchronous child? | Invoke once, then use existing async FIT support for the child | First release |
| Does a real pool catch up, overlap tasks or recover from an exception? | Run a dedicated scheduler with controlled workers | Separate real-scheduler tests |
| Can a scheduled job survive scheduler replacement? | Restart Quartz against the same database and scheduler name | Separate Quartz work |

## Proposed developer experience

The [experiments](FEASIBILITY.md) support scheduler-level selection. Start with a dedicated
scheduler and a single recurring registration. Require exactly one match before execution.

```kotlin
val task = scheduling.tasks().single()
assertEquals("paymentExpirationScheduler", task.schedulerName)
task.runOnce()
async.awaitCompletion()
val history: AsyncExecutionHistory = async.executionHistory()
assertEquals(1, history.filterByExecutor("applicationTaskExecutor").size)
```

This example assumes a tracked FIT and a shell that delegates to that executor. A synchronous
shell requires no async API. Verify the actual payment outcome independently.

### Conditional method selection

The following method-specific examples depend on S1.3. Prefer a Kotlin method reference such as
`scheduling.task(ScheduledPaymentExpirationService::expirePayments)` when a unique bean can be
identified. Retain explicit bean selection for Java and duplicate bean types. Do not expose
these overloads unless the implementation can prove the actual registered target.

Use a dedicated, explicitly named Spring `ThreadPoolTaskScheduler` and an explicitly qualified
`@Scheduled` method for the initial slice. Keep application scheduling enabled in the shell test.
FIT4J does not add `@EnableScheduling`, create a scheduler or enable application feature flags.
The example assumes a bean named `scheduledPaymentExpirationService` and a test fixture that
selects the weekday cron and Istanbul zone in place of fixed delay or fixed rate.

```kotlin
@IT
@EnableFit4jScheduling(scheduler = "paymentExpirationScheduler")
class ExpirationScheduleIT @Autowired constructor(
    private val scheduling: SchedulingTestSupport,
) {
    @Test
    fun weekdaySweepSkipsTheWeekend() {
        val task = scheduling.task("scheduledPaymentExpirationService", "expirePayments")
        assertEquals("0 0 9 * * MON-FRI", task.cron)
        assertEquals(
            Instant.parse("2026-12-21T06:00:00Z"),
            task.nextExecutionAfter(Instant.parse("2026-12-18T06:01:00Z"))
        )
    }
}
```

A FIT can use the real processor. Seed committed overdue and recent payments, fix the business
clock and observe both rows after the invocation. The repository calls below belong to the example.

```kotlin
val task = scheduling.task("scheduledPaymentExpirationService", "expirePayments")
task.runOnce()
assertEquals(EXPIRED, payments.status(overdueId))
assertEquals(PENDING, payments.status(recentId))
```

The same lookup in Java uses ordinary getters. A test with a fake processor can check the call
count and arguments without depending on a mocking library.

```java
var task = scheduling.task("scheduledPaymentExpirationService", "expirePayments");
assertEquals(Duration.ofMinutes(5), task.getFixedDelay());
task.runOnce();
assertEquals(1, processor.calls());
```

For a disabled schedule, use a collection lookup rather than catching a lookup exception.

```kotlin
assertTrue(scheduling.tasks("scheduledPaymentExpirationService", "expirePayments").isEmpty())
```

### Candidate contract

- `@EnableFit4jScheduling(scheduler = "...")` opts one context into control of one local singleton.
  Keep the scheduler selection mandatory until routing can be proven without guessing. Do not
  automatically pause application or framework pools. No global property switch in the first slice.
- `SchedulingTestSupport.tasks()` returns an immutable snapshot of the selected scheduler’s captured annotated registrations.
- If S1.3 succeeds, `SchedulingTestSupport.tasks(beanName, methodName)` returns an immutable list of matching
  registrations on the selected scheduler. Ordering is unspecified. An existing bean and method
  with no registration return an empty list. Unknown beans or methods fail with an actionable
  lookup error. For a conditional bean that is absent, assert absence through Spring instead.
- `task(beanName, methodName)` requires exactly one match. Report the selection and available
  registrations on zero or multiple matches. Never silently choose the first repeatable annotation.
- Each proposed `ScheduledTaskHandle` exposes resolved `initialDelay`, `fixedDelay`, `fixedRate`
  and `cron` where applicable. Use nullable `Duration` or `String` getters for absent values.
  Preserve explicit zero when Spring exposes it. Avoid exposing Spring internals, mutable futures
  or a second hierarchy of schedule types.
- `nextExecutionAfter(Instant)` returns the next cron instant strictly after the argument, or
  null when exhausted. Use the registered trigger with a fresh `SimpleTriggerContext` and fixed
  clock in the selected scheduler’s zone. An explicit trigger zone takes precedence. Reject non-cron tasks. This calculation has
  no execution history and cannot predict misfires or the end of a running task.
- `runOnce()` calls the registered runnable synchronously on the test thread, regardless of due
  time. It neither advances time nor consumes a recurrence. It preserves Spring's proxy path
  and exposes the runnable's failure without invoking the pool's error handler. No worker-thread,
  scheduling latency, recurring error policy or production transaction-boundary claim follows.
  Use a non-transactional test and independent committed reads for a persistence assertion.
  Reject use after context close. Do not promise a timeout for arbitrary synchronous code.

## Spring integration and isolation

Follow the [context customizer factory](../../../src/main/kotlin/org/fit4j/context/AsyncContextCustomizerFactory.kt)
and [auto-configuration](../../../src/main/kotlin/org/fit4j/autoconfigure/TestAsyncAutoConfiguration.kt)
patterns. Register the factory under the existing context infrastructure and the auto-configuration
through Boot imports. Include scheduler selection in context cache equality. Keep all scheduling
services opt-in and separate from async activation. No new runtime dependency is expected.

Prefer interception on an explicitly selected local Spring `TaskScheduler`. Start with
`ThreadPoolTaskScheduler` as the verified fixture. Check capabilities and proxyability before
claiming wider support. Scheduling control suppresses background work, so automatic selection
has a different cost from async observation. Leave unrelated schedulers alone.

Install advice before annotated registration. Match the six Spring scheduling signatures
(trigger, one-shot instant, fixed rate and fixed delay with and without start time). Capture
the scheduler name and original runnable, then correlate by identity with the public holder.
Use resolved holder metadata for intervals and initial delays. A qualifier alone does not prove
routing. Reject unsupported direct submissions on the dedicated scheduler with a clear diagnostic
instead of silently discarding them. Verify the rejection path can distinguish registration
from direct calls. If it cannot, narrow the supported fixture before shipping.

Keep static registrations with their application context. Never reset the holder per test.
Keep invocation evidence with the test and read the current scope only at invocation. Preserve
sequential test execution per JVM. Validate duplicate registrations, context close, unsupported
custom wrappers and isolation before introducing any dynamic registry. No production MANUAL mode.

## FIT and async interaction

Spring registers a repeating task before any FIT method exists. Treating that registration as
an async submission would attach the wrong scope and could keep finalization waiting forever.
A controlled invocation runs in the current test scope. An ordinary IT needs no FIT registry.
A synchronous FIT can use trained HTTP responses and failed-call verification without async support.

For an `@Async` handoff, enable `@EnableFit4jAsync` separately and select its application executor.
Call `task.runOnce()`, then `async.awaitCompletion()` before reading the result. Inspect
`async.executionHistory()` only for executor submissions. The schedule itself adds no entry.
The [FIT extension](../../../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) continues to
wait before verification and cleanup. Do not create another tracker or change `AsyncCallerExecutor`.
Untracked work requires an application completion signal. An application future or error handler
remains responsible for failure delivery.

## What stays outside the first release?

| Reference tests | Recommended treatment |
|---|---|
| `DefaultPaymentExpirationProcessorIT`, `SchedulingIsolationIT` | Keep application flags, clock and business assertions in the sample. |
| `ScheduledPaymentExpirationServiceIT`, `FixedRatePaymentExpirationServiceIT`, `CronPaymentExpirationServiceIT` | Inspect resolved registration and calendar slots. Keep actual elapsed-time tests separate. |
| `ProgrammaticPaymentExpirationServiceIT`, `PaymentExpirationTaskLifecycleIT` | Retain application-owned `ScheduledFuture` handles. Investigate capture only if it preserves cancellation, replacement and completion semantics. |
| `SchedulerConcurrencyIT`, `PaymentExpirationErrorHandlingIT`, `AsyncScheduledPaymentExpirationIT` | Use bounded latches and real pools for starvation, overlap, suppression and propagation. A manual invocation cannot prove these behaviors. |
| `ScheduledPaymentExpirationE2EIT` | Demonstrate committed effects with controlled invocation. Keep one real-trigger smoke test to prove production wiring. |
| `QuartzPaymentExpirationIT`, `QuartzJdbcJobStoreIT`, `QuartzPaymentExpirationE2EIT` | Use native Quartz job keys, listeners, misfire policies and persistence tests. Evaluate optional integration separately. |

Do not build a virtual scheduler, cron parser, scheduler-wide execution history, generic Quartz
adapter or timing assertion DSL. Revisit each only after a concrete consumer demonstrates a gap.


## Current async contract

The [async post-processor](../../../src/main/kotlin/org/fit4j/async/internal/AsyncExecutorPostProcessor.kt)
selects local application-role singleton `AsyncTaskExecutor` beans by default. Explicit names
override discovery. The pool rejection adapter remains specific to `ThreadPoolTaskExecutor`.
A scheduler can also be an executor. Keep `execute`, `submit` and `submitCompletable` under async
advice and scheduling methods under scheduling advice. Neither feature requires the other.

Both public waits throw [AwaitCompletionFailedException](../../../src/main/kotlin/org/fit4j/async/AwaitCompletionFailedException.kt)
with the original cause for timeout, interruption, invalid budget or unavailable scope. Preserve
the interrupt flag. Java needs no checked throws clause. Do not rewrap wait failures or apply
that contract to manual invocation, history lookup or automatic finalization.
[AsyncExecutionHistory](../../../src/main/kotlin/org/fit4j/async/AsyncExecutionHistory.kt)
is an immutable, ordered list snapshot. Filtering by executor cannot attribute work to a job
when several jobs share that executor. Isolate the fixture or assert an application correlation
key. A fresh read is required after later submissions. History outside a tracked FIT still throws
`IllegalStateException`. No scheduling history type is justified by registration lookup alone.
