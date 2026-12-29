# Scheduling shell testing

**Status** — S1 review in progress. The proposed API covers both declarative and programmatic
scheduling through `TaskScheduler`. Default selection covers all eligible application schedulers.
S1.2 defines immutable `ScheduledTasks` snapshots and `filterByScheduler()`.
S1.3 separates registration and execution on `ScheduledTaskHandle` from timing on `Schedule`.
S1.4 defines synchronous `runOnce()` on the calling thread.
S1.5 limits cron queries to `expression` and `nextExecutionAfter()` without a zone getter.
No scheduling API ships yet.

Start with the consumer tests in the [design](SCHEDULING_TESTING_DESIGN.md). Follow the
[implementation plan](SCHEDULING_TESTING_PLAN.md) one observable behavior at a time.
The [feasibility experiments](FEASIBILITY.md) live outside the build and inform implementation choices.

The reference project is the sibling checkout `../business-core-execution-shell-samples`.
Read its `docs/scheduling/README.md`, then the production and test packages under
`src/{main,test}/kotlin/com/example/bces/scheduling`. The sample is a source of scenarios,
not a build dependency. The [async decisions](../async-execution/README.md) describe the
existing FIT lifecycle and worker tracking that scheduling tests can use.
