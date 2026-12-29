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
a disabled cron or the wrong scheduler. The proposed test starts from the scheduling call received by the selected Spring bean.

| Question | Evidence | Scope |
|---|---|---|
| Did the shell schedule work on the expected scheduler? | Inspect the receiving scheduler and resolved timing arguments | First release |
| Which calendar slot follows a given instant? | Evaluate the registered cron trigger with a fixed trigger context | First release |
| Does one invocation reach the processor and commit the expected change? | Invoke the registered runnable once and assert the observable outcome | First release |
| Does a scheduled method dispatch an asynchronous child? | Invoke once, then use existing async FIT support for the child | First release |
| Does a real pool catch up, overlap tasks or recover from an exception? | Run a dedicated scheduler with controlled workers | Separate real-scheduler tests |
| Can a scheduled job survive scheduler replacement? | Restart Quartz against the same database and scheduler name | Separate Quartz work |

## Decision — one API for both registration paths

Control scheduling at the Spring `TaskScheduler` boundary. A selected bean receives calls
from Spring's `@Scheduled` infrastructure and directly from application code. Suppress automatic
dispatch for both. Expose both through `SchedulingTestSupport.tasks()` and the same handle
type. Neither discovery nor invocation requires a method name or an annotation.
Calls that bypass the selected bean, such as submissions to a raw `ScheduledExecutorService`,
are outside this boundary.

## First consumer test

Start with an ordinary IT. The application enables scheduling and supplies a dedicated
`ThreadPoolTaskScheduler` named `paymentExpirationScheduler`. Its only shell method uses
`@Scheduled(fixedDelayString = "PT5M", scheduler = "paymentExpirationScheduler")`.
The fixture injects a fresh recording processor into that shell. The first test should pass
without a sleep, a mocking library or knowledge of Spring's scheduler internals.

```kotlin
@IT
@EnableFit4jScheduling
class ExpirationScheduleIT @Autowired constructor(
    private val scheduling: SchedulingTestSupport,
    private val processor: RecordingPaymentExpirationProcessor,
) {
    @Test
    fun invokesOneRegisteredSweep() {
        val task = scheduling.tasks().single()
        assertEquals("paymentExpirationScheduler", task.schedulerName)
        assertEquals(Duration.ofMinutes(5), task.fixedDelay)
        assertEquals(0, processor.calls())

        task.runOnce()

        assertEquals(1, processor.calls())
    }
}
```

Run this same test in a second context where the shell registers programmatically at startup
on the same named scheduler. Enable only one shell per fixture.

```kotlin
@PostConstruct
fun registerSweep() {
    scheduler.scheduleWithFixedDelay(Runnable { processor.process() }, Duration.ofMinutes(5))
}
```

The test chooses `single()` because this fixture expects one registration. An empty snapshot
is valid for a dedicated scheduler with disabled cron. Multiple registrations are valid too.
An explicitly named scheduler must exist. No lookup should guess which task to execute.

### A registration created during a test

The reference service returns Spring's `ScheduledFuture` to its caller. The following example
proposes that `tasks()` lists active registrations. It uses the application future for cancellation
and the same FIT4J API for inspection as the declarative example. This fixture starts empty.

```kotlin
val start = Instant.parse("2026-12-21T06:00:00Z")
val future = service.schedule(start)
val original = scheduling.tasks().single()
assertEquals(start, original.startTime)
assertFalse(future.isDone)

assertTrue(future.cancel(false))
assertTrue(scheduling.tasks().isEmpty())

service.schedule(start.plusSeconds(60))
val replacement = scheduling.tasks().single()
assertEquals(start.plusSeconds(60), replacement.startTime)
replacement.runOnce()
assertEquals(1, processor.calls())
```

The active-list rule, `startTime` and the following lifecycle semantics are proposals for S1 review.
A replacement is a new registration even when the service reuses the same runnable.
A previously obtained handle must never invoke a cancelled task or its replacement.

## Proposed public surface

Review these signatures in S1. Introduce each member only with its first consumer test.
The name `ScheduledTaskHandle` distinguishes a controlled registration from Spring's own task.

```kotlin
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class EnableFit4jScheduling(val schedulers: Array<String> = [])

interface SchedulingTestSupport {
    fun tasks(): List<ScheduledTaskHandle>
}

interface ScheduledTaskHandle {
    val schedulerName: String
    fun runOnce()

    val startTime: Instant?
    val initialDelay: Duration?
    val fixedDelay: Duration?
    val fixedRate: Duration?
    val cron: String?
    fun nextExecutionAfter(instant: Instant): Instant?
}
```

Java callers use getters and ordinary list operations. This example also checks that a change
from fixed delay to fixed rate would fail the test.

```java
var tasks = scheduling.tasks();
assertEquals(1, tasks.size());
var task = tasks.get(0);
assertEquals(Duration.ofMinutes(5), task.getFixedDelay());
assertNull(task.getFixedRate());
task.runOnce();
assertEquals(1, processor.calls());
```

### Calendar and execution are independent

With a weekday cron at 09:00 in Europe/Istanbul, the next slot after Friday's sweep is Monday.
Evaluating it should leave the processor untouched.

```kotlin
val task = scheduling.tasks().single()
assertEquals("0 0 9 * * MON-FRI", task.cron)
assertEquals(
    Instant.parse("2026-12-21T06:00:00Z"),
    task.nextExecutionAfter(Instant.parse("2026-12-18T06:01:00Z"))
)
assertEquals(0, processor.calls())
```

### Compose with existing FIT support

For a synchronous FIT, seed committed overdue and recent payments and fix the business clock.
After `scheduling.tasks().single().runOnce()`, read both rows independently and assert that
only the overdue payment expired. No async feature is required.

For a shell that delegates to a tracked executor, add `@EnableFit4jAsync` to the FIT.
Wait for the child before checking its business effect.

```kotlin
scheduling.tasks().single().runOnce()
async.awaitCompletion()
assertEquals(1, async.executionHistory().filterByExecutor("applicationTaskExecutor").size)
assertEquals(EXPIRED, payments.status(overdueId))
```

### Optional method selection

When several tasks share a scheduler, a consumer may want
`scheduling.task(ScheduledPaymentExpirationService::expirePayments)` or
`scheduling.task("scheduledPaymentExpirationService", "expirePayments")` in Java.
S7 evaluates these separately. Keep the first test independent of method identity.

### S1.1 decision — default selection

`@EnableFit4jScheduling` controls all eligible application schedulers by default.
Adding a second eligible scheduler must not let its declarative or programmatic tasks run automatically.
The proposed `@EnableFit4jScheduling(schedulers = ["paymentExpirationScheduler"])`
restricts control to named beans. Leave unselected schedulers running normally.

Review eligibility (local application-role singletons, supported types and proxies), empty
discovery and shared infrastructure beans separately. A selected bean may also receive
programmatic work from framework components. Explicit selection can exclude a separate bean.

### Candidate contract

- `SchedulingTestSupport.tasks()` returns an snapshot with immutable membership of active registrations
  across selected schedulers. Each handle identifies the scheduler that received the task.
  A fresh read reflects new registrations, cancellations and completion. Old snapshots retain
  their membership. Method selectors, if offered, apply only to proven method mappings.
- If S7 succeeds, `SchedulingTestSupport.tasks(beanName, methodName)` returns an immutable list of matching
  registrations across selected schedulers. Ordering is unspecified. An existing bean and method
  with no registration return an empty list. Unknown beans or methods fail with an actionable
  lookup error. For a conditional bean that is absent, assert absence through Spring instead.
- `task(beanName, methodName)` requires exactly one match. Report the selection and available
  registrations on zero or multiple matches. Never silently choose the first repeatable annotation.
- Each proposed `ScheduledTaskHandle` exposes `startTime` for explicit instants and resolved `initialDelay`, `fixedDelay`, `fixedRate`
  and `cron` where applicable. Use nullable `Duration` or `String` getters for absent values.
  Preserve explicit zero when available. Never reconstruct an initial delay from elapsed wall time. Avoid exposing Spring internals, mutable futures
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

## Implementation options and constraints

The [experiments](FEASIBILITY.md) inform the choices below. Acceptance tests should observe
registration, dispatch and processor calls through the proposed API. Keep proxy inspection in
focused infrastructure tests.

Follow the [context customizer factory](../../../src/main/kotlin/org/fit4j/context/AsyncContextCustomizerFactory.kt)
and [auto-configuration](../../../src/main/kotlin/org/fit4j/autoconfigure/TestAsyncAutoConfiguration.kt)
patterns. Register the factory under the existing context infrastructure and the auto-configuration
through Boot imports. Include scheduler selection in context cache equality. Keep all scheduling
services opt-in and separate from async activation. No new runtime dependency is expected.

Evaluate interception on each selected local Spring `TaskScheduler`. Start with
`ThreadPoolTaskScheduler` as the verified fixture. Check capabilities and proxyability before
claiming wider support. Scheduling control suppresses background work, so automatic selection
has a different cost from async observation. Leave unrelated schedulers alone.

Capture each accepted scheduling call before enqueue, including calls during bean initialization.
Record a distinct registration with the receiving scheduler, original runnable and arguments.
Cover trigger and one-shot scheduling plus fixed rate and fixed delay with and without a start
instant. Preserve the actual wrapper for invocation. Do not deduplicate by runnable identity.
Spring's holder can enrich annotated metadata when a match is unambiguous. Direct submissions
need no holder entry. Decide how to handle a trigger that never fires and stateful custom
triggers without consuming their state during inspection.

### Proposed lifecycle for review

| Event | Observable behavior to test |
|---|---|
| Registration | The application gets a pending future for accepted work. No background dispatch occurs. |
| One-shot invocation | Run at most once. Complete the future with success or failure and remove the task from subsequent active snapshots. |
| Recurring invocation | A successful invocation leaves the registration active and its future pending. |
| Cancellation before invocation | Honour the application's future, remove the registration from fresh snapshots and reject stale invocation. |
| Rescheduling | Cancelling and scheduling again creates an independent handle and future. |
| Context close | Invalidate handles and release outstanding registrations without running them. |

Review failure of recurring work, cancellation during execution, repeated cancellation,
`get()`, timed waits and delay reporting before promising future behavior. A no-op future
cannot model these outcomes. Keep the application's future separate from the test handle.

Distinguish lifetimes by when work is registered. Startup registrations from either path
belong to the context. Registrations created during an IT or FIT must not leak into another
test using the same context. Define how to handle changes to startup registrations, late
worker submissions and calls outside a test before relying on context reuse. Do not revive
a cancelled application future. Registration must never capture the first FIT's execution ID.

## FIT and async interaction

A startup registration can precede every FIT method. Treating that registration as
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

## Reference scenarios and release boundaries

| Reference tests | Recommended treatment |
|---|---|
| `DefaultPaymentExpirationProcessorIT`, `SchedulingIsolationIT` | Keep application flags, clock and business assertions in the sample. |
| `ScheduledPaymentExpirationServiceIT`, `FixedRatePaymentExpirationServiceIT`, `CronPaymentExpirationServiceIT` | Inspect resolved registration and calendar slots. Keep actual elapsed-time tests separate. |
| `ProgrammaticPaymentExpirationServiceIT`, `PaymentExpirationTaskLifecycleIT` | Verify dynamic registration, cancellation, replacement and completion through the shared API and the application future. Keep real-worker races separate. |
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
