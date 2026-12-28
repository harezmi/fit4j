# Async execution testing

The Business Core owns payment processing in the [example](../../../examples/example-async/README.md).
The Execution Shell decides how to submit that work and deliver its result. FIT4J tests the shell by
holding a controlled core while checking that the caller returns on a separate thread.

## Development status

| Document | Status | Where to start |
|---|---|---|
| [Execution testing design](ASYNC_EXECUTION_TESTING_DESIGN.md) | Implemented | The original 24 steps explain the probe, executor selection and FIT lifecycle. |
| [Simplification plan](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md) | Implemented | All 16 steps are complete. See the [regression and compatibility results](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md#a62-verification-results). |
| [Task synchronization and history](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md) | Implemented | Both wait overloads and immutable execution history are available. |
| [B implementation plan](ASYNC_TASK_SYNCHRONIZATION_PLAN.md) | Implemented | All 17 steps are complete. See the [regression and compatibility results](ASYNC_TASK_SYNCHRONIZATION_PLAN.md#b72-verification-results). |
| [C simplification plan](ASYNC_TASK_SYNCHRONIZATION_SIMPLIFICATION_PLAN.md) | Implemented | All 12 steps are complete. See the [regression and compatibility results](ASYNC_TASK_SYNCHRONIZATION_SIMPLIFICATION_PLAN.md#c43-verification-results). |
| [D AsyncTaskExecutor discovery](ASYNC_TASK_EXECUTOR_DISCOVERY_PLAN.md) | Implemented | AsyncTaskExecutor discovery, tests and docs. See [D5 verification results](ASYNC_TASK_EXECUTOR_DISCOVERY_PLAN.md#d5-verification-results). |

The [API inventory](../../API_SURFACE.md#async-execution-testing) describes the current development build.
Tracked FITs support explicit waits, execution history and automatic finalization. See the [user guide](../../USER_GUIDE.md#testing-async-execution)
for supported usage and the [architecture diagrams](../../ARCHITECTURE.md#async-probe-coordination) for thread coordination.

## Decisions to preserve when changing the implementation

| Decision | Reason |
|---|---|
| Keep the [caller pool](../../../src/main/kotlin/org/fit4j/async/internal/AsyncCallerExecutor.kt) separate from application workers. | The test thread must be able to release the core and report a blocked caller even if the shell calls `join()`. |
| Keep [probe verification](../../../src/main/kotlin/org/fit4j/async/internal/DefaultAsyncProbe.kt) independent of a mocking library. | Fakes and mocks can both control the core. The probe checks execution while the test owns business assertions. |
| Propagate the execution ID on selected workers independently of tracking. | Workers need the originating scope to resolve stubs. An IT can propagate a manual scope without changing rejection handlers. |
| Enable automatic tracking only in FIT contexts. | The [JUnit extension](../../../src/main/kotlin/org/fit4j/context/Fit4JTestExtension.kt) waits before failed-call checks and cleanup. Ordinary IT tests have no such finalization step. |
| Keep the [caller-runs adapter](../../../src/main/kotlin/org/fit4j/async/internal/TrackingCallerRunsPolicy.kt) for tracked pools. | Saturation can run work inline. Shutdown can silently discard it and leave a pending record unless rejection is observed. |
| Retain ordered records per scope and [signal completion per record](ASYNC_EXECUTION_TESTING_DESIGN.md#completion-coordination). | A cancelled future can still have a running body. Waiting for physical exit protects cleanup and keeps child registration independent of worker completion. |

## Tests to consult

- [AsyncProbeTest](../../../src/test/kotlin/org/fit4j/async/AsyncProbeTest.kt) covers early completion, blocking callers, failure identity and timeouts.
- [AsyncActivationTest](../../../src/test/kotlin/org/fit4j/async/AsyncActivationTest.kt) covers executor discovery, activation and rejection policies.
- [AsyncSimpleTaskExecutorFIT](../../../src/test/kotlin/org/fit4j/async/AsyncSimpleTaskExecutorFIT.kt) covers propagation, history and explicit waits on a `SimpleAsyncTaskExecutor` worker.
- [AsyncTestSupportFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTestSupportFIT.kt) covers explicit waits, timeouts and history through the public API.
- [AsyncContextFIT](../../../src/test/kotlin/org/fit4j/async/AsyncContextFIT.kt) distinguishes decorator rejection from inline failure and checks snapshot ordering across executors.
- [AsyncTaskTimeoutFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTimeoutFIT.kt) checks independent wait budgets and suppressed finalization failures.
- [PaymentNotificationFIT](../../../examples/example-async/src/test/kotlin/org/fit4j/examples/async/PaymentNotificationFIT.kt) supplies the delivery and routing snippets in the [user guide](../../USER_GUIDE.md#verify-a-fire-and-forget-result-in-a-fit).
- [AsyncScopeIsolationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncScopeIsolationFIT.kt) checks worker reuse and late completion across scopes.
- [AsyncTaskTrackingFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTrackingFIT.kt) covers cancellation, nested submissions and registration closure.
- [AsyncFinalizationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncFinalizationFIT.kt) checks scope disposal and database cleanup order.

Run the focused suite from the repository root with `./gradlew test --tests 'org.fit4j.async.*' apiCheck`.
