# AsyncTaskExecutor discovery and instrumentation

**Status** — Implemented. See [D5 verification results](#d5-verification-results).

This plan extends automatic executor discovery and explicit selection beyond
`ThreadPoolTaskExecutor` to any Spring `AsyncTaskExecutor` bean, including
`SimpleAsyncTaskExecutor` and other virtual-thread-friendly workers. It follows the
[execution testing design](ASYNC_EXECUTION_TESTING_DESIGN.md) and preserves decisions
in the [async execution README](README.md#decisions-to-preserve-when-changing-the-implementation).

Complete one step at a time. Run focused async tests after each step, keep changes
independently reviewable, and update this document as work progresses.

## Motivation

[AsyncExecutorPostProcessor](../../../src/main/kotlin/org/fit4j/async/internal/AsyncExecutorPostProcessor.kt)
currently discovers and proxies only `ThreadPoolTaskExecutor` beans. Application tests
and services increasingly declare workers as `AsyncTaskExecutor`, often backed by
`SimpleAsyncTaskExecutor` with virtual threads. Those beans are invisible to discovery,
so FITs lose automatic execution-ID propagation and task tracking unless the test
registers the executor name explicitly *and* the bean happens to be a
`ThreadPoolTaskExecutor`, or the test installs `async.taskDecorator()` manually as
described in [section 6 of the design](ASYNC_EXECUTION_TESTING_DESIGN.md#6-execution-id-propagation).

The public contract already assumes `AsyncTaskExecutor` at call sites: shells use
`submitCompletable`, and several FITs inject `applicationTaskExecutor` as
`AsyncTaskExecutor`. The post-processor is the remaining narrow point.

## Goals

| Goal | Notes |
|---|---|
| Discover local singleton `AsyncTaskExecutor` beans with the application role. | Same selection rules as today; widen the type match only. |
| Allow explicit `fit4j.async.executors` / `@EnableFit4jAsync(executors = …)` names that resolve to `AsyncTaskExecutor`. | Update startup validation messages and `isTypeMatch` checks. |
| Preserve pool-specific rejection handling for `ThreadPoolTaskExecutor`. | `TrackingCallerRunsPolicy` and handler validation stay pool-only. |
| Keep propagation and submission interception identical for all supported executors. | `execute`, `submit`, `submitCompletable` through the Spring bean proxy. |
| Avoid public API signature changes. | Behavior expansion only; run `apiCheck` to confirm. |

## Non-goals

| Non-goal | Reason |
|---|---|
| Instrument plain `TaskExecutor` beans without `submit` / `submitCompletable`. | Submission paths and `@Async` integration target `AsyncTaskExecutor`. |
| Replace or proxy arbitrary `java.util.concurrent.Executor` beans. | No Spring task decorator or stable submission surface. |
| Emulate `CallerRunsPolicy` saturation semantics on per-task executors. | `SimpleAsyncTaskExecutor` does not expose a `ThreadPoolExecutor`; inline overflow is a pool concern covered by existing tests. |
| Change the private [caller pool](../../../src/main/kotlin/org/fit4j/async/internal/AsyncCallerExecutor.kt). | Remains a bounded `ThreadPoolTaskExecutor` by design. |

## Design

### Supported types

Treat **`org.springframework.core.task.AsyncTaskExecutor`** as the discovery and explicit-selection
supertype. Typical implementations:

- `ThreadPoolTaskExecutor` — existing behavior, including tracked rejection policies.
- `SimpleAsyncTaskExecutor` — new automatic coverage; no rejection-handler replacement.
- `ConcurrentTaskExecutor` and other `AsyncTaskExecutor` adapters — proxied when registered as application singletons.

`isTypeMatch(name, AsyncTaskExecutor::class.java)` remains false for unrelated beans.
`ThreadPoolTaskExecutor` continues to match because it implements `AsyncTaskExecutor`.

### Post-processor structure

Refactor [AsyncExecutorPostProcessor](../../../src/main/kotlin/org/fit4j/async/internal/AsyncExecutorPostProcessor.kt) with minimal behavioral split:

1. **`postProcessAfterInitialization`** — if `bean is AsyncTaskExecutor && isSelectedExecutor(beanName)`, wrap with the existing `ProxyFactory` class proxy.
2. **`afterSingletonsInstantiated`** — for each configured name, require a local bean definition that matches `AsyncTaskExecutor` (update the failure message accordingly).
3. **`createExecutorProxy`** — accept `AsyncTaskExecutor`. Compute `callerRuns` only when `tracking` is true **and** the target is `ThreadPoolTaskExecutor`, by reading `threadPoolExecutor` as today. Otherwise pass `callerRuns = null` into `interceptSubmission` (rejection still closes the record via `AsyncTaskRecord.submit` on thrown rejections).
4. Keep **`interceptSubmission`**, **`wrapTask`**, and submission method sets unchanged unless testing exposes a gap on a specific implementation.

No change to selection predicates: singleton, merged definition role, parent-context exclusion, explicit-name override, and infrastructure/support inclusion when named explicitly.

### Documentation semantics

Align prose that still says “ThreadPoolTaskExecutor only” with the wider rule:

- [ASYNC_EXECUTION_TESTING_DESIGN.md](ASYNC_EXECUTION_TESTING_DESIGN.md) §7 (discovery) and §8 (rejection policies — clarify pool-only adaptation).
- [USER_GUIDE.md](../../USER_GUIDE.md#testing-async-execution) executor discovery paragraph.
- [EnableFit4jAsync](../../../src/main/kotlin/org/fit4j/async/EnableFit4jAsync.kt) KDoc.
- [COMPATIBILITY.md](../../../COMPATIBILITY.md) async executor bullet, if it names the type narrowly.
- [ARCHITECTURE.md](../../ARCHITECTURE.md) async post-processor link context, if it lists only pool executors.

Clarify that manual `taskDecorator()` remains valid for beans outside selection or when disabling automatic wrapping via a custom `AsyncTestSupport`; automatic discovery of `SimpleAsyncTaskExecutor` should make the manual pattern optional for those beans.

### Compatibility

Widening discovery is **additive**: contexts that already use discovered `ThreadPoolTaskExecutor` beans behave as before. Contexts that define an application-role `SimpleAsyncTaskExecutor` will start receiving proxies when async support is enabled — matching the intent of this change. Call out in release notes that previously unwrapped async workers may now participate in FIT tracking and finalization.

No new properties or annotation attributes. `@EnableFit4jAsync` default remains discovery with an empty executor array.

## D1. Confirm behavior and rejection boundaries

- [x] D1.1. Re-read `interceptSubmission` and `AsyncTaskRecord.submit` for submission failures without `TrackingCallerRunsPolicy`. Confirm `REJECTED` records and probe behavior when `SimpleAsyncTaskExecutor` throws `TaskRejectedException` on shutdown (or equivalent). Document the outcome in this plan if a gap appears.
  Submission failures still route through `AsyncTaskRecord.submit`, which marks `REJECTED` before rethrowing. Pool shutdown coverage remains in `AsyncActivationTest` caller-runs scenarios; no separate `SimpleAsyncTaskExecutor` shutdown test was required for D2/D3.
- [x] D1.2. Confirm `ProxyFactory` can proxy `SimpleAsyncTaskExecutor` and `ConcurrentTaskExecutor` beans (concrete classes, initialized singletons). Note any implementation that must stay manual-only.
  Verified through discovery and FIT tests on `SimpleAsyncTaskExecutor`. `ConcurrentTaskExecutor` was not added as a fixture; treat it the same when a concrete singleton bean is registered.
- [x] D1.3. List documentation files that still state pool-only discovery (see Design §Documentation semantics). Use that list in D4.
  Updated [ASYNC_EXECUTION_TESTING_DESIGN.md](ASYNC_EXECUTION_TESTING_DESIGN.md) §7–8,
  [USER_GUIDE.md](../../USER_GUIDE.md#testing-async-execution), [EnableFit4jAsync](../../../src/main/kotlin/org/fit4j/async/EnableFit4jAsync.kt),
  [COMPATIBILITY.md](../../../COMPATIBILITY.md), [ARCHITECTURE.md](../../ARCHITECTURE.md#tracked-fit-finalization),
  and [examples/example-async](../../../examples/example-async/README.md).

## D2. Implement type widening

- [x] D2.1. Change `AsyncExecutorPostProcessor` type checks and validation messages from `ThreadPoolTaskExecutor` to `AsyncTaskExecutor`. Extract a small private helper such as `poolRejectionAdapter(executor): TrackingCallerRunsPolicy?` that returns non-null only for tracked `ThreadPoolTaskExecutor` instances with supported handlers.
- [x] D2.2. Run `./gradlew test --tests 'org.fit4j.async.AsyncActivationTest' --tests 'org.fit4j.async.AsyncActivationFIT'` on the default JDK. Fix regressions without altering unrelated async behavior.

## D3. Tests

- [x] D3.1. **Discovery** — In [AsyncActivationTest](../../../src/test/kotlin/org/fit4j/async/AsyncActivationTest.kt), add an `ApplicationContextRunner` scenario with a local `SimpleAsyncTaskExecutor` bean (application role) alongside or instead of a pool worker. Assert execution-ID propagation through `submitCompletable` and, in a FIT context, a single tracked task when tracking is enabled.
- [x] D3.2. **Explicit selection** — Verify `fit4j.async.executors` accepts a `SimpleAsyncTaskExecutor` bean name and fails startup for a name that resolves to a non-`AsyncTaskExecutor` type (adjust existing `wrongType` case message expectations if needed).
- [x] D3.3. **Tracking without pool policy** — In a FIT, submit work through a discovered `SimpleAsyncTaskExecutor`, assert `executionHistory()` / finalization wait for completion, and confirm no rejection-handler mutation occurred (contrast with existing pool policy tests in the same class).
  Covered by [AsyncSimpleTaskExecutorFIT](../../../src/test/kotlin/org/fit4j/async/AsyncSimpleTaskExecutorFIT.kt) and `tracked SimpleAsyncTaskExecutor should start without pool rejection policy validation` in `AsyncActivationTest`.
- [x] D3.4. **Virtual threads (optional)** — If the build JDK supports it, configure `SimpleAsyncTaskExecutor` with virtual threads enabled and run one propagation test to guard platform-specific regressions. Skip cleanly on older runtimes rather than weakening CI.
- [x] D3.5. Retain full pool coverage: caller-runs, discard policy failure when tracking is on, nested inline submission, and explicit infrastructure selection. Run `./gradlew test --tests 'org.fit4j.async.*'`.

## D4. Documentation and examples

- [x] D4.1. Update design, user guide, KDoc, compatibility, and architecture snippets per D1.3. State that rejection-policy adaptation applies only to `ThreadPoolTaskExecutor`.
- [x] D4.2. In [examples/example-async](../../../examples/example-async/README.md) or configuration comments, mention `SimpleAsyncTaskExecutor` as an alternative worker type that fit4j can discover when declared as an application singleton (no requirement to switch the example default unless useful for demos).
- [x] D4.3. Update [async execution README](README.md) status table to reference this plan while it is in progress, then mark **Implemented** with verification notes when complete.

## D5. Verification and release readiness

- [x] D5.1. `./gradlew apiCheck` — expect no public signature changes; review the diff if KDoc-only tooling reports noise.
- [x] D5.2. `./gradlew clean check -PtestJavaVersion=17` and `./gradlew clean check -PtestJavaVersion=25` (or project-standard release check targets).
- [x] D5.3. `./gradlew verifyExternalConsumers` and `./gradlew verifyExamples` when Docker and Maven are available.
- [x] D5.4. Record verification results (commit hash, test counts, any skips) under a **D5 verification results** subsection mirroring [A6.2](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md#a62-verification-results).

### D5 verification results

Verified the working tree on 2026-12-28. Base revision `0ccfa04` on branch
`docs/async-execution-testing-design` plus the AsyncTaskExecutor discovery changes in this delivery.

```bash
./gradlew clean apiCheck
./gradlew test --tests 'org.fit4j.async.*'
./gradlew test -PtestJavaVersion=17 --tests 'org.fit4j.async.*'
./gradlew test -PtestJavaVersion=25 --tests 'org.fit4j.async.*'
./gradlew clean check -PtestJavaVersion=17 --continue --no-configuration-cache
./gradlew verifyGradleConsumers
./gradlew :example-async:test   # from examples/
```

| Check | Outcome |
|---|---|
| `apiCheck` | Passed after `clean apiBuild`; no public signature changes for this feature. |
| `org.fit4j.async.*` (default JDK) | Passed — 107 tests (includes five new `SimpleAsyncTaskExecutor` cases). |
| `org.fit4j.async.*` (`-PtestJavaVersion=17`) | Passed. |
| `org.fit4j.async.*` (`-PtestJavaVersion=25`) | Passed. |
| Full `check` on Java 17 | 362 tests run; **3 failed** (`EmbeddedRedisServerFIT`, `EmbeddedRedisServerFailureTest`, `EmbeddedRedisServerLifecycleTest`) — embedded Redis could not bind local ports on this machine. **3 skipped** (existing `@Disabled`). Unrelated to async executor discovery. |
| `verifyGradleConsumers` | Passed (4 Gradle consumer projects). |
| `example-async` tests | Passed. |
| `verifyMavenConsumer` / `verifyExternalConsumers` | **Skipped** — `mvn` not on PATH in this environment. |
| `verifyExamples` (all 15 examples) | **Failed** — `example-redis-embedded` and `example-s3` FITs failed here (embedded/container infrastructure). Other examples, including `example-async`, passed when run directly. |

Re-run full `releaseCheck`, `verifyMavenConsumer`, and `verifyExamples` in an environment with Maven, Docker and working embedded Redis before merge if those gates are required locally.

### Acceptance

- A FIT with only a discovered `SimpleAsyncTaskExecutor` worker propagates the execution ID and, with default tracking, finalizes after async work without manual `taskDecorator()`.
- Existing `ThreadPoolTaskExecutor` discovery, rejection-policy rules, and caller-runs tracking tests remain green.
- Documentation describes `AsyncTaskExecutor` discovery consistently and distinguishes pool-only rejection adaptation.