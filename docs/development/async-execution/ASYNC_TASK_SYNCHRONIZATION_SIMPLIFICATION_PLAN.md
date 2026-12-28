# C plan — Simplify async task synchronization and history

**Status** — In progress. C4.2 complete. C4.3 is next.

The [B plan](ASYNC_TASK_SYNCHRONIZATION_PLAN.md#b72-verification-results) established the
regression baseline at `af28b3d`. This review follows the completed B plan at `fd7c661`.
Keep the [public contracts](ASYNC_TASK_SYNCHRONIZATION_DESIGN.md) and the separation between
the Business Core and Execution Shell. Focus on readable, deterministic tests and small changes
to the code that owns each behavior.

Preserve both wait overloads, immutable history, the five public states and the distinction between
explicit waits and automatic finalization. Keep internal submission details private. Avoid new
public types, count assertions, clocks or progress counters solely to simplify tests.

Work through these 12 steps separately. Run focused tests and record the outcome for each step.
When removing a test, identify where its relevant behavior remains covered. Use bounded waits
and controlled workers. Commit only when requested.

## C1. Test the public API

- [x] C1.1. Move the five wait and history tests from
  [AsyncActivationFIT](../../../src/test/kotlin/org/fit4j/async/AsyncActivationFIT.kt) to
  [AsyncTestSupportFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTestSupportFIT.kt). Keep property-based discovery and probe creation in the activation suite.
  Preserve test bodies, names and Spring configuration. Run both classes and the async suite.
  All seven tests passed in the focused run, followed by all 103 async tests. The original
  test bodies are unchanged. Two tests remain in AsyncActivationFIT and five moved to AsyncTestSupportFIT.
- [x] C1.2. Replace the repeated-wait test's SQL setup and cleanup with a test-local observable
  result. Keep assertions after both waits and verify retained history. Preserve the
  [persisted example](../../../examples/example-async/README.md). Review the short override
  probe test for distinct coverage before removing or merging it.
  The test now checks notifications and history after each wait. The probe test remains because
  it alone verifies that a wait override leaves the next default probe usable. All five
  AsyncTestSupportFIT tests and all 103 async tests passed.
- [x] C1.3. Prefer `awaitCompletion()` and `executionHistory()` in FITs for observable behavior.
  Keep direct tracker access where tests need internal submission states, method names,
  registration closure or manually managed scopes. Verify cancellation and scope isolation.
  Four FIT classes now use public waits or history for observable behavior. AsyncTaskTrackingFIT
  retains direct access for submission methods, the queued state, manual record registration and
  finalization. All 39 focused tests and all 103 async tests passed.

## C2. Simplify concurrency tests

- [x] C2.1. Remove the mocked record budget test in
  [AsyncTaskTrackingFIT](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTrackingFIT.kt).
  Assess remaining coverage of one deadline across nested work. If needed, add a focused tracker
  test without asserting exact elapsed times or introducing a production clock abstraction.
  Removed the mock-based comparison of parent and child budgets. AsyncTaskTrackingFIT and
  AsyncFinalizationFIT cover nested work. AsyncTaskTimeoutFIT covers timeout handling and overrides.
  These tests do not directly detect a deadline reset per child. Code review confirmed that
  AsyncTaskTracker computes one deadline before the loop. No timing-sensitive replacement was added.
  All 28 focused tests and all 102 remaining async tests passed.
- [x] C2.2. Replace manual waiter threads and `Thread.State.TIMED_WAITING` polling with controlled
  submissions and observable outcomes. Preserve coverage of a child registered during a wait,
  later submissions and atomic finalization. Run the affected tests repeatedly.
  The explicit wait test holds the child until timeout, verifies that only the child remains
  outstanding, then releases it and retries. The parent is released immediately before the wait.
  Scheduling can place registration on either side of the first tracker read. The test checks the
  observable outcome without inspecting the waiting thread. Separate tests cover later submissions
  and finalization closure. All 17 tracking and finalization tests passed in three consecutive runs.
  All 102 async tests passed.
- [x] C2.3. Consolidate overlapping [timeout tests](../../../src/test/kotlin/org/fit4j/async/AsyncTaskTimeoutFIT.kt).
  Verify that timed-out work continues. Check diagnostic fields independently of formatting while
  retaining task identity, cancellation, primary failure and exactly-once verification coverage.
  The override test now also verifies that the task stays pending and returns its result after
  release. Diagnostic checks allow fields to appear in any order within each task line.
  All five AsyncTaskTimeoutFIT tests and all 101 async tests passed.

## C3. Review production code

- [x] C3.1. Simplify duplicate registration closure in
  [AsyncTaskTracker](../../../src/main/kotlin/org/fit4j/async/internal/AsyncTaskTracker.kt).
  Keep the successful final empty check and closure under the same lock. Close on finalization
  failure before diagnostics. Explicit waits must leave registration open on every path.
  Successful finalization closes registration once under the final empty check's lock. Timeout
  and exceptional exits close registration only for finalization. Interrupted waits restore the
  interrupt flag. All 27 focused FIT tests, all 101 async tests and `apiCheck` passed.
- [x] C3.2. Clarify `REJECTED` for a submission that fails before task entry, including a throwing
  application task decorator. Verify propagation of the original exception and distinguish inline
  task failure after entry. Keep the five public states and align KDoc and user documentation.
  `AsyncContextFIT` verifies that the original exception propagates, a failed decoration records
  no worker and an inline failure records the caller as the worker. Existing runtime behavior
  already matched this contract. All 43 focused tests, all 102 async tests and `apiCheck` passed.
- [x] C3.3. Review `withTracking` and the internal pending-state mapping. Change them only if this
  improves readability without duplicating scope checks or collapsing distinct internal states.
  Record any decision to retain the current design. Run async tests and `apiCheck`.
  Retained `withTracking` to share execution and tracking checks across both waits and history.
  `SUBMITTING` and `QUEUED` still map to `WAITING` but differ in how rejection and cancellation
  resolve them. The private `isPending` check now lists all internal states so the compiler
  requires an explicit decision for each new state. All 102 async tests and `apiCheck` passed.

## C4. Verify consumers and documentation

- [x] C4.1. Reduce forwarding boilerplate in the Java consumer. Retain Java checked exceptions,
  getter and list immutability checks and one custom Kotlin implementation. Verify the packaged
  candidate with Gradle and Maven using `verifyExternalConsumers`.
  The Java test now calls the injected support directly for both waits and checks immutable
  snapshots. The Kotlin consumer still covers a custom implementation through delegation.
  All 102 async, 4 API, 12 Gradle consumer and 3 Maven consumer tests passed, along with
  `apiCheck` and `verifyArtifactContents`.
- [x] C4.2. Consolidate overlapping explanations of waiting, history and finalization in the
  [user guide](../../USER_GUIDE.md#testing-async-execution). Update development notes and check
  links against the current tests and examples.
  The guide groups explicit waits with delivery assertions, snapshots with routing and automatic
  waits with cleanup. Checked the example snippets, source references and section anchors.
- [ ] C4.3. Repeat the [B7.2 procedure](ASYNC_TASK_SYNCHRONIZATION_PLAN.md#b72-verification-results)
  on Java 17 and 25. Check examples, external consumers, API and artifact compatibility, publication
  metadata and runtime SBOM. Explain test count changes, failures and skips. Update feature status.
