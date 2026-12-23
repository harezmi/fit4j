# fit4j — Async Execution Testing Support

**Status** — Design proposal. Steps 1–4 provide shell fixtures, an internal caller executor and a single-use probe that checks caller and worker identity. Only the two hold methods of `AsyncProbe` are public so far. The factory, public verification methods and opt-in settings below are planned.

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

The reference project `business-core-execution-shell-sample` shares `AsyncPaymentNotificationContract` across both shells. Its annotated method returns `completedFuture(processor.process(id))` inside a Spring proxy. Its programmatic counterpart uses `submitCompletable(Callable { processor.process(id) })`. Test the proxy through Spring. Direct construction bypasses the async boundary.

`PaymentNotificationExecutionModelsIT` motivates the negative controls. `AsyncPaymentNotificationE2EIT` checks a database update through a logging notification client. A separate fit4j fixture must exercise real HTTP. `NotificationExecutorIT`, `AsyncTransactionIT` and `FireAndForgetPaymentNotificationIT` cover executor policies, transaction boundaries and error routing.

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
3. Optional task tracking supports completion checks for fire-and-forget work in a later delivery.

Ship the first two capabilities together. Reactive streams, coroutines, scheduling, distributed messaging, retries, transaction propagation and load testing remain outside this scope. Preserve sequential FIT/IT execution within each JVM.

## 4. Proposed API

### Kotlin success

```kotlin
@FIT
@EnableFit4jAsync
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

### Public types

```kotlin
interface AsyncTestSupport {
    fun <T> probe(): AsyncProbe<T>
    fun <T> probe(timeout: Duration): AsyncProbe<T>
}

interface AsyncProbe<T> {
    fun holdReturning(result: T): T
    fun holdThrowing(exception: Throwable): T
    fun verifyFuture(invocation: Callable<CompletableFuture<T>>): AsyncExecution<T>
    fun verifyFailure(invocation: Callable<CompletableFuture<T>>): AsyncFailure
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

Use `java.time.Duration` and `java.util.concurrent.Callable` for Java and Kotlin callers. `holdThrowing` always throws after release. Its declared return type fits typed Java answers. Immutable snapshots avoid exposing live threads, generated copy methods and destructuring contracts. Verify Java-visible signatures and Kotlin usage as soon as these types land.

Reject repeated verification. Preserve the first core entry when a second invocation arrives. A snapshot cannot count calls that occur later. Leave exact counts to the fake or mock.

## 5. Coordination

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

Use explicit signals to force both event orders in tests. Avoid sleeps and timing-based guesses. A timeout establishes a missing event within the budget and can only suggest a blocking operation.

## 6. Execution ID propagation

Reuse [Fit4jTestExecutionRegistry](../src/main/kotlin/org/fit4j/context/Fit4jTestExecutionRegistry.kt) and its execution state. Capture the ID at submission on both test-to-caller and caller-to-worker hops.

```kotlin
internal class Fit4jTaskDecorator : TaskDecorator {
    override fun decorate(task: Runnable): Runnable {
        val id = Fit4jTestExecutionRegistry.currentExecutionId()
        return Runnable {
            Fit4jTestExecutionRegistry.runWithExecutionId(id) { task.run() }
        }
    }
}
```

Restore the previous thread value in `finally`, including exceptions and caller-runs execution. Never infer a global active test or reactivate a closed scope. A stale ID must not resolve to the next test. Do not copy transactions, security state or application context data.

Prefer explicit composition with application decorators. Before step 10, define a supported way to obtain the fit4j decorator for composition while keeping its implementation internal. Preserve existing MDC capture and restoration. Restrict automatic integration to executor types with a verified composition path. Reject unsupported selections clearly. Avoid private-field reflection and silent replacement.

For HTTP acceptance, train a response through the existing DSL, invoke the real shell and client, await the result and verify the request ID. Repeat without a stub and assert the originating FIT test reports the failed call. Reuse the worker across scopes and exercise a late task after closure.

## 7. Spring configuration

```kotlin
@FIT
@EnableFit4jAsync(executors = ["notificationExecutor"])
class PaymentServiceIT
```

```properties
fit4j.async.enabled=true
fit4j.async.timeout=5s
fit4j.async.probe-release-timeout=15s
fit4j.async.context-propagation.enabled=true
fit4j.async.executors=notificationExecutor
fit4j.async.tracking.enabled=false
fit4j.async.tracking.await-timeout=10s
```

These values are illustrative. Tracking keys belong to phase 3. Disable the feature by default. Either the annotation or enabled property activates support. A nonempty annotation list wins over properties. An empty list falls back to properties. With neither list configured, enable only the probe. Fail startup for unknown selected executors. A per-probe timeout overrides the global timeout.

A Spring-managed internal component owns, initializes and shuts down a dedicated `ThreadPoolTaskExecutor`. Keep the owner out of application executor resolution. Share it within the context and bound its capacity. Preserve default @Async selection, application queue settings, rejection policies and decorators. Never create a pool per test.

The [caller executor](../src/main/kotlin/org/fit4j/async/internal/AsyncCallerExecutor.kt) uses one core thread and allows a second thread when a caller remains blocked. With no queue, excess submissions fail immediately instead of running on the submitting thread. The [integration tests](../src/test/kotlin/org/fit4j/async/AsyncCallerExecutorIT.kt) import only `Fit4jAsyncConfiguration` under `@IT`. They verify that the injected caller runs invocations on a separate thread and is absent from Spring’s application executor candidates. The shell integration tests will verify default `@Async` selection. Execution ID propagation is scheduled for step 10.

## 8. Task lifecycle and fire-and-forget

[Fit4JTestExtension](../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) checks failed calls on normal and exceptional paths. When tracking is enabled, share a single finalization operation across those paths. Preserve the original test failure and attach subsequent failures as suppressed.

```mermaid
flowchart TD
    A[Test method ends] --> B[Release open probes]
    B --> C[Wait for tracked tasks within budget]
    C --> D[Report pending tasks and observable worker failures]
    D --> E[Verify failed external calls]
    E --> F[Clean up fixtures and scope]
```

Verify the actual order of JUnit callbacks, Spring's database cleanup via `@AfterTestMethod` and scope disposal in an integration test. Workers must finish before failed-call checks and database cleanup in the successful path. Preserve existing behavior with tracking disabled.

- Associate task records with the existing execution state. Register before submission so queued work counts. Identify supported executor types, submission methods and rejection policies before implementing tracking. A decorator cannot observe all rejections, silent discards, cancellations or exceptions captured by futures.
- Close rejected and cancelled-before-start records. A running task remains active until it physically exits, even if its future was cancelled.
- Register children before parents finish. Make the zero-task check and closure atomic with respect to registration.
- Report outstanding work after timeout. Never reopen a closed scope. Identity isolation cannot undo late writes to external systems.
- Preserve the application's `AsyncUncaughtExceptionHandler`. A programmatic shell may consume a failure through its own handler. Test that handler explicitly. Do not double-report expected exceptional completion.

Proposed later usage:

```kotlin
val probe = async.probe<Unit>()
every { processor.process(123L) } answers {
    probe.holdReturning(Unit)
    NotificationResult(true)
}
probe.verifyFireAndForget { service.sendNotification(123L) }
verify(exactly = 1) { processor.process(123L) }
```

The probe observes core entry. Tracking covers the rest of the shell. Any future executor selection assertion must use an actual executor record.

## 9. Diagnostics

| Observation | Diagnostic evidence |
|---|---|
| Same caller and worker | Both identities, inline execution and possible CallerRunsPolicy |
| Core entered but caller did not return | Threads, budget and possible join/get |
| Caller returned without core entry | Missing invocation, possible unmatched mock or queued work |
| Future already complete | Premature completion and terminal state |
| Rejected submission | Original rejection and executor name when known |
| Outstanding task at close | Execution ID, task ID, executor, queued/running state and elapsed time |

```text
Async execution verification failed
Business operation started but the caller did not return while processing was held.
Caller thread    fit4j-caller-1
Worker thread    notification-1
Timeout          5s
Check for join(), get(), or other blocking operations.
```

## 10. Alternatives and compatibility

Polling can verify eventual effects but cannot establish ordering alone. A synchronous executor changes the shell's behavior. AOP introduces proxy ordering and bean selection concerns. Mock-specific adapters would narrow portability. Use the controlled probe with real Spring executors.

Keep the public types and enabling annotation in `org.fit4j.async`. Place configuration under `config` and implementation details under `internal`. Extract coordinators or diagnostic helpers only when needed. Defer tracking types to phase 3.

Follow [API surface](API_SURFACE.md) and [compatibility](../COMPATIBILITY.md). Maintain Java 17 bytecode and runtime compatibility, including thread ID access. Review the `apiDump` diff and run `apiCheck` with each public change. Check Java and Kotlin source usage early. Document supported annotation defaults, properties, injectable types and stability before release. Keep implementation types out of the baseline.

## 11. Test strategy

Use the [shell fixtures](../src/test/kotlin/org/fit4j/async/fixture/AsyncShellFixtures.kt) in feature tests as each probe capability becomes available. In step 9, run one shared `AsyncProbe` contract against all five models using a real Spring proxy and a Spring-managed worker executor. Verify that both valid shells pass and that inline execution, blocking join and premature completion produce distinct diagnostics.

[AsyncProbeTest](../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt) exercises the single-use gate through `invokeAndVerifyAsyncExecution`. The probe checks that the service future is pending while the operation is held and releases the worker in `finally`, including on premature completion. Tests also cover return and failure answers, inactive holds and repeated verification. The probe compares thread IDs captured immediately before service invocation and at first core entry. It accepts distinct threads with identical names and reports inline execution even when a saturated executor uses `CallerRunsPolicy` and captures the error in a future.

Planned tests follow. Link the user guide to actual test methods as they land.

| Test method | Behavior under test |
|---|---|
| AsyncProbeTest.shouldDetectAsyncExecution | Core farklı thread'de çalışır, caller serbest kalır ve doğru sonuç döner. |
| AsyncProbeTest.shouldRejectInlineExecution | Aynı thread üzerindeki giriş deadlock olmadan hata verir. |
| AsyncProbeTest.shouldDetectBlockingCaller | Worker başladıktan sonra join ile bekleyen caller tespit edilir. |
| AsyncProbeTest.shouldAcceptCallerFirst | Caller erken döndüğünde worker girişine kadar beklenir. |
| AsyncProbeTest.shouldAcceptWorkerFirst | Worker önce başladığında caller dönüşüne kadar kapı tutulur. |
| AsyncProbeTest.shouldRejectPrematureCompletion | Core beklerken tamamlanmış future kabul edilmez. |
| AsyncProbeTest.shouldExposeOriginalFailure | Exceptional completion özgün domain hatasını korur. |
| AsyncProbeTest.shouldReleaseOnFailure | Assertion veya timeout sonrasında worker serbest kalır. |
| AsyncProbeTest.shouldReportMissingInvocation | Core girişinin hiç gözlenmemesi açıkça raporlanır. |
| AsyncServiceIT.shouldSupportAnnotatedService | Gerçek Spring proxy üzerinden kontrat geçer. |
| AsyncServiceIT.shouldSupportExplicitExecutor | Aynı kontrat submitCompletable kullanan serviste geçer. |
| AsyncServiceIT.shouldPreserveDefaultExecutor | The application retains its default executor when caller support is enabled. |
| AsyncServiceIT.shouldPreserveDecorator | Uygulamanın MDC taşıma ve temizleme davranışı korunur. |
| AsyncContextIT.shouldResolveHttpStub | Worker doğru execution ID ile kendi stub'ına ulaşır. |
| AsyncContextIT.shouldRecordUnexpectedCall | Beklenmeyen HTTP çağrısı ilgili FIT testini başarısız kılar. |
| AsyncContextIT.shouldRestorePreviousContext | Exception sonrasında bile önceki thread değeri geri yüklenir. |
| AsyncContextIT.shouldIsolateReusedWorker | Aynı worker'ı kullanan ardışık testlerde state taşınmaz. |
| AsyncContextIT.shouldIsolateLateTask | Kapanan testin işi yeni testin state'ine bağlanmaz. |
| AsyncLifecycleIT.shouldTrackNestedTasks | Ebeveyn bittikten sonra çocuk görev tamamlanana kadar beklenir. |
| AsyncLifecycleIT.shouldCloseRejectedAndCancelledTasks | Reddedilen ve başlamadan iptal edilen görevler sahte timeout üretmez. |
| AsyncLifecycleIT.shouldPreservePrimaryFailure | Test hatası ile cleanup hatası aynı anda oluştuğunda ilk hata korunur. |

Also cover repeated verification, duplicate entry, synchronous failure, cancellation, rejection, interruption, safety timeout, disabled support, invalid configuration and cleanup ordering.

## 12. Implementation plan

### Phase 1 — Async execution verification

- [x] 1. Prepare the processor interface, Spring worker configuration, annotated and programmatic shells, and three invalid shell fixtures.
- [x] 2. Add the independent Spring-managed caller executor. Verify separate-thread execution and exclusion from application executor candidates. Allow for execution ID propagation.
- [x] 3. Implement a single-use probe with safe release from the start. Check Java/Kotlin call sites and review the API snapshot.
- [x] 4. Check caller and worker identity, including inline and caller-runs paths.
- [ ] 5. Verify caller return and pending future state. Force both event orders.
- [ ] 6. Expose the result and define nullable result behavior. Keep application assertions in tests.
- [ ] 7. Distinguish worker failures from synchronous exceptions, rejection and cancellation.
- [ ] 8. Complete deadline, safety timeout, interruption, cleanup and diagnostic coverage.
- [ ] 9. Run the same probe contract against two valid and three invalid models.

### Phase 2 — fit4j context integration

- [ ] 10. Define the composition entry point and activation rules. Propagate execution IDs to caller and worker.
- [ ] 11. Verify existing decorator composition, MDC restoration, exceptions and caller-runs behavior.
- [ ] 12. Exercise a real HTTP client with trained and untrained requests.
- [ ] 13. Verify scope isolation, worker reuse and late completion.
- [ ] 14. Complete opt-in annotation and property support, precedence, validation and disabled-mode regression tests.

**First delivery acceptance** — Both valid shells pass. Inline execution, blocking join and premature completion produce distinct diagnostics. The real HTTP worker resolves the correct stub and reports unexpected calls to the originating test. Preserve default executor selection, decorators and disabled FIT behavior. Verify Java and Kotlin usage without adding a mocking dependency.

### Phase 3 — Async task lifecycle

- [ ] 15. Define supported submission paths and associate task records with execution state.
- [ ] 16. Track submission, queueing, cancellation requests and physical completion.
- [ ] 17. Add fire-and-forget verification and test both error-routing models.
- [ ] 18. Integrate once-only finalization with JUnit and verify database cleanup and scope ordering.
- [ ] 19. Report pending tasks and timeouts without masking the primary failure.
- [ ] 20. Verify nested tasks, atomic closure, cancellation and rejection.

### Phase 4 — Stabilization

- [ ] 21. Run full API, dependency and compatibility checks.
- [ ] 22. Verify Java and Kotlin examples through external consumers.
- [ ] 23. Update the English guide, README, compatibility inventory, diagrams and test links.
- [ ] 24. Run the shared contracts against the reference POC after resolving platform compatibility separately.

Build fixtures on fit4j's supported Spring Boot 4.1.0 and Kotlin 2.3.21 baseline. The inspected POC uses Spring Boot 4.2.1 and Kotlin 2.4.21. Do not infer support for those lines from a POC run or upgrade fit4j implicitly.
