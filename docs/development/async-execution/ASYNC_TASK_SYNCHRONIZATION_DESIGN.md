# Async Task Synchronization & Execution History API

**Status** — Proposed. The signatures and examples below describe future behavior.
See the [implementation plan](ASYNC_TASK_SYNCHRONIZATION_PLAN.md) and the
[current API inventory](../../API_SURFACE.md#async-execution-testing).

## Developer problem

A fire-and-forget shell returns before its worker finishes. FIT4J already waits during
[automatic finalization](ASYNC_EXECUTION_TESTING_DESIGN.md#completion-coordination), but that happens
after assertions in the test method. A developer needs a way to wait before reading a business result.

```kotlin
service.notifyPaymentCompletedAndForget(123L)
async.awaitCompletion()

val notification = notificationRepository.findByPaymentId(123L)
assertEquals(NotificationStatus.DELIVERED, notification.status)
```

This example assumes the tracked body commits the row before returning and the test can see the commit.
For a future-returning operation, prefer its own future when that gives the required result or failure.
Use a probe to verify that a shell returns while the core is held.

## Proposed API

Add three methods to `AsyncTestSupport`. Keep the existing probe factories and manual decorator.

```kotlin
fun awaitCompletion()
fun awaitCompletion(timeout: Duration)
fun executionHistory(): List<AsyncTaskInfo>
```

The default support resolves the current execution at each call. These operations require an active
tracked FIT scope. An ordinary `@IT`, disabled tracking, or a missing or expired scope raises
`IllegalStateException` with guidance about `@FIT`, async activation and tracking. An active tracked FIT
with zero records returns immediately or yields an empty list. An empty list says nothing about
unselected executors. Manual decoration provides ID propagation only.

## Explicit waiting and automatic finalization

| Behavior | Explicit wait | FIT finalization |
|---|---|---|
| Trigger | Test calls either overload, possibly several times | JUnit callbacks finalize once |
| Budget | Configured tracking timeout or per-call override | Configured tracking timeout |
| Successful return | All records at the observation boundary have reached a terminal state | Same check, with registration closed atomically |
| Registration after success, timeout or interruption | Remains open during the test | Closed |
| Failed external calls | Leave them for FIT verification | Verify even after a wait failure |
| History | Preserve all records across waits | Keep records available through user teardown |

Each wait has one monotonic deadline. The no-argument overload uses
`fit4j.async.tracking.await-timeout` (default `10s`). A positive `java.time.Duration` that fits in
nanoseconds overrides only this call. Reject invalid durations with `IllegalArgumentException`.
The probe timeout and worker release limit are independent.

Include tasks already registered and any added before the tracker observes no outstanding work under
the registration lock. This includes children submitted by tracked parents before they exit.
Release the registration lock while waiting for a worker. A submission after the empty observation
belongs to a subsequent wait. A wait reserves no quiet period and never resets history.

```kotlin
payments.submit(payment)
async.awaitCompletion()
assertEquals(PAID, payments.status(payment.id))

refunds.submit(payment.id)
async.awaitCompletion(Duration.ofSeconds(2))
assertEquals(REFUNDED, payments.status(payment.id))
```

Call from the test coordinator. A tracked worker waiting for its own physical exit would block itself.
Do not wait while holding a resource that the worker needs, such as a database lock or probe gate.

- Queued cancellation and rejection are terminal. Cancellation after worker entry remains pending
  until the body exits, even if the application future reports cancellation earlier.
- Exceptional exit also completes the body. Inspect the service future, error handler or business effect
  for success. The wait neither rethrows arbitrary task failures nor consumes recorded external calls.
- On timeout, report the budget, execution ID and outstanding task details using the existing diagnostic
  format. On interruption, restore the interrupt flag. Neither path cancels work. A later explicit wait
  or automatic finalization gets its own budget. Finalization retains its existing primary failure rules.
- Tracking covers selected Spring executors. Independent schedulers, direct pool access, external brokers
  and downstream callbacks outside those executors can produce effects later. For example,
  [AsyncHttpFIT](../../../src/test/kotlin/org/fit4j/async/AsyncHttpFIT.kt) waits separately for a trace
  recorded after the response. Keep that observable-effect check.

## Execution history

Use history for routing, rejection and duplicate submission investigations when execution behavior
is part of the requirement. A snapshot covers the whole execution across all selected workers,
including setup and earlier waits. It cannot associate a task with a particular business request.

```kotlin
enum class AsyncTaskState { WAITING, RUNNING, COMPLETED, CANCELLED, REJECTED }

class AsyncTaskInfo internal constructor(
    val id: Long,
    val executorName: String,
    val state: AsyncTaskState,
    val worker: AsyncThreadInfo?,
    val cancellationRequested: Boolean
)
```

| Internal observation | Public state | Outstanding |
|---|---|---|
| Submitting or queued | `WAITING` | Yes |
| Body entered, including inline execution | `RUNNING` | Yes |
| Body exited normally or exceptionally | `COMPLETED` | No |
| Cancellation observed before entry | `CANCELLED` | No |
| Submission rejected, including silent caller-runs shutdown | `REJECTED` | No |

`WAITING` distinguishes work that has not entered the body from running work. Both are pending.
An accepted cancellation request remains visible after physical completion. A saturated caller-runs
task that executes inline can complete without a rejection.

Return immediately with one entry per tracked attempt in registration order. IDs start at one within
each scope, stay stable across snapshots and match diagnostic task numbers. A worker snapshot becomes
available at entry. Capture its ID and name without retaining a live thread. Keep the submission method
in internal diagnostics. Exclude tasks, futures, results and exceptions from the public model.

Freeze list membership at capture and read each record's fields consistently. Concurrent records can
advance between reads. The returned list and entries must remain immutable for Java and Kotlin callers.
A later read may show additional tasks or new states. A wait and a subsequent history read are separate
observations. Reading during user teardown is allowed while the scope remains active. Disposal ends
registry access. A previously returned snapshot remains readable.

```java
async.awaitCompletion(Duration.ofSeconds(2));
List<AsyncTaskInfo> history = async.executionHistory();
assertTrue(history.stream().anyMatch(task ->
    "notificationExecutor".equals(task.getExecutorName())
        && task.getState() == AsyncTaskState.REJECTED));
```

## Scope decisions

Submitting five tasks and submitting one batch can deliver the same five notifications. Test delivery
through business effects unless the submission strategy itself is contractual. Defer dedicated submitted,
completed and rejected count assertions. Exclude pending and cancelled count assertions from this plan.
Use the test's assertion library on one snapshot when counts matter. Avoid a new history wrapper,
a failure state inferred from task exit, or dependencies on an assertion or mocking framework.
