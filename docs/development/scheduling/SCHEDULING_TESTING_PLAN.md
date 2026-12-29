# Scheduling shell testing implementation plan

**Status** — S1 contract review in progress. The [experiments](FEASIBILITY.md)
are research evidence. No public scheduling behavior has been implemented.

Use the [first consumer test](SCHEDULING_TESTING_DESIGN.md#first-consumer-test) as the target
for S2–S5 with both registration paths. For each step, explain the behavior, write the smallest Kotlin or Java consumer test,
then implement only what makes it pass. Add focused regression tests for failure paths.
Keep Spring internals out of consumer assertions. Record test names and outcomes, review the
diff and commit only when requested. Keep each step independently reviewable.

For every public change, check the [API inventory](../../API_SURFACE.md) and
[compatibility contract](../../../COMPATIBILITY.md), compile Kotlin and Java usage, review
the intended API delta before updating the baseline and run `./gradlew apiCheck`.
Keep implementation types internal. Run focused tests before full verification.

## S1. Review the consumer contract

- [x] Default to controlling all eligible application schedulers (S1.1).
- [x] Use one `TaskScheduler` contract for declarative and programmatic scheduling.
- [ ] Define eligibility, explicit selection and empty discovery.
- [ ] Review the [lifecycle proposal](SCHEDULING_TESTING_DESIGN.md#proposed-lifecycle-for-review)
  with the dynamic registration example. Decide snapshot membership, stale handle behavior,
  future completion, cancellation and ownership across cached tests.
- [ ] Walk through the [proposed API](SCHEDULING_TESTING_DESIGN.md#proposed-public-surface)
  with Kotlin and Java callers. Decide how to represent
  absent metadata and what callers see on empty, ambiguous or unsupported selections.
- [ ] Agree on synchronous invocation, failure delivery, handle lifetime and the boundary
  between scheduling and async support. Record decisions in the design before adding types.
  Defer method selection to S7. No production code or API dump change in S1.

## S2. Opt in with `@EnableFit4jScheduling`

- [ ] Write an IT that injects `SchedulingTestSupport` with default discovery and explicit names.
  Verify missing beans and wrong types fail clearly. Ordinary IT and FIT contexts remain
  unchanged. Scheduling alone must not activate async support or application scheduling.
- [ ] Verify inheritance and context cache separation by scheduler selection. Follow existing
  context customizer and Boot conventions. Use a fixture without active jobs until S3.

## S3. Inspect registrations with `tasks()`

- [ ] Run the same lookup test against an annotated shell and a programmatic startup
  registration. Add a mixed fixture and prove each scheduling call appears exactly once.
- [ ] Assert that `tasks().single().schedulerName` identifies the selected scheduler.
  Verify an immutable snapshot, repeated annotations, disabled cron and two schedulers.
  Suppress zero-delay tasks on both eligible schedulers by default. With explicit selection,
  prove that the unselected scheduler still dispatches.
- [ ] Verify ordinary executor submissions with default, explicit and disabled async selection.
  Preserve concrete injection and avoid duplicate advice. Cover all six scheduling signatures
  in focused tests, using the [interception experiment](FEASIBILITY.md#selective-interception-experiment)
  for background.
- [ ] Register a one-shot task during an IT. Verify the application receives a pending
  future, a fresh snapshot includes the task and an earlier snapshot remains unchanged.
  Register the same runnable twice. Verify independent handles without holder entries.
  Cover wrapped runnables and registration during bean initialization.

### S3.1. Cancel and replace work through the application

- [ ] Cancel a pending task, inspect the next snapshot and verify cancellation through
  the returned future. Cover repeated cancellation and bounded waits. Schedule a replacement
  with the same runnable and a new start time. The original handle cannot affect it.
- [ ] Isolate dynamic registrations across consecutive IT executions in a cached context.
  Verify cleanup after test failure and context close. Do not use a no-op future as evidence.

## S4. Invoke a registered task with `runOnce()`

- [ ] Complete the first consumer test with a recording fake. Verify one call per request,
  repeated recurring calls, proxy invocation, original exception identity and rejection after context
  close. Use the test thread. No dedicated caller pool or mocking dependency.
- [ ] Verify one-shot completion, failure, stale invocation and the result of `Future.get`.
  Verify successful recurring work stays pending. Cover the agreed recurring failure,
  in-flight cancellation and delay semantics with bounded synchronization.
- [ ] Run a separate real-scheduler smoke test with the same shell outside controlled mode.
  Bound the wait, release held work in finally and verify teardown without timing thresholds.

## S5. Inspect one-shot and fixed schedules

- [ ] Assert `fixedDelay`, `fixedRate` and `initialDelay` for both registration paths.
  Verify `startTime` for explicit instants. Keep missing initial delay distinct from zero
  where the source exposes the distinction.
  Cover property placeholders, time units, explicit zero and absent values. Ensure a switch
  from delay to rate fails the consumer's assertion.

## S6. Evaluate cron schedules

- [ ] Repeat the calendar test with an annotated cron and a directly submitted `CronTrigger`.
  Assert `cron` and `nextExecutionAfter(instant)` at an exact boundary, across a weekend
  and through a daylight-saving transition. Verify scheduler and explicit trigger zones,
  exhausted triggers, non-cron misuse, unchanged trigger state and no processor calls.
  Keep the business clock independent.

- [ ] Cover a custom trigger and a trigger with no next execution. Check the agreed return
  value and snapshot membership without advancing a stateful trigger during lookup.

## S7. Decide whether to expose method selection

- [ ] Ensure method lookup remains optional. A lambda without a mapped method must still
  be discoverable and invocable through the common API.
- [ ] Start with two registrations on the same scheduler. Review Kotlin method references
  and Java bean and method names. Specify unknown, disabled, duplicate and repeatable cases.
- [ ] Check the [identity experiment](experiments/SchedulingIdentityTest.java) against standard
  Boot scheduling, existing processors and proxies. Expose selectors only if actual targets
  can be identified reliably without intrusive processor replacement. Otherwise retain
  scheduler-only lookup and document the limitation.

## S8. Verify FIT isolation

- [ ] Exercise trained and untrained HTTP calls through `runOnce()` without async support.
  Verify failed-call reporting across two tests sharing a context. Untouched startup registrations
  from either path survive reuse. Test-created registrations and invocation state do not.
- [ ] Cover a test cancelling startup work, late worker registrations and context closure.
  Verify the agreed isolation policy without resurrecting cancelled futures.

## S9. Compose with async execution

- [ ] Invoke a proxied shell with a held child on a selected executor. Verify explicit
  completion, exactly one child history entry, no registration entry and automatic
  finalization before cleanup. Cover `filterByExecutor`, a non-pool executor, both unchecked
  wait overloads and original causes. Repeat with tracking disabled using an application
  signal. Preserve ordinary IT behavior.

## S10. Verify consumers and document the limits

- [ ] **Shared API example.** Run one consumer test against both registration paths. Show
  cancellation and rescheduling through the application service.
- [ ] **Persistence example.** Add `examples/example-scheduling` with a fixed business clock,
  H2 and a transactional processor. Test the cutoff directly, then invoke the registered
  shell and read committed rows. Show that cadence changes leave eligibility unchanged.
  Keep examples independent of the sibling checkout.
- [ ] **External consumers.** Test Java getters and invocation, Kotlin usage and a Maven
  consumer against the published candidate. Verify that applications without scheduling need
  no new dependencies. Run `verifyExternalConsumers`, `verifyExamples` and `apiCheck`.
- [ ] **Documentation.** Update the user guide, architecture, API inventory and development
  index with supported configurations and runnable examples. Explain why a manual invocation
  cannot demonstrate timing or scheduler error handling. Verify links and snippets.
- [ ] **Release checks.** Repeat the [C4.3 procedure](../async-execution/ASYNC_TASK_SYNCHRONIZATION_SIMPLIFICATION_PLAN.md#c43-verification-results)
  on Java 17 and 25 with Docker. Compare against the actual pre-change baseline. Check the
  released API, artifact contents, metadata, documentation version and runtime SBOM. Count only
  active projects and explain failures, skips and intentional deltas.

## Follow-up decisions after S10

1. **Real-time execution policies.** Evaluate a bounded real-worker helper for fixed-rate catch-up,
   fixed-delay separation, concurrency and failure handling. Before supporting live FIT workers,
   prove per-invocation scope binding and stop new triggers before draining active work and async
   children. Never attach a refresh-time registration to the first FIT that uses the context.
2. **Distributed locking.** Run the [controlled overlap scenario](FEASIBILITY.md#composition-tests-still-needed) with two contexts before proposing a generic concurrency probe.
3. **Quartz.** Start with a standalone example for manual firing, job data overrides, non-concurrent
   jobs and JDBC recovery. Review optional dependencies, transaction isolation and misfire behavior
   before proposing any reusable API.
