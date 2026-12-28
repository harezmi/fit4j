# Async Task Synchronization & Execution History API

**Status** — Implemented in the 1.1 development build. Tracked FITs support both `awaitCompletion` overloads and immutable snapshots through `executionHistory()`.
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

## Public API

The `AsyncTestSupport` API retains the existing probe factories and manual decorator.

```kotlin
fun awaitCompletion()
fun awaitCompletion(timeout: Duration)
fun executionHistory(): AsyncExecutionHistory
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

For fire-and-forget work, call the wait after the shell has submitted the task. If the shell
only schedules a future submission outside tracking, the wait can return before that submission.
A tracked parent that submits a child before exiting keeps the wait open until the child also
finishes. Two successive operations in the same FIT can each submit work and wait independently.
Each wait covers the whole scope, including unfinished work from an earlier operation.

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
- Tracking covers selected Spring executors. Independent schedulers, direct pool access, external brokers
  and downstream callbacks outside those executors can produce effects later. For example,
  [AsyncHttpFIT](../../../src/test/kotlin/org/fit4j/async/AsyncHttpFIT.kt) waits separately for a trace
  recorded after the response. Keep that observable-effect check.

### Wait failures in Kotlin and Java

Both overloads throw [AwaitCompletionFailedException](../../../src/main/kotlin/org/fit4j/async/AwaitCompletionFailedException.kt)
when the wait fails. The wrapper is unchecked so Java FIT tests do not declare checked exceptions.
Inspect [cause] for the specific reason. An uncaught exception fails the test in either language.

- Use `java.util.concurrent.TimeoutException` as the cause when the budget expires with work outstanding.
  Include the budget, execution ID and pending task details using the existing diagnostic format.
  If work finishes during diagnostic collection, retain the timeout and explain the empty snapshot.
- If interrupted while waiting, restore the caller's interrupt flag and use the original
  `java.lang.InterruptedException` as the cause. A retry on the same thread can immediately observe that flag.
- Use `IllegalStateException` or `IllegalArgumentException` as the cause for scope and duration errors.

Neither failure closes registration, cancels work, clears records or consumes verification failures.
A later submission can still register. A retry or automatic finalization gets a fresh budget.
Only finalization closes registration, including on failure, and retains its primary failure rules.
The internal tracker shares one wait loop between `awaitCompletion` and `awaitCompletionAndClose`.
Only the latter closes registration, atomically with the final empty check on success and before
collecting diagnostics on timeout. Diagnostic collection itself only reads records.

## Execution history

Use history for routing, rejection and duplicate submission investigations when execution behavior
is part of the requirement. A snapshot covers the whole execution across all selected workers,
including setup and earlier waits. It cannot associate a task with a particular business request.

Resolve the current scope on every read. Return an immutable empty list only for an active tracked
FIT with no registered attempts. An ordinary `@IT`, disabled tracking and missing or expired scopes
raise `IllegalStateException`. The private caller, native pool calls and unselected executors
contribute no entries. Manual decoration alone propagates context without registering a task.

[Fit4JTestExtension](../../../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) normally
finalizes before user `@AfterEach` and disposes the scope afterwards. Closing registration leaves
history readable, even after a finalization timeout. A worker may still be running at that point.
If setup fails, teardown can precede fallback finalization. Reading history never triggers a wait
or finalization. Disposal prevents new reads for that execution without invalidating prior snapshots.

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
| Submission failed before entry, including decorator failure or silent caller-runs shutdown | `REJECTED` | No |

`WAITING` distinguishes work that has not entered the body from running work. Both are pending.
Set `cancellationRequested` only when the tracker observes accepted cancellation. Before entry
this yields `CANCELLED` with no worker. After entry the state stays `RUNNING` until physical exit,
then becomes `COMPLETED` with the flag still set. A failed cancellation attempt alone leaves the
flag unchanged. A saturated caller-runs task that executes inline records the submitting thread
as its worker and follows the normal running and completion states. An inline exception after entry
leaves the record `COMPLETED` even when it propagates to the submitter.

Return one entry per registered attempt in registration order. A submission refused after registration
closes has no entry. IDs start at one per scope, match diagnostic task numbers and remain stable across
reads and waits. Different scopes can reuse IDs. Capture the worker's ID and name at body entry using
`AsyncThreadInfo` and retain them through completion. The worker is null in `WAITING`, `CANCELLED`
and `REJECTED`. Keep live threads, submission methods, tasks, futures, results and exceptions out
of the public model.

Copy membership under the registration lock, then release it before reading individual records.
Capture state, worker and cancellation together per record. For example, a reader cannot see
`RUNNING` without a worker. Records can advance between reads, so the list has no single global
observation time. Later registrations appear only in subsequent snapshots. Neither Java nor Kotlin
callers can mutate the list or its entries. A wait and a subsequent read are separate observations.

```java
try {
    async.awaitCompletion(Duration.ofSeconds(2));
} catch (AwaitCompletionFailedException failure) {
    if (failure.getCause() instanceof TimeoutException) {
        // handle budget expiry
    }
    throw failure;
}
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
