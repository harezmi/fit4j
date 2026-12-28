# Development notes

Start with a feature's README to find the decisions behind the implementation, the tests that protect
them and any open work. These notes are for contributors and coding agents.

| Feature | Scope |
|---|---|
| [Async execution testing](async-execution/README.md) | Shell verification, execution ID propagation, task tracking, explicit waits, execution history and FIT cleanup |
| [Scheduling shell testing](scheduling/README.md) | Proposed Spring registration, controlled invocation, cron evaluation and FIT isolation |

## Reading the plans

- **Implemented** records decisions and completed work. Check the current code and tests before relying on historical details.
- **In progress** identifies the active plan. Review the first unchecked step and its prerequisites.
- **Proposed** describes a possible change. Examples may use APIs that do not yet exist.

Keep a feature's rationale, rejected alternatives and checklists together in its directory. Link to
the relevant implementation and tests. When a decision changes, explain why and update the plan status.

For current behavior, see the [user guide](../USER_GUIDE.md) and [architecture](../ARCHITECTURE.md).
Check the [API inventory](../API_SURFACE.md) and [compatibility contract](../../COMPATIBILITY.md)
before changing a public signature or configuration default.
