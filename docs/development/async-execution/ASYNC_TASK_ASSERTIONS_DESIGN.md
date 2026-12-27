# Async task assertions and execution history

**Status** — Proposed.

This work follows the [simplification plan](ASYNC_EXECUTION_SIMPLIFICATION_PLAN.md).
These 17 steps describe a future API. The examples below are design targets.

```kotlin
async.assertSubmittedTaskCount(5)
async.assertCompletedTaskCount(4)
async.assertRejectedTaskCount(1)
val history = async.executionHistory()
```

## B1. Counting and waiting contracts

- [ ] B1.1. Count every registered submission attempt, including rejected and cancelled work.
  In one consistent snapshot, submitted equals pending plus completed plus cancelled plus rejected.
  Submitting, queued and running tasks are pending.
- [ ] B1.2. Define completion as physical exit from the submitted body, including exceptional exit.
  A cancellation request after worker entry leaves the task pending until exit. Use probe verification
  for business outcomes. Do not infer success from completion.
- [ ] B1.3. Decide waiting semantics before implementation. Start with immediate history, submission
  and rejection checks and a bounded wait for completed tasks. Specify overshoot, zero counts, nested
  submissions and timeout behavior. A count observed now cannot exclude future work.
  Reading history or checking a count must leave registration open.

## B2. Immutable public model

- [ ] B2.1. Define AsyncTaskState and its six observable states. Review whether the internal enum can
  be reused without exposing transition machinery.
- [ ] B2.2. Define immutable AsyncTaskInfo with a scope-local ID, executor name, submission method,
  state and cancellation request flag. Consider reusing AsyncThreadInfo for an optional worker.
  Exclude task bodies, futures, application exceptions and live threads.
- [ ] B2.3. Capture a consistent immutable snapshot in registration order. Verify that later worker
  transitions cannot change a previously returned list or its entries, including from Java.

## B3. History access

- [ ] B3.1. Add AsyncTestSupport.executionHistory() returning List<AsyncTaskInfo>. Avoid a wrapper
  unless a concrete need emerges. Verify empty and populated histories.
- [ ] B3.2. Restrict visibility to the active tracked execution. Test isolation, access during user
  teardown and exclusion of the private caller, unselected workers and manual decoration alone.
- [ ] B3.3. Fail clearly without an active tracked scope, including ordinary IT and disabled FIT tracking.
  Distinguish unavailable tracking from an active tracker with zero submissions.

## B4. Count assertions

- [ ] B4.1. Add assertSubmittedTaskCount(expected). Cover multiple workers, nested submissions,
  cancellations, rejections, zero and invalid negative counts.
- [ ] B4.2. Add assertCompletedTaskCount(expected) with the B1.3 contract. Exercise delayed completion,
  business failure, cancellation during execution, overshoot and timeout.
- [ ] B4.3. Add assertRejectedTaskCount(expected). Cover abort, caller-runs shutdown and successful
  inline execution under saturation. Inline execution counts as accepted work.
- [ ] B4.4. Evaluate optional pending and cancelled assertions against actual test cases.
  Keep the initial API small if history already covers those cases adequately.

## B5. Diagnostics and release preparation

- [ ] B5.1. Report the expected and observed counts with relevant task IDs, states, executors and
  worker names. Reuse existing timeout diagnostics and derive all counts from the same snapshot.
- [ ] B5.2. Finalize the unreleased async API before its first publication. Prefer the simplest
  Java and Kotlin signatures, including new abstract interface methods where appropriate.
  Async types, names and defaults may change together with in-repository implementations and examples.
  Do not add fallback methods, deprecations or adapters solely to preserve previous development snapshots.
  Preserve contracts shipped in earlier FIT4J releases. Review the API diff against the released baseline,
  update the candidate inventory and compatibility documentation, and retain the existing compatibility checks.
- [ ] B5.3. Compile and run Java and Kotlin consumers against the packaged candidate via Gradle and Maven.
  Verify custom support implementations against the final contract and keep mocking libraries test-only.

## B6. Examples and regression

- [ ] B6.1. Add PaymentNotificationTrackingFIT to the [async example](../../../examples/example-async/README.md).
  Keep its IT examples focused on shell verification. Update the guide, architecture, API inventory and
  compatibility documentation. Run tests, API checks, examples, external consumers and the full build checks.
