# Scheduling shell testing design

**Status** — S1 review in progress. Decisions below describe the intended API. No scheduling API ships yet.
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
        val schedule = assertIs<Schedule.FixedDelay>(task.schedule)
        assertEquals(Duration.ofMinutes(5), schedule.delay)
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
assertEquals(start, assertIs<Schedule.OneShot>(original.schedule).startTime)
assertFalse(future.isDone)

assertTrue(future.cancel(false))
assertTrue(scheduling.tasks().isEmpty())

service.schedule(start.plusSeconds(60))
val replacement = scheduling.tasks().single()
assertEquals(start.plusSeconds(60), assertIs<Schedule.OneShot>(replacement.schedule).startTime)
replacement.runOnce()
assertEquals(1, processor.calls())
```

The active-list rule and the following lifecycle semantics are proposals for S1 review.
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
    fun tasks(): ScheduledTasks
}

class ScheduledTasks internal constructor(
    tasks: List<ScheduledTaskHandle>,
) : List<ScheduledTaskHandle> by java.util.Collections.unmodifiableList(tasks.toList()) {
    fun filterByScheduler(schedulerName: String): ScheduledTasks =
        ScheduledTasks(filter { it.schedulerName == schedulerName })
}

interface ScheduledTaskHandle {
    val schedulerName: String
    val schedule: Schedule
    fun runOnce()
}

sealed interface Schedule {
    data class OneShot(val startTime: Instant) : Schedule

    data class FixedDelay(
        val delay: Duration,
        val initialDelay: Duration?,
        val startTime: Instant?
    ) : Schedule

    data class FixedRate(
        val period: Duration,
        val initialDelay: Duration?,
        val startTime: Instant?
    ) : Schedule

    interface Cron : Schedule {
        val expression: String
        fun nextExecutionAfter(instant: Instant): Instant?
    }

    interface Trigger : Schedule
}
```

### S1.3 decision — separate registration and schedule

`ScheduledTaskHandle` identifies a registration, exposes its receiving scheduler and owns
controlled invocation. Its `schedule` describes timing. Two handles can have identical
schedule values and independent lifecycles. Calling `task.runOnce()` needs no type check.

A flat handle would expose unrelated nullable fields and allow calendar queries on fixed
schedules. Separate handle subtypes would tie execution to timing and duplicate Spring task
names. Nested schedule types let a single assertion verify the scheduling mode and narrow
the available properties. No separate `ScheduleType` enum is needed. The sealed hierarchy
and data classes above are candidate Kotlin representations. Review exhaustive consumer
`when` expressions and generated constructors and `copy` methods before publishing them.

| Call received by the scheduler | Schedule | Timing evidence |
|---|---|---|
| `schedule(runnable, instant)` | `OneShot` | Exact requested instant |
| `scheduleWithFixedDelay` with or without a start instant | `FixedDelay` | Delay between completion and the next start, plus any supplied instant |
| `scheduleAtFixedRate` with or without a start instant | `FixedRate` | Period between planned starts, plus any supplied instant |
| `schedule(runnable, trigger)` with a recognized cron trigger | `Cron` | Resolved expression and calendar behavior |
| Same call with another trigger | `Trigger` | Trigger-based scheduling only. Do not infer a cron expression or invoke a stateful trigger to inspect it. |

Kotlin examples use `kotlin.test.assertIs`. In the first consumer test,
`@Scheduled(fixedDelay = 5, timeUnit = TimeUnit.MINUTES)` and the ISO duration string
produce the same delay. Changing to fixed rate with the same duration fails the type assertion.

Java callers use getters and ordinary list operations. This example also checks that a change
from fixed delay to fixed rate would fail the test.

```java
ScheduledTasks tasks = scheduling.tasks().filterByScheduler("paymentExpirationScheduler");
assertEquals(1, tasks.size());
var task = tasks.get(0);
var schedule = assertInstanceOf(Schedule.FixedDelay.class, task.getSchedule());
assertEquals(Duration.ofMinutes(5), schedule.getDelay());
task.runOnce();
assertEquals(1, processor.calls());
```

### Relative delay and absolute start time

For `@Scheduled(fixedRate = 60, initialDelay = 10, timeUnit = TimeUnit.SECONDS)`,
the target assertion depends on reliable access to the original relative delay.

```kotlin
val rate = assertIs<Schedule.FixedRate>(scheduling.tasks().single().schedule)
assertEquals(Duration.ofMinutes(1), rate.period)
assertEquals(Duration.ofSeconds(10), rate.initialDelay)
```

A direct registration can supply an absolute start without specifying any relative delay.
In a separate, initially empty fixture the application calls
`scheduler.scheduleAtFixedRate(runnable, start, Duration.ofMinutes(5))`.

```kotlin
val rate = assertIs<Schedule.FixedRate>(scheduling.tasks().single().schedule)
assertEquals(start, rate.startTime)
assertEquals(Duration.ofMinutes(5), rate.period)
assertNull(rate.initialDelay)
```

Both paths can reach the same overload. Record the instant received by the scheduler, or
`null` when absent. For both recurring types, expose a relative delay only when registration
metadata preserves it unambiguously. Preserve an observable explicit zero as `Duration.ZERO`.
Return `null` for unavailable values. Subtracting the current time from a start instant would
make the assertion depend on when the test reads it.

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

### S1.2 decision — discovery and lookup

`SchedulingTestSupport.tasks()` returns a `ScheduledTasks` snapshot across all selected
schedulers. Like [AsyncExecutionHistory](../../../src/main/kotlin/org/fit4j/async/AsyncExecutionHistory.kt),
it implements Kotlin `List` so callers can count, iterate, index and use Java streams.
`filterByScheduler(name)` matches the receiving bean name and returns another `ScheduledTasks`
snapshot. It filters the existing snapshot without reading the registry again. Selection
at activation controls dispatch. Filtering only changes what the caller sees.

Consider two payment tasks (expiration and reconciliation) and one notification task.
Their registration order is unspecified. Assert cardinality before invoking a particular task.

```kotlin
val tasks = scheduling.tasks()
assertEquals(3, tasks.size)
val payments = tasks.filterByScheduler("paymentScheduler")
assertEquals(2, payments.size)
assertTrue(tasks.filterByScheduler("unusedScheduler").isEmpty())

val notification = tasks.filterByScheduler("notificationScheduler").single()
notification.runOnce()
assertEquals(1, notificationProcessor.calls())
```

An empty filter result means no matching registration in this snapshot. It cannot diagnose
a missing bean or disabled cron. Kotlin `single()` fails on zero or multiple matches.
Java callers can check `size()` before `get(0)`. Never use the first entry to resolve ambiguity.

**Snapshot lifetime.** Membership is immutable for both the original collection and filtered
results. A registration created later appears on a fresh read, even when the same scheduler
was already represented in the earlier snapshot.

```kotlin
val before = scheduling.tasks()
val payments = before.filterByScheduler("paymentScheduler")
service.scheduleReminder(42L, reminderTime)

assertEquals(3, before.size)
assertEquals(2, payments.size)
assertEquals(2, before.filterByScheduler("paymentScheduler").size)
assertEquals(3, scheduling.tasks().filterByScheduler("paymentScheduler").size)
```

A snapshot does not freeze the state of its handles. The proposed active-only policy would
exclude cancelled and completed registrations from fresh snapshots while retaining the old
membership. Whether an old handle can run depends on the [lifecycle contract](#proposed-lifecycle-for-review).
The active-only policy remains open for review.

### Lookup options still under review

Two reminders for different payments can share a scheduler and start instant. Neither timing
nor scheduler name uniquely identifies them. Review these options only where ordinary list
operations leave a real consumer need.

| Candidate | Useful when | Limitation to test |
|---|---|---|
| `tasks.filter { it.schedule is Schedule.FixedDelay }` | Inspecting a group of schedules | Selecting by the property under test can pick a different task after a cadence change. Review with metadata in S5. |
| `scheduling.task(future)` | The service returns the scheduler's future | The application may keep or wrap the future. Define foreign and stale future behavior. |
| `scheduling.capture { service.scheduleReminder(42L, time) }.single()` | The caller has no future | Define nested calls, unrelated concurrent registrations and worker submissions before adding a scope. |
| `scheduling.task(PaymentSchedulingService::expirePayments)` | A declarative target can be proven | Wrappers, repeated annotations and duplicate bean types may prevent a unique match. Lambdas may have no method mapping. See S7. |

### Candidate contract

- If S7 succeeds, `SchedulingTestSupport.tasks(beanName, methodName)` returns an immutable list of matching
  registrations across selected schedulers. Ordering is unspecified. An existing bean and method
  with no registration return an empty list. Unknown beans or methods fail with an actionable
  lookup error. For a conditional bean that is absent, assert absence through Spring instead.
- `task(beanName, methodName)` requires exactly one match. Report the selection and available
  registrations on zero or multiple matches. Never silently choose the first repeatable annotation.

## S1.4 decision — synchronous controlled execution

The first release offers `ScheduledTaskHandle.runOnce()` only. Each accepted call invokes
the runnable received by the selected scheduler exactly once on the calling thread.
The call returns `Unit` (Java `void`) when that runnable returns. A synchronous failure
ends the call exceptionally. There is no additional worker, execution result, scheduling
history or implicit timeout. A blocking runnable can block its caller.

Use a synchronous recording processor and a shell with a long initial delay. The fake
records the current thread and increments its count before returning.

```kotlin
val task = scheduling.tasks().single()
val caller = Thread.currentThread()
assertEquals(0, processor.calls())

task.runOnce()

assertSame(caller, processor.lastThread)
assertEquals(1, processor.calls())
```

A missing registration fails at `single()`. Calling the service method directly would
miss that wiring error. Invoke the captured wrapper intact so custom wrappers and Spring
proxy advice already on that path still run. Do not call a target method reflectively.

### Timing and execution boundaries

- Invoke immediately even for a future one-shot instant, initial delay, recurring interval
  or unmatched cron slot. Leave the business clock, system clock and calendar query unchanged.
  A manual call gives no evidence about real dispatch latency or missed triggers.
- The caller's thread-local state is visible. FIT4J neither opens nor suspends transactions.
  A proxied `@Transactional` method can join a test transaction. To prove a commit, invoke
  from a non-transactional test and read the rows in an independent transaction.
- A proxied `@Async` method can return after submission while the child is still running.
  Use the [existing async support](#compose-with-existing-fit-support) before asserting child effects.
- A worker-backed `submitOnce()` would need executor availability, context propagation,
  cancellation and timeout rules. Defer it. Use real schedulers to verify worker isolation,
  contention, enqueue-time decoration and scheduler error policies.

### Failure and repeat invocation scenarios for review

Propose propagating the exact throwable escaping the runnable. Preserve any translation or
suppression inside it. FIT4J should add no exception wrapper or scheduler-level error handler.
For a recurring shell whose fake throws once, the proposed retry behavior is:

```kotlin
val task = scheduling.tasks().single()
val failure = PaymentExpirationException("Expiration failed")
processor.failNextInvocationWith(failure)

val thrown = assertFailsWith<PaymentExpirationException> { task.runOnce() }
assertSame(failure, thrown)
task.runOnce()
assertEquals(2, processor.calls())
```

Java callers can use `assertThrows(PaymentExpirationException.class, task::runOnce)`.
A successful manual retry makes no prediction about a real scheduler's recovery policy.
For an idempotency test, run two successful sweeps and verify two processor entries but
only one expiration event for the payment.

For a one-shot reminder, the proposed behavior consumes the registration on its first
attempt even when the requested start is still in the future.

```kotlin
val future = service.schedule(futureStart)
val task = scheduling.tasks().single()
task.runOnce()
assertTrue(future.isDone)
assertFalse(future.isCancelled)
assertFailsWith<IllegalStateException> { task.runOnce() }
assertEquals(1, processor.calls())
```

Review terminal states and the application's future separately in the
[lifecycle proposal](#proposed-lifecycle-for-review).

## S1.5 decision — cron evaluation

The first release exposes two members on `Schedule.Cron`. `expression` is the resolved
Spring expression. `nextExecutionAfter(instant: Instant): Instant?` returns the first
matching calendar instant **strictly after** the input, or `null` if no match exists.
There is no zone getter, inclusive overload or bulk lookup. For successive slots, pass
each non-null result into the next query. Custom `Schedule.Trigger` handles offer no
calendar query.

### Weekday boundaries and zone precedence

Use a single registration from either `@Scheduled(cron = "0 0 9 * * MON-FRI",
zone = "Europe/Istanbul")` or an equivalent programmatic `CronTrigger`. Friday at 09:00
in Istanbul is 06:00 UTC. The expression alone cannot detect an accidental zone change.

```kotlin
val task = scheduling.tasks().single()
val cron = assertIs<Schedule.Cron>(task.schedule)
assertEquals("0 0 9 * * MON-FRI", cron.expression)

val friday = Instant.parse("2026-12-18T06:00:00Z")
val monday = Instant.parse("2026-12-21T06:00:00Z")
assertEquals(friday, cron.nextExecutionAfter(friday.minusNanos(1)))
assertEquals(monday, cron.nextExecutionAfter(friday))
assertEquals(monday, cron.nextExecutionAfter(friday.plusSeconds(60)))
assertEquals(0, processor.calls())

task.runOnce()
assertEquals(monday, cron.nextExecutionAfter(friday))
assertEquals(1, processor.calls())
```

An explicit trigger zone takes precedence. Without one, use the selected scheduler's
clock zone. With an Istanbul scheduler and an explicit UTC trigger, the same Friday
input yields `2026-12-18T09:00:00Z` that day. Verify this through the returned instant.
Spring 7.0.8 exposes the expression but has no public effective-zone getter on `CronTrigger`.

### Missing and repeated local times

For `0 30 2 * * *` in `Europe/Berlin`, March 29, 2026 has no 02:30. October 25 has
two occurrences with different offsets. Query both in sequence.

```kotlin
val cron = assertIs<Schedule.Cron>(scheduling.tasks().single().schedule)
assertEquals(
    Instant.parse("2026-03-30T00:30:00Z"),
    cron.nextExecutionAfter(Instant.parse("2026-03-28T01:30:00Z"))
)
val first = requireNotNull(cron.nextExecutionAfter(Instant.parse("2026-10-24T23:00:00Z")))
assertEquals(Instant.parse("2026-10-25T00:30:00Z"), first)
assertEquals(Instant.parse("2026-10-25T01:30:00Z"), cron.nextExecutionAfter(first))
```

These are calendar slots. Actual dispatch can depend on worker availability, completion
time and missed-trigger policy. Evaluation must leave the original trigger state, application
clock and execution history unchanged. Repeated queries must give the same result.

### Calendar limits and registration

| Case | Expected observation |
|---|---|
| Leap day, `0 0 0 29 2 *` in UTC | After `2026-12-30T00:00:00Z`, the next match is `2028-02-29T00:00:00Z`. |
| Impossible date, `0 0 0 31 2 *` | Spring parses the expression but finds no match. Evaluation returns `null`. |
| Disabled annotation, `cron = "-"` | Spring makes no registration. An otherwise empty fixture has no tasks. |
| Invalid expression | Preserve Spring's parsing or configuration failure. |

A nullable calendar result is separate from registration acceptance. If scheduling returns
a null future, decide snapshot membership during lifecycle review. Do not assume the test
can obtain a handle for an impossible date.

### Evaluation constraints

Use Spring's calendar semantics. For standard cron triggers, evaluate with a fresh
`SimpleTriggerContext` and `Clock.fixed(instant, scheduler.clock.zone)` on each call.
Keep the registered trigger's explicit zone. Never substitute the JVM default or change
the business clock. The [resume experiment](FEASIBILITY.md#cron-query-boundaries)
shows why a fresh context alone cannot guarantee strict progress for all variants.
Verify a safe evaluation path or narrow the supported trigger set before exposing
`Schedule.Cron`. Returning a previous or equal instant could make successive queries loop.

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

Propose `IllegalStateException` without another processor call for completed or failed
one-shots, cancelled tasks, cleaned-up test registrations and closed contexts. On one-shot
failure, the proposed future is done and not cancelled. Its `get()` throws `ExecutionException`
with the runnable failure as cause, while `runOnce()` exposes that failure directly.
Review the recurring future after a failed attempt, cancellation during execution,
repeated cancellation, timed waits and delay reporting before promising future behavior. A no-op future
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
