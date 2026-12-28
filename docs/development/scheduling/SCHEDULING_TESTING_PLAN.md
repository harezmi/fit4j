# Scheduling shell testing implementation plan

**Status** — Preliminary [experiments](FEASIBILITY.md) completed. Production work has not started. Read the [design](SCHEDULING_TESTING_DESIGN.md)
and the [reference project notes](README.md) first. S1 closes the remaining integration gaps. Review the result
before accepting the API or committing to the remaining phases.

Use one independently reviewable change per step. Explain its intent first, run focused tests,
record new test names and outcomes and commit only when requested. Use English for source and
documentation. Keep examples independent of the sibling checkout.

## S1. Prove Spring integration before designing a framework

- [ ] **S1.1 — Activate selective interception.** Move the proven fixed-rate case into a
  test-local Spring integration fixture. Cover all six scheduling signatures, zero delay,
  real positive control, default and explicit async selection, async disabled and an unrelated
  scheduler. Keep concrete injection and normal executor submissions working. Avoid duplicate advice.
- [ ] **S1.2 — Prove ownership and isolation.** Correlate holder and intercepted runnable by
  identity. Verify two schedulers, disabled cron, repeated context use, closure, direct submissions
  and a custom wrapper. Prove the supported registration boundary without parsing class names.
  A no-op future cannot serve as evidence of cancellation or completion.
- [ ] **S1.3 — Decide method selection.** Compare the isolated indexing experiment with standard
  Boot scheduling, existing processors, proxies and repeatable annotations. Prefer scheduler-only
  selection if method mapping needs intrusive replacement. Record the supported subset and cost.

**Gate:** reliable routing, suppression, isolation and preserved advice are mandatory.
Method-based lookup is optional. If the mandatory checks fail, retain a dedicated fixture recipe.

## S2. Deliver a small vertical slice

- [ ] **S2.1 — Activate scheduling support.** Follow the existing context customizer and Boot
  auto-configuration conventions. Verify annotation inheritance, cache separation, ordinary
  IT/FIT contexts, missing scheduler, wrong bean type and absence of implicit async activation.
- [ ] **S2.2 — Look up registered tasks.** Start with an immutable list per scheduler. Add method selectors only if S1.3 succeeds.
  Test ambiguous selections, repeatable annotations, disabled cron and immutable collections from the
  public API. Distinguish a disabled registration from an unsupported scheduler.
- [ ] **S2.3 — Invoke once.** Exercise a recording fake through a real annotated runnable in an
  `@IT`. Verify one call per request, original exception identity, proxy invocation, repeated
  calls and context close. No dedicated caller pool or mocking dependency.
- [ ] **S2.4 — Review the public surface.** Compile Java and Kotlin usage. Review the annotation,
  handles, nullability, names and errors against the [API inventory](../../API_SURFACE.md) and
  [compatibility policy](../../../COMPATIBILITY.md). Review the intentional API delta before
  updating the dump. Do not expose infrastructure classes to make testing easier.

## S3. Cover schedule semantics

- [ ] **S3.1 — Fixed delay and fixed rate.** Read resolved durations and initial delay from Spring.
  Test property placeholders, explicit zero, unit conversion and mutually exclusive modes.
  A registration assertion must fail if the application switches from delay to rate.
- [ ] **S3.2 — Cron and zone.** Evaluate the registered trigger at the exact boundary, across
  a weekend and across a daylight-saving transition in an explicit zone. Keep the business
  clock independent. Cover disabled cron, non-cron misuse and unchanged trigger state.
- [ ] **S3.3 — Validate actual dispatch separately.** Run a real-scheduler smoke test with the
  same shell and a dedicated context outside controlled mode. Bound the wait, release held
  work in finally and verify teardown. Avoid narrow timing thresholds in the regression suite.

## S4. Verify FIT behavior and reuse async support

- [ ] **S4.1 — Synchronous FIT.** Exercise an HTTP training and an untrained call through the
  scheduling shell. Verify failed-call reporting and isolation across two cached-context tests
  without enabling async. Check that no invocation survives cleanup.
- [ ] **S4.2 — Async handoff.** Use a proxied scheduled method that delegates to a selected
  Spring executor. Verify a held child, explicit completion, exactly one child history entry
  and automatic finalization before cleanup. Check `AsyncExecutionHistory.filterByExecutor`,
  a non-pool executor, both unchecked wait overloads and their original causes. Repeat with async tracking disabled using an
  application signal. Preserve existing ordinary IT behavior.
- [ ] **S4.3 — Persistence example.** Add `examples/example-scheduling` with a fixed business
  clock, H2 and a real transactional processor. Verify the cutoff directly, then invoke the
  registered shell and read committed rows. Demonstrate that changing cadence leaves eligibility
  unchanged. Keep infrastructure and business assertions in their respective tests.

## S5. Verify consumers and document the limits

- [ ] **S5.1 — External consumers.** Test Java getters and invocation, Kotlin usage and a Maven
  consumer against the published candidate. Verify that applications without scheduling need
  no new dependencies. Run `verifyExternalConsumers`, `verifyExamples` and `apiCheck`.
- [ ] **S5.2 — Documentation.** Update the user guide, architecture, API inventory and development
  index with supported configurations and runnable examples. Explain why a manual invocation
  cannot demonstrate timing or scheduler error handling. Verify links and snippets.
- [ ] **S5.3 — Release checks.** Repeat the [C4.3 procedure](../async-execution/ASYNC_TASK_SYNCHRONIZATION_SIMPLIFICATION_PLAN.md#c43-verification-results)
  on Java 17 and 25 with Docker. Compare against the actual pre-change baseline. Check the
  released API, artifact contents, metadata, documentation version and runtime SBOM. Count only
  active projects and explain failures, skips and intentional deltas.

## Follow-up decisions after S5

1. **Programmatic scheduling.** Start with a real `TaskScheduler` and the application's returned
   handle. Add support only if a consumer cannot verify cancellation or rescheduling with those APIs.
2. **Real-time execution policies.** Evaluate a bounded real-worker helper for fixed-rate catch-up,
   fixed-delay separation, concurrency and failure handling. Before supporting live FIT workers,
   prove per-invocation scope binding and stop new triggers before draining active work and async
   children. Never attach a refresh-time registration to the first FIT that uses the context.
3. **Distributed locking.** Run the [controlled overlap scenario](FEASIBILITY.md#composition-tests-still-needed) with two contexts before proposing a generic concurrency probe.
4. **Quartz.** Start with a standalone example for manual firing, job data overrides, non-concurrent
   jobs and JDBC recovery. Review optional dependencies, transaction isolation and misfire behavior
   before proposing any reusable API.
