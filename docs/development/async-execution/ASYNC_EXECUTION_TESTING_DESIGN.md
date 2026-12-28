# fit4j — Async Execution Testing Support

**Status** — Implemented in the 1.1 development build.

FIT4J provides automatic tracking and JUnit finalization for selected executors in `@FIT`. Both `@IT` and `@FIT` support `AsyncProbe.verifyFireAndForget()`, `AsyncTestSupport.probe()`, `AsyncProbe.verifyFuture()`, `AsyncProbe.verifyFailure()` and explicit worker context propagation via `AsyncTestSupport.taskDecorator()`. Use `@EnableFit4jAsync` or `fit4j.async.enabled=true` in an `@IT` or `@FIT` context.

The [simplification plan](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md) is complete. The [synchronization and history design](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md) covers explicit waits and immutable snapshots in tracked FITs. The [B plan](ASYNC_TASK_SYNCHRONIZATION_PLAN.md) records implementation and verification results.

## 1. Scope and architecture

The Business Core decides what to do and how to interpret the outcome. The Execution Shell selects an executor and delivers the result or failure. Keep orchestration out of the core and domain knowledge out of fit4j.

```mermaid
flowchart LR
    Caller --> Shell[Execution Shell] --> Executor[Spring TaskExecutor]
    Executor --> Core[Business Core] --> Client[HTTP client] --> Provider
```

| Test | Real components | Controlled boundary | What it establishes |
|---|---|---|---|
| Core | Processor | External service | Business rules and result |
| Shell contract | Spring proxy or programmatic service and executor | Fake or mocked processor | Thread isolation, caller return and future behavior |
| End to end | Shell, executor, core and HTTP client | fit4j HTTP stub | Request identity, result and failed-call attribution |

The reference project `business-core-execution-shell-samples` shares `AsyncPaymentNotificationContract` across both shells. Its annotated method returns `completedFuture(processor.process(id))` inside a Spring proxy. Its programmatic counterpart uses `submitCompletable(Callable { processor.process(id) })`. Test the proxy through Spring. Direct construction bypasses the async boundary.

`PaymentNotificationExecutionModelsIT` motivates the negative controls. `AsyncPaymentNotificationE2EIT` checks a database update through a logging notification client. [AsyncHttpFIT](../../../src/test/kotlin/org/fit4j/async/AsyncHttpFIT.kt) exercises the HTTP boundary with a real client and a FIT4J stub. `NotificationExecutorIT`, `AsyncTransactionIT` and `FireAndForgetPaymentNotificationIT` cover executor policies, transaction boundaries and error routing.

## 2. Observable contract

A successful result alone cannot establish asynchronous execution. A different thread alone cannot rule out a blocking caller.

| Shell | Separate worker | Caller returns while core held | Future pending while held | Verdict |
|---|---|---|---|---|
| Inline + completed future | No | No | — | Fail |
| Submit then join | Yes | No | — | Fail |
| Independent completed future | Yes | Yes | No | Fail |
| Spring @Async proxy | Yes | Yes | Yes | Pass |
| Explicit submitCompletable | Yes | Yes | Yes | Pass |

The pending check is a snapshot. It cannot prove a causal relationship between arbitrary futures and core completion. The test owns argument matching, result correctness, failure identity and invocation counts. Thread names aid diagnostics only.

## 3. Delivery boundaries

1. A single-use probe coordinates the caller and a controlled core invocation.
2. Execution ID propagation lets real workers use fit4j without a probe.
3. In a FIT, discovered and explicitly selected executors enable tracking by default. FIT finalization waits for their tracked work.

Reactive streams, coroutines, scheduling, distributed messaging, retries, transaction propagation and load testing remain outside this scope. Preserve sequential FIT/IT execution within each JVM.

## 4. Probe API

Inject `AsyncTestSupport` and create one probe per verification. The default timeout is five seconds. A positive `java.time.Duration` overrides it for a single probe. The caller, core entry and terminal result share this budget. After releasing the core, `verifyFuture` waits for the service future and returns its result with immutable caller and worker snapshots.

The Kotlin example enables the probe through a test property. See [AsyncProbeTest](../../../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt) for current test wiring.

### Result semantics

`AsyncExecution.result` preserves the value produced by the service future. For example, when a processor returns `"processed"` and the shell applies `thenApply { it.uppercase() }`, the test receives `"PROCESSED"`. The test owns the business assertion.

A successful future may complete with `null`. Use `async.probe<String?>()` in Kotlin for an optional string or `AsyncProbe<Void>` in Java for a completion-only operation. Both accept `holdReturning(null)`. The service must still return a future. Returning a null future fails at invocation.

### Kotlin success

```kotlin
@FIT
@TestPropertySource(properties = ["fit4j.async.enabled=true"])
class AsyncPaymentNotificationServiceIT {
    @Autowired lateinit var service: AsyncPaymentNotificationService
    @Autowired lateinit var async: AsyncTestSupport
    @MockkBean lateinit var processor: PaymentNotificationProcessor

    @Test
    fun `should execute notification asynchronously`() {
        val expected = NotificationResult(true)
        val probe = async.probe<NotificationResult>()

        every { processor.process(123L) } answers {
            probe.holdReturning(expected)
        }

        val execution = probe.verifyFuture {
            service.notifyPaymentCompleted(123L)
        }

        assertSame(expected, execution.result)
        verify(exactly = 1) { processor.process(123L) }
        confirmVerified(processor)
    }
}
```

MockK is illustrative. A hand-written fake or Mockito answer can invoke the same probe. No mocking framework is required by the library.

### Java success

```java
AsyncProbe<NotificationResult> probe = async.probe(Duration.ofSeconds(5));
when(processor.process(123L)).thenAnswer(call -> probe.holdReturning(expected));
AsyncExecution<NotificationResult> execution =
    probe.verifyFuture(() -> service.notifyPaymentCompleted(123L));
assertSame(expected, execution.getResult());
```

### Failure semantics

Both future verification methods consume the probe and apply the same thread, caller-return and pending-future checks. Only exceptional completion of the service future after these checks can produce an `AsyncFailure`. Inspect `cause` to verify the expected application error. Its cause chain is preserved.

| Observation | `verifyFailure` outcome |
|---|---|
| Service future fails after release | Returns the reported exception and caller/worker snapshots |
| Successful completion, including null | Throws `IllegalStateException` |
| Service throws before returning its future | Throws `ExecutionException` with the synchronous failure as its cause |
| Rejection or cancellation | Propagates `RejectedExecutionException` or `CancellationException` |
| Verification budget expires | Fails verification without producing an `AsyncFailure` |

`verifyFuture` propagates an unexpected worker failure through `ExecutionException`. Only the wrapper introduced by the future retrieval is removed for `AsyncFailure.cause`. A processor may itself throw an `ExecutionException`.

### Kotlin failure

```kotlin
@Test
fun `should propagate notification failure`() {
    val failure = IllegalStateException("Provider unavailable")
    val probe = async.probe<NotificationResult>()

    every { processor.process(123L) } answers {
        probe.holdThrowing(failure)
    }

    val execution = probe.verifyFailure {
        service.notifyPaymentCompleted(123L)
    }

    assertSame(failure, execution.cause)
    verify(exactly = 1) { processor.process(123L) }
}
```

### Java failure

```java
AsyncProbe<NotificationResult> probe = async.probe(Duration.ofSeconds(5));
when(processor.process(123L)).thenAnswer(call -> probe.holdThrowing(failure));
AsyncFailure execution = probe.verifyFailure(() -> service.notifyPaymentCompleted(123L));
assertSame(failure, execution.getCause());
```

### Probe and result types

```kotlin
interface AsyncTestSupport {
    fun <T> probe(): AsyncProbe<T>
    fun <T> probe(timeout: Duration): AsyncProbe<T>
    fun taskDecorator(): TaskDecorator
}

interface AsyncProbe<T> {
    fun holdReturning(result: T): T
    fun holdThrowing(exception: Throwable): T
    fun verifyFuture(invocation: Callable<CompletableFuture<T>>): AsyncExecution<T>
    fun verifyFailure(invocation: Callable<CompletableFuture<T>>): AsyncFailure
    fun verifyFireAndForget(invocation: Runnable)
}

class AsyncThreadInfo internal constructor(val id: Long, val name: String)
class AsyncExecution<T> internal constructor(
    val result: T,
    val caller: AsyncThreadInfo,
    val worker: AsyncThreadInfo,
)
class AsyncFailure internal constructor(
    val cause: Throwable,
    val caller: AsyncThreadInfo,
    val worker: AsyncThreadInfo,
)
```

Use `java.time.Duration` and `java.util.concurrent.Callable` for Java and Kotlin callers. `holdThrowing` always throws after release. Its declared return type fits typed Java answers. Immutable snapshots avoid exposing live threads, generated copy methods and destructuring contracts. The [API inventory](../../API_SURFACE.md#async-execution-testing) lists the current signatures. See the [explicit waiting and history contracts](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md).

Reject repeated verification. Preserve the first core entry when a second invocation arrives. A snapshot cannot count calls that occur later. Leave exact counts to the fake or mock.

## 5. Coordination

In [DefaultAsyncProbe](../../../src/main/kotlin/org/fit4j/async/internal/DefaultAsyncProbe.kt), `runOnce` enforces single use and starts the shared timeout budget. Both verification paths use `verifyInvocation` to observe worker entry and caller return. For future-returning shells, `verifyCompletion` also checks that the future is pending before release and awaits its outcome afterwards.

```mermaid
sequenceDiagram
    participant T as Test
    participant C as Caller
    participant S as Shell
    participant W as Worker
    T->>C: Submit invocation
    C->>S: Call service
    S->>W: Submit core
    par Either order
        S-->>C: Return service future
        C-->>T: Caller returned
    and
        W-->>T: Record core entry and hold
    end
    T->>T: Check thread identity and pending future
    T->>W: Release in finally
    W-->>T: Result or failure
```

1. Validate a positive timeout and start one monotonic deadline using elapsed `System.nanoTime()`. Use the remaining budget for each wait, including terminal completion.
2. Submit the invocation on an independent Spring-managed caller executor. Capture the caller thread immediately before invoking the service. Keep the outer invocation future separate from the returned service future.
3. Record the first core thread and signal entry. Detect inline execution immediately, including caller-runs overflow. Never wait for the same thread to release itself.
4. Observe both signals in either order. Stop early on synchronous failure or rejection. While the core is held, require a pending service future.
5. Open the gate in `finally` on every path, including timeout, interruption and assertion failure. Preserve interrupt status. A worker safety timeout must exceed the effective probe budget even with a per-probe override. Record safety expiry as a verification failure.
6. Await the terminal result with the remaining budget. Only exceptional service completion after verified entry qualifies for `verifyFailure`. Distinguish cancellation, synchronous exceptions, submission rejection and verification timeout. Unwrap only future infrastructure wrappers. Preserve domain causes and attach cleanup failures as suppressed.

The coordinator sets one monotonic deadline when verification starts. It computes the remaining budget from that deadline before waiting for core entry, caller return and service completion. It keeps the first verified worker snapshot for results and timeout diagnostics, so neither needs another wait on the entry signal. An exhausted budget fails the wait even if the future is already done. A verification timeout raises `IllegalStateException` with a `TimeoutException` cause. A domain `TimeoutException` delivered by the service future remains available through `AsyncFailure.cause`.

[ProbeGate](../../../src/main/kotlin/org/fit4j/async/internal/ProbeGate.kt) owns the release signal. Its safety limit is the greater of the configured release timeout (15 seconds by default) and the verification timeout plus one second. Both durations must fit in nanoseconds. Closing the gate releases waiting workers before the terminal wait. If safety expiry or worker interruption wins the race with release, the gate reports that failure to the coordinator even if the shell catches it. The probe translates synchronous invocation failures before closing the gate. Kotlin `use` then attaches any close failure as a suppressed exception on the error reported to the test. Interruption restores the interrupted thread's flag. Releasing a held worker does not cancel arbitrary application work.

Accept either event order. Test ordering through observable shell behavior without exposing probe internals. Avoid sleeps and timing-based guesses. A timeout establishes a missing event within the budget and can only suggest a blocking operation.

## 6. Execution ID propagation

The fit4j caller automatically captures the submitting thread's execution ID. For manual propagation, install `async.taskDecorator()` when configuring that executor in the test context. The [decorator](../../../src/main/kotlin/org/fit4j/async/internal/Fit4jTaskDecorator.kt) captures the ID on each submission, including submissions made directly without a probe. Section 7 describes automatic discovery and explicit selection. Use manual decoration only for workers outside that selection.

```kotlin
@Bean
fun notificationExecutor(async: AsyncTestSupport) = SimpleAsyncTaskExecutor().apply {
    setTaskDecorator(async.taskDecorator())
}
```

In Java, call `executor.setTaskDecorator(async.taskDecorator())` before initialization. An executor with an existing decorator needs explicit composition rather than a second setter call. For example, combine the application decorator and the fit4j decorator with Spring's `CompositeTaskDecorator`:

```kotlin
setTaskDecorator(CompositeTaskDecorator(listOf(mdcTaskDecorator, async.taskDecorator())))
```

The [sample MDC decorator](../../../src/test/kotlin/org/fit4j/async/fixture/MdcTaskDecorator.kt) captures the submitting thread's MDC and restores the previous map in `finally`. The fit4j decorator handles only the execution ID. Both contexts reach the selected worker when the FIT test submits directly. With a probe, the private caller receives the test execution ID only. The application decorator captures whatever MDC is present on that caller when it submits the worker task.

The method returns a Spring `TaskDecorator` without registering a global decorator bean. Application executor selection and policies remain under application control. Use either manual decoration or automatic selection for a given executor.

[Fit4jTestExecutionRegistry](../../../src/main/kotlin/org/fit4j/context/Fit4jTestExecutionRegistry.kt) binds the captured ID for the duration of the task and restores the previous thread value in `finally`. A submission without an ID must not borrow a worker's thread-bound ID. Do not infer a global active test or reactivate a closed scope. A stale ID must not resolve to the next test. The decorator does not transfer transactions, security state or application context data.

[AsyncHttpFIT](../../../src/test/kotlin/org/fit4j/async/AsyncHttpFIT.kt) calls the annotated shell directly without a probe. A Spring-managed worker uses a Boot-configured `RestClient` to send the payment ID in a POST path to the fit4j mock server. The trained scenario checks the response and waits for the trace because the dispatcher records it after writing the response.

The untrained scenario checks the HTTP 500 response and the exact failed call in the originating scope. It exercises the extension's failed-call assertion and removes only the expected record before JUnit runs the normal callback. The scope isolation tests below exercise worker reuse and late completion.

## 7. Spring configuration

### Current activation

Spring Boot discovers [TestAsyncAutoConfiguration](../../../src/main/kotlin/org/fit4j/autoconfigure/TestAsyncAutoConfiguration.kt) through [AutoConfiguration.imports](../../../src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports). Both `@IT` and `@FIT` set the integration-test marker checked by `@EnableOnIT`. Tests can inject `AsyncTestSupport` directly without importing infrastructure.

| Context | `fit4j.async.enabled` | Result |
|---|---|---|
| Ordinary Spring Boot application | Any value | No fit4j async beans |
| `@IT` or `@FIT` | Missing or false | No fit4j async beans |
| `@IT` or `@FIT` | True | One support bean, a dedicated caller pool and automatic discovery unless executor names are supplied |
| `@IT` or `@FIT` with a custom `AsyncTestSupport` | True | Keep the custom bean and skip the default caller pool |

The table assumes no annotation. `org.fit4j.async.EnableFit4jAsync` on an integration test enables the same configuration even when the flag is false. A custom support bean also disables automatic executor wrapping. The application still owns its worker executors and Spring `@Async` activation.

[AsyncSettings](../../../src/main/kotlin/org/fit4j/async/internal/AsyncSettings.kt) binds executor names, probe budgets and tracking settings once per Spring context. This infrastructure bean reads the environment directly through Spring's binder so it is available during executor post-processor initialization. Configured and per-call probe timeouts share the same safety margin validation.

### Executor discovery and selection

```kotlin
@FIT
@EnableFit4jAsync
class PaymentNotificationFIT
```

With no executor names configured, [AsyncExecutorPostProcessor](../../../src/main/kotlin/org/fit4j/async/internal/AsyncExecutorPostProcessor.kt) selects each local `AsyncTaskExecutor` as Spring initializes it. The merged bean definition must be a singleton with `BeanDefinition.ROLE_APPLICATION`. This includes Spring Boot's `applicationTaskExecutor` and application-defined workers such as `SimpleAsyncTaskExecutor`. Spring continues to route default and qualified `@Async` calls. Discovery does not eagerly instantiate beans or create an application worker.

Parent-context beans, prototypes, `ROLE_SUPPORT` and `ROLE_INFRASTRUCTURE` definitions are outside automatic discovery. The private caller pool is not an executor bean. Framework components can also use the default application role. To limit coverage, supply local bean names as shown below. Explicit selection replaces discovery and can include support or infrastructure beans. Unknown names and unsupported types fail startup. If discovery finds no eligible worker, probes remain available.

All selected executors propagate the execution ID. This applies to both annotation and property activation. To disable tracking while keeping propagation, set `fit4j.async.tracking.enabled=false`.

### Explicit selection and timeouts

```kotlin
@FIT
@EnableFit4jAsync(executors = ["notificationExecutor"])
class PaymentServiceFIT
```

```properties
fit4j.async.timeout=5s
fit4j.async.probe-release-timeout=15s
fit4j.async.executors=notificationExecutor
```

In Java, use `@EnableFit4jAsync(executors = {"notificationExecutor"})`. A nonempty annotation list overrides `fit4j.async.executors`. An empty list falls back to the property. With neither list configured, fit4j discovers executors automatically. Spring Test discovers `AsyncContextCustomizerFactory` through `META-INF/spring.factories`. For annotated IT and FIT classes, `AsyncContextCustomizer` applies the annotation settings before auto-configuration. Its equality and hash code include the annotation so different executor selections use separate cached contexts.

For each selected bean, `createExecutorProxy` installs a Spring class proxy. `interceptSubmission` handles `execute`, `submit` and `submitCompletable` and delegates other calls unchanged. `wrapTask` uses `Fit4jTaskDecorator` to capture the execution ID for both `Runnable` and `Callable` submissions. Without a record, the executor receives the decorated task directly. With a record, tracking wraps the decorated task so completion follows restoration of the worker's previous ID, even on failure. Manual decoration alone never registers a task. The target retains its task decorator and queue. Section 8 describes how tracking adapts supported rejection policies on `ThreadPoolTaskExecutor` beans. Direct calls to the underlying native pool bypass the proxy. Use manual decoration for workers outside selection or when a custom `AsyncTestSupport` disables automatic wrapping.

Both timeouts must be positive and fit in nanoseconds. The verification budget must also leave room for the one-second safety margin. A per-probe timeout overrides the global verification budget. The release timeout is a lower bound on the worker safety limit described in section 5. Section 8 describes submission recording and how to disable it.

A Spring-managed internal component owns, initializes and shuts down a dedicated `ThreadPoolTaskExecutor`. Keep the owner out of application executor resolution. Share it within the context and bound its capacity. Preserve default @Async selection, application queue settings, rejection policies and decorators. Never create a pool per test.

The [caller executor](../../../src/main/kotlin/org/fit4j/async/internal/AsyncCallerExecutor.kt) uses one core thread and allows a second thread when a caller remains blocked. With no queue, excess submissions fail immediately instead of running on the submitting thread. The [integration tests](../../../src/test/kotlin/org/fit4j/async/AsyncCallerExecutorIT.kt) enable the probe with `fit4j.async.enabled=true` under `@IT`. They verify that the injected caller runs invocations on a separate thread and is absent from Spring’s application executor candidates. The shell integration tests verify both default and explicitly qualified `@Async` selection. The caller uses the same execution ID decorator as selected workers.

## 8. Task lifecycle and fire-and-forget

### Submission records (step 15)

Tracking defaults to true in a FIT. An IT preserves the original rejection handler even when tracking is explicitly requested. Manually opening a scope allows ID propagation but does not change the context's tracking setting or install a JUnit finalizer. Only submissions through a selected proxy with an active execution state create records. Manual decoration alone does not enable tracking.

| Selection | Tracking property | Worker behavior |
|---|---|---|
| IT, selected executor | Any | Propagation only |
| FIT, selected executor | Missing or true | Propagation and tracking |
| FIT, selected executor | False | Propagation only |
| No eligible worker discovered | Any | No automatic worker integration |

#### Rejection policies

For a tracked `ThreadPoolTaskExecutor`, fit4j supports the standard JDK `AbortPolicy` and `CallerRunsPolicy`. A throwing rejection closes the submitting record as `REJECTED` and propagates the original exception. Other policies, including subclasses of these handlers, fail validation when that pool is initialized under tracking. Other `AsyncTaskExecutor` implementations are not adapted; submission rejections still close the record when the executor throws. Disabling tracking leaves the original pool handler untouched.

For `CallerRunsPolicy`, [TrackingCallerRunsPolicy](../../../src/main/kotlin/org/fit4j/async/internal/TrackingCallerRunsPolicy.kt) observes rejection on the submitting thread. A per-executor thread-local associates the submission with its record even when Spring wraps the task in a decorator or future. The handler makes the shutdown decision once and clears the association before running inline work. `TrackingCallerRunsPolicy.submit` restores the previous association in `finally`.

A task decorator can submit a child while the outer submission is still being prepared. The
[nested submission test](../../../src/test/kotlin/org/fit4j/async/AsyncActivationTest.kt) occupies the only worker
in a pool with no queue. The child runs inline and shuts down the pool. Restoring the outer record lets
the handler mark that submission as rejected while the child remains completed. Simply clearing the
thread-local would leave the outer record pending.

- On saturation, the handler runs the decorated task on the caller. The record reaches `COMPLETED` even if the task throws. A probe still rejects inline execution.
- On shutdown, the handler silently drops the task and marks the record `REJECTED`. FIT finalization does not wait for it. As with the JDK policy, an application future returned for discarded work can remain incomplete. Use a bounded wait when consuming such futures.

#### Submission paths

The selected Spring bean proxy records `execute(Runnable)`, `submit(Runnable|Callable)` and `submitCompletable(Runnable|Callable)` before delegation. This includes Spring `@Async` and programmatic calls through the same proxy. The private probe caller, unselected beans, native pool calls and manual decorators alone do not participate.

The submitting `Fit4jExecutionState` allocates its tracker on first use. Each tracked attempt appends one record under the registration lock. A missing or expired execution ID creates no record. [AsyncTaskTrackingFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTrackingFIT.kt) verifies that completed, cancelled and rejected attempts retain their registration order even when they finish in a different order. Use `isPending` to identify outstanding work.

History stores the executor and method names, submission time, worker name, lifecycle state, cancellation flag and completion signal. Records hold no application task, future, result, exception or thread object. Scope disposal removes the execution state from the registry. A late worker can still finish its own record. [AsyncScopeIsolationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncScopeIsolationFIT.kt) verifies that this completion leaves the next scope's history untouched.

### Task lifecycle (step 16)

| State | Meaning | Pending |
|---|---|---|
| SUBMITTING | Registered before delegation to the executor | Yes |
| QUEUED | Submission returned and the wrapped task has not entered | Yes |
| RUNNING | The worker entered the wrapper, including execution ID restoration | Yes |
| COMPLETED | The task body exited normally or exceptionally and the execution ID was restored | No |
| CANCELLED | Cancellation was observed before task entry | No |
| REJECTED | Submission failed before task entry | No |

A worker can enter or exit before submission returns. `AsyncTaskRecord.resolveSubmission` applies `QUEUED` or `REJECTED` only while the record is still `SUBMITTING`. This preserves the outcome of inline work even when the task throws. Worker entry, cancellation, submission resolution and physical exit synchronize on the same record. The wrapper runs the application task outside the lock and records completion in `finally`. Completion describes the submitted body, independent of the business outcome, outer application decorators and downstream future continuations.

For `submit`, a delegating `Future` observes successful calls to `cancel` and forwards the interruption flag. For `submitCompletable`, a completion callback observes cancellation on the original future. Once running, the task retains its pending status until exit even when the caller already sees a cancelled future. The completed record retains the cancellation request. Submission failures propagate unchanged.

### Fire-and-forget verification (step 17)

For a Kotlin `Unit` or Java `void` shell, pass a `Runnable` to `verifyFireAndForget`. Choose the probe type to match the controlled core's return value. The probe consumes one invocation, verifies core entry on a different thread and requires the caller to return while the core is held. It releases the core on every exit. The same deadline, inline execution checks and synchronous failure diagnostics apply as for future verification.

```kotlin
val probe = async.probe<NotificationResult>()
every { processor.process(123L) } answers { probe.holdReturning(NotificationResult(true)) }
probe.verifyFireAndForget { service.sendNotification(123L) }
verify(exactly = 1) { processor.process(123L) }
```

In Java, use `probe.verifyFireAndForget(() -> service.sendNotification(123L))`. No task tracking is required. Verification returns without awaiting the worker's outcome. Use `verifyFuture` or `verifyFailure` for future-returning shells.

[FireAndForgetIT](../../../src/test/kotlin/org/fit4j/async/FireAndForgetIT.kt) uses `holdThrowing` and checks the original failure after the single worker has processed it. Spring routes an annotated void method's exception to the application's `AsyncUncaughtExceptionHandler`. The programmatic shell catches it inside `execute` and invokes its own handler. The probe installs no handler and makes no assertion about error delivery.

### JUnit finalization (step 18)

The executor post-processor reads the tracking flag from `AsyncSettings`. The JUnit extension reads the optional timeout directly from the same settings when a test starts. Disabled tracking skips timeout binding and validation. A custom `AsyncTestSupport` bean causes the default auto-configuration to back off, so the extension receives no tracking timeout.

In a tracked `@FIT`, [Fit4JTestExtension](../../../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) finalizes the execution once. The exception handler finalizes a failed test before rethrowing the original exception. Otherwise `afterTestExecution` finalizes it. All three callbacks delegate to `finalizeTest`. The tracker claims finalization before waiting, so a later callback cannot repeat verification even if the first check throws. The `afterEach` callback provides a tracked-only fallback when setup fails and always closes the scope in `finally`. With tracking disabled, the exception handler and `afterTestExecution` retain their existing failed-call checks and `afterEach` only closes the scope. See [lifecycle tests](../../../src/test/kotlin/org/fit4j/context/Fit4JTestExtensionLifecycleTest.kt). An `@IT` alone does not install this extension.

```properties
fit4j.async.executors=notificationExecutor
fit4j.async.tracking.await-timeout=10s
```

#### Completion coordination

[AsyncTaskTracker](../../../src/main/kotlin/org/fit4j/async/internal/AsyncTaskTracker.kt) computes one monotonic deadline before scanning the ordered history. Each record owns a one-shot `CountDownLatch`. A terminal transition releases it, so records that finished before the scan need no further notification. A running task stays pending after a cancellation request until its body exits.

A shared condition could save one latch per record and avoid scanning completed records if the tracker maintained a pending count. That design would require every terminal transition to notify the tracker exactly once and coordinate the last completion with concurrent child registration. Keeping per-record latches avoids that coupling. The trade-off is one latch per submission and a linear history scan during finalization.

The default ten-second wait budget is shared across submissions. It must be positive and fit in nanoseconds. Probe verification releases its own gate on exit. Finalization waits for physical completion, including tasks added by running parents, before checking failed external calls. Registration and the final check for new records share a lock. The worker never needs that lock to signal completion. Once the wait ends, new tracked submissions in the same scope are rejected, including submissions from user teardown methods.

A timeout or interruption closes registration without cancelling application work. On interruption the tracker restores the waiting thread’s interrupt flag before propagating the exception. Failed-call verification still runs. Subsequent failures are suppressed on the first failure. Scope and database cleanup cannot prevent external effects from work that outlives a timeout. Section 9 describes the pending-task report.

[AsyncFinalizationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncFinalizationFIT.kt) releases a parent task only after the test method returns. The parent submits a child to the same single-worker pool. The child writes an H2 row in the originating scope after its parent exits. The test checks the execution ID and database rows at lifecycle boundaries. [AsyncTaskTrackingFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTrackingFIT.kt) covers task transitions separately.

```mermaid
flowchart TD
    A[Test method returns] --> P[Parent submits child and exits]
    P --> B[Child writes row and exits]
    B --> C[Check failed calls]
    C --> D[User AfterEach sees row and active scope]
    D --> E[Scope destruction callback sees row]
    E --> F[Spring AfterTestMethod clears tables]
    F --> G[AfterAll sees empty table and no scope]
```

## 9. Diagnostics

| Observation | Diagnostic evidence |
|---|---|
| Same caller and worker | Both identities, inline execution and possible CallerRunsPolicy |
| Core entered but caller did not return | Threads, budget and possible join/get |
| Caller returned without core entry | Missing invocation, possible unmatched mock or queued work |
| Neither signal observed | Whether the caller started, the budget and observed thread names |
| Service future still pending after release | Terminal wait, budget and observed caller and worker names |
| Future already complete | Premature completion and terminal state |
| Rejected submission | Original rejection and executor name when known |
| Outstanding task at close | Execution ID, task ID, executor, queued/running state and elapsed time |

```text
Business operation started but the caller did not return while processing was held. Check for join(), get(), or other blocking operations. Timeout: PT5S. Caller: fit4j-caller-1, worker: notification-1.
```

### Finalization timeout (step 19)

The wait budget applies to the entire execution. Each task's elapsed duration starts at submission, so it can exceed that budget. Task numbers are one-based registration positions within the execution. Filtering terminal records preserves the original numbers.

```text
Async tasks did not complete within PT10S. Execution ID: 8e103613-6daf-4e78-b582-84b98f5c1eb6.
Pending tasks (2):
Task #2: executor=notificationExecutor, method=submit, state=RUNNING, elapsed=PT11.3S, worker=notification-1, cancellation requested
Task #3: executor=notificationExecutor, method=submitCompletable, state=QUEUED, elapsed=PT10.2S
```

At timeout, the tracker closes registration and inspects each record. It reports only submitting, queued and running work. A cancelled future can still have a running body. The report includes its cancellation request and the worker name captured at entry. If all tasks exit between the deadline and inspection, the timeout still reports the missed deadline and explains why no tasks remain.

[AsyncTaskTimeoutFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTimeoutFIT.kt) exercises the JUnit callbacks with a blocked worker and queued work. A timeout fails an otherwise successful test with `TimeoutException`. When the test has already failed, the extension preserves that exception and attaches the timeout and any failed-call verification failure as suppressed exceptions, in that order, once.

## 10. Alternatives and compatibility

Polling can verify eventual effects but cannot establish ordering alone. A synchronous executor changes the shell's behavior. AOP introduces proxy ordering and bean selection concerns. Mock-specific adapters would narrow portability. Use the controlled probe with real Spring executors.

Keep the public types and enabling annotation in `org.fit4j.async`. Keep Spring Boot auto-configuration in `org.fit4j.autoconfigure` and implementation details in `org.fit4j.async.internal`. Extract coordinators or diagnostic helpers only when needed. Keep task records internal.

Follow [API surface](../../API_SURFACE.md) and [compatibility](../../../COMPATIBILITY.md). Maintain Java 17 bytecode and runtime compatibility, including thread ID access. Review the `apiDump` diff and run `apiCheck` with each public change. Check Java and Kotlin source usage early. Document supported annotation defaults, properties, injectable types and stability before release. Keep implementation types out of the baseline.

### Library compatibility checks (step 21)

Run the library checks on both supported test runtimes with the Java 25 build toolchain.

```bash
./gradlew clean check -PtestJavaVersion=17
./gradlew clean check -PtestJavaVersion=25
```

The [Java](../../../src/test/java/org/fit4j/api/StableApiJavaCompilationFixture.java) and [Kotlin](../../../src/test/kotlin/org/fit4j/api/StableApiKotlinCompilationFixture.kt) compilation fixtures cover explicit executor selection, future results, exceptional completion and fire-and-forget calls. [StableAnnotationContractTest](../../../src/test/kotlin/org/fit4j/api/StableAnnotationContractTest.kt) checks the empty executor array default separately from the binary API signatures.

The [Gradle checks](../../../build.gradle.kts) compare the public API baseline, verify Java 17 class files and packaged async entry points, and check Maven and Gradle publication metadata. Runtime SBOM verification rejects MockK and Mockito dependencies, including transitive ones. External candidate builds are covered in step 22.

### External consumer verification (step 22)

Run `./gradlew verifyExternalConsumers` to publish the candidate to the isolated local repository and exercise its public API outside the library build. The consumer projects use their own Spring Boot configuration and have no dependency on fit4j test fixtures.

| Consumer | Async coverage |
|---|---|
| [Java / Gradle](../../../verification/consumers/gradle/java-consumer/src/test/java/example/AsyncJavaConsumerTest.java) | Select the Spring Boot executor by name, submit a hand-written processor programmatically and check the result and thread identities. |
| [Kotlin / Gradle](../../../verification/consumers/gradle/kotlin-consumer/src/test/kotlin/example/AsyncKotlinConsumerTest.kt) | Use automatic discovery and a Spring `@Async` proxy. Verify exception identity and observe the fire-and-forget result separately. |
| [Java / Maven](../../../verification/consumers/maven/src/test/java/example/AsyncMavenConsumerTest.java) | Activate support by property and verify a fire-and-forget submission using only published POM metadata. |

The plain Spring Boot and unselected FIT consumers also check that `AsyncTestSupport` is absent by default. Run `./gradlew verifyExamples` for the existing example projects.

## 11. Test strategy

[AsyncActivationTest](../../../src/test/kotlin/org/fit4j/async/AsyncActivationTest.kt) checks deactivation, the integration-test marker, custom support, bean roles, scope, parent exclusion and explicit selection. [AsyncActivationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncActivationFIT.kt) verifies property-based discovery in a full FIT context.

[AsyncProbeTest](../../../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt) injects `AsyncTestSupport` and the [existing Spring shell fixtures](../../../src/test/kotlin/org/fit4j/async/fixture/AsyncShellFixtures.kt) in an `@IT` context. The test controls only the processor answer. Each scenario calls `probe.verifyFuture { service.submit(id) }` or the corresponding invalid service method. Coordination, entry signals and thread capture stay private.

| Fixture | Observable contract |
|---|---|
| `AnnotatedAsyncService.submit` | The real proxy returns the expected result. Caller and worker IDs differ. |
| `ExecutorBasedAsyncService.submit` | Explicit submission satisfies the same contract. |
| `InvalidAsyncServices.inline` | The diagnostic identifies execution on the caller. |
| `InvalidAsyncServices.blocking` | The diagnostic identifies the blocked caller. Releasing the worker lets the joining method return. |
| `InvalidAsyncServices.premature` | The independent completed future fails verification. The processor still finishes after release. |

Verify the processor argument and invocation count in the test. Reusing a probe must fail before another service call. Retain focused coordination tests when a public failure or resource leak would otherwise go undetected. Avoid test-only executors or hooks whose sole purpose is to inspect private state. Neither caller-first nor worker-first scheduling is required of a valid shell.

[AsyncProbeTest](../../../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt) also checks a transformed result and a nullable result through the Spring proxy. [AsyncProbeJavaIT](../../../src/test/java/org/fit4j/async/AsyncProbeJavaIT.java) distinguishes successful `Void` completion from a missing future.

The Kotlin tests exercise failure propagation through both valid shells, preserve nested causes, and reject synchronous failure, inline execution, submission rejection, cancellation and unexpected success. The Java test checks exception identity through `getCause()`.

Public probe tests distinguish missing entry, a blocked caller, stalled completion and a domain timeout. They also check invalid durations, coordinator interruption and worker release after failed checks. [ProbeGateTest](../../../src/test/kotlin/org/fit4j/async/ProbeGateTest.kt) isolates safety expiry and suppressed cleanup errors without waiting for the production safety limit.

[AsyncExecutorPolicyIT](../../../src/test/kotlin/org/fit4j/async/AsyncExecutorPolicyIT.kt) exercises the public probe with a hand-written processor and two Spring-managed single-worker pools. It compares the actual processing thread with a thread obtained directly from the expected pool. Unqualified `@Async` uses the application's `taskExecutor`, qualified `@Async` uses `fixtureWorker`, and programmatic submission works without a mock.

For overflow, the test holds the application's worker and fills its single queue slot. The next invocation runs on the caller under `CallerRunsPolicy`. The probe reports inline execution. Releasing the worker lets it drain the queued task. This test exercises the application executor, independently of the fit4j caller pool's capacity.

[AsyncContextFIT](../../../src/test/kotlin/org/fit4j/async/AsyncContextFIT.kt) checks both propagation hops, direct submission without a probe, an unselected executor, submission-time capture, restoration and the absence of a submitting scope.

The same FIT tests exercise the application MDC decorator alongside automatic tracking and use Spring's `CompositeTaskDecorator` for explicit decoration. They verify both values on a worker, restoration of distinct pre-existing worker values after an exception, and restoration of the submitting thread after a failing overflow task runs under `CallerRunsPolicy`. The original exception reaches the caller in both failure scenarios.

[AsyncScopeIsolationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncScopeIsolationFIT.kt) runs successive execution scopes on the same Spring worker without relying on JUnit method order. It uses the same HTTP path in both scopes. A task paused in the first scope resumes while the second scope is active. Its stale ID resolves neither scope, so it cannot use the new stub or charge a failed call to the new test.

Removing the execution state from the registry deactivates the scope. Cleanup retains the thread-bound ID to clear HTTP and gRPC stubs, then uses the saved application context to run [destruction callbacks](../../../src/test/kotlin/org/fit4j/scope/TestScopeLifecycleTest.kt) and release scoped beans. The thread-bound ID is cleared in a finally block. During destruction, `currentState()` returns `null` and test-scoped bean lookups (including through scoped proxies) fail. Callbacks should release resources they already hold.

The shared training registry checks for an active state inside the per-ID map update, serialized with stub removal. A queued task or destruction callback cannot recreate cleared registrations. Scope cleanup does not cancel application tasks or prevent late external side effects.

### Nested work and atomic closure (step 20)

[AsyncTaskTrackingFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTrackingFIT.kt) fills the queue from a running parent. A cancelled child and a rejected submission both reach terminal states. Finalization still waits for the accepted sibling and reports its failed HTTP call.

Two deterministic tests exercise the registration boundary in `AsyncTaskTrackingFIT`.

- `should wait for child tasks submitted while finalization is in progress` holds the parent until finalization begins. After the parent exits, the child stays blocked. The wait must time out and identify the child as pending. The test then releases it and checks the result.
- `should reject new submissions after finalization has completed` completes a task and runs the JUnit finalization callback. A subsequent submission must fail without adding a record.

The H2 lifecycle test in section 8 covers successful completion of nested work before cleanup. The tests control event order without relying on which thread wins a race.

[AsyncTaskTimeoutFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTimeoutFIT.kt) releases a parent after the wait budget expires, while the execution ID is still active. Its attempt to submit a child fails because registration has already closed. This is separate from the stale-ID behavior after scope disposal.

## 12. Implementation plan

### Phase 1 — Async execution verification

- [x] 1. Prepare the processor interface, Spring worker configuration, annotated and programmatic shells, and three invalid shell fixtures.
- [x] 2. Add the independent Spring-managed caller executor. Verify separate-thread execution and exclusion from application executor candidates. Allow for execution ID propagation.
- [x] 3. Implement a single-use probe with safe release from the start. Check Java/Kotlin call sites and review the API snapshot.
- [x] 4. Check caller and worker identity, including inline and caller-runs paths.
- [x] 5. Expose `AsyncTestSupport.probe`, `verifyFuture`, `AsyncExecution` and `AsyncThreadInfo`. Register `TestAsyncAutoConfiguration` with Spring Boot. Gate it with `@EnableOnIT` and `fit4j.async.enabled=true`. Verify disabled contexts and custom support. Test both real shells and all three invalid fixtures through the public contract. Keep coordination private and check Java/Kotlin consumers and the API snapshot.
- [x] 6. Specify nullable result behavior and verify that the returned value comes from the service future, including a shell that transforms the processor result. Leave business assertions to the test.
- [x] 7. Add `verifyFailure` and `AsyncFailure`. Distinguish worker failures from synchronous exceptions, rejection and cancellation through the public API.
- [x] 8. Complete deadline, safety timeout, interruption, cleanup and diagnostic coverage through observable failures.
- [x] 9. Extend the shell contract to default executor selection, caller-runs overflow and a hand-written fake. Check that application executor policies are preserved.

### Phase 2 — fit4j context integration

- [x] 10. Define the decorator composition entry point and executor selection rules. Propagate execution IDs to caller and worker.
- [x] 11. Verify existing decorator composition, MDC restoration, exceptions and caller-runs behavior.
- [x] 12. Exercise a real HTTP client with trained and untrained requests.
- [x] 13. Verify scope isolation, worker reuse and late completion.
- [x] 14. Add `@EnableFit4jAsync`, timeouts, automatic executor discovery, explicit selection and execution ID propagation. Verify precedence and validation, and preserve property-only activation and disabled defaults.

**First delivery acceptance** — Both valid shells pass. Inline execution, blocking join and premature completion produce distinct diagnostics. The real HTTP worker resolves the correct stub and reports unexpected calls to the originating test. Preserve default executor selection, decorators and disabled FIT behavior. Verify Java and Kotlin usage without adding a mocking dependency.

### Phase 3 — Async task lifecycle

- [x] 15. Define supported submission paths and associate task records with execution state.
- [x] 16. Track submission, queueing, cancellation requests and physical completion.
- [x] 17. Add fire-and-forget verification and test both error-routing models.
- [x] 18. Integrate once-only finalization with JUnit and verify database cleanup and scope ordering.
- [x] 19. Report pending tasks and timeouts without masking the primary failure.
- [x] 20. Verify nested tasks, atomic closure, cancellation and rejection.

### Phase 4 — Stabilization

- [x] 21. Run full API, dependency and compatibility checks.
- [x] 22. Verify Java and Kotlin examples through external consumers.
- [x] 23. Update the [English guide](../../USER_GUIDE.md#testing-async-execution), README, compatibility inventory, [diagrams](../../ARCHITECTURE.md#async-probe-coordination) and test links.
- [x] 24. Add a [self-contained async example](../../../examples/example-async/README.md) to `verifyExamples`. Exercise the same future and failure contracts against Spring `@Async` and direct executor submission, and verify fire-and-forget behavior for both shells. Keep the reference POC run as historical evidence without requiring a sibling checkout.

FIT4J fixtures retain the Spring Boot 4.1.0 and Kotlin 2.3.21 baseline. The isolated POC run at revision `839446c` used Spring Boot 4.2.1, Kotlin 2.4.21 and JDK 25 with the local FIT4J candidate. All ten original tests selected for the two notification shells and all six probe cases passed. This result applies to that checkout and does not expand the supported platform.
