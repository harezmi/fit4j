# Async Task Synchronization & Execution History API implementation plan

**Status** — Implemented. All 17 steps are complete. See the [verification results](#b72-verification-results).

This plan follows the [completed simplification](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md).
The [design](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md) describes the contracts for explicit waits
and immutable execution history.

## B1. Confirm the contracts

- [x] B1.1. Review the explicit wait boundary against fire-and-forget, nested work and two successive
  operations. Specify timeout and interruption exceptions for Kotlin and Java callers, including whether
  Java needs checked exception declarations. Confirm that a failed wait leaves registration open.
  See the [wait contract](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md#explicit-waiting-and-automatic-finalization)
  and [exception declarations](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md#wait-failures-in-kotlin-and-java).
  Verification on JDK 25 passed all 89 existing async tests. These cover current behavior.
  B2 and B3 will test the new wait semantics and public overloads.
- [x] B1.2. Confirm scope eligibility, empty history, teardown access and the snapshot consistency
  guarantee. Review the five public states, cancellation flag, worker identity and scope-local IDs.
  Keep dedicated count assertions outside this delivery.
  See the [history contract](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md#execution-history).
  All 89 existing async tests passed on JDK 25. B4 and B5 will exercise the public model and
  snapshot guarantees once implemented.

## B2. Separate waiting from finalization

- [x] B2.1. Review [AsyncTaskTracker](../../../src/main/kotlin/org/fit4j/async/internal/AsyncTaskTracker.kt).
  Share the existing deadline and per-record waits. Separate observation from closing registration on
  success, timeout and interruption. Keep timeout diagnostics free of registration changes.
  All 89 async tests passed on JDK 25. A temporary tracker check also verified registration after
  success, timeout and interruption, interrupt restoration, retry and final closure.
- [x] B2.2. Test registration before and after the empty observation, a parent registering a child,
  and a second wait after new work. Keep finalization's atomic close and exactly-once verification.
  Two new AsyncTaskTrackingFIT tests cover a child registered during an explicit wait and a new
  submission after a successful wait. All 91 async tests passed on JDK 25, including the existing
  finalization and verification checks.
- [x] B2.3. Verify physical exit after running cancellation, queued cancellation, rejection, worker failure,
  interrupted waiting and timeout followed by recovery. Confirm that only finalization closes registration.
  Retain [lifecycle coverage](../../../src/test/kotlin/org/fit4j/async/AsyncFinalizationFIT.kt).
  AsyncTaskTrackingFIT now verifies explicit waits across cancellation, rejection and worker failure.
  Both timeout and interruption allow new submissions and a successful retry. All 92 async tests
  passed on JDK 25, including AsyncFinalizationFIT.

## B3. Expose explicit waits

- [x] B3.1. Add `AsyncTestSupport.awaitCompletion()` for the current tracked FIT scope. Use the configured
  tracking budget. Verify immediate return for zero tasks and actionable errors for inaccessible tracking.
  On JDK 25, 95 async tests and four API tests passed. The reviewed API baseline adds only
  `awaitCompletion()`. Java bytecode declares both checked exceptions and `apiCheck` passed.
- [x] B3.2. Add `awaitCompletion(Duration)`. Test positive values, zero, negative and overflow cases.
  Verify one budget across nested work and no change to later waits, probe settings or finalization.
  On JDK 25, 99 async tests and four API tests passed. The reviewed baseline adds only the duration
  overload. Both Java signatures declare the checked exceptions and `apiCheck` passed.
- [x] B3.3. Exercise repeated waits through the public API in a FIT. Assert a visible business effect
  after each wait. Confirm that a later submission is accepted and failed external calls remain available
  to the normal JUnit callbacks.
  AsyncActivationFIT reads the persisted payment status after each overload. AsyncHttpFIT confirms
  that an explicit wait leaves an untrained request for JUnit verification. All 100 async tests
  passed on JDK 25.

## B4. Define immutable history entries

- [x] B4.1. Add `AsyncTaskState` and `AsyncTaskInfo` with the [state mapping](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md#execution-history).
  Reuse `AsyncThreadInfo`. Keep executor submission methods internal.
  Java and Kotlin compilation fixtures exercise the model. A temporary check verified all six
  internal state mappings. On JDK 25, 100 async tests, four API tests and `apiCheck` passed.
  The reviewed baseline adds only the two task types.
- [x] B4.2. Capture worker identity and cancellation consistently at record level. Verify stable task
  numbers, inline completion, rejection, cancellation before entry and cancellation followed by exit.
  Keep application objects and live threads out of retained history.
  AsyncTaskTrackingFIT and AsyncActivationTest now verify record snapshots for cancellation,
  rejection and inline execution. On JDK 25, 100 async tests, four API tests and `apiCheck` passed.

## B5. Expose execution history

- [x] B5.1. Add `executionHistory()` with the same scope checks as explicit waiting. Verify immediate,
  ordered reads across selected executors and immutable snapshots before and after task completion.
  AsyncContextFIT verifies snapshots across two selected executors. Activation tests cover
  unavailable tracking and missing scopes. On JDK 25, 101 async tests, four API tests and
  `apiCheck` passed. The reviewed baseline adds only `executionHistory()`.
- [x] B5.2. Verify history survives repeated waits and remains readable in user teardown. Check isolation
  across scopes and late completions. Exclude the private caller, unselected workers, native pool calls
  and manually decorated tasks outside selected proxies.
  FITs verify retained entries after both waits, reads in user teardown, isolation from a late
  worker and the distinction between context propagation and tracking. All 102 async tests passed
  on JDK 25.

## B6. Diagnostics and compatibility

- [x] B6.1. Reuse pending-task diagnostics. Match task numbers to history and cover worker names,
  cancellation requests, missing scopes and disabled tracking. Verify that an explicit timeout cannot
  consume the original failure or prevent finalization.
  AsyncTaskTimeoutFIT matches both timeout paths against history and verifies primary and suppressed
  failures. Activation tests check guidance for both wait overloads and history access.
  All 103 async tests passed on JDK 25.
- [x] B6.2. Review the [API inventory](../../API_SURFACE.md) and [compatibility contract](../../../COMPATIBILITY.md).
  Before the first async release, revise signatures and in-repository implementations together. Avoid
  adapters solely for old development snapshots. Preserve released contracts. Review the API diff,
  update the candidate baseline deliberately and run `apiCheck`.
  The generated API matches the reviewed candidate baseline. All 144 type declarations from
  `v1.0.0` are unchanged. The eight additions are in `org.fit4j.async`. Relative to A6.2, the
  candidate adds two task types and three abstract methods on the unreleased `AsyncTestSupport`.
  The default implementation covers all three. No compatibility adapter was added.
  Java and Kotlin compilation fixtures cover both waits and typed history. JVM inspection confirmed
  both checked exceptions on each wait. On Java 17 and 25, all 103 async tests and four API tests
  passed on each runtime. The build also passed `apiCheck`.
- [x] B6.3. Compile and execute Java and Kotlin consumers against the packaged candidate through
  Gradle and Maven. Cover both wait overloads, Java list immutability, history getters and custom
  support implementations. Check runtime dependency isolation.
  The isolated candidate passed 11 tests across four Gradle projects and three Maven tests.
  Java forwarding and Kotlin delegation cover custom support. All 103 async and four API tests
  passed on JDK 25. API, artifact, publication metadata and runtime SBOM checks passed.
  The 154 runtime components include neither MockK nor Mockito.

## B7. Example, documentation and regression

- [x] B7.1. Add a payment notification FIT to the [async example](../../../examples/example-async/README.md).
  Wait for fire-and-forget work and verify a persisted business effect. Demonstrate history separately
  for a routing requirement. Keep the existing IT shell examples. Update the guide, architecture,
  example README and API documentation to match implemented behavior.
  PaymentNotificationFIT checks the H2 delivery row and dedicated executor routing in separate tests.
  A clean example build against the candidate passed both FITs and all six existing ITs.
  On JDK 25, 103 async tests, four API tests and `apiCheck` passed.
- [x] B7.2. Run the full Java 17 and 25 checks, examples, external consumers and runtime SBOM checks
  using the [A6.2 procedure](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md#a62-verification-results).
  Record failures and skips, verify documentation links and update the feature status.

## B7.2 verification results

Verified the `1.1.0-SNAPSHOT` candidate at `af28b3d` on 2026-12-28 with Docker available.

```bash
./gradlew clean check -PtestJavaVersion=17 --continue --no-configuration-cache
./gradlew clean releaseCheck -PtestJavaVersion=25 --continue --no-configuration-cache
```

Both builds passed. The examples and Gradle consumer builds were cleaned separately before
`releaseCheck` to exercise the locally published candidate.

| Suite | Passed | Skipped | Failed |
|---|---:|---:|---:|
| FIT4J on Java 17 | 356 | 2 | 0 |
| FIT4J on Java 25 | 356 | 2 | 0 |
| 15 example projects | 31 | 0 | 0 |
| 4 Gradle consumer projects | 11 | 0 | 0 |
| Maven consumer | 3 | 0 | 0 |

Both FIT4J runs passed all 103 async tests. Existing `@Disabled` annotations on
`TestContainersContextCustomizerWithAnnotationFIT` and `HttpResponseJsonBuilderOrderingFIT`
account for both skips on each runtime.

The generated API retains all 144 declarations from the `v1.0.0` baseline and adds eight async types.
API, artifact contents, publication metadata, documentation version and runtime SBOM checks passed.
All 297 class files in the main JAR target Java 17. The JAR includes the async context customizer
and auto-configuration discovery entries. The 154 runtime components exclude MockK and Mockito.
Gradle reported deprecated features that need review before upgrading to Gradle 10.
