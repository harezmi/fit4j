# Scheduling shell testing

**Status** — Proposed. No scheduling API ships with this change.

Start with the [feasibility results](FEASIBILITY.md). Read the [design](SCHEDULING_TESTING_DESIGN.md) for the proposed developer experience,
then follow the [implementation plan](SCHEDULING_TESTING_PLAN.md) one step at a time.

The reference project is the sibling checkout `../business-core-execution-shell-samples`.
Read its `docs/scheduling/README.md`, then the production and test packages under
`src/{main,test}/kotlin/com/example/bces/scheduling`. The sample is a source of scenarios,
not a build dependency. The [async decisions](../async-execution/README.md) describe the
existing FIT lifecycle and worker tracking that scheduling tests can use.
