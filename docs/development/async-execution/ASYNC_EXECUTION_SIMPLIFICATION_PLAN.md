# Async execution simplification

**Status** — Implemented.

This 16-step plan follows the [original implementation](ASYNC_EXECUTION_TESTING_DESIGN.md).
Keep the probe API usable from Kotlin and Java. Retain per-execution submission history for the
[synchronization and history proposal](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md). Add no new public types in this phase.

Complete one step at a time. Run focused tests, record decisions and keep each change independently reviewable.
For evaluation steps, retaining the existing code is a valid outcome when the alternative adds complexity.

## A1. Activation and configuration

- [x] A1.1. Limit automatic tracking and rejection policy adaptation to async-enabled FIT contexts.
  In an IT, keep probes, discovery, the original rejection handler and execution ID propagation even
  with tracking explicitly requested. Verify discard and caller-runs policies, disabled FIT tracking
  and manually opened scopes in [AsyncActivationTest](../../../src/test/kotlin/org/fit4j/async/AsyncActivationTest.kt).
  A manual scope inherits its Spring context's tracking setting. Only the FIT extension finalizes automatically.
- [x] A1.2. Remove the extension's direct lookup of the executor post-processor. Share the effective
  tracking setting and timeout without adding a lifecycle service. Verify disabled and custom support.
- [x] A1.3. Consolidate repeated binding, defaults and duration validation where useful.
  Keep early post-processor initialization safe and preserve property names and failure diagnostics.

## A2. Probe implementation

- [x] A2.1. Clarify private method names for single use, invocation and completion.
  Run the public probe and fire-and-forget tests.
- [x] A2.2. Preserve suppressed gate failures across synchronous exception translation.
  Test rejection, cancellation, interruption and domain failure identity through the public API where possible.
- [x] A2.3. Review thread snapshots, deadline calculations and timeout diagnostics.
  Keep the private Spring caller pool and the release gate. Retain one budget per verification.

## A3. Executor instrumentation

- [x] A3.1. Extract focused private methods for proxy creation, submission interception and task wrapping.
  Cover both task types and all three submission methods, including Spring async proxies.
- [x] A3.2. Simplify propagation without a record. Verify ID restoration after exceptions, MDC composition,
  and unselected workers. Keep manual decoration independent of tracking.
- [x] A3.3. Review caller-runs handling after A1. Verify saturation, silent shutdown rejection,
  nested inline work and restoration of the previous submission. Retain the per-executor thread-local
  because a decorator can submit another task before the outer submission reaches the pool.

## A4. Tracking and history

- [x] A4.1. Retain one ordered record per submission attempt until scope disposal. Verify isolation
  and avoid retaining application tasks, results, exceptions or thread objects in history.
- [x] A4.2. Simplify synchronized transitions while retaining submitting, queued, running, completed,
  cancelled and rejected states. Exercise fast starts and cancellation before and after worker entry.
- [x] A4.3. Compare per-record latches with tracker-level waiting. Keep the current latches unless
  shared coordination simplifies the code and preserves nested registration, deadlines and physical exit.
  Retained per-record latches with one deadline per finalization. See the [comparison](ASYNC_EXECUTION_TESTING_DESIGN.md#completion-coordination).

## A5. JUnit lifecycle and tests

- [x] A5.1. Simplify finalization control flow. Verify exactly-once failed-call checks, setup failure
  fallback, primary failure preservation and completion before user teardown, scope disposal and database cleanup.
- [x] A5.2. Remove duplicated state assertions across integration tests. Review the execution state's
  history accessor. Retain focused coverage of the transitions needed by future history snapshots.
  Removed the test-only forwarding property from the execution state. Tests that inspect records use the tracker directly.

## A6. Documentation and regression

- [x] A6.1. Reconcile the design, architecture, user guide, compatibility contract and API inventory.
  Describe IT and FIT differences, history lifetime and rejection policy requirements.
- [x] A6.2. Run the full test suite, API checks, examples, external consumers and Gradle check.
  Verify Java 17 and 25 and runtime dependency isolation before starting phase B.

### A6.2 verification results

Verified the 1.1.0-SNAPSHOT candidate at `96bfeeb` on 2026-12-27 with Docker available.

```bash
./gradlew clean check -PtestJavaVersion=17 --continue --no-configuration-cache
./gradlew clean releaseCheck -PtestJavaVersion=25 --continue --no-configuration-cache
```

Both builds passed. The examples and Gradle consumer builds were cleaned separately before
`releaseCheck` so their test tasks ran against the local candidate.

| Suite | Passed | Skipped | Failed |
|---|---:|---:|---:|
| FIT4J on Java 17 | 342 | 2 | 0 |
| FIT4J on Java 25 | 342 | 2 | 0 |
| 15 example projects | 29 | 0 | 0 |
| 4 Gradle consumer projects | 9 | 0 | 0 |
| Maven consumer | 2 | 0 | 0 |

Both FIT4J runs included all 89 async tests. The two skips in each run came from existing
`@Disabled` annotations on `TestContainersContextCustomizerWithAnnotationFIT` and
`HttpResponseJsonBuilderOrderingFIT`.

API compatibility, artifact contents, publication metadata, documentation version and runtime SBOM
checks passed. All 294 class files in the main JAR target Java 17. The JAR includes both async Spring
discovery entries. The runtime SBOM contains 154 components and excludes MockK and Mockito.
Gradle reported deprecated features that need review before upgrading to Gradle 10.
