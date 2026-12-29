# Controlled scheduling feasibility

**Research result.** Controlling registration and invoking
the registered runnable works with FIT4J. Publishing a method selector remains conditional on
reliable identity under standard Spring configuration. No production API has been added.

## Reproduction and evidence

FIT4J `c6f5602`, Spring Framework 7.0.8 and sample `839446c`, 2026-12-28.
The [FIT experiment](experiments/SchedulingFeasibilityFIT.java) and
[identity experiment](experiments/SchedulingIdentityTest.java) are opt-in research fixtures.
They are outside the build. To reproduce in a disposable clean checkout with those files present,
copy both into the test source set, run the commands below and discard the checkout afterwards.

```bash
cp docs/development/scheduling/experiments/*.java src/test/java/org/fit4j/async/
./gradlew test --tests 'org.fit4j.async.*' apiCheck
(cd ../business-core-execution-shell-sample && ./gradlew test --tests 'com.example.bces.scheduling.*' --rerun)
```

All 107 existing async tests and six experimental executions passed, including three repetitions
of the same FIT method. The API check passed. All 42 scheduling tests in 19 sample suites passed.
No skips. These are focused development checks, not the release matrix.

| Hypothesis | Observation | Consequence |
|---|---|---|
| The scheduler can be injected by type alone | The first context failed with both `sweepPool` and `taskScheduler` present | Select explicitly and report candidates. |
| A holder gives the original method and target | The cast to `ScheduledMethodRunnable` failed. Spring returned `Task.OutcomeTrackingRunnable`, a `SchedulingAwareRunnable` with a qualifier. | Keep the registered wrapper. Neither its string representation nor its qualifier identifies a method. |
| A no-op future represents a pending job | The first assertion failed. A direct one-shot future was already done and cancelled. Direct submission added no holder entry. | Keep the no-op future confined to experiments. Never filter registrations by these future flags or promise real cancellation. |
| The sample pause strategy is sufficient | An ordered listener stopped the named pool. The zero-delay registration remained available alongside a separate cron and fixed rate. | Useful control case. It does not prevent early programmatic submissions or prove safety of a paused queue through restart. |
| Existing async interception also tracks schedules | The same advised scheduler accepted an extra fixed-rate interceptor. Its queue stayed empty. The intercepted runnable was identical to the holder runnable. A real `submit` on that bean produced one async record. | Match by object identity and scheduler name for routing. Leave ordinary executor calls untouched. |
| A manually invoked cron loses the async proxy | The registered wrapper invoked an `@Async` method on `SimpleAsyncTaskExecutor`. Each FIT started with empty history, observed one dispatch and two total core calls including the synchronous sweep. | Reuse the current FIT at invocation. Registration survives scope changes. |
| Calendar evaluation requires a running thread | Friday 06:01 UTC yielded Monday 06:00 UTC for the Istanbul weekday trigger. Disabled cron added no registration. | Use the registered trigger and preserve its clock zone. |
| Method identity is impossible without reflection | A dedicated processor subclass compared the public task sets before and after `super.processScheduled`. It associated four tasks with two same-class beans, each with two schedules. Only the selected bean ran twice. | Possible in an isolated context. Replacing the standard processor is invasive and the set difference can be quadratic. Do not ship it by default. |

The FIT also verified the Java unchecked failure contract for a zero timeout. The additional
advisor handled one fixed-rate overload and used a fixed test interval. It was installed on an
existing mutable proxy before refresh. It is evidence for the interception point, not a general
post-processor. The identity experiment installed its own processor without `@EnableScheduling`.
Combining these two experiments under Boot remains an open integration test.

## Options and boundaries

1. **Paused real pool** matches the sample and supports real start/stop tests. A paused pool
   can block ordinary async submissions on the same bean. Keep it for infrastructure tests.
2. **No-op scheduler plus holder** is sufficient for a dedicated interface-based fixture.
   Replacing a concrete pool loses its type and executor behavior. Holder discovery alone misses
   direct scheduling and cannot prove which scheduler received a request.
3. **Selective schedule interception** is the preferred prototype. Start from a selected Spring
   `TaskScheduler`, preserve its type and clock and capture the original arguments before enqueue.
   Reuse a mutable advisor chain when possible. Test a standalone proxy with async disabled.
   Reject unsupported proxy configurations explicitly. No global scheduler replacement.
4. **Method lookup** is a separate decision. Try a supported registration hook with standard
   configuration and custom processors. If it cannot preserve behavior, expose only registrations
   for a named scheduler and require a unique match for manual invocation. Do not infer that
   an empty selection means a particular method was disabled. A method reference alone cannot
   recover identity lost by Spring.

## Composition tests still needed

- Compare the POC's single-thread and multi-thread scheduler tests with the async overlap test.
  Hold the first core, observe a second entry on another worker, release in finally and await both.
  Two completed history entries alone cannot prove overlap. Use an application signal for a
  worker-thread invocation when testing transaction isolation. Do not add a public probe yet.
- For ShedLock, use two independent contexts with separate providers and one PostgreSQL store.
  Hold A inside the core, require B to return without entry, release A, then retry B after the
  minimum lease. Keep the lease valid throughout contention. Repeat with a failing owner and
  an async handoff that could release the lock before the worker finishes. Count core entries
  and peak concurrency separately. This experiment has not been run. It belongs in an optional
  consumer, with no ShedLock dependency in FIT4J.
- Keep the sample's real error handlers, scheduler shutdown, rescheduling and Quartz JDBC
  recovery tests. A manually returned runnable cannot establish any of those guarantees.

## Selective interception experiment

The [selective scheduling fixture](experiments/SelectiveSchedulingFIT.kt)
runs `only selected schedules are suppressed and executor submissions still run` in
`DefaultAsyncSchedulingFIT`, `ExplicitAsyncSchedulingFIT` and `StandaloneSchedulingFIT`.
All three executions and 107 async tests passed on JDK 25 with no skips.

Spring used the start-instant overload for both fixed-delay registrations, including zero delay.
A direct call covers the remaining two-argument overload. The fixture reuses the async proxy
when present and creates a class proxy otherwise. A real zero-delay task on a second pool
and a bounded submission on the selected pool verify that both pools can execute work.
The capture includes direct calls. Both paths now belong in `tasks()`. This experiment
demonstrates interception only. It does not verify application future behavior or isolation
of registrations created during a test.

To reproduce this Kotlin experiment separately in a disposable checkout, run from the repository root.

```bash
mkdir -p src/test/kotlin/org/fit4j/scheduling
cp docs/development/scheduling/experiments/SelectiveSchedulingFIT.kt src/test/kotlin/org/fit4j/scheduling/
./gradlew test --tests 'org.fit4j.scheduling.*' --tests 'org.fit4j.async.*'
```

## Cron query boundaries

Standalone Spring Framework 7.0.8 checks reproduced the [calendar examples](SCHEDULING_TESTING_DESIGN.md#s15-decision--cron-evaluation)
for Istanbul weekdays, an explicit UTC override, both Berlin transitions, leap day and
February 31. These checks used Spring directly, before any FIT4J cron API existed.

To reproduce the resumption case, use `0 0 9 * * MON-FRI` and a fresh `SimpleTriggerContext`
for each factory. Fix its clock at Friday `2026-12-18T06:00:00Z` in `Europe/Istanbul`.
Pass Thursday `2026-12-17T06:00:00Z` as the resumption timestamp where applicable.
Call `nextExecution(context)` once per trigger.

| CronTrigger factories | Observed instant |
|---|---|
| `forFixedExecution`, `forLenientExecution` | Monday `2026-12-21T06:00:00Z` |
| `resumeFixedExecution`, `resumeLenientExecution` | Friday `2026-12-18T06:00:00Z` |

The resumed triggers returned the query instant itself. A fresh context alone therefore
cannot implement the exclusive calendar contract across all four factories.
