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
- [x] Agree on [S1.2 discovery and lookup](SCHEDULING_TESTING_DESIGN.md#s12-decision--discovery-and-lookup).
  `tasks()` returns an immutable `ScheduledTasks` list snapshot. `filterByScheduler(name)`
  returns a filtered `ScheduledTasks` snapshot.
- [x] Separate [registration and schedule metadata](SCHEDULING_TESTING_DESIGN.md#s13-decision--separate-registration-and-schedule)
  in S1.3. Keep scheduler identity and execution on `ScheduledTaskHandle`. Expose timing
  through `task.schedule` and its one-shot, fixed-delay, fixed-rate, cron and trigger variants.
- [ ] Review sealed hierarchy evolution, exhaustive Kotlin `when` expressions, Java usage
  and generated data class APIs before accepting a baseline.
- [ ] Define eligibility, explicit selection and empty discovery.
- [ ] Review the [lifecycle proposal](SCHEDULING_TESTING_DESIGN.md#proposed-lifecycle-for-review)
  with the dynamic registration example. Decide whether fresh reads include completed or cancelled tasks, stale handle behavior,
  future completion, cancellation and ownership across cached tests.
- [ ] Walk through the [proposed API](SCHEDULING_TESTING_DESIGN.md#proposed-public-surface)
  with Kotlin and Java callers. Decide how to represent
  absent metadata and what callers see on empty, ambiguous or unsupported selections.
- [x] Choose [synchronous controlled execution](SCHEDULING_TESTING_DESIGN.md#s14-decision--synchronous-controlled-execution)
  for S1.4. Offer only `runOnce()` on the calling thread in the first release.
- [x] Limit [S1.5 cron evaluation](SCHEDULING_TESTING_DESIGN.md#s15-decision--cron-evaluation)
  to `expression` and `nextExecutionAfter(Instant): Instant?`. Check zones through results.
- [ ] Review failure delivery, repeat invocation, handle lifetime and the boundary
  between scheduling and async support. Record decisions in the design before adding types.
  Defer method selection to S7. No production code or API dump change in S1.

## S2. Opt in with `@EnableFit4jScheduling`

- [ ] Write an IT that injects `SchedulingTestSupport` with default discovery and explicit names.
  Verify missing beans and wrong types fail clearly. Ordinary IT and FIT contexts remain
  unchanged. Scheduling alone must not activate async support or application scheduling.
- [ ] Verify inheritance and context cache separation by scheduler selection. Follow existing
  context customizer and Boot conventions. Use a fixture without active jobs until S3.

## S3. Inspect registrations with `tasks()`

- [ ] Start with two payment registrations and one notification. Check total size, both
  named subsets and an empty match. Verify Kotlin `single()` rejects empty and ambiguous
  selections. Compile Java list access and filtering. Check that filtering leaves control
  of all selected schedulers unchanged.
- [ ] Verify both snapshots reject mutation from Java. Add a reminder and filter the old
  snapshot again. Only a fresh `tasks()` read should see it. Avoid ordering assumptions.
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

### Dynamic lookup review

- [ ] Schedule two reminders with identical timing on one scheduler. Compare the
  [lookup options](SCHEDULING_TESTING_DESIGN.md#lookup-options-still-under-review) with and
  without an exposed future. Evaluate foreign and stale futures, nested capture and worker
  boundaries before proposing any additional public selector.

### S3.1. Cancel and replace work through the application

- [ ] Retain original and filtered snapshots through cancellation and one-shot completion.
  Check unchanged membership, fresh reads under the agreed policy and stale handle behavior.
- [ ] Cancel a pending task, inspect the next snapshot and verify cancellation through
  the returned future. Cover repeated cancellation and bounded waits. Schedule a replacement
  with the same runnable and a new start time. The original handle cannot affect it.
- [ ] Isolate dynamic registrations across consecutive IT executions in a cached context.
  Verify cleanup after test failure and context close. Do not use a no-op future as evidence.

## S4. Invoke a registered task with `runOnce()`

- [ ] **S4.1.** Run the first consumer test for both registration paths. Record caller
  identity and the processor effect visible on return. Verify Kotlin `Unit` and Java
  `void`. Exercise a wrapper and a proxied shell. Removing the registration must break lookup.
- [ ] **S4.2.** Invoke before initial delay, between recurring slots, outside a cron slot
  and before a one-shot start. Check unchanged business time and calendar queries without
  sleeps. Verify a transactional proxy can join the caller's transaction. Check actual
  commits separately in S10 using independent reads from a non-transactional test.
- [ ] **S4.3.** After lifecycle review, exercise two recurring calls and one business effect,
  a failed attempt followed by retry, and a wrapper that translates a failure. Compare
  exception identity at the runnable boundary in Kotlin and Java. Verify no pool error
  handler runs and check the recurring future after success and failure.
- [ ] **S4.4.** Cover one-shot success and failure, including bounded future reads and the
  cause of `ExecutionException`. Verify no second call after completion, cancellation,
  test cleanup or context close. Cover in-flight cancellation with bounded synchronization.
- [ ] Run a separate real-scheduler smoke test with the same shell outside controlled mode.
  Bound the wait, release held work in finally and verify teardown without timing thresholds.

## S5. Inspect one-shot and fixed schedules

- [ ] Evaluate type filtering against ordinary list predicates. Use two tasks with the same
  cadence and a change of schedule type to show why timing cannot establish task identity.
- [ ] Verify `Schedule.OneShot.startTime` for a reminder and its replacement. Schedule
  two payments at the same instant and prove their handles remain independent.
- [ ] Use Kotlin `assertIs` and Java `assertInstanceOf` on the schedule returned by the handle.
  Compare `Schedule.FixedDelay.delay` for a five-minute annotation, an ISO duration,
  a property placeholder and a direct registration. A fixed rate of five minutes must
  fail the delay assertion. Invoke the same handle without casting it.
- [ ] Check `Schedule.FixedRate.period` for a one-minute rate with a ten-second initial
  delay. Compare it with a direct five-minute rate starting at an explicit instant.
  Cover both overloads of each recurring mode and time unit conversion.
- [ ] Verify [timing provenance](SCHEDULING_TESTING_DESIGN.md#relative-delay-and-absolute-start-time)
  when both paths reach the same overload. Preserve supplied instants and observable
  zero delays. Return null for unavailable values. Test ambiguous holder matches and
  repeated reads without deriving a delay from the wall clock.

## S6. Evaluate cron schedules

- [ ] **S6.1.** Verify resolved `expression` for a property-backed annotation and direct
  `CronTrigger`. Compile Kotlin and Java calls with nullable results. Keep zone getters,
  bulk queries and custom trigger evaluation outside the initial API.
- [ ] **S6.2.** Reproduce the [weekday boundaries](SCHEDULING_TESTING_DESIGN.md#weekday-boundaries-and-zone-precedence)
  just before, exactly at and after Friday's slot. Compare an Istanbul scheduler with
  and without an explicit UTC trigger. Assert strict progress and weekend rollover.
- [ ] **S6.3.** Verify the Berlin spring gap and both autumn occurrences by feeding the
  first result into the next query. Check leap day and February 31 in UTC. Distinguish
  disabled annotations, invalid expressions and a valid expression with no future slot.
  Resolve null-future snapshot membership separately from calendar evaluation.
- [ ] **S6.4.** Repeat queries before and after `runOnce()`. Assert no processor calls
  from evaluation, no consumed slots and no changes to the business clock or history.
  Keep stateful custom triggers opaque during lookup.
- [ ] **S6.5.** Reproduce the [resume experiment](FEASIBILITY.md#cron-query-boundaries)
  for fixed and lenient factories with and without resumption. An earlier resume timestamp
  can produce a result equal to the query. Check later resume timestamps for skipped slots.
  Require the first strictly later match or document an unsupported variant before release.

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

- [ ] Invoke a proxied shell with a held child on a selected executor. Prove `runOnce()`
  returns while the child is held. Release it in `finally`. Verify explicit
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
