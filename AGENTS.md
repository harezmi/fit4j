# Working on FIT4J

## Find the relevant context

- Check the working tree and [contributing guide](CONTRIBUTING.md) before editing. Preserve unrelated changes.
- For feature work, start with the [development index](docs/development/README.md) and the relevant feature README.
  Read the decisions and tests for the requested change. Treat completed plans as history and proposed APIs as design ideas.
  Verify current behavior against source and tests.
- When working through a plan, briefly explain the requested step before implementing it. Keep steps separately
  reviewable and commit only when requested.

## Code and compatibility

- Write code, comments and documentation in English. Follow the surrounding Kotlin conventions, use four spaces
  and add KDoc for public APIs. Prefer a small change to an existing component when it already owns the behavior.
- Follow the [architecture](docs/ARCHITECTURE.md) and existing Spring activation and lifecycle patterns.
  Keep test state isolated across executions, including when Spring reuses a context or worker thread.
- Check the [API inventory](docs/API_SURFACE.md) and [compatibility contract](COMPATIBILITY.md) before changing
  signatures, annotations or defaults. Preserve released contracts for Kotlin and Java callers. Review API dump
  changes explicitly and confirm each change is intentional before updating the baseline.
- Check [dependency scopes](docs/DEPENDENCY_SURFACE.md) before adding dependencies. Keep mocking libraries test-only.

## Verification

Use the checked-in Gradle wrapper from the repository root. The build uses JDK 25 and targets Java 17 bytecode.

- Run focused tests first, for example `./gradlew test --tests 'org.fit4j.async.*'`. Prefer observable behavior
  and bounded synchronization over sleeps. Tests should run independently of method order.
- Use `./gradlew apiCheck` for API changes and `./gradlew check` for full project verification.
  Use `./gradlew clean check -PtestJavaVersion=17` to check the minimum runtime.
- Use `./gradlew verifyExamples` for examples and `./gradlew verifyExternalConsumers` for packaged Gradle and
  Maven usage. External consumer checks need Maven. Container-backed tests and examples require Docker.
- Run `git diff --check` and review the change set. Report tests run, failures or skipped checks, and the names
  of new tests added to existing classes.

## Documentation

Keep usage in the [user guide](docs/USER_GUIDE.md) and runnable [examples](examples/README.md).
Keep design rationale, alternatives and implementation checklists under `docs/development/<feature>/`.
Update the feature README and plan status as work progresses. Verify relative links after moving files.
